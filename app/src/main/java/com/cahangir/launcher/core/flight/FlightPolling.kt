package com.cahangir.launcher.core.flight

/**
 * How often Flight Mode asks Copilot for data, and what it shows when answers stop. Pure and unit-tested.
 *
 * Polling only happens while Flight Mode is on screen and the launcher is resumed (the screen starts and
 * stops it). Copilot's own poller reads the ESP32 every 0.25 s; the phone does not need that rate.
 */
object FlightPolling {
    /** Snapshot interval while the scanner is live: smooth enough for the radar, cheap on battery. */
    const val LIVE_MS = 1_000L
    /** Copilot answers but the scanner isn't live (stale/disconnected/off): nothing moves quickly. */
    const val IDLE_MS = 2_500L
    /** Copilot unreachable: 2, 4, 8, then every 15 s (a network change triggers an immediate retry). */
    private val UNREACHABLE_MS = longArrayOf(2_000, 4_000, 8_000, 15_000)

    /** After this long without any answer from Copilot, a "live" snapshot is no longer shown as live. */
    const val RESPONSE_STALE_MS = 3_000L

    fun nextDelayMs(lastSnapshotLive: Boolean?, consecutiveFailures: Int): Long = when {
        consecutiveFailures > 0 -> UNREACHABLE_MS[(consecutiveFailures - 1).coerceIn(0, UNREACHABLE_MS.lastIndex)]
        lastSnapshotLive == true -> LIVE_MS
        else -> IDLE_MS
    }

    /** Secondary endpoints are fetched every Nth snapshot tick. */
    fun eventsDue(tick: Long): Boolean = tick % 2 == 0L
    fun simulationDue(tick: Long): Boolean = tick % 2 == 1L
    fun diagnosticsDue(tick: Long): Boolean = tick % 5 == 0L
    /** History for the measurement chart is heavier; fetch it every 3rd tick. */
    fun historyDue(tick: Long): Boolean = tick % 3 == 0L

    /**
     * The data age the UI shows: Copilot's age at response time plus the time since this phone received it
     * (phone and PC clocks are never compared).
     */
    fun displayedAgeS(ageAtResponseS: Double?, receivedElapsedMs: Long, nowElapsedMs: Long): Double? =
        ageAtResponseS?.let { it + (nowElapsedMs - receivedElapsedMs).coerceAtLeast(0) / 1000.0 }

    /**
     * Whether to present the snapshot as live now. Live only if Copilot said so AND that answer is recent;
     * otherwise the screen shows the last real frame as old data.
     */
    fun effectiveLive(snapshotLive: Boolean, receivedElapsedMs: Long, nowElapsedMs: Long): Boolean =
        snapshotLive && nowElapsedMs - receivedElapsedMs <= RESPONSE_STALE_MS
}
