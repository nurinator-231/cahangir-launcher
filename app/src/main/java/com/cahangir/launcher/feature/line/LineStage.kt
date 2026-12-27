package com.cahangir.launcher.feature.line

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.core.system.FrameMeter
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.LineTheme
import com.cahangir.launcher.designsystem.ThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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
data class LineLive(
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
        val bars = androidx.compose.foundation.layout.WindowInsets.safeDrawing
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current
        val left = bars.getLeft(density, rtl)
        val right = bars.getRight(density, rtl)
        val space = remember(maxWidth, maxHeight, density, left, right) { with(density) { LineSpace(maxWidth.toPx(), maxHeight.toPx(), this.density, left.toFloat(), right.toFloat()) } }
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
        val seen = remember { intArrayOf(live.now) }
        LaunchedEffect(live.now, state.scrubbing) {
            // The clock stands while the launcher is out of sight: a step this large means the user was somewhere else.
            val gone = live.now - seen[0]
            val from = seen[0]
            seen[0] = live.now
            if (state.scrubbing) return@LaunchedEffect
            if (gone >= AWAY_MIN && now.alive && moves()) state.returned(from, live.now)
            else if (gone != 0 || abs(state.time.target - live.now) > 0.5f) state.time.to(live.now.toFloat(), stiffness = 90f, damping = 0.86f)
        }
        // A page that was removed or hidden must not leave the column pointing past its end.
        LaunchedEffect(pages.size) { if (state.page.target > pages.size - 1) state.page.to((pages.size - 1).toFloat()) }

        val drag = remember(state, space) {
            LineDrag(state, space, line = { now }, events = { eventsNow }, tick = tick)
        }
        drag.shadePx = with(density) { 64.dp.toPx() }

        val here by remember(state, line) { derivedStateOf { state.index(line) } }
        // The screens beside the page in front are put together one after the other while nothing moves and no finger is
        // down, so a swipe has them ready and nothing stutters for it. Those of the page left behind go only then, too.
        var warm by remember { mutableStateOf<String?>(null) }
        var warmSides by remember { mutableIntStateOf(0) }
        LaunchedEffect(here, pages) {
            suspend fun quiet() { do { delay(WARM_AFTER_MS) } while (!state.quiet(now)) }
            quiet()
            state.tidy(line)
            val id = pages.getOrNull(here)?.id
            if (warm != id) { warmSides = 0; warm = id }
            while (warmSides < 2) { quiet(); warmSides++ }
        }

        // A few seconds after the last movement the leftovers of the pages passed go back to the phone.
        LaunchedEffect(state) {
            while (true) {
                snapshotFlow { state.page.value to state.side(state.current(now).id).value }.first { !state.quiet(now) }
                do { delay(TIDY_AFTER_MS) } while (!state.quiet(now))
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.cahangir.launcher.core.system.MemoryProbe.tidy() }
            }
        }

        // Which screen is "in front" changes only when it has all but arrived: what that turns on and off (sensors, the
        // keyboard, every app of the grid) must not be done in the middle of a movement.
        var front by remember { mutableStateOf(pages.getOrNull(state.index(line))?.let { it.id to state.side(it.id).target.roundToInt() }) }
        LaunchedEffect(state) {
            snapshotFlow {
                val p = state.current(now)
                val s = state.side(p.id)
                if (abs(state.page.value - state.index(now)) < ARRIVED && abs(s.value - s.target.roundToInt()) < ARRIVED) p.id to s.target.roundToInt() else null
            }.collect {
                if (it != null) { FrameMeter.act = ""; FrameMeter.place = if (it.second == 0) it.first else "${it.first} ${if (it.second < 0) "left" else "right"}" }
                if (it != null && it != front) front = it
            }
        }

        // The last guard: whatever the reason, pages that stand still between two screens go to the nearest right one.
        LaunchedEffect(state) {
            while (true) {
                snapshotFlow { state.page.value != state.page.target || state.side(state.current(now).id).let { it.value != it.target } }.first { it }
                delay(STRANDED_MS)
                if (!state.touched && state.stranded()) state.settle()
            }
        }

        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val e = state.edit.value
                    if (e > 0.001f) {
                        // Above the sheet, or beside it when the screen is wide.
                        val s = mix(1f, if (space.wide) EDIT_SCALE_WIDE else EDIT_SCALE, e)
                        scaleX = s; scaleY = s
                        transformOrigin = if (space.wide) TransformOrigin(0f, 0.5f) else TransformOrigin(0.5f, 0f)
                        if (space.wide) translationX = (space.left + size.width * 0.02f) * e else translationY = size.height * 0.04f * e
                        shape = RoundedCornerShape((36.dp * e))
                        clip = true
                    }
                }
                // While something here moves, the display should show every step of it (phones lower their rate by themselves).
                .preferredFrameRate(FrameRateCategory.High)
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
                    val open = enabled && !editing
                    Slot(state, i, p.id, 0, space) {
                        Box(Modifier.fillMaxSize()) {
                            // Behind the content, not around it: only a press on an empty place reaches it, so holding an
                            // app opens that app's own menu and nothing else.
                            if (enabled && !editing) Box(
                                Modifier.fillMaxSize().pointerInput(Unit) {
                                    detectTapGestures(
                                        onDoubleTap = { eventsNow.doubleTap() },
                                        onLongPress = { state.whenHeld { tick(HapticFeedbackType.LongPress); eventsNow.hold() } },
                                    )
                                },
                            )
                            content(p, p.centre, 0, open && front?.first == p.id && front?.second == 0, space)
                        }
                    }
                    for (s in intArrayOf(-1, 1)) {
                        val what = if (s < 0) p.left else p.right
                        if (what == LineSide.NONE) continue
                        val wanted by remember(s) { derivedStateOf { side.value * s > 0.002f || side.target.roundToInt() == s } }
                        if (wanted || warm == p.id && warmSides >= (if (s < 0) 1 else 2)) Slot(state, i, p.id, s, space) {
                            content(p, what, s, open && front?.first == p.id && front?.second == s, space)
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
                        // Each thing on the page fades by itself. As one picture the page would first be drawn into a copy of the
                        // whole screen (10 MB each, up to four at once while a page turns).
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        translationY = -d() * space.d(230f)
                        translationX = x() * space.w * 0.62f
                    }
                }
            },
    ) { content() }
}

private const val WARM_AFTER_MS = 320L
private const val STRANDED_MS = 260L
private const val TIDY_AFTER_MS = 4_000L
/** Minutes away from which the dial shows them. */
private const val AWAY_MIN = 15

/** Off when the user has turned animations off on the phone. */
private fun moves() = android.animation.ValueAnimator.areAnimatorsEnabled()
private const val ARRIVED = 0.06f
internal const val EDIT_SCALE = 0.38f
internal const val EDIT_SCALE_WIDE = 0.47f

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
    /** What this finger itself added to [moved]. */
    private var own = 0f
    private var fired = false
    /** This touch has turned a page through a list: the list must not run on with the speed of it. */
    private var flung = false
    val active: Boolean get() = axis != 0
    val vertical: Boolean get() = axis == 1

    /** A finger comes down on resting hands: whatever an earlier touch left undone is over. */
    fun open() {
        if (axis != 0) release(0f)
        fired = false; flung = false; spare = Offset.Zero
    }

    /**
     * The last finger is up, or the touch was taken away (the notification shade, a gesture of the system, the phone
     * turned round, a list that went off the screen under the finger). Nothing may stay between two screens after this:
     * before 2026-12-26 a turn that began in a list waited for that list to report the end, which it doesn't always do.
     */
    fun close() {
        if (axis != 0) release(0f)
        spare = Offset.Zero
        state.settle()
    }

    fun begin(vertical: Boolean) {
        if (fired) return
        val l = line()
        axis = if (vertical) 1 else 2
        FrameMeter.act = "turn"
        page = state.current(l)
        from = if (vertical) state.index(l) else state.side(page!!.id).target.roundToInt()
        moved = if (vertical) (state.page.value - from) * -space.pageTravel else (state.side(page!!.id).value - from) * -space.sideTravel
        own = 0f
    }

    private fun limits(): Pair<Int, Int> {
        val p = page ?: return 0 to 0
        return (if (p.left != LineSide.NONE) -1 else 0) to (if (p.right != LineSide.NONE) 1 else 0)
    }

    fun move(delta: Float) {
        moved += delta
        own += delta
        if (axis == 1) {
            val last = line().shown.size - 1
            var v = from - moved / space.pageTravel
            v = v.coerceIn(from - 1f, from + 1f)
            if (v < 0f) v *= 0.22f
            if (v > last) v = last + (v - last) * 0.22f
            state.page.set(v)
            if (from == 0 && moved > shadePx && !fired) { fired = true; events().pullDown(); release(0f) }
        } else if (axis == 2) {
            val (lo, hi) = limits()
            var v = from - moved / space.sideTravel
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
            val v = -velocity / space.pageTravel
            val goal = LineState.goal(state.page.value, -own / space.pageTravel, v, from, 0.28f, 0, l.shown.size - 1)
            state.page.to(goal.toFloat(), v.coerceIn(-9f, 9f), stiffness = 150f)
            if (goal != from) { tick(HapticFeedbackType.SegmentTick); events().settled(l.shown[goal], state.side(l.shown[goal].id).target.roundToInt()) }
        } else if (a == 2) {
            val (lo, hi) = limits()
            val v = -velocity / space.sideTravel
            val g = state.side(p.id)
            val goal = LineState.goal(g.value, -own / space.sideTravel, v, from, 0.22f, lo, hi)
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
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            // A list reports a little late: its last movements can come after the finger has left and the page is on its way.
            if (axis == 0) return if (flung) available else Offset.Zero
            return if (axis == 1) { move(available.y); Offset(0f, available.y) } else { move(available.x); Offset(available.x, 0f) }
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || axis != 0 || !state.touched) return Offset.Zero
            // Not `!= Offset.Zero`: a pager at its end reports -0.0, which is a different Offset.
            if (consumed.getDistance() > 0.01f) { spare = Offset.Zero; return Offset.Zero }
            spare += available
            val slack = space.d(18f)
            if (abs(spare.y) > slack || abs(spare.x) > slack) {
                val way = if (abs(spare.y) > abs(spare.x)) spare.y else spare.x
                begin(vertical = way == spare.y)
                // On a busy phone a whole swipe arrives as one movement: only the first bit of it is swallowed, not all.
                move(past(way, slack))
                flung = true
                spare = Offset.Zero
            }
            return available
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            spare = Offset.Zero
            // The stage itself follows every finger and has let the page go with the finger's speed (see [follow]).
            return if (flung) available else Velocity.Zero
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.stageGestures(drag: LineDrag, enabled: () -> Boolean, editing: () -> Boolean) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        drag.open()
        drag.state.touched = true
        try {
            stageGesture(down, drag, slop, enabled, editing)
            follow(down, drag)
        } finally { drag.state.touched = false; drag.close() }
    }
}

/** Someone inside has this touch (a list, a button, an icon): it is only watched, so a page it turned is let go with it. */
private suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, drag: LineDrag) {
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    while (currentEvent.changes.any { it.pressed }) {
        val c = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: continue
        tracker.add(c)
        if (!c.pressed && drag.active) drag.release(tracker.leaving(down, c, drag.vertical))
    }
}

private suspend fun AwaitPointerEventScope.stageGesture(down: PointerInputChange, drag: LineDrag, slop: Float, enabled: () -> Boolean, editing: () -> Boolean) {
    if (!enabled() && !editing()) return
    if (!editing() && drag.state.resting(drag.line())) {
        val scrub = LineScrub.start(drag, down.position)
        if (scrub != null) {
            down.consume()
            // On the line the finger may mean the instrument or the page: see LineScrub.turnsPage.
            val across = scrubLoop(down, scrub, slop) ?: return
            pageLoop(down, across, (across.position - down.position).vertical, drag, slop)
            return
        }
    }
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    var total = Offset.Zero
    var mine = false
    var stroke = false
    while (true) {
        // The end of a stroke with nothing between it and the press: an icon under the finger would take that for a tap and
        // open its app (seen on a slow emulator, 2026-12-26), because it asks only where nobody moved. So it is taken first.
        val end = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
        if (end != null && !mine && !drag.active && end.previousPressed && !end.pressed && !end.isConsumed &&
            end.positionChange().getDistance() > slop) { end.consume(); stroke = true } // however long it took: no tap ends somewhere else
        val event = awaitPointerEvent(PointerEventPass.Main)
        val c = event.changes.firstOrNull { it.id == down.id } ?: break
        // The press itself: whoever lies under the finger may take it (a button, a long press), a drag is still ours.
        if (!c.previousPressed) continue
        if (!c.pressed) {
            // So quick that nothing arrived between the press and the end: still a swipe.
            // Measured by steps, not from the press: a long press may have opened the editor, and then the stage under
            // the finger is smaller and the same place on the glass is another one here.
            if (!mine && (stroke || !c.isConsumed) && !drag.active && c.uptimeMillis - down.uptimeMillis <= LineIntent.STROKE_MS) {
                total += c.positionChangeIgnoreConsumed()
                if (total.getDistance() > slop) { drag.begin(total.vertical); drag.move(past(if (total.vertical) total.y else total.x, slop)); mine = true }
            }
            else if (mine && drag.active) drag.move(c.positionChange().let { if (total.vertical) it.y else it.x })
            if (mine) { drag.release(tracker.leaving(down, c, total.vertical)); c.consume() }
            return
        }
        if (!mine) {
            // Somebody inside took it (a list, a widget, an icon being dragged): it stays theirs.
            if (c.isConsumed || drag.active) return
            total += c.positionChange()
            tracker.add(c)
            if (total.getDistance() > slop) {
                drag.begin(total.vertical)
                drag.move(past(if (total.vertical) total.y else total.x, slop))
                mine = true
                c.consume()
            }
        } else {
            tracker.add(c)
            val d = c.positionChange()
            if (drag.active) drag.move(if (total.vertical) d.y else d.x)
            c.consume()
        }
    }
    if (mine) drag.release(0f)
}

/** What a first movement went beyond the slop: a quick finger is already far when it is recognised, and none of that is lost. */
internal fun past(d: Float, slop: Float): Float = if (abs(d) <= slop) 0f else d - slop * kotlin.math.sign(d)

/** With the movements that arrived together in one frame: a flick keeps its speed when the phone is busy. */
private fun VelocityTracker.add(c: PointerInputChange) {
    c.historical.forEach { addPosition(it.uptimeMillis, it.position) }
    addPosition(c.uptimeMillis, c.position)
}

/** The speed at which the finger left, in px/s along the axis. */
private fun VelocityTracker.leaving(down: PointerInputChange, up: PointerInputChange, vertical: Boolean): Float {
    val v = calculateVelocity().let { if (vertical) it.y else it.x }
    val d = (up.position - down.position).let { if (vertical) it.y else it.x }
    return LineIntent.speed(v, d, up.uptimeMillis - down.uptimeMillis)
}

private val Offset.vertical: Boolean get() = abs(y) > abs(x)

/** The finger on the line. Returns the change at which it turned out to be a swipe (a page or side), else null. */
private suspend fun AwaitPointerEventScope.scrubLoop(down: PointerInputChange, scrub: LineScrub, slop: Float): PointerInputChange? {
    val id: PointerId = down.id
    // A finger that rests on the line takes it; one that moves first shows where it goes.
    val early = withTimeoutOrNull(scrub.holdMs) {
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: return@withTimeoutOrNull null
            c.consume()
            if (!c.pressed || (c.position - down.position).getDistance() > slop) return@withTimeoutOrNull c
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    if (early != null && (early.pressed || (early.position - down.position).getDistance() > slop) && scrub.turnsPage(early.position - down.position, early.uptimeMillis - down.uptimeMillis)) return early
    if (early != null && !early.pressed && !scrub.takesTap) return null
    var far = false
    scrub.grab(held = early == null)
    scrub.move(down.position)
    if (early != null) {
        if (!early.pressed) { scrub.end(false); return null }
        far = true
        scrub.move(early.position)
    }
    // The wait above is measured by the clock. When the phone was busy it can end although the finger had long moved: its
    // movement was only not delivered yet. The first one that arrives knows when it happened, and that decides.
    var late = early == null
    while (true) {
        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: break
        c.consume()
        if (late) {
            late = false
            val gone = (c.historical.map { it.uptimeMillis to it.position } + (c.uptimeMillis to c.position))
                .firstOrNull { (_, at) -> (at - down.position).getDistance() > slop }
            if (gone != null && LineIntent.neverRested(gone.first - down.uptimeMillis, scrub.holdMs) &&
                scrub.turnsPage(gone.second - down.position, gone.first - down.uptimeMillis)) {
                scrub.undo()
                if (c.pressed) return c
                return null
            }
        }
        if (!far && (c.position - down.position).getDistance() > slop * 0.5f) far = true
        if (!c.pressed) { scrub.end(far); return null }
        if (far) scrub.move(c.position)
    }
    scrub.end(far)
    return null
}

/** A page or side drag that began on the line: every later movement is ours. */
private suspend fun AwaitPointerEventScope.pageLoop(down: PointerInputChange, start: PointerInputChange, vertical: Boolean, drag: LineDrag, slop: Float) {
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    tracker.add(start)
    drag.begin(vertical)
    (start.position - down.position).let { drag.move(past(if (vertical) it.y else it.x, slop)) }
    if (!start.pressed) { drag.release(tracker.leaving(down, start, vertical)); return }
    while (true) {
        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == start.id } ?: break
        tracker.add(c)
        val d = c.positionChange()
        c.consume()
        if (drag.active) drag.move(if (vertical) d.y else d.x)
        if (!c.pressed) { drag.release(tracker.leaving(down, c, vertical)); return }
    }
    drag.release(0f)
}

/** What a first movement on an instrument means. Pure, unit-tested. */
internal object LineIntent {
    /** Resting this long on an instrument that is taken at once, and on one that must be held on purpose. */
    const val REST_MS = 110L
    const val HOLD_MS = 190L
    /** Leaving the place this fast is a swipe, not a grip. */
    const val FLICK_MS = 45L

    /** A touch as short as this is one stroke. */
    const val STROKE_MS = 260L

    /**
     * The measured speed [v] reads as "stopped" when a busy phone delivered too few places in between. A short stroke
     * ([d] px in [ms]) was never a stop: it left at least as fast as it went on average.
     */
    fun speed(v: Float, d: Float, ms: Long): Float {
        if (ms !in 1..STROKE_MS || (v != 0f && v * d < 0f)) return v
        val mean = d / ms * 1000f
        return if (abs(mean) > abs(v)) mean else v
    }

    /** The finger had left its place after [ms], sooner than the [hold] that takes an instrument. */
    fun neverRested(ms: Long, hold: Long): Boolean = ms < hold

    /**
     * [d] = the first movement, [n] = the direction across the line there, [ms] = how long it took. True = the finger
     * turns a page (or goes to a side), false = it moves the instrument.
     * [onPurpose]: this place of the instrument only works after a rest, so any movement before it is a swipe.
     * [mark]: the finger is on the instrument's own knob: only a flick is not meant for it.
     * [quick]: a fast run along this line is ordinary (the letters), so a flick says nothing.
     */
    fun turnsPage(d: Offset, n: Offset, ms: Long, onPurpose: Boolean, mark: Boolean, quick: Boolean = false): Boolean {
        if (onPurpose) return true
        val flick = !quick && ms < FLICK_MS
        val steep = abs(d.y) > abs(d.x) * 2.4f
        if (mark) return flick && steep
        if (flick && steep) return true
        val over = abs(d.x * n.x + d.y * n.y)
        val along = abs(d.x * -n.y + d.y * n.x)
        return over > along * 1.4f
    }
}

/** A finger on the line itself: turns the dial, runs along the letters, sets the ring, flies the horizon, picks on the C. */
internal class LineScrub private constructor(private val drag: LineDrag, private val page: LinePage, private val start: Offset) {
    private val state = drag.state
    private val line = drag.line()
    private val bend = drag.space.bend(page.kind, line.dial).let {
        if (page.kind == LinePageKind.FLIGHT) it.copy(a = it.a + state.bank.value, y = it.y + drag.space.d(state.pitch.value)) else it
    }
    private val startU = LineGeometry.along(bend, start.x, start.y)
    private var last = Int.MIN_VALUE
    private var lastSpan: DialSpan? = null

    /** Only a rest takes it here: on the ring away from its knob, and on the horizon, which every swipe crosses. */
    private var onPurpose = page.kind == LinePageKind.FLIGHT
    private var mark = false
    /** Focus: how far round the finger went (beyond the ends too) and where the knob stood under it. */
    private var turned = 0f
    private var lastU = startU
    private var offset = 0f

    val holdMs: Long get() = if (onPurpose) LineIntent.HOLD_MS else LineIntent.REST_MS
    /** A tap on the instrument is meant for it: a time, a letter, a destination. The ring and the horizon take none. */
    val takesTap: Boolean get() = page.kind == LinePageKind.HOME || page.kind == LinePageKind.APPS || page.kind == LinePageKind.CAHANGIR

    fun turnsPage(d: Offset, ms: Long): Boolean {
        val p = LineGeometry.at(bend, startU)
        return LineIntent.turnsPage(d, Offset(p.nx, p.ny), ms, onPurpose, mark, quick = page.kind == LinePageKind.APPS)
    }

    private var minutesBefore = 0f

    /** It was a swipe after all: everything as it stood before the finger came. */
    fun undo() {
        FrameMeter.act = ""
        state.grip.to(0f, stiffness = 300f)
        when (page.kind) {
            LinePageKind.HOME -> state.releaseTime(soon = true)
            LinePageKind.APPS -> { state.picking = false; state.pick.to(0f, stiffness = 420f) }
            LinePageKind.FOCUS -> state.minutes.to(minutesBefore, stiffness = 520f)
            LinePageKind.FLIGHT -> { state.steering = false; state.bank.to(0f, stiffness = 120f); state.pitch.to(0f, stiffness = 120f) }
            LinePageKind.CAHANGIR -> state.choice = -1
            LinePageKind.PANEL -> Unit
        }
    }

    fun grab(held: Boolean) {
        minutesBefore = state.minutes.target
        state.grab()
        FrameMeter.act = when (page.kind) { LinePageKind.HOME -> "dial"; LinePageKind.APPS -> "letters"; LinePageKind.FOCUS -> "ring"; else -> "line" }
        state.grip.to(1f, stiffness = 520f, damping = 0.8f)
        if (page.kind == LinePageKind.FOCUS) {
            turned = startU * RING_MINUTES
            // The knob taken itself stays under the finger as it lies; elsewhere it comes to the finger.
            offset = if (mark) state.minutes.value - turned else 0f
        }
        if (held && onPurpose) drag.tick(HapticFeedbackType.GestureThresholdActivate)
    }

    fun move(at: Offset) {
        val u = LineGeometry.along(bend, at.x, at.y)
        when (page.kind) {
            LinePageKind.HOME -> {
                state.scrubbing = true
                val day = live().day
                val t = day.minute(u)
                // Felt, not only seen: every half hour a little, the beginning and end of something more.
                val span = day.at(t.roundToInt())
                val half = (t / 30f).roundToInt()
                if (last != Int.MIN_VALUE && span != lastSpan) drag.tick(HapticFeedbackType.SegmentTick)
                else if (half != last) drag.tick(HapticFeedbackType.SegmentFrequentTick)
                last = half; lastSpan = span
                state.time.follow(t)
                state.atEdge(if (u > 0.992f) 1 else if (u < 0.008f) -1 else 0) { drag.tick(HapticFeedbackType.GestureThresholdActivate) }
            }
            LinePageKind.APPS -> if (state.letters.isNotEmpty()) {
                val n = state.letters.size
                val i = (u * n).toInt().coerceIn(0, n - 1)
                if (!state.picking) { state.picking = true; state.pick.to(1f, stiffness = 420f) }
                if (i != last) { last = i; drag.tick(HapticFeedbackType.SegmentTick) }
                state.letter.follow((u * n - 0.5f).coerceIn(0f, n - 1f))
            }
            LinePageKind.FOCUS -> {
                // Steps round the ring, so its top is an end and not a jump from two hours to nothing.
                var d = u - lastU
                if (d > 0.5f) d -= 1f else if (d < -0.5f) d += 1f
                lastU = u
                turned += d * RING_MINUTES
                val m = (turned + offset).coerceIn(5f, RING_MINUTES)
                val step = (m / 5f).roundToInt()
                if (step != last) { if (last != Int.MIN_VALUE) drag.tick(if (step % 6 == 0) HapticFeedbackType.SegmentTick else HapticFeedbackType.SegmentFrequentTick); last = step }
                state.minutes.follow(m)
            }
            LinePageKind.FLIGHT -> {
                state.steering = true
                state.bank.follow(((at.x - start.x) / drag.space.d(1f) * 0.28f).coerceIn(-42f, 42f))
                state.pitch.follow(((at.y - start.y) / drag.space.d(1f)).coerceIn(-130f, 130f))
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
        FrameMeter.act = ""
        state.grip.to(0f, stiffness = 300f)
        when (page.kind) {
            LinePageKind.HOME -> state.releaseTime()
            LinePageKind.APPS -> {
                // Comes to rest on the letter it is nearest to.
                state.letter.to(state.letter.target.roundToInt().toFloat(), stiffness = 420f)
                state.releaseLetter(moved)
            }
            LinePageKind.FOCUS -> {
                val m = ((state.minutes.target / 5f).roundToInt() * 5).coerceIn(5, RING_MINUTES.toInt())
                state.minutes.to(m.toFloat(), stiffness = 520f, damping = 0.72f)
                drag.events().minutes(m)
            }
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
        const val RING_MINUTES = 120f

        fun start(drag: LineDrag, at: Offset): LineScrub? {
            val line = drag.line()
            val state = drag.state
            val page = state.current(line)
            if (page.kind == LinePageKind.PANEL) return null
            if (page.kind == LinePageKind.APPS && (!line.letters || state.letters.isEmpty())) return null
            if (page.kind == LinePageKind.FOCUS && state.liveNow()?.focusLeft != null) return null
            val s = LineScrub(drag, page, at)
            val (_, away) = LineGeometry.nearest(s.bend, at.x, at.y)
            if (page.kind == LinePageKind.FOCUS) {
                // The knob is the handle. The rest of the ring turns only for a finger that rests exactly on it, so a
                // swipe to the next page can start anywhere, also over the ring, and never changes the time.
                val k = LineGeometry.at(s.bend, state.minutes.value / RING_MINUTES)
                s.mark = kotlin.math.hypot(k.x - at.x, k.y - at.y) < drag.space.d(30f)
                s.onPurpose = !s.mark
                return if (s.mark || away < drag.space.d(15f)) s else null
            }
            val reach = when (page.kind) { LinePageKind.APPS -> 24f; LinePageKind.CAHANGIR -> 28f; LinePageKind.FLIGHT -> 22f; else -> 26f }
            return if (away < drag.space.d(reach)) s else null
        }
    }
}
