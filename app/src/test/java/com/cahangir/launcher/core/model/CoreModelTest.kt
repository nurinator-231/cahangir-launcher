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

    @Test fun azerbaijaniLettersWordsInitialsAndTypos() {
        val az = listOf("Kitabxana Əlifba", "Google Maps", "Şəkillər", "WhatsApp", "Telegram")
        assertEquals(listOf("Kitabxana Əlifba"), AppSearch.filter(az, "elif") { it })
        assertEquals(listOf("Şəkillər"), AppSearch.filter(az, "sekil") { it })
        assertEquals(listOf("Google Maps"), AppSearch.filter(az, "go ma") { it })
        assertEquals(listOf("Google Maps"), AppSearch.filter(az, "gm") { it })
        assertEquals(listOf("WhatsApp"), AppSearch.filter(az, "whtas") { it }) // swapped letters
        assertEquals(listOf("Telegram"), AppSearch.filter(az, "telgr") { it }) // a missing letter
        assertEquals(listOf<String>(), AppSearch.filter(az, "xyzq") { it })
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

class AppListTest {
    private data class A(val key: AppKey, val label: String, val category: Int, val installed: Long)
    private fun a(n: Int, label: String, category: Int = -1, installed: Long = 0) = A(AppKey("p$n", "c", 0), label, category, installed)
    private val apps = listOf(a(1, "Camera", 6, 10), a(2, "Chess", 0, 30), a(3, "Maps", 6, 20), a(4, "Notes"))

    private fun build(query: String = "", filter: AppFilter = AppFilter.All, sort: com.cahangir.launcher.core.config.AppSort = com.cahangir.launcher.core.config.AppSort.ALPHABETICAL, hidden: Set<AppKey> = emptySet()) =
        AppList.build(apps, query, filter, sort, hidden, { it.key }, { it.label }, { it.category }, { it.installed }).map { it.label }

    @Test fun hiddenAppsAreExcludedEverywhereButTheHiddenFilter() {
        val hidden = setOf(apps[1].key)
        assertEquals(listOf("Camera", "Maps", "Notes"), build(hidden = hidden))
        assertEquals(listOf<String>(), build(query = "chess", hidden = hidden))
        assertEquals(listOf("Chess"), build(filter = AppFilter.Hidden, hidden = hidden))
    }

    @Test fun categoryFilterAndNewestSort() {
        assertEquals(listOf("Camera", "Maps"), build(filter = AppFilter.Category(6)))
        assertEquals(listOf("Chess", "Maps", "Camera", "Notes"), build(sort = com.cahangir.launcher.core.config.AppSort.RECENTLY_INSTALLED))
    }

    @Test fun searchRanksPrefixFirst() {
        assertEquals(listOf("Maps", "Camera"), build(query = "m")) // prefix match before substring match
    }

    @Test fun categoriesOnlyListPresentOnes() {
        assertEquals(listOf(6, 0), AppList.categories(apps, emptySet(), { it.key }, { it.category }))
        assertEquals(listOf(6), AppList.categories(apps, setOf(apps[1].key), { it.key }, { it.category }))
    }
}
