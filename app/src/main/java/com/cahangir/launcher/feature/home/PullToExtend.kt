package com.cahangir.launcher.feature.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * While placing widgets: pull the home grid up past its end and a "+" rises from the bottom, a ring filling
 * around it as the finger goes. When the ring closes the "+" turns a quarter and ticks; letting go then adds
 * one more screen of space below (the home stretches further down). Letting go earlier springs it all back.
 *
 * Pure state ([pull], [progress]) is driven by nested scroll from the grid, so it never fights module drags.
 */
@Stable
class PullToExtend(
    private val thresholdPx: Float,
    private val scope: CoroutineScope,
    private val canExtend: () -> Boolean,
    private val onExtend: () -> Unit,
    private val onArmed: () -> Unit,
) {
    /** Finger distance past the end of the grid, in px (rubber-banded on screen). */
    var pull by mutableFloatStateOf(0f)
        private set
    /** Shown after release while the new space opens: 1 → 0. */
    val settle = Animatable(0f)
    val progress: Float get() = (pull / thresholdPx).coerceIn(0f, 1f)
    private var armed = false

    private fun moveBy(dy: Float) {
        pull = (pull + dy).coerceAtLeast(0f)
        val nowArmed = pull >= thresholdPx
        if (nowArmed && !armed) onArmed()
        armed = nowArmed
    }

    private fun release() {
        val start = pull
        val extend = armed && canExtend()
        armed = false
        scope.launch {
            if (extend) {
                onExtend()
                settle.snapTo(1f)
                pull = 0f
                settle.animateTo(0f, tween(520))
            } else {
                val a = Animatable(start)
                a.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) { pull = value }
            }
        }
    }

    val connection = object : NestedScrollConnection {
        // Finger going back down while pulled: shrink the pull before the grid scrolls back.
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || pull <= 0f || available.y <= 0f) return Offset.Zero
            val used = min(available.y, pull)
            moveBy(-used)
            return Offset(0f, used)
        }

        // What the grid could not scroll upward (it is at its end): that becomes the pull.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || !canExtend()) return Offset.Zero
            moveBy(-available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (pull <= 0f) return Velocity.Zero
            release()
            return available
        }
    }
}

/** The "+" with its filling ring. [p] = pull progress 0..1, [lift] = px it has risen, [done] = 1 while the new space opens. */
@Composable
fun PullToExtendIndicator(p: Float, lift: Float, done: Float, modifier: Modifier = Modifier) {
    if (p <= 0f && done <= 0f) return
    val accent = CahangirColors.Accent
    val track = CahangirColors.TextMuted.copy(alpha = 0.25f)
    val shown = maxOf(p, done)
    // Eases in: appears small and low, grows to full size by a third of the way.
    val appear = (shown * 3f).coerceAtMost(1f)
    val turn = when {
        done > 0f -> 90f + (1f - done) * 90f // after release it keeps turning as the space opens
        p >= 1f -> 90f
        else -> p * 45f
    }
    Column(
        modifier.graphicsLayer {
            translationY = -lift * 0.45f
            alpha = appear
            val s = 0.6f + 0.4f * appear + (if (p >= 1f || done > 0f) 0.08f else 0f)
            scaleX = s; scaleY = s
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(64.dp)) {
                val w = 3.dp.toPx()
                val inset = w / 2 + 2.dp.toPx()
                val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
                drawArc(
                    Brush.sweepGradient(listOf(accent.copy(alpha = 0.55f), accent, accent)),
                    -90f, 360f * (if (done > 0f) 1f else p), false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round),
                )
                if (p >= 1f || done > 0f) drawCircle(accent.copy(alpha = 0.18f * maxOf(done, if (p >= 1f) 1f else 0f)), radius = size.minDimension / 2)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (p >= 1f || done > 0f) accent else CahangirColors.SurfaceRaised.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center) {
                Icon(CahangirIcons.Plus, null, tint = if (p >= 1f || done > 0f) CahangirColors.OnAccent else CahangirColors.TextPrimary,
                    modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn })
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(when { done > 0f -> R.string.home_extend_done; p >= 1f -> R.string.home_extend_release; else -> R.string.home_extend_pull }),
            style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextPrimary,
            modifier = Modifier.graphicsLayer { alpha = ((shown - 0.25f) / 0.5f).coerceIn(0f, 1f) },
        )
    }
}

/** Haptic for the moment the ring closes. */
val ArmedHaptic = HapticFeedbackType.LongPress
