package com.cahangir.launcher.feature.cahangir

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.cahangir.launcher.AppContainer
import com.cahangir.launcher.core.cahangir.ApprovalProblem
import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.cahangir.OwnerProblem
import com.cahangir.launcher.core.cahangir.PairingApproval
import com.cahangir.launcher.core.cahangir.PairingPayload
import com.cahangir.launcher.core.cahangir.PairingRef
import com.cahangir.launcher.core.cahangir.Proposals
import com.cahangir.launcher.data.cahangir.CahangirRepository
import com.cahangir.launcher.data.cahangir.CahangirRepository.ChatOutcome
import com.cahangir.launcher.data.cahangir.CahangirRepository.PairResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.cahangir.launcher.core.cahangir.AlarmSettings
import com.cahangir.launcher.core.cahangir.ReminderStyle

/** One chat message shown in the panel. Kept in memory only (never written to disk), at most [MAX_CHAT] messages. */
data class ChatMessage(val fromUser: Boolean, val text: String)

data class ChatUi(val messages: List<ChatMessage> = emptyList(), val sending: Boolean = false, val problem: ChatOutcome? = null)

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

    // Timetable: a photo is read on the device into a draft the user checks (choices, unclear letters) before saving.
    private val _timetable = MutableStateFlow(TimetableUi())
    val timetable: StateFlow<TimetableUi> = _timetable.asStateFlow()
    fun refreshTimetable() = viewModelScope.launch { _timetable.update { it.copy(lessons = repo.timetable(), history = repo.timetableHistory()) } }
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
        val now = System.currentTimeMillis()
        _plan.update { it.copy(today = repo.agenda(now), week = repo.week(now), plannedTasks = repo.plannedTaskIds(now)) }
    }
    fun proposePlan() {
        if (_plan.value.working) return
        _plan.update { it.copy(working = true) }
        viewModelScope.launch {
            val p = repo.proposePlan()
            if (p != null && p.isEmpty) repo.markPlanCurrent()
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
        viewModelScope.launch { repo.applyPlan(p); refreshAgenda() }
    }
    fun discardPreview() = _plan.update { it.copy(preview = null, failed = false) }
    fun undoPlan() = viewModelScope.launch { repo.undoLastPlan(); refreshAgenda() }
    fun sessionOnTime(id: String) = viewModelScope.launch { repo.completeSessionOnTime(id); refreshAgenda() }
    fun sessionLocked(id: String, locked: Boolean) = viewModelScope.launch { repo.setSessionLocked(id, locked); refreshAgenda() }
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
    fun unpair(wipe: Boolean) = viewModelScope.launch { repo.unpair(wipe); _devices.value = null; _chat.value = ChatUi(); closeApproval() }
    fun rotateToken(done: (Boolean) -> Unit) = viewModelScope.launch { done(repo.rotateToken()) }
    fun syncNow() = viewModelScope.launch { repo.syncNow() }
    fun loadDevices() = viewModelScope.launch { _devices.value = repo.devices() }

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
    )

    private val _approval = MutableStateFlow(ApprovalUi())
    val approval: StateFlow<ApprovalUi> = _approval.asStateFlow()

    fun openApproval() { _approval.value = ApprovalUi(active = true) }
    fun closeApproval() { _approval.value = ApprovalUi() }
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
                null -> { _approval.update { it.copy(busy = false, signIn = false, mfa = false) }; inspect() }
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

    // Chat (only what the user types here is sent, only when they press Send)
    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || _chat.value.sending) return
        val withUser = (_chat.value.messages + ChatMessage(true, t)).takeLast(MAX_CHAT)
        _chat.value = ChatUi(withUser, sending = true)
        viewModelScope.launch {
            val outcome = repo.chat(withUser.map { (if (it.fromUser) "user" else "assistant") to it.text })
            _chat.update { ui ->
                if (outcome is ChatOutcome.Reply) ChatUi((ui.messages + ChatMessage(false, outcome.text)).takeLast(MAX_CHAT))
                else ui.copy(sending = false, problem = outcome)
            }
        }
    }

    fun clearChat() { _chat.value = ChatUi() }

    companion object {
        const val MAX_CHAT = 30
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
) {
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
