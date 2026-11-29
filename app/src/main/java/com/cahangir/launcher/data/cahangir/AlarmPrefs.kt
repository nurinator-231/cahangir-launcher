package com.cahangir.launcher.data.cahangir

import android.content.Context
import com.cahangir.launcher.core.cahangir.AlarmSettings
import com.cahangir.launcher.core.cahangir.QuietHours
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.core.cahangir.RingQueue
import com.cahangir.launcher.core.cahangir.Ringing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * This phone's alarm presentation: global settings, per-reminder style and the alarms currently ringing.
 * SharedPreferences (not DataStore) because alarm receivers and the ringing service need synchronous reads.
 * Nothing here is synced: the reminder itself (server data) stays the source of truth for what and when.
 */
class AlarmPrefs private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cahangir_alarms", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AlarmSettings> = _settings.asStateFlow()
    private val _styles = MutableStateFlow(readStyles())
    val styles: StateFlow<Map<String, ReminderStyle>> = _styles.asStateFlow()

    private fun readSettings() = AlarmSettings(
        defaultAlarm = prefs.getBoolean("default_alarm", true),
        snoozeMinutes = prefs.getInt("snooze", 10),
        vibrate = prefs.getBoolean("vibrate", true),
        soundUri = prefs.getString("sound", null),
        autoSilenceMinutes = prefs.getInt("auto_silence", 0),
        quietHours = if (prefs.getBoolean("quiet", false)) QuietHours(prefs.getInt("quiet_start", 22 * 60), prefs.getInt("quiet_end", 7 * 60)) else null,
    ).sanitized()

    fun updateSettings(transform: (AlarmSettings) -> AlarmSettings) {
        val s = transform(_settings.value).sanitized()
        prefs.edit()
            .putBoolean("default_alarm", s.defaultAlarm).putInt("snooze", s.snoozeMinutes).putBoolean("vibrate", s.vibrate)
            .putString("sound", s.soundUri).putInt("auto_silence", s.autoSilenceMinutes)
            .putBoolean("quiet", s.quietHours != null)
            .apply { s.quietHours?.let { putInt("quiet_start", it.startMinute).putInt("quiet_end", it.endMinute) } }
            .apply()
        _settings.value = s
    }

    private fun readStyles(): Map<String, ReminderStyle> = prefs.all.mapNotNull { (k, v) ->
        if (!k.startsWith(STYLE)) null else runCatching { k.removePrefix(STYLE) to ReminderStyle.valueOf(v as String) }.getOrNull()
    }.toMap()

    fun style(reminderId: String): ReminderStyle = _styles.value[reminderId] ?: ReminderStyle.DEFAULT

    fun setStyle(reminderId: String, style: ReminderStyle) {
        if (style == ReminderStyle.DEFAULT) prefs.edit().remove(STYLE + reminderId).apply() else prefs.edit().putString(STYLE + reminderId, style.name).apply()
        _styles.value = if (style == ReminderStyle.DEFAULT) _styles.value - reminderId else _styles.value + (reminderId to style)
    }

    /** Forget styles of reminders that no longer exist (keeps the file small). */
    fun pruneStyles(existing: Set<String>) {
        val gone = _styles.value.keys - existing
        if (gone.isEmpty()) return
        prefs.edit().apply { gone.forEach { remove(STYLE + it) } }.apply()
        _styles.value = _styles.value - gone
    }

    /** The ringing queue survives process death, so a restarted service keeps ringing. */
    fun ringing(): RingQueue = runCatching {
        val arr = JSONArray(prefs.getString("ringing", "[]"))
        RingQueue((0 until arr.length()).map { i -> arr.getJSONObject(i).let { Ringing(it.getString("id"), it.optString("text"), it.optLong("since")) } })
    }.getOrDefault(RingQueue())

    fun saveRinging(q: RingQueue) {
        val arr = JSONArray().apply { q.items.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("since", it.since)) } }
        prefs.edit().putString("ringing", arr.toString()).commit() // commit: must be on disk before the process may die
    }

    companion object {
        private const val STYLE = "style."
        @Volatile private var instance: AlarmPrefs? = null
        fun get(context: Context): AlarmPrefs = instance ?: synchronized(this) { instance ?: AlarmPrefs(context).also { instance = it } }
    }
}
