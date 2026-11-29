package com.cahangir.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for "app icons and names get mixed up after moving apps".
 * The "icon" here is a string so the test needs no PackageManager; the composition behaviour is the same.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppIdentityTest {
    @get:Rule val compose = createComposeRule()

    private val icons = mapOf("calc" to "icon:calc", "maps" to "icon:maps", "mail" to "icon:mail")

    @androidx.compose.runtime.Composable
    private fun Item(app: String) {
        val icon = rememberLoadedFor(app, { icons[it] }) { icons[app] }
        Column(Modifier.testTag("slot-$app")) {
            Text(icon ?: "placeholder", Modifier.testTag("icon-$app"))
            Text(app, Modifier.testTag("label-$app"))
        }
    }

    /** Documents the original defect: the pre-fix code kept the previous app's icon in a reused slot. */
    @Test
    fun oldProduceStatePatternKeptTheStaleIcon() {
        var app by mutableStateOf("calc")
        compose.setContent {
            val a = app
            val icon by androidx.compose.runtime.produceState(icons[a], a) { if (value == null) value = icons[a] }
            Text(icon ?: "placeholder", Modifier.testTag("icon"))
        }
        app = "maps"
        compose.waitForIdle()
        compose.onNodeWithTag("icon").assertTextEquals("icon:calc") // label says maps, icon is still calc's
    }

    @Test
    fun reusedSlotShowsTheNewAppsIconNotThePreviousOne() {
        // One position-based slot whose app changes, exactly like a grid cell after a move without key().
        var app by mutableStateOf("calc")
        compose.setContent { val a = app; Column { Text(rememberLoadedFor(a, { icons[it] }) { icons[a] } ?: "placeholder", Modifier.testTag("icon")) } }
        compose.onNodeWithTag("icon").assertTextEquals("icon:calc")
        app = "maps"
        compose.waitForIdle()
        compose.onNodeWithTag("icon").assertTextEquals("icon:maps")
    }

    @Test
    fun uncachedIconIsLoadedForTheNewKeyAndNeverShowsTheOldOne() {
        val pending = kotlinx.coroutines.CompletableDeferred<String>()
        var app by mutableStateOf("calc")
        compose.setContent {
            val a = app
            val icon = rememberLoadedFor(a, { if (it == "calc") "icon:calc" else null }) { pending.await() }
            Text(icon ?: "placeholder", Modifier.testTag("icon"))
        }
        compose.onNodeWithTag("icon").assertTextEquals("icon:calc")
        app = "mail" // not cached: while loading, the placeholder is shown, never calc's icon
        compose.waitForIdle()
        compose.onNodeWithTag("icon").assertTextEquals("placeholder")
        pending.complete("icon:mail")
        compose.waitForIdle()
        compose.onNodeWithTag("icon").assertTextEquals("icon:mail")
    }

    @Test
    fun keyedRowKeepsIconAndLabelTogetherAfterReorder() {
        var order by mutableStateOf(listOf("calc", "maps", "mail"))
        compose.setContent { Row { order.forEach { a -> key(a) { Item(a) } } } }
        order = listOf("mail", "calc", "maps")
        compose.waitForIdle()
        for (a in listOf("calc", "maps", "mail")) {
            compose.onNodeWithTag("icon-$a").assertTextEquals("icon:$a")
            compose.onNodeWithTag("label-$a").assertTextEquals(a)
        }
    }
}
