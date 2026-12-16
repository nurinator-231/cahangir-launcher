package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.cahangir.Timetable.Flag
import com.cahangir.launcher.core.cahangir.Timetable.Lesson
import com.cahangir.launcher.core.cahangir.Timetable.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Modelled on the user's real timetable photo (group 636s): headers printed twice, stacked sub-rows, '?' for lost letters. */
class TimetableTest {
    private fun line(text: String, x: Int, y: Int, w: Int = 300, h: Int = 30) = OcrLine(text, x - w / 2, y - h / 2, x + w / 2, y + h / 2)

    // Column centres 470, 655, 840, 1025; day rows at y = 330 (Mon), 530 (Tue), 730 (Wed).
    private val photo = listOf(
        line("9:00-10:20", 470, 170), line("9:00 - 10:20", 470, 210, 150, 15),
        line("10:30-11:50", 655, 170), line("10:30 - 11:50", 655, 210, 150, 15),
        line("12:00-13:20", 840, 170), line("13:35-14:55", 1025, 170),
        line("Bazar ertesi", 110, 330, 160), line("Chershenbe akhshami", 110, 530, 170), line("Chershenbe", 110, 730, 160),
        // Monday 9:00: teacher, subject, room
        line("?hm?dov Saleh", 470, 245), line("Riyazi analiz-1 S", 470, 320), line("2-504", 520, 405, 80),
        // Monday 10:30: two stacked sub-entries (sub-groups)
        line("Xarici dild? isgüzar v?", 655, 240), line("akademik kommunikasiya -1", 655, 255), line("S 5-k408", 655, 270),
        line("Xarici dild? isgüzar v?", 655, 290), line("akademik kommunikasiya -1", 655, 305), line("S 5-k500", 655, 320),
        // Monday 12:00
        line("M?mm?dov Xanlar", 840, 245), line("X?tti c?br M", 840, 320), line("5-k408", 890, 405, 80),
        // Tuesday 12:00
        line("?hm?dov Saleh", 840, 450), line("Riyazi analiz-1 M", 840, 465), line("5-k502", 890, 480, 80),
        // Wednesday 9:00 and 12:00
        line("Imanov Nurlan", 470, 650), line("Proqramlasdirmanin", 470, 720), line("?saslari-1 M", 470, 740), line("5-k408", 520, 805, 80),
        line("Proqramlasdirmanin ?saslari-1 L", 840, 720), line("2-504", 890, 805, 80),
    )

    @Test fun weekdaysAreRecognisedInEveryCommonSpelling() {
        assertEquals(1, Timetable.dayOf("Bazar ertəsi")); assertEquals(1, Timetable.dayOf("Bazar ertesi"))
        assertEquals(2, Timetable.dayOf("Çərşənbə axşamı")); assertEquals(2, Timetable.dayOf("Chershenbe akhshami"))
        assertEquals(3, Timetable.dayOf("Çərşənbə")); assertEquals(3, Timetable.dayOf("Chershenbe"))
        assertEquals(4, Timetable.dayOf("Cümə axşamı")); assertEquals(4, Timetable.dayOf("Cume akhshami"))
        assertEquals(5, Timetable.dayOf("Cümə")); assertEquals(5, Timetable.dayOf("Cume"))
        assertNull(Timetable.dayOf("Riyazi analiz-1 S"))
    }

    @Test fun gridCellsLessonsAndUncertaintyFromThePhotoLayout() {
        val d = Timetable.parse(photo)
        assertEquals(4, d.columns)
        assertEquals(listOf(1, 2, 3), d.days)
        val mon9 = d.cells.single { it.day == 1 && it.start == 9 * 60 }
        assertEquals(10 * 60 + 20, mon9.end)
        // The Latin OCR's "?" for "ə" is put back (AzText); only what stays unclear is flagged.
        assertEquals(Lesson(1, 540, 620, "Riyazi analiz-1", "S", "2-504", "Əhmədov Saleh"), mon9.options.single())
        assertFalse(Flag.UNCLEAR_LETTERS in mon9.flags)

        val mon1030 = d.cells.single { it.day == 1 && it.start == 630 }
        assertEquals(listOf("5-k408", "5-k500"), mon1030.options.map { it.room })
        assertTrue("stacked sub-rows are a choice for the user", Flag.MULTIPLE_OPTIONS in mon1030.flags)
        assertEquals("S", mon1030.options[0].kind)

        assertEquals("Xətti cəbr", d.cells.single { it.day == 1 && it.start == 720 }.options.single().title)
        assertEquals(listOf(1 to 540, 1 to 630, 1 to 720, 2 to 720, 3 to 540, 3 to 720), d.cells.map { it.day to it.start })
        val wed12 = d.cells.single { it.day == 3 && it.start == 720 }.options.single()
        assertEquals("Proqramlaşdırmanın Əsasları-1" to "L", wed12.title to wed12.kind)
        assertEquals("Xarici dildə işgüzar və akademik kommunikasiya -1", mon1030.options[0].title)
        assertTrue(d.needsReview)
    }

    @Test fun noGridMeansNothingIsInvented() {
        assertTrue(Timetable.parse(listOf(line("Hello", 100, 100))).cells.isEmpty())
    }

    @Test fun diffFindsAddedRemovedMovedAndRoomChanges() {
        val math = Lesson(1, 540, 620, "Riyazi analiz-1", "S", "2-504")
        val algebra = Lesson(1, 720, 800, "Xətti cəbr", "M", "5-k408")
        val physics = Lesson(5, 540, 620, "Fizika", "M", "5-318")
        val prog = Lesson(3, 540, 620, "Proqramlaşdırmanın əsasları-1", "M", "5-k408")
        val next = listOf(math, algebra.copy(start = 815, end = 895), physics.copy(room = "5-320"), Lesson(4, 540, 620, "Yeni fənn", "S", "1-101"))
        val d = Timetable.diff(listOf(math, algebra, physics, prog), next)
        assertEquals(listOf(math), d.unchanged)
        assertEquals(listOf(algebra to algebra.copy(start = 815, end = 895)), d.timeChanged)
        assertEquals(listOf(physics to physics.copy(room = "5-320")), d.roomChanged)
        assertEquals(listOf("Yeni fənn"), d.added.map { it.title })
        assertEquals(listOf(prog), d.removed)
        assertFalse(d.isEmpty)
        assertTrue(Timetable.diff(listOf(math), listOf(math.copy(title = "Riyazi analiz-1"))).isEmpty)
    }

    @Test fun lessonsRoundTripThroughWeeklyEvents() {
        val zone = ZoneId.of("Asia/Baku")
        val l = Lesson(2, 720, 800, "Riyazi analiz-1", "M", "5-k502", "Əhmədov Saleh")
        val e = Timetable.toEvent(l, LocalDate.of(2026, 11, 30), zone)
        assertEquals("timetable", e.str("source"))
        assertEquals("{\"type\":\"weekly\"}", e.str("recurrence"))
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), e.long("start_at"))
        assertEquals(l, Timetable.fromEvent(e, zone))
        assertNull(Timetable.fromEvent(jsonObjectOf("title" to "Dentist", "start_at" to 1L, "end_at" to 2L, "source" to "user"), zone))
    }
}
