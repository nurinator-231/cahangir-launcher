package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WeekResetTest {
    private val zone = ZoneId.of("Asia/Baku")
    private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val weekly = "{\"type\":\"weekly\"}"
    private val lesson = jsonObjectOf("id" to "les", "title" to "Fizika", "start_at" to at(1, 9), "end_at" to at(1, 10, 20), "recurrence" to weekly, "source" to Timetable.SOURCE)
    private val gym = jsonObjectOf("id" to "gym", "title" to "İdman", "start_at" to at(2, 18), "end_at" to at(2, 19), "recurrence" to weekly, "source" to "launcher")
    private val meeting = jsonObjectOf("id" to "met", "title" to "Görüş", "start_at" to at(24, 12), "end_at" to at(24, 13), "source" to "import")
    private val nextWeek = meeting.with("id" to "met2", "start_at" to at(28, 0), "end_at" to at(28, 1))
    private val blocks = listOf(
        jsonObjectOf("id" to "b1", "task_id" to "t1", "start_at" to at(22, 15), "end_at" to at(22, 16), "status" to "confirmed"),
        jsonObjectOf("id" to "b2", "task_id" to "t1", "start_at" to at(21, 15), "end_at" to at(21, 16), "status" to "done"))
    private val tasks = listOf(
        jsonObjectOf("id" to "t1", "title" to "Hesabat", "deadline" to at(27, 23, 59), "status" to "todo"),
        jsonObjectOf("id" to "t2", "title" to "Bitib", "deadline" to at(23, 12), "status" to "done"),
        jsonObjectOf("id" to "t3", "title" to "Tarixsiz", "status" to "todo"))
    private val reminders = listOf(
        jsonObjectOf("id" to "r1", "text" to "Kitab", "due" to at(25, 9), "done" to 0),
        jsonObjectOf("id" to "r2", "text" to "Su", "due" to at(25, 10), "done" to 0, "repeat" to "{\"type\":\"daily\"}"))
    private fun week(day: Long = at(24, 15), events: List<kotlinx.serialization.json.JsonObject> = listOf(lesson, gym, meeting, nextWeek)) =
        WeekReset.contents(day, events, blocks, tasks, reminders, zone)

    @Test fun aWeekIsMondayToSunday() {
        assertEquals(at(21, 0) to at(28, 0), WeekReset.weekOf(at(21, 0), zone))
        assertEquals(at(21, 0) to at(28, 0), WeekReset.weekOf(at(27, 23, 59), zone))
    }

    @Test fun holdsWhatIsOpenThisWeekAndNothingElse() {
        val w = week()
        fun ids(p: WeekReset.Part) = w.items.getValue(p).map { it.id }
        assertEquals(listOf("b1"), ids(WeekReset.Part.SESSIONS)) // the finished one stays
        assertEquals("Hesabat", w.items.getValue(WeekReset.Part.SESSIONS).single().title)
        assertEquals(listOf("gym", "met"), ids(WeekReset.Part.EVENTS))
        assertEquals(listOf("t1"), ids(WeekReset.Part.TASKS))
        assertEquals(listOf("r1"), ids(WeekReset.Part.REMINDERS)) // the daily one stays
        assertEquals(listOf("les"), ids(WeekReset.Part.LESSONS))
        // Lessons are only cleared when asked for.
        assertEquals(5, w.of(w.present.filter { it.onByDefault }).size)
        assertTrue(WeekReset.contents(at(8, 0), emptyList(), emptyList(), emptyList(), emptyList(), zone).isEmpty)
    }

    @Test fun aRepeatingEventSkipsOnlyThisWeekAndComesBackWhereItWas() {
        // This week's training was moved from Wednesday 18:00 to 20:00.
        val moved = gym.with("exceptions" to ItemAlerts.withMoved(ItemAlerts.Exceptions(), at(23, 18), at(23, 20), at(23, 21)).toJson())
        val item = week(events = listOf(moved)).items.getValue(WeekReset.Part.EVENTS).single()
        assertEquals(at(23, 20), item.start); assertEquals(at(23, 18), item.scheduled)
        val exc = ItemAlerts.exceptions(moved)
        val before = WeekReset.before(exc, listOf(item.scheduled!!))
        val cleared = moved.with("exceptions" to ItemAlerts.withCancelled(exc, item.scheduled!!).toJson())
        assertEquals(listOf(at(16, 18), at(30, 18)), ItemAlerts.eventStarts(cleared, at(14, 0), at(31, 23), zone))
        val back = cleared.with("exceptions" to WeekReset.unskip(ItemAlerts.exceptions(cleared), before).toJson())
        assertEquals(listOf(at(16, 18), at(23, 20), at(30, 18)), ItemAlerts.eventStarts(back, at(14, 0), at(31, 23), zone))
    }

    @Test fun undoSurvivesAsText() {
        val u = WeekReset.Undo(at(21, 0), 3, listOf("events" to meeting, "tasks" to tasks[0]),
            mapOf("gym" to ItemAlerts.Exceptions(setOf(at(23, 18)), listOf(ItemAlerts.Moved(at(23, 18), at(23, 20), at(23, 21))))),
            mapOf("events:met" to "15|ALARM"), mapOf("r1" to "ALARM"), mapOf("t1" to at(24, 9)))
        assertEquals(u, WeekReset.Undo.decode(u.encode()))
        assertEquals(null, WeekReset.Undo.decode("nonsense"))
        assertFalse(WeekReset.Part.LESSONS.onByDefault)
    }
}
