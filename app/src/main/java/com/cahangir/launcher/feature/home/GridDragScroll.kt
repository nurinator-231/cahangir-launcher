package com.cahangir.launcher.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.cahangir.launcher.core.config.HomeSections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Holding a module or widget on the home grid while the home screens scroll under it (as on One UI): one finger holds
 * the item, another swipes the screens; or the held item is brought to the top or bottom edge and the screens follow.
 *
 * The item stays under its finger the whole time: it is drawn [scrolled] pixels further down the grid than the finger
 * alone moved it, and it drops at that place. Every other finger on the grid only scrolls while an item is held, so it
 * never presses, opens or moves anything else. A scroll made this way settles at a screen's start.
 */
@Stable
internal class GridDragScroll(val scroll: ScrollState, private val scope: CoroutineScope) {
    /** The finger holding an item (null = nothing held). */
    var held: PointerId? by mutableStateOf(null)
        private set
    private var startScroll = 0
    /** How far the screens scrolled since the item was picked up (px); 0 when nothing is held. */
    val scrolled: Int get() = if (held == null) 0 else scroll.value - startScroll
    /** The held finger's height on the visible grid (px), for the edge scroll. NaN until it moves. */
    internal var heldY = Float.NaN
    internal var viewportPx = 0f
    /** Height of one home screen in the scroll (px). */
    internal var pagePx = 0f
    internal var pages = 1
    private var moved = false

    fun pickUp(id: PointerId) {
        if (held == id) return
        held = id
        startScroll = scroll.value
        heldY = Float.NaN
        moved = false
    }

    fun drop() {
        if (held == null) return
        held = null
        heldY = Float.NaN
        if (moved) settle(0f)
    }

    internal fun scrollBy(dy: Float) {
        if (dy == 0f) return
        moved = true
        scroll.dispatchRawDelta(dy)
    }

    /** Glides to the nearest screen start (a fling of [velocity] px/s down the content moves on in its direction). */
    internal fun settle(velocity: Float) {
        moved = false
        if (pagePx <= 0f || scroll.maxValue == 0) return
        val starts = List(pages.coerceAtLeast(1)) { it * pagePx }
        val target = HomeSections.snapTarget(scroll.value.toFloat(), velocity, starts, scroll.maxValue.toFloat(), FLING_PX_S)
        scope.launch { scroll.animateScrollTo(target.toInt(), com.cahangir.launcher.designsystem.Motion.surfaceSpring()) }
    }

    /** While an item is held near the top or bottom of the grid, the screens move that way (faster nearer the edge). */
    internal suspend fun edgeScroll(edgePx: Float, maxStepPx: Float, otherFinger: () -> Boolean) {
        while (scope.isActive && held != null) {
            androidx.compose.runtime.withFrameNanos { }
            val y = heldY
            if (y.isNaN() || otherFinger() || viewportPx <= 0f) continue
            val step = when {
                y < edgePx -> -maxStepPx * ((edgePx - y) / edgePx).coerceIn(0f, 1f)
                y > viewportPx - edgePx -> maxStepPx * ((y - (viewportPx - edgePx)) / edgePx).coerceIn(0f, 1f)
                else -> 0f
            }
            scrollBy(step)
        }
    }

    companion object { const val FLING_PX_S = 900f }
}

/**
 * The grid's own multi-touch: sees every finger before the items do. While an item is held, the first other finger
 * scrolls the screens and every other finger is taken (it presses nothing). That scroll keeps going after the item is
 * dropped, until its finger lifts.
 */
internal fun Modifier.gridDragScroll(drag: GridDragScroll, scroller: ScrollerFinger): Modifier = pointerInput(drag) {
    val tracker = VelocityTracker()
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            drag.viewportPx = size.height.toFloat()
            val held = drag.held
            if (held != null) event.changes.firstOrNull { it.id == held }?.let { if (it.pressed) drag.heldY = it.position.y }
            if (held == null && scroller.id == null) continue
            for (c in event.changes) {
                if (c.id == held) continue // the holding finger is the item's own
                if (scroller.id == null && held != null && c.pressed && !c.previousPressed) {
                    scroller.id = c.id
                    tracker.resetTracking()
                }
                if (c.id == scroller.id) {
                    if (c.pressed) {
                        if (c.previousPressed) drag.scrollBy(c.previousPosition.y - c.position.y)
                        tracker.addPosition(c.uptimeMillis, c.position)
                    } else {
                        // Lifted: the scroll settles at a screen, carried on by the swipe's speed.
                        scroller.id = null
                        drag.settle(-tracker.calculateVelocity().y)
                    }
                }
                c.consume()
            }
        }
    }
}

/** Which finger scrolls the screens under a held item (shared with the edge scroll, which waits while it does). */
internal class ScrollerFinger { var id: PointerId? = null }

/** The grid drag of the home being arranged (null where items can't be moved). */
internal val LocalGridDrag = androidx.compose.runtime.staticCompositionLocalOf<GridDragScroll?> { null }

/**
 * Where each home screen lies on the window (updated as they move), so a long press on empty space knows its screen
 * and cell ([at]). Plain fields: read only when the press happens, never while drawing.
 */
internal class HomeSpots {
    private val tops = HashMap<Int, androidx.compose.ui.geometry.Rect>()
    var cols = 1
    var rows = 1
    var pages = 1

    fun page(p: Int, topLeft: androidx.compose.ui.geometry.Offset, size: androidx.compose.ui.unit.IntSize) {
        tops[p] = androidx.compose.ui.geometry.Rect(topLeft, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))
    }

    fun at(window: androidx.compose.ui.geometry.Offset): com.cahangir.launcher.core.config.HomeSpot? {
        val (p, r) = tops.entries.firstOrNull { (p, r) -> p < pages && r.contains(window) }?.let { it.key to it.value } ?: return null
        if (r.width <= 0f || r.height <= 0f) return null
        val col = ((window.x - r.left) / (r.width / cols)).toInt().coerceIn(0, cols - 1)
        val row = ((window.y - r.top) / (r.height / rows)).toInt().coerceIn(0, rows - 1)
        return com.cahangir.launcher.core.config.HomeSpot(p, col, row)
    }
}
