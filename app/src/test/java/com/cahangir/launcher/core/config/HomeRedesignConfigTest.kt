package com.cahangir.launcher.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionLabelMigrationTest {
    private val v3 = """{"schemaVersion":3,
        "home":{"showSectionLabels":true,"moduleSpacingDp":20,"modules":[{"id":"clock","type":"clock"}]},
        "appsPanel":{"showHeader":true,"columns":5},
        "dock":{"iconSizeDp":44}}"""

    @Test fun version3DocumentsHideBothLabelsAndKeepEverythingElse() {
        val c = ConfigCodec.decode(v3)
        assertEquals(CURRENT_SCHEMA_VERSION, c.schemaVersion)
        assertFalse(c.home.showSectionLabels)
        assertFalse(c.appsPanel.showHeader)
        assertEquals(20f, c.home.moduleSpacingDp)
        assertEquals(5, c.appsPanel.columns)
        assertEquals(44f, c.dock.iconSizeDp)
        assertEquals(listOf("clock"), c.home.modules.map { it.id }.filter { it == "clock" })
    }

    @Test fun version4DocumentsAreNotTouched() {
        // A user who switched the labels back on after the migration keeps them on.
        val v4 = """{"schemaVersion":4,"home":{"showSectionLabels":true},"appsPanel":{"showHeader":true}}"""
        val c = ConfigCodec.decode(v4)
        assertTrue(c.home.showSectionLabels)
        assertTrue(c.appsPanel.showHeader)
    }

    @Test fun migrationIsIdempotentAndRoundTrips() {
        val once = ConfigCodec.decode(v3)
        assertEquals(once, ConfigCodec.decode(ConfigCodec.encode(once)))
    }

    @Test fun documentsWithoutThoseSectionsGetTheNewDefaults() {
        val c = ConfigCodec.decode("""{"schemaVersion":3}""")
        assertFalse(c.home.showSectionLabels)
        assertFalse(c.appsPanel.showHeader)
    }

    @Test fun version2DocumentsRunBothSteps() {
        val v2 = """{"schemaVersion":2,"home":{"showSectionLabels":true,"modules":[{"id":"clock","type":"clock"}]},"appsPanel":{"showHeader":true}}"""
        val c = ConfigCodec.decode(v2)
        assertTrue(c.home.modules.any { it.type == ModuleType.APPS_PANEL.key }) // step 2 → 3
        assertFalse(c.home.showSectionLabels) // step 3 → 4
        assertFalse(c.appsPanel.showHeader)
    }

    @Test fun newConfigsHideLabelsAndAllAppsStaysReachable() {
        val c = LauncherConfig()
        assertFalse(c.home.showSectionLabels)
        assertFalse(c.appsPanel.showHeader)
        // The All apps tile lives in the panel grid, not in its title: hiding the title changes nothing.
        assertTrue(c.hasVisibleAllAppsEntry())
    }
}

class DockHeightTest {
    @Test fun rowHeightIsNeverBelowTheIcon() {
        val flat = DockConfig(iconSizeDp = 50f, verticalPaddingDp = 0f, showLabels = false)
        assertEquals(66f, flat.rowHeightDp(), 0.001f) // 50 icon + 16 item padding
        listOf(0.8f, 1f, 1.2f).forEach { scale -> assertTrue(flat.rowHeightDp(scale) > flat.iconSizeDp) }
    }

    @Test fun heightGrowsWithPaddingAndLabels() {
        val base = DockConfig(iconSizeDp = 50f, verticalPaddingDp = 6f, showLabels = false)
        assertEquals(78f, base.rowHeightDp(), 0.001f) // 66 + 2 × 6
        assertEquals(base.rowHeightDp() + 2 * 10f, base.copy(verticalPaddingDp = 16f).rowHeightDp(), 0.001f)
        assertTrue(base.copy(showLabels = true).rowHeightDp() > base.rowHeightDp())
    }

    @Test fun theHeightControlStaysClamped() {
        assertEquals(24f, DockConfig(verticalPaddingDp = 99f).sanitized().verticalPaddingDp)
        assertEquals(0f, DockConfig(verticalPaddingDp = -5f).sanitized().verticalPaddingDp)
    }
}
