package com.cahangir.launcher.designsystem

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.config.GlassMode
import com.cahangir.launcher.core.config.LiquidConfig
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Cahangir Liquid: glass that bends what is behind it.
 *
 * The launcher can only bend pixels it owns, so the glass reads the launcher's own wallpaper (a picture the user picks,
 * drawn by [LiquidWallpaper] and recorded once into a GraphicsLayer). Every glass surface draws that layer, shifted by
 * its own position on screen, into a private layer whose RenderEffect is: blur (frost) → [LIQUID_AGSL] (bending, colour
 * split, 3D bevel, one light from the top left). Text and icons are drawn after it, outside the effect.
 *
 * Android 13+: full liquid glass. Android 12: frosted glass (blur, no bending). Android 10-11, Solid mode, a live
 * wallpaper or no picture: the original 3D slab from Glass.kt. The look is ours, not iOS: dark Midnight tint from the
 * theme, the edge light starts at the top-left corner and fades out (no white ring all round), B612 type.
 */

/** Holds the recorded wallpaper layer and where it sits on screen. */
@Stable
class LiquidBackdrop {
    var layer: GraphicsLayer? by mutableStateOf(null)
    var screenOrigin: Offset by mutableStateOf(Offset.Zero)
    /** Bumped after each new recording, so every glass surface redraws with it. */
    var version: Int by mutableIntStateOf(0)
}

@Immutable
data class LiquidEnv(val config: LiquidConfig, val backdrop: LiquidBackdrop?, val hasPicture: Boolean) {
    /** Whether glass bends the backdrop now (false = the original solid 3D slab). */
    val active: Boolean
        get() = backdrop != null && hasPicture && config.mode != GlassMode.SOLID && Build.VERSION.SDK_INT >= 31
}

val LocalLiquid = staticCompositionLocalOf { LiquidEnv(LiquidConfig(), null, false) }

/** The launcher's own wallpaper, centre-cropped to the screen and recorded for the glass to read. */
@Composable
fun LiquidWallpaper(bitmap: ImageBitmap, backdrop: LiquidBackdrop, modifier: Modifier = Modifier) {
    val layer = rememberGraphicsLayer()
    DisposableEffect(layer, backdrop) {
        backdrop.layer = layer
        onDispose { if (backdrop.layer === layer) backdrop.layer = null }
    }
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { backdrop.screenOrigin = it.positionOnScreen() }
            .drawBehind {
                val scale = max(size.width / bitmap.width, size.height / bitmap.height)
                val srcW = (size.width / scale).roundToInt().coerceIn(1, bitmap.width)
                val srcH = (size.height / scale).roundToInt().coerceIn(1, bitmap.height)
                layer.record {
                    drawImage(
                        bitmap,
                        srcOffset = IntOffset((bitmap.width - srcW) / 2, (bitmap.height - srcH) / 2),
                        srcSize = IntSize(srcW, srcH),
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                drawLayer(layer)
                backdrop.version++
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

/** How each depth level reads in liquid glass. Ladder stays: page darkest → Card → Raised → Solid (popups) lightest. */
private data class LevelLook(val tintScale: Float, val frostDp: Float, val refraction: Float, val dome: Boolean, val bump: Float)

private fun look(level: GlassLevel, cfg: LiquidConfig): LevelLook {
    val clear = cfg.mode == GlassMode.CLEAR
    return when (level) {
        // Panels, dock, cards on the wallpaper: readable tint, a little more frost than the keys.
        GlassLevel.Card -> LevelLook(if (clear) 0.22f else 0.62f, if (clear) max(cfg.frost, 2f) else max(cfg.frost, 10f), cfg.refraction, dome = false, bump = 0.16f)
        // Keys and tiles: one step lighter, the edge bends like a dome.
        GlassLevel.Raised -> LevelLook(if (clear) 0.45f else 0.82f, cfg.frost, cfg.refraction * 0.85f, dome = true, bump = 0.22f)
        // Popups, menus, sheets, dialogs: the lightest and densest layer, so nothing under it reads through.
        GlassLevel.Solid -> LevelLook(if (clear) 0.82f else 0.93f, max(cfg.frost, 24f), cfg.refraction * 0.6f, dome = false, bump = 0.12f)
    }
}

/** The liquid version of [glass]. Called only when [LiquidEnv.active]. */
@Composable
internal fun Modifier.liquidGlass(shape: Shape, opacity: Float, level: GlassLevel, shadow: Boolean, env: LiquidEnv): Modifier {
    val t = LocalThemeTokens.current
    val backdrop = env.backdrop ?: return this
    val cfg = env.config
    val layer = rememberGraphicsLayer()
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) LiquidShader.create() else null }
    val onScreen = remember { mutableStateOf(Offset.Zero) }
    val lk = look(level, cfg)
    val base = when (level) {
        GlassLevel.Card -> t.glassTop
        GlassLevel.Raised -> t.raisedTop
        GlassLevel.Solid -> t.surfaceRaised
    }
    val tint = base.copy(alpha = (base.alpha * lk.tintScale).coerceIn(0f, 1f))
    val o = opacity.coerceIn(0f, 1.4f)
    val strength = (t.glassDepth * o.coerceAtMost(1f) * cfg.elevation).coerceIn(0f, 2f)
    val drawShadow = shadow && strength > 0f && level != GlassLevel.Raised
    return this
        .onGloballyPositioned { onScreen.value = it.positionOnScreen() }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            val r = outline.radii() ?: (size.minDimension * 0.2f).let { floatArrayOf(it, it, it, it) }
            val bezel = if (lk.dome) minOf(cfg.bezel.dp.toPx(), size.minDimension / 2f) else cfg.bezel.dp.toPx()
            val blur = lk.frostDp.dp.toPx()
            if (shader != null && Build.VERSION.SDK_INT >= 33) {
                LiquidShader.set(shader, size.width, size.height, r, bezel, lk.refraction, cfg.dispersion, tint, lk.bump, 1.dp.toPx())
            }
            if (Build.VERSION.SDK_INT >= 31) layer.renderEffect = effect(shader, blur)?.asComposeRenderEffect()
            val steps = listOf(2.dp.toPx() to 0.16f, 4.5.dp.toPx() to 0.09f, 8.dp.toPx() to 0.05f)
            val rimStroke = Stroke(width = 1.dp.toPx())
            onDrawBehind {
                if (drawShadow) {
                    clipPath(path, ClipOp.Difference) {
                        steps.forEach { (dy, a) -> translate(top = dy) { drawOutline(outline, t.shadow.copy(alpha = (a * strength).coerceAtMost(1f))) } }
                    }
                }
                val wall = backdrop.layer
                @Suppress("UNUSED_VARIABLE") val v = backdrop.version // redraw when the wallpaper is recorded again
                val origin = onScreen.value - backdrop.screenOrigin
                if (wall != null) {
                    layer.alpha = o.coerceAtMost(1f)
                    layer.record {
                        clipPath(path) { translate(-origin.x, -origin.y) { drawLayer(wall) } }
                    }
                    drawLayer(layer)
                }
                if (shader == null || wall == null) {
                    // Android 12 (blur only) or no recording yet: tint and a quiet top-left edge light, no bending.
                    drawOutline(outline, tint)
                    drawOutline(outline, androidx.compose.ui.graphics.Brush.linearGradient(
                        0f to t.edgeLight.copy(alpha = t.edgeLight.alpha * o.coerceAtMost(1f)),
                        0.4f to Color.Transparent,
                        start = Offset.Zero, end = Offset(size.width, size.height),
                    ), style = rimStroke)
                }
            }
        }
}

@RequiresApi(31)
private fun effect(shader: RuntimeShader?, blurPx: Float): android.graphics.RenderEffect? {
    val blur = if (blurPx >= 0.5f) android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP) else null
    if (shader == null || Build.VERSION.SDK_INT < 33) return blur
    val bend = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
    // createChainEffect(outer, inner): the blur runs first, then the bending reads the blurred picture.
    return if (blur != null) android.graphics.RenderEffect.createChainEffect(bend, blur) else bend
}

@RequiresApi(33)
private object LiquidShader {
    fun create(): RuntimeShader = RuntimeShader(LIQUID_AGSL)

    fun set(s: RuntimeShader, w: Float, h: Float, r: FloatArray, bezel: Float, refraction: Float, dispersion: Float, tint: Color, bump: Float, dp: Float) {
        s.setFloatUniform("size", w, h)
        s.setFloatUniform("radii", r[0], r[1], r[2], r[3])
        s.setFloatUniform("bezel", bezel.coerceAtLeast(1f))
        s.setFloatUniform("refraction", refraction)
        s.setFloatUniform("dispersion", dispersion)
        s.setFloatUniform("light", -0.55f, -0.85f)
        s.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        s.setFloatUniform("bump", bump)
        s.setFloatUniform("dp", dp)
    }
}

/** One glass surface, in its own coordinates. [backdrop] is the (already blurred) picture behind it. */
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

    float e = 0.6;
    float2 g = float2(sdRound(p + float2(e, 0.0), h, radii) - sdRound(p - float2(e, 0.0), h, radii),
                      sdRound(p + float2(0.0, e), h, radii) - sdRound(p - float2(0.0, e), h, radii));
    float2 n = normalize(g + float2(0.00001, 0.00001));

    float b = min(bezel, min(h.x, h.y));
    float t = clamp(-d / b, 0.0, 1.0);
    float k = (1.0 - t) * (1.0 - t);
    float2 off = -n * refraction * k * b;

    float3 c = float3(backdrop.eval(xy + off * (1.0 + dispersion)).r,
                      backdrop.eval(xy + off).g,
                      backdrop.eval(xy + off * (1.0 - dispersion)).b);
    float lum = dot(c, float3(0.2126, 0.7152, 0.0722));
    c = mix(float3(lum), c, 1.35) * 1.05;
    c = mix(c, tint.rgb, tint.a);

    float s = min((1.0 - t) / max(sqrt(1.0 - k), 0.08), 4.0);
    float3 N = normalize(float3(n * s * 0.5, 1.0));
    float3 L = normalize(float3(light, 0.9));
    c += (dot(N, L) - L.z) * bump;

    float2 l2 = normalize(light);
    float rim = 1.0 - smoothstep(0.0, 1.4 * dp, -d);
    c += rim * (pow(max(dot(n, l2), 0.0), 2.5) * 0.55 + pow(max(dot(n, -l2), 0.0), 3.0) * 0.18);

    float a = 1.0 - smoothstep(-0.5, 0.5, d);
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
}
"""
