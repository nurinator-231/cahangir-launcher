package com.cahangir.launcher.feature.cahangir

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import com.cahangir.launcher.core.cahangir.JoinProblem
import com.cahangir.launcher.core.cahangir.JoinRequest
import com.cahangir.launcher.feature.cahangir.CahangirViewModel.JoinStage
import com.cahangir.launcher.feature.cahangir.CahangirViewModel.JoinUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The popup a not-yet-connected phone shows on Devices: its own QR code, for a connected device to scan. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class JoinPromptTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var ui by mutableStateOf(JoinUi())
    private val started = mutableListOf<Pair<String, Boolean>>()
    private var useCode = 0
    private var changed = 0
    private var pageBacks = 0
    private var scans = 0
    private var confirms = 0
    private var restarts = 0

    private fun host() = compose.setContent {
        BackHandler { pageBacks++ }
        Box {
            Text("Devices page")
            JoinPromptPopup(ui, { a, l -> started += a to l }, { changed++ }, { useCode++; ui = JoinUi() }, { ui = JoinUi() },
                onScanInvite = { scans++ }, onConfirm = { confirms++ }, onRestart = { restarts++ })
        }
    }

    private fun request() = JoinRequest(
        "pr_0123456789abcdef", "cahangir://pair?v=1&r=pr_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv&f=0123456789abcdef",
        System.currentTimeMillis() + 120_000, 2_000, "0123 4567 89AB CDEF",
    )

    @Test fun addressStageAsksForTheServerThenShowsTheCode() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.ADDRESS)
        compose.onNodeWithText("Add this phone").assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("100.64.0.1:8000")
        compose.onNodeWithText("Show QR code").performScrollTo().performClick()
        assertEquals(listOf("100.64.0.1:8000" to false), started)
    }

    @Test fun itOpensOnScanInviteNotOnTyping() {
        host()
        ui = JoinUi(visible = true)
        compose.onNodeWithText("Add this phone").assertIsDisplayed()
        compose.onNodeWithText("Scan invite").performScrollTo().performClick()
        assertEquals(1, scans)
        compose.onNodeWithText("Enter address").performScrollTo().performClick()
        assertEquals("typing stays possible, second", 1, changed)
    }

    @Test fun aWrongCodeIsExplained() {
        host()
        ui = JoinUi(visible = true, problem = JoinProblem.APPROVAL_CODE)
        compose.onNodeWithText("choose Invite a phone instead", substring = true).assertExists()
    }

    @Test fun theServerIsShownBeforeJoining() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.CONFIRM,
            link = com.cahangir.launcher.core.cahangir.JoinLink.parse("cahangir://join?v=1&u=http%3A%2F%2F100.114.91.32%3A8000&i=pi_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv"))
        compose.onNodeWithText("Join this server?").assertIsDisplayed()
        compose.onNodeWithText("http://100.114.91.32:8000").assertExists()
        compose.onNodeWithText("Join").performScrollTo().performClick()
        assertEquals(1, confirms)
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        assertEquals(1, restarts)
    }

    @Test fun anEmptyAddressSaysWhatIsMissing() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.ADDRESS)
        compose.onNodeWithText("Show QR code").performScrollTo().performClick()
        compose.onNodeWithText("Enter the server address first", substring = true).assertExists()
        assertEquals(emptyList<Pair<String, Boolean>>(), started)
    }

    @Test fun problemsAreShownOnTheAddressStage() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.ADDRESS, problem = JoinProblem.OLD_SERVER, address = "https://x.ts.net")
        compose.onNodeWithText("needs CahangirAI 4.2", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Pairing code").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, useCode)
    }

    @Test fun waitingShowsTheKeyAndTheCountdownAndBackClosesFirst() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.WAITING, request = request(), address = "https://x.ts.net")
        compose.onNodeWithText("Scan to add this phone").assertIsDisplayed()
        compose.onNodeWithText("0123 4567 89AB CDEF").assertExists()
        compose.onNodeWithText("Expires in", substring = true).assertExists()
        compose.onNodeWithText("Change server").performScrollTo().performClick()
        assertEquals(1, changed)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(false, ui.visible)
        assertEquals("Back closed the popup, not the page", 0, pageBacks)
        compose.onNodeWithTag(JoinPromptTags.POPUP).assertDoesNotExist()
    }

    @Test fun expiredOffersANewCodeOnTheSameServer() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.EXPIRED, request = request(), address = "http://192.168.1.5:8000", lan = true)
        compose.onNodeWithText("This code expired").assertIsDisplayed()
        compose.onNodeWithText("Show a new code").performScrollTo().performClick()
        assertEquals(listOf("http://192.168.1.5:8000" to true), started)
    }

    @Test fun connectedClosesByItself() {
        host()
        ui = JoinUi(visible = true, stage = JoinStage.CONNECTED)
        compose.onNodeWithText("Connected").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertEquals(false, ui.visible)
    }
}
