package com.cahangir.asistan

import android.content.Context
import com.cahangir.asistan.core.Fact
import com.cahangir.asistan.core.People
import com.cahangir.asistan.core.Phrase
import com.cahangir.asistan.core.Person
import org.json.JSONArray
import org.json.JSONObject

/** What the assistant keeps, only on this phone: who "ana" and "camal" are, and a few choices. */
class Memory(context: Context) {
    data class Name(val label: String, val keys: Set<String>, val person: Person)

    private val prefs = context.getSharedPreferences("memory", Context.MODE_PRIVATE)
    /** Known only to our own notifications: another app can open the screen, but not make it write to someone. */
    val key: String get() = prefs.getString("key", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("key", it).commit() }
    var speaks get() = prefs.getBoolean("speaks", true); set(v) = prefs.edit().putBoolean("speaks", v).apply()
    /** How many small answers were given, so that they vary. */
    var small get() = prefs.getInt("small", 0); set(v) = prefs.edit().putInt("small", v).apply()
    var used get() = prefs.getBoolean("used", false); set(v) = prefs.edit().putBoolean("used", v).apply()
    var contactSaved get() = prefs.getBoolean("contact", false); set(v) = prefs.edit().putBoolean("contact", v).apply()
    /** The newest message already announced on opening, so that it is announced once. */
    var told get() = prefs.getLong("told", 0); set(v) = prefs.edit().putLong("told", v).apply()
    /** On opening: 2 says who wrote, 1 only shows it, 0 neither. */
    var news get() = prefs.getInt("news", 2); set(v) = prefs.edit().putInt("news", v).apply()
    /** "Not needed" was chosen for the notifications. */
    var noInbox get() = prefs.getBoolean("noInbox", false); set(v) = prefs.edit().putBoolean("noInbox", v).apply()
    /** The number that opens the assistant when it is called. */
    var number: String get() = prefs.getString("number", null) ?: com.cahangir.asistan.core.Motion.NUMBER; set(v) = prefs.edit().putString("number", v).apply()
    /** The long opening: 0 once a day, 1 every time, 2 never. */
    var opening get() = prefs.getInt("opening", 0); set(v) = prefs.edit().putInt("opening", v).apply()
    var openedOn get() = prefs.getLong("openedOn", 0); set(v) = prefs.edit().putLong("openedOn", v).apply()
    var studyMinutes get() = prefs.getInt("studyMinutes", 45); set(v) = prefs.edit().putInt("studyMinutes", v).apply()
    /** The file that opens with the study mode: address and name. */
    var studyFile: Pair<String, String>? get() = prefs.getString("studyFile", null)?.split('\n', limit = 2)?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
        set(v) = prefs.edit().putString("studyFile", v?.let { "${it.first}\n${it.second}" }).apply()
    /** What the phone was set to before we made it quiet; -1 when it is not us who made it quiet. */
    var quietBefore get() = prefs.getInt("quietBefore", -1); set(v) = prefs.edit().putInt("quietBefore", v).apply()
    var wakeAt get() = prefs.getString("wakeAt", null); set(v) = prefs.edit().putString("wakeAt", v).apply()
    /** Set by "gecən xeyrə": the next opening says good morning. */
    var slept get() = prefs.getBoolean("slept", false); set(v) = prefs.edit().putBoolean("slept", v).apply()
    /** YouTube: what the user wrote, the channel's id, its name, and the views seen last time. */
    var channel: String? get() = prefs.getString("channel", null); set(v) = prefs.edit().putString("channel", v).apply()
    var views: String? get() = prefs.getString("views", null); set(v) = prefs.edit().putString("views", v).apply()
    /** WhatsApp messages are sent without a touch in WhatsApp. Off until the user turns it on. */
    var selfSend get() = prefs.getBoolean("selfSend", false); set(v) = prefs.edit().putBoolean("selfSend", v).apply()
    /** The app each person is written to, once one was named. */
    fun way(name: String): String = prefs.getString("way " + com.cahangir.asistan.core.Az.fold(name), "").orEmpty()
    fun way(name: String, w: String) = prefs.edit().putString("way " + com.cahangir.asistan.core.Az.fold(name), w).apply()
    var pc: String? get() = prefs.getString("pc", null); set(v) = prefs.edit().putString("pc", v).apply()

    fun facts(): List<Fact> = list("facts") { Fact(it.getString("text"), it.getLong("at"), it.optBoolean("self")) }
    fun facts(all: List<Fact>) = save("facts", all.takeLast(500)) { JSONObject().put("text", it.text).put("at", it.at).put("self", it.self) }
    fun phrases(): List<Phrase> = list("phrases") { o -> Phrase(o.getString("said"), o.getJSONArray("steps").let { a -> (0 until a.length()).map(a::getString) }) }
    fun phrases(all: List<Phrase>) = save("phrases", all) { JSONObject().put("said", it.said).put("steps", JSONArray(it.steps)) }

    private fun <T> list(key: String, make: (JSONObject) -> T): List<T> = try { val a = JSONArray(prefs.getString(key, "[]")); (0 until a.length()).map { make(a.getJSONObject(it)) } } catch (_: Exception) { emptyList() }
    private fun <T> save(key: String, all: List<T>, make: (T) -> JSONObject) { prefs.edit().putString(key, JSONArray(all.map(make)).toString()).commit() }

    val owner = "Nurəli"

    fun names(): List<Name> = try {
        val a = JSONArray(prefs.getString("names", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i); val k = o.getJSONArray("keys")
            Name(o.getString("label"), (0 until k.length()).map { k.getString(it) }.toSet(), Person(o.getLong("id"), o.getString("name"), o.getString("number")))
        }
    } catch (_: Exception) { emptyList() }

    fun remember(said: String, person: Person) {
        val keys = People.keys(said)
        if (keys.isEmpty()) return
        save(names().filter { n -> n.keys.none { it in keys } } + Name(People.label(said), keys, person))
    }

    fun forget(name: Name) = save(names().filter { it.label != name.label })
    fun map(): Map<String, Person> = names().flatMap { n -> n.keys.map { it to n.person } }.toMap()

    private fun save(all: List<Name>): Boolean = prefs.edit().putString("names", JSONArray(all.map { n ->
        JSONObject().put("label", n.label).put("keys", JSONArray(n.keys.toList())).put("id", n.person.id).put("name", n.person.name).put("number", n.person.number)
    }).toString()).commit()
}
