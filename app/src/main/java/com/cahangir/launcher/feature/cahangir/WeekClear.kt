package com.cahangir.launcher.feature.cahangir

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.WeekReset
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass

/**
 * "Clear this week?": what is in the week, by kind, each a plate that can be left out; the key counts what will go.
 * The safe answer is the lit one, as in every question that deletes.
 */
@Composable
internal fun WeekClearDialog(week: WeekReset.Contents, onClear: (Set<WeekReset.Part>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var parts by remember(week) { mutableStateOf(week.present.filter { it.onByDefault }.toSet()) }
    val range = remember(week) { DateUtils.formatDateRange(context, week.weekStart, WeekReset.lastDay(week.weekStart), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH) }
    val title = stringResource(R.string.week_clear_title, range)
    GlassDialog(title, onDismiss, tag = "week-clear") { accent, companion ->
        GlassDialogHeading(title, stringResource(if (week.isEmpty) R.string.week_clear_empty else R.string.week_clear_body))
        week.present.forEach { part ->
            PartPlate(part, week.items[part].orEmpty(), part in parts) { on -> parts = if (on) parts + part else parts - part }
        }
        Spacer(Modifier.height(Spacing.l))
        LitKey(stringResource(if (week.isEmpty) R.string.close else R.string.cancel), onDismiss, accent, companion, icon = null)
        val count = week.of(parts).size
        if (!week.isEmpty) {
            Spacer(Modifier.height(Spacing.s))
            Keycap(if (count == 0) stringResource(R.string.week_clear_none) else pluralStringResource(R.plurals.week_clear_do, count, count), { onClear(parts) },
                Modifier.fillMaxWidth(), icon = CahangirIcons.CalendarClear, enabled = count > 0, fill = true)
        }
    }
}

/** One kind of thing in the week: how many and which; in = raised with a lit check, left out = sunk and quiet. */
@Composable
private fun PartPlate(part: WeekReset.Part, items: List<WeekReset.Item>, on: Boolean, onToggle: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Row(
        Modifier.fillMaxWidth().padding(vertical = Spacing.xs)
            .glass(shape, level = if (on) GlassLevel.Raised else GlassLevel.Card, shadow = on).clip(shape)
            .toggleable(on, role = Role.Checkbox, onValueChange = onToggle)
            .heightIn(min = 56.dp).padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(iconOf(part), null, tint = if (on) CahangirColors.Accent else CahangirColors.TextMuted, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = Spacing.m).alpha(if (on) 1f else 0.6f)) {
            Text(stringResource(labelOf(part)), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
            val names = items.map { it.title.ifBlank { "…" } }.distinct()
            Text(names.take(3).joinToString(", ") + if (names.size > 3) ", +${names.size - 3}" else "", style = MaterialTheme.typography.bodySmall,
                color = CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(items.size.toString(), style = MaterialTheme.typography.titleMedium, color = if (on) CahangirColors.TextPrimary else CahangirColors.TextMuted)
        Icon(if (on) CahangirIcons.Check else CahangirIcons.Close, null, tint = if (on) CahangirColors.Accent else CahangirColors.TextMuted,
            modifier = Modifier.padding(start = Spacing.s).size(18.dp))
    }
}

private fun iconOf(part: WeekReset.Part): ImageVector = when (part) {
    WeekReset.Part.SESSIONS -> CahangirIcons.Sparkle
    WeekReset.Part.EVENTS -> CahangirIcons.Calendar
    WeekReset.Part.TASKS -> CahangirIcons.Checklist
    WeekReset.Part.REMINDERS -> CahangirIcons.Bell
    WeekReset.Part.LESSONS -> CahangirIcons.History
}

private fun labelOf(part: WeekReset.Part): Int = when (part) {
    WeekReset.Part.SESSIONS -> R.string.week_part_sessions
    WeekReset.Part.EVENTS -> R.string.week_part_events
    WeekReset.Part.TASKS -> R.string.week_part_tasks
    WeekReset.Part.REMINDERS -> R.string.week_part_reminders
    WeekReset.Part.LESSONS -> R.string.week_part_lessons
}
