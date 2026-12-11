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

enum class JoinProblem { BAD_ADDRESS, LAN_CONSENT, OFFLINE, THROTTLED, OLD_SERVER, CLOCK, KEY_UNAVAILABLE, FAILED }

object SelfPairing {
    const val APP_ID = "com.cahangir.launcher"
    const val PLATFORM = "android-launcher"
    /** What the launcher needs: tasks/reminders sync, the assistant, and the device list (Devices page). */
    val SCOPES = listOf("sync", "ai", "devices.read")
    private val REQUEST_ID = Regex("^pr_[0-9a-f]{16}$")

    fun claimMessage(requestId: String, timestamp: Long): String = "cahangir-pairing-claim:v1\n$requestId\n$timestamp"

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
