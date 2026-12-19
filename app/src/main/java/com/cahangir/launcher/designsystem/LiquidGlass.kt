package com.cahangir.launcher.designsystem

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.cahangir.launcher.core.config.GlassMode
import com.cahangir.launcher.core.config.LiquidConfig
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Cahangir Liquid: glass that bends what is behind it.
 *
 * Performance design (rewritten 2026-12-19 after APK #108 stuttered):
 *  - The launcher's own wallpaper is decoded once. Blurred copies are made once, off the main thread, at a small size
 *    (a 24 dp blur doesn't need full resolution), and shared by every surface. No RenderEffect, no offscreen layer per
 *    surface, no live blur.
 *  - Each surface is ONE draw call: a rectangle painted with a shader. Android 13+: the AGSL shader [LIQUID_AGSL] reads
 *    the shared wallpaper bitmap (bending, colour split, 3D dome, edge light). Android 10-12: the pre-blurred bitmap as
 *    a plain bitmap shader plus tint (frosted glass, no bending).
 *  - One RuntimeShader for the whole app: uniforms are set right before each draw (the display list keeps its own
 *    snapshot of the shader), so nothing is compiled per surface.
 *  - A surface redraws only when it moves on screen or its look changes. Nothing invalidates every frame.
 */

/** The shared wallpaper bitmaps and where the wallpaper sits on screen. */
@Stable
class LiquidBackdrop {
    /** Full-resolution picture (what the home screen shows). */
    var sharp: ImageBitmap? by mutableStateOf(null)
    /** Small blurred copies, keyed by blur radius in screen px. */
    var blurs: List<Pair<Float, ImageBitmap>> by mutableStateOf(emptyList())
    var screen: Size by mutableStateOf(Size.Zero)
    var origin: Offset by mutableStateOf(Offset.Zero)

    /** The closest prepared bitmap for [blurPx] (the sharp one under 3 px). */
    fun pick(blurPx: Float): ImageBitmap? {
        val s = sharp ?: return null
        if (blurPx < 3f) return s
        // Until the blurred copies are ready, blurred levels fall back to a dense tint (never a sharp picture under a popup).
        return blurs.minByOrNull { abs(it.first - blurPx) }?.second
    }
}

@Immutable
data class LiquidEnv(val config: LiquidConfig, val backdrop: LiquidBackdrop?, val hasPicture: Boolean) {
    /** Whether glass reads the wallpaper now (false = the original solid 3D slab). */
    val active: Boolean get() = backdrop != null && hasPicture && config.mode != GlassMode.SOLID
}

val LocalLiquid = staticCompositionLocalOf { LiquidEnv(LiquidConfig(), null, false) }

const val CARD_FROST_DP = 10f
const val SOLID_FROST_DP = 24f

/** Makes the small blurred copies (background thread). [radiiPx] are blur radii in screen px. */
fun buildBlurs(sharp: Bitmap, screenLongSidePx: Int, radiiPx: List<Float>): List<Pair<Float, ImageBitmap>> {
    val k = max(sharp.width, sharp.height).toFloat() / screenLongSidePx.coerceAtLeast(1)
    return radiiPx.map { it.roundToInt().toFloat() }.distinct().filter { it >= 3f }.map { r -> r to blurBitmap(sharp, r * k).asImageBitmap() }
}

/** Down-scale (each pixel then covers about half the radius) and two box passes: a cheap, smooth blur. */
private fun blurBitmap(src: Bitmap, radiusPx: Float): Bitmap {
    val factor = (radiusPx / 2f).coerceIn(1f, 32f)
    val tw = (src.width / factor).roundToInt().coerceAtLeast(2)
    val th = (src.height / factor).roundToInt().coerceAtLeast(2)
    var cur = src
    var w = src.width
    var h = src.height
    while (w / 2 >= tw && h / 2 >= 2) { // halve step by step, so the down-scale averages instead of skipping pixels
        w /= 2; h /= 2
        val next = Bitmap.createScaledBitmap(cur, w, h, true)
        if (cur !== src) cur.recycle()
        cur = next
    }
    if (w != tw || h != th) {
        val next = Bitmap.createScaledBitmap(cur, tw, th, true)
        if (cur !== src) cur.recycle()
        cur = next
    }
    val px = IntArray(tw * th)
    cur.getPixels(px, 0, tw, 0, 0, tw, th)
    if (cur !== src) cur.recycle()
    val tmp = IntArray(px.size)
    repeat(2) { boxBlur(px, tmp, tw, th) }
    return Bitmap.createBitmap(px, tw, th, Bitmap.Config.ARGB_8888)
}

private fun boxBlur(p: IntArray, tmp: IntArray, w: Int, h: Int) {
    for (pass in 0..1) {
        val src = if (pass == 0) p else tmp
        val dst = if (pass == 0) tmp else p
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0; var g = 0; var b = 0
            for (d in -1..1) {
                val xx = if (pass == 0) (x + d).coerceIn(0, w - 1) else x
                val yy = if (pass == 1) (y + d).coerceIn(0, h - 1) else y
                val c = src[yy * w + xx]
                r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            dst[y * w + x] = (0xFF shl 24) or ((r / 3) shl 16) or ((g / 3) shl 8) or (b / 3)
        }
    }
}

/** The launcher's own wallpaper, centre-cropped to the screen. Reports its size and place for the glass. */
@Composable
fun LiquidWallpaper(bitmap: ImageBitmap, backdrop: LiquidBackdrop, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { backdrop.screen = it.toSize() }
            .onGloballyPositioned { val p = it.positionOnScreen(); if ((p - backdrop.origin).getDistanceSquared() > 0.25f) backdrop.origin = p }
            .drawWithCache {
                val scale = max(size.width / bitmap.width, size.height / bitmap.height)
                val srcW = (size.width / scale).roundToInt().coerceIn(1, bitmap.width)
                val srcH = (size.height / scale).roundToInt().coerceIn(1, bitmap.height)
                val srcOffset = IntOffset((bitmap.width - srcW) / 2, (bitmap.height - srcH) / 2)
                val srcSize = IntSize(srcW, srcH)
                val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
                onDrawBehind { drawImage(bitmap, srcOffset = srcOffset, srcSize = srcSize, dstSize = dst, filterQuality = FilterQuality.Low) }
            },
    )
}

/** Corner radii (top-left, top-right, bottom-right, bottom-left) of a rectangle or rounded outline; null otherwise. */
private fun Outline.radii(): FloatArray? = when (this) {
    is Outline.Rectangle -> floatArrayOf(0f, 0f, 0f, 0f)
    is Outline.Rounded -> roundRect.let {
        floatArrayOf(it.topLeftCornerRadius.x, it.topRightCornerRadius.x, it.bottomRightCornerRadius.x, it.bottomLeftCornerRadius.x)
    }
    is Outline.Generic -> null
}

/** How each depth level reads. Ladder stays: page darkest → Card → Raised → Solid (popups) lightest and densest. */
private data class LevelLook(val tintScale: Float, val frostDp: Float, val refraction: Float, val dome: Boolean, val bump: Float)

private fun look(level: GlassLevel, cfg: LiquidConfig): LevelLook {
    val clear = cfg.mode == GlassMode.CLEAR
    return when (level) {
        GlassLevel.Card -> LevelLook(if (clear) 0.22f else 0.62f, if (clear) cfg.frost else max(cfg.frost, CARD_FROST_DP), cfg.refraction, dome = false, bump = 0.16f)
        GlassLevel.Raised -> LevelLook(if (clear) 0.45f else 0.82f, cfg.frost, cfg.refraction * 0.85f, dome = true, bump = 0.22f)
        GlassLevel.Solid -> LevelLook(if (clear) 0.82f else 0.93f, max(cfg.frost, SOLID_FROST_DP), cfg.refraction * 0.6f, dome = false, bump = 0.12f)
    }
}

/** Blur radii (dp) the backdrop prepares for [cfg]: the user's frost plus the card and popup levels. */
fun liquidBlurRadiiDp(cfg: LiquidConfig): List<Float> = listOf(cfg.frost, CARD_FROST_DP, SOLID_FROST_DP)

private class ScreenPos {
    var value: Offset by mutableStateOf(Offset.Zero)
}

/** The liquid version of [glass]. Called only when [LiquidEnv.active]. */
@Composable
internal fun Modifier.liquidGlass(shape: Shape, opacity: Float, level: GlassLevel, shadow: Boolean, env: LiquidEnv): Modifier {
    val t = LocalThemeTokens.current
    val backdrop = env.backdrop ?: return this
    val cfg = env.config
    val pos = remember { ScreenPos() }
    val lk = look(level, cfg)
    val base = when (level) {
        GlassLevel.Card -> t.glassTop
        GlassLevel.Raised -> t.raisedTop
        GlassLevel.Solid -> t.surfaceRaised
    }
    val tint = base.copy(alpha = (base.alpha * lk.tintScale).coerceIn(0f, 1f))
    val o = opacity.coerceIn(0f, 1f)
    val strength = (t.glassDepth * o * cfg.elevation).coerceIn(0f, 2f)
    val drawShadow = shadow && strength > 0f && level != GlassLevel.Raised
    return this
        .onGloballyPositioned { val p = it.positionOnScreen(); if ((p - pos.value).getDistanceSquared() > 0.25f) pos.value = p }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            val r = outline.radii() ?: (size.minDimension * 0.2f).let { floatArrayOf(it, it, it, it) }
            val bezel = if (lk.dome) minOf(cfg.bezel.dp.toPx(), size.minDimension / 2f) else cfg.bezel.dp.toPx()
            val bmp = backdrop.pick(lk.frostDp.dp.toPx())
            val sharp = backdrop.sharp
            val screen = backdrop.screen
            val bitmapShader = bmp?.let { BitmapShader(it.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            if (bitmapShader != null && Build.VERSION.SDK_INT >= 33) LiquidShader.linear(bitmapShader)
            val matrix = Matrix()
            val steps = listOf(2.dp.toPx() to 0.16f, 4.5.dp.toPx() to 0.09f, 8.dp.toPx() to 0.05f)
            val rimStroke = Stroke(width = 1.dp.toPx())
            val rimBrush = Brush.linearGradient(
                0f to t.edgeLight.copy(alpha = t.edgeLight.alpha * o), 0.4f to Color.Transparent,
                start = Offset.Zero, end = Offset(size.width, size.height),
            )
            val dp1 = 1.dp.toPx()
            onDrawBehind {
                if (drawShadow) {
                    clipPath(path, ClipOp.Difference) {
                        steps.forEach { (dy, a) -> translate(top = dy) { drawOutline(outline, t.shadow.copy(alpha = (a * strength).coerceAtMost(1f))) } }
                    }
                }
                if (bmp == null || sharp == null || bitmapShader == null || screen.width <= 0f) {
                    drawOutline(outline, tint.copy(alpha = max(tint.alpha, 0.85f)))
                    return@onDrawBehind
                }
                // Map this surface's own coordinates onto the centre-cropped wallpaper.
                val off = pos.value - backdrop.origin
                val crop = max(screen.width / sharp.width, screen.height / sharp.height)
                val k = crop * sharp.width / bmp.width
                val cropX = (screen.width - sharp.width * crop) / 2f
                val cropY = (screen.height - sharp.height * crop) / 2f
                matrix.setScale(k, k)
                matrix.postTranslate(cropX - off.x, cropY - off.y)
                bitmapShader.setLocalMatrix(matrix)
                if (Build.VERSION.SDK_INT >= 33) {
                    val brush = LiquidShader.prepare(size.width, size.height, r, bezel, lk.refraction, cfg.dispersion, tint, lk.bump, dp1, bitmapShader)
                    drawRect(brush, alpha = o)
                } else {
                    drawOutline(outline, ShaderBrush(bitmapShader), alpha = o)
                    drawOutline(outline, tint)
                    drawOutline(outline, rimBrush, style = rimStroke)
                }
            }
        }
}

@RequiresApi(33)
private object LiquidShader {
    /** One shader for the whole app; each draw sets its uniforms just before it is recorded. */
    private val shader by lazy { RuntimeShader(LIQUID_AGSL) }
    private val brush by lazy { ShaderBrush(shader) }

    fun linear(s: BitmapShader) { s.filterMode = BitmapShader.FILTER_MODE_LINEAR }

    fun prepare(w: Float, h: Float, r: FloatArray, bezel: Float, refraction: Float, dispersion: Float, tint: Color, bump: Float, dp: Float, backdrop: Shader): Brush {
        val s = shader
        s.setFloatUniform("size", w, h)
        s.setFloatUniform("radii", r[0], r[1], r[2], r[3])
        s.setFloatUniform("bezel", bezel.coerceAtLeast(1f))
        s.setFloatUniform("refraction", refraction)
        s.setFloatUniform("dispersion", dispersion)
        s.setFloatUniform("light", -0.55f, -0.85f)
        s.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        s.setFloatUniform("bump", bump)
        s.setFloatUniform("dp", dp)
        s.setInputShader("backdrop", backdrop)
        return brush
    }
}

/** One glass surface, in its own coordinates. [backdrop] is the wallpaper bitmap mapped to these coordinates. */
const val LIQUID_AGSL = """
uniform shader backdrop;
uniform float2 size;
uniform float4 radii;
uniform float bezel;
uniform float refraction;
uniform float dispersion;
uniform float2 light;
uniform float4 tint;
uniform float bump;
uniform float dp;

float sdRound(float2 p, float2 h, float4 r) {
    float rr = p.x > 0.0 ? (p.y > 0.0 ? r.z : r.y) : (p.y > 0.0 ? r.w : r.x);
    float2 q = abs(p) - h + rr;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rr;
}

half4 main(float2 xy) {
    float2 h = size * 0.5;
    float2 p = xy - h;
    float d = sdRound(p, h, radii);
    if (d > 1.0) { return half4(0.0); }

    float b = min(bezel, min(h.x, h.y));
    float t = clamp(-d / b, 0.0, 1.0);
    float k = (1.0 - t) * (1.0 - t);
    float2 n = float2(0.0, -1.0);
    float3 c;
    if (t < 1.0) {
        // Only the edge band needs the normal and three colour samples; the flat middle is a single sample.
        float e = 0.6;
        float2 g = float2(sdRound(p + float2(e, 0.0), h, radii) - sdRound(p - float2(e, 0.0), h, radii),
                          sdRound(p + float2(0.0, e), h, radii) - sdRound(p - float2(0.0, e), h, radii));
        n = normalize(g + float2(0.00001, 0.00001));
        float2 off = -n * refraction * k * b;
        c = float3(backdrop.eval(xy + off * (1.0 + dispersion)).r,
                   backdrop.eval(xy + off).g,
                   backdrop.eval(xy + off * (1.0 - dispersion)).b);
    } else {
        c = backdrop.eval(xy).rgb;
    }
    float lum = dot(c, float3(0.2126, 0.7152, 0.0722));
    c = mix(float3(lum), c, 1.35) * 1.05;
    c = mix(c, tint.rgb, tint.a);

    if (t < 1.0) {
        float s = min((1.0 - t) / max(sqrt(1.0 - k), 0.08), 4.0);
        float3 N = normalize(float3(n * s * 0.5, 1.0));
        float3 L = normalize(float3(light, 0.9));
        c += (dot(N, L) - L.z) * bump;
        float2 l2 = normalize(light);
        float rim = 1.0 - smoothstep(0.0, 1.4 * dp, -d);
        c += rim * (pow(max(dot(n, l2), 0.0), 2.5) * 0.55 + pow(max(dot(n, -l2), 0.0), 3.0) * 0.18);
    }

    float a = 1.0 - smoothstep(-0.5, 0.5, d);
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
}
"""
