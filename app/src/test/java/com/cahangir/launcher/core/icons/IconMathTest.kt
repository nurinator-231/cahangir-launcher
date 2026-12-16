package com.cahangir.launcher.core.icons

import com.cahangir.launcher.core.config.IconsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconMathTest {
    private val filter = """
        <resources>
          <iconback img1="iconback" />
          <item component="ComponentInfo{com.whatsapp/com.whatsapp.Main}" drawable="whatsapp" />
          <item drawable="telegram" component="ComponentInfo{org.telegram.messenger/.DefaultIcon}"/>
          <item component="ComponentInfo{com.whatsapp/com.whatsapp.Other}" drawable="whatsapp_alt" />
          <item component=":LAUNCHER_ACTION_APP_DRAWER" drawable="drawer" />
          <item component="ComponentInfo{com.broken}" drawable="x" />
          <item component="ComponentInfo{com.empty/com.empty.A}" drawable="" />
        </resources>
    """.trimIndent()

    @Test fun readsTheAppFilterAndExpandsShortClassNames() {
        val map = IconMath.parseAppFilter(filter)
        assertEquals("whatsapp", map["com.whatsapp/com.whatsapp.Main"])
        assertEquals("telegram", map["org.telegram.messenger/org.telegram.messenger.DefaultIcon"])
        assertEquals(3, map.size)
    }

    @Test fun lookupPrefersTheExactActivityThenThePackage() {
        val map = IconMath.parseAppFilter(filter)
        assertEquals("whatsapp_alt", IconMath.lookup(map, "com.whatsapp", "com.whatsapp.Other"))
        assertEquals("whatsapp", IconMath.lookup(map, "com.whatsapp", "com.whatsapp.New"))
        assertNull(IconMath.lookup(map, "com.unknown", "A"))
    }

    @Test fun componentKeyRejectsWhatIsNotAComponent() {
        assertNull(IconMath.componentKey(":LAUNCHER_ACTION_APP_DRAWER"))
        assertEquals("a.b/a.b.C", IconMath.componentKey("ComponentInfo{a.b/.C}"))
    }

    @Test fun squircleStaysInsideTheSquareAndTouchesEachEdge() {
        val pts = IconMath.squircle(96)
        assertEquals(96, pts.size)
        assertTrue(pts.all { (x, y) -> x in -0.0001f..1.0001f && y in -0.0001f..1.0001f })
        assertEquals(1f, pts.maxOf { it.first }, 0.001f)
        assertEquals(0f, pts.minOf { it.first }, 0.001f)
        assertEquals(1f, pts.maxOf { it.second }, 0.001f)
        // Fuller than a circle at the corner: the 45° point lies beyond the circle's.
        val corner = pts[12]
        assertTrue(corner.first > 0.5f + 0.3536f)
    }

    @Test fun defaultsKeepTheAppsOwnIcons() {
        assertEquals(IconsConfig(), IconsConfig().sanitized())
        assertNull(IconsConfig(pack = "  ").sanitized().pack)
        assertEquals("com.pack", IconsConfig(pack = " com.pack ").sanitized().pack)
    }
}
