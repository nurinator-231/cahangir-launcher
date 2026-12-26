package com.cahangir.launcher.feature.line

import com.cahangir.launcher.core.config.ConfigCodec
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import com.cahangir.launcher.core.config.ThemePreset
import com.cahangir.launcher.core.system.CrashGuard
import com.cahangir.launcher.core.system.FrameMeter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.cahangir.launcher.designsystem.LineTheme
import com.cahangir.launcher.feature.apps.AppsStage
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
    private val now = 1_000_000_000L
    private fun c(ago: Long, starting: Boolean = true) = CrashGuard.Crash(now - ago, starting)

    @Test fun onlyTwoCrashesOfStartingCloseTogetherTripIt() {
        assertFalse(CrashGuard.tripped(emptyList(), now))
        assertFalse(CrashGuard.tripped(listOf(c(1000)), now))
        assertTrue(CrashGuard.tripped(listOf(c(20_000), c(1000)), now))
        assertFalse(CrashGuard.tripped(listOf(c(900_000), c(1000)), now))
        assertFalse(CrashGuard.tripped(listOf(c(900_000), c(880_000)), now))
    }

    @Test fun aButtonThatCrashesTwiceIsNotHomesFault() {
        assertFalse(CrashGuard.tripped(listOf(c(40_000, false), c(1000, false)), now))
        assertTrue(CrashGuard.tripped(listOf(c(90_000, false), c(60_000, false), c(30_000, false), c(1000, false)), now))
    }
}

class GlideTest {
    private fun run(x: Float, v: Float, k: Float, z: Float, steps: Int, dt: Float): Pair<Float, Float> {
        var a = x; var b = v
        repeat(steps) { val r = Glide.springStep(a, b, dt, k, z); a = Float.fromBits((r ushr 32).toInt()); b = Float.fromBits(r.toInt()) }
        return a to b
    }

    @Test fun theSpringIsTheSameAtEveryFrameRate() {
        for (z in listOf(1f, 0.6f)) {
            val slow = run(1f, -3f, 170f, z, 6, 1f / 60)
            val fast = run(1f, -3f, 170f, z, 12, 1f / 120)
            assertEquals(slow.first, fast.first, 1e-4f)
            assertEquals(slow.second, fast.second, 1e-3f)
            assertEquals(0f, run(1f, 0f, 170f, z, 240, 1f / 120).first, 1e-3f)
        }
    }

    /** The fault of the first one-line build: every touch started the movement anew, so it stood until the finger stopped. */
    @Test fun underAFingerItMovesInEveryFrame() = kotlinx.coroutines.runBlocking {
        val clock = androidx.compose.runtime.BroadcastFrameClock()
        val scope = kotlinx.coroutines.CoroutineScope(coroutineContext + clock + kotlinx.coroutines.Job())
        var t = 0L
        suspend fun frame() { kotlinx.coroutines.yield(); t += 8_333_333L; clock.sendFrame(t); kotlinx.coroutines.yield() }
        val held = Glide(scope, 0f)
        for (i in 1..40) { held.follow(100f + i); frame() }
        assertEquals("on the finger", 140f, held.value, 0.2f)
        val led = Glide(scope, 0f)
        var before = 0f
        for (i in 1..40) { led.to(i.toFloat(), stiffness = 900f); frame(); assertTrue("frame $i", led.value > before); before = led.value }
        repeat(120) { frame() }
        assertEquals(40f, led.value)
        held.to(0f); repeat(200) { frame() }; assertEquals(0f, held.value)
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test fun aSpringMovesInItsFirstFrame() = assertTrue(run(1f, 0f, 900f, 1f, 1, 1f / 120).first < 0.98f)
}

class LineTouchTest {
    private val across = Offset(0f, 1f)
    private fun page(dx: Float, dy: Float, ms: Long, onPurpose: Boolean = false, mark: Boolean = false, n: Offset = across) =
        LineIntent.turnsPage(Offset(dx, dy), n, ms, onPurpose, mark)

    @Test fun aSwipeOverTheRingNeverTurnsIt() {
        // Along the ring's right side a swipe up runs along the line: slow or fast, it is a page swipe.
        assertTrue(page(0f, -24f, 20, onPurpose = true, n = Offset(1f, 0f)))
        assertTrue(page(0f, -24f, 150, onPurpose = true, n = Offset(1f, 0f)))
    }

    @Test fun theKnobIsTakenUnlessTheFingerFlicks() {
        assertFalse(page(4f, -24f, 90, mark = true, n = Offset(1f, 0f)))
        assertTrue(page(2f, -24f, 20, mark = true, n = Offset(1f, 0f)))
        assertFalse(page(24f, -6f, 20, mark = true, n = Offset(1f, 0f)))
    }

    @Test fun theDialTurnsAlongItsArcAndThePageAcrossIt() {
        assertFalse(page(24f, 4f, 30))
        assertTrue(page(3f, -24f, 80))
        assertFalse(page(12f, 21f, 80, n = Offset(0.87f, -0.5f)))
    }

    @Test fun aFastRunAlongTheLettersStaysWithThem() {
        val n = Offset(1f, 0f)
        assertFalse(LineIntent.turnsPage(Offset(1f, 24f), n, 16, onPurpose = false, mark = false, quick = true))
        assertTrue(LineIntent.turnsPage(Offset(-24f, 4f), n, 16, onPurpose = false, mark = false, quick = true))
    }

    @Test fun aShortStrokeIsNeverAStop() {
        assertEquals(-3000f, LineIntent.speed(0f, -600f, 200), 0.1f)
        assertEquals(-5000f, LineIntent.speed(-5000f, -600f, 200)) // measured faster: that counts
        assertEquals(400f, LineIntent.speed(400f, -600f, 200)) // turned back at the end: no page
        assertEquals(0f, LineIntent.speed(0f, -600f, 900)) // a slow drag that stopped stays a stop
        assertTrue(LineIntent.neverRested(40, 190)); assertFalse(LineIntent.neverRested(300, 190))
    }

    @Test fun aQuickFingerLosesOnlyTheSlop() {
        assertEquals(-180f, past(-200f, 20f)); assertEquals(5f, past(25f, 20f)); assertEquals(0f, past(12f, 20f))
    }

    @Test fun thePlaceOnALineIsExact() {
        val b = Bend(500f, 900f, 0f, 1200f, 1f / 590f)
        for (u in listOf(0f, 0.013f, 0.5f, 0.777f, 1f)) { val p = LineGeometry.at(b, u); assertEquals(u, LineGeometry.along(b, p.x + p.nx * 30, p.y + p.ny * 30), 1e-3f) }
        val ring = Bend(500f, 900f, 180f, 2f * Math.PI.toFloat() * 390f * 0.9999f, 1f / 390f)
        for (u in listOf(0.02f, 0.25f, 0.6f, 0.98f)) { val p = LineGeometry.at(ring, u); assertEquals(u, LineGeometry.along(ring, p.x, p.y), 1e-3f) }
        val c = Bend(500f, 900f, 90f, 1500f, -1f / 4700f)
        for (u in listOf(0f, 0.4f, 1f)) { val p = LineGeometry.at(c, u); assertEquals(u, LineGeometry.along(c, p.x, p.y), 1e-3f) }
        assertEquals(0f, LineGeometry.along(Bend(0f, 0f, 0f, 100f, 0f), -500f, 3f))
    }

    @Test fun thePagesOfAppsSlideWithTheLetters() {
        val spots = listOf(0, 0, 1, 3)
        assertEquals(0f, AppsStage.pageAt(spots, 0.6f)!!)
        assertEquals(0.5f, AppsStage.pageAt(spots, 1.5f)!!, 1e-4f)
        assertEquals(1f, AppsStage.pageAt(spots, 2.1f)!!)
        assertEquals(3f, AppsStage.pageAt(spots, 9f)!!)
        assertEquals(null, AppsStage.pageAt(emptyList(), 1f))
    }
}

class LineColourTest {
    @Test fun anotherColourChangesTheWholePageButNotHome() {
        val l = LineConfig()
        fun g(id: String, c: Long?) = LineTheme.ground(l, l.page(id)!!.copy(accent = c))
        assertTrue(g("focus", null) != g("focus", 0xFFFF0000))
        assertEquals(g("home", null), g("home", 0xFFFF0000))
        assertEquals(Color(0xFF123456), LineTheme.ground(l, l.page("focus")!!.copy(accent = 0xFFFF0000, ground = 0xFF123456)))
        assertFalse(LineTheme.isLight(g("focus", 0xFFFFFFFF)))
        for (c in LineTheme.swatches) assertTrue(LineTheme.isLight(LineTheme.groundOf(Color(c), paper = true)))
    }
}

class FrameMeterTest {
    @Test fun framesAreCountedByPlace() {
        FrameMeter.reset()
        repeat(95) { FrameMeter.record("home, dial", 4.2f, false) }
        repeat(5) { FrameMeter.record("home, dial", 30f, true) }
        val s = FrameMeter.Sum().also { t -> repeat(95) { t.add(4.2f, false) }; repeat(5) { t.add(30f, true) } }
        assertEquals(5f, s.latePercent, 0.01f)
        assertEquals(5, s.within(0.5f)); assertEquals(5, s.within(0.95f)); assertEquals(31, s.within(0.99f))
        assertEquals(30f, s.worstMs)
    }
}
