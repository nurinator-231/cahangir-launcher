package com.cahangir.launcher.core.flight

import com.cahangir.launcher.core.cahangir.CahangirApi
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signs requests to Cahangir Copilot with the CahangirAI mesh key, so a phone that is paired with the server
 * needs no second pairing code. Same format as CahangirAI's desktop P2P and Copilot's `mesh.py`:
 *
 *     X-Cahangir-Sig = hex(HMAC-SHA256(key, METHOD \n PATH \n TS \n NONCE \n SHA256HEX(BODY)))
 *
 * PATH is the path without the query string. Pure Kotlin, unit-tested.
 */
object MeshSigner {
    private val random = SecureRandom()

    fun signature(keyHex: String, method: String, path: String, ts: Long, nonce: String, body: ByteArray = ByteArray(0)): String {
        val msg = "${method.uppercase()}\n$path\n$ts\n$nonce\n${hex(MessageDigest.getInstance("SHA-256").digest(body))}"
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(unhex(keyHex), "HmacSHA256")) }
        return hex(mac.doFinal(msg.toByteArray()))
    }

    fun headers(keyHex: String, deviceId: String, method: String, pathAndQuery: String, nowMs: Long, nonce: String = newNonce()): Map<String, String> {
        val path = pathAndQuery.substringBefore('?')
        return mapOf(
            "X-Cahangir-Device" to deviceId,
            "X-Cahangir-Ts" to nowMs.toString(),
            "X-Cahangir-Nonce" to nonce,
            "X-Cahangir-Sig" to signature(keyHex, method, path, nowMs, nonce),
        )
    }

    fun newNonce(): String = hex(ByteArray(16).also(random::nextBytes))

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun unhex(s: String): ByteArray {
        require(s.length % 2 == 0) { "bad key" }
        return ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}

/**
 * Finds Cahangir Copilot among the server's paired devices. Copilot reports its addresses itself
 * (`PUT /api/p2p/address`); only private and Tailscale addresses are kept, Tailscale first (encrypted and
 * reachable away from home), newest Copilot first. Pure, unit-tested.
 */
object CopilotDiscovery {
    const val APP_ID = "cahangir-copilot"

    data class Candidate(val baseUrl: String, val encrypted: Boolean, val deviceId: String, val name: String)

    fun isCopilot(d: CahangirApi.Device): Boolean = d.appId == APP_ID || d.platform.endsWith("-copilot")

    fun candidates(devices: List<CahangirApi.Device>, ownDeviceId: String?): List<Candidate> =
        devices.asSequence()
            .filter { it.id != ownDeviceId && isCopilot(it) && it.p2pPort in 1..65535 }
            .sortedByDescending { it.lastSeenAt }
            .flatMap { d ->
                d.p2pHosts.mapNotNull { h ->
                    (CopilotAddress.parse(h, d.p2pPort.toString()) as? CopilotAddress.Result.Ok)?.let { Candidate(it.baseUrl, it.encrypted, d.id, d.name) }
                }.sortedByDescending { it.encrypted }.asSequence()
            }
            .distinctBy { it.baseUrl }
            .take(MAX_CANDIDATES)
            .toList()

    /** Copilots the server knows but that reported no usable address (old Copilot, or phones not allowed on the LAN). */
    fun silent(devices: List<CahangirApi.Device>, ownDeviceId: String?): List<CahangirApi.Device> =
        devices.filter { it.id != ownDeviceId && isCopilot(it) && candidates(listOf(it), ownDeviceId).isEmpty() }

    const val MAX_CANDIDATES = 6
}

/** What the server said when Flight Mode asked for Copilot (no network code here: see FlightRepository). */
sealed interface ServerView {
    /** This phone is not paired with a CahangirAI server. */
    data object NotPaired : ServerView
    /** The server is not reachable right now. */
    data object Offline : ServerView
    /** The server refuses this phone the mesh key (paired without the `p2p` permission). */
    data object NoMeshAccess : ServerView
    class Ready(val mesh: CahangirApi.MeshCredentials, val devices: List<CahangirApi.Device>) : ServerView
}

/**
 * Picks the Copilot to connect to: tries each reported address with a signed health check and keeps the first
 * that recognises the signature. Pure: [probe] does the network call and throws [CopilotError]. Unit-tested.
 */
object MeshConnect {
    sealed interface Outcome {
        data class Found(val candidate: CopilotDiscovery.Candidate, val health: Health) : Outcome
        data object NotPaired : Outcome
        data object ServerOffline : Outcome
        data object NoMeshAccess : Outcome
        /** The server knows no Copilot at all: it was never registered there. */
        data object NoCopilot : Outcome
        /** Registered, but it never reported an address (Copilot older than 0.4, or phones not allowed on the LAN). */
        data class NoAddress(val name: String) : Outcome
        /** Answers, but doesn't take the server key (Copilot older than 0.4, or registered without `p2p`). */
        data class NotUpdated(val name: String) : Outcome
        /** Holds a key, but not the one this phone has (rotated a moment ago): try again shortly. */
        data class KeyMismatch(val name: String) : Outcome
        data class Unreachable(val name: String) : Outcome
    }

    fun choose(server: ServerView, ownDeviceId: String?, probe: (CopilotDiscovery.Candidate) -> Health): Outcome {
        val ready = when (server) {
            ServerView.NotPaired -> return Outcome.NotPaired
            ServerView.Offline -> return Outcome.ServerOffline
            ServerView.NoMeshAccess -> return Outcome.NoMeshAccess
            is ServerView.Ready -> server
        }
        val candidates = CopilotDiscovery.candidates(ready.devices, ownDeviceId)
        if (candidates.isEmpty()) {
            val silent = CopilotDiscovery.silent(ready.devices, ownDeviceId).maxByOrNull { it.lastSeenAt }
            return if (silent == null) Outcome.NoCopilot else Outcome.NoAddress(silent.name)
        }
        var best: Outcome = Outcome.Unreachable(candidates.first().name)
        for (c in candidates) {
            val h = try { probe(c) } catch (_: CopilotError) { continue }
            if (h.paired) return Outcome.Found(c, h)
            val o = if (h.cahangirMesh) Outcome.KeyMismatch(c.name) else Outcome.NotUpdated(c.name)
            if (best is Outcome.Unreachable || (best is Outcome.NotUpdated && o is Outcome.KeyMismatch)) best = o
        }
        return best
    }
}
