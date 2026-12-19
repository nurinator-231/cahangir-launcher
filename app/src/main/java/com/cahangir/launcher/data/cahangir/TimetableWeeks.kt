package com.cahangir.launcher.data.cahangir

import android.content.Context
import com.cahangir.launcher.core.cahangir.Timetable
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Which weeks are "üst" (upper) and which are "alt" (lower) in the university's two-week cycle: one Monday of an upper
 * week, kept on this phone. Out of the box it is Monday 21 December 2026 (the user said 21–25 December is an upper week);
 * a dated lesson in a "Paste from Claude" list with "üst həftə" or "alt həftə" sets it again.
 */
object TimetableWeeks {
    private const val FILE = "cahangir_timetable"
    private const val KEY = "upper_monday"
    val DEFAULT_UPPER_MONDAY: LocalDate = LocalDate.of(2026, 12, 21)

    fun upperMonday(context: Context): LocalDate =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getLong(KEY, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE }?.let(LocalDate::ofEpochDay) ?: DEFAULT_UPPER_MONDAY

    /** [date] is in an upper week ([upper]) or a lower one. */
    fun learnFrom(context: Context, date: LocalDate, upper: Boolean) {
        val monday = date.with(DayOfWeek.MONDAY).let { if (upper) it else it.plusDays(7) }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putLong(KEY, monday.toEpochDay()).apply()
    }

    /** Whether the week of [date] is an upper week. */
    fun isUpper(context: Context, date: LocalDate): Boolean = Timetable.isUpperWeek(date.with(DayOfWeek.MONDAY), upperMonday(context))
}
