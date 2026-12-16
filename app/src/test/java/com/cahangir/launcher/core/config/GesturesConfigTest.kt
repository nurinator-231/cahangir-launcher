package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.jsonObject

class GesturesConfigTest {
    @Test fun defaultsKeepTheOldSwipeDownAndAddDoubleTapLock() {
        val g = GesturesConfig()
        assertEquals(GestureAction.NOTIFICATIONS, g.setup(HomeGesture.SWIPE_DOWN).action)
        assertEquals(GestureAction.LOCK_SCREEN, g.setup(HomeGesture.DOUBLE_TAP).action)
        assertFalse(g.setup(HomeGesture.SWIPE_LEFT).active)
        assertTrue(g.needsService)
    }

    @Test fun withReplacesOnlyThatGesture() {
        val g = GesturesConfig().with(HomeGesture.SWIPE_RIGHT, GestureSetup(GestureAction.PLAN))
        assertEquals(GestureAction.PLAN, g.swipeRight.action)
        assertEquals(GestureAction.NOTIFICATIONS, g.swipeDown.action)
        assertFalse(g.with(HomeGesture.DOUBLE_TAP, GestureSetup()).needsService)
    }

    @Test fun openAppWithoutAnAppDoesNothing() {
        assertFalse(GestureSetup(GestureAction.OPEN_APP).active)
        assertTrue(GestureSetup(GestureAction.OPEN_APP, AppKey("p", "c", 0)).active)
    }

    @Test fun sidewaysSwipeNeedsDistanceAndDirection() {
        assertNull(GesturesConfig.horizontal(50f, 0f, 100f))
        assertEquals(HomeGesture.SWIPE_LEFT, GesturesConfig.horizontal(-150f, 10f, 100f))
        assertEquals(HomeGesture.SWIPE_RIGHT, GesturesConfig.horizontal(150f, 0f, 100f))
        // Mostly vertical: not a sideways swipe.
        assertNull(GesturesConfig.horizontal(150f, 140f, 100f))
    }

    @Test fun configsWithoutGesturesDecodeToTheDefaults() {
        val full = ConfigCodec.json.parseToJsonElement(ConfigCodec.encode(LauncherConfig())).jsonObject
        val old = kotlinx.serialization.json.JsonObject(full - "gestures")
        assertEquals(GesturesConfig(), ConfigCodec.decode(old.toString()).gestures)
    }

    @Test fun unknownActionFallsBackToTheDefault() {
        val full = ConfigCodec.json.parseToJsonElement(ConfigCodec.encode(LauncherConfig())).jsonObject
        val odd = kotlinx.serialization.json.JsonObject(full + ("gestures" to ConfigCodec.json.parseToJsonElement("""{"doubleTap":{"action":"TELEPORT"}}""")))
        val decoded = ConfigCodec.decode(odd.toString())
        assertEquals(GestureAction.NONE, decoded.gestures.doubleTap.action)
    }
}
