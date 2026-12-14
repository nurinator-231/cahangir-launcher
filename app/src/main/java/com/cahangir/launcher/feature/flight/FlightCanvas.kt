package com.cahangir.launcher.feature.flight

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.core.flight.HistorySample
import com.cahangir.launcher.core.flight.PointStatus
import com.cahangir.launcher.core.flight.ScanFrame
import com.cahangir.launcher.core.flight.SimContact
import com.cahangir.launcher.core.flight.Zone
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** True when the user turned animations off (Developer options / Accessibility "Remove animations"). */
@Composable
fun rememberAnimationsOff(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

private fun polar(c: Offset, r: Float, bearingDeg: Double): Offset {
    val b = Math.toRadians(bearingDeg)
    return Offset(c.x + r * sin(b).toFloat(), c.y - r * cos(b).toFloat())
}

private val labelStyle = TextStyle(color = FlightColors.Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)

/**
 * The 180° scanner radar. Draws only what Copilot reported: valid points at their bearing and distance,
 * "no detection" as faint rim ticks, invalid values as amber diamonds outside the rim. The sweep line follows
 * the reported servo angle, eased between polls; when not [live] everything is dimmed and the sweep stops.
 */
@Composable
fun ScannerRadar(frame: ScanFrame?, live: Boolean, direction: String, nearBelowCm: Double, farMaxCm: Double, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val animationsOff = rememberAnimationsOff()
    val sweep = remember { Animatable((frame?.bearingDeg ?: 0.0).toFloat()) }
    LaunchedEffect(frame?.bearingDeg, live) {
        val target = (frame?.bearingDeg ?: 0.0).toFloat()
        if (!live || animationsOff) sweep.snapTo(target) else sweep.animateTo(target, tween(700, easing = LinearOutSlowInEasing))
    }
    val sweepDeg = frame?.sweepDeg ?: 180
    val maxCm = frame?.maxCm ?: 100

    androidx.compose.foundation.layout.Spacer(
        modifier.drawWithCache {
            val pad = 22f * density / 2.75f + 14f
            val r = min(size.width / 2f - pad * 1.2f, size.height - pad * 1.9f).coerceAtLeast(40f)
            val c = Offset(size.width / 2f, size.height - pad * 0.8f)
            val half = sweepDeg / 2.0
            val startAngle = (-90 - half).toFloat()
            fun rz(cm: Double) = r * (cm / maxCm).coerceIn(0.0, 1.0).toFloat()
            val gridColor = FlightColors.Blue.copy(alpha = 0.16f)
            val gridStrong = FlightColors.Blue.copy(alpha = 0.34f)
            val ringLabels = listOf(0.25f, 0.5f, 0.75f, 1f).map { f ->
                f to measurer.measure("${(maxCm * f).toInt()}", labelStyle)
            }
            val spokeLabels = generateSequence(-half) { it + 30 }.takeWhile { it <= half + 0.01 }.map { b ->
                b to measurer.measure("${if (b > 0) "+" else ""}${b.toInt()}°", labelStyle)
            }.toList()
            onDrawBehind {
                // zone bands (derived thresholds)
                fun band(from: Double, to: Double, color: Color) {
                    val outer = rz(to); val inner = rz(from)
                    val p = Path().apply {
                        arcTo(androidx.compose.ui.geometry.Rect(c, outer), startAngle, sweepDeg.toFloat(), true)
                        arcTo(androidx.compose.ui.geometry.Rect(c, inner), startAngle + sweepDeg, -sweepDeg.toFloat(), false)
                        close()
                    }
                    drawPath(p, color)
                }
                band(0.0, nearBelowCm, FlightColors.Red.copy(alpha = 0.07f))
                band(nearBelowCm, farMaxCm, FlightColors.Amber.copy(alpha = 0.055f))
                for ((f, label) in ringLabels) {
                    drawArc(if (f == 1f) gridStrong else gridColor, startAngle, sweepDeg.toFloat(), false,
                        topLeft = Offset(c.x - r * f, c.y - r * f), size = Size(2 * r * f, 2 * r * f), style = Stroke(1.2f))
                    drawText(label, topLeft = Offset(c.x - label.size.width - 6f, c.y - r * f + 4f))
                }
                for ((b, label) in spokeLabels) {
                    drawLine(gridColor, c, polar(c, r, b), 1.2f)
                    val lp = polar(c, r + pad * 0.75f, b)
                    drawText(label, topLeft = Offset(lp.x - label.size.width / 2f, lp.y - label.size.height / 2f))
                }
                drawLine(gridStrong, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.2f)
                if (frame != null) drawFrame(frame, c, r, maxCm, live, direction, sweep.value, nearBelowCm, farMaxCm, measurer)
                drawCircle(FlightColors.BlueSoft, 5f, c)
            }
        }
    )
}

private fun DrawScope.drawFrame(
    f: ScanFrame, c: Offset, r: Float, maxCm: Int, live: Boolean, direction: String, sweepBearing: Float,
    nearBelowCm: Double, farMaxCm: Double, measurer: TextMeasurer,
) {
    val alpha = if (live) 1f else 0.38f
    fun rz(cm: Double) = r * (cm / maxCm).coerceIn(0.0, 1.0).toFloat()
    // sweep trail in the derived direction (servo angle increasing = bearing increasing unless reversed)
    val dir = when (direction) {
        "increasing" -> if (f.reverse) 1 else -1
        "decreasing" -> if (f.reverse) -1 else 1
        else -> 0
    }
    if (live && dir != 0) {
        for (i in 0 until 12) {
            val b0 = sweepBearing + dir * i * 1.6f
            if (kotlin.math.abs(b0) > f.sweepDeg / 2f) break
            drawArc(FlightColors.Blue.copy(alpha = 0.10f * (1f - i / 12f)), b0 - 90f, dir * 1.6f, true,
                topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r))
        }
    }
    val tip = polar(c, r, sweepBearing.toDouble())
    drawLine(
        Brush.linearGradient(listOf(FlightColors.Blue.copy(alpha = 0.05f), if (live) FlightColors.Blue else FlightColors.Faint), c, tip),
        c, tip, 4f, cap = StrokeCap.Round,
    )
    for (p in f.points) {
        when (p.status) {
            PointStatus.NO_DETECTION -> drawLine(FlightColors.Muted.copy(alpha = 0.32f * alpha), polar(c, r - 6f, p.bearingDeg), polar(c, r + 3f, p.bearingDeg), 2f)
            PointStatus.INVALID -> {
                val q = polar(c, r + 14f, p.bearingDeg)
                val d = Path().apply { moveTo(q.x, q.y - 7f); lineTo(q.x + 7f, q.y); lineTo(q.x, q.y + 7f); lineTo(q.x - 7f, q.y); close() }
                drawPath(d, FlightColors.Amber.copy(alpha = alpha), style = Stroke(2.4f))
            }
            PointStatus.VALID -> Unit
        }
    }
    for (p in f.points) {
        val cm = p.distanceCm ?: continue
        if (p.status != PointStatus.VALID) continue
        val col = FlightColors.zone(Zone.forDistance(cm, nearBelowCm, farMaxCm))
        val q = polar(c, rz(cm), p.bearingDeg)
        drawCircle(col.copy(alpha = 0.18f * alpha), 17f, q)
        drawCircle(col.copy(alpha = alpha), 7f, q)
    }
    val n = f.nearestCm
    val nb = f.nearestBearingDeg
    if (n != null && nb != null) {
        val q = polar(c, rz(n), nb)
        val col = FlightColors.zone(Zone.forDistance(n, nearBelowCm, farMaxCm))
        drawCircle(col.copy(alpha = alpha), 22f, q, style = Stroke(3f, pathEffect = if (live) null else PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
        val label = measurer.measure("${n.toInt()} cm", labelStyle.copy(color = FlightColors.Text.copy(alpha = alpha), fontSize = 12.sp))
        drawText(label, topLeft = Offset(q.x + 26f, q.y - label.size.height - 4f))
    }
}

/** Distances in the current sweep buffer by bearing: bar height = closeness; invalid outlined amber; none flat. */
@Composable
fun DistributionChart(frame: ScanFrame?, live: Boolean, nearBelowCm: Double, farMaxCm: Double, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val f = frame ?: return@Canvas
        val n = f.points.size.coerceAtLeast(1)
        val bw = size.width / n
        val a = if (live) 1f else 0.4f
        f.points.forEachIndexed { i, p ->
            val x = i * bw
            when (p.status) {
                PointStatus.VALID -> {
                    val cm = p.distanceCm ?: 0.0
                    val h = ((size.height - 6f) * (1 - (cm / f.maxCm).coerceIn(0.0, 1.0)).toFloat()).coerceAtLeast(6f)
                    drawRect(FlightColors.zone(Zone.forDistance(cm, nearBelowCm, farMaxCm)).copy(alpha = a), Offset(x + 1f, size.height - h), Size((bw - 2f).coerceAtLeast(1f), h))
                }
                PointStatus.INVALID -> drawRect(FlightColors.Amber.copy(alpha = a), Offset(x + 1.5f, size.height - 18f), Size((bw - 3f).coerceAtLeast(1f), 14f), style = Stroke(2f))
                PointStatus.NO_DETECTION -> drawRect(FlightColors.Faint.copy(alpha = a), Offset(x + 1f, size.height - 3f), Size((bw - 2f).coerceAtLeast(1f), 3f))
            }
        }
    }
}

/** Nearest valid distance over the last 60 s of Copilot's poll history. Gaps (no data) are not bridged. */
@Composable
fun HistoryChart(history: List<HistorySample>, maxCm: Int, nearBelowCm: Double, farMaxCm: Double, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        fun y(cm: Double) = size.height - 4f - (size.height - 8f) * (cm / maxCm).coerceIn(0.0, 1.0).toFloat()
        drawRect(FlightColors.Red.copy(alpha = 0.07f), Offset(0f, y(nearBelowCm)), Size(size.width, size.height - 4f - y(nearBelowCm)))
        drawRect(FlightColors.Amber.copy(alpha = 0.06f), Offset(0f, y(farMaxCm)), Size(size.width, y(nearBelowCm) - y(farMaxCm)))
        if (history.size < 2) return@Canvas
        val t1 = history.last().time
        val t0 = t1 - 60
        val path = Path()
        var pen = false
        var prevT: Double? = null
        for (h in history) {
            if (h.time < t0) continue
            val gap = prevT != null && h.time - prevT > 2.0
            val cm = h.nearestCm
            if (cm == null || gap) pen = false
            if (cm != null) {
                val x = (size.width * ((h.time - t0) / 60.0)).toFloat()
                if (!pen) { path.moveTo(x, y(cm)); pen = true } else path.lineTo(x, y(cm))
            }
            prevT = h.time
        }
        drawPath(path, FlightColors.Blue, style = Stroke(3f, cap = StrokeCap.Round))
    }
}

/** SIMULATED traffic around the simulated ownship (north up, rings 10/20/30 nm). */
@Composable
fun TrafficScope(contacts: List<SimContact>, headingDeg: Double, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = min(size.width, size.height) / 2f - 16f
        for (nm in listOf(10, 20, 30)) drawCircle(FlightColors.Violet.copy(alpha = 0.22f), r * nm / 30f, c, style = Stroke(1.2f))
        val north = measurer.measure("N", labelStyle)
        drawText(north, topLeft = Offset(c.x - north.size.width / 2f, c.y - r - north.size.height))
        for (ct in contacts) {
            val q = polar(c, r * (ct.rangeNm / 30.0).coerceIn(0.0, 1.0).toFloat(), ct.bearingDeg)
            val close = ct.rangeNm < 5 && kotlin.math.abs(ct.relativeAltitudeFt) < 1000
            val d = Path().apply { moveTo(q.x, q.y - 8f); lineTo(q.x + 8f, q.y); lineTo(q.x, q.y + 8f); lineTo(q.x - 8f, q.y); close() }
            drawPath(d, if (close) FlightColors.Red else FlightColors.Violet)
            drawText(measurer.measure(ct.callsign, labelStyle.copy(color = Color(0xFFCFC3FF))), topLeft = Offset(q.x + 12f, q.y - 18f))
        }
        drawLine(Color.White, c, polar(c, 22f, headingDeg), 4f, cap = StrokeCap.Round)
        drawCircle(Color.White, 5f, c)
    }
}

/**
 * Cahangir AIR: one fixed ultrasonic beam drawn as a cone from the sensor (left) to its range (right), with
 * AIR's zone bands and an arc at the reported distance. Not a radar: no sweep, no bearing. When not [live]
 * the last distance is dimmed; with no valid distance only the empty beam is drawn (never a fake 0).
 */
@Composable
fun AirBeam(distanceCm: Double?, live: Boolean, maxCm: Int, nearBelowCm: Double, farMaxCm: Double, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val left = 18f
        val right = size.width - 14f
        val midY = size.height / 2f
        val halfH = size.height * 0.42f
        val range = maxCm.coerceAtLeast(1).toDouble()
        fun x(cm: Double) = left + (right - left) * (cm / range).coerceIn(0.0, 1.0).toFloat()
        fun cone(fromCm: Double, toCm: Double): Path = Path().apply {
            val x0 = x(fromCm); val x1 = x(toCm)
            val h0 = halfH * ((x0 - left) / (right - left)); val h1 = halfH * ((x1 - left) / (right - left))
            moveTo(x0, midY - h0); lineTo(x1, midY - h1); lineTo(x1, midY + h1); lineTo(x0, midY + h0); close()
        }
        drawPath(cone(0.0, nearBelowCm), FlightColors.Red.copy(alpha = 0.10f))
        drawPath(cone(nearBelowCm, farMaxCm), FlightColors.Amber.copy(alpha = 0.09f))
        drawPath(cone(farMaxCm, range), FlightColors.Blue.copy(alpha = 0.06f))
        drawPath(cone(0.0, range), FlightColors.BorderLit, style = Stroke(1.5f))
        // Range ticks every 25 cm.
        var t = 25.0
        while (t < range) {
            val tx = x(t)
            drawLine(FlightColors.Border, Offset(tx, midY - halfH), Offset(tx, midY + halfH), strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawText(textMeasurer = measurer, text = "${t.toInt()}", topLeft = Offset(tx + 3f, midY + halfH - 14f), style = labelStyle)
            t += 25.0
        }
        // The sensor.
        drawCircle(FlightColors.BlueSoft, radius = 6f, center = Offset(left, midY))
        if (distanceCm != null) {
            val dx = x(distanceCm)
            val h = halfH * ((dx - left) / (right - left)).coerceAtLeast(0.08f)
            val color = when (Zone.forDistance(distanceCm, nearBelowCm, farMaxCm)) {
                Zone.NEAR -> FlightColors.Red
                Zone.FAR -> FlightColors.Amber
                Zone.NONE -> FlightColors.Blue
            }.let { if (live) it else it.copy(alpha = 0.35f) }
            drawLine(color.copy(alpha = if (live) 0.35f else 0.15f), Offset(left, midY), Offset(dx, midY), strokeWidth = 2f)
            drawArc(color, startAngle = -40f, sweepAngle = 80f, useCenter = false,
                topLeft = Offset(dx - h * 0.6f, midY - h), size = Size(h * 1.2f, h * 2f), style = Stroke(5f, cap = StrokeCap.Round))
        }
    }
}

/** AIR distance over the last 60 s: valid readings only; gaps (no target, no echo, no data) stay gaps. */
@Composable
fun AirHistoryChart(history: List<com.cahangir.launcher.core.flight.AirSample>, maxCm: Int, nearBelowCm: Double, farMaxCm: Double, modifier: Modifier = Modifier) {
    HistoryChart(
        history.map { HistorySample(it.time, 0, it.distanceCm, it.zone, if (it.distanceCm != null) 1 else 0, 0) },
        maxCm.coerceAtLeast(1), nearBelowCm, farMaxCm, modifier,
    )
}
