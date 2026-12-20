package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.designsystem.ThemeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun key(n: Int) = AppKey("pkg$n", "pkg$n.Main", 0)

class ConfigCodecTest {
    @Test fun roundTripPreservesEverything() {
        val config = LauncherConfig(
            theme = ThemeConfig(preset = ThemePreset.OCEAN_BLUE, accent = 0xFF123456, cornerScale = 0.5f),
            clock = ClockConfig().withPreset(ClockStylePreset.EDITORIAL).copy(showSeconds = true),
            dock = DockConfig(apps = listOf(key(1), key(2)), maxApps = 8, showLabels = true),
            home = HomeLayout().move("assistant", -2),
        ).sanitized()
        assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
    }

    @Test fun unknownFieldsAndEnumValuesFromNewerVersionsAreTolerated() {
        val json = """{"schemaVersion":99,"futureField":{"x":1},
            "theme":{"preset":"HOLOGRAPHIC","cornerScale":0.5},
            "home":{"modules":[{"id":"w","type":"weather"},{"id":"clock","type":"clock"}]}}"""
        val c = ConfigCodec.decode(json)
        assertEquals(ThemePreset.MIDNIGHT_NAVY, c.theme.preset) // unknown enum → default
        assertEquals(0.5f, c.theme.cornerScale)
        assertEquals(2, c.home.modules.size) // unknown module kept (not rendered), not fatal
        assertEquals(null, c.home.modules.first().moduleType)
    }

    @Test fun outOfRangeValuesAreClamped() {
        val c = ConfigCodec.decode("""{"clock":{"sizeSp":9000,"weight":1234,"opacity":-3},"dock":{"maxApps":50,"iconSizeDp":1}}""")
        assertEquals(140f, c.clock.sizeSp)
        assertEquals(900, c.clock.weight)
        assertEquals(0.3f, c.clock.opacity)
        assertEquals(DockConfig.MAX_APPS, c.dock.maxApps)
        assertEquals(36f, c.dock.iconSizeDp)
    }

    @Test(expected = IllegalArgumentException::class)
    fun garbageIsReportedAsCorruption() {
        ConfigCodec.decode("not json at all {")
    }

    @Test fun missingVersionIsMigratedToCurrent() {
        assertEquals(CURRENT_SCHEMA_VERSION, ConfigCodec.decode("{}").schemaVersion)
    }

    @Test fun userColorsAreForcedOpaque() {
        assertEquals(0xFF123456, ThemeConfig(accent = 0x00123456).sanitized().accent)
    }
}

class LegacyImportTest {
    @Test fun importsModulesAndDock() {
        val legacy = LegacyImport.Snapshot(
            modules = "assistant:1,clock:0,weather:1",
            dock = "pkg1/pkg1.Main#0|pkg2/pkg2.Main#0",
            dockSize = 6,
            dockInitialized = true,
        )
        val c = LegacyImport.apply(LauncherConfig(), legacy)
        assertTrue(c.legacyImported)
        // Modules missing from the legacy list are appended from the defaults (incl. the Applications Panel).
        assertEquals(listOf("assistant", "clock", "focus", "apps_panel"), c.home.modules.map { it.type })
        assertFalse(c.home.modules[1].visible)
        assertEquals(listOf(key(1), key(2)), c.dock.apps)
        assertEquals(6, c.dock.maxApps)
        assertTrue(c.dock.initialized)
    }
}

class ConfigEditSessionTest {
    private val base = LauncherConfig().sanitized()

    @Test fun editUndoRedo() {
        var s = ConfigEditSession.start(base)
        assertFalse(s.isDirty)
        s = s.edit(null) { it.copy(clock = it.clock.copy(showSeconds = true)) }
        assertTrue(s.isDirty && s.canUndo && !s.canRedo)
        s = s.undo()
        assertEquals(base, s.draft)
        assertTrue(s.canRedo)
        s = s.redo()
        assertTrue(s.draft.clock.showSeconds)
    }

    @Test fun sliderDragCoalescesIntoOneUndoStep() {
        var s = ConfigEditSession.start(base)
        listOf(80f, 90f, 100f).forEach { v -> s = s.edit("clock.size") { it.copy(clock = it.clock.copy(sizeSp = v)) } }
        assertEquals(100f, s.draft.clock.sizeSp)
        s = s.undo()
        assertEquals(base, s.draft)
        assertFalse(s.canUndo)
    }

    @Test fun noOpEditDoesNotCreateUndoStep() {
        val s = ConfigEditSession.start(base).edit(null) { it }
        assertFalse(s.canUndo)
    }

    @Test fun newEditClearsRedo() {
        var s = ConfigEditSession.start(base).edit(null) { it.copy(clock = it.clock.copy(showDate = false)) }.undo()
        s = s.edit(null) { it.copy(clock = it.clock.copy(compact = true)) }
        assertFalse(s.canRedo)
    }

    @Test fun undoHistoryIsBounded() {
        var s = ConfigEditSession.start(base)
        repeat(ConfigEditSession.MAX_UNDO + 10) { i -> s = s.edit(null) { it.copy(clock = it.clock.copy(topOffsetDp = i.toFloat() + 1)) } }
        repeat(ConfigEditSession.MAX_UNDO) { s = s.undo() }
        assertFalse(s.canUndo)
    }
}

class DockConfigTest {
    private val installed = (1..20).map(::key).toSet()

    @Test fun maxIsTenAndMinIsOne() {
        assertEquals(10, DockConfig(maxApps = 11).sanitized().maxApps)
        assertEquals(1, DockConfig(maxApps = 0).sanitized().maxApps)
    }

    @Test fun addRespectsLimitAndDuplicates() {
        var dock = DockConfig(maxApps = 2)
        dock = (dock.add(key(1), installed) as DockConfig.AddResult.Added).dock
        assertEquals(DockConfig.AddResult.AlreadyInDock, dock.add(key(1), installed))
        dock = (dock.add(key(2), installed) as DockConfig.AddResult.Added).dock
        assertEquals(DockConfig.AddResult.Full, dock.add(key(3), installed))
    }

    @Test fun uninstalledAppsAreHiddenNotDeletedAndFreeASlot() {
        val dock = DockConfig(apps = listOf(key(1), key(99), key(2)), maxApps = 2)
        assertEquals(listOf(key(1), key(2)), dock.visibleApps(installed))
        assertEquals(DockConfig.AddResult.Full, dock.add(key(3), installed))
        val removed = DockConfig(apps = listOf(key(99)), maxApps = 1)
        assertTrue(removed.add(key(3), installed) is DockConfig.AddResult.Added)
        assertTrue(key(99) in removed.apps)
    }

    @Test fun moveSkipsHiddenEntries() {
        val dock = DockConfig(apps = listOf(key(1), key(99), key(2)))
        assertEquals(listOf(key(2), key(1)), dock.move(key(2), -1, installed).visibleApps(installed))
    }

    @Test fun sanitizeRemovesDuplicates() {
        assertEquals(listOf(key(1)), DockConfig(apps = listOf(key(1), key(1))).sanitized().apps)
    }

    @Test fun rowsAreBalanced() {
        assertEquals(listOf(0 until 5, 5 until 10), DockRows.split(10, 7))
        assertEquals(listOf(0 until 6), DockRows.split(6, 7))
        assertEquals(listOf(0 until 4, 4 until 8, 8 until 11), DockRows.split(11, 4))
        assertEquals(emptyList<IntRange>(), DockRows.split(0, 5))
        assertEquals(1, DockRows.perRow(10f, 60f))
    }
}

class HomeLayoutTest {
    @Test fun defaultsAndOneInstancePerType() {
        val layout = HomeLayout()
        // The Cahangir day widgets are offered (Tools → Add to home), not placed by default.
        assertEquals(listOf(ModuleType.DAY_TIME, ModuleType.NEXT_UP, ModuleType.AGENDA, ModuleType.NEXT_LESSON, ModuleType.TASKS, ModuleType.OCCASIONS), layout.addableTypes())
        val removed = layout.remove("focus")
        assertEquals(listOf(ModuleType.FOCUS, ModuleType.DAY_TIME, ModuleType.NEXT_UP, ModuleType.AGENDA, ModuleType.NEXT_LESSON, ModuleType.TASKS, ModuleType.OCCASIONS), removed.addableTypes())
        assertEquals(layout.modules.size, removed.add(ModuleType.FOCUS).modules.size)
        assertEquals(removed.add(ModuleType.FOCUS), removed.add(ModuleType.FOCUS).add(ModuleType.FOCUS))
    }

    @Test fun duplicateIdsAreRepaired() {
        val broken = HomeLayout(modules = listOf(ModuleInstance("a", "clock"), ModuleInstance("a", "focus")))
        assertEquals(1, broken.sanitized().modules.size)
    }

    @Test fun moveStaysInBounds() {
        val layout = HomeLayout()
        assertEquals(layout, layout.move("clock", -1))
        assertEquals("focus", layout.move("clock", 1).modules.first().id)
    }
}

class ClockConfigTest {
    @Test fun presetsChangeTypographyButKeepFormat() {
        val custom = ClockConfig(hourFormat = HourFormat.H24, showSeconds = true, color = 0xFFAABBCC)
        val elegant = custom.withPreset(ClockStylePreset.ELEGANT)
        assertEquals(ClockFont.SERIF, elegant.font)
        assertEquals(HourFormat.H24, elegant.hourFormat)
        assertTrue(elegant.showSeconds)
        assertEquals(0xFFAABBCC, elegant.color)
        assertEquals(ClockStylePreset.ELEGANT, elegant.preset)
    }

    @Test fun weightSnapsToHundreds() {
        assertEquals(400, ClockConfig(weight = 432).sanitized().weight)
    }
}

class ThemeResolverTest {
    @Test fun everyPresetResolves() {
        ThemePreset.entries.forEach { ThemeResolver.resolve(ThemeConfig(preset = it), null) }
        assertTrue(ThemeResolver.resolve(ThemeConfig(preset = ThemePreset.LIGHT_MIST), null).isLight)
    }

    @Test fun accentOverrideAndAdaptiveWallpaper() {
        val custom = ThemeResolver.resolve(ThemeConfig(accent = 0xFFE6A3A3), null)
        assertEquals(0xFFE6A3A3.toInt(), custom.accent.value.shr(32).toInt())
        val noWallpaper = ThemeResolver.resolve(ThemeConfig(preset = ThemePreset.ADAPTIVE_WALLPAPER), null)
        val red = ThemeResolver.resolve(ThemeConfig(preset = ThemePreset.ADAPTIVE_WALLPAPER), 0xFFCC2222.toInt())
        assertNotEquals(noWallpaper.accent, red.accent)
    }
}
