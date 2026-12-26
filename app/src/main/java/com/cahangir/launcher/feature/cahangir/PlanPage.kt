package com.cahangir.launcher.feature.cahangir

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.cahangir.launcher.core.cahangir.PlanCalendar
import com.cahangir.launcher.core.cahangir.FreeSlot
import com.cahangir.launcher.core.cahangir.CalendarNotes
import com.cahangir.launcher.core.cahangir.NoteTarget
import com.cahangir.launcher.data.cahangir.CahangirRepository
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.OptionsDivider
import com.cahangir.launcher.designsystem.OptionsItem
import com.cahangir.launcher.designsystem.OptionsMenu
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.glass
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.zIndex
import androidx.activity.compose.BackHandler
import com.cahangir.launcher.core.cahangir.PlanInk
import com.cahangir.launcher.data.cahangir.PlanInkStore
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
 * My plan, as a calendar (layout idea: a month on top, the agenda by day below; drawn in Cahangir's glass and depth).
 *
 * - The month is a glass slab; under each day up to three markers say what it holds (deadline, fixed event, planned
 *   session, reminder). Swipe it sideways for the next/previous month; its handle folds it to the selected week.
 * - Agenda: the selected day and the six after it, each "Nothing planned" or its items with times on the left.
 *   Day: the selected day as a timeline, overlapping items side by side, a line at "now".
 * - "Make plan" (or "Update plan" when tasks changed) and every change to a session produce a PREVIEW that is saved
 *   only on Confirm; the last change can be undone (⋮). "+" opens the command sheet (type or speak to add).
 * Planning runs offline on the phone (shared planner.js); the calendar reads planner.js dayAgenda per day.
 */
@Composable
fun PlanPage(vm: CahangirViewModel, onBack: () -> Unit, onOpenTimetable: () -> Unit = {}, onAdd: () -> Unit = {}) {
    val ui by vm.plan.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val canUndo by vm.canUndoPlan.collectAsStateWithLifecycle()
    val stale by vm.planStale.collectAsStateWithLifecycle()
    val need by vm.planNeed.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    // The item held in the agenda: its menu (edit, move to free time, open the day, delete).
    var menuFor by remember { mutableStateOf<JsonObject?>(null) }
    // The item being edited by hand (or "+"'s chooser), and a weekly event dropped at a new time (only this day or every week?).
    var edit by remember { mutableStateOf<PlanEdit?>(null) }
    // Notes: the item a note is being written on, and the list of all of them.
    var noting by remember { mutableStateOf<NoteTarget?>(null) }
    var notesOpen by remember { mutableStateOf(false) }
    val notes by vm.calendarNotes.collectAsStateWithLifecycle()
    val notesWaiting by vm.calendarNotesWaiting.collectAsStateWithLifecycle()
    val noteTexts = remember(notes) { notes.associate { it.key to it.text } }
    val clearing by vm.weekToClear.collectAsStateWithLifecycle()
    val canRestore by vm.canRestoreWeek.collectAsStateWithLifecycle()
    val noticeUndo by vm.noticeUndo.collectAsStateWithLifecycle()
    var weeklyDrop by remember { mutableStateOf<Pair<JsonObject, Long>?>(null) }
    LaunchedEffect(Unit) { vm.onPageOpened(); vm.refreshAgenda() }
    LaunchedEffect(tasks) { vm.refreshAgenda() }
    val tomorrowOf = { t: TaskItem -> onDay(t.deadline ?: (PlanCalendar.dayStart(System.currentTimeMillis()) + 86_400_000L - 60_000L),
        PlanCalendar.addDays(PlanCalendar.dayStart(System.currentTimeMillis()), 1)) }
    PlanScreen(ui, tasks, canUndo, stale, need = need, notice = notice, onNotice = vm::dismissNotice, noticeUndo = noticeUndo,
        canRestoreWeek = canRestore, notes = noteTexts, actions = PlanActions(
        propose = vm::proposePlan, replan = vm::proposeReplan, undo = { vm.undoPlan() }, select = vm::calendarSelect,
        shiftMonth = vm::calendarShiftMonth, today = { vm.calendarToday() }, onTime = { vm.sessionOnTime(it) },
        lock = { id, l -> vm.sessionLocked(id, l) }, confirm = vm::confirmPreview, discard = { vm.discardPreview() },
        editTask = { edit = PlanEdit.Task(it) }, openTimetable = onOpenTimetable,
        add = { edit = PlanEdit.Choose(ui.selected.takeIf { it > 0 } ?: PlanCalendar.dayStart(System.currentTimeMillis())) },
        edit = { edit = it },
        move = { item, newStart -> if (item.str("type") == "event" && item.flag("recurring")) weeklyDrop = item to newStart else moveItem(vm, item, newStart, onlyThis = false) },
        taskDone = { vm.setTaskDone(it, true) },
        taskTomorrow = { id -> tasks.firstOrNull { it.id == id }?.let { vm.setTaskDeadline(id, tomorrowOf(it)) } },
        menu = { menuFor = it },
        fixOverlap = { a, b -> fixOverlap(vm, a, b) { edit = it } },
        clearWeek = { vm.askClearWeek() }, restoreWeek = { vm.restoreWeek() }, openNotes = { notesOpen = true },
    ))
    menuFor?.let { item -> ItemActionsMenu(vm, item, noted = CalendarNotes.targetOf(item)?.let { it.key in noteTexts } == true, onEdit = { edit = it }, onNote = { noting = it }, onOpenDay = {
        item.long("start")?.let { vm.calendarSelect(PlanCalendar.dayStart(it)) }
    }, onDismiss = { menuFor = null }) }
    clearing?.let { WeekClearDialog(it, onClear = vm::clearWeek, onDismiss = vm::dismissClearWeek) }
    if (notesOpen) NotesDialog(notes, notesWaiting, onEdit = { noting = it.target }, onDelete = { vm.deleteNotes(listOf(it.id)) },
        onDeleteAll = { vm.deleteNotes(notes.map { it.id }) }, onDismiss = { notesOpen = false })
    noting?.let { t -> NoteDialog(t, noteTexts[t.key].orEmpty(), onSave = { vm.saveNote(t, it); noting = null }, onDismiss = { noting = null }) }
    PlanEditorHost(vm, edit, tasks, onChange = { edit = it }, onAsk = onAdd)
    weeklyDrop?.let { (item, newStart) ->
        ScopeDialog(stringResource(R.string.move_scope_title, item.str("title") ?: ""), stringResource(R.string.move_scope_body),
            thisLabel = stringResource(R.string.event_scope_this), allLabel = stringResource(R.string.event_scope_all),
            onThis = { moveItem(vm, item, newStart, onlyThis = true); weeklyDrop = null },
            onAll = { moveItem(vm, item, newStart, onlyThis = false); weeklyDrop = null }, onDismiss = { weeklyDrop = null })
    }
}

/**
 * An item dropped at [newStart] on the Day timeline: same length, new time. Two things are never at once: an event or a
 * session dropped onto another item asks first (replace, the next free time, or back), it is never laid over it.
 */
private fun moveItem(vm: CahangirViewModel, item: JsonObject, newStart: Long, onlyThis: Boolean) {
    val id = item.str("id") ?: return
    val start = item.long("start") ?: return
    val len = (item.long("end") ?: start) - start
    when (item.str("type")) {
        "event" -> {
            val l = maxOf(len, 60_000L)
            vm.saveIfFree(newStart, newStart + l, item.flag("recurring") && !onlyThis, id,
                save = { vm.editEvent(id, start, null, null, null, null, newStart, newStart + l, onlyThis) }, onDone = {},
                moveTo = { at -> vm.editEvent(id, start, null, null, null, null, at, at + l, onlyThis) })
        }
        "block" -> vm.moveBlockChecked(id, newStart, newStart + maxOf(len, 5 * 60_000L))
        "reminder" -> if (newStart > System.currentTimeMillis()) vm.moveReminder(id, item.str("title") ?: "", newStart)
        "deadline" -> vm.setTaskDeadline(id, newStart)
    }
}

/**
 * Two items at one time on a day: a study session moves to the next free time by itself; two fixed events open the later
 * one's editor so the user picks its new time (Cahangir never moves a lesson or a meeting on its own).
 */
private fun fixOverlap(vm: CahangirViewModel, a: FreeSlot.Span, b: FreeSlot.Span, edit: (PlanEdit) -> Unit) {
    val session = listOf(b, a).firstOrNull { it.type == "block" }
    if (session?.id != null) {
        vm.moveBlockChecked(session.id, session.start, session.end)
        return
    }
    val later = if (b.start >= a.start) b else a
    later.id?.let { edit(PlanEdit.Event(it, later.start, later.end, later.title)) }
}

/** The long-press menu of an agenda item: edit, a note for the next plan, the next free time (sessions), its day as a timeline, done, delete. */
@Composable
private fun ItemActionsMenu(vm: CahangirViewModel, item: JsonObject, noted: Boolean, onEdit: (PlanEdit) -> Unit, onNote: (NoteTarget) -> Unit, onOpenDay: () -> Unit, onDismiss: () -> Unit) {
    val type = item.str("type")
    val id = item.str("id") ?: return
    val title = item.str("title").orEmpty()
    val start = item.long("start") ?: 0L
    val end = item.long("end") ?: start
    var deleting by remember { mutableStateOf(false) }
    var weeklyDelete by remember { mutableStateOf(false) }
    val actions = buildList {
        editFor(item)?.let { e -> add(MenuAction(stringResource(R.string.item_edit), CahangirIcons.Edit) { onEdit(e) }) }
        CalendarNotes.targetOf(item)?.let { t -> add(MenuAction(stringResource(if (noted) R.string.note_change else R.string.note_write), CahangirIcons.Note) { onNote(t) }) }
        if (type == "block" && end > start) add(MenuAction(stringResource(R.string.item_next_free), CahangirIcons.Timer) { vm.moveBlockChecked(id, start, end) })
        if (type == "deadline" && !item.flag("done")) add(MenuAction(stringResource(R.string.plan_done), CahangirIcons.Check) { vm.setTaskDone(id, true) })
        add(MenuAction(stringResource(R.string.item_open_day), CahangirIcons.Calendar) { onOpenDay() })
        add(MenuAction(stringResource(R.string.delete), CahangirIcons.Trash, danger = true) {
            if (type == "event" && item.flag("recurring")) weeklyDelete = true else deleting = true
        })
    }
    if (!deleting && !weeklyDelete) ItemMenu(title.ifBlank { "…" }, actions, onDismiss = { if (!deleting && !weeklyDelete) onDismiss() })
    if (deleting) ConfirmDelete(title, { deleting = false; onDismiss() }) {
        when (type) {
            "event" -> vm.deleteEvent(id, start, onlyThis = false)
            "block" -> vm.deleteBlock(id)
            "deadline" -> vm.deleteTask(id)
            "reminder" -> vm.deleteReminderNow(id)
            "birthday" -> vm.deleteRow("birthdays", id)
            "holiday" -> vm.deleteRow("holidays", id)
            else -> item.str("task_id")?.let { vm.deleteTask(it) }
        }
    }
    if (weeklyDelete) ScopeDialog(stringResource(R.string.delete_named, title), stringResource(R.string.delete_scope_body),
        thisLabel = stringResource(R.string.event_scope_this), allLabel = stringResource(R.string.event_scope_all),
        onThis = { vm.deleteEvent(id, start, onlyThis = true); weeklyDelete = false; onDismiss() },
        onAll = { vm.deleteEvent(id, start, onlyThis = false); weeklyDelete = false; onDismiss() },
        onDismiss = { weeklyDelete = false; onDismiss() })
}

/** Everything the Plan screen can ask for; the page wires it to the ViewModel (tests and previews pass their own). */
class PlanActions(
    val propose: () -> Unit, val replan: (JsonObject) -> Unit, val undo: () -> Unit, val select: (Long) -> Unit, val shiftMonth: (Int) -> Unit,
    val today: () -> Unit, val onTime: (String) -> Unit, val lock: (String, Boolean) -> Unit, val confirm: () -> Unit, val discard: () -> Unit,
    val editTask: (String) -> Unit, val openTimetable: () -> Unit, val add: () -> Unit,
    /** Open the hand editor for an item (or a new one). */
    val edit: (PlanEdit) -> Unit = {},
    /** An item held and dragged on the Day timeline to a new start. */
    val move: (JsonObject, Long) -> Unit = { _, _ -> },
    val taskDone: (String) -> Unit = {},
    val taskTomorrow: (String) -> Unit = {},
    /** An item held in the agenda: its menu (edit, next free time, delete...). */
    val menu: (JsonObject) -> Unit = {},
    /** Two items at one time on the selected day: resolve it (a session moves; for two events the later one opens). */
    val fixOverlap: (FreeSlot.Span, FreeSlot.Span) -> Unit = { _, _ -> },
    /** "Clear this week…": opens the question; nothing is deleted yet. */
    val clearWeek: () -> Unit = {},
    val restoreWeek: () -> Unit = {},
    /** The notes written on calendar items. */
    val openNotes: () -> Unit = {},
)

/** The Plan screen itself, stateless apart from what is purely visual (fold, Agenda/Day, the open session). */
@Composable
fun PlanScreen(ui: PlanUi, tasks: List<TaskItem>, canUndo: Boolean, stale: Boolean, actions: PlanActions, nowMs: Long = System.currentTimeMillis(),
               /** Dry run of "Make plan": null = unknown (then [stale] decides), else the key shows only when a change is waiting. */
               need: CahangirRepository.PlanNeed? = null, notice: String? = null, onNotice: () -> Unit = {},
               /** The notice is about a cleared week, so it offers to bring it back. */
               noticeUndo: Boolean = false, canRestoreWeek: Boolean = false,
               /** Notes on calendar items: [NoteTarget.key] to text. */
               notes: Map<String, String> = emptyMap()) {
    var dayView by rememberSaveable { mutableStateOf(false) }
    var folded by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var openSession by remember { mutableStateOf<String?>(null) }
    var showOpen by rememberSaveable { mutableStateOf(false) }
    val titles = remember(tasks) { tasks.associate { it.id to it.title } }
    val priorities = remember(tasks) { tasks.associate { it.id to it.priority } }
    val now = nowMs
    val today = PlanCalendar.dayStart(now)
    val selected = ui.selected.takeIf { it > 0 } ?: today
    val month = ui.month.takeIf { it > 0 } ?: PlanCalendar.monthStart(now)
    val firstDow = remember { java.util.Calendar.getInstance().firstDayOfWeek }
    val accent = CahangirColors.Accent
    val companion = remember(accent) { companionOf(accent) }
    val context = LocalContext.current
    val ink = remember { InkState(PlanInkStore.get(context)) }
    LaunchedEffect(selected) { ink.open(selected) }
    LaunchedEffect(dayView) { if (!dayView) ink.editing = false }
    BackHandler(enabled = ink.editing) { ink.editing = false }

    Box(Modifier.fillMaxSize()) {
        OverlaySurface {
            // Header: the month, the plan's main action, its options. Back = the system gesture.
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = Spacing.xl, end = Spacing.s, top = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics { heading() }) {
                    Text(DateFormat.format("LLLL", Date(month)).toString().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.headlineMedium, color = CahangirColors.TextPrimary)
                    if (!PlanCalendar.sameMonth(month, now) || java.util.Calendar.getInstance().apply { timeInMillis = month }.get(java.util.Calendar.YEAR) != java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))
                        Text(DateFormat.format("yyyy", Date(month)).toString(), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted)
                }
                // "Update plan" only when a plan run would change something (planNeed); with nothing to change, no key at all.
                val showKey = ui.working || need == null || need.needed || ui.preview != null
                if (showKey) Keycap(stringResource(when { ui.working -> R.string.plan_working; (need?.needed ?: stale) -> R.string.plan_update; else -> R.string.plan_make_short }),
                    actions.propose, icon = CahangirIcons.Sparkle, selected = (need?.needed ?: stale) && ui.preview == null)
                else Text(stringResource(R.string.plan_up_to_date), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted)
                Box {
                    IconAction(CahangirIcons.More, stringResource(R.string.plan_options), { menu = true })
                    OptionsMenu(menu, { menu = false }) {
                        OptionsItem(stringResource(R.string.plan_move_unfinished), { menu = false; actions.replan(jsonObjectOf("type" to "move_unfinished", "to" to "tomorrow")) }, CahangirIcons.Move)
                        OptionsItem(stringResource(R.string.plan_undo_last), { menu = false; actions.undo() }, CahangirIcons.Undo, enabled = canUndo)
                        OptionsItem(stringResource(R.string.plan_make_anyway), { menu = false; actions.propose() }, CahangirIcons.Sparkle)
                        OptionsDivider()
                        OptionsItem(stringResource(R.string.timetable_title), { menu = false; actions.openTimetable() }, CahangirIcons.Timer)
                        OptionsItem(stringResource(R.string.notes_menu, notes.size), { menu = false; actions.openNotes() }, CahangirIcons.Note)
                        OptionsDivider()
                        if (canRestoreWeek) OptionsItem(stringResource(R.string.week_restore), { menu = false; actions.restoreWeek() }, CahangirIcons.Undo)
                        OptionsItem(stringResource(R.string.week_clear), { menu = false; actions.clearWeek() }, CahangirIcons.CalendarClear)
                    }
                }
            }
            // Agenda | Day, and a way back to today when another day is selected.
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Keycap(stringResource(R.string.plan_agenda), { dayView = false }, selected = !dayView, minHeight = 40.dp)
                Keycap(stringResource(R.string.plan_day_view), { dayView = true }, selected = dayView, minHeight = 40.dp)
                Spacer(Modifier.weight(1f))
                if (selected != today) OutlinePill(stringResource(R.string.plan_today), actions.today)
            }
            MonthSlab(
                // Day view shows only the selected week (the handle still unfolds the month).
                month = month, selected = selected, today = today, firstDow = firstDow, folded = folded != dayView, days = ui.days,
                accent = accent, companion = companion,
                onSelect = { actions.select(it); openSession = null },
                onSwipe = { dir -> if (folded != dayView) actions.select(PlanCalendar.addDays(selected, 7 * dir)) else actions.shiftMonth(dir) },
                onFold = { folded = it != dayView },
            )
            val open = tasks.filter { !it.done }
            val overdue = open.filter { it.deadline != null && it.deadline < now }
            val unplanned = open.filter { it.id !in ui.plannedTasks && it !in overdue }
            val overlaps = remember(ui.days[selected]) {
                FreeSlot.overlaps((ui.days[selected]?.get("items") as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { it as? JsonObject })
            }
            val header: LazyListScope.() -> Unit = {
                if (ui.failed) item { Text(stringResource(R.string.plan_failed), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted) }
                // Why an update is offered, in words (asked 2026-12-20: it showed with nothing to change and no reason).
                need?.takeIf { it.needed && ui.preview == null && !ui.working }?.let { n -> item {
                    val reasons = listOfNotNull(
                        if (n.newTasks > 0) pluralStringResource(R.plurals.plan_need_new, n.newTasks, n.newTasks) else null,
                        if (n.moved > 0) pluralStringResource(R.plurals.plan_need_moved, n.moved, n.moved) else null,
                        if (n.removed > 0) pluralStringResource(R.plurals.plan_need_removed, n.removed, n.removed) else null,
                    )
                    Text(stringResource(R.string.plan_need_why, reasons.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                } }
                notice?.let { n -> item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent, modifier = Modifier.weight(1f))
                        if (noticeUndo && canRestoreWeek) OutlinePill(stringResource(R.string.plan_undo), actions.restoreWeek)
                        IconAction(CahangirIcons.Close, stringResource(R.string.close), onNotice, size = 40.dp)
                    }
                } }
                if (overlaps.isNotEmpty()) item {
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.m)) {
                        Text(pluralStringResource(R.plurals.plan_overlaps, overlaps.size, overlaps.size), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger)
                        overlaps.take(4).forEach { (a, b) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${a.title.ifBlank { "…" }} ↔ ${b.title.ifBlank { "…" }} · ${clock(maxOf(a.start, b.start))}", style = MaterialTheme.typography.bodySmall,
                                    color = CahangirColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                OutlinePill(stringResource(R.string.plan_overlap_fix), { actions.fixOverlap(a, b) })
                            }
                        }
                    }
                }
                ui.preview?.let { p -> item { PreviewCard(p, titles, onConfirm = actions.confirm, onDiscard = actions.discard) } }
                if (overdue.isNotEmpty() || unplanned.isNotEmpty()) item {
                    NeedsTime(overdue.size, unplanned.size, showOpen, onPlan = actions.propose.takeIf { !ui.working }) { showOpen = !showOpen }
                }
                if (showOpen) {
                    items(overdue, key = { "o" + it.id }) { t -> OpenTaskRow(t, t.deadline?.let { formatShort(it) }, overdue = true, actions) }
                    items(unplanned, key = { "u" + it.id }) { t -> OpenTaskRow(t, t.deadline?.let { formatShort(it) }, overdue = false, actions) }
                }
            }
            val itemUi: @Composable (JsonObject) -> Unit = { item ->
                val openDay: () -> Unit = {
                    item.long("start")?.let { at -> actions.select(PlanCalendar.dayStart(at)); dayView = true; openSession = null }
                    Unit
                }
                PlanItem(item, now, accent, companion, expanded = openSession == item.str("id") && item.str("type") == "block",
                    onTap = {
                        if (item.str("type") == "block") openSession = if (openSession == item.str("id")) null else item.str("id")
                        else editFor(item)?.let(actions.edit)
                    },
                    // Holding an item in the agenda opens its menu: edit, next free time, its day as a timeline, delete.
                    onLongPress = { actions.menu(item) }.takeIf { item.isTappable() },
                    onEditTask = actions.editTask, priority = item.str("task_id")?.let { priorities[it] }, actions = actions,
                    note = if (notes.isEmpty()) null else CalendarNotes.targetOf(item)?.let { notes[it.key] })
            }
            if (dayView) DayTimeline(selected, ui.days[selected], now, accent, companion, header, itemUi, onTap = { item ->
                if (item.str("type") == "block") openSession = if (openSession == item.str("id")) null else item.str("id")
                else editFor(item)?.let(actions.edit)
            }, open = openSession, onMove = actions.move, ink = ink)
            else AgendaList(selected, today, ui.days, header, itemUi)
        }
        // "+": add by typing or speaking (the command sheet), above the list like a raised glass key.
        if (!(dayView && ink.editing)) AddKey(accent, companion, actions.add, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(Spacing.xl))
        // The pen's tools float over the bottom while drawing.
        AnimatedVisibility(dayView && ink.editing, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = Spacing.l),
            enter = fadeIn(tween(Motion.SHORT)) + androidx.compose.animation.slideInVertically(tween(Motion.MEDIUM)) { it / 2 },
            exit = fadeOut(tween(Motion.SHORT)) + androidx.compose.animation.slideOutVertically(tween(Motion.SHORT)) { it / 2 }) {
            InkToolbar(ink)
        }
        InkNoteDialog(ink)
    }
}

/** The month (or, folded, the selected week) as a glass slab: day numbers, markers, a raised selected day. */
@Composable
private fun MonthSlab(
    month: Long, selected: Long, today: Long, firstDow: Int, folded: Boolean, days: Map<Long, JsonObject>,
    accent: Color, companion: Color, onSelect: (Long) -> Unit, onSwipe: (Int) -> Unit, onFold: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(Radii.card)
    val swipe = with(LocalDensity.current) { 56.dp.toPx() }
    val weekdays = remember(firstDow) {
        val loc = java.util.Locale.getDefault()
        List(7) { java.time.DayOfWeek.of(((firstDow + it + 5) % 7) + 1).getDisplayName(java.time.format.TextStyle.SHORT, loc).trimEnd('.').take(3) }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.l).glass(shape).clip(shape)
            .pointerInput(folded) {
                var total = 0f
                detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (abs(total) > swipe) onSwipe(if (total < 0) 1 else -1) }) { c, dx -> c.consume(); total += dx }
            }
            .animateContentSize(tween(Motion.MEDIUM, easing = Motion.Emphasized)),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = Spacing.s)) {
            weekdays.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, textAlign = TextAlign.Center) }
        }
        AnimatedContent(targetState = if (folded) -selected else month, transitionSpec = {
            val dir = if (abs(targetState) > abs(initialState)) 1 else -1
            (slideInHorizontally(tween(Motion.MEDIUM, easing = Motion.Emphasized)) { it / 4 * dir } + fadeIn(tween(Motion.MEDIUM))) togetherWith fadeOut(tween(Motion.SHORT))
        }, label = "month") { key ->
            val grid = if (key < 0) PlanCalendar.weekOf(-key, firstDow) else PlanCalendar.monthGrid(key, firstDow)
            Column {
                grid.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { d -> DayCell(d, inMonth = key < 0 || PlanCalendar.sameMonth(d, key), selected = d == selected, today = d == today,
                            marks = PlanCalendar.marks(days[d]), accent = accent, companion = companion, onClick = { onSelect(d) }, modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }
        // The handle: drag or tap to fold the month into the selected week and back.
        val foldLabel = stringResource(if (folded) R.string.plan_show_month else R.string.plan_show_week)
        Box(
            Modifier.fillMaxWidth().height(28.dp)
                .pointerInput(folded) { detectVerticalDragGestures { c, dy -> c.consume(); if (dy < -6 && !folded) onFold(true) else if (dy > 6 && folded) onFold(false) } }
                .clickable(onClickLabel = foldLabel, role = Role.Button) { onFold(!folded) }
                .semantics { contentDescription = foldLabel },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(CahangirColors.TextMuted.copy(alpha = 0.55f)))
        }
    }
}

@Composable
private fun DayCell(day: Long, inMonth: Boolean, selected: Boolean, today: Boolean, marks: PlanCalendar.Marks, accent: Color, companion: Color,
                    onClick: () -> Unit, modifier: Modifier) {
    val number = PlanCalendar.dayOfMonth(day)
    val shadow = CahangirColors.Shadow
    val description = DateFormat.format("EEEE d MMMM", Date(day)).toString()
    Column(
        modifier
            .height(50.dp)
            // Days of the next or previous month sit on a carved, quieter plane.
            .then(if (!inMonth) Modifier.background(shadow.copy(alpha = 0.22f)) else Modifier)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val disc = 34.dp
        val flat = CahangirColors.Flat
        Box(
            Modifier.size(disc)
                .drawBehind {
                    if (selected && flat) drawCircle(accent)
                    else if (selected) {
                        // A raised disc: soft contact shadow, the lit body, a light top lip.
                        drawCircle(shadow.copy(alpha = 0.45f), size.minDimension / 2f, center.copy(y = center.y + 2.dp.toPx()))
                        drawCircle(Brush.linearGradient(listOf(accent, lerp(accent, companion, 0.55f)), start = Offset.Zero, end = Offset(size.width, size.height)))
                        drawCircle(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.28f), 0.5f to Color.Transparent))
                    } else if (today) {
                        drawCircle(accent, size.minDimension / 2f - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = MaterialTheme.typography.bodyLarge,
                color = when { selected -> CahangirColors.OnAccent; !inMonth -> CahangirColors.TextMuted; else -> CahangirColors.TextPrimary })
        }
        Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            marks.dots().forEach { k -> Box(Modifier.size(4.dp).clip(CircleShape).background(kindColor(k, accent, companion).copy(alpha = if (inMonth) 1f else 0.5f))) }
        }
    }
}

@Composable
private fun kindColor(k: PlanCalendar.Kind?, accent: Color, companion: Color): Color = when (k) {
    PlanCalendar.Kind.EVENT -> accent
    PlanCalendar.Kind.SESSION -> companion
    PlanCalendar.Kind.DEADLINE -> CahangirColors.Danger
    PlanCalendar.Kind.REMINDER, null -> CahangirColors.TextSecondary
}

/** The selected day and the six after it, each with its items or "Nothing planned". */
@Composable
private fun ColumnScope.AgendaList(selected: Long, today: Long, days: Map<Long, JsonObject>, header: LazyListScope.() -> Unit, itemUi: @Composable (JsonObject) -> Unit) {
    val range = remember(selected) { List(7) { PlanCalendar.addDays(selected, it) } }
    LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        header()
        range.forEach { day ->
            item(key = "h$day") { DayHeader(day, today) }
            val items = (days[day]?.get("items") as? JsonArray)?.mapNotNull { it as? JsonObject }
            when {
                items == null -> item(key = "l$day") { Spacer(Modifier.height(Spacing.l)) } // still loading: no flicker of "nothing"
                items.isEmpty() -> item(key = "n$day") {
                    Text(stringResource(R.string.plan_nothing), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted,
                        modifier = Modifier.padding(bottom = Spacing.m))
                }
                else -> items(items, key = { "i$day" + (it.str("type") ?: "") + (it.str("id") ?: "") + (it.long("start") ?: 0) }) { itemUi(it) }
            }
        }
    }
}

@Composable
private fun DayHeader(day: Long, today: Long) {
    val rel = PlanCalendar.relative(day, today)
    Row(Modifier.padding(top = Spacing.m, bottom = Spacing.xs).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Bottom) {
        Text(DateFormat.format("MMM d", Date(day)).toString(), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
        Spacer(Modifier.width(Spacing.m))
        Text(when (rel) { 0 -> stringResource(R.string.plan_today); 1 -> stringResource(R.string.plan_tomorrow); -1 -> stringResource(R.string.plan_yesterday)
            else -> DateFormat.format("EEEE", Date(day)).toString() },
            style = MaterialTheme.typography.bodyMedium, color = if (rel == 0) CahangirColors.Accent else CahangirColors.TextMuted)
    }
}

/** One item: its time on the left, then a raised glass slab with a coloured edge (what kind of thing it is). */
@Composable
private fun PlanItem(item: JsonObject, now: Long, accent: Color, companion: Color, expanded: Boolean, onTap: () -> Unit,
                     onEditTask: (String) -> Unit, priority: String?, actions: PlanActions, onLongPress: (() -> Unit)? = null, note: String? = null) {
    val type = item.str("type")
    val kind = PlanCalendar.kindOf(item)
    val done = item.str("status") == "done" || item.flag("done")
    val start = item.long("start") ?: 0; val end = item.long("end") ?: start
    val color = kindColor(kind, accent, companion)
    val shape = RoundedCornerShape(Radii.small)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(64.dp).padding(top = Spacing.m)) {
            when {
                item.flag("all_day") -> Text(stringResource(R.string.plan_all_day), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                else -> {
                    Text(clock(start), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary)
                    if (end > start) Text(clock(end), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
            }
        }
        Column(
            Modifier.weight(1f).glass(shape, level = if (item.isTappable()) GlassLevel.Raised else GlassLevel.Card, shadow = item.isTappable()).clip(shape)
                .then(if (item.isTappable()) Modifier.combinedClickable(onClick = onTap, onLongClick = onLongPress, role = Role.Button,
                    onLongClickLabel = onLongPress?.let { stringResource(R.string.plan_day_view) }) else Modifier)
                .drawBehind { drawRect(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f))), size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) }
                .padding(start = Spacing.l, end = Spacing.m, top = Spacing.m, bottom = Spacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.str("title") ?: "", style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (done) CahangirColors.TextMuted else CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                if (done) StatusChip(stringResource(R.string.plan_done))
                else if (item.flag("locked")) StatusChip(stringResource(R.string.plan_pinned))
            }
            val length = if (type == "block") minutesText((end - start) / 60_000) else null
            val meta = listOfNotNull(labelFor(type)?.let { stringResource(it) }, length,
                priority?.takeIf { type == "block" }?.let { stringResource(R.string.plan_priority_short, stringResource(priorityLabel(it))) })
            if (meta.isNotEmpty()) Text(meta.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
            note?.let {
                Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Icon(CahangirIcons.Note, null, tint = CahangirColors.Accent, modifier = Modifier.size(16.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = Spacing.xs))
                }
            }
            if (type == "block" && expanded) item.str("reason")?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted) }
            AnimatedVisibility(expanded && type == "block" && !done) { SessionActions(item, now, onEditTask, actions) }
        }
    }
}

@Composable
private fun SessionActions(item: JsonObject, now: Long, onEditTask: (String) -> Unit, actions: PlanActions) {
    val id = item.str("id") ?: ""
    val planned = (((item.long("end") ?: 0) - (item.long("start") ?: 0)) / 60_000).toInt()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.s)) {
        val start = item.long("start") ?: 0
        if (start <= now) {
            // What happened in a session that has started: recorded for learning, later sessions adapt.
            ChoiceChip(stringResource(R.string.plan_done_on_time), false, { actions.onTime(id) }, role = Role.Button)
            for (extra in listOf(15, 30, 60)) ChoiceChip(stringResource(R.string.plan_took_longer, extra), false,
                { actions.replan(jsonObjectOf("type" to "overrun", "block_id" to id, "actual_minutes" to planned + extra)) }, role = Role.Button)
            // Finished early: while the session is still running, the real minutes so far are what the planner learns from
            // (it used to record "planned − 15" whatever really happened). After the planned end, the old estimate stays.
            val end = item.long("end") ?: start
            val elapsed = ((now - start) / 60_000).toInt()
            val early = if (now < end) elapsed.coerceIn(5, maxOf(5, planned - 5)) else maxOf(5, planned - 15)
            if (planned > 20) ChoiceChip(
                if (now < end) stringResource(R.string.plan_finished_now, early) else stringResource(R.string.plan_finished_early), false,
                { actions.replan(jsonObjectOf("type" to "early", "block_id" to id, "actual_minutes" to early)) }, role = Role.Button)
            ChoiceChip(stringResource(R.string.plan_missed), false, { actions.replan(jsonObjectOf("type" to "missed", "block_id" to id)) }, role = Role.Button)
        } else if (!item.flag("locked")) {
            // Not started yet: the user is busy then, so the planner proposes another time (shown as "Moved").
            ChoiceChip(stringResource(R.string.plan_cant_then), false, { actions.replan(jsonObjectOf("type" to "unavailable",
                "start" to start, "end" to (item.long("end") ?: start), "label" to (item.str("title") ?: ""))) }, role = Role.Button)
        }
        ChoiceChip(stringResource(if (item.flag("locked")) R.string.plan_unpin else R.string.plan_pin), item.flag("locked"),
            { actions.lock(id, !item.flag("locked")) }, role = Role.Button)
        editFor(item)?.let { e -> ChoiceChip(stringResource(R.string.session_edit_open), false, { actions.edit(e) }, role = Role.Button) }
        item.str("task_id")?.let { taskId -> ChoiceChip(stringResource(R.string.task_edit_open), false, { onEditTask(taskId) }, role = Role.Button) }
    }
}

/**
 * The selected day as a timeline: an hour rail, items placed by time (overlaps side by side), all-day items on top,
 * a line at "now". Tapping a session shows its actions under the timeline.
 */
@Composable
private fun ColumnScope.DayTimeline(day: Long, agenda: JsonObject?, now: Long, accent: Color, companion: Color, header: LazyListScope.() -> Unit,
                                    itemUi: @Composable (JsonObject) -> Unit, onTap: (JsonObject) -> Unit, open: String?,
                                    onMove: (JsonObject, Long) -> Unit = { _, _ -> }, ink: InkState? = null) {
    val items = (agenda?.get("items") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    val allDay = items.filter { it.flag("all_day") }
    val timed = items.filter { !it.flag("all_day") }
    // Zoom: the user's hour height (pinch or the − / + keys), kept between visits.
    val hour = (ink?.hourDp ?: PlanInk.DEFAULT_HOUR_DP).dp
    val lanes = remember(timed) { PlanCalendar.lanes(timed.map { (it.long("start") ?: 0) to (it.long("end") ?: 0) }) }
    val firstHour = remember(timed, day) {
        val fromItems = timed.minOfOrNull { (((it.long("start") ?: day) - day) / 3_600_000).toInt() }
        val fromNow = if (now in day until day + 86_400_000L) ((now - day) / 3_600_000).toInt() else null
        val fromInk = ink?.takeIf { it.day == day }?.ink?.let { PlanInk.firstMinute(it) }?.let { (it / 60f).toInt() }
        (listOfNotNull(fromItems, fromNow, fromInk).minOrNull() ?: 8).coerceIn(0, 23).let { maxOf(0, it - 1) }
    }
    val list = rememberLazyListState()
    val density = LocalDensity.current
    LazyColumn(
        Modifier.fillMaxWidth().weight(1f).then(if (ink == null) Modifier else Modifier.timelinePinch(
            onPinch = { zoom, centroidY, panY ->
                // Keep the hour under the fingers where it is: scroll by how much the content above it grew.
                val railTop = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "rail" }?.offset
                val (next, grow) = PlanInk.zoomAround(ink.hourDp, zoom, if (railTop != null) centroidY - railTop else 0f)
                ink.setHour(next)
                list.dispatchRawDelta(grow - panY)
            },
            onEnd = { ink.saveZoom() },
        )),
        state = list, userScrollEnabled = ink?.editing != true,
        contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = if (ink?.editing == true) 200.dp else 112.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        header()
        item(key = "dayhead") {
            Text(DateFormat.format("EEEE, d MMMM", Date(day)).toString(), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                modifier = Modifier.padding(top = Spacing.s).semantics { heading() })
            if (timed.any { it.isMovable() }) Text(stringResource(R.string.move_hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        }
        if (allDay.isNotEmpty()) items(allDay, key = { "a" + (it.str("id") ?: "") }) { itemUi(it) }
        if (timed.isEmpty() && allDay.isEmpty()) item(key = "none") {
            Text(stringResource(R.string.plan_nothing), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
        }
        if (ink != null) item(key = "railtools") { TimelineControls(ink) }
        item(key = "rail") {
            val hours = (firstHour until 24)
            val railTop = day + firstHour * 3_600_000L
            val lineColor = CahangirColors.Hairline
            val hourPx = with(density) { hour.toPx() }
            BoxWithConstraints(Modifier.fillMaxWidth().height(hour * hours.count())) {
                val labelW = 68.dp
                val laneArea = maxWidth - labelW
                val labelPx = with(density) { labelW.toPx() }
                val lanePx = with(density) { laneArea.toPx() }
                val railMinute = firstHour * 60f
                val toPx: (PlanInk.Point) -> Offset = { p -> Offset(labelPx + p.x * lanePx, (p.minute - railMinute) / 60f * hourPx) }
                // Hour lines and labels.
                hours.forEachIndexed { i, h ->
                    Row(Modifier.offset(y = hour * i).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(clock(day + h * 3_600_000L), Modifier.width(labelW).offset(y = (-7).dp), style = MaterialTheme.typography.labelSmall,
                            color = CahangirColors.TextMuted, maxLines = 1, softWrap = false)
                        Box(Modifier.weight(1f).height(1.dp).background(lineColor))
                    }
                }
                // Items.
                timed.forEachIndexed { i, it ->
                    val s = (it.long("start") ?: railTop); val e = maxOf(it.long("end") ?: s, s + 20 * 60_000L)
                    val top = hour * ((s - railTop) / 3_600_000f)
                    val height = (hour * ((e - s) / 3_600_000f)).coerceAtLeast(28.dp)
                    val (lane, count) = lanes[i]
                    val w = laneArea / count
                    TimelineBlock(it, kindColor(PlanCalendar.kindOf(it), accent, companion), selected = open == it.str("id"),
                        modifier = Modifier.offset(x = labelW + w * lane, y = top).width(w - 2.dp).height(height - 2.dp), onTap = { onTap(it) },
                        hourPx = hourPx, onMove = { newStart -> onMove(it, newStart.coerceIn(day, day + 86_400_000L - 5 * 60_000L)) },
                        hourDp = hour.value, blockHeight = height)
                }
                // Now.
                if (now in railTop until day + 86_400_000L) {
                    val y = hour * ((now - railTop) / 3_600_000f)
                    Box(Modifier.offset(x = labelW - 4.dp, y = y - 4.dp).size(8.dp).clip(CircleShape).background(accent))
                    Box(Modifier.offset(x = labelW, y = y - 1.dp).width(laneArea).height(2.dp).background(accent))
                }
                // The pen layer: lines over the blocks, notes over the lines, and (while drawing) a sheet that takes the finger.
                if (ink != null && ink.day == day) {
                    val noteScale = hour.value / PlanInk.DEFAULT_HOUR_DP
                    InkCanvas(ink, Modifier.matchParentSize(), toPx)
                    if (!ink.editing) InkNotes(ink, noteScale, toPx)
                    else {
                        val eraser = with(density) { 18.dp.toPx() }
                        Box(Modifier.matchParentSize().inkInput(ink, lanePx, hourPx, eraser) { o ->
                            PlanInk.clampPoint(PlanInk.Point((o.x - labelPx) / lanePx, railMinute + o.y / hourPx * 60f))
                        })
                        // Notes sit above the sheet, so text can change one and the eraser can rub one out with a tap.
                        InkNotes(ink, noteScale, toPx)
                    }
                }
            }
        }
        // The tapped session, with its actions.
        timed.firstOrNull { it.str("id") == open && it.str("type") == "block" }?.let { s -> item(key = "open") { itemUi(s) } }
    }
    LaunchedEffect(day) { list.scrollToItem(0) }
}

/** Every calendar item can be opened: a study session (its actions), an event, a deadline (its task) or a reminder (its editor). */
private fun JsonObject.isTappable(): Boolean = str("type") in EDITABLE || str("task_id") != null
private val EDITABLE = setOf("block", "event", "deadline", "reminder", "birthday", "holiday")

/** What can be held and dragged on the timeline: timed items that are not finished. */
private fun JsonObject.isMovable(): Boolean = str("type") in EDITABLE && !flag("all_day") && str("status") != "done" && !flag("done")

/** Dragged this far (px, [hourPx] per hour) → minutes, in 5-minute steps. */
private fun snapMinutes(dy: Float, hourPx: Float): Int = if (hourPx <= 0f) 0 else ((dy / hourPx) * 12f).roundToInt() * 5

@Composable
private fun TimelineBlock(item: JsonObject, color: Color, selected: Boolean, modifier: Modifier, onTap: () -> Unit,
                          hourPx: Float = 0f, onMove: (Long) -> Unit = {}, hourDp: Float = PlanInk.DEFAULT_HOUR_DP, blockHeight: androidx.compose.ui.unit.Dp = 0.dp) {
    val shape = RoundedCornerShape(10.dp)
    val haptic = LocalHapticFeedback.current
    var dragY by remember(item) { mutableFloatStateOf(0f) }
    var dragging by remember(item) { mutableStateOf(false) }
    val movable = item.isMovable() && hourPx > 0f
    val shift = snapMinutes(dragY, hourPx) * 60_000L
    val start = item.long("start") ?: 0
    val lift by animateFloatAsState(if (dragging) 1f else 0f, tween(Motion.SHORT), label = "lift")
    val moveLabel = if (movable) stringResource(R.string.move_hint) else null
    Column(
        modifier
            .zIndex(if (dragging) 2f else 0f)
            // The gesture sits outside the moving layer, so the finger's travel is measured against the rail, not the block.
            .then(if (movable) Modifier.pointerInput(item) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dragging = true; dragY = 0f; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragEnd = {
                        val m = snapMinutes(dragY, hourPx)
                        dragging = false; dragY = 0f
                        if (m != 0) onMove(start + m * 60_000L)
                    },
                    onDragCancel = { dragging = false; dragY = 0f },
                ) { change, amount ->
                    change.consume()
                    val before = snapMinutes(dragY, hourPx)
                    dragY += amount.y
                    if (snapMinutes(dragY, hourPx) != before) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            } else Modifier)
            // Held: the block lifts off the rail (bigger, deeper shadow) and follows the finger in 5-minute steps.
            .graphicsLayer {
                translationY = dragY
                scaleX = 1f + 0.04f * lift; scaleY = 1f + 0.04f * lift
                shadowElevation = 18.dp.toPx() * lift; this.shape = shape; clip = false
            }
            .glass(shape, level = if (item.isTappable()) GlassLevel.Raised else GlassLevel.Card, shadow = item.isTappable()).clip(shape)
            .then(if (selected || dragging) Modifier.border(1.5.dp, color, shape) else Modifier)
            .background(color.copy(alpha = if (dragging) 0.26f else 0.14f))
            .then(if (item.isTappable()) Modifier.clickable(role = Role.Button, onClick = onTap) else Modifier)
            .semantics { if (moveLabel != null) stateDescription = moveLabel }
            .drawBehind { drawRect(color, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
    ) {
        // Zoomed in, a block grows and says more: a bigger title, then its kind and length, then (sessions) why it is there.
        val titleStyle = when {
            hourDp >= 150f -> MaterialTheme.typography.titleMedium
            hourDp >= 100f -> MaterialTheme.typography.titleSmall
            hourDp < 52f -> MaterialTheme.typography.labelMedium
            else -> MaterialTheme.typography.labelLarge
        }
        val lines = when { blockHeight >= 140.dp -> 4; blockHeight >= 72.dp -> 3; blockHeight >= 44.dp -> 2; else -> 1 }
        Text(item.str("title") ?: "", style = titleStyle, color = CahangirColors.TextPrimary, maxLines = lines, overflow = TextOverflow.Ellipsis)
        if (dragging) Text(stringResource(R.string.move_to, timeRange(item, shift)), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        else Text(timeRange(item), style = if (hourDp >= 100f) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
            color = CahangirColors.TextSecondary, maxLines = 1)
        if (!dragging && blockHeight >= 88.dp) {
            val mins = ((item.long("end") ?: start) - start) / 60_000L
            val kind = when (item.str("type")) { "block" -> R.string.timeline_kind_session; "deadline" -> R.string.timeline_kind_deadline; "reminder" -> R.string.item_kind_reminder; else -> R.string.timeline_kind_event }
            Text(stringResource(kind) + if (mins > 0) " · " + minutesText(mins) else "", style = MaterialTheme.typography.labelSmall,
                color = color, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
        if (!dragging && blockHeight >= 150.dp && item.str("type") == "block") item.str("reason")?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Open tasks without a session: one quiet line that unfolds into the list. */
@Composable
private fun NeedsTime(overdue: Int, unplanned: Int, open: Boolean, onPlan: (() -> Unit)? = null, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Row(Modifier.fillMaxWidth().glass(shape, level = GlassLevel.Raised).clip(shape).clickable(role = Role.Button, onClick = onToggle)
        .padding(horizontal = Spacing.l, vertical = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (overdue > 0) Text(pluralStringResource(R.plurals.plan_overdue_n, overdue, overdue), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger)
            if (unplanned > 0) Text(pluralStringResource(R.plurals.plan_unplanned_n, unplanned, unplanned), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        }
        if (onPlan != null) Keycap(stringResource(R.string.plan_needs_time_plan), onPlan, icon = CahangirIcons.Sparkle, minHeight = 36.dp,
            modifier = Modifier.padding(end = Spacing.s))
        Icon(if (open) CahangirIcons.ChevronUp else CahangirIcons.ChevronDown, null, tint = CahangirColors.TextMuted)
    }
}

/** "+": a round raised key lit from inside, the same material as the popups' main keys. */
@Composable
private fun AddKey(accent: Color, companion: Color, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val down by animateFloatAsState(if (pressed) 1f else 0f, tween(Motion.SHORT), label = "add")
    val flat = CahangirColors.Flat
    val shadow = CahangirColors.Shadow
    Box(
        modifier.size(64.dp)
            .drawBehind { if (!flat) drawCircle(shadow.copy(alpha = 0.5f), size.minDimension / 2f, center.copy(y = center.y + (5 - 3 * down).dp.toPx())) }
            .graphicsLayer { translationY = down * 3.dp.toPx() }
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(accent, if (flat) accent else lerp(accent, companion, 0.6f))))
            .drawBehind { if (!flat) drawCircle(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.3f), 0.55f to Color.Transparent)) }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(CahangirIcons.Plus, stringResource(R.string.plan_add), tint = CahangirColors.OnAccent, modifier = Modifier.size(28.dp))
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
@OptIn(ExperimentalLayoutApi::class)
private fun OpenTaskRow(t: TaskItem, due: String?, overdue: Boolean, actions: PlanActions) {
    GlassCard(contentPadding = PaddingValues(Spacing.m), onClick = { actions.editTask(t.id) }) {
        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        if (due != null) Text(due, style = MaterialTheme.typography.bodySmall, color = if (overdue) CahangirColors.Danger else CahangirColors.TextSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.s)) {
            ChoiceChip(stringResource(R.string.overdue_done), false, { actions.taskDone(t.id) }, role = Role.Button)
            if (overdue) ChoiceChip(stringResource(R.string.overdue_tomorrow), false, { actions.taskTomorrow(t.id) }, role = Role.Button)
            ChoiceChip(stringResource(R.string.overdue_edit), false, { actions.editTask(t.id) }, role = Role.Button)
        }
    }
}

private fun labelFor(type: String?) = when (type) {
    "event" -> R.string.plan_fixed
    "deadline" -> R.string.plan_deadline
    "reminder" -> R.string.plan_reminder
    "birthday" -> R.string.plan_birthday
    "holiday" -> R.string.plan_holiday
    else -> null
}

@Composable
private fun timeRange(item: JsonObject, shift: Long = 0L): String {
    val s = (item.long("start") ?: return "") + shift
    val e = (item.long("end") ?: (s - shift)) + shift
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
