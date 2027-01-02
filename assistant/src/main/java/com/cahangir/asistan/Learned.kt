package com.cahangir.asistan

import android.content.Context
import com.cahangir.asistan.core.Lesson
import com.cahangir.asistan.core.Private
import com.cahangir.asistan.core.Turn
import com.cahangir.asistan.core.Use
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the assistant learns by being used, only on this phone: corrections, what is usually done at which hour, the talk of the last
 * hours, and the sentences themselves as examples for a later training of the model. Passwords, codes and cards are never written here.
 */
class Learned(private val c: Context) {
    private val prefs = c.getSharedPreferences("learned", Context.MODE_PRIVATE)
    private val samples = File(c.filesDir, "samples.jsonl")
    private fun <T> list(key: String, make: (JSONObject) -> T): List<T> = try { val a = JSONArray(prefs.getString(key, "[]")); (0 until a.length()).map { make(a.getJSONObject(it)) } } catch (_: Exception) { emptyList() }
    private fun <T> save(key: String, all: List<T>, make: (T) -> JSONObject) { prefs.edit().putString(key, JSONArray(all.map(make)).toString()).apply() }

    fun lessons(): List<Lesson> = list("lessons") { Lesson(it.getString("said"), it.getString("right"), it.getLong("at")) }
    fun lessons(all: List<Lesson>) = save("lessons", all.takeLast(300)) { JSONObject().put("said", it.said).put("right", it.right).put("at", it.at) }
    fun learn(said: String, right: String) { if (Private.holds(said) || Private.holds(right)) return
        lessons(lessons().filter { it.said != said } + Lesson(said, right, System.currentTimeMillis())); sample(said, right, "right") }

    private fun uses(): List<Use> = list("uses") { Use(it.getString("w"), it.getLong("d"), it.getInt("h")) }
    fun used(what: String) { if (Private.holds(what)) return; val n = java.time.LocalDateTime.now(); save("uses", (uses() + Use(what, n.toLocalDate().toEpochDay(), n.hour)).takeLast(400)) { JSONObject().put("w", it.what).put("d", it.day).put("h", it.hour) } }
    fun usual(): String? { if (!watches) return null; val n = java.time.LocalDateTime.now(); return com.cahangir.asistan.core.Habits.now(uses().filter { it.what !in quiet() }, n.toLocalDate().toEpochDay(), n.hour) }
    /** Every habit that is being counted: the sentence and on how many days. */
    fun habits(): List<Pair<String, Int>> = uses().groupBy { it.what }.map { (w, u) -> w to u.map { it.day }.toSet().size }.sortedByDescending { it.second }
    fun dropHabit(w: String) = save("uses", uses().filter { it.what != w }) { JSONObject().put("w", it.what).put("d", it.day).put("h", it.hour) }
    private fun quiet() = prefs.getStringSet("quiet", emptySet())!!
    var askedCalendar get() = prefs.getBoolean("calendar", false); set(v) = prefs.edit().putBoolean("calendar", v).apply()
    var watches get() = prefs.getBoolean("watches", true); set(v) = prefs.edit().putBoolean("watches", v).apply()

    /** The talk goes on where it was when the assistant is opened again within two hours. */
    fun talk(): List<Turn> = if (System.currentTimeMillis() - prefs.getLong("talkAt", 0) > 2 * 3_600_000L) emptyList() else list("talk") { Turn(it.getBoolean("m"), it.getString("t")) }
    fun talk(said: String, answer: String) { if (Private.holds(said) || Private.holds(answer)) return
        save("talk", (talk() + Turn(false, said) + Turn(true, answer)).takeLast(12)) { JSONObject().put("m", it.mine).put("t", it.text.take(600)) }; prefs.edit().putLong("talkAt", System.currentTimeMillis()).apply() }
    fun forgetTalk() = prefs.edit().remove("talk").apply()

    /** The sentence that was acted on last, for "səhv başa düşdün" said a moment later, also after the assistant has closed. */
    var last: String get() = if (System.currentTimeMillis() - prefs.getLong("lastAt", 0) > 15 * 60_000L) "" else prefs.getString("last", "")!!
        set(v) { if (!Private.holds(v)) prefs.edit().putString("last", v).putLong("lastAt", System.currentTimeMillis()).apply() }

    /** One line for a later training: what was said, what it should be, and how it is known ("right": corrected, "kept": done and not stopped, "unknown": not understood). */
    fun sample(said: String, should: String, how: String) { if (Private.holds(said) || Private.holds(should)) return
        try { if (samples.length() > 2_000_000) samples.writeText(samples.readLines().takeLast(4000).joinToString("\n", postfix = "\n")); samples.appendText(JSONObject().put("said", said).put("should", should).put("how", how).put("day", java.time.LocalDate.now().toString()).toString() + "\n") } catch (_: Exception) {} }
    fun samples(): List<String> = try { if (samples.exists()) samples.readLines().filter { it.isNotBlank() } else emptyList() } catch (_: Exception) { emptyList() }
    fun dropSamples() { samples.delete() }

    fun clear() { prefs.edit().clear().apply(); samples.delete() }

    // ---- the shopping list ----
    fun things(): List<String> = try { val a = JSONArray(prefs.getString("things", "[]")); (0 until a.length()).map(a::getString) } catch (_: Exception) { emptyList() }
    fun things(all: List<String>) = prefs.edit().putString("things", JSONArray(all.take(200)).toString()).apply()
    var city: String get() = prefs.getString("city", "")!!.ifEmpty { "Bakı" }; set(v) = prefs.edit().putString("city", v).apply()
}
