package com.cahangir.launcher.feature.apps

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeReleaseTest {
    @Test fun aFlingUpOpensFromAnyPosition() = assertTrue(SwipeRelease.opens(0.05f, -2000f))
    @Test fun aFlingDownReturnsEvenWhenAlmostOpen() = assertFalse(SwipeRelease.opens(0.95f, 2000f))
    @Test fun aSlowReleaseOpensOnlyPastTheHalfwayMark() {
        assertFalse(SwipeRelease.opens(0.39f, -300f))
        assertTrue(SwipeRelease.opens(0.4f, 0f))
        assertTrue(SwipeRelease.opens(0.8f, 500f))
    }
}
