package com.cahangir.launcher.feature.cahangir

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The glass "Scan a QR code" popup on Devices: it opens and closes, its buttons lead into the existing flow,
 * and Android Back closes the popup before the Devices page's own Back runs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi") // about a Galaxy S25 screen
class ScanPromptTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf(false)
    private var scans = 0
    private var pastes = 0
    private var pageBacks = 0

    /** Mirrors DevicesPage: the page's Back (here: the launcher's back stack) is registered first. */
    private fun host() {
        compose.setContent {
            BackHandler { pageBacks++ }
            Box {
                Text("Devices page")
                ScanPromptPopup(
                    visible = shown,
                    onScan = { scans++; shown = false },
                    onPaste = { pastes++; shown = false },
                    onDismiss = { shown = false },
                )
            }
        }
    }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun hiddenUntilAsked() {
        host()
        compose.onNodeWithTag(ScanPromptTags.POPUP).assertDoesNotExist()
        shown = true
        compose.onNodeWithText("Scan a QR code").assertIsDisplayed()
        compose.onNodeWithText("Open scanner").assertIsDisplayed()
    }

    @Test
    fun backClosesThePopupBeforeLeavingDevices() {
        host()
        shown = true
        compose.waitForIdle()
        back()
        compose.waitForIdle()
        assertEquals(false, shown)
        assertEquals("the page's Back must not run while the popup is open", 0, pageBacks)
        compose.onNodeWithTag(ScanPromptTags.POPUP).assertDoesNotExist() // exit animation finished
        back()
        compose.waitForIdle()
        assertEquals(1, pageBacks)
    }

    @Test
    fun openScannerLeadsIntoTheExistingFlow() {
        host()
        shown = true
        compose.onNodeWithText("Open scanner").performClick()
        compose.waitForIdle()
        assertEquals(1, scans)
        assertEquals(false, shown)
    }

    @Test
    fun pasteLeadsIntoTheExistingFlow() {
        host()
        shown = true
        compose.onNodeWithText("Paste link").performClick()
        compose.waitForIdle()
        assertEquals(1, pastes)
        assertEquals(false, shown)
    }

    @Test
    fun reopensAfterClosing() {
        host()
        shown = true
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        shown = true
        compose.waitForIdle()
        compose.onNodeWithText("Open scanner").performClick()
        compose.waitForIdle()
        assertEquals(1, scans)
    }

    @Test
    fun notNowAndTheScrimClose() {
        host()
        shown = true
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        assertEquals(false, shown)
        shown = true
        compose.waitForIdle()
        compose.onNodeWithTag(ScanPromptTags.SCRIM).performTouchInput { click(androidx.compose.ui.geometry.Offset(8f, 8f)) } // outside the card
        compose.waitForIdle()
        assertEquals(false, shown)
        assertEquals(0, scans + pastes + pageBacks)
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp-mdpi")
    fun keysStayReachableOnAShortScreen() {
        host()
        shown = true
        compose.onNodeWithText("Paste link").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, pastes)
    }

    @Test
    fun companionIsTheAccentTurnedTowardGreen() {
        val hsv = FloatArray(3)
        val c = companionOf(Color(0xFF9CC3F0)) // Midnight Navy accent
        android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
        assertTrue("hue ${hsv[0]} should be green-teal", hsv[0] in 140f..175f)
        assertEquals(1f, c.alpha, 0.01f)
    }
}
