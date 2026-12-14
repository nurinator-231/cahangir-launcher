package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HomeGlanceTest {
    private fun day(wake: Int, sleep: Int, vararg spans: DayRibbon.Span) =
        DayRibbon(LocalDate.of(2026, 12, 14), wake, sleep, spans.toList(), emptyList(), 0, fromServer = false)

    private fun h(hours: Int, minutes: Int = 0) = hours * 60 + minutes

    @Test fun timeLeftAndNextWithoutFreeSpans() {
        val d = day(h(7), h(23),
            DayRibbon.Span(h(9), h(13), "busy", "University"),
            DayRibbon.Span(h(14), h(16), "work", "Physics"),
            DayRibbon.Span(h(15), h(17), "busy", "Overlap"))
        val g = HomeGlance.of(d, h(10))
        assertEquals(h(13), g.leftMin)
        // 10:00–23:00 minus 10–13 and 14–17 (the overlap counted once) = 13 h − 6 h.
        assertEquals(h(7), g.freeLeftMin)
        assertEquals("University", g.current?.title)
        assertEquals("Physics", g.next?.title)
        assertEquals(listOf("Physics", "Overlap"), g.upcoming.map { it.title })
    }

    @Test fun usesThePlansFreeSpansWhenGiven() {
        val d = day(h(8), h(22),
            DayRibbon.Span(h(8), h(12), "busy", "Class"),
            DayRibbon.Span(h(12, 15), h(14), "free", ""),
            DayRibbon.Span(h(18), h(22), "free", ""))
        val g = HomeGlance.of(d, h(13))
        assertEquals(60 + h(4), g.freeLeftMin)
        assertNull(g.current)
        assertNull(g.next)
    }

    @Test fun beforeWakeCountsFromWakeAndAfterSleepIsOver() {
        val d = day(h(8), h(22))
        assertEquals(h(14), HomeGlance.of(d, h(6)).leftMin)
        assertEquals(0f, HomeGlance.of(d, h(6)).progress)
        val over = HomeGlance.of(d, h(23))
        assertEquals(0, over.leftMin)
        assertEquals(0, over.freeLeftMin)
        assertEquals(1f, over.progress)
    }

    @Test fun dayOff() {
        val g = HomeGlance.of(day(0, 0), h(12))
        assertTrue(g.dayOff)
        assertEquals(0, g.leftMin)
    }
}
