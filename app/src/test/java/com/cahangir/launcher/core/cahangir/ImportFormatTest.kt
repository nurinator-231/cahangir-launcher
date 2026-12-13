package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.cahangir.ImportFormat.Kind
import com.cahangir.launcher.core.cahangir.ImportFormat.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The "Paste from Claude" list (docs/import-format.md): every kind, Azerbaijani and English words, and each problem. */
class ImportFormatTest {
    private val today = LocalDate.of(2026, 12, 13) // a Sunday

    private val sample = """
        ```
        #cahangir v1
        # Bu həftənin işləri
        tapşırıq | Fizika: 3-cü fəsil məsələləri | 2026-12-14 | 90 dəq | yüksək
        Tapşırıq | Cahangir-i inkişaf etdirmək | vaxt qalsa | 1 saat
        görüş | Nigarla görüş | 2026-12-15 10:00-11:00 | yer: Gənclik
        xatırlat | Kitabı qaytarmaq | sabah 09:00
        dərs | Fizika (mühazirə) | bazar ertəsi 09:00-10:30 | otaq 3-205
        hədəf | Kiber təhlükəsizlik | həftədə 300 dəq | kiber
        ```
    """.trimIndent()

    @Test fun headerIsRecognised() {
        assertTrue(ImportFormat.looksLikeImport(sample))
        assertTrue(ImportFormat.looksLikeImport("  #Cahangir v1\ntask | x"))
        assertFalse(ImportFormat.looksLikeImport("sabah fizika oxumaq"))
    }

    @Test fun readsEveryKind() {
        val p = ImportFormat.parse(sample, today)
        assertTrue(p.hasHeader)
        assertEquals(emptyList<ImportFormat.Line>(), p.problems)
        val e = p.entries
        assertEquals(listOf(Kind.TASK, Kind.TASK, Kind.EVENT, Kind.REMINDER, Kind.LESSON, Kind.GOAL), e.map { it.kind })

        assertEquals("Fizika: 3-cü fəsil məsələləri", e[0].title)
        assertEquals(LocalDate.of(2026, 12, 14), e[0].date)
        assertEquals(90, e[0].minutes)
        assertEquals("high", e[0].priority)

        assertTrue(e[1].optional)
        assertEquals(60, e[1].minutes)
        assertNull(e[1].date)

        assertEquals(LocalDate.of(2026, 12, 15), e[2].date)
        assertEquals(600, e[2].start)
        assertEquals(660, e[2].endMinute)
        assertEquals("Gənclik", e[2].place)

        assertEquals(LocalDate.of(2026, 12, 14), e[3].date)
        assertEquals(540, e[3].start)

        assertEquals(1, e[4].weekday)
        assertEquals(540, e[4].start)
        assertEquals(630, e[4].endMinute)
        assertEquals("otaq 3-205", e[4].place)

        assertEquals(300, e[5].weeklyMinutes)
        assertEquals("cyber", e[5].category)
    }

    @Test fun englishAndBulletsWork() {
        val p = ImportFormat.parse("#cahangir v1\n- task | Read notes | today | 45 min | low\n2. event | Call | friday 18:30 | 1.5 h\n• goal | Gym | weekly 3 h | sport", today)
        assertEquals(emptyList<ImportFormat.Line>(), p.problems)
        val (t, ev, g) = p.entries
        assertEquals(today, t.date); assertEquals(45, t.minutes); assertEquals("low", t.priority)
        assertEquals(LocalDate.of(2026, 12, 18), ev.date); assertEquals(18 * 60 + 30, ev.start); assertEquals(90, ev.minutes)
        assertEquals(180, g.weeklyMinutes); assertEquals("sport", g.category)
    }

    @Test fun lessonWeekdayNamesDoNotClash() {
        val p = ImportFormat.parse("#cahangir\ndərs | A | bazar 10:00-11:00\ndərs | B | çərşənbə axşamı 12:00 | 80 dəq\ndərs | C | cümə 08:30-10:00", today)
        assertEquals(listOf(7, 2, 5), p.entries.map { it.weekday })
        assertEquals(12 * 60 + 80, p.entries[1].endMinute)
    }

    @Test fun problemsAreShownPerLine() {
        val text = """
            #cahangir v1
            iş | Nə isə
            tapşırıq |
            görüş | Toplantı | 2026-12-20
            xatırlat | Köhnə | 2026-12-01 09:00
            dərs | Fizika | bazar ertəsi 09:00
            hədəf | İdman | idman
            tapşırıq | X | bənövşəyi
            tapşırıq | Y | 2026-02-30
            görüş | Z | 2026-12-20 11:00-10:00
            tapşırıq | Uzun | 13 saat
        """.trimIndent()
        val p = ImportFormat.parse(text, today)
        assertEquals(
            listOf(Problem.UNKNOWN_KIND, Problem.NO_TITLE, Problem.NEEDS_DAY_AND_TIME, Problem.IN_THE_PAST, Problem.NEEDS_WEEKDAY_AND_TIME,
                Problem.NEEDS_WEEKLY, Problem.UNKNOWN_FIELD, Problem.BAD_DATE, Problem.BAD_LENGTH, Problem.BAD_LENGTH),
            p.lines.map { it.problem },
        )
        assertEquals("bənövşəyi", p.lines[6].detail)
        assertTrue(p.entries.isEmpty())
    }

    @Test fun earlierTodayIsPast() {
        val p = ImportFormat.parse("#cahangir\nxatırlat | A | bu gün 09:00\nxatırlat | B | bu gün 18:00", today, nowMinute = 12 * 60)
        assertEquals(listOf(Problem.IN_THE_PAST, null), p.lines.map { it.problem })
    }

    @Test fun tooManyLinesAreCut() {
        val text = "#cahangir\n" + (1..ImportFormat.MAX_ITEMS + 2).joinToString("\n") { "tapşırıq | T$it" }
        val p = ImportFormat.parse(text, today)
        assertEquals(ImportFormat.MAX_ITEMS, p.entries.size)
        assertEquals(2, p.problems.count { it.problem == Problem.TOO_MANY })
    }

    @Test fun foldHandlesAzerbaijaniCapitals() {
        assertEquals("tapsiriq", ImportFormat.fold("TAPŞIRIQ"))
        assertEquals("ishedef", ImportFormat.fold("İşHədəf"))
        assertEquals("bazar ertesi", ImportFormat.fold("Bazar  ertəsi"))
    }
}
