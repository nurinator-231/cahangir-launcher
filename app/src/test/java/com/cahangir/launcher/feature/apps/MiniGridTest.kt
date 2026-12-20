package com.cahangir.launcher.feature.apps

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A folder's face in the Apps panel: the panel measures each row by its intrinsic height. APK #119 used a
 * SubcomposeLayout there, which cannot answer that and closed the launcher at start; this must lay out without throwing,
 * stay square, and shrink evenly in a short cell.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class MiniGridTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun folderFaceInAnIntrinsicHeightRow() {
        compose.setContent {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Box(Modifier.weight(1f).fillMaxHeight().testTag("full")) { MiniGrid(emptyList(), 56.dp) }
                Box(Modifier.weight(1f).height(40.dp).testTag("short")) { MiniGrid(emptyList(), 56.dp) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("full").assertHeightIsEqualTo(56.dp)
    }

    @Test fun folderFaceShrinksEvenlyInAShortCell() {
        compose.setContent {
            Box(Modifier.size(80.dp, 40.dp)) { Box(Modifier.testTag("face")) { MiniGrid(emptyList(), 56.dp) } }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("face").assertHeightIsEqualTo(40.dp).assertWidthIsEqualTo(40.dp)
    }
}
