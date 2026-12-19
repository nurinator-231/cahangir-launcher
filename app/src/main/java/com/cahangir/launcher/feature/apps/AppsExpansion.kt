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
        exitUp = false
        this.fromPanel = fromPanel && panelBounds != null
        origin = if (this.fromPanel) panelBounds else null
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
     * True while Applications leaves upwards: the finger swiped *up* to go home, so the surface follows it up and out
     * of the top instead of sinking down (a swipe down still sinks it back to where it came from).
     */
    var exitUp: Boolean = false
        private set

    /** Starts a finger-driven collapse in Applications; [upward] = the finger moves up (the surface leaves through the top). */
    fun beginClosing(upward: Boolean = false) {
        exitUp = upward
        tracking = true
    }

    /** Follows the finger: [value] is the fraction of the gesture distance (0 = home, 1 = open). */
    suspend fun track(value: Float) {
        if (tracking) progress.snapTo(value.coerceIn(0f, 1f))
    }

    /** Whether a released gesture opens. Velocity in px/s (negative = upwards). */
    fun shouldOpen(velocityY: Float): Boolean = SwipeRelease.opens(progress.value, velocityY)

    /** Closes with no animation (back from an app: All apps was never on screen, so nothing should move). */
    suspend fun closeNow() {
        tracking = false
        exitUp = false
        progress.snapTo(0f)
    }

    suspend fun animateTo(open: Boolean) {
        val target = if (open) 1f else 0f
        if (tracking) {
            // Released mid-gesture: continue from the finger's position at a natural speed.
            tracking = false
            progress.animateTo(target, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
        } else {
            // Back, the Home key or a launch: no finger to follow, so the surface sinks back the usual way.
            exitUp = false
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

/** Clips the full-screen Applications surface to the growing rectangle. */
fun Modifier.expandingReveal(expansion: AppsExpansion, startRadiusPx: Float): Modifier = graphicsLayer {
    val t = expansion.progress.value
    if (expansion.origin == null || expansion.exitUp) {
        // Swipe (as on One UI): the full-screen surface fades in over the dimmed wallpaper and rises slightly into place.
        // Closing with an upward swipe sends it on upwards (it follows the finger out), never back down.
        clip = false
        alpha = t
        translationY = if (expansion.exitUp) -(1f - t) * size.height * EXIT_UP_FRACTION else (1f - t) * size.height * SLIDE_FRACTION
        if (expansion.exitUp) { val s = 1f - (1f - t) * 0.04f; scaleX = s; scaleY = s }
        return@graphicsLayer
    }
    val full = Rect(0f, 0f, size.width, size.height)
    val from = expansion.origin ?: Rect(size.width * 0.2f, size.height * 0.82f, size.width * 0.8f, size.height * 0.96f)
    clip = true
    shape = RevealShape(lerp(from, full, t), lerp(startRadiusPx, 0f, t))
}

/** Fades content in during the second part of the reveal, so the surface leads and content follows. */
fun Modifier.revealContent(expansion: AppsExpansion): Modifier = graphicsLayer {
    val start = if (expansion.origin == null || expansion.exitUp) 0.2f else 0.5f
    alpha = ((expansion.progress.value - start) / (1f - start)).coerceIn(0f, 1f)
}

/** How far below its place the swiped-in Applications surface starts (fraction of the screen height). */
private const val SLIDE_FRACTION = 0.08f

/** How far above its place an Applications surface swiped up to home ends (fraction of the screen height). */
private const val EXIT_UP_FRACTION = 0.14f

/** Applied to the panel on home: it hands its place over to the expanding surface. */
fun Modifier.panelHandOff(expansion: AppsExpansion): Modifier = graphicsLayer {
    alpha = if (expansion.fromPanel) 1f - expansion.progress.value else 1f
}

private data class RevealShape(val rect: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius)))
}
