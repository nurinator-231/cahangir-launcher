package com.cahangir.asistan.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The approved opening as numbers (page "Cahangir girişi"): the called digits turn into the name, the name into a horizon,
 * the sun rises, the line closes round it into a C. Pure, so that every moment can be checked.
 */
object Motion {
    const val NUMBER = "22426447"
    const val NAME = "CAHANGIR"
    /** Half of the angle that the C covers. */
    const val HALF = 2.42
    /** Seconds: where the short opening begins, when the greeting may appear, and the end. */
    const val SHORT_FROM = 1.44
    const val GREET = 3.0
    const val END = 3.7

    /** Where things stand, in dp. [line] is the height of the name and the horizon. */
    data class Place(val w: Double, val h: Double, val cx: Double, val cy: Double, val big: Double, val line: Double) { val tube get() = big * .145 }

    /** What lives on top of the finished C. [close] 0..1 joins its ends, [orbit] 0..1 sends the ball once round. */
    data class Live(val wave: Double = 0.0, val phase: Double = 0.0, val close: Double = 0.0, val orbit: Double = 0.0)

    /** Everything the shader needs; y grows downwards, [a] is the direction in which the C opens (0 = right, π/2 = up). */
    data class Frame(val mx: Double, val my: Double, val a: Double, val k: Double, val half: Double, val r: Double, val dx: Double, val dy: Double,
                     val dot: Double, val land: Double, val clip: Double, val ink: Double, val wave: Double, val phase: Double)

    private fun cl(x: Double) = min(1.0, max(0.0, x))
    fun seg(t: Double, a: Double, b: Double) = cl((t - a) / (b - a))
    fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
    fun io(t: Double) = if (t < .5) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2
    fun out(t: Double) = 1 - (1 - t).pow(3)
    private fun spring(t: Double) = if (t <= 0) 0.0 else if (t >= 1) 1.0 else 1 - exp(-6.5 * t) * cos(8.2 * t)

    /** How far letter [i] has rolled from digit to letter, 0..1. */
    fun roll(t: Double, i: Int) = io(seg(t, .3 + i * .05, .82 + i * .05))
    fun squash(t: Double) = mix(1.0, .02, seg(t, 1.28, 1.52).pow(3))
    fun wordAlpha(t: Double) = if (t >= 1.52) 0.0 else seg(t, 0.0, .22)

    fun frame(t: Double, p: Place, live: Live = Live()): Frame {
        val grow = out(seg(t, 1.44, 1.86)); val bend = io(seg(t, 1.95, 3.0)); val turn = io(seg(t, 2.3, 3.2))
        val thick = io(seg(t, 2.0, 3.0)); val rise = out(seg(t, 1.6, 2.35)); val e = io(seg(t, 2.0, 3.15))
        var half = mix(mix(p.w * .38, p.w * .62, grow), p.big * HALF, bend)
        val a = mix(PI / 2, 0.0, turn)
        var k = HALF * bend / half
        val nx = cos(a); val ny = -sin(a)
        val mx = mix(p.cx, p.cx - nx * p.big, e); val my = mix(p.line, p.cy - ny * p.big, e)
        var dx = mix(p.cx, p.cx + nx * p.big, e); var dy = mix(p.line + p.tube * 1.3 - rise * p.big * .62, p.cy + ny * p.big, e)
        var dot = if (t < 1.55) 0.0 else p.tube * 1.16 * (1 + if (t > 3.05) .05 * (1 - spring(seg(t, 3.05, 3.6))) else 0.0)
        if (t >= 3.2) { half = p.big * (HALF + (PI - HALF) * live.close); k = 1 / p.big }
        if (live.orbit > 0) {
            val q = mix(1.0, .62, out(cl(live.orbit * 3)) * (1 - io(seg(live.orbit, .72, 1.0)))); val g = live.orbit * PI * 2
            dx = p.cx + cos(g) * p.big * q; dy = p.cy + sin(g) * p.big * q
        }
        if (live.close > 0) dot *= 1 - cl(live.close * 5)
        return Frame(mx, my, a, k, half, mix(.8, p.tube, thick), dx, dy, dot, seg(t, 1.5, 1.85) * (1 - seg(t, 1.95, 2.45)), p.line,
            if (t >= 1.46) 1.0 else 0.0, live.wave, live.phase)
    }
}
