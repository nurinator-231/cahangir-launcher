package com.cahangir.launcher.feature.line

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One moving number: under a finger it is where the finger is ([set], [follow]), otherwise a spring takes it to its
 * [target] ([to]). One frame loop per number: a new goal bends the movement that is under way, it never starts it again.
 * (Until 2026-12-26 every touch event started a new animation, whose first frame stands still, so the hand of the dial
 * stood while the finger moved and jumped when it stopped.) Read [value] in the draw phase only.
 */
@Stable
class Glide(private val scope: CoroutineScope, initial: Float, /** Closer than this to the goal it is there. */ private val rest: Float = 0.0006f) {
    var value by mutableFloatStateOf(initial)
        private set
    /** Where it rests or is going (a finger's [set] doesn't change it). */
    var target by mutableFloatStateOf(initial)
        private set
    private var speed = 0f
    private var stiffness = 170f
    private var damping = 1f
    private var following = false
    /** How far behind the finger it still is, after being taken hold of somewhere else. */
    private var lag = 0f
    /** The frame loop that is under way; a loop that finds another one here ends without touching anything. */
    private var loop: Any? = null
    val moving: Boolean get() = loop != null

    /** Exactly here, with nothing moving any more. */
    fun set(v: Float) { halt(); speed = 0f; value = v }

    fun jump(v: Float) { set(v); target = v }

    /** Held at [goal]: from wherever it is it reaches the finger in a moment and then stays on it, frame by frame. */
    fun follow(goal: Float) {
        target = goal
        if (!following) { halt(); speed = 0f; following = true; lag = value - goal }
        value = goal + lag
        if (lag != 0f) run()
    }

    /** Let go: to [goal] by a spring, from the speed it has now unless a [velocity] is given. */
    fun to(goal: Float, velocity: Float = Float.NaN, stiffness: Float = 170f, damping: Float = 1f) {
        target = goal
        following = false; lag = 0f
        this.stiffness = stiffness; this.damping = damping
        if (!velocity.isNaN()) speed = velocity
        if (value == goal && speed == 0f) return
        run()
    }

    /** Nobody holds it and nothing moves it, yet it is not where it should be: it goes there. */
    fun settle() { if (loop == null && !following && value != target) to(target) }

    private fun halt() { loop = null; following = false; lag = 0f }

    private fun run() {
        if (loop != null) return
        val me = Any()
        loop = me
        scope.launch {
            var last = 0L
            try {
                while (loop === me) withFrameNanos { t ->
                    if (loop !== me) return@withFrameNanos
                    val dt = if (last == 0L) FIRST_S else ((t - last) / 1e9f).coerceIn(0f, 0.1f)
                    last = t
                    if (step(dt)) loop = null
                }
            } finally { if (loop === me) loop = null }
        }
    }

    /** Moves on by [dt] seconds; true = arrived. */
    private fun step(dt: Float): Boolean {
        if (following) {
            lag *= exp(-dt / CATCH_UP_S)
            if (abs(lag) <= rest) lag = 0f
            value = target + lag
            return lag == 0f
        }
        val next = springStep(value - target, speed, dt, stiffness, damping)
        speed = Float.fromBits(next.toInt())
        val x = Float.fromBits((next ushr 32).toInt())
        if (abs(x) <= rest && abs(speed) <= rest * 24f) { value = target; speed = 0f; return true }
        value = target + x
        return false
    }

    companion object {
        /** The first frame of a movement moves already. */
        private const val FIRST_S = 1f / 120f
        private const val CATCH_UP_S = 0.045f

        /** A spring's distance from its goal and its speed after [dt], exactly, whatever the frame rate; packed as two floats. */
        internal fun springStep(x: Float, v: Float, dt: Float, stiffness: Float, damping: Float): Long {
            val w = sqrt(stiffness)
            val z = damping.coerceIn(0.05f, 1f)
            val nx: Float
            val nv: Float
            if (z > 0.9995f) {
                val c = v + w * x
                val e = exp(-w * dt)
                nx = (x + c * dt) * e
                nv = (v - w * c * dt) * e
            } else {
                val wd = w * sqrt(1f - z * z)
                val b = (v + z * w * x) / wd
                val e = exp(-z * w * dt)
                val co = cos(wd * dt)
                val si = sin(wd * dt)
                nx = e * (x * co + b * si)
                nv = e * ((b * wd - z * w * x) * co - (x * wd + z * w * b) * si)
            }
            return (nx.toRawBits().toLong() shl 32) or (nv.toRawBits().toLong() and 0xFFFFFFFFL)
        }
    }
}

/** Everything that moves on the one-line home. One instance lives as long as the launcher's screen. */
@Stable
class LineState(private val scope: CoroutineScope, line: LineConfig) {
    /** Position in the column of pages: 0 = the first one, 1.5 = half way between the second and the third. */
    val page = Glide(scope, line.shown.indexOfFirst { it.id == line.startPage }.coerceAtLeast(0).toFloat())
    private val sides = HashMap<String, Glide>()
    /** How far the screen beside a page is in: -1 its left one, 0 the page, 1 its right one. */
    fun side(id: String): Glide = sides.getOrPut(id) { Glide(scope, 0f) }

    /** The first drawing of the line after the launcher starts (0 → 1). */
    val enter = Glide(scope, 0f)
    /** Customise: the page steps back to make room for the options. */
    val edit = Glide(scope, 0f)

    /** The dial's hand, in minutes of the day. */
    val time = Glide(scope, 0f, rest = 0.05f)
    var scrubbing by mutableStateOf(false)
        internal set

    /** The finger has let go of the hand and it still stands where it was put: something can be added there. */
    var parked by mutableStateOf(false)
        internal set

    /** Apps: where the finger is along the letters; between two letters between their numbers. */
    val letter = Glide(scope, 0f, rest = 0.002f)
    var letters by mutableStateOf<List<String>>(emptyList())
    var picking by mutableStateOf(false)
        internal set
    /** 0 → 1 while a letter is being chosen. */
    val pick = Glide(scope, 0f, rest = 0.004f)

    /** How much an app of the letter with number [i] is lit now (1 = fully). Read while drawing. */
    fun lit(i: Int): Float {
        val on = pick.value
        if (on <= 0.004f) return 1f
        return mix(1f, 1f - smooth(0.35f, 1.05f, abs(letter.value - i)), on.coerceAtMost(1f))
    }

    /** Focus: the minutes on the ring; between two steps of five while a finger turns it. */
    val minutes = Glide(scope, 25f, rest = 0.01f)

    /** The charger was just connected: the line fills to the battery's level (0..1 of the line) and then lets it go again. */
    val charge = Glide(scope, 0f, rest = 0.002f)
    /** How much of that filling shows. */
    val charging = Glide(scope, 0f, rest = 0.004f)
    private var chargeJob: Job? = null

    fun plugged(level: Float) {
        chargeJob?.cancel()
        charge.jump(0f); charging.jump(1f)
        charge.to(level.coerceIn(0f, 1f), stiffness = 26f)
        chargeJob = scope.launch { kotlinx.coroutines.delay(2400); charging.to(0f, stiffness = 20f) }
    }

    /** Letters with an app that came to the phone in the last day: a point on the line shows where it is. */
    var fresh by mutableStateOf<Set<String>>(emptySet())

    /** Back after a while: the hand comes from the minute it was left at ([awayFrom]) and draws the time that has passed. */
    val trail = Glide(scope, 0f, rest = 0.004f)
    var awayFrom = 0f
        private set
    private var trailJob: Job? = null

    fun returned(from: Int, now: Int) {
        awayFrom = from.toFloat()
        time.jump(awayFrom)
        time.to(now.toFloat(), stiffness = 22f)
        trail.jump(1f)
        trailJob?.cancel()
        trailJob = scope.launch { kotlinx.coroutines.delay(1700); trail.to(0f, stiffness = 14f) }
    }

    /** The dial shows tomorrow (1) instead of today (0): the hand was held at the end of the day. */
    var ahead by mutableIntStateOf(0)
        private set
    /** The end of the dial the hand is held at: -1 the beginning, 1 the end, 0 neither. */
    var edge by mutableIntStateOf(0)
        private set
    /** 1 → 0 while the other day draws itself. */
    val turn = Glide(scope, 0f, rest = 0.004f)
    private var edgeJob: Job? = null

    /** The hand is at an end of the day ([dir]) or not (0); kept there a moment it goes on into the next day, or back. */
    internal fun atEdge(dir: Int, turned: () -> Unit) {
        val d = if (dir > 0 && ahead == 0) 1 else if (dir < 0 && ahead == 1) -1 else 0
        if (d == edge) return
        edge = d
        edgeJob?.cancel()
        if (d != 0) edgeJob = scope.launch {
            kotlinx.coroutines.delay(EDGE_MS)
            edge = 0; ahead += d
            turn.jump(1f); turn.to(0f, stiffness = 70f)
            turned()
        }
    }

    private fun today() { edgeJob?.cancel(); edge = 0; if (ahead != 0) { ahead = 0; turn.jump(1f); turn.to(0f, stiffness = 70f) } }

    /** The instrument is in the finger's grip (0 → 1): its mark grows a little. */
    val grip = Glide(scope, 0f, rest = 0.004f)

    /** A finger is on the pages: nothing heavy may be put together now. */
    @Volatile internal var touched = false

    /**
     * The time for a hold is over. On a phone that was busy the finger may have moved or left long before, only that was not
     * delivered yet: what waits is let through first, and [then] runs only for a finger that is still resting there.
     */
    internal fun whenHeld(then: () -> Unit) {
        val at = page.value
        scope.launch {
            kotlinx.coroutines.delay(HELD_MS)
            withFrameNanos { }
            if (touched && page.value == at && !page.moving && sides.values.none { it.moving }) then()
        }
    }

    /** Flight: roll in degrees and pitch in design units, from the phone, Copilot or the finger. */
    val bank = Glide(scope, 0f, rest = 0.02f)
    val pitch = Glide(scope, 0f, rest = 0.02f)
    var steering by mutableStateOf(false)
        internal set

    /** Cahangir: the destination under the finger on the C; -1 = none. */
    var choice by mutableIntStateOf(-1)
        internal set

    /** What the instruments show now (set by the stage). */
    internal var liveNow: () -> LineLive? = { null }

    private var releaseJob: Job? = null

    internal fun grab() { releaseJob?.cancel(); releaseJob = null; parked = false }

    /** Keeps the hand where it stands (something is being added there) until [releaseTime]. */
    fun holdTime() { releaseJob?.cancel(); releaseJob = null; scrubbing = true; parked = false }

    /** The hand goes back to now a moment after the finger leaves, so what it pointed at can still be read. */
    internal fun releaseTime(soon: Boolean = false) {
        releaseJob?.cancel()
        edgeJob?.cancel(); edge = 0
        parked = !soon
        releaseJob = scope.launch { kotlinx.coroutines.delay(if (soon) 250 else 2600); parked = false; scrubbing = false; today() }
    }

    /** A drag along the letters ends at once; a tap on one leaves it lit for a moment. */
    internal fun releaseLetter(moved: Boolean) {
        releaseJob?.cancel()
        releaseJob = scope.launch { kotlinx.coroutines.delay(if (moved) 900 else 1600); picking = false; pick.to(0f, stiffness = 260f) }
    }

    fun index(line: LineConfig): Int = page.target.roundToInt().coerceIn(0, (line.shown.size - 1).coerceAtLeast(0))

    fun current(line: LineConfig): LinePage = line.shown[index(line)]

    fun resting(line: LineConfig): Boolean {
        val i = index(line)
        return abs(page.value - i) < 0.05f && abs(side(line.shown[i].id).value) < 0.05f
    }

    fun go(line: LineConfig, id: String, sideTo: Int = 0, instant: Boolean = false) {
        val i = line.shown.indexOfFirst { it.id == id }
        if (i < 0) return
        val s = side(id)
        if (instant) { page.jump(i.toFloat()); s.jump(sideTo.toFloat()) }
        else {
            // From another page the side is already in place when the page arrives: one movement, not two.
            if (abs(page.value - i) > 0.5f) s.jump(sideTo.toFloat()) else s.to(sideTo.toFloat(), stiffness = 190f)
            page.to(i.toFloat(), stiffness = 150f)
        }
    }

    /** Nothing moves and no finger is down. */
    fun quiet(line: LineConfig): Boolean {
        val s = side(current(line).id)
        return !touched && !scrubbing && !picking && abs(page.value - page.target) < 0.02f && abs(s.value - s.target) < 0.02f
    }

    /** No finger is down: every page and side goes to the screen it belongs on, whatever ended the last movement. */
    fun settle() {
        if (touched) return
        page.settle()
        sides.values.forEach { it.settle() }
    }

    /** Some page or side stands between two screens with nothing that would bring it to one. */
    fun stranded(): Boolean = page.value != page.target && !page.moving || sides.values.any { it.value != it.target && !it.moving }

    /** After a page was left, it is found on its middle screen again. */
    fun tidy(line: LineConfig) {
        val here = current(line).id
        sides.forEach { (id, g) -> if (id != here) g.jump(0f) }
    }

    /** Where a side screen is: the page it belongs to and on which side (0 = it is a page of its own). */
    fun find(line: LineConfig, what: LineSide): Pair<String, Int>? {
        line.shown.firstOrNull { it.kind == LinePageKind.PANEL && it.centre == what }?.let { return it.id to 0 }
        line.shown.firstOrNull { it.left == what }?.let { return it.id to -1 }
        line.shown.firstOrNull { it.right == what }?.let { return it.id to 1 }
        return null
    }

    init { last = java.lang.ref.WeakReference(this) }

    companion object {
        /** The newest one, for tests that check where the pages came to rest. */
        @androidx.annotation.VisibleForTesting internal var last: java.lang.ref.WeakReference<LineState>? = null

        /** Finger travel for a whole page and a whole side screen, in design units. */
        const val PAGE_TRAVEL = 470f
        const val SIDE_TRAVEL = 300f

        /** The page a released drag settles on: at most one step from where it started. Pure, unit-tested. */
        fun settle(value: Float, velocity: Float, from: Int, carry: Float, min: Int, max: Int): Int =
            (value + velocity * carry).roundToInt().coerceIn(from - 1, from + 1).coerceIn(min, max)

        /**
         * The same for a finger that may have caught the pages in the middle of a movement: what counts is what this
         * finger did. A quick stroke goes on from the page the last one was heading for ([own] = its travel, in pages);
         * only a slow one, or one that merely stopped the movement, settles where the page is seen ([value]).
         */
        fun goal(value: Float, own: Float, velocity: Float, from: Int, carry: Float, min: Int, max: Int): Int =
            if (abs(velocity * carry) >= STROKE) settle(from + own, velocity, from, carry, min, max) else settle(value, 0f, from, carry, min, max)

        private const val STROKE = 0.18f
        private const val EDGE_MS = 480L
        private const val HELD_MS = 40L
    }
}

/** One commitment or planned session on the dial, in minutes of the day. */
data class DialSpan(val from: Int, val to: Int, val title: String, val planned: Boolean, val room: String? = null)

/** The day the dial shows. [first] is tomorrow's first item, shown past the end of today. */
data class LineDay(
    val from: Int = 7 * 60,
    val to: Int = 24 * 60,
    val spans: List<DialSpan> = emptyList(),
    val first: DialSpan? = null,
    val loaded: Boolean = false,
    /** Tomorrow: nothing of it has passed, and there is no "now" on it. */
    val ahead: Boolean = false,
) {
    fun u(min: Float): Float = ((min - from) / (to - from).coerceAtLeast(1)).coerceIn(0f, 1f)
    fun minute(u: Float): Float = from + (to - from) * u.coerceIn(0f, 1f)

    fun at(min: Int): DialSpan? = spans.filter { min >= it.from && min < it.to }.minByOrNull { it.to }
    fun after(min: Int): DialSpan? = spans.filter { it.from > min }.minByOrNull { it.from }

    companion object {
        /** The dial's ends: the waking day widened to whole hours and to whatever lies outside it, or all 24 hours. */
        fun range(waking: Boolean, wake: Int, sleep: Int, spans: List<DialSpan>, now: Int): Pair<Int, Int> {
            if (!waking || sleep <= wake) return if (waking) 7 * 60 to 24 * 60 else 0 to 24 * 60
            val from = minOf(wake, spans.minOfOrNull { it.from } ?: wake, now)
            val to = maxOf(sleep, spans.maxOfOrNull { it.to } ?: sleep, now)
            return (from / 60) * 60 to minOf(24 * 60, ((to + 59) / 60) * 60)
        }
    }
}
