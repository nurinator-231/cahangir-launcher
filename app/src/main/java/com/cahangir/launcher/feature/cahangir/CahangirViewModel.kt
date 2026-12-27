package com.cahangir.launcher.feature.cahangir

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.cahangir.launcher.AppContainer
import com.cahangir.launcher.core.cahangir.AdminProblem
import com.cahangir.launcher.core.cahangir.ApprovalProblem
import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.cahangir.OwnerProblem
import com.cahangir.launcher.core.cahangir.PairingApproval
import com.cahangir.launcher.core.cahangir.PairingPayload
import com.cahangir.launcher.core.cahangir.PairingRef
import com.cahangir.launcher.core.cahangir.Proposals
import com.cahangir.launcher.core.cahangir.Command
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.flag
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import com.cahangir.launcher.data.cahangir.CahangirRepository
import com.cahangir.launcher.data.cahangir.CahangirRepository.ChatOutcome
import com.cahangir.launcher.data.cahangir.CahangirRepository.PairResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.cahangir.launcher.core.cahangir.JoinProblem
import com.cahangir.launcher.core.cahangir.JoinRequest
import com.cahangir.launcher.core.cahangir.JoinLink
import com.cahangir.launcher.core.cahangir.PlanCalendar
import com.cahangir.launcher.core.cahangir.AlarmSettings
import com.cahangir.launcher.core.cahangir.ReminderStyle

/**
 * One chat message shown in the panel. Kept in memory only (never written to disk), at most [MAX_CHAT] messages.
 * [reply] is the structured command answer (preview, options, confirmation) for Cahangir's messages;
 * [voice] marks a user message that came from speech (shown with a microphone mark, processed identically).
 */
data class ChatMessage(val fromUser: Boolean, val text: String, val reply: Command.Reply? = null, val voice: Boolean = false, val ai: Boolean = false)

data class Upcoming(val date: java.time.LocalDate, val title: String, val kind: String)

data class WorkspaceStats(val openTasks: Int, val doneThisWeek: Int, val sessionsPlanned: Int, val sessionsDone: Int, val freeWeekMinutes: Int?)

data class GoalsUi(
    val goals: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    /** planner.js suggestFreeTime: {start, end, minutes, kind (deep|focus|review|sport), goal_id, title}. */
    val suggestions: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val loaded: Boolean = false,
)

data class WorkspaceUi(
    val loaded: Boolean = false,
    val today: DayRibbon? = null,
    val week: List<DayRibbon> = emptyList(),
    /** Tomorrow, from the server or counted on this phone: [week] is empty without the server. */
    val tomorrow: DayRibbon? = null,
    val birthdays: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val holidays: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val upcoming: List<Upcoming> = emptyList(),
    val stats: WorkspaceStats? = null,
    val waking: kotlinx.serialization.json.JsonObject = DEFAULT_WAKING,
    val settingsOnServer: Boolean = false,
    val settingsProblem: Boolean = false,
    /** Today's evening wrap-up (done, still open, tomorrow's first item), counted at the last refresh. */
    val wrapUp: com.cahangir.launcher.core.cahangir.Evening.WrapUp? = null,
) {
    companion object {
        val DEFAULT_WAKING = com.cahangir.launcher.core.cahangir.jsonObjectOf("default" to listOf("08:00", "22:00"))

        /** Waking window of ISO weekday [iso] in minutes (0, 0 = no planning that day). Same rule as the server and planner.js. */
        fun window(w: kotlinx.serialization.json.JsonObject, iso: Int): Pair<Int, Int> {
            val e = if (w.containsKey(iso.toString())) w[iso.toString()] else w["default"]
            val arr = e as? kotlinx.serialization.json.JsonArray ?: return if (w.containsKey(iso.toString())) 0 to 0 else 8 * 60 to 22 * 60
            fun m(i: Int) = (arr.getOrNull(i) as? kotlinx.serialization.json.JsonPrimitive)?.content?.split(":")?.let { (it[0].toIntOrNull() ?: 0) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) } ?: 0
            return m(0) to m(1)
        }
    }
}

/** A pasted "Paste from Claude" list read on this phone ([parsed]), and how many lines were saved last time. */
data class ImportUi(val parsed: com.cahangir.launcher.core.cahangir.ImportFormat.Parsed? = null, val saved: Int? = null, val saving: Boolean = false,
                    /** Older timetable lessons at the same time that the saved lessons replaced. */
                    val replaced: Int = 0,
                    /** What the last save did (added, updated, replaced, moved sessions, a new timetable). */
                    val result: CahangirRepository.ImportResult? = null,
                    /** Per line: new, already saved (starts skipped) or an update of a saved item ([ImportMerge]). */
                    val actions: Map<Int, com.cahangir.launcher.core.cahangir.ImportMerge.Action> = emptyMap(),
                    /** Meeting lines (by line number) whose time already has a fixed event: keeping the line replaces it. */
                    val eventClashes: Map<Int, List<CahangirRepository.Clash>> = emptyMap(),
                    /** The lessons of the list are the whole new timetable (the old one goes to the history). */
                    val newTimetable: Boolean = false,
                    /** Lesson lines (by line number) that clash with saved lessons: keeping the line replaces those. */
                    val clashes: Map<Int, List<com.cahangir.launcher.core.cahangir.Timetable.Lesson>> = emptyMap(),
                    /** Lesson lines that clash with an earlier line of the same list (line → that earlier line). */
                    val innerClashes: Map<Int, Int> = emptyMap())

data class SourcesUi(
    val busy: Boolean = false,
    val list: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val open: kotlinx.serialization.json.JsonObject? = null,
    val needsServer: Boolean = false,
    val problem: String? = null,
)

/** [pending] = the reply that waits for the user (a question, a confirmation or the offline preview). */
data class ChatUi(val messages: List<ChatMessage> = emptyList(), val sending: Boolean = false, val problem: ChatOutcome? = null) {
    val pending: Command.Reply? get() = messages.lastOrNull()?.reply?.takeIf { it.waitsForUser }
}

data class ProposalUi(val text: String = "", val working: Boolean = false, val result: Proposals.Result? = null)

/**
 * UI state for the Cahangir pages (tasks, reminders, devices, status, memory, chat). Navigation stays in
 * LauncherViewModel; data and business rules live in [CahangirRepository] and core/cahangir.
 */
class CahangirViewModel(private val repo: CahangirRepository) : ViewModel() {
    val connection = repo.connection
    val sync = repo.sync
    val tasks = repo.tasks
    val reminders = repo.reminders
    val memories = repo.memories
    val capabilities = repo.capabilities
    val deviceId: String get() = repo.deviceId

    private val _chat = MutableStateFlow(ChatUi())
    val chat: StateFlow<ChatUi> = _chat.asStateFlow()

    private val _proposal = MutableStateFlow(ProposalUi())
    val proposal: StateFlow<ProposalUi> = _proposal.asStateFlow()

    private val _pairing = MutableStateFlow<PairResult?>(null)
    val pairing: StateFlow<PairResult?> = _pairing.asStateFlow()
    private val _pairBusy = MutableStateFlow(false)
    val pairBusy: StateFlow<Boolean> = _pairBusy.asStateFlow()

    private val _devices = MutableStateFlow<List<CahangirApi.Device>?>(null)
    val devices: StateFlow<List<CahangirApi.Device>?> = _devices.asStateFlow()

    fun onPageOpened() = repo.ensureLoaded()

    /** Reads again what this page's window already shows (it was changed in another window, or time went by). */
    val revision: StateFlow<Long> = repo.revision
    fun refreshShown() {
        if (_plan.value.month != 0L) refreshAgenda()
        if (_workspace.value.loaded) { refreshWorkspace(); refreshGoals() }
        if (_timetable.value.saved.isNotEmpty()) refreshTimetable()
    }

    // Tasks and reminders
    fun createTask(title: String) { if (title.isNotBlank()) viewModelScope.launch { repo.createTask(title) } }
    fun setTaskDone(id: String, done: Boolean) = viewModelScope.launch { repo.setTaskDone(id, done); refreshAgenda() }
    fun deleteTask(id: String) = viewModelScope.launch { repo.deleteTask(id); refreshAgenda() }
    fun createReminder(text: String, due: Long, notifyHere: Boolean) { if (text.isNotBlank()) viewModelScope.launch { repo.createReminder(text, due, null, notifyHere) } }
    fun setNotifyHere(id: String, on: Boolean) = viewModelScope.launch { repo.setNotifyHere(id, on) }
    fun completeReminder(id: String) = viewModelScope.launch { repo.completeReminder(id) }
    fun deleteReminder(id: String) = viewModelScope.launch { repo.deleteReminder(id) }
    fun updateTask(id: String, title: String, deadline: Long?, priority: String, minutes: Int?) =
        viewModelScope.launch { repo.updateTask(id, title, deadline, priority, minutes); refreshAgenda() }
    fun updateReminder(id: String, text: String, due: Long) = viewModelScope.launch { repo.updateReminder(id, text, due) }
    val planStale: StateFlow<Boolean> = repo.planStale

    /**
     * Whether "Make plan" would change anything, and why (a dry run of the planner, nothing saved). The Plan page offers
     * "Update plan" only when this says so (asked 2026-12-20: it showed with nothing to change). Null = not known yet.
     */
    private val _planNeed = MutableStateFlow<CahangirRepository.PlanNeed?>(null)
    val planNeed: StateFlow<CahangirRepository.PlanNeed?> = _planNeed.asStateFlow()
    private var planNeedJob: Job? = null
    fun checkPlanNeed() {
        planNeedJob?.cancel()
        planNeedJob = viewModelScope.launch { kotlinx.coroutines.delay(400); _planNeed.value = repo.planNeed() }
    }

    /** A short note after Cahangir moved things by itself (e.g. study sessions off a new lesson), shown once on the Plan page. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()
    /** The notice is about a cleared week: it carries "Undo". */
    private val _noticeUndo = MutableStateFlow(false)
    val noticeUndo: StateFlow<Boolean> = _noticeUndo.asStateFlow()
    fun dismissNotice() { _notice.value = null; _noticeUndo.value = false }
    private fun noteMoved(n: Int) { if (n > 0) show(repo.text(com.cahangir.launcher.R.plurals.sessions_moved, n)) }
    private fun show(text: String, undo: Boolean = false) { _notice.value = text; _noticeUndo.value = undo }

    // ---- "Clear this week": what would go is shown first; nothing goes before the user's yes, and it can come back ----
    private val _weekToClear = MutableStateFlow<com.cahangir.launcher.core.cahangir.WeekReset.Contents?>(null)
    val weekToClear: StateFlow<com.cahangir.launcher.core.cahangir.WeekReset.Contents?> = _weekToClear.asStateFlow()
    val canRestoreWeek: StateFlow<Boolean> = repo.canRestoreWeek
    fun askClearWeek() = viewModelScope.launch { _weekToClear.value = repo.weekContents(_plan.value.selected.takeIf { it > 0 } ?: System.currentTimeMillis()) }
    fun dismissClearWeek() { _weekToClear.value = null }
    fun clearWeek(parts: Set<com.cahangir.launcher.core.cahangir.WeekReset.Part>) {
        val week = _weekToClear.value ?: return
        _weekToClear.value = null
        edit { val n = repo.clearWeek(week.weekStart, parts); if (n > 0) show(repo.text(com.cahangir.launcher.R.plurals.week_cleared, n), undo = true); refreshTimetable() }
    }
    fun restoreWeek() = edit { if (repo.restoreWeek() > 0) show(repo.string(com.cahangir.launcher.R.string.week_restored)); refreshTimetable() }

    // ---- Timetable by hand: add, edit, clear, and a pasted list as the whole new timetable ----
    /** Saved lessons that would be in class at the same time as [lesson] (other than [excludeId]). */
    suspend fun lessonClashes(lesson: com.cahangir.launcher.core.cahangir.Timetable.Lesson, excludeId: String?): List<com.cahangir.launcher.core.cahangir.Timetable.Saved> =
        repo.timetableSaved().filter { it.id != excludeId && com.cahangir.launcher.core.cahangir.Timetable.clashes(it.lesson, lesson) }
    fun saveLesson(id: String?, lesson: com.cahangir.launcher.core.cahangir.Timetable.Lesson, replace: Collection<String>,
                   alert: com.cahangir.launcher.core.cahangir.ItemAlerts.Rule? = null) = viewModelScope.launch {
        val saved = repo.saveLesson(id, lesson, replace)
        setItemAlert("events:$saved", alert)
        refreshTimetable(); refreshAgenda()
    }
    fun clearTimetable() = viewModelScope.launch { repo.clearTimetable(); refreshTimetable(); refreshAgenda(); refreshWorkspace() }

    // Home widgets: the next timetable lessons (Next lesson), read off the main thread when home shows that widget.
    private val savedHome = HomePlanFile.read(repo.savedHome(), java.time.LocalDate.now())
    private val _lessons = MutableStateFlow<List<com.cahangir.launcher.data.cahangir.LessonAt>?>(savedHome.lessons)
    val upcomingLessons: StateFlow<List<com.cahangir.launcher.data.cahangir.LessonAt>?> = _lessons.asStateFlow()
    fun refreshLessons() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
        _lessons.value = runCatching { repo.upcomingLessons(System.currentTimeMillis()).take(4) }.getOrElse { _lessons.value.orEmpty() }
    }

    // Timetable: a photo is read on the device into a draft the user checks (choices, unclear letters) before saving.
    private val _timetable = MutableStateFlow(TimetableUi())
    val timetable: StateFlow<TimetableUi> = _timetable.asStateFlow()
    fun refreshTimetable() = viewModelScope.launch {
        val lessons = repo.timetable(); val history = repo.timetableHistory(); val saved = repo.timetableSaved()
        _timetable.update { it.copy(lessons = lessons, history = history, saved = saved) }
    }
    /** Removes timetable lessons (all weeks) by event id, then reloads the page. */
    fun removeLessons(ids: Collection<String>) = viewModelScope.launch {
        if (ids.isEmpty()) return@launch
        repo.deleteLessons(ids); refreshTimetable(); refreshAgenda(); refreshWorkspace()
    }
    fun readTimetablePhoto(uri: android.net.Uri) {
        _timetable.update { it.copy(reading = true, failed = false) }
        viewModelScope.launch {
            val draft = try { repo.readTimetablePhoto(uri) } catch (e: Exception) { null }
            _timetable.update { ui ->
                ui.copy(reading = false, failed = draft == null, draft = draft,
                    choice = draft?.cells.orEmpty().filter { it.options.size == 1 }.associate { TimetableUi.key(it) to 0 }, titles = emptyMap())
            }
        }
    }
    fun chooseTimetableOption(cell: com.cahangir.launcher.core.cahangir.Timetable.Cell, index: Int) =
        _timetable.update { it.copy(choice = it.choice + (TimetableUi.key(cell) to index)) }
    fun editTimetableTitle(cell: com.cahangir.launcher.core.cahangir.Timetable.Cell, title: String) =
        _timetable.update { it.copy(titles = it.titles + (TimetableUi.key(cell) to title.trim())) }
    fun discardTimetableDraft() = _timetable.update { it.copy(draft = null, choice = emptyMap(), titles = emptyMap(), failed = false) }
    fun saveTimetableDraft() {
        val lessons = _timetable.value.chosen() ?: return
        viewModelScope.launch { repo.saveTimetable(lessons); discardTimetableDraft(); refreshTimetable() }
    }
    fun restoreTimetable(lessons: List<com.cahangir.launcher.core.cahangir.Timetable.Lesson>) =
        viewModelScope.launch { repo.saveTimetable(lessons); refreshTimetable() }

    // Plan (schedule engine): previews are confirmed before anything is saved; the last change can be undone.
    private val _plan = MutableStateFlow(PlanUi())
    val plan: StateFlow<PlanUi> = _plan.asStateFlow()
    val canUndoPlan: StateFlow<Boolean> = repo.canUndoPlan
    fun refreshAgenda() = viewModelScope.launch {
        repo.repairOcrTextOnce()
        val now = System.currentTimeMillis()
        _plan.update { it.copy(today = repo.agenda(now), week = repo.week(now), plannedTasks = repo.plannedTaskIds(now)) }
        if (_plan.value.month == 0L) _plan.update { it.copy(month = PlanCalendar.monthStart(now), selected = PlanCalendar.dayStart(now)) }
        loadCalendar()
        checkPlanNeed()
    }

    // ---- The Plan page's calendar: a month on top, the agenda of the selected day and the following ones below ----
    private var calendarJob: Job? = null

    fun calendarSelect(dayMs: Long) {
        val d = PlanCalendar.dayStart(dayMs)
        _plan.update { it.copy(selected = d, month = if (PlanCalendar.sameMonth(d, it.month)) it.month else PlanCalendar.monthStart(d)) }
        loadCalendar()
    }

    /** Swipe: the previous/next month; the selection follows to the 1st (or to today in the current month). */
    fun calendarShiftMonth(shift: Int) {
        val now = System.currentTimeMillis()
        val m = PlanCalendar.monthStart(_plan.value.month.takeIf { it > 0 } ?: now, shift)
        _plan.update { it.copy(month = m, selected = if (PlanCalendar.sameMonth(m, now)) PlanCalendar.dayStart(now) else m) }
        loadCalendar()
    }

    fun calendarToday() = calendarSelect(System.currentTimeMillis())

    private fun loadCalendar() {
        val ui = _plan.value
        if (ui.month == 0L) return
        val grid = PlanCalendar.monthGrid(ui.month, java.util.Calendar.getInstance().firstDayOfWeek)
        val from = minOf(grid.first(), ui.selected)
        val to = maxOf(PlanCalendar.addDays(grid.last(), 1), PlanCalendar.addDays(ui.selected, 7))
        var n = 0; var d = from
        while (d < to && n < 62) { d = PlanCalendar.addDays(d, 1); n++ }
        calendarJob?.cancel()
        calendarJob = viewModelScope.launch { val days = repo.agendaDays(from, n); _plan.update { it.copy(days = days) } }
    }
    fun proposePlan() {
        if (_plan.value.working) return
        _plan.update { it.copy(working = true) }
        viewModelScope.launch {
            val p = repo.proposePlan()
            if (p != null && p.isEmpty) { repo.markPlanCurrent(); _planNeed.value = CahangirRepository.PlanNeed() }
            _plan.update { it.copy(working = false, preview = p, failed = p == null) }
        }
    }
    fun proposeReplan(change: kotlinx.serialization.json.JsonObject) {
        if (_plan.value.working) return
        _plan.update { it.copy(working = true) }
        viewModelScope.launch { val p = repo.proposeReplan(change); _plan.update { it.copy(working = false, preview = p, failed = p == null) } }
    }
    fun confirmPreview() {
        val p = _plan.value.preview ?: return
        _plan.update { it.copy(preview = null) }
        viewModelScope.launch { repo.applyPlan(p); _planNeed.value = CahangirRepository.PlanNeed(); refreshAgenda() }
    }
    fun discardPreview() = _plan.update { it.copy(preview = null, failed = false) }
    fun undoPlan() = viewModelScope.launch { repo.undoLastPlan(); refreshAgenda() }
    fun sessionOnTime(id: String) = viewModelScope.launch { repo.completeSessionOnTime(id); refreshAgenda() }
    fun sessionLocked(id: String, locked: Boolean) = viewModelScope.launch { repo.setSessionLocked(id, locked); refreshAgenda() }
    // ---- Editing calendar items by hand (Plan page): everything Cahangir can add or change, the user can too ----
    private val itemAlertPrefs = repo.itemAlertPrefs
    val itemAlertDefaults = itemAlertPrefs.defaults
    val itemAlertOverrides = itemAlertPrefs.overrides
    val dayOnlyAlertMinute = itemAlertPrefs.dayOnlyMinute
    val taskRemindAt = itemAlertPrefs.remindAt
    fun setDayOnlyAlertMinute(minute: Int?) { itemAlertPrefs.setDayOnlyMinute(minute); viewModelScope.launch { repo.rescheduleAlarms() } }
    fun setTaskRemindAt(taskId: String, at: Long?) { itemAlertPrefs.setRemindAt(taskId, at); viewModelScope.launch { repo.rescheduleAlarms() } }
    fun setItemAlert(target: String, rule: com.cahangir.launcher.core.cahangir.ItemAlerts.Rule?) {
        itemAlertPrefs.setOverride(target, rule); viewModelScope.launch { repo.rescheduleAlarms() }
    }
    fun setItemAlertDefault(kind: com.cahangir.launcher.core.cahangir.ItemAlerts.Kind, rule: com.cahangir.launcher.core.cahangir.ItemAlerts.Rule) {
        itemAlertPrefs.setDefault(kind, rule); viewModelScope.launch { repo.rescheduleAlarms() }
    }
    suspend fun event(id: String) = repo.event(id)
    suspend fun block(id: String) = repo.block(id)
    /** Saves an edit and then the item's alert choice (a new item gets its alert once its id is known: only the default). */
    private fun edit(block: suspend () -> Unit) = viewModelScope.launch { block(); refreshAgenda() }
    fun createEvent(title: String, start: Long, end: Long, location: String, notes: String, weekly: Boolean, alert: com.cahangir.launcher.core.cahangir.ItemAlerts.Rule?) =
        edit {
            repo.createEvent(title, start, end, location, notes, weekly)?.let { id -> if (alert != null) itemAlertPrefs.setOverride("events:$id", alert); repo.rescheduleAlarms() }
            noteMoved(repo.moveSessionsOffFixed())
        }
    fun editEvent(id: String, shownStart: Long, title: String?, location: String?, notes: String?, weekly: Boolean?, newStart: Long, newEnd: Long, onlyThis: Boolean) =
        edit { repo.editEvent(id, shownStart, title, location, notes, weekly, newStart, newEnd, onlyThis); noteMoved(repo.moveSessionsOffFixed()) }
    fun deleteEvent(id: String, shownStart: Long, onlyThis: Boolean) = edit { repo.deleteEvent(id, shownStart, onlyThis) }

    /**
     * A save waiting because its time is taken: Replace (fixed events make room), Move to the next free time ([nextFree],
     * via [moveTo]), Change time or Cancel. [canReplace] is false for a study session: it never pushes a lesson away.
     */
    class ClashPrompt(val clashes: List<com.cahangir.launcher.data.cahangir.CahangirRepository.Clash>, val newWeekly: Boolean,
                      val save: () -> Unit, val onDone: () -> Unit, val nextFree: Long? = null, val moveTo: ((Long) -> Unit)? = null,
                      val canReplace: Boolean = true)
    private val _clashPrompt = MutableStateFlow<ClashPrompt?>(null)
    val clashPrompt: StateFlow<ClashPrompt?> = _clashPrompt.asStateFlow()

    /**
     * Saves [save] at once when [start, end) is free; otherwise asks first (two things are never at the same time).
     * Study sessions in the way are not a reason to ask: they are flexible and move to free time after the save.
     * [moveTo] (the same save at another start) enables "Next free time".
     */
    fun saveIfFree(start: Long, end: Long, weekly: Boolean, excludeId: String?, save: () -> Unit, onDone: () -> Unit,
                   moveTo: ((Long) -> Unit)? = null, isSession: Boolean = false) {
        viewModelScope.launch {
            val all = repo.timeClashes(start, end, weekly, excludeId)
            val clashes = if (isSession) all else all.filter { !it.session }
            if (clashes.isEmpty()) { save(); onDone(); return@launch }
            val next = if (moveTo != null && !weekly) repo.nextFree(start, end - start, excludeId, withSessions = isSession) else null
            _clashPrompt.value = ClashPrompt(clashes, weekly, save, onDone, next, moveTo, canReplace = !isSession)
        }
    }

    /** "Next free time": the item is saved at the free start found for it instead. */
    fun moveToFree() {
        val p = _clashPrompt.value ?: return
        _clashPrompt.value = null
        val at = p.nextFree ?: return
        p.moveTo?.invoke(at); p.onDone()
    }

    /** Replace: the clashing events make room, then the new one is saved. */
    fun replaceAndSave() {
        val p = _clashPrompt.value ?: return
        _clashPrompt.value = null
        viewModelScope.launch { repo.replaceClashes(p.clashes, p.newWeekly); p.save(); p.onDone() }
    }

    /** Change time ([cancel] false: back to the editor) or Cancel ([cancel] true: the new event is not saved). */
    fun dismissClash(cancel: Boolean) {
        val p = _clashPrompt.value ?: return
        _clashPrompt.value = null
        if (cancel) p.onDone()
    }
    fun moveBlock(id: String, start: Long, end: Long) = edit { repo.moveBlock(id, start, end) }
    /** A study session moved by hand (drag or editor): onto free time at once, else the clash prompt with the next free time. */
    fun moveBlockChecked(id: String, start: Long, end: Long, onDone: () -> Unit = {}) =
        saveIfFree(start, end, false, id, save = { moveBlock(id, start, end) }, onDone = onDone,
            moveTo = { at -> moveBlock(id, at, at + (end - start)) }, isSession = true)
    fun deleteBlock(id: String) = edit { repo.deleteBlock(id) }
    fun setTaskDeadline(id: String, deadline: Long?) = edit { repo.setTaskDeadline(id, deadline) }
    fun addTask(title: String, deadline: Long?, priority: String, minutes: Int?, alert: com.cahangir.launcher.core.cahangir.ItemAlerts.Rule?, remindAt: Long? = null) {
        if (title.isNotBlank()) edit {
            val id = repo.createTask(title.trim(), deadline, priority, minutes)
            if (alert != null) itemAlertPrefs.setOverride("tasks:$id", alert)
            if (remindAt != null) itemAlertPrefs.setRemindAt(id, remindAt)
            if (alert != null || remindAt != null) repo.rescheduleAlarms()
        }
    }
    /** A reminder made here notifies on this phone; [style]: ring or notification (DEFAULT = the Alarms setting). */
    fun addReminder(text: String, due: Long, style: ReminderStyle) {
        if (text.isNotBlank()) edit { val id = repo.createReminder(text, due, null, notifyHere = true); if (style != ReminderStyle.DEFAULT) { repo.alarmPrefs.setStyle(id, style); repo.rescheduleAlarms() } }
    }
    fun moveReminder(id: String, text: String, due: Long) = edit { repo.updateReminder(id, text, due) }
    fun deleteReminderNow(id: String) = edit { repo.deleteReminder(id) }

    // Notes on calendar items: kept on this phone (and synced once the server knows them), copied out as text.
    val calendarNotes = repo.calendarNotes
    val calendarNotesWaiting = repo.calendarNotesWaiting
    fun saveNote(target: com.cahangir.launcher.core.cahangir.NoteTarget, text: String) = viewModelScope.launch { repo.saveNote(target, text) }
    fun deleteNotes(ids: Collection<String>) = viewModelScope.launch { repo.deleteNotes(ids) }

    // Persistent alarms (Part 16): presentation on THIS phone only
    val alarmSettings: StateFlow<AlarmSettings> = repo.alarmPrefs.settings
    val reminderStyles: StateFlow<Map<String, ReminderStyle>> = repo.alarmPrefs.styles
    fun setReminderStyle(id: String, style: ReminderStyle) { repo.alarmPrefs.setStyle(id, style); viewModelScope.launch { repo.rescheduleAlarms() } }
    fun updateAlarmSettings(transform: (AlarmSettings) -> AlarmSettings) { repo.alarmPrefs.updateSettings(transform); viewModelScope.launch { repo.rescheduleAlarms() } }

    // Planner proposals (offline): understand → review → save
    fun propose(text: String) {
        if (text.isBlank() || _proposal.value.working) return
        _proposal.value = ProposalUi(text, working = true)
        viewModelScope.launch { _proposal.update { it.copy(working = false, result = repo.propose(text)) } }
    }

    fun acceptProposals(notifyHere: Boolean) {
        val items = _proposal.value.result?.items ?: return
        viewModelScope.launch {
            for (item in items) when (item) {
                is Proposals.TaskProposal -> repo.createTask(item.title, item.deadline, item.priority, item.estimatedMinutes, item.category)
                is Proposals.ReminderProposal -> repo.createReminder(item.title, item.due, item.repeat, notifyHere)
            }
            _proposal.value = ProposalUi()
        }
    }

    fun discardProposals() { _proposal.value = ProposalUi() }

    // Pairing and devices
    fun pair(address: String, allowLan: Boolean, secret: String, deviceName: String) {
        if (_pairBusy.value) return
        _pairBusy.value = true
        viewModelScope.launch {
            _pairing.value = repo.pair(address, allowLan, secret, deviceName)
            _pairBusy.value = false
            if (_pairing.value == PairResult.Ok) loadDevices()
        }
    }

    fun clearPairResult() { _pairing.value = null }
    fun unpair(wipe: Boolean) = viewModelScope.launch { repo.unpair(wipe); _devices.value = null; _chat.value = ChatUi(); closeApproval(); hideScanPrompt(); hideJoin() }
    fun rotateToken(done: (Boolean) -> Unit) = viewModelScope.launch { done(repo.rotateToken()) }
    fun syncNow() = viewModelScope.launch { repo.syncNow() }
    fun loadDevices() = viewModelScope.launch { _devices.value = repo.devices() }

    // ---- Admin mode (server 4.5+): removing devices (AdminDevices.kt) -----------------------------------------
    /** OFF → SIGN_IN (owner sign-in, if not signed in) → PROOF (password + admin code) → ON (≈5 min, server-checked). */
    enum class AdminStage { OFF, SIGN_IN, PROOF, ON }
    data class AdminUi(
        val stage: AdminStage = AdminStage.OFF,
        val mfa: Boolean = false,
        val busy: Boolean = false,
        val signInProblem: OwnerProblem? = null,
        val problem: AdminProblem? = null,
        val adminUntil: Long? = null,
        val registry: List<CahangirApi.RegistryDevice>? = null,
        val removing: String? = null,
        val removedName: String? = null,
    )
    private val _admin = MutableStateFlow(AdminUi())
    val admin: StateFlow<AdminUi> = _admin.asStateFlow()
    private var adminExpiry: Job? = null

    fun openAdmin() {
        _admin.value = AdminUi(stage = if (repo.ownerSignedIn()) AdminStage.PROOF else AdminStage.SIGN_IN)
    }

    fun adminSignIn(username: String, password: String, otp: String?, recovery: String?) {
        if (_admin.value.busy) return
        _admin.update { it.copy(busy = true, signInProblem = null, problem = null) }
        viewModelScope.launch {
            when (val p = repo.ownerSignIn(username, password, otp, recovery)) {
                null -> _admin.update { it.copy(busy = false, stage = AdminStage.PROOF, mfa = false) }
                OwnerProblem.MFA_REQUIRED -> _admin.update { it.copy(busy = false, mfa = true) }
                else -> _admin.update { it.copy(busy = false, signInProblem = p) }
            }
        }
    }

    fun adminElevate(password: String, code: String) {
        if (_admin.value.busy || password.isEmpty() || code.isBlank()) return
        _admin.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch {
            when (val r = repo.adminElevate(password, code)) {
                is CahangirRepository.AdminCall.Ok -> if (r.value.admin) {
                    _admin.update { it.copy(busy = false, stage = AdminStage.ON, adminUntil = r.value.adminUntil, removedName = null) }
                    watchAdminExpiry(r.value.adminUntil)
                    loadRegistry()
                } else _admin.update { it.copy(busy = false, problem = AdminProblem.FAILED) }
                is CahangirRepository.AdminCall.Failed -> adminFailed(r.problem)
            }
        }
    }

    private fun watchAdminExpiry(until: Long?) {
        adminExpiry?.cancel()
        if (until == null) return
        adminExpiry = viewModelScope.launch {
            delay((until - System.currentTimeMillis()).coerceAtLeast(0))
            _admin.update { if (it.stage == AdminStage.ON) it.copy(stage = AdminStage.PROOF, adminUntil = null, registry = null, problem = AdminProblem.ADMIN_ENDED) else it }
        }
    }

    private fun adminFailed(p: AdminProblem) {
        _admin.update {
            when (p) {
                AdminProblem.SIGN_IN_NEEDED -> it.copy(busy = false, removing = null, stage = AdminStage.SIGN_IN, adminUntil = null, registry = null, problem = p)
                AdminProblem.ADMIN_ENDED -> it.copy(busy = false, removing = null, stage = AdminStage.PROOF, adminUntil = null, registry = null, problem = p)
                else -> it.copy(busy = false, removing = null, problem = p)
            }
        }
        if (p == AdminProblem.SIGN_IN_NEEDED || p == AdminProblem.ADMIN_ENDED) adminExpiry?.cancel()
    }

    private fun loadRegistry() = viewModelScope.launch {
        when (val r = repo.adminDevices()) {
            is CahangirRepository.AdminCall.Ok -> _admin.update { it.copy(registry = r.value) }
            is CahangirRepository.AdminCall.Failed -> adminFailed(r.problem)
        }
    }

    fun removeDevice(device: CahangirApi.RegistryDevice) {
        val s = _admin.value
        if (s.stage != AdminStage.ON || s.removing != null || device.id == deviceId) return
        _admin.update { it.copy(removing = device.id, problem = null, removedName = null) }
        viewModelScope.launch {
            when (val r = repo.removeDevice(device.id)) {
                is CahangirRepository.AdminCall.Ok -> {
                    _admin.update { st -> st.copy(removing = null, removedName = device.name, registry = st.registry?.filterNot { it.id == device.id }) }
                    loadRegistry(); loadDevices()
                }
                is CahangirRepository.AdminCall.Failed -> {
                    adminFailed(r.problem)
                    if (r.problem == AdminProblem.NOT_FOUND) { loadRegistry(); loadDevices() }
                }
            }
        }
    }

    /** Ends admin mode on the server (best effort; it also ends by itself) and closes the card. */
    fun closeAdmin() {
        adminExpiry?.cancel()
        val wasOn = _admin.value.stage == AdminStage.ON
        _admin.value = AdminUi()
        if (wasOn) viewModelScope.launch { repo.adminExit() }
    }

    // ---- Approving a new device from a scanned QR code ----------------------------------------
    /** The pairing secret is kept only here, in memory, while this flow is open. */
    data class ApprovalUi(
        val active: Boolean = false,
        val ref: PairingRef? = null,
        val notACahangirCode: Boolean = false,
        val signIn: Boolean = false,
        val mfa: Boolean = false,
        val signInProblem: OwnerProblem? = null,
        val busy: Boolean = false,
        val details: CahangirApi.PairingDetails? = null,
        val problem: ApprovalProblem? = null,
        val decided: Boolean? = null, // true approved, false rejected
        val scannerUnavailable: Boolean = false,
        /** This flow makes an invite for a new phone (after owner sign-in) instead of approving a scanned code. */
        val inviting: Boolean = false,
        val invite: InviteView? = null,
    )

    /**
     * An invite on screen. [inviteId] null = the server can't make invites (older than 4.3): [qr] carries only the address.
     * [joinedName] = the device that used it; [ended] = expired or cancelled without being used.
     */
    data class InviteView(val qr: String, val inviteId: String?, val expiresAt: Long?, val joinedName: String? = null, val ended: Boolean = false)
    private var inviteJob: Job? = null

    /** Devices > Add a device > Invite a phone. The owner signs in first (same card as for approvals). */
    fun startInvite() {
        inviteJob?.cancel()
        _approval.value = ApprovalUi(active = true, inviting = true)
        if (repo.ownerSignedIn()) createInvite() else _approval.update { it.copy(signIn = true) }
    }

    private fun createInvite() {
        inviteJob?.cancel()
        _approval.update { it.copy(busy = true, problem = null, invite = null) }
        inviteJob = viewModelScope.launch {
            when (val r = repo.createInvite()) {
                is CahangirRepository.InviteResult.AddressOnly -> _approval.update { it.copy(busy = false, invite = InviteView(r.qr, null, null)) }
                is CahangirRepository.InviteResult.Problem -> _approval.update {
                    if (r.problem == ApprovalProblem.SIGN_IN_NEEDED) it.copy(busy = false, signIn = true) else it.copy(busy = false, problem = r.problem)
                }
                is CahangirRepository.InviteResult.Created -> {
                    val id = r.invite.inviteId
                    _approval.update { it.copy(busy = false, invite = InviteView(r.qr, id, r.invite.expiresAt)) }
                    while (true) {
                        delay(2_000)
                        if (System.currentTimeMillis() > r.invite.expiresAt + 3_000) { _approval.update { it.copy(invite = it.invite?.copy(ended = true)) }; break }
                        val (status, name) = repo.inviteStatus(id) ?: continue
                        when (status) {
                            "used" -> { _approval.update { it.copy(invite = it.invite?.copy(joinedName = name ?: "")) }; loadDevices(); break }
                            "expired", "cancelled" -> { _approval.update { it.copy(invite = it.invite?.copy(ended = true)) }; break }
                        }
                    }
                }
            }
        }
    }

    private val _approval = MutableStateFlow(ApprovalUi())
    val approval: StateFlow<ApprovalUi> = _approval.asStateFlow()

    // ---- This phone joining by QR (JoinPrompt.kt): it shows its own code, another device approves it ----------
    /** START = scan an invite (or other ways in); CONFIRM/CONNECTING = joining with a scanned invite; ADDRESS = typing it. */
    enum class JoinStage { START, CONFIRM, CONNECTING, ADDRESS, PREPARING, WAITING, EXPIRED, REJECTED, CONNECTED }
    data class JoinUi(
        val visible: Boolean = false,
        val stage: JoinStage = JoinStage.START,
        val link: JoinLink? = null,
        val request: JoinRequest? = null,
        val problem: JoinProblem? = null,
        val address: String = "",
        val lan: Boolean = false,
    )
    private val _join = MutableStateFlow(JoinUi())
    val join: StateFlow<JoinUi> = _join.asStateFlow()
    private var joinJob: Job? = null

    /** Opens the join popup; with a remembered server the code is requested at once. */
    /** Opens the join popup on its first step: scan the invite a connected phone shows. */
    fun showJoin() {
        val last = repo.lastServer()
        _join.value = JoinUi(visible = true, address = last?.first ?: "", lan = last?.second ?: false)
    }

    /** A code scanned on the join popup. Only a Cahangir join code is acted on; the server is confirmed before connecting. */
    fun onJoinScanned(text: String?, deviceName: String, appVersion: String) {
        val link = JoinLink.parse(text)
        when {
            link == null -> _join.update { it.copy(stage = JoinStage.START, problem = if (PairingPayload.parse(text) != null) JoinProblem.APPROVAL_CODE else JoinProblem.NOT_AN_INVITE) }
            link.hasInvite -> _join.update { it.copy(stage = JoinStage.CONFIRM, link = link, problem = null) }
            // Server older than 4.3: the code only carried the address; show this phone's own code for the other one to scan.
            else -> startJoin(link.serverUrl, link.lan, deviceName, appVersion)
        }
    }

    fun joinScannerUnavailable() { _join.update { it.copy(stage = JoinStage.START, problem = JoinProblem.SCANNER_UNAVAILABLE) } }

    /** Joins with the confirmed invite: one call, nothing to wait for. */
    fun confirmJoin(deviceName: String, appVersion: String) {
        val link = _join.value.link ?: return
        if (_join.value.stage == JoinStage.CONNECTING) return
        joinJob?.cancel()
        _join.update { it.copy(stage = JoinStage.CONNECTING, problem = null) }
        joinJob = viewModelScope.launch {
            val p = repo.redeemInvite(link, deviceName, appVersion)
            _join.update { if (p == null) it.copy(stage = JoinStage.CONNECTED, link = null) else it.copy(stage = JoinStage.START, link = null, problem = p) }
        }
    }

    /** Back to the first step (the scanned invite is dropped). */
    fun restartJoin() { joinJob?.cancel(); repo.cancelJoin(); _join.update { it.copy(stage = JoinStage.START, link = null, request = null, problem = null) } }

    /** Back to the address form ("Change server"); the open request is dropped. */
    fun editJoinAddress() { joinJob?.cancel(); repo.cancelJoin(); _join.update { it.copy(stage = JoinStage.ADDRESS, request = null, problem = null) } }

    fun startJoin(address: String, lan: Boolean, deviceName: String, appVersion: String) {
        joinJob?.cancel()
        _join.update { it.copy(stage = JoinStage.PREPARING, request = null, problem = null, address = address, lan = lan) }
        joinJob = viewModelScope.launch {
            when (val r = repo.startJoin(address, lan, deviceName, appVersion)) {
                is CahangirRepository.JoinStart.Problem -> _join.update { it.copy(stage = JoinStage.ADDRESS, problem = r.problem) }
                is CahangirRepository.JoinStart.Showing -> {
                    _join.update { it.copy(stage = JoinStage.WAITING, request = r.request) }
                    var wait = r.request.pollIntervalMs
                    while (true) {
                        delay(wait)
                        // The server is the authority on expiry, but a code that is visibly over is not shown as live.
                        if (System.currentTimeMillis() > r.request.expiresAt + 3_000) { repo.cancelJoin(); _join.update { it.copy(stage = JoinStage.EXPIRED) }; break }
                        when (val p = repo.pollJoin()) {
                            is CahangirRepository.JoinPoll.Waiting -> wait = p.nextDelayMs
                            CahangirRepository.JoinPoll.Connected -> { _join.update { it.copy(stage = JoinStage.CONNECTED, request = null) }; break }
                            CahangirRepository.JoinPoll.Rejected -> { _join.update { it.copy(stage = JoinStage.REJECTED, request = null) }; break }
                            CahangirRepository.JoinPoll.Expired -> { _join.update { it.copy(stage = JoinStage.EXPIRED) }; break }
                            is CahangirRepository.JoinPoll.Problem -> { _join.update { it.copy(stage = JoinStage.ADDRESS, request = null, problem = p.problem) }; break }
                        }
                    }
                }
            }
        }
    }

    /** Closes the popup and stops waiting (a "Connected" popup just closes). */
    fun hideJoin() {
        joinJob?.cancel(); joinJob = null
        repo.cancelJoin()
        _join.value = JoinUi()
    }

    // The glass "Scan a QR code" popup on Devices (ScanPrompt.kt). Memory only; it only leads into the flow below.
    private val _scanPrompt = MutableStateFlow(false)
    val scanPrompt: StateFlow<Boolean> = _scanPrompt.asStateFlow()
    fun showScanPrompt() { _scanPrompt.value = true }
    fun hideScanPrompt() { _scanPrompt.value = false }

    fun openApproval() { _approval.value = ApprovalUi(active = true) }
    fun closeApproval() {
        inviteJob?.cancel(); inviteJob = null
        // An invite closed before it was used is cancelled at once (it would also expire on its own).
        _approval.value.invite?.let { inv -> if (inv.inviteId != null && inv.joinedName == null && !inv.ended) viewModelScope.launch { repo.cancelInvite(inv.inviteId) } }
        _approval.value = ApprovalUi()
    }
    fun scannerUnavailable() { _approval.value = ApprovalUi(active = true, scannerUnavailable = true) }

    /** A scanned or pasted code. Anything that is not a Cahangir pairing code is refused before any network call. */
    fun onPairingCode(text: String?) {
        val ref = PairingPayload.parse(text)
        if (ref == null) { _approval.update { ApprovalUi(active = true, notACahangirCode = true) }; return }
        _approval.value = ApprovalUi(active = true, ref = ref)
        if (repo.ownerSignedIn()) inspect() else _approval.update { it.copy(signIn = true) }
    }

    fun ownerSignIn(username: String, password: String, otp: String?, recovery: String?) {
        if (_approval.value.busy) return
        _approval.update { it.copy(busy = true, signInProblem = null) }
        viewModelScope.launch {
            val p = repo.ownerSignIn(username, password, otp, recovery)
            when (p) {
                null -> { _approval.update { it.copy(busy = false, signIn = false, mfa = false) }; if (_approval.value.inviting) createInvite() else inspect() }
                OwnerProblem.MFA_REQUIRED -> _approval.update { it.copy(busy = false, mfa = true) }
                else -> _approval.update { it.copy(busy = false, signInProblem = p) }
            }
        }
    }

    private fun inspect() {
        val ref = _approval.value.ref ?: return
        _approval.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch { apply(repo.inspectPairing(ref)) }
    }

    fun decide(approve: Boolean, scopes: Collection<String>, name: String?) {
        val s = _approval.value
        val ref = s.ref ?: return
        val d = s.details ?: return
        if (s.busy) return // one decision at a time: no double approvals from double taps
        _approval.update { it.copy(busy = true, problem = null) }
        val granted = PairingApproval.grantable(d.scopes.map { it.scope }, scopes)
        viewModelScope.launch {
            val r = repo.decidePairing(ref, approve, granted, name?.takeIf { it.isNotBlank() && it.trim() != d.deviceName })
            if (r is CahangirRepository.Approval.Done) {
                _approval.update { it.copy(busy = false, decided = approve) }
                loadDevices()
            } else apply(r)
        }
    }

    private fun apply(r: CahangirRepository.Approval) {
        _approval.update {
            when (r) {
                is CahangirRepository.Approval.Details -> it.copy(busy = false, details = r.details)
                is CahangirRepository.Approval.Problem ->
                    if (r.problem == ApprovalProblem.SIGN_IN_NEEDED) it.copy(busy = false, signIn = true)
                    else it.copy(busy = false, problem = r.problem)
                CahangirRepository.Approval.Done -> it.copy(busy = false)
            }
        }
    }
    fun refreshStatus() = viewModelScope.launch { repo.refreshCapabilities() }

    // Universal command input: typed text and speech transcripts go through the same pipeline.
    private val _commandEvents = kotlinx.coroutines.flow.MutableSharedFlow<Command.Action>(extraBufferCapacity = 4)
    /** Navigation the command asked for (open the Plan preview, a Workspace section). Collected by the launcher. */
    val commandEvents: kotlinx.coroutines.flow.SharedFlow<Command.Action> = _commandEvents

    fun send(text: String, channel: Command.Channel = Command.Channel.TEXT, items: List<Command.Item>? = null) {
        val t = text.trim()
        if (t.isEmpty() || _chat.value.sending) return
        val session = _chat.value.pending?.sessionId
        val withUser = (_chat.value.messages + ChatMessage(true, t, voice = channel == Command.Channel.VOICE)).takeLast(MAX_CHAT)
        _chat.value = ChatUi(withUser, sending = true)
        viewModelScope.launch {
            val reply = repo.command(t, channel, session, items)
            _chat.update { ui -> ChatUi((ui.messages + ChatMessage(false, reply.message, reply)).takeLast(MAX_CHAT)) }
            reply.action?.let { _commandEvents.tryEmit(it) }
            if (reply.status == Command.Status.EXECUTED) refreshAgenda()
        }
    }

    /** A tapped option or a confirmation button: sent like a typed answer (same pipeline, same session). */
    fun answer(text: String) = send(text)

    /** "Belə başa düşdüm": the user's yes, with the list as they left it (edited or not). */
    fun confirmItems(items: List<Command.Item>) = send(Command.YES, items = items)

    /** A created item was tapped: open it where it can be edited. */
    fun openItem(entity: String, id: String) { _commandEvents.tryEmit(Command.Action.OpenItem(entity, id)) }

    private val _focusItem = MutableStateFlow<Pair<String, String>?>(null)
    /** The task or reminder the Tasks page should open in its edit dialog (entity to id); consumed once. */
    val focusItem: StateFlow<Pair<String, String>?> = _focusItem.asStateFlow()
    fun focus(entity: String, id: String) { _focusItem.value = entity to id }
    fun focusConsumed() { _focusItem.value = null }

    /** Offline preview confirmed: the items are saved on this phone and wait to sync (said exactly so). */
    fun saveOfflinePreview(notifyHere: Boolean, savedMessage: String) {
        val result = _chat.value.pending?.offline ?: return
        viewModelScope.launch {
            val n = repo.saveOffline(result, notifyHere)
            _chat.update { ui -> ChatUi((ui.messages + ChatMessage(false, savedMessage, Command.savedOnPhone(savedMessage, n))).takeLast(MAX_CHAT)) }
        }
    }

    fun discardPending(message: String) {
        val p = _chat.value.pending ?: return
        if (p.sessionId != null) { send(Command.CANCEL); return }
        _chat.update { ui -> ChatUi((ui.messages + ChatMessage(false, message, Command.Reply(Command.Status.CANCELLED, message))).takeLast(MAX_CHAT)) }
    }

    /** Free-form question to the server's optional AI router (only when the user asks for it). */
    fun askAi(text: String) {
        if (_chat.value.sending) return
        _chat.update { it.copy(sending = true, problem = null) }
        viewModelScope.launch {
            val outcome = repo.chat(listOf("user" to text))
            _chat.update { ui ->
                if (outcome is ChatOutcome.Reply) ChatUi((ui.messages + ChatMessage(false, outcome.text, ai = true)).takeLast(MAX_CHAT))
                else ui.copy(sending = false, problem = outcome)
            }
        }
    }

    fun clearChat() { _chat.value = ChatUi() }

    // ---- Workspace (the C logo) ------------------------------------------------------------------
    private val _workspace = MutableStateFlow(WorkspaceUi(today = savedHome.today, tomorrow = savedHome.tomorrow))
    val workspace: StateFlow<WorkspaceUi> = _workspace.asStateFlow()

    /**
     * Today is counted on this phone first (planner.js over the local rows: timetable, events, sessions), so what was
     * just added here shows at once, also offline. The server's count is used only when it knows everything this phone
     * knows (nothing waiting to sync); the UI says which one is shown.
     */
    private var homeKey: String? = null
    private var homeServerAt = 0L
    private fun dataKey() = "${repo.revision.value} ${java.time.LocalDate.now()} ${java.time.ZoneId.systemDefault()}"

    /**
     * The plan for home, counted only when it can have changed: something was edited or synced, another day has begun, or
     * the server was not asked for [HOME_SERVER_MS]. Counting it starts the planner and asks the server; until 2026-12-27
     * that happened at every return to home, which cost battery for the same answer. Null = nothing to do.
     */
    fun refreshForHome(lessons: Boolean): kotlinx.coroutines.Job? {
        val now = android.os.SystemClock.elapsedRealtime()
        val ask = connection.value is com.cahangir.launcher.data.cahangir.Connection.Paired && (homeServerAt == 0L || now - homeServerAt > HOME_SERVER_MS)
        if (!ask && _workspace.value.loaded && homeKey == dataKey()) return null
        return viewModelScope.launch {
            if (ask) { homeServerAt = now; loadPlanningSettings().join() }
            if (lessons) refreshLessons().join()
            refreshWorkspace().join()
            val w = _workspace.value
            repo.saveHome(HomePlanFile.write(w.today, w.tomorrow, _lessons.value))
        }
    }

    /** Off the main thread: the parsing and the 31-day scan must not compete with taps on the home screen. */
    fun refreshWorkspace() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
        homeKey = dataKey()
        com.cahangir.launcher.core.system.UseLog.add(com.cahangir.launcher.core.system.UseLog.What.PLANS)
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val birthdays = repo.rows("birthdays")
        val holidays = repo.rows("holidays")
        val server = repo.availability(today.toString(), 7)
        val days = (server?.get("days") as? kotlinx.serialization.json.JsonArray).orEmpty()
            .mapNotNull { (it as? kotlinx.serialization.json.JsonObject)?.let { d -> DayRibbon.fromServer(d, zone) } }
        val local = repo.agenda(System.currentTimeMillis())?.let { a ->
            val w = _workspace.value.waking
            val (wake, sleep) = WorkspaceUi.window(w, today.dayOfWeek.value)
            DayRibbon.fromAgenda(a, today, zone, wake, sleep, DayRibbon.localInfo(today, birthdays, holidays))
        }
        val serverCurrent = days.isNotEmpty() && !repo.hasPendingChanges()
        val ribbon = if (serverCurrent) days.first() else local ?: days.firstOrNull()
        val next = today.plusDays(1)
        val tomorrow = days.firstOrNull { it.date == next }?.takeIf { serverCurrent }
            ?: repo.agenda(next.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())?.let { a ->
                val (wake, sleep) = WorkspaceUi.window(_workspace.value.waking, next.dayOfWeek.value)
                DayRibbon.fromAgenda(a, next, zone, wake, sleep, DayRibbon.localInfo(next, birthdays, holidays))
            }
        val upcoming = (0L..30L).flatMap { n ->
            val d = today.plusDays(n)
            birthdays.filter { DayRibbon.birthdayOn(it, d) }.map { Upcoming(d, it.str("person") ?: "", "birthday") } +
                holidays.filter { DayRibbon.holidayOn(it, d) && (n == 0L || !DayRibbon.holidayOn(it, d.minusDays(1))) }.map { Upcoming(d, it.str("title") ?: "", "holiday") }
        }
        val tasks = repo.rows("tasks")
        val blocks = repo.rows("plan_blocks")
        val weekStart = today.with(java.time.DayOfWeek.MONDAY).atStartOfDay(zone).toInstant().toEpochMilli()
        val weekEnd = weekStart + 7 * 86_400_000L
        val weekBlocks = blocks.filter { (it.long("start_at") ?: 0) in weekStart until weekEnd }
        val stats = WorkspaceStats(
            openTasks = tasks.count { it.str("status") != "done" && it.str("status") != "cancelled" },
            doneThisWeek = tasks.count { it.str("status") == "done" && (it.long("completed_at") ?: 0) >= weekStart },
            sessionsPlanned = weekBlocks.size,
            sessionsDone = weekBlocks.count { it.str("status") == "done" },
            freeWeekMinutes = if (days.isNotEmpty()) days.sumOf { it.freeMinutes } else null,
        )
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val taskTitles = tasks.associate { (it.str("id") ?: "") to (it.str("title") ?: "") }
        val wrapUp = com.cahangir.launcher.core.cahangir.Evening.wrapUp(
            tasks = tasks.map { t ->
                com.cahangir.launcher.core.cahangir.Evening.Task(t.str("title").orEmpty(), t.str("status"), t.long("completed_at"), t.long("deadline"), t.flag("deleted"))
            },
            blocks = blocks.mapNotNull { b ->
                val s = b.long("start_at") ?: return@mapNotNull null
                com.cahangir.launcher.core.cahangir.Evening.Block(taskTitles[b.str("task_id")].orEmpty().ifBlank { b.str("title").orEmpty() },
                    b.str("status"), s, b.long("end_at") ?: s, b.flag("deleted"))
            },
            dayStart = dayStart, now = System.currentTimeMillis(),
            tomorrowSpans = days.firstOrNull { it.date == today.plusDays(1) }?.spans,
        )
        _workspace.update { it.copy(today = ribbon, week = days, tomorrow = tomorrow, birthdays = birthdays, holidays = holidays, upcoming = upcoming, stats = stats, wrapUp = wrapUp, loaded = true) }
    }

    fun loadPlanningSettings() = viewModelScope.launch {
        val s = repo.planningSettings()
        _workspace.update { it.copy(waking = (s?.get("waking") as? kotlinx.serialization.json.JsonObject) ?: it.waking, settingsOnServer = s != null) }
    }

    /** [day] "default" or "1".."7"; null window = no planning that day. */
    fun setWaking(day: String, window: Pair<String, String>?) {
        val cur = _workspace.value.waking
        val next = kotlinx.serialization.json.JsonObject(cur + (day to (window?.let { com.cahangir.launcher.core.cahangir.jsonObjectOf("x" to listOf(it.first, it.second))["x"]!! }
            ?: kotlinx.serialization.json.JsonNull)))
        _workspace.update { it.copy(waking = next) }
        viewModelScope.launch {
            val saved = repo.savePlanningSettings(next)
            _workspace.update { it.copy(settingsOnServer = saved != null, settingsProblem = saved == null) }
            refreshWorkspace()
        }
    }

    fun saveBirthday(person: String, month: Int, day: Int, notifyHere: Boolean, id: String? = null, year: Int? = null) =
        viewModelScope.launch { repo.saveBirthday(id, person, month, day, notifyHere, year); refreshWorkspace(); refreshAgenda() }
    fun saveHoliday(title: String, start: String, end: String?, kind: String, id: String? = null, yearly: Boolean = false) =
        viewModelScope.launch { repo.saveHoliday(id, title, start, end, kind, yearly); refreshWorkspace(); refreshAgenda() }
    fun deleteRow(entity: String, id: String) = viewModelScope.launch { repo.deleteRow(entity, id); refreshWorkspace(); refreshAgenda() }
    suspend fun row(entity: String, id: String) = repo.row(entity, id)

    /** Birthdays and holidays saved as tasks, events or reminders (older ones, or added another way), to move them. */
    private val _misfiled = MutableStateFlow<List<CahangirRepository.Misfiled>>(emptyList())
    val misfiled: StateFlow<List<CahangirRepository.Misfiled>> = _misfiled.asStateFlow()
    fun checkMisfiled() = viewModelScope.launch { _misfiled.value = repo.misfiled() }
    fun fileMisfiled(notifyHere: Boolean) = viewModelScope.launch {
        repo.fileMisfiled(_misfiled.value, notifyHere); _misfiled.value = emptyList(); refreshWorkspace(); refreshAgenda()
    }

    // Goals: weekly study / cyber / sport... targets; free time today is offered to the ones furthest behind.
    private val _goals = MutableStateFlow(GoalsUi())
    val goals: StateFlow<GoalsUi> = _goals.asStateFlow()

    /** Counted on this phone with planner.js (works offline): this week's done minutes and today's suggestions. */
    fun refreshGoals() = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val free = (repo.agenda(now)?.get("free") as? kotlinx.serialization.json.JsonArray) ?: kotlinx.serialization.json.JsonArray(emptyList())
        val (goals, suggestions) = repo.goalPlan(now, free)
        _goals.value = GoalsUi(goals = goals, suggestions = suggestions, loaded = true)
    }

    fun saveGoal(title: String, category: String, weeklyMinutes: Int, deadline: Long?, priority: String) {
        if (title.isBlank()) return
        viewModelScope.launch { repo.saveGoal(null, title, category, weeklyMinutes, deadline, priority); refreshGoals() }
    }

    fun deleteGoal(id: String) = viewModelScope.launch { repo.deleteRow("goals", id); refreshGoals() }

    fun acceptSuggestion(s: kotlinx.serialization.json.JsonObject) {
        val start = s.long("start") ?: return
        val end = s.long("end") ?: return
        val goal = _goals.value.goals.firstOrNull { it.str("id") == s.str("goal_id") }
        viewModelScope.launch {
            repo.acceptSuggestion(s.str("title") ?: "", goal?.str("category") ?: "general", start, end)
            _goals.update { ui -> ui.copy(suggestions = ui.suggestions - s) }
            refreshAgenda(); refreshWorkspace(); refreshGoals()
        }
    }

    // Sources inbox
    private val _sources = MutableStateFlow(SourcesUi())
    val sources: StateFlow<SourcesUi> = _sources.asStateFlow()
    private fun onSource(r: CahangirRepository.SourceResult, opened: Boolean) {
        _sources.update { ui ->
            when (r) {
                is CahangirRepository.SourceResult.Listing -> ui.copy(busy = false, list = r.sources.mapNotNull { it as? kotlinx.serialization.json.JsonObject }, needsServer = false, problem = null)
                is CahangirRepository.SourceResult.Ok -> ui.copy(busy = false, open = if (opened) r.source else null, problem = null, needsServer = false)
                CahangirRepository.SourceResult.NeedsServer -> ui.copy(busy = false, needsServer = true)
                is CahangirRepository.SourceResult.Problem -> ui.copy(busy = false, problem = r.message)
            }
        }
    }
    // "Paste from Claude": read on this phone, every line shown before anything is saved.
    private val _import = MutableStateFlow(ImportUi())
    val importList: StateFlow<ImportUi> = _import.asStateFlow()
    /** [newTimetable]: the list is meant as the whole new timetable (Timetable › Paste a new timetable, or "# yeni cədvəl"). */
    fun readImport(text: String, newTimetable: Boolean = false) {
        val now = java.time.LocalTime.now()
        val today = java.time.LocalDate.now()
        val parsed = com.cahangir.launcher.core.cahangir.ImportFormat.parse(text, today, now.hour * 60 + now.minute)
        _import.value = ImportUi(parsed, newTimetable = newTimetable || parsed.newTimetable)
        viewModelScope.launch {
            // Merge, never rebuild: what is already saved is recognised, a changed item is updated instead of doubled.
            val zone = java.time.ZoneId.systemDefault()
            val saved = repo.importSaved()
            val actions = parsed.lines.mapNotNull { l -> l.entry?.let { l.number to lineAction(it, com.cahangir.launcher.core.cahangir.ImportMerge.decide(it, saved, zone, today)) } }.toMap()
            val ev = HashMap<Int, List<CahangirRepository.Clash>>()
            val listed = ArrayList<Triple<Int, Long, Long>>()
            for (l in parsed.lines) {
                val e = l.entry ?: continue
                if (e.kind != com.cahangir.launcher.core.cahangir.ImportFormat.Kind.EVENT) continue
                val d = e.date ?: continue; val st = e.start ?: continue
                val s0 = com.cahangir.launcher.core.cahangir.ImportMerge.at(d, st, zone)
                val s1 = com.cahangir.launcher.core.cahangir.ImportMerge.at(d, e.endMinute ?: (st + 60), zone)
                val exclude = (actions[l.number] as? com.cahangir.launcher.core.cahangir.ImportMerge.Action.Update)?.id
                    ?: (actions[l.number] as? com.cahangir.launcher.core.cahangir.ImportMerge.Action.Same)?.id
                val c = repo.timeClashes(s0, s1, false, exclude).filter { !it.session }
                // Two meetings of the same list at one time: the later line clashes with the earlier one.
                val inner = listed.filter { (_, a, b) -> a < s1 && s0 < b }.map { (n, a, b) -> CahangirRepository.Clash("line:$n", parsed.lines.first { it.number == n }.entry?.title.orEmpty(), a, b, false) }
                if (c.isNotEmpty() || inner.isNotEmpty()) ev[l.number] = c + inner
                listed += Triple(l.number, s0, s1)
            }
            _import.update { if (it.parsed === parsed) it.copy(actions = actions, eventClashes = ev) else it }
            val lines = parsed.lines.filter { it.entry?.kind == com.cahangir.launcher.core.cahangir.ImportFormat.Kind.LESSON }
            if (lines.isEmpty()) return@launch
            val news = lines.map { importLesson(it.entry!!) }
            val savedLessons = if (_import.value.newTimetable) emptyList() else repo.timetableSaved().map { it.lesson }
            val clashes = com.cahangir.launcher.core.cahangir.Timetable.clashesWithSaved(news, savedLessons).mapKeys { lines[it.key].number }
            val inner = HashMap<Int, Int>()
            for (i in news.indices) for (j in 0 until i) {
                if (lines[i].number !in inner && com.cahangir.launcher.core.cahangir.Timetable.clashes(news[j], news[i]) &&
                    !com.cahangir.launcher.core.cahangir.Timetable.sameLesson(news[j], news[i])) inner[lines[i].number] = lines[j].number
            }
            _import.update { if (it.parsed === parsed) it.copy(clashes = clashes, innerClashes = inner) else it }
        }
    }

    /** A line already saved as it is, but asking for another sound ("alarm") or time before: that is an update too. */
    private fun lineAction(e: com.cahangir.launcher.core.cahangir.ImportFormat.Entry, a: com.cahangir.launcher.core.cahangir.ImportMerge.Action) =
        if (a is com.cahangir.launcher.core.cahangir.ImportMerge.Action.Same && repo.tellsDifferently(a.entity, a.id, e))
            com.cahangir.launcher.core.cahangir.ImportMerge.Action.Update(a.entity, a.id, emptyMap(), listOf("alert")) else a

    private fun importLesson(e: com.cahangir.launcher.core.cahangir.ImportFormat.Entry) =
        com.cahangir.launcher.core.cahangir.Timetable.withKind(com.cahangir.launcher.core.cahangir.Timetable.Lesson(e.weekday ?: 0, e.start ?: 0, e.endMinute ?: 0, e.title, room = e.place, week = e.week))
    fun clearImport() { _import.value = ImportUi() }
    /** The list's lessons become the whole timetable (on) or join the current one (off). Lesson clashes are read again. */
    fun setImportNewTimetable(on: Boolean) {
        val ui = _import.value
        val parsed = ui.parsed ?: return
        _import.value = ui.copy(newTimetable = on, clashes = emptyMap())
        if (on) return
        viewModelScope.launch {
            val lines = parsed.lines.filter { it.entry?.kind == com.cahangir.launcher.core.cahangir.ImportFormat.Kind.LESSON }
            val news = lines.map { importLesson(it.entry!!) }
            val clashes = com.cahangir.launcher.core.cahangir.Timetable.clashesWithSaved(news, repo.timetableSaved().map { it.lesson }).mapKeys { lines[it.key].number }
            _import.update { if (it.parsed === parsed) it.copy(clashes = clashes) else it }
        }
    }
    /** Saves the kept lines ([keep] = line numbers), merged with what is saved, and offers a new plan. */
    fun saveImport(keep: Set<Int>, notifyHere: Boolean) {
        val ui = _import.value
        val parsed = ui.parsed ?: return
        val items = parsed.lines.filter { it.entry != null && it.number in keep }.map { l ->
            val a = ui.actions[l.number] ?: com.cahangir.launcher.core.cahangir.ImportMerge.Action.New
            // A line kept although it is already saved means "add it again": it is added as new.
            val action = if (a is com.cahangir.launcher.core.cahangir.ImportMerge.Action.Same) com.cahangir.launcher.core.cahangir.ImportMerge.Action.New else a
            CahangirRepository.ImportItem(l.entry!!, action, ui.eventClashes[l.number].orEmpty().filter { !it.id.startsWith("line:") })
        }
        if (items.isEmpty()) return
        _import.update { it.copy(saving = true) }
        viewModelScope.launch {
            val r = repo.importEntries(items, notifyHere, newTimetable = ui.newTimetable)
            _import.value = ImportUi(saved = r.added + r.updated, replaced = r.replacedLessons + r.replacedEvents, result = r)
            noteMoved(r.movedSessions)
            refreshAgenda(); refreshWorkspace(); refreshGoals(); refreshTimetable(); checkMisfiled()
        }
    }

    fun loadSources() = viewModelScope.launch { _sources.update { it.copy(busy = true) }; onSource(repo.sources(), false) }
    fun addTextSource(text: String) { if (text.isBlank()) return; viewModelScope.launch { _sources.update { it.copy(busy = true) }; onSource(repo.addTextSource(text), true) } }
    fun addFileSource(uri: android.net.Uri, timetable: Boolean) = viewModelScope.launch {
        _sources.update { it.copy(busy = true) }
        onSource(repo.addFileSource(uri, if (timetable) "timetable" else "auto"), true)
    }
    fun openSource(source: kotlinx.serialization.json.JsonObject) = _sources.update { it.copy(open = source) }
    fun closeSource() = _sources.update { it.copy(open = null) }
    /** Imports the kept items (by index) of the open source. */
    fun confirmSource(keep: Set<Int>) {
        val src = _sources.value.open ?: return
        val id = src.str("id") ?: return
        val items = ((src["extracted"] as? kotlinx.serialization.json.JsonObject)?.get("items") as? kotlinx.serialization.json.JsonArray).orEmpty()
            .mapNotNull { it as? kotlinx.serialization.json.JsonObject }.filter { (it.long("index")?.toInt() ?: -1) in keep && it["row"] is kotlinx.serialization.json.JsonObject }
        viewModelScope.launch {
            _sources.update { it.copy(busy = true) }
            onSource(repo.confirmSource(id, kotlinx.serialization.json.JsonArray(items)), false)
            loadSources()
        }
    }
    /** Imports the kept lessons ([keep] = their positions in the extracted list) as this semester's timetable. */
    fun confirmTimetable(keep: Set<Int>, title: String, start: java.time.LocalDate, end: java.time.LocalDate?) {
        val src = _sources.value.open ?: return
        val id = src.str("id") ?: return
        val lessons = ((src["extracted"] as? kotlinx.serialization.json.JsonObject)?.get("lessons") as? kotlinx.serialization.json.JsonArray).orEmpty()
            .filterIndexed { i, l -> i in keep && (l as? kotlinx.serialization.json.JsonObject)?.let(::lessonComplete) == true }
        if (lessons.isEmpty()) return
        viewModelScope.launch {
            _sources.update { it.copy(busy = true) }
            onSource(repo.confirmTimetable(id, title, kotlinx.serialization.json.JsonArray(lessons), start.toString(), end?.takeIf { !it.isBefore(start) }?.toString()), false)
            loadSources()
        }
    }

    fun rejectSource() {
        val id = _sources.value.open?.str("id") ?: return
        viewModelScope.launch { onSource(repo.rejectSource(id), false); loadSources() }
    }

    companion object {
        const val MAX_CHAT = 30
        private val HM = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

        /** A lesson the server accepts: weekday 1–7, HH:MM start before end, a title. Others can't be kept. */
        fun lessonComplete(l: kotlinx.serialization.json.JsonObject): Boolean {
            val wd = l.long("weekday") ?: return false
            val s = l.str("start") ?: return false
            val e = l.str("end") ?: return false
            return wd in 1..7 && HM.matches(s) && HM.matches(e) && s < e && !l.str("title").isNullOrBlank()
        }
        fun factory(container: AppContainer) = viewModelFactory { initializer { CahangirViewModel(container.cahangir) } }
    }
}

/** Plan page state: today/week as planner.js returns them, and an unconfirmed preview. */
data class PlanUi(
    val working: Boolean = false,
    val preview: com.cahangir.launcher.core.cahangir.PlanBridge.Preview? = null,
    val failed: Boolean = false,
    val today: kotlinx.serialization.json.JsonObject? = null,
    val week: kotlinx.serialization.json.JsonArray? = null,
    /** Tasks with a session still ahead, in any week. */
    val plannedTasks: Set<String> = emptySet(),
    /** Calendar: first day of the month shown, the selected day (local midnights), and dayAgenda per loaded day. */
    val month: Long = 0L,
    val selected: Long = 0L,
    val days: Map<Long, kotlinx.serialization.json.JsonObject> = emptyMap(),
)

/** Timetable page state. [choice]: per cell (see [key]) the chosen option index, -1 = not a class of mine; unset = undecided. */
data class TimetableUi(
    val lessons: List<com.cahangir.launcher.core.cahangir.Timetable.Lesson> = emptyList(),
    val history: List<Pair<Long, List<com.cahangir.launcher.core.cahangir.Timetable.Lesson>>> = emptyList(),
    val draft: com.cahangir.launcher.core.cahangir.Timetable.Draft? = null,
    val choice: Map<String, Int> = emptyMap(),
    val titles: Map<String, String> = emptyMap(),
    val reading: Boolean = false,
    val failed: Boolean = false,
    /** Saved lessons with their ids (to remove one, or the older half of clashing ones). */
    val saved: List<com.cahangir.launcher.core.cahangir.Timetable.Saved> = emptyList(),
) {
    /** Lessons a clean-up would remove so that no two classes are at the same time. */
    val cleanup: List<com.cahangir.launcher.core.cahangir.Timetable.Saved> get() = com.cahangir.launcher.core.cahangir.Timetable.clashCleanup(saved)

    /** The lessons to save, or null while a cell with several options is undecided. */
    fun chosen(): List<com.cahangir.launcher.core.cahangir.Timetable.Lesson>? {
        val d = draft ?: return null
        if (d.cells.any { key(it) !in choice }) return null
        return d.cells.mapNotNull { c ->
            val i = choice.getValue(key(c))
            c.options.getOrNull(i)?.let { o -> titles[key(c)]?.takeIf { it.isNotBlank() }?.let { o.copy(title = it) } ?: o }
        }
    }

    companion object {
        fun key(c: com.cahangir.launcher.core.cahangir.Timetable.Cell) = "${c.day}-${c.start}"
    }
}

/** How old the server's word on the day may be before home asks again (changes made on this phone show at once). */
private const val HOME_SERVER_MS = 30 * 60_000L
