package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.config.IconMoves.insertedBefore
import com.cahangir.launcher.core.config.IconMoves.placedAt
import com.cahangir.launcher.core.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun k(n: Int) = AppKey("p$n", "p$n.Main", 0)

class IconMovesTest {
    private val all = (1..20).map(::k).toSet()

    @Test fun placedAtTakesTheTargetsSlotAndShiftsTheRest() {
        val list = listOf(k(1), k(2), k(3), k(4))
        assertEquals(listOf(k(2), k(3), k(1), k(4)), list.placedAt(k(1), k(3)))
        assertEquals(listOf(k(1), k(4), k(2), k(3)), list.placedAt(k(4), k(2)))
        assertEquals(list, list.placedAt(k(9), k(2)))
        assertEquals(list, list.placedAt(k(2), k(2)))
    }

    @Test fun insertedBeforeGoesToTheEndWithoutATarget() {
        assertEquals(listOf(k(1), k(2), k(5)), listOf(k(1), k(2)).insertedBefore(k(5), null))
        assertEquals(listOf(k(5), k(1), k(2)), listOf(k(1), k(2)).insertedBefore(k(5), k(1)))
    }

    @Test fun reorderInsideThePanel() {
        val panel = AppsPanelConfig(apps = listOf(k(1), k(2), k(3)))
        val r = IconMoves.drop(panel, DockConfig(), all, IconZone.PANEL, k(3), IconZone.PANEL, k(1)) as IconMoves.Result.Moved
        assertEquals(listOf(k(3), k(1), k(2)), r.panel.apps)
    }

    @Test fun emptySpaceInTheSamePlaceMovesToTheEndOfTheVisibleIcons() {
        val hidden = k(9) // not installed: keeps its slot behind the visible ones
        val dock = DockConfig(apps = listOf(k(1), k(2), k(3), hidden))
        val r = IconMoves.drop(AppsPanelConfig(), dock, all - hidden, IconZone.DOCK, k(1), IconZone.DOCK, null) as IconMoves.Result.Moved
        assertEquals(listOf(k(2), k(3), k(1), hidden), r.dock.apps)
    }

    @Test fun panelToDockWithRoomMovesTheIcon() {
        val panel = AppsPanelConfig(apps = listOf(k(1), k(2)))
        val dock = DockConfig(apps = listOf(k(5), k(6)), maxApps = 5)
        val r = IconMoves.drop(panel, dock, all, IconZone.PANEL, k(1), IconZone.DOCK, k(6)) as IconMoves.Result.Moved
        assertEquals(listOf(k(2)), r.panel.apps)
        assertEquals(listOf(k(5), k(1), k(6)), r.dock.apps)
    }

    @Test fun fullDockSwapsWithTheIconUnderTheFinger() {
        val panel = AppsPanelConfig(apps = listOf(k(1), k(2)))
        val dock = DockConfig(apps = listOf(k(5), k(6)), maxApps = 2)
        val r = IconMoves.drop(panel, dock, all, IconZone.PANEL, k(2), IconZone.DOCK, k(5)) as IconMoves.Result.Moved
        assertEquals(listOf(k(1), k(5)), r.panel.apps)
        assertEquals(listOf(k(2), k(6)), r.dock.apps)
    }

    @Test fun fullDockOnEmptySpaceSaysFull() {
        val panel = AppsPanelConfig(apps = listOf(k(1)))
        val dock = DockConfig(apps = listOf(k(5), k(6)), maxApps = 2)
        assertTrue(IconMoves.drop(panel, dock, all, IconZone.PANEL, k(1), IconZone.DOCK, null) is IconMoves.Result.Full)
    }

    @Test fun anIconAlreadyInBothPlacesLeavesTheOneItWasDraggedFrom() {
        val panel = AppsPanelConfig(apps = listOf(k(1), k(2)))
        val dock = DockConfig(apps = listOf(k(1), k(6)), maxApps = 2)
        val r = IconMoves.drop(panel, dock, all, IconZone.PANEL, k(1), IconZone.DOCK, k(6)) as IconMoves.Result.Moved
        assertEquals(listOf(k(2)), r.panel.apps)
        assertEquals(listOf(k(1), k(6)), r.dock.apps)
    }

    @Test fun folderReorder() {
        val c = AppsScreenConfig(folders = listOf(AppFolder("a", "A", listOf(k(1), k(2), k(3)))))
        assertEquals(listOf(k(3), k(1), k(2)), c.moveInFolder("a", k(3), k(1)).folders.single().apps)
    }

    @Test fun foldersMoveLikeAppsInTheCustomOrder() {
        val c = AppsScreenConfig(folders = listOf(AppFolder("a", "A", listOf(k(1)))))
        val shown = listOf(AppsScreenConfig.appId(k(4)), AppsScreenConfig.folderId("a"), AppsScreenConfig.appId(k(5)))
        val moved = c.moveItem(shown, AppsScreenConfig.folderId("a"), 0)
        assertEquals(AppsScreenConfig.folderId("a"), moved.order.first())
        assertEquals(AppSort.CUSTOM, moved.sort)
    }
}
