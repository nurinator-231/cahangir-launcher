package com.cahangir.launcher.core.flight

import com.cahangir.launcher.core.cahangir.HttpRequest
import com.cahangir.launcher.core.cahangir.HttpResponse
import com.cahangir.launcher.core.cahangir.HttpTransport
import com.cahangir.launcher.core.cahangir.ServerAddress
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import java.io.IOException

/** Ways a Copilot call fails. */
sealed class CopilotError(message: String) : Exception(message) {
    /** Copilot can't be reached (off, wrong address, other network, firewall, timeout). */
    class Unreachable(val reason: String) : CopilotError("unreachable: $reason")
    /** 401 pairing_required: this phone has no (valid) token: pair again. */
    class PairingRequired : CopilotError("pairing_required")
    /** 403 with a code: public_address, wrong_code, no_pairing, pairing_locked, ... */
    class Refused(val code: String, val serverMessage: String?) : CopilotError("refused: $code")
    /** Answered, but not with Copilot API v1 JSON (wrong service on that port, or a broken response). */
    class BadResponse(val detail: String) : CopilotError("bad_response: $detail")
    class Http(val code: Int) : CopilotError("http_$code")
}

/**
 * Typed client for Copilot's read-only API v1 (Copilot repo docs/API.md). GET only, except pairing.
 * Short timeouts: this runs while Flight Mode is on screen, and a slow answer is worse than a quick
 * "unreachable" the UI can show honestly.
 */
class CopilotApi(
    private val transport: HttpTransport,
    private val baseUrl: String,
    private val token: () -> String?,
    private val timeoutMs: Int = 2_500,
    /** Without a token: headers that sign the request with the CahangirAI mesh key ([MeshSigner]). */
    private val signer: ((method: String, pathAndQuery: String) -> Map<String, String>?)? = null,
) {
    object Paths {
        const val HEALTH = "/api/v1/health"
        const val STATUS = "/api/v1/scanner/status"
        const val SNAPSHOT = "/api/v1/scanner/snapshot"
        const val SCANNER_EVENTS = "/api/v1/scanner/events"
        const val EVENTS = "/api/v1/events"
        const val SIMULATION = "/api/v1/simulation"
        /** Copilot 0.4+. Older Copilots answer 404 not_found. */
        const val AIR_STATUS = "/api/v1/air/status"
        const val DIAGNOSTICS = "/api/v1/diagnostics"
        const val PAIR = "/api/v1/pair"
    }

    private fun call(method: String, path: String, body: String? = null): String {
        val headers = buildMap {
            put("Accept", "application/json")
            val t = token()
            if (t != null) put("Authorization", "Bearer $t") else signer?.invoke(method, path)?.let { putAll(it) }
            if (body != null) put("Content-Type", "application/json")
        }
        val resp: HttpResponse = try {
            transport.execute(HttpRequest(method, baseUrl + path, headers, body, timeoutMs))
        } catch (e: IOException) {
            throw CopilotError.Unreachable(e.javaClass.simpleName)
        }
        if (resp.code in 200..299) return resp.body
        val code = FlightParser.errorCode(resp.body)
        throw when {
            resp.code == 401 -> CopilotError.PairingRequired()
            code != null && resp.code in 400..499 -> CopilotError.Refused(code, FlightParser.errorMessage(resp.body))
            else -> CopilotError.Http(resp.code)
        }
    }

    private inline fun <T> parse(block: () -> T): T = try { block() } catch (e: FlightFormatException) {
        throw CopilotError.BadResponse(e.message ?: "format")
    }

    fun health(): Health = parse { FlightParser.health(call("GET", Paths.HEALTH)) }
    fun snapshot(history: Int = 0): ScannerSnapshot = parse {
        FlightParser.snapshot(call("GET", if (history > 0) "${Paths.SNAPSHOT}?history=$history" else Paths.SNAPSHOT))
    }
    fun events(since: Long, limit: Int = 100): EventsPage = parse { FlightParser.events(call("GET", "${Paths.EVENTS}?since=$since&limit=$limit")) }
    fun air(history: Int = 0): AirStatus = parse {
        FlightParser.air(call("GET", if (history > 0) "${Paths.AIR_STATUS}?history=$history" else Paths.AIR_STATUS))
    }
    fun simulation(): Simulation = parse { FlightParser.simulation(call("GET", Paths.SIMULATION)) }
    fun diagnostics(): Diagnostics = parse { FlightParser.diagnostics(call("GET", Paths.DIAGNOSTICS)) }
    fun pair(code: String, deviceName: String): PairResponse = parse {
        FlightParser.pair(call("POST", Paths.PAIR, jsonObjectOf("code" to code, "name" to deviceName).toString()))
    }
}

/**
 * The Copilot address the user typed. Copilot's API is plain HTTP on the local network (or Tailscale),
 * so only private, Tailscale and loopback hosts are accepted; a public address is refused (Copilot would
 * refuse it too). Pure, unit-tested.
 */
object CopilotAddress {
    const val DEFAULT_PORT = 8765

    enum class Problem { EMPTY, INVALID, PUBLIC, BAD_PORT }

    sealed interface Result {
        /** [encrypted]: Tailscale (WireGuard) — otherwise readable by others on the same Wi-Fi. */
        data class Ok(val baseUrl: String, val host: String, val port: Int, val encrypted: Boolean) : Result
        data class Rejected(val problem: Problem) : Result
    }

    fun parse(hostInput: String, portInput: String = ""): Result {
        var host = hostInput.trim().removePrefix("http://").trimEnd('/')
        if (host.isEmpty()) return Result.Rejected(Problem.EMPTY)
        if (host.startsWith("https://") || '/' in host || '@' in host || '?' in host || ' ' in host) return Result.Rejected(Problem.INVALID)
        var port = portInput.trim()
        // "192.168.4.2:8765" typed into the host field
        if (host.count { it == ':' } == 1) {
            val (h, p) = host.split(':')
            host = h
            if (port.isEmpty()) port = p
        }
        val portNum = if (port.isEmpty()) DEFAULT_PORT else port.toIntOrNull() ?: return Result.Rejected(Problem.BAD_PORT)
        if (portNum !in 1..65535) return Result.Rejected(Problem.BAD_PORT)
        if (!host.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return Result.Rejected(Problem.INVALID)
        return when (ServerAddress.classify(host.lowercase())) {
            ServerAddress.HostKind.PUBLIC -> Result.Rejected(Problem.PUBLIC)
            ServerAddress.HostKind.TAILNET -> Result.Ok("http://${host.lowercase()}:$portNum", host.lowercase(), portNum, encrypted = true)
            ServerAddress.HostKind.LAN, ServerAddress.HostKind.LOOPBACK ->
                Result.Ok("http://${host.lowercase()}:$portNum", host.lowercase(), portNum, encrypted = false)
        }
    }
}
