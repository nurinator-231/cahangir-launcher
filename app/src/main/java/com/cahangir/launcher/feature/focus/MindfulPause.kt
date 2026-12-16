package com.cahangir.launcher.feature.focus

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.DayModes
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.home.dayModeLabel
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppIcon
import com.cahangir.launcher.ui.PendingLaunch
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The mindful pause: before an app marked as distracting opens from this launcher during Focus or a plan block,
 * a calm card says what the time is for, breathes for a few seconds, and only then offers to open the app.
 * "Stay" is always the big, first button. Honest by design: this is a pause in the launcher, not a block —
 * the app can still be opened from anywhere else on the phone, and the card never says otherwise.
 */
@Composable
fun MindfulPause(pending: PendingLaunch?, onOpen: () -> Unit, onStay: () -> Unit) {
    // Keep the last request while the card fades out.
    var shown by remember { androidx.compose.runtime.mutableStateOf(pending) }
    if (pending != null) shown = pending
    AnimatedVisibility(
        visible = pending != null,
        enter = fadeIn(tween(220)) + androidx.compose.animation.scaleIn(tween(220), initialScale = 0.97f),
        exit = fadeOut(tween(180)),
    ) {
        shown?.let { PauseCard(it, onOpen, onStay) }
    }
}

@Composable
private fun PauseCard(pending: PendingLaunch, onOpen: () -> Unit, onStay: () -> Unit) {
    BackHandler(onBack = onStay)
    val total = pending.pause.seconds
    var left by remember(pending) { mutableIntStateOf(total) }
    val sweep = remember(pending) { Animatable(if (total > 0) 1f else 0f) }
    LaunchedEffect(pending) {
        if (total <= 0) return@LaunchedEffect
        val ring = launch { sweep.animateTo(0f, tween(total * 1_000, easing = LinearEasing)) }
        while (left > 0) { delay(1_000); left-- }
        ring.join()
    }
    val ready = left <= 0
    Box(
        Modifier
            .fillMaxSize()
            .background(CahangirColors.Scrim.copy(alpha = 0.72f))
            // A tap outside the card is "stay", like Back: the safe answer is the easy one.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onStay),
        contentAlignment = Alignment.Center,
    ) {
        run {
            GlassCard(
                modifier = Modifier
                    .padding(Spacing.xl)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    // Taps on the card itself do nothing (they must not fall through to "stay").
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.xl),
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BreathingRing(sweep.value, breathing = !ready) {
                        AppIcon(pending.entry, 44.dp)
                    }
                    Spacer(Modifier.height(Spacing.l))
                    val (eyebrow, title) = reasonText(pending.pause.reason)
                    Text(eyebrow.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(Spacing.xs))
                    Text(title, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(Spacing.s))
                    Text(
                        stringResource(R.string.pause_question, pending.entry.label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CahangirColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Spacing.l))
                    PillButton(stringResource(R.string.pause_stay), onStay, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(Spacing.s))
                    PillButton(
                        if (ready) stringResource(R.string.pause_open, pending.entry.label) else stringResource(R.string.pause_open_in, left),
                        onOpen,
                        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        primary = false,
                        enabled = ready,
                    )
                }
            }
        }
    }
}

/** What the time is for, in the card's two lines. */
@Composable
private fun reasonText(reason: DayModes.PauseReason): Pair<String, String> = when (reason) {
    is DayModes.PauseReason.Focus -> stringResource(R.string.pause_focus_eyebrow) to
        stringResource(R.string.pause_left, durationText(reason.minutesLeft.coerceAtLeast(1)))
    is DayModes.PauseReason.Block -> {
        val name = reason.title.ifBlank { reason.mode?.let { dayModeLabel(it) } ?: stringResource(R.string.glance_untitled) }
        stringResource(R.string.pause_block_eyebrow, name) to
            stringResource(R.string.pause_left, durationText(reason.minutesLeft.coerceAtLeast(1)))
    }
}

/** The countdown: a ring that empties as the seconds pass, gently breathing (slow scale) while it waits. */
@Composable
private fun BreathingRing(fraction: Float, breathing: Boolean, content: @Composable () -> Unit) {
    val breath = rememberInfiniteTransition(label = "breath")
    val scale by breath.animateFloat(1f, 1.06f, infiniteRepeatable(tween(2_000), RepeatMode.Reverse), label = "breathScale")
    val track = CahangirColors.Hairline
    val accent = CahangirColors.Accent
    Box(
        Modifier.size(96.dp).graphicsLayer { val s = if (breathing) scale else 1f; scaleX = s; scaleY = s },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (fraction > 0f) drawArc(accent, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        content()
    }
}
