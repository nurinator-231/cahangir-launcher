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
import com.cahangir.launcher.core.cahangir.JoinLink
import com.cahangir.launcher.feature.cahangir.CahangirViewModel.InviteView
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Devices › Add a device › Invite a phone, on the connected phone: the invite QR and what follows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class InvitePromptTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var invite by mutableStateOf<InviteView?>(null)
    private var again = 0
    private var scanIts = 0
    private var pageBacks = 0

    private fun host() = compose.setContent {
        BackHandler { pageBacks++ }
        Box {
            Text("Devices page")
            InvitePromptPopup(invite, { again++ }, { scanIts++ }, { invite = null })
        }
    }

    private val qr = JoinLink.build("http://100.114.91.32:8000", false, "pi_0123456789abcdef", "AbCdEfGhIjKlMnOpQrStUv")

    @Test fun showsTheInviteAndBackClosesItFirst() {
        host()
        invite = InviteView(qr, "pi_0123456789abcdef", System.currentTimeMillis() + 180_000)
        compose.onNodeWithText("Scan with the new phone").assertIsDisplayed()
        compose.onNodeWithText("Waiting for the new phone").assertExists()
        compose.onNodeWithText("Expires in", substring = true).assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(null, invite)
        assertEquals(0, pageBacks)
        compose.onNodeWithTag(InvitePromptTags.POPUP).assertDoesNotExist()
    }

    @Test fun joinedSaysWhoJoined() {
        host()
        invite = InviteView(qr, "pi_0123456789abcdef", 1, joinedName = "Redmi (Launcher)")
        compose.onNodeWithText("Redmi (Launcher) joined").assertIsDisplayed()
        compose.onNodeWithText("Done").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(null, invite)
    }

    @Test fun expiredOffersANewInvite() {
        host()
        invite = InviteView(qr, "pi_0123456789abcdef", 1, ended = true)
        compose.onNodeWithText("This invite expired").assertIsDisplayed()
        compose.onNodeWithText("New invite").performScrollTo().performClick()
        assertEquals(1, again)
    }

    @Test fun anOlderServerFallsBackToTwoScans() {
        host()
        invite = InviteView(JoinLink.build("http://100.114.91.32:8000", false, null, null), null, null)
        compose.onNodeWithText("needs CahangirAI 4.3", substring = true).assertExists()
        compose.onNodeWithText("Scan its code").performScrollTo().performClick()
        assertEquals(1, scanIts)
    }
}
