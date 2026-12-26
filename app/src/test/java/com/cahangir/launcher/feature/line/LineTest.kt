package com.cahangir.launcher.feature.line

import com.cahangir.launcher.core.config.ConfigCodec
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import com.cahangir.launcher.core.config.ThemePreset
import com.cahangir.launcher.core.system.CrashGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineConfigTest {
    @Test fun anOlderSetupGetsTheNewHomeAndKeepsEverythingElse() {
        val c = ConfigCodec.decode("""{"schemaVersion":4,"theme":{"preset":"OCEAN_BLUE"},"lockLayout":true,
            "home":{"modules":[{"id":"clock","type":"clock","column":0,"row":2}]}}""")
        assertTrue(c.line.enabled)
        assertEquals(LineConfig.defaultPages(), c.line.pages)
        assertEquals(ThemePreset.OCEAN_BLUE, c.theme.preset)
        assertTrue(c.lockLayout)
        assertEquals(listOf("clock"), c.home.modules.map { it.id })
    }

    @Test fun cahangirIsLastAndFlightBeforeIt() {
        assertEquals(listOf(LinePageKind.FLIGHT, LinePageKind.CAHANGIR), LineConfig().shown.takeLast(2).map { it.kind })
        val more = LineConfig().add(LineSide.TODAY)
        assertEquals(LinePageKind.CAHANGIR, more.pages.last().kind)
        assertEquals(LineSide.TODAY, more.pages[more.pages.size - 2].centre)
    }

    @Test fun roundTrip() {
        val line = LineConfig().add(LineSide.TASKS).update("focus") { it.copy(accent = 0xFF112233, name = "Dərs", visible = false) }.move("flight", -1)
        val c = LauncherConfig(line = line).sanitized()
        assertEquals(c, ConfigCodec.decode(ConfigCodec.encode(c)))
    }

    @Test fun damagedPagesComeBack() {
        val broken = LineConfig(
            pages = listOf(LinePage("x", LinePageKind.CAHANGIR), LinePage("home", LinePageKind.HOME, visible = false), LinePage("y", LinePageKind.HOME), LinePage("", LinePageKind.PANEL)),
            startPage = "gone", startSide = 7, weight = 99,
        ).sanitized()
        assertEquals(LinePageKind.entries.toSet() - LinePageKind.PANEL, broken.pages.map { it.kind }.toSet())
        assertEquals(5, broken.pages.size)
        assertTrue(broken.page("home")!!.visible)
        assertEquals("home", broken.startPage)
        assertEquals(1, broken.startSide)
        assertEquals(3, broken.weight)
    }

    @Test fun movingSkipsHiddenPagesAndStopsAtTheEnds() {
        val l = LineConfig().update("apps") { it.copy(visible = true) }.update("focus") { it.copy(visible = false) }
        assertEquals(listOf("home", "flight", "apps", "cahangir"), l.move("flight", -1).shown.map { it.id })
        assertEquals(l, l.move("home", -1))
        assertEquals(l, l.move("cahangir", 1))
        var full = LineConfig()
        repeat(20) { full = full.add(LineSide.TODAY) }
        assertEquals(LineConfig.MAX_PAGES, full.pages.size)
        assertEquals(full, full.remove("home"))
    }
}

class LineMotionTest {
    @Test fun aSwipeTurnsAtMostOnePage() {
        assertEquals(1, LineState.settle(0.3f, 3f, 0, 0.2f, 0, 4))
        assertEquals(1, LineState.settle(0.9f, 40f, 0, 0.2f, 0, 4))
        assertEquals(0, LineState.settle(0.2f, 0f, 0, 0.2f, 0, 4))
        assertEquals(4, LineState.settle(4.2f, 9f, 4, 0.2f, 0, 4))
    }

    @Test fun theDialCoversTheWakingDayAndWhateverLiesOutsideIt() {
        val s = listOf(DialSpan(6 * 60 + 30, 7 * 60, "a", false), DialSpan(23 * 60, 23 * 60 + 50, "b", true))
        assertEquals(6 * 60 to 24 * 60, LineDay.range(true, 7 * 60, 23 * 60, s, 12 * 60))
        assertEquals(0 to 1440, LineDay.range(false, 0, 0, s, 12 * 60))
        assertEquals(7 * 60 to 1440, LineDay.range(true, 0, 0, emptyList(), 60))
        val d = LineDay(7 * 60, 23 * 60, s)
        assertEquals(0f, d.u(0f)); assertEquals(1f, d.u(1440f))
        assertEquals("b", d.after(12 * 60)?.title)
        assertEquals("a", d.at(6 * 60 + 40)?.title)
    }
}

class CrashGuardTest {
    @Test fun onlyTwoCrashesCloseTogetherTripIt() {
        val now = 1_000_000_000L
        assertFalse(CrashGuard.tripped(emptyList(), now))
        assertFalse(CrashGuard.tripped(listOf(now - 1000), now))
        assertTrue(CrashGuard.tripped(listOf(now - 20_000, now - 1000), now))
        assertFalse(CrashGuard.tripped(listOf(now - 900_000, now - 1000), now))
        assertFalse(CrashGuard.tripped(listOf(now - 900_000, now - 880_000), now))
    }
}
