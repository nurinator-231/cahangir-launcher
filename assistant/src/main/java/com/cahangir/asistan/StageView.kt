package com.cahangir.asistan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.view.View
import com.cahangir.asistan.core.Motion

/**
 * The C: one AGSL shader draws the tube bent along an arc, the ball, their light and shadow; the same code as in the
 * approved page. Nothing here runs by itself: a picture is drawn only when [show] is called, so a resting screen costs nothing.
 */
class StageView(context: Context) : View(context) {
    private val shader = RuntimeShader(CODE)
    private val fill = Paint().apply { shader = this@StageView.shader }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = resources.getFont(R.font.albert_sans); fontVariationSettings = "'wght' 300"; color = INK; textAlign = Paint.Align.CENTER
    }
    private val dp = resources.displayMetrics.density
    var place = Motion.Place(1.0, 1.0, 1.0, 1.0, 1.0, 1.0)
    private var t = 0.0
    private var live = Motion.Live()
    /** The number that turns into the name. */
    var number = Motion.NUMBER

    fun show(seconds: Double, now: Motion.Live = Motion.Live()) { t = seconds; live = now; invalidate() }

    override fun onDraw(c: Canvas) {
        if (place.w <= 1.0) return
        val f = Motion.frame(t, place, live)
        val h = height / dp
        fun set(n: String, v: Double) = shader.setFloatUniform(n, v.toFloat())
        shader.setFloatUniform("uM", f.mx.toFloat(), h - f.my.toFloat())
        shader.setFloatUniform("uN", kotlin.math.cos(f.a).toFloat(), kotlin.math.sin(f.a).toFloat())
        shader.setFloatUniform("uD", f.dx.toFloat(), h - f.dy.toFloat())
        set("uPx", dp.toDouble()); set("uTall", height.toDouble()); set("uH", f.half); set("uK", f.k); set("uR", f.r); set("uDr", f.dot)
        set("uLand", f.land); set("uClip", h - f.clip); set("uWa", f.wave); set("uWp", f.phase); set("uInk", f.ink)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val alpha = Motion.wordAlpha(t)
        if (alpha > 0) word(c, alpha)
    }

    /** The called digits rolling into CAHANGIR, each letter in its own window; with 8 digits each one becomes its letter. */
    private fun word(c: Canvas, alpha: Double) {
        val size = (minOf(place.w / 9.4, 46.0) * dp).toFloat()
        glyph.textSize = size; glyph.alpha = (alpha * 255).toInt()
        val step = size * .92f; val tall = size * 1.3f
        val y = (place.line * dp).toFloat(); val x0 = (place.w * dp / 2).toFloat() - step * 3.5f
        val squash = Motion.squash(t).toFloat(); val base = -(glyph.ascent() + glyph.descent()) / 2
        fun cell(s: String, i: Int, x: Float, wide: Float, dy: Float) {
            c.save()
            c.scale(1f, squash, x, y)
            c.clipRect(x - wide / 2, y - tall / 2, x + wide / 2, y + tall / 2)
            c.drawText(s, i, i + 1, x, y + base + dy, glyph)
            c.restore()
        }
        for (i in 0 until 8) { val roll = Motion.roll(t, i).toFloat(); if (roll > 0) cell(Motion.NAME, i, x0 + i * step, step, (1 - roll) * tall) }
        val n = number.length; val apart = minOf(step, (place.w * dp).toFloat() * .9f / n)
        for (i in 0 until n) { val roll = Motion.roll(t, if (n == 1) 4 else i * 7 / (n - 1)).toFloat(); if (roll < 1) cell(number, i, (place.w * dp / 2).toFloat() + (i - (n - 1) / 2f) * apart, apart, -roll * tall) }
    }

    companion object {
        const val GROUND = 0xFF28170A.toInt()
        const val INK = 0xFFF6EFE6.toInt()
        const val SOFT = 0xFFD9C9B8.toInt()
        const val ORANGE = 0xFFFF8A2A.toInt()
        const val RAISED = 0xFF3F2817.toInt()

        private const val CODE = """
uniform float2 uM; uniform float2 uN; uniform float2 uD;
uniform float uPx; uniform float uTall; uniform float uH; uniform float uK; uniform float uR; uniform float uDr;
uniform float uLand; uniform float uClip; uniform float uWa; uniform float uWp; uniform float uInk;
float S(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }
float4 tube(float2 p) { // xy nearest point of the line, z distance to it, w place along it (-1..1)
  float2 T = float2(-uN.y, uN.x); float2 v = p - uM; float x = dot(v, -T); float y = dot(v, uN); float s; float2 q;
  if (uK < 0.00001) { s = clamp(x, -uH, uH); q = float2(s, 0.0); }
  else { float R = 1.0 / uK; s = atan(x, R - y); s = clamp(s, -uH * uK, uH * uK); q = float2(R * sin(s), R - R * cos(s)); s *= R; }
  return float4(uM - T * q.x + uN * q.y, length(float2(x, y) - q), s / uH);
}
float rad(float s) { return uR * (1.0 + uWa * (sin(s * 9.0 - uWp) * 0.55 + sin(s * 15.0 + uWp * 1.3) * 0.45) * (1.0 - s * s * 0.6)); }
float window(float2 r) { float2 d = abs(r - float2(-0.42, 0.62)) - float2(0.16, 0.06); return S(0.24, -0.24, length(max(d, float2(0.0))) + min(max(d.x, d.y), 0.0)); }
float3 lit(float3 n, float3 base, float gloss) { // one soft window above left, warm light back from the ground
  float3 L = normalize(float3(-0.42, 0.72, 0.72)); float dif = clamp(dot(n, L) * 0.62 + 0.38, 0.0, 1.0);
  float3 c = base * mix(float3(0.30, 0.235, 0.19), float3(1.06), dif * dif * 0.55 + dif * 0.45);
  c += base * float3(0.30, 0.17, 0.09) * max(-n.y, 0.0) * pow(max(1.0 - n.z, 0.0), 1.5);
  return mix(c, float3(1.0, 0.985, 0.96), window(2.0 * n.z * n.xy) * gloss);
}
half4 main(float2 at) {
  float2 p = float2(at.x, uTall - at.y) / uPx; float3 c = float3(0.15686, 0.0902, 0.03922); float e = 0.75 / uPx;
  float4 a = tube(p); float r = rad(a.w);
  if (uLand > 0.0) c = mix(c, float3(0.243, 0.145, 0.075), uLand * S(e, -e, p.y - uClip));
  float2 o = float2(uR * 0.55, -uR * 0.95); float4 b = tube(p - o);
  c *= 1.0 - 0.5 * uInk * S(uR * 1.5, uR * 0.25, b.z) * (1.0 - uLand);
  float2 dv = p - uD; float dd = length(dv);
  if (uDr > 0.0) {
    c *= 1.0 - 0.42 * uInk * S(uDr * 1.35, uDr * 0.4, length(dv - o * 0.8)) * (1.0 - uLand);
    float3 n = float3(dv / uDr, sqrt(max(1.0 - dd * dd / (uDr * uDr), 0.0)));
    float m = S(uDr + e, uDr - e, dd); if (uLand > 0.02) m *= S(-e, e, p.y - uClip);
    c = mix(c, lit(normalize(n + float3(0.0, 0.0, 0.0001)), float3(1.0, 0.50, 0.14), 0.34), m);
  }
  float h = clamp(a.z / r, 0.0, 1.0); float2 g = a.z > 0.0001 ? (p - a.xy) / a.z : float2(0.0);
  float3 n = normalize(float3(g * h, sqrt(1.0 - h * h) + 0.001));
  float3 t = lit(n, float3(0.965, 0.935, 0.895), 0.9);
  if (uDr > 0.0) { float2 k = uD - p; t += float3(1.0, 0.42, 0.1) * 0.75 * max(dot(n, normalize(float3(k, uDr * 0.6))), 0.0) * S(uDr * 3.4, uDr * 0.9, length(k)); }
  t = mix(float3(0.965, 0.937, 0.902), t, S(1.5, 4.5, uR)); // a hairline stays plain ink
  c = mix(c, t, uInk * S(r + e, r - e, a.z));
  return half4(half3(c), 1.0);
}"""
    }
}
