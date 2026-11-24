package com.cahangir.launcher.feature.home

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.HorizontalAlign
import com.cahangir.launcher.core.config.ModuleInstance
import com.cahangir.launcher.core.config.ModuleSize
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconTile
import com.cahangir.launcher.designsystem.Monogram
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.Sizes
import com.cahangir.launcher.designsystem.Spacing

internal fun HorizontalAlign.toAlignment() = when (this) {
    HorizontalAlign.START -> Alignment.CenterStart
    HorizontalAlign.CENTER -> Alignment.Center
    HorizontalAlign.END -> Alignment.CenterEnd
}

/** Wraps a module card: Large fills the width, Medium and Small hug their content and follow the alignment. */
@Composable
private fun ModuleBox(module: ModuleInstance, content: @Composable (Modifier) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = module.align.toAlignment()) {
        // On the home grid the card fills its cell area; only the icon form hugs its content.
        content(if (module.size == ModuleSize.SMALL) Modifier else Modifier.fillMaxWidth())
    }
}

@Composable
private fun CardTitles(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Focus card: start a default session in one tap, pause/resume/end inline, tap the card for the full Focus screen. */
@Composable
internal fun FocusModule(module: ModuleInstance, focus: FocusState, nowMillis: Long, callbacks: HomeCallbacks, interactive: Boolean) {
    val active = focus.isActive(nowMillis)
    val paused = focus.isPaused(nowMillis)
    val minutes = focus.remainingMinutes(nowMillis)
    val status = when {
        active -> stringResource(R.string.focus_minutes_left, minutes)
        paused -> stringResource(R.string.focus_paused_left, minutes)
        else -> stringResource(R.string.focus_start_hint, FocusState.DEFAULT_MINUTES)
    }
    ModuleBox(module) { sizeModifier ->
        GlassCard(
            modifier = sizeModifier,
            contentPadding = PaddingValues(if (module.size == ModuleSize.LARGE) Spacing.l else Spacing.m),
            onClick = callbacks.openFocus.takeIf { interactive },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (module.size != ModuleSize.MEDIUM) { // the compact card has no room for the ring
                    Box(
                        Modifier.size(if (module.size == ModuleSize.SMALL) 36.dp else 44.dp)
                            .border(1.5.dp, if (active) CahangirColors.Accent else CahangirColors.TextMuted.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(CahangirIcons.Timer, null, tint = if (active || paused) CahangirColors.Accent else CahangirColors.TextSecondary, modifier = Modifier.size(Sizes.iconSmall))
                    }
                    Spacer(Modifier.width(Spacing.m))
                }
                if (module.size == ModuleSize.SMALL) {
                    Text(status, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary)
                } else if (module.size == ModuleSize.MEDIUM) {
                    // Compact (2 cells wide): title, short status, one primary control.
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.focus_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1)
                        Text(
                            if (active || paused) stringResource(R.string.focus_minutes_short, minutes) else stringResource(R.string.focus_minutes_short, FocusState.DEFAULT_MINUTES),
                            style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1,
                        )
                    }
                    when {
                        active -> IconTile(CahangirIcons.Pause, stringResource(R.string.focus_pause), callbacks.pauseFocus, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
                        paused -> IconTile(CahangirIcons.Play, stringResource(R.string.focus_resume), callbacks.resumeFocus, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
                        else -> IconTile(CahangirIcons.Play, stringResource(R.string.focus_start_short), { callbacks.startFocus(FocusState.DEFAULT_MINUTES) }, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
                    }
                } else {
                    CardTitles(
                        stringResource(R.string.focus_title), status,
                        if (module.size == ModuleSize.LARGE) Modifier.weight(1f) else Modifier,
                    )
                    Spacer(Modifier.width(Spacing.m))
                    when {
                        active -> {
                            IconTile(CahangirIcons.Pause, stringResource(R.string.focus_pause), callbacks.pauseFocus, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
                            IconTile(CahangirIcons.Stop, stringResource(R.string.focus_stop), callbacks.endFocus, size = 40.dp, enabled = interactive)
                        }
                        paused -> {
                            IconTile(CahangirIcons.Play, stringResource(R.string.focus_resume), callbacks.resumeFocus, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
                            IconTile(CahangirIcons.Stop, stringResource(R.string.focus_stop), callbacks.endFocus, size = 40.dp, enabled = interactive)
                        }
                        else -> OutlinePill(stringResource(R.string.focus_start_short), { callbacks.startFocus(FocusState.DEFAULT_MINUTES) }, enabled = interactive)
                    }
                }
            }
        }
    }
}

/** Assistant entry. Honest about its state: the assistant is not connected yet. */
@Composable
internal fun AssistantModule(module: ModuleInstance, onOpen: (() -> Unit)?) {
    val label = stringResource(R.string.assistant_card_title)
    ModuleBox(module) { sizeModifier ->
        if (module.size == ModuleSize.SMALL) {
            IconTile(CahangirIcons.Sparkle, label, onOpen ?: {}, enabled = onOpen != null, tint = CahangirColors.Accent, size = 52.dp)
        } else if (module.size == ModuleSize.MEDIUM) {
            // Compact (2 cells wide): monogram + name only.
            GlassCard(modifier = sizeModifier, contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Monogram(stringResource(R.string.assistant_monogram))
                    Spacer(Modifier.width(Spacing.m))
                    Text(stringResource(R.string.assistant_short), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            GlassCard(modifier = sizeModifier, contentPadding = PaddingValues(Spacing.l), onClick = onOpen) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Monogram(stringResource(R.string.assistant_monogram))
                    Spacer(Modifier.width(Spacing.l))
                    CardTitles(label, stringResource(R.string.assistant_card_subtitle), if (module.size == ModuleSize.LARGE) Modifier.weight(1f) else Modifier)
                    Spacer(Modifier.width(Spacing.m))
                    Icon(CahangirIcons.ArrowUpRight, null, tint = CahangirColors.Accent, modifier = Modifier.size(Sizes.icon))
                }
            }
        }
    }
}
