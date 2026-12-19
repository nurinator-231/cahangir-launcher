package com.cahangir.launcher.core.config

import kotlin.math.abs

/**
 * Home screens as sections (pure, unit-tested): each home screen of a multi-screen home is a named section that the
 * scroll settles on. A collapsed section shrinks to a one-line bar. All sizes are in pixels.
 */
object HomeSections {
    /** Heights of the sections, in order: a full screen each, or the bar when collapsed. */
    fun heights(pages: Int, collapsed: Collection<Int>, pagePx: Float, barPx: Float): List<Float> =
        List(pages.coerceAtLeast(1)) { if (it in collapsed) barPx else pagePx }

    /** Where each section starts in the scroll. */
    fun starts(heights: List<Float>): List<Float> {
        var at = 0f
        return heights.map { h -> at.also { at += h } }
    }

    /**
     * Where a released scroll settles: the start of a section (clamped to [maxPx]). A fling past [flingPx] moves on in its
     * direction (positive velocity = towards later sections); otherwise the nearest start wins.
     */
    fun snapTarget(scrollPx: Float, velocity: Float, starts: List<Float>, maxPx: Float, flingPx: Float): Float {
        if (starts.isEmpty()) return 0f
        val targets = starts.map { it.coerceIn(0f, maxPx) } + maxPx
        val nearest = targets.minBy { abs(it - scrollPx) }
        val pick = when {
            velocity > flingPx -> targets.filter { it > scrollPx + 1f }.minOrNull() ?: nearest
            velocity < -flingPx -> targets.filter { it < scrollPx - 1f }.maxOrNull() ?: nearest
            else -> nearest
        }
        return pick.coerceIn(0f, maxPx)
    }

    /** The section that holds most of the screen at [scrollPx]. */
    fun current(scrollPx: Float, starts: List<Float>, heights: List<Float>, viewportPx: Float): Int {
        if (starts.isEmpty()) return 0
        val top = scrollPx
        val bottom = scrollPx + viewportPx
        return starts.indices.maxBy { i ->
            val s = starts[i]; val e = s + heights[i]
            (minOf(e, bottom) - maxOf(s, top)).coerceAtLeast(0f) + if (i == 0 && scrollPx <= 0f) 1f else 0f
        }
    }

    /**
     * The roll ("rulon"): how far section [i]'s middle is from the screen's middle, in screens (0 = centred, ±1 = a
     * whole screen away). The home bends the sections around a drum by this.
     */
    fun rollOffset(i: Int, scrollPx: Float, starts: List<Float>, heights: List<Float>, viewportPx: Float): Float {
        if (i !in starts.indices || viewportPx <= 0f) return 0f
        val middle = starts[i] + heights[i] / 2f - scrollPx
        return ((middle - viewportPx / 2f) / viewportPx).coerceIn(-1.5f, 1.5f)
    }

    /** How one item lies on the roll: tilt (degrees), size, opacity, and which edge it turns about (0 top, 1 bottom). */
    data class RollPose(val rotationX: Float, val scale: Float, val alpha: Float, val pivotY: Float) {
        companion object { val FLAT = RollPose(0f, 1f, 1f, 0.5f) }
    }

    /**
     * The roll ("rulon"), item by item: the home is a sheet wound between two rollers, one above the screen and one
     * below. An item in the middle lies flat; as it nears the top edge it winds onto the top roller (tips back about its
     * lower edge, shrinks a little, fades into the roll), and an item coming in from below unwinds off the bottom one the
     * same way. [top] and [height] are the item's place on the screen (px); [viewportPx] the screen's height. Only the
     * outer [ZONE] of the screen bends, so what you read stays flat.
     */
    fun rollPose(top: Float, height: Float, viewportPx: Float): RollPose {
        if (viewportPx <= 0f || height <= 0f) return RollPose.FLAT
        val zone = viewportPx * ZONE
        val center = top + height / 2f
        // Upper roller: 0 while the item's middle is below the zone, 1 when it reaches the screen's edge (and beyond).
        val up = ((zone - center) / zone).coerceIn(0f, 1f)
        val down = ((center - (viewportPx - zone)) / zone).coerceIn(0f, 1f)
        val t = maxOf(up, down)
        if (t == 0f) return RollPose.FLAT
        val e = t * t * (3f - 2f * t) // smoothstep: the bend starts gently
        val angle = MAX_ROLL_DEGREES * e
        return RollPose(
            rotationX = if (up > down) angle else -angle,
            scale = 1f - 0.08f * e,
            alpha = 1f - 0.7f * e,
            pivotY = if (up > down) 1f else 0f,
        )
    }

    /** The outer part of the screen (top and bottom) where the roll bends items. */
    const val ZONE = 0.26f
    const val MAX_ROLL_DEGREES = 72f

    /** The name shown for section [i]: the user's own, or [fallback]. */
    fun name(layout: HomeLayout, i: Int, fallback: String): String =
        layout.sectionNames.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

    const val MAX_NAME = 24
}
