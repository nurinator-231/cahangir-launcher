package com.cahangir.launcher.feature.cahangir

import com.cahangir.launcher.designsystem.pressDepth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.ImportFormat
import com.cahangir.launcher.core.cahangir.ImportMerge
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Hairline
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.KeyRow
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.RibbonFlag
import com.cahangir.launcher.designsystem.RibbonFlagChip
import com.cahangir.launcher.designsystem.RibbonSpan
import com.cahangir.launcher.designsystem.SavedMark
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.TimeRibbon
import com.cahangir.launcher.designsystem.glass
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class WorkspaceSection { TODAY, GOALS, REMINDERS, SOURCES, PLANNING, STATS }

/** Where the Workspace's links lead; the pages themselves already exist and are reused unchanged. */
data class WorkspaceLinks(
    val tasks: () -> Unit, val plan: () -> Unit, val timetable: () -> Unit, val alarms: () -> Unit,
    val devices: () -> Unit, val command: () -> Unit, val voice: () -> Unit,
)

/**
 * Calendar (the Cahangir menu's large card): Today (the time ribbon), goals with free-time suggestions, reminders with
 * birthdays and holidays kept apart, the Sources inbox, planning hours and a short week summary. Plan, Tasks &
 * reminders, Timetable and Alarms are the existing pages, reached from here; everything about time is in one place.
 */
@Composable
fun WorkspacePage(vm: CahangirViewModel, onBack: () -> Unit, links: WorkspaceLinks, initial: WorkspaceSection = WorkspaceSection.TODAY) {
    LaunchedEffect(Unit) { vm.onPageOpened(); vm.loadPlanningSettings(); vm.refreshWorkspace() }
    var section by rememberSaveable(initial) { mutableStateOf(initial) }
    val ws by vm.workspace.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()

    OverlaySurface(Modifier.imePadding()) {
        // No back arrow: Back (the system gesture) closes the Workspace, as everywhere else in the launcher.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = Spacing.xl, end = Spacing.s, top = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.cahangir_calendar), style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary,
                modifier = Modifier.weight(1f).semantics { heading() })
            IconAction(CahangirIcons.Chat, stringResource(R.string.command_title), links.command)
            IconAction(CahangirIcons.Mic, stringResource(R.string.command_speak), links.voice)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            WorkspaceSection.entries.forEach { s ->
                Keycap(stringResource(sectionLabel(s)), { section = s }, selected = s == section, role = androidx.compose.ui.semantics.Role.Tab)
            }
        }
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            when (section) {
                WorkspaceSection.TODAY -> today(ws, links)
                WorkspaceSection.GOALS -> item { GoalsSection(vm) }
                WorkspaceSection.REMINDERS -> item { RemindersSection(vm, ws, links) }
                WorkspaceSection.SOURCES -> item { SourcesSection(vm, connection is Connection.Paired, links) }
                WorkspaceSection.PLANNING -> item { PlanningSection(vm, ws, links) }
                WorkspaceSection.STATS -> item { StatsSection(ws) }
            }
            item { Spacer(Modifier.height(Spacing.s)); Hairline(); Spacer(Modifier.height(Spacing.s)) }
            // Every other page, once each, as an even grid of glass tiles (no destination appears twice on this page).
            item {
                DestinationGrid(listOf(
                    Destination(CahangirIcons.Timer, R.string.workspace_plan_week, links.plan),
                    Destination(CahangirIcons.Checklist, R.string.cahangir_tasks, links.tasks),
                    Destination(CahangirIcons.Sort, R.string.workspace_timetable, links.timetable),
                    Destination(CahangirIcons.Pulse, R.string.workspace_alarms, links.alarms),
                ))
            }
        }
    }
}

private fun sectionLabel(s: WorkspaceSection) = when (s) {
    WorkspaceSection.TODAY -> R.string.workspace_today
    WorkspaceSection.GOALS -> R.string.goals_title
    WorkspaceSection.REMINDERS -> R.string.workspace_reminders
    WorkspaceSection.SOURCES -> R.string.workspace_sources
    WorkspaceSection.PLANNING -> R.string.workspace_planning
    WorkspaceSection.STATS -> R.string.workspace_stats
}

private fun hm(min: Int) = "%02d:%02d".format(min / 60 % 24, min % 60)

@Composable
private fun durationText(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> stringResource(R.string.duration_h_m, h, m)
        h > 0 -> stringResource(R.string.duration_h, h)
        else -> stringResource(R.string.duration_m, m)
    }
}

// ---- Today -----------------------------------------------------------------------------------------

private fun LazyListScope.today(ws: WorkspaceUi, links: WorkspaceLinks) {
    val day = ws.today
    item {
        val date = LocalDate.now()
        Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        Spacer(Modifier.height(Spacing.xs))
        when {
            day == null && !ws.loaded -> Text(stringResource(R.string.workspace_loading), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary)
            day == null -> Text(stringResource(R.string.workspace_today_unavailable), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary)
            !day.hasWaking -> Text(stringResource(R.string.workspace_no_waking), style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary)
            else -> {
                // The one large figure on the page: how much of the day is still open.
                Text(
                    if (day.freeMinutes > 0) stringResource(R.string.workspace_free_today, durationText(day.freeMinutes)) else stringResource(R.string.workspace_no_free),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), color = CahangirColors.TextPrimary,
                )
            }
        }
    }
    if (day != null && day.hasWaking) item {
        val shape = RoundedCornerShape(Radii.card)
        Column(Modifier.fillMaxWidth().glass(shape).clip(shape).padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            if (day.info.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    day.info.forEach { RibbonFlagChip(RibbonFlag(it)) }
                }
                Spacer(Modifier.height(Spacing.xs))
            }
            val now = java.time.LocalTime.now()
            TimeRibbon(
                wakeMin = day.wakeMin, sleepMin = day.sleepMin,
                spans = day.spans.map { RibbonSpan(it.startMin, it.endMin, it.kind, it.title) },
                nowMin = now.hour * 60 + now.minute,
                description = stringResource(R.string.workspace_ribbon_desc, hm(day.wakeMin), hm(day.sleepMin), durationText(day.freeMinutes)),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(hm(day.wakeMin), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, modifier = Modifier.weight(1f))
                Text(hm(day.sleepMin), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
            }
            Spacer(Modifier.height(Spacing.s))
            SavedMark(day.fromServer, stringResource(if (day.fromServer) R.string.workspace_from_server else R.string.workspace_from_phone))
        }
    }
    val items = day?.spans.orEmpty().filter { it.kind != "free" }.sortedBy { it.startMin }
    if (items.isNotEmpty()) items(items) { s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${hm(s.startMin)}–${hm(s.endMin)}", style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.width(104.dp))
            Text(s.title.ifBlank { stringResource(R.string.workspace_busy) }, style = MaterialTheme.typography.bodyLarge,
                color = if (s.kind == "work") CahangirColors.Accent else CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    } else if (day != null) item {
        Text(stringResource(R.string.workspace_nothing_today), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
    }
    if (ws.upcoming.isNotEmpty()) {
        item { Spacer(Modifier.height(Spacing.s)); Text(stringResource(R.string.workspace_coming_up), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary) }
        items(ws.upcoming.take(8)) { u -> UpcomingRow(u) }
    }
}

@Composable
private fun UpcomingRow(u: Upcoming) {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), u.date).toInt()
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RibbonFlagChip(RibbonFlag(u.title), Modifier.weight(1f))
        Text(
            when (days) { 0 -> stringResource(R.string.workspace_today_lower); 1 -> stringResource(R.string.workspace_tomorrow); else -> pluralStringResource(R.plurals.workspace_in_days, days, days) },
            style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary,
        )
    }
}

// ---- Reminders: separate categories --------------------------------------------------------------

private enum class ReminderTab { REMINDERS, BIRTHDAYS, HOLIDAYS }

@Composable
private fun RemindersSection(vm: CahangirViewModel, ws: WorkspaceUi, links: WorkspaceLinks) {
    var tab by rememberSaveable { mutableStateOf(ReminderTab.REMINDERS) }
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        KeyRow {
            // "Alerts", not "Reminders": the section above is already called Reminders (no two identical keys in one window).
            Keycap(stringResource(R.string.workspace_alerts), { tab = ReminderTab.REMINDERS }, selected = tab == ReminderTab.REMINDERS, role = androidx.compose.ui.semantics.Role.Tab)
            Keycap(stringResource(R.string.workspace_birthdays), { tab = ReminderTab.BIRTHDAYS }, selected = tab == ReminderTab.BIRTHDAYS, role = androidx.compose.ui.semantics.Role.Tab)
            Keycap(stringResource(R.string.workspace_holidays), { tab = ReminderTab.HOLIDAYS }, selected = tab == ReminderTab.HOLIDAYS, role = androidx.compose.ui.semantics.Role.Tab)
        }
        when (tab) {
            ReminderTab.REMINDERS -> {
                val active = reminders.filter { !it.done }
                if (active.isEmpty()) Quiet(stringResource(R.string.workspace_no_reminders))
                active.take(30).forEach { r ->
                    ListRow(r.text, r.due?.let { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(it)) } ?: "",
                        trailing = if (r.notifyHere) stringResource(R.string.workspace_alerts_here) else null)
                }
            }
            ReminderTab.BIRTHDAYS -> {
                MisfiledCard(vm)
                val sorted = ws.birthdays.sortedBy { nextDate(it)?.toEpochDay() ?: Long.MAX_VALUE }
                if (sorted.isEmpty()) Quiet(stringResource(R.string.workspace_no_birthdays))
                sorted.forEach { b ->
                    val d = nextDate(b)
                    ListRow(b.str("person") ?: "", d?.let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}" } ?: "",
                        onDelete = { b.str("id")?.let { vm.deleteRow("birthdays", it) } }, onClick = { editing = b })
                }
                PillButton(stringResource(R.string.workspace_add_birthday), { adding = true })
                Quiet(stringResource(R.string.workspace_birthdays_note))
            }
            ReminderTab.HOLIDAYS -> {
                MisfiledCard(vm)
                if (ws.holidays.isEmpty()) Quiet(stringResource(R.string.workspace_no_holidays))
                ws.holidays.sortedBy { it.str("start_date") }.forEach { h ->
                    ListRow(h.str("title") ?: "", listOfNotNull(h.str("start_date"), h.str("end_date")).joinToString(" – "),
                        onDelete = { h.str("id")?.let { vm.deleteRow("holidays", it) } }, onClick = { editing = h })
                }
                PillButton(stringResource(R.string.workspace_add_holiday), { adding = true })
                Quiet(stringResource(R.string.workspace_holidays_note))
            }
        }
    }
    if (adding && tab == ReminderTab.BIRTHDAYS) BirthdayDialog(onSave = { p, m, d, here, y -> vm.saveBirthday(p, m, d, here, year = y); adding = false }, onDismiss = { adding = false })
    if (adding && tab == ReminderTab.HOLIDAYS) HolidayDialog(onSave = { t, s, e, yearly -> vm.saveHoliday(t, s, e, "personal", yearly = yearly); adding = false }, onDismiss = { adding = false })
    editing?.let { row ->
        val id = row.str("id")
        if (row.containsKey("person")) BirthdayDialog(row, onSave = { p, m, d, here, y -> vm.saveBirthday(p, m, d, here, id = id, year = y); editing = null },
            onDelete = id?.let { { vm.deleteRow("birthdays", it); editing = null } }, onDismiss = { editing = null })
        else HolidayDialog(row, onSave = { t, s, e, yearly -> vm.saveHoliday(t, s, e, row.str("kind") ?: "personal", id = id, yearly = yearly); editing = null },
            onDelete = id?.let { { vm.deleteRow("holidays", it); editing = null } }, onDismiss = { editing = null })
    }
}

private fun nextDate(b: JsonObject): LocalDate? {
    val today = LocalDate.now()
    return (0L..366L).asSequence().map { today.plusDays(it) }.firstOrNull { DayRibbon.birthdayOn(b, it) }
}

@Composable
private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)

@Composable
private fun ListRow(title: String, detail: String, trailing: String? = null, onDelete: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick) else Modifier)
        .padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent) }
        if (onDelete != null) IconAction(CahangirIcons.Trash, stringResource(R.string.delete), onDelete, size = 40.dp)
    }
}

// ---- Sources inbox --------------------------------------------------------------------------------

@Composable
private fun SourcesSection(vm: CahangirViewModel, paired: Boolean, links: WorkspaceLinks) {
    val ui by vm.sources.collectAsStateWithLifecycle()
    LaunchedEffect(paired) { if (paired) vm.loadSources() }
    var text by rememberSaveable { mutableStateOf("") }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { vm.addFileSource(it, false) } }
    // A timetable photo is read ON THIS PHONE (text recognition on the device) and saved here as weekly lessons, which
    // sync to the server and the other devices when they connect. It used to need CahangirAI 4.3.0's Sources inbox:
    // with the 4.2.0 server the answer was "needs server" and the timetable was never saved anywhere.
    val pickTimetable = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { vm.readTimetablePhoto(it); links.timetable() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        OutlinePill(stringResource(R.string.sources_add_timetable), { pickTimetable.launch("image/*") }, icon = CahangirIcons.Scan)
        Quiet(stringResource(R.string.sources_timetable_on_phone))
        Spacer(Modifier.height(Spacing.s))
        ImportFromClaude(vm, links)
        Spacer(Modifier.height(Spacing.s))
        Quiet(stringResource(R.string.sources_intro))
        if (!paired || ui.needsServer) {
            Quiet(stringResource(if (!paired) R.string.sources_needs_pairing else R.string.sources_needs_upgrade))
            return@Column
        }
        CahangirTextField(text, { text = it }, stringResource(R.string.sources_paste), leadingIcon = CahangirIcons.Edit, singleLine = false)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(R.string.sources_read_text), { vm.addTextSource(text); text = "" }, enabled = text.isNotBlank() && !ui.busy)
            PillButton(stringResource(R.string.sources_add_file), { pickFile.launch("*/*") }, primary = false)
        }
        if (ui.busy) Quiet(stringResource(R.string.sources_working))
        ui.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger) }
        ui.open?.let { SourceReview(it, vm) }
        if (ui.list.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(R.string.sources_inbox), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
            ui.list.take(20).forEach { s ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.str("title")?.ifBlank { null } ?: s.str("kind") ?: "", style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sourceStatus(s.str("status")), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                    }
                    if (s.str("status") == "needs_review") TextButton({ vm.openSource(s) }) { Text(stringResource(R.string.sources_review)) }
                }
            }
        }
    }
}

/**
 * "Paste from Claude": a list the user gets from a chat with Claude (format in [ImportFormat], docs/import-format.md),
 * read on this phone. Every line is shown with what was understood, or why it can't be added; kept lines are saved
 * here (they sync later) and the Plan page offers a new plan. Works without a server.
 */
@Composable
internal fun ImportFromClaude(vm: CahangirViewModel, links: WorkspaceLinks?, forTimetable: Boolean = false) {
    val context = LocalContext.current
    val ui by vm.importList.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = remember { context.getSystemService(android.content.ClipboardManager::class.java) }
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(if (forTimetable) R.string.timetable_paste_title else R.string.import_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        Quiet(stringResource(if (forTimetable) R.string.timetable_paste_intro else R.string.import_intro))
        Spacer(Modifier.height(Spacing.s))
        val parsed = ui.parsed
        if (parsed == null) {
            CahangirTextField(text, { text = it }, stringResource(R.string.import_paste_hint), leadingIcon = CahangirIcons.Edit, singleLine = false)
            Spacer(Modifier.height(Spacing.s))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PillButton(stringResource(R.string.import_read), { vm.readImport(text, newTimetable = forTimetable) }, enabled = text.isNotBlank())
                OutlinePill(stringResource(R.string.import_paste), {
                    clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.let { text = it }
                })
                OutlinePill(stringResource(R.string.import_copy_format), {
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Cahangir", context.getString(R.string.import_format_template)))
                    android.widget.Toast.makeText(context, R.string.import_format_copied, android.widget.Toast.LENGTH_SHORT).show()
                })
            }
            if (text.isNotBlank() && !ImportFormat.looksLikeImport(text)) Quiet(stringResource(R.string.import_no_header))
            ui.saved?.let { n ->
                Spacer(Modifier.height(Spacing.s))
                val r = ui.result
                Text(pluralStringResource(R.plurals.import_saved, r?.added ?: n, r?.added ?: n), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                if ((r?.updated ?: 0) > 0) Text(pluralStringResource(R.plurals.import_updated, r!!.updated, r.updated), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                if (ui.replaced > 0) Text(pluralStringResource(R.plurals.import_replaced, ui.replaced, ui.replaced), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                if ((r?.movedSessions ?: 0) > 0) Text(pluralStringResource(R.plurals.sessions_moved, r!!.movedSessions, r.movedSessions), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                if (r?.timetableReplaced == true) Text(stringResource(R.string.import_timetable_replaced), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                if (links != null) TextButton(links.plan) { Text(stringResource(R.string.import_open_plan)) }
            }
            return@GlassCard
        }
        val good = parsed.lines.filter { it.entry != null }
        var keep by remember(parsed) { mutableStateOf(good.map { it.number }.toSet()) }
        // A line that clashes with an earlier line of the same list starts skipped: two classes can't be at one time.
        LaunchedEffect(ui.innerClashes) { if (ui.innerClashes.isNotEmpty()) keep = keep - ui.innerClashes.keys }
        // What is already saved starts skipped: merged, never doubled. Two meetings of the list at one time: the later skipped.
        LaunchedEffect(ui.actions) { keep = keep - ui.actions.filterValues { it is ImportMerge.Action.Same }.keys }
        LaunchedEffect(ui.eventClashes) { keep = keep - ui.eventClashes.filterValues { l -> l.any { it.id.startsWith("line:") } }.keys }
        if (good.any { it.entry?.kind == ImportFormat.Kind.LESSON }) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.import_new_timetable), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                Quiet(stringResource(if (ui.newTimetable) R.string.import_new_timetable_on else R.string.import_new_timetable_off))
            }
            Switch(ui.newTimetable, vm::setImportNewTimetable)
        }
        val same = ui.actions.count { it.value is ImportMerge.Action.Same }
        val updates = ui.actions.count { it.value is ImportMerge.Action.Update }
        if (same + updates > 0) Quiet(listOfNotNull(
            if (same > 0) pluralStringResource(R.plurals.import_already, same, same) else null,
            if (updates > 0) pluralStringResource(R.plurals.import_will_update, updates, updates) else null,
        ).joinToString(" · "))
        if (ui.clashes.isNotEmpty()) {
            Text(stringResource(R.string.import_clash_intro), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinePill(stringResource(R.string.import_clash_replace_all), { keep = keep + ui.clashes.keys })
                OutlinePill(stringResource(R.string.import_clash_skip_all), { keep = keep - ui.clashes.keys })
            }
            Spacer(Modifier.height(Spacing.s))
        }
        parsed.lines.forEach { line ->
            val e = line.entry
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e?.title ?: line.text, style = MaterialTheme.typography.bodyLarge,
                        color = if (e != null) CahangirColors.TextPrimary else CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (e != null) importMeta(e) else importProblem(line), style = MaterialTheme.typography.bodySmall,
                        color = if (e != null) CahangirColors.TextSecondary else CahangirColors.Danger)
                    ui.clashes[line.number]?.let { olds ->
                        Text(stringResource(if (line.number in keep) R.string.import_clash_replaces else R.string.import_clash_keeps,
                            olds.joinToString { "${it.title} %02d:%02d".format(it.start / 60, it.start % 60) }),
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                    }
                    ui.innerClashes[line.number]?.let { other ->
                        Text(stringResource(R.string.import_clash_inner, other), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                    }
                    when (val a = ui.actions[line.number]) {
                        is ImportMerge.Action.Same -> Text(stringResource(R.string.import_line_same), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                        is ImportMerge.Action.Update -> Text(stringResource(R.string.import_line_update), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                        else -> {}
                    }
                    e?.recognisedFrom?.let {
                        Text(stringResource(if (e.kind == ImportFormat.Kind.BIRTHDAY) R.string.import_recognised_birthday else R.string.import_recognised_holiday),
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                    }
                    ui.eventClashes[line.number]?.let { list ->
                        Text(stringResource(if (line.number in keep) R.string.import_clash_replaces else R.string.import_clash_keeps,
                            list.joinToString { c -> c.title + " " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(c.start)) }),
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                    }
                }
                val clashing = line.number in ui.clashes || ui.eventClashes[line.number].orEmpty().any { !it.id.startsWith("line:") }
                if (e != null) Keycap(stringResource(when {
                        line.number !in keep -> R.string.sources_skip
                        clashing -> R.string.import_clash_replace
                        ui.actions[line.number] is ImportMerge.Action.Update -> R.string.import_update
                        else -> R.string.sources_keep
                    }),
                    { keep = if (line.number in keep) keep - line.number else keep + line.number }, selected = line.number in keep)
            }
        }
        if (parsed.lines.isEmpty()) Quiet(stringResource(R.string.import_nothing))
        Spacer(Modifier.height(Spacing.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (keep.isNotEmpty() && !ui.saving) PillButton(pluralStringResource(R.plurals.import_add, keep.size, keep.size), {
                vm.saveImport(keep, com.cahangir.launcher.data.cahangir.ReminderAlarms.notificationsAllowed(context))
                text = ""
            })
            TextButton(vm::clearImport) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun importMeta(e: ImportFormat.Entry): String {
    fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
    val parts = mutableListOf(stringResource(when (e.kind) {
        ImportFormat.Kind.TASK -> R.string.item_kind_task; ImportFormat.Kind.EVENT -> R.string.item_kind_event; ImportFormat.Kind.REMINDER -> R.string.item_kind_reminder
        ImportFormat.Kind.LESSON -> R.string.import_kind_lesson; ImportFormat.Kind.GOAL -> R.string.import_kind_goal
        ImportFormat.Kind.BIRTHDAY -> R.string.import_kind_birthday; ImportFormat.Kind.HOLIDAY -> R.string.import_kind_holiday
    }))
    e.weekday?.let { parts += java.time.DayOfWeek.of(it).getDisplayName(TextStyle.FULL, Locale.getDefault()) }
    e.week?.let { parts += stringResource(if (it == ImportFormat.UPPER) R.string.import_week_upper else R.string.import_week_lower) }
    if (e.kind == ImportFormat.Kind.BIRTHDAY) e.date?.let { d ->
        parts += "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}" + (e.year?.let { " $it" } ?: "")
    } else e.date?.let { parts += it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) + (e.endDate?.let { end -> " – " + end.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) } ?: "") }
    if (e.yearly) parts += stringResource(R.string.holiday_every_year)
    e.start?.let { s -> parts += e.endMinute?.takeIf { e.kind != ImportFormat.Kind.TASK && e.kind != ImportFormat.Kind.REMINDER }?.let { "${hm(s)}–${hm(it)}" } ?: hm(s) }
    if (e.kind == ImportFormat.Kind.TASK) e.minutes?.let { parts += stringResource(R.string.duration_m, it) }
    e.weeklyMinutes?.let { parts += stringResource(R.string.import_weekly, it) }
    if (e.optional) parts += stringResource(R.string.item_optional)
    else e.priority?.let { parts += it }
    e.place?.let { parts += it }
    e.sound?.let { parts += stringResource(Sound.of(it).label) }
    e.before?.let { parts += offsetText(it) }
    e.focus?.let { parts += stringResource(if (it) R.string.import_focus_on else R.string.import_focus_off) }
    return parts.joinToString(" · ")
}

@Composable
private fun importProblem(line: ImportFormat.Line): String {
    return when (line.problem) {
        ImportFormat.Problem.UNKNOWN_KIND -> stringResource(R.string.import_problem_kind, line.detail.orEmpty())
        ImportFormat.Problem.NO_TITLE -> stringResource(R.string.import_problem_title)
        ImportFormat.Problem.UNKNOWN_FIELD -> stringResource(R.string.import_problem_field, line.detail.orEmpty())
        ImportFormat.Problem.BAD_DATE -> stringResource(R.string.import_problem_date, line.detail.orEmpty())
        ImportFormat.Problem.NEEDS_DAY_AND_TIME -> stringResource(R.string.import_problem_day_time)
        ImportFormat.Problem.NEEDS_WEEKDAY_AND_TIME -> stringResource(R.string.import_problem_lesson)
        ImportFormat.Problem.NEEDS_WEEKLY -> stringResource(R.string.import_problem_weekly)
        ImportFormat.Problem.NEEDS_DATE -> stringResource(R.string.import_problem_needs_date)
        ImportFormat.Problem.BAD_LENGTH -> stringResource(R.string.import_problem_length)
        ImportFormat.Problem.IN_THE_PAST -> stringResource(R.string.import_problem_past)
        ImportFormat.Problem.TOO_MANY -> stringResource(R.string.import_problem_too_many, ImportFormat.MAX_ITEMS)
        null -> ""
    }
}

@Composable
private fun sourceStatus(status: String?) = stringResource(when (status) {
    "needs_review" -> R.string.sources_status_review
    "imported" -> R.string.sources_status_imported
    "rejected" -> R.string.sources_status_rejected
    "failed" -> R.string.sources_status_failed
    else -> R.string.sources_status_received
})

/** Every proposed item with a checkbox-like key; only kept items are imported. Nothing is imported silently. */
@Composable
private fun SourceReview(source: JsonObject, vm: CahangirViewModel) {
    val extracted = source["extracted"] as? JsonObject
    val items = (extracted?.get("items") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    val lessons = (extracted?.get("lessons") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    val warnings = (source["warnings"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    var keep by remember(source) { mutableStateOf(items.filter { it["row"] is JsonObject && (it["duplicates"] as? JsonArray).isNullOrEmpty() }.mapNotNull { it.long("index")?.toInt() }.toSet()) }
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.sources_review_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        warnings.forEach { Quiet(it) }
        items.forEach { it ->
            val idx = it.long("index")?.toInt() ?: return@forEach
            val complete = it["row"] is JsonObject
            val dup = !(it["duplicates"] as? JsonArray).isNullOrEmpty()
            val preview = it["preview"] as? JsonObject
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(preview?.str("title") ?: it.str("text") ?: "", style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                    Text(listOfNotNull(preview?.str("category"), preview?.str("date"), preview?.str("time"),
                        if (dup) stringResource(R.string.sources_duplicate) else null,
                        if (!complete) stringResource(R.string.sources_incomplete) else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                }
                Keycap(stringResource(if (idx in keep) R.string.sources_keep else R.string.sources_skip), { keep = if (idx in keep) keep - idx else keep + idx },
                    selected = idx in keep, enabled = complete)
            }
        }
        if (lessons.isNotEmpty()) TimetableReview(lessons, vm)
        Spacer(Modifier.height(Spacing.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (items.isNotEmpty()) PillButton(stringResource(R.string.sources_import, keep.size), { vm.confirmSource(keep) })
            PillButton(stringResource(R.string.sources_reject), { vm.rejectSource() }, primary = false)
            TextButton(vm::closeSource) { Text(stringResource(R.string.close)) }
        }
    }
}

/** Lessons read from a timetable photo: keep/skip each, pick the semester, import as a new timetable version. */
@Composable
private fun TimetableReview(lessons: List<JsonObject>, vm: CahangirViewModel) {
    val context = LocalContext.current
    var keep by remember(lessons) { mutableStateOf(lessons.indices.filter { CahangirViewModel.lessonComplete(lessons[it]) }.toSet()) }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf<String?>(null) }
    fun pick(from: String?, set: (String) -> Unit) {
        val d = from?.let(LocalDate::parse) ?: LocalDate.now()
        DatePickerDialog(context, { _, y, m, dd -> set(LocalDate.of(y, m + 1, dd).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }
    Spacer(Modifier.height(Spacing.s))
    Text(stringResource(R.string.sources_timetable_found, lessons.size), style = MaterialTheme.typography.titleSmall, color = CahangirColors.TextPrimary)
    lessons.forEachIndexed { i, l ->
        val ok = CahangirViewModel.lessonComplete(l)
        Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.str("title")?.ifBlank { null } ?: stringResource(R.string.sources_incomplete), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                val day = l.long("weekday")?.toInt()?.takeIf { it in 1..7 }?.let { java.time.DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
                Text(listOfNotNull(day, listOfNotNull(l.str("start"), l.str("end")).joinToString("–").ifBlank { null }, l.str("room")?.ifBlank { null }).joinToString("  "),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
            }
            Keycap(stringResource(if (i in keep) R.string.sources_keep else R.string.sources_skip), { keep = if (i in keep) keep - i else keep + i },
                selected = i in keep, enabled = ok)
        }
    }
    KeyRow {
        Keycap(stringResource(R.string.sources_semester_start, start), { pick(start) { start = it } })
        Keycap(end?.let { stringResource(R.string.sources_semester_end, it) } ?: stringResource(R.string.sources_semester_end_optional), { pick(end ?: start) { end = it } })
    }
    PillButton(stringResource(R.string.sources_import_timetable, keep.size), {
        vm.confirmTimetable(keep, context.getString(R.string.sources_timetable_title), LocalDate.parse(start), end?.let(LocalDate::parse))
    })
}

// ---- Planning hours ------------------------------------------------------------------------------

@Composable
private fun PlanningSection(vm: CahangirViewModel, ws: WorkspaceUi, links: WorkspaceLinks) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Quiet(stringResource(R.string.planning_intro))
        val days = listOf("default") + (1..7).map { it.toString() }
        days.forEach { key ->
            val (a, b) = if (key == "default") WorkspaceUi.window(ws.waking, 0) else WorkspaceUi.window(ws.waking, key.toInt())
            val own = key == "default" || ws.waking.containsKey(key)
            val off = own && key != "default" && a == 0 && b == 0
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (key == "default") stringResource(R.string.planning_every_day) else java.time.DayOfWeek.of(key.toInt()).getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    style = MaterialTheme.typography.bodyLarge, color = if (own) CahangirColors.TextPrimary else CahangirColors.TextSecondary, modifier = Modifier.weight(1f))
                Keycap(if (off) stringResource(R.string.planning_off) else "${hm(a)}–${hm(b)}", {
                    TimePickerDialog(context, { _, h1, m1 ->
                        TimePickerDialog(context, { _, h2, m2 ->
                            val s = "%02d:%02d".format(h1, m1); val e = "%02d:%02d".format(h2, m2)
                            if (e > s) vm.setWaking(key, s to e)
                        }, b / 60, b % 60, true).apply { setTitle(context.getString(R.string.planning_sleep)) }.show()
                    }, a / 60, a % 60, true).apply { setTitle(context.getString(R.string.planning_wake)) }.show()
                }, selected = own && key != "default")
                if (key != "default") TextButton({ vm.setWaking(key, null) }) { Text(stringResource(R.string.planning_off)) }
            }
        }
        if (ws.settingsProblem) Text(stringResource(R.string.planning_not_saved), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger)
        else if (ws.settingsOnServer) SavedMark(true, stringResource(R.string.command_saved_server))
    }
}

// ---- Statistics ----------------------------------------------------------------------------------

@Composable
private fun StatsSection(ws: WorkspaceUi) {
    val s = ws.stats
    if (s == null) { Quiet(stringResource(R.string.workspace_loading)); return }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Stat(s.openTasks.toString(), stringResource(R.string.stats_open_tasks))
        Stat(s.doneThisWeek.toString(), stringResource(R.string.stats_done_week))
        Stat(if (s.sessionsPlanned == 0) "–" else "${s.sessionsDone}/${s.sessionsPlanned}", stringResource(R.string.stats_sessions))
        Stat(s.freeWeekMinutes?.let { durationText(it) } ?: "–", stringResource(if (s.freeWeekMinutes != null) R.string.stats_free_week else R.string.stats_free_week_needs_server))
        if (ws.week.isNotEmpty()) {
            val max = ws.week.maxOf { (it.sleepMin - it.wakeMin).coerceAtLeast(1) }
            ws.week.forEach { d ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary, modifier = Modifier.width(44.dp))
                    TimeRibbon(d.wakeMin, d.sleepMin, d.spans.map { RibbonSpan(it.startMin, it.endMin, it.kind, it.title) },
                        Modifier.weight((d.sleepMin - d.wakeMin).coerceAtLeast(1).toFloat() / max), description = d.date.toString())
                    if (d.sleepMin - d.wakeMin < max) Spacer(Modifier.weight(1f - (d.sleepMin - d.wakeMin).coerceAtLeast(1).toFloat() / max + 0.0001f))
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = CahangirColors.TextPrimary, modifier = Modifier.width(112.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
    }
}


private class Destination(val icon: androidx.compose.ui.graphics.vector.ImageVector, @androidx.annotation.StringRes val label: Int, val onClick: () -> Unit)

/** Three raised glass tiles per row: icon over a one-line label. */
@Composable
private fun DestinationGrid(items: List<Destination>) {
    val shape = RoundedCornerShape(Radii.small)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                row.forEach { d ->
                    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Column(
                        Modifier.weight(1f).heightIn(min = 76.dp).pressDepth(interaction).glass(shape, level = GlassLevel.Raised).clip(shape)
                            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = androidx.compose.ui.semantics.Role.Button, onClick = d.onClick)
                            .padding(vertical = Spacing.m, horizontal = Spacing.s),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        androidx.compose.material3.Icon(d.icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(Spacing.s))
                        Text(stringResource(d.label), style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
