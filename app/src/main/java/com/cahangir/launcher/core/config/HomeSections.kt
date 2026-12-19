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

    /** The name shown for section [i]: the user's own, or [fallback]. */
    fun name(layout: HomeLayout, i: Int, fallback: String): String =
        layout.sectionNames.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

    const val MAX_NAME = 24
}
