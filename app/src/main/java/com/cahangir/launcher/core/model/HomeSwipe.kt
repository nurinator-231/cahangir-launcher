package com.cahangir.launcher.core.model

/**
 * The vertical gesture on Home, without any UI (unit-tested). Home may scroll (several screens of modules); a drag
 * goes to that scroll first and only what is left over reaches this model:
 *  - leftover **upward** movement (already at the bottom, or on the fixed dock) starts tracking the Applications
 *    surface, which then follows the finger both ways until release;
 *  - leftover **downward** movement (already at the top) opens the notification shade once per gesture, after
 *    [shadePx];
 *  - on release, Applications opens or returns by the caller's distance/velocity rule.
 */
class HomeSwipe(private val distancePx: Float, private val shadePx: Float) {

    sealed interface Event {
        /** Applications surface progress 0..1; [begin] is true on the first event of a tracking gesture. */
        data class Track(val progress: Float, val begin: Boolean) : Event
        data object Shade : Event
        data object Open : Event
        data object Return : Event
    }

    /** [consumed] is in the same sign convention as the delta (px, negative = up). */
    data class Step(val consumed: Float, val event: Event?)

    private var pulled = 0f
    private var down = 0f

    /** Tracking the Applications surface (an upward gesture has started and not been released). */
    var active = false
        private set

    val progress: Float get() = if (distancePx <= 0f) 0f else pulled / distancePx

    fun drag(deltaY: Float): Step {
        var begin = false
        if (!active) {
            if (deltaY >= 0f) {
                if (down >= 0f) {
                    down += deltaY
                    if (down > shadePx) { down = Float.NEGATIVE_INFINITY; return Step(0f, Event.Shade) }
                }
                return Step(0f, null)
            }
            active = true
            begin = true
            pulled = 0f
        }
        val before = pulled
        pulled = (pulled - deltaY).coerceIn(0f, distancePx)
        return Step(-(pulled - before), Event.Track(progress, begin))
    }

    /** End of the gesture. [shouldOpen] decides from the release velocity (px/s, negative = up). */
    fun release(velocityY: Float, shouldOpen: (Float) -> Boolean): Event? {
        down = 0f
        if (!active) return null
        active = false
        return if (shouldOpen(velocityY)) Event.Open else Event.Return
    }
}
