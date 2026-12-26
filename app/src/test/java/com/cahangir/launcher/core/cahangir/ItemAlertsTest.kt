package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ItemAlertsTest {
    private val zone = ZoneId.of("Asia/Baku")
    private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()

    // A weekly event (a lesson typed by hand) first saved on Monday Nov 30, Wednesday 09:00–10:20 (same shape as Timetable.toEvent).
    private val lesson = jsonObjectOf("id" to "evt_1", "title" to "Fizika", "start_at" to at(2, 9), "end_at" to at(2, 10, 20),
        "all_day" to 0, "recurrence" to "{\"type\":\"weekly\"}", "source" to "launcher")

    @Test fun weeklyEventsExpandWithMovedAndCancelledWeeks() {
        assertEquals(listOf(at(9, 9), at(16, 9), at(23, 9)), ItemAlerts.eventStarts(lesson, at(8, 0), at(24, 0), zone))
        val exc = ItemAlerts.withCancelled(ItemAlerts.withMoved(ItemAlerts.Exceptions(), at(16, 9), at(16, 12), at(16, 13, 20)), at(23, 9))
        val changed = lesson.with("exceptions" to exc.toJson())
        assertEquals(listOf(at(9, 9), at(16, 12)), ItemAlerts.eventStarts(changed, at(8, 0), at(24, 0), zone))
        // The shown start leads back to the series' own start (needed to move it again).
        assertEquals(at(16, 9), ItemAlerts.scheduledStart(ItemAlerts.exceptions(changed), at(16, 12)))
        assertEquals(at(9, 9), ItemAlerts.scheduledStart(ItemAlerts.exceptions(changed), at(9, 9)))
        // Moving a moved week replaces its entry.
        val again = ItemAlerts.withMoved(ItemAlerts.exceptions(changed), at(16, 9), at(16, 15), at(16, 16))
        assertEquals(1, again.moved.size)
        assertEquals(at(16, 15), again.moved.single().start)
    }

    @Test fun alertsFollowOverridesThenDefaults() {
        val task = jsonObjectOf("id" to "tsk_1", "title" to "Hesabat", "deadline" to at(16, 18), "status" to "todo")
        val dayOnly = jsonObjectOf("id" to "tsk_2", "title" to "Bərbər", "deadline" to at(16, 23, 59), "status" to "todo")
        val done = jsonObjectOf("id" to "tsk_3", "title" to "Old", "deadline" to at(16, 17), "status" to "done")
        val block = jsonObjectOf("id" to "blk_1", "task_id" to "tsk_1", "start_at" to at(16, 15), "end_at" to at(16, 16), "status" to "planned")
        val occ = ItemAlerts.occurrences(listOf(lesson), listOf(block), listOf(task, dayOnly, done), at(16, 0), at(17, 0), zone)
        // The day-only deadline (Bərbər, "by the 16th") rings that morning at 09:00.
        assertEquals(listOf("Fizika" to at(16, 9), "Bərbər" to at(16, 9), "Hesabat" to at(16, 15), "Hesabat" to at(16, 18)), occ.map { it.title to it.start })

        val alerts = ItemAlerts.alerts(occ, mapOf("plan_blocks:blk_1" to ItemAlerts.Rule.OFF, "tasks:tsk_1" to ItemAlerts.Rule(30, ReminderStyle.NOTIFICATION)), ItemAlerts.DEFAULTS)
        assertEquals(listOf(at(16, 8, 50), at(16, 9), at(16, 17, 30)), alerts.map { it.trigger })
        // A deadline is said once by default (an alarm only wakes or sends to bed); an override can make it silent.
        assertEquals(ReminderStyle.VOICE, alerts[1].rule.style)
        assertTrue(alerts[1].occurrence.dayOnly)
        assertEquals(ReminderStyle.NOTIFICATION, alerts[2].rule.style)
        // Turned off on the Alarms page: day-only deadlines stay silent.
        val noDayOnly = ItemAlerts.occurrences(emptyList(), emptyList(), listOf(dayOnly), at(16, 0), at(17, 0), zone, dayOnlyMinute = null)
        assertTrue(noDayOnly.isEmpty())
    }

    @Test fun tasksRingAtTheirOwnRemindTime() {
        val noDeadline = jsonObjectOf("id" to "tsk_4", "title" to "Kitab oxu", "status" to "todo")
        val dayOnly = jsonObjectOf("id" to "tsk_2", "title" to "Bərbər", "deadline" to at(18, 23, 59), "status" to "todo")
        val done = jsonObjectOf("id" to "tsk_3", "title" to "Old", "status" to "done")
        val remind = mapOf("tsk_4" to at(16, 19, 30), "tsk_3" to at(16, 12), "tsk_2" to at(16, 8))
        val occ = ItemAlerts.occurrences(emptyList(), emptyList(), listOf(noDeadline, dayOnly, done), at(16, 0), at(19, 0), zone,
            dayOnlyMinute = 7 * 60 + 30, remindAt = remind)
        assertEquals(listOf(
            Triple(ItemAlerts.Kind.REMIND, "Bərbər", at(16, 8)),
            Triple(ItemAlerts.Kind.REMIND, "Kitab oxu", at(16, 19, 30)),
            Triple(ItemAlerts.Kind.DEADLINE, "Bərbər", at(18, 7, 30)),
        ), occ.map { Triple(it.kind, it.title, it.start) })
        val alerts = ItemAlerts.alerts(occ, emptyMap(), ItemAlerts.DEFAULTS)
        assertTrue(alerts.all { it.rule.style == ReminderStyle.VOICE })
        // The remind alert and the deadline alert of one task have their own keys and targets.
        assertEquals("task_remind:tsk_2", occ[0].target)
        assertTrue(alerts.map { it.key }.toSet().size == 3)
    }

    @Test fun dueAndNextRespectFiredAndLateness() {
        val occ = ItemAlerts.occurrences(listOf(lesson), emptyList(), emptyList(), at(16, 0), at(17, 0), zone)
        val alerts = ItemAlerts.alerts(occ, emptyMap(), ItemAlerts.DEFAULTS)
        assertEquals(at(16, 8, 50), ItemAlerts.nextTrigger(alerts, emptySet(), emptyList(), at(16, 7)))
        assertTrue(ItemAlerts.due(alerts, emptySet(), at(16, 8, 49)).isEmpty())
        val due = ItemAlerts.due(alerts, emptySet(), at(16, 8, 50))
        assertEquals(1, due.size)
        assertTrue(ItemAlerts.due(alerts, setOf(due.single().key), at(16, 8, 51)).isEmpty())
        // Long after the lesson started nothing rings any more (the phone was off).
        assertTrue(ItemAlerts.due(alerts, emptySet(), at(16, 9, 30)).isEmpty())
        assertNull(ItemAlerts.nextTrigger(alerts, setOf(due.single().key), emptyList(), at(16, 8, 51)))
        assertEquals(at(16, 9, 5), ItemAlerts.nextTrigger(alerts, setOf(due.single().key), listOf(at(16, 9, 5)), at(16, 8, 51)))
    }

    @Test fun wakingAndSleepingRingAndTheRestIsSaidOrSilent() {
        fun event(id: String, title: String, h: Int, place: String = "") = jsonObjectOf("id" to id, "title" to title, "start_at" to at(16, h), "end_at" to at(16, h) + 3_600_000L,
            "all_day" to 0, "location" to place, "source" to "import")
        val events = listOf(event("a", "Oyanmaq", 7), event("b", "Nahar", 13), event("c", "Həkim", 16, "Nərimanov"), event("d", "Yatmaq", 23))
        val alerts = ItemAlerts.alerts(ItemAlerts.occurrences(events, emptyList(), emptyList(), at(16, 0), at(17, 0), zone), emptyMap(), ItemAlerts.DEFAULTS)
        assertEquals(listOf(ReminderStyle.ALARM, ReminderStyle.NOTIFICATION, ReminderStyle.VOICE, ReminderStyle.ALARM), alerts.map { it.rule.style })
        // Somewhere to be is said half an hour ahead, and says how long is left.
        assertEquals(at(16, 15, 30), alerts[2].trigger)
        assertEquals(30, ItemAlerts.minutesLeft(alerts[2], at(16, 15, 30)))
    }

    @Test fun aChoiceOfTimeOnlyKeepsTheKindsSound() {
        val kinds = ItemAlerts.DEFAULTS
        val o = ItemAlerts.Occurrence(ItemAlerts.Kind.EVENT, "events", "e", "Görüş", at(16, 12))
        assertEquals(ItemAlerts.Rule(5, ReminderStyle.VOICE), ItemAlerts.ruleOf(o, mapOf("events:e" to ItemAlerts.Rule(5)), kinds))
        // A task's own "remind me" moment follows the sound chosen for the task, at its exact minute.
        val r = ItemAlerts.Occurrence(ItemAlerts.Kind.REMIND, ItemAlerts.REMIND_ENTITY, "t", "Hesabat", at(16, 12))
        assertEquals(ItemAlerts.Rule(0, ReminderStyle.ALARM), ItemAlerts.ruleOf(r, mapOf("tasks:t" to ItemAlerts.Rule(30, ReminderStyle.ALARM)), kinds))
        assertEquals(ItemAlerts.Rule(0, ReminderStyle.VOICE), ItemAlerts.ruleOf(r, mapOf("tasks:t" to ItemAlerts.Rule.OFF), kinds))
    }

    @Test fun aLinesWishIsStoredOnlyWhenItDiffersFromItsKind() {
        val event = ItemAlerts.DEFAULTS.getValue(ItemAlerts.Kind.EVENT) // said, 10 minutes before
        fun wish(sound: ReminderStyle?, before: Int?) = ItemAlerts.ruleFor(sound, before, event, ItemAlerts.Kind.EVENT)
        assertNull(wish(ReminderStyle.VOICE, null))
        assertNull(wish(ReminderStyle.VOICE, 10))
        assertEquals(ItemAlerts.Rule(10, ReminderStyle.ALARM), wish(ReminderStyle.ALARM, null))
        assertEquals(ItemAlerts.Rule(45), wish(null, 45))
        // The kind is switched off, the line asks for a sound: this item is told.
        assertEquals(ItemAlerts.Rule(0, ReminderStyle.VOICE), ItemAlerts.ruleFor(ReminderStyle.VOICE, null, ItemAlerts.Rule.OFF, ItemAlerts.Kind.EVENT))
    }

    @Test fun rulesRoundTrip() {
        assertEquals(ItemAlerts.Rule(15, ReminderStyle.NOTIFICATION), ItemAlerts.Rule.decode(ItemAlerts.Rule(15, ReminderStyle.NOTIFICATION).encode()))
        assertEquals(ItemAlerts.Rule.OFF, ItemAlerts.Rule.decode("off"))
        assertNull(ItemAlerts.Rule.decode("nonsense"))
    }
}
