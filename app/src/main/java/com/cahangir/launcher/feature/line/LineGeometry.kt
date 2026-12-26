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
 *
 * Turned on its side the same instruments stand beside the words instead of under them ([wide]): the day, the ring and
 * the C on the right within the thumb's reach, what is written on the left. Every place a page needs has a name here, so
 * no page knows which way the phone is held. [left] and [right]: what the camera or the keys take from the sides.
 */
class LineSpace(val w: Float, val h: Float, private val density: Float, val left: Float = 0f, val right: Float = 0f) {
    val wide: Boolean = w > h * 1.12f
    /** Pixels per design unit (never bigger than the screen allows in either direction). */
    val u: Float = if (wide) minOf(h / 384f, (w - left - right) / 760f, 1.5f * density) else minOf(w / W, h / H * 1.12f)
    private val v: Float = h / H

    fun x(design: Float) = w / 2f + (design - W / 2f) * u
    private fun y(design: Float) = design * v
    fun d(design: Float) = design * u
    fun dp(design: Float) = design * u / density
    private fun across(part: Float) = left + (w - left - right) * part

    /** The middle of what is written, and how wide it may be. */
    val wordsX: Float = if (wide) across(0.27f) else w / 2f
    val wordsWidth: Float = if (wide) (across(0.27f) - left) * 2f - d(24f) else w
    /** The middle of the instrument. */
    private val toolX: Float = if (wide) across(0.72f) else w / 2f

    /** Home: where the words, the apps and Cahangir's sign stand for each dial. In the ring the words are inside it. */
    fun wordsX(dial: LineDial) = if (wide && dial == LineDial.RING) toolX else wordsX
    fun wordsWidth(dial: LineDial) = if (wide && dial == LineDial.RING) d(RING * 2f) else wordsWidth
    fun wordsY(design: Float, dial: LineDial) = if (!wide) y(design) else if (dial == LineDial.RING) h / 2f + d((design - RING_Y) * 0.92f) else h / 2f + d(design - 182f)
    fun appsX(dial: LineDial) = if (wide && dial == LineDial.RING) wordsX else toolX
    /** The top of the arc of apps on Home (its centre is [ARC_R] below). */
    val arcY: Float = if (wide) h - d(232f) else y(574f)
    fun signY(dial: LineDial) = if (wide) h - d(44f) else if (dial == LineDial.ARC) y(762f) else y(768f)
    fun gridY(dial: LineDial) = if (!wide) y(648f) else if (dial == LineDial.RING) h * 0.36f else h - d(150f)
    /** Where a dragged app belongs to Home's apps: left, top, right, bottom. */
    fun appsArea(dial: LineDial): FloatArray = when {
        !wide -> floatArrayOf(0f, y(ARC_R + 380f), w, h)
        dial == LineDial.ARC -> floatArrayOf(toolX - d(ARC_R), arcY, toolX + d(ARC_R), h)
        else -> floatArrayOf(appsX(dial) - d(180f), gridY(dial) - d(80f), appsX(dial) + d(180f), h)
    }

    /** Focus: the middle of the ring, and where its keys begin. */
    val ringX: Float = toolX
    val ringY: Float = if (wide) h / 2f else y(494f) - d(FOCUS_R)
    val keysY: Float = if (wide) h * 0.44f else y(494f) + d(48f)
    val horizonY: Float = if (wide) h * 0.54f else y(430f)
    val readingsY: Float = if (wide) d(34f) else y(172f)
    val signCentreX: Float = toolX
    val signCentreY: Float = if (wide) h / 2f else y(330f)

    /** How far a finger goes for one page and for one side screen: less where the screen is lower. */
    val pageTravel: Float = if (wide) d(330f) else d(LineState.PAGE_TRAVEL)
    val sideTravel: Float = d(LineState.SIDE_TRAVEL)

    fun bend(kind: LinePageKind, dial: LineDial): Bend = when (kind) {
        LinePageKind.HOME -> when (dial) {
            LineDial.ARC -> of(toolX, arcY, 0f, 459f, ARC_R)
            LineDial.RING -> if (wide) of(toolX, h / 2f - d(RING_WIDE), 0f, RING_WIDE * 2f * PI.toFloat() * 0.8f, RING_WIDE)
                else of(toolX, y(196f), 0f, RING * 2f * PI.toFloat() * 0.8f, RING)
            LineDial.LINE -> if (wide) of(toolX, h * 0.27f, 0f, 340f, 0f) else of(toolX, y(330f), 0f, 328f, 0f)
        }
        LinePageKind.APPS -> if (wide) of(w - right - d(27f), h / 2f + d(8f), 90f, h / u - 64f, -1700f) else of(x(357f), y(430f), 90f, 560f, -1700f)
        LinePageKind.FOCUS -> of(ringX, ringY + d(FOCUS_R), 180f, 2f * PI.toFloat() * FOCUS_R * 0.9999f, FOCUS_R)
        LinePageKind.FLIGHT -> of(w / 2f, horizonY, 180f, maxOf(640f, w / u * 1.3f), 0f)
        // The line closes into Cahangir's own C; the mark sits in its opening.
        LinePageKind.CAHANGIR -> of(signCentreX - d(C_RADIUS), signCentreY, 270f, C_RADIUS * C_SWEEP * PI.toFloat() / 180f, C_RADIUS)
        LinePageKind.PANEL -> of(w / 2f, if (wide) h - d(22f) else y(772f), 180f, 84f, 0f)
    }

    /** On the screens beside a page the line rests as a small mark at the bottom. */
    fun rest(a: Float): Bend = of(w / 2f, if (wide) h - d(14f) else y(806f), a, 84f, 0f)

    private fun of(x: Float, y: Float, a: Float, len: Float, r: Float) =
        Bend(x, y, a, d(len), if (r == 0f) 0f else 1f / d(r))

    companion object {
        const val W = 384f
        const val H = 832f
        const val RING = 150f
        const val RING_WIDE = 142f
        /** The ring's middle on the upright design. */
        const val RING_Y = 346f
        const val FOCUS_R = 140f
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
