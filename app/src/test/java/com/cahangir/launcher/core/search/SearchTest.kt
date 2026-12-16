package com.cahangir.launcher.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SearchTest {
    @Test fun calculatorAnswersArithmetic() {
        assertEquals(84.0, Calculator.evaluate("12*(3+4)")!!, 1e-9)
        assertEquals(1024.0, Calculator.evaluate("2^10")!!, 1e-9)
        assertEquals(12.0, Calculator.evaluate("80*15%")!!, 1e-9)
        assertEquals(10.0, Calculator.evaluate("2,5 × 4")!!, 1e-9)
        assertEquals(-3.0, Calculator.evaluate("-5+2")!!, 1e-9)
        assertEquals(512.0, Calculator.evaluate("2^3^2")!!, 1e-9)
        assertEquals(7.0, Calculator.evaluate("1+2*3")!!, 1e-9)
    }

    @Test fun calculatorStaysQuietOnOtherInput() {
        listOf("", "2024", "-5", "(5)", "maps", "3-", "1/0", "2++", "max", "Wi-Fi 6").forEach {
            assertNull("should not answer: $it", Calculator.evaluate(it))
        }
    }

    @Test fun calculatorFormatsShort() {
        assertEquals("84", Calculator.format(84.0))
        assertEquals("0.3", Calculator.format(0.1 + 0.2))
        assertEquals("0.33333333", Calculator.format(1.0 / 3))
    }

    @Test fun textMatchIgnoresAzerbaijaniLetters() {
        assertTrue(SearchText.matches("Dərs: Fizika", "ders"))
        assertTrue(SearchText.matches("Çay fasiləsi", "cay"))
        assertTrue(SearchText.matches("Xətti cəbr", "cebr"))
        assertTrue(!SearchText.matches("Fizika", "riyaz"))
    }

    @Test fun settingsShortcutsByEnglishAndAzerbaijani() {
        assertEquals(SettingsShortcut.WIFI, SettingsShortcut.match("wifi").first())
        assertEquals(SettingsShortcut.BATTERY, SettingsShortcut.match("batareya").first())
        assertEquals(SettingsShortcut.BLUETOOTH, SettingsShortcut.match("blue").first())
        assertTrue(SettingsShortcut.match("x").isEmpty())
        assertTrue(SettingsShortcut.match("zzzz").isEmpty())
    }

    @Test fun planSearchFindsComingItemsSoonestFirst() {
        val today = LocalDate.of(2026, 12, 16)
        val items = listOf(
            PlanItem(today.minusDays(1), 600, "Fizika oxu", "work"),
            PlanItem(today.plusDays(2), 840, "Fizika oxu", "work"),
            PlanItem(today, 900, "Fizika oxu", "work"),
            PlanItem(today, 900, "Fizika oxu", "work"),
            PlanItem(today, 1000, "free", "free"),
            PlanItem(today.plusDays(1), null, "ADIAK təqdimat", "deadline"),
        )
        val hits = PlanSearch.match(items, "fiz", today)
        assertEquals(listOf(today, today.plusDays(2)), hits.map { it.date })
        assertEquals("ADIAK təqdimat", PlanSearch.match(items, "teqdim", today).single().title)
        assertTrue(PlanSearch.match(items, "f", today).isEmpty())
    }
}
