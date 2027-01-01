package com.cahangir.asistan

import android.content.Context
import com.cahangir.asistan.core.People
import com.cahangir.asistan.core.Person
import org.json.JSONArray
import org.json.JSONObject

/** What the assistant keeps, only on this phone: who "ana" and "camal" are, and a few choices. */
class Memory(context: Context) {
    data class Name(val label: String, val keys: Set<String>, val person: Person)

    private val prefs = context.getSharedPreferences("memory", Context.MODE_PRIVATE)
    var fullOpening get() = prefs.getBoolean("full", true); set(v) = prefs.edit().putBoolean("full", v).apply()
    var speaks get() = prefs.getBoolean("speaks", true); set(v) = prefs.edit().putBoolean("speaks", v).apply()
    var used get() = prefs.getBoolean("used", false); set(v) = prefs.edit().putBoolean("used", v).apply()
    var contactSaved get() = prefs.getBoolean("contact", false); set(v) = prefs.edit().putBoolean("contact", v).apply()
    /** The newest message already announced on opening, so that it is announced once. */
    var told get() = prefs.getLong("told", 0); set(v) = prefs.edit().putLong("told", v).apply()
    /** On opening: 2 says who wrote, 1 only shows it, 0 neither. */
    var news get() = prefs.getInt("news", 2); set(v) = prefs.edit().putInt("news", v).apply()
    /** "Not needed" was chosen for the notifications. */
    var noInbox get() = prefs.getBoolean("noInbox", false); set(v) = prefs.edit().putBoolean("noInbox", v).apply()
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
