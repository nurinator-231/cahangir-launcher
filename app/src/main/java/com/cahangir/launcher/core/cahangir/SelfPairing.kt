package com.cahangir.launcher.core.cahangir

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/*
 * The joining side of QR pairing: this phone is the new device. It is the protocol Copilot uses
 * (cahangir-copilot copilot/registration.py, CahangirAI docs/PAIRING.md), unchanged:
 *
 *  1. a key pair is made on the device (here: ECDSA P-256 in the Android Keystore; the private key never leaves it);
 *  2. POST /api/pairing/requests with the public key -> a single-use, short-lived (~2 min) QR payload
 *     `cahangir://pair?v=1&r=…&s=…&f=…` that holds no credential;
 *  3. another device of the owner scans it and approves (owner sign-in there); scanning alone authorizes nothing;
 *  4. this phone polls POST /api/pairing/requests/{id}/claim, every call signed over a strictly increasing
 *     timestamp; after approval the first claim returns the device token, once.
 *
 * Everything here is pure and unit-tested (SelfPairingTest); the Android key lives in data/cahangir/DeviceKey.kt.
 */

/** Signs with this device's own key. [publicKey] is a base64url SubjectPublicKeyInfo. */
interface DeviceSigner {
    val publicKey: String
    /** ECDSA P-256 with SHA-256 (DER) or Ed25519, base64url without padding. */
    fun sign(message: ByteArray): String
}

/** A pairing request this phone opened. Memory only; [qrPayload] carries the one-time secret, so it is never logged. */
class JoinRequest(
    val requestId: String,
    val qrPayload: String,
    val expiresAt: Long,
    val pollIntervalMs: Long,
    val fingerprintShort: String,
) {
    override fun toString(): String = "JoinRequest($requestId)"
}

/** What one claim call returned. */
sealed interface ClaimOutcome {
    data class Pending(val expiresAt: Long?) : ClaimOutcome
    class Approved(val deviceId: String, val token: String, val scopes: List<String>) : ClaimOutcome {
        override fun toString(): String = "Approved($deviceId)" // never print the token
    }
    data object Rejected : ClaimOutcome
    data object Expired : ClaimOutcome
    /** The token was already handed out (a lost response); pairing must start again. */
    data object Consumed : ClaimOutcome
}

enum class JoinProblem {
    BAD_ADDRESS, LAN_CONSENT, OFFLINE, THROTTLED, OLD_SERVER, CLOCK, KEY_UNAVAILABLE, FAILED,
    // Joining with an invite scanned from a connected device:
    NOT_AN_INVITE, APPROVAL_CODE, SCANNER_UNAVAILABLE, INVITE_INVALID, INVITE_USED, INVITE_EXPIRED, DEVICE_EXISTS,
}

/**
 * The join QR a connected device shows (contract `join_payload`):
 * `cahangir://join?v=1&u=<server URL, percent-encoded>[&l=1][&i=pi_…&s=…]`.
 * With [inviteId]/[secret] the new device joins with one scan; without them it only learns the server address.
 * [lan] = the inviting device was allowed plain http on a home network for this address.
 */
class JoinLink(val serverUrl: String, val lan: Boolean, val inviteId: String?, val secret: String?) {
    val hasInvite: Boolean get() = inviteId != null && secret != null
    override fun toString(): String = "JoinLink($serverUrl, invite=${inviteId ?: "none"})" // never print the secret

    companion object {
        private const val PREFIX = "cahangir://join?"
        private val INVITE_ID = Regex("^pi_[0-9a-f]{16}$")
        private val SECRET = Regex("^[A-Za-z0-9_-]{16,64}$")
        private val URL = Regex("^https?://[^\\s/?#]+(/[^\\s?#]*)?$")

        fun parse(input: String?): JoinLink? {
            val text = input?.trim() ?: return null
            if (!text.startsWith(PREFIX) || text.length > 600) return null
            val params = HashMap<String, String>()
            for (part in text.removePrefix(PREFIX).split('&')) {
                if (part.isEmpty()) continue
                val i = part.indexOf('=')
                val key = if (i < 0) part else part.substring(0, i)
                if (params.containsKey(key)) return null
                params[key] = if (i < 0) "" else part.substring(i + 1)
            }
            if (params["v"] != "1") return null
            val url = try { java.net.URLDecoder.decode(params["u"] ?: return null, "UTF-8") } catch (_: IllegalArgumentException) { return null }
            if (!URL.matches(url)) return null
            val id = params["i"]; val secret = params["s"]
            if ((id == null) != (secret == null)) return null
            if (id != null && (!INVITE_ID.matches(id) || !SECRET.matches(secret!!))) return null
            return JoinLink(url, params["l"] == "1", id, secret)
        }

        fun build(serverUrl: String, lan: Boolean, inviteId: String?, secret: String?): String = buildString {
            append(PREFIX).append("v=1&u=").append(java.net.URLEncoder.encode(serverUrl, "UTF-8"))
            if (lan) append("&l=1")
            if (inviteId != null && secret != null) append("&i=").append(inviteId).append("&s=").append(secret)
        }
    }
}

/** An invite this (connected) device made. Memory only: [secret] is a short-lived bearer invite. */
class Invite(val inviteId: String, val secret: String, val expiresAt: Long) {
    override fun toString(): String = "Invite($inviteId)"
}

object SelfPairing {
    const val APP_ID = "com.cahangir.launcher"
    const val PLATFORM = "android-launcher"
    /** What the launcher needs: tasks/reminders sync, the assistant, the device list (Devices page) and the mesh key (Flight Mode reaches Copilot without a second code). */
    val SCOPES = listOf("sync", "ai", "devices.read", "p2p")
    private val REQUEST_ID = Regex("^pr_[0-9a-f]{16}$")

    fun claimMessage(requestId: String, timestamp: Long): String = "cahangir-pairing-claim:v1\n$requestId\n$timestamp"

    /** What the joining device signs when it redeems an invite (proves it holds the key it registers). */
    fun redeemMessage(inviteId: String, deviceId: String): String = "cahangir-invite-redeem:v1\n$inviteId\n$deviceId"

    /** The server accepts each signed claim once and only with a newer timestamp than the last accepted one. */
    fun nextTimestamp(last: Long, now: Long): Long = maxOf(now, last + 1)

    fun validRequestId(id: String?): Boolean = id != null && REQUEST_ID.matches(id)

    /** Whole seconds left, rounded up; 0 when expired. */
    fun secondsLeft(expiresAt: Long, now: Long): Long = ((expiresAt - now + 999) / 1000).coerceAtLeast(0)

    /** `1:05`, `0:09`. */
    fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

    /** Polling waits at least the server's interval, longer when it asked us to slow down. */
    fun pollDelayMs(intervalMs: Long, retryAfterSeconds: Long?): Long =
        maxOf(intervalMs.coerceIn(1_000, 10_000), (retryAfterSeconds ?: 0) * 1000)

    /** What a failed invite redemption means for the person holding the new phone. */
    fun redeemProblem(e: ApiError): JoinProblem = when {
        e is ApiError.Network -> JoinProblem.OFFLINE
        e is ApiError.RateLimited -> JoinProblem.THROTTLED
        e is ApiError.Unauthorized -> JoinProblem.KEY_UNAVAILABLE // the server refused our own signature: key trouble
        e is ApiError.Rejected && e.code == 410 -> JoinProblem.INVITE_EXPIRED
        e is ApiError.Rejected && e.code == 409 && e.error == "device_exists" -> JoinProblem.DEVICE_EXISTS
        e is ApiError.Rejected && e.code == 409 -> JoinProblem.INVITE_USED
        e is ApiError.Rejected && e.code == 404 && e.error == "invalid_invite" -> JoinProblem.INVITE_INVALID
        e is ApiError.Rejected && e.code == 404 -> JoinProblem.OLD_SERVER
        else -> JoinProblem.FAILED
    }

    fun createProblem(e: ApiError): JoinProblem = when {
        e is ApiError.Network -> JoinProblem.OFFLINE
        e is ApiError.RateLimited -> JoinProblem.THROTTLED
        e is ApiError.Rejected && (e.code == 404 || e.code == 405) -> JoinProblem.OLD_SERVER // no pairing endpoints: < 4.2
        else -> JoinProblem.FAILED
    }

    /** A claim problem that ends this request (anything else is retried on the next poll). */
    fun fatalClaimProblem(e: ApiError): JoinProblem? = when {
        e is ApiError.Network || e is ApiError.RateLimited || e is ApiError.Server -> null
        e is ApiError.Rejected && e.code == 409 -> null // "replayed": the next call is signed anew
        e is ApiError.Unauthorized -> JoinProblem.CLOCK // bad_signature: the key is ours, so it is the clock
        e is ApiError.Rejected && e.code == 404 -> JoinProblem.FAILED
        else -> JoinProblem.FAILED
    }
}

/** A QR code as a square of modules (true = dark), without the quiet zone. Error correction M, byte mode. */
class QrMatrix private constructor(val size: Int, private val bits: BooleanArray) {
    operator fun get(x: Int, y: Int): Boolean = bits[y * size + x]

    companion object {
        fun encode(text: String): QrMatrix {
            val m = Encoder.encode(text, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
            val n = m.width
            return QrMatrix(n, BooleanArray(n * n) { m.get(it % n, it / n).toInt() == 1 })
        }
    }
}
