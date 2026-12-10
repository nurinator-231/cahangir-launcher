package com.cahangir.launcher.core.model

import com.cahangir.launcher.core.config.HomeGrid
import com.cahangir.launcher.core.config.ConfigCodec
import com.cahangir.launcher.core.config.HomeLayout
import com.cahangir.launcher.core.config.HomeWidget
import com.cahangir.launcher.core.config.LauncherConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSwipeTest {
    private fun model() = HomeSwipe(distancePx = 400f, shadePx = 50f)

    @Test fun upwardLeftoverTracksAndFollowsTheFingerBothWays() {
        val m = model()
        val first = m.drag(-100f)
        assertEquals(HomeSwipe.Event.Track(0.25f, begin = true), first.event)
        assertEquals(-100f, first.consumed)
        assertTrue(m.active)
        assertEquals(HomeSwipe.Event.Track(0.125f, begin = false), m.drag(50f).event) // back down while tracking
        assertEquals(0f, m.drag(-1000f).consumed + 350f) // capped at the full distance
        assertEquals(1f, m.progress)
    }

    @Test fun releaseOpensOrReturnsByTheCallersRule() {
        val m = model()
        m.drag(-300f)
        assertEquals(HomeSwipe.Event.Open, m.release(-10f) { true })
        assertFalse(m.active)
        m.drag(-20f)
        assertEquals(HomeSwipe.Event.Return, m.release(0f) { false })
        assertNull(m.release(0f) { true }) // nothing was tracking
    }

    @Test fun downwardLeftoverOpensTheShadeOncePerGesture() {
        val m = model()
        assertNull(m.drag(30f).event)
        assertEquals(HomeSwipe.Event.Shade, m.drag(30f).event)
        assertNull(m.drag(100f).event) // not again in the same gesture
        assertEquals(0f, m.drag(100f).consumed) // a downward drag is never consumed (the scroll keeps it)
        m.release(0f) { false }
        m.drag(60f)
        assertFalse(m.active)
    }
}

class HomePagesTest {
    @Test fun oneScreenByDefaultAndPagesAreClamped() {
        assertEquals(1, HomeLayout().sanitized().pages)
        assertEquals(HomeGrid.MAX_PAGES, HomeLayout(pages = 9).sanitized().pages)
        assertEquals(1, HomeLayout(pages = 0).sanitized().pages)
    }

    @Test fun modulesCanLiveOnTheSecondScreen() {
        val two = HomeLayout(pages = 2).sanitized()
        val clock = two.modules.first { it.type == "clock" }
        val moved = HomeGrid.move(two, clock.id, 0, two.gridRows) // first row of screen 2
        assertEquals(two.gridRows, moved.modules.first { it.id == clock.id }.row)
        // Beyond the last screen is refused.
        assertEquals(two, HomeGrid.move(two, clock.id, 0, two.totalRows))
    }

    @Test fun removingAScreenBringsItsModulesBackIntoFreeSpace() {
        val two = HomeLayout(pages = 2).sanitized()
        val clock = two.modules.first { it.type == "clock" }
        val onSecond = HomeGrid.move(two, two.modules.first { it.type == "focus" }.id, 0, two.gridRows)
        val back = onSecond.copy(pages = 1).sanitized()
        back.modules.filter { it.visible && it.isPlaced }.forEach { assertTrue(it.rect.fitsIn(back.gridColumns, back.gridRows)) }
        assertEquals(clock.rect, back.modules.first { it.id == clock.id }.rect)
    }
}

class HomeWidgetsConfigTest {
    @Test fun widgetsAreClampedDeduplicatedCappedAndSurviveARoundTrip() {
        val many = (1..20).map { HomeWidget(it, "pkg/.W$it", heightDp = if (it == 1) 9000f else 180f) } + HomeWidget(2, "dup", 120f)
        val home = HomeLayout(widgets = many).sanitized()
        assertEquals(HomeLayout.MAX_WIDGETS, home.widgets.size)
        assertEquals(480f, home.widgets.first().heightDp)
        assertEquals("pkg/.W2", home.widgets[1].provider) // the first of two equal ids wins
        val config = LauncherConfig(home = home)
        assertEquals(home.widgets, ConfigCodec.decode(ConfigCodec.encode(config)).home.widgets)
    }

    @Test fun oldConfigsHaveNoWidgetsAndOneScreen() {
        val decoded = ConfigCodec.decode(ConfigCodec.encode(LauncherConfig()))
        assertTrue(decoded.home.widgets.isEmpty())
        assertEquals(1, decoded.home.pages)
    }
}
