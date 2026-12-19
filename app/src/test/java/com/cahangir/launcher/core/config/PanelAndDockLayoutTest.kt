package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun app(n: Int) = AppKey("pkg$n", "pkg$n.Main", 0)

class DockRowsTest {
    private fun sizes(rows: List<IntRange>) = rows.map { it.count() }

    @Test fun autoModeFollowsPreferredDistributionWhenThereIsRoom() {
        val expected = mapOf(
            1 to listOf(1), 2 to listOf(2), 3 to listOf(3), 4 to listOf(4), 5 to listOf(5),
            6 to listOf(3, 3), 7 to listOf(4, 3), 8 to listOf(4, 4), 9 to listOf(5, 4), 10 to listOf(5, 5),
        )
        expected.forEach { (n, rows) ->
            assertEquals("n=$n", rows, sizes(DockRows.layout(n, availableWidthDp = 1000f, cellWidthDp = 66f, mode = DockRowMode.AUTO)))
        }
    }

    @Test fun narrowScreensAddRowsInsteadOfShrinkingIcons() {
        // 200 dp fits three 66 dp cells: never more than three per row, whatever the mode.
        DockRowMode.entries.forEach { mode ->
            (1..10).forEach { n ->
                val rows = DockRows.layout(n, 200f, 66f, mode)
                assertEquals(n, rows.sumOf { it.count() })
                assertTrue("mode=$mode n=$n $rows", rows.all { it.count() <= 3 })
            }
        }
        assertEquals(listOf(3, 3, 2, 2), sizes(DockRows.layout(10, 200f, 66f, DockRowMode.AUTO)))
    }

    @Test fun rowsAreAlwaysBalancedAndContiguous() {
        DockRowMode.entries.forEach { mode ->
            listOf(150f, 260f, 360f, 420f, 800f).forEach { width ->
                (1..10).forEach { n ->
                    val rows = DockRows.layout(n, width, 60f, mode)
                    val s = sizes(rows)
                    assertTrue("$mode $width $n $s", s.max() - s.min() <= 1)
                    assertEquals((0 until n).toList(), rows.flatten())
                }
            }
        }
    }

    @Test fun manualModes() {
        assertEquals(listOf(8), sizes(DockRows.layout(8, 1000f, 60f, DockRowMode.ONE_ROW)))
        assertEquals(listOf(2, 2), sizes(DockRows.layout(4, 1000f, 60f, DockRowMode.TWO_ROWS)))
        assertEquals(listOf(1), sizes(DockRows.layout(1, 1000f, 60f, DockRowMode.TWO_ROWS)))
        // One-row mode on a narrow screen still wraps (minimum icon size is protected).
        assertEquals(listOf(4, 4), sizes(DockRows.layout(8, 250f, 60f, DockRowMode.ONE_ROW)))
    }

    @Test fun dockSanitizeKeepsMinimumIconSize() {
        assertEquals(36f, DockConfig(iconSizeDp = 10f).sanitized().iconSizeDp)
        assertEquals(24f, DockConfig(rowSpacingDp = 99f).sanitized().rowSpacingDp)
    }
}

class AppsPanelConfigTest {
    private val installed = (1..30).map(::app).toSet()

    @Test fun allAppsTileTakesTheLastPosition() {
        val panel = AppsPanelConfig(columns = 4, rows = 2)
        assertEquals(8, panel.capacity)
        assertEquals(7, panel.appSlots)
        val full = AppsPanelConfig(apps = (1..10).map(::app), columns = 4, rows = 2)
        assertEquals((1..7).map(::app), full.visibleApps(installed))
    }

    @Test fun addRespectsSlotsAndDuplicates() {
        var panel = AppsPanelConfig(columns = 3, rows = 1) // 2 app slots + tile
        panel = (panel.add(app(1), installed) as ListEdit.Changed).value
        assertEquals(ListEdit.AlreadyPresent, panel.add(app(1), installed))
        panel = (panel.add(app(2), installed) as ListEdit.Changed).value
        assertEquals(ListEdit.Full, panel.add(app(3), installed))
        assertTrue(panel.initialized)
    }

    @Test fun missingAppsAreHiddenNotDeleted() {
        val panel = AppsPanelConfig(apps = listOf(app(1), app(99), app(2)))
        assertEquals(listOf(app(1), app(2)), panel.visibleApps(installed))
        assertEquals(listOf(app(2), app(1), app(99)), panel.move(app(2), -1, installed).apps)
        assertTrue(app(99) in panel.remove(app(1)).apps)
    }

    @Test fun sanitizeClampsGrid() {
        val c = AppsPanelConfig(columns = 12, rows = 0, iconSizeDp = 5f, apps = listOf(app(1), app(1))).sanitized()
        assertEquals(AppsPanelConfig.MAX_COLUMNS, c.columns)
        assertEquals(AppsPanelConfig.MIN_ROWS, c.rows)
        assertEquals(36f, c.iconSizeDp)
        assertEquals(listOf(app(1)), c.apps)
    }

    @Test fun hiddenAppsToggleAndColumnsClamp() {
        val screen = AppsScreenConfig().toggleHidden(app(1))
        assertEquals(listOf(app(1)), screen.hiddenApps)
        assertTrue(screen.toggleHidden(app(1)).hiddenApps.isEmpty())
        assertEquals(0, AppsScreenConfig(columns = 0).sanitized().columns)
        assertEquals(3, AppsScreenConfig(columns = 1).sanitized().columns)
    }
}

class AllAppsReachabilityTest {
    @Test fun defaultsReachAllAppsThroughThePanel() {
        assertTrue(LauncherConfig().hasVisibleAllAppsEntry())
    }

    @Test fun hidingPanelAndDockButtonRequiresFallback() {
        val noPanel = LauncherConfig().let { it.copy(home = it.home.remove(ModuleType.APPS_PANEL.key)) }
        assertFalse(noPanel.hasVisibleAllAppsEntry())
        assertTrue(noPanel.copy(dock = noPanel.dock.copy(showAllAppsButton = true)).hasVisibleAllAppsEntry())
        assertFalse(noPanel.copy(dock = noPanel.dock.copy(showAllAppsButton = true, visible = false)).hasVisibleAllAppsEntry())
        val hiddenPanel = LauncherConfig().let { c -> c.copy(home = c.home.update(ModuleType.APPS_PANEL.key) { it.copy(visible = false) }) }
        assertFalse(hiddenPanel.hasVisibleAllAppsEntry())
    }
}

class SchemaMigrationTest {
    @Test fun version2LayoutsGainThePanelAndKeepTheirOrder() {
        val v2 = """{"schemaVersion":2,"home":{"modules":[
            {"id":"assistant","type":"assistant"},{"id":"clock","type":"clock","visible":false}]},
            "dock":{"apps":[{"packageName":"a","className":"a.M","userSerial":0}]}}"""
        val c = ConfigCodec.decode(v2)
        assertEquals(CURRENT_SCHEMA_VERSION, c.schemaVersion)
        assertEquals(listOf("assistant", "clock", "apps_panel"), c.home.modules.map { it.id })
        assertFalse(c.home.modules[1].visible)
        assertTrue(c.home.modules[2].visible)
        assertEquals(1, c.dock.apps.size)
    }

    @Test fun migrationIsIdempotent() {
        val v2 = """{"schemaVersion":2,"home":{"modules":[{"id":"apps_panel","type":"apps_panel","visible":false}]}}"""
        val c = ConfigCodec.decode(v2)
        assertEquals(1, c.home.modules.size)
        assertFalse(c.home.modules.single().visible) // the user's choice is kept
        assertEquals(c, ConfigCodec.decode(ConfigCodec.encode(c)))
    }

    @Test fun captionIsSingleLineAndBounded() {
        val c = ClockConfig(caption = "a\nb" + "x".repeat(200)).sanitized()
        assertEquals(ClockConfig.MAX_CAPTION, c.caption.length)
        assertFalse('\n' in c.caption)
    }
}

class FocusSessionTest {
    @Test fun pauseResumeKeepsRemainingTime() {
        val started = FocusState().started(nowMillis = 0L, minutes = 25)
        assertTrue(started.isActive(1_000L))
        val paused = started.paused(nowMillis = 10 * 60_000L)
        assertTrue(paused.isPaused(60 * 60_000L)) // paused time does not run out
        assertFalse(paused.shouldConfirmLaunch("x", 11 * 60_000L)) // not enforced while paused
        assertEquals(15, paused.remainingMinutes(99 * 60_000L))
        val resumed = paused.resumed(nowMillis = 100 * 60_000L)
        assertEquals(115 * 60_000L, resumed.activeUntilMillis)
        assertFalse(resumed.ended().hasSession(100 * 60_000L))
    }

    @Test fun pausingAnInactiveSessionDoesNothing() {
        assertEquals(FocusState(), FocusState().paused(5L))
        assertEquals(FocusState(), FocusState().resumed(5L))
    }
}

class WallpaperTextTest {
    @Test fun textOnWallpaperFollowsTheWallpaperNotTheTheme() {
        val light = ThemeConfig(preset = ThemePreset.LIGHT_MIST)
        val onDark = com.cahangir.launcher.designsystem.ThemeResolver.resolve(light, null, wallpaperDarkText = false)
        val onBright = com.cahangir.launcher.designsystem.ThemeResolver.resolve(light, null, wallpaperDarkText = true)
        assertTrue(onDark.isLight) // cards stay light
        assertTrue(androidx.compose.ui.graphics.Color(0xFFF5F7FA) == onDark.wallpaperText)
        assertTrue(androidx.compose.ui.graphics.Color(0xFF0E1622) == onBright.wallpaperText)
        // Unknown hint: the theme's own choice (unchanged behavior).
        assertEquals(onBright.wallpaperText, com.cahangir.launcher.designsystem.ThemeResolver.resolve(light, null).wallpaperText)
    }
}

class GlassDepthTest {
    @Test fun glassDepthIsClampedAndReachesTokens() {
        assertEquals(1.5f, ThemeConfig(glassDepth = 9f).sanitized().glassDepth)
        assertEquals(0f, ThemeConfig(glassDepth = -1f).sanitized().glassDepth)
        assertEquals(1f, ThemeConfig(glassDepth = Float.NaN).sanitized().glassDepth)
        assertEquals(0.5f, com.cahangir.launcher.designsystem.ThemeResolver.resolve(ThemeConfig(glassDepth = 0.5f), null).glassDepth)
    }
}

class BrightWallpaperGlassTest {
    @Test fun darkGlassGetsDenserOnBrightWallpapers() {
        val r = com.cahangir.launcher.designsystem.ThemeResolver
        val frosted = ThemeConfig(preset = ThemePreset.FROSTED_GLASS)
        assertTrue(r.resolve(frosted, null, wallpaperDarkText = false).glassTop.alpha < 0.6f) // airy on dark wallpapers
        assertTrue(r.resolve(frosted, null, wallpaperDarkText = true).glassTop.alpha >= r.BRIGHT_WALLPAPER_MIN_GLASS - 0.001f)
        // Light presets are unaffected.
        val mist = ThemeConfig(preset = ThemePreset.LIGHT_MIST)
        assertEquals(r.resolve(mist, null, false).glassTop, r.resolve(mist, null, true).glassTop)
    }
}

class FoldersAndOrderTest {
    private data class A(val key: AppKey, val label: String, val t: Long = 0)
    private val apps = listOf(A(app(1), "Alpha", 3), A(app(2), "Bravo", 1), A(app(3), "Charlie", 2), A(app(4), "Delta", 4))
    private fun grid(c: AppsScreenConfig) = com.cahangir.launcher.core.model.AppGrid.build(apps, c, { it.key }, { it.label }, { it.t })
    private fun ids(c: AppsScreenConfig) = grid(c).map { it.id }
    private val id = AppsScreenConfig::appId

    @Test fun createFolderReplacesTheAppInPlace() {
        val base = AppsScreenConfig()
        val c = base.createFolder("x", "Work", app(2), ids(base))
        assertEquals(listOf(id(app(1)), "f:x", id(app(3)), id(app(4))), c.order)
        val folderCell = grid(c.copy(sort = AppSort.CUSTOM))[1] as com.cahangir.launcher.core.model.GridCell.Folder
        assertEquals("Work", folderCell.folder.name)
        assertEquals(listOf("Bravo"), folderCell.apps.map { it.label })
    }

    @Test fun appsLiveInOneFolderOnlyAndEmptiedFoldersDisappear() {
        var c = AppsScreenConfig().createFolder("x", "X", app(1), emptyList()).createFolder("y", "Y", app(2), emptyList())
        c = c.addToFolder("y", app(1)) // moves out of x; x is now empty and removed
        assertEquals(listOf("y"), c.folders.map { it.id })
        assertEquals(listOf(app(2), app(1)), c.folders.single().apps)
        c = c.removeFromFolder(app(2)).removeFromFolder(app(1))
        assertTrue(c.folders.isEmpty())
        assertTrue(c.order.none { it.startsWith("f:") })
    }

    @Test fun deleteFolderReturnsAppsInItsPlace() {
        val base = AppsScreenConfig()
        var c = base.createFolder("x", "X", app(2), ids(base)).addToFolder("x", app(3))
        c = c.deleteFolder("x")
        assertEquals(listOf(id(app(1)), id(app(2)), id(app(3)), id(app(4))), c.order)
        assertTrue(c.folders.isEmpty())
    }

    @Test fun moveSwitchesToCustomAndNewAppsGoLast() {
        val base = AppsScreenConfig()
        val c = base.moveItem(ids(base), id(app(4)), 0)
        assertEquals(AppSort.CUSTOM, c.sort)
        assertEquals(listOf("Delta", "Alpha", "Bravo", "Charlie"), grid(c).map { (it as com.cahangir.launcher.core.model.GridCell.App).item.label })
        val withoutDelta = c.copy(order = c.order.filterNot { it == id(app(1)) })
        assertEquals("Alpha", (grid(withoutDelta).last() as com.cahangir.launcher.core.model.GridCell.App).item.label)
    }

    @Test fun hiddenAndUninstalledFolderAppsAreSkipped() {
        val c = AppsScreenConfig(folders = listOf(AppFolder("x", "X", listOf(app(1), app(99)))), hiddenApps = listOf(app(1)))
        assertTrue(grid(c).none { it is com.cahangir.launcher.core.model.GridCell.Folder })
    }

    @Test fun sanitizeRepairsFolders() {
        val c = AppsScreenConfig(folders = listOf(AppFolder("x", "  ", listOf(app(1))), AppFolder("y", "Y", listOf(app(1), app(2)))), rows = 99).sanitized()
        assertEquals(AppsScreenConfig.DEFAULT_FOLDER_NAME, c.folders[0].name)
        assertEquals(listOf(app(2)), c.folders[1].apps)
        assertEquals(AppsScreenConfig.MAX_ROWS, c.rows)
    }

    @Test fun pagesAreFilledInOrder() {
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5)), com.cahangir.launcher.core.model.AppGrid.pages(listOf(1, 2, 3, 4, 5), 3))
        assertEquals(listOf(emptyList<Int>()), com.cahangir.launcher.core.model.AppGrid.pages(emptyList<Int>(), 3))
    }
}

class DockOneRowTest {
    @Test fun iconsShrinkToStayOnOneRow() {
        // 360 dp wide dock, 50 dp icons, 8 dp of touch padding around each.
        assertEquals(50f, DockRows.oneRowIconDp(6, 360f, 50f, 8f), 0.01f)
        assertEquals(37f, DockRows.oneRowIconDp(8, 360f, 50f, 8f), 0.01f)
        assertEquals(28f, DockRows.oneRowIconDp(10, 360f, 50f, 8f), 0.01f)
        assertEquals(DockRows.MIN_ONE_ROW_ICON_DP, DockRows.oneRowIconDp(20, 360f, 50f, 8f), 0.01f)
        assertEquals(50f, DockRows.oneRowIconDp(0, 360f, 50f, 8f), 0.01f)
    }
}
