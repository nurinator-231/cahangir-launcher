package com.cahangir.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUsageTest {
    private val lms = AppKey("az.aztu.lms", "Main", 0)
    private val duo = AppKey("com.duolingo", "Main", 0)
    private val wa = AppKey("com.whatsapp", "Main", 0)
    private val all = setOf(lms, duo, wa)
    private val morning = AppUsage.slotOf(dayOfWeek = 2, minuteOfDay = 10 * 60)
    private val evening = AppUsage.slotOf(dayOfWeek = 2, minuteOfDay = 21 * 60)

    @Test fun slotsSeparateMorningEveningAndWeekend() {
        assertEquals(2, morning)
        assertEquals(5, evening)
        assertEquals(8, AppUsage.slotOf(dayOfWeek = 6, minuteOfDay = 10 * 60))
    }

    @Test fun suggestsTheAppOfThisPartOfTheDay() {
        var u = AppUsage()
        repeat(3) { u = u.record(lms, morning) }
        repeat(4) { u = u.record(duo, evening) }
        assertEquals(lms, u.suggest(morning, emptySet(), all))
        assertEquals(duo, u.suggest(evening, emptySet(), all))
    }

    @Test fun nothingBeforeAHabit() {
        val u = AppUsage().record(lms, morning)
        assertNull(u.suggest(morning, emptySet(), all))
    }

    @Test fun skipsAppsAlreadyInTheDockAndUninstalled() {
        var u = AppUsage()
        repeat(5) { u = u.record(wa, morning) }
        repeat(3) { u = u.record(lms, morning) }
        assertEquals(lms, u.suggest(morning, setOf(wa), all))
        assertNull(u.suggest(morning, setOf(wa), setOf(wa, duo)))
    }

    @Test fun oldHabitsFade() {
        var u = AppUsage()
        repeat(AppUsage.FADE_EVERY) { u = u.record(wa, evening) }
        assertEquals(AppUsage.FADE_EVERY / 2f, u.counts[evening]!![AppUsage.idOf(wa)]!!, 0.01f)
    }
}
