package com.cahangir.launcher.feature.cahangir

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.SmartKinds
import com.cahangir.launcher.core.cahangir.Timetable
import com.cahangir.launcher.core.cahangir.flag
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/*
 * Editors for what the calendar holds besides events, tasks and reminders: birthdays, holidays and lessons. Every one of
 * them can be added from nothing, opened, changed and deleted by hand (the user's rule, 2026-12-20: "everything I can
 * see, I can edit, without writing code"). Same material as the other editors: raised dialog, carved fields, keys.
 */

private fun monthName(m: Int) = java.time.Month.of(m).getDisplayName(TextStyle.FULL, Locale.getDefault())
private fun hm(min: Int) = "%02d:%02d".format(min / 60, min % 60)

/** A birthday: name, day and month, an optional birth year; [initial] null = a new one (on [initialDate] if given). */
@Composable
internal fun BirthdayDialog(initial: JsonObject? = null, initialDate: LocalDate? = null,
                            onSave: (person: String, month: Int, day: Int, here: Boolean, year: Int?) -> Unit,
                            onDelete: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var person by remember { mutableStateOf(initial?.str("person").orEmpty()) }
    var date by remember {
        mutableStateOf(initial?.let { b ->
            val m = b.long("month")?.toInt(); val d = b.long("day")?.toInt()
            if (m != null && d != null) runCatching { LocalDate.of(b.long("year")?.toInt() ?: 2000, m, d) }.getOrNull() else null
        } ?: initialDate)
    }
    var withYear by remember { mutableStateOf(initial?.long("year") != null) }
    var here by remember { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(if (initial == null) R.string.workspace_add_birthday else R.string.edit_birthday)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(person, { person = it }, stringResource(R.string.workspace_person))
                OutlinePill(date?.let { "${it.dayOfMonth} ${monthName(it.monthValue)}${if (withYear) " ${it.year}" else ""}" } ?: stringResource(R.string.workspace_pick_date), {
                    val d = date ?: LocalDate.now()
                    DatePickerDialog(context, { _, y, m, dd -> date = LocalDate.of(y, m + 1, dd) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }, icon = CahangirIcons.Calendar)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.birthday_keep_year), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(withYear, { withYear = it })
                }
                if (initial == null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.workspace_alerts_here_long), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(here, { here = it })
                }
                if (onDelete != null) TextButton({ confirmDelete = true }) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
            }
        },
        confirmButton = {
            TextButton({ date?.let { onSave(person.trim(), it.monthValue, it.dayOfMonth, here, it.year.takeIf { withYear }) } },
                enabled = person.isNotBlank() && date != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (confirmDelete && onDelete != null) ConfirmDelete(person, { confirmDelete = false }, onDelete)
}

/** A holiday: name, first day, optional last day, every year or once; [initial] null = a new one. */
@Composable
internal fun HolidayDialog(initial: JsonObject? = null, initialDate: LocalDate? = null,
                           onSave: (title: String, start: String, end: String?, yearly: Boolean) -> Unit,
                           onDelete: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.str("title").orEmpty()) }
    var start by remember { mutableStateOf(initial?.str("start_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: initialDate) }
    var end by remember { mutableStateOf(initial?.str("end_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    var yearly by remember { mutableStateOf(initial?.flag("yearly") ?: false) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun pick(at: LocalDate?, set: (LocalDate) -> Unit) {
        val d = at ?: LocalDate.now()
        DatePickerDialog(context, { _, y, m, dd -> set(LocalDate.of(y, m + 1, dd)) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(if (initial == null) R.string.workspace_add_holiday else R.string.edit_holiday)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(title, { title = it }, stringResource(R.string.workspace_holiday_name))
                OutlinePill(start?.toString() ?: stringResource(R.string.workspace_first_day), { pick(start) { start = it } }, icon = CahangirIcons.Calendar)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    OutlinePill(end?.toString() ?: stringResource(R.string.workspace_last_day_optional), { pick(end ?: start) { end = it } }, icon = CahangirIcons.Calendar)
                    if (end != null) TextButton({ end = null }) { Text(stringResource(R.string.holiday_one_day)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.holiday_every_year), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(yearly, { yearly = it })
                }
                if (onDelete != null) TextButton({ confirmDelete = true }) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
            }
        },
        confirmButton = {
            TextButton({ start?.let { s -> onSave(title.trim(), s.toString(), end?.takeIf { it.isAfter(s) }?.toString(), yearly) } },
                enabled = title.isNotBlank() && start != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (confirmDelete && onDelete != null) ConfirmDelete(title, { confirmDelete = false }, onDelete)
}

/** One lesson by hand: subject, weekday, start and end, room, type (M/S/L), teacher, every / upper / lower week. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LessonDialog(initial: Timetable.Lesson?, initialDay: Int?, onSave: (Timetable.Lesson, ItemAlerts.Rule?) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit,
                          /** How this lesson is told; [sounds] null hides the choice. */ alert: ItemAlerts.Rule? = null, sounds: KindSounds? = null) {
    val context = LocalContext.current
    var rule by remember { mutableStateOf(alert) }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var day by remember { mutableStateOf(initial?.day ?: initialDay ?: 1) }
    var start by remember { mutableStateOf(initial?.start ?: 9 * 60) }
    var end by remember { mutableStateOf(initial?.end ?: (9 * 60 + 80)) }
    var room by remember { mutableStateOf(initial?.room.orEmpty()) }
    var kind by remember { mutableStateOf(initial?.kind) }
    var teacher by remember { mutableStateOf(initial?.teacher.orEmpty()) }
    var week by remember { mutableStateOf(initial?.week) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun pick(minute: Int, set: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, minute / 60, minute % 60, android.text.format.DateFormat.is24HourFormat(context)).show()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(if (initial == null) R.string.lesson_add else R.string.lesson_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(title, { title = it }, stringResource(R.string.lesson_subject))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    (1..7).forEach { d -> ChoiceChip(DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, Locale.getDefault()), day == d, { day = d }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    OutlinePill(hm(start), { pick(start) { s -> val len = end - start; start = s; if (end <= s) end = (s + len.coerceAtLeast(30)).coerceAtMost(24 * 60 - 1) } }, icon = CahangirIcons.Timer)
                    OutlinePill(hm(end), { pick(end) { end = it } }, icon = CahangirIcons.Timer)
                }
                CahangirTextField(room, { room = it }, stringResource(R.string.lesson_room))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    ChoiceChip(stringResource(R.string.lesson_kind_none), kind == null, { kind = null })
                    listOf("M" to R.string.lesson_kind_m, "S" to R.string.lesson_kind_s, "L" to R.string.lesson_kind_l).forEach { (k, res) ->
                        ChoiceChip(stringResource(res), kind == k, { kind = k })
                    }
                }
                CahangirTextField(teacher, { teacher = it }, stringResource(R.string.lesson_teacher))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    ChoiceChip(stringResource(R.string.lesson_every_week), week == null, { week = null })
                    ChoiceChip(stringResource(R.string.import_week_upper), week == Timetable.WEEK_UPPER, { week = Timetable.WEEK_UPPER })
                    ChoiceChip(stringResource(R.string.import_week_lower), week == Timetable.WEEK_LOWER, { week = Timetable.WEEK_LOWER })
                }
                if (sounds != null) AlertChooser(rule, ItemAlerts.Kind.LESSON, sounds) { rule = it }
                if (end <= start) Text(stringResource(R.string.lesson_end_after_start), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                if (onDelete != null) TextButton({ confirmDelete = true }) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
            }
        },
        confirmButton = {
            TextButton({
                onSave(Timetable.Lesson(day, start, end, title.trim(), kind, room.trim().takeIf { it.isNotEmpty() }, teacher.trim().takeIf { it.isNotEmpty() }, week), rule)
            }, enabled = title.isNotBlank() && end > start) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (confirmDelete && onDelete != null) ConfirmDelete(title, { confirmDelete = false }, onDelete)
}

/**
 * Opens [LessonDialog] and saves through the ViewModel. A lesson that would be in class at the same time as another one
 * asks first (two classes are never at once) and, if kept, replaces it. [id] null = a new lesson.
 */
@Composable
internal fun LessonEditorHost(vm: CahangirViewModel, id: String?, lesson: Timetable.Lesson?, day: Int?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val defaults by vm.itemAlertDefaults.collectAsStateWithLifecycle()
    val overrides by vm.itemAlertOverrides.collectAsStateWithLifecycle()
    var clash by remember { mutableStateOf<Triple<Timetable.Lesson, ItemAlerts.Rule?, List<Timetable.Saved>>?>(null) }
    LessonDialog(lesson, day, onSave = { l, rule ->
        scope.launch {
            val clashes = vm.lessonClashes(l, id)
            if (clashes.isEmpty()) { vm.saveLesson(id, l, emptyList(), rule); onDone() } else clash = Triple(l, rule, clashes)
        }
    }, onDelete = id?.let { { vm.removeLessons(listOf(it)); onDone() } }, onDismiss = onDone,
        alert = id?.let { overrides["events:$it"] }, sounds = remember(defaults) { KindSounds(defaults) })
    clash?.let { (l, rule, list) ->
        val title = stringResource(R.string.lesson_clash_title)
        GlassDialog(title, { clash = null }, tag = "lesson-clash") { accent, companion ->
            GlassDialogHeading(title, stringResource(R.string.lesson_clash_body))
            list.take(6).forEach { s ->
                com.cahangir.launcher.feature.focus.RaisedPanel(Modifier.padding(vertical = Spacing.xs)) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(s.lesson.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                        Text("${DayOfWeek.of(s.lesson.day).getDisplayName(TextStyle.FULL, Locale.getDefault())} ${hm(s.lesson.start)}–${hm(s.lesson.end)}",
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.clash_replace), { vm.saveLesson(id, l, list.map { it.id }, rule); clash = null; onDone() }, accent, companion, icon = CahangirIcons.Checklist)
            Spacer(Modifier.height(Spacing.s))
            Keycap(stringResource(R.string.clash_change_time), { clash = null }, Modifier.fillMaxWidth(), fill = true)
        }
    }
}

/** "Delete X?" before anything is deleted from an editor. */
@Composable
internal fun ConfirmDelete(name: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val title = stringResource(R.string.delete_named, name.ifBlank { "…" })
    GlassDialog(title, onDismiss, tag = "confirm-delete") { accent, companion ->
        GlassDialogHeading(title, null)
        Spacer(Modifier.height(Spacing.l))
        LitKey(stringResource(R.string.cancel), onDismiss, accent, companion, icon = null)
        Spacer(Modifier.height(Spacing.s))
        Keycap(stringResource(R.string.delete), { onDelete(); onDismiss() }, Modifier.fillMaxWidth(), icon = CahangirIcons.Trash, fill = true)
    }
}

/** One action in an item's long-press menu. */
internal class MenuAction(val label: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

/** A calendar item's menu (long press): the item's name and its actions as keys, the danger one last. */
@Composable
internal fun ItemMenu(title: String, actions: List<MenuAction>, onDismiss: () -> Unit) {
    GlassDialog(title, onDismiss, tag = "item-menu") { _, _ ->
        GlassDialogHeading(title, null)
        Spacer(Modifier.height(Spacing.m))
        actions.forEach { a ->
            // The action first: one that asks something ("Delete?") keeps the menu's owner on screen for its question.
            Keycap(a.label, { a.onClick(); onDismiss() }, Modifier.fillMaxWidth().padding(vertical = Spacing.xs), icon = a.icon, fill = true)
        }
    }
}

/**
 * Birthdays and holidays that were saved as tasks, events or reminders (before Cahangir knew them, or added another
 * way): one card that names them and moves them to Birthdays / Holidays after the user's tap.
 */
@Composable
internal fun MisfiledCard(vm: CahangirViewModel) {
    val list by vm.misfiled.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.checkMisfiled() }
    if (list.isEmpty()) return
    val context = LocalContext.current
    val birthdays = list.count { it.guess.kind == SmartKinds.Kind.BIRTHDAY }
    val holidays = list.size - birthdays
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.misfiled_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        Text(listOfNotNull(
            if (birthdays > 0) pluralStringResource(R.plurals.misfiled_birthdays, birthdays, birthdays) else null,
            if (holidays > 0) pluralStringResource(R.plurals.misfiled_holidays, holidays, holidays) else null,
        ).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        list.take(6).forEach { m ->
            Text("• ${m.title} → ${if (m.guess.kind == SmartKinds.Kind.BIRTHDAY) m.guess.name else stringResource(R.string.workspace_holidays)} · ${m.date.dayOfMonth} ${monthName(m.date.monthValue)}",
                style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        }
        if (list.size > 6) Text("+${list.size - 6}", style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        Spacer(Modifier.height(Spacing.s))
        PillButton(stringResource(R.string.misfiled_move), { vm.fileMisfiled(com.cahangir.launcher.data.cahangir.ReminderAlarms.notificationsAllowed(context)) })
    }
}
