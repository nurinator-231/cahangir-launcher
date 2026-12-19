package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopTest {
    private val cells = Desktop.Cells(4, 5)
    private fun app(id: String, page: Int = 0, x: Float = 0f, y: Float = 0f) =
        DesktopIcon(id, Desktop.APP, AppKey("p.$id", "C", 0), name = id, page = page, x = x, y = y)

    @Test fun addingFillsCellsInReadingOrderAndOverflowsToTheNextScreen() {
        var list = emptyList<DesktopIcon>()
        repeat(20) { list = Desktop.added(list, app("a$it"), 0, 2, cells)!! }
        assertEquals(0.25f, list[1].x)
        assertEquals(0.2f, list[4].y)
        list = Desktop.added(list, app("next"), 0, 2, cells)!!
        assertEquals(1, list.last().page)
        val full = (0 until 40).fold(emptyList<DesktopIcon>()) { l, n -> Desktop.added(l, app("b$n"), 0, 2, cells) ?: l }
        assertNull(Desktop.added(full, app("x"), 0, 2, cells))
    }

    @Test fun movesSnapAndNeverStackWithSnapping() {
        val list = listOf(app("a"), app("b", x = 0.25f))
        // a dropped right on b's cell goes to the nearest free cell instead.
        val m = Desktop.moved(list, setOf("a"), 0.26f, 0f, snap = true, cells)
        val a = m.first { it.id == "a" }
        assertEquals(false, a.x == 0.25f && a.y == 0f)
        // Without snapping, it stays exactly where it was dropped (on the screen).
        val free = Desktop.moved(list, setOf("a"), 0.1f, 0.03f, snap = false, cells)
        assertEquals(0.1f, free.first { it.id == "a" }.x, 0.0001f)
        assertEquals(0.75f, Desktop.moved(list, setOf("a"), 5f, 0f, snap = false, cells).first { it.id == "a" }.x, 0.0001f)
    }

    @Test fun lassoAndTidy() {
        val list = listOf(app("c", x = 0.5f), app("a"), app("b", x = 0.25f, y = 0.2f), app("other", page = 1))
        assertEquals(setOf("a", "b"), Desktop.inBox(list, 0, 0f, 0f, 0.4f, 0.3f, cells))
        val t = Desktop.arranged(list, cells) { it.name }
        assertEquals(0f, t.first { it.id == "a" }.x)
        assertEquals(0.25f, t.first { it.id == "b" }.x)
        assertEquals(0.5f, t.first { it.id == "c" }.x)
        assertEquals(1, t.first { it.id == "other" }.page)
    }
}
