package com.cahangir.launcher.feature.line

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** One moving number: follows a finger with [set], settles with a spring ([to]). Read it in the draw phase only. */
@Stable
class Glide(private val scope: CoroutineScope, initial: Float) {
    var value by mutableFloatStateOf(initial)
        private set
    /** Where it rests or is going (a finger's drag doesn't change it). */
    var target by mutableFloatStateOf(initial)
        private set
    private var job: Job? = null

    /** Under the finger. */
    fun set(v: Float) { job?.cancel(); job = null; value = v }

    fun jump(v: Float) { set(v); target = v }

    fun to(goal: Float, velocity: Float = 0f, stiffness: Float = 170f, damping: Float = 1f) {
        target = goal
        job?.cancel()
        if (value == goal && velocity == 0f) return
        job = scope.launch {
            animate(value, goal, velocity, spring(damping, stiffness, visibilityThreshold = 0.0006f)) { v, _ -> value = v }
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
    val time = Glide(scope, 0f)
    var scrubbing by mutableStateOf(false)
        internal set

    /** Apps: the letter under the finger. */
    val letter = Glide(scope, 0f)
    var letters by mutableStateOf<List<String>>(emptyList())
    var picking by mutableStateOf(false)
        internal set
    val letterNow: String? get() = if (picking) letters.getOrNull(letter.target.roundToInt()) else null

    /** Focus: the minutes on the ring. */
    val minutes = Glide(scope, 25f)

    /** Flight: roll in degrees and pitch in design units, from the phone, Copilot or the finger. */
    val bank = Glide(scope, 0f)
    val pitch = Glide(scope, 0f)
    var steering by mutableStateOf(false)
        internal set

    /** Cahangir: the destination under the finger on the C; -1 = none. */
    var choice by mutableIntStateOf(-1)
        internal set

    /** What the instruments show now (set by the stage). */
    internal var liveNow: () -> LineLive? = { null }

    private var releaseJob: Job? = null

    internal fun grab() { releaseJob?.cancel(); releaseJob = null }

    /** The hand goes back to now a moment after the finger leaves, so what it pointed at can still be read. */
    internal fun releaseTime() {
        releaseJob?.cancel()
        releaseJob = scope.launch { kotlinx.coroutines.delay(1500); scrubbing = false }
    }

    /** A drag along the letters ends at once; a tap on one leaves it lit for a moment. */
    internal fun releaseLetter(moved: Boolean) {
        releaseJob?.cancel()
        releaseJob = scope.launch { kotlinx.coroutines.delay(if (moved) 900 else 1600); picking = false }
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

    companion object {
        const val SOFT = Spring.DampingRatioNoBouncy
        /** Finger travel for a whole page and a whole side screen, in design units. */
        const val PAGE_TRAVEL = 470f
        const val SIDE_TRAVEL = 300f

        /** The page a released drag settles on: at most one step from where it started. Pure, unit-tested. */
        fun settle(value: Float, velocity: Float, from: Int, carry: Float, min: Int, max: Int): Int =
            (value + velocity * carry).roundToInt().coerceIn(from - 1, from + 1).coerceIn(min, max)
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
