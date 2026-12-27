package com.cahangir.launcher.feature.line

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.config.AppFolder
import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.core.config.SearchConfig
import com.cahangir.launcher.core.flight.CopilotLink
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.core.model.AppSearch
import com.cahangir.launcher.core.search.PlanItem
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.apps.MiniGrid
import com.cahangir.launcher.feature.apps.SearchExtras
import com.cahangir.launcher.feature.apps.rememberSearchResults
import com.cahangir.launcher.feature.apps.webSearch
import com.cahangir.launcher.feature.home.DayModeUi
import com.cahangir.launcher.feature.home.dayModeIcon
import com.cahangir.launcher.feature.home.dayModeLabel
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppIcon
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership
import com.cahangir.launcher.ui.folderDoor
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle as DayStyle
import java.util.Locale

/** "today 14:30", "tomorrow", "Tue", "3 Jan", "overdue". */
@Composable
internal fun dueText(deadline: Long, now: Long, h24: Boolean): String {
    val zone = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(deadline).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        deadline < now -> stringResource(R.string.widget_due_overdue)
        d.toLocalDate() == today -> timeOf(d.hour * 60 + d.minute, h24)
        d.toLocalDate() == today.plusDays(1) -> stringResource(R.string.widget_tomorrow)
        d.toLocalDate().isBefore(today.plusDays(7)) -> d.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.getDefault())
        else -> "${d.dayOfMonth} ${d.month.getDisplayName(DayStyle.SHORT, Locale.getDefault())}"
    }
}

private fun rank(p: String) = when (p) { "urgent" -> 0; "high" -> 1; "medium" -> 2; else -> 3 }

/** Tasks beside Home: tick, add, open. A ticked one stays in place until the screen is left, so a slip is undone by a second tap. */
@Composable
internal fun TasksSide(tasks: List<TaskItem>, now: Long, h24: Boolean, onAdd: (String) -> Unit, onDone: (String, Boolean) -> Unit, onOpen: (String?) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var touched by remember { mutableStateOf<Set<String>>(emptySet()) }
    val haptics = LocalHapticFeedback.current
    val open = tasks.count { !it.done }
    val shown = remember(tasks, touched) {
        tasks.filter { !it.done || it.id in touched }
            .sortedWith(compareBy<TaskItem>({ it.deadline ?: Long.MAX_VALUE }, { rank(it.priority) }))
    }
    SideScreen(
        stringResource(R.string.module_tasks),
        note = if (open == 0) stringResource(R.string.widget_tasks_none) else pluralStringResource(R.plurals.widget_tasks_open, open, open),
        action = { BareKey(CahangirIcons.Expand, stringResource(R.string.line_open_page), { onOpen(null) }) },
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Spacing.m)) {
                items(shown, key = { it.id }) { t ->
                    val label = stringResource(if (t.done) R.string.line_task_undo else R.string.line_task_done, t.title)
                    Row(
                        Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(Radii.small)).clickable(role = Role.Button) { onOpen(t.id) }.padding(end = Spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).clickable(role = Role.Checkbox) {
                                haptics.performHapticFeedback(if (t.done) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                                touched = touched + t.id
                                onDone(t.id, !t.done)
                            }.semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(24.dp).clip(CircleShape)
                                    .then(if (t.done) Modifier.background(CahangirColors.Accent) else Modifier.border(1.8.dp, if (rank(t.priority) <= 1) CahangirColors.Accent else CahangirColors.TextMuted, CircleShape)),
                                contentAlignment = Alignment.Center,
                            ) { if (t.done) Icon(CahangirIcons.Check, null, tint = CahangirColors.OnAccent, modifier = Modifier.size(16.dp)) }
                        }
                        Column(Modifier.weight(1f).padding(vertical = Spacing.m)) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (t.done) CahangirColors.TextMuted else CahangirColors.TextPrimary,
                                textDecoration = if (t.done) TextDecoration.LineThrough else null)
                            val due = t.deadline
                            if (due != null && !t.done) Text(dueText(due, now, h24), style = MaterialTheme.typography.bodyMedium,
                                color = if (due < now) CahangirColors.Danger else CahangirColors.TextMuted)
                        }
                    }
                }
            }
            LineField(text, { text = it }, stringResource(R.string.line_task_add), onGo = { if (text.isNotBlank()) { onAdd(text.trim()); text = "" } },
                modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s), goLabel = stringResource(R.string.line_task_add))
        }
    }
}

/** The day as a list: what is on, what comes, and tomorrow's first. */
@Composable
internal fun TodaySide(day: LineDay, now: Int, h24: Boolean, tomorrow: List<DialSpan>, wrap: String?, onWrap: () -> Unit, onOpen: () -> Unit, startFor: (DialSpan) -> (() -> Unit)?) {
    val rest = day.spans.filter { it.to > now }.sortedBy { it.from }
    val past = day.spans.count { it.to <= now }
    SideScreen(
        stringResource(R.string.glance_today),
        note = when {
            !day.loaded -> stringResource(R.string.glance_loading)
            rest.isEmpty() -> stringResource(R.string.line_free_day)
            past > 0 -> pluralStringResource(R.plurals.line_past, past, past)
            else -> null
        },
        action = { BareKey(CahangirIcons.Calendar, stringResource(R.string.cahangir_calendar), onOpen) },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Spacing.m)) {
            items(rest) { s -> SpanRow(s, now, h24, onOpen, startFor(s)) }
            if (wrap != null) item { LineRow(wrap, onWrap, note = stringResource(R.string.line_plan_tomorrow), icon = CahangirIcons.Moon) }
            if (tomorrow.isNotEmpty()) {
                item { Text(stringResource(R.string.line_tomorrow), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextMuted, modifier = Modifier.padding(start = Spacing.m, top = Spacing.xl, bottom = Spacing.xs)) }
                items(tomorrow) { s -> SpanRow(s, -1, h24, onOpen, null) }
            }
        }
    }
}

@Composable
private fun SpanRow(s: DialSpan, now: Int, h24: Boolean, onOpen: () -> Unit, onStart: (() -> Unit)?) {
    val on = now in s.from until s.to
    LineRow(
        s.title.ifBlank { stringResource(R.string.glance_untitled) }, onOpen,
        note = listOfNotNull(if (on) stringResource(R.string.line_left, durationText((s.to - now).coerceAtLeast(1))) else stringResource(R.string.line_until, timeOf(s.to, h24)), s.room).joinToString(", "),
        selected = on,
        lead = { Text(timeOf(s.from, h24), style = MaterialTheme.typography.titleMedium, color = if (on) CahangirColors.Accent else CahangirColors.TextSecondary, maxLines = 1, softWrap = false, modifier = Modifier.width(if (h24) 58.dp else 76.dp)) },
        end = { if (onStart != null) PillButton(stringResource(R.string.start_block), onStart) },
    )
}

/** Folders beside Apps: big, and one tap opens the folder where it lies. */
@Composable
internal fun FoldersSide(folders: List<Pair<AppFolder, List<AppEntry>>>) {
    SideScreen(stringResource(R.string.line_folders), note = if (folders.isEmpty()) stringResource(R.string.line_no_folders) else null) {
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            gridItems(folders, key = { it.first.id }) { (f, apps) ->
                val door = com.cahangir.launcher.ui.rememberFolderDoor(f.id)
                Column(Modifier.clip(RoundedCornerShape(Radii.small)).clickable(role = Role.Button) { door.open() }.padding(vertical = Spacing.s), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.folderDoor(door)) { MiniGrid(apps, 84.dp) }
                    Spacer(Modifier.height(Spacing.s))
                    Text(f.name, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Search beside Apps: apps first, then sums, settings, contacts, the plan and the web, as the search settings say. */
@Composable
internal fun SearchSide(
    active: Boolean, keyboard: Boolean, apps: List<AppEntry>, recent: List<AppEntry>, hidden: Set<com.cahangir.launcher.core.model.AppKey>, membership: AppMembership, actions: AppActions,
    search: SearchConfig, planItems: List<PlanItem>, onPlan: () -> Unit, say: (Int) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val context = LocalContext.current
    LaunchedEffect(active) {
        if (active && keyboard) runCatching { focus.requestFocus() }
        if (!active) { manager.clearFocus(force = true); query = "" }
    }
    val hits = remember(apps, query, hidden) { if (query.isBlank()) emptyList() else AppSearch.filter(apps.filter { it.key !in hidden }, query) { it.label }.take(12) }
    val shown = if (query.isBlank()) recent.take(8) else hits
    val extras = rememberSearchResults(if (active) query else "", search, planItems)
    Column(Modifier.fillMaxSize().imePadding()) {
        SideScreen(stringResource(R.string.line_search)) {
            Column(Modifier.fillMaxSize()) {
                LineField(
                    query, { query = it }, stringResource(R.string.search_apps), icon = CahangirIcons.Search, ime = ImeAction.Go,
                    onGo = {
                        val first = hits.firstOrNull()
                        if (first != null) actions.launch(first) else if (search.web && search.enterSearchesWeb) webSearch(context, query, search)
                    },
                    modifier = Modifier.padding(horizontal = Spacing.l).focusRequester(focus), goLabel = stringResource(R.string.clear_search), clear = { query = "" },
                )
                Spacer(Modifier.height(Spacing.l))
                if (query.isBlank() && shown.isNotEmpty()) Text(stringResource(R.string.line_recent), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted,
                    modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.xs))
                shown.chunked(4).forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.m)) {
                        row.forEachIndexed { i, e -> androidx.compose.runtime.key(e.key) {
                            Box(Modifier.weight(1f).then(if (r == 0 && i == 0 && query.isNotBlank()) Modifier.clip(RoundedCornerShape(Radii.small)).background(CahangirColors.AccentContainer) else Modifier), contentAlignment = Alignment.TopCenter) {
                                AppItem(e, 54.dp, true, membership, actions, onWallpaper = false, labelColor = CahangirColors.TextPrimary)
                            }
                        } }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (query.isNotBlank() && !extras.isEmpty) SearchExtras(extras, query, search, onOpenPlan = onPlan, say = say, modifier = Modifier.weight(1f))
                else if (query.isNotBlank() && hits.isEmpty()) Text(stringResource(R.string.no_matching_apps), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextMuted, modifier = Modifier.padding(Spacing.xl))
            }
        }
    }
}

/** Daily limits beside Focus: how much of each is used, and the apps used most today that have none. */
@Composable
internal fun LimitsSide(apps: List<AppEntry>, settings: GuardRules.Settings, usage: Map<String, Long>, today: Long, access: Boolean, onAccess: () -> Unit, onOpen: () -> Unit) {
    val byPkg = remember(apps) { apps.distinctBy { it.key.packageName }.associateBy { it.key.packageName } }
    val limited = settings.limits.filterValues { it.minutesOn(today) > 0 }.keys.mapNotNull { byPkg[it] }.sortedByDescending { usage[it.key.packageName] ?: 0L }
    val others = usage.entries.filter { it.key !in settings.limits && it.value >= 5 * 60_000L && it.key != "com.cahangir.launcher" }.sortedByDescending { it.value }.mapNotNull { byPkg[it.key] }.take(6)
    SideScreen(stringResource(R.string.line_limits), note = if (limited.isEmpty()) stringResource(R.string.line_no_limits) else stringResource(R.string.line_used_today),
        action = { BareKey(CahangirIcons.Tune, stringResource(R.string.line_open_page), onOpen) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Spacing.m)) {
            if (!access) item { LineRow(stringResource(R.string.guard_usage_title), onAccess, note = stringResource(R.string.guard_usage_subtitle), icon = CahangirIcons.Timer, tint = CahangirColors.Accent) }
            items(limited, key = { it.key.encode() }) { e ->
                val limit = settings.limits.getValue(e.key.packageName).minutesOn(today)
                val used = ((usage[e.key.packageName] ?: 0L) / 60_000L).toInt()
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.small)).clickable(role = Role.Button, onClick = onOpen).padding(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(e, 40.dp)
                    Spacer(Modifier.width(Spacing.l))
                    Column(Modifier.weight(1f)) {
                        Row { Text(e.label, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(stringResource(R.string.line_used_of, durationText(used), durationText(limit)), style = MaterialTheme.typography.bodyMedium, color = if (used >= limit) CahangirColors.Danger else CahangirColors.TextMuted) }
                        Spacer(Modifier.height(Spacing.s))
                        ShareBar(used.toFloat() / limit, if (used >= limit) CahangirColors.Danger else CahangirColors.Accent)
                    }
                }
            }
            if (others.isNotEmpty()) {
                item { Text(stringResource(R.string.line_most_used), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextMuted, modifier = Modifier.padding(start = Spacing.m, top = Spacing.l, bottom = Spacing.xs)) }
                items(others, key = { "o" + it.key.encode() }) { e ->
                    LineRow(e.label, onOpen, lead = { AppIcon(e, 40.dp) }, end = { Text(durationText(((usage[e.key.packageName] ?: 0L) / 60_000L).toInt()), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted) })
                }
            }
        }
    }
}

/** Day modes beside Focus: which apps home puts forward. One is on at a time. */
@Composable
internal fun ModesSide(ui: DayModeUi, follows: Boolean, onChoose: (DayMode?, Boolean) -> Unit, onSettings: () -> Unit) {
    SideScreen(stringResource(R.string.editor_modes), note = stringResource(if (ui.manual) R.string.line_mode_manual else R.string.line_mode_auto),
        action = { BareKey(CahangirIcons.Tune, stringResource(R.string.mode_settings), onSettings) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (follows) item { LineRow(stringResource(R.string.mode_auto), { onChoose(null, true) }, note = if (!ui.manual) dayModeLabel(ui.mode) else null, icon = CahangirIcons.Calendar, selected = !ui.manual) }
            itemsIndexed(listOf(DayMode.CLASS, DayMode.FOCUS, DayMode.EVENING, null)) { _, m ->
                LineRow(dayModeLabel(m), { onChoose(m, false) }, icon = dayModeIcon(m), selected = ui.manual && ui.mode == m)
            }
        }
    }
}

/** Everything Cahangir runs on, beside Flight. */
@Composable
internal fun DevicesSide(connection: Connection, devices: List<CahangirApi.Device>?, link: CopilotLink?, air: String?, now: Long, onDevices: () -> Unit, onFlight: () -> Unit, onStatus: () -> Unit) {
    SideScreen(stringResource(R.string.cahangir_devices), action = { BareKey(CahangirIcons.Expand, stringResource(R.string.line_open_page), onDevices) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Spacing.m)) {
            item {
                LineRow(stringResource(R.string.line_server), onStatus, icon = CahangirIcons.Memory, tint = if (connection is Connection.Paired) CahangirColors.Accent else CahangirColors.TextMuted,
                    note = stringResource(when (connection) { is Connection.Paired -> R.string.line_connected; is Connection.AuthLost -> R.string.line_signed_out; else -> R.string.line_not_connected }))
            }
            item {
                LineRow("Copilot", onFlight, icon = CahangirIcons.Desktop, tint = if (link == CopilotLink.ONLINE) CahangirColors.Accent else CahangirColors.TextMuted,
                    note = stringResource(if (link == null) R.string.line_not_connected else com.cahangir.launcher.feature.flight.linkText(link)))
            }
            item { LineRow("AIR", onFlight, icon = CahangirIcons.Target, tint = if (air != null) CahangirColors.Accent else CahangirColors.TextMuted, note = air ?: stringResource(R.string.line_not_connected)) }
            items(devices.orEmpty(), key = { it.id }) { d ->
                val min = ((now - d.lastSeenAt) / 60_000L).toInt()
                LineRow(d.name, onDevices, icon = CahangirIcons.Devices,
                    note = if (d.lastSeenAt <= 0) d.platform else if (min < 5) stringResource(R.string.line_seen_now) else if (min < 48 * 60) stringResource(R.string.line_ago, durationText(min)) else
                        Instant.ofEpochMilli(d.lastSeenAt).atZone(ZoneId.systemDefault()).let { "${it.dayOfMonth} ${it.month.getDisplayName(DayStyle.SHORT, Locale.getDefault())}" })
            }
        }
    }
}

/** One place that leads to every other: Cahangir's pages first, then the launcher's own. */
class EverythingItem(val icon: ImageVector, val label: Int, val open: () -> Unit)

@Composable
internal fun EverythingSide(groups: List<Pair<Int, List<EverythingItem>>>) {
    SideScreen(stringResource(R.string.line_everything)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Spacing.m)) {
            groups.forEach { (title, items) ->
                item { Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextMuted, modifier = Modifier.padding(start = Spacing.m, top = Spacing.m, bottom = Spacing.xs)) }
                items(items.chunked(2)) { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { i -> LineRow(stringResource(i.label), i.open, Modifier.weight(1f), icon = i.icon) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Today in days since 1970, for limits that change with the day. */
internal fun epochDay(now: Long): Long = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

