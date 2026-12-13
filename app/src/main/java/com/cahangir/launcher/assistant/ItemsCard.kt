package com.cahangir.launcher.assistant

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.Command
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.cahangir.CahangirField
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * "Belə başa düşdüm": the things Cahangir understood from one message, one raised row each. Before saving
 * ([editable]) a tap opens the item's editor; after saving a tap opens the item itself ([onOpen]).
 */
@Composable
internal fun ItemsCard(items: List<Command.Item>, editable: Boolean, onEdit: (Int, Command.Item) -> Unit, onOpen: (Command.Item) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    val shape = RoundedCornerShape(Radii.small)
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        items.forEachIndexed { i, item ->
            val tappable = editable || item.id != null
            Row(
                Modifier.fillMaxWidth().glass(shape, level = GlassLevel.Raised).clip(shape)
                    .clickable(enabled = tappable, role = Role.Button) { if (editable) editing = i else onOpen(item) }
                    .padding(horizontal = Spacing.l, vertical = Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = CahangirColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(meta(item), style = MaterialTheme.typography.bodySmall, color = if (item.optional) CahangirColors.TextMuted else CahangirColors.TextSecondary)
                    val problem = item.problem
                    val note = item.note
                    if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                    else if (editable && note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
                if (tappable) Icon(if (editable) CahangirIcons.Edit else CahangirIcons.ChevronRight, null,
                    tint = CahangirColors.TextMuted, modifier = Modifier.padding(start = Spacing.s).size(18.dp))
            }
        }
        Text(stringResource(if (editable) R.string.command_items_hint_edit else R.string.command_items_hint_open),
            style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
    }
    editing?.let { i ->
        items.getOrNull(i)?.let { item -> ItemEditDialog(item, onSave = { onEdit(i, it); editing = null }, onDismiss = { editing = null }) }
    }
}

@Composable
private fun meta(item: Command.Item): String {
    val parts = mutableListOf(stringResource(when (item.entity) {
        Command.Item.EVENTS -> R.string.item_kind_event
        Command.Item.REMINDERS -> R.string.item_kind_reminder
        else -> R.string.item_kind_task
    }))
    item.date?.let { parts += dayLabel(it) }
    item.time?.let { parts += it }
    when {
        item.minutes != null -> parts += minutesLabel(item.minutes)
        item.estimate != null -> parts += stringResource(R.string.item_estimate, item.estimate)
    }
    if (item.isTask) parts += if (item.optional) stringResource(R.string.item_optional) else priorityLabel(item.priority)
    return parts.joinToString(" · ")
}

@Composable
private fun dayLabel(iso: String): String {
    val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    val today = LocalDate.now()
    return when (d) {
        today -> stringResource(R.string.item_today)
        today.plusDays(1) -> stringResource(R.string.item_tomorrow)
        else -> d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

@Composable
private fun minutesLabel(m: Int): String =
    if (m >= 60) stringResource(R.string.plan_hours_minutes, m / 60, m % 60) else stringResource(R.string.plan_minutes, m)

@Composable
private fun priorityLabel(p: String): String = stringResource(when (p) {
    "low" -> R.string.priority_low
    "high" -> R.string.priority_high
    "urgent" -> R.string.priority_urgent
    else -> R.string.priority_medium
})

private val MINUTES = listOf(15, 30, 45, 60, 90, 120, 180)

/** Name, day, time, length, priority and "only if time is left" of one understood item. Nothing is saved here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemEditDialog(item: Command.Item, onSave: (Command.Item) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var e by remember(item) { mutableStateOf(item) }
    val today = LocalDate.now()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(R.string.item_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirField(e.title, { e = e.copy(title = it) }, stringResource(R.string.task_edit_name))
                Label(R.string.item_day)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (e.isTask) ChoiceChip(stringResource(R.string.item_no_date), e.date == null, { e = e.copy(date = null, time = null) })
                    ChoiceChip(stringResource(R.string.item_today), e.date == today.toString(), { e = e.copy(date = today.toString()) })
                    ChoiceChip(stringResource(R.string.item_tomorrow), e.date == today.plusDays(1).toString(), { e = e.copy(date = today.plusDays(1).toString()) })
                    val other = e.date != null && e.date != today.toString() && e.date != today.plusDays(1).toString()
                    ChoiceChip(if (other) dayLabel(e.date!!) else stringResource(R.string.item_pick_date), other, {
                        val d = e.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today.plusDays(2)
                        DatePickerDialog(context, { _, y, m, day -> e = e.copy(date = LocalDate.of(y, m + 1, day).toString()) },
                            d.year, d.monthValue - 1, d.dayOfMonth).show()
                    })
                }
                Label(if (e.isTask) R.string.item_time_task else R.string.item_time)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    OutlinePill(e.time ?: stringResource(R.string.item_pick_time), {
                        val (h, m) = e.time?.split(":")?.map { it.toInt() } ?: listOf(9, 0)
                        TimePickerDialog(context, { _, hh, mm -> e = e.copy(time = "%02d:%02d".format(hh, mm), date = e.date ?: today.toString()) },
                            h, m, DateFormat.is24HourFormat(context)).show()
                    }, icon = CahangirIcons.Timer)
                    if (e.time != null && e.isTask) OutlinePill(stringResource(R.string.task_edit_clear), { e = e.copy(time = null) })
                }
                if (e.entity != Command.Item.REMINDERS) {
                    Label(R.string.item_length)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ChoiceChip(e.estimate?.let { stringResource(R.string.item_estimate, it) } ?: stringResource(R.string.task_edit_estimate_auto),
                            e.minutes == null, { e = e.copy(minutes = null) })
                        MINUTES.forEach { m -> ChoiceChip(minutesLabel(m), e.minutes == m, { e = e.copy(minutes = m) }) }
                    }
                }
                if (e.isTask) {
                    Label(R.string.task_edit_priority)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Command.Item.PRIORITIES.forEach { p -> ChoiceChip(priorityLabel(p), e.priority == p && !e.optional, { e = e.copy(priority = p, optional = false) }) }
                        ChoiceChip(stringResource(R.string.item_optional), e.optional, { e = e.copy(optional = !e.optional, priority = if (!e.optional) "low" else "medium") },
                            role = Role.Checkbox)
                    }
                    Text(stringResource(R.string.item_optional_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
                if (!e.complete) Text(stringResource(R.string.item_needs_time), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(e.copy(title = e.title.trim(), problem = null)) }, enabled = e.complete) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Label(res: Int) {
    Spacer(Modifier.height(2.dp))
    Text(stringResource(res), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
}
