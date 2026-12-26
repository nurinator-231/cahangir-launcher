package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** "alarm", "səs", "səssiz" and "30 dəq əvvəl" in a pasted list. */
class ImportSoundTest {
    private val today = LocalDate.of(2026, 12, 26)
    private fun line(s: String) = ImportFormat.parse("#cahangir v1\n$s", today).lines.single()
    private fun entry(s: String) = line(s).entry ?: error("not understood: $s (${line(s).problem} ${line(s).detail})")

    @Test fun soundWords() {
        fun of(word: String) = entry("görüş | Görüş | 2026-12-28 10:00-11:00 | $word").sound
        listOf("alarm", "Alarm", "budilnik", "zəngli saat").forEach { assertEquals(it, ReminderStyle.ALARM, of(it)) }
        listOf("səs", "səsli", "səsləndir", "SƏS", "voice").forEach { assertEquals(it, ReminderStyle.VOICE, of(it)) }
        listOf("səssiz", "sakit", "heç biri", "silent").forEach { assertEquals(it, ReminderStyle.NOTIFICATION, of(it)) }
        assertNull(entry("görüş | Görüş | 2026-12-28 10:00-11:00").sound)
    }

    @Test fun howLongBefore() {
        fun of(field: String) = entry("görüş | Həkim | 2026-12-28 16:00-16:30 | yer: Nərimanov | $field")
        assertEquals(45, of("45 dəq əvvəl").before)
        assertEquals(60, of("1 saat əvvəl").before)
        assertEquals(90, of("1 saat 30 dəq qabaqcadan").before)
        assertEquals(10, of("10 min before").before)
        assertEquals(0, of("vaxtında").before)
        // The meeting's own length is still its own field.
        val e = entry("görüş | Həkim | 2026-12-28 16:00 | 40 dəq | 20 dəq əvvəl | alarm")
        assertEquals(listOf(40, 20), listOf(e.minutes, e.before))
        assertEquals(ReminderStyle.ALARM, e.sound)
    }

    @Test fun bothInOneLabelledField() {
        val e = entry("dərs | Fizika | B.e. 09:00-10:20 | bildiriş: alarm, 10 dəq əvvəl | otaq 3-205")
        assertEquals(ReminderStyle.ALARM, e.sound); assertEquals(10, e.before); assertEquals("otaq 3-205", e.place)
    }

    @Test fun whereItDoesNotFitItIsNotUnderstood() {
        // A reminder has its own exact time.
        assertEquals(ImportFormat.Problem.UNKNOWN_FIELD, line("xatırlat | Kitab | 2026-12-28 09:00 | 10 dəq əvvəl").problem)
        assertEquals(ReminderStyle.ALARM, entry("xatırlat | Kitab | 2026-12-28 09:00 | alarm").sound)
        assertEquals(ImportFormat.Problem.UNKNOWN_FIELD, line("hədəf | Kiber | həftədə 300 dəq | alarm").problem)
        assertEquals(ImportFormat.Problem.UNKNOWN_FIELD, line("görüş | X | 2026-12-28 10:00 | bildiriş: nəsə").problem)
    }

    @Test fun aRecognisedBirthdayDropsIt() {
        val e = entry("xatırlat | Anamın ad günü | 2027-01-05 09:00 | alarm")
        assertEquals(ImportFormat.Kind.BIRTHDAY, e.kind); assertNull(e.sound)
    }

    @Test fun oldListsReadAsBefore() {
        val e = entry("tapşırıq | Fizika | 2026-12-28 | 90 dəq | yüksək | oxu")
        assertEquals(ImportFormat.Entry(ImportFormat.Kind.TASK, "Fizika", date = LocalDate.of(2026, 12, 28), minutes = 90, priority = "high", category = "study", year = 2026), e)
    }
}
