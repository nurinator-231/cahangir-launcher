package com.cahangir.launcher.feature.flight

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import com.cahangir.launcher.feature.flight.intro.FlightIntroLayer
import com.cahangir.launcher.feature.flight.intro.IntroTargets
import com.cahangir.launcher.feature.flight.intro.LocalIntroTargets
import com.cahangir.launcher.feature.flight.intro.introAllowed
import com.cahangir.launcher.feature.flight.intro.introTarget
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.flight.DrawerGeometry
import com.cahangir.launcher.core.flight.FlightSection
import com.cahangir.launcher.core.flight.FlightState
import com.cahangir.launcher.core.flight.SectionTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Phone elapsed-realtime "now", ticking once a second while Flight Mode is visible (for data ages). */
val LocalFlightNow = compositionLocalOf<State<Long>> { mutableStateOf(0L) }

/** Callbacks from Flight Mode's content to its owner. */
class FlightActions(
    val onClose: () -> Unit,
    val onRefresh: () -> Unit,
    val onPair: (host: String, port: String, code: String) -> Unit,
    val onClearPair: () -> Unit,
    val onForget: () -> Unit,
    val onConnectViaServer: () -> Unit = {},
)

/**
 * Flight Mode: radar first, then the other panels in a vertical list. Polls Copilot only while this is shown
 * and the launcher is resumed.
 */
@Composable
fun FlightModeScreen(vm: FlightViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val animationsOff = rememberAnimationsOff()
    // Entry scene: 0 = playing, panels hidden; 1 = panels shown, scene finishing; 2 = done.
    val intro = remember { mutableIntStateOf(if (introAllowed(context, animationsOff)) 0 else 2) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, vm) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> vm.start()
                Lifecycle.Event.ON_PAUSE -> { vm.stop(); intro.intValue = 2 }   // leaving mid-scene: just show the panels
                else -> Unit
            }
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.start()
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); vm.stop() }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val pair by vm.pair.collectAsStateWithLifecycle()
    val targets = remember { IntroTargets() }
    var sceneOn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (intro.intValue != 0) return@LaunchedEffect
        delay(320)                       // let the panel's own open animation settle before the scene layer goes on top
        sceneOn = true
        delay(9_000)                     // safety: never keep Flight Mode hidden
        if (intro.intValue == 0) intro.intValue = 2
    }
    BackHandler(enabled = intro.intValue < 2) { intro.intValue = 2; onClose() }
    val shown by animateFloatAsState(if (intro.intValue >= 1) 1f else 0f, tween(600), label = "flight-boot")

    Box(Modifier.fillMaxSize().background(FlightColors.Background)) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown; val k = 0.985f + 0.015f * shown; scaleX = k; scaleY = k }) {
            CompositionLocalProvider(LocalIntroTargets provides (if (intro.intValue == 0) targets else null)) {
                FlightModeContent(
                    state = state, pair = pair, savedAddress = vm.savedAddress,
                    actions = remember(vm) { FlightActions(onClose, vm::refresh, vm::pair, vm::clearPairResult, vm::forget, vm::connectViaServer) },
                )
            }
        }
        if (intro.intValue == 0 && !sceneOn) {
            // the hidden panels must not take taps before the scene layer is up
            Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } })
        }
        if (sceneOn && intro.intValue < 2) {
            FlightIntroLayer(
                targets = targets,
                onBoot = { if (intro.intValue == 0) intro.intValue = 1 },
                onDone = { intro.intValue = 2 },
            )
        }
    }
}

@Composable
fun FlightModeContent(
    state: FlightState,
    pair: PairUi,
    savedAddress: String?,
    actions: FlightActions,
    initialDrawerOpen: Boolean = false,
    tickClock: Boolean = true,
    nowElapsed: () -> Long = SystemClock::elapsedRealtime,
) {
    val now = produceState(nowElapsed()) {
        while (tickClock) { delay(1_000); value = nowElapsed() }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val animationsOff = rememberAnimationsOff()
    var active by remember { mutableStateOf(FlightSection.AIR) }
    // Set while a menu-driven scroll runs and until the user scrolls by hand: the observer must not fight it.
    var navLock by remember { mutableStateOf<FlightSection?>(null) }
    val drawer = remember { Animatable(if (initialDrawerOpen) 1f else 0f) }
    val density = LocalDensity.current

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) navLock = null }
    }
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val bounds = info.visibleItemsInfo.map { SectionTracker.Bounds(it.index, it.offset, it.offset + it.size) }
            Triple(bounds, info.viewportEndOffset - info.viewportStartOffset, !listState.canScrollForward)
        }.collect { (bounds, height, atEnd) ->
            active = SectionTracker.active(bounds, height, active, atEnd, navLock)
        }
    }

    fun navigate(section: FlightSection) {
        navLock = section
        active = section
        scope.launch { closeDrawer(drawer, animationsOff) }
        scope.launch {
            if (animationsOff) listState.scrollToItem(section.ordinal) else listState.animateScrollToItem(section.ordinal)
        }
    }

    BackHandler(enabled = drawer.targetValue > 0f) { scope.launch { closeDrawer(drawer, animationsOff) } }

    CompositionLocalProvider(LocalFlightNow provides now) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(FlightColors.Background)
                .testTag("flight-root")
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val drawerWidthPx = DrawerGeometry.width(widthPx.roundToInt(), with(density) { 220.dp.roundToPx() }, with(density) { 400.dp.roundToPx() })
            val gestureLeft = WindowInsets.systemGestures.getLeft(density, LocalLayoutDirection.current)
            val edgePx = DrawerGeometry.edgeZone(gestureLeft, with(density) { 24.dp.roundToPx() })
            val slop = LocalViewConfiguration.current.touchSlop
            val flingPx = with(density) { 600.dp.toPx() }

            Column(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF0B1522), FlightColors.Background, FlightColors.Background)))
                    // Edge swipe → drawer. Watches the Initial pass; claims the gesture only once it is clearly
                    // horizontal and rightward, otherwise the list scrolls as usual.
                    .pointerInput(edgePx, drawerWidthPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (drawer.targetValue > 0f || down.position.x > edgePx) return@awaitEachGesture
                            val tracker = VelocityTracker()
                            var dragging = false
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                tracker.addPosition(ch.uptimeMillis, ch.position)
                                if (!ch.pressed) break
                                val dx = ch.position.x - down.position.x
                                val dy = ch.position.y - down.position.y
                                if (!dragging) {
                                    if (dx > slop && abs(dx) > abs(dy) * 1.5f) dragging = true
                                    else if (abs(dy) > slop || dx < -slop) return@awaitEachGesture
                                }
                                if (dragging) {
                                    ch.consume()
                                    scope.launch { drawer.snapTo((dx / drawerWidthPx).coerceIn(0f, 1f)) }
                                }
                            }
                            if (dragging) {
                                val open = DrawerGeometry.settleOpen(drawer.value, tracker.calculateVelocity().x, flingPx)
                                scope.launch { if (open) openDrawer(drawer, animationsOff) else closeDrawer(drawer, animationsOff) }
                            }
                        }
                    }
            ) {
                TopBar(state, active, onMenu = { scope.launch { openDrawer(drawer, animationsOff) } }, onClose = actions.onClose)
                FlightList(state, pair, savedAddress, actions, listState, onNavigate = ::navigate)
            }

            // Scrim: blocks the panels underneath while the drawer is open; tap or swipe left closes.
            if (drawer.value > 0f || drawer.targetValue > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = drawer.value }
                        .background(FlightColors.Scrim)
                        .testTag("flight-scrim")
                        .semantics { contentDescription = "Close menu" }
                        .pointerInput(Unit) { detectTapGestures { scope.launch { closeDrawer(drawer, animationsOff) } } }
                        .pointerInput(drawerWidthPx) { drawerDrag(drawer, drawerWidthPx.toFloat(), flingPx, scope, animationsOff) }
                )
                FlightDrawer(
                    state = state, active = active,
                    modifier = Modifier
                        .width(with(density) { drawerWidthPx.toDp() })
                        .fillMaxHeight()
                        .offset { IntOffset(((drawer.value - 1f) * drawerWidthPx).roundToInt(), 0) }
                        .pointerInput(drawerWidthPx) { drawerDrag(drawer, drawerWidthPx.toFloat(), flingPx, scope, animationsOff) },
                    onSelect = ::navigate,
                )
            }
        }
    }
}

private suspend fun openDrawer(a: Animatable<Float, *>, instant: Boolean) {
    if (instant) a.snapTo(1f) else a.animateTo(1f, tween(220))
}

private suspend fun closeDrawer(a: Animatable<Float, *>, instant: Boolean) {
    if (instant) a.snapTo(0f) else a.animateTo(0f, tween(180))
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.drawerDrag(
    drawer: Animatable<Float, *>, widthPx: Float, flingPx: Float, scope: CoroutineScope, instant: Boolean,
) {
    val tracker = VelocityTracker()
    detectHorizontalDragGestures(
        onDragStart = { tracker.resetTracking() },
        onDragEnd = {
            val open = DrawerGeometry.settleOpen(drawer.value, tracker.calculateVelocity().x, flingPx)
            scope.launch { if (open) openDrawer(drawer, instant) else closeDrawer(drawer, instant) }
        },
        onDragCancel = { scope.launch { openDrawer(drawer, instant) } },
    ) { change, dx ->
        change.consume()
        tracker.addPosition(change.uptimeMillis, change.position)
        scope.launch { drawer.snapTo((drawer.value + dx / widthPx).coerceIn(0f, 1f)) }
    }
}

@Composable
private fun TopBar(state: FlightState, active: FlightSection, onMenu: () -> Unit, onClose: () -> Unit) {
    val scanner = rememberFlightView(state)
    val air = rememberAirView(state)
    // The status follows the device on screen: AIR on its panel, the scanner elsewhere.
    val (statusLabel, statusColor) = if (active == FlightSection.AIR) air.statusLabel to air.statusColor else scanner.statusLabel to scanner.statusColor
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 6.dp)
            .height(60.dp)
            .introTarget("top"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(FlightIcons.Menu, stringResource(R.string.flight_open_menu), onMenu, Modifier.testTag("flight-menu"))
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(stringResource(R.string.flight_title), color = FlightColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.4.sp)
            Text(
                stringResource(sectionTitle(active)), color = FlightColors.BlueSoft, fontSize = 11.sp, letterSpacing = 1.4.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("flight-active-label"),
            )
        }
        StatusTag(statusLabel, statusColor, Modifier.testTag("flight-top-status"))
        Spacer(Modifier.width(4.dp))
        RoundIconButton(com.cahangir.launcher.designsystem.CahangirIcons.Close, stringResource(R.string.flight_close), onClose)
    }
}

@Composable
fun RoundIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(FlightColors.Raised).border(1.dp, FlightColors.BorderLit, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = FlightColors.Text, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun FlightList(
    state: FlightState, pair: PairUi, savedAddress: String?, actions: FlightActions, listState: LazyListState,
    onNavigate: (FlightSection) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("flight-list"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        for (section in FlightSection.ordered) {
            item(key = section.key, contentType = section.key) {
                Box(Modifier.navigationBarsPaddingIfLast(section).introTarget("s-${section.key}").testTag("section-${section.key}")) {
                    when (section) {
                        FlightSection.AIR -> AirPanel(state, onConnect = { onNavigate(FlightSection.CONNECTION) })
                        FlightSection.RADAR -> RadarPanel(state, onConnect = { onNavigate(FlightSection.CONNECTION) })
                        FlightSection.CONNECTION -> ConnectionPanel(state, pair, savedAddress, actions)
                        FlightSection.TELEMETRY -> TelemetryPanel(state)
                        FlightSection.MEASUREMENTS -> MeasurementsPanel(state)
                        FlightSection.SIMULATION -> SimulationPanel(state)
                        FlightSection.EVENTS -> EventsPanel(state)
                        FlightSection.DIAGNOSTICS -> DiagnosticsPanel(state)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.navigationBarsPaddingIfLast(s: FlightSection): Modifier =
    if (s == FlightSection.DIAGNOSTICS) this.navigationBarsPadding() else this

fun sectionTitle(s: FlightSection): Int = when (s) {
    FlightSection.AIR -> R.string.flight_s_air
    FlightSection.RADAR -> R.string.flight_s_radar
    FlightSection.CONNECTION -> R.string.flight_s_connection
    FlightSection.TELEMETRY -> R.string.flight_s_telemetry
    FlightSection.MEASUREMENTS -> R.string.flight_s_measurements
    FlightSection.SIMULATION -> R.string.flight_s_simulation
    FlightSection.EVENTS -> R.string.flight_s_events
    FlightSection.DIAGNOSTICS -> R.string.flight_s_diagnostics
}

fun sectionIcon(s: FlightSection): ImageVector = when (s) {
    FlightSection.AIR -> FlightIcons.Air
    FlightSection.RADAR -> FlightIcons.Radar
    FlightSection.CONNECTION -> FlightIcons.Link
    FlightSection.TELEMETRY -> FlightIcons.Pulse
    FlightSection.MEASUREMENTS -> FlightIcons.Bars
    FlightSection.SIMULATION -> FlightIcons.Plane
    FlightSection.EVENTS -> FlightIcons.List
    FlightSection.DIAGNOSTICS -> FlightIcons.Wrench
}

@Composable
private fun FlightDrawer(state: FlightState, active: FlightSection, modifier: Modifier, onSelect: (FlightSection) -> Unit) {
    val view = rememberFlightView(state)
    val shape = RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp)
    Column(
        modifier
            .testTag("flight-drawer")
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xF20F1A28), Color(0xF7080D13))))
            .border(1.dp, Brush.verticalGradient(listOf(FlightColors.Blue.copy(alpha = 0.45f), FlightColors.Border)), shape)
            .systemBarsPadding()
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF15263A), Color(0xFF0B131C))))
                    .border(1.dp, FlightColors.BorderLit, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("C", color = FlightColors.BlueSoft, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            Column(Modifier.padding(start = 12.dp)) {
                Text("CAHANGIR", color = FlightColors.Text, fontSize = 14.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.flight_title), color = FlightColors.Muted, fontSize = 11.sp, letterSpacing = 1.6.sp)
            }
        }
        Row(Modifier.padding(start = 6.dp, top = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(view.statusColor))
            Text(
                "  ${view.statusLabel} · ${view.linkLabel}", color = FlightColors.Muted, fontSize = 12.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        for (s in FlightSection.ordered) {
            val selected = s == active
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) FlightColors.Blue.copy(alpha = 0.13f) else Color.Transparent)
                    .border(1.dp, if (selected) FlightColors.Blue.copy(alpha = 0.45f) else Color.Transparent, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Tab) { onSelect(s) }
                    .semantics { this.selected = selected; stateDescription = if (selected) "current section" else "" }
                    .testTag("drawer-${s.key}")
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(if (selected) FlightColors.Blue else Color.Transparent))
                Spacer(Modifier.width(10.dp))
                Icon(sectionIcon(s), null, tint = if (selected) FlightColors.Blue else FlightColors.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(sectionTitle(s)), color = if (selected) FlightColors.Text else FlightColors.Muted, fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.flight_drawer_foot), color = FlightColors.Faint, fontSize = 11.sp, modifier = Modifier.padding(6.dp))
    }
}

/** Monospace value text with tabular digits. */
val MonoFamily = FontFamily.Monospace
