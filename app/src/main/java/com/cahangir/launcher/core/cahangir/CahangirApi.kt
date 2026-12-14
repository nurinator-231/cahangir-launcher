package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException

/** Minimal HTTP boundary (HttpURLConnection on Android, fakes or a real server in tests). */
fun interface HttpTransport {
    /** Throws [IOException] when the server cannot be reached. */
    @Throws(IOException::class)
    fun execute(request: HttpRequest): HttpResponse
}

data class HttpRequest(val method: String, val url: String, val headers: Map<String, String>, val body: String?, val timeoutMs: Int = 20_000)

/** [errorCode] = the server's `X-Cahangir-Error` header (the JDK drops some 401 bodies; the header always survives). */
data class HttpResponse(val code: Int, val body: String, val retryAfterSeconds: Long? = null, val errorCode: String? = null)

/** Every way a call can fail, mapped from the contract's error codes. */
sealed class ApiError(message: String) : Exception(message) {
    /** No connection (offline, server down, DNS, timeout). Retry later. */
    class Network(cause: IOException) : ApiError("network: ${cause.javaClass.simpleName}")
    /** 401: the server does not know this token: pairing is needed again. */
    class Unauthorized : ApiError("unauthorized")
    /** 403 on a device call: this device was revoked. 403 on pairing: wrong admin token / code. */
    class Forbidden(val detail: String) : ApiError("forbidden")
    class RateLimited(val retryAfterSeconds: Long?) : ApiError("rate_limited")
    /** 503 ai_unavailable: no free AI provider is available right now. */
    class AiUnavailable(val serverMessage: String) : ApiError("ai_unavailable")
    class Rejected(val code: Int, val detail: String, val error: String? = null) : ApiError("http_$code")
    /**
     * 401 about the OWNER, not this device: wrong owner password / 2FA code, or the short owner sign-in ended
     * ([error] = invalid_credentials | mfa_required | mfa_invalid | session_required). Never means re-pairing.
     */
    class Owner(val error: String, val serverMessage: String) : ApiError("owner_$error")
    /**
     * 403 about ADMIN MODE, not this device (server 4.5+): admin mode is off or ran out (admin_required), or the
     * password / admin code was wrong or already used (admin_proof_failed). Never means re-pairing.
     */
    class Admin(val error: String, val serverMessage: String) : ApiError("admin_$error")
    class Server(val code: Int) : ApiError("server_$code")
    class BadResponse : ApiError("bad_response")

    /** True when the device must be paired again (no automatic retry can help). */
    val authLost: Boolean get() = this is Unauthorized || this is Forbidden
}

/**
 * Typed client for the endpoints listed in the integration contract (docs/contract/launcher-contract.json,
 * kept identical in both repositories; LauncherContractTest checks this class against it).
 */
class CahangirApi(private val transport: HttpTransport, private val baseUrl: String, private val token: () -> String?) {

    object Paths {
        const val PAIR = "/api/auth/register-device"
        const val WHOAMI = "/api/whoami"
        const val CAPABILITIES = "/api/capabilities"
        const val ROTATE = "/api/auth/rotate-token"
        const val UNPAIR = "/api/auth/unpair"
        const val HEALTH = "/api/health"
        const val SYNC = "/api/sync"
        const val DEVICES = "/api/devices"
        const val P2P_CREDENTIALS = "/api/p2p/credentials"
        const val AI_CHAT = "/api/ai/chat"
        const val OWNER_LOGIN = "/api/account/device-login"
        const val PAIRING_INSPECT = "/api/pairing/inspect"
        const val PAIRING_APPROVE = "/api/pairing/approve"
        const val PAIRING_REJECT = "/api/pairing/reject"
        // This phone joining by QR (the new-device side; same protocol as Copilot).
        const val PAIRING_CREATE = "/api/pairing/requests"
        const val PAIRING_CLAIM = "/api/pairing/requests/{request_id}/claim"
        // Invites (server 4.3+): a connected device shows one, a new device scans it and joins with one scan.
        const val INVITE_CREATE = "/api/pairing/invites"
        const val INVITE_STATUS = "/api/pairing/invites/{invite_id}"
        const val INVITE_CANCEL = "/api/pairing/invites/{invite_id}/cancel"
        const val INVITE_REDEEM = "/api/pairing/invites/redeem"
        // Server schema 6: universal command input, availability, sources inbox (a 404 = older server).
        const val COMMAND = "/api/assistant/command"
        const val AVAILABILITY = "/api/planning/availability"
        const val PLANNING_SETTINGS = "/api/planning/settings"
        const val SOURCES = "/api/sources"
        const val SOURCES_TEXT = "/api/sources/text"
        const val SOURCES_FILE = "/api/sources/file"
        const val SOURCES_CONFIRM = "/api/sources/confirm"
        const val SOURCES_REJECT = "/api/sources/reject"
        const val TIMETABLE_CONFIRM = "/api/sources/timetable-confirm"
        // Server schema 7 (4.4+): smart schedule. Enrichment only: the phone answers the same offline (a 404 = older server).
        const val SMART_TODAY = "/api/smart/today"
        const val SMART_ASK = "/api/smart/ask"
        const val SMART_TEACH = "/api/smart/teach"
        const val SMART_WORK_HOURS = "/api/smart/work-hours"
        const val SMART_DAY_OVERRIDE = "/api/smart/day-override"
        // Server schema 8 (4.5+): admin mode. Removing a device needs an owner session in admin mode (a 404 = older server).
        const val ADMIN_STATUS = "/api/admin/status"
        const val ADMIN_ELEVATE = "/api/admin/elevate"
        const val ADMIN_EXIT = "/api/admin/exit"
        const val ADMIN_DEVICES = "/api/portal/devices"
        const val ADMIN_REMOVE = "/api/admin/devices/{device_id}/remove"
        val ALL = mapOf(
            "pair" to ("POST" to PAIR), "whoami" to ("GET" to WHOAMI), "capabilities" to ("GET" to CAPABILITIES),
            "rotate_token" to ("POST" to ROTATE), "unpair" to ("POST" to UNPAIR), "health" to ("GET" to HEALTH),
            "sync" to ("POST" to SYNC), "devices" to ("GET" to DEVICES), "p2p_credentials" to ("GET" to P2P_CREDENTIALS), "ai_chat" to ("POST" to AI_CHAT),
            "owner_login" to ("POST" to OWNER_LOGIN), "pairing_inspect" to ("POST" to PAIRING_INSPECT),
            "pairing_approve" to ("POST" to PAIRING_APPROVE), "pairing_reject" to ("POST" to PAIRING_REJECT),
            "pairing_create" to ("POST" to PAIRING_CREATE), "pairing_claim" to ("POST" to PAIRING_CLAIM),
            "pairing_invite_create" to ("POST" to INVITE_CREATE), "pairing_invite_status" to ("GET" to INVITE_STATUS),
            "pairing_invite_cancel" to ("POST" to INVITE_CANCEL), "pairing_invite_redeem" to ("POST" to INVITE_REDEEM),
            "assistant_command" to ("POST" to COMMAND), "planning_availability" to ("GET" to AVAILABILITY),
            "planning_settings" to ("GET" to PLANNING_SETTINGS), "planning_settings_update" to ("PUT" to PLANNING_SETTINGS),
            "sources_list" to ("GET" to SOURCES), "sources_text" to ("POST" to SOURCES_TEXT), "sources_file" to ("POST" to SOURCES_FILE),
            "sources_confirm" to ("POST" to SOURCES_CONFIRM), "sources_reject" to ("POST" to SOURCES_REJECT),
            "timetable_confirm" to ("POST" to TIMETABLE_CONFIRM),
            "smart_today" to ("GET" to SMART_TODAY), "smart_ask" to ("POST" to SMART_ASK), "smart_teach" to ("POST" to SMART_TEACH),
            "smart_work_hours" to ("PUT" to SMART_WORK_HOURS), "smart_day_override" to ("POST" to SMART_DAY_OVERRIDE),
            "admin_status" to ("GET" to ADMIN_STATUS), "admin_elevate" to ("POST" to ADMIN_ELEVATE), "admin_exit" to ("POST" to ADMIN_EXIT),
            "admin_devices" to ("GET" to ADMIN_DEVICES), "admin_remove_device" to ("POST" to ADMIN_REMOVE),
        )
        internal val OWNER_ERRORS = setOf("invalid_credentials", "mfa_required", "mfa_invalid", "session_required")
        internal val ADMIN_ERRORS = setOf("admin_required", "admin_proof_failed")
    }

    data class Paired(val deviceId: String, val token: String)
    data class Capabilities(val apiContract: Int, val syncProtocol: Int, val schemaVersion: Int, val serverVersion: String, val features: Map<String, Boolean>)
    data class Device(
        val id: String, val name: String, val platform: String, val lastSeenAt: Long, val lastSyncAt: Long,
        val appId: String = "", val p2pHosts: List<String> = emptyList(), val p2pPort: Int = 0,
    )
    /** Shared key for direct device-to-device requests (HMAC); only paired, non-revoked devices with `p2p` get it. */
    class MeshCredentials(val key: String, val keyId: Long, val deviceId: String) {
        override fun toString() = "MeshCredentials(keyId=$keyId, deviceId=$deviceId)"
    }
    data class ChatReply(val text: String, val provider: String)

    /** Short-lived owner sign-in bound to this device. Memory only: never stored, never logged. */
    class OwnerSession(val token: String, val expiresAt: Long) {
        fun valid(now: Long = System.currentTimeMillis()) = now < expiresAt - 5_000
        override fun toString() = "OwnerSession(expiresAt=$expiresAt)"
    }
    data class Scope(val scope: String, val description: String)
    /** [adminUntil] = epoch ms while admin mode is on, else null. */
    data class AdminStatus(val admin: Boolean, val adminUntil: Long?, val mfaEnabled: Boolean)
    /** A device as the owner sees it (revoked ones included). [status] = trusted | restricted | revoked. */
    data class RegistryDevice(val id: String, val name: String, val platform: String, val status: String, val lastSeenAt: Long, val lastSyncAt: Long) {
        val revoked: Boolean get() = status == "revoked"
    }
    data class ExistingDevice(val id: String, val name: String, val revoked: Boolean, val sameKey: Boolean)
    /** What the server says about a scanned pairing request (never what the QR code claims). */
    data class PairingDetails(
        val requestId: String, val deviceId: String, val deviceName: String, val deviceType: String, val appId: String,
        val appVersion: String, val platform: String, val keyAlg: String, val fingerprintShort: String,
        val scopes: List<Scope>, val expiresAt: Long, val requesterIp: String, val existing: ExistingDevice?,
    )

    private fun call(method: String, path: String, body: JsonElement? = null, auth: Boolean = true, extraHeaders: Map<String, String> = emptyMap(), timeoutMs: Int = 20_000, owner: OwnerSession? = null): JsonElement {
        val headers = buildMap {
            put("Accept", "application/json")
            if (body != null) put("Content-Type", "application/json; charset=utf-8")
            if (auth) {
                val t = token() ?: throw ApiError.Unauthorized()
                put("Authorization", "Bearer $t")
            }
            if (owner != null) put("X-Owner-Session", owner.token)
            putAll(extraHeaders)
        }
        val res = try {
            transport.execute(HttpRequest(method, baseUrl.trimEnd('/') + path, headers, body?.toString(), timeoutMs))
        } catch (e: IOException) {
            throw ApiError.Network(e)
        }
        val parsed = try { if (res.body.isBlank()) null else CahangirJson.parseToJsonElement(res.body) } catch (_: Exception) { null }
        if (res.code in 200..299) return parsed ?: throw ApiError.BadResponse()
        val detail = (parsed as? JsonObject)?.get("detail")
        val detailText = when (detail) {
            is JsonPrimitive -> detail.contentOrNull ?: ""
            is JsonObject -> detail.str("message") ?: ""
            else -> ""
        }
        val errorCode = (detail as? JsonObject)?.str("error") ?: res.errorCode
        throw when (res.code) {
            401 -> if (errorCode in Paths.OWNER_ERRORS) ApiError.Owner(errorCode!!, detailText) else ApiError.Unauthorized()
            403 -> if (errorCode in Paths.ADMIN_ERRORS) ApiError.Admin(errorCode!!, detailText) else ApiError.Forbidden(detailText)
            429 -> ApiError.RateLimited(res.retryAfterSeconds ?: (detail as? JsonObject)?.long("retry_after_s"))
            503 -> if ((detail as? JsonObject)?.str("error") == "ai_unavailable") ApiError.AiUnavailable(detailText) else ApiError.Server(503)
            in 400..499 -> ApiError.Rejected(res.code, detailText, errorCode)
            else -> ApiError.Server(res.code)
        }
    }

    private fun JsonElement.obj(): JsonObject = this as? JsonObject ?: throw ApiError.BadResponse()

    /** Pairs with a single-use code (XXXX-XXXX) or, failing that format, the admin token. Neither is stored. */
    fun pair(deviceId: String, deviceName: String, secret: String): Paired {
        val s = secret.trim()
        val isCode = Regex("^[A-Za-z0-9]{4}-?[A-Za-z0-9]{4}$").matches(s)
        val body = jsonObjectOf("device_id" to deviceId, "device_name" to deviceName.take(200), "platform" to "android-launcher", "pairing_code" to if (isCode) s else null)
        val o = call("POST", Paths.PAIR, body, auth = false, extraHeaders = if (isCode) emptyMap() else mapOf("X-Admin-Token" to s), timeoutMs = 10_000).obj()
        return Paired(o.str("device_id") ?: throw ApiError.BadResponse(), o.str("api_token") ?: throw ApiError.BadResponse())
    }

    fun whoami(): String = call("GET", Paths.WHOAMI).obj().str("device_id") ?: throw ApiError.BadResponse()

    fun capabilities(): Capabilities {
        val o = call("GET", Paths.CAPABILITIES, timeoutMs = 8_000).obj()
        val f = (o["features"] as? JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull == "true" } ?: emptyMap()
        return Capabilities((o.long("api_contract") ?: 0).toInt(), (o.long("sync_protocol") ?: 0).toInt(), (o.long("schema_version") ?: 0).toInt(), o.str("server_version") ?: "", f)
    }

    /** Returns the new token; the old one keeps working for a short grace period. */
    fun rotateToken(): String = call("POST", Paths.ROTATE).obj().str("api_token") ?: throw ApiError.BadResponse()

    fun unpair() { call("POST", Paths.UNPAIR) }

    fun sync(body: JsonObject): JsonObject = call("POST", Paths.SYNC, body, timeoutMs = 30_000).obj()

    fun devices(): List<Device> = (call("GET", Paths.DEVICES, timeoutMs = 8_000) as? JsonArray ?: throw ApiError.BadResponse()).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        if (o.flag("is_revoked")) return@mapNotNull null
        Device(
            o.str("device_id") ?: return@mapNotNull null, o.str("device_name") ?: "", o.str("platform") ?: "", o.long("last_seen_at") ?: 0, o.long("last_sync_at") ?: 0,
            appId = o.str("app_id") ?: "",
            p2pHosts = (o["p2p_hosts"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }?.take(8) ?: emptyList(),
            p2pPort = (o.long("p2p_port") ?: 0).toInt().coerceIn(0, 65535),
        )
    }

    fun p2pCredentials(): MeshCredentials {
        val o = call("GET", Paths.P2P_CREDENTIALS, timeoutMs = 8_000).obj()
        val key = o.str("mesh_key")?.lowercase()?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } } ?: throw ApiError.BadResponse()
        return MeshCredentials(key, o.long("key_id") ?: 0, o.str("device_id") ?: throw ApiError.BadResponse())
    }

    /** One chat turn. [history] are earlier turns of this conversation as (role, text), oldest first. */
    fun chat(history: List<Pair<String, String>>): ChatReply {
        val messages = JsonArray(history.takeLast(MAX_CHAT_CONTEXT).map { (role, text) -> jsonObjectOf("role" to role, "content" to text.take(8000)) })
        val o = call("POST", Paths.AI_CHAT, jsonObjectOf("messages" to messages, "task" to "chat"), timeoutMs = 60_000).obj()
        return ChatReply(o.str("text") ?: throw ApiError.BadResponse(), o.str("provider") ?: "")
    }

    // ---- This phone joining by QR (no credential yet) -----------------------------------------

    /** Opens a pairing request for this phone. The answer's QR payload is checked to name the same request. */
    fun pairingCreate(deviceId: String, deviceName: String, appVersion: String, publicKey: String, scopes: List<String>): JoinRequest {
        val body = jsonObjectOf(
            "device_id" to deviceId, "device_name" to deviceName.take(80), "device_type" to "phone",
            "app_id" to SelfPairing.APP_ID, "app_version" to appVersion.take(40), "platform" to SelfPairing.PLATFORM,
            "public_key" to publicKey, "scopes" to scopes,
        )
        val o = call("POST", Paths.PAIRING_CREATE, body, auth = false, timeoutMs = 10_000).obj()
        val id = o.str("request_id")?.takeIf { SelfPairing.validRequestId(it) } ?: throw ApiError.BadResponse()
        val payload = o.str("qr_payload") ?: throw ApiError.BadResponse()
        if (PairingPayload.parse(payload)?.requestId != id) throw ApiError.BadResponse()
        return JoinRequest(id, payload, o.long("expires_at") ?: throw ApiError.BadResponse(),
            (o.long("poll_interval_s") ?: 2) * 1000, o.str("fingerprint_short") ?: "")
    }

    /** One signed poll. No bearer token: the signature over [timestamp] is the proof. */
    fun pairingClaim(requestId: String, timestamp: Long, signature: String): ClaimOutcome {
        if (!SelfPairing.validRequestId(requestId)) throw ApiError.BadResponse() // never put foreign text into the path
        val o = call("POST", Paths.PAIRING_CLAIM.replace("{request_id}", requestId),
            jsonObjectOf("timestamp" to timestamp, "signature" to signature), auth = false, timeoutMs = 10_000).obj()
        return when (o.str("status")) {
            "pending" -> ClaimOutcome.Pending(o.long("expires_at"))
            "approved" -> ClaimOutcome.Approved(
                o.str("device_id") ?: throw ApiError.BadResponse(), o.str("api_token") ?: throw ApiError.BadResponse(),
                (o["scopes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
            )
            "rejected" -> ClaimOutcome.Rejected
            "expired" -> ClaimOutcome.Expired
            "consumed" -> ClaimOutcome.Consumed
            else -> throw ApiError.BadResponse()
        }
    }

    // ---- Invites: the reverse direction (this connected device invites a new one) -------------

    private val inviteIdRe = Regex("^pi_[0-9a-f]{16}$")

    /** The signed-in owner makes a single-use invite (shown here as a QR code). A 404 = server older than 4.3. */
    fun inviteCreate(owner: OwnerSession): Invite {
        val o = call("POST", Paths.INVITE_CREATE, jsonObjectOf("scopes" to SelfPairing.SCOPES), owner = owner, timeoutMs = 10_000).obj()
        val id = o.str("invite_id")?.takeIf { inviteIdRe.matches(it) } ?: throw ApiError.BadResponse()
        return Invite(id, o.str("secret") ?: throw ApiError.BadResponse(), o.long("expires_at") ?: throw ApiError.BadResponse())
    }

    /** (status, name of the device that joined). Status: pending | used | expired | cancelled. */
    fun inviteStatus(owner: OwnerSession, inviteId: String): Pair<String, String?> {
        if (!inviteIdRe.matches(inviteId)) throw ApiError.BadResponse()
        val o = call("GET", Paths.INVITE_STATUS.replace("{invite_id}", inviteId), owner = owner, timeoutMs = 8_000).obj()
        return (o.str("status") ?: throw ApiError.BadResponse()) to o.str("device_name")
    }

    fun inviteCancel(owner: OwnerSession, inviteId: String) {
        if (!inviteIdRe.matches(inviteId)) return
        call("POST", Paths.INVITE_CANCEL.replace("{invite_id}", inviteId), owner = owner, timeoutMs = 8_000)
    }

    /** The new device joins with a scanned invite and its own key. No credential: the invite and the signature are the proof. */
    fun inviteRedeem(link: JoinLink, deviceId: String, deviceName: String, appVersion: String, signer: DeviceSigner): ClaimOutcome.Approved {
        val id = link.inviteId?.takeIf { inviteIdRe.matches(it) } ?: throw ApiError.BadResponse()
        val body = jsonObjectOf(
            "invite_id" to id, "secret" to link.secret, "device_id" to deviceId, "device_name" to deviceName.take(80),
            "device_type" to "phone", "app_id" to SelfPairing.APP_ID, "app_version" to appVersion.take(40), "platform" to SelfPairing.PLATFORM,
            "public_key" to signer.publicKey, "signature" to signer.sign(SelfPairing.redeemMessage(id, deviceId).toByteArray()),
        )
        val o = call("POST", Paths.INVITE_REDEEM, body, auth = false, timeoutMs = 10_000).obj()
        return ClaimOutcome.Approved(o.str("device_id") ?: throw ApiError.BadResponse(), o.str("api_token") ?: throw ApiError.BadResponse(),
            (o["scopes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull })
    }

    // ---- Owner approval of new devices (QR pairing) -------------------------------------------

    /** Signs the owner in on this paired device. The password and code are sent once and never kept. */
    fun ownerLogin(username: String, password: String, otp: String?, recoveryCode: String?): OwnerSession {
        val body = jsonObjectOf("username" to username.trim(), "password" to password,
            "otp" to otp?.filter { it.isDigit() }?.ifEmpty { null }, "recovery_code" to recoveryCode?.trim()?.ifEmpty { null })
        val o = call("POST", Paths.OWNER_LOGIN, body, timeoutMs = 15_000).obj()
        return OwnerSession(o.str("owner_session") ?: throw ApiError.BadResponse(), o.long("expires_at") ?: throw ApiError.BadResponse())
    }

    private fun ref(r: PairingRef) = arrayOf("request_id" to r.requestId, "secret" to r.secret, "fingerprint" to r.fingerprint)

    fun pairingInspect(owner: OwnerSession, r: PairingRef): PairingDetails {
        val o = call("POST", Paths.PAIRING_INSPECT, jsonObjectOf(*ref(r)), owner = owner, timeoutMs = 10_000).obj()
        val scopes = (o["requested_scopes"] as? JsonArray).orEmpty().mapNotNull { e ->
            val s = e as? JsonObject ?: return@mapNotNull null
            Scope(s.str("scope") ?: return@mapNotNull null, s.str("description") ?: "")
        }
        val ex = (o["existing_device"] as? JsonObject)?.let { ExistingDevice(it.str("device_id") ?: "", it.str("device_name") ?: "", it.flag("revoked"), it.flag("same_key")) }
        return PairingDetails(
            o.str("request_id") ?: throw ApiError.BadResponse(), o.str("device_id") ?: throw ApiError.BadResponse(),
            o.str("device_name") ?: "", o.str("device_type") ?: "other", o.str("app_id") ?: "", o.str("app_version") ?: "",
            o.str("platform") ?: "", o.str("key_alg") ?: "", o.str("fingerprint_short") ?: "", scopes,
            o.long("expires_at") ?: 0, o.str("requester_ip") ?: "", ex,
        )
    }

    /** Explicit approval. [scopes] must be a subset of what the device asked for. */
    fun pairingApprove(owner: OwnerSession, r: PairingRef, scopes: List<String>, deviceName: String?) {
        call("POST", Paths.PAIRING_APPROVE, jsonObjectOf(*ref(r), "scopes" to scopes, "device_name" to deviceName?.trim()?.ifEmpty { null }), owner = owner, timeoutMs = 10_000)
    }

    fun pairingReject(owner: OwnerSession, r: PairingRef) {
        call("POST", Paths.PAIRING_REJECT, jsonObjectOf(*ref(r)), owner = owner, timeoutMs = 10_000)
    }

    // ---- Server schema 8 (4.5+): admin mode and removing devices ----------------------------------------------

    private fun adminStatusOf(o: JsonObject): AdminStatus {
        val admin = o.flag("admin")
        return AdminStatus(admin, if (admin) o.long("admin_until") else null, o.flag("mfa_enabled"))
    }

    fun adminStatus(owner: OwnerSession): AdminStatus = adminStatusOf(call("GET", Paths.ADMIN_STATUS, owner = owner, timeoutMs = 8_000).obj())

    /** Password again plus an admin code made on the server (or, with 2FA, an authenticator / recovery code). Never kept. */
    fun adminElevate(owner: OwnerSession, password: String, code: String): AdminStatus =
        adminStatusOf(call("POST", Paths.ADMIN_ELEVATE, jsonObjectOf("password" to password, "code" to code.trim()), owner = owner, timeoutMs = 15_000).obj())

    fun adminExit(owner: OwnerSession): AdminStatus = adminStatusOf(call("POST", Paths.ADMIN_EXIT, owner = owner, timeoutMs = 8_000).obj())

    fun adminDevices(owner: OwnerSession): List<RegistryDevice> =
        (call("GET", Paths.ADMIN_DEVICES, owner = owner, timeoutMs = 8_000) as? JsonArray ?: throw ApiError.BadResponse()).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            RegistryDevice(o.str("device_id") ?: return@mapNotNull null, o.str("device_name") ?: "", o.str("platform") ?: "",
                o.str("status") ?: "trusted", o.long("last_seen_at") ?: 0, o.long("last_sync_at") ?: 0)
        }

    /** Revokes (if it still works) and removes another device. The server refuses this phone itself (409 own_device). */
    fun removeDevice(owner: OwnerSession, deviceId: String) {
        val path = Paths.ADMIN_REMOVE.replace("{device_id}", java.net.URLEncoder.encode(deviceId, "UTF-8").replace("+", "%20"))
        call("POST", path, jsonObjectOf("confirm_device_id" to deviceId), owner = owner, timeoutMs = 10_000)
    }

    // ---- Server schema 6: one command pipeline for text and voice, availability, sources ----------

    /**
     * One step of the universal command pipeline. Typed text and a speech transcript go through exactly the
     * same call; only [channel] differs (it is kept as provenance, never in the created entity).
     * [sessionId] answers the server's pending question or confirmation.
     */
    fun command(text: String, channel: String, sessionId: String?, timezone: String?, clientTime: Long, items: List<JsonObject>? = null): JsonObject =
        call("POST", Paths.COMMAND, JsonObject(jsonObjectOf("text" to text.take(2000), "channel" to channel, "session_id" to sessionId,
            "timezone" to timezone, "client_time" to clientTime) + (items?.let { mapOf("items" to JsonArray(it.take(10))) } ?: emptyMap())),
            timeoutMs = 20_000).obj()

    /** Free / busy / work intervals and all-day information per day ([start] = YYYY-MM-DD, null = today). */
    fun availability(start: String?, days: Int): JsonObject =
        call("GET", Paths.AVAILABILITY + "?days=${days.coerceIn(1, 62)}" + (start?.let { "&start=$it" } ?: ""), timeoutMs = 10_000).obj()

    fun planningSettings(): JsonObject = call("GET", Paths.PLANNING_SETTINGS, timeoutMs = 8_000).obj()

    /** [waking] = {"default": ["08:00","22:00"], "1".."7": [start, end] or null}. */
    fun updatePlanningSettings(timezone: String?, waking: JsonObject?, autoApply: String?): JsonObject =
        call("PUT", Paths.PLANNING_SETTINGS, jsonObjectOf("timezone" to timezone, "waking" to waking, "auto_apply" to autoApply), timeoutMs = 8_000).obj()

    fun sources(): JsonArray = call("GET", Paths.SOURCES, timeoutMs = 10_000) as? JsonArray ?: throw ApiError.BadResponse()

    fun addTextSource(text: String, title: String): JsonObject =
        call("POST", Paths.SOURCES_TEXT, jsonObjectOf("text" to text.take(20_000), "title" to title.take(120)), timeoutMs = 20_000).obj()

    /** [dataBase64] of at most 10 MB; the server reads the type from the bytes. */
    fun addFileSource(fileName: String, dataBase64: String, purpose: String): JsonObject =
        call("POST", Paths.SOURCES_FILE, jsonObjectOf("file_name" to fileName.take(200), "data_base64" to dataBase64, "purpose" to purpose), timeoutMs = 90_000).obj()

    /** Imports exactly [items] (as the user corrected them). */
    fun confirmSource(sourceId: String, items: JsonArray): JsonObject =
        call("POST", Paths.SOURCES_CONFIRM, jsonObjectOf("source_id" to sourceId, "items" to items), timeoutMs = 20_000).obj()

    fun rejectSource(sourceId: String) { call("POST", Paths.SOURCES_REJECT, jsonObjectOf("source_id" to sourceId), timeoutMs = 10_000) }

    /** Saves a timetable version (header + weekly lessons). Dates are YYYY-MM-DD. */
    fun confirmTimetable(title: String, lessons: JsonArray, semesterStart: String, semesterEnd: String?, sourceId: String? = null): JsonObject =
        call("POST", Paths.TIMETABLE_CONFIRM + (sourceId?.let { "?source_id=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""), jsonObjectOf("title" to title, "lessons" to lessons, "semester_start" to semesterStart,
            "semester_end" to semesterEnd), timeoutMs = 20_000).obj()

    /** The server's smart view of a day ([date] = YYYY-MM-DD, null = today): free-time suggestions, goals, learning. */
    fun smartToday(date: String?, timezone: String?): JsonObject {
        val q = listOfNotNull(date?.let { "date=$it" }, timezone?.let { "timezone=" + java.net.URLEncoder.encode(it, "UTF-8") })
        return call("GET", Paths.SMART_TODAY + (if (q.isEmpty()) "" else "?" + q.joinToString("&")), timeoutMs = 10_000).obj()
    }

    /** A natural question ("when is physics", "am I free at 10"); same reply shape as [command]. */
    fun smartAsk(text: String, channel: String, sessionId: String?, timezone: String?): JsonObject =
        call("POST", Paths.SMART_ASK, jsonObjectOf("text" to text.take(2000), "channel" to channel, "session_id" to sessionId,
            "timezone" to timezone), timeoutMs = 15_000).obj()

    /** Teaches an answer: [kind] = alias (the phrase means another command) or answer (a fixed reply). */
    fun smartTeach(phrase: String, meaning: String, kind: String): JsonObject =
        call("POST", Paths.SMART_TEACH, jsonObjectOf("phrase" to phrase.take(300), "meaning" to meaning.take(2000), "kind" to kind), timeoutMs = 8_000).obj()

    /** Weekly work hours ([weekdays] ISO 1..7, [start]/[end] HH:MM); stored as BUSY events that sync. */
    fun smartWorkHours(weekdays: List<Int>, start: String, end: String, title: String, timezone: String?): JsonObject =
        call("PUT", Paths.SMART_WORK_HOURS, jsonObjectOf("weekdays" to JsonArray(weekdays.map { JsonPrimitive(it) }), "start" to start,
            "end" to end, "title" to title.take(200), "timezone" to timezone), timeoutMs = 10_000).obj()

    /** One day differs: [mode] = until | leave_at | extend | skip | reset; [scope] = work | university | all. */
    fun smartDayOverride(date: String, mode: String, at: String?, minutes: Int?, scope: String, timezone: String?): JsonObject =
        call("POST", Paths.SMART_DAY_OVERRIDE, jsonObjectOf("date" to date, "mode" to mode, "at" to at, "minutes" to minutes,
            "scope" to scope, "timezone" to timezone), timeoutMs = 10_000).obj()

    companion object {
        /** Only the last few turns are sent: enough context, bounded upload. */
        const val MAX_CHAT_CONTEXT = 8
    }
}
