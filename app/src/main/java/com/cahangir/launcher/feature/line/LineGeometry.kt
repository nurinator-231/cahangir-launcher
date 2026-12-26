package com.cahangir.launcher.feature.line

import com.cahangir.launcher.core.config.LineDial
import com.cahangir.launcher.core.config.LinePageKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * One bend of the line: its middle point ([x], [y]), direction there in degrees ([a]), length ([len]) and curvature
 * ([k] = 1/radius, positive turns clockwise). Five numbers describe every instrument, so any page turns into any other
 * by mixing them. Pure, unit-tested; units are pixels once scaled by [LineSpace].
 */
data class Bend(val x: Float, val y: Float, val a: Float, val len: Float, val k: Float)

/** A place on the line: the point and the unit normal (to the right of the direction of travel). */
class LinePoint(@JvmField var x: Float = 0f, @JvmField var y: Float = 0f, @JvmField var nx: Float = 0f, @JvmField var ny: Float = 0f)

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun smooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

object LineGeometry {
    private const val RAD = (PI / 180).toFloat()
    private const val TURN = (2 * PI).toFloat()

    fun mixed(a: Bend, b: Bend, t: Float): Bend = when {
        t <= 0f -> a
        t >= 1f -> b
        else -> Bend(mix(a.x, b.x, t), mix(a.y, b.y, t), mix(a.a, b.a, t), mix(a.len, b.len, t), mix(a.k, b.k, t))
    }

    /** The place at [u] (0 = start, 1 = end; outside goes on along the same bend), written into [out]. */
    fun at(b: Bend, u: Float, out: LinePoint = LinePoint()): LinePoint {
        val s = (u - 0.5f) * b.len
        val t = b.a * RAD
        val c = cos(t)
        val n = sin(t)
        val f = s * b.k
        val along: Float
        val across: Float
        if (abs(b.k) < 1e-7f) { along = s; across = 0f } else { along = sin(f) / b.k; across = (1f - cos(f)) / b.k }
        out.x = b.x + along * c - across * n
        out.y = b.y + along * n + across * c
        out.nx = -n * cos(f) - c * sin(f)
        out.ny = c * cos(f) - n * sin(f)
        return out
    }

    /** How far along the line (0..1) the place nearest to a finger is: exact, so nothing moves in steps. */
    fun along(b: Bend, x: Float, y: Float): Float {
        val t = b.a * RAD
        val s = if (abs(b.k) < 1e-7f) (x - b.x) * cos(t) + (y - b.y) * sin(t) else {
            // From the centre of the bend: the angle between its middle and the finger, the short way round.
            val rx = x - (b.x - sin(t) / b.k)
            val ry = y - (b.y + cos(t) / b.k)
            var f = atan2(rx * b.k, -ry * b.k) - t
            f -= TURN * floor((f + TURN / 2f) / TURN)
            f / b.k
        }
        return (s / b.len + 0.5f).coerceIn(0f, 1f)
    }

    /** The nearest place on the line to a finger: how far along (0..1) and how far away. */
    fun nearest(b: Bend, x: Float, y: Float): Pair<Float, Float> {
        val u = along(b, x, y)
        val p = at(b, u)
        return u to hypot(p.x - x, p.y - y)
    }

    /** Centre and radius of the field a bend encloses; an almost straight line gets a very large circle. */
    fun field(b: Bend, minCurve: Float): Triple<Float, Float, Float> {
        val t = b.a * RAD
        val k = if (b.k < 0f) minOf(b.k, -minCurve) else maxOf(b.k, minCurve)
        val r = 1f / k
        return Triple(b.x - sin(t) * r, b.y + cos(t) * r, abs(r))
    }
}

/**
 * The design was drawn on a 384 x 832 dp screen. This maps it onto the real one: sizes by width, places from the top by
 * height, so the arc always sits above the bottom edge and rings stay round.
 */
class LineSpace(val w: Float, val h: Float, private val density: Float) {
    /** Pixels per design unit (never bigger than the screen allows in either direction). */
    val u: Float = minOf(w / W, h / H * 1.12f)
    private val v: Float = h / H

    fun x(design: Float) = w / 2f + (design - W / 2f) * u
    fun y(design: Float) = design * v
    fun d(design: Float) = design * u
    fun dp(design: Float) = design * u / density

    fun bend(kind: LinePageKind, dial: LineDial): Bend = when (kind) {
        LinePageKind.HOME -> when (dial) {
            LineDial.ARC -> of(192f, 574f, 0f, 459f, 212f)
            LineDial.RING -> of(192f, 196f, 0f, RING * 2f * PI.toFloat() * 0.8f, RING)
            LineDial.LINE -> of(192f, 330f, 0f, 328f, 0f)
        }
        LinePageKind.APPS -> of(357f, 430f, 90f, 560f, -1700f)
        LinePageKind.FOCUS -> of(192f, 494f, 180f, 2f * PI.toFloat() * 140f * 0.9999f, 140f)
        LinePageKind.FLIGHT -> of(192f, 430f, 180f, 640f, 0f)
        // The line closes into Cahangir's own C; the mark sits in its opening.
        LinePageKind.CAHANGIR -> of(192f - C_RADIUS, 330f, 270f, C_RADIUS * C_SWEEP * PI.toFloat() / 180f, C_RADIUS)
        LinePageKind.PANEL -> of(192f, 772f, 180f, 84f, 0f)
    }

    /** On the screens beside a page the line rests as a small mark at the bottom. */
    fun rest(a: Float): Bend = of(192f, 806f, a, 84f, 0f)

    private fun of(x: Float, y: Float, a: Float, len: Float, r: Float) =
        Bend(x(x), y(y), a, d(len), if (r == 0f) 0f else 1f / d(r))

    companion object {
        const val W = 384f
        const val H = 832f
        const val RING = 150f
        const val C_RADIUS = 104f
        const val C_SWEEP = 276f
        /** The centre of the arc of apps on Home (below the bend's top by its radius). */
        const val ARC_R = 212f
    }
}

/** Where the favourite apps stand around the ask key on Home, in design units from the arc's centre. */
object LineArc {
    /** Offsets (dx, dy) and icon scale for [n] apps. Up to seven share one arc; more stand on two. */
    fun places(n: Int): List<Triple<Float, Float, Float>> {
        if (n <= 0) return emptyList()
        if (n > 7) {
            val outer = (n + 2) / 2
            return ring(outer, 160f, 118f / (outer - 1).coerceAtLeast(1) * 1.16f, 0.8f) + ring(n - outer, 98f, 132f / (n - outer - 1).coerceAtLeast(1), 0.8f)
        }
        val step = if (n > 5) 25.5f else if (n < 4) 38f else 32.5f
        return ring(n, if (n > 5) 152f else 142f, step, if (n > 5) 0.88f else 1f)
    }

    private fun ring(n: Int, r: Float, step: Float, scale: Float): List<Triple<Float, Float, Float>> = (0 until n).map { i ->
        val a = (90f + (n - 1) / 2f * step - i * step) * (PI / 180).toFloat()
        Triple(r * cos(a), -r * sin(a), scale)
    }
}
