package com.cahangir.launcher.ui

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The app grows out of its icon, drawn by the launcher itself.
 *
 * One UI Home plays this with a system-only animation (a "remote" app transition, which needs a permission Android
 * gives only to the phone's own launcher). One UI 8 also ignored the public ActivityOptions animations (clip reveal and
 * custom window animations, S25, 2026-12-19): apps opened from the middle of the screen. So the launcher draws it in
 * its own window: a rounded card in the colour of a starting app (dark in dark mode) with the app's icon grows from
 * the icon to the full screen, and the app is asked to open while the card grows ([LAUNCH_AT]), so its window
 * appears over a card that already fills the screen. The card is removed the moment the launcher is hidden, so a
 * return home never shows it.
 */
@Stable
class LaunchCard {
    internal var hostView: View? = null
    internal var scope: CoroutineScope? = null
    internal var opening by mutableStateOf<Opening?>(null)
    internal val progress = Animatable(0f)
    private var job: Job? = null
    /** True from the moment the app was asked to open until the card is gone (or the launcher was hidden). */
    private var launched = false

    internal class Opening(val from: Rect, val icon: ImageBitmap?)

    /** The last app opened through the card, so coming back can shrink the card into its icon again. */
    private class Last(val place: LayoutCoordinates, val icon: ImageBitmap?, val at: Long)
    private var last: Last? = null

    /**
     * Grows the card from the icon at [place] (any window: the folder sheet is a dialog of its own); calls [launch]
     * on the way. The icon's rectangle is taken now, so the caller may close its dialog right after.
     */
    fun open(place: LayoutCoordinates, icon: ImageBitmap?, launch: () -> Unit) {
        val from = rectInHost(place) ?: run { launch(); return }
        last = Last(place, icon, android.os.SystemClock.uptimeMillis())
        open(from, icon, launch)
    }

    /** [place]'s rectangle in the launcher window, through screen coordinates. */
    private fun rectInHost(place: LayoutCoordinates): Rect? {
        val host = hostView ?: return null
        if (!place.isAttached) return null
        val onScreen = runCatching { place.positionOnScreen() }.getOrNull() ?: return null
        val hostOnScreen = IntArray(2).also(host::getLocationOnScreen)
        val left = onScreen.x - hostOnScreen[0]
        val top = onScreen.y - hostOnScreen[1]
        return Rect(left, top, left + place.size.width, top + place.size.height)
    }

    /**
     * Back home after an app opened through the card: the card starts full screen and shrinks into the app's icon,
     * as One UI does when an app closes. Only within [RETURN_WINDOW_MS] of the launch, and only if that icon is still
     * on screen (an icon in All apps or in a folder sheet is gone by then, so nothing plays).
     */
    fun returned() {
        val l = last ?: return
        last = null
        if (android.os.SystemClock.uptimeMillis() - l.at > RETURN_WINDOW_MS) return
        val to = rectInHost(l.place) ?: return
        val s = scope ?: return
        job?.cancel()
        job = s.launch {
            opening = Opening(to, l.icon)
            progress.snapTo(1f)
            progress.animateTo(0f, tween(RETURN_MS, easing = FastOutSlowInEasing))
            opening = null
        }
    }

    /** Grows the card from [from] (the icon, in the launcher window's coordinates); calls [launch] on the way. */
    private fun open(from: Rect, icon: ImageBitmap?, launch: () -> Unit) {
        val s = scope ?: run { launch(); return }
        job?.cancel()
        job = s.launch {
            opening = Opening(from, icon)
            progress.snapTo(0f)
            launched = false
            progress.animateTo(1f, tween(DURATION_MS, easing = FastOutSlowInEasing)) {
                if (!launched && value >= LAUNCH_AT) { launched = true; launch() }
            }
            if (!launched) { launched = true; launch() } // animations off (scale 0): the animation ended at once
            // Normally the launcher is hidden long before this (the app is on screen) and [reset] removed the card.
            // If the app could not open, take the card away again.
            delay(SAFETY_MS)
            progress.animateTo(0f, tween(DURATION_MS))
            opening = null
            launched = false
        }
    }

    /**
     * The launcher is in front again while the card was still opening: the user went home before the app showed its
     * first frame (a quick swipe right after the tap). The launcher was only paused, never hidden, so [reset] did not
     * run, and the card used to keep growing and sit over home for [SAFETY_MS] (bug, S25, 2026-12-19: "the logo stays
     * in the middle, then the app closes by itself"). Shrink it back into the icon from where it is now.
     */
    fun resumedWhileOpening() {
        if (!launched || opening == null) return
        val s = scope ?: return
        launched = false
        last = null
        job?.cancel()
        job = s.launch {
            progress.animateTo(0f, tween(RETURN_MS, easing = FastOutSlowInEasing))
            opening = null
        }
    }

    /** At once, without animation: the launcher went to the background. */
    fun reset() {
        launched = false
        job?.cancel()
        job = null
        opening = null
        scope?.launch { progress.snapTo(0f) }
    }

    companion object {
        /** About One UI's speed: the card fills the screen in a quarter of a second. */
        const val DURATION_MS = 240
        /** Open the app here: its first window takes ~60–150 ms to appear, so it lands as the card is full. */
        const val LAUNCH_AT = 0.35f
        private const val SAFETY_MS = 1_500L
        private const val RETURN_MS = 300
        private const val RETURN_WINDOW_MS = 5 * 60_000L
    }
}

val LocalLaunchCard = staticCompositionLocalOf<LaunchCard?> { null }

@Composable
fun rememberLaunchCard(): LaunchCard {
    val card = remember { LaunchCard() }
    card.scope = rememberCoroutineScope()
    card.hostView = LocalView.current
    LifecycleStartEffect(card) {
        card.returned()
        onStopOrDispose { card.reset() }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(card) {
        card.resumedWhileOpening()
        onPauseOrDispose { }
    }
    return card
}

/** Draws the growing card; takes no touches. Put it above everything else in the launcher window. */
@Composable
fun LaunchCardOverlay(card: LaunchCard) {
    val opening = card.opening ?: return
    val dark = isSystemInDarkTheme()
    val fill = if (dark) Color(0xFF111316) else Color(0xFFF7F7F9)
    val iconCorner = with(androidx.compose.ui.platform.LocalDensity.current) { 18.dp.toPx() }
    val screenCorner = with(androidx.compose.ui.platform.LocalDensity.current) { 30.dp.toPx() }
    Box(
        Modifier.fillMaxSize().drawBehind {
            val t = card.progress.value
            if (t <= 0f) return@drawBehind
            drawCard(opening, t, fill, lerp(iconCorner, screenCorner, t))
        },
    )
}

private fun DrawScope.drawCard(o: LaunchCard.Opening, t: Float, fill: Color, corner: Float) {
    val from = o.from
    val left = lerp(from.left, 0f, t)
    val top = lerp(from.top, 0f, t)
    val right = lerp(from.right, size.width, t)
    val bottom = lerp(from.bottom, size.height, t)
    // The card itself: the icon's own colours fade into the starting app's background as it grows.
    drawRoundRect(fill, Offset(left, top), Size(right - left, bottom - top), CornerRadius(corner, corner), alpha = (t * 3f).coerceAtMost(1f))
    val icon = o.icon ?: return
    // The icon rides in the middle of the card, slightly larger at the end, as on a starting app's splash screen.
    val iconSize = lerp(from.width, from.width * 1.35f, t)
    val cx = (left + right) / 2f
    val cy = (top + bottom) / 2f
    drawImage(
        icon,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(icon.width, icon.height),
        dstOffset = IntOffset((cx - iconSize / 2f).roundToInt(), (cy - iconSize / 2f).roundToInt()),
        dstSize = IntSize(iconSize.roundToInt(), iconSize.roundToInt()),
    )
}
