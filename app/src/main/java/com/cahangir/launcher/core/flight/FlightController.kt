package com.cahangir.launcher.core.flight

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Phone ↔ Copilot link (not the scanner: that is [ScannerSnapshot.status]). */
enum class CopilotLink {
    /** No Copilot address/token saved yet. */
    NOT_CONFIGURED,
    /** Configured; first answer not received yet. */
    CONNECTING,
    ONLINE,
    /** No answer (off, other network, firewall, timeout). Retrying with backoff. */
    UNREACHABLE,
    /** Copilot answered 401: this phone must pair (again). Polling stops until it does. */
    PAIRING_REQUIRED,
    /** Something answered, but not Copilot API v1. */
    BAD_RESPONSE,
}

data class FlightState(
    val link: CopilotLink = CopilotLink.NOT_CONFIGURED,
    val linkDetail: String? = null,
    val baseUrl: String? = null,
    val encrypted: Boolean = false,
    val polling: Boolean = false,
    val consecutiveFailures: Int = 0,
    /** Phone's elapsed-realtime clock when Copilot last answered successfully. */
    val lastContactElapsedMs: Long? = null,
    val lastContactWallMs: Long? = null,
    val snapshot: ScannerSnapshot? = null,
    val snapshotReceivedElapsedMs: Long = 0,
    val history: List<HistorySample> = emptyList(),
    /** Newest first. */
    val events: List<FlightEvent> = emptyList(),
    val lastEventId: Long = 0,
    val simulation: Simulation? = null,
    /** Cahangir AIR through Copilot (null: no answer yet, or Copilot older than 0.4). */
    val air: AirStatus? = null,
    val airReceivedElapsedMs: Long = 0,
    val airHistory: List<AirSample> = emptyList(),
    /** False once Copilot answered that it has no AIR endpoint (Copilot before 0.4): stop asking. */
    val airSupported: Boolean = true,
    val diagnostics: Diagnostics? = null,
    val copilotVersion: String? = null,
    val requests: Long = 0,
    val failures: Long = 0,
)

/**
 * One Flight Mode session's data, refreshed by [tick]. A single coroutine calls [tick] (the repository's polling
 * loop); the UI only reads [state]. Pure Kotlin, unit-tested with a fake API.
 *
 * Honesty: a failed request never alters the last snapshot's content; it only changes [CopilotLink] and, via
 * [FlightPolling.effectiveLive], how old the data is shown to be. Nothing is invented on failure.
 */
class FlightController(
    private val elapsedMs: () -> Long,
    private val wallMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(FlightState())
    val state: StateFlow<FlightState> = _state.asStateFlow()

    private var api: CopilotApi? = null
    private var tickCount = 0L

    /** Point the session at a Copilot ([api] null = not configured). Clears data from another Copilot. */
    @Synchronized
    fun configure(api: CopilotApi?, baseUrl: String?, encrypted: Boolean) {
        this.api = api
        tickCount = 0
        _state.value = FlightState(
            link = if (api == null) CopilotLink.NOT_CONFIGURED else CopilotLink.CONNECTING,
            baseUrl = baseUrl, encrypted = encrypted,
        )
    }

    fun setPolling(on: Boolean) = _state.update { it.copy(polling = on) }

    /** Delay before the next [tick] (null: don't poll, e.g. pairing needed or not configured). */
    fun nextDelayMs(): Long? {
        val s = _state.value
        if (api == null || s.link == CopilotLink.PAIRING_REQUIRED || s.link == CopilotLink.NOT_CONFIGURED) return null
        val anyLive = s.snapshot?.live == true || s.air?.live == true
        return FlightPolling.nextDelayMs(if (s.snapshot == null && s.air == null) null else anyLive, s.consecutiveFailures)
    }

    /**
     * One polling cycle: snapshot every time, other endpoints on their schedule. Blocking (call off the main
     * thread). Synchronized with [configure], so an answer from a previous Copilot never lands after a switch.
     */
    @Synchronized
    fun tick() {
        val api = api ?: return
        val tick = tickCount++
        try {
            val snap = api.snapshot(history = if (FlightPolling.historyDue(tick)) 240 else 0)
            val now = elapsedMs()
            _state.update {
                it.copy(
                    link = CopilotLink.ONLINE, linkDetail = null, consecutiveFailures = 0,
                    lastContactElapsedMs = now, lastContactWallMs = wallMs(),
                    snapshot = snap, snapshotReceivedElapsedMs = now,
                    history = if (snap.history.isNotEmpty()) snap.history else it.history,
                    requests = it.requests + 1,
                )
            }
            if (_state.value.airSupported) fetchAir(api, tick)
            if (tick == 0L || FlightPolling.eventsDue(tick)) fetchEvents(api)
            if (tick == 0L || FlightPolling.simulationDue(tick)) _state.update { it.copy(simulation = api.simulation(), requests = it.requests + 1) }
            if (FlightPolling.diagnosticsDue(tick)) {
                val d = api.diagnostics()
                _state.update { it.copy(diagnostics = d, copilotVersion = d.version, requests = it.requests + 1) }
            }
        } catch (e: CopilotError) {
            onError(e)
        }
    }

    /**
     * AIR rides on the same tick. Its failure never changes the Copilot link (that is the snapshot's job) and never
     * alters the last AIR answer: the UI ages it with [FlightPolling.effectiveLive].
     */
    private fun fetchAir(api: CopilotApi, tick: Long) {
        try {
            val a = api.air(history = if (FlightPolling.historyDue(tick)) AIR_HISTORY else 0)
            val now = elapsedMs()
            _state.update {
                it.copy(
                    air = a, airReceivedElapsedMs = now, requests = it.requests + 1,
                    airHistory = if (a.history.isNotEmpty()) a.history else it.airHistory,
                )
            }
        } catch (e: CopilotError.Refused) {
            if (e.code == "not_found") _state.update { it.copy(airSupported = false) }
        } catch (e: CopilotError.Http) {
            if (e.code == 404) _state.update { it.copy(airSupported = false) }
        } catch (_: CopilotError) {
            // keep the last AIR answer; it shows its age
        }
    }

    private fun fetchEvents(api: CopilotApi) {
        val s = _state.value
        var page = api.events(since = s.lastEventId, limit = 100)
        var reset = false
        if (page.lastId < s.lastEventId) {
            // Copilot restarted (ids start again at 1): our list belongs to the previous run.
            page = api.events(since = 0, limit = 100)
            reset = true
        }
        _state.update {
            val base = if (reset || page.truncated) emptyList() else it.events
            it.copy(
                events = (page.events.asReversed() + base).distinctBy { e -> e.id }.take(MAX_EVENTS),
                lastEventId = page.lastId, requests = it.requests + 1,
            )
        }
    }

    private fun onError(e: CopilotError) {
        val (link, detail) = when (e) {
            is CopilotError.Unreachable -> CopilotLink.UNREACHABLE to e.reason
            is CopilotError.PairingRequired -> CopilotLink.PAIRING_REQUIRED to null
            is CopilotError.Refused -> (if (e.code == "pairing_required") CopilotLink.PAIRING_REQUIRED else CopilotLink.BAD_RESPONSE) to (e.serverMessage ?: e.code)
            is CopilotError.BadResponse -> CopilotLink.BAD_RESPONSE to e.detail
            is CopilotError.Http -> CopilotLink.BAD_RESPONSE to "HTTP ${e.code}"
        }
        _state.update { it.copy(link = link, linkDetail = detail, consecutiveFailures = it.consecutiveFailures + 1, failures = it.failures + 1) }
    }

    companion object {
        const val MAX_EVENTS = 200
        /** AIR samples for the distance chart (Copilot keeps up to 300). */
        const val AIR_HISTORY = 120
    }
}
