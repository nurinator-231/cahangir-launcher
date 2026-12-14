package com.cahangir.launcher.feature.flight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.flight.AirLink
import com.cahangir.launcher.core.flight.CopilotAddress
import com.cahangir.launcher.core.flight.CopilotLink
import com.cahangir.launcher.core.flight.EventSeverity
import com.cahangir.launcher.core.flight.FlightPolling
import com.cahangir.launcher.core.flight.FlightSection
import com.cahangir.launcher.core.flight.FlightState
import com.cahangir.launcher.core.flight.LinkStatus
import com.cahangir.launcher.core.flight.PointStatus
import com.cahangir.launcher.core.flight.Zone
import com.cahangir.launcher.core.flight.MeshConnect
import com.cahangir.launcher.data.flight.FlightRepository.AutoState
import com.cahangir.launcher.data.flight.FlightRepository.PairResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// --- what to show -----------------------------------------------------------------------------------

/** Display decisions derived from [FlightState] and the ticking clock. */
data class FlightView(
    val live: Boolean,
    val statusLabel: String,
    val statusColor: Color,
    val linkLabel: String,
    val dataAgeS: Double?,
    val contactAgeS: Double?,
)

@Composable
fun rememberFlightView(state: FlightState): FlightView {
    val now by LocalFlightNow.current
    val snap = state.snapshot
    val live = snap != null && FlightPolling.effectiveLive(snap.live, state.snapshotReceivedElapsedMs, now)
    val linkLabel = stringResource(linkText(state.link))
    val (label, color) = when {
        snap == null -> when (state.link) {
            CopilotLink.NOT_CONFIGURED -> stringResource(R.string.flight_not_connected) to FlightColors.Grey
            CopilotLink.CONNECTING -> stringResource(R.string.flight_connecting) to FlightColors.BlueSoft
            else -> linkLabel to FlightColors.link(state.link)
        }
        live -> snap.status.label to FlightColors.status(snap.status)
        // Copilot said live, but that answer is now too old: we can't vouch for it any more.
        snap.status == LinkStatus.CONNECTED || snap.status == LinkStatus.SIMULATED -> LinkStatus.STALE.label to FlightColors.Amber
        else -> snap.status.label to FlightColors.status(snap.status)
    }
    return FlightView(
        live = live, statusLabel = label, statusColor = color, linkLabel = linkLabel,
        dataAgeS = snap?.let { FlightPolling.displayedAgeS(it.ageS, state.snapshotReceivedElapsedMs, now) },
        contactAgeS = state.lastContactElapsedMs?.let { (now - it).coerceAtLeast(0) / 1000.0 },
    )
}

fun linkText(l: CopilotLink): Int = when (l) {
    CopilotLink.NOT_CONFIGURED -> R.string.flight_link_not_configured
    CopilotLink.CONNECTING -> R.string.flight_link_connecting
    CopilotLink.ONLINE -> R.string.flight_link_online
    CopilotLink.UNREACHABLE -> R.string.flight_link_unreachable
    CopilotLink.PAIRING_REQUIRED -> R.string.flight_link_pairing
    CopilotLink.BAD_RESPONSE -> R.string.flight_link_bad
}

private val clockFmt = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)

fun clock(epochS: Double?): String =
    if (epochS == null || epochS <= 0) "—" else clockFmt.format(Instant.ofEpochMilli((epochS * 1000).toLong()).atZone(ZoneId.systemDefault()))

fun age(s: Double?): String = when {
    s == null -> "—"
    s < 10 -> String.format(Locale.ROOT, "%.1f s", s)
    s < 120 -> "${s.toInt()} s"
    s < 7200 -> "${(s / 60).toInt()} min"
    else -> "${(s / 3600).toInt()} h"
}

fun deg(v: Double?, sign: Boolean = false): String = when {
    v == null -> "—"
    sign && v > 0 -> "+${Math.round(v)}°"
    else -> "${Math.round(v)}°"
}

fun cm(v: Double?): String = if (v == null) "—" else "${Math.round(v)} cm"

// --- building blocks ----------------------------------------------------------------------------------

@Composable
fun StatusTag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.08f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
fun FlightPanel(section: FlightSection, summary: String?, tag: Pair<String, Color>?, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FlightColors.Panel)
            .border(1.dp, FlightColors.Border, shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(sectionIcon(section), null, tint = FlightColors.BlueSoft, modifier = Modifier.size(18.dp))
            Text(
                stringResource(sectionTitle(section)).uppercase(Locale.ROOT), color = FlightColors.BlueSoft, fontSize = 12.sp,
                letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { heading() },
            )
            if (tag != null) StatusTag(tag.first, tag.second)
        }
        if (summary != null) Text(summary, color = FlightColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun Kv(label: String, value: String, valueColor: Color = FlightColors.Text, testTag: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = FlightColors.Muted, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
        Text(
            value, color = valueColor, fontSize = 14.sp, fontFamily = MonoFamily, textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f).let { m -> if (testTag != null) m.testTag(testTag) else m },
        )
    }
}

@Composable
private fun Metric(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label.uppercase(Locale.ROOT), color = FlightColors.Muted, fontSize = 10.sp, letterSpacing = 1.4.sp, maxLines = 1)
        Text(value, color = color, fontSize = 17.sp, fontFamily = MonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun FlightButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, icon: ImageVector? = null) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (primary) FlightColors.Blue.copy(alpha = 0.18f) else FlightColors.Raised)
            .border(1.dp, if (primary) FlightColors.Blue else FlightColors.BorderLit, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = FlightColors.Text, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) FlightColors.Text else FlightColors.Faint, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(text.uppercase(Locale.ROOT), color = FlightColors.Muted, fontSize = 10.5.sp, letterSpacing = 1.8.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

/** What the AIR panel and the top bar show for AIR, from [FlightState.air] and the ticking clock. */
data class AirView(val live: Boolean, val statusLabel: String, val statusColor: Color, val dataAgeS: Double?)

fun airColor(s: AirLink): Color = when (s) {
    AirLink.CONNECTED -> FlightColors.Green
    AirLink.SIMULATED -> FlightColors.Violet
    AirLink.CONNECTING -> FlightColors.BlueSoft
    AirLink.DEGRADED, AirLink.STALE -> FlightColors.Amber
    AirLink.DISCONNECTED, AirLink.ERROR -> FlightColors.Red
    AirLink.NOT_CONFIGURED, AirLink.UNKNOWN -> FlightColors.Grey
}

@Composable
fun rememberAirView(state: FlightState): AirView {
    val now by LocalFlightNow.current
    val a = state.air
    val live = a != null && FlightPolling.effectiveLive(a.live, state.airReceivedElapsedMs, now)
    val (label, color) = when {
        a == null -> when (state.link) {
            CopilotLink.NOT_CONFIGURED -> stringResource(R.string.flight_not_connected) to FlightColors.Grey
            CopilotLink.CONNECTING -> stringResource(R.string.flight_connecting) to FlightColors.BlueSoft
            CopilotLink.ONLINE -> (if (state.airSupported) stringResource(R.string.flight_connecting) else AirLink.NOT_CONFIGURED.label) to FlightColors.Grey
            else -> stringResource(linkText(state.link)) to FlightColors.link(state.link)
        }
        live -> a.status.label to airColor(a.status)
        // Copilot said live, but its answer is now too old to vouch for.
        a.live -> AirLink.STALE.label to FlightColors.Amber
        else -> a.status.label to airColor(a.status)
    }
    return AirView(live, label, color, a?.let { FlightPolling.displayedAgeS(it.ageS, state.airReceivedElapsedMs, now) })
}

// --- 0. Cahangir AIR (ultrasonic distance, the real device) ---------------------------------------------

@Composable
fun AirPanel(state: FlightState, onConnect: () -> Unit) {
    val view = rememberAirView(state)
    val a = state.air
    val last = if (view.live) "" else stringResource(R.string.flight_last_suffix)
    val maxCm = a?.maxCm ?: 100
    val shown = if (view.live) a?.currentDistanceCm else a?.distanceCm
    FlightPanel(FlightSection.AIR, summary = null, tag = view.statusLabel to view.statusColor) {
        Text(
            when {
                a == null -> stringResource(R.string.flight_air_source_none)
                a.simulated -> stringResource(R.string.flight_air_source_sim)
                a.status == AirLink.NOT_CONFIGURED -> stringResource(R.string.flight_air_source_off)
                else -> stringResource(R.string.flight_air_source_real, a.address ?: "AIR")
            },
            color = if (a?.simulated == true) FlightColors.Violet else FlightColors.Muted, fontSize = 12.sp,
        )
        // The big number: what AIR measures right now.
        Text(
            when {
                a == null -> "—"
                view.live && a.currentDistanceCm != null -> String.format(Locale.ROOT, "%.1f cm", a.currentDistanceCm)
                view.live -> (a.readingText ?: "—")
                a.distanceCm != null -> String.format(Locale.ROOT, "%.1f cm", a.distanceCm) + last
                else -> "—"
            },
            color = if (!view.live || a == null) FlightColors.Muted else if (a.zone == Zone.NONE) FlightColors.Text else FlightColors.zone(a.zone),
            fontSize = 34.sp, fontFamily = MonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).testTag("air-distance"),
        )
        Box(Modifier.fillMaxWidth().aspectRatio(2.2f).testTag("air-beam"), contentAlignment = Alignment.Center) {
            AirBeam(shown, view.live, maxCm, a?.nearBelowCm ?: 30.0, a?.farMaxCm ?: 50.0, Modifier.matchParentSize())
            if (!view.live) {
                Column(
                    Modifier
                        .padding(horizontal = 18.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE005080C))
                        .border(1.dp, FlightColors.BorderLit, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("air-not-live"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(view.statusLabel, color = view.statusColor, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            a == null && state.link == CopilotLink.NOT_CONFIGURED -> stringResource(R.string.flight_air_setup)
                            a == null && state.link == CopilotLink.ONLINE && !state.airSupported -> stringResource(R.string.flight_air_old_copilot)
                            a == null -> stringResource(R.string.flight_air_no_data, stringResource(linkText(state.link)))
                            a.status == AirLink.NOT_CONFIGURED -> stringResource(R.string.flight_air_off)
                            a.lastSuccessAt == null -> stringResource(R.string.flight_air_searching, a.detail)
                            else -> stringResource(R.string.flight_air_old, clock(a.lastSuccessAt), age(view.dataAgeS))
                        },
                        color = FlightColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                    )
                    if (a == null && state.link == CopilotLink.NOT_CONFIGURED) {
                        Spacer(Modifier.height(8.dp))
                        FlightButton(stringResource(R.string.flight_connect_cta), onConnect, primary = true)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(
                stringResource(R.string.flight_air_m_zone),
                if (!view.live || a == null) stringResource(R.string.flight_zone_not_live) else if (!a.readingValid) "—" else zoneLabel(a.zone),
                if (!view.live || a == null) FlightColors.Muted else if (a.zone == Zone.NONE) FlightColors.Green else FlightColors.zone(a.zone), Modifier.weight(1f),
            )
            Metric(stringResource(R.string.flight_air_m_reading), (a?.readingText ?: "—") + if (a != null) last else "",
                if (view.live && a?.readingValid == true) FlightColors.Text else FlightColors.Muted, Modifier.weight(1.3f))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(stringResource(R.string.flight_air_m_sensor), a?.sensorStatus ?: "—",
                if (view.live && a?.sensorStatus == "ok") FlightColors.Green else FlightColors.Muted, Modifier.weight(1f))
            Metric(stringResource(R.string.flight_m_range), if (a?.minCm != null && a.maxCm != null) "${a.minCm}–${a.maxCm} cm" else "—",
                FlightColors.Text, Modifier.weight(1.3f))
        }
        SubHeading(stringResource(R.string.flight_air_history))
        AirHistoryChart(state.airHistory, maxCm, a?.nearBelowCm ?: 30.0, a?.farMaxCm ?: 50.0, Modifier.fillMaxWidth().height(80.dp))
        SubHeading(stringResource(R.string.flight_air_device))
        Kv(stringResource(R.string.flight_air_k_device), listOfNotNull(a?.deviceId, a?.firmwareVersion?.let { "fw $it" }).joinToString(" · ").ifEmpty { "—" })
        Kv(stringResource(R.string.flight_air_k_system), a?.systemStatus ?: "—")
        Kv(stringResource(R.string.flight_air_k_wifi), listOfNotNull(a?.wifiStatus, a?.rssiDbm?.let { "$it dBm" }).joinToString(" · ").ifEmpty { "—" })
        Kv(stringResource(R.string.flight_air_k_address), a?.address ?: "—", testTag = "air-address")
        if (a?.lastError != null && !view.live) Kv(stringResource(R.string.flight_air_k_error), a.lastError, FlightColors.Amber)
        Text(
            stringResource(R.string.flight_updated, clock(a?.lastSuccessAt), age(view.dataAgeS)),
            color = FlightColors.Muted, fontSize = 12.sp, fontFamily = MonoFamily, modifier = Modifier.padding(top = 10.dp),
        )
        Text(stringResource(R.string.flight_air_note), color = FlightColors.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

// --- A. radar -----------------------------------------------------------------------------------------

@Composable
fun RadarPanel(state: FlightState, onConnect: () -> Unit) {
    val view = rememberFlightView(state)
    val snap = state.snapshot
    val f = snap?.frame
    val last = if (view.live) "" else stringResource(R.string.flight_last_suffix)
    FlightPanel(FlightSection.RADAR, summary = null, tag = view.statusLabel to view.statusColor) {
        Text(
            when {
                snap == null -> stringResource(R.string.flight_radar_source_none)
                snap.simulated -> stringResource(R.string.flight_radar_source_sim)
                snap.source == "none" -> stringResource(R.string.flight_radar_source_off)
                else -> stringResource(R.string.flight_radar_source_real, snap.url ?: "ESP32")
            },
            color = if (snap?.simulated == true) FlightColors.Violet else FlightColors.Muted, fontSize = 12.sp,
        )
        Box(Modifier.fillMaxWidth().aspectRatio(1.75f).testTag("flight-radar"), contentAlignment = Alignment.Center) {
            ScannerRadar(f, view.live, snap?.direction ?: "unknown", snap?.nearBelowCm ?: 30.0, snap?.farMaxCm ?: 50.0, Modifier.matchParentSize())
            if (!view.live) {
                Column(
                    Modifier
                        .padding(horizontal = 18.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE005080C))
                        .border(1.dp, FlightColors.BorderLit, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("flight-not-live"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(view.statusLabel, color = view.statusColor, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            snap == null && state.link == CopilotLink.NOT_CONFIGURED -> stringResource(R.string.flight_radar_setup)
                            snap == null -> stringResource(R.string.flight_radar_no_data, view.linkLabel)
                            f == null && snap.status == LinkStatus.NOT_CONFIGURED -> stringResource(R.string.flight_radar_scanner_off)
                            f == null -> stringResource(R.string.flight_radar_no_frame, snap.detail)
                            else -> stringResource(R.string.flight_radar_old, clock(snap.lastSuccessAt), age(view.dataAgeS))
                        },
                        color = FlightColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                    )
                    if (snap == null) {
                        Spacer(Modifier.height(8.dp))
                        FlightButton(stringResource(R.string.flight_connect_cta), onConnect, primary = true)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(stringResource(R.string.flight_m_angle), if (f != null) "${f.angleDeg}°$last" else "—", if (view.live) FlightColors.Text else FlightColors.Muted, Modifier.weight(1f))
            Metric(
                stringResource(R.string.flight_m_nearest),
                if (f == null) "—" else if (f.nearestCm == null) stringResource(R.string.flight_no_target) else cm(f.nearestCm) + last,
                if (view.live) FlightColors.Text else FlightColors.Muted, Modifier.weight(1.3f),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val zone = snap?.zone ?: Zone.NONE
            Metric(
                stringResource(R.string.flight_m_zone),
                if (!view.live) stringResource(R.string.flight_zone_not_live) else zoneLabel(zone),
                if (!view.live) FlightColors.Muted else if (zone == Zone.NONE) FlightColors.Green else FlightColors.zone(zone), Modifier.weight(1f),
            )
            Metric(stringResource(R.string.flight_m_range), if (f != null) "${f.maxCm} cm" else "—", FlightColors.Text, Modifier.weight(1.3f))
        }
        Text(
            stringResource(R.string.flight_updated, clock(snap?.lastSuccessAt), age(view.dataAgeS)),
            color = FlightColors.Muted, fontSize = 12.sp, fontFamily = MonoFamily, modifier = Modifier.padding(top = 10.dp).testTag("flight-updated"),
        )
    }
}

@Composable
fun zoneLabel(z: Zone): String = when (z) {
    Zone.NEAR -> stringResource(R.string.flight_zone_near)
    Zone.FAR -> stringResource(R.string.flight_zone_far)
    Zone.NONE -> stringResource(R.string.flight_zone_clear)
}

// --- B. connection --------------------------------------------------------------------------------------

@Composable
fun ConnectionPanel(state: FlightState, pair: PairUi, savedAddress: String?, actions: FlightActions) {
    val view = rememberFlightView(state)
    val snap = state.snapshot
    var editing by rememberSaveable { mutableStateOf(false) }
    val showForm = editing || state.link == CopilotLink.NOT_CONFIGURED || state.link == CopilotLink.PAIRING_REQUIRED
    FlightPanel(
        FlightSection.CONNECTION,
        summary = stringResource(R.string.flight_conn_summary, view.linkLabel, snap?.status?.label ?: "—"),
        tag = view.linkLabel to FlightColors.link(state.link),
    ) {
        SubHeading(stringResource(R.string.flight_conn_copilot))
        Kv(stringResource(R.string.flight_k_address), state.baseUrl ?: stringResource(R.string.flight_not_set))
        if (state.baseUrl != null) Kv(stringResource(R.string.flight_k_access),
            stringResource(if (pair.viaServer) R.string.flight_access_server else R.string.flight_access_code))
        Kv(stringResource(R.string.flight_k_transport),
            if (state.baseUrl == null) "—" else stringResource(if (state.encrypted) R.string.flight_transport_tailnet else R.string.flight_transport_lan))
        Kv(stringResource(R.string.flight_k_last_response),
            if (state.lastContactWallMs == null) stringResource(R.string.flight_never) else "${clock(state.lastContactWallMs / 1000.0)} · ${age(view.contactAgeS)}")
        Kv(stringResource(R.string.flight_k_reconnect), when {
            state.link == CopilotLink.NOT_CONFIGURED -> "—"
            state.link == CopilotLink.PAIRING_REQUIRED -> stringResource(R.string.flight_reconnect_pair)
            !state.polling -> stringResource(R.string.flight_reconnect_paused)
            state.consecutiveFailures > 0 -> stringResource(R.string.flight_reconnect_retrying,
                (FlightPolling.nextDelayMs(null, state.consecutiveFailures) / 1000).toInt(), state.consecutiveFailures)
            else -> stringResource(R.string.flight_reconnect_ok)
        })
        if (state.linkDetail != null) Kv(stringResource(R.string.flight_k_error), state.linkDetail, FlightColors.Red)

        SubHeading(stringResource(R.string.flight_conn_scanner))
        Kv(stringResource(R.string.flight_k_status), snap?.status?.label ?: "—", snap?.let { FlightColors.status(it.status) } ?: FlightColors.Muted)
        Kv(stringResource(R.string.flight_k_method), when {
            snap == null -> "—"
            snap.simulated -> stringResource(R.string.flight_method_sim)
            snap.source == "none" -> stringResource(R.string.flight_method_off)
            else -> stringResource(R.string.flight_method_http)
        })
        Kv(stringResource(R.string.flight_k_device), snap?.url ?: "—")
        Kv(stringResource(R.string.flight_k_last_success), clock(snap?.lastSuccessAt))
        Kv(stringResource(R.string.flight_k_freshness),
            if (view.dataAgeS == null) "—" else stringResource(R.string.flight_freshness_value, age(view.dataAgeS), snap?.staleAfterS?.toInt() ?: 3),
            if (view.dataAgeS == null) FlightColors.Muted else if (view.live) FlightColors.Green else FlightColors.Amber)
        if (snap?.lastError != null) Kv(stringResource(R.string.flight_k_device_error), snap.lastError, FlightColors.Red)

        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.link != CopilotLink.NOT_CONFIGURED) FlightButton(stringResource(R.string.flight_retry), actions.onRefresh, Modifier.weight(1f), icon = FlightIcons.Refresh)
            if (!showForm) FlightButton(stringResource(R.string.flight_change), { editing = true }, Modifier.weight(1f))
        }
        if (showForm || pair.auto is AutoState.Working) ServerConnect(pair, actions)
        if (showForm) PairForm(state, pair, savedAddress, actions, onDone = { editing = false })
    }
}

/** No code: the launcher is paired with the Cahangir server, which knows Copilot and hands out the shared key. */
@Composable
private fun ServerConnect(pair: PairUi, actions: FlightActions) {
    val working = pair.auto is AutoState.Working
    SubHeading(stringResource(R.string.flight_server_title))
    Text(stringResource(R.string.flight_server_help), color = FlightColors.Muted, fontSize = 12.sp)
    FlightButton(
        stringResource(if (working) R.string.flight_server_working else R.string.flight_server_connect), actions.onConnectViaServer,
        Modifier.fillMaxWidth().padding(top = 10.dp).testTag("server-connect"), primary = true, enabled = !working,
    )
    val outcome = (pair.auto as? AutoState.Done)?.outcome ?: return
    val (text, color) = when (outcome) {
        is MeshConnect.Outcome.Found -> stringResource(R.string.flight_server_found, outcome.candidate.name.ifBlank { "Copilot" }) to FlightColors.Green
        MeshConnect.Outcome.NotPaired -> stringResource(R.string.flight_server_not_paired) to FlightColors.Amber
        MeshConnect.Outcome.ServerOffline -> stringResource(R.string.flight_server_offline) to FlightColors.Red
        MeshConnect.Outcome.NoMeshAccess -> stringResource(R.string.flight_server_no_access) to FlightColors.Amber
        MeshConnect.Outcome.NoCopilot -> stringResource(R.string.flight_server_no_copilot) to FlightColors.Amber
        is MeshConnect.Outcome.NoAddress -> stringResource(R.string.flight_server_no_address, outcome.name) to FlightColors.Amber
        is MeshConnect.Outcome.NotUpdated -> stringResource(R.string.flight_server_not_updated, outcome.name) to FlightColors.Amber
        is MeshConnect.Outcome.KeyMismatch -> stringResource(R.string.flight_server_key_mismatch, outcome.name) to FlightColors.Amber
        is MeshConnect.Outcome.Unreachable -> stringResource(R.string.flight_server_unreachable, outcome.name) to FlightColors.Red
    }
    Text(text, color = color, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).testTag("server-result"))
}

@Composable
private fun PairForm(state: FlightState, pair: PairUi, savedAddress: String?, actions: FlightActions, onDone: () -> Unit) {
    val initialHost = remember(savedAddress) { savedAddress?.removePrefix("http://")?.substringBefore(':') ?: "" }
    val initialPort = remember(savedAddress) { savedAddress?.substringAfterLast(':', "")?.takeIf { it.all(Char::isDigit) } ?: "${CopilotAddress.DEFAULT_PORT}" }
    var host by rememberSaveable { mutableStateOf(initialHost) }
    var port by rememberSaveable { mutableStateOf(initialPort) }
    var code by rememberSaveable { mutableStateOf("") }
    SubHeading(stringResource(R.string.flight_pair_title))
    Text(stringResource(R.string.flight_pair_help), color = FlightColors.Muted, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    FlightField(stringResource(R.string.flight_f_host), host, { host = it.trim(); actions.onClearPair() }, KeyboardType.Uri, "192.168.4.2", Modifier.testTag("pair-host"))
    FlightField(stringResource(R.string.flight_f_port), port, { port = it.filter(Char::isDigit).take(5) }, KeyboardType.Number, "8765")
    FlightField(stringResource(R.string.flight_f_code), code, { code = it.filter(Char::isDigit).take(6) }, KeyboardType.NumberPassword, "123456", Modifier.testTag("pair-code"))
    Text(stringResource(R.string.flight_pair_privacy), color = FlightColors.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlightButton(
            stringResource(if (pair.working) R.string.flight_connecting else R.string.flight_connect), { actions.onPair(host, port, code) },
            Modifier.weight(1f).testTag("pair-connect"), primary = true, enabled = !pair.working && host.isNotBlank(),
        )
        if (state.baseUrl != null) FlightButton(stringResource(R.string.flight_forget), actions.onForget, Modifier.weight(1f))
    }
    pair.result?.let { r ->
        val (text, color) = when (r) {
            PairResult.Ok -> stringResource(R.string.flight_pair_ok) to FlightColors.Green
            is PairResult.InvalidAddress -> stringResource(when (r.problem) {
                CopilotAddress.Problem.PUBLIC -> R.string.flight_pair_public
                CopilotAddress.Problem.BAD_PORT -> R.string.flight_pair_bad_port
                else -> R.string.flight_pair_bad_address
            }) to FlightColors.Red
            is PairResult.Unreachable -> stringResource(R.string.flight_pair_unreachable) to FlightColors.Red
            is PairResult.NotCopilot -> stringResource(R.string.flight_pair_not_copilot) to FlightColors.Red
            is PairResult.Refused -> stringResource(when (r.code) {
                "wrong_code" -> R.string.flight_pair_wrong_code
                "no_pairing" -> R.string.flight_pair_no_code
                "pairing_locked" -> R.string.flight_pair_locked
                "public_address" -> R.string.flight_pair_public
                else -> R.string.flight_pair_refused
            }) to FlightColors.Red
        }
        Text(text, color = color, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).testTag("pair-result"))
        androidx.compose.runtime.LaunchedEffect(r) { if (r == PairResult.Ok) onDone() }
    }
}

@Composable
private fun FlightField(label: String, value: String, onChange: (String) -> Unit, type: KeyboardType, placeholder: String, modifier: Modifier = Modifier) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = FlightColors.Muted, fontSize = 12.sp)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = FlightColors.Text, fontSize = 16.sp, fontFamily = MonoFamily),
            cursorBrush = SolidColor(FlightColors.Blue),
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
            modifier = modifier.fillMaxWidth().padding(top = 4.dp),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(FlightColors.Background2)
                        .border(1.dp, FlightColors.BorderLit, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) Text(placeholder, color = FlightColors.Faint, fontSize = 16.sp, fontFamily = MonoFamily)
                    inner()
                }
            },
        )
    }
}

// --- C. telemetry ----------------------------------------------------------------------------------------

@Composable
fun TelemetryPanel(state: FlightState) {
    val view = rememberFlightView(state)
    val snap = state.snapshot
    val f = snap?.frame
    val dim = if (view.live) FlightColors.Text else FlightColors.Muted
    FlightPanel(
        FlightSection.TELEMETRY,
        summary = if (f == null) stringResource(R.string.flight_no_measurements)
        else stringResource(if (view.live) R.string.flight_tele_summary else R.string.flight_tele_summary_old, f.angleDeg,
            stringResource(if (f.soundOn) R.string.flight_on else R.string.flight_off)),
        tag = null,
    ) {
        if (f == null) return@FlightPanel
        Kv(stringResource(R.string.flight_k_servo), "${f.angleDeg}°", dim, testTag = "tele-angle")
        Kv(stringResource(R.string.flight_k_bearing), deg(f.bearingDeg, true), dim)
        Kv(stringResource(R.string.flight_k_max), "${f.maxCm} cm")
        Kv(stringResource(R.string.flight_k_width), "${f.sweepDeg}°")
        Kv(stringResource(R.string.flight_k_step), "${f.stepDeg}°")
        Kv(stringResource(R.string.flight_k_sound), stringResource(if (f.soundOn) R.string.flight_on else R.string.flight_off), dim)
        Kv(stringResource(R.string.flight_k_direction), when (snap.direction) {
            "increasing" -> stringResource(R.string.flight_dir_inc)
            "decreasing" -> stringResource(R.string.flight_dir_dec)
            else -> stringResource(R.string.flight_dir_unknown)
        }, dim)
        Kv(stringResource(R.string.flight_k_toggles), "${f.toggleCount}")
        Kv(stringResource(R.string.flight_k_mapping), stringResource(if (f.reverse) R.string.flight_mapping_rev else R.string.flight_mapping_normal))
        Kv(stringResource(R.string.flight_k_last_measure), clock(f.receivedAt))
        Text(stringResource(R.string.flight_tele_note), color = FlightColors.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

// --- D. measurements --------------------------------------------------------------------------------------

@Composable
fun MeasurementsPanel(state: FlightState) {
    val view = rememberFlightView(state)
    val snap = state.snapshot
    val f = snap?.frame
    val counts = snap?.counts
    FlightPanel(
        FlightSection.MEASUREMENTS,
        summary = if (counts == null) stringResource(R.string.flight_no_measurements)
        else stringResource(R.string.flight_meas_summary, counts.valid, counts.invalid, counts.noDetection),
        tag = null,
    ) {
        if (f == null || snap == null) return@FlightPanel
        val nearBelow = snap.nearBelowCm
        val farMax = snap.farMaxCm
        Text(stringResource(R.string.flight_nearest_title).uppercase(Locale.ROOT), color = FlightColors.Muted, fontSize = 10.5.sp, letterSpacing = 1.8.sp)
        Text(
            if (f.nearestCm == null) stringResource(R.string.flight_no_target)
            else "${cm(f.nearestCm)} @ ${deg(f.nearestBearingDeg, true)}" + if (view.live) "" else stringResource(R.string.flight_last_suffix),
            color = if (!view.live) FlightColors.Muted else FlightColors.zone(Zone.forDistance(f.nearestCm, nearBelow, farMax)).takeIf { f.nearestCm != null } ?: FlightColors.Text,
            fontSize = 26.sp, fontFamily = MonoFamily, modifier = Modifier.testTag("meas-nearest"),
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val z = if (view.live) snap.zone else null
            ZoneChip(stringResource(R.string.flight_zone_near), stringResource(R.string.flight_zone_near_range), FlightColors.Red, z == Zone.NEAR, Modifier.weight(1f))
            ZoneChip(stringResource(R.string.flight_zone_far), stringResource(R.string.flight_zone_far_range), FlightColors.Amber, z == Zone.FAR, Modifier.weight(1f))
            ZoneChip(stringResource(R.string.flight_zone_clear), stringResource(R.string.flight_zone_clear_range), FlightColors.Green, z == Zone.NONE, Modifier.weight(1f))
        }
        SubHeading(stringResource(R.string.flight_dist_title))
        DistributionChart(f, view.live, nearBelow, farMax, Modifier.fillMaxWidth().height(84.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("-${f.sweepDeg / 2}°", color = FlightColors.Faint, fontSize = 10.sp, fontFamily = MonoFamily)
            Text("0°", color = FlightColors.Faint, fontSize = 10.sp, fontFamily = MonoFamily)
            Text("+${f.sweepDeg / 2}°", color = FlightColors.Faint, fontSize = 10.sp, fontFamily = MonoFamily)
        }
        if (state.history.size >= 2) {
            SubHeading(stringResource(R.string.flight_history_title))
            HistoryChart(state.history, f.maxCm, nearBelow, farMax, Modifier.fillMaxWidth().height(72.dp))
        }
        val invalid = f.points.filter { it.status == PointStatus.INVALID }
        SubHeading(stringResource(R.string.flight_invalid_title, invalid.size))
        Text(
            if (invalid.isEmpty()) stringResource(R.string.flight_invalid_none)
            else invalid.take(8).joinToString("  ") { "${deg(it.bearingDeg, true)}=${it.raw ?: "?"}" } + if (invalid.size > 8) " …" else "",
            color = if (invalid.isEmpty()) FlightColors.Muted else FlightColors.Amber, fontSize = 12.sp, fontFamily = MonoFamily,
        )
        Text(stringResource(R.string.flight_meas_note), color = FlightColors.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun ZoneChip(title: String, range: String, color: Color, on: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (on) color.copy(alpha = 0.10f) else Color.Transparent)
            .border(1.dp, if (on) color else FlightColors.Border, shape)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = if (on) color else FlightColors.Muted, fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold)
        Text(range, color = FlightColors.Muted, fontSize = 11.sp)
    }
}

// --- E. simulation -----------------------------------------------------------------------------------------

@Composable
fun SimulationPanel(state: FlightState) {
    val sim = state.simulation
    FlightPanel(
        FlightSection.SIMULATION,
        summary = sim?.let { stringResource(R.string.flight_sim_summary, it.state.phase.uppercase(Locale.ROOT), Math.round(it.state.altitudeFt).toInt()) }
            ?: stringResource(R.string.flight_sim_none),
        tag = stringResource(R.string.flight_simulated) to FlightColors.Violet,
    ) {
        Text(stringResource(R.string.flight_sim_notice), color = FlightColors.Violet, fontSize = 12.sp)
        if (sim == null) return@FlightPanel
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TrafficScope(sim.contacts, sim.state.headingDeg, Modifier.weight(0.9f).aspectRatio(1f))
            Column(Modifier.weight(1.1f).padding(start = 10.dp)) {
                Kv(stringResource(R.string.flight_k_phase), sim.state.phase.uppercase(Locale.ROOT))
                Kv(stringResource(R.string.flight_k_alt), "${Math.round(sim.state.altitudeFt)} ft")
                Kv(stringResource(R.string.flight_k_speed), "${Math.round(sim.state.airspeedKt)} kt")
                Kv(stringResource(R.string.flight_k_heading), String.format(Locale.ROOT, "%03d°", Math.round(sim.state.headingDeg).toInt()))
                Kv(stringResource(R.string.flight_k_vs), "${if (sim.state.verticalSpeedFpm > 0) "+" else ""}${Math.round(sim.state.verticalSpeedFpm)}")
            }
        }
        Kv(stringResource(R.string.flight_k_simtime), "T+${Math.round(sim.state.simTimeS)} s · ×${sim.speed.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }}" +
            if (sim.paused) " · ${stringResource(R.string.flight_paused)}" else "")
        Kv(stringResource(R.string.flight_k_contacts), sim.contacts.joinToString { "${it.callsign} ${String.format(Locale.ROOT, "%.1f", it.rangeNm)} nm" }.ifEmpty { "—" })
    }
}

// --- F. events ---------------------------------------------------------------------------------------------

@Composable
fun EventsPanel(state: FlightState) {
    var filter by rememberSaveable { mutableStateOf("all") }
    val shown = state.events.filter { filter == "all" || it.category == filter }
    FlightPanel(
        FlightSection.EVENTS,
        summary = if (state.events.isEmpty()) stringResource(R.string.flight_events_none) else stringResource(R.string.flight_events_summary, state.events.size),
        tag = null,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((key, label) in listOf("all" to R.string.flight_ev_all, "scanner" to R.string.flight_ev_scanner, "simulation" to R.string.flight_ev_sim, "system" to R.string.flight_ev_system)) {
                val on = filter == key
                Text(
                    stringResource(label), color = if (on) FlightColors.Text else FlightColors.Muted, fontSize = 13.sp,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (on) FlightColors.Blue.copy(alpha = 0.16f) else FlightColors.Raised)
                        .border(1.dp, if (on) FlightColors.Blue else FlightColors.Border, RoundedCornerShape(20.dp))
                        .clickable(role = Role.RadioButton) { filter = key }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) Text(stringResource(R.string.flight_events_none), color = FlightColors.Muted, fontSize = 13.sp)
        for (e in shown.take(40)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(clock(e.time), color = FlightColors.Muted, fontSize = 12.sp, fontFamily = MonoFamily, modifier = Modifier.width(66.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${e.severity.name} · ${e.category}", fontSize = 10.5.sp, letterSpacing = 1.sp,
                        color = when (e.severity) { EventSeverity.ALERT -> FlightColors.Red; EventSeverity.WARNING -> FlightColors.Amber; EventSeverity.INFO -> FlightColors.BlueSoft },
                    )
                    Text(e.message, color = FlightColors.Text, fontSize = 13.sp)
                }
            }
        }
        if (shown.size > 40) Text(stringResource(R.string.flight_events_more, shown.size - 40), color = FlightColors.Faint, fontSize = 11.sp)
    }
}

// --- G. diagnostics ---------------------------------------------------------------------------------------

@Composable
fun DiagnosticsPanel(state: FlightState) {
    val view = rememberFlightView(state)
    val snap = state.snapshot
    val d = state.diagnostics
    FlightPanel(FlightSection.DIAGNOSTICS, summary = stringResource(R.string.flight_diag_summary, view.linkLabel, view.statusLabel), tag = null) {
        Kv(stringResource(R.string.flight_k_api), view.linkLabel, FlightColors.link(state.link))
        Kv(stringResource(R.string.flight_k_copilot), d?.let { "v${it.version} · ${age(it.uptimeS)}" } ?: state.copilotVersion ?: "—")
        Kv(stringResource(R.string.flight_k_scanner), snap?.status?.label ?: "—", snap?.let { FlightColors.status(it.status) } ?: FlightColors.Muted)
        Kv(stringResource(R.string.flight_k_freshness), age(view.dataAgeS))
        Kv(stringResource(R.string.flight_k_phone_polling), stringResource(if (state.polling) R.string.flight_polling_on else R.string.flight_polling_off))
        Kv(stringResource(R.string.flight_k_requests), "${state.requests} / ${state.failures}")
        Kv(stringResource(R.string.flight_k_copilot_poller), snap?.polling?.intervalS?.let { "${it} s · ${snap.polling.pollsOk}/${snap.polling.pollsFailed}" } ?: "—")
        Kv(stringResource(R.string.flight_k_last_error), state.linkDetail ?: snap?.lastError ?: d?.serviceLastError ?: stringResource(R.string.flight_none),
            if ((state.linkDetail ?: snap?.lastError) != null) FlightColors.Red else FlightColors.Text)
        if (d != null) {
            Kv(stringResource(R.string.flight_k_lan), if (d.lanEnabled) "on · :${d.port} · ${d.pairedDevices}" else "off")
            Kv(stringResource(R.string.flight_k_ai), d.aiStatus.label)
        }
        SubHeading(stringResource(R.string.flight_troubleshoot))
        val tips = buildList {
            when (state.link) {
                CopilotLink.NOT_CONFIGURED -> add(R.string.flight_tip_setup)
                CopilotLink.UNREACHABLE -> { add(R.string.flight_tip_same_network); add(R.string.flight_tip_lan_on); add(R.string.flight_tip_firewall) }
                CopilotLink.PAIRING_REQUIRED -> add(R.string.flight_tip_pair)
                CopilotLink.BAD_RESPONSE -> add(R.string.flight_tip_port)
                else -> Unit
            }
            when (snap?.status) {
                LinkStatus.DISCONNECTED, LinkStatus.STALE -> { add(R.string.flight_tip_esp_wifi); add(R.string.flight_tip_esp_power) }
                LinkStatus.NOT_CONFIGURED -> add(R.string.flight_tip_scanner_off)
                LinkStatus.SIMULATED -> add(R.string.flight_tip_simulated)
                else -> Unit
            }
            if (isEmpty()) add(R.string.flight_tip_all_ok)
        }
        for (t in tips) Text("• " + stringResource(t), color = FlightColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
    }
}
