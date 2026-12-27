package com.cahangir.launcher.feature.line

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.cahangir.launcher.designsystem.blend
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LineDial
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.designsystem.CahangirFont
import com.cahangir.launcher.designsystem.LineTheme
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** Colours of one page as the line needs them. */
private class PageInk(val page: LinePage, val ground: Color, val accent: Color, val ink: Color)

@Composable
internal fun rememberLinePaint(line: LineConfig, pages: List<LinePage>, space: LineSpace, measurer: TextMeasurer): LinePaint =
    remember(line, space, measurer) { LinePaint(line, pages, space, measurer) }

/**
 * The whole picture behind the pages: grounds, the field that is the next page's colour, the line and its instruments.
 * One path, one set of numbers and cached texts; a frame draws at most a few dozen strokes and allocates almost nothing.
 */
internal class LinePaint(private val line: LineConfig, pages: List<LinePage>, private val sp: LineSpace, private val measurer: TextMeasurer) {
    lateinit var state: LineState
    /** Read while drawing: a session that starts or a new item of the day is drawn at once, also while nothing moves. */
    var live by mutableStateOf(LineLive(LineDay(), 0, null, 0))

    private val inks = pages.map { p ->
        val g = LineTheme.ground(line, p)
        PageInk(p, g, LineTheme.markOn(LineTheme.accent(p), g), LineTheme.ink(g))
    }
    private val path = Path()
    private val q = LinePoint()
    private val hourStyle = TextStyle(fontFamily = CahangirFont, fontSize = (12.5f * sp.dp(1f)).sp, fontWeight = FontWeight.Medium)
    private val letterStyle = TextStyle(fontFamily = CahangirFont, fontSize = (22f * sp.dp(1f)).sp, fontWeight = FontWeight.SemiBold)
    private val texts = HashMap<String, TextLayoutResult>()
    private val weight = floatArrayOf(1f, 1.6f, 2.6f, 4.5f)[line.weight.coerceIn(0, 3)]

    private fun text(s: String, style: TextStyle) = texts.getOrPut(s) { measurer.measure(s, style, maxLines = 1, softWrap = false) }

    private fun sideOf(p: LinePage) = state.side(p.id).value.coerceIn(-1f, 1f)

    private fun bendOf(p: LinePage): Bend {
        var b = sp.bend(p.kind, line.dial)
        if (p.kind == LinePageKind.FLIGHT) b = b.copy(a = b.a + state.bank.value, y = b.y + sp.d(state.pitch.value))
        val x = abs(sideOf(p))
        return if (x > 0.001f) LineGeometry.mixed(b, sp.rest(if (p.kind == LinePageKind.HOME) 0f else 180f), smooth(0f, 1f, x)) else b
    }

    /** The place at [u] of the line. */
    private fun on(b: Bend, u: Float) { LineGeometry.at(b, u, q) }

    private fun DrawScope.stroke(b: Bend, u0: Float, u1: Float, color: Color, width: Float, alpha: Float, cap: StrokeCap = StrokeCap.Round) {
        if (alpha <= 0.004f || u1 - u0 <= 0.0004f) return
        val r = if (b.k == 0f) Float.MAX_VALUE else abs(1f / b.k)
        // Straight: one line. A free shape would be drawn point by point into a picture of its own, for every new position
        // again, and the phone keeps those pictures for a while.
        if (b.len * (u1 - u0) * (u1 - u0) * b.len / (8f * r) < 0.4f) {
            on(b, u0)
            val x0 = q.x; val y0 = q.y
            on(b, u1)
            drawLine(color, Offset(x0, y0), Offset(q.x, q.y), width, cap, alpha = alpha.coerceAtMost(1f))
            return
        }
        if (r < sp.d(6000f)) {
            // A piece of a circle, drawn as one: exact, and much less work for the phone than hundreds of short lines.
            val t = b.a * RAD
            val cx = b.x - sin(t) / b.k
            val cy = b.y + cos(t) / b.k
            val from = b.a + (u0 - 0.5f) * b.len * b.k / RAD - if (b.k > 0f) 90f else -90f
            drawArc(color, from, (u1 - u0) * b.len * b.k / RAD, false, Offset(cx - r, cy - r), Size(2 * r, 2 * r), alpha.coerceAtMost(1f), Stroke(width, cap = cap))
            return
        }
        path.rewind()
        val steps = (abs(b.len * (u1 - u0)) / sp.d(6f)).toInt().coerceIn(1, 160)
        for (i in 0..steps) {
            on(b, mix(u0, u1, i / steps.toFloat()))
            if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y)
        }
        drawPath(path, color, alpha.coerceAtMost(1f), Stroke(width, cap = cap, join = StrokeJoin.Round))
    }

    private fun DrawScope.tick(b: Bend, u: Float, from: Float, to: Float, color: Color, width: Float, alpha: Float) {
        on(b, u)
        drawLine(color, Offset(q.x + q.nx * from, q.y + q.ny * from), Offset(q.x + q.nx * to, q.y + q.ny * to), width, StrokeCap.Round, alpha = alpha.coerceIn(0f, 1f))
    }

    fun DrawScope.draw() {
        if (inks.isEmpty()) return
        val n = inks.size
        val p = state.page.value
        val i0 = p.toInt().coerceIn(0, n - 1)
        val i1 = minOf(n - 1, i0 + 1)
        val a0 = inks[i0]
        val a1 = inks[i1]
        val k0 = a0.page.kind
        val k1 = a1.page.kind
        val f = (p - i0).coerceIn(0f, 1f)
        val e = smooth(0f, 1f, f)
        val en = state.enter.value.coerceIn(0f, 1.1f)
        val enter = en.coerceAtMost(1f)
        val pull = if (p < 0f) p else if (p > n - 1) p - (n - 1) else 0f
        val s0 = abs(sideOf(a0.page))
        val s1 = abs(sideOf(a1.page))

        val bend0 = bendOf(a0.page)
        var w = LineGeometry.mixed(bend0, bendOf(a1.page), smooth(0.12f, 0.95f, f))
        if (enter < 1f && f == 0f) w = w.copy(len = w.len * enter, y = w.y + (1f - enter) * sp.d(60f))
        if (pull != 0f) w = w.copy(y = w.y - pull * sp.d(90f))

        // Grounds. The field a line encloses is the next page, so pulling the line up opens it.
        val glass = line.glass
        drawRect(a0.ground, alpha = if (!glass) 1f else if (k0 == LinePageKind.HOME) 0.34f else 0.76f)
        val field = k0 == LinePageKind.APPS || k0 == LinePageKind.FOCUS || k0 == LinePageKind.HOME && line.dial != LineDial.LINE
        if (i1 > i0 && (field || f > 0f)) {
            val (fx, fy, fr) = LineGeometry.field(bend0, 1f / sp.d(2600f))
            val grown = fr - (if (field) 0f else sp.d(3f)) + e * sp.d(1180f)
            val r = if (field && f == 0f && k0 == LinePageKind.HOME) grown * enter else grown
            val show = if (field) 1f - s0 else smooth(0f, 0.08f, f)
            val strength = when (k0) {
                LinePageKind.HOME -> 1f
                LinePageKind.FOCUS -> mix(0.35f, 1f, smooth(0f, 0.35f, f))
                else -> mix(0.55f, 1f, smooth(0f, 0.2f, f))
            }
            // What is written inside a circle must stay readable: with a light page after a dark one (or the reverse) the
            // circle keeps to its own page until it opens.
            val inside = k0 == LinePageKind.FOCUS || k0 == LinePageKind.HOME && line.dial == LineDial.RING
            val color = if (inside && LineTheme.isLight(a0.ground) != LineTheme.isLight(a1.ground)) blend(blend(a0.ground, a0.ink, 0.09f), a1.ground, smooth(0f, 0.35f, f))
                else blend(a0.ground, a1.ground, strength)
            drawCircle(color, r, Offset(fx, fy + (1f - enter) * sp.d(60f)), alpha = show * if (glass) mix(0.5f, 0.76f, e) else 1f)
        }

        fun weightOf(k: LinePageKind) = if (k0 == k) 1f - smooth(0f, 0.5f, f) else if (k1 == k) smooth(0.55f, 1f, f) else 0f
        fun of(k: LinePageKind) = if (k0 == k) a0 else a1
        val still = 1f - maxOf(s0 * (1f - e), s1 * e)
        val lw = sp.d(weight)

        val sky = weightOf(LinePageKind.FLIGHT) * (1f - abs(sideOf(of(LinePageKind.FLIGHT).page)))
        if (sky > 0.01f) sky(w, of(LinePageKind.FLIGHT), sky * if (glass) 0.7f else 1f)

        // Focus: the time that is left is a field that sinks as it passes.
        val focusOn = live.focusLeft
        if (focusOn != null) {
            val fo = weightOf(LinePageKind.FOCUS)
            if (fo > 0.01f) {
                val c = of(LinePageKind.FOCUS)
                val h = size.height * focusOn.second.coerceIn(0f, 1f)
                val light = LineTheme.isLight(c.ground)
                drawRect(blend(c.accent, c.ground, if (light) 0.72f else 0.68f), Offset(0f, size.height - h), Size(size.width, h), alpha = fo * if (glass) 0.8f else 1f)
            }
        }

        val ink = if (f < 0.5f) a0.ink else a1.ink
        val c = weightOf(LinePageKind.CAHANGIR) * still
        stroke(w, 0f, 1f, ink, mix(lw, sp.d(28f), c), mix(0.5f, mix(mix(0.34f, 1f, sky), 1f, c), still))

        val home = weightOf(LinePageKind.HOME) * still * smooth(0.55f, 1f, en)
        if (home > 0.01f) dial(w, if (line.dial == LineDial.ARC && i1 > 0 && k0 == LinePageKind.HOME) a1.ink else of(LinePageKind.HOME).ink, of(LinePageKind.HOME).accent, lw, home)
        val apps = weightOf(LinePageKind.APPS) * still
        if (apps > 0.01f && line.letters) letters(w, of(LinePageKind.APPS), apps)
        val focus = weightOf(LinePageKind.FOCUS) * still
        if (focus > 0.01f) ring(w, of(LinePageKind.FOCUS), lw, focus)
        if (c > 0.01f && state.choice >= 0) {
            val m = live.choices.coerceAtLeast(1)
            val gap = 0.012f
            stroke(w, state.choice / m.toFloat() + gap, (state.choice + 1) / m.toFloat() - gap, of(LinePageKind.CAHANGIR).accent, sp.d(28f), c, StrokeCap.Butt)
        }

        // One mark that lives on the line on every page: the hand, the letter, the length, the aircraft, the dot of the C.
        val m0 = mark(a0, w, enter)
        val m1 = mark(a1, w, enter)
        on(w, mix(m0.u, m1.u, e))
        val ox = mix(m0.dx, m1.dx, e)
        val oy = mix(m0.dy, m1.dy, e)
        val out = mix(m0.out, m1.out, e)
        val inn = mix(m0.inn, m1.inn, e)
        val x = q.x + ox
        val y = q.y + oy
        val accent = if (k0 == LinePageKind.HOME && f == 0f && line.dial == LineDial.ARC) a0.accent else blend(a0.accent, a1.accent, e)
        drawLine(accent, Offset(x - q.nx * out, y - q.ny * out), Offset(x + q.nx * inn + 0.01f, y + q.ny * inn), mix(m0.width, m1.width, e), StrokeCap.Round)
        if (sky > 0.3f) aircraft(w, of(LinePageKind.FLIGHT).ink, sky)
    }

    private class Mark(val u: Float, val out: Float, val inn: Float, val width: Float, val dx: Float = 0f, val dy: Float = 0f)

    private fun mark(p: PageInk, w: Bend, enter: Float): Mark {
        val a = abs(sideOf(p.page))
        val g = state.grip.value.coerceIn(0f, 1.2f)
        val knob = if (live.focusLeft != null) 0f else 1f
        val m = when (p.page.kind) {
            LinePageKind.HOME -> Mark(live.day.u(mix(live.day.from.toFloat(), state.time.value, enter)), sp.d(12f + 5f * g), sp.d(26f + 6f * g), sp.d(3.2f + 1.4f * g))
            LinePageKind.APPS -> Mark(if (state.letters.isEmpty() || !line.letters) 0.5f else (state.letter.value + 0.5f) / state.letters.size, 0f, 0f, sp.d(mix(9f, 13f, state.pick.value)))
            // The knob is what a finger takes hold of; during a session there is nothing to take, only an end.
            LinePageKind.FOCUS -> Mark(((live.focusLeft?.first ?: state.minutes.value) / 120f).coerceIn(0f, 1f), sp.d(mix(0.5f, 13f + 3f * g, knob)), sp.d(mix(0.5f, 13f + 3f * g, knob)), sp.d(9f + 2f * g))
            LinePageKind.FLIGHT -> Mark(0.5f, 0f, 0f, sp.d(9f))
            LinePageKind.CAHANGIR -> {
                val b = sp.bend(LinePageKind.CAHANGIR, line.dial)
                val r = 1f / b.k
                val end = LineGeometry.at(b, 1f)
                Mark(1f, 0f, 0f, sp.d(36f), b.x + r + r * 0.92f - end.x, b.y - end.y)
            }
            LinePageKind.PANEL -> Mark(0.5f, 0f, 0f, sp.d(9f))
        }
        if (a < 0.001f) return m
        // On a side screen: one dot that says which side this is.
        val s = sideOf(p.page)
        val t = smooth(0f, 1f, a)
        val flip = if (p.page.kind == LinePageKind.HOME) 1f else -1f
        return Mark(mix(m.u, 0.5f + s * flip * 0.5f, t), mix(m.out, 0f, t), mix(m.inn, 0f, t), mix(m.width, sp.d(9f), t), m.dx * (1f - t), m.dy * (1f - t))
    }

    private fun DrawScope.dial(w: Bend, inside: Color, accent: Color, lw: Float, alpha: Float) {
        val day = live.day
        val t = state.time.value
        val thick = lw + sp.d(5.5f)
        for (s in day.spans) {
            val a = day.u(s.from.toFloat())
            val b = mix(day.u(s.to.toFloat()), a, state.turn.value.coerceIn(0f, 1f))
            val c = if (day.ahead) a else day.u(t.coerceIn(s.from.toFloat(), s.to.toFloat())).coerceIn(a, maxOf(a, b))
            stroke(w, a, c, inside, thick, alpha * 0.3f, StrokeCap.Butt)
            stroke(w, c, b, inside, thick, alpha * if (s.planned) 0.72f else 1f, StrokeCap.Butt)
        }
        // Back after a while: the time that has passed since, behind the hand on its way to now.
        val gone = state.trail.value
        if (gone > 0.01f && !day.ahead && t > state.awayFrom) stroke(w, day.u(state.awayFrom), day.u(t), accent, thick, alpha * gone * 0.85f, StrokeCap.Butt)
        // The last quarter of an hour before something begins: the way there, getting shorter.
        if (line.alive && !day.ahead && !state.scrubbing) {
            val next = day.spans.minByOrNull { if (it.from > live.now) it.from else Int.MAX_VALUE }
            if (next != null && next.from - live.now in 1..SOON_MIN && day.at(live.now) == null)
                stroke(w, day.u(t), day.u(next.from.toFloat()), accent, lw + sp.d(1.6f), alpha, StrokeCap.Butt)
        }
        // The charger was connected: the battery, along the whole line.
        val full = state.charging.value
        if (full > 0.01f) stroke(w, 0f, state.charge.value, accent, thick, alpha * full)
        // While the hand is elsewhere a point stays at the time it is now, so the way there can be seen.
        if (state.scrubbing && !day.ahead) {
            val nu = day.u(live.now.toFloat())
            val far = smooth(0.006f, 0.03f, abs(day.u(t) - nu))
            if (far > 0.01f) { on(w, nu); drawCircle(inside, thick * 0.72f, Offset(q.x, q.y), alpha * far) }
        }
        val span = day.to - day.from
        val step = if (span > 18 * 60) 4 else 3
        var h = day.from / 60
        while (h * 60 <= day.to) {
            val major = h % step == 0
            val u = day.u(h * 60f)
            if (u > 0.004f && u < 0.996f || line.dial != LineDial.ARC) {
                tick(w, u, sp.d(13f), sp.d(if (major) 20f else 17f), inside, sp.d(1.3f), alpha * if (major) 0.7f else 0.28f)
                if (major && line.dialHours) {
                    val l = text((h % 24).toString(), hourStyle)
                    on(w, u)
                    val r = sp.d(33f)
                    drawText(l, inside, Offset(q.x + q.nx * r - l.size.width / 2f, q.y + q.ny * r - l.size.height / 2f), alpha = alpha * 0.7f)
                }
            }
            h++
        }
    }

    private fun DrawScope.letters(w: Bend, p: PageInk, alpha: Float) {
        val all = state.letters
        if (all.isEmpty()) return
        val on = state.pick.value.coerceIn(0f, 1f)
        val at = state.letter.value
        // On a low screen the letters stand closer than they are tall: small enough then to stay apart.
        val rest = minOf(0.56f, w.len / all.size / sp.d(25f))
        for (i in all.indices) {
            val near = on * exp(-(i - at) * (i - at) / 2.4f)
            on(w, (i + 0.5f) / all.size)
            // Something new lives here since yesterday.
            if (line.alive && all[i] in state.fresh) drawCircle(p.accent, sp.d(2.6f), Offset(q.x, q.y), alpha * (1f - near))
            val l = text(all[i], letterStyle)
            // In fine steps: every new size of a letter is drawn once by the phone and then kept.
            val s = (mix(rest, 1.25f, near) * 64f).roundToInt() / 64f
            val out = sp.d(mix(13f, 40f, near))
            val x = q.x + q.nx * out
            val y = q.y + q.ny * out
            withTransform({ translate(x - l.size.width / 2f, y - l.size.height / 2f); scale(s, s, Offset(l.size.width / 2f, l.size.height / 2f)) }) {
                drawText(l, p.ink, alpha = alpha * mix(mix(0.62f, 0.4f, on), 1f, near))
            }
        }
    }

    private fun DrawScope.ring(w: Bend, p: PageInk, lw: Float, alpha: Float) {
        val u = ((live.focusLeft?.first ?: state.minutes.value) / 120f).coerceIn(0f, 1f)
        stroke(w, 0f, u, p.accent, lw + sp.d(5.5f), alpha)
        for (i in 0 until 24) tick(w, i / 24f, sp.d(14f), sp.d(if (i % 6 == 0) 22f else 18f), p.ink, sp.d(1.3f), alpha * if (i % 6 == 0) 0.7f else 0.25f)
    }

    private fun DrawScope.sky(w: Bend, p: PageInk, alpha: Float) {
        val light = LineTheme.isLight(p.ground)
        val color = if (light) blend(p.accent, Color.White, 0.55f) else blend(p.accent, p.ground, 0.45f)
        // Level, or tilted by the phone: a turned rectangle, which costs nothing to draw anew for every degree.
        if (abs(w.k) * sp.d(900f) * sp.d(900f) / 2f < 0.6f) {
            LineGeometry.at(w, 0.5f, q)
            val far = sp.d(1400f)
            withTransform({ rotate(w.a, Offset(q.x, q.y)) }) {
                // The normal points to the right of the way the line goes: the sky is on that side.
                drawRect(color, Offset(q.x - far, q.y), Size(2f * far, far), alpha = alpha)
            }
            return
        }
        path.rewind()
        for (i in 0..44) {
            on(w, mix(-0.6f, 1.6f, i / 44f))
            if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y)
        }
        val up = sp.d(1400f)
        LineGeometry.at(w, 1.6f, q); path.lineTo(q.x + q.nx * up, q.y + q.ny * up)
        LineGeometry.at(w, -0.6f, q); path.lineTo(q.x + q.nx * up, q.y + q.ny * up)
        path.close()
        drawPath(path, color, alpha)
    }

    private fun DrawScope.aircraft(w: Bend, ink: Color, alpha: Float) {
        val cx = sp.w / 2f
        val cy = sp.horizonY
        path.rewind()
        path.moveTo(cx - sp.d(26f), cy + sp.d(32f)); path.lineTo(cx, cy + sp.d(10f)); path.lineTo(cx + sp.d(26f), cy + sp.d(32f))
        drawPath(path, ink, alpha, Stroke(sp.d(3f), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // The ladder: how far the nose is above or below level, turning with the horizon.
        LineGeometry.at(w, 0.5f, q)
        val nx = q.nx; val ny = q.ny; val mx = q.x; val my = q.y
        for (o in LADDER) {
            val half = sp.d(if (o % 100 == 0) 29f else 17f)
            val d = sp.d(o.toFloat())
            val px = mx + nx * d
            val py = my + ny * d
            drawLine(ink, Offset(px - ny * half, py + nx * half), Offset(px + ny * half, py - nx * half), sp.d(1.5f), StrokeCap.Round, alpha = alpha * 0.55f)
        }
    }

    private companion object { const val RAD = (PI / 180).toFloat(); const val SOON_MIN = 15; val LADDER = intArrayOf(-150, -100, -50, 50, 100, 150) }
}
