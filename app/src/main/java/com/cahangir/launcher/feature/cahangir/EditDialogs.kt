package com.cahangir.launcher.feature.cahangir

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.ReminderStyle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.cahangir.launcher.R
import com.cahangir.launcher.data.cahangir.ReminderItem
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.Spacing
import java.util.Calendar
import java.util.Date

/** Platform date picker, then time picker; [onPicked] gets the chosen moment (local time zone). */
internal fun pickDateTime(context: Context, initial: Long?, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply {
        if (initial != null) timeInMillis = initial else { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0) }
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    DatePickerDialog(context, { _, y, m, d ->
        cal.set(y, m, d)
        TimePickerDialog(context, { _, h, min ->
            cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, min)
            onPicked(cal.timeInMillis)
        }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), DateFormat.is24HourFormat(context)).show()
    }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
}

/** "09:00" (or "9:00 AM") for a minute of the day, in the phone's clock style. */
internal fun minuteText(context: Context, minute: Int): String {
    val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, minute / 60); set(java.util.Calendar.MINUTE, minute % 60) }
    return DateFormat.getTimeFormat(context).format(c.time)
}

private fun whenText(context: Context, ms: Long): String =
    DateFormat.getMediumDateFormat(context).format(Date(ms)) + " " + DateFormat.getTimeFormat(context).format(Date(ms))

private val PRIORITY_LABELS = listOf("low" to R.string.priority_low, "medium" to R.string.priority_medium,
    "high" to R.string.priority_high, "urgent" to R.string.priority_urgent)
private val ESTIMATES = listOf(15, 30, 45, 60, 90, 120, 180)

/** Title, deadline, priority and estimate of one task. Saving changes nothing in the plan until the user re-plans. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskEditDialog(
    task: TaskItem, onSave: (title: String, deadline: Long?, priority: String, minutes: Int?) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit,
    isNew: Boolean = false,
    /** When set, the task's sound and time can be chosen here; [onAlert] gets it on Save (null = as its kind). */
    alert: ItemAlerts.Rule? = null, sounds: KindSounds? = null, note: (@Composable () -> Unit)? = null, onAlert: ((ItemAlerts.Rule?) -> Unit)? = null,
    /** When set, a "Remind me at" moment of its own (with or without a deadline); given on Save. */
    remindAt: Long? = null, onRemindAt: ((Long?) -> Unit)? = null, dayOnlyMinute: Int? = ItemAlerts.DAY_ONLY_DEFAULT_MINUTE,
) {
    val context = LocalContext.current
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var deadline by rememberSaveable(task.id) { mutableStateOf(task.deadline) }
    var priority by rememberSaveable(task.id) { mutableStateOf(task.priority) }
    var minutes by rememberSaveable(task.id) { mutableStateOf(task.estimatedMinutes) }
    var rule by remember(task.id) { mutableStateOf(alert) }
    var remind by rememberSaveable(task.id) { mutableStateOf(remindAt) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(if (isNew) R.string.task_new_title else R.string.task_edit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirField(title, { title = it }, stringResource(R.string.task_edit_name))
                Text(stringResource(R.string.task_edit_deadline), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    OutlinePill(deadline?.let { if (com.cahangir.launcher.core.cahangir.PlanCalendar.isDayOnly(it)) DateFormat.getMediumDateFormat(context).format(Date(it)) else whenText(context, it) } ?: stringResource(R.string.task_edit_no_deadline), { pickDateTime(context, deadline) { deadline = it } })
                    if (deadline != null) OutlinePill(stringResource(R.string.task_edit_clear), { deadline = null })
                }
                Text(stringResource(R.string.task_edit_priority), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    PRIORITY_LABELS.forEach { (key, label) -> ChoiceChip(stringResource(label), priority == key, { priority = key }) }
                }
                Text(stringResource(R.string.task_edit_estimate), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    ChoiceChip(stringResource(R.string.task_edit_estimate_auto), minutes == null, { minutes = null })
                    ESTIMATES.forEach { m -> ChoiceChip(if (m >= 60) stringResource(R.string.plan_hours_minutes, m / 60, m % 60) else stringResource(R.string.plan_minutes, m), minutes == m, { minutes = m }) }
                }
                Text(stringResource(R.string.task_edit_estimate_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                if (onRemindAt != null) {
                    Text(stringResource(R.string.task_remind_at), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary,
                        modifier = Modifier.padding(top = Spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        OutlinePill(remind?.let { whenText(context, it) } ?: stringResource(R.string.task_remind_none),
                            { pickDateTime(context, remind ?: (System.currentTimeMillis() + 3_600_000L)) { remind = it } })
                        if (remind != null) OutlinePill(stringResource(R.string.task_edit_clear), { remind = null })
                    }
                    if (remind != null && remind!! <= System.currentTimeMillis()) Text(stringResource(R.string.reminder_edit_past), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                    else Text(stringResource(R.string.task_remind_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
                if (onAlert != null && sounds != null && (deadline != null || remind != null)) {
                    val dayOnly = deadline?.let { com.cahangir.launcher.core.cahangir.PlanCalendar.isDayOnly(it) } == true
                    // One sound for the task: its deadline and its "remind me at". "By Friday" has no hour, so it stays a plain deadline.
                    val base = if (deadline != null) ItemAlerts.Kind.DEADLINE else ItemAlerts.Kind.REMIND
                    if (!dayOnly || dayOnlyMinute != null || remind != null) {
                        AlertChooser(rule, if (dayOnly) base else sounds.kind(base, title), sounds) { rule = it }
                        if (dayOnly && dayOnlyMinute != null) Text(stringResource(R.string.alert_day_only_at, minuteText(context, dayOnlyMinute)), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                    } else Text(stringResource(R.string.alert_day_only_off), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
                note?.invoke()
            }
        },
        confirmButton = { TextButton(onClick = {
            onAlert?.invoke(rule); onRemindAt?.invoke(remind?.takeIf { it > System.currentTimeMillis() }); onSave(title, deadline, priority, minutes)
        }, enabled = title.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Text and time of one reminder. Saving re-arms its alarm for the new time (and clears a snooze). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderEditDialog(
    reminder: ReminderItem, onSave: (text: String, due: Long) -> Unit, onDismiss: () -> Unit,
    isNew: Boolean = false,
    /** When set: how this phone presents it (alarm, voice or silent) and a Delete key. */
    style: ReminderStyle? = null, sounds: KindSounds? = null, note: (@Composable () -> Unit)? = null, onStyle: ((ReminderStyle) -> Unit)? = null, onDelete: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var text by rememberSaveable(reminder.id) { mutableStateOf(reminder.text) }
    var due by rememberSaveable(reminder.id) { mutableStateOf(reminder.due ?: (System.currentTimeMillis() + 3600_000L)) }
    var chosen by remember(reminder.id) { mutableStateOf(style ?: ReminderStyle.DEFAULT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(if (isNew) R.string.reminder_new_title else R.string.reminder_edit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirField(text, { text = it }, stringResource(R.string.reminders_add_hint))
                OutlinePill(whenText(context, due), { pickDateTime(context, due) { due = it } }, modifier = Modifier.padding(top = Spacing.xs))
                if (due <= System.currentTimeMillis()) Text(stringResource(R.string.reminder_edit_past), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                if (onStyle != null && sounds != null) {
                    val kind = sounds.kind(ItemAlerts.Kind.REMINDER, text)
                    val own = Sound.of(sounds.rule(kind).style)
                    val sound = if (chosen == ReminderStyle.DEFAULT) own else Sound.of(chosen)
                    Text(stringResource(R.string.sound_title), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                    SoundPicker(sound, { chosen = it.style }, Modifier.fillMaxWidth())
                    Text(stringResource(sound.hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                    ChoiceChip(stringResource(R.string.sound_as_kind, stringResource(kindLabel(kind)), stringResource(own.label)),
                        chosen == ReminderStyle.DEFAULT, { chosen = ReminderStyle.DEFAULT })
                }
                note?.invoke()
            }
        },
        confirmButton = {
            TextButton(onClick = { onStyle?.invoke(chosen); onSave(text, due) }, enabled = text.isNotBlank() && due > System.currentTimeMillis()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (onDelete != null && !isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
