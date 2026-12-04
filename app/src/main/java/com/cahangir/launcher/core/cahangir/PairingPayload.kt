package com.cahangir.launcher.core.cahangir

/**
 * The QR code a new device shows to be added to the owner's Cahangir system:
 * `cahangir://pair?v=1&r=<request_id>&s=<secret>&f=<16 hex of the device key fingerprint>`.
 *
 * Rules and examples: `pairing_payload` in docs/contract/launcher-contract.json (shared with CahangirAI and the
 * portal; LauncherPairingTest checks this parser against them). The code holds no credential: only a short-lived,
 * single-use reference. Scanning it authorizes nothing; the owner approves explicitly afterwards.
 */
data class PairingRef(val requestId: String, val secret: String, val fingerprint: String?) {
    /** Never print the secret (logs, crash reports). */
    override fun toString(): String = "PairingRef($requestId)"
}

object PairingPayload {
    private const val PREFIX = "cahangir://pair?"
    private val REQUEST_ID = Regex("^pr_[0-9a-f]{16}$")
    private val SECRET = Regex("^[A-Za-z0-9_-]{16,64}$")
    private val FINGERPRINT = Regex("^[0-9a-f]{16}$")

    fun parse(input: String?): PairingRef? {
        val text = input?.trim() ?: return null
        if (!text.startsWith(PREFIX) || text.length > 400) return null
        val params = HashMap<String, String>()
        for (part in text.removePrefix(PREFIX).split('&')) {
            if (part.isEmpty()) continue
            val i = part.indexOf('=')
            val key = if (i < 0) part else part.substring(0, i)
            val value = if (i < 0) "" else part.substring(i + 1)
            // Values are plain base64url / hex; anything percent-encoded or repeated is not ours.
            if ('%' in value || '+' in value || params.containsKey(key)) return null
            params[key] = value
        }
        val r = params["r"] ?: return null
        val s = params["s"] ?: return null
        val f = params["f"]
        if (params["v"] != "1" || !REQUEST_ID.matches(r) || !SECRET.matches(s)) return null
        if (f != null && !FINGERPRINT.matches(f)) return null
        return PairingRef(r, s, f)
    }
}
