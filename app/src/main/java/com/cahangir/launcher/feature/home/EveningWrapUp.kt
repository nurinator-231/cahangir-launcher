package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.Evening
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.designsystem.pressDepth

/** The evening's warm accent (the same warmth as the dim and the Evening mode dot). */
val EveningWarm = Color(0xFFFFC48A)

/** The small raised "Today" pill on home in the evening: a moon, what got done and what is still open. */
@Composable
fun WrapUpPill(wrap: Evening.WrapUp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val summary = if (wrap.openCount > 0) stringResource(R.string.wrapup_pill_open, wrap.doneTasks + wrap.sessionsDone, wrap.openCount)
    else stringResource(R.string.wrapup_pill_done, wrap.doneTasks + wrap.sessionsDone)
    val description = stringResource(R.string.wrapup_open_description, summary)
    Row(
        modifier
            .heightIn(min = 40.dp)
            .pressDepth(interaction)
            .glass(shape, level = GlassLevel.Raised)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = Spacing.m, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CahangirIcons.Moon, null, tint = EveningWarm, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(summary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = CahangirColors.TextPrimary, maxLines = 1)
    }
}

/**
 * Today, folded up: three figures (done, sessions, still open), up to three open titles, tomorrow's first item, and
 * the next steps. "Move open to tomorrow" only *proposes* the move: the plan shows a preview that is saved on Confirm.
 */
@Composable
fun WrapUpCard(
    wrap: Evening.WrapUp,
    onPlanTomorrow: () -> Unit,
    onMoveOpen: () -> Unit,
    onNotTonight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Radii.card)
    Column(
        modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .glass(shape, level = GlassLevel.Solid)
            .clip(shape)
            // Swallow taps on the card itself so they don't close it through the scrim.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(EveningWarm.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(CahangirIcons.Moon, null, tint = EveningWarm, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(Spacing.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.wrapup_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.wrapup_subtitle), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Figure(wrap.doneTasks.toString(), stringResource(R.string.wrapup_done), CahangirColors.Accent, Modifier.weight(1f))
            Figure(if (wrap.sessionsPlanned == 0) "–" else "${wrap.sessionsDone}/${wrap.sessionsPlanned}",
                stringResource(R.string.wrapup_sessions), CahangirColors.TextPrimary, Modifier.weight(1f))
            Figure(wrap.openCount.toString(), stringResource(R.string.wrapup_open),
                if (wrap.openCount > 0) EveningWarm else CahangirColors.TextPrimary, Modifier.weight(1f))
        }
        if (wrap.stillOpen.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(stringResource(R.string.wrapup_still_open), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted)
                wrap.stillOpen.forEach { title ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(EveningWarm))
                        Spacer(Modifier.width(Spacing.s))
                        Text(title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val more = wrap.openCount - wrap.stillOpen.size
                if (more > 0) Text(stringResource(R.string.wrapup_more, more), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
            }
        }
        // Tomorrow's first item, on a recessed strip so it reads as "next", not as today.
        val next = wrap.tomorrow
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.small)).background(CahangirColors.SurfaceMuted.copy(alpha = 0.6f))
                .padding(horizontal = Spacing.m, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(CahangirIcons.Calendar, null, tint = CahangirColors.TextSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(Spacing.s))
            Text(
                if (next == null) stringResource(R.string.wrapup_tomorrow_free)
                else stringResource(R.string.wrapup_tomorrow_first, "%02d:%02d".format(next.startMin / 60, next.startMin % 60), next.title.ifBlank { stringResource(R.string.wrapup_untitled) }),
                style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Keycap(stringResource(R.string.wrapup_plan_tomorrow), onPlanTomorrow, icon = CahangirIcons.Calendar, selected = true)
            if (wrap.openCount > 0) OutlinePill(stringResource(R.string.wrapup_move_open), onMoveOpen, icon = CahangirIcons.Move)
        }
        Text(
            stringResource(R.string.wrapup_not_tonight),
            style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextSecondary,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onNotTonight)
                .heightIn(min = 48.dp).padding(horizontal = Spacing.s, vertical = 14.dp),
        )
    }
}

@Composable
private fun Figure(value: String, label: String, tint: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(Radii.small)).background(CahangirColors.SurfaceMuted.copy(alpha = 0.45f))
            .padding(vertical = Spacing.s, horizontal = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1)
    }
}
