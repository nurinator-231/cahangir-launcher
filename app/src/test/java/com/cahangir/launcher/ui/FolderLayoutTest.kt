package com.cahangir.launcher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderLayoutTest {
    private val bars = Rect(0f, 90f, 0f, 48f)
    private fun open(at: Offset, count: Int, w: Float = 1080f, h: Float = 2340f) =
        FolderLayout(w, h, bars, Rect(at, 250f), count, cellW = 240f, cellH = 290f, head = 180f, foot = 100f, pad = 36f, margin = 30f)

    @Test fun staysOnTheScreenAndOverItsTile() {
        for (x in listOf(0f, 400f, 830f)) for (y in listOf(200f, 900f, 2000f)) for (n in listOf(0, 1, 5, 12, 13, 40)) {
            val f = open(Offset(x, y), n)
            assertTrue("$x $y $n ${f.card}", f.card.left >= 30f && f.card.right <= 1050f && f.card.top >= 120f && f.card.bottom <= 2340f - 78f)
            if (y in 200f..1900f) assertTrue("covers the middle of its tile: $x $y $n ${f.card}", f.card.contains(Offset(x + 125f, y + 125f)))
        }
    }

    @Test fun growsToTheSideThatHasRoom() {
        assertTrue(open(Offset(0f, 900f), 9).card.center.x < 540f)
        assertTrue(open(Offset(830f, 900f), 9).card.center.x > 540f)
        assertTrue(open(Offset(400f, 200f), 9).card.center.y < open(Offset(400f, 1800f), 9).card.center.y)
    }

    @Test fun pagesOnlyWhenNeeded() {
        assertEquals(listOf(3, 1, 1), open(Offset(0f, 900f), 3).let { listOf(it.columns, it.rows, it.pages) })
        assertEquals(listOf(3, 4, 1), open(Offset(0f, 900f), 12).let { listOf(it.columns, it.rows, it.pages) })
        assertEquals(listOf(3, 4, 2), open(Offset(0f, 900f), 13).let { listOf(it.columns, it.rows, it.pages) })
        assertEquals(listOf(5, 2, 2), open(Offset(0f, 300f), 18, w = 2340f, h = 1080f).let { listOf(it.columns, it.rows, it.pages) })
    }
}
