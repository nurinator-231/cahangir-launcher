package com.cahangir.launcher.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.cahangir.launcher.AppContainer
import com.cahangir.launcher.R
import com.cahangir.launcher.assistant.AssistantClient
import com.cahangir.launcher.assistant.AssistantReply
import com.cahangir.launcher.core.config.ConfigEditSession
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.apps.AppRepository
import com.cahangir.launcher.data.apps.DefaultAppResolver
import com.cahangir.launcher.data.config.ConfigRepository
import com.cahangir.launcher.data.prefs.LauncherPreferences
import com.cahangir.launcher.feature.editor.EditorSection
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { Home, Drawer, Focus }

data class UiMessage(@StringRes val text: Int, val arg: String? = null)

/** Home Editor state. [session.draft] is what the home screen renders while editing. */
data class EditorUi(
    val session: ConfigEditSession,
    val section: EditorSection,
    val confirmDiscard: Boolean = false,
)

class LauncherViewModel(
    private val appRepository: AppRepository,
    private val configRepository: ConfigRepository,
    private val preferences: LauncherPreferences,
    private val defaultApps: DefaultAppResolver,
    private val assistant: AssistantClient,
    val wallpaperPrimary: StateFlow<Int?>,
) : ViewModel() {

    val apps: StateFlow<List<AppEntry>> = appRepository.apps
    val appsLoaded: StateFlow<Boolean> = appRepository.loaded

    /** Persisted configuration (null until the first load completes, a few ms). */
    val savedConfig: StateFlow<LauncherConfig?> =
        configRepository.config.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val focus: StateFlow<FocusState> =
        preferences.focus.stateIn(viewModelScope, SharingStarted.Eagerly, FocusState())

    private val _editor = MutableStateFlow<EditorUi?>(null)
    val editor: StateFlow<EditorUi?> = _editor.asStateFlow()

    /** What the UI renders: the editor draft while editing (live preview), else the saved config. */
    val config: StateFlow<LauncherConfig?> =
        combine(savedConfig, _editor) { saved, editor -> editor?.session?.draft ?: saved }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val dockApps: StateFlow<List<AppEntry>> =
        combine(apps, config.filterNotNull()) { apps, c ->
            val byKey = apps.associateBy { it.key }
            c.dock.visibleApps(byKey.keys).mapNotNull { byKey[it] }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val backStack = MutableStateFlow(listOf(Screen.Home))
    val screen: StateFlow<Screen> = backStack.map { it.last() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Screen.Home)

    private val _assistantOpen = MutableStateFlow(false)
    val assistantOpen: StateFlow<Boolean> = _assistantOpen.asStateFlow()

    private val _assistantReply = MutableStateFlow<Int?>(null)
    val assistantReply: StateFlow<Int?> = _assistantReply.asStateFlow()

    private val _pendingLaunch = MutableStateFlow<AppEntry?>(null)
    val pendingLaunch: StateFlow<AppEntry?> = _pendingLaunch.asStateFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    init {
        appRepository.start()
        // First run: suggest a dock from the user's default apps, exactly once.
        viewModelScope.launch {
            val c = savedConfig.filterNotNull().first()
            if (c.dock.initialized) return@launch
            appsLoaded.first { it }
            configRepository.update {
                if (it.dock.initialized) it
                else it.copy(dock = it.dock.copy(apps = defaultApps.suggestDock(apps.value, it.dock.maxApps), initialized = true))
            }
        }
    }

    // --- Navigation ---------------------------------------------------------

    fun navigate(target: Screen) {
        if (backStack.value.last() != target) backStack.value = backStack.value + target
        _assistantOpen.value = false
    }

    fun back() {
        val editorUi = _editor.value
        when {
            _assistantOpen.value -> _assistantOpen.value = false
            backStack.value.size > 1 -> backStack.value = backStack.value.dropLast(1)
            editorUi != null -> cancelEditor()
            else -> Unit // Home is the root: never finish the launcher.
        }
    }

    /** System Home action: close overlays. An open editor is kept so unsaved work is never lost silently. */
    fun goHome() {
        backStack.value = listOf(Screen.Home)
        _assistantOpen.value = false
        _pendingLaunch.value = null
    }

    // --- Apps ---------------------------------------------------------------

    fun requestLaunch(entry: AppEntry) {
        if (_editor.value != null) return // never launch while editing
        if (focus.value.shouldConfirmLaunch(entry.key.packageName, System.currentTimeMillis())) {
            _pendingLaunch.value = entry
        } else {
            launchNow(entry)
        }
    }

    fun confirmPendingLaunch() {
        _pendingLaunch.value?.let(::launchNow)
        _pendingLaunch.value = null
    }

    fun dismissPendingLaunch() {
        _pendingLaunch.value = null
    }

    private fun launchNow(entry: AppEntry) {
        if (!appRepository.launch(entry)) _messages.tryEmit(UiMessage(R.string.message_app_unavailable, entry.label))
    }

    fun openAppInfo(entry: AppEntry) {
        if (!appRepository.openAppInfo(entry)) _messages.tryEmit(UiMessage(R.string.message_app_unavailable, entry.label))
    }

    // --- Dock (quick actions from app menus; applied directly, not via the editor) ----------

    fun addToDock(entry: AppEntry) {
        val c = savedConfig.value ?: return
        val installed = apps.value.mapTo(HashSet()) { it.key }
        when (val result = c.dock.add(entry.key, installed)) {
            is DockConfig.AddResult.Added -> viewModelScope.launch {
                configRepository.update { cfg ->
                    (cfg.dock.add(entry.key, installed) as? DockConfig.AddResult.Added)?.let { cfg.copy(dock = it.dock) } ?: cfg
                }
            }
            DockConfig.AddResult.Full -> _messages.tryEmit(UiMessage(R.string.message_dock_full))
            DockConfig.AddResult.AlreadyInDock -> Unit
        }
    }

    fun removeFromDock(key: AppKey) {
        viewModelScope.launch { configRepository.update { it.copy(dock = it.dock.remove(key)) } }
    }

    // --- Home Editor --------------------------------------------------------

    fun openEditor(section: EditorSection = EditorSection.CLOCK) {
        val c = savedConfig.value ?: return
        backStack.value = listOf(Screen.Home)
        _assistantOpen.value = false
        if (_editor.value == null) _editor.value = EditorUi(ConfigEditSession.start(c), section)
    }

    fun selectEditorSection(section: EditorSection) {
        _editor.update { it?.copy(section = section) }
    }

    fun editDraft(coalesceKey: String?, transform: (LauncherConfig) -> LauncherConfig) {
        _editor.update { it?.copy(session = it.session.edit(coalesceKey, transform)) }
    }

    fun undoEdit() = _editor.update { it?.copy(session = it.session.undo()) }

    fun redoEdit() = _editor.update { it?.copy(session = it.session.redo()) }

    fun saveEditor() {
        val ui = _editor.value ?: return
        viewModelScope.launch {
            configRepository.replace(ui.session.draft)
            _editor.value = null
        }
    }

    /** Cancel: closes immediately when nothing changed, otherwise asks first. */
    fun cancelEditor() {
        val ui = _editor.value ?: return
        if (ui.session.isDirty) _editor.value = ui.copy(confirmDiscard = true) else _editor.value = null
    }

    fun confirmDiscard() {
        _editor.value = null
    }

    fun keepEditing() {
        _editor.update { it?.copy(confirmDiscard = false) }
    }

    // --- Focus --------------------------------------------------------------

    fun startFocus(minutes: Int) {
        viewModelScope.launch { preferences.setFocusUntil(System.currentTimeMillis() + minutes * 60_000L) }
    }

    fun stopFocus() {
        viewModelScope.launch { preferences.setFocusUntil(0L) }
    }

    fun toggleDistracting(packageName: String) {
        viewModelScope.launch { preferences.toggleDistracting(packageName) }
    }

    // --- Assistant ----------------------------------------------------------

    fun openAssistant() {
        if (_editor.value != null) return
        _assistantReply.value = null
        _assistantOpen.value = true
    }

    fun closeAssistant() {
        _assistantOpen.value = false
    }

    fun askAssistant(prompt: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            _assistantReply.value = when (assistant.ask(prompt)) {
                is AssistantReply.Answer -> R.string.assistant_reply_received
                AssistantReply.NotConnected -> R.string.assistant_not_connected_reply
            }
        }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                LauncherViewModel(
                    container.appRepository,
                    container.configRepository,
                    container.preferences,
                    container.defaultApps,
                    container.assistant,
                    container.wallpaperPalette.primaryColor,
                )
            }
        }
    }
}
