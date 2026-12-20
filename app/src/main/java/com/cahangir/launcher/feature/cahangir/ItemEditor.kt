package com.cahangir.launcher.feature.cahangir

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.PlanCalendar
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.core.cahangir.flag
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import com.cahangir.launcher.data.cahangir.ReminderItem
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import java.util.Calendar
import java.util.Date
import kotlinx.serialization.json.JsonObject

/**
 * What the Plan page is editing by hand. Everything Cahangir can add to the calendar or change, the user can too:
 * events and lessons, study sessions, tasks (deadlines) and reminders, each with its own alert.
 */
sealed interface PlanEdit {
    /** "+": what to add on [day]. */
    data class Choose(val day: Long) : PlanEdit
    data class NewEvent(val day: Long) : PlanEdit
    data class NewTask(val day: Long) : PlanEdit
    data class NewReminder(val day: Long) : PlanEdit
    /** The event as shown on the calendar ([shownStart]..[shownEnd]); a weekly event is one week of it. */
    data class Event(val id: String, val shownStart: Long, val shownEnd: Long) : PlanEdit
    data class Block(val id: String, val title: String, val start: Long, val end: Long) : PlanEdit
    data class Task(val id: String) : PlanEdit
    data class Reminder(val id: String) : PlanEdit
    data class NewLesson(val day: Long) : PlanEdit
    data class NewBirthday(val day: Long) : PlanEdit
    data class NewHoliday(val day: Long) : PlanEdit
    data class Birthday(val id: String) : PlanEdit
    data class Holiday(val id: String) : PlanEdit
}

/** The editor for one calendar item from the planner's dayAgenda (null when it has nothing to edit). */
internal fun editFor(item: JsonObject): PlanEdit? {
    val id = item.str("id") ?: return null
    val start = item.long("start") ?: return null
    val end = item.long("end") ?: start
    return when (item.str("type")) {
        "event" -> PlanEdit.Event(id, start, end)
        "block" -> PlanEdit.Block(id, item.str("title") ?: "", start, end)
        "deadline" -> PlanEdit.Task(id)
        "reminder" -> PlanEdit.Reminder(id)
        "birthday" -> PlanEdit.Birthday(id)
        "holiday" -> PlanEdit.Holiday(id)
        else -> item.str("task_id")?.let { PlanEdit.Task(it) }
    }
}

/** Shows the dialog for [edit] and saves through the ViewModel. [onAsk] opens the command sheet ("Tell Cahangir"). */
@Composable
fun PlanEditorHost(vm: CahangirViewModel, edit: PlanEdit?, tasks: List<TaskItem>, onChange: (PlanEdit?) -> Unit, onAsk: () -> Unit) {
    if (edit == null) return
    val defaults by vm.itemAlertDefaults.collectAsStateWithLifecycle()
    val overrides by vm.itemAlertOverrides.collectAsStateWithLifecycle()
    val remindAt by vm.taskRemindAt.collectAsStateWithLifecycle()
    val dayOnly by vm.dayOnlyAlertMinute.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val styles by vm.reminderStyles.collectAsStateWithLifecycle()
    val close = { onChange(null) }
    fun def(kind: ItemAlerts.Kind) = defaults[kind] ?: ItemAlerts.DEFAULTS.getValue(kind)
    val clash by vm.clashPrompt.collectAsStateWithLifecycle()
    clash?.let { p -> ClashDialog(p, onReplace = vm::replaceAndSave, onNextFree = vm::moveToFree, onChangeTime = { vm.dismissClash(false) }, onCancel = { vm.dismissClash(true) }) }
    when (edit) {
        is PlanEdit.Choose -> AddChooserDialog(
            onEvent = { onChange(PlanEdit.NewEvent(edit.day)) }, onTask = { onChange(PlanEdit.NewTask(edit.day)) },
            onReminder = { onChange(PlanEdit.NewReminder(edit.day)) }, onAsk = { close(); onAsk() }, onDismiss = close,
            onLesson = { onChange(PlanEdit.NewLesson(edit.day)) }, onBirthday = { onChange(PlanEdit.NewBirthday(edit.day)) },
            onHoliday = { onChange(PlanEdit.NewHoliday(edit.day)) })
        is PlanEdit.NewEvent -> {
            val start = defaultStart(edit.day)
            EventEditorDialog(null, start, start + 3_600_000L, alert = null, alertDefault = def(ItemAlerts.Kind.EVENT),
                onSave = { s -> vm.saveIfFree(s.start, s.end, s.weekly, null, save = { vm.createEvent(s.title, s.start, s.end, s.place, s.notes, s.weekly, s.alert) }, onDone = close,
                    moveTo = { at -> vm.createEvent(s.title, at, at + (s.end - s.start), s.place, s.notes, s.weekly, s.alert) }) },
                onDelete = { _ -> close() }, onDismiss = close)
        }
        is PlanEdit.NewLesson -> LessonEditorHost(vm, null, null, java.time.Instant.ofEpochMilli(edit.day).atZone(java.time.ZoneId.systemDefault()).dayOfWeek.value, close)
        is PlanEdit.NewBirthday -> BirthdayDialog(null, java.time.Instant.ofEpochMilli(edit.day).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
            onSave = { p, m, d, here, y -> vm.saveBirthday(p, m, d, here, year = y); close() }, onDismiss = close)
        is PlanEdit.NewHoliday -> HolidayDialog(null, java.time.Instant.ofEpochMilli(edit.day).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
            onSave = { t, st, en, yearly -> vm.saveHoliday(t, st, en, "personal", yearly = yearly); close() }, onDismiss = close)
        is PlanEdit.Birthday -> {
            val row by produceState<JsonObject?>(null, edit.id) { value = vm.row("birthdays", edit.id) }
            val b = row ?: return
            BirthdayDialog(b, onSave = { p, m, d, here, y -> vm.saveBirthday(p, m, d, here, id = edit.id, year = y); close() },
                onDelete = { vm.deleteRow("birthdays", edit.id); close() }, onDismiss = close)
        }
        is PlanEdit.Holiday -> {
            val row by produceState<JsonObject?>(null, edit.id) { value = vm.row("holidays", edit.id) }
            val h = row ?: return
            HolidayDialog(h, onSave = { t, st, en, yearly -> vm.saveHoliday(t, st, en, h.str("kind") ?: "personal", id = edit.id, yearly = yearly); close() },
                onDelete = { vm.deleteRow("holidays", edit.id); close() }, onDismiss = close)
        }
        is PlanEdit.Event -> {
            val event by produceState<JsonObject?>(null, edit.id) { value = vm.event(edit.id) }
            val e = event ?: return
            val target = "events:${edit.id}"
            val kind = if (e.str("source") == com.cahangir.launcher.core.cahangir.Timetable.SOURCE) ItemAlerts.Kind.LESSON else ItemAlerts.Kind.EVENT
            EventEditorDialog(e, edit.shownStart, edit.shownEnd, alert = overrides[target], alertDefault = def(kind),
                onSave = { s ->
                    vm.setItemAlert(target, s.alert)
                    val moved = s.start != edit.shownStart || s.end != edit.shownEnd
                    val save: () -> Unit = { vm.editEvent(edit.id, edit.shownStart, s.title, s.place, s.notes, s.weekly, s.start, s.end, s.onlyThis) }
                    if (moved) vm.saveIfFree(s.start, s.end, s.weekly && !s.onlyThis, edit.id, save = save, onDone = close,
                        moveTo = { at -> vm.editEvent(edit.id, edit.shownStart, s.title, s.place, s.notes, s.weekly, at, at + (s.end - s.start), s.onlyThis) })
                    else { save(); close() }
                },
                onDelete = { onlyThis -> vm.deleteEvent(edit.id, edit.shownStart, onlyThis); vm.setItemAlert(target, null); close() }, onDismiss = close)
        }
        is PlanEdit.Block -> {
            val target = "plan_blocks:${edit.id}"
            SessionEditorDialog(edit.title, edit.start, edit.end, overrides[target], def(ItemAlerts.Kind.SESSION),
                onSave = { start, end, rule -> vm.setItemAlert(target, rule); if (start != edit.start || end != edit.end) vm.moveBlockChecked(edit.id, start, end, close) else close() },
                onDelete = { vm.deleteBlock(edit.id); vm.setItemAlert(target, null); close() }, onDismiss = close)
        }
        is PlanEdit.NewTask -> {
            // onAlert runs just before onSave, so the new task's alert choice is known when it is created.
            val chosen = remember { mutableStateOf<ItemAlerts.Rule?>(null) }
            val remind = remember { mutableStateOf<Long?>(null) }
            TaskEditDialog(
                TaskItem("new", "", "medium", PlanCalendar.dayStart(edit.day) + 86_400_000L - 60_000L, done = false, pending = false, error = null),
                onSave = { title, deadline, priority, minutes -> vm.addTask(title, deadline, priority, minutes, chosen.value, remind.value); close() },
                onDelete = close, onDismiss = close, isNew = true,
                alert = null, alertDefault = def(ItemAlerts.Kind.DEADLINE), onAlert = { chosen.value = it },
                remindAt = null, onRemindAt = { remind.value = it }, dayOnlyMinute = dayOnly)
        }
        is PlanEdit.Task -> {
            val t = tasks.firstOrNull { it.id == edit.id } ?: return
            val target = "tasks:${t.id}"
            TaskEditDialog(t, onSave = { title, deadline, priority, minutes -> vm.updateTask(t.id, title, deadline, priority, minutes); close() },
                onDelete = { vm.deleteTask(t.id); vm.setItemAlert(target, null); vm.setTaskRemindAt(t.id, null); close() }, onDismiss = close,
                alert = overrides[target], alertDefault = def(ItemAlerts.Kind.DEADLINE), onAlert = { vm.setItemAlert(target, it) },
                remindAt = remindAt[t.id], onRemindAt = { if (it != remindAt[t.id]) vm.setTaskRemindAt(t.id, it) }, dayOnlyMinute = dayOnly)
        }
        is PlanEdit.NewReminder -> {
            var style by remember { mutableStateOf(ReminderStyle.DEFAULT) }
            ReminderEditDialog(ReminderItem("new", "", defaultStart(edit.day), null, done = false, notifyHere = true, otherOwners = 0, pending = false, error = null), onSave = { text, due -> vm.addReminder(text, due, style); close() },
                onDismiss = close, isNew = true, style = ReminderStyle.DEFAULT, onStyle = { style = it })
        }
        is PlanEdit.Reminder -> {
            val r = reminders.firstOrNull { it.id == edit.id } ?: return
            ReminderEditDialog(r, onSave = { text, due -> vm.moveReminder(r.id, text, due); close() }, onDismiss = close,
                style = styles[r.id] ?: ReminderStyle.DEFAULT, onStyle = { vm.setReminderStyle(r.id, it) },
                onDelete = { vm.deleteReminderNow(r.id); close() })
        }
    }
}

/** A new item on [day] starts at the next whole hour when that day is today, else at 09:00. */
internal fun defaultStart(day: Long, now: Long = System.currentTimeMillis()): Long {
    val d = PlanCalendar.dayStart(day)
    return if (d == PlanCalendar.dayStart(now)) {
        Calendar.getInstance().apply { timeInMillis = now; add(Calendar.HOUR_OF_DAY, 1); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    } else Calendar.getInstance().apply { timeInMillis = d; set(Calendar.HOUR_OF_DAY, 9) }.timeInMillis
}

// ---------------------------------------------------------------------------------------------------------------
// Dialogs. Same material as the rest of Cahangir: raised glass dialog, carved fields, chips as keys.

/** "+": what to add. "Tell Cahangir" keeps the old way (type or speak and Cahangir fills it in). */
@Composable
fun AddChooserDialog(onEvent: () -> Unit, onTask: () -> Unit, onReminder: () -> Unit, onAsk: () -> Unit, onDismiss: () -> Unit,
                     onLesson: (() -> Unit)? = null, onBirthday: (() -> Unit)? = null, onHoliday: (() -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(R.string.add_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                ChooserRow(CahangirIcons.Calendar, stringResource(R.string.add_event), stringResource(R.string.add_event_hint), onEvent)
                ChooserRow(CahangirIcons.Checklist, stringResource(R.string.add_task), stringResource(R.string.add_task_hint), onTask)
                ChooserRow(CahangirIcons.Timer, stringResource(R.string.add_reminder), stringResource(R.string.add_reminder_hint), onReminder)
                onLesson?.let { ChooserRow(CahangirIcons.History, stringResource(R.string.add_lesson), stringResource(R.string.add_lesson_hint), it) }
                onBirthday?.let { ChooserRow(CahangirIcons.Bell, stringResource(R.string.add_birthday), stringResource(R.string.add_birthday_hint), it) }
                onHoliday?.let { ChooserRow(CahangirIcons.Moon, stringResource(R.string.add_holiday), stringResource(R.string.add_holiday_hint), it) }
                ChooserRow(CahangirIcons.Sparkle, stringResource(R.string.add_ask), stringResource(R.string.add_ask_hint), onAsk)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ChooserRow(icon: ImageVector, title: String, hint: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Row(Modifier.fillMaxWidth().glass(shape, level = GlassLevel.Raised).clip(shape).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = Spacing.l, vertical = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = CahangirColors.Accent)
        Column(Modifier.weight(1f).padding(start = Spacing.m)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        }
    }
}

/** The alert of one item: the default (named), off, at the start or N minutes before; then ring or notification. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertChooser(rule: ItemAlerts.Rule?, default: ItemAlerts.Rule?, title: String? = null, onChange: (ItemAlerts.Rule?) -> Unit) {
    val shown = rule ?: default ?: ItemAlerts.Rule.OFF
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title ?: stringResource(R.string.alert_title), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            // With no default (the settings page sets the defaults themselves) there is no "Default" chip.
            if (default != null) ChoiceChip(stringResource(R.string.alert_default, ruleText(default)), rule == null, { onChange(null) })
            ChoiceChip(stringResource(R.string.alert_off), rule == ItemAlerts.Rule.OFF, { onChange(ItemAlerts.Rule.OFF) })
            ItemAlerts.OFFSETS.forEach { m ->
                ChoiceChip(offsetText(m), rule != null && rule.offsetMinutes == m, { onChange(ItemAlerts.Rule(m, shown.style)) })
            }
        }
        if (shown.on) FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            val base = shown.offsetMinutes
            ChoiceChip(stringResource(R.string.alert_style_default), shown.style == ReminderStyle.DEFAULT, { onChange(ItemAlerts.Rule(base, ReminderStyle.DEFAULT)) })
            ChoiceChip(stringResource(R.string.alert_style_ring), shown.style == ReminderStyle.ALARM, { onChange(ItemAlerts.Rule(base, ReminderStyle.ALARM)) })
            ChoiceChip(stringResource(R.string.alert_style_notify), shown.style == ReminderStyle.NOTIFICATION, { onChange(ItemAlerts.Rule(base, ReminderStyle.NOTIFICATION)) })
        }
    }
}

@Composable
internal fun ruleText(r: ItemAlerts.Rule): String = r.offsetMinutes?.let { offsetText(it) } ?: stringResource(R.string.alert_off)

@Composable
private fun offsetText(m: Int): String = if (m == 0) stringResource(R.string.alert_at_start) else stringResource(R.string.alert_before, m)

/** What the event editor saves. [onlyThis]: a weekly event's new time is for the shown week only. */
class EventSave(val title: String, val place: String, val notes: String, val weekly: Boolean, val start: Long, val end: Long,
                val onlyThis: Boolean, val alert: ItemAlerts.Rule?)

/**
 * A new event ([event] null) or one from the calendar. For a weekly event the time can change for this day only or
 * for every week; title, place and notes always belong to the whole event. Delete asks the same for a weekly one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventEditorDialog(event: JsonObject?, shownStart: Long, shownEnd: Long, alert: ItemAlerts.Rule?, alertDefault: ItemAlerts.Rule,
                      onSave: (EventSave) -> Unit, onDelete: (onlyThis: Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val recurring = event != null && ItemAlerts.recurrence(event) != null
    var title by remember(event) { mutableStateOf(event?.str("title") ?: "") }
    var place by remember(event) { mutableStateOf(event?.str("location") ?: "") }
    var notes by remember(event) { mutableStateOf(event?.str("notes") ?: "") }
    var weekly by remember(event) { mutableStateOf(recurring) }
    var start by remember(event) { mutableStateOf(shownStart) }
    var end by remember(event) { mutableStateOf(maxOf(shownEnd, shownStart + 15 * 60_000L)) }
    var onlyThis by remember(event) { mutableStateOf(false) }
    var rule by remember(event) { mutableStateOf(alert) }
    var askDelete by remember { mutableStateOf(false) }
    val timeChanged = start != shownStart || end != shownEnd
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(if (event == null) R.string.event_new_title else R.string.event_edit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirField(title, { title = it }, stringResource(R.string.event_name))
                FieldLabel(R.string.event_date)
                OutlinePill(DateFormat.format("EEEE, d MMMM", Date(start)).toString(), {
                    pickDate(context, start) { day -> val len = end - start; start = onDay(start, day); end = start + len }
                })
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Column(Modifier.weight(1f)) {
                        FieldLabel(R.string.event_starts)
                        OutlinePill(clockText(context, start), { pickTime(context, start) { t -> val len = end - start; start = t; end = t + len } })
                    }
                    Column(Modifier.weight(1f)) {
                        FieldLabel(R.string.event_ends)
                        OutlinePill(clockText(context, end), { pickTime(context, end) { t -> end = if (t <= start) t + 86_400_000L else t } })
                    }
                }
                if (end <= start) Text(stringResource(R.string.event_end_before_start), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                CahangirField(place, { place = it }, stringResource(R.string.event_place))
                CahangirField(notes, { notes = it }, stringResource(R.string.event_notes))
                ChoiceChip(stringResource(R.string.event_weekly), weekly, { weekly = !weekly }, role = Role.Checkbox)
                if (recurring && weekly && timeChanged) {
                    FieldLabel(R.string.event_scope_title)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ChoiceChip(stringResource(R.string.event_scope_this), onlyThis, { onlyThis = true })
                        ChoiceChip(stringResource(R.string.event_scope_all), !onlyThis, { onlyThis = false })
                    }
                }
                AlertChooser(rule, alertDefault) { rule = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(EventSave(title, place, notes, weekly, start, end, onlyThis, rule)) }, enabled = title.isNotBlank() && end > start) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            Row {
                if (event != null) TextButton(onClick = { if (recurring) askDelete = true else onDelete(false) }) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
    if (askDelete) ScopeDialog(stringResource(R.string.delete), stringResource(R.string.delete_scope_body),
        thisLabel = stringResource(R.string.delete_only_this), allLabel = stringResource(R.string.delete_all),
        onThis = { askDelete = false; onDelete(true) }, onAll = { askDelete = false; onDelete(false) }, onDismiss = { askDelete = false })
}

/** A study session: its time, length and alert. A session moved by hand is pinned so the next plan keeps it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionEditorDialog(title: String, shownStart: Long, shownEnd: Long, alert: ItemAlerts.Rule?, alertDefault: ItemAlerts.Rule,
                        onSave: (start: Long, end: Long, alert: ItemAlerts.Rule?) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var start by remember { mutableStateOf(shownStart) }
    var minutes by remember { mutableStateOf(((shownEnd - shownStart) / 60_000L).toInt().coerceAtLeast(15)) }
    var rule by remember { mutableStateOf(alert) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(R.string.session_edit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                FieldLabel(R.string.event_starts)
                OutlinePill(DateFormat.format("EEE d MMM", Date(start)).toString() + "  " + clockText(context, start), {
                    pickDate(context, start) { day -> start = onDay(start, day); pickTime(context, start) { start = it } }
                })
                FieldLabel(R.string.session_length)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    (listOf(15, 30, 45, 60, 90, 120, 180) + minutes).distinct().sorted().forEach { m ->
                        ChoiceChip(if (m >= 60) stringResource(R.string.plan_hours_minutes, m / 60, m % 60) else stringResource(R.string.plan_minutes, m),
                            minutes == m, { minutes = m })
                    }
                }
                Text(stringResource(R.string.session_pinned_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                AlertChooser(rule, alertDefault) { rule = it }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(start, start + minutes * 60_000L, rule) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** "Only this day / Every week" for a weekly event (moving or deleting it). */
@Composable
fun ScopeDialog(title: String, body: String, thisLabel: String, allLabel: String, onThis: () -> Unit, onAll: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary) },
        confirmButton = {
            Row {
                TextButton(onClick = onThis) { Text(thisLabel) }
                TextButton(onClick = onAll) { Text(allLabel) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FieldLabel(res: Int) =
    Text(stringResource(res), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary, modifier = Modifier.padding(top = Spacing.xs))

private fun clockText(context: Context, ms: Long): String = DateFormat.getTimeFormat(context).format(Date(ms))

/** [time]'s clock time on [day] (local). */
internal fun onDay(time: Long, day: Long): Long {
    val t = Calendar.getInstance().apply { timeInMillis = time }
    return Calendar.getInstance().apply {
        timeInMillis = day
        set(Calendar.HOUR_OF_DAY, t.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, t.get(Calendar.MINUTE))
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun pickDate(context: Context, initial: Long, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initial }
    DatePickerDialog(context, { _, y, m, d ->
        onPicked(Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis)
    }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
}

private fun pickTime(context: Context, initial: Long, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initial }
    TimePickerDialog(context, { _, h, min ->
        cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, min); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        onPicked(cal.timeInMillis)
    }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), DateFormat.is24HourFormat(context)).show()
}

/** The new or moved event's time already has something: replace it, pick another time, or don't save. */
@Composable
private fun ClashDialog(p: CahangirViewModel.ClashPrompt, onReplace: () -> Unit, onNextFree: () -> Unit, onChangeTime: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val fmt = android.text.format.DateFormat.getTimeFormat(context)
    GlassDialog(stringResource(R.string.clash_title), onChangeTime, tag = "clash") { accent, companion ->
        Text(stringResource(R.string.clash_title), style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.m))
        p.clashes.take(6).forEach { c ->
            val day = java.time.Instant.ofEpochMilli(c.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                .format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
            com.cahangir.launcher.feature.focus.RaisedPanel(Modifier.padding(vertical = Spacing.xs)) {
                Column(Modifier.fillMaxWidth()) {
                    Text(c.title.ifBlank { "…" }, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                    Text("$day ${fmt.format(java.util.Date(c.start))}–${fmt.format(java.util.Date(c.end))}",
                        style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
        Text(stringResource(when { !p.canReplace -> R.string.clash_body_session; p.newWeekly -> R.string.clash_body_weekly; else -> R.string.clash_body }),
            style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.l))
        p.nextFree?.let { at ->
            val day = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val today = java.time.LocalDate.now()
            val whenText = if (day == today) fmt.format(java.util.Date(at))
                else day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)) + " " + fmt.format(java.util.Date(at))
            LitKey(stringResource(R.string.clash_next_free, whenText), onNextFree, accent, companion, icon = CahangirIcons.Timer)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
        }
        if (p.canReplace) {
            if (p.nextFree == null) LitKey(stringResource(R.string.clash_replace), onReplace, accent, companion, icon = CahangirIcons.Checklist)
            else com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.clash_replace), onReplace, Modifier.fillMaxWidth(), icon = CahangirIcons.Checklist, fill = true)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.clash_change_time), onChangeTime, Modifier.weight(1f), fill = true)
            com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.cancel), onCancel, Modifier.weight(1f), fill = true)
        }
    }
}
