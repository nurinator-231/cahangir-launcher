package com.cahangir.launcher.feature.cahangir

import com.cahangir.launcher.core.cahangir.ReminderStyle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import com.cahangir.launcher.designsystem.glass
import androidx.compose.ui.text.style.TextDecoration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.Proposals
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.data.cahangir.ReminderItem
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.EmptyState
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import java.util.Calendar

/** Tasks & Reminders: works fully offline; synced when the launcher is paired. */
@Composable
fun TasksPage(vm: CahangirViewModel, onBack: () -> Unit, onOpenPlan: () -> Unit = {}, onOpenAlarms: () -> Unit = {}, onOpenTimetable: () -> Unit = {}) {
    LaunchedEffect(Unit) { vm.onPageOpened() }
    val allTasks by vm.tasks.collectAsStateWithLifecycle()
    val allReminders by vm.reminders.collectAsStateWithLifecycle()
    // A deleted row hides at once and is really deleted a few seconds later, so Undo can bring it back untouched
    // (nothing reaches the server until then). Leaving the page deletes it right away.
    var pendingDelete by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // (is a reminder, id)
    val commitDelete: (Pair<Boolean, String>) -> Unit = { (reminder, id) ->
        if (reminder) vm.deleteReminder(id) else { vm.deleteTask(id); vm.setItemAlert("tasks:$id", null); vm.setTaskRemindAt(id, null) }
    }
    val latestPending by androidx.compose.runtime.rememberUpdatedState(pendingDelete)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { latestPending?.let(commitDelete) } }
    LaunchedEffect(pendingDelete) {
        val p = pendingDelete ?: return@LaunchedEffect
        kotlinx.coroutines.delay(UNDO_MS)
        commitDelete(p); pendingDelete = null
    }
    val deleteLater: (Boolean, String) -> Unit = { reminder, id -> pendingDelete?.let(commitDelete); pendingDelete = reminder to id }
    // Open ones first, soonest (overdue at the top) first; done ones last.
    val reminders = remember(allReminders, pendingDelete) {
        allReminders.filter { !(pendingDelete?.first == true && pendingDelete?.second == it.id) }
            .let { list -> list.filter { !it.done }.sortedBy { it.due ?: Long.MAX_VALUE } + list.filter { it.done }.sortedByDescending { it.due ?: 0L } }
    }
    val tasks = remember(allTasks, pendingDelete) { allTasks.filter { !(pendingDelete?.first == false && pendingDelete?.second == it.id) } }
    val proposal by vm.proposal.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val alarmSettings by vm.alarmSettings.collectAsStateWithLifecycle()
    val styles by vm.reminderStyles.collectAsStateWithLifecycle()
    val remindAt by vm.taskRemindAt.collectAsStateWithLifecycle()
    val dayOnly by vm.dayOnlyAlertMinute.collectAsStateWithLifecycle()
    val alertDefaults by vm.itemAlertDefaults.collectAsStateWithLifecycle()
    val alertOverrides by vm.itemAlertOverrides.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val gate = rememberNotificationGate()
    var input by rememberSaveable { mutableStateOf("") }
    var reminderText by rememberSaveable { mutableStateOf("") }
    var editTask by rememberSaveable { mutableStateOf<String?>(null) }
    var editReminder by rememberSaveable { mutableStateOf<String?>(null) }
    val blockedMsg = stringResource(R.string.reminders_notifications_blocked)
    // Opened from a chat slip: go straight to that item's edit dialog (it appears once the item has synced here).
    val focus by vm.focusItem.collectAsStateWithLifecycle()
    LaunchedEffect(focus) {
        val (entity, id) = focus ?: return@LaunchedEffect
        if (entity == "reminders") editReminder = id else editTask = id
        vm.focusConsumed()
    }

    OverlaySurface(Modifier.imePadding()) {
        PanelHeader(stringResource(R.string.cahangir_tasks), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            item {
                Text(
                    stringResource(if (connection is Connection.Paired) R.string.tasks_synced_note else R.string.tasks_local_note) +
                        if (sync.pending > 0) " " + stringResource(R.string.tasks_pending, sync.pending) else "",
                    style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary,
                )
            }
            // The plan: daily and weekly schedule built from these tasks (offline, shared planner).
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    PillButton(stringResource(R.string.plan_open), onOpenPlan, Modifier.weight(1f))
                    OutlinePill(stringResource(R.string.timetable_title), onOpenTimetable, icon = CahangirIcons.Timer)
                }
            }
            // Offline understanding with the shared planner: nothing is saved until confirmed.
            item {
                SectionLabel(stringResource(R.string.tasks_quick_add))
                CahangirField(input, { input = it }, stringResource(R.string.tasks_quick_add_hint))
                Spacer(Modifier.height(Spacing.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    PillButton(stringResource(if (proposal.working) R.string.tasks_understanding else R.string.tasks_understand), { vm.propose(input) }, enabled = input.isNotBlank() && !proposal.working)
                    OutlinePill(stringResource(R.string.tasks_add_as_task), { vm.createTask(input); input = "" }, enabled = input.isNotBlank())
                }
            }
            proposal.result?.let { result ->
                item { ProposalCard(result, onSave = {
                    val needsAlarm = result.items.any { it is Proposals.ReminderProposal }
                    if (needsAlarm) gate { allowed ->
                        if (!allowed) Toast.makeText(context, blockedMsg, Toast.LENGTH_LONG).show()
                        vm.acceptProposals(notifyHere = allowed)
                    } else vm.acceptProposals(false)
                    input = ""
                }, onDiscard = vm::discardProposals) }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = Spacing.m)) {
                    SectionLabel(stringResource(R.string.reminders_section), Modifier.weight(1f))
                    OutlinePill(stringResource(R.string.alarm_settings_title), onOpenAlarms, icon = CahangirIcons.Timer)
                }
                CahangirField(reminderText, { reminderText = it }, stringResource(R.string.reminders_add_hint))
                Spacer(Modifier.height(Spacing.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    for ((label, due) in listOf(
                        R.string.reminders_in_10 to { System.currentTimeMillis() + 10 * 60_000L },
                        R.string.reminders_in_hour to { System.currentTimeMillis() + 3600_000L },
                        R.string.reminders_tomorrow_9 to { tomorrowAt(9) },
                    )) ChoiceChip(stringResource(label), false, {
                        val text = reminderText
                        gate { allowed ->
                            if (!allowed) Toast.makeText(context, blockedMsg, Toast.LENGTH_LONG).show()
                            vm.createReminder(text, due(), notifyHere = allowed)
                        }
                        reminderText = ""
                    }, enabled = reminderText.isNotBlank())
                }
            }
            if (reminders.isEmpty()) item { EmptyState(CahangirIcons.Timer, stringResource(R.string.reminders_empty), null) }
            val firstDone = reminders.indexOfFirst { it.done }
            items(reminders, key = { "r" + it.id }) { r ->
                // The done ones (rung, or ticked) under their own label, the latest first, apart from what is still ahead.
                androidx.compose.foundation.layout.Column {
                if (firstDone > 0 && reminders.getOrNull(firstDone)?.id == r.id) SectionLabel(stringResource(R.string.reminders_done_section), Modifier.padding(top = Spacing.s, bottom = Spacing.s))
                ReminderRow(r, styles[r.id] ?: ReminderStyle.DEFAULT, alarmSettings.defaultAlarm, onStyle = { vm.setReminderStyle(r.id, it) }, onNotify = { on -> if (on) gate { allowed -> if (allowed) vm.setNotifyHere(r.id, true) else Toast.makeText(context, blockedMsg, Toast.LENGTH_LONG).show() } else vm.setNotifyHere(r.id, false) },
                    onDone = { vm.completeReminder(r.id) }, onDelete = { deleteLater(true, r.id) }, onEdit = { editReminder = r.id })
                }
            }
            item { SectionLabel(stringResource(R.string.tasks_section), Modifier.padding(top = Spacing.m)) }
            if (tasks.isEmpty()) item { EmptyState(CahangirIcons.Checklist, stringResource(R.string.tasks_empty), null) }
            items(tasks, key = { "t" + it.id }) { t -> TaskRow(t, onToggle = { vm.setTaskDone(t.id, !t.done) }, onDelete = { deleteLater(false, t.id) }, onEdit = { editTask = t.id }) }
        }
    }
    editTask?.let { id -> tasks.firstOrNull { it.id == id } }?.let { t ->
        TaskEditDialog(t, onSave = { title, deadline, priority, minutes -> vm.updateTask(t.id, title, deadline, priority, minutes); editTask = null },
            onDelete = { deleteLater(false, t.id); editTask = null }, onDismiss = { editTask = null },
            alert = alertOverrides["tasks:${t.id}"],
            alertDefault = alertDefaults[com.cahangir.launcher.core.cahangir.ItemAlerts.Kind.DEADLINE] ?: com.cahangir.launcher.core.cahangir.ItemAlerts.DEFAULTS.getValue(com.cahangir.launcher.core.cahangir.ItemAlerts.Kind.DEADLINE),
            onAlert = { vm.setItemAlert("tasks:${t.id}", it) },
            remindAt = remindAt[t.id], onRemindAt = { if (it != remindAt[t.id]) vm.setTaskRemindAt(t.id, it) }, dayOnlyMinute = dayOnly)
    }
    editReminder?.let { id -> reminders.firstOrNull { it.id == id } }?.let { r ->
        ReminderEditDialog(r, onSave = { text, due -> vm.updateReminder(r.id, text, due); editReminder = null }, onDismiss = { editReminder = null })
    }
    pendingDelete?.let { (reminder, id) ->
        val name = if (reminder) allReminders.firstOrNull { it.id == id }?.text else allTasks.firstOrNull { it.id == id }?.title
        UndoBar(stringResource(R.string.undo_deleted, name.orEmpty())) { pendingDelete = null }
    }
}

/** How long a deleted reminder or task can still be brought back. */
private const val UNDO_MS = 5_000L

/** "Deleted «…» · Undo": a glass bar over the bottom of the page while the delete can still be undone. */
@Composable
private fun UndoBar(text: String, onUndo: () -> Unit) {
    androidx.compose.ui.window.Popup(alignment = Alignment.BottomCenter) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(com.cahangir.launcher.designsystem.Radii.card)
        Row(
            Modifier.navigationBarsPadding().padding(Spacing.l).fillMaxWidth()
                .glass(shape, level = com.cahangir.launcher.designsystem.GlassLevel.Solid)
                .padding(start = Spacing.l, end = Spacing.s, top = Spacing.xs, bottom = Spacing.xs)
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = onUndo) {
                Text(stringResource(R.string.undo_action), style = MaterialTheme.typography.labelLarge, color = CahangirColors.Accent)
            }
        }
    }
}

private fun tomorrowAt(hour: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
private fun ProposalCard(result: Proposals.Result, onSave: () -> Unit, onDiscard: () -> Unit) {
    val context = LocalContext.current
    GlassCard {
        Text(stringResource(R.string.proposal_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        Spacer(Modifier.height(Spacing.s))
        if (result.items.isEmpty()) Text(stringResource(R.string.proposal_nothing), color = CahangirColors.TextSecondary)
        for (item in result.items) {
            val detail = when (item) {
                is Proposals.TaskProposal -> listOfNotNull(stringResource(R.string.proposal_task), item.deadline?.let { stringResource(R.string.proposal_due, formatDue(context, it)) }, item.estimatedMinutes?.let { stringResource(R.string.proposal_minutes, it) }, item.priority.takeIf { it != "medium" }).joinToString(" · ")
                is Proposals.ReminderProposal -> listOfNotNull(stringResource(R.string.proposal_reminder), formatWhen(context, item.due), item.repeat?.let { stringResource(R.string.proposal_repeats) }).joinToString(" · ")
            }
            Text("• " + item.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, modifier = Modifier.padding(start = Spacing.m, bottom = Spacing.xs))
        }
        for (q in result.questions) Text("? $q", style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Accent)
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (result.items.isNotEmpty()) PillButton(stringResource(R.string.proposal_save), onSave)
            OutlinePill(stringResource(R.string.proposal_discard), onDiscard)
        }
    }
}

@Composable
private fun ReminderRow(r: ReminderItem, style: ReminderStyle, defaultAlarm: Boolean, onStyle: (ReminderStyle) -> Unit, onNotify: (Boolean) -> Unit, onDone: () -> Unit, onDelete: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    GlassCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.text, style = MaterialTheme.typography.bodyLarge, color = if (r.done) CahangirColors.TextMuted else CahangirColors.TextPrimary,
                    textDecoration = if (r.done) TextDecoration.LineThrough else null)
                Text(listOfNotNull(r.due?.let { formatWhen(context, it) }, r.repeat?.let { stringResource(R.string.reminder_repeat, it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = Spacing.xs)) {
                    StatusChip(stringResource(when {
                        r.byDefault -> R.string.reminder_owner_default
                        r.notifyHere -> R.string.reminder_owner_here
                        r.otherOwners > 0 -> R.string.reminder_owner_other
                        else -> R.string.reminder_owner_none
                    }), emphasized = r.notifyHere)
                    if (r.error != null) StatusChip(stringResource(R.string.sync_rejected))
                    else if (r.pending) StatusChip(stringResource(R.string.sync_waiting))
                }
            }
            // An unassigned reminder always alerts here (the launcher is the default device), so there is nothing to switch.
            if (!r.byDefault) {
                val switchLabel = stringResource(R.string.reminder_notify_here)
                Switch(r.notifyHere, onNotify, enabled = !r.done, modifier = Modifier.semantics { contentDescription = switchLabel },
                    colors = SwitchDefaults.colors(checkedTrackColor = CahangirColors.Accent))
            }
        }
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            // How THIS phone presents it (only meaningful when this phone notifies): tap to cycle Default → Alarm → Notification.
            if (r.notifyHere && !r.done) {
                val label = when (style) {
                    ReminderStyle.ALARM -> stringResource(R.string.reminder_style_alarm)
                    ReminderStyle.NOTIFICATION -> stringResource(R.string.reminder_style_notification)
                    ReminderStyle.DEFAULT -> stringResource(R.string.reminder_style_default, stringResource(if (defaultAlarm) R.string.reminder_style_alarm else R.string.reminder_style_notification))
                }
                ChoiceChip(label, style != ReminderStyle.DEFAULT, {
                    onStyle(when (style) { ReminderStyle.DEFAULT -> ReminderStyle.ALARM; ReminderStyle.ALARM -> ReminderStyle.NOTIFICATION; ReminderStyle.NOTIFICATION -> ReminderStyle.DEFAULT })
                }, role = androidx.compose.ui.semantics.Role.Button)
                Spacer(Modifier.weight(1f))
            }
            if (!r.done) OutlinePill(stringResource(R.string.reminder_edit), onEdit)
            if (!r.done) IconAction(CahangirIcons.Checklist, stringResource(R.string.reminder_done), onDone)
            IconAction(CahangirIcons.Trash, stringResource(R.string.delete), onDelete)
        }
    }
}

@Composable
private fun TaskRow(t: TaskItem, onToggle: () -> Unit, onDelete: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    GlassCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.s), onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(t.done, { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (t.done) CahangirColors.TextMuted else CahangirColors.TextPrimary,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null)
                val meta = listOfNotNull(t.deadline?.let { stringResource(R.string.proposal_due, formatDue(context, it)) }, t.priority.takeIf { it != "medium" },
                    if (t.error != null) stringResource(R.string.sync_rejected) else if (t.pending) stringResource(R.string.sync_waiting) else null)
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
            }
            IconAction(CahangirIcons.Trash, stringResource(R.string.delete), onDelete)
        }
    }
}
