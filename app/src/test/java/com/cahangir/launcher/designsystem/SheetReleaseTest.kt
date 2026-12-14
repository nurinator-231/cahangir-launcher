package com.cahangir.launcher.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetReleaseTest {
    @Test fun aShortPullSpringsBackAndALongOneCloses() {
        assertFalse(SheetRelease.shouldDismiss(offset = 100f, height = 1000f, velocityY = 0f))
        assertTrue(SheetRelease.shouldDismiss(offset = 400f, height = 1000f, velocityY = 0f))
    }

    @Test fun aFlickDecidesWhateverTheDistance() {
        assertTrue(SheetRelease.shouldDismiss(offset = 20f, height = 1000f, velocityY = 2000f))
        // Pulled far, then flicked back up: the user changed their mind, the sheet stays.
        assertFalse(SheetRelease.shouldDismiss(offset = 700f, height = 1000f, velocityY = -2000f))
    }

    @Test fun anUnmeasuredSheetNeverCloses() {
        assertFalse(SheetRelease.shouldDismiss(offset = 50f, height = 0f, velocityY = 5000f))
    }

    @Test fun theScrimFadesWithThePull() {
        assertEquals(1f, SheetRelease.scrim(0f, 800f), 0f)
        assertEquals(0.5f, SheetRelease.scrim(400f, 800f), 0.0001f)
        assertEquals(0f, SheetRelease.scrim(900f, 800f), 0f)
    }
}
