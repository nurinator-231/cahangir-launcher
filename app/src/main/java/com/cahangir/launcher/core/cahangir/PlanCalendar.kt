package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.util.Calendar
import java.util.TimeZone

/*
 * Pure rules behind the Plan page's calendar (month grid on top, agenda by day below). Unit-tested (PlanCalendarTest).
 * Days are local midnights in [zone]; DST days are 23 or 25 hours long, so days are always stepped with Calendar,
 * never by adding 24 h.
 */
object PlanCalendar {
    /** Local midnight of the day that contains [ms]. */
    fun dayStart(ms: Long, zone: TimeZone = TimeZone.getDefault()): Long = cal(ms, zone).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun addDays(dayMs: Long, n: Int, zone: TimeZone = TimeZone.getDefault()): Long = dayStart(cal(dayMs, zone).apply { add(Calendar.DAY_OF_MONTH, n) }.timeInMillis, zone)

    /** First day (local midnight) of the month containing [ms], moved by [shift] months. */
    fun monthStart(ms: Long, shift: Int = 0, zone: TimeZone = TimeZone.getDefault()): Long = dayStart(cal(ms, zone).apply {
        set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, shift)
    }.timeInMillis, zone)

    /**
     * The grid shown for a month: whole weeks starting on [firstDayOfWeek] (Calendar.SUNDAY … SATURDAY), from the week of
     * the 1st to the week of the last day, plus whole weeks of the next month until there are 6 rows (as Teams shows:
     * the next month continues on a carved, quieter plane).
     */
    fun monthGrid(monthMs: Long, firstDayOfWeek: Int, zone: TimeZone = TimeZone.getDefault()): List<Long> {
        val first = monthStart(monthMs, 0, zone)
        val wd = cal(first, zone).get(Calendar.DAY_OF_WEEK)
        val lead = (wd - firstDayOfWeek + 7) % 7
        val start = addDays(first, -lead, zone)
        return List(42) { addDays(start, it, zone) }
    }

    /** The week row (7 days) that contains [dayMs]: what the collapsed calendar shows. */
    fun weekOf(dayMs: Long, firstDayOfWeek: Int, zone: TimeZone = TimeZone.getDefault()): List<Long> {
        val d = dayStart(dayMs, zone)
        val lead = (cal(d, zone).get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7
        val start = addDays(d, -lead, zone)
        return List(7) { addDays(start, it, zone) }
    }

    fun sameMonth(a: Long, b: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        val x = cal(a, zone); val y = cal(b, zone)
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.MONTH) == y.get(Calendar.MONTH)
    }

    /** A deadline given only as a day is stored as 23:59 that day (planner.js isDayOnly): show the day, not "23:59". */
    fun isDayOnly(ms: Long, zone: TimeZone = TimeZone.getDefault()): Boolean = cal(ms, zone).let {
        it.get(Calendar.HOUR_OF_DAY) == 23 && it.get(Calendar.MINUTE) == 59
    }

    /** Minute of the local day (0..1439). */
    fun minuteOfDay(ms: Long, zone: TimeZone = TimeZone.getDefault()): Int = cal(ms, zone).let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    fun dayOfMonth(dayMs: Long, zone: TimeZone = TimeZone.getDefault()): Int = cal(dayMs, zone).get(Calendar.DAY_OF_MONTH)

    /** Relative label for an agenda day header: 0 = today, 1 = tomorrow, -1 = yesterday, null = use the weekday name. */
    fun relative(dayMs: Long, todayMs: Long, zone: TimeZone = TimeZone.getDefault()): Int? = when (dayStart(dayMs, zone)) {
        dayStart(todayMs, zone) -> 0
        addDays(dayStart(todayMs, zone), 1, zone) -> 1
        addDays(dayStart(todayMs, zone), -1, zone) -> -1
        else -> null
    }

    /** What a day holds, as markers under its number: fixed events, planned sessions, open deadlines, reminders. */
    data class Marks(val events: Int = 0, val sessions: Int = 0, val deadlines: Int = 0, val reminders: Int = 0) {
        val any: Boolean get() = events + sessions + deadlines + reminders > 0
        /** At most three dots, most important kinds first. */
        fun dots(): List<Kind> = buildList {
            if (deadlines > 0) add(Kind.DEADLINE)
            if (events > 0) add(Kind.EVENT)
            if (sessions > 0) add(Kind.SESSION)
            if (reminders > 0) add(Kind.REMINDER)
        }.take(3)
    }

    enum class Kind { EVENT, SESSION, DEADLINE, REMINDER }

    fun kindOf(item: JsonObject): Kind? = when (item.str("type")) {
        "event" -> Kind.EVENT
        "block" -> Kind.SESSION
        "deadline" -> Kind.DEADLINE
        "reminder" -> Kind.REMINDER
        else -> null
    }

    /** Marks of one planner.js dayAgenda result. Done sessions and done deadlines no longer count as something to do. */
    fun marks(agenda: JsonObject?): Marks {
        val items = (agenda?.get("items") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        var e = 0; var s = 0; var d = 0; var r = 0
        for (i in items) when (kindOf(i)) {
            Kind.EVENT -> e++
            Kind.SESSION -> if (i.str("status") != "done") s++
            Kind.DEADLINE -> if (!i.flag("done")) d++
            Kind.REMINDER -> r++
            null -> {}
        }
        return Marks(e, s, d, r)
    }

    /**
     * Lanes for the Day view: items that overlap in time sit side by side. Returns, per item index, (lane, lanes in its
     * overlap group). Zero-length items (deadlines, reminders) get a short visible height and are laid out the same way.
     */
    fun lanes(ranges: List<Pair<Long, Long>>, minLengthMs: Long = 20 * 60_000L): List<Pair<Int, Int>> {
        val order = ranges.indices.sortedWith(compareBy({ ranges[it].first }, { -ranges[it].second }))
        val lane = IntArray(ranges.size); val group = IntArray(ranges.size)
        val laneEnds = ArrayList<Long>()
        var groupMembers = ArrayList<Int>(); var groupEnd = Long.MIN_VALUE; var groupLanes = 0
        fun close() { for (m in groupMembers) group[m] = groupLanes; groupMembers = ArrayList(); laneEnds.clear(); groupLanes = 0 }
        for (i in order) {
            val start = ranges[i].first; val end = maxOf(ranges[i].second, start + minLengthMs)
            if (start >= groupEnd) close()
            var l = laneEnds.indexOfFirst { it <= start }
            if (l < 0) { l = laneEnds.size; laneEnds.add(end) } else laneEnds[l] = end
            lane[i] = l; groupMembers.add(i); groupLanes = maxOf(groupLanes, laneEnds.size)
            groupEnd = maxOf(groupEnd, end)
        }
        close()
        return ranges.indices.map { lane[it] to maxOf(1, group[it]) }
    }

    private fun cal(ms: Long, zone: TimeZone) = Calendar.getInstance(zone).apply { timeInMillis = ms }
}
