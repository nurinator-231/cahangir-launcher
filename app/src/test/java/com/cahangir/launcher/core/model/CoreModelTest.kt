package com.cahangir.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppKeyTest {
    @Test fun roundTrip() {
        val key = AppKey("com.example.app", "com.example.app.MainActivity", 10)
        assertEquals(key, AppKey.decode(key.encode()))
    }

    @Test fun rejectsMalformed() {
        listOf("", "nopackage", "/cls#0", "pkg/#0", "pkg/cls#x", "pkg/cls").forEach {
            assertNull(it, AppKey.decode(it))
        }
    }

    @Test fun dockCodecDropsGarbageAndDuplicates() {
        val a = AppKey("a", "a.A", 0)
        val b = AppKey("b", "b.B", 0)
        val raw = LegacyDockCodec.encode(listOf(a, b, a)) + "|garbage"
        assertEquals(listOf(a, b), LegacyDockCodec.decode(raw))
        assertEquals(emptyList<AppKey>(), LegacyDockCodec.decode(null))
    }

    @Test fun movedStaysInBounds() {
        assertEquals(listOf(2, 1, 3), listOf(1, 2, 3).moved(1, -1))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).moved(0, -1))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).moved(2, 1))
    }
}

class AppSearchTest {
    private val labels = listOf("Calculator", "Calendar", "Google Calendar", "Maps", "Cámara", "Instagram")

    @Test fun emptyQueryReturnsAll() = assertEquals(labels, AppSearch.filter(labels, "  ") { it })

    @Test fun prefixRanksBeforeWordAndSubstring() {
        assertEquals(listOf("Calculator", "Calendar", "Google Calendar"), AppSearch.filter(labels, "cal") { it })
        assertEquals(listOf("Instagram"), AppSearch.filter(labels, "gram") { it })
    }

    @Test fun accentAndCaseInsensitive() {
        assertEquals(listOf("Cámara"), AppSearch.filter(labels, "CAMA") { it })
    }
}

class FocusStateTest {
    @Test fun inactiveByDefault() {
        val f = FocusState()
        assertFalse(f.isActive(1000))
        assertEquals(0, f.remainingMinutes(1000))
    }

    @Test fun remainingRoundsUp() {
        val f = FocusState(activeUntilMillis = 10 * 60_000L)
        assertEquals(10, f.remainingMinutes(0))
        assertEquals(1, f.remainingMinutes(10 * 60_000L - 1))
    }

    @Test fun confirmsOnlyDistractingDuringSession() {
        val f = FocusState(activeUntilMillis = 5_000, distractingPackages = setOf("social"))
        assertTrue(f.shouldConfirmLaunch("social", 0))
        assertFalse(f.shouldConfirmLaunch("notes", 0))
        assertFalse(f.shouldConfirmLaunch("social", 6_000))
    }
}
