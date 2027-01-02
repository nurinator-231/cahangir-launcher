package com.cahangir.asistan

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

/** What is read from open places on the net, without an account or a key. Each says in its own words what goes there: a city, a day, the words of a question. */
object Net {
    fun get(u: String, head: Map<String, String> = emptyMap(), body: String? = null, wait: Int = 9000): String {
        val c = URL(u).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = wait; c.readTimeout = wait; c.setRequestProperty("User-Agent", "CahangirAsistan/1.0 (personal Android app)"); head.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
            if (c.responseCode !in 200..299) throw Refused(c.responseCode, try { c.errorStream?.bufferedReader()?.readText().orEmpty().take(600) } catch (_: Exception) { "" })
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }
    class Refused(val code: Int, val body: String) : java.io.IOException("$code")
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---- weather: open-meteo.com ----
    class Day(val date: LocalDate, val low: Int, val high: Int, val rain: Int, val code: Int)
    class Sky(val city: String, val now: Int, val feels: Int, val wind: Int, val code: Int, val days: List<Day>)

    fun sky(city: String): Sky? {
        val p = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=az&format=json&name=${enc(city)}")).optJSONArray("results")?.optJSONObject(0) ?: return null
        val o = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=${p.getDouble("latitude")}&longitude=${p.getDouble("longitude")}&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=7"))
        val n = o.getJSONObject("current"); val d = o.getJSONObject("daily"); val t = d.getJSONArray("time")
        fun i(a: String, k: Int) = Math.round(d.getJSONArray(a).optDouble(k, 0.0)).toInt()
        return Sky(p.getString("name"), Math.round(n.getDouble("temperature_2m")).toInt(), Math.round(n.getDouble("apparent_temperature")).toInt(), Math.round(n.getDouble("wind_speed_10m")).toInt(), n.getInt("weather_code"),
            (0 until t.length()).map { Day(LocalDate.parse(t.getString(it)), i("temperature_2m_min", it), i("temperature_2m_max", it), i("precipitation_probability_max", it), i("weather_code", it)) })
    }
    fun look(code: Int) = when (code) { 0 -> "açıq"; 1, 2 -> "az buludlu"; 3 -> "buludlu"; 45, 48 -> "dumanlı"; in 51..57 -> "çiskin"; 61, 80 -> "yüngül yağış"; 63, 66, 81 -> "yağış"; 65, 67, 82 -> "güclü yağış"; in 71..77, 85, 86 -> "qar"; in 95..99 -> "tufan"; else -> "dəyişkən" }

    // ---- money: the Central Bank's own table, kept for the day ----
    /** Manat for one unit, and the day of the table. */
    fun rates(c: Context): Pair<Map<String, Double>, String> {
        val p = c.getSharedPreferences("rates", Context.MODE_PRIVATE); val today = LocalDate.now().toString()
        val x = if (p.getString("day", "") == today) p.getString("xml", "")!! else try { get("https://www.cbar.az/currencies/%02d.%02d.%d.xml".format(java.util.Locale.ROOT, LocalDate.now().dayOfMonth, LocalDate.now().monthValue, LocalDate.now().year)).also { p.edit().putString("day", today).putString("xml", it).apply() } } catch (e: Exception) { p.getString("xml", "")!!.ifEmpty { throw e } }
        val m = HashMap<String, Double>(); m["AZN"] = 1.0
        Regex("<Valute Code=\"([A-Z]{3})\">\\s*<Nominal>(\\d+)</Nominal>.*?<Value>([0-9.]+)</Value>", RegexOption.DOT_MATCHES_ALL).findAll(x).forEach { m[it.groupValues[1]] = it.groupValues[3].toDouble() / it.groupValues[2].toDouble() }
        return m to (Regex("ValCurs Date=\"([^\"]+)\"").find(x)?.groupValues?.get(1) ?: "")
    }
}

/**
 * A stronger model, only for talk and questions, and only after the user has put their own key here. Off until then. Commands, names,
 * messages, contacts and what is remembered never go there: only the sentence itself and the last few of the same talk.
 */
class Strong(private val c: Context) {
    private val safe = Safe(c); private val prefs = c.getSharedPreferences("strong", Context.MODE_PRIVATE)
    val on get() = safe.has("gemini") && prefs.getBoolean("on", false)
    val has get() = safe.has("gemini")
    val model: String get() = prefs.getString("model", "")!!
    fun on(v: Boolean) = prefs.edit().putBoolean("on", v).apply()
    fun drop() { safe["gemini"] = null; prefs.edit().clear().apply() }
    private val root get() = if (emulator) pretend() ?: ROOT else ROOT
    private fun pretend(): String? = try { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.strong").toString().ifEmpty { null } } catch (_: Exception) { null }

    /** Asks which models this key may use and takes the newest quick one. Throws when the key is refused. */
    fun key(k: String) {
        val l = JSONObject(Net.get("$root/models?pageSize=200", mapOf("x-goog-api-key" to k))).getJSONArray("models")
        val names = (0 until l.length()).map { l.getJSONObject(it) }.filter { "generateContent" in it.optJSONArray("supportedGenerationMethods")?.toString().orEmpty() }.map { it.getString("name").removePrefix("models/") }
        fun v(n: String) = Regex("gemini-(\\d+(?:\\.\\d+)?)-flash").matchEntire(n)?.groupValues?.get(1)?.toDoubleOrNull()
        val best = names.filter { v(it) != null }.maxByOrNull { v(it)!! } ?: names.firstOrNull { "flash" in it } ?: throw IllegalStateException("")
        safe["gemini"] = k; prefs.edit().putString("model", best).putBoolean("on", true).apply()
    }

    fun ask(system: String, before: List<com.cahangir.asistan.core.Turn>, said: String): String {
        fun part(t: String) = org.json.JSONArray().put(JSONObject().put("text", t))
        val all = org.json.JSONArray(); (before + com.cahangir.asistan.core.Turn(false, said)).dropWhile { it.mine }.forEach { all.put(JSONObject().put("role", if (it.mine) "model" else "user").put("parts", part(it.text))) }
        val body = JSONObject().put("systemInstruction", JSONObject().put("parts", part(system))).put("contents", all).put("generationConfig", JSONObject().put("maxOutputTokens", 2000))
        val r = JSONObject(Net.get("$root/models/$model:generateContent", mapOf("x-goog-api-key" to (safe["gemini"] ?: throw IllegalStateException("no key"))), body.toString(), 25_000))
        val p = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        return (0 until p.length()).map { p.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
    }
    private companion object { const val ROOT = "https://generativelanguage.googleapis.com/v1beta" }
}
