package com.cahangir.launcher.feature.flight.intro

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.RectF
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

/** Where the Flight panels are on screen, so the entry scene's particles can land on their edges. */
class IntroTargets {
    val rects = mutableStateMapOf<String, Rect>()
}

/** Set only while the entry scene may still need the panel positions; null everywhere else (tests, previews). */
val LocalIntroTargets = staticCompositionLocalOf<IntroTargets?> { null }

/** Reports this element's window bounds as an entry-scene particle target. No-op without [LocalIntroTargets]. */
@Composable
fun Modifier.introTarget(key: String): Modifier {
    val reg = LocalIntroTargets.current ?: return this
    return this.onGloballyPositioned { reg.rects[key] = it.boundsInWindow() }
}

/** Whether the entry scene should play at all: not with system animations off, not with TalkBack exploring. */
fun introAllowed(context: Context, animationsOff: Boolean): Boolean {
    if (animationsOff) return false
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    return am?.isTouchExplorationEnabled != true
}

/**
 * The entry scene as a full-screen layer over Flight Mode. [onBoot] fires when the panels should appear (the
 * particles have drawn their edges); [onDone] when the layer can be removed. Any failure calls both at once:
 * the scene must never keep Flight Mode hidden.
 */
@Composable
fun FlightIntroLayer(targets: IntroTargets, onBoot: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val navBottom = WindowInsets.navigationBars.getBottom(density) / density.density
    val main = remember { Handler(Looper.getMainLooper()) }
    val renderer = remember {
        IntroRenderer(
            context.assets,
            onBoot = { main.post { onBoot() } },
            onDone = { main.post { onDone() } },
            onError = { main.post { onBoot(); onDone() } },
        )
    }
    val origin = remember { mutableStateOf(Offset.Zero) }
    renderer.bottomInsetDp = navBottom

    LaunchedEffect(renderer) {
        snapshotFlow { origin.value to targets.rects.values.toList() }.collect { (o, list) ->
            val d = density.density
            renderer.panels = list.map { RectF((it.left - o.x) / d, (it.top - o.y) / d, (it.right - o.x) / d, (it.bottom - o.y) / d) }
        }
    }

    AndroidView(
        factory = { IntroView(it, renderer) },
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { origin.value = it.positionInWindow() },
        onRelease = { it.onPause() },
    )
}

/** GLSurfaceView that sits above the window while the scene plays; a tap anywhere skips to the jet leaving. */
@SuppressLint("ViewConstructor")
private class IntroView(context: Context, private val renderer: IntroRenderer) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderOnTop(true)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        contentDescription = context.getString(com.cahangir.launcher.R.string.flight_intro_description)
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val d = resources.displayMetrics.density
        renderer.viewDp = floatArrayOf(w / d, h / d)
        // like the web version, draw at most 2 pixels per dp: the scene is soft glow and particles, and it saves fill rate
        if (d > 2f && w > 0 && h > 0) holder.setFixedSize((w / d * 2f).roundToInt(), (h / d * 2f).roundToInt())
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        renderer.skip()
        return true
    }
}
