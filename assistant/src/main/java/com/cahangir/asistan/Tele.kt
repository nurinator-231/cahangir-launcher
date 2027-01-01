package com.cahangir.asistan

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small secrets (the key of the Telegram session, Instagram's own key), locked with a key that never leaves the phone's key store. */
class Safe(c: Context) {
    private val prefs = c.getSharedPreferences("safe", Context.MODE_PRIVATE)
    private fun key(): SecretKey { val s = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (s.getKey("asistan", null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("asistan", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
    operator fun get(name: String): String? = try { prefs.getString(name, null)?.let { Base64.decode(it, Base64.NO_WRAP) }?.let { b -> Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)); String(doFinal(b, 12, b.size - 12)) } } } catch (_: Exception) { null }
    operator fun set(name: String, v: String?) { if (v == null) { prefs.edit().remove(name).commit(); return }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }; prefs.edit().putString(name, Base64.encodeToString(c.iv + c.doFinal(v.toByteArray()), Base64.NO_WRAP)).commit() }
    fun has(name: String) = prefs.contains(name)
}

/** How requests reach Telegram's own library; the walk and the tests put a pretend one here. */
interface Line { fun send(request: String); fun receive(seconds: Double): String? }

/**
 * The user's own Telegram account, through Telegram's own open library and the key the user got from Telegram. It connects for one
 * message and lets go again: nothing runs, listens or reads chats in between, and nothing of Telegram goes to the model on the phone.
 */
object Tele {
    enum class Ask { PHONE, CODE, PASSWORD, READY, OTHER }
    class Problem(message: String) : Exception(message)

    private val main = Handler(Looper.getMainLooper())
    private val one = java.util.concurrent.Executors.newSingleThreadExecutor()
    /** For the walk only, and only on Android's emulator: a pretend Telegram on the build machine, which checks every request against the library's own list. */
    private fun pretend(): Line? {
        if (!emulator) return null
        val port = try { Runtime.getRuntime().exec(arrayOf("getprop", "debug.tg")).inputStream.bufferedReader().readText().trim().toIntOrNull() } catch (_: Exception) { null } ?: return null
        val s = java.net.Socket("10.0.2.2", port); val r = s.getInputStream().bufferedReader(); val w = s.getOutputStream().bufferedWriter(); s.soTimeout = 500
        return object : Line { override fun send(request: String) { w.write(request + "\n"); w.flush() }; override fun receive(seconds: Double): String? = try { r.readLine() } catch (_: java.net.SocketTimeoutException) { null } }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("telegram", Context.MODE_PRIVATE)
    fun hasKey(c: Context) = Safe(c).has("tgHash")
    /** Signed in: messages go by themselves. */
    fun ready(c: Context) = hasKey(c) && prefs(c).getBoolean("in", false)
    fun who(c: Context): String = prefs(c).getString("who", "").orEmpty()
    fun key(c: Context, id: Int, hash: String) { Safe(c)["tgHash"] = "$id $hash" }
    fun forget(c: Context) { Safe(c)["tgHash"] = null; prefs(c).edit().clear().commit(); val d = File(c.noBackupFilesDir, "tg"); one.execute { d.deleteRecursively() } }

    // ---- one connection ----

    private class Native : Line {
        private val id = org.drinkless.tdlib.JsonClient.createClientId()
        override fun send(request: String) = org.drinkless.tdlib.JsonClient.send(id, request)
        // The library answers all its clients in one queue; what belongs to an earlier one is passed over.
        override fun receive(seconds: Double): String? = org.drinkless.tdlib.JsonClient.receive(seconds)?.takeIf { s -> "\"@client_id\":$id," in s || "\"@client_id\":$id}" in s }
    }

    private class Talk(val c: Context, val line: Line) {
        var state = ""; var hint = ""; var codeBy = ""; private var n = 0
        val sent = HashMap<Long, Long>(); val failed = HashMap<Long, String>()

        private fun take(s: String): JSONObject { val o = JSONObject(s); when (o.optString("@type")) {
            "updateAuthorizationState" -> o.getJSONObject("authorization_state").let { a -> state = a.getString("@type").removePrefix("authorizationState"); hint = a.optString("password_hint"); codeBy = a.optJSONObject("code_info")?.optJSONObject("type")?.optString("@type").orEmpty() }
            "updateMessageSendSucceeded" -> sent[o.getLong("old_message_id")] = o.getJSONObject("message").getLong("id")
            "updateMessageSendFailed" -> failed[o.getLong("old_message_id")] = o.optJSONObject("error")?.optString("message").orEmpty().ifEmpty { "göndərilmədi" }
        }; return o }

        /** Reads on until [done]; false when the time is over. */
        fun until(ms: Long, done: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (!done()) { if (System.currentTimeMillis() > end) return false; line.receive(0.5)?.let(::take) }; return true }

        fun ask(type: String, ms: Long = 20_000, more: JSONObject.() -> Unit = {}): JSONObject {
            val tag = "a${++n}"; line.send(JSONObject().put("@type", type).put("@extra", tag).apply(more).toString())
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) { val o = line.receive(0.5)?.let(::take) ?: continue; if (o.optString("@extra") == tag) { if (o.getString("@type") == "error") throw Problem(words(o.optInt("code"), o.optString("message"))); return o } }
            throw Problem("Telegram cavab vermədi. İnternetə bax.")
        }

        fun begin() {
            line.send(JSONObject().put("@type", "setLogVerbosityLevel").put("new_verbosity_level", 0).toString()); line.send(JSONObject().put("@type", "getOption").put("name", "version").toString())
            until(10_000) { state.isNotEmpty() }
            if (state == "WaitTdlibParameters") {
                val (id, hash) = (Safe(c)["tgHash"] ?: throw Problem("Telegram açarı oxunmadı, yenidən yapışdır.")).split(' ')
                val lock = Safe(c)["tgLock"] ?: Base64.encodeToString(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }, Base64.NO_WRAP).also { Safe(c)["tgLock"] = it }
                val dir = File(c.noBackupFilesDir, "tg").apply { mkdirs() }.path
                ask("setTdlibParameters") { put("use_test_dc", false); put("database_directory", dir); put("files_directory", "$dir/files"); put("database_encryption_key", lock); put("use_file_database", false); put("use_chat_info_database", false); put("use_message_database", false)
                    put("use_secret_chats", false); put("api_id", id.toInt()); put("api_hash", hash); put("system_language_code", "az"); put("device_model", Build.MODEL); put("system_version", "Android ${Build.VERSION.RELEASE}"); put("application_version", "1") }
                until(20_000) { state != "WaitTdlibParameters" }
            }
        }
        val next get() = when (state) { "WaitPhoneNumber" -> Ask.PHONE; "WaitCode" -> Ask.CODE; "WaitPassword" -> Ask.PASSWORD; "Ready" -> Ask.READY; else -> Ask.OTHER }
        fun end() { try { line.send(JSONObject().put("@type", "close").toString()); until(5000) { state == "Closed" } } catch (_: Exception) {} }

        fun chat(digits: String): Long {
            val u = try { ask("searchUserByPhoneNumber") { put("phone_number", "+$digits"); put("only_local", false) } } catch (e: Problem) { if (e.message == NOBODY) throw Problem("Bu nömrə Telegram-da görünmür.") else throw e }
            return ask("createPrivateChat") { put("user_id", u.getLong("id")); put("force", false) }.getLong("id")
        }
        fun message(chat: Long, text: String, at: Long?): Long {
            val m = ask("sendMessage") { put("chat_id", chat)
                if (at != null) put("options", JSONObject().put("@type", "messageSendOptions").put("scheduling_state", JSONObject().put("@type", "messageSchedulingStateSendAtDate").put("send_date", at / 1000)))
                put("input_message_content", JSONObject().put("@type", "inputMessageText").put("text", JSONObject().put("@type", "formattedText").put("text", text))) }.getLong("id")
            if (!until(25_000) { m in sent || m in failed }) throw Problem("Göndərildiyini təsdiqləyə bilmədim. Telegram-a bax.")
            failed[m]?.let { throw Problem("Telegram göndərmədi: $it") }
            return sent.getValue(m)
        }
    }

    private const val NOBODY = "Tapılmadı."
    internal fun words(code: Int, m: String) = when {
        "PHONE_NUMBER_INVALID" in m -> "Nömrə düz deyil."; "PHONE_CODE_INVALID" in m -> "Kod düz deyil."; "PHONE_CODE_EXPIRED" in m -> "Kodun vaxtı bitib, yenidən başla."; "PASSWORD_HASH_INVALID" in m -> "Parol düz deyil."
        "API_ID" in m -> "Telegram bu açarı qəbul etmədi. api_id və api_hash-ə bir də bax."; code == 429 || "FLOOD" in m || "Too Many" in m -> "Telegram çox cəhd sayır, bir az sonra yenidən yoxla."; code == 404 || "not found" in m.lowercase() -> NOBODY
        else -> "Telegram: $m"
    }

    private fun open(c: Context): Talk { val t = Talk(c, pretend() ?: Native()); t.begin(); return t }

    /** One connection for one job; [then] on the main thread with the result or what went wrong. */
    private fun <T> job(c: Context, then: (T?, String) -> Unit, work: (Talk) -> T) { val a = c.applicationContext; one.execute {
        var t: Talk? = null; var r: T? = null; var wrong = ""
        try { t = open(a); if (t.state != "Ready") { if (t.state != "") prefs(a).edit().putBoolean("in", false).commit(); throw Problem("Telegram-a yenidən giriş lazımdır.") }; r = work(t) } catch (e: Problem) { wrong = e.message.orEmpty() } catch (e: Throwable) { wrong = "Telegram işləmədi: ${e.javaClass.simpleName}" }
        // Said first, closed after: the user does not wait for that.
        main.post { then(r, wrong) }; t?.end()
    } }

    fun send(c: Context, digits: String, text: String, then: (Boolean, String) -> Unit) = job<Long>(c, { r, w -> then(r != null, w) }) { it.message(it.chat(digits), text, null) }

    /** Telegram itself sends it at [at], also when the phone is off. [then] gets what is needed to take it back. */
    fun later(c: Context, digits: String, text: String, at: Long, then: (String?, String) -> Unit) = job(c, then) { t -> val chat = t.chat(digits); "$chat:${t.message(chat, text, at)}" }

    /** Takes a scheduled message back. */
    fun cancel(c: Context, mark: String, text: String, then: (Boolean, String) -> Unit) = job<Boolean>(c, { r, w -> then(r == true, w) }) { t ->
        val chat = mark.substringBefore(':').toLong(); val id = mark.substringAfter(':').toLong()
        t.ask("createPrivateChat") { put("user_id", chat); put("force", false) }
        val all = t.ask("getChatScheduledMessages") { put("chat_id", chat) }.optJSONArray("messages") ?: JSONArray()
        val m = (0 until all.length()).map(all::getJSONObject).let { l -> l.firstOrNull { it.getLong("id") == id } ?: l.firstOrNull { it.optJSONObject("content")?.optJSONObject("text")?.optString("text") == text } } ?: throw Problem("Bu mesaj Telegram-da artıq gözləmir.")
        t.ask("deleteMessages") { put("chat_id", chat); put("message_ids", JSONArray().put(m.getLong("id"))); put("revoke", true) }; true
    }

    // ---- signing in: the connection stays open between the questions ----

    private var entry: Talk? = null
    private fun step(c: Context, then: (Ask, String) -> Unit, work: (Talk) -> Unit) { val a = c.applicationContext; one.execute {
        var wrong = ""; var ask = Ask.OTHER
        try { val t = entry ?: open(a).also { entry = it }; work(t); ask = t.next
            if (ask == Ask.READY) { val me = t.ask("getMe"); prefs(a).edit().putBoolean("in", true).putString("who", (me.optString("first_name") + " " + me.optString("last_name")).trim()).commit(); entry = null; t.end() }
            else if (ask == Ask.OTHER) { wrong = if (t.state == "WaitRegistration") "Bu nömrə ilə Telegram hesabı yoxdur." else if (t.state.startsWith("WaitEmail")) "Telegram e-poçt təsdiqi istəyir. Onu Telegram app-ında et, sonra yenidən yoxla." else "Telegram gözlənilməz addım istədi: ${t.state}."; entry = null; t.end() }
        } catch (e: Problem) { wrong = e.message.orEmpty(); ask = entry?.next ?: Ask.OTHER } catch (e: Throwable) { wrong = "Telegram işləmədi: ${e.javaClass.simpleName}"; entry = null }
        main.post { then(ask, wrong) }
    } }
    fun enter(c: Context, then: (Ask, String) -> Unit) = step(c, then) {}
    fun phone(c: Context, n: String, then: (Ask, String) -> Unit) = step(c, then) { t -> t.ask("setAuthenticationPhoneNumber") { put("phone_number", n) }; t.until(15_000) { t.state != "WaitPhoneNumber" } }
    fun code(c: Context, n: String, then: (Ask, String) -> Unit) = step(c, then) { t -> t.ask("checkAuthenticationCode") { put("code", n) }; t.until(15_000) { t.state != "WaitCode" } }
    fun password(c: Context, n: String, then: (Ask, String) -> Unit) = step(c, then) { t -> t.ask("checkAuthenticationPassword") { put("password", n) }; t.until(15_000) { t.state != "WaitPassword" } }
    val codeInApp get() = entry?.codeBy == "authenticationCodeTypeTelegramMessage"
    val hint get() = entry?.hint.orEmpty()
    fun giveUp() = one.execute { entry?.end(); entry = null }

    /** Signs out at Telegram too, and forgets the key. */
    fun leave(c: Context, then: () -> Unit) { val a = c.applicationContext; one.execute { try { val t = open(a); t.line.send("{\"@type\":\"logOut\"}"); t.until(10_000) { t.state == "Closed" } } catch (_: Throwable) {}; forget(a); main.post(then) } }
}
