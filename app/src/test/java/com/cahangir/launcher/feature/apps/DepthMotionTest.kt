package com.cahangir.launcher.feature.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Home ↔ Applications depth transition must follow the finger's direction (observed on One UI, 2026-12-01). */
class DepthMotionTest {
    private val below = 1f // swipe up opens / swipe down closes
    private val above = -1f // swipe up closes

    @Test fun `endpoints are exact`() {
        assertEquals(LayerPose(1f, 0f, 1f), DepthMotion.apps(1f, below))
        assertEquals(LayerPose(1f, 0f, 1f), DepthMotion.apps(1f, above))
        assertEquals(LayerPose(1f, 0f, 1f), DepthMotion.home(0f, below))
        assertEquals(0f, DepthMotion.apps(0f, below).alpha)
        assertEquals(0f, DepthMotion.home(1f, below).alpha)
        assertEquals(0f, DepthMotion.dim(0f))
        assertEquals(1f, DepthMotion.dim(1f))
    }

    @Test fun `swipe up from home - home moves up, applications comes from below`() {
        val t = 0.4f
        assertTrue(DepthMotion.home(t, below).offset < 0f)
        assertTrue(DepthMotion.apps(t, below).offset > 0f)
    }

    @Test fun `swipe down in applications - grid moves down, home comes from above`() {
        // Closing runs t from 1 towards 0 with travel = below.
        val t = 0.6f
        assertTrue("grid below its place", DepthMotion.apps(t, below).offset > 0f)
        assertTrue("home above its place", DepthMotion.home(t, below).offset < 0f)
    }

    @Test fun `swipe up in applications - grid moves up, home comes from below`() {
        val t = 0.6f
        assertTrue("grid above its place", DepthMotion.apps(t, above).offset < 0f)
        assertTrue("home below its place", DepthMotion.home(t, above).offset > 0f)
    }

    @Test fun `the two directions are mirror images`() {
        for (i in 0..20) {
            val t = i / 20f
            assertEquals(-DepthMotion.apps(t, below).offset, DepthMotion.apps(t, above).offset, 1e-6f)
            assertEquals(-DepthMotion.home(t, below).offset, DepthMotion.home(t, above).offset, 1e-6f)
            assertEquals(DepthMotion.apps(t, below).alpha, DepthMotion.apps(t, above).alpha, 1e-6f)
        }
    }

    @Test fun `continuous and monotonic, so reversing the finger reverses the motion`() {
        var prev = DepthMotion.apps(0f, below)
        var prevHome = DepthMotion.home(0f, below)
        for (i in 1..100) {
            val t = i / 100f
            val a = DepthMotion.apps(t, below)
            val h = DepthMotion.home(t, below)
            assertTrue(a.scale >= prev.scale && a.alpha >= prev.alpha && a.offset <= prev.offset)
            assertTrue(h.scale <= prevHome.scale && h.alpha <= prevHome.alpha && h.offset <= prevHome.offset)
            assertTrue("no jumps", kotlin.math.abs(a.alpha - prev.alpha) < 0.05f && kotlin.math.abs(h.alpha - prevHome.alpha) < 0.05f)
            prev = a; prevHome = h
        }
    }

    @Test fun `the grids never overlap at full strength`() {
        for (i in 0..100) {
            val t = i / 100f
            assertTrue(DepthMotion.apps(t, below).alpha + DepthMotion.home(t, below).alpha <= 1.15f)
        }
    }

    @Test fun `zoom stays subtle`() {
        assertTrue(DepthMotion.apps(0f, below).scale in 0.85f..0.97f)
        assertTrue(DepthMotion.home(1f, below).scale in 0.85f..0.97f)
    }

    @Test fun `panel zoom starts at the panel and ends full screen`() {
        assertEquals(0.4f, PanelZoom.contentScale(0f, 0.4f), 1e-6f)
        assertEquals(1f, PanelZoom.contentScale(1f, 0.4f), 1e-6f)
        assertEquals(0f, PanelZoom.contentAlpha(0f))
        assertEquals(1f, PanelZoom.contentAlpha(1f))
        assertEquals(1f, PanelZoom.homeFade(1f))
    }

    @Test fun `panel zoom swings with the finger and never moves the panel at the ends`() {
        assertEquals(0f, PanelZoom.swing(0f, 1f), 1e-6f)
        assertEquals(0f, PanelZoom.swing(1f, -1f), 1e-6f)
        assertTrue("swipe down: below its path", PanelZoom.swing(0.5f, 1f) > 0f)
        assertTrue("swipe up: above its path", PanelZoom.swing(0.5f, -1f) < 0f)
        assertEquals(-PanelZoom.swing(0.3f, 1f), PanelZoom.swing(0.3f, -1f), 1e-6f)
    }

    @Test fun `panel zoom grows monotonically`() {
        var prev = PanelZoom.contentScale(0f, 0.5f)
        for (i in 1..50) {
            val s = PanelZoom.contentScale(i / 50f, 0.5f)
            assertTrue(s >= prev)
            prev = s
        }
    }
}
