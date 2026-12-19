package com.cahangir.launcher.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LiquidConfigTest {
    @Test fun defaultsAreTheValuesTheUserPicked() {
        val l = LiquidConfig()
        assertEquals(GlassMode.REGULAR, l.mode)
        assertEquals(1f, l.refraction)
        assertEquals(23f, l.bezel)
        assertEquals(1f, l.frost)
        assertEquals(0.04f, l.dispersion)
        assertEquals(1f, l.elevation)
        assertFalse(l.ownWallpaper)
    }

    @Test fun olderConfigWithoutLiquidGetsTheDefaults() {
        val c = ConfigCodec.decode("""{"theme":{"preset":"OCEAN_BLUE","glassDepth":0.8}}""")
        assertEquals(LiquidConfig(), c.theme.liquid)
        assertEquals(0.8f, c.theme.glassDepth)
    }

    @Test fun outOfRangeLiquidValuesAreClamped() {
        val c = ConfigCodec.decode("""{"theme":{"liquid":{"refraction":9,"bezel":-4,"frost":500,"dispersion":2,"elevation":-1,"mode":"PLASMA"}}}""")
        assertEquals(2f, c.theme.liquid.refraction)
        assertEquals(6f, c.theme.liquid.bezel)
        assertEquals(24f, c.theme.liquid.frost)
        assertEquals(0.3f, c.theme.liquid.dispersion)
        assertEquals(0f, c.theme.liquid.elevation)
        assertEquals(GlassMode.REGULAR, c.theme.liquid.mode)
    }

    @Test fun liquidSurvivesARoundTrip() {
        val c = LauncherConfig(theme = ThemeConfig(liquid = LiquidConfig(mode = GlassMode.CLEAR, bezel = 30f, ownWallpaper = true, wallpaperStamp = 42L))).sanitized()
        assertEquals(c, ConfigCodec.decode(ConfigCodec.encode(c)))
    }
}
