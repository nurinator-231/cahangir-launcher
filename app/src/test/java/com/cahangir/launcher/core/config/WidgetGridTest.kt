package com.cahangir.launcher.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Widgets on the home grid: their app's size rules (in cells), placement next to modules, move and resize. */
class WidgetGridTest {
    // A 4×6 grid on a phone about 384 dp wide: cells of 96 × 100 dp.
    private fun spans(minW: Int, minH: Int, minRW: Int = 0, minRH: Int = 0, maxRW: Int = 0, maxRH: Int = 0, tc: Int = 0, tr: Int = 0, h: Boolean = true, v: Boolean = true) =
        WidgetSpans.compute(minW, minH, minRW, minRH, maxRW, maxRH, tc, tr, h, v, 96f, 100f, 4, 6)

    @Test fun aFixedWidgetKeepsItsSize() {
        val s = spans(180, 180, h = false, v = false)
        assertEquals(SpanSpec(2, 2, 2, 2, 2, 2), s) // not resizable: no "endless resize"
    }

    @Test fun resizeLimitsComeFromTheApp() {
        val s = spans(250, 90, minRW = 90, minRH = 40, maxRW = 300, maxRH = 220)
        assertEquals(3, s.defCols); assertEquals(1, s.defRows)
        assertEquals(1, s.minCols); assertEquals(1, s.minRows)
        assertEquals(3, s.maxCols); assertEquals(2, s.maxRows) // never larger than the app's maximum
    }

    @Test fun targetCellsAndOneDirectionOnly() {
        val s = spans(200, 200, tc = 4, tr = 2, h = true, v = false)
        assertEquals(4, s.defCols); assertEquals(2, s.defRows)
        assertEquals(2, s.minRows); assertEquals(2, s.maxRows) // vertical resizing not allowed
        assertEquals(4, s.maxCols)
        assertEquals(1, WidgetSpans.cells(100, 96f)) // a few dp of slack: made for one cell, stays one cell
    }

    @Test fun widgetsArePlacedAroundModulesAndNeverOverlap() {
        val base = HomeLayout().sanitized()
        val w = HomeWidget(7, "a/b", minCols = 2, minRows = 1, maxCols = 4, maxRows = 3, defCols = 4, defRows = 2)
        val home = HomeGrid.place(base.copy(pages = 2, widgets = listOf(w)))
        val placed = home.widgets.single()
        assertTrue(placed.isPlaced)
        val rects = home.modules.filter { it.visible && it.isPlaced }.map { it.rect } + placed.rect
        for (i in rects.indices) for (j in i + 1 until rects.size) assertTrue("$i/$j overlap", !rects[i].overlaps(rects[j]))
        assertEquals(4 to 2, placed.colSpan to placed.rowSpan)
    }

    @Test fun resizeAndMoveStayWithinTheAppsLimits() {
        val w = HomeWidget(7, "a/b", col = 0, row = 0, colSpan = 2, rowSpan = 2, minCols = 2, minRows = 2, maxCols = 3, maxRows = 3, defCols = 2, defRows = 2)
        val home = HomeLayout(modules = emptyList(), widgets = listOf(w))
        val grown = HomeGrid.resize(home, w.gridId, 9, 9).widgets.single()
        assertEquals(3 to 3, grown.colSpan to grown.rowSpan) // clamped to the maximum, not to the grid
        val shrunk = HomeGrid.resize(home, w.gridId, 1, 1).widgets.single()
        assertEquals(2 to 2, shrunk.colSpan to shrunk.rowSpan) // not below the minimum
        val moved = HomeGrid.move(home, w.gridId, 2, 4).widgets.single()
        assertEquals(2 to 4, moved.col to moved.row)
        assertEquals(home, HomeGrid.move(home, w.gridId, 3, 0)) // would leave the grid: unchanged
    }

    @Test fun anOldStackedWidgetGetsAPlaceOnce() {
        val old = HomeWidget(3, "a/b", heightDp = 180f) // from before widgets were on the grid
        val home = HomeLayout(modules = emptyList(), widgets = listOf(old)).sanitized()
        val w = home.widgets.single()
        assertTrue(w.isPlaced); assertEquals(4, w.colSpan); assertEquals(2, w.rowSpan)
        assertEquals(home, home.sanitized()) // idempotent
        assertEquals(3, HomeWidget.idOf(w.gridId))
    }
}
