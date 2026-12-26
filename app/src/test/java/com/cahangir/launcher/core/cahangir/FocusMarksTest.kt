package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.model.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class FocusMarksTest {
    private val zone = ZoneId.of("Asia/Baku")
    private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun entry(line: String) = ImportFormat.parse("#cahangir v1\n$line", LocalDate.of(2026, 12, 26)).lines.single()

    @Test fun theListTakesTheFocusField() {
        assertEquals(true, entry("görüş | Fizika oxumaq | 2026-12-28 15:00-17:00 | fokus").entry!!.focus)
        val both = entry("dərs | Fizika | B.e. 09:00-10:20 | səssiz | 10 dəq əvvəl | Fokus rejimi").entry!!
        assertEquals(true, both.focus)
        assertEquals(ReminderStyle.NOTIFICATION, both.sound)
        assertEquals(10, both.before)
        assertEquals(true, entry("tapşırıq | Məsələlər | 2026-12-30 | 90 dəq | fokus").entry!!.focus)
        assertEquals(false, entry("görüş | Fizika | 2026-12-28 15:00-17:00 | fokussuz").entry!!.focus)
        assertNull(entry("görüş | Fizika | 2026-12-28 15:00-17:00").entry!!.focus)
        // A reminder is one moment: nothing to focus through.
        assertEquals(ImportFormat.Problem.UNKNOWN_FIELD, entry("xatırlat | Zəng | 2026-12-28 15:00 | fokus").problem)
    }

    @Test fun theMarkIsKeptBesideTheSound() {
        for (r in listOf(ItemAlerts.Rule.FOCUS_ONLY, ItemAlerts.Rule.OFF.copy(focus = true), ItemAlerts.Rule(10, ReminderStyle.ALARM, true), ItemAlerts.Rule(5, ReminderStyle.VOICE), ItemAlerts.Rule.OFF))
            assertEquals(r, ItemAlerts.Rule.decode(r.encode()))
        // Focus alone changes nothing about how the item is told.
        val kind = ItemAlerts.DEFAULTS.getValue(ItemAlerts.Kind.LESSON)
        assertEquals(kind.copy(focus = true), ItemAlerts.withKindStyle(ItemAlerts.Rule.FOCUS_ONLY, kind, ItemAlerts.Kind.LESSON))
        assertNull(ItemAlerts.Rule.FOCUS_ONLY.withFocus(false))
        assertEquals(ItemAlerts.Rule.OFF, ItemAlerts.Rule.OFF.withFocus(true)!!.withFocus(false))
    }

    @Test fun spansOfMarkedItems() {
        val weekly = jsonObjectOf("id" to "evt_1", "title" to "Fizika", "start_at" to at(7, 15), "end_at" to at(7, 17), "all_day" to 0, "recurrence" to "{\"type\":\"weekly\"}")
        val block = jsonObjectOf("id" to "blk_1", "task_id" to "tsk_1", "start_at" to at(28, 18), "end_at" to at(28, 19), "status" to "planned")
        val done = jsonObjectOf("id" to "blk_2", "task_id" to "tsk_1", "start_at" to at(28, 20), "end_at" to at(28, 21), "status" to "done")
        val task = jsonObjectOf("id" to "tsk_1", "title" to "Məsələlər")
        fun spans(from: Long, vararg marked: String) = FocusMarks.spans(listOf(weekly), listOf(block, done), listOf(task), marked.toSet(), from, from + 86_400_000L, zone)
        assertTrue(spans(at(28, 0)).isEmpty())
        val all = spans(at(28, 0), "events:evt_1", "tasks:tsk_1")
        assertEquals(listOf("Fizika" to at(28, 15), "Məsələlər" to at(28, 18)), all.map { it.title to it.start })
        // In the middle of it (a restart, or the mark was just set) it is still due, once.
        val now = at(28, 16)
        val running = spans(now, "events:evt_1")
        assertEquals(1, FocusMarks.due(running, emptySet(), now).size)
        assertTrue(FocusMarks.due(running, running.map { it.key }.toSet(), now).isEmpty())
        assertNull(FocusMarks.next(running, now))
        assertEquals(at(28, 15), FocusMarks.next(all, at(28, 9)))
        assertTrue(FocusMarks.due(all, emptySet(), at(28, 9)).isEmpty())
    }

    @Test fun theSessionEndsWithTheItemAndNeverShortensOne() {
        val started = FocusState().startedUntil(at(28, 15), at(28, 17), lock = true)
        assertTrue(started.isLocked(at(28, 16, 59)))
        assertFalse(started.isActive(at(28, 17)))
        val longer = FocusState().started(at(28, 15), 240, lock = true)
        assertEquals(longer, longer.startedUntil(at(28, 16), at(28, 17), lock = false))
    }
}
