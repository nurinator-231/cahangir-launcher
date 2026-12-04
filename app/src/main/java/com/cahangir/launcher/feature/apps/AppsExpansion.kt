package com.cahangir.launcher.feature.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.TransformOrigin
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

    /** The panel the current expansion grows out of; null = the depth transition (no panel on home). */
    var origin: Rect? = null
        private set

    /** True when the current expansion started from the panel (the panel then fades out). */
    var fromPanel: Boolean = false
        private set

    /**
     * Which side Applications sits on while it is not shown, for the depth transition: +1 = below (it rises in from
     * below and leaves downward, Home then settles in from above), -1 = above (Applications was pushed up and away,
     * Home rises in from below). Set from the finger's direction, so the motion always matches the gesture.
     */
    var travel: Float = 1f
        private set

    /** Whether the Applications screen needs to be composed at all. */
    val isVisible by derivedStateOf { progress.value > 0f || progress.isRunning }

    fun prepare(fromPanel: Boolean) {
        this.fromPanel = fromPanel && panelBounds != null
        origin = if (this.fromPanel) panelBounds else null
        travel = 1f
    }

    /** True while a finger drives [progress] or the release is settling (the next animateTo then springs). */
    var tracking: Boolean = false
        private set

    /** Starts a finger-driven expansion (swipe up on home). */
    fun beginTracking(fromPanel: Boolean) {
        prepare(fromPanel)
        tracking = true
    }

    /**
     * Starts a finger-driven collapse from Applications. [fingerDown] = the gesture started downward. Applications
     * shrinks back into the panel when one is on home (else the depth transition), and on the way it swings in the
     * finger's direction, so a swipe down and a swipe up look different and both follow the finger.
     */
    fun beginClosing(fingerDown: Boolean) {
        val panel = panelBounds
        fromPanel = panel != null
        origin = panel
        travel = if (fingerDown) 1f else -1f
        tracking = true
    }

    /** Follows the finger: [value] is the fraction of the gesture distance (0 = home, 1 = open). */
    suspend fun track(value: Float) {
        if (tracking) progress.snapTo(value.coerceIn(0f, 1f))
    }

    /** Whether a released gesture opens. Velocity in px/s (negative = upwards). */
    fun shouldOpen(velocityY: Float): Boolean = SwipeRelease.opens(progress.value, velocityY)

    suspend fun animateTo(open: Boolean) {
        val target = if (open) 1f else 0f
        if (tracking) {
            // Released mid-gesture: continue from the finger's position at a natural speed.
            tracking = false
            progress.animateTo(target, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
        } else {
            progress.animateTo(target, tween(Motion.EXPAND, easing = Motion.Emphasized))
        }
    }
}

/** Release rule for the swipe-up gesture (pure, unit-tested). */
object SwipeRelease {
    /** Fling speed that decides on its own, in px/s. */
    const val FLING = 1200f
    /** Without a fling, the gesture opens past this fraction. */
    const val HALFWAY = 0.4f

    fun opens(progress: Float, velocityY: Float): Boolean = when {
        velocityY <= -FLING -> true
        velocityY >= FLING -> false
        else -> progress >= HALFWAY
    }
}

/**
 * The Applications *surface* (its dimmed background). Depth transition: it only fades in, like One UI dimming the
 * wallpaper; the grid itself moves in [revealContent]. From the panel: a rounded clip grows from the panel's bounds.
 */
fun Modifier.expandingReveal(expansion: AppsExpansion, startRadiusPx: Float): Modifier = graphicsLayer {
    val t = expansion.progress.value
    val from = expansion.origin
    if (from == null) {
        clip = false
        alpha = DepthMotion.dim(t)
        return@graphicsLayer
    }
    clip = true
    val dy = PanelZoom.swing(t, expansion.travel) * size.height
    shape = RevealShape(lerp(from, Rect(0f, 0f, size.width, size.height), t).translate(0f, dy), lerp(startRadiusPx, 0f, t))
}

/** The Applications *content* (header, grid, search): depth motion, or a late fade-in inside the panel reveal. */
fun Modifier.revealContent(expansion: AppsExpansion): Modifier = graphicsLayer {
    val t = expansion.progress.value
    val from = expansion.origin
    if (from != null) {
        // The grid grows out of the panel: scaled to the panel's width around the panel's centre, then to full size.
        val s = PanelZoom.contentScale(t, from.width / size.width)
        alpha = PanelZoom.contentAlpha(t)
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(
            (from.center.x / size.width).coerceIn(0f, 1f),
            (from.center.y / size.height).coerceIn(0f, 1f),
        )
        translationY = PanelZoom.swing(t, expansion.travel) * size.height
        return@graphicsLayer
    }
    val m = DepthMotion.apps(t, expansion.travel)
    alpha = m.alpha
    scaleX = m.scale
    scaleY = m.scale
    translationY = m.offset * size.height
}

/** Home *content* under the Applications transition (the wallpaper itself never moves). */
fun Modifier.homeDepth(expansion: AppsExpansion, cover: () -> Float): Modifier = graphicsLayer {
    val t = expansion.progress.value
    if (expansion.origin != null) {
        // The panel grows out of home: the rest of home recedes slightly (no sideways motion) and fades.
        val s = 1f - (1f - DepthMotion.HOME_SCALE_TO) * t
        scaleX = s
        scaleY = s
        alpha = minOf(1f - PanelZoom.homeFade(t), 1f - cover())
        return@graphicsLayer
    }
    val m = DepthMotion.home(t, expansion.travel)
    alpha = minOf(m.alpha, 1f - cover())
    scaleX = m.scale
    scaleY = m.scale
    translationY = m.offset * size.height
}

/**
 * The Apps Panel growing into Applications (pure, unit-tested): the user's own design: "the apps part of home grows
 * into All apps". [t] = 0 panel … 1 full screen.
 */
object PanelZoom {
    /** Largest mid-gesture swing in the finger's direction, as a fraction of the screen height. */
    const val SWING = 0.05f

    /** Content scale: the panel's width fraction at the start, full size at the end, decelerating. */
    fun contentScale(t: Float, startFraction: Float): Float {
        val p = t.coerceIn(0f, 1f)
        val s0 = startFraction.coerceIn(0.2f, 1f)
        val e = 1f - (1f - p) * (1f - p)
        return s0 + (1f - s0) * e
    }

    /** The grid appears after the surface has started to grow, so the panel's own icons hand over smoothly. */
    fun contentAlpha(t: Float): Float = ((t.coerceIn(0f, 1f) - 0.2f) / 0.6f).coerceIn(0f, 1f)

    /** Home fades as the panel takes over the screen. */
    fun homeFade(t: Float): Float = (t.coerceIn(0f, 1f) / 0.6f).coerceIn(0f, 1f)

    /** Offset in the finger's direction: zero at both ends (the panel never moves), largest half way. */
    fun swing(t: Float, travel: Float): Float {
        val p = t.coerceIn(0f, 1f)
        return travel * SWING * 4f * p * (1f - p) + 0f // + 0f: never -0.0
    }
}

/** One layer's pose: scale around its centre, vertical offset as a fraction of its height, opacity. */
data class LayerPose(val scale: Float, val offset: Float, val alpha: Float)

/**
 * The One UI-style depth transition between Home and Applications (pure, unit-tested), measured on the S25's One UI Home
 * with the finger held mid-gesture (2026-12-01):
 * - Home recedes: it moves with the finger, shrinks a little and is gone by about half way.
 * - Applications comes forward from the side the finger came from: slightly smaller and offset, growing and settling
 *   into place, fading in during the second part, so the two grids never overlap at full strength.
 * - The background dims linearly with the progress.
 * [t] = 0 home … 1 Applications; [travel] = +1: Applications is below (swipe up opens it / swipe down closes it),
 * -1: above (swipe up closes it). Home always moves the opposite way to Applications.
 */
object DepthMotion {
    const val APPS_SCALE_FROM = 0.92f
    const val HOME_SCALE_TO = 0.92f
    /** Fractions of the screen height. */
    const val APPS_OFFSET = 0.10f
    const val HOME_OFFSET = 0.06f
    /** Home is fully gone at this progress; Applications starts to appear at [APPS_FADE_START]. */
    const val HOME_FADE_END = 0.55f
    const val APPS_FADE_START = 0.25f

    fun apps(t: Float, travel: Float): LayerPose {
        val p = t.coerceIn(0f, 1f)
        val rest = 1f - p
        return LayerPose(
            scale = APPS_SCALE_FROM + (1f - APPS_SCALE_FROM) * decel(p),
            offset = travel * APPS_OFFSET * rest * rest + 0f, // + 0f: never -0.0 at rest
            alpha = smooth((p - APPS_FADE_START) / (1f - APPS_FADE_START)),
        )
    }

    fun home(t: Float, travel: Float): LayerPose {
        val p = t.coerceIn(0f, 1f)
        return LayerPose(
            scale = 1f - (1f - HOME_SCALE_TO) * p,
            offset = -travel * HOME_OFFSET * p + 0f,
            alpha = 1f - smooth(p / HOME_FADE_END),
        )
    }

    /** Background dim of the Applications surface. */
    fun dim(t: Float): Float = t.coerceIn(0f, 1f)

    private fun smooth(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
    private fun decel(x: Float): Float = 1f - (1f - x) * (1f - x)
}

/** Applied to the panel on home: it hands its place over to the expanding surface. */
fun Modifier.panelHandOff(expansion: AppsExpansion): Modifier = graphicsLayer {
    alpha = if (expansion.fromPanel) 1f - expansion.progress.value else 1f
}

private data class RevealShape(val rect: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius)))
}
