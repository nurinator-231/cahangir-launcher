package com.cahangir.launcher.feature.focus

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.guard.GuardBus
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppIcon

private const val DOUBLE_TAP_MS = 450L
private const val HOLD_MS = 2_000

/**
 * The emergency exit of a locked session: tap once, then press again and hold for two seconds (asked for: "double tap,
 * then hold"). A fill shows the hold; letting go early cancels it. TalkBack offers the same as an action.
 */
@Composable
fun EmergencyExit(onTrigger: () -> Unit, modifier: Modifier = Modifier) {
    var armed by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val fill = remember { Animatable(0f) }
    LaunchedEffect(holding) {
        if (holding) fill.animateTo(1f, tween(HOLD_MS, easing = LinearEasing)) else fill.snapTo(0f)
    }
    val label = stringResource(R.string.guard_emergency)
    val fillColor = CahangirColors.Danger.copy(alpha = 0.35f)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(CahangirColors.SurfaceMuted.copy(alpha = 0.8f))
            .drawBehind { if (fill.value > 0f) drawRect(fillColor, size = Size(size.width * fill.value, size.height)) }
            .semantics {
                contentDescription = label
                customActions = listOf(CustomAccessibilityAction(label) { onTrigger(); true })
            }
            .pointerInput(onTrigger) {
                awaitEachGesture {
                    awaitFirstDown()
                    waitForUpOrCancellation() ?: return@awaitEachGesture
                    armed = true
                    val second = withTimeoutOrNull(DOUBLE_TAP_MS) { awaitFirstDown(requireUnconsumed = false) }
                    if (second == null) { armed = false; return@awaitEachGesture }
                    holding = true
                    val released = withTimeoutOrNull(HOLD_MS.toLong()) { waitForUpOrCancellation(); true }
                    holding = false
                    armed = false
                    if (released == null) onTrigger()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(when {
                holding -> R.string.guard_emergency_holding
                armed -> R.string.guard_emergency_armed
                else -> R.string.guard_emergency
            }),
            style = MaterialTheme.typography.labelLarge,
            color = CahangirColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
        )
    }
}

/**
 * Why an app does not open: a locked Focus session or its daily limit. The safe answer ("Back") is the big one; the
 * emergency exit opens the app for a short while, then Focus and the limit are back by themselves.
 */
@Composable
fun GuardBlockCard(block: GuardBus.Block, entry: AppEntry?, passMinutes: Int, onBack: () -> Unit, onEmergency: () -> Unit) {
    BackHandler(onBack = onBack)
    Box(
        Modifier
            .fillMaxSize()
            .background(CahangirColors.Scrim.copy(alpha = 0.78f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            modifier = Modifier
                .padding(Spacing.xl)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            contentPadding = PaddingValues(Spacing.xl),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (entry != null) AppIcon(entry, 52.dp)
                Spacer(Modifier.height(Spacing.l))
                val name = entry?.label ?: block.pkg
                val (eyebrow, title, body) = when (val v = block.verdict) {
                    is GuardRules.Verdict.Focus -> Triple(
                        stringResource(R.string.guard_block_focus_eyebrow),
                        stringResource(R.string.pause_left, durationText(v.minutesLeft.coerceAtLeast(1))),
                        stringResource(R.string.guard_block_focus_body, name),
                    )
                    is GuardRules.Verdict.Limit -> Triple(
                        stringResource(R.string.guard_block_limit_eyebrow),
                        stringResource(R.string.guard_block_limit_title, durationText(v.limitMinutes)),
                        stringResource(R.string.guard_block_limit_body, name),
                    )
                    GuardRules.Verdict.Allow -> Triple("", name, "")
                }
                Text(eyebrow.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Spacing.xs))
                Text(title, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(Spacing.s))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Spacing.l))
                PillButton(stringResource(R.string.guard_block_back), onBack, Modifier.fillMaxWidth())
                Spacer(Modifier.height(Spacing.m))
                EmergencyExit(onEmergency)
                Spacer(Modifier.height(Spacing.xs))
                Text(stringResource(R.string.guard_emergency_note, passMinutes), style = MaterialTheme.typography.bodySmall,
                    color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
            }
        }
    }
}
