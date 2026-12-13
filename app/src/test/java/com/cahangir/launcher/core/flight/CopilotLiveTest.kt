package com.cahangir.launcher.core.flight

import com.cahangir.launcher.core.cahangir.UrlConnectionTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * End-to-end against a REAL running Cahangir Copilot (skipped unless COPILOT_URL is set), e.g.
 *
 *   python tools/fake_esp32.py --port 8081 --target 25@+15 --invalid 999@60     (in cahangir-copilot)
 *   CAHANGIR_ESP32_MODE=http CAHANGIR_ESP32_URL=http://127.0.0.1:8081 python -m copilot.desktop --headless
 *   COPILOT_URL=http://127.0.0.1:8765 COPILOT_ESP32_STOP=<cmd> ./gradlew testDebugUnitTest --tests '*CopilotLiveTest*'
 *
 * Loopback needs no token. With COPILOT_ESP32_STOP set, the test stops the stand-in device and checks that the
 * phone sees STALE, then DISCONNECTED, never LIVE, with the last real frame kept.
 */
class CopilotLiveTest {
    private val url = System.getenv("COPILOT_URL")

    @Test fun liveCopilotEndToEnd() {
        assumeTrue("COPILOT_URL not set", !url.isNullOrBlank())
        val api = CopilotApi(UrlConnectionTransport(), url!!, { null })
        val health = api.health()
        assertTrue(health.ok)
        assertFalse(health.authRequired)                 // loopback

        val c = FlightController(elapsedMs = System::currentTimeMillis)
        c.configure(api, url, false)
        repeat(6) { c.tick() }                            // every endpoint at least once
        val s = c.state.value
        assertEquals(CopilotLink.ONLINE, s.link)
        val snap = s.snapshot!!
        assertEquals(LinkStatus.CONNECTED, snap.status)
        assertTrue(snap.live)
        assertFalse(snap.simulated)
        val f = snap.frame!!
        assertEquals(25.0, f.nearestCm!!, 0.0)
        assertEquals(15.0, f.nearestBearingDeg!!, 0.0)
        assertEquals(Zone.NEAR, snap.zone)
        assertEquals("999", f.points.single { it.status == PointStatus.INVALID }.raw)
        assertTrue(s.simulation!!.simulated)
        assertTrue(s.diagnostics!!.serviceRunning)
        assertTrue(s.events.any { it.message.contains("connected") })

        val stop = System.getenv("COPILOT_ESP32_STOP") ?: return
        ProcessBuilder("sh", "-c", stop).inheritIO().start().waitFor()
        Thread.sleep(3_600)
        c.tick()
        val stale = c.state.value.snapshot!!
        assertEquals(LinkStatus.STALE, stale.status)
        assertFalse(stale.live)
        assertEquals(Zone.NONE, stale.zone)
        assertEquals(25.0, stale.frame!!.nearestCm!!, 0.0)   // last real frame, shown as old
        Thread.sleep(3_000)
        c.tick()
        val gone = c.state.value.snapshot!!
        assertEquals(LinkStatus.DISCONNECTED, gone.status)
        assertFalse(gone.live)
        repeat(4) { c.tick() }
        assertTrue(c.state.value.events.any { it.message.contains("disconnected") })

        val start = System.getenv("COPILOT_ESP32_START") ?: return
        ProcessBuilder("sh", "-c", start).inheritIO().start()
        Thread.sleep(2_000)
        c.tick()
        assertEquals(LinkStatus.CONNECTED, c.state.value.snapshot!!.status)
        repeat(2) { c.tick() }
        assertTrue(c.state.value.events.any { it.message.contains("reconnected") })
    }
}
