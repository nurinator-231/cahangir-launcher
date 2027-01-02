package com.cahangir.asistan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Something set to happen later. [at]: ms since 1970. */
data class Plan(val id: Int, val kind: Kind, val at: Long, val who: String = "", val number: String = "", val text: String = "", /** Name of the [com.cahangir.asistan.core.Way]. */ val way: String = "", /** Set when Telegram itself will send it. */ val mark: String = "", /** Days of the week it comes again on. */ val every: String = "") {
    enum class Kind { /** Send [text] to [who]. */ MESSAGE, REMIND, /** The quiet time ends. */ STUDY, NIGHT, /** Tell when [who] writes; [at] is when to remind that they have not. */ WAIT }
}

/**
 * The list of what is to come, kept on the phone, one exact alarm for each. Nothing runs until Android rings; between alarms it
 * costs no battery. [take] removes a plan as it hands it out, so nothing can be sent twice.
 */
object Plans {
    private fun prefs(c: Context) = c.getSharedPreferences("plans", Context.MODE_PRIVATE)

    fun all(c: Context) = list(c, "all")

    @Synchronized private fun list(c: Context, key: String): List<Plan> = try {
        val a = JSONArray(prefs(c).getString(key, "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Plan(it.getInt("id"), Plan.Kind.valueOf(it.getString("kind")), it.getLong("at"), it.optString("who"), it.optString("number"), it.optString("text"), it.optString("way"), it.optString("mark"), it.optString("every")) } }.sortedBy { it.at }
    } catch (_: Exception) { emptyList() }

    private fun save(c: Context, all: List<Plan>, key: String = "all") = prefs(c).edit().putString(key, JSONArray(all.map {
        JSONObject().put("id", it.id).put("kind", it.kind.name).put("at", it.at).put("who", it.who).put("number", it.number).put("text", it.text).put("way", it.way).put("mark", it.mark).put("every", it.every)
    }).toString()).commit()

    @Synchronized fun add(c: Context, kind: Plan.Kind, at: Long, who: String = "", number: String = "", text: String = "", way: String = "", mark: String = "", every: String = ""): Plan {
        val id = prefs(c).getInt("next", 1)
        prefs(c).edit().putInt("next", id + 1).commit()
        val p = Plan(id, kind, at, who, number, text, way, mark, every)
        save(c, all(c) + p); ring(c, p)
        return p
    }

    @Synchronized fun take(c: Context, id: Int): Plan? {
        val all = all(c); val p = all.firstOrNull { it.id == id } ?: return null
        return if (save(c, all - p)) { c.getSystemService(AlarmManager::class.java).cancel(bell(c, id)); p } else null
    }

    /** Messages whose minute has come but that need a touch: kept for a day, until [settle]. */
    fun due(c: Context) = list(c, "due").filter { System.currentTimeMillis() - it.at < 24 * 3_600_000L }
    @Synchronized fun owe(c: Context, p: Plan) { save(c, due(c).filter { it.id != p.id } + p, "due") }
    @Synchronized fun settle(c: Context, id: Int) { save(c, due(c).filter { it.id != id }, "due") }

    fun drop(c: Context, kind: Plan.Kind) = all(c).filter { it.kind == kind }.forEach { take(c, it.id) }
    fun waiting(c: Context) = all(c).filter { it.kind == Plan.Kind.WAIT }

    private fun bell(c: Context, id: Int) = PendingIntent.getBroadcast(c, id, Intent(c, Bell::class.java).setAction(Bell.RING).setData(Uri.parse("plan:$id")), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Exact also while the phone sleeps. */
    fun ring(c: Context, p: Plan) {
        val am = c.getSystemService(AlarmManager::class.java)
        try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.at, bell(c, p.id)) } catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.at, bell(c, p.id)) }
    }
}
