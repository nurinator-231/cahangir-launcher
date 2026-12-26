package com.cahangir.launcher.core.cahangir

/**
 * Persistent-alarm rules (Part 16). Pure and unit-tested; the Android side lives in
 * `data/cahangir/AlarmService`, `AlarmPrefs` and `ReminderAlarms`.
 *
 * The reminder (server-synced) stays the single source of truth for WHAT and WHEN. HOW this phone
 * presents it (ringing alarm or notification) is a per-device choice kept locally, because each device
 * the user owns may want a different style.
 */
enum class ReminderStyle {
    /** As its kind (Alarms page, [ItemAlerts.Kind]). */
    DEFAULT,
    /** Rings until Stop or Snooze. */
    ALARM,
    /** Shown as "Silent": only a quiet notification. */
    NOTIFICATION,
    /** Cahangir says it once; the notification stays. */
    VOICE,
}

/** Minutes of the day [startMinute, endMinute); may span midnight (22:00 → 07:00). Equal = empty. */
data class QuietHours(val startMinute: Int, val endMinute: Int) {
    fun contains(minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }
}

data class AlarmSettings(
    val snoozeMinutes: Int = 10,
    val vibrate: Boolean = true,
    /** A content:// alarm sound chosen by the user; null = the phone's default alarm sound. */
    val soundUri: String? = null,
    /** Stop ringing after this many minutes (0 = never: rings until Stop, as requested). */
    val autoSilenceMinutes: Int = 0,
    /** Nothing is said aloud inside quiet hours (only the notification comes); alarms still ring. */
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

    enum class Presentation { RING, SPEAK, QUIET }

    /**
     * How a due item is presented. An alarm always rings, also in quiet hours (it is only there to wake the user or
     * because the user asked for it). Voice keeps quiet inside quiet hours. Missed ones (the phone was off or the alarm
     * came too late) are never rung or said, only shown.
     */
    fun present(style: ReminderStyle, settings: AlarmSettings, minuteOfDay: Int, missed: Boolean): Presentation = when {
        missed -> Presentation.QUIET
        style == ReminderStyle.ALARM -> Presentation.RING
        style == ReminderStyle.NOTIFICATION -> Presentation.QUIET
        settings.quietHours?.contains(minuteOfDay) == true -> Presentation.QUIET
        else -> Presentation.SPEAK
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
