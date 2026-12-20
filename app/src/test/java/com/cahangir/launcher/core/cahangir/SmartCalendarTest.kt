package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.cahangir.ImportFormat.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Birthdays and holidays recognised, imports merged (never doubled), and free time found (2026-12-20). */
class SmartCalendarTest {
    private val today = LocalDate.of(2026, 12, 20) // a Sunday
    private val zone = ZoneId.of("Asia/Baku")

    @Test fun recognisesBirthdaysAndHolidays() {
        assertEquals(SmartKinds.Guess(SmartKinds.Kind.BIRTHDAY, "Anam"), SmartKinds.classify("Anamın ad günü"))
        assertEquals("Nigar", SmartKinds.classify("Nigar ad günü")?.name)
        assertEquals(SmartKinds.Kind.HOLIDAY, SmartKinds.classify("Novruz bayramı")?.kind)
        assertEquals(SmartKinds.Kind.HOLIDAY, SmartKinds.classify("Yeni il")?.kind)
        assertTrue(SmartKinds.isPublicHoliday("Qələbə günü"))
        // Work around a birthday stays a task.
        assertNull(SmartKinds.classify("Anama ad günü hədiyyəsi almaq"))
        assertNull(SmartKinds.classify("Bayram konsertinə bilet almaq"))
        assertNull(SmartKinds.classify("Fizika imtahanı"))
        assertNull(SmartKinds.classify("Bağdad günü"))
    }

    @Test fun readsBirthdayAndHolidayLines() {
        val p = ImportFormat.parse("""
            #cahangir v1
            ad günü | Nigar | 12 aprel
            ad günü | Leyla | 2005-03-08
            bayram | Novruz bayramı | 2027-03-20 - 2027-03-24
            bayram | Yeni il | 1 yanvar | hər il
            xatırlat | Anamın ad günü | 2027-01-05 09:00
            görüş | Novruz konserti | 2027-03-20 19:00-21:00
            ad günü | Ali
        """.trimIndent(), today)
        val e = p.lines
        assertEquals(Kind.BIRTHDAY, e[0].entry?.kind); assertEquals(LocalDate.of(2027, 4, 12), e[0].entry?.date); assertNull(e[0].entry?.year)
        assertEquals(2005, e[1].entry?.year)
        assertEquals(LocalDate.of(2027, 3, 24), e[2].entry?.endDate)
        assertEquals(true, e[3].entry?.yearly); assertEquals(LocalDate.of(2027, 1, 1), e[3].entry?.date)
        assertEquals(Kind.BIRTHDAY, e[4].entry?.kind); assertEquals("Anam", e[4].entry?.title); assertEquals(Kind.REMINDER, e[4].entry?.recognisedFrom)
        assertEquals(Kind.EVENT, e[5].entry?.kind)
        assertEquals(ImportFormat.Problem.NEEDS_DATE, e[6].problem)
    }

    @Test fun newTimetableComment() {
        assertTrue(ImportFormat.parse("#cahangir v1\n# yeni cədvəl\ndərs | Fizika | B.e. 09:00-10:20", today).newTimetable)
    }

    @Test fun mergesInsteadOfDoubling() {
        val deadline = ImportMerge.at(LocalDate.of(2026, 12, 22), 23 * 60 + 59, zone)
        val saved = ImportMerge.Saved(tasks = listOf(jsonObjectOf("id" to "t1", "title" to "Fizika oxumaq", "deadline" to deadline, "priority" to "high", "status" to "todo")),
            birthdays = listOf(jsonObjectOf("id" to "b1", "person" to "Nigar", "month" to 4, "day" to 12)))
        val same = ImportFormat.parse("tapşırıq | Fizika oxumaq | 2026-12-22 | yüksək", today).entries.single()
        assertEquals(ImportMerge.Action.Same("tasks", "t1"), ImportMerge.decide(same, saved, zone, today))
        val moved = ImportFormat.parse("tapşırıq | Fizika oxumaq | 2026-12-23 | yüksək", today).entries.single()
        val u = ImportMerge.decide(moved, saved, zone, today) as ImportMerge.Action.Update
        assertEquals(listOf("deadline"), u.what)
        val bday = ImportFormat.parse("ad günü | Nigar | 12 aprel", today).entries.single()
        assertEquals(ImportMerge.Action.Same("birthdays", "b1"), ImportMerge.decide(bday, saved, zone, today))
        val fresh = ImportFormat.parse("tapşırıq | Riyazi analiz | 2026-12-23", today).entries.single()
        assertEquals(ImportMerge.Action.New, ImportMerge.decide(fresh, saved, zone, today))
    }

    @Test fun findsTheNextFreeTime() {
        val d = LocalDate.of(2026, 12, 21)
        fun at(h: Int, m: Int = 0) = ImportMerge.at(d, h * 60 + m, zone)
        val busy = listOf(FreeSlot.Span(at(9), at(10, 20)), FreeSlot.Span(at(10, 30), at(11, 50)))
        assertEquals(at(11, 50), FreeSlot.next(busy, 60 * 60_000L, at(9, 30), zone))
        assertEquals(at(10, 20), FreeSlot.next(busy, 10 * 60_000L, at(9, 30), zone))
        // Nothing fits before 22:00: the next morning at 08:00.
        assertEquals(ImportMerge.at(d.plusDays(1), 8 * 60, zone), FreeSlot.next(emptyList(), 60 * 60_000L, at(21, 30), zone))
    }

    @Test fun overlapsOnADay() {
        val items = listOf(
            jsonObjectOf("type" to "event", "id" to "e1", "title" to "Fizika", "start" to 1000L, "end" to 5000L),
            jsonObjectOf("type" to "block", "id" to "b1", "title" to "Oxu", "start" to 4000L, "end" to 8000L, "status" to "confirmed"),
            jsonObjectOf("type" to "reminder", "id" to "r1", "title" to "Su iç", "start" to 4500L, "end" to 4500L),
            jsonObjectOf("type" to "birthday", "id" to "x", "title" to "Nigar", "start" to 0L, "end" to 0L, "all_day" to true),
        )
        val o = FreeSlot.overlaps(items)
        assertEquals(1, o.size)
        assertEquals("e1", o[0].first.id); assertEquals("b1", o[0].second.id)
    }
}
