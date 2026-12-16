package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModeSetup
import com.cahangir.launcher.core.config.ModesConfig
import com.cahangir.launcher.core.config.PauseConfig
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayModesTest {
    private fun h(hours: Int, minutes: Int = 0) = hours * 60 + minutes
    private fun key(p: String) = AppKey(p, "$p.Main", 0L)
    private val lecture = DayRibbon.Span(h(9), h(12), "busy", "Fizika mühazirə")
    private val study = DayRibbon.Span(h(14), h(16), "work", "Xətti cəbr")
    private val free = DayRibbon.Span(h(12), h(14), "free", "")
    private val now = 1_000_000L

    @Test fun overrideRoundTrips() {
        val o = DayModes.Override(DayMode.FOCUS, 123L)
        assertEquals(o, DayModes.Override.decode(o.encode()))
        val normal = DayModes.Override(null, 5L)
        assertEquals(normal, DayModes.Override.decode(normal.encode()))
        assertNull(DayModes.Override.decode("BOGUS|1"))
        assertNull(DayModes.Override.decode("garbage"))
        assertNull(DayModes.Override.decode(null))
    }

    @Test fun blockKindPicksTheModeUnlessAKeywordSaysOtherwise() {
        val cfg = ModesConfig()
        assertEquals(DayMode.CLASS, DayModes.modeOf(cfg, lecture))
        assertEquals(DayMode.FOCUS, DayModes.modeOf(cfg, study))
        assertNull(DayModes.modeOf(cfg, free))
        val withKeyword = cfg.copy(focusMode = ModeSetup(keywords = listOf("FIZIKA")))
        assertEquals(DayMode.FOCUS, DayModes.modeOf(withKeyword, lecture))
    }

    @Test fun resolveFollowsThePlanThenEvening() {
        val cfg = ModesConfig()
        assertEquals(DayMode.CLASS, DayModes.resolve(cfg, h(10), lecture, null, now))
        assertNull(DayModes.resolve(cfg, h(13), free, null, now))
        assertEquals(DayMode.EVENING, DayModes.resolve(cfg, h(21), null, null, now))
        // A block that is not on at this minute does not count.
        assertNull(DayModes.resolve(cfg, h(13), lecture, null, now))
        assertNull(DayModes.resolve(cfg.copy(enabled = false), h(10), lecture, null, now))
        assertNull(DayModes.resolve(cfg.copy(classMode = ModeSetup(enabled = false)), h(10), lecture, null, now))
    }

    @Test fun overrideWinsUntilItRunsOut() {
        val cfg = ModesConfig()
        assertEquals(DayMode.FOCUS, DayModes.resolve(cfg, h(10), lecture, DayModes.Override(DayMode.FOCUS, now + 1), now))
        assertNull(DayModes.resolve(cfg, h(10), lecture, DayModes.Override(null, now + 1), now))
        assertEquals(DayMode.CLASS, DayModes.resolve(cfg, h(10), lecture, DayModes.Override(DayMode.FOCUS, now), now))
        // Manual choice works even with automatic modes off.
        assertEquals(DayMode.EVENING, DayModes.resolve(cfg.copy(enabled = false), h(10), null, DayModes.Override(DayMode.EVENING, now + 1), now))
    }

    @Test fun panelAppsComeFromTheModeOnlyWithItsOwnSet() {
        val base = LauncherConfig()
        val config = base.copy(appsPanel = base.appsPanel.copy(apps = listOf(key("a"))))
        assertEquals(listOf(key("a")), DayModes.panelApps(config, DayMode.CLASS))
        val custom = config.copy(modes = config.modes.copy(classMode = ModeSetup(customPanel = true, apps = listOf(key("b")))))
        assertEquals(listOf(key("b")), DayModes.panelApps(custom, DayMode.CLASS))
        assertEquals(listOf(key("a")), DayModes.panelApps(custom, null))

        val edited = DayModes.withPanelApps(custom, DayMode.CLASS, listOf(key("c")))
        assertEquals(listOf(key("c")), edited.modes.classMode.apps)
        assertEquals(listOf(key("a")), edited.appsPanel.apps)
        val editedBase = DayModes.withPanelApps(custom, DayMode.FOCUS, listOf(key("d")))
        assertEquals(listOf(key("d")), editedBase.appsPanel.apps)
    }

    @Test fun startPlanRunsFocusForTheRestOfTheBlock() {
        val cfg = ModesConfig(focusMode = ModeSetup(startApp = key("notes")))
        val plan = DayModes.startPlan(cfg, study, h(14, 20))!!
        assertEquals(DayMode.FOCUS, plan.mode)
        assertEquals(key("notes"), plan.app)
        assertEquals(100, plan.focusMinutes)
        // Starting early: the whole block.
        assertEquals(120, DayModes.startPlan(cfg, study, h(13))!!.focusMinutes)
        assertNull(DayModes.startPlan(cfg, study, h(16)))
        assertNull(DayModes.startPlan(cfg, free, h(13)))
        val noFocus = cfg.copy(classMode = ModeSetup(startFocus = false))
        assertFalse(DayModes.startPlan(noFocus, lecture, h(10))!!.doesSomething)
    }

    @Test fun startButtonOnlyForBlocksStillAhead() {
        val cfg = ModesConfig()
        assertTrue(DayModes.canStart(cfg, study, h(10)))
        assertFalse(DayModes.canStart(cfg, study, h(16)))
        assertFalse(DayModes.canStart(cfg, free, h(13)))
        assertFalse(DayModes.canStart(cfg.copy(startButton = false), study, h(10)))
    }

    @Test fun pauseOnlyForDistractingApps() {
        val focus = FocusState(distractingPackages = setOf("reels"))
        val cfg = PauseConfig()
        val modes = ModesConfig()
        assertNull(DayModes.pauseFor(cfg, modes, focus, "notes", now, h(10), lecture))
        val inBlock = DayModes.pauseFor(cfg, modes, focus, "reels", now, h(10), lecture)!!
        assertEquals(DayModes.PauseReason.Block("Fizika mühazirə", DayMode.CLASS, 120), inBlock.reason)
        assertEquals(cfg.seconds, inBlock.seconds)
        assertNull(DayModes.pauseFor(cfg, modes, focus, "reels", now, h(13), free))
        assertNull(DayModes.pauseFor(cfg.copy(duringBlocks = false), modes, focus, "reels", now, h(10), lecture))
    }

    @Test fun focusAlwaysAsksEvenWithThePauseOff() {
        val focus = FocusState(activeUntilMillis = now + 30 * 60_000L, distractingPackages = setOf("reels"))
        val off = DayModes.pauseFor(PauseConfig(enabled = false), ModesConfig(), focus, "reels", now, h(13), null)!!
        assertEquals(DayModes.PauseReason.Focus(30), off.reason)
        assertEquals(0, off.seconds)
        val on = DayModes.pauseFor(PauseConfig(seconds = 8), ModesConfig(), focus, "reels", now, h(13), null)!!
        assertEquals(8, on.seconds)
    }
}
