package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanInkTest {
    private fun p(x: Float, minute: Float) = PlanInk.Point(x, minute)
    private val line = PlanInk.Stroke(PlanInk.Tool.PEN, PlanInk.COLORS[0], listOf(p(0.1f, 600f), p(0.9f, 600f)))

    @Test fun roundTripsAndSurvivesBadText() {
        val day = PlanInk.putNote(PlanInk.addStroke(PlanInk.Day(), line), PlanInk.Note("n1", 0.5f, 840f, "Çıx 18:30-da", PlanInk.COLORS[1]))
        assertEquals(day, PlanInk.decode(PlanInk.encode(day)))
        assertTrue(PlanInk.decode("not json").isEmpty)
        assertTrue(PlanInk.decode(null).isEmpty)
    }

    @Test fun pointsAreClampedIntoTheDay() {
        val day = PlanInk.addStroke(PlanInk.Day(), PlanInk.Stroke(color = 0, points = listOf(p(-1f, -30f), p(2f, 5000f))))
        assertEquals(listOf(p(0f, 0f), p(1f, PlanInk.MINUTES_PER_DAY)), day.strokes.single().points)
    }

    @Test fun eraserHitsSegmentsNotOnlyPoints() {
        // 400 px wide lanes, 64 px per hour: the line runs at 10:00 from x=40 to x=360.
        assertTrue(PlanInk.hits(line, p(0.5f, 601f), 400f, 64f, 10f))
        assertFalse(PlanInk.hits(line, p(0.5f, 660f), 400f, 64f, 10f))
        val erased = PlanInk.erase(PlanInk.addStroke(PlanInk.Day(), line), p(0.5f, 600f), 400f, 64f, 10f)
        assertTrue(erased.strokes.isEmpty())
    }

    @Test fun thinningKeepsEndsAndDropsJitter() {
        val raw = (0..100).map { p(0.5f + it * 0.0001f, 600f) } + p(0.9f, 660f)
        val thin = PlanInk.thin(raw, 400f, 64f)
        assertEquals(raw.first(), thin.first())
        assertEquals(raw.last(), thin.last())
        assertTrue(thin.size < raw.size / 4)
    }

    @Test fun notesAddReplaceAndRemove() {
        var day = PlanInk.putNote(PlanInk.Day(), PlanInk.Note("n1", 0.2f, 600f, " Fizika ", 1))
        assertEquals("Fizika", day.notes.single().text)
        day = PlanInk.putNote(day, PlanInk.Note("n1", 0.2f, 600f, "Fizika imtahanı", 1))
        assertEquals(1, day.notes.size)
        day = PlanInk.putNote(day, PlanInk.Note("n1", 0.2f, 600f, "   ", 1))
        assertTrue(day.notes.isEmpty())
        assertNull(PlanInk.firstMinute(day))
        assertEquals(540f, PlanInk.firstMinute(PlanInk.putNote(PlanInk.addStroke(day, line), PlanInk.Note("n2", 0f, 540f, "x", 1))))
    }

    @Test fun zoomStaysInRangeAndKeepsTheFocus() {
        val (bigger, scroll) = PlanInk.zoomAround(64f, 2f, 320f)
        assertEquals(128f, bigger, 0.001f)
        assertEquals(320f, scroll, 0.001f) // the hour that was 320 px down is now 640 px down: scroll 320 to keep it
        assertEquals(PlanInk.MAX_HOUR_DP, PlanInk.zoomAround(180f, 3f, 0f).first, 0.001f)
        assertEquals(PlanInk.MIN_HOUR_DP, PlanInk.zoomAround(50f, 0.1f, 0f).first, 0.001f)
        assertEquals(0f, PlanInk.zoomAround(PlanInk.MAX_HOUR_DP, 1.5f, 500f).second, 0.001f)
    }
}
