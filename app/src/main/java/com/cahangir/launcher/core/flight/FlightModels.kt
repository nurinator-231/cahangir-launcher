package com.cahangir.launcher.core.flight

/**
 * Flight Mode data, as served by Cahangir Copilot's local API v1 (Copilot repo: docs/API.md).
 * Pure Kotlin. Every value here comes from Copilot; the launcher never invents a measurement.
 *
 * Data flow: ESP32-S3 scanner → Copilot (one poller, read-only GET /d) → /api/v1/... → this app, and
 * Cahangir AIR → Copilot (read-only GET /api/v1/telemetry) → /api/v1/air/status → this app.
 * The launcher never talks to the ESP32 or AIR directly.
 */

/** Connection state words shared by every Cahangir UI (Copilot desktop, Launcher). */
enum class LinkStatus(val wire: String, val label: String) {
    CONNECTED("connected", "LIVE"),
    SIMULATED("simulated", "SIMULATED"),
    STALE("stale", "STALE"),
    DISCONNECTED("disconnected", "DISCONNECTED"),
    NOT_CONFIGURED("not configured", "NOT CONFIGURED"),
    UNKNOWN("unknown", "UNKNOWN");

    companion object {
        fun of(wire: String?): LinkStatus = entries.firstOrNull { it.wire == wire } ?: UNKNOWN
    }
}

enum class PointStatus(val wire: String) {
    VALID("valid"), NO_DETECTION("no detection"), INVALID("invalid");

    companion object {
        fun of(wire: String?): PointStatus = entries.firstOrNull { it.wire == wire } ?: INVALID
    }
}

/** Derived by Copilot from the nearest valid distance: NEAR < 30 cm, FAR 30–50 cm, NONE otherwise. */
enum class Zone(val wire: String) {
    NEAR("near"), FAR("far"), NONE("none");

    companion object {
        fun of(wire: String?): Zone = entries.firstOrNull { it.wire == wire } ?: NONE

        /** Same rule as Copilot's telemetry.distance_zone, used to colour individual points. */
        fun forDistance(cm: Double?, nearBelow: Double = 30.0, farMax: Double = 50.0): Zone = when {
            cm == null || cm <= 0 -> NONE
            cm < nearBelow -> NEAR
            cm <= farMax -> FAR
            else -> NONE
        }
    }
}

data class ScanPoint(
    val servoDeg: Int,
    val bearingDeg: Double,
    /** Only set when [status] is VALID. A device "0" is NO_DETECTION, never a distance. */
    val distanceCm: Double?,
    val status: PointStatus,
    /** For INVALID points: what the device actually sent (diagnostics). */
    val raw: String? = null,
)

data class ScanFrame(
    val receivedAt: Double?,
    val angleDeg: Int,
    val bearingDeg: Double,
    val maxCm: Int,
    val sweepDeg: Int,
    val stepDeg: Int,
    val reverse: Boolean,
    val soundOn: Boolean,
    val toggleCount: Long,
    val nearestCm: Double?,
    val nearestBearingDeg: Double?,
    val points: List<ScanPoint>,
)

data class PointCounts(val valid: Int, val invalid: Int, val noDetection: Int, val total: Int)

data class PollStats(
    val intervalS: Double?,
    val pollsOk: Long,
    val pollsFailed: Long,
    val consecutiveFailures: Long,
    val lastPollAt: Double?,
    val lastPollOk: Boolean?,
    val lastLatencyMs: Double?,
)

data class HistorySample(val time: Double, val angleDeg: Int, val nearestCm: Double?, val zone: Zone, val valid: Int, val invalid: Int)

data class ScannerSnapshot(
    val generatedAt: Double?,
    val status: LinkStatus,
    val live: Boolean,
    val detail: String,
    val source: String,
    val simulated: Boolean,
    val url: String?,
    val lastSuccessAt: Double?,
    /** Seconds since Copilot's last successful ESP32 read, when Copilot built the response. */
    val ageS: Double?,
    val staleAfterS: Double,
    val disconnectAfterS: Double,
    val lastError: String?,
    val zone: Zone,
    val alertZone: Zone,
    val nearBelowCm: Double,
    val farMaxCm: Double,
    /** "increasing" / "decreasing" / "unknown": derived by Copilot, not reported by the device. */
    val direction: String,
    val counts: PointCounts?,
    val polling: PollStats?,
    /** Last real frame (may be old: check [live]). */
    val frame: ScanFrame?,
    val history: List<HistorySample>,
)

enum class EventSeverity { INFO, WARNING, ALERT }

data class FlightEvent(val id: Long, val time: Double, val severity: EventSeverity, val category: String, val message: String)

data class EventsPage(val lastId: Long, val oldestId: Long, val truncated: Boolean, val events: List<FlightEvent>)

data class SimState(
    val simTimeS: Double,
    val phase: String,
    val altitudeFt: Double,
    val airspeedKt: Double,
    val headingDeg: Double,
    val verticalSpeedFpm: Double,
    val latitude: Double,
    val longitude: Double,
)

data class SimContact(val callsign: String, val bearingDeg: Double, val rangeNm: Double, val relativeAltitudeFt: Double)

/** SIMULATED flight data: separate from the scanner, always labelled. */
data class Simulation(val simulated: Boolean, val label: String, val notice: String, val paused: Boolean, val speed: Double, val state: SimState, val contacts: List<SimContact>)

data class Health(
    val ok: Boolean, val service: String, val version: String, val authRequired: Boolean, val paired: Boolean, val scannerStatus: LinkStatus?,
    /** Copilot holds the CahangirAI mesh key (0.4+): phones paired with that server connect without a code. */
    val cahangirMesh: Boolean = false,
    /** Copilot 0.4+: AIR's state (null from older Copilots or when not paired). */
    val airStatus: AirLink? = null,
)

data class Diagnostics(
    val version: String,
    val uptimeS: Double,
    val serviceRunning: Boolean,
    val serviceLastError: String?,
    val lanEnabled: Boolean,
    val port: Int,
    val pairedDevices: Int,
    val requestsServed: Long,
    val requestsRefused: Long,
    val aiStatus: LinkStatus,
    val aiDetail: String,
    val simulationPaused: Boolean,
)

/** Result of POST /api/v1/pair. The token goes straight to the Keystore-backed vault. */
data class PairResponse(val deviceId: String, val name: String, val token: String)

// --- Cahangir AIR -----------------------------------------------------------------------------------------

/**
 * Cahangir AIR link state as Copilot reports it (`GET /api/v1/air/status`, Copilot 0.4+). AIR is one fixed
 * HC-SR04 beam: an ultrasonic distance, not a radar. Copilot polls AIR; the phone only reads Copilot.
 */
enum class AirLink(val wire: String, val label: String) {
    CONNECTED("connected", "LIVE"),
    CONNECTING("connecting", "CONNECTING"),
    /** Link fine, but AIR itself reports a problem (e.g. sensor). */
    DEGRADED("degraded", "DEGRADED"),
    /** A test device that says `simulated: true`. The real AIR firmware never does. */
    SIMULATED("simulated", "SIMULATED"),
    STALE("stale", "STALE"),
    DISCONNECTED("disconnected", "DISCONNECTED"),
    /** AIR answered, but Copilot rejected its data. */
    ERROR("error", "ERROR"),
    NOT_CONFIGURED("not configured", "AIR OFF"),
    UNKNOWN("unknown", "UNKNOWN");

    companion object {
        fun of(wire: String?): AirLink = entries.firstOrNull { it.wire == wire } ?: UNKNOWN
    }
}

/** One AIR sample from Copilot's history. [distanceCm] is null for no target / invalid readings (a gap, never 0). */
data class AirSample(val time: Double, val distanceCm: Double?, val zone: Zone, val reading: String)

data class AirStatus(
    val status: AirLink,
    /** Copilot's verdict: fresh telemetry from AIR (or a labelled test device). */
    val live: Boolean,
    val detail: String,
    val simulated: Boolean,
    /** "LIVE AIR", "SIMULATED (test device)", "AIR - NOT CURRENT". */
    val label: String,
    val configured: Boolean,
    /** The address Copilot reads AIR at (e.g. http://cahangir-air.local), when known. */
    val address: String?,
    val lastSuccessAt: Double?,
    val ageS: Double?,
    val lastError: String?,
    /** Last received distance (may be old: check [live]). Null when the last reading was not valid. */
    val distanceCm: Double?,
    /** Set only while live and the reading is valid (Copilot's rule, never 0 for "nothing"). */
    val currentDistanceCm: Double?,
    val readingValid: Boolean,
    /** "valid", "no target", "no echo", ... as AIR words it. */
    val readingText: String?,
    /** Zone decided by AIR; NONE when not live. */
    val zone: Zone,
    val minCm: Int?,
    val maxCm: Int?,
    val nearBelowCm: Double,
    val farMaxCm: Double,
    val deviceId: String?,
    val firmwareVersion: String?,
    val systemStatus: String?,
    val sensorStatus: String?,
    val wifiStatus: String?,
    val rssiDbm: Int?,
    val history: List<AirSample>,
)
