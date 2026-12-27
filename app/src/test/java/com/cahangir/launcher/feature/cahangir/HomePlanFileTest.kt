package com.cahangir.launcher.feature.cahangir

import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.Timetable
import com.cahangir.launcher.data.cahangir.LessonAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HomePlanFileTest {
    private val day = LocalDate.of(2026, 12, 27)
    private fun ribbon(d: LocalDate, title: String) = DayRibbon(d, 420, 1380, listOf(DayRibbon.Span(540, 630, "busy", title), DayRibbon.Span(700, 760, "work", "Oxu \"A\"")), listOf("Ad günü"), 300, false)
    private val lessons = listOf(LessonAt(1000L, 2000L, Timetable.Lesson(1, 540, 630, "Fizika", "lecture", "301", null, null)))

    @Test fun comesBackAsItWas() {
        val s = HomePlanFile.read(HomePlanFile.write(ribbon(day, "Fizika"), ribbon(day.plusDays(1), "Cəbr"), lessons), day)
        assertEquals(ribbon(day, "Fizika"), s.today)
        assertEquals(ribbon(day.plusDays(1), "Cəbr"), s.tomorrow)
        assertEquals(lessons, s.lessons)
    }

    @Test fun yesterdaysTomorrowIsToday() {
        val s = HomePlanFile.read(HomePlanFile.write(ribbon(day, "Fizika"), ribbon(day.plusDays(1), "Cəbr"), null), day.plusDays(1))
        assertEquals("Cəbr", s.today!!.spans[0].title)
        assertNull(s.tomorrow)
        assertNull(HomePlanFile.read(HomePlanFile.write(ribbon(day, "Fizika"), null, null), day.plusDays(3)).today)
    }

    @Test fun anythingElseIsNothing() {
        for (t in listOf("", "{", "[]", "{\"today\":5}", "{\"today\":{\"d\":\"x\"}}")) assertNull(HomePlanFile.read(t, day).today)
    }
}
