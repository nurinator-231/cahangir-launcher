package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPolicyTest {
    private val noon = 12 * 60
    private val night = QuietHours(22 * 60, 7 * 60)

    private fun present(style: ReminderStyle, minute: Int = noon, settings: AlarmSettings = AlarmSettings(), missed: Boolean = false) =
        AlarmPolicy.present(style, settings, minute, missed)

    @Test fun eachStyleIsPresentedItsOwnWay() {
        assertEquals(AlarmPolicy.Presentation.RING, present(ReminderStyle.ALARM))
        assertEquals(AlarmPolicy.Presentation.SPEAK, present(ReminderStyle.VOICE))
        assertEquals(AlarmPolicy.Presentation.QUIET, present(ReminderStyle.NOTIFICATION))
    }

    @Test fun quietHoursSilenceTheVoiceNeverTheAlarm() {
        val s = AlarmSettings(quietHours = night)
        assertEquals(AlarmPolicy.Presentation.QUIET, present(ReminderStyle.VOICE, 23 * 60, s))
        assertEquals(AlarmPolicy.Presentation.QUIET, present(ReminderStyle.VOICE, 6 * 60 + 59, s))
        assertEquals(AlarmPolicy.Presentation.SPEAK, present(ReminderStyle.VOICE, 7 * 60, s))
        // Waking up at 06:30 is inside quiet hours and must still ring.
        assertEquals(AlarmPolicy.Presentation.RING, present(ReminderStyle.ALARM, 6 * 60 + 30, s))
    }

    @Test fun missedItemsAreOnlyShown() {
        ReminderStyle.entries.forEach { assertEquals(AlarmPolicy.Presentation.QUIET, present(it, missed = true)) }
    }

    @Test fun quietHoursWithinOneDayAndEmpty() {
        val q = QuietHours(13 * 60, 14 * 60)
        assertTrue(q.contains(13 * 60)); assertFalse(q.contains(14 * 60)); assertFalse(q.contains(noon))
        assertFalse(QuietHours(600, 600).contains(600))
    }

    @Test fun settingsAreSanitized() {
        val s = AlarmSettings(snoozeMinutes = 7, autoSilenceMinutes = 99, quietHours = QuietHours(5, 5)).sanitized()
        assertEquals(10, s.snoozeMinutes); assertEquals(0, s.autoSilenceMinutes); assertNull(s.quietHours)
        assertEquals(30, AlarmSettings(snoozeMinutes = 30).sanitized().snoozeMinutes)
    }

    @Test fun alarmClockOnlyWhenItRingsAndExactIsAllowed() {
        assertTrue(AlarmPolicy.useAlarmClock(nextRings = true, canExact = true))
        assertFalse(AlarmPolicy.useAlarmClock(nextRings = true, canExact = false))
        assertFalse(AlarmPolicy.useAlarmClock(nextRings = false, canExact = true))
    }

    @Test fun ringQueueNeverDuplicatesAndDropsInactive() {
        val q = RingQueue().add(Ringing("a", "A", 1)).add(Ringing("b", "B", 2)).add(Ringing("a", "A again", 3))
        assertEquals(listOf("a", "b"), q.items.map { it.id })
        assertEquals("A", q.current?.text)
        assertEquals("b", q.remove("a").current?.id)
        assertTrue(q.retain(setOf("x")).isEmpty)
        assertEquals(listOf("b"), q.retain(setOf("b")).items.map { it.id })
    }
}
