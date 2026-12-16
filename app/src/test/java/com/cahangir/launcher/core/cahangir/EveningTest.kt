package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.config.EveningConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningTest {
    private val day = 1_765_000_000_000L - (1_765_000_000_000L % 86_400_000L)
    private fun at(h: Int, m: Int = 0) = day + (h * 60L + m) * 60_000L

    @Test fun wrapUpCountsTodayAndListsWhatIsStillOpen() {
        val tasks = listOf(
            Evening.Task("Fizika məsələləri", "done", at(15), at(23, 59)),
            Evening.Task("Dünən bitib", "done", at(-3), null),
            Evening.Task("ADIAK slaydları", "open", null, at(18)),
            Evening.Task("Gecikmiş hesabat", "open", null, at(-20)),
            Evening.Task("Sabahkı iş", "open", null, at(30)),
            Evening.Task("Silinib", "open", null, at(10), deleted = true),
            Evening.Task("Vaxtsız", "open", null, null),
        )
        val blocks = listOf(
            Evening.Block("Riyazi analiz", "done", at(10), at(11)),
            Evening.Block("Xətti cəbr", "planned", at(16), at(17)),
            Evening.Block("Proqramlaşdırma", "planned", at(22), at(23)),
            Evening.Block("Sabah oxu", "planned", at(33), at(34)),
        )
        val w = Evening.wrapUp(tasks, blocks, day, at(21), null)
        assertEquals(1, w.doneTasks)
        assertEquals(1, w.sessionsDone)
        assertEquals(3, w.sessionsPlanned)
        // Overdue first, then due today, then a session that passed undone; capped at three titles.
        assertEquals(listOf("Gecikmiş hesabat", "ADIAK slaydları", "Xətti cəbr"), w.stillOpen)
        assertEquals(3, w.openCount)
        assertEquals(Evening.Next("Sabah oxu", 9 * 60, "work"), w.tomorrow)
    }

    @Test fun tomorrowComesFromThePlanWhenKnown() {
        val spans = listOf(
            DayRibbon.Span(7 * 60, 9 * 60, "free", ""),
            DayRibbon.Span(11 * 60, 12 * 60, "work", "Oxu"),
            DayRibbon.Span(9 * 60, 10 * 60 + 30, "fixed", "Fizika dərsi"),
        )
        val w = Evening.wrapUp(emptyList(), emptyList(), day, at(21), spans)
        assertEquals(Evening.Next("Fizika dərsi", 9 * 60, "fixed"), w.tomorrow)
        assertTrue(Evening.wrapUp(emptyList(), emptyList(), day, at(21), emptyList()).isEmpty)
        assertNull(Evening.wrapUp(emptyList(), emptyList(), day, at(21), null).tomorrow)
    }

    @Test fun warmDimGrowsAfterEveningAndEndsInTheMorning() {
        val cfg = EveningConfig(dimStrength = 40, rampMinutes = 60, dimEndMin = 6 * 60)
        val start = 20 * 60
        assertEquals(0f, Evening.dimLevel(cfg, start, 19 * 60, false), 0.001f)
        assertEquals(0f, Evening.dimLevel(cfg, start, start, false), 0.001f)
        assertEquals(0.2f, Evening.dimLevel(cfg, start, start + 30, false), 0.001f)
        assertEquals(0.4f, Evening.dimLevel(cfg, start, start + 90, false), 0.001f)
        // After midnight it is still evening until the dim ends.
        assertEquals(0.4f, Evening.dimLevel(cfg, start, 2 * 60, false), 0.001f)
        assertEquals(0f, Evening.dimLevel(cfg, start, 6 * 60, false), 0.001f)
        // Evening chosen by hand: full strength at once; turned off: nothing.
        assertEquals(0.4f, Evening.dimLevel(cfg, start, 14 * 60, true), 0.001f)
        assertEquals(0f, Evening.dimLevel(cfg.copy(warmDim = false), start, 22 * 60, true), 0.001f)
        // No ramp: full at the start; out-of-range strength is clamped.
        assertEquals(0.6f, Evening.dimLevel(cfg.copy(rampMinutes = 0, dimStrength = 95), start, start, false), 0.001f)
    }
}
