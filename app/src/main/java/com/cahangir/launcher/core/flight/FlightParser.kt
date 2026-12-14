package com.cahangir.launcher.core.flight

import com.cahangir.launcher.core.cahangir.CahangirJson
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Thrown when a Copilot response is not the documented v1 JSON. */
class FlightFormatException(message: String) : Exception(message)

/**
 * Parses Copilot API v1 JSON. Unknown fields are ignored (the API only grows); a missing required
 * field is a [FlightFormatException], never a silently invented default for a measurement.
 */
object FlightParser {
    const val API_VERSION = 1L

    private fun obj(text: String): JsonObject {
        val el = try { CahangirJson.parseToJsonElement(text) } catch (e: Exception) { throw FlightFormatException("not JSON") }
        val o = el as? JsonObject ?: throw FlightFormatException("not a JSON object")
        val v = o.long("api_version")
        if (v != null && v != API_VERSION) throw FlightFormatException("unsupported api_version $v")
        return o
    }

    private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull
    private fun JsonObject.o(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.req(key: String): Double = dbl(key) ?: throw FlightFormatException("missing $key")

    fun snapshot(text: String): ScannerSnapshot = snapshot(obj(text))

    fun snapshot(o: JsonObject): ScannerSnapshot {
        val status = LinkStatus.of(o.str("status") ?: throw FlightFormatException("missing status"))
        val zones = o.o("zones")
        val frame = o.o("frame")?.let { f ->
            ScanFrame(
                receivedAt = f.dbl("received_at"),
                angleDeg = f.req("angle_deg").toInt(),
                bearingDeg = f.req("bearing_deg"),
                maxCm = f.req("max_cm").toInt(),
                sweepDeg = f.req("sweep_deg").toInt(),
                stepDeg = f.req("step_deg").toInt(),
                reverse = f.bool("reverse") ?: false,
                soundOn = f.bool("sound_on") ?: false,
                toggleCount = f.long("toggle_count") ?: 0,
                nearestCm = f.dbl("nearest_cm"),
                nearestBearingDeg = f.dbl("nearest_bearing_deg"),
                points = (f.arr("points") ?: throw FlightFormatException("missing points")).map { pe ->
                    val p = pe as? JsonObject ?: throw FlightFormatException("bad point")
                    val st = PointStatus.of(p.str("status"))
                    ScanPoint(
                        servoDeg = p.req("servo_deg").toInt(),
                        bearingDeg = p.req("bearing_deg"),
                        distanceCm = if (st == PointStatus.VALID) p.dbl("distance_cm") else null,
                        status = if (st == PointStatus.VALID && p.dbl("distance_cm") == null) PointStatus.INVALID else st,
                        raw = (p["raw"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content,
                    )
                },
            )
        }
        val live = (o.bool("live") ?: (status == LinkStatus.CONNECTED || status == LinkStatus.SIMULATED)) && frame != null
        return ScannerSnapshot(
            generatedAt = o.dbl("generated_at"),
            status = status,
            live = live,
            detail = o.str("detail") ?: "",
            source = o.str("source") ?: "none",
            simulated = o.bool("simulated") ?: false,
            url = o.str("url"),
            lastSuccessAt = o.dbl("last_success_at"),
            ageS = o.dbl("age_s"),
            staleAfterS = o.dbl("stale_after_s") ?: 3.0,
            disconnectAfterS = o.dbl("disconnect_after_s") ?: 6.0,
            lastError = o.str("last_error"),
            // Zones only mean something while live (Copilot already enforces this; double-check here).
            zone = if (live) Zone.of(o.str("zone")) else Zone.NONE,
            alertZone = if (live) Zone.of(o.str("alert_zone")) else Zone.NONE,
            nearBelowCm = zones?.dbl("near_below_cm") ?: 30.0,
            farMaxCm = zones?.dbl("far_max_cm") ?: 50.0,
            direction = o.str("direction") ?: "unknown",
            counts = o.o("counts")?.let { c ->
                PointCounts(c.long("valid")?.toInt() ?: 0, c.long("invalid")?.toInt() ?: 0,
                    c.long("no_detection")?.toInt() ?: 0, c.long("total")?.toInt() ?: 0)
            },
            polling = o.o("polling")?.let { p ->
                PollStats(p.dbl("interval_s"), p.long("polls_ok") ?: 0, p.long("polls_failed") ?: 0,
                    p.long("consecutive_failures") ?: 0, p.dbl("last_poll_at"), p.bool("last_poll_ok"), p.dbl("last_latency_ms"))
            },
            frame = frame,
            history = o.arr("history")?.mapNotNull { he ->
                val h = he as? JsonObject ?: return@mapNotNull null
                HistorySample(h.dbl("time") ?: return@mapNotNull null, h.long("angle_deg")?.toInt() ?: 0, h.dbl("nearest_cm"),
                    Zone.of(h.str("zone")), h.long("valid")?.toInt() ?: 0, h.long("invalid")?.toInt() ?: 0)
            } ?: emptyList(),
        )
    }

    /** `GET /api/v1/air/status`: Cahangir AIR, normalized by Copilot. */
    fun air(text: String): AirStatus {
        val o = obj(text)
        val status = AirLink.of(o.str("status") ?: throw FlightFormatException("missing status"))
        val live = o.bool("live") ?: false
        val m = o.o("measurement")
        val d = o.o("device")
        val z = o.o("zones")
        val valid = m?.bool("valid") ?: false
        return AirStatus(
            status = status, live = live, detail = o.str("detail") ?: "", simulated = o.bool("simulated") ?: false,
            label = o.str("label") ?: status.label, configured = o.bool("configured") ?: (status != AirLink.NOT_CONFIGURED),
            address = o.str("address"), lastSuccessAt = o.dbl("last_success_at"), ageS = o.dbl("age_s"),
            lastError = (o["last_error"] as? JsonObject)?.str("message") ?: o.str("last_error"),
            distanceCm = m?.dbl("distance_cm")?.takeIf { valid },
            currentDistanceCm = if (live && valid) m?.dbl("current_distance_cm") else null,
            readingValid = valid,
            readingText = m?.str("status_text") ?: m?.str("status"),
            zone = if (live) Zone.of(m?.str("zone")) else Zone.NONE,
            minCm = m?.dbl("min_cm")?.toInt(), maxCm = m?.dbl("max_cm")?.toInt(),
            nearBelowCm = z?.dbl("near_below_cm") ?: 30.0, farMaxCm = z?.dbl("far_max_cm") ?: 50.0,
            deviceId = d?.str("device_id"), firmwareVersion = d?.str("firmware_version"),
            systemStatus = d?.str("system_status"), sensorStatus = d?.str("sensor_status"), wifiStatus = d?.str("wifi_status"),
            rssiDbm = d?.o("stats")?.dbl("rssi_dbm")?.toInt(),
            history = o.arr("history")?.mapNotNull { he ->
                val h = he as? JsonObject ?: return@mapNotNull null
                AirSample(h.dbl("time") ?: return@mapNotNull null, h.dbl("distance_cm"), Zone.of(h.str("zone")), h.str("reading") ?: "")
            } ?: emptyList(),
        )
    }

    fun events(text: String): EventsPage {
        val o = obj(text)
        val list = (o.arr("events") ?: throw FlightFormatException("missing events")).mapNotNull { ee ->
            val e = ee as? JsonObject ?: return@mapNotNull null
            FlightEvent(
                id = e.long("id") ?: return@mapNotNull null,
                time = e.dbl("time") ?: 0.0,
                severity = when (e.str("severity")) { "alert" -> EventSeverity.ALERT; "warning" -> EventSeverity.WARNING; else -> EventSeverity.INFO },
                category = e.str("category") ?: "system",
                message = e.str("message") ?: "",
            )
        }
        return EventsPage(o.long("last_id") ?: (list.lastOrNull()?.id ?: 0), o.long("oldest_id") ?: 0, o.bool("truncated") ?: false, list)
    }

    fun simulation(text: String): Simulation {
        val o = obj(text)
        val s = o.o("state") ?: throw FlightFormatException("missing state")
        return Simulation(
            simulated = o.bool("simulated") ?: true,
            label = o.str("label") ?: "SIMULATED",
            notice = o.str("notice") ?: "",
            paused = o.bool("paused") ?: false,
            speed = o.dbl("speed") ?: 1.0,
            state = SimState(s.req("sim_time_s"), s.str("phase") ?: "", s.req("altitude_ft"), s.req("airspeed_kt"),
                s.req("heading_deg"), s.req("vertical_speed_fpm"), s.req("latitude"), s.req("longitude")),
            contacts = o.arr("contacts")?.mapNotNull { ce ->
                val c = ce as? JsonObject ?: return@mapNotNull null
                SimContact(c.str("callsign") ?: "?", c.dbl("bearing_deg") ?: 0.0, c.dbl("range_nm") ?: 0.0, c.dbl("relative_altitude_ft") ?: 0.0)
            } ?: emptyList(),
        )
    }

    fun health(text: String): Health {
        val o = obj(text)
        if (o.str("service") != "cahangir-copilot") throw FlightFormatException("not a Cahangir Copilot")
        val auth = o.o("auth")
        return Health(o.bool("ok") ?: false, o.str("service") ?: "", o.str("version") ?: "?",
            auth?.bool("required") ?: true, auth?.bool("paired") ?: false, o.str("scanner_status")?.let { LinkStatus.of(it) },
            cahangirMesh = auth?.bool("cahangir_mesh") ?: false, airStatus = o.str("air_status")?.let { AirLink.of(it) })
    }

    fun diagnostics(text: String): Diagnostics {
        val o = obj(text)
        val svc = o.o("service") ?: throw FlightFormatException("missing service")
        val api = o.o("api")
        val ai = o.o("cahangir_ai")
        return Diagnostics(
            version = svc.str("version") ?: "?", uptimeS = svc.dbl("uptime_s") ?: 0.0,
            serviceRunning = svc.bool("running") ?: false, serviceLastError = svc.str("last_error"),
            lanEnabled = api?.bool("lan_enabled") ?: false, port = api?.long("port")?.toInt() ?: 0,
            pairedDevices = api?.long("paired_devices")?.toInt() ?: 0,
            requestsServed = api?.long("requests_served") ?: 0, requestsRefused = api?.long("requests_refused") ?: 0,
            aiStatus = LinkStatus.of(ai?.str("status")), aiDetail = ai?.str("detail") ?: "",
            simulationPaused = o.o("simulation")?.bool("paused") ?: false,
        )
    }

    fun pair(text: String): PairResponse {
        val o = obj(text)
        return PairResponse(o.str("device_id") ?: throw FlightFormatException("missing device_id"), o.str("name") ?: "",
            o.str("token")?.takeIf { it.length >= 20 } ?: throw FlightFormatException("missing token"))
    }

    /** The `error.code` of an error response, if any. */
    fun errorCode(text: String): String? = try {
        ((CahangirJson.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonObject)?.str("code")
    } catch (_: Exception) { null }

    fun errorMessage(text: String): String? = try {
        ((CahangirJson.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonObject)?.str("message")
    } catch (_: Exception) { null }
}
