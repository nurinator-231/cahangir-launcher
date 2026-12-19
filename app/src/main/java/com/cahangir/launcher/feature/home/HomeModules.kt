package com.cahangir.launcher.feature.home

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.cahangir.launcher.core.model.AssistantCapsule
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.glass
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
    // A locked session has no pause or end (only the emergency exit, on the Focus page).
    val locked = focus.isLocked(nowMillis)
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
                        locked -> IconTile(CahangirIcons.Lock, stringResource(R.string.guard_locked), callbacks.openFocus, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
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
                        locked -> IconTile(CahangirIcons.Lock, stringResource(R.string.guard_locked), callbacks.openFocus, size = 40.dp, tint = CahangirColors.Accent, enabled = interactive)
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

/** The three assistant actions. Null while the home screen is being edited (the capsule is inert then). */
internal class AssistantActions(
    /** C logo → the Cahangir menu. */
    val openMenu: () -> Unit,
    /** "Assistant" label → text chat. */
    val openChat: () -> Unit,
    /** Microphone → voice (until the voice phase: the honest voice-unavailable panel). */
    val openVoice: () -> Unit,
)

/**
 * The assistant capsule. From two grid columns: `[C logo]  Assistant  [mic]`, three separate targets of at least
 * 48 dp (the capsule itself is not clickable, so the logo can never trigger the mic). At one column only the logo
 * fits ([AssistantCapsule.Layout.LOGO_ONLY]); chat and voice are then reached through the Cahangir menu's quick
 * actions, and directly through TalkBack actions on the logo. Grid resizing is unchanged.
 */
@Composable
internal fun AssistantModule(module: ModuleInstance, actions: AssistantActions?) {
    val menuLabel = stringResource(R.string.assistant_menu_label)
    val chatLabel = stringResource(R.string.assistant_chat_action)
    val voiceLabel = stringResource(R.string.assistant_voice_action)
    val enabled = actions != null
    when (AssistantCapsule.layoutFor(module.colSpan)) {
        AssistantCapsule.Layout.LOGO_ONLY -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, role = Role.Button) { actions?.openMenu?.invoke() }
                    .semantics {
                        contentDescription = menuLabel
                        if (actions != null) {
                            customActions = listOf(
                                CustomAccessibilityAction(chatLabel) { actions.openChat(); true },
                                CustomAccessibilityAction(voiceLabel) { actions.openVoice(); true },
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Monogram(stringResource(R.string.assistant_monogram), size = 48.dp) }
        }
        AssistantCapsule.Layout.FULL -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(percent = 50)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .glass(shape)
                    .clip(shape)
                    .padding(horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 1. C logo → Cahangir menu
                Box(
                    Modifier.size(Sizes.touch).clip(CircleShape)
                        .clickable(enabled = enabled, role = Role.Button) { actions?.openMenu?.invoke() }
                        .semantics { contentDescription = menuLabel },
                    contentAlignment = Alignment.Center,
                ) { Monogram(stringResource(R.string.assistant_monogram), size = 42.dp) }
                // 2. Label → text chat (at two columns the label gets a slightly smaller style so it fits)
                Box(
                    Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(Radii.small))
                        .clickable(enabled = enabled, onClickLabel = chatLabel, role = Role.Button) { actions?.openChat?.invoke() }
                        .padding(horizontal = Spacing.xs),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        stringResource(R.string.assistant_short),
                        style = if (module.colSpan <= 2) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                // 3. Microphone → voice
                Box(
                    Modifier.size(Sizes.touch).clip(CircleShape)
                        .clickable(enabled = enabled, role = Role.Button) { actions?.openVoice?.invoke() }
                        .semantics { contentDescription = voiceLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(CahangirColors.AccentContainer.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(CahangirIcons.Mic, null, tint = CahangirColors.Accent, modifier = Modifier.size(Sizes.icon)) }
                }
            }
        }
    }
}
