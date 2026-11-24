package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppFilter
import com.cahangir.launcher.core.model.AppGrid
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.AppList
import com.cahangir.launcher.core.model.GridCell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun k(n: Int) = AppKey("p$n", "p$n.Main", 0)

class HomeGridTest {
    private val layout = HomeLayout().sanitized()

    private fun rects(l: HomeLayout) = l.modules.filter { it.visible && it.isPlaced }.map { it.rect }

    @Test fun defaultsArePlacedWithoutOverlapInsideTheGrid() {
        val r = rects(layout)
        assertEquals(layout.modules.size, r.size)
        r.forEach { assertTrue(it.fitsIn(layout.gridColumns, layout.gridRows)) }
        for (i in r.indices) for (j in i + 1 until r.size) assertFalse(r[i].overlaps(r[j]))
    }

    @Test fun placeIsIdempotent() = assertEquals(layout, HomeGrid.place(layout))

    @Test fun oldConfigsWithoutPositionsGetPlaced() {
        val old = HomeLayout(modules = HomeLayout.defaultModules()) // all col = -1
        assertTrue(old.sanitized().modules.all { it.isPlaced })
    }

    @Test fun moveIntoAnOccupiedCellIsRejected() {
        val clock = layout.modules.first { it.type == "clock" }
        val focus = layout.modules.first { it.type == "focus" }
        assertEquals(layout, HomeGrid.move(layout, focus.id, clock.col, clock.row))
    }

    @Test fun resizeRespectsLimitsAndNeighbours() {
        val assistant = layout.modules.first { it.type == "assistant" }
        // Assistant is at most 1 row high: asking for 3 is clamped to 1, which is its current size.
        assertEquals(1, HomeGrid.resize(layout, assistant.id, assistant.colSpan, 3).modules.first { it.id == assistant.id }.rowSpan)
        // Shrinking always fits.
        val smaller = HomeGrid.resize(layout, assistant.id, 1, 1)
        assertEquals(1, smaller.modules.first { it.id == assistant.id }.colSpan)
    }

    @Test fun freedSpaceCanBeUsed() {
        val assistant = layout.modules.first { it.type == "assistant" }
        val shrunk = HomeGrid.resize(layout, assistant.id, 1, 1)
        val moved = HomeGrid.move(shrunk, assistant.id, 3, assistant.row)
        assertEquals(3, moved.modules.first { it.id == assistant.id }.col)
    }

    @Test fun conflictingStoredPositionsAreRepaired() {
        val broken = layout.update("focus") { it.copy(col = 0, row = 0) } // on top of the clock
        val fixed = broken.sanitized()
        val r = rects(fixed)
        for (i in r.indices) for (j in i + 1 until r.size) assertFalse(r[i].overlaps(r[j]))
    }

    @Test fun hiddenModulesDoNotTakeSpaceAndComeBackPlaced() {
        val hidden = layout.update("clock") { it.copy(visible = false) }.sanitized()
        assertTrue(HomeGrid.canPlace(hidden, "focus", GridRect(0, 0, 4, 1)))
        val back = hidden.update("clock") { it.copy(visible = true, col = -1) }.sanitized()
        assertTrue(back.modules.first { it.id == "clock" }.isPlaced)
    }

    @Test fun reflowRestoresDefaults() = assertEquals(HomeLayout().sanitized().modules.map { it.rect }, HomeGrid.reflow(layout).modules.map { it.rect })
}

class GamesAndDragFolderTest {
    private data class A(val key: AppKey, val label: String, val category: Int)
    private val apps = listOf(A(k(1), "Alpha", 0), A(k(2), "Beta", -1), A(k(3), "Chess", 0), A(k(4), "Delta", 4))

    @Test fun systemGamesAndUserOverrides() {
        var c = AppsScreenConfig()
        assertTrue(c.isGame(k(1), 0))
        assertFalse(c.isGame(k(2), -1))
        c = c.toggleGame(k(1), 0) // not a game after all
        assertFalse(c.isGame(k(1), 0))
        c = c.toggleGame(k(2), -1) // user marks it
        assertTrue(c.isGame(k(2), -1))
        assertTrue(c.setGame(k(2), -1, true) === c) // already a game: unchanged
    }

    @Test fun gamesLeaveTheMainGridForAGamesTileButSearchFindsThem() {
        val c = AppsScreenConfig()
        val grid = AppGrid.build(apps, c, { it.key }, { it.label }, { 0L }, { c.isGame(it.key, it.category) })
        assertTrue(grid.first() is GridCell.Games)
        assertEquals(2, (grid.first() as GridCell.Games).apps.size)
        assertEquals(listOf("Beta", "Delta"), grid.filterIsInstance<GridCell.App<A>>().map { it.item.label })
        val all = AppList.build(apps, "", AppFilter.All, c.sort, emptySet(), { it.key }, { it.label }, { it.category }, { 0L }, { c.isGame(it.key, it.category) }, true)
        assertEquals(listOf("Beta", "Delta"), all.map { it.label })
        val search = AppList.build(apps, "che", AppFilter.All, c.sort, emptySet(), { it.key }, { it.label }, { it.category }, { 0L }, { c.isGame(it.key, it.category) }, true)
        assertEquals(listOf("Chess"), search.map { it.label })
        val games = AppList.build(apps, "", AppFilter.Games, c.sort, emptySet(), { it.key }, { it.label }, { it.category }, { 0L }, { c.isGame(it.key, it.category) }, true)
        assertEquals(listOf("Alpha", "Chess"), games.map { it.label })
    }

    @Test fun notSeparatedMeansNoGamesTile() {
        val c = AppsScreenConfig(separateGames = false)
        val grid = AppGrid.build(apps, c, { it.key }, { it.label }, { 0L }, { c.isGame(it.key, it.category) })
        assertTrue(grid.none { it is GridCell.Games })
        assertEquals(4, grid.size)
    }

    @Test fun dropAppOnAppCreatesAFolderInTheTargetsPlace() {
        val displayed = listOf(k(1), k(2), k(3), k(4)).map(AppsScreenConfig::appId)
        val c = AppsScreenConfig().createFolderFrom("f1", "Tools", dragged = k(4), target = k(2), displayed = displayed)
        val folder = c.folders.single()
        assertEquals(listOf(k(2), k(4)), folder.apps)
        assertEquals(AppSort.CUSTOM, c.sort)
        assertEquals(listOf(AppsScreenConfig.appId(k(1)), AppsScreenConfig.folderId("f1"), AppsScreenConfig.appId(k(3))), c.order)
    }

    @Test fun dragFromBeforeTheTargetKeepsTheFolderWhereTheTargetWas() {
        val displayed = listOf(k(1), k(2), k(3)).map(AppsScreenConfig::appId)
        val c = AppsScreenConfig().createFolderFrom("f1", "X", dragged = k(1), target = k(3), displayed = displayed)
        assertEquals(listOf(AppsScreenConfig.appId(k(2)), AppsScreenConfig.folderId("f1")), c.order)
    }

    @Test fun droppingOnItselfDoesNothing() {
        val c = AppsScreenConfig()
        assertEquals(c, c.createFolderFrom("f", "X", k(1), k(1), emptyList()))
    }

    @Test fun anAppLeavesItsOldFolderWhenDroppedIntoANewOne() {
        val displayed = listOf(k(1), k(2), k(3)).map(AppsScreenConfig::appId)
        val first = AppsScreenConfig().createFolderFrom("f1", "A", k(2), k(1), displayed)
        val second = first.createFolderFrom("f2", "B", k(2), k(3), listOf(AppsScreenConfig.folderId("f1"), AppsScreenConfig.appId(k(3))))
        // f1 keeps k(1); k(2) moved to the new folder f2 with k(3); an app is never in two folders.
        assertEquals(listOf(k(1)), second.folders.first { it.id == "f1" }.apps)
        assertEquals(listOf(k(3), k(2)), second.folders.first { it.id == "f2" }.apps)
        assertEquals(1, second.folders.count { k(2) in it.apps })
        assertNotEquals(first, second)
    }
}
