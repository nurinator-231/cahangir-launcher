package com.cahangir.launcher.core.cahangir

/**
 * Persistent-alarm rules (Part 16). Pure and unit-tested; the Android side lives in
 * `data/cahangir/AlarmService`, `AlarmPrefs` and `ReminderAlarms`.
 *
 * The reminder (server-synced) stays the single source of truth for WHAT and WHEN. HOW this phone
 * presents it (ringing alarm or notification) is a per-device choice kept locally, because each device
 * the user owns may want a different style.
 */
enum class ReminderStyle { DEFAULT, ALARM, NOTIFICATION }

/** Minutes of the day [startMinute, endMinute); may span midnight (22:00 → 07:00). Equal = empty. */
data class QuietHours(val startMinute: Int, val endMinute: Int) {
    fun contains(minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }
}

data class AlarmSettings(
    /** What reminders left on "Default" do: ring as an alarm (true) or only notify. */
    val defaultAlarm: Boolean = true,
    val snoozeMinutes: Int = 10,
    val vibrate: Boolean = true,
    /** A content:// alarm sound chosen by the user; null = the phone's default alarm sound. */
    val soundUri: String? = null,
    /** Stop ringing after this many minutes (0 = never: rings until Stop, as requested). */
    val autoSilenceMinutes: Int = 0,
    /** Only "Default" reminders become plain notifications inside quiet hours; explicit Alarm ones still ring. */
    val quietHours: QuietHours? = null,
) {
    fun sanitized(): AlarmSettings = copy(
        snoozeMinutes = snoozeMinutes.takeIf { it in AlarmPolicy.SNOOZE_CHOICES } ?: 10,
        autoSilenceMinutes = autoSilenceMinutes.takeIf { it in AlarmPolicy.AUTO_SILENCE_CHOICES } ?: 0,
        quietHours = quietHours?.takeIf { it.startMinute in 0 until 1440 && it.endMinute in 0 until 1440 && it.startMinute != it.endMinute },
    )
}

object AlarmPolicy {
    val SNOOZE_CHOICES = listOf(5, 10, 15, 30, 60)
    val AUTO_SILENCE_CHOICES = listOf(0, 5, 10, 30)

    /**
     * Whether a due reminder rings as an alarm. A per-reminder choice always wins; a global setting
     * (default style, quiet hours) only decides for reminders left on Default. Missed reminders (the
     * phone was off or the alarm came late beyond the grace period) are never rung, only notified.
     */
    fun ringsAsAlarm(style: ReminderStyle, settings: AlarmSettings, minuteOfDay: Int, missed: Boolean): Boolean = when {
        missed -> false
        style == ReminderStyle.ALARM -> true
        style == ReminderStyle.NOTIFICATION -> false
        else -> settings.defaultAlarm && settings.quietHours?.contains(minuteOfDay) != true
    }

    /**
     * The next alarm is armed with AlarmManager.setAlarmClock (exact, Doze-proof, shown as the phone's
     * next alarm) only when it will ring and exact alarms are allowed; otherwise the existing
     * exact-while-idle or inexact path is used.
     */
    fun useAlarmClock(nextRings: Boolean, canExact: Boolean): Boolean = nextRings && canExact
}

data class Ringing(val id: String, val text: String, val since: Long)

/** The alarms currently ringing, oldest first. Adding twice never duplicates (repeated triggers). */
data class RingQueue(val items: List<Ringing> = emptyList()) {
    val current: Ringing? get() = items.firstOrNull()
    val isEmpty: Boolean get() = items.isEmpty()
    fun add(r: Ringing): RingQueue = if (items.any { it.id == r.id }) this else RingQueue(items + r)
    fun remove(id: String): RingQueue = RingQueue(items.filterNot { it.id == id })
    /** Drops alarms whose reminder was completed, deleted or moved to another device meanwhile. */
    fun retain(active: Set<String>): RingQueue = RingQueue(items.filter { it.id in active })
}
