package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarNotesTest {
    private val zone = ZoneId.of("Asia/Baku")
    private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val lesson = NoteTarget("events", "e1", "Fizika", at(28, 9), at(28, 10, 20), false, "lesson")
    private val report = NoteTarget("tasks", "t1", "Hesabat | son", at(29, 23, 59), at(29, 23, 59), true, "deadline")

    @Test fun exportIsOneLinePerItemByDay() {
        val text = CalendarNotes.export(listOf(CalendarNote("n2", report, "Lazım deyil"), CalendarNote("n1", lesson, "Səhv vaxtdadır; çox tezdir")), zone)
        assertEquals("""
            Cahangir təqvimi üçün qeydlər (2). Növbəti həftənin cədvəlini bunlara görə qur.

            2026-12-28 09:00-10:20 | Fizika | dərs | Səhv vaxtdadır; çox tezdir
            2026-12-29 | Hesabat / son | tapşırıq | Lazım deyil
        """.trimIndent(), text)
        assertEquals("", CalendarNotes.export(emptyList(), zone))
        // Pasted back by mistake, it is not taken for a list of new items.
        assertFalse(ImportFormat.looksLikeImport(text))
    }

    @Test fun rowsRoundTripAndOneNotePerItemAndDay() {
        val row = CalendarNotes.row(lesson, "  Uyğun\n deyil ").with("id" to "cnt_1")
        val note = CalendarNotes.of(row)!!
        assertEquals(lesson, note.target); assertEquals("Uyğun deyil", note.text)
        assertEquals("events:e1:${at(28, 9)}", note.key)
        assertNull(CalendarNotes.of(row.with("note" to " ")))
    }

    @Test fun quickReasonsToggle() {
        val a = CalendarNotes.toggle("", "Səhv vaxtdadır")
        val b = CalendarNotes.toggle("$a; axşama keçsin", "Çox uzundur")
        assertEquals("Səhv vaxtdadır; axşama keçsin; Çox uzundur", b)
        assertTrue(CalendarNotes.has(b, "Çox uzundur"))
        assertEquals("axşama keçsin; Çox uzundur", CalendarNotes.toggle(b, "Səhv vaxtdadır"))
    }

    @Test fun targetsComeFromTheAgenda() {
        val item = jsonObjectOf("type" to "event", "id" to "e1", "title" to "Fizika", "start" to at(28, 9), "end" to at(28, 10, 20))
        assertEquals(lesson.key, CalendarNotes.targetOf(item)?.key)
        assertNull(CalendarNotes.targetOf(jsonObjectOf("type" to "free", "id" to "x", "start" to 1L)))
    }

    /** A server that does not know notes yet never acknowledges them: they must not look like unsent work for ever. */
    @Test fun aNoteIsNotCountedAsWaitingToSync() {
        val store = LocalStore(MemoryDao())
        store.saveLocal(CalendarNotes.ENTITY, "cnt_1", CalendarNotes.row(lesson, "Uyğun deyil"))
        assertEquals(0, store.pendingCount())
        assertEquals(1, store.outbox(10).size) // but it is sent, and stored the day the server knows it
    }
}
