package com.cahangir.launcher.data.cahangir

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.util.Log
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.core.cahangir.AlarmPolicy
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.core.cahangir.SpokenAlert
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.Date

/**
 * This phone's alert choices for calendar items (see [ItemAlerts]): a default per kind, per-item overrides, which
 * alerts already fired and which are snoozed. Local only (like [AlarmPrefs]); SharedPreferences for synchronous reads
 * from receivers.
 */
class ItemAlertPrefs private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cahangir_item_alerts", Context.MODE_PRIVATE).also(::toKindSounds)
    private val _defaults = MutableStateFlow(readDefaults())
    val defaults: StateFlow<Map<ItemAlerts.Kind, ItemAlerts.Rule>> = _defaults.asStateFlow()
    private val _overrides = MutableStateFlow(readOverrides())
    /** target ("events:<id>") → rule. */
    val overrides: StateFlow<Map<String, ItemAlerts.Rule>> = _overrides.asStateFlow()

    private val _dayOnlyMinute = MutableStateFlow(readDayOnly())
    /** When a day-only deadline rings that day (minute of the day), or null = it does not ring. */
    val dayOnlyMinute: StateFlow<Int?> = _dayOnlyMinute.asStateFlow()
    private val _remindAt = MutableStateFlow(decodeMap(prefs.getString(REMIND_AT, null)))
    /** task id → its own "remind me at" moment (local to this phone, like the rest of these choices). */
    val remindAt: StateFlow<Map<String, Long>> = _remindAt.asStateFlow()

    /**
     * Once (2026-12-26): the sounds saved per kind before "alarms only to wake up and to sleep" give way to the new
     * ones. Minutes before and "off" stay as the user set them, and so does every choice made on a single item.
     */
    private fun toKindSounds(p: android.content.SharedPreferences) {
        if (p.getInt(SOUNDS, 1) >= 2) return
        p.edit().apply {
            ItemAlerts.Kind.entries.forEach { k ->
                ItemAlerts.Rule.decode(p.getString(DEFAULT + k.key, null))?.takeIf { it.on }?.let {
                    putString(DEFAULT + k.key, it.copy(style = ItemAlerts.DEFAULTS.getValue(k).style).encode())
                }
            }
            putInt(SOUNDS, 2)
        }.apply()
    }

    private fun readDayOnly(): Int? = prefs.getInt(DAY_ONLY, ItemAlerts.DAY_ONLY_DEFAULT_MINUTE).takeIf { it >= 0 }

    fun setDayOnlyMinute(minute: Int?) {
        prefs.edit().putInt(DAY_ONLY, minute ?: -1).apply()
        _dayOnlyMinute.value = minute
    }

    /** null clears it. Moments long past are dropped on the next change. */
    fun setRemindAt(taskId: String, at: Long?) {
        val now = System.currentTimeMillis()
        val next = (_remindAt.value - taskId).filterValues { now - it < 2 * 86_400_000L } + (if (at != null) mapOf(taskId to at) else emptyMap())
        prefs.edit().putString(REMIND_AT, encodeMap(next)).apply()
        _remindAt.value = next
    }

    private fun readDefaults() = ItemAlerts.Kind.entries.associateWith { k ->
        ItemAlerts.Rule.decode(prefs.getString(DEFAULT + k.key, null)) ?: ItemAlerts.DEFAULTS.getValue(k)
    }

    private fun readOverrides(): Map<String, ItemAlerts.Rule> = prefs.all.mapNotNull { (k, v) ->
        if (!k.startsWith(RULE)) null else ItemAlerts.Rule.decode(v as? String)?.let { k.removePrefix(RULE) to it }
    }.toMap()

    fun setDefault(kind: ItemAlerts.Kind, rule: ItemAlerts.Rule) {
        prefs.edit().putString(DEFAULT + kind.key, rule.encode()).apply()
        _defaults.value = _defaults.value + (kind to rule)
    }

    /** null = follow the kind's default. */
    fun setOverride(target: String, rule: ItemAlerts.Rule?) {
        if (rule == null) prefs.edit().remove(RULE + target).apply() else prefs.edit().putString(RULE + target, rule.encode()).apply()
        _overrides.value = if (rule == null) _overrides.value - target else _overrides.value + (target to rule)
    }

    fun ruleFor(target: String, kind: ItemAlerts.Kind): ItemAlerts.Rule = _overrides.value[target] ?: _defaults.value.getValue(kind)

    /** Overrides of items that no longer exist are forgotten. */
    fun pruneOverrides(existing: Set<String>) {
        val gone = _overrides.value.keys - existing
        if (gone.isEmpty()) return
        prefs.edit().apply { gone.forEach { remove(RULE + it) } }.apply()
        _overrides.value = _overrides.value - gone
    }

    /** key → when it fired. Kept two days (an alert is never due longer than [ItemAlerts.LATE_LIMIT_MS] after its start). */
    fun fired(now: Long): Map<String, Long> = decodeMap(prefs.getString(FIRED, null)).filterValues { now - it < 2 * 86_400_000L }

    fun markFired(keys: Collection<String>, now: Long) {
        if (keys.isEmpty()) return
        prefs.edit().putString(FIRED, encodeMap(fired(now) + keys.associateWith { now })).commit()
    }

    /** key → when to ring again; the text is kept too (the item may have moved meanwhile). */
    fun snoozed(): Map<String, Pair<Long, String>> = decodeMap(prefs.getString(SNOOZED_AT, null)).mapNotNull { (k, at) ->
        k to (at to (decodeText(prefs.getString(SNOOZED_TEXT, null))[k] ?: ""))
    }.toMap()

    fun snooze(key: String, until: Long, text: String) {
        val at = decodeMap(prefs.getString(SNOOZED_AT, null)) + (key to until)
        val texts = decodeText(prefs.getString(SNOOZED_TEXT, null)) + (key to text)
        prefs.edit().putString(SNOOZED_AT, encodeMap(at)).putString(SNOOZED_TEXT, encodeText(texts)).commit()
    }

    fun clearSnooze(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val at = decodeMap(prefs.getString(SNOOZED_AT, null)) - keys.toSet()
        val texts = decodeText(prefs.getString(SNOOZED_TEXT, null)) - keys.toSet()
        prefs.edit().putString(SNOOZED_AT, encodeMap(at)).putString(SNOOZED_TEXT, encodeText(texts)).commit()
    }

    private fun decodeMap(s: String?): Map<String, Long> = runCatching {
        val o = org.json.JSONObject(s ?: "{}"); o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())
    private fun encodeMap(m: Map<String, Long>) = org.json.JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }.toString()
    private fun decodeText(s: String?): Map<String, String> = runCatching {
        val o = org.json.JSONObject(s ?: "{}"); o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())
    private fun encodeText(m: Map<String, String>) = org.json.JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }.toString()

    companion object {
        private const val DEFAULT = "default."
        private const val RULE = "rule."
        private const val SOUNDS = "sounds_version"
        private const val FIRED = "fired"
        private const val SNOOZED_AT = "snoozed_at"
        private const val SNOOZED_TEXT = "snoozed_text"
        private const val DAY_ONLY = "day_only_minute"
        private const val REMIND_AT = "remind_at"
        @Volatile private var instance: ItemAlertPrefs? = null
        fun get(context: Context): ItemAlertPrefs = instance ?: synchronized(this) { instance ?: ItemAlertPrefs(context).also { instance = it } }
    }
}

/**
 * One AlarmManager alarm (separate from the reminders' one) for the next calendar-item alert. When it fires, each due
 * alert rings through [AlarmService] (id "alert:…") or is notified, by the same [AlarmPolicy] as reminders.
 * Re-armed whenever the reminders' alarm is (every data change, sync, boot, clock change), see [ReminderAlarms.reschedule].
 */
object ItemAlarms {
    private const val TAG = "CahangirItemAlarms"
    private const val HORIZON_MS = 8 * 86_400_000L

    private fun firePending(context: Context) = PendingIntent.getBroadcast(
        context, 3, Intent(context, ItemAlertReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun current(context: Context, now: Long): List<ItemAlerts.Alert> {
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        val prefs = ItemAlertPrefs.get(context)
        val (events, blocks, tasks) = repo.alertSources()
        val occ = ItemAlerts.occurrences(events, blocks, tasks, now - ItemAlerts.LATE_LIMIT_MS - 2 * 3_600_000L, now + HORIZON_MS, ZoneId.systemDefault(),
            dayOnlyMinute = prefs.dayOnlyMinute.value, remindAt = prefs.remindAt.value)
        return ItemAlerts.alerts(occ, prefs.overrides.value, prefs.defaults.value)
    }

    /** Off the main thread. */
    fun reschedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        if (repo.isAuthLost()) { am.cancel(firePending(context)); return }
        val now = System.currentTimeMillis()
        val prefs = ItemAlertPrefs.get(context)
        val alerts = current(context, now)
        val next = ItemAlerts.nextTrigger(alerts, prefs.fired(now).keys, prefs.snoozed().values.map { it.first }, now)
        if (next == null) { am.cancel(firePending(context)); return }
        // Only a real alarm shows as the phone's next alarm; with none due at that minute it is a snoozed one, which rings.
        val fired = prefs.fired(now).keys
        val atNext = alerts.filter { it.trigger in (next - ItemAlerts.LATE_LIMIT_MS)..(next + 1000) && it.key !in fired }
        val rings = atNext.isEmpty() || atNext.any { present(context, it.rule.style, next, missed = false) == AlarmPolicy.Presentation.RING }
        try {
            when {
                AlarmPolicy.useAlarmClock(rings, ReminderAlarms.canExact(context)) ->
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(next, openApp(context)), firePending(context))
                ReminderAlarms.canExact(context) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, firePending(context))
                else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, firePending(context))
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, firePending(context))
        }
    }

    /** Fires every due alert (and every snoozed one whose time has come), then re-arms. Off the main thread. */
    fun processDue(context: Context) {
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        if (repo.isAuthLost()) return
        val now = System.currentTimeMillis()
        val prefs = ItemAlertPrefs.get(context)
        val all = current(context, now)
        val due = ItemAlerts.due(all, prefs.fired(now).keys, now)
        val say = ArrayList<String>()
        val dayTasks = ArrayList<String>()
        for (a in due) {
            val missed = ItemAlerts.missed(a, now)
            val o = a.occurrence
            when (present(context, a.rule.style, now, missed)) {
                AlarmPolicy.Presentation.RING -> if (!AlarmService.ring(context, a.key, text(context, a))) ReminderAlarms.postNotification(context, a.key, text(context, a), missed = false)
                AlarmPolicy.Presentation.SPEAK -> {
                    if (o.dayOnly) dayTasks += o.title
                    else say += SpokenAlert.sentence(o.kind, o.title, o.place, ItemAlerts.minutesLeft(a, now))
                    ReminderAlarms.postNotification(context, a.key, text(context, a), missed = false, ReminderAlarms.Tone.SPOKEN)
                }
                AlarmPolicy.Presentation.QUIET -> ReminderAlarms.postNotification(context, a.key, text(context, a), missed,
                    if (missed) ReminderAlarms.Tone.LOUD else ReminderAlarms.Tone.SILENT)
            }
        }
        if (dayTasks.isNotEmpty()) say += SpokenAlert.dayTasks(dayTasks)
        prefs.markFired(due.map { it.key }, now)
        val snoozedDue = prefs.snoozed().filterValues { it.first <= now }
        for ((key, v) in snoozedDue) {
            // Again the way it came the first time (an item changed or gone meanwhile rings: it was asked to come back).
            val style = all.firstOrNull { it.key == key }?.rule?.style ?: ReminderStyle.ALARM
            when (present(context, style, now, missed = now - v.first > ItemAlerts.MISSED_AFTER_MS)) {
                AlarmPolicy.Presentation.RING -> if (!AlarmService.ring(context, key, v.second)) ReminderAlarms.postNotification(context, key, v.second, missed = false)
                AlarmPolicy.Presentation.SPEAK -> {
                    say += SpokenAlert.sentence(ItemAlerts.Kind.REMINDER, v.second.substringBeforeLast(" · "), "", 0)
                    ReminderAlarms.postNotification(context, key, v.second, missed = false, ReminderAlarms.Tone.SPOKEN)
                }
                AlarmPolicy.Presentation.QUIET -> ReminderAlarms.postNotification(context, key, v.second, missed = false)
            }
        }
        VoiceAlerts.say(context, say)
        prefs.clearSnooze(snoozedDue.keys)
        reschedule(context)
    }

    /** Snooze from the ringing screen or the notification: rings again in [minutes]. */
    fun snooze(context: Context, key: String, minutes: Int, text: String?) {
        val t = text ?: AlarmPrefs.get(context).ringing().items.firstOrNull { it.id == key }?.text ?: ""
        ItemAlertPrefs.get(context).snooze(key, System.currentTimeMillis() + minutes * 60_000L, t)
        context.getSystemService(NotificationManager::class.java).cancel(key.hashCode())
        reschedule(context)
    }

    /** "Done": nothing to complete (the item is the user's own); the alert just stops. */
    fun done(context: Context, key: String) {
        ItemAlertPrefs.get(context).clearSnooze(listOf(key))
        context.getSystemService(NotificationManager::class.java).cancel(key.hashCode())
    }

    /** "Fizika · 10:30" (the time the item starts, which may be after the alert). */
    private fun text(context: Context, a: ItemAlerts.Alert): String {
        val time = DateFormat.getTimeFormat(context).format(Date(a.occurrence.start))
        return a.occurrence.title.ifBlank { "…" } + " · " + time
    }

    private fun present(context: Context, style: ReminderStyle, at: Long, missed: Boolean) =
        AlarmPolicy.present(style, AlarmPrefs.get(context).settings.value, minuteOfDay(at), missed)

    private fun minuteOfDay(ms: Long): Int = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 4, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )

    fun cancel(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(firePending(context))

    internal fun log(e: Exception) = Log.e(TAG, "Item alerts failed", e)
}

class ItemAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        (context.applicationContext as CahangirApplication).container.appScopeForJobs.launch {
            try { ItemAlarms.processDue(context) } catch (e: Exception) { ItemAlarms.log(e) } finally { pending.finish() }
        }
    }
}
