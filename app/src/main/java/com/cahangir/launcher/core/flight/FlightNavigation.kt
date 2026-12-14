package com.cahangir.launcher.core.flight

/** Flight Mode panels, top to bottom. The order is the drawer's order and the scroll order. */
enum class FlightSection(val key: String) {
    /** Cahangir AIR distance (the real device): first, Flight Mode opens here. */
    AIR("air"),
    RADAR("radar"),
    CONNECTION("connection"),
    TELEMETRY("telemetry"),
    MEASUREMENTS("measurements"),
    SIMULATION("simulation"),
    EVENTS("events"),
    DIAGNOSTICS("diagnostics");

    companion object {
        val ordered: List<FlightSection> = entries
        fun ofIndex(i: Int): FlightSection = entries[i.coerceIn(0, entries.lastIndex)]
    }
}

/**
 * Which section is "active" while the user scrolls. Pure and unit-tested.
 *
 * Rule: the section that covers a focus line at [FOCUS_FRACTION] of the viewport height is active. A
 * previously active section stays active while it still covers the focus line within [hysteresisPx]
 * (no flicker at a boundary). At the very end of the list (can't scroll further) the last section that is
 * visible wins, so short final panels can still be selected by scrolling.
 *
 * While a menu-driven scroll animation runs, [locked] pins the target so the observer never fights it.
 */
object SectionTracker {
    const val FOCUS_FRACTION = 0.3f

    /** A laid-out section in viewport coordinates (top may be negative when scrolled past). */
    data class Bounds(val index: Int, val top: Int, val bottom: Int)

    fun active(
        visible: List<Bounds>,
        viewportHeight: Int,
        previous: FlightSection,
        atEnd: Boolean,
        locked: FlightSection? = null,
        hysteresisPx: Int = 48,
    ): FlightSection {
        if (locked != null) return locked
        if (visible.isEmpty() || viewportHeight <= 0) return previous
        if (atEnd) {
            val last = visible.maxBy { it.index }
            if (last.top < viewportHeight) return FlightSection.ofIndex(last.index)
        }
        val focus = (viewportHeight * FOCUS_FRACTION).toInt()
        visible.firstOrNull { it.index == previous.ordinal }?.let { prev ->
            if (focus >= prev.top - hysteresisPx && focus < prev.bottom + hysteresisPx) {
                // Keep it unless another section now clearly covers the focus line.
                val other = visible.firstOrNull { it.index != prev.index && focus >= it.top + hysteresisPx && focus < it.bottom - hysteresisPx }
                if (other == null) return previous
            }
        }
        val hit = visible.firstOrNull { focus >= it.top && focus < it.bottom }
            ?: visible.minBy { minOf(kotlin.math.abs(it.top - focus), kotlin.math.abs(it.bottom - focus)) }
        return FlightSection.ofIndex(hit.index)
    }
}

/** Navigation drawer geometry and gesture thresholds (all in px). Pure and unit-tested. */
object DrawerGeometry {
    /** ~58 % of the width (spec: 56–60 % on the S25), never narrower than [minPx] nor wider than [maxPx]. */
    fun width(screenWidthPx: Int, minPx: Int, maxPx: Int): Int {
        val hi = minOf(maxPx, (screenWidthPx * 0.86f).toInt())
        return (screenWidthPx * 0.58f).toInt().coerceIn(minOf(minPx, hi), hi)
    }

    /**
     * Width of the strip on the left where a rightward swipe opens the drawer. It starts at the screen edge but
     * extends past the system Back-gesture inset by [extraPx]: touches inside the inset still belong to the
     * system (Android delivers them as Back), touches just inside it open the drawer.
     */
    fun edgeZone(systemGestureLeftPx: Int, extraPx: Int): Int = systemGestureLeftPx + extraPx

    /** Where the drawer settles after a drag: open when past 40 % or flung right; closed when flung left. */
    fun settleOpen(openFraction: Float, velocityPxPerS: Float, flingPxPerS: Float): Boolean = when {
        velocityPxPerS > flingPxPerS -> true
        velocityPxPerS < -flingPxPerS -> false
        else -> openFraction > 0.4f
    }
}
