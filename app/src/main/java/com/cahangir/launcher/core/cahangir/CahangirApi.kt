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

data class HttpResponse(val code: Int, val body: String, val retryAfterSeconds: Long? = null)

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
    class Rejected(val code: Int, val detail: String) : ApiError("http_$code")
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
        const val AI_CHAT = "/api/ai/chat"
        val ALL = mapOf(
            "pair" to ("POST" to PAIR), "whoami" to ("GET" to WHOAMI), "capabilities" to ("GET" to CAPABILITIES),
            "rotate_token" to ("POST" to ROTATE), "unpair" to ("POST" to UNPAIR), "health" to ("GET" to HEALTH),
            "sync" to ("POST" to SYNC), "devices" to ("GET" to DEVICES), "ai_chat" to ("POST" to AI_CHAT),
        )
    }

    data class Paired(val deviceId: String, val token: String)
    data class Capabilities(val apiContract: Int, val syncProtocol: Int, val schemaVersion: Int, val serverVersion: String, val features: Map<String, Boolean>)
    data class Device(val id: String, val name: String, val platform: String, val lastSeenAt: Long, val lastSyncAt: Long)
    data class ChatReply(val text: String, val provider: String)

    private fun call(method: String, path: String, body: JsonElement? = null, auth: Boolean = true, extraHeaders: Map<String, String> = emptyMap(), timeoutMs: Int = 20_000): JsonElement {
        val headers = buildMap {
            put("Accept", "application/json")
            if (body != null) put("Content-Type", "application/json; charset=utf-8")
            if (auth) {
                val t = token() ?: throw ApiError.Unauthorized()
                put("Authorization", "Bearer $t")
            }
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
        throw when (res.code) {
            401 -> ApiError.Unauthorized()
            403 -> ApiError.Forbidden(detailText)
            429 -> ApiError.RateLimited(res.retryAfterSeconds ?: (detail as? JsonObject)?.long("retry_after_s"))
            503 -> if ((detail as? JsonObject)?.str("error") == "ai_unavailable") ApiError.AiUnavailable(detailText) else ApiError.Server(503)
            in 400..499 -> ApiError.Rejected(res.code, detailText)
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
        Device(o.str("device_id") ?: return@mapNotNull null, o.str("device_name") ?: "", o.str("platform") ?: "", o.long("last_seen_at") ?: 0, o.long("last_sync_at") ?: 0)
    }

    /** One chat turn. [history] are earlier turns of this conversation as (role, text), oldest first. */
    fun chat(history: List<Pair<String, String>>): ChatReply {
        val messages = JsonArray(history.takeLast(MAX_CHAT_CONTEXT).map { (role, text) -> jsonObjectOf("role" to role, "content" to text.take(8000)) })
        val o = call("POST", Paths.AI_CHAT, jsonObjectOf("messages" to messages, "task" to "chat"), timeoutMs = 60_000).obj()
        return ChatReply(o.str("text") ?: throw ApiError.BadResponse(), o.str("provider") ?: "")
    }

    companion object {
        /** Only the last few turns are sent: enough context, bounded upload. */
        const val MAX_CHAT_CONTEXT = 8
    }
}
