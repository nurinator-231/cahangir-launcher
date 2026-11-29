package com.cahangir.launcher.feature.cahangir

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.PlanBridge
import com.cahangir.launcher.core.cahangir.flag
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.util.Date

/**
 * The plan (Phases 3.4-3.5): what is next, today's timeline with fixed events and planned sessions (each
 * with its reason), the week, and what could not be planned. "Make my plan" and every change to a session
 * produce a PREVIEW (with the planner's checks and an honest capacity warning) that is saved only on Confirm;
 * the last applied change can be undone. Planning runs offline on the phone (shared planner.js).
 */
@Composable
fun PlanPage(vm: CahangirViewModel, onBack: () -> Unit, onOpenTimetable: () -> Unit = {}) {
    val ui by vm.plan.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val canUndo by vm.canUndoPlan.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(0) } // 0 = today, 1 = week
    var openSession by remember { mutableStateOf<String?>(null) }
    var editTask by remember { mutableStateOf<String?>(null) }
    val stale by vm.planStale.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.onPageOpened(); vm.refreshAgenda() }
    LaunchedEffect(tasks) { vm.refreshAgenda() }
    val titles = remember(tasks) { tasks.associate { it.id to it.title } }
    val priorities = remember(tasks) { tasks.associate { it.id to it.priority } }
    val now = System.currentTimeMillis()

    OverlaySurface {
        PanelHeader(stringResource(R.string.plan_title), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            item { NextUp(ui.today, now) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    PillButton(stringResource(if (ui.working) R.string.plan_working else R.string.plan_make), { vm.proposePlan() })
                    OutlinePill(stringResource(R.string.plan_move_unfinished), { vm.proposeReplan(jsonObjectOf("type" to "move_unfinished", "to" to "tomorrow")) })
                    if (canUndo) OutlinePill(stringResource(R.string.plan_undo), { vm.undoPlan() }, icon = CahangirIcons.Undo)
                    OutlinePill(stringResource(R.string.timetable_title), onOpenTimetable, icon = CahangirIcons.Timer)
                }
            }
            if (stale && ui.preview == null) item {
                GlassCard(contentPadding = PaddingValues(Spacing.m)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.plan_stale), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(Spacing.s))
                        PillButton(stringResource(R.string.plan_update), { vm.proposePlan() })
                    }
                }
            }
            if (ui.failed) item { Text(stringResource(R.string.plan_failed), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted) }
            ui.preview?.let { p -> item { PreviewCard(p, titles, onConfirm = vm::confirmPreview, onDiscard = vm::discardPreview) } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.m)) {
                    ChoiceChip(stringResource(R.string.plan_today), mode == 0, { mode = 0 })
                    ChoiceChip(stringResource(R.string.plan_week), mode == 1, { mode = 1 })
                }
            }
            if (mode == 0) {
                val items = (ui.today?.get("items") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                // planner.js counts the whole day's free hours; on the Plan page only what is still ahead matters.
                ui.today?.let { remainingFreeMinutes(it, now) }?.let { free ->
                    item { Text(stringResource(R.string.plan_free_today, minutesText(free)), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary) }
                }
                if (items.isEmpty()) item { EmptyState(CahangirIcons.Timer, stringResource(R.string.plan_empty_today), stringResource(R.string.plan_empty_today_body)) }
                items(items, key = { (it.str("type") ?: "") + (it.str("id") ?: "") + (it.long("start") ?: 0) }) { item ->
                    AgendaRow(item, now, expanded = openSession == item.str("id"), onTap = {
                        if (item.str("type") == "block") openSession = if (openSession == item.str("id")) null else item.str("id")
                    }, onEditTask = { id -> editTask = id }, priority = item.str("task_id")?.let { priorities[it] }, vm = vm)
                }
            } else {
                val days = ui.week?.mapNotNull { it as? JsonObject }.orEmpty()
                items(days, key = { it.long("day") ?: 0 }) { d -> WeekRow(d, now) }
            }
            // What could not be planned: open tasks without any session this week, and overdue ones.
            val plannedTasks = ui.plannedTasks
            val open = tasks.filter { !it.done }
            val overdue = open.filter { it.deadline != null && it.deadline < now }
            val unplanned = open.filter { it.id !in plannedTasks && it !in overdue }
            if (overdue.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.plan_overdue), Modifier.padding(top = Spacing.m)) }
                items(overdue, key = { "o" + it.id }) { t -> SimpleTaskRow(t.title, t.deadline?.let { formatShort(it) }, emphasized = true) { editTask = t.id } }
            }
            if (unplanned.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.plan_unplanned), Modifier.padding(top = Spacing.m)) }
                items(unplanned, key = { "u" + it.id }) { t -> SimpleTaskRow(t.title, t.deadline?.let { formatShort(it) }, emphasized = false) { editTask = t.id } }
            }
        }
    }
    editTask?.let { id -> tasks.firstOrNull { it.id == id } }?.let { t ->
        TaskEditDialog(t, onSave = { title, deadline, priority, minutes -> vm.updateTask(t.id, title, deadline, priority, minutes); editTask = null },
            onDelete = { vm.deleteTask(t.id); editTask = null }, onDismiss = { editTask = null })
    }
}

@Composable
private fun NextUp(today: JsonObject?, now: Long) {
    val items = (today?.get("items") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    val next = items.firstOrNull { (it.long("end") ?: 0) > now && (it.str("type") == "block" || it.str("type") == "event") && it.str("status") != "done" }
    GlassCard(contentPadding = PaddingValues(Spacing.l)) {
        Text(stringResource(R.string.plan_next), style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent)
        if (next == null) {
            Text(stringResource(R.string.plan_nothing_next), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        } else {
            Text(next.str("title") ?: "", style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
            Text(timeRange(next), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
            next.str("reason")?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted) }
        }
    }
}

@Composable
private fun PreviewCard(p: PlanBridge.Preview, titles: Map<String, String>, onConfirm: () -> Unit, onDiscard: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(Spacing.l)) {
        Text(stringResource(R.string.plan_preview_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        p.summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary) }
        Spacer(Modifier.height(Spacing.s))
        p.capacity?.takeIf { it.shortMinutes > 0 || it.shortages.isNotEmpty() }?.let { c ->
            val short = maxOf(c.shortMinutes, c.shortages.maxOfOrNull { it.shortMinutes } ?: 0)
            StatusChip(stringResource(R.string.plan_short, minutesText(short.toLong())), emphasized = true)
            Spacer(Modifier.height(Spacing.xs))
        }
        p.quality?.let { q ->
            StatusChip(stringResource(if (q.valid) R.string.plan_checked_ok else R.string.plan_checked_problems))
            Spacer(Modifier.height(Spacing.xs))
        }
        if (p.isEmpty) Text(stringResource(R.string.plan_nothing_to_change), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        if (p.moved.isNotEmpty()) {
            SectionLabel(stringResource(R.string.plan_moved_title), Modifier.padding(top = Spacing.xs))
            p.moved.take(15).forEach { m ->
                Text(titles[m.taskId] ?: "?", style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                Text(stringResource(R.string.plan_moved_line, formatShort(m.fromStart), formatShort(m.toStart)), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
            }
        }
        val movedIds = p.moved.map { it.blockId }.toSet()
        val removedOnly = p.remove.count { it !in movedIds }
        if (removedOnly > 0) Text(stringResource(R.string.plan_removed, removedOnly), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        if (p.keptCount > 0 && !p.isEmpty) Text(stringResource(R.string.plan_kept, p.keptCount), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        if (p.add.isNotEmpty()) SectionLabel(stringResource(R.string.plan_new_sessions), Modifier.padding(top = Spacing.xs))
        p.add.take(30).forEach { s ->
            Column(Modifier.padding(vertical = Spacing.xs)) {
                Text((titles[s.taskId] ?: "?") + if (s.taskId in p.estimated) " ~" else "", style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                val a = p.analysis[s.taskId]
                val length = minutesText((s.end - s.start) / 60_000)
                Text(formatShort(s.start) + "–" + clock(s.end) + " · " + (a?.let { stringResource(R.string.plan_session_meta, length, stringResource(priorityLabel(it.label))) } ?: length),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                if (s.reason.isNotBlank()) Text(s.reason, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
            }
        }
        if (p.add.size > 30) Text(stringResource(R.string.plan_more_sessions, p.add.size - 30), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        if (p.estimated.isNotEmpty()) Text(stringResource(R.string.plan_estimated_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        p.messages.take(8).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary) }
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (!p.isEmpty) PillButton(stringResource(R.string.plan_confirm), onConfirm)
            OutlinePill(stringResource(if (p.isEmpty) R.string.close else R.string.plan_discard), onDiscard)
        }
    }
}

@Composable
private fun AgendaRow(item: JsonObject, now: Long, expanded: Boolean, onTap: () -> Unit, onEditTask: (String) -> Unit, priority: String?, vm: CahangirViewModel) {
    val type = item.str("type")
    val done = item.str("status") == "done" || item.flag("done")
    val accent = when (type) { "event" -> CahangirColors.Accent; "deadline" -> CahangirColors.Danger; "block" -> CahangirColors.AccentContainer; else -> CahangirColors.TextMuted }
    GlassCard(contentPadding = PaddingValues(Spacing.m), onClick = if (type == "block") onTap else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(40.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            Spacer(Modifier.width(Spacing.m))
            Column(Modifier.weight(1f)) {
                Text(item.str("title") ?: "", style = MaterialTheme.typography.bodyLarge, color = if (done) CahangirColors.TextMuted else CahangirColors.TextPrimary)
                val length = if (type == "block") minutesText(((item.long("end") ?: 0) - (item.long("start") ?: 0)) / 60_000) else null
                Text(listOfNotNull(timeRange(item), labelFor(type)?.let { stringResource(it) }, length,
                    priority?.takeIf { type == "block" }?.let { stringResource(R.string.plan_priority_short, stringResource(priorityLabel(it))) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                if (type == "block") item.str("reason")?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted) }
            }
            if (done) StatusChip(stringResource(R.string.plan_done))
            else if (item.flag("locked")) StatusChip(stringResource(R.string.plan_pinned))
        }
        AnimatedVisibility(expanded && type == "block" && !done) {
            val id = item.str("id") ?: ""
            val planned = (((item.long("end") ?: 0) - (item.long("start") ?: 0)) / 60_000).toInt()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.s)) {
                val start = item.long("start") ?: 0
                if (start <= now) {
                    // What happened in a session that has started: recorded for learning, later sessions adapt.
                    ChoiceChip(stringResource(R.string.plan_done_on_time), false, { vm.sessionOnTime(id) }, role = Role.Button)
                    for (extra in listOf(15, 30, 60)) ChoiceChip(stringResource(R.string.plan_took_longer, extra), false,
                        { vm.proposeReplan(jsonObjectOf("type" to "overrun", "block_id" to id, "actual_minutes" to planned + extra)) }, role = Role.Button)
                    if (planned > 20) ChoiceChip(stringResource(R.string.plan_finished_early), false,
                        { vm.proposeReplan(jsonObjectOf("type" to "early", "block_id" to id, "actual_minutes" to maxOf(5, planned - 15))) }, role = Role.Button)
                    ChoiceChip(stringResource(R.string.plan_missed), false, { vm.proposeReplan(jsonObjectOf("type" to "missed", "block_id" to id)) }, role = Role.Button)
                } else if (!item.flag("locked")) {
                    // Not started yet: the user is busy then, so the planner proposes another time (shown as "Moved").
                    ChoiceChip(stringResource(R.string.plan_cant_then), false, { vm.proposeReplan(jsonObjectOf("type" to "unavailable",
                        "start" to start, "end" to (item.long("end") ?: start), "label" to (item.str("title") ?: ""))) }, role = Role.Button)
                }
                ChoiceChip(stringResource(if (item.flag("locked")) R.string.plan_unpin else R.string.plan_pin), item.flag("locked"),
                    { vm.sessionLocked(id, !item.flag("locked")) }, role = Role.Button)
                item.str("task_id")?.let { taskId -> ChoiceChip(stringResource(R.string.task_edit_open), false, { onEditTask(taskId) }, role = Role.Button) }
            }
        }
    }
}

@Composable
private fun WeekRow(d: JsonObject, now: Long) {
    val day = d.long("day") ?: 0
    val isToday = now >= day && now < day + 86_400_000L
    GlassCard(contentPadding = PaddingValues(Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(DateFormat.format("EEEE, d MMM", Date(day)).toString(), style = MaterialTheme.typography.bodyLarge,
                    color = if (isToday) CahangirColors.Accent else CahangirColors.TextPrimary)
                Text(stringResource(R.string.plan_week_line, minutesText(d.long("planned_minutes") ?: 0), (d.long("events") ?: 0).toInt(), minutesText(d.long("free_minutes") ?: 0)),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                val deadlines = (d["deadlines"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }.orEmpty()
                if (deadlines.isNotEmpty()) Text(stringResource(R.string.plan_due, deadlines.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
            }
        }
    }
}

@Composable
private fun SimpleTaskRow(title: String, due: String?, emphasized: Boolean, onClick: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(Spacing.m), onClick = onClick) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        if (due != null) Text(due, style = MaterialTheme.typography.bodySmall, color = if (emphasized) CahangirColors.Danger else CahangirColors.TextSecondary)
    }
}

private fun labelFor(type: String?) = when (type) {
    "event" -> R.string.plan_fixed
    "deadline" -> R.string.plan_deadline
    "reminder" -> R.string.plan_reminder
    else -> null
}

@Composable
private fun timeRange(item: JsonObject): String {
    val s = item.long("start") ?: return ""
    val e = item.long("end") ?: s
    return if (e > s) clock(s) + "–" + clock(e) else clock(s)
}

@Composable
private fun clock(ms: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(ms))

@Composable
private fun formatShort(ms: Long): String = DateFormat.format("EEE d MMM", Date(ms)).toString() + " " + clock(ms)

@Composable
private fun minutesText(m: Long): String = if (m >= 60) stringResource(R.string.plan_hours_minutes, m / 60, m % 60) else stringResource(R.string.plan_minutes, m)

/** Task priority (low/medium/high/urgent) or planner score label (low/medium/high/critical) → display text. */
internal fun priorityLabel(key: String): Int = when (key) {
    "urgent", "critical" -> R.string.priority_urgent
    "high" -> R.string.priority_high
    "low" -> R.string.priority_low
    else -> R.string.priority_medium
}

/** Free minutes of [day] (planner.js dayAgenda) that are still ahead of [now]. */
internal fun remainingFreeMinutes(day: JsonObject, now: Long): Long? {
    val free = day["free"] as? JsonArray ?: return day.long("free_minutes")
    return free.sumOf { f ->
        val o = f as? JsonObject ?: return@sumOf 0L
        val start = maxOf(o.long("start") ?: 0, now); val end = o.long("end") ?: 0
        if (end > start) (end - start) / 60_000 else 0L
    }
}
