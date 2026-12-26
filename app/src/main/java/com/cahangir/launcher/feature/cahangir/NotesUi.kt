package com.cahangir.launcher.feature.cahangir

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.CalendarNote
import com.cahangir.launcher.core.cahangir.CalendarNotes
import com.cahangir.launcher.core.cahangir.NoteTarget
import com.cahangir.launcher.core.cahangir.PlanCalendar
import com.cahangir.launcher.data.cahangir.ReminderItem
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import java.util.Date

/** What a note written in [edit]'s editor is about; null for a new item, or one with no place in the calendar. */
internal fun noteTarget(edit: PlanEdit, tasks: List<TaskItem>, reminders: List<ReminderItem>): NoteTarget? = when (edit) {
    is PlanEdit.Event -> NoteTarget("events", edit.id, edit.title, edit.shownStart, edit.shownEnd, false, "event")
    is PlanEdit.Block -> NoteTarget("plan_blocks", edit.id, edit.title, edit.start, edit.end, false, "block")
    is PlanEdit.Task -> tasks.firstOrNull { it.id == edit.id }?.let { t ->
        t.deadline?.let { NoteTarget("tasks", t.id, t.title, it, it, PlanCalendar.isDayOnly(it), "deadline") }
    }
    is PlanEdit.Reminder -> reminders.firstOrNull { it.id == edit.id }?.let { r -> r.due?.let { NoteTarget("reminders", r.id, r.text, it, it, false, "reminder") } }
    else -> null
}

/** The way into a note from an item's editor: what is written already, or an invitation to write. */
@Composable
internal fun NoteKey(text: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Row(Modifier.fillMaxWidth().glass(shape, level = GlassLevel.Card, shadow = false).clip(shape).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = Spacing.m, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Icon(CahangirIcons.Note, null, tint = if (text != null) CahangirColors.Accent else CahangirColors.TextSecondary, modifier = Modifier.size(20.dp))
        Text(text?.let { stringResource(R.string.note_on, it) } ?: stringResource(R.string.note_write), style = MaterialTheme.typography.bodyMedium, maxLines = 3,
            overflow = TextOverflow.Ellipsis, color = if (text != null) CahangirColors.TextPrimary else CahangirColors.TextSecondary, modifier = Modifier.padding(start = Spacing.s))
    }
}

/** Writes, changes or deletes the note on one item: the usual reasons as chips, and the user's own words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteDialog(target: NoteTarget, text: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var note by rememberSaveable(target.key) { mutableStateOf(text) }
    val title = stringResource(R.string.note_title)
    GlassDialog(title, onDismiss, tag = "note") { accent, companion ->
        GlassDialogHeading(title, stringResource(R.string.note_body))
        NoteItem(target)
        Spacer(Modifier.height(Spacing.m))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            CalendarNotes.QUICK.forEach { q -> ChoiceChip(q, CalendarNotes.has(note, q), { note = CalendarNotes.toggle(note, q) }, role = Role.Checkbox) }
        }
        Spacer(Modifier.height(Spacing.m))
        CahangirField(note, { note = it.take(CalendarNotes.MAX_TEXT) }, stringResource(R.string.note_hint), lines = 2)
        Spacer(Modifier.height(Spacing.l))
        if (note.isNotBlank()) {
            LitKey(stringResource(R.string.save), { onSave(note) }, accent, companion, icon = CahangirIcons.Check)
            Spacer(Modifier.height(Spacing.s))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            // An empty note is no note: saving nothing deletes it.
            if (text.isNotBlank()) Keycap(stringResource(R.string.delete), { onSave("") }, Modifier.weight(1f), icon = CahangirIcons.Trash, fill = true)
            Keycap(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f), fill = true)
        }
    }
}

@Composable
private fun ColumnScope.NoteItem(target: NoteTarget) {
    Text(target.title.ifBlank { "…" }, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 2,
        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    Text(noteWhen(target), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent, textAlign = TextAlign.Center)
}

@Composable
private fun noteWhen(t: NoteTarget): String {
    val context = LocalContext.current
    val day = DateFormat.format("EEE, d MMM", Date(t.start)).toString()
    val clock = DateFormat.getTimeFormat(context)
    return when {
        t.allDay -> day
        t.end > t.start -> "$day · ${clock.format(Date(t.start))}–${clock.format(Date(t.end))}"
        else -> "$day · ${clock.format(Date(t.start))}"
    }
}

/**
 * Every note, by day, and the ways out of the phone: copied or shared as text for the chat that writes the next week's
 * timetable. [waiting]: how many notes the server does not have yet.
 */
@Composable
internal fun NotesDialog(notes: List<CalendarNote>, waiting: Int, onEdit: (CalendarNote) -> Unit, onDelete: (CalendarNote) -> Unit, onDeleteAll: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var copied by remember(notes) { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val title = stringResource(R.string.notes_title)
    GlassDialog(title, onDismiss, tag = "notes") { accent, companion ->
        GlassDialogHeading(title, stringResource(if (notes.isEmpty()) R.string.notes_empty else R.string.notes_body))
        val shape = RoundedCornerShape(Radii.small)
        notes.sortedBy { it.target.start }.forEach { n ->
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs).glass(shape, level = GlassLevel.Raised).clip(shape)
                .clickable(role = Role.Button) { onEdit(n) }.padding(start = Spacing.m, top = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(n.target.title.ifBlank { "…" }, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(noteWhen(n.target), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                    Text(n.text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Accent)
                }
                IconAction(CahangirIcons.Close, stringResource(R.string.delete_named, n.text), { onDelete(n) }, size = 44.dp)
            }
        }
        Spacer(Modifier.height(Spacing.m))
        if (notes.isNotEmpty()) {
            LitKey(stringResource(if (copied) R.string.notes_copied else R.string.notes_copy), { copyNotes(context, notes); copied = true }, accent, companion,
                icon = if (copied) CahangirIcons.Check else CahangirIcons.Copy)
            Spacer(Modifier.height(Spacing.s))
            Keycap(stringResource(R.string.notes_share), { shareNotes(context, notes) }, Modifier.fillMaxWidth(), icon = CahangirIcons.Share, fill = true)
            Spacer(Modifier.height(Spacing.s))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (notes.isNotEmpty()) Keycap(stringResource(R.string.notes_clear), { asking = true }, Modifier.weight(1f), fill = true)
            Keycap(stringResource(R.string.close), onDismiss, Modifier.weight(1f), fill = true)
        }
        if (waiting > 0) Text(pluralStringResource(R.plurals.notes_waiting, waiting, waiting), style = MaterialTheme.typography.bodySmall,
            color = CahangirColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = Spacing.m))
    }
    if (asking) ConfirmDelete(pluralStringResource(R.plurals.notes_count, notes.size, notes.size), { asking = false }, onDeleteAll)
}

private fun text(notes: List<CalendarNote>) = CalendarNotes.export(notes, java.time.ZoneId.systemDefault())

private fun copyNotes(context: Context, notes: List<CalendarNote>) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Cahangir", text(notes)))
}

private fun shareNotes(context: Context, notes: List<CalendarNote>) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text(notes))
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
