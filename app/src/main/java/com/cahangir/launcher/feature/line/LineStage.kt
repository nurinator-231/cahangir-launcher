package com.cahangir.launcher.feature.line

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.LineTheme
import com.cahangir.launcher.designsystem.ThemeTokens
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the stage tells the launcher. */
class LineEvents(
    /** A page or side came to rest (id, -1..1). */
    val settled: (LinePage, Int) -> Unit = { _, _ -> },
    /** Pulled down on the first page. */
    val pullDown: () -> Unit = {},
    /** Swiped past the outermost side screen: -1 to the left, 1 to the right. */
    val swipeOut: (Int) -> Unit = {},
    val doubleTap: () -> Unit = {},
    /** Held on an empty place. */
    val hold: () -> Unit = {},
    /** Let go on the C with a destination under the finger. */
    val choose: (Int) -> Unit = {},
    /** The length was changed on the Focus ring. */
    val minutes: (Int) -> Unit = {},
)

/** What the instruments show; all of it is read while drawing. */
class LineLive(
    val day: LineDay,
    /** Minutes of the day now. */
    val now: Int,
    /** A Focus session is on: minutes left and the part of it still left (0..1); null = none. */
    val focusLeft: Pair<Float, Float>?,
    /** How many destinations lie along the C. */
    val choices: Int,
)

/** Pages, their sides, the one line through all of them, and every touch that moves them. */
@Composable
fun LineStage(
    line: LineConfig,
    theme: ThemeConfig,
    state: LineState,
    live: LineLive,
    events: LineEvents,
    /** Off while something lies over the pages. */
    enabled: Boolean,
    /** Customise is open: the page stands back and only pages can be turned. */
    editing: Boolean,
    modifier: Modifier = Modifier,
    /** [active] = in front and at rest: only then sensors, polling and the keyboard may run. */
    content: @Composable (page: LinePage, what: LineSide, side: Int, active: Boolean, space: LineSpace) -> Unit,
) {
    val edge = CahangirColors.TextMuted.copy(alpha = 0.55f)
    val desk = CahangirColors.OverlayTop
    BoxWithConstraints(modifier.fillMaxSize().drawBehind { if (state.edit.value > 0.001f) drawRect(desk) }) {
        val density = LocalDensity.current
        val space = remember(maxWidth, maxHeight, density) { with(density) { LineSpace(maxWidth.toPx(), maxHeight.toPx(), this.density) } }
        val pages = line.shown
        val now by rememberUpdatedState(line)
        val liveNow by rememberUpdatedState(live)
        val eventsNow by rememberUpdatedState(events)
        val enabledNow by rememberUpdatedState(enabled)
        val editingNow by rememberUpdatedState(editing)
        val haptics = LocalHapticFeedback.current
        val tick: (HapticFeedbackType) -> Unit = { t -> if (now.haptics) haptics.performHapticFeedback(t) }

        val tokens: Map<String, ThemeTokens> = remember(line.palette, line.glass, line.pages, theme) { pages.associate { it.id to LineTheme.tokens(line, theme, it) } }
        val paint = rememberLinePaint(line, pages, space, rememberTextMeasurer())
        paint.state = state
        paint.live = live
        state.liveNow = { liveNow }

        LaunchedEffect(Unit) { state.enter.to(1f, stiffness = 38f, damping = 0.93f) }
        LaunchedEffect(editing) { state.edit.to(if (editing) 1f else 0f, stiffness = 210f) }
        // The hand rests on the time that is now, unless a finger holds it.
        LaunchedEffect(live.now, state.scrubbing) { if (!state.scrubbing) state.time.to(live.now.toFloat(), stiffness = 90f, damping = 0.86f) }
        // A page that was removed or hidden must not leave the column pointing past its end.
        LaunchedEffect(pages.size) { if (state.page.target > pages.size - 1) state.page.to((pages.size - 1).toFloat()) }

        val drag = remember(state, space) {
            LineDrag(state, space, line = { now }, events = { eventsNow }, tick = tick)
        }
        drag.shadePx = with(density) { 64.dp.toPx() }

        val here by remember(state, line) { derivedStateOf { state.index(line) } }
        // The screens beside the page in front are put together while nothing moves, so a swipe has them ready.
        var warm by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(here, pages) {
            warm = null
            delay(WARM_AFTER_MS)
            state.tidy(line)
            warm = pages.getOrNull(here)?.id
        }

        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val e = state.edit.value
                    if (e > 0.001f) {
                        val s = mix(1f, EDIT_SCALE, e)
                        scaleX = s; scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        translationY = size.height * 0.04f * e
                        shape = RoundedCornerShape((36.dp * e))
                        clip = true
                    }
                }
                .drawBehind { with(paint) { draw() } }
                .drawWithContent {
                    drawContent()
                    // The edge of the page while it stands back in Customise.
                    val e = state.edit.value
                    if (e > 0.001f) drawRoundRect(edge, cornerRadius = CornerRadius(36.dp.toPx() * e), style = Stroke(5.dp.toPx()), alpha = e.coerceIn(0f, 1f))
                }
                .nestedScroll(drag.nested)
                .pointerInput(drag) { stageGestures(drag, { enabledNow }, { editingNow }) },
        ) {
            pages.forEachIndexed { i, p -> key(p.id) {
                val near by remember(i) { derivedStateOf { abs(state.page.value - i) < 1.02f || abs(state.index(now) - i) <= 1 } }
                if (near) CahangirTheme(tokens.getValue(p.id)) {
                    val side = state.side(p.id)
                    val onTop by remember(i) { derivedStateOf { abs(state.page.value - i) < 0.5f } }
                    Slot(state, i, p.id, 0, space) {
                        Box(Modifier.fillMaxSize()) {
                            // Behind the content, not around it: only a press on an empty place reaches it, so holding an
                            // app opens that app's own menu and nothing else.
                            if (enabled && !editing) Box(
                                Modifier.fillMaxSize().pointerInput(Unit) {
                                    detectTapGestures(
                                        onDoubleTap = { eventsNow.doubleTap() },
                                        onLongPress = { tick(HapticFeedbackType.LongPress); eventsNow.hold() },
                                    )
                                },
                            )
                            val resting by remember { derivedStateOf { abs(side.value) < 0.5f } }
                            content(p, p.centre, 0, onTop && resting && enabled && !editing, space)
                        }
                    }
                    for (s in intArrayOf(-1, 1)) {
                        val what = if (s < 0) p.left else p.right
                        if (what == LineSide.NONE) continue
                        val wanted by remember(s) { derivedStateOf { side.value * s > 0.002f || side.target.roundToInt() == s } }
                        if (wanted || warm == p.id) Slot(state, i, p.id, s, space) {
                            val shown by remember { derivedStateOf { side.value * s > 0.5f } }
                            content(p, what, s, onTop && shown && enabled && !editing, space)
                        }
                    }
                }
            } }
            // In Customise the page is a picture of itself: only whole pages move.
            if (editing) Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } })
        }
    }
}

/** One screen: fades and slides with the column and its side, and is not placed at all (no touches) while out of sight. */
@Composable
private fun Slot(state: LineState, index: Int, id: String, at: Int, space: LineSpace, content: @Composable () -> Unit) {
    val side = state.side(id)
    fun d() = state.page.value - index
    fun x() = at - side.value.coerceIn(-1.3f, 1.3f)
    fun shown(): Float = (1f - smooth(0.06f, 0.52f, abs(d()))) * (1f - smooth(0.1f, 0.8f, abs(x())))
    val visible by remember(index, at) { derivedStateOf { shown() > 0.012f } }
    Box(
        Modifier.fillMaxSize()
            .layout { m, c ->
                val p = m.measure(c)
                layout(p.width, p.height) {
                    if (visible) p.placeWithLayer(0, 0) {
                        alpha = shown()
                        translationY = -d() * space.d(230f)
                        translationX = x() * space.w * 0.62f
                    }
                }
            },
    ) { content() }
}

private const val WARM_AFTER_MS = 650L
internal const val EDIT_SCALE = 0.38f

/** A drag that turns pages or sides, from an empty place or from the end of a list. */
internal class LineDrag(
    val state: LineState,
    val space: LineSpace,
    val line: () -> LineConfig,
    val events: () -> LineEvents,
    val tick: (HapticFeedbackType) -> Unit,
) {
    var shadePx = 0f
    private var axis = 0
    private var from = 0
    private var page: LinePage? = null
    private var moved = 0f
    private var fired = false
    val active: Boolean get() = axis != 0

    fun begin(vertical: Boolean) {
        val l = line()
        axis = if (vertical) 1 else 2
        page = state.current(l)
        from = if (vertical) state.index(l) else state.side(page!!.id).target.roundToInt()
        moved = if (vertical) (state.page.value - from) * -space.d(LineState.PAGE_TRAVEL) else (state.side(page!!.id).value - from) * -space.d(LineState.SIDE_TRAVEL)
        fired = false
    }

    private fun limits(): Pair<Int, Int> {
        val p = page ?: return 0 to 0
        return (if (p.left != LineSide.NONE) -1 else 0) to (if (p.right != LineSide.NONE) 1 else 0)
    }

    fun move(delta: Float) {
        moved += delta
        if (axis == 1) {
            val last = line().shown.size - 1
            var v = from - moved / space.d(LineState.PAGE_TRAVEL)
            v = v.coerceIn(from - 1f, from + 1f)
            if (v < 0f) v *= 0.22f
            if (v > last) v = last + (v - last) * 0.22f
            state.page.set(v)
            if (from == 0 && moved > shadePx && !fired) { fired = true; events().pullDown(); release(0f) }
        } else if (axis == 2) {
            val (lo, hi) = limits()
            var v = from - moved / space.d(LineState.SIDE_TRAVEL)
            v = v.coerceIn(from - 1.2f, from + 1.2f)
            if (v < lo) v = lo + (v - lo) * 0.2f
            if (v > hi) v = hi + (v - hi) * 0.2f
            state.side(page!!.id).set(v)
        }
    }

    /** [velocity] in px/s along the axis. */
    fun release(velocity: Float) {
        val a = axis
        axis = 0
        val p = page ?: return
        val l = line()
        if (a == 1) {
            val v = -velocity / space.d(LineState.PAGE_TRAVEL)
            val goal = LineState.settle(state.page.value, v, from, 0.28f, 0, l.shown.size - 1)
            state.page.to(goal.toFloat(), v.coerceIn(-9f, 9f), stiffness = 150f)
            if (goal != from) { tick(HapticFeedbackType.SegmentTick); events().settled(l.shown[goal], state.side(l.shown[goal].id).target.roundToInt()) }
        } else if (a == 2) {
            val (lo, hi) = limits()
            val v = -velocity / space.d(LineState.SIDE_TRAVEL)
            val g = state.side(p.id)
            val goal = LineState.settle(g.value, v, from, 0.22f, lo, hi)
            g.to(goal.toFloat(), v.coerceIn(-12f, 12f), stiffness = 190f)
            if (goal != from) { tick(HapticFeedbackType.SegmentTick); events().settled(p, goal) }
            else if (abs(moved) > space.d(72f)) {
                val dir = if (moved > 0) -1 else 1
                if (from + dir < lo || from + dir > hi) events().swipeOut(dir)
            }
        }
    }

    // What a list or the pages of apps could not use goes on to the column. The first bit is swallowed, so reaching the
    // end of a list does not turn the page by accident.
    private var spare = Offset.Zero
    val nested = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || axis == 0) return Offset.Zero
            return if (axis == 1) { move(available.y); Offset(0f, available.y) } else { move(available.x); Offset(available.x, 0f) }
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || axis != 0) return Offset.Zero
            // Not `!= Offset.Zero`: a pager at its end reports -0.0, which is a different Offset.
            if (consumed.getDistance() > 0.01f) { spare = Offset.Zero; return Offset.Zero }
            spare += available
            val slack = space.d(18f)
            if (abs(spare.y) > slack || abs(spare.x) > slack) {
                begin(vertical = abs(spare.y) > abs(spare.x))
                spare = Offset.Zero
            }
            return available
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            spare = Offset.Zero
            if (axis == 0) return Velocity.Zero
            release(if (axis == 1) available.y else available.x)
            return available
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.stageGestures(drag: LineDrag, enabled: () -> Boolean, editing: () -> Boolean) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!enabled() && !editing()) return@awaitEachGesture
        if (!editing() && drag.state.resting(drag.line())) {
            val scrub = LineScrub.start(drag, down.position)
            if (scrub != null) {
                down.consume()
                // Along the line it is the instrument; across it the finger pulls the line itself, and the page turns.
                val across = scrubLoop(down, scrub, slop) ?: return@awaitEachGesture
                pageLoop(across, (across.position - down.position).vertical, drag)
                return@awaitEachGesture
            }
        }
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var total = Offset.Zero
        var mine = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val c = event.changes.firstOrNull { it.id == down.id } ?: break
            // The press itself: whoever lies under the finger may take it (a button, a long press), a drag is still ours.
            if (!c.previousPressed) continue
            if (!c.pressed) {
                if (mine) { val v = tracker.calculateVelocity(); drag.release(if (total.vertical) v.y else v.x); c.consume() }
                return@awaitEachGesture
            }
            if (!mine) {
                // Somebody inside took it (a list, a widget, an icon being dragged): it stays theirs.
                if (c.isConsumed || drag.active) return@awaitEachGesture
                total += c.positionChange()
                tracker.addPosition(c.uptimeMillis, c.position)
                if (total.getDistance() > slop) {
                    drag.begin(total.vertical)
                    mine = true
                    c.consume()
                }
            } else {
                tracker.addPosition(c.uptimeMillis, c.position)
                val d = c.positionChange()
                if (drag.active) drag.move(if (total.vertical) d.y else d.x)
                c.consume()
            }
        }
        if (mine) drag.release(0f)
    }
}

private val Offset.vertical: Boolean get() = abs(y) > abs(x)

/** The finger on the line. Returns the change at which it turned out to pull across the line (a page or side), else null. */
private suspend fun AwaitPointerEventScope.scrubLoop(down: PointerInputChange, scrub: LineScrub, slop: Float): PointerInputChange? {
    val id: PointerId = down.id
    var far = false
    // A finger that rests on the line takes it at once; one that starts to move shows first where it goes.
    val early = withTimeoutOrNull(HOLD_TAKES_MS) {
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: return@withTimeoutOrNull null
            c.consume()
            if (!c.pressed || (c.position - down.position).getDistance() > slop) return@withTimeoutOrNull c
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    if (early != null && early.pressed && scrub.across(early.position - down.position)) return early
    scrub.grab()
    scrub.move(down.position, first = true)
    if (early != null) {
        if (!early.pressed) { scrub.end(false); return null }
        far = true
        scrub.move(early.position, first = false)
    }
    while (true) {
        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: break
        c.consume()
        if (!far && (c.position - down.position).getDistance() > slop) far = true
        if (!c.pressed) { scrub.end(far); return null }
        if (far) scrub.move(c.position, first = false)
    }
    scrub.end(far)
    return null
}

/** A page or side drag that began on the line: every later movement is ours. */
private suspend fun AwaitPointerEventScope.pageLoop(start: PointerInputChange, vertical: Boolean, drag: LineDrag) {
    val tracker = VelocityTracker()
    tracker.addPosition(start.uptimeMillis, start.position)
    drag.begin(vertical)
    while (true) {
        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == start.id } ?: break
        tracker.addPosition(c.uptimeMillis, c.position)
        val d = c.positionChange()
        c.consume()
        if (!c.pressed) { val v = tracker.calculateVelocity(); drag.release(if (vertical) v.y else v.x); return }
        if (drag.active) drag.move(if (vertical) d.y else d.x)
    }
    drag.release(0f)
}

private const val HOLD_TAKES_MS = 110L

/** A finger on the line itself: turns the dial, runs along the letters, sets the ring, flies the horizon, picks on the C. */
internal class LineScrub private constructor(private val drag: LineDrag, private val page: LinePage, private val start: Offset) {
    private val state = drag.state
    private val line = drag.line()
    private val bend = drag.space.bend(page.kind, line.dial).let {
        if (page.kind == LinePageKind.FLIGHT) it.copy(a = it.a + state.bank.value, y = it.y + drag.space.d(state.pitch.value)) else it
    }
    private var last = Int.MIN_VALUE

    fun grab() = state.grab()

    /** Whether a first movement goes across the line rather than along it. */
    fun across(d: Offset): Boolean {
        val (u, _) = LineGeometry.nearest(bend, start.x, start.y, 240)
        val p = LineGeometry.at(bend, u)
        val over = abs(d.x * p.nx + d.y * p.ny)
        val along = abs(d.x * -p.ny + d.y * p.nx)
        return over > along * 1.4f
    }

    fun move(at: Offset, first: Boolean) {
        val (u, _) = LineGeometry.nearest(bend, at.x, at.y, 240)
        when (page.kind) {
            LinePageKind.HOME -> {
                state.scrubbing = true
                val day = live().day
                val t = day.minute(u)
                val half = (t / 30f).roundToInt()
                if (half != last) { last = half; drag.tick(HapticFeedbackType.SegmentFrequentTick) }
                state.time.to(t, stiffness = 900f)
            }
            LinePageKind.APPS -> if (state.letters.isNotEmpty()) {
                val i = (u * state.letters.size).toInt().coerceIn(0, state.letters.size - 1)
                state.picking = true
                if (i != last) { last = i; drag.tick(HapticFeedbackType.SegmentTick) }
                state.letter.to(i.toFloat(), stiffness = 700f)
            }
            LinePageKind.FOCUS -> {
                var m = (u * 24).roundToInt() * 5
                // The ring has a top: it stops there instead of jumping from two hours to nothing.
                if (!first && abs(m - state.minutes.target) > 70f) m = if (state.minutes.target > 60f) 120 else 5
                m = m.coerceIn(5, 120)
                if (m != last) { last = m; drag.tick(HapticFeedbackType.SegmentTick) }
                state.minutes.to(m.toFloat(), stiffness = 420f)
            }
            LinePageKind.FLIGHT -> {
                state.steering = true
                state.bank.to(((at.x - start.x) / drag.space.d(1f) * 0.28f).coerceIn(-42f, 42f), stiffness = 400f, damping = 0.9f)
                state.pitch.to(((at.y - start.y) / drag.space.d(1f)).coerceIn(-130f, 130f), stiffness = 400f, damping = 0.9f)
            }
            LinePageKind.CAHANGIR -> {
                val n = live().choices
                val i = (u * n).toInt().coerceIn(0, (n - 1).coerceAtLeast(0))
                if (i != last) { last = i; state.choice = i; drag.tick(HapticFeedbackType.SegmentTick) }
            }
            LinePageKind.PANEL -> Unit
        }
    }

    fun end(moved: Boolean) {
        when (page.kind) {
            LinePageKind.HOME -> state.releaseTime()
            LinePageKind.APPS -> state.releaseLetter(moved)
            LinePageKind.FOCUS -> drag.events().minutes(state.minutes.target.roundToInt())
            LinePageKind.FLIGHT -> {
                state.steering = false
                state.bank.to(0f, stiffness = 60f, damping = 0.58f)
                state.pitch.to(0f, stiffness = 60f, damping = 0.7f)
            }
            LinePageKind.CAHANGIR -> {
                val i = state.choice
                state.choice = -1
                if (i >= 0) drag.events().choose(i)
            }
            LinePageKind.PANEL -> Unit
        }
    }

    private fun live() = requireNotNull(state.liveNow())

    companion object {
        fun start(drag: LineDrag, at: Offset): LineScrub? {
            val line = drag.line()
            val page = drag.state.current(line)
            if (page.kind == LinePageKind.PANEL) return null
            if (page.kind == LinePageKind.APPS && (!line.letters || drag.state.letters.isEmpty())) return null
            if (page.kind == LinePageKind.FOCUS && drag.state.liveNow()?.focusLeft != null) return null
            val s = LineScrub(drag, page, at)
            val (_, d) = LineGeometry.nearest(s.bend, at.x, at.y)
            val reach = when (page.kind) { LinePageKind.APPS -> 24f; LinePageKind.CAHANGIR -> 30f; else -> 28f }
            return if (d < drag.space.d(reach)) s else null
        }
    }
}
