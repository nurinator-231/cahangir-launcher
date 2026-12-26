package com.cahangir.launcher.designsystem

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * How high a glass surface sits, back to front and dark to light: [Card] on the wallpaper or a page, [Raised] keys and
 * tiles one step lighter, [Solid] popups, menus and sheets the lightest (the top layer).
 */
enum class GlassLevel { Card, Raised, Solid }

/**
 * The Cahangir glass material: a 3D-looking slab drawn in five cheap layers, without blur or a 3D engine.
 *
 *  1. contact shadow: stepped, offset copies of the outline drawn only *outside* the shape, so a
 *     translucent surface never shows a muddy shadow through itself;
 *  2. body: vertical gradient, lighter where the light hits (top);
 *  3. specular sheen: a diagonal reflection from a top-left light source;
 *  4. inner glow along the top edge;
 *  5. bevelled rim: light top edge fading into a dark lower rim (the slab's thickness).
 *
 * Brushes and paths are built in `drawWithCache`, so a recomposition or a size change rebuilds them
 * once; ordinary frames only replay the draw calls. Apply it *before* `clip(shape)` so the contact
 * shadow can fall outside the bounds.
 */
@Composable
fun Modifier.glass(shape: Shape, opacity: Float = 1f, level: GlassLevel = GlassLevel.Card, shadow: Boolean = true): Modifier {
    // Cahangir Liquid (LiquidGlass.kt) when the launcher draws its own wallpaper on Android 12+; else the 3D slab below.
    if (LocalThemeTokens.current.flat) return flatSurface(shape, opacity, level)
    val liquid = LocalLiquid.current
    return if (liquid.active) liquidGlass(shape, opacity, level, shadow, liquid) else slabGlass(shape, opacity, level, shadow)
}

/** A sheet or panel with cards of its own on it. In the one-line look it is the darker ground those cards stand on. */
@Composable
fun Modifier.sheetGlass(shape: Shape): Modifier {
    val t = LocalThemeTokens.current
    return if (t.flat) background(t.overlayTop.copy(alpha = 1f), shape).border(1.dp, t.hairline, shape) else glass(shape, level = GlassLevel.Solid)
}

/** The one-line look: a plain fill, lighter the higher the surface sits. Windows get a hairline so they part from black. */
@Composable
private fun Modifier.flatSurface(shape: Shape, opacity: Float, level: GlassLevel): Modifier {
    val t = LocalThemeTokens.current
    val fill = when (level) { GlassLevel.Card -> t.glassTop; GlassLevel.Raised -> t.raisedTop; GlassLevel.Solid -> t.surfaceRaised }
    val color = fill.copy(alpha = (fill.alpha * opacity).coerceIn(0f, 1f))
    val edge = if (level == GlassLevel.Solid) t.hairline else null
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = Stroke(1.dp.toPx())
        onDrawBehind {
            drawOutline(outline, color)
            if (edge != null) drawOutline(outline, edge, style = stroke)
        }
    }
}

/** The original 3D slab: Solid mode, Android 10-11, live wallpapers, or no launcher wallpaper picked. */
@Composable
private fun Modifier.slabGlass(shape: Shape, opacity: Float, level: GlassLevel, shadow: Boolean): Modifier {
    val t = LocalThemeTokens.current
    val depth = t.glassDepth
    val top = when (level) { GlassLevel.Card -> t.glassTop; GlassLevel.Raised -> t.raisedTop; GlassLevel.Solid -> t.surfaceRaised }
    val bottom = when (level) { GlassLevel.Card -> t.glassBottom; GlassLevel.Raised -> t.raisedBottom; GlassLevel.Solid -> t.surfaceRaisedBottom }
    val o = opacity.coerceIn(0f, 1.4f)
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val fill = Brush.verticalGradient(listOf(top.copy(alpha = (top.alpha * o).coerceAtMost(1f)), bottom.copy(alpha = (bottom.alpha * o).coerceAtMost(1f))))
        val strength = (depth * o.coerceAtMost(1f)).coerceIn(0f, 1.5f)
        val sheen = Brush.linearGradient(
            0f to t.sheen.copy(alpha = (t.sheen.alpha * strength).coerceAtMost(1f)),
            0.38f to t.sheen.copy(alpha = t.sheen.alpha * strength * 0.25f),
            0.62f to Color.Transparent,
            start = Offset.Zero,
            end = Offset(size.width, size.height * 1.4f),
        )
        val glowStop = (16.dp.toPx() / size.height.coerceAtLeast(1f)).coerceIn(0.05f, 0.9f)
        val glow = Brush.verticalGradient(
            0f to t.sheen.copy(alpha = (t.sheen.alpha * 0.8f * strength).coerceAtMost(1f)),
            glowStop to Color.Transparent,
        )
        val rim = Brush.verticalGradient(
            0f to t.edgeLight.copy(alpha = (t.edgeLight.alpha * (0.6f + 0.4f * strength) * o.coerceAtMost(1f)).coerceAtMost(1f)),
            0.35f to t.hairline.copy(alpha = t.hairline.alpha * o.coerceAtMost(1f)),
            0.7f to t.hairline.copy(alpha = t.hairline.alpha * 0.4f * o.coerceAtMost(1f)),
            1f to t.rimShadow.copy(alpha = t.rimShadow.alpha * strength),
        )
        val stroke = Stroke(width = 1.dp.toPx())
        val steps = listOf(2.dp.toPx() to 0.16f, 4.5.dp.toPx() to 0.09f, 8.dp.toPx() to 0.05f)
        val drawShadow = shadow && strength > 0f && level != GlassLevel.Raised
        onDrawBehind {
            if (drawShadow) {
                clipPath(path, ClipOp.Difference) {
                    steps.forEach { (dy, a) -> translate(top = dy) { drawOutline(outline, t.shadow.copy(alpha = a * strength)) } }
                }
            }
            drawOutline(outline, fill)
            if (strength > 0f) {
                drawOutline(outline, sheen)
                drawOutline(outline, glow)
            }
            drawOutline(outline, rim, style = stroke)
        }
    }
}

/** Pressed surfaces sink slightly: a one-shot 140 ms scale, applied in the draw phase only. */
@Composable
fun Modifier.pressDepth(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    // Pressed: the surface sinks quickly (stiff spring); released: it comes back with a small, soft overshoot.
    val depth by animateFloatAsState(if (pressed) 1f else 0f, if (pressed) Motion.pressSpring() else Motion.releaseSpring(), label = "press")
    return graphicsLayer {
        val s = 1f - 0.035f * depth
        scaleX = s; scaleY = s
        translationY = depth * 1.5.dp.toPx()
    }
}
