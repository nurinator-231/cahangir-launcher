package com.cahangir.launcher.data.cahangir

import android.content.Context
import android.util.Log
import com.cahangir.launcher.core.cahangir.AdminMode
import com.cahangir.launcher.core.cahangir.AdminProblem
import com.cahangir.launcher.core.cahangir.ApiError
import com.cahangir.launcher.core.cahangir.ApprovalProblem
import com.cahangir.launcher.core.cahangir.OwnerProblem
import com.cahangir.launcher.core.cahangir.PairingApproval
import com.cahangir.launcher.core.cahangir.PairingRef
import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.cahangir.Command
import com.cahangir.launcher.core.cahangir.CalendarNote
import com.cahangir.launcher.core.cahangir.CalendarNotes
import com.cahangir.launcher.core.cahangir.NoteTarget
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.LocalStore
import com.cahangir.launcher.core.cahangir.PlannerEngine
import com.cahangir.launcher.core.cahangir.Proposals
import com.cahangir.launcher.core.cahangir.ReminderRules
import com.cahangir.launcher.core.cahangir.ServerAddress
import com.cahangir.launcher.core.cahangir.SelfPairing
import com.cahangir.launcher.core.cahangir.JoinLink
import com.cahangir.launcher.core.cahangir.Invite
import com.cahangir.launcher.core.cahangir.JoinRequest
import com.cahangir.launcher.core.cahangir.JoinProblem
import com.cahangir.launcher.core.cahangir.DeviceSigner
import com.cahangir.launcher.core.cahangir.ClaimOutcome
import com.cahangir.launcher.core.cahangir.StoredRow
import com.cahangir.launcher.core.cahangir.SyncEngine
import com.cahangir.launcher.core.cahangir.UrlConnectionTransport
import com.cahangir.launcher.core.cahangir.flag
import com.cahangir.launcher.core.cahangir.AlertKinds
import com.cahangir.launcher.core.cahangir.AzText
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import com.cahangir.launcher.core.cahangir.PlanBridge
import com.cahangir.launcher.core.cahangir.PlanUpkeep
import com.cahangir.launcher.core.cahangir.Timetable
import com.cahangir.launcher.core.cahangir.ImportFormat
import com.cahangir.launcher.core.cahangir.ImportMerge
import com.cahangir.launcher.core.cahangir.FreeSlot
import com.cahangir.launcher.core.cahangir.SmartKinds
import com.cahangir.launcher.core.flight.ServerView
import com.cahangir.launcher.core.cahangir.CahangirJson
import com.cahangir.launcher.core.cahangir.with
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.core.cahangir.WeekReset
import java.util.UUID

/** Connection to the user's CahangirAI server. */
sealed interface Connection {
    /** Never paired: everything works locally (tasks, reminders on this phone). */
    data object Local : Connection
    data class Paired(val serverUrl: String, val encryptedTransport: Boolean) : Connection
    /** The server no longer accepts this device (revoked or unknown token): sync and this phone's alarms are stopped. */
    data class AuthLost(val revoked: Boolean) : Connection
}

enum class SyncProblem { OFFLINE, SERVER_ERROR, RATE_LIMITED, OLD_SERVER, AUTH_LOST }

data class SyncStatus(
    val running: Boolean = false,
    val lastSuccessAt: Long = 0,
    val lastProblem: SyncProblem? = null,
    val pending: Int = 0,
    val parked: Int = 0,
    val lastConflicts: Int = 0,
)

data class TaskItem(val id: String, val title: String, val priority: String, val deadline: Long?, val done: Boolean, val pending: Boolean, val error: String?,
    val estimatedMinutes: Int? = null)

data class ReminderItem(val id: String, val text: String, val due: Long?, val repeat: String?, val done: Boolean, val notifyHere: Boolean, val otherOwners: Int, val pending: Boolean, val error: String?,
    /** Unassigned, so it alerts here because the launcher is the default device (see LegacyApp). */
    val byDefault: Boolean = false)

data class MemoryItem(val id: String, val category: String, val text: String)

/** One timetable lesson on a given day (from the planner's agenda, so upper and lower weeks come out right). */
data class LessonAt(val start: Long, val end: Long, val lesson: com.cahangir.launcher.core.cahangir.Timetable.Lesson)

/**
 * Local-first data for the Cahangir menu pages: tasks, reminders (with per-device notification
 * ownership), memories, pairing and sync. All disk and network work runs on [Dispatchers.IO]; the
 * database and the JavaScript planner are created lazily on first use. No background service, no polling:
 * sync runs after local edits (debounced JobScheduler job), when the launcher returns to the foreground
 * after 15 minutes, on demand, and as a 6-hour network-constrained periodic job while paired.
 */
class CahangirRepository(private val context: Context, private val scope: CoroutineScope) {
    private val vault = TokenVault(context)
    private val dao by lazy { SqliteRowDao(context) }
    // ensureEntitySet: a version that syncs more entity types re-pulls once, so older rows of those types arrive.
    val store by lazy { LocalStore(dao).also { it.ensureEntitySet() } }
    private val syncLock = Mutex()
    private val io = Dispatchers.IO

    private val _connection = MutableStateFlow<Connection>(Connection.Local)
    val connection: StateFlow<Connection> = _connection.asStateFlow()
    private val _sync = MutableStateFlow(SyncStatus())
    val sync: StateFlow<SyncStatus> = _sync.asStateFlow()
    private val _planStale = MutableStateFlow(false)
    /** Tasks or events changed after the last confirmed plan (the Plan page offers "Update plan"). */
    val planStale: StateFlow<Boolean> = _planStale.asStateFlow()
    private val _tasks = MutableStateFlow<List<TaskItem>>(emptyList())
    val tasks: StateFlow<List<TaskItem>> = _tasks.asStateFlow()
    private val _reminders = MutableStateFlow<List<ReminderItem>>(emptyList())
    val reminders: StateFlow<List<ReminderItem>> = _reminders.asStateFlow()
    private val _memories = MutableStateFlow<List<MemoryItem>>(emptyList())
    val memories: StateFlow<List<MemoryItem>> = _memories.asStateFlow()
    private val _canRestoreWeek = MutableStateFlow(false)
    /** "Bring back the cleared week" is possible ([restoreWeek]). */
    val canRestoreWeek: StateFlow<Boolean> = _canRestoreWeek.asStateFlow()
    private val _notes = MutableStateFlow<List<CalendarNote>>(emptyList())
    /** Notes on calendar items, and how many of them the server does not have yet ([CalendarNotes]). */
    val calendarNotes: StateFlow<List<CalendarNote>> = _notes.asStateFlow()
    private val _notesWaiting = MutableStateFlow(0)
    val calendarNotesWaiting: StateFlow<Int> = _notesWaiting.asStateFlow()
    private val _capabilities = MutableStateFlow<CahangirApi.Capabilities?>(null)
    val capabilities: StateFlow<CahangirApi.Capabilities?> = _capabilities.asStateFlow()

    val deviceId: String get() = vault.read().deviceId

    @Volatile private var loaded = false

    /** Reads the vault and the cache once, off the main thread. Cheap; called when Cahangir UI first needs data. */
    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        scope.launch(io) {
            val id = vault.read()
            _connection.value = when {
                id.paired -> Connection.Paired(id.serverUrl!!, id.encryptedTransport)
                store.cursor == AUTH_LOST_MARK -> Connection.AuthLost(revoked = true)
                else -> Connection.Local
            }
            _sync.update { it.copy(lastSuccessAt = dao.meta(META_LAST_SYNC)?.toLongOrNull() ?: 0) }
            refreshLists()
        }
    }

    private val homeFile get() = java.io.File(context.filesDir, "home_plan.json")
    /** Home's day as it was last shown ([com.cahangir.launcher.feature.cahangir.HomePlanFile]); "" = none. */
    fun savedHome(): String = runCatching { homeFile.takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()
    suspend fun saveHome(text: String) { withContext(io) { runCatching { if (text != savedHome()) homeFile.writeText(text) } } }

    private fun api(): CahangirApi? {
        val id = vault.read()
        return if (id.paired) CahangirApi(UrlConnectionTransport(), id.serverUrl!!) { vault.read().token } else null
    }

    // ---- Lists ---------------------------------------------------------------------------------

    /** After changes made outside the repository's own calls (alarm receiver). */
    fun refreshFromDisk() = refreshLists()

    /** This phone's alarm presentation (local, not synced): settings, per-reminder style, ringing queue. */
    val alarmPrefs: AlarmPrefs get() = AlarmPrefs.get(context)

    /** This phone's alert choices for calendar items (events, sessions, timed deadlines); local, not synced. */
    val itemAlertPrefs: ItemAlertPrefs get() = ItemAlertPrefs.get(context)

    /** Re-arms the reminder alarm after a presentation change (style, settings). Off the main thread. */
    suspend fun rescheduleAlarms() = withContext(Dispatchers.IO) { ReminderAlarms.reschedule(context) }

    private val _revision = MutableStateFlow(0L)
    /** Changes whenever the saved data may have changed (an edit in any window, a sync): a page coming back looks again. */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private fun refreshLists() {
        _revision.update { it + 1 }
        val me = vault.read().deviceId
        _tasks.value = store.list("tasks").map { r ->
            TaskItem(r.id, r.data.str("title") ?: "", r.data.str("priority") ?: "medium", r.data.long("deadline"), r.data.str("status") == "done", r.pending, r.syncError,
                r.data.long("estimated_minutes")?.toInt())
        }.sortedWith(compareBy<TaskItem> { it.done }.thenBy { it.deadline ?: Long.MAX_VALUE }.thenBy { it.title.lowercase() })
        val adopt = LegacyApp.adoptsUnassigned(context)
        _reminders.value = store.list("reminders").map { r ->
            val owners = ReminderRules.owners(r.data)
            val byDefault = adopt && owners.isEmpty()
            ReminderItem(r.id, r.data.str("text") ?: "", ReminderRules.effectiveTime(r.data), ReminderRules.parseRepeat(r.data)?.str("type"), r.data.flag("done"),
                me in owners || byDefault, (owners - me).size, r.pending, r.syncError, byDefault)
        }.sortedWith(compareBy<ReminderItem> { it.done }.thenBy { it.due ?: Long.MAX_VALUE })
        _planStale.value = PlanUpkeep.isStale(liveRows("tasks"), liveRows("events"), dao.meta(META_LAST_PLAN)?.toLongOrNull())
        _memories.value = store.list("memories").map { MemoryItem(it.id, it.data.str("category") ?: "general", it.data.str("fact_text") ?: "") }.sortedBy { it.category }
        // A cleared week can come back until a week after it ended.
        _canRestoreWeek.value = dao.meta(META_WEEK_CLEARED)?.toLongOrNull()?.let { System.currentTimeMillis() < it + 2 * WEEK_MS } == true
        val notes = store.list(CalendarNotes.ENTITY)
        _notes.value = notes.mapNotNull { CalendarNotes.of(it.data.with("id" to it.id)) }.sortedBy { it.target.start }
        _notesWaiting.value = notes.count { it.pending }
        _sync.update { it.copy(pending = store.pendingCount(), parked = store.parkedCount()) }
    }

    private suspend fun mutate(block: () -> Unit) = withContext(io) {
        block()
        refreshLists()
        ReminderAlarms.reschedule(context)
        if (_connection.value is Connection.Paired) SyncScheduler.requestSoon(context)
    }

    private fun newId(entity: String) = (LocalStore.ID_PREFIX[entity] ?: "itm") + "_" + UUID.randomUUID().toString().replace("-", "").take(16)

    // ---- Tasks ---------------------------------------------------------------------------------

    suspend fun createTask(title: String, deadline: Long? = null, priority: String = "medium", estimatedMinutes: Int? = null, category: String = "general"): String {
        val id = newId("tasks")
        createTaskWithId(id, title, deadline, priority, estimatedMinutes, category)
        return id
    }

    private suspend fun createTaskWithId(id: String, title: String, deadline: Long?, priority: String, estimatedMinutes: Int?, category: String) = mutate {
        store.saveLocal("tasks", id, jsonObjectOf("title" to title.trim().take(500), "priority" to priority, "deadline" to deadline,
            "estimated_minutes" to estimatedMinutes, "status" to "todo", "category" to category, "source" to "launcher", "description" to ""))
    }

    suspend fun setTaskDone(id: String, done: Boolean) = mutate {
        store.daoTransaction {
            store.saveLocal("tasks", id, jsonObjectOf("status" to if (done) "done" else "todo", "completed_at" to if (done) System.currentTimeMillis() else null))
            if (done) closeTaskSessions(id, completed = true)
        }
    }

    suspend fun deleteTask(id: String) = mutate {
        store.daoTransaction {
            store.deleteLocal("tasks", id)
            closeTaskSessions(id, completed = false)
        }
    }

    /** Edits a task. A changed deadline or estimate marks the plan stale; the Plan page then offers a new preview. */
    suspend fun updateTask(id: String, title: String, deadline: Long?, priority: String, estimatedMinutes: Int?) = mutate {
        if (store.get("tasks", id) == null || title.isBlank()) return@mutate
        store.saveLocal("tasks", id, jsonObjectOf("title" to title.trim().take(500), "deadline" to deadline,
            "priority" to (priority.takeIf { it in PRIORITIES } ?: "medium"), "estimated_minutes" to estimatedMinutes?.coerceIn(5, 24 * 60)))
    }

    /** A completed or deleted task keeps no future sessions in the plan (see [PlanUpkeep.afterTaskClosed]). */
    private fun closeTaskSessions(taskId: String, completed: Boolean) {
        for (c in PlanUpkeep.afterTaskClosed(liveRows("plan_blocks"), taskId, System.currentTimeMillis(), completed)) when (c) {
            is PlanUpkeep.Change.Delete -> store.deleteLocal("plan_blocks", c.blockId)
            is PlanUpkeep.Change.Finish -> store.saveLocal("plan_blocks", c.blockId,
                jsonObjectOf("status" to "done", "actual_start" to c.actualStart, "actual_end" to c.actualEnd))
        }
    }

    // ---- Timetable (lessons are weekly synced events, source "timetable") ------------------------

    /** The saved timetable, by day and time. */
    suspend fun timetable(): List<Timetable.Lesson> = withContext(io) {
        val zone = java.time.ZoneId.systemDefault()
        liveRows("events").mapNotNull { Timetable.fromEvent(it, zone) }.sortedWith(compareBy({ it.day }, { it.start }))
    }

    /** The timetable lessons not over yet in the [days] days from [fromMs], soonest first (the Next lesson widget). */
    suspend fun upcomingLessons(fromMs: Long, days: Int = 8): List<LessonAt> {
        val saved = timetableSaved().associateBy { it.id }
        if (saved.isEmpty()) return emptyList()
        return agendaDays(fromMs, days).values.flatMap { agenda ->
            (agenda["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
                if (o.str("type") != "event") return@mapNotNull null
                val lesson = saved[o.str("id") ?: return@mapNotNull null]?.lesson ?: return@mapNotNull null
                val s = o.long("start") ?: return@mapNotNull null
                val e = o.long("end") ?: return@mapNotNull null
                if (e <= fromMs) null else LessonAt(s, e, lesson)
            }
        }.sortedBy { it.start }
    }

    /** The saved lessons with their event ids and creation times (for clash checks and the clean-up). */
    suspend fun timetableSaved(): List<Timetable.Saved> = withContext(io) {
        val zone = java.time.ZoneId.systemDefault()
        liveRows("events").mapNotNull { row ->
            val l = Timetable.fromEvent(row, zone) ?: return@mapNotNull null
            Timetable.Saved(row.str("id") ?: return@mapNotNull null, l, row.long("created_at") ?: 0L)
        }
    }

    /** Deletes these timetable lessons (all weeks), e.g. the older half of clashing pairs; syncs like any delete. */
    suspend fun deleteLessons(ids: Collection<String>) = mutate { store.daoTransaction { ids.forEach { store.deleteLocal("events", it) } } }

    /** Reads a timetable photo on the device (nothing is saved). */
    suspend fun readTimetablePhoto(uri: android.net.Uri): Timetable.Draft = withContext(io) { Timetable.parse(TimetableOcr.read(context, uri)) }

    /**
     * Replaces the timetable with [lessons] (the user confirmed them). The previous version is kept in a local history
     * (last [TIMETABLE_HISTORY] versions) so it can be restored; its events are deleted on every device through sync.
     */
    suspend fun saveTimetable(lessons: List<Timetable.Lesson>) = mutate {
        val zone = java.time.ZoneId.systemDefault()
        store.daoTransaction {
            val old = liveRows("events").filter { it.str("source") == Timetable.SOURCE }
            val oldLessons = old.mapNotNull { Timetable.fromEvent(it, zone) }
            if (oldLessons.isNotEmpty()) {
                val history = listOf(jsonObjectOf("at" to System.currentTimeMillis(), "lessons" to JsonArray(oldLessons.map(::lessonJson)))) + timetableHistoryJson()
                dao.setMeta(META_TIMETABLE_HISTORY, CahangirJson.encodeToString(JsonArray.serializer(), JsonArray(history.take(TIMETABLE_HISTORY))))
            }
            old.forEach { e -> e.str("id")?.let { store.deleteLocal("events", it) } }
            val monday = java.time.LocalDate.now(zone).with(java.time.DayOfWeek.MONDAY)
            lessons.forEach { store.saveLocal("events", newId("events"), Timetable.toEvent(it, monday, zone)) }
        }
    }

    /**
     * One-time repair of lesson titles read by the Latin-only OCR before [AzText] existed ("?saslari" → "Əsasları").
     * Touches only events that came from a timetable or still show lost letters; the change syncs like any edit.
     */
    suspend fun repairOcrTextOnce() {
        if (withContext(io) { dao.meta(META_AZ_REPAIR) } != null) return
        mutate {
            store.daoTransaction {
                for (e in liveRows("events")) {
                    val id = e.str("id") ?: continue
                    val title = e.str("title") ?: continue
                    val fromOcr = e.str("source") == Timetable.SOURCE || AzText.looksBroken(title) || LOST_SCHWA.containsMatchIn(title)
                    if (!fromOcr) continue
                    val fixed = AzText.repair(title)
                    val notes = e.str("notes")
                    val fixedNotes = notes?.lines()?.joinToString("\n") { l -> if (l.startsWith("teacher:")) "teacher:" + AzText.repair(l.removePrefix("teacher:")) else l }
                    if (fixed != title || fixedNotes != notes) store.saveLocal("events", id, jsonObjectOf("title" to fixed, "notes" to fixedNotes))
                }
                dao.setMeta(META_AZ_REPAIR, System.currentTimeMillis().toString())
            }
        }
    }

    // ---- Calendar items edited by hand (the Plan page's editor and drag) -------------------------

    /** Rows the calendar-item alerts are computed from ([ItemAlarms]). Off the main thread. */
    fun alertSources(): Triple<List<JsonObject>, List<JsonObject>, List<JsonObject>> = Triple(liveRows("events"), liveRows("plan_blocks"), liveRows("tasks"))

    suspend fun event(id: String): JsonObject? = withContext(io) { store.get("events", id)?.data?.with("id" to id) }
    suspend fun block(id: String): JsonObject? = withContext(io) { store.get("plan_blocks", id)?.data?.with("id" to id) }

    /** A new event. [weekly]: repeats every week on the same weekday and time. */
    suspend fun createEvent(title: String, start: Long, end: Long, location: String, notes: String, weekly: Boolean): String? {
        if (title.isBlank() || end <= start) return null
        val id = newId("events")
        createEventWithId(id, title, start, end, location, notes, weekly)
        return id
    }

    private suspend fun createEventWithId(id: String, title: String, start: Long, end: Long, location: String, notes: String, weekly: Boolean) = mutate {
        store.saveLocal("events", id, jsonObjectOf("title" to title.trim().take(500), "start_at" to start, "end_at" to end, "all_day" to 0,
            "location" to location.trim().take(200), "notes" to notes.trim().take(4000), "recurrence" to if (weekly) WEEKLY else null,
            "source" to "launcher", "confirmed" to 1))
    }

    /**
     * Edits the event shown at [shownStart]. Title, place, notes and "every week" belong to the whole event. The new
     * time [newStart, newEnd) goes, for a weekly event, either to that one week only ([onlyThis], kept in
     * `exceptions` like the server's day changes) or to every week (the series shifts by the same amount).
     */
    suspend fun editEvent(id: String, shownStart: Long, title: String?, location: String?, notes: String?, weekly: Boolean?,
                          newStart: Long, newEnd: Long, onlyThis: Boolean) = mutate {
        val e = store.get("events", id)?.data ?: return@mutate
        if (newEnd <= newStart) return@mutate
        val start = e.long("start_at") ?: return@mutate
        val wasWeekly = ItemAlerts.recurrence(e) != null
        val nowWeekly = weekly ?: wasWeekly
        val fields = buildList<Pair<String, Any?>> {
            title?.takeIf { it.isNotBlank() }?.let { add("title" to it.trim().take(500)) }
            location?.let { add("location" to it.trim().take(200)) }
            notes?.let { add("notes" to it.trim().take(4000)) }
            if (weekly != null && weekly != wasWeekly) add("recurrence" to if (weekly) WEEKLY else null)
        }.toMutableList()
        when {
            !wasWeekly || !nowWeekly -> { fields += "start_at" to newStart; fields += "end_at" to newEnd; if (wasWeekly) fields += "exceptions" to null }
            onlyThis -> {
                val exc = ItemAlerts.exceptions(e)
                val scheduled = ItemAlerts.scheduledStart(exc, shownStart)
                val len = (e.long("end_at") ?: start) - start
                if (newStart != shownStart || newEnd - newStart != (exc.moved.firstOrNull { it.from == scheduled }?.let { it.end - it.start } ?: len))
                    fields += "exceptions" to ItemAlerts.withMoved(exc, scheduled, newStart, newEnd).toJson()
            }
            else -> {
                // Every week: the series moves by the same amount, kept within a week so its first week stays.
                val scheduled = ItemAlerts.scheduledStart(ItemAlerts.exceptions(e), shownStart)
                val d = newStart - scheduled
                val delta = d - (d / WEEK_MS) * WEEK_MS
                fields += "start_at" to start + delta
                fields += "end_at" to start + delta + (newEnd - newStart)
            }
        }
        if (fields.isNotEmpty()) store.saveLocal("events", id, jsonObjectOf(*fields.toTypedArray()))
    }

    /** Deletes the event, or for a weekly one with [onlyThis] skips only the week shown at [shownStart]. */
    /** A fixed event (a lesson, a meeting) already at the time of a new or moved one. */
    data class Clash(val id: String, val title: String, val start: Long, val end: Long, val recurring: Boolean,
                     /** A planned study session (flexible: it moves to free time instead of being deleted). */
                     val session: Boolean = false)

    /**
     * Fixed events that overlap [start, end) (and, for a weekly one, the same time in the next three weeks), other than
     * [excludeId]. Asked for: two things can never be at the same time, so the editor asks before saving over one.
     */
    suspend fun eventClashes(start: Long, end: Long, weekly: Boolean, excludeId: String?): List<Clash> = withContext(io) {
        val zone = java.time.ZoneId.systemDefault()
        val week = 7 * 86_400_000L
        val windows = if (weekly) (0..3).map { start + it * week to end + it * week } else listOf(start to end)
        liveRows("events").filter { it.str("id") != excludeId && !it.flag("all_day") && !it.flag("deleted") }.flatMap { e ->
            val id = e.str("id") ?: return@flatMap emptyList()
            val len = ((e.long("end_at") ?: 0L) - (e.long("start_at") ?: 0L)).coerceAtLeast(60_000L)
            val recurring = ItemAlerts.recurrence(e) != null
            windows.flatMap { (s, t) ->
                ItemAlerts.eventStarts(e, s - len, t, zone).filter { it < t && it + len > s }
                    .map { Clash(id, e.str("title").orEmpty(), it, it + len, recurring) }
            }
        }.distinctBy { it.id to it.start }.sortedBy { it.start }
    }

    /**
     * "Replace": the clashing events make room. A one-off event is deleted. A repeating one loses only that day when the
     * new event is a one-off, or goes altogether when the new one repeats weekly too.
     */
    suspend fun replaceClashes(clashes: List<Clash>, newWeekly: Boolean) = mutate { store.daoTransaction { replaceClashesNow(clashes, newWeekly) } }

    /** [replaceClashes] inside a running transaction. Sessions in [clashes] are not deleted: they move to free time later. */
    private fun replaceClashesNow(clashes: List<Clash>, newWeekly: Boolean) {
        for ((id, list) in clashes.filter { !it.session }.groupBy { it.id }) {
            val e = store.get("events", id)?.data ?: continue
            if (!list.first().recurring || newWeekly) { store.deleteLocal("events", id); continue }
            var exc = ItemAlerts.exceptions(e)
            list.forEach { c -> exc = ItemAlerts.withCancelled(exc, ItemAlerts.scheduledStart(exc, c.start)) }
            store.saveLocal("events", id, jsonObjectOf("exceptions" to exc.toJson()))
        }
    }

    suspend fun deleteEvent(id: String, shownStart: Long, onlyThis: Boolean) = mutate {
        val e = store.get("events", id)?.data ?: return@mutate
        if (onlyThis && ItemAlerts.recurrence(e) != null) {
            val exc = ItemAlerts.exceptions(e)
            store.saveLocal("events", id, jsonObjectOf("exceptions" to ItemAlerts.withCancelled(exc, ItemAlerts.scheduledStart(exc, shownStart)).toJson()))
        } else store.deleteLocal("events", id)
    }

    /** A study session moved by hand: new time, pinned so the next plan keeps it there. */
    suspend fun moveBlock(id: String, start: Long, end: Long) = mutate {
        if (store.get("plan_blocks", id) == null || end <= start) return@mutate
        store.saveLocal("plan_blocks", id, jsonObjectOf("start_at" to start, "end_at" to end, "locked" to 1))
    }

    suspend fun deleteBlock(id: String) = mutate { store.deleteLocal("plan_blocks", id) }

    /** Only the deadline changes (dragging a deadline, the quick "Tomorrow" on an overdue task). */
    suspend fun setTaskDeadline(id: String, deadline: Long?) = mutate {
        if (store.get("tasks", id) == null) return@mutate
        store.saveLocal("tasks", id, jsonObjectOf("deadline" to deadline))
    }

    /** Earlier timetables (newest first): when each was replaced, and its lessons. */
    suspend fun timetableHistory(): List<Pair<Long, List<Timetable.Lesson>>> = withContext(io) {
        timetableHistoryJson().mapNotNull { v ->
            val at = v.long("at") ?: return@mapNotNull null
            at to (v["lessons"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::lessonOf) }
        }
    }

    private fun timetableHistoryJson(): List<JsonObject> = dao.meta(META_TIMETABLE_HISTORY)?.let {
        try { (CahangirJson.parseToJsonElement(it) as? JsonArray)?.mapNotNull { e -> e as? JsonObject } } catch (_: Exception) { null }
    }.orEmpty()

    private fun lessonJson(l: Timetable.Lesson) = jsonObjectOf("day" to l.day, "start" to l.start, "end" to l.end, "title" to l.title,
        "kind" to l.kind, "room" to l.room, "teacher" to l.teacher)

    private fun lessonOf(o: JsonObject): Timetable.Lesson? = Timetable.Lesson(
        (o.long("day") ?: return null).toInt(), (o.long("start") ?: return null).toInt(), (o.long("end") ?: return null).toInt(),
        o.str("title") ?: return null, o.str("kind"), o.str("room"), o.str("teacher"))

    // ---- Clearing a week (the user's question and answer are in the Plan page) ------------------------------------

    /** What "Clear this week" would take from [day]'s week (nothing is changed). */
    suspend fun weekContents(day: Long): WeekReset.Contents = withContext(io) {
        WeekReset.contents(day, liveRows("events"), liveRows("plan_blocks"), liveRows("tasks"), liveRows("reminders"), java.time.ZoneId.systemDefault())
    }

    /**
     * Clears the chosen parts of [day]'s week in one go: single items are deleted (a deleted task takes its other open
     * sessions along, like any deleted task), a repeating event or lesson skips only this week. Everything it takes is
     * kept in [META_WEEK_UNDO], so [restoreWeek] can bring the week back, also after a restart. Returns how many went.
     */
    suspend fun clearWeek(day: Long, parts: Set<WeekReset.Part>): Int {
        var n = 0
        mutate {
            store.daoTransaction {
                // Read again inside the transaction: something may have synced while the question was open.
                val week = WeekReset.contents(day, liveRows("events"), liveRows("plan_blocks"), liveRows("tasks"), liveRows("reminders"), java.time.ZoneId.systemDefault())
                val items = week.of(parts)
                if (items.isEmpty()) return@daoTransaction
                val single = items.filter { it.scheduled == null }
                val taskIds = single.filter { it.entity == "tasks" }.map { it.id }.toSet()
                val before = single.mapNotNull { i -> store.get(i.entity, i.id)?.let { i.entity to it.data.with("id" to i.id) } } +
                    liveRows("plan_blocks").filter { b -> b.str("task_id") in taskIds && single.none { it.entity == "plan_blocks" && it.id == b.str("id") } }.map { "plan_blocks" to it }
                val skipped = HashMap<String, ItemAlerts.Exceptions>()
                for ((id, list) in items.filter { it.scheduled != null }.groupBy { it.id }) {
                    val e = store.get("events", id)?.data ?: continue
                    val exc = ItemAlerts.exceptions(e)
                    skipped[id] = WeekReset.before(exc, list.map { it.scheduled!! })
                    store.saveLocal("events", id, jsonObjectOf("exceptions" to list.fold(exc) { x, i -> ItemAlerts.withCancelled(x, i.scheduled!!) }.toJson()))
                }
                single.filter { it.entity != "tasks" }.forEach { store.deleteLocal(it.entity, it.id) }
                taskIds.forEach { store.deleteLocal("tasks", it); closeTaskSessions(it, completed = false) }
                // Only what really went is kept (a finished session of a deleted task stays where it is).
                val gone = before.filter { (entity, row) -> store.get(entity, row.str("id")!!)?.data?.flag("deleted") != false }
                val targets = gone.map { (entity, row) -> ItemAlerts.target(entity, row.str("id")!!) }.toSet()
                val ids = gone.map { (_, row) -> row.str("id")!! }.toSet()
                dao.setMeta(META_WEEK_UNDO, WeekReset.Undo(week.weekStart, items.size, gone, skipped,
                    itemAlertPrefs.overrides.value.filterKeys { it in targets }.mapValues { it.value.encode() },
                    alarmPrefs.styles.value.filterKeys { it in ids }.mapValues { it.value.name },
                    itemAlertPrefs.remindAt.value.filterKeys { it in ids }).encode())
                dao.setMeta(META_WEEK_CLEARED, week.weekStart.toString())
                n = items.size
            }
            // The last plan change belongs to the week that was just cleared: undoing it would mix the two.
            if (n > 0) { lastUndo = null; _canUndoPlan.value = false }
        }
        return n
    }

    /** Brings back what [clearWeek] took (items the server already forgot come back as new ones). Returns how many. */
    suspend fun restoreWeek(): Int {
        var n = 0
        mutate {
            val u = WeekReset.Undo.decode(dao.meta(META_WEEK_UNDO)) ?: return@mutate
            store.daoTransaction {
                val newIds = HashMap<String, String>()
                // Tasks first: their sessions point at them.
                for ((entity, row) in u.rows.sortedByDescending { it.first == "tasks" }) {
                    val old = row.str("id") ?: continue
                    val id = if (store.get(entity, old) != null) old else newId(entity).also { newIds[old] = it }
                    val task = row.str("task_id")?.let { newIds[it] ?: it }
                    val doc = JsonObject(row - "id" - "server_rev" - "origin_device" - "created_at").with("deleted" to 0)
                    store.saveLocal(entity, id, if (task != null) doc.with("task_id" to task) else doc)
                }
                for ((id, before) in u.skipped) {
                    val e = store.get("events", id)?.data?.takeIf { !it.flag("deleted") } ?: continue
                    store.saveLocal("events", id, jsonObjectOf("exceptions" to WeekReset.unskip(ItemAlerts.exceptions(e), before).toJson()))
                }
                u.sounds.forEach { (target, rule) ->
                    val id = target.substringAfter(':')
                    itemAlertPrefs.setOverride(ItemAlerts.target(target.substringBefore(':'), newIds[id] ?: id), ItemAlerts.Rule.decode(rule))
                }
                u.styles.forEach { (id, style) -> runCatching { ReminderStyle.valueOf(style) }.getOrNull()?.let { alarmPrefs.setStyle(newIds[id] ?: id, it) } }
                u.remindAt.forEach { (id, at) -> itemAlertPrefs.setRemindAt(newIds[id] ?: id, at) }
                dao.setMeta(META_WEEK_UNDO, null)
                dao.setMeta(META_WEEK_CLEARED, null)
                n = u.count
            }
        }
        return n
    }

    // ---- Notes on calendar items ("wrong time", "not for me"), for planning the next week ------------------------

    /** Writes the note on [target] (one per item and day); an empty [text] deletes it. Works without the server. */
    suspend fun saveNote(target: NoteTarget, text: String) = mutate {
        val old = store.list(CalendarNotes.ENTITY).filter { CalendarNotes.of(it.data.with("id" to it.id))?.key == target.key }
        val note = CalendarNotes.clean(text)
        if (note.isEmpty()) { old.forEach { store.deleteLocal(CalendarNotes.ENTITY, it.id) }; return@mutate }
        val lesson = target.entity == "events" && store.get("events", target.id)?.data?.str("source") == Timetable.SOURCE
        store.saveLocal(CalendarNotes.ENTITY, old.firstOrNull()?.id ?: newId(CalendarNotes.ENTITY), CalendarNotes.row(if (lesson) target.copy(kind = "lesson") else target, note))
    }

    suspend fun deleteNotes(ids: Collection<String>) = mutate { store.daoTransaction { ids.forEach { store.deleteLocal(CalendarNotes.ENTITY, it) } } }

    // ---- Reminders -----------------------------------------------------------------------------

    /** [notifyHere]: this phone becomes the notifying device (callers check the notification permission first). */
    suspend fun createReminder(text: String, due: Long, repeat: String? = null, notifyHere: Boolean): String {
        val id = newId("reminders")
        createReminderWithId(id, text, due, repeat, notifyHere)
        return id
    }

    private suspend fun createReminderWithId(id: String, text: String, due: Long, repeat: String?, notifyHere: Boolean) = mutate {
        val me = vault.read().deviceId
        store.saveLocal("reminders", id, jsonObjectOf("text" to text.trim().take(2000), "due" to due, "snooze" to null, "done" to 0, "timer" to 0,
            "repeat" to repeat, "kind" to "custom", "notify_devices" to if (notifyHere) "[\"$me\"]" else null))
    }

    suspend fun setNotifyHere(id: String, on: Boolean) = mutate {
        val row = store.get("reminders", id) ?: return@mutate
        val owners = ReminderRules.withOwner(row.data, vault.read().deviceId, on)
        store.saveLocal("reminders", id, jsonObjectOf("notify_devices" to owners?.let { list -> list.joinToString(",", "[", "]") { "\"" + it.replace("\"", "") + "\"" } }))
    }

    suspend fun completeReminder(id: String) = mutate {
        val row = store.get("reminders", id) ?: return@mutate
        if (ReminderRules.parseRepeat(row.data) != null) store.saveLocal("reminders", id, jsonObjectOf("snooze" to null))
        else store.saveLocal("reminders", id, jsonObjectOf("done" to 1, "snooze" to null))
        store.setFiredAt("reminders", id, System.currentTimeMillis())
    }

    suspend fun snoozeReminder(id: String, minutes: Int = 10) = mutate {
        store.saveLocal("reminders", id, jsonObjectOf("snooze" to System.currentTimeMillis() + minutes * 60_000L))
        store.setFiredAt("reminders", id, null)
    }

    suspend fun deleteReminder(id: String) = mutate { store.deleteLocal("reminders", id) }

    /** Edits a reminder's text and time: any snooze is cleared and the alarm is re-armed for the new time. */
    suspend fun updateReminder(id: String, text: String, due: Long) = mutate {
        if (store.get("reminders", id) == null || text.isBlank()) return@mutate
        store.saveLocal("reminders", id, jsonObjectOf("text" to text.trim().take(500), "due" to due, "snooze" to null, "done" to 0))
        store.setFiredAt("reminders", id, null)
    }

    // ---- Planner proposals (offline) ------------------------------------------------------------

    private val planner by lazy {
        PlannerEngine { listOf("planner.js" to context.assets.open("planner/planner.js").bufferedReader().use { it.readText() }) }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val plannerThread = Dispatchers.IO.limitedParallelism(1)
    private var releaseJob: Job? = null

    /** Understands free text with the shared planner (offline). Nothing is saved: the user confirms proposals. */
    suspend fun propose(text: String): Proposals.Result = withContext(plannerThread) {
        releaseJob?.cancel()
        val result = try {
            Proposals.fromParse(planner.callJson("parse", text.take(4000), System.currentTimeMillis().toDouble()))
        } catch (e: Exception) {
            Log.w(TAG, "Planner failed: ${e.javaClass.simpleName}")
            Proposals.Result(emptyList(), emptyList())
        }
        // The compiled planner is dropped after a minute without use, so it costs no memory while idle.
        releaseJob = scope.launch(plannerThread) { delay(PLANNER_IDLE_MS); planner.release() }
        result
    }


    // ---- Schedule (Plan page, Phases 3.4-3.5) ---------------------------------------------------
    // Everything goes through the shared planner (planner.js on Rhino) via PlanBridge. A plan or a replan is
    // only a PREVIEW until the user confirms it; the last applied change can be undone.

    private fun liveRows(entity: String): List<JsonObject> = store.list(entity).map { it.data.with("id" to it.id) }

    private fun plannerLang(): String = if (java.util.Locale.getDefault().language == "az") "az" else "en"

    private fun plannerInput(now: Long): String {
        val tasks = liveRows("tasks")
        val blocks = liveRows("plan_blocks")
        val events = liveRows("events")
        return PlanBridge.input(tasks, events, blocks, now, plannerLang(), PlanBridge.history(blocks, tasks.associateBy { it.str("id") ?: "" }, events, now),
            plannerPrefs())
    }

    /** The user's waking hours (Planning settings, cached on this phone) so plans never start before waking or end after sleep. */
    private fun plannerPrefs(): JsonObject? = cachedWaking()?.let { jsonObjectOf("waking" to it) }

    private fun cachedWaking(): JsonObject? = try {
        dao.meta(META_WAKING)?.let { CahangirJson.parseToJsonElement(it) as? JsonObject }
    } catch (e: Exception) { null }

    private fun cacheWaking(settings: JsonObject?) {
        val w = settings?.get("waking") as? JsonObject ?: return
        dao.setMeta(META_WAKING, CahangirJson.encodeToString(JsonObject.serializer(), w))
    }

    private suspend fun <T> withPlanner(fallback: T, block: () -> T): T = withContext(plannerThread) {
        releaseJob?.cancel()
        try { block() } catch (e: Exception) {
            Log.w(TAG, "Planner failed: ${e.javaClass.simpleName}")
            fallback
        } finally {
            releaseJob = scope.launch(plannerThread) { delay(PLANNER_IDLE_MS); planner.release() }
        }
    }

    /** Proposes a plan for the open tasks around fixed events and already planned sessions (nothing is saved). */
    suspend fun proposePlan(): PlanBridge.Preview? = withPlanner(null) {
        PlanBridge.parsePlan(planner.callJson("plan", PlannerEngine.jsonArg(plannerInput(System.currentTimeMillis()))))
    }

    /** Adaptive replanning after a change (overrun, early finish, missed session, move unfinished...). Preview only. */
    suspend fun proposeReplan(change: JsonObject): PlanBridge.Preview? = withPlanner(null) {
        PlanBridge.parseReplan(planner.callJson("replan", PlannerEngine.jsonArg(plannerInput(System.currentTimeMillis())),
            PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonObject.serializer(), change))))
    }

    /** One day (events with recurrences, sessions, deadlines, reminders, free time) as planner.js dayAgenda sees it. */
    suspend fun agenda(dayMs: Long): JsonObject? = withPlanner(null) {
        val data = jsonObjectOf("tasks" to kotlinx.serialization.json.JsonArray(liveRows("tasks")), "events" to kotlinx.serialization.json.JsonArray(liveRows("events")),
            "blocks" to kotlinx.serialization.json.JsonArray(liveRows("plan_blocks")), "reminders" to kotlinx.serialization.json.JsonArray(liveRows("reminders")))
        CahangirJson.parseToJsonElement(planner.callJson("dayAgenda", PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonObject.serializer(), data)), dayMs.toDouble())) as JsonObject
    }

    /**
     * [count] consecutive days from [firstDayMs] (local midnights), each as planner.js dayAgenda sees it: the Plan page's
     * month markers and agenda. One planner session, the data serialised once.
     */
    suspend fun agendaDays(firstDayMs: Long, count: Int): Map<Long, JsonObject> = withPlanner(emptyMap()) {
        val data = jsonObjectOf("tasks" to kotlinx.serialization.json.JsonArray(liveRows("tasks")), "events" to kotlinx.serialization.json.JsonArray(liveRows("events")),
            "blocks" to kotlinx.serialization.json.JsonArray(liveRows("plan_blocks")), "reminders" to kotlinx.serialization.json.JsonArray(liveRows("reminders")))
        val arg = PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonObject.serializer(), data))
        val out = LinkedHashMap<Long, JsonObject>()
        val zone = java.time.ZoneId.systemDefault()
        val birthdays = liveRows("birthdays"); val holidays = liveRows("holidays")
        var day = com.cahangir.launcher.core.cahangir.PlanCalendar.dayStart(firstDayMs)
        repeat(count.coerceIn(1, 62)) {
            (CahangirJson.parseToJsonElement(planner.callJson("dayAgenda", arg, day.toDouble())) as? JsonObject)?.let { out[day] = withInfo(it, day, zone, birthdays, holidays) }
            day = com.cahangir.launcher.core.cahangir.PlanCalendar.addDays(day, 1)
        }
        out
    }

    /**
     * Birthdays and holidays of the day join its agenda as all-day items (type "birthday" / "holiday"), so the calendar
     * shows them and they can be opened and edited there. They take no time (planner.js does not know them).
     */
    private fun withInfo(agenda: JsonObject, dayMs: Long, zone: java.time.ZoneId, birthdays: List<JsonObject>, holidays: List<JsonObject>): JsonObject {
        val date = java.time.Instant.ofEpochMilli(dayMs).atZone(zone).toLocalDate()
        val info = birthdays.filter { com.cahangir.launcher.core.cahangir.DayRibbon.birthdayOn(it, date) }.map { b ->
            jsonObjectOf("type" to "birthday", "id" to b.str("id"), "title" to b.str("person").orEmpty(), "start" to dayMs, "end" to dayMs, "all_day" to true)
        } + holidays.filter { com.cahangir.launcher.core.cahangir.DayRibbon.holidayOn(it, date) }.map { h ->
            jsonObjectOf("type" to "holiday", "id" to h.str("id"), "title" to h.str("title").orEmpty(), "start" to dayMs, "end" to dayMs, "all_day" to true)
        }
        if (info.isEmpty()) return agenda
        val items = (agenda["items"] as? JsonArray).orEmpty()
        return JsonObject(agenda + ("items" to JsonArray(info + items)))
    }

    /** Week starting on Monday of [anyDayMs]: per-day planned minutes, events, deadlines and free time. */
    suspend fun week(anyDayMs: Long): kotlinx.serialization.json.JsonArray? = withPlanner(null) {
        val data = jsonObjectOf("tasks" to kotlinx.serialization.json.JsonArray(liveRows("tasks")), "events" to kotlinx.serialization.json.JsonArray(liveRows("events")),
            "blocks" to kotlinx.serialization.json.JsonArray(liveRows("plan_blocks")), "reminders" to kotlinx.serialization.json.JsonArray(liveRows("reminders")))
        val start = planner.callJson("startOfWeek", anyDayMs.toDouble()).toDouble().toLong()
        CahangirJson.parseToJsonElement(planner.callJson("weekOverview", PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonObject.serializer(), data)), start.toDouble())) as kotlinx.serialization.json.JsonArray
    }

    private data class PlanUndo(val added: List<String>, val previous: List<JsonObject>)
    private var lastUndo: PlanUndo? = null
    private val _canUndoPlan = MutableStateFlow(false)
    val canUndoPlan: StateFlow<Boolean> = _canUndoPlan.asStateFlow()

    /** Saves a confirmed preview: new sessions, removed (moved) sessions and the changed session of a replan. */
    suspend fun applyPlan(p: PlanBridge.Preview) = mutate {
        store.daoTransaction {
            val touched = (p.remove + p.changedBlocks.mapNotNull { it.str("id") }).distinct()
            val previous = touched.mapNotNull { id -> store.get("plan_blocks", id)?.let { it.data.with("id" to id) } }
            p.remove.forEach { store.deleteLocal("plan_blocks", it) }
            for (b in p.changedBlocks) {
                val id = b.str("id") ?: continue
                val stored = store.get("plan_blocks", id)?.data ?: continue
                val patch = if (b.str("status") == "done") {
                    // Keep the planned times; record what really happened next to them (duration learning).
                    jsonObjectOf("status" to "done", "locked" to 1, "actual_start" to (stored.long("actual_start") ?: b.long("start_at")),
                        "actual_end" to b.long("end_at"))
                } else jsonObjectOf("status" to (b.str("status") ?: "skipped"))
                store.saveLocal("plan_blocks", id, patch)
            }
            for (s in p.add) {
                store.saveLocal("plan_blocks", s.id, jsonObjectOf("task_id" to s.taskId, "start_at" to s.start, "end_at" to s.end,
                    "status" to "confirmed", "locked" to 0, "reason" to s.reason.take(2000), "deleted" to 0))
            }
            lastUndo = PlanUndo(p.add.map { it.id }.filter { it !in touched }, previous)
            dao.setMeta(META_LAST_PLAN, System.currentTimeMillis().toString())
        }
        _canUndoPlan.value = true
    }

    /** Restores the sessions exactly as they were before the last applied plan or replan. */
    /** Tasks with a session still ahead (the Plan page's "Not planned yet" excludes them). */
    suspend fun plannedTaskIds(now: Long): Set<String> = withContext(io) { PlanUpkeep.tasksWithFutureSessions(liveRows("plan_blocks"), now) }

    /** A fresh preview had nothing to change: the saved plan is current again (hides "Update plan"). */
    suspend fun markPlanCurrent() = withContext(io) {
        dao.setMeta(META_LAST_PLAN, System.currentTimeMillis().toString())
        refreshLists()
    }

    suspend fun undoLastPlan() = mutate {
        val u = lastUndo ?: return@mutate
        store.daoTransaction {
            u.added.forEach { store.deleteLocal("plan_blocks", it) }
            u.previous.forEach { row -> store.saveLocal("plan_blocks", row.str("id") ?: return@forEach, JsonObject(row - "id" - "server_rev" - "origin_device") .with("deleted" to 0)) }
        }
        lastUndo = null
        _canUndoPlan.value = false
    }

    /** A session finished on time: done, with its planned times as the real ones. */
    suspend fun completeSessionOnTime(blockId: String) = mutate {
        val b = store.get("plan_blocks", blockId)?.data ?: return@mutate
        store.saveLocal("plan_blocks", blockId, jsonObjectOf("status" to "done", "actual_start" to b.long("start_at"), "actual_end" to b.long("end_at")))
    }

    /** Pins a session so replanning never moves it (or unpins it). */
    suspend fun setSessionLocked(blockId: String, locked: Boolean) = mutate {
        store.saveLocal("plan_blocks", blockId, jsonObjectOf("locked" to if (locked) 1 else 0))
    }

    // ---- Pairing -------------------------------------------------------------------------------

    sealed interface PairResult {
        data object Ok : PairResult
        data class BadAddress(val problem: ServerAddress.Problem) : PairResult
        data object WrongSecret : PairResult
        data object Unreachable : PairResult
        data object Throttled : PairResult
        data object IncompatibleServer : PairResult
    }

    suspend fun pair(address: String, allowInsecureLan: Boolean, secret: String, deviceName: String): PairResult = withContext(io) {
        val parsed = ServerAddress.parse(address, allowInsecureLan)
        if (parsed is ServerAddress.Result.Rejected) return@withContext PairResult.BadAddress(parsed.problem)
        parsed as ServerAddress.Result.Ok
        val me = vault.read().deviceId
        val api = CahangirApi(UrlConnectionTransport(), parsed.baseUrl) { null }
        val paired = try {
            api.pair(me, deviceName, secret)
        } catch (e: ApiError) {
            return@withContext when (e) {
                is ApiError.Forbidden -> PairResult.WrongSecret
                is ApiError.RateLimited -> PairResult.Throttled
                is ApiError.Network -> PairResult.Unreachable
                is ApiError.Rejected -> if (e.code == 404) PairResult.IncompatibleServer else PairResult.WrongSecret
                else -> PairResult.IncompatibleServer
            }
        }
        val authed = CahangirApi(UrlConnectionTransport(), parsed.baseUrl) { paired.token }
        val caps = try { authed.capabilities() } catch (_: ApiError) { null }
        if (caps == null || caps.syncProtocol < 2 || caps.apiContract < 1) return@withContext PairResult.IncompatibleServer
        vault.write(vault.read().copy(serverUrl = parsed.baseUrl, token = paired.token, encryptedTransport = parsed.encrypted, lastServerLan = allowInsecureLan))
        if (store.cursor == AUTH_LOST_MARK) store.cursor = 0
        _capabilities.value = caps
        _connection.value = Connection.Paired(parsed.baseUrl, parsed.encrypted)
        SyncScheduler.schedulePeriodic(context)
        SyncScheduler.requestSoon(context, delayMs = 0)
        PairResult.Ok
    }

    // ---- This phone joining by QR (Devices popup; same protocol as Copilot) ----------------------------------

    sealed interface JoinStart {
        data class Showing(val request: JoinRequest) : JoinStart
        data class Problem(val problem: JoinProblem) : JoinStart
    }

    sealed interface JoinPoll {
        data class Waiting(val nextDelayMs: Long) : JoinPoll
        data object Connected : JoinPoll
        data object Rejected : JoinPoll
        data object Expired : JoinPoll
        data class Problem(val problem: JoinProblem) : JoinPoll
    }

    /** The open request. Memory only: never in the vault, SQLite, DataStore or logs. */
    private class PendingJoin(val baseUrl: String, val encrypted: Boolean, val lan: Boolean, val address: String, val request: JoinRequest) {
        var lastTs = 0L
    }
    @Volatile private var join: PendingJoin? = null
    private val deviceKey: DeviceSigner? by lazy { try { DeviceKey() } catch (e: Exception) { Log.w(TAG, "Device key unavailable: ${e.javaClass.simpleName}"); null } }

    /** The address to offer when joining: the last one used on this phone, if any. */
    fun lastServer(): Pair<String, Boolean>? = vault.read().let { v -> (v.serverUrl ?: v.lastServer)?.let { it to v.lastServerLan } }

    /** Opens a pairing request on [address]; its QR code is what another device scans. */
    suspend fun startJoin(address: String, allowInsecureLan: Boolean, deviceName: String, appVersion: String): JoinStart = withContext(io) {
        join = null
        val parsed = ServerAddress.parse(address, allowInsecureLan)
        if (parsed is ServerAddress.Result.Rejected) return@withContext JoinStart.Problem(
            if (parsed.problem == ServerAddress.Problem.LAN_HTTP_NEEDS_CONSENT) JoinProblem.LAN_CONSENT else JoinProblem.BAD_ADDRESS)
        parsed as ServerAddress.Result.Ok
        val key = deviceKey ?: return@withContext JoinStart.Problem(JoinProblem.KEY_UNAVAILABLE)
        val publicKey = try { key.publicKey } catch (e: Exception) { return@withContext JoinStart.Problem(JoinProblem.KEY_UNAVAILABLE) }
        val api = CahangirApi(UrlConnectionTransport(), parsed.baseUrl) { null }
        try {
            val request = api.pairingCreate(vault.read().deviceId, deviceName, appVersion, publicKey, SelfPairing.SCOPES)
            join = PendingJoin(parsed.baseUrl, parsed.encrypted, allowInsecureLan, address.trim(), request)
            JoinStart.Showing(request)
        } catch (e: ApiError) {
            JoinStart.Problem(SelfPairing.createProblem(e))
        }
    }

    /** One signed claim for the open request. On approval the token is stored and this phone is paired. */
    suspend fun pollJoin(): JoinPoll = withContext(io) {
        val j = join ?: return@withContext JoinPoll.Expired
        val key = deviceKey ?: return@withContext JoinPoll.Problem(JoinProblem.KEY_UNAVAILABLE)
        val api = CahangirApi(UrlConnectionTransport(), j.baseUrl) { null }
        val ts = SelfPairing.nextTimestamp(j.lastTs, System.currentTimeMillis()).also { j.lastTs = it }
        val outcome = try {
            api.pairingClaim(j.request.requestId, ts, key.sign(SelfPairing.claimMessage(j.request.requestId, ts).toByteArray()))
        } catch (e: ApiError) {
            val fatal = SelfPairing.fatalClaimProblem(e)
            if (fatal != null) { join = null; return@withContext JoinPoll.Problem(fatal) }
            return@withContext JoinPoll.Waiting(SelfPairing.pollDelayMs(j.request.pollIntervalMs, (e as? ApiError.RateLimited)?.retryAfterSeconds))
        } catch (e: Exception) {
            join = null // Keystore failure while signing
            return@withContext JoinPoll.Problem(JoinProblem.KEY_UNAVAILABLE)
        }
        when (outcome) {
            is ClaimOutcome.Pending -> JoinPoll.Waiting(SelfPairing.pollDelayMs(j.request.pollIntervalMs, null))
            is ClaimOutcome.Approved -> {
                join = null
                completeJoin(j.baseUrl, j.encrypted, j.lan, j.address, outcome.token)
                JoinPoll.Connected
            }
            ClaimOutcome.Rejected -> { join = null; JoinPoll.Rejected }
            ClaimOutcome.Expired, ClaimOutcome.Consumed -> { join = null; JoinPoll.Expired }
        }
    }

    /** Stops waiting; the server lets the request expire on its own. */
    fun cancelJoin() { join = null }

    /** A device token was just handed out (once): store it before anything else can fail, then start syncing. */
    private fun completeJoin(baseUrl: String, encrypted: Boolean, lan: Boolean, address: String, token: String) {
        vault.write(vault.read().copy(serverUrl = baseUrl, token = token, encryptedTransport = encrypted, lastServer = address, lastServerLan = lan))
        if (store.cursor == AUTH_LOST_MARK) store.cursor = 0
        _capabilities.value = try { CahangirApi(UrlConnectionTransport(), baseUrl) { token }.capabilities() } catch (_: ApiError) { null }
        _connection.value = Connection.Paired(baseUrl, encrypted)
        SyncScheduler.schedulePeriodic(context)
        SyncScheduler.requestSoon(context, delayMs = 0)
    }

    /** This (new) phone joins with an invite scanned from a connected device: one call, no approval to wait for. */
    suspend fun redeemInvite(link: JoinLink, deviceName: String, appVersion: String): JoinProblem? = withContext(io) {
        join = null
        if (!link.hasInvite) return@withContext JoinProblem.NOT_AN_INVITE
        val parsed = ServerAddress.parse(link.serverUrl, link.lan)
        if (parsed is ServerAddress.Result.Rejected) {
            return@withContext if (parsed.problem == ServerAddress.Problem.LAN_HTTP_NEEDS_CONSENT) JoinProblem.LAN_CONSENT else JoinProblem.BAD_ADDRESS
        }
        parsed as ServerAddress.Result.Ok
        val key = deviceKey ?: return@withContext JoinProblem.KEY_UNAVAILABLE
        val done = try {
            CahangirApi(UrlConnectionTransport(), parsed.baseUrl) { null }.inviteRedeem(link, vault.read().deviceId, deviceName, appVersion, key)
        } catch (e: ApiError) {
            return@withContext SelfPairing.redeemProblem(e)
        } catch (e: Exception) {
            return@withContext JoinProblem.KEY_UNAVAILABLE
        }
        completeJoin(parsed.baseUrl, parsed.encrypted, link.lan, link.serverUrl, done.token)
        null
    }

    // ---- Invites made on this (connected) phone ---------------------------------------------------------------

    sealed interface InviteResult {
        /** [qr] holds the server address and the one-time invite. */
        class Created(val invite: Invite, val qr: String) : InviteResult
        /** Server older than 4.3: [qr] holds only the address; the new phone then shows its own code. */
        class AddressOnly(val qr: String) : InviteResult
        data class Problem(val problem: ApprovalProblem) : InviteResult
    }

    suspend fun createInvite(): InviteResult = withContext(io) {
        val v = vault.read()
        val base = v.serverUrl ?: return@withContext InviteResult.Problem(ApprovalProblem.NOT_PAIRED)
        val api = api() ?: return@withContext InviteResult.Problem(ApprovalProblem.NOT_PAIRED)
        val session = ownerSession?.takeIf { it.valid() } ?: return@withContext InviteResult.Problem(ApprovalProblem.SIGN_IN_NEEDED)
        // The new phone needs the same plain-http consent this phone was given for a home-network address.
        val lan = ServerAddress.parse(base, false).let { it is ServerAddress.Result.Rejected && it.problem == ServerAddress.Problem.LAN_HTTP_NEEDS_CONSENT }
        try {
            val invite = api.inviteCreate(session)
            InviteResult.Created(invite, JoinLink.build(base, lan, invite.inviteId, invite.secret))
        } catch (e: ApiError) {
            if (e is ApiError.Rejected && e.code == 404) return@withContext InviteResult.AddressOnly(JoinLink.build(base, lan, null, null))
            val p = PairingApproval.problem(e)
            if (p == ApprovalProblem.SIGN_IN_NEEDED) ownerSession = null
            if (e.authLost) onAuthLost(e is ApiError.Forbidden)
            InviteResult.Problem(p)
        }
    }

    /** (status, joined device name), or null when it can't be read right now (the caller just asks again). */
    suspend fun inviteStatus(inviteId: String): Pair<String, String?>? = withContext(io) {
        val api = api() ?: return@withContext null
        val session = ownerSession?.takeIf { it.valid() } ?: return@withContext null
        try { api.inviteStatus(session, inviteId) } catch (_: ApiError) { null }
    }

    /** Best effort: an unused invite also ends by itself after ~3 minutes. */
    suspend fun cancelInvite(inviteId: String) = withContext(io) {
        val api = api() ?: return@withContext
        val session = ownerSession?.takeIf { it.valid() } ?: return@withContext
        try { api.inviteCancel(session, inviteId) } catch (_: ApiError) { }
    }

    /** Unpairs on the server (best effort) and forgets the credential. With [wipe], local data is deleted too. */
    suspend fun unpair(wipe: Boolean) = withContext(io) {
        try { api()?.unpair() } catch (e: ApiError) { Log.i(TAG, "Server unpair: ${e.message}") }
        forgetCredential()
        // This phone no longer owns any reminder: drop its id locally as the server did.
        val me = vault.read().deviceId
        for (r in store.list("reminders")) if (ReminderRules.notifiesHere(r.data, me)) {
            dao.put(r.copy(data = JsonObject(r.data + ("notify_devices" to JsonNull))))
        }
        if (wipe) store.clearAll()
        store.cursor = 0
        _connection.value = Connection.Local
        refreshLists()
        ReminderAlarms.reschedule(context)
    }

    private fun forgetCredential() {
        ownerSession = null
        vault.clearCredentials()
        SyncScheduler.cancelAll(context)
        _capabilities.value = null
    }

    suspend fun rotateToken(): Boolean = withContext(io) {
        val api = api() ?: return@withContext false
        try {
            val token = api.rotateToken()
            vault.write(vault.read().copy(token = token))
            api.whoami() // first use of the new token ends the old token's grace period
            true
        } catch (e: ApiError) {
            if (e.authLost) onAuthLost(e is ApiError.Forbidden)
            false
        }
    }

    // ---- Approving a new device (QR pairing) ---------------------------------------------------
    // The owner signs in on this phone for a few minutes (password + 2FA, checked by the server). The owner session
    // is bound to this phone's device token on the server and lives only in this field: never stored or logged.

    @Volatile private var ownerSession: CahangirApi.OwnerSession? = null

    fun ownerSignedIn(): Boolean = ownerSession?.valid() == true

    fun ownerSignOut() { ownerSession = null }

    /** null = signed in. */
    suspend fun ownerSignIn(username: String, password: String, otp: String?, recoveryCode: String?): OwnerProblem? = withContext(io) {
        val api = api() ?: return@withContext OwnerProblem.NOT_PAIRED
        try {
            ownerSession = api.ownerLogin(username, password, otp, recoveryCode)
            null
        } catch (e: ApiError) {
            if (e.authLost) onAuthLost(e is ApiError.Forbidden)
            PairingApproval.ownerProblem(e)
        }
    }

    sealed interface Approval {
        data class Details(val details: CahangirApi.PairingDetails) : Approval
        data object Done : Approval
        data class Problem(val problem: ApprovalProblem) : Approval
    }

    private inline fun <T> asOwner(block: (CahangirApi, CahangirApi.OwnerSession) -> T): Approval {
        val api = api() ?: return Approval.Problem(ApprovalProblem.NOT_PAIRED)
        val session = ownerSession?.takeIf { it.valid() } ?: return Approval.Problem(ApprovalProblem.SIGN_IN_NEEDED)
        return try {
            val r = block(api, session)
            if (r is CahangirApi.PairingDetails) Approval.Details(r) else Approval.Done
        } catch (e: ApiError) {
            if (e.authLost) onAuthLost(e is ApiError.Forbidden)
            val p = PairingApproval.problem(e)
            if (p == ApprovalProblem.SIGN_IN_NEEDED) ownerSession = null
            Approval.Problem(p)
        }
    }

    suspend fun inspectPairing(ref: PairingRef): Approval = withContext(io) { asOwner { api, s -> api.pairingInspect(s, ref) } }

    suspend fun decidePairing(ref: PairingRef, approve: Boolean, scopes: List<String>, name: String?): Approval = withContext(io) {
        asOwner { api, s -> if (approve) api.pairingApprove(s, ref, scopes, name) else api.pairingReject(s, ref) }
    }

    suspend fun devices(): List<CahangirApi.Device>? = withContext(io) {
        try { api()?.devices() } catch (e: ApiError) { if (e.authLost) onAuthLost(e is ApiError.Forbidden); null }
    }

    // ---- Admin mode (server 4.5+): removing devices -------------------------------------------------------------
    // Needs the owner sign-in above PLUS admin mode on the server (password again + a single-use admin code made on
    // the server, or a 2FA code). The server checks every call; nothing here grants anything.

    sealed interface AdminCall<out T> {
        data class Ok<T>(val value: T) : AdminCall<T>
        data class Failed(val problem: AdminProblem) : AdminCall<Nothing>
    }

    private inline fun <T> asAdmin(block: (CahangirApi, CahangirApi.OwnerSession) -> T): AdminCall<T> {
        val api = api() ?: return AdminCall.Failed(AdminProblem.NOT_PAIRED)
        val session = ownerSession?.takeIf { it.valid() } ?: return AdminCall.Failed(AdminProblem.SIGN_IN_NEEDED)
        return try {
            AdminCall.Ok(block(api, session))
        } catch (e: ApiError) {
            if (e.authLost) onAuthLost(e is ApiError.Forbidden)
            val p = AdminMode.problem(e)
            if (p == AdminProblem.SIGN_IN_NEEDED) ownerSession = null
            AdminCall.Failed(p)
        }
    }

    suspend fun adminElevate(password: String, code: String) = withContext(io) { asAdmin { a, s -> a.adminElevate(s, password, code) } }
    suspend fun adminExit() = withContext(io) { asAdmin { a, s -> a.adminExit(s) } }
    suspend fun adminDevices() = withContext(io) { asAdmin { a, s -> a.adminDevices(s) } }
    suspend fun removeDevice(deviceId: String) = withContext(io) { asAdmin { a, s -> a.removeDevice(s, deviceId) } }

    /** For Flight Mode: the mesh key and the device list, so the phone reaches Copilot without a second code. */
    suspend fun flightServerView(): ServerView = withContext(io) {
        val api = api() ?: return@withContext ServerView.NotPaired
        val devices = try { api.devices() } catch (e: ApiError) {
            if (e.authLost) { onAuthLost(e is ApiError.Forbidden); return@withContext ServerView.NotPaired }
            return@withContext ServerView.Offline
        }
        try {
            ServerView.Ready(api.p2pCredentials(), devices)
        } catch (e: ApiError) {
            // 403 here is a missing `p2p` permission: the device list above proved the phone is still paired.
            when (e) { is ApiError.Forbidden -> ServerView.NoMeshAccess; is ApiError.Unauthorized -> ServerView.NotPaired; else -> ServerView.Offline }
        }
    }

    suspend fun refreshCapabilities() = withContext(io) {
        try { _capabilities.value = api()?.capabilities() } catch (e: ApiError) { if (e.authLost) onAuthLost(e is ApiError.Forbidden) }
    }

    private fun onAuthLost(revoked: Boolean) {
        Log.w(TAG, "Server no longer accepts this device")
        forgetCredential()
        store.cursor = AUTH_LOST_MARK
        _connection.value = Connection.AuthLost(revoked)
        _sync.update { it.copy(lastProblem = SyncProblem.AUTH_LOST) }
        // A removed device must not keep alerting: cancel its alarms and notifications.
        ReminderAlarms.cancelAll(context)
    }

    // ---- Sync ----------------------------------------------------------------------------------

    /** One full sync; returns true on success. Safe to call concurrently (one runs at a time). */
    suspend fun syncNow(): Boolean = withContext(io) {
        val api = api() ?: return@withContext false
        syncLock.withLock {
            _sync.update { it.copy(running = true) }
            try {
                val report = SyncEngine(store, api, vault.read().deviceId).run()
                val now = System.currentTimeMillis()
                dao.setMeta(META_LAST_SYNC, now.toString())
                dao.setMeta(META_ATTEMPT, "0")
                _sync.update { it.copy(lastSuccessAt = now, lastProblem = null, lastConflicts = report.conflicts) }
                if (_capabilities.value == null) try { _capabilities.value = api.capabilities() } catch (_: ApiError) { }
                true
            } catch (e: ApiError) {
                if (e.authLost) { onAuthLost(e is ApiError.Forbidden); return@withLock false }
                val attempt = (dao.meta(META_ATTEMPT)?.toIntOrNull() ?: 0)
                dao.setMeta(META_ATTEMPT, (attempt + 1).toString())
                _sync.update { it.copy(lastProblem = when (e) {
                    is ApiError.Network -> SyncProblem.OFFLINE
                    is ApiError.RateLimited -> SyncProblem.RATE_LIMITED
                    is ApiError.BadResponse -> SyncProblem.OLD_SERVER
                    else -> SyncProblem.SERVER_ERROR
                }) }
                SyncScheduler.scheduleRetry(context, attempt, (e as? ApiError.RateLimited)?.retryAfterSeconds)
                false
            } finally {
                _sync.update { it.copy(running = false) }
                refreshLists()
                ReminderAlarms.reschedule(context)
            }
        }
    }

    @Volatile private var foregroundTriedAt = 0L

    /**
     * Launcher back in front: sync if the last one that worked is older than half an hour, and not again while the last
     * try is that young. Without the second half a server that is off or out of reach was called at every single return
     * home, eight seconds of radio each time; the retries with growing pauses go on by themselves.
     */
    fun onForeground() {
        ensureLoaded()
        scope.launch(io) {
            if (_connection.value !is Connection.Paired) return@launch
            val last = dao.meta(META_LAST_SYNC)?.toLongOrNull() ?: 0
            val now = android.os.SystemClock.elapsedRealtime()
            if (System.currentTimeMillis() - last > FOREGROUND_STALE_MS && (foregroundTriedAt == 0L || now - foregroundTriedAt > FOREGROUND_STALE_MS)) {
                foregroundTriedAt = now
                SyncScheduler.requestSoon(context, delayMs = 0)
            }
        }
    }

    // ---- Chat ----------------------------------------------------------------------------------

    sealed interface ChatOutcome {
        data class Reply(val text: String) : ChatOutcome
        data object NotPaired : ChatOutcome
        data object Offline : ChatOutcome
        data class AiUnavailable(val message: String) : ChatOutcome
        data object RateLimited : ChatOutcome
        data object Failed : ChatOutcome
    }

    /** Sends the conversation (only what the user typed in this session) to the server's free-tier AI router. */
    suspend fun chat(history: List<Pair<String, String>>): ChatOutcome = withContext(io) {
        val api = api() ?: return@withContext ChatOutcome.NotPaired
        try {
            ChatOutcome.Reply(api.chat(history).text)
        } catch (e: ApiError) {
            when (e) {
                is ApiError.Network -> ChatOutcome.Offline
                is ApiError.AiUnavailable -> ChatOutcome.AiUnavailable(e.serverMessage)
                is ApiError.RateLimited -> ChatOutcome.RateLimited
                else -> { if (e.authLost) onAuthLost(e is ApiError.Forbidden); ChatOutcome.Failed }
            }
        }
    }

    // ---- Universal command input (text and voice share this path) --------------------------------

    /**
     * Sends one command step. Paired with a schema-6 server: the server pipeline answers (and anything it saved
     * arrives here through a sync started at once). Not paired, offline or an older server: the shared planner on
     * this phone understands the text, and nothing is saved until the user confirms (then it waits to sync).
     */
    suspend fun command(text: String, channel: Command.Channel, sessionId: String?, items: List<Command.Item>? = null): Command.Reply = withContext(io) {
        val api = api()
        if (api != null) {
            try {
                val reply = Command.parse(api.command(text, channel.wire, sessionId, java.util.TimeZone.getDefault().id, System.currentTimeMillis(),
                    items?.map { it.toWire() }))
                if (reply.saved == Command.Saved.SERVER || reply.status == Command.Status.EXECUTED) scope.launch { syncNow() }
                return@withContext reply
            } catch (e: ApiError) {
                if (e.authLost) onAuthLost(e is ApiError.Forbidden)
                // A pending server question cannot be answered offline: say so instead of guessing.
                if (sessionId != null) return@withContext Command.Reply(Command.Status.REJECTED, context.getString(R.string.command_session_lost))
                val old = e is ApiError.Rejected && e.code == 404
                if (!old && e !is ApiError.Network && !e.authLost) return@withContext Command.Reply(Command.Status.REJECTED, context.getString(R.string.command_failed))
            }
        }
        Command.offlinePreview(propose(text), context.getString(if (api == null) R.string.command_offline_local else R.string.command_offline_server),
            context.getString(R.string.command_offline_nothing))
    }

    /** Saves what the offline preview understood on this phone (pending sync). Returns the number of items. */
    suspend fun saveOffline(result: Proposals.Result, notifyHere: Boolean): Int {
        for (item in result.items) when (item) {
            is Proposals.TaskProposal -> createTask(item.title, item.deadline, item.priority, item.estimatedMinutes, item.category)
            is Proposals.ReminderProposal -> createReminder(item.title, item.due, item.repeat, notifyHere)
        }
        return result.items.size
    }

    // ---- Workspace data: availability (server) and local categories --------------------------------

    /** Server availability for [days] days from [start] (YYYY-MM-DD); null when not paired, offline or an older server. */
    suspend fun availability(start: String?, days: Int): JsonObject? = withContext(io) {
        try { api()?.also { com.cahangir.launcher.core.system.UseLog.add(com.cahangir.launcher.core.system.UseLog.What.SERVER) }?.availability(start, days) } catch (e: ApiError) { if (e.authLost) onAuthLost(e is ApiError.Forbidden); null }
    }

    suspend fun planningSettings(): JsonObject? = withContext(io) {
        try { api()?.planningSettings()?.also(::cacheWaking) } catch (e: ApiError) { null }
    }

    suspend fun savePlanningSettings(waking: JsonObject): JsonObject? = withContext(io) {
        cacheWaking(jsonObjectOf("waking" to waking))
        try { api()?.updatePlanningSettings(null, waking, null) } catch (e: ApiError) { null }
    }

    /** Local rows of a synced entity (birthdays, holidays, schedules, events) for the Workspace. */
    suspend fun rows(entity: String): List<JsonObject> = withContext(io) { liveRows(entity) }

    suspend fun saveBirthday(id: String?, person: String, month: Int, day: Int, notifyHere: Boolean, year: Int? = null) = mutate {
        val me = vault.read().deviceId
        if (id != null && store.get("birthdays", id) != null) {
            // An edit keeps the reminder settings and who is notified; only what the dialog shows changes.
            store.saveLocal("birthdays", id, jsonObjectOf("person" to person.trim().take(200), "month" to month, "day" to day, "year" to year))
        } else store.saveLocal("birthdays", newId("birthdays"), birthdayRow(person, month, day, year, notifyHere, me, "user"))
    }

    suspend fun saveHoliday(id: String?, title: String, startDate: String, endDate: String?, kind: String, yearly: Boolean = false) = mutate {
        store.saveLocal("holidays", id ?: newId("holidays"), jsonObjectOf("title" to title.trim().take(300), "start_date" to startDate,
            "end_date" to endDate?.takeIf { it > startDate }, "kind" to kind, "time_behavior" to "ALL_DAY_INFO", "yearly" to if (yearly) 1 else 0, "source" to "user"))
    }

    /** One birthday or holiday row (for its editor). */
    suspend fun row(entity: String, id: String): JsonObject? = withContext(io) { store.get(entity, id)?.data?.with("id" to id) }

    suspend fun deleteRow(entity: String, id: String) = mutate { store.deleteLocal(entity, id) }

    // ---- Goals (schema 7: weekly study, cyber, sport... goals; free time is offered to them) -------------------

    /** A counted text in the phone's language (for notes such as "2 study sessions moved"). */
    fun text(res: Int, n: Int): String = context.resources.getQuantityString(res, n, n)
    fun string(res: Int): String = context.getString(res)

    /** What a pasted list is compared with ([ImportMerge]): the live rows of every kind a list can hold. */
    suspend fun importSaved(): ImportMerge.Saved = withContext(io) {
        ImportMerge.Saved(liveRows("tasks"), liveRows("events"), liveRows("reminders"), liveRows("goals"), liveRows("birthdays"), liveRows("holidays"))
    }

    /** One kept line of a pasted list: what to do with it, and the fixed events it would replace (a meeting that clashes). */
    data class ImportItem(val entry: ImportFormat.Entry, val action: ImportMerge.Action = ImportMerge.Action.New, val replaces: List<Clash> = emptyList())

    data class ImportResult(val added: Int = 0, val updated: Int = 0, val replacedLessons: Int = 0, val replacedEvents: Int = 0,
                            val movedSessions: Int = 0, val timetableReplaced: Boolean = false)

    /**
     * Saves the lines the user kept from a "Paste from Claude" list ([ImportFormat]) on this phone, in one go (pending
     * sync, so it works with any server and offline). The list is MERGED with what is saved (2026-12-20): a line that
     * names a saved item updates it ([ImportMerge.Action.Update]); only new things are added. Lessons join the current
     * timetable (an identical lesson is not added twice, an older one at an overlapping time is replaced), or, with
     * [newTimetable], become the whole timetable (the old one stays in the history and can be restored). A meeting kept
     * over a clashing event replaces it. Study sessions that now sit on fixed time move to the next free time.
     */
    suspend fun importEntries(items: List<ImportItem>, notifyHere: Boolean, newTimetable: Boolean = false): ImportResult {
      var result = ImportResult()
      // Lines that say how they are told ("alarm", "səs", "30 dəq əvvəl"): this phone's choice for the saved item.
      val told = ArrayList<Triple<String, String, ImportFormat.Entry>>()
      mutate {
        val zone = java.time.ZoneId.systemDefault()
        val me = vault.read().deviceId
        fun at(d: java.time.LocalDate, minute: Int) = d.atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant().toEpochMilli()
        var added = 0; var updated = 0; var replacedLessons = 0; var replacedEvents = 0
        store.daoTransaction {
            val lessons = ArrayList<Timetable.Lesson>()
            fun same(l: Timetable.Lesson) = listOf(l.day, l.start, l.title.lowercase(), l.week)
            val toldLessons = HashMap<List<Any?>, ImportFormat.Entry>()
            for (item in items) {
                val e = item.entry
                val action = item.action
                if (action is ImportMerge.Action.Update && e.kind != ImportFormat.Kind.LESSON) {
                    if (store.get(action.entity, action.id) != null) {
                        if (action.patch.isNotEmpty()) store.saveLocal(action.entity, action.id, jsonObjectOf(*action.patch.map { it.key to it.value }.toTypedArray()))
                        told += Triple(action.entity, action.id, e)
                        updated++
                        continue
                    }
                }
                when (e.kind) {
                    ImportFormat.Kind.TASK -> {
                        val day = e.date ?: if (e.start != null) java.time.LocalDate.now(zone) else null
                        val deadline = if (e.optional) null else day?.let { at(it, e.start ?: (23 * 60 + 59)) }
                        val id = newId("tasks").also { told += Triple("tasks", it, e) }
                        store.saveLocal("tasks", id, jsonObjectOf("title" to e.title, "deadline" to deadline,
                            "priority" to (if (e.optional) "low" else e.priority?.takeIf { it in PRIORITIES } ?: "medium"),
                            "estimated_minutes" to e.minutes, "status" to "todo", "category" to (e.category ?: "general"), "source" to IMPORT_SOURCE,
                            "description" to listOfNotNull(if (e.optional) "Vaxt qalsa." else null, e.note).joinToString(" ")))
                        added++
                    }
                    ImportFormat.Kind.EVENT -> {
                        val day = e.date ?: continue
                        val start = e.start ?: continue
                        if (item.replaces.isNotEmpty()) { replaceClashesNow(item.replaces, newWeekly = false); replacedEvents += item.replaces.map { it.id }.distinct().size }
                        val id = newId("events").also { told += Triple("events", it, e) }
                        store.saveLocal("events", id, jsonObjectOf("title" to e.title, "start_at" to at(day, start),
                            "end_at" to at(day, e.endMinute ?: (start + 60)), "all_day" to 0, "location" to (e.place ?: ""), "recurrence" to null,
                            "notes" to (e.note ?: ""), "source" to IMPORT_SOURCE, "confirmed" to 1))
                        added++
                    }
                    ImportFormat.Kind.REMINDER -> {
                        val day = e.date ?: continue
                        val start = e.start ?: continue
                        val id = newId("reminders").also { told += Triple("reminders", it, e) }
                        store.saveLocal("reminders", id, jsonObjectOf("text" to e.title, "due" to at(day, start), "snooze" to null,
                            "done" to 0, "timer" to 0, "repeat" to null, "kind" to "custom", "notify_devices" to if (notifyHere) "[\"$me\"]" else null))
                        added++
                    }
                    ImportFormat.Kind.LESSON -> {
                        val day = e.weekday ?: continue
                        val start = e.start ?: continue
                        val end = e.endMinute ?: continue
                        val lesson = Timetable.withKind(Timetable.Lesson(day, start, end, e.title, room = e.place, week = e.week))
                        lessons += lesson
                        if (e.hasAlert) toldLessons[same(lesson)] = e
                        // A dated upper/lower-week lesson says which kind of week that date is in.
                        if (e.week != null) e.date?.let { d -> TimetableWeeks.learnFrom(context, d, e.week == Timetable.WEEK_UPPER) }
                    }
                    ImportFormat.Kind.GOAL -> {
                        store.saveLocal("goals", newId("goals"), jsonObjectOf("title" to e.title.take(300),
                            "category" to (e.category?.takeIf { it in GOAL_CATEGORIES } ?: "study"), "weekly_minutes" to (e.weeklyMinutes ?: 0),
                            "deadline" to e.date?.let { at(it, 23 * 60 + 59) }, "priority" to (e.priority?.takeIf { it in PRIORITIES } ?: "medium"), "active" to true))
                        added++
                    }
                    ImportFormat.Kind.BIRTHDAY -> {
                        val d = e.date ?: continue
                        store.saveLocal("birthdays", newId("birthdays"), birthdayRow(e.title, d.monthValue, d.dayOfMonth, e.year, notifyHere, me, IMPORT_SOURCE))
                        added++
                    }
                    ImportFormat.Kind.HOLIDAY -> {
                        val d = e.date ?: continue
                        store.saveLocal("holidays", newId("holidays"), holidayRow(e.title, d.toString(), e.endDate?.toString(), e.yearly, IMPORT_SOURCE))
                        added++
                    }
                }
            }
            if (lessons.isNotEmpty()) {
                val monday = java.time.LocalDate.now(zone).with(java.time.DayOfWeek.MONDAY)
                val upper = TimetableWeeks.upperMonday(context)
                if (newTimetable) {
                    // The list is the whole new timetable: the old one goes to the history (restorable) and leaves every device.
                    archiveAndClearTimetable(zone)
                    lessons.distinctBy(::same).forEach { store.saveLocal("events", newId("events"), Timetable.toEvent(it, monday, zone, upper)) }
                    added += lessons.distinctBy(::same).size
                } else {
                    // A lesson already in the timetable at an overlapping time on the same day (and the same kind of week)
                    // is replaced: a timetable never has two classes at once (asked for after an import doubled lessons).
                    val existing = liveRows("events").mapNotNull { row -> Timetable.fromEvent(row, zone)?.let { l -> row.str("id")?.let { it to l } } }
                    for ((id, old) in existing) {
                        if (lessons.any { n -> Timetable.clashes(old, n) && same(old) != same(n) }) {
                            store.deleteLocal("events", id); replacedLessons++
                        }
                    }
                    val kept = existing.map { it.second }.filter { old -> lessons.none { n -> Timetable.clashes(old, n) && same(old) != same(n) } }.map(::same).toSet()
                    val fresh = lessons.filter { same(it) !in kept }.distinctBy(::same)
                    fresh.forEach { store.saveLocal("events", newId("events"), Timetable.toEvent(it, monday, zone, upper)) }
                    added += fresh.size
                }
            }
            if (toldLessons.isNotEmpty()) for (row in liveRows("events")) {
                val l = Timetable.fromEvent(row, zone) ?: continue
                toldLessons[same(l)]?.let { told += Triple("events", row.str("id") ?: "", it) }
            }
            val moved = moveSessionsOffFixedNow()
            result = ImportResult(added, updated, replacedLessons, replacedEvents, moved, newTimetable && lessons.isNotEmpty())
        }
      }
      if (told.count { (entity, id, e) -> tell(entity, id, e) } > 0) rescheduleAlarms()
      return result
    }

    private fun kindOfLine(entity: String, e: ImportFormat.Entry): ItemAlerts.Kind = AlertKinds.of(when {
        entity == "tasks" -> ItemAlerts.Kind.DEADLINE
        entity == "reminders" -> ItemAlerts.Kind.REMINDER
        e.kind == ImportFormat.Kind.LESSON -> ItemAlerts.Kind.LESSON
        else -> ItemAlerts.Kind.EVENT
    }, e.title, e.place.orEmpty())

    /** The rule a line asks for on its item, or null for "as its kind". */
    private fun wishOf(entity: String, e: ImportFormat.Entry, now: ItemAlerts.Rule? = null): ItemAlerts.Rule? = kindOfLine(entity, e).let { k ->
        // What the line doesn't speak of stays as the item has it: a new sound keeps its Focus, a new Focus its sound.
        val told = if (e.sound != null || e.before != null) ItemAlerts.ruleFor(e.sound, e.before, itemAlertPrefs.defaults.value.getValue(k), k) else now?.withFocus(false)
        if (e.focus ?: (now?.focus == true)) told?.withFocus(true) ?: ItemAlerts.Rule.FOCUS_ONLY else told
    }

    /** Whether a line that is already saved asks for another sound or time than the item has now. */
    fun tellsDifferently(entity: String, id: String, e: ImportFormat.Entry): Boolean = e.hasAlert && when (entity) {
        "reminders" -> (wishOf(entity, e)?.style ?: ReminderStyle.DEFAULT) != alarmPrefs.style(id)
        "events", "tasks" -> itemAlertPrefs.overrides.value[ItemAlerts.target(entity, id)].let { wishOf(entity, e, it) != it }
        else -> false
    }

    /** Sets what a line asks for; false when it asks nothing or the item already does it. */
    private fun tell(entity: String, id: String, e: ImportFormat.Entry): Boolean {
        if (!tellsDifferently(entity, id, e)) return false
        val wish = wishOf(entity, e, itemAlertPrefs.overrides.value[ItemAlerts.target(entity, id)])
        if (entity == "reminders") alarmPrefs.setStyle(id, wish?.style ?: ReminderStyle.DEFAULT) else itemAlertPrefs.setOverride(ItemAlerts.target(entity, id), wish)
        return true
    }

    private fun birthdayRow(person: String, month: Int, day: Int, year: Int?, notifyHere: Boolean, me: String, source: String) =
        jsonObjectOf("person" to person.trim().take(200), "month" to month, "day" to day, "year" to year,
            "remind_days_before" to listOf(0), "remind_time" to "09:00", "notify_devices" to if (notifyHere && me.isNotEmpty()) listOf(me) else null,
            "source" to source)

    private fun holidayRow(title: String, startDate: String, endDate: String?, yearly: Boolean, source: String) =
        jsonObjectOf("title" to title.trim().take(300), "start_date" to startDate, "end_date" to endDate?.takeIf { it > startDate },
            "kind" to if (SmartKinds.isPublicHoliday(title)) "official" else "personal", "time_behavior" to "ALL_DAY_INFO",
            "yearly" to if (yearly) 1 else 0, "source" to source)

    /** The current timetable goes to the local history (last [TIMETABLE_HISTORY] versions) and its lessons are deleted (synced). */
    private fun archiveAndClearTimetable(zone: java.time.ZoneId): Int {
        val old = liveRows("events").filter { it.str("source") == Timetable.SOURCE }
        val oldLessons = old.mapNotNull { Timetable.fromEvent(it, zone) }
        if (oldLessons.isNotEmpty()) {
            val history = listOf(jsonObjectOf("at" to System.currentTimeMillis(), "lessons" to JsonArray(oldLessons.map(::lessonJson)))) + timetableHistoryJson()
            dao.setMeta(META_TIMETABLE_HISTORY, CahangirJson.encodeToString(JsonArray.serializer(), JsonArray(history.take(TIMETABLE_HISTORY))))
        }
        old.forEach { e -> e.str("id")?.let { store.deleteLocal("events", it) } }
        return old.size
    }

    /** Clears the whole timetable (kept in the history: "Restore previous timetable" brings it back). */
    suspend fun clearTimetable(): Int { var n = 0; mutate { store.daoTransaction { n = archiveAndClearTimetable(java.time.ZoneId.systemDefault()) } }; return n }

    /**
     * Adds a lesson ([id] null) or changes one by hand (title, day, times, room, kind, teacher, upper/lower week). Lessons
     * that would be in class at the same time ([replace]) are removed first: a timetable never has two classes at once.
     */
    suspend fun saveLesson(id: String?, lesson: Timetable.Lesson, replace: Collection<String> = emptyList()): String {
        val saved = id ?: newId("events")
        saveLessonAs(saved, lesson, replace)
        return saved
    }

    private suspend fun saveLessonAs(id: String, lesson: Timetable.Lesson, replace: Collection<String>) = mutate {
        val zone = java.time.ZoneId.systemDefault()
        store.daoTransaction {
            replace.filter { it != id }.forEach { store.deleteLocal("events", it) }
            val monday = java.time.LocalDate.now(zone).with(java.time.DayOfWeek.MONDAY)
            val row = Timetable.toEvent(lesson, monday, zone, TimetableWeeks.upperMonday(context))
            if (store.get("events", id) != null) {
                // A new time or week starts the series again; exceptions of the old times no longer apply.
                store.saveLocal("events", id, JsonObject(row + mapOf("exceptions" to JsonNull)))
            } else store.saveLocal("events", id, row)
            moveSessionsOffFixedNow()
        }
    }

    /** Waking window of [day] from the cached planning settings (08:00–22:00 when unknown). */
    private fun wakingOf(day: java.time.LocalDate): Pair<Int, Int> {
        val w = cachedWaking() ?: return 8 * 60 to 22 * 60
        val e = w[day.dayOfWeek.value.toString()] ?: w["default"]
        val arr = e as? JsonArray ?: return 8 * 60 to 22 * 60
        fun m(i: Int) = (arr.getOrNull(i) as? kotlinx.serialization.json.JsonPrimitive)?.content?.split(":")
            ?.let { (it[0].toIntOrNull() ?: 0) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val a = m(0) ?: return 8 * 60 to 22 * 60
        val b = m(1) ?: return 8 * 60 to 22 * 60
        return a to b
    }

    /** Fixed time (events that block time, every occurrence) between [from] and [to]. */
    private fun fixedSpans(from: Long, to: Long, zone: java.time.ZoneId, exclude: String? = null): List<FreeSlot.Span> =
        liveRows("events").filter { !it.flag("all_day") && it.str("id") != exclude && it.str("time_behavior") !in NON_BLOCKING }.flatMap { e ->
            val len = ((e.long("end_at") ?: 0L) - (e.long("start_at") ?: 0L)).coerceAtLeast(15 * 60_000L)
            ItemAlerts.eventStarts(e, from - len, to, zone).map { FreeSlot.Span(it, it + len, e.str("id"), e.str("title").orEmpty(), "event") }
        }

    private fun openSessions(): List<JsonObject> = liveRows("plan_blocks")
        .filter { it.str("status") != "done" && it.str("status") != "skipped" && it.long("start_at") != null && it.long("end_at") != null }

    /**
     * Study sessions are the flexible part of the calendar: a session ahead that now sits on fixed time (a lesson, a
     * meeting) moves to the next free time of the same length by itself, so two things are never at once. Pinned
     * sessions stay (the user put them there; the Plan page shows the overlap). Returns how many moved. In a transaction.
     */
    private fun moveSessionsOffFixedNow(): Int {
        val zone = java.time.ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val horizon = now + 21 * FreeSlot.ONE_DAY
        val fixed = fixedSpans(now, horizon + 8 * FreeSlot.ONE_DAY, zone)
        val sessions = openSessions()
        val placed = sessions.map { FreeSlot.Span(it.long("start_at")!!, it.long("end_at")!!, it.str("id"), "", "block") }.toMutableList()
        var moved = 0
        for (b in sessions.sortedBy { it.long("start_at") }) {
            val id = b.str("id") ?: continue
            val s = b.long("start_at")!!; val t = b.long("end_at")!!
            if (t <= now || s > horizon || b.flag("locked")) continue
            if (fixed.none { it.overlaps(s, t) }) continue
            val others = placed.filter { it.id != id }
            val at = FreeSlot.next(fixed + others, t - s, maxOf(s, now), zone, { wakingOf(it) }) ?: continue
            store.saveLocal("plan_blocks", id, jsonObjectOf("start_at" to at, "end_at" to at + (t - s), "reason" to (b.str("reason").orEmpty() +
                " · Moved off fixed time").take(2000)))
            placed.removeAll { it.id == id }; placed += FreeSlot.Span(at, at + (t - s), id, "", "block")
            moved++
        }
        return moved
    }

    /** Public: after a hand edit (a new or moved event), sessions on fixed time move away. Returns how many moved. */
    suspend fun moveSessionsOffFixed(): Int { var n = 0; mutate { store.daoTransaction { n = moveSessionsOffFixedNow() } }; return n }

    /**
     * Everything at [start, end) besides [excludeId]: fixed events and other sessions (two things are never at the same
     * time). For a [weekly] item the next three weeks are checked too.
     */
    suspend fun timeClashes(start: Long, end: Long, weekly: Boolean, excludeId: String?): List<Clash> = withContext(io) {
        val zone = java.time.ZoneId.systemDefault()
        val week = 7 * 86_400_000L
        val windows = if (weekly) (0..3).map { start + it * week to end + it * week } else listOf(start to end)
        val events = windows.flatMap { (s, t) -> fixedSpans(s, t, zone, excludeId).filter { it.overlaps(s, t) } }
            .map { sp -> Clash(sp.id ?: "", sp.title, sp.start, sp.end, recurring = liveRows("events").firstOrNull { it.str("id") == sp.id }?.let { ItemAlerts.recurrence(it) != null } == true) }
        val titles = liveRows("tasks").associate { (it.str("id") ?: "") to it.str("title").orEmpty() }
        val sessions = openSessions().filter { it.str("id") != excludeId }.filter { b ->
            windows.any { (s, t) -> (b.long("start_at") ?: 0) < t && s < (b.long("end_at") ?: 0) }
        }.map { b -> Clash(b.str("id") ?: "", titles[b.str("task_id")] ?: "", b.long("start_at") ?: 0, b.long("end_at") ?: 0, recurring = false, session = true) }
        (events + sessions).distinctBy { it.id to it.start }.sortedBy { it.start }
    }

    /** The nearest free time for something of [length] at or after [from] (fixed time and sessions count as busy). */
    suspend fun nextFree(from: Long, length: Long, excludeId: String?, withSessions: Boolean = true): Long? = withContext(io) {
        val zone = java.time.ZoneId.systemDefault()
        val busy = fixedSpans(from, from + 9 * FreeSlot.ONE_DAY, zone, excludeId) + if (!withSessions) emptyList() else
            openSessions().filter { it.str("id") != excludeId }.map { FreeSlot.Span(it.long("start_at")!!, it.long("end_at")!!, it.str("id")) }
        FreeSlot.next(busy, length, from, zone, { wakingOf(it) })
    }

    // ---- Birthdays and holidays already in the calendar as tasks, events or reminders ------------------------

    /** A calendar item that is really a birthday or holiday ([SmartKinds]) and can be moved there. */
    data class Misfiled(val entity: String, val id: String, val title: String, val guess: SmartKinds.Guess, val date: java.time.LocalDate)

    /** Items saved before Cahangir knew birthdays and holidays (or added as something else), so the user can move them. */
    suspend fun misfiled(): List<Misfiled> = withContext(io) {
        val zone = java.time.ZoneId.systemDefault()
        fun day(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val out = mutableListOf<Misfiled>()
        for (r in liveRows("reminders")) {
            val id = r.str("id") ?: continue
            val title = r.str("text") ?: continue
            if (r.flag("done")) continue
            // Yearly birthday reminders from the planner (kind birthday/anniversary) are birthdays too.
            val g = SmartKinds.classify(title) ?: if (r.str("kind") == "birthday") SmartKinds.Guess(SmartKinds.Kind.BIRTHDAY, title) else null
            val d = day(r.long("due")) ?: continue
            if (g != null) out += Misfiled("reminders", id, title, g, d)
        }
        for (e in liveRows("events")) {
            val id = e.str("id") ?: continue
            if (e.str("source") == Timetable.SOURCE) continue
            val title = e.str("title") ?: continue
            val g = SmartKinds.classify(title) ?: continue
            // A meeting at a time that names a holiday (a concert) stays; all-day ones and birthdays move.
            if (g.kind == SmartKinds.Kind.HOLIDAY && !e.flag("all_day")) continue
            out += Misfiled("events", id, title, g, day(e.long("start_at")) ?: continue)
        }
        for (t in liveRows("tasks")) {
            val id = t.str("id") ?: continue
            if (t.str("status") == "done") continue
            val title = t.str("title") ?: continue
            val g = SmartKinds.classify(title) ?: continue
            out += Misfiled("tasks", id, title, g, day(t.long("deadline")) ?: continue)
        }
        // Not twice: one already in Birthdays / Holidays is only removed from the calendar.
        out
    }

    /** Moves these items into Birthdays / Holidays (one row per person or holiday) and removes them from the calendar. */
    suspend fun fileMisfiled(items: List<Misfiled>, notifyHere: Boolean): Int {
        var n = 0
        mutate {
            val me = vault.read().deviceId
            store.daoTransaction {
                val people = liveRows("birthdays").map { ImportFormat.fold(it.str("person").orEmpty()) }.toMutableSet()
                val holidays = liveRows("holidays").map { ImportFormat.fold(it.str("title").orEmpty()) + "|" + it.str("start_date") }.toMutableSet()
                for (m in items) {
                    when (m.guess.kind) {
                        SmartKinds.Kind.BIRTHDAY -> if (people.add(ImportFormat.fold(m.guess.name)))
                            store.saveLocal("birthdays", newId("birthdays"), birthdayRow(m.guess.name, m.date.monthValue, m.date.dayOfMonth, null, notifyHere, me, "user"))
                        SmartKinds.Kind.HOLIDAY -> if (holidays.add(ImportFormat.fold(m.guess.name) + "|" + m.date))
                            store.saveLocal("holidays", newId("holidays"), holidayRow(m.guess.name, m.date.toString(), null, false, "user"))
                    }
                    store.deleteLocal(m.entity, m.id)
                    n++
                }
            }
        }
        return n
    }

    // ---- Is a new plan really needed? (asked 2026-12-20: "Update plan" showed with nothing to change) --------

    /** Why the plan should be updated: tasks still without time, sessions the planner would move. Empty = nothing to change. */
    data class PlanNeed(val newTasks: Int = 0, val moved: Int = 0, val removed: Int = 0) {
        val needed: Boolean get() = newTasks + moved + removed > 0
    }

    /** A dry run of "Make plan" (nothing is saved): the Plan page offers an update only when this finds a change. */
    suspend fun planNeed(): PlanNeed? = withPlanner(null) {
        val p = PlanBridge.parsePlan(planner.callJson("plan", PlannerEngine.jsonArg(plannerInput(System.currentTimeMillis())))) ?: return@withPlanner null
        val movedIds = p.moved.map { it.blockId }.toSet()
        PlanNeed(newTasks = p.add.map { it.taskId }.distinct().count { tid -> p.moved.none { it.taskId == tid } }, moved = movedIds.size,
            removed = p.remove.count { it !in movedIds })
    }

    /** Saves a goal on this phone (pending sync). A server older than CahangirAI 4.4.0 ignores goals: they stay here. */
    suspend fun saveGoal(id: String?, title: String, category: String, weeklyMinutes: Int, deadline: Long?, priority: String) = mutate {
        store.saveLocal("goals", id ?: newId("goals"), jsonObjectOf("title" to title.trim().take(300),
            "category" to (category.takeIf { it in GOAL_CATEGORIES } ?: "study"), "weekly_minutes" to weeklyMinutes.coerceIn(0, 7 * 24 * 60),
            "deadline" to deadline, "priority" to (priority.takeIf { it in PRIORITIES } ?: "medium"), "active" to true))
    }

    /**
     * Takes a free-time suggestion: a task for the goal (category = the goal's, so learning sees it) and a confirmed
     * session at the suggested time. Saved on this phone, synced later.
     */
    suspend fun acceptSuggestion(title: String, category: String, start: Long, end: Long) = mutate {
        store.daoTransaction {
            val taskId = newId("tasks")
            val minutes = ((end - start) / 60_000).toInt().coerceIn(5, 24 * 60)
            store.saveLocal("tasks", taskId, jsonObjectOf("title" to title.trim().take(500), "priority" to "medium", "deadline" to end,
                "estimated_minutes" to minutes, "status" to "todo", "category" to category, "source" to "launcher", "description" to ""))
            store.saveLocal("plan_blocks", newId("plan_blocks"), jsonObjectOf("task_id" to taskId, "start_at" to start, "end_at" to end,
                "status" to "confirmed", "locked" to false, "reason" to "Free-time suggestion"))
        }
    }

    /** True while this phone holds changes the server has not acknowledged (Today is then counted here, not there). */
    suspend fun hasPendingChanges(): Boolean = withContext(io) { store.pendingCount() > 0 }

    /**
     * Goals with this week's done minutes, and free-time suggestions for [dayMs], computed by planner.js on this phone
     * (`goalProgress`-like counting by subject, then `suggestFreeTime`). Works offline; nothing is saved.
     */
    suspend fun goalPlan(dayMs: Long, free: JsonArray): Pair<List<JsonObject>, List<JsonObject>> = withPlanner(emptyList<JsonObject>() to emptyList()) {
        val zone = java.time.ZoneId.systemDefault()
        val weekStart = java.time.Instant.ofEpochMilli(dayMs).atZone(zone).toLocalDate().with(java.time.DayOfWeek.MONDAY).atStartOfDay(zone).toInstant().toEpochMilli()
        val tasks = liveRows("tasks").associateBy { it.str("id") ?: "" }
        val blocks = liveRows("plan_blocks").filter { (it.long("start_at") ?: 0) >= weekStart && it.str("status") == "done" }
        val goals = liveRows("goals").filter { it["active"]?.let { a -> (a as? kotlinx.serialization.json.JsonPrimitive)?.content != "false" && (a as? kotlinx.serialization.json.JsonPrimitive)?.content != "0" } ?: true }
        val withDone = goals.map { g ->
            val key = planner.callJson("subjectKey", g.str("title") ?: "").trim('"')
            val done = blocks.sumOf { b ->
                val title = tasks[b.str("task_id")]?.str("title") ?: b.str("title") ?: ""
                if (key.isNotEmpty() && planner.callJson("subjectKey", title).trim('"') == key) (((b.long("actual_end") ?: b.long("end_at") ?: 0) - (b.long("actual_start") ?: b.long("start_at") ?: 0)) / 60_000).coerceAtLeast(0) else 0L
            }
            g.with("done_minutes" to done)
        }
        val suggestions = CahangirJson.parseToJsonElement(planner.callJson("suggestFreeTime",
            PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonArray.serializer(), free)),
            PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonArray.serializer(), JsonArray(withDone))),
            System.currentTimeMillis().toDouble())) as? JsonArray
        withDone to suggestions.orEmpty().mapNotNull { it as? JsonObject }
    }

    // ---- Sources inbox ----------------------------------------------------------------------------

    sealed interface SourceResult {
        data class Ok(val source: JsonObject) : SourceResult
        data class Listing(val sources: kotlinx.serialization.json.JsonArray) : SourceResult
        data object NeedsServer : SourceResult
        data class Problem(val message: String) : SourceResult
    }

    private inline fun sourceCall(block: (CahangirApi) -> SourceResult): SourceResult {
        val api = api() ?: return SourceResult.NeedsServer
        return try { block(api) } catch (e: ApiError) {
            if (e.authLost) onAuthLost(e is ApiError.Forbidden)
            when {
                e is ApiError.Rejected && e.code == 404 -> SourceResult.NeedsServer
                e is ApiError.Rejected -> SourceResult.Problem(e.detail.ifBlank { context.getString(R.string.command_failed) })
                e is ApiError.Network -> SourceResult.Problem(context.getString(R.string.chat_offline))
                else -> SourceResult.Problem(context.getString(R.string.command_failed))
            }
        }
    }

    suspend fun sources(): SourceResult = withContext(io) { sourceCall { SourceResult.Listing(it.sources()) } }
    suspend fun addTextSource(text: String): SourceResult = withContext(io) { sourceCall { SourceResult.Ok(it.addTextSource(text, "")) } }
    suspend fun addFileSource(uri: android.net.Uri, purpose: String): SourceResult = withContext(io) {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                    if (buf.size() > MAX_UPLOAD) return@withContext SourceResult.Problem(context.getString(R.string.sources_too_large))
                }
                buf.toByteArray()
            }
        } catch (e: Exception) { null } ?: return@withContext SourceResult.Problem(context.getString(R.string.sources_unreadable))
        val name = uri.lastPathSegment?.substringAfterLast('/')?.take(120) ?: "file"
        sourceCall { SourceResult.Ok(it.addFileSource(name, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), purpose)) }
    }
    suspend fun confirmSource(id: String, items: kotlinx.serialization.json.JsonArray): SourceResult = withContext(io) {
        sourceCall { api -> SourceResult.Ok(api.confirmSource(id, items)).also { scope.launch { syncNow() } } }
    }
    /** Saves the kept timetable lessons as a new timetable version on the server (the previous one stays, inactive). */
    suspend fun confirmTimetable(sourceId: String, title: String, lessons: kotlinx.serialization.json.JsonArray, start: String, end: String?): SourceResult =
        withContext(io) { sourceCall { api -> SourceResult.Ok(api.confirmTimetable(title, lessons, start, end, sourceId)).also { scope.launch { syncNow() } } } }

    suspend fun rejectSource(id: String): SourceResult = withContext(io) { sourceCall { it.rejectSource(id); SourceResult.Ok(JsonObject(emptyMap())) } }

    /** Rows for the alarm engine (receivers run this off the main thread). */
    fun reminderRows(): List<StoredRow> = dao.list("reminders").filter { !it.data.flag("deleted") }

    fun isAuthLost(): Boolean = store.cursor == AUTH_LOST_MARK

    companion object {
        private const val TAG = "CahangirRepo"
        private const val META_LAST_SYNC = "last_sync_at"
        private const val META_ATTEMPT = "sync_attempt"
        /** Cursor value marking "this device was removed": alarms stay off until it is paired again. */
        const val AUTH_LOST_MARK = -1L
        const val FOREGROUND_STALE_MS = 30 * 60_000L
        private const val META_LAST_PLAN = "plan_last_confirmed_at"
        private const val META_WAKING = "planning_waking"
        private const val META_TIMETABLE_HISTORY = "timetable_history"
        private val LOST_SCHWA = Regex("""(^|\s)[7?]\p{Ll}{2,}""")
        private const val META_AZ_REPAIR = "az_text_repair_v1"
        private const val META_WEEK_UNDO = "week_clear_undo"
        private const val META_WEEK_CLEARED = "week_cleared"
        private const val WEEK_MS = 7 * 86_400_000L
        private const val WEEKLY = "{\"type\":\"weekly\"}"
        private const val TIMETABLE_HISTORY = 5
        private val PRIORITIES = setOf("low", "medium", "high", "urgent")
        const val IMPORT_SOURCE = "import"
        /** Events that are information only and never take time. */
        private val NON_BLOCKING = setOf("FREE", "ALL_DAY_INFO")
        val GOAL_CATEGORIES = listOf("study", "cyber", "sport", "growth", "work", "health", "general")
        const val PLANNER_IDLE_MS = 60_000L
        /** Same limit as the server's Sources inbox. */
        const val MAX_UPLOAD = 10 * 1024 * 1024
    }
}
