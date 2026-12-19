package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.NewFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every desktop icon has a cell of its own, never on a module or widget; nothing runs over a screen's edge. */
class DesktopPlacesTest {
    private fun app(id: String, page: Int = 0, x: Float = 0f, y: Float = 0f) =
        DesktopIcon(id, Desktop.APP, AppKey("p.$id", "C", 0), name = id, page = page, x = x, y = y)

    private val home = HomeLayout(pages = 2).sanitized()
    private val cells = Desktop.Cells(home.gridColumns, home.gridRows)

    @Test fun newIconsKeepOffModulesAndWidgets() {
        val blocked = Desktop.blocked(home)
        assertTrue(blocked.isNotEmpty())
        var list = emptyList<DesktopIcon>()
        repeat(10) { list = Desktop.added(list, app("a$it"), 0, home.pages, cells, blocked)!! }
        list.forEach { assertFalse("${it.id} on a module", (it.page to Desktop.cell(it, cells)) in blocked) }
        assertEquals(list.size, list.map { it.page to Desktop.cell(it, cells) }.toSet().size)
    }

    @Test fun anIconUnderAModuleMovesToTheNearestFreeCellAndStaysThere() {
        val clock = home.modules.first { it.type == "clock" && it.isPlaced }
        val under = app("x", page = 0, x = clock.col * cells.w, y = clock.row * cells.h)
        val settled = home.copy(desktop = listOf(under)).sanitized()
        val icon = settled.desktop.single()
        assertFalse((icon.page to Desktop.cell(icon, cells)) in Desktop.blocked(settled))
        assertEquals(settled.desktop, settled.sanitized().desktop) // idempotent
    }

    @Test fun twoIconsOnOneCellAreSplit() {
        val free = Desktop.freeCell(emptyList(), 1, cells, Desktop.blocked(home))!!
        val a = app("a", 1, free.first, free.second); val b = app("b", 1, free.first, free.second)
        val out = home.copy(desktop = listOf(a, b)).sanitized().desktop
        assertEquals(2, out.map { it.page to Desktop.cell(it, cells) }.toSet().size)
        assertEquals(free.first, out.first { it.id == "a" }.x) // the first keeps its cell
    }

    @Test fun movesNeverLandOnAModule() {
        // A module on the second screen, and an icon beside it that is dragged onto it.
        val focus = home.modules.first { it.type == "focus" }
        val layout = HomeGrid.move(home, focus.id, 0, home.gridRows)
        val blocked = Desktop.blocked(layout)
        val start = Desktop.freeCell(emptyList(), 1, cells, blocked)!!
        val list = listOf(app("a", 1, start.first, start.second))
        val target = blocked.first { it.first == 1 }.second
        val moved = Desktop.moved(list, setOf("a"), target.first * cells.w - start.first, target.second * cells.h - start.second, true, cells, blocked)
        assertFalse((1 to Desktop.cell(moved.single(), cells)) in blocked)
    }

    @Test fun nothingRunsOverAScreensEdge() {
        assertTrue(HomeGrid.onOnePage(GridRect(0, 4, 2, 2), 6))
        assertFalse(HomeGrid.onOnePage(GridRect(0, 5, 2, 2), 6))
        val w = HomeWidget(9, "a/b", col = 0, row = home.gridRows - 1, colSpan = 4, rowSpan = 2, minCols = 2, minRows = 2, maxCols = 4, maxRows = 3, defCols = 4, defRows = 2)
        val placed = home.copy(widgets = listOf(w)).sanitized().widgets.single()
        assertTrue(placed.isPlaced)
        assertTrue(HomeGrid.onOnePage(placed.rect, home.gridRows))
    }

    @Test fun rollBendsOnlyTheEdges() {
        assertEquals(HomeSections.RollPose.FLAT, HomeSections.rollPose(400f, 200f, 1000f))
        val top = HomeSections.rollPose(-100f, 120f, 1000f)
        assertTrue(top.rotationX > 0f && top.alpha < 1f && top.pivotY == 1f)
        val bottom = HomeSections.rollPose(950f, 120f, 1000f)
        assertTrue(bottom.rotationX < 0f && bottom.pivotY == 0f)
        assertTrue(HomeSections.rollPose(-500f, 100f, 1000f).rotationX <= HomeSections.MAX_ROLL_DEGREES)
    }

    @Test fun newFilesGetFreeNamesAndAValidWordDocument() {
        assertEquals("New text document.txt", NewFiles.uniqueName("New text document", "txt", emptyList()))
        assertEquals("New text document (3).txt", NewFiles.uniqueName("New text document", "txt", listOf("new text document.txt", "New text document (2).txt")))
        assertEquals("Notes.txt", NewFiles.renamed("Notes", "txt"))
        assertEquals("ab.docx", NewFiles.renamed("a/b.docx", "docx"))
        assertNull(NewFiles.renamed("  ", "txt"))
        val names = java.util.zip.ZipInputStream(NewFiles.docxBytes().inputStream()).use { z ->
            generateSequence { z.nextEntry }.map { it.name }.toList()
        }
        assertEquals(listOf("[Content_Types].xml", "_rels/.rels", "word/document.xml"), names)
    }
}
