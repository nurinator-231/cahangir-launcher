package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The Plan page's calendar rules: month grid, week row, day stepping across DST, markers, timeline lanes. */
class PlanCalendarTest {
    private val baku = TimeZone.getTimeZone("Asia/Baku")
    private val berlin = TimeZone.getTimeZone("Europe/Berlin") // has DST
    private fun day(y: Int, m: Int, d: Int, z: TimeZone = baku) = Calendar.getInstance(z).apply { clear(); set(y, m - 1, d) }.timeInMillis
    private fun dow(ms: Long, z: TimeZone = baku) = Calendar.getInstance(z).apply { timeInMillis = ms }.get(Calendar.DAY_OF_WEEK)

    @Test fun aDeadlineGivenOnlyAsADayIsRecognised() {
        val d = day(2026, 12, 15)
        assertTrue(PlanCalendar.isDayOnly(d + (23 * 60 + 59) * 60_000L, baku))
        assertFalse(PlanCalendar.isDayOnly(d + 18 * 3_600_000L, baku))
        assertEquals(16 * 60 + 30, PlanCalendar.minuteOfDay(d + (16 * 60 + 30) * 60_000L, baku))
    }

    @Test fun monthGridStartsOnTheChosenWeekdayAndShowsSixWeeks() {
        val dec = day(2026, 12, 12)
        val sun = PlanCalendar.monthGrid(dec, Calendar.SUNDAY, baku)
        assertEquals(42, sun.size)
        assertEquals(day(2026, 11, 29), sun.first()) // 1 Dec 2026 is a Tuesday
        assertEquals(Calendar.SUNDAY, dow(sun.first()))
        assertTrue(day(2026, 12, 31) in sun)
        val mon = PlanCalendar.monthGrid(dec, Calendar.MONDAY, baku)
        assertEquals(day(2026, 11, 30), mon.first())
        assertEquals(Calendar.MONDAY, dow(mon.first()))
        assertEquals(sun.size, sun.toSet().size) // every day once
    }

    @Test fun daysAreLocalMidnightsEvenAcrossDaylightSaving() {
        // 29 March 2026: Berlin moves the clock forward (a 23-hour day).
        val before = day(2026, 3, 28, berlin)
        val after = PlanCalendar.addDays(before, 2, berlin)
        assertEquals(day(2026, 3, 30, berlin), after)
        val grid = PlanCalendar.monthGrid(day(2026, 3, 15, berlin), Calendar.MONDAY, berlin)
        for (d in grid) assertEquals(d, PlanCalendar.dayStart(d, berlin))
        assertEquals(42, grid.toSet().size)
    }

    @Test fun weekRowAndRelativeLabels() {
        val sat = day(2026, 12, 12)
        val week = PlanCalendar.weekOf(sat, Calendar.SUNDAY, baku)
        assertEquals(day(2026, 12, 6), week.first()); assertEquals(sat, week.last())
        assertEquals(0, PlanCalendar.relative(sat + 5 * 3_600_000L, sat, baku))
        assertEquals(1, PlanCalendar.relative(day(2026, 12, 13), sat, baku))
        assertEquals(-1, PlanCalendar.relative(day(2026, 12, 11), sat, baku))
        assertNull(PlanCalendar.relative(day(2026, 12, 20), sat, baku))
        assertEquals(day(2027, 1, 1), PlanCalendar.monthStart(sat, 1, baku))
        assertTrue(PlanCalendar.sameMonth(day(2026, 12, 1), day(2026, 12, 31), baku))
        assertFalse(PlanCalendar.sameMonth(day(2026, 12, 31), day(2027, 1, 1), baku))
    }

    @Test fun marksCountWhatIsStillToDo() {
        val agenda = CahangirJson.parseToJsonElement("""{"items":[
            {"type":"event","id":"e"},{"type":"block","id":"b1","status":"confirmed"},{"type":"block","id":"b2","status":"done"},
            {"type":"deadline","id":"d1","done":false},{"type":"deadline","id":"d2","done":true},{"type":"reminder","id":"r"}]}""") as JsonObject
        val m = PlanCalendar.marks(agenda)
        assertEquals(PlanCalendar.Marks(events = 1, sessions = 1, deadlines = 1, reminders = 1), m)
        assertEquals(listOf(PlanCalendar.Kind.DEADLINE, PlanCalendar.Kind.EVENT, PlanCalendar.Kind.SESSION), m.dots()) // at most three
        assertFalse(PlanCalendar.marks(null).any)
    }

    @Test fun overlappingItemsSitSideBySide() {
        val h = 3_600_000L
        val lanes = PlanCalendar.lanes(listOf(9 * h to 10 * h + h / 2, 11 * h to 12 * h + h / 2, 11 * h + h / 2 to 12 * h, 14 * h to 14 * h))
        assertEquals(0 to 1, lanes[0])            // alone
        assertEquals(0 to 2, lanes[1]); assertEquals(1 to 2, lanes[2]) // overlap: two lanes
        assertEquals(0 to 1, lanes[3])            // a deadline (zero length) still gets a place
    }
}
