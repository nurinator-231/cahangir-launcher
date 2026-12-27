package com.cahangir.launcher.feature.line

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.flight.CopilotLink
import com.cahangir.launcher.core.flight.FlightPolling
import com.cahangir.launcher.core.flight.FlightState
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.albertFamily
import com.cahangir.launcher.designsystem.sidesPadding
import com.cahangir.launcher.feature.flight.AirPanel
import com.cahangir.launcher.feature.flight.LocalFlightNow
import com.cahangir.launcher.feature.flight.RadarPanel
import com.cahangir.launcher.feature.focus.EmergencyExit
import com.cahangir.launcher.feature.home.durationText
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
private fun PageTitle(text: String, note: String? = null) {
    Column(Modifier.statusBarsPadding().sidesPadding().padding(start = Spacing.xl, end = Spacing.xl, top = Spacing.xl)) {
        Text(text, style = LineTitle, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.semantics { heading() })
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

class FocusPageActions(
    val start: (Int, Boolean) -> Unit, val pause: () -> Unit, val resume: () -> Unit, val stop: () -> Unit,
    val emergency: () -> Unit, val endPass: () -> Unit, val open: () -> Unit,
)

/** Focus: the ring is the time. Turned by a finger before a session, sinking by itself during one. */
@Composable
internal fun FocusCentre(state: LineState, space: LineSpace, title: String, focus: FocusState, now: Long, h24: Boolean, lockDefault: Boolean, guardOn: Boolean, passUntil: Long?, distracting: Int, act: FocusPageActions) {
    val density = LocalDensity.current
    fun size(d: Float): TextUnit = with(density) { (d * space.dp(1f)).dp.toSp() }
    val session = focus.hasSession(now)
    val locked = focus.isLocked(now)
    val picked by remember { derivedStateOf { ((state.minutes.value / 5f).roundToInt() * 5).coerceIn(5, 120) } }
    val minutes = if (session) focus.remainingMinutes(maxOf(now, System.currentTimeMillis())).coerceAtLeast(1) else picked
    var lock by rememberSaveable(lockDefault) { mutableStateOf(lockDefault) }
    fun at(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).let { timeOf(it.hour * 60 + it.minute, h24) }
    Box(Modifier.fillMaxSize()) {
        PageTitle(title)
        Column(Modifier.centredAt(space.ringX, space.ringY).widthIn(max = 220.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(minutes.toString(), style = TextStyle(fontFamily = remember { albertFamily(290) }, letterSpacing = size(-3f)), fontSize = size(104f), lineHeight = size(104f), color = CahangirColors.TextPrimary, maxLines = 1)
            Text(
                when {
                    focus.isPaused(now) -> stringResource(R.string.line_paused)
                    session -> stringResource(R.string.line_until, at(focus.activeUntilMillis))
                    else -> stringResource(R.string.line_min_until, at(now + minutes * 60_000L))
                },
                fontSize = size(17f), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary, maxLines = 1,
            )
        }
        Column(
            Modifier.offset { IntOffset(0, space.keysY.roundToInt()) }.then(if (space.wide) Modifier.sidesPadding() else Modifier.fillMaxWidth()).padding(horizontal = Spacing.xl),
            horizontalAlignment = if (space.wide) Alignment.Start else Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            when {
                passUntil != null -> LineButton(stringResource(R.string.guard_pass_end), act.endPass, icon = CahangirIcons.Lock)
                locked -> EmergencyExit(act.emergency)
                session -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    if (focus.isPaused(now)) LineButton(stringResource(R.string.focus_resume), act.resume, icon = CahangirIcons.Play)
                    else LineButton(stringResource(R.string.focus_pause), act.pause, icon = CahangirIcons.Pause)
                    LineButton(stringResource(R.string.line_end), act.stop, filled = false)
                }
                else -> {
                    LineButton(stringResource(R.string.focus_start_short), { act.start(minutes, lock && guardOn) }, icon = if (lock && guardOn) CahangirIcons.Lock else CahangirIcons.Play)
                    if (guardOn) Text(
                        stringResource(if (lock) R.string.line_lock_on else R.string.line_lock_off), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary,
                        modifier = Modifier.offset(x = if (space.wide) -Spacing.l else 0.dp).clip(CircleShape).clickable(role = Role.Switch) { lock = !lock }.padding(horizontal = Spacing.l, vertical = Spacing.m),
                    )
                }
            }
            Text(
                if (distracting > 0) stringResource(R.string.line_held_apps, distracting) else stringResource(R.string.line_choose_apps),
                style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, textAlign = TextAlign.Center,
                modifier = Modifier.offset(x = if (space.wide) -Spacing.l else 0.dp).clip(CircleShape).clickable(role = Role.Button, onClick = act.open).padding(horizontal = Spacing.l, vertical = Spacing.s),
            )
        }
    }
}

private const val HORIZON_AWAKE_MS = 25_000L

/** The phone's own roll and pitch while [on]; level is wherever it was held when the page opened. */
@Composable
internal fun TiltHorizon(state: LineState, on: Boolean) {
    val context = LocalContext.current
    // Every tremble of a hand would be drawn, a hundred times a second for as long as the page is open. So it rests when
    // nobody has touched the screen for a while, until the next touch.
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(on, state.touches) {
        awake = true
        if (on) { kotlinx.coroutines.delay(HORIZON_AWAKE_MS); awake = false }
    }
    DisposableEffect(on && awake) {
        if (!on || !awake) return@DisposableEffect onDispose { }
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var level = Float.NaN
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
            override fun onSensorChanged(e: SensorEvent) {
                if (state.steering) return
                // The sensor counts from the phone's own upright side; the picture from the side that is up now.
                val turn = runCatching { context.display?.rotation }.getOrNull() ?: 0
                val (x, y, z) = when (turn) {
                    1 -> Triple(-e.values[1], e.values[0], e.values[2])
                    2 -> Triple(-e.values[0], -e.values[1], e.values[2])
                    3 -> Triple(e.values[1], -e.values[0], e.values[2])
                    else -> Triple(e.values[0], e.values[1], e.values[2])
                }
                val flat = hypot(x, y)
                // Lying flat there is no "down" to roll around: the wings stay level.
                val roll = if (flat < 2.2f) 0f else (atan2(x, y) * 180 / PI).toFloat()
                val pitch = (atan2(z, flat) * 180 / PI).toFloat()
                level = if (level.isNaN()) pitch else level + (pitch - level) * 0.004f
                val bank = roll.coerceIn(-60f, 60f)
                val rise = ((pitch - level) * 3.2f).coerceIn(-150f, 150f)
                // Less than the eye sees is not drawn: a phone on the table is a still picture.
                if (kotlin.math.abs(bank - state.bank.target) > 0.25f) state.bank.to(bank, stiffness = 220f)
                if (kotlin.math.abs(rise - state.pitch.target) > 0.9f) state.pitch.to(rise, stiffness = 220f)
            }
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager?.unregisterListener(listener); state.bank.to(0f, stiffness = 60f); state.pitch.to(0f, stiffness = 60f) }
    }
}

/** Flight: a horizon. Copilot's numbers when they are there, otherwise the phone's own tilt, and it says which. */
@Composable
internal fun FlightCentre(state: LineState, space: LineSpace, title: String, flight: FlightState?, elapsed: Long, tilt: Boolean, onOpen: () -> Unit) {
    val sim = flight?.simulation?.takeIf { flight.link == CopilotLink.ONLINE }
    val air = flight?.air?.takeIf { FlightPolling.effectiveLive(it.live, flight.airReceivedElapsedMs, elapsed) }
    val note = when {
        sim != null -> stringResource(R.string.line_flight_sim)
        flight != null && flight.link != CopilotLink.NOT_CONFIGURED && flight.link != CopilotLink.ONLINE -> stringResource(com.cahangir.launcher.feature.flight.linkText(flight.link))
        tilt -> stringResource(R.string.line_flight_phone)
        else -> null
    }
    val bank by remember { derivedStateOf { state.bank.value.roundToInt() } }
    val pitch by remember { derivedStateOf { (state.pitch.value / 3.2f).roundToInt() } }
    Box(Modifier.fillMaxSize()) {
        PageTitle(title, note)
        Row(Modifier.fillMaxWidth().offset { IntOffset(0, space.readingsY.roundToInt()) }.sidesPadding().padding(horizontal = Spacing.xl), horizontalArrangement = if (space.wide) Arrangement.spacedBy(36.dp, Alignment.End) else Arrangement.SpaceBetween) {
            if (sim != null) {
                Reading(sim.state.altitudeFt.roundToInt().toString(), "ft", stringResource(R.string.line_altitude))
                Reading(sim.state.airspeedKt.roundToInt().toString(), "kt", stringResource(R.string.line_speed))
                Reading("%03d".format(((sim.state.headingDeg.roundToInt() % 360) + 360) % 360), "°", stringResource(R.string.line_heading))
            } else {
                Reading("$bank", "°", stringResource(R.string.line_roll))
                Reading("$pitch", "°", stringResource(R.string.line_pitch))
                if (air?.currentDistanceCm != null) Reading(air.currentDistanceCm.roundToInt().toString(), "cm", "AIR")
            }
        }
        Box(Modifier.fillMaxSize().navigationBarsPadding().sidesPadding().padding(bottom = if (space.wide) 28.dp else 56.dp, end = if (space.wide) Spacing.xl else 0.dp), contentAlignment = if (space.wide) Alignment.BottomEnd else Alignment.BottomCenter) {
            LineButton(stringResource(R.string.cahangir_flight), onOpen, icon = CahangirIcons.Plane)
        }
    }
}

@Composable
private fun Reading(value: String, unit: String, label: String) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = LineNumber, color = CahangirColors.TextPrimary, maxLines = 1)
            Text(unit, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextSecondary, modifier = Modifier.padding(start = 3.dp, bottom = 7.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
    }
}

/** AIR's distance and the scanner's radar, live only while this screen is in front. */
@Composable
internal fun AirSide(flight: FlightState?, onConnect: () -> Unit) {
    SideScreen("AIR", action = { BareKey(CahangirIcons.Expand, stringResource(R.string.line_open_page), onConnect) }) {
        val now = rememberFlightNow(flight != null)
        CompositionLocalProvider(LocalFlightNow provides now) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                AirPanel(flight ?: FlightState(), onConnect)
                RadarPanel(flight ?: FlightState(), onConnect)
            }
        }
    }
}

@Composable
internal fun rememberFlightNow(on: Boolean): androidx.compose.runtime.State<Long> {
    val now = remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(on) { while (on) { now.longValue = android.os.SystemClock.elapsedRealtime(); kotlinx.coroutines.delay(500) } }
    return now
}

/** A place on the C: what it is called and what opens. */
class SignChoice(val icon: ImageVector, val label: Int, val open: () -> Unit)

/** Cahangir's own page, the last one: the line has closed into the C. Tap it and talk, run along it to a page, or type. */
@Composable
internal fun CahangirCentre(
    state: LineState, space: LineSpace, title: String, choices: List<SignChoice>, headline: String, about: String, online: Boolean,
    onTalk: () -> Unit, onType: () -> Unit, onSend: (String) -> Unit, onHeadline: () -> Unit, chips: List<Pair<String, () -> Unit>>,
) {
    val density = LocalDensity.current
    fun size(d: Float): TextUnit = with(density) { (d * space.dp(1f)).dp.toSp() }
    val picked = choices.getOrNull(state.choice)
    val cy = space.signCentreY
    val r = space.d(LineSpace.C_RADIUS)
    var text by rememberSaveable { mutableStateOf("") }
    Box(Modifier.fillMaxSize()) {
        PageTitle(title, stringResource(if (online) R.string.line_connected else R.string.line_offline_works))
        // Inside the C: what the finger points at, or the microphone.
        val talk = stringResource(R.string.line_talk)
        val inner = (LineSpace.C_RADIUS * 1.55f * space.dp(1f)).dp
        Box(
            Modifier.centredAt(space.signCentreX, cy).size(inner).clip(CircleShape)
                .clickable(remember { MutableInteractionSource() }, null, enabled = picked == null, role = Role.Button, onClick = onTalk).semantics { contentDescription = talk },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(picked?.icon ?: CahangirIcons.Mic, null, tint = if (picked != null) CahangirColors.Accent else CahangirColors.TextPrimary, modifier = Modifier.size(if (picked != null) 30.dp else 38.dp))
                Spacer(Modifier.height(6.dp))
                Text(picked?.let { stringResource(it.label) } ?: stringResource(R.string.line_talk_short), fontSize = size(if (picked != null) 18f else 15f), style = MaterialTheme.typography.titleMedium,
                    color = if (picked != null) CahangirColors.TextPrimary else CahangirColors.TextSecondary, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
        // The names around the C, quiet until a finger is on it.
        val p = remember { LinePoint() }
        val bend = remember(space) { space.bend(com.cahangir.launcher.core.config.LinePageKind.CAHANGIR, com.cahangir.launcher.core.config.LineDial.ARC) }
        choices.forEachIndexed { i, c ->
            LineGeometry.at(bend, (i + 0.5f) / choices.size, p)
            val out = space.d(40f)
            Icon(c.icon, null, tint = if (state.choice == i) CahangirColors.Accent else CahangirColors.TextMuted,
                modifier = Modifier.centredAt(p.x - p.nx * out, p.y - p.ny * out).graphicsLayer { val s = if (state.choice == i) 1.35f else 1f; scaleX = s; scaleY = s }.size(20.dp))
        }
        Column(
            (if (space.wide) Modifier.fillMaxHeight().offset { IntOffset((space.wordsX - space.wordsWidth / 2f).roundToInt(), 0) }.width(with(density) { space.wordsWidth.toDp() }) else Modifier.fillMaxSize())
                .navigationBarsPadding().imePadding().padding(start = Spacing.l, end = Spacing.l, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom,
        ) {
            if (headline.isNotEmpty()) Column(
                Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onHeadline).padding(horizontal = Spacing.l, vertical = Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(headline, fontSize = size(23f), lineHeight = size(28f), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (about.isNotEmpty()) Text(about, fontSize = size(16f), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextMuted, maxLines = 1, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(Spacing.l))
            if (chips.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                chips.forEach { (label, go) -> LineButton(label, go, filled = false) }
            }
            Spacer(Modifier.height(Spacing.l))
            LineField(text, { text = it }, stringResource(R.string.line_ask_hint), onGo = { if (text.isBlank()) onType() else { onSend(text.trim()); text = "" } },
                ime = ImeAction.Send, goIcon = CahangirIcons.Send, goLabel = stringResource(R.string.line_type), icon = CahangirIcons.Chat)
        }
    }
}

