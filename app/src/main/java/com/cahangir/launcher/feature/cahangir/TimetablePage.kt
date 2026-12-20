package com.cahangir.launcher.feature.cahangir

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.Timetable
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.EmptyState
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/** Weekly classes; a photo of the timetable is read on the phone and checked by the user before it replaces the old one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimetablePage(vm: CahangirViewModel, onBack: () -> Unit) {
    val ui by vm.timetable.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.onPageOpened(); vm.refreshTimetable() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.readTimetablePhoto(uri) }
    var editing by remember { mutableStateOf<Timetable.Cell?>(null) }
    var confirmCleanup by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Pair<Timetable.Lesson, String>?>(null) }
    // Editing by hand: a lesson opened (its id, or null for a new one on a day), the paste box, the clear-all question.
    var lessonEdit by remember { mutableStateOf<Triple<String?, Timetable.Lesson?, Int?>?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    OverlaySurface {
        PanelHeader(stringResource(R.string.timetable_title), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            val draft = ui.draft
            if (draft == null) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        PillButton(stringResource(if (ui.reading) R.string.timetable_reading else R.string.timetable_from_photo),
                            { if (!ui.reading) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        OutlinePill(stringResource(R.string.lesson_add), { lessonEdit = Triple(null, null, java.time.LocalDate.now().dayOfWeek.value.coerceAtMost(5)) }, icon = CahangirIcons.Plus)
                        OutlinePill(stringResource(R.string.timetable_paste_new), { pasting = !pasting }, icon = CahangirIcons.Edit)
                        ui.history.firstOrNull()?.let { (_, previous) -> OutlinePill(stringResource(R.string.timetable_restore), { vm.restoreTimetable(previous) }, icon = CahangirIcons.Undo) }
                        if (ui.lessons.isNotEmpty()) OutlinePill(stringResource(R.string.timetable_clear), { confirmClear = true }, icon = CahangirIcons.Trash)
                    }
                }
                if (pasting) item { ImportFromClaude(vm, links = null, forTimetable = true) }
                if (ui.failed) item { Text(stringResource(R.string.timetable_read_failed), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger) }
                val cleanup = ui.cleanup
                if (cleanup.isNotEmpty()) item {
                    GlassCard(contentPadding = PaddingValues(Spacing.l)) {
                        Text(stringResource(R.string.timetable_clash_title, cleanup.size), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                        Text(stringResource(R.string.timetable_clash_body), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                        cleanup.forEach { s ->
                            val l = s.lesson
                            Text("− ${l.title} · ${dayShort(l.day)} ${clock(l.start)}–${clock(l.end)}${l.room?.let { " · $it" }.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextPrimary)
                        }
                        Row(Modifier.padding(top = Spacing.m)) { PillButton(stringResource(R.string.timetable_clash_remove, cleanup.size), { confirmCleanup = true }) }
                    }
                }
                if (ui.lessons.isEmpty()) {
                    item { EmptyState(CahangirIcons.Timer, stringResource(R.string.timetable_empty), stringResource(R.string.timetable_empty_body)) }
                } else {
                    nextLesson(ui.lessons)?.let { (lesson, today) -> item { NextClass(lesson, today) } }
                    ui.lessons.groupBy { it.day }.forEach { (day, lessons) ->
                        item(key = "d$day") { SectionLabel(dayName(day), Modifier.padding(top = Spacing.m)) }
                        items(lessons, key = { "l${it.day}-${it.start}-${it.title}-${it.week}" }) { l ->
                            val id = ui.saved.firstOrNull { it.lesson == l }?.id
                            LessonRow(l, onRemove = id?.let { { removing = l to it } }, onEdit = id?.let { { lessonEdit = Triple(it, l, l.day) } })
                        }
                        item(key = "add$day") {
                            TextButton({ lessonEdit = Triple(null, null, day) }) { Text(stringResource(R.string.lesson_add_on, dayName(day))) }
                        }
                    }
                }
            } else if (draft.cells.isEmpty()) {
                item { EmptyState(CahangirIcons.Timer, stringResource(R.string.timetable_none_found), stringResource(R.string.timetable_none_found_body)) }
                item { OutlinePill(stringResource(R.string.close), vm::discardTimetableDraft) }
            } else {
                item {
                    Text(stringResource(R.string.timetable_check_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                    val open = draft.cells.count { TimetableUi.key(it) !in ui.choice }
                    Text(stringResource(R.string.timetable_check_body, draft.cells.size, open), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                }
                draft.cells.groupBy { it.day }.forEach { (day, cells) ->
                    item(key = "dd$day") { SectionLabel(dayName(day), Modifier.padding(top = Spacing.m)) }
                    items(cells, key = { "c" + TimetableUi.key(it) }) { cell ->
                        DraftCell(cell, ui.choice[TimetableUi.key(cell)], ui.titles[TimetableUi.key(cell)],
                            onChoose = { vm.chooseTimetableOption(cell, it) }, onEdit = { editing = cell })
                    }
                }
                item {
                    val chosen = ui.chosen()
                    GlassCard(contentPadding = PaddingValues(Spacing.l)) {
                        if (chosen == null) {
                            Text(stringResource(R.string.timetable_choose_all), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                        } else {
                            val d = Timetable.diff(ui.lessons, chosen)
                            Text(stringResource(R.string.timetable_changes, d.added.size, d.removed.size, d.timeChanged.size, d.roomChanged.size, d.unchanged.size),
                                style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary)
                            (d.timeChanged + d.roomChanged).take(10).forEach { (a, b) ->
                                Text("• ${b.title}: ${dayShort(a.day)} ${clock(a.start)} ${a.room.orEmpty()} → ${dayShort(b.day)} ${clock(b.start)} ${b.room.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                            }
                            d.removed.take(10).forEach { Text("− ${it.title} (${dayShort(it.day)} ${clock(it.start)})", style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.m)) {
                            if (chosen != null) PillButton(stringResource(R.string.timetable_save), vm::saveTimetableDraft)
                            OutlinePill(stringResource(R.string.plan_discard), vm::discardTimetableDraft)
                        }
                    }
                }
            }
        }
    }
    lessonEdit?.let { (id, lesson, day) -> LessonEditorHost(vm, id, lesson, day) { lessonEdit = null } }
    if (confirmClear) {
        val title = stringResource(R.string.timetable_clear_confirm, ui.lessons.size)
        GlassDialog(title, { confirmClear = false }, tag = "timetable-clear") { accent, companion ->
            GlassDialogHeading(title, stringResource(R.string.timetable_clear_body))
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.cancel), { confirmClear = false }, accent, companion, icon = null)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
            com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.timetable_clear), { vm.clearTimetable(); confirmClear = false },
                Modifier.fillMaxWidth(), icon = CahangirIcons.Trash, fill = true)
        }
    }
    if (confirmCleanup) {
        val ids = ui.cleanup.map { it.id }
        val title = stringResource(R.string.timetable_clash_confirm, ids.size)
        GlassDialog(title, { confirmCleanup = false }, tag = "timetable-cleanup") { accent, companion ->
            GlassDialogHeading(title, stringResource(R.string.timetable_clash_confirm_body))
            ui.cleanup.take(8).forEach { saved ->
                com.cahangir.launcher.feature.focus.RaisedPanel(Modifier.padding(vertical = Spacing.xs)) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(saved.lesson.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                        Text("${dayName(saved.lesson.day)} ${clock(saved.lesson.start)}–${clock(saved.lesson.end)}",
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                    }
                }
            }
            if (ids.size > 8) Text("+${ids.size - 8}", style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.cancel), { confirmCleanup = false }, accent, companion, icon = null)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
            com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.timetable_clash_remove, ids.size), { vm.removeLessons(ids); confirmCleanup = false },
                Modifier.fillMaxWidth(), icon = CahangirIcons.Trash, fill = true)
        }
    }
    removing?.let { (l, id) ->
        val title = stringResource(R.string.timetable_remove_one, l.title)
        GlassDialog(title, { removing = null }, tag = "timetable-remove") { accent, companion ->
            GlassDialogHeading(title, "${dayName(l.day)} ${clock(l.start)}–${clock(l.end)}")
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.cancel), { removing = null }, accent, companion, icon = null)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
            com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.timetable_remove), { vm.removeLessons(listOf(id)); removing = null },
                Modifier.fillMaxWidth(), icon = CahangirIcons.Trash, fill = true)
        }
    }
    editing?.let { cell ->
        val current = ui.titles[TimetableUi.key(cell)] ?: cell.options.getOrNull(ui.choice[TimetableUi.key(cell)] ?: 0)?.title.orEmpty()
        var text by remember(cell) { mutableStateOf(current) }
        val title = stringResource(R.string.timetable_edit_name)
        GlassDialog(title, { editing = null }, tag = "timetable-name") { accent, companion ->
            GlassDialogHeading(title, null)
            CahangirField(text, { text = it }, title)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.l))
            if (text.isNotBlank()) LitKey(stringResource(R.string.save), { vm.editTimetableTitle(cell, text); editing = null }, accent, companion, icon = CahangirIcons.Check)
            androidx.compose.foundation.layout.Spacer(Modifier.height(Spacing.s))
            com.cahangir.launcher.designsystem.Keycap(stringResource(R.string.cancel), { editing = null }, Modifier.fillMaxWidth(), fill = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftCell(cell: Timetable.Cell, choice: Int?, editedTitle: String?, onChoose: (Int) -> Unit, onEdit: () -> Unit) {
    val shown = cell.options.getOrNull(choice ?: 0)
    GlassCard(contentPadding = PaddingValues(Spacing.m), onClick = onEdit) {
        Text("${clock(cell.start)}–${clock(cell.end)}", style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent)
        Text(editedTitle ?: shown?.title.orEmpty(), style = MaterialTheme.typography.bodyLarge,
            color = if (choice == -1) CahangirColors.TextMuted else CahangirColors.TextPrimary)
        if (cell.flags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = Spacing.xs)) {
            if (Timetable.Flag.MULTIPLE_OPTIONS in cell.flags) StatusChip(stringResource(R.string.timetable_flag_choose), emphasized = choice == null)
            if (Timetable.Flag.UNCLEAR_LETTERS in cell.flags && editedTitle == null) StatusChip(stringResource(R.string.timetable_flag_unclear), emphasized = true)
            if (Timetable.Flag.NO_ROOM in cell.flags) StatusChip(stringResource(R.string.timetable_flag_no_room))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = Spacing.s)) {
            cell.options.forEachIndexed { i, o ->
                val label = listOfNotNull(o.kind, o.room, o.teacher).joinToString(" · ").ifBlank { o.title.take(24) }
                ChoiceChip(label, choice == i, { onChoose(i) }, role = Role.RadioButton)
            }
            ChoiceChip(stringResource(R.string.timetable_not_mine), choice == -1, { onChoose(-1) }, role = Role.RadioButton)
        }
    }
}

@Composable
private fun LessonRow(l: Timetable.Lesson, onRemove: (() -> Unit)? = null, onEdit: (() -> Unit)? = null) {
    GlassCard(contentPadding = PaddingValues(Spacing.m), onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${clock(l.start)}\n${clock(l.end)}", style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent, modifier = Modifier.width(56.dp))
            Column(Modifier.weight(1f)) {
                Text(l.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                val week = when (l.week) {
                    Timetable.WEEK_UPPER -> stringResource(R.string.import_week_upper)
                    Timetable.WEEK_LOWER -> stringResource(R.string.import_week_lower)
                    else -> null
                }
                val meta = listOfNotNull(l.kind, l.room, l.teacher, week).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
            }
            if (onRemove != null) com.cahangir.launcher.designsystem.IconAction(CahangirIcons.Trash, stringResource(R.string.timetable_remove), onRemove)
        }
    }
}

@Composable
private fun NextClass(l: Timetable.Lesson, today: Boolean) {
    GlassCard(contentPadding = PaddingValues(Spacing.l)) {
        Text(stringResource(R.string.timetable_next), style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent)
        Text(l.title, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
        Text(listOfNotNull(if (today) null else dayName(l.day), "${clock(l.start)}–${clock(l.end)}", l.room).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
    }
}

/** The next class from now (this week, wrapping to next week); second = it is today. */
private fun nextLesson(lessons: List<Timetable.Lesson>): Pair<Timetable.Lesson, Boolean>? {
    val now = LocalDateTime.now()
    val today = now.dayOfWeek.value; val minute = now.hour * 60 + now.minute
    fun distance(l: Timetable.Lesson): Int = ((l.day - today + 7) % 7) * 1440 + l.end - minute
    return lessons.filter { distance(it) > 0 || (it.day != today) }.minByOrNull { val d = distance(it); if (d <= 0) d + 7 * 1440 else d }
        ?.let { it to (it.day == today && it.end > minute) }
}

private fun dayName(day: Int) = DayOfWeek.of(day).getDisplayName(TextStyle.FULL, Locale.getDefault()).replaceFirstChar { it.uppercase() }
private fun dayShort(day: Int) = DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, Locale.getDefault())
private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
