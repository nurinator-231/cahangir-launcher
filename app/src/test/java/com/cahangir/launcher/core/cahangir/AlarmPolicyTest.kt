package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPolicyTest {
    private val noon = 12 * 60
    private val night = QuietHours(22 * 60, 7 * 60)

    @Test fun perReminderChoiceAlwaysWins() {
        val quiet = AlarmSettings(defaultAlarm = false, quietHours = night)
        assertTrue(AlarmPolicy.ringsAsAlarm(ReminderStyle.ALARM, quiet, 23 * 60, missed = false))
        assertFalse(AlarmPolicy.ringsAsAlarm(ReminderStyle.NOTIFICATION, AlarmSettings(defaultAlarm = true), noon, missed = false))
    }

    @Test fun defaultFollowsGlobalSettingAndQuietHours() {
        assertTrue(AlarmPolicy.ringsAsAlarm(ReminderStyle.DEFAULT, AlarmSettings(), noon, false))
        assertFalse(AlarmPolicy.ringsAsAlarm(ReminderStyle.DEFAULT, AlarmSettings(defaultAlarm = false), noon, false))
        val s = AlarmSettings(quietHours = night)
        assertFalse(AlarmPolicy.ringsAsAlarm(ReminderStyle.DEFAULT, s, 23 * 60, false))
        assertFalse(AlarmPolicy.ringsAsAlarm(ReminderStyle.DEFAULT, s, 6 * 60 + 59, false))
        assertTrue(AlarmPolicy.ringsAsAlarm(ReminderStyle.DEFAULT, s, 7 * 60, false))
    }

    @Test fun missedRemindersNeverRing() {
        assertFalse(AlarmPolicy.ringsAsAlarm(ReminderStyle.ALARM, AlarmSettings(), noon, missed = true))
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
