package com.cahangir.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentAppsTest {
    @Test fun latestFirstEachOnceWithoutTheLauncher() {
        val opened = listOf("a" to 1L, "b" to 2L, "a" to 5L, "own" to 6L, "com.android.systemui" to 7L, "c" to 3L)
        assertEquals(listOf("a", "c", "b"), RecentApps.order(opened, exclude = setOf("own")))
    }

    @Test fun limitAndMerge() {
        val usage = (1..12).map { "p$it" to it.toLong() }
        val launcher = listOf("x" to 100L)
        val list = RecentApps.order(RecentApps.merge(usage, launcher), emptySet())
        assertEquals(RecentApps.LIMIT, list.size)
        assertEquals("x", list.first())
        assertEquals("p12", list[1])
    }
}

class NestedFoldersTest {
    private fun k(n: String) = AppKey(n, "$n.Main", 0)
    private val base = com.cahangir.launcher.core.config.AppsScreenConfig(
        folders = listOf(
            com.cahangir.launcher.core.config.AppFolder("a", "Study", listOf(k("pdf"))),
            com.cahangir.launcher.core.config.AppFolder("b", "Math", listOf(k("calc"))),
            com.cahangir.launcher.core.config.AppFolder("c", "Games", listOf(k("chess"))),
        ),
        order = listOf("f:a", "f:b", "f:c"),
    )

    @Test fun nestAndUnnest() {
        val n = base.nestFolder("b", "a")
        assertEquals("a", n.folder("b")?.parent)
        assertEquals(listOf("f:a", "f:c"), n.order)
        assertEquals(listOf("b", "a"), n.pathOf("b").map { it.id })
        val back = n.unnestFolder("b")
        assertEquals(null, back.folder("b")?.parent)
        assertEquals(listOf("f:a", "f:b", "f:c"), back.order)
    }

    @Test fun noLoopsAndAtMostThreeLevels() {
        val n = base.nestFolder("b", "a").nestFolder("c", "b")
        assertEquals(listOf("c", "b", "a"), n.pathOf("c").map { it.id })
        assertEquals(n, n.nestFolder("a", "c")) // a loop
        val four = n.createSubfolder("c", "d", "Deep")
        assertEquals(null, four.folder("d")) // a fourth level
        // A loop written by hand is cut by sanitized().
        val loop = base.copy(folders = base.folders.map { if (it.id == "a") it.copy(parent = "b") else if (it.id == "b") it.copy(parent = "a") else it }).sanitized()
        assertTrue(loop.folders.any { it.parent == null && it.id in setOf("a", "b") })
    }

    @Test fun emptyingAndDeleting() {
        val n = base.nestFolder("b", "a")
        // The app leaves the inner folder for the outer one; the inner folder stays (to be filled again).
        val out = n.removeFromFolder(k("calc"))
        assertEquals(listOf(k("pdf"), k("calc")), out.folder("a")?.apps)
        assertTrue(out.folder("b") != null)
        // Deleting the inner folder gives its apps to the outer one.
        val del = n.deleteFolder("b")
        assertEquals(listOf(k("pdf"), k("calc")), del.folder("a")?.apps)
        // Deleting the outer folder: its apps return to the grid, the inner folder becomes top-level.
        val top = n.deleteFolder("a")
        assertEquals(null, top.folder("b")?.parent)
        assertEquals(listOf("a:" + k("pdf").encode(), "f:b", "f:c"), top.order)
        // The outer folder keeps showing while only the inner one holds apps.
        val onlyInner = n.removeFromFolder(k("pdf")).removeFromFolder(k("pdf"))
        val cells = AppGrid.build(listOf(k("pdf"), k("calc"), k("chess")), onlyInner, { it }, { it.packageName }, { 0L })
        assertTrue(cells.any { it is GridCell.Folder && it.folder.id == "a" })
        assertTrue(cells.none { it is GridCell.Folder && it.folder.id == "b" })
    }
}
