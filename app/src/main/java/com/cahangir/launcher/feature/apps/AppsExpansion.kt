package com.cahangir.launcher.feature.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.cahangir.launcher.designsystem.Motion

/**
 * Drives the "panel expands into Applications" transition.
 *
 * The Applications screen is laid out full screen from the first frame and is *revealed* by a
 * rounded clip that grows from the panel's bounds to the whole window, while the panel itself
 * fades out underneath. Only draw-phase state is animated (the clip and alpha are read inside
 * `graphicsLayer`), so the transition causes no per-frame recomposition or relayout.
 */
@Stable
class AppsExpansion {
    val progress = Animatable(0f)

    /** Last laid-out bounds of the home Applications Panel surface, in window coordinates. */
    var panelBounds: Rect? = null

    /** Where the current expansion started; null = from the bottom of the screen. */
    var origin: Rect? = null
        private set

    /** True when the current expansion started from the panel (the panel then fades out). */
    var fromPanel: Boolean = false
        private set

    /** Whether the Applications screen needs to be composed at all. */
    val isVisible by derivedStateOf { progress.value > 0f || progress.isRunning }

    fun prepare(fromPanel: Boolean) {
        this.fromPanel = fromPanel && panelBounds != null
        origin = if (this.fromPanel) panelBounds else null
    }

    suspend fun animateTo(open: Boolean) {
        progress.animateTo(if (open) 1f else 0f, tween(Motion.EXPAND, easing = Motion.Emphasized))
    }
}

/** Clips the full-screen Applications surface to the growing rectangle. */
fun Modifier.expandingReveal(expansion: AppsExpansion, startRadiusPx: Float): Modifier = graphicsLayer {
    val t = expansion.progress.value
    val full = Rect(0f, 0f, size.width, size.height)
    val from = expansion.origin ?: Rect(size.width * 0.2f, size.height * 0.82f, size.width * 0.8f, size.height * 0.96f)
    clip = true
    shape = RevealShape(lerp(from, full, t), lerp(startRadiusPx, 0f, t))
}

/** Fades content in during the second part of the reveal, so the surface leads and content follows. */
fun Modifier.revealContent(expansion: AppsExpansion): Modifier = graphicsLayer {
    alpha = ((expansion.progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
}

/** Applied to the panel on home: it hands its place over to the expanding surface. */
fun Modifier.panelHandOff(expansion: AppsExpansion): Modifier = graphicsLayer {
    alpha = if (expansion.fromPanel) 1f - expansion.progress.value else 1f
}

private data class RevealShape(val rect: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius)))
}
