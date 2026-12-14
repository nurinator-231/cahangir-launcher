package com.cahangir.launcher.designsystem

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure rule for letting go of a sheet that the finger pulled down: closes when pulled past a third of its height, or
 * flicked down fast enough; otherwise it springs back. Unit-tested ([SheetReleaseTest]).
 */
object SheetRelease {
    const val DISTANCE_FRACTION = 0.33f
    /** px/s; about a quick flick on a phone. */
    const val FLING_VELOCITY = 1400f

    fun shouldDismiss(offset: Float, height: Float, velocityY: Float): Boolean = when {
        height <= 0f -> false
        velocityY > FLING_VELOCITY -> true
        velocityY < -FLING_VELOCITY -> false
        else -> offset > height * DISTANCE_FRACTION
    }

    /** How much of the scrim stays while the sheet is pulled: 1 at rest, 0 when the sheet is fully down. */
    fun scrim(offset: Float, height: Float): Float = if (height <= 0f) 1f else (1f - offset / height).coerceIn(0f, 1f)
}

/**
 * A bottom sheet that follows the finger: pulled down it moves with the finger 1:1, the scrim fades with it, and on
 * release it either closes or springs back ([SheetRelease]). A new touch while it is still moving catches it where it
 * is (the running animation is cancelled by the next drag), so the gesture is always interruptible. Only draw-phase
 * properties change: no relayout per frame.
 */
@Stable
class SheetDrag internal constructor(private val scope: CoroutineScope, private val onDismiss: () -> Unit) {
    /** How far the sheet is pulled down, px. Written by the finger directly, by a spring only after release. */
    internal var offset by mutableFloatStateOf(0f)
    internal var height by mutableFloatStateOf(0f)
    private var closing = false
    private var settle: Job? = null

    val scrim: Float get() = SheetRelease.scrim(offset, height)

    internal fun dragBy(dy: Float) {
        if (closing) return
        settle?.cancel() // a touch catches the sheet where it is
        offset = (offset + dy).coerceAtLeast(0f)
    }

    internal fun release(velocityY: Float) {
        if (closing) return
        val dismiss = SheetRelease.shouldDismiss(offset, height, velocityY)
        if (dismiss) closing = true
        settle?.cancel()
        settle = scope.launch {
            animate(offset, if (dismiss) height else 0f, initialVelocity = velocityY,
                animationSpec = if (dismiss) Motion.surfaceSpring() else Motion.settleSpring()) { v, _ -> offset = v }
            if (dismiss) onDismiss()
        }
    }

    internal val draggable = DraggableState { dy -> dragBy(dy) }

    /** Scroll inside the sheet first moves the sheet back up; at the top of the list a pull down moves the sheet. */
    internal val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y < 0f && offset > 0f && source == NestedScrollSource.UserInput) {
                val used = maxOf(available.y, -offset)
                dragBy(used)
                return Offset(0f, used)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y > 0f && source == NestedScrollSource.UserInput) {
                dragBy(available.y)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (offset > 0f) {
                release(available.y)
                return available
            }
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberSheetDrag(onDismiss: () -> Unit): SheetDrag {
    val scope = rememberCoroutineScope()
    val latest = androidx.compose.runtime.rememberUpdatedState(onDismiss)
    return remember { SheetDrag(scope) { latest.value() } }
}

/** The moving sheet: put it on the sheet's outermost modifier. Measures the sheet and moves it with the finger. */
fun Modifier.sheetDrag(drag: SheetDrag): Modifier = this
    .onSizeChanged { drag.height = it.height.toFloat() }
    .graphicsLayer { translationY = drag.offset }
    .nestedScroll(drag.connection)
    .draggable(drag.draggable, Orientation.Vertical, onDragStopped = { v -> drag.release(v) })

/**
 * Android's predictive Back, shown on the page that the Back gesture is closing: while the finger moves the page
 * shrinks a little, slides toward the side the gesture came from and rounds its corners; letting go closes it, a
 * cancelled gesture springs it back. The system gesture itself is untouched: this only draws its progress.
 */
@Stable
class BackPeek internal constructor(private val scope: CoroutineScope) {
    internal var progress by mutableFloatStateOf(0f)
    internal var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    private var job: Job? = null
    /** The page the current gesture is about (the top page when the gesture started), or null. */
    var target by mutableStateOf<Any?>(null)
        internal set

    fun start(page: Any?, event: BackEventCompat) {
        job?.cancel()
        target = page
        edge = event.swipeEdge
        progress = event.progress
    }

    fun move(event: BackEventCompat) { progress = event.progress }

    fun cancel() {
        job?.cancel()
        job = scope.launch {
            animate(progress, 0f, animationSpec = Motion.settleSpring()) { v, _ -> progress = v }
            target = null
        }
    }

    /** After Back was committed the page plays its own exit; the peek is cleared once that is over. */
    fun committed() {
        job?.cancel()
        job = scope.launch {
            delay(EXIT_MS)
            progress = 0f
            target = null
        }
    }

    companion object {
        const val EXIT_MS = 260L
    }
}

@Composable
fun rememberBackPeek(): BackPeek {
    val scope = rememberCoroutineScope()
    return remember { BackPeek(scope) }
}

/** Draws the Back gesture's progress on [page] only when it is the page that gesture is closing. */
fun Modifier.backPeek(peek: BackPeek, page: Any): Modifier = graphicsLayer {
    if (peek.target != page) return@graphicsLayer
    val p = peek.progress
    val s = 1f - 0.08f * p
    scaleX = s
    scaleY = s
    val dir = if (peek.edge == BackEventCompat.EDGE_RIGHT) -1f else 1f
    translationX = dir * p * 28.dp.toPx()
    shape = RoundedCornerShape((28 * p).dp)
    clip = p > 0f
}
