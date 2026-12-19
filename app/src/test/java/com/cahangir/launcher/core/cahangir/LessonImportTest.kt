package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Lesson lines (dates, Azerbaijani weekday abbreviations, upper/lower weeks) and timetable clashes. */
class LessonImportTest {
    private val today = LocalDate.of(2026, 12, 19) // a Saturday
    private val zone = ZoneId.of("Asia/Baku")

    private fun lesson(line: String) = ImportFormat.parse("#cahangir v1\n$line", today).lines.single()

    @Test fun aDateGivesTheWeekday() {
        // The line from the user's list: a date and a time range as separate fields.
        val l = lesson("dərs | Riyazi analiz S | 2026-12-21 | 09:00-10:20 | yer:2-504")
        assertNull(l.problem)
        val e = l.entry!!
        assertEquals(1, e.weekday) // 21 December 2026 is a Monday
        assertEquals(540, e.start)
        assertEquals(620, e.endMinute)
        assertEquals("2-504", e.place)
        assertNull(e.week)
    }

    @Test fun abbreviationsAndWeeks() {
        assertEquals(1, lesson("dərs | A | B.e. 09:00-10:20").entry!!.weekday)
        assertEquals(2, lesson("dərs | A | Ç.a. 09:00-10:20").entry!!.weekday)
        assertEquals(3, lesson("dərs | A | Ç. 09:00-10:20").entry!!.weekday)
        assertEquals(4, lesson("dərs | A | C.a. 09:00-10:20").entry!!.weekday)
        assertEquals(5, lesson("dərs | A | C. | 09:00-10:20").entry!!.weekday)
        assertEquals(6, lesson("dərs | A | Ş. 09:00-10:20").entry!!.weekday)
        assertEquals(1, lesson("dərs | A | b.e 09:00-10:20").entry!!.weekday)
        assertEquals(ImportFormat.UPPER, lesson("dərs | A | B.e. 09:00-10:20 | üst həftə").entry!!.week)
        assertEquals(ImportFormat.LOWER, lesson("dərs | A | B.e. 09:00-10:20 | alt").entry!!.week)
        assertNull(lesson("dərs | A | B.e. 09:00-10:20 | hər həftə").entry!!.week)
        // Without any day it still says what is missing.
        assertEquals(ImportFormat.Problem.NEEDS_WEEKDAY_AND_TIME, lesson("dərs | A | 09:00-10:20").problem)
    }

    @Test fun upperAndLowerWeeksRepeatEveryTwoWeeks() {
        val upperMonday = LocalDate.of(2026, 12, 21)
        assertTrue(Timetable.isUpperWeek(LocalDate.of(2027, 1, 4), upperMonday))
        assertFalse(Timetable.isUpperWeek(LocalDate.of(2026, 12, 28), upperMonday))
        assertFalse(Timetable.isUpperWeek(LocalDate.of(2026, 12, 14), upperMonday))
        val thisWeek = LocalDate.of(2026, 12, 14)
        val lower = Timetable.toEvent(Timetable.Lesson(1, 540, 620, "Xətti cəbr", week = Timetable.WEEK_LOWER), thisWeek, zone, upperMonday)
        // 14 December is a lower week: it starts there and repeats every 14 days.
        assertEquals(thisWeek.atStartOfDay(zone).plusMinutes(540).toInstant().toEpochMilli(), lower.long("start_at"))
        assertEquals("{\"type\":\"interval\",\"ms\":1209600000}", lower.str("recurrence"))
        val upper = Timetable.toEvent(Timetable.Lesson(1, 540, 620, "Riyazi analiz", week = Timetable.WEEK_UPPER), thisWeek, zone, upperMonday)
        assertEquals(LocalDate.of(2026, 12, 21).atStartOfDay(zone).plusMinutes(540).toInstant().toEpochMilli(), upper.long("start_at"))
        assertEquals(Timetable.WEEK_UPPER, Timetable.fromEvent(upper.with("id" to "evt_1"), zone)!!.week)
        // Occurrences: the upper lesson is on 21 Dec and 4 Jan, not on 28 Dec.
        val starts = ItemAlerts.eventStarts(upper.with("id" to "evt_1"), thisWeek.atStartOfDay(zone).toInstant().toEpochMilli(),
            LocalDate.of(2027, 1, 10).atStartOfDay(zone).toInstant().toEpochMilli(), zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 4)), starts.map { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() })
    }

    @Test fun clashes() {
        val old = Timetable.Lesson(1, 540, 620, "Riyazi analiz-1")
        assertTrue(Timetable.clashes(old, Timetable.Lesson(1, 540, 620, "Riyazi analiz S")))
        assertTrue(Timetable.clashes(old, Timetable.Lesson(1, 600, 700, "B", week = Timetable.WEEK_UPPER)))
        assertFalse(Timetable.clashes(old, Timetable.Lesson(2, 540, 620, "C")))
        assertFalse(Timetable.clashes(old, Timetable.Lesson(1, 620, 700, "D")))
        // An upper-week and a lower-week lesson can share a time.
        assertFalse(Timetable.clashes(Timetable.Lesson(1, 540, 620, "E", week = Timetable.WEEK_UPPER), Timetable.Lesson(1, 540, 620, "F", week = Timetable.WEEK_LOWER)))
    }

    @Test fun lessonsAlertAsSpokenReminders() {
        val e = Timetable.toEvent(Timetable.Lesson(1, 540, 620, "Fizika", room = "5-318"), LocalDate.of(2026, 12, 21), zone).with("id" to "evt_2")
        val from = LocalDate.of(2026, 12, 21).atStartOfDay(zone).toInstant().toEpochMilli()
        val occ = ItemAlerts.occurrences(listOf(e), emptyList(), emptyList(), from, from + 86_400_000L, zone)
        assertEquals(ItemAlerts.Kind.LESSON, occ.single().kind)
        assertEquals("5-318", occ.single().place)
        val alert = ItemAlerts.alerts(occ, emptyMap(), ItemAlerts.DEFAULTS).single()
        assertEquals(occ.single().start, alert.trigger) // at the start, not before
        assertTrue(ItemAlerts.isSpoken(alert))
        assertFalse(ItemAlerts.isSpoken(alert.copy(rule = ItemAlerts.Rule(0, ReminderStyle.ALARM))))
    }
}
