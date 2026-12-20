package com.cahangir.launcher.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** New items at the pressed cell, a new section after a screen, and where the own wallpaper sits. */
class HomeSpotAndWallpaperTest {
    private fun home(pages: Int = 2) = HomeLayout(modules = emptyList(), gridColumns = 4, gridRows = 6, pages = pages)

    @Test fun aWidgetGoesWhereThePressWas() {
        val r = HomeGrid.findFreeNear(home(), null, 2, 2, 1, 8)
        assertEquals(GridRect(1, 8, 2, 2), r)
    }

    @Test fun aWidgetNearTheEdgeStaysOnThePressedScreen() {
        // Pressed on the last row of screen 0 (row 5): a 2-row widget must not run onto screen 1.
        val r = HomeGrid.findFreeNear(home(), null, 2, 2, 3, 5)!!
        assertEquals(4, r.row); assertEquals(2, r.col)
        assertTrue(HomeGrid.onOnePage(r, 6))
    }

    @Test fun aTakenSpotGivesTheClosestFreeOne() {
        val w = HomeWidget(1, "a/b", col = 0, row = 0, colSpan = 2, rowSpan = 2, minCols = 2, minRows = 2, maxCols = 4, maxRows = 4, defCols = 2, defRows = 2)
        val r = HomeGrid.findFreeNear(home().copy(widgets = listOf(w)), null, 2, 2, 0, 0)
        assertNotNull(r)
        assertTrue(r!!.row / 6 == 0)
        assertTrue(!r.overlaps(w.rect))
    }

    @Test fun aNewSectionPushesLaterScreensDown() {
        val w = HomeWidget(1, "a/b", col = 0, row = 7, colSpan = 2, rowSpan = 2)
        val icon = DesktopIcon("d1", page = 1)
        val l = home().copy(widgets = listOf(w), desktop = listOf(icon), sectionNames = listOf("Work", "Fun"), collapsedSections = listOf(1))
        val out = HomeGrid.insertPage(l, 0)
        assertEquals(3, out.pages)
        assertEquals(13, out.widgets.single().row)
        assertEquals(2, out.desktop.single().page)
        assertEquals(listOf("Work", "", "Fun"), out.sectionNames)
        assertEquals(listOf(2), out.collapsedSections)
        assertEquals(out, HomeGrid.insertPage(out, 0)) // three screens is the most
    }

    @Test fun fillIsTheOldCentreCrop() {
        // A 2000×1000 picture on a 1000×2000 screen: fill shows a 500×1000 band in the middle.
        val r = WallpaperFrame.region(1f, 0.5f, 0.5f, 2000f, 1000f, 1000f, 2000f)
        assertEquals(750f, r.left, 0.01f); assertEquals(0f, r.top, 0.01f)
        assertEquals(500f, r.width, 0.01f); assertEquals(1000f, r.height, 0.01f)
    }

    @Test fun movingStopsAtThePicturesEdge() {
        val r = WallpaperFrame.region(1f, 0f, 0.5f, 2000f, 1000f, 1000f, 2000f)
        assertEquals(0f, r.left, 0.01f)
        val far = WallpaperFrame.region(1f, 1f, 0.5f, 2000f, 1000f, 1000f, 2000f)
        assertEquals(2000f, far.right, 0.01f)
    }

    @Test fun zoomingOutShowsTheWholePicture() {
        val min = WallpaperFrame.minZoom(2000f, 1000f, 1000f, 2000f)
        assertEquals(0.25f, min, 0.001f)
        val r = WallpaperFrame.region(0.01f, 0.9f, 0.9f, 2000f, 1000f, 1000f, 2000f)
        assertEquals(2000f, r.width, 0.5f) // the whole width, centred
        assertEquals(0f, r.left, 0.5f)
    }

    @Test fun aPinchKeepsThePointUnderTheFingers() {
        val pw = 2000f; val ph = 2000f; val sw = 1000f; val sh = 2000f
        val before = WallpaperFrame.region(1f, 0.5f, 0.5f, pw, ph, sw, sh)
        val focusX = 300f; val focusY = 700f
        val px = before.left + focusX * before.width / sw
        val py = before.top + focusY * before.height / sh
        val (z, x, y) = WallpaperFrame.transformed(1f, 0.5f, 0.5f, 0f, 0f, 2f, focusX, focusY, pw, ph, sw, sh)
        assertEquals(2f, z, 0.001f)
        val after = WallpaperFrame.region(z, x, y, pw, ph, sw, sh)
        assertEquals(px, after.left + focusX * after.width / sw, 0.5f)
        assertEquals(py, after.top + focusY * after.height / sh, 0.5f)
    }

    @Test fun anOlderConfigKeepsTheCentreCrop() {
        val c = LiquidConfig().sanitized()
        assertEquals(1f, c.wallpaperZoom); assertEquals(0.5f, c.wallpaperX); assertEquals(0.5f, c.wallpaperY)
        assertEquals(WallpaperFrame.MAX_ZOOM, LiquidConfig(wallpaperZoom = 99f).sanitized().wallpaperZoom)
    }
}
