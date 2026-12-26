package com.cahangir.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.cahangir.launcher.core.cahangir.Command
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every Cahangir page starts in a window of its own, goes behind on Back, and comes back. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class PageWindowsTest(private val page: Hub) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun pages(): List<Array<Any>> = AWAY_PAGES.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createEmptyComposeRule()
    @Before fun keys() = FakeKeyStore.install()

    @Test fun opensHidesAndComesBack() {
        val intent = CahangirPagesActivity.intentFor(ApplicationProvider.getApplicationContext(), page)
        ActivityScenario.launch<CahangirPagesActivity>(intent).use { scenario ->
            compose.waitForIdle()
            compose.onAllNodes(isRoot()).onFirst().assertExists()
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            compose.onAllNodes(isRoot()).onFirst().assertExists()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PageIntentsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun eachPageIsItsOwnDocument() {
        val intents = AWAY_PAGES.map { CahangirPagesActivity.intentFor(context, it) }
        assertEquals(AWAY_PAGES.size, intents.map { it.data }.toSet().size)
        assertEquals(AWAY_PAGES.toList(), intents.map { CahangirPagesActivity.pageOf(it) })
        assertTrue(intents.all { it.flags and Intent.FLAG_ACTIVITY_NEW_DOCUMENT != 0 && it.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK == 0 })
        // The main menu, Tools, Widgets and Settings stay on home; an unknown name opens nothing of theirs.
        assertNull(CahangirPagesActivity.pageOf(Intent().setData(Uri.fromParts("cahangir-page", "Tools", null))))
        assertNull(CahangirPagesActivity.pageOf(Intent()))
        // A card left in Recents by the version before.
        assertEquals(Hub.Plan, CahangirPagesActivity.pageOf(Intent().putStringArrayListExtra("com.cahangir.launcher.extra.PAGES", arrayListOf("Workspace", "Plan"))))
    }

    @Test fun requestsWaitForTheirPageAndAreHandedOutOnce() {
        assertEquals(Hub.Plan, PageRequests.pageFor(Command.Action.Replan(null)))
        assertEquals(Hub.Tasks, PageRequests.pageFor(Command.Action.OpenItem("tasks", "t1")))
        assertEquals(emptyList<PageRequests.Request>(), PageRequests.take(Hub.Workspace))
        assertEquals(listOf(PageRequests.Request.Replan(null)), PageRequests.take(Hub.Plan))
        assertEquals(emptyList<PageRequests.Request>(), PageRequests.take(Hub.Plan))
        assertEquals(listOf(PageRequests.Request.Item("tasks", "t1")), PageRequests.take(Hub.Tasks))
    }
}

/** Home itself starts (an earlier build crashed at start on the phone). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class HomeStartTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Before fun keys() = FakeKeyStore.install()

    @Test fun homeStarts() {
        ActivityScenario.launch(com.cahangir.launcher.MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onAllNodes(isRoot()).onFirst().assertExists()
        }
    }
}
