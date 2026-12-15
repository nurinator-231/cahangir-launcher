package com.cahangir.launcher.feature.flight

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import com.cahangir.launcher.core.flight.CopilotLink
import com.cahangir.launcher.core.flight.FlightParser
import com.cahangir.launcher.core.flight.FlightState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Flight Mode interaction tests on the real composables (Robolectric). Galaxy S25 size: 1080×2340 px at 420 dpi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FlightModeUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 50_000L
    private fun fixture(name: String) = javaClass.getResource("/copilot/$name")!!.readText()

    private fun liveState() = FlightState(
        link = CopilotLink.ONLINE, baseUrl = "http://192.168.4.2:8765", polling = true,
        lastContactElapsedMs = now, lastContactWallMs = 1_700_000_000_000L,
        snapshot = FlightParser.snapshot(fixture("snapshot_live.json")), snapshotReceivedElapsedMs = now,
        events = FlightParser.events(fixture("events.json")).events.reversed(),
        simulation = FlightParser.simulation(fixture("simulation.json")),
        air = FlightParser.air(fixture("air_status_connected.json")), airReceivedElapsedMs = now,
    )

    private var closed = 0
    private var refreshed = 0
    private val actions = FlightActions(onClose = { closed++ }, onRefresh = { refreshed++ }, onPair = { _, _, _ -> }, onClearPair = {}, onForget = {})

    private fun show(state: FlightState, pair: PairUi = PairUi()) {
        compose.setContent { FlightModeContent(state, pair, state.baseUrl, actions, tickClock = false, nowElapsed = { now }) }
        compose.waitForIdle()
    }

    private fun activeLabel() = compose.onNodeWithTag("flight-active-label")

    private fun showRadar() {
        compose.onNodeWithTag("flight-list").performScrollToIndex(1)
        compose.waitForIdle()
    }

    @Test fun opensOnAirFirst() {
        show(liveState())
        compose.onNodeWithTag("section-air").assertIsDisplayed()
        compose.onNodeWithTag("air-beam").assertIsDisplayed()
        activeLabel().assertTextEquals("Cahangir AIR · distance")
        compose.onNodeWithTag("flight-top-status").assertTextEquals("LIVE")
        compose.onNodeWithTag("air-distance").assertTextEquals("42.3 cm")
        compose.onNodeWithTag("air-not-live").assertDoesNotExist()
    }

    @Test fun airOffInCopilotIsSaidPlainlyAndTheScannerStatusShowsOnTheRadar() {
        show(liveState().copy(air = FlightParser.air(fixture("air_status_not_configured.json"))))
        compose.onNodeWithTag("flight-top-status").assertTextEquals("AIR OFF")
        compose.onNodeWithTag("air-not-live").assertIsDisplayed()
        compose.onNodeWithTag("air-distance").assertTextEquals("—")
        showRadar()
        activeLabel().assertTextEquals("Main radar")
        compose.onNodeWithTag("flight-top-status").assertTextEquals("LIVE")
        compose.onNodeWithTag("flight-radar").assertIsDisplayed()
    }

    @Test fun staleAirIsShownAsOldNeverAsLive() {
        show(liveState().copy(airReceivedElapsedMs = now - 10_000, link = CopilotLink.UNREACHABLE, consecutiveFailures = 3))
        compose.onNodeWithTag("flight-top-status").assertTextEquals("STALE")
        compose.onNodeWithTag("air-not-live").assertIsDisplayed()
    }

    @Test fun menuButtonOpensDrawerAndSelectingScrollsActivatesAndCloses() {
        show(liveState())
        compose.onNodeWithTag("flight-drawer").assertDoesNotExist()
        compose.onNodeWithTag("flight-menu").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertIsDisplayed()
        // All eight sections, in order.
        for (key in listOf("air", "radar", "connection", "telemetry", "measurements", "simulation", "events", "diagnostics")) {
            compose.onNodeWithTag("drawer-$key").assertExists()
        }
        compose.onNodeWithTag("drawer-events").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertDoesNotExist()
        compose.onNodeWithTag("section-events").assertIsDisplayed()
        activeLabel().assertTextEquals("Event log")
    }

    @Test fun scrollingUpdatesTheActiveSection() {
        show(liveState())
        compose.onNodeWithTag("flight-list").performScrollToIndex(3)
        compose.waitForIdle()
        activeLabel().assertTextEquals("Live telemetry")
        compose.onNodeWithTag("flight-list").performScrollToIndex(5)
        compose.waitForIdle()
        activeLabel().assertTextEquals("Flight simulation")
        // Fling to the end: the short last panel can still become active.
        repeat(8) { compose.onNodeWithTag("flight-list").performTouchInput { swipeUp() } }
        compose.waitForIdle()
        activeLabel().assertTextEquals("System diagnostics")
    }

    @Test fun edgeSwipeOpensAndSwipeLeftOrScrimTapCloses() {
        show(liveState())
        compose.onNodeWithTag("flight-root").performTouchInput { swipeRight(startX = 4f, endX = width * 0.8f) }
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertIsDisplayed()
        compose.onNodeWithTag("flight-drawer").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertDoesNotExist()
        // A swipe that starts away from the left edge does not open the drawer.
        compose.onNodeWithTag("flight-root").performTouchInput { swipeRight(startX = width * 0.4f, endX = width * 0.95f) }
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertDoesNotExist()
        // Scrim tap closes.
        compose.onNodeWithTag("flight-menu").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("flight-scrim").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.9f, height * 0.5f)) }
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertDoesNotExist()
    }

    @Test fun backClosesTheDrawerFirst() {
        show(liveState())
        compose.onNodeWithTag("flight-menu").performClick()
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag("flight-drawer").assertDoesNotExist()
        assertEquals(0, closed)
    }

    @Test fun staleDataIsShownAsOldNeverAsLive() {
        val state = liveState().copy(snapshot = FlightParser.snapshot(fixture("snapshot_stale.json")))
        show(state)
        showRadar()
        compose.onNodeWithTag("flight-top-status").assertTextEquals("STALE")
        compose.onNodeWithTag("flight-not-live").assertIsDisplayed()
        compose.onNodeWithText("Not live", substring = true).assertIsDisplayed()
    }

    @Test fun liveSnapshotBecomesStaleWhenCopilotStopsAnswering() {
        // Copilot said "live", but its last answer is 10 s old: the phone must not keep calling it live.
        show(liveState().copy(link = CopilotLink.UNREACHABLE, snapshotReceivedElapsedMs = now - 10_000, consecutiveFailures = 3))
        showRadar()
        compose.onNodeWithTag("flight-top-status").assertTextEquals("STALE")
        compose.onNodeWithTag("flight-not-live").assertIsDisplayed()
    }

    @Test fun notConfiguredOffersSetupAndLeadsToTheConnectionForm() {
        show(FlightState())
        compose.onNodeWithTag("flight-top-status").assertTextEquals("NOT CONNECTED")
        compose.onAllNodesWithText("Set up connection").onFirst().performClick()
        compose.waitForIdle()
        activeLabel().assertTextEquals("Scanner connection")
        compose.onNodeWithTag("pair-host").assertIsDisplayed()
    }

    @Test fun simulationIsAlwaysLabelled() {
        show(liveState())
        compose.onNodeWithTag("flight-list").performScrollToIndex(5)
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("SIMULATED", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Simulated flight data from Copilot. Not connected to any aircraft or to the scanner.").assertIsDisplayed()
    }

    @Test fun telemetryShowsDeviceValues() {
        show(liveState())
        compose.onNodeWithTag("flight-list").performScrollToIndex(3)
        compose.waitForIdle()
        compose.onNodeWithTag("tele-angle").assertTextEquals("90°")
    }

    @Test fun panelsReportWhereTheyAreForTheEntrySceneOnlyWhileItAsks() {
        val targets = com.cahangir.launcher.feature.flight.intro.IntroTargets()
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.cahangir.launcher.feature.flight.intro.LocalIntroTargets provides targets) {
                FlightModeContent(liveState(), PairUi(), "http://192.168.4.2:8765", actions, tickClock = false, nowElapsed = { now })
            }
        }
        compose.waitForIdle()
        val top = targets.rects["top"]; val air = targets.rects["s-air"]
        assertTrue("top bar reported", top != null && top.width > 0f && top.height > 0f)
        assertTrue("AIR panel reported below the top bar", air != null && air.top >= top!!.bottom - 1f)
    }
}
