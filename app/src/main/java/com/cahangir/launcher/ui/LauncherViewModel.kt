package com.cahangir.launcher.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.cahangir.launcher.AppContainer
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.ConfigEditSession
import com.cahangir.launcher.core.config.HomeGrid
import com.cahangir.launcher.core.config.HomeWidget
import com.cahangir.launcher.core.config.ModuleType
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.AppSort
import com.cahangir.launcher.core.config.ListEdit
import com.cahangir.launcher.core.config.AppsScreenConfig
import com.cahangir.launcher.core.model.AppGrid
import com.cahangir.launcher.core.model.HomeFolders
import com.cahangir.launcher.feature.apps.FolderPrompt
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.config.IconMoves
import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.core.cahangir.DayModes
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.HomeGlance
import com.cahangir.launcher.core.config.IconZone
import com.cahangir.launcher.core.config.LayoutBackup
import com.cahangir.launcher.core.model.BackOrder
import com.cahangir.launcher.core.model.BackStep
import com.cahangir.launcher.core.model.CahangirDestination
import com.cahangir.launcher.core.model.CahangirEntry
import com.cahangir.launcher.core.model.HubStack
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

enum class Screen { Home, Apps }

/** Sheets over home: the Tools hub and the Settings category page. */
/**
 * Hub pages over home. [Cahangir] is the C-logo menu; [CahangirInfo] is an entry's explanation page;
 * [Tasks], [Devices], [Status] and [Memory] are the Cahangir pages (their data: CahangirViewModel).
 */
enum class Hub { None, Tools, Settings, Widgets, Workspace, Cahangir, CahangirInfo, Tasks, Devices, Status, Memory, Plan, Alarms, Timetable, Flight, WakeVoice, Focus, Chat }

/**
 * The Cahangir pages that open in windows of their own (CahangirPagesActivity), one card each in Recents, and reopen
 * where they were left. Asked 2026-12-26: everything of Cahangir's except the main menu, Tools, Widgets and the app
 * panel. Settings and the theme editor stay on home too: they change home while you look at it.
 */
val AWAY_PAGES = setOf(Hub.Workspace, Hub.Tasks, Hub.Plan, Hub.Timetable, Hub.Alarms, Hub.Devices, Hub.Status, Hub.Memory, Hub.Flight, Hub.WakeVoice,
    Hub.Focus, Hub.Chat)
val Hub.opensAway: Boolean get() = this in AWAY_PAGES

data class UiMessage(@StringRes val text: Int, val arg: String? = null)

/** Today's plan at this minute, as the home screen last saw it ([glance] null = no plan loaded). */
data class DayNow(val glance: HomeGlance?, val nowMillis: Long) {
    val nowMin: Int get() = minuteOfDay(nowMillis)
}

/** An app waiting behind the mindful pause (or Focus's question) before it opens. */
data class PendingLaunch(val entry: AppEntry, val pause: DayModes.Pause)

internal fun minuteOfDay(millis: Long): Int =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

/** Local midnight that ends the day of [millis]. */
internal fun endOfDay(millis: Long): Long {
    val zone = java.time.ZoneId.systemDefault()
    return java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

/** [minute] (from midnight) of the day of [millis], as epoch millis. */
internal fun atMinute(millis: Long, minute: Int): Long {
    val zone = java.time.ZoneId.systemDefault()
    return java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant().toEpochMilli()
}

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
    val wallpaperPrimary: StateFlow<Int?>,
    val wallpaperDarkText: StateFlow<Boolean?>,
    private val widgetHost: () -> com.cahangir.launcher.data.widgets.WidgetHost,
    private val usageStore: () -> com.cahangir.launcher.data.apps.UsageStore = { error("no usage store") },
    private val swipeStore: () -> com.cahangir.launcher.data.apps.SwipeShortcuts = { error("no swipe store") },
    private val guard: com.cahangir.launcher.data.guard.GuardStore? = null,
) : ViewModel() {
    /** Created on first use (not at launcher start). */
    val widgets: com.cahangir.launcher.data.widgets.WidgetHost get() = widgetHost()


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

    /**
     * Every installed app plus the All apps folders that can sit on home (as a stand-in entry named like the folder;
     * see [HomeFolders]). Empty folders are left out, so they stop showing on the panel and dock.
     */
    private fun homeEntries(apps: List<AppEntry>, c: LauncherConfig): Map<AppKey, AppEntry> {
        val byKey = apps.associateByTo(HashMap()) { it.key }
        val folders = c.applications.folders
        if (folders.isEmpty()) return byKey
        val user = android.os.Process.myUserHandle()
        folders.forEach { f ->
            if (f.apps.any { it in byKey }) HomeFolders.key(f.id).let { k -> byKey[k] = AppEntry(k, f.name, user) }
        }
        return byKey
    }

    /** The installed apps of each All apps folder (id → apps, in folder order), for folders shown on home. */
    val homeFolders: StateFlow<Map<String, List<AppEntry>>> =
        combine(apps, config.filterNotNull()) { apps, c ->
            val byKey = apps.associateBy { it.key }
            c.applications.folders.mapNotNull { f -> f.apps.mapNotNull { byKey[it] }.takeIf { it.isNotEmpty() }?.let { f.id to it } }.toMap()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val dockApps: StateFlow<List<AppEntry>> =
        combine(apps, config.filterNotNull()) { apps, c ->
            val byKey = homeEntries(apps, c)
            c.dock.visibleApps(byKey.keys).mapNotNull { byKey[it] }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _day = MutableStateFlow(DayNow(null, System.currentTimeMillis()))
    /** Today's plan now (pushed by the home screen every minute while it shows). */
    val day: StateFlow<DayNow> = _day.asStateFlow()

    /** Learned launches, read on a worker thread the first time (never on the launcher's first frame). */
    private val usage = MutableStateFlow(com.cahangir.launcher.core.model.AppUsage())
    @Volatile private var usageReady = false

    private val _swipeShortcuts = MutableStateFlow<Map<String, String>>(emptyMap())
    /** App id → the shortcut a swipe up on its icon opens. */
    val swipeShortcuts: StateFlow<Map<String, String>> = _swipeShortcuts.asStateFlow()

    // Below what it fills: these start on a worker thread at once and could otherwise run before the field exists (crash at start).
    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { usageStore() }.getOrNull()?.let { store ->
                usageReady = true
                store.usage.collect { usage.value = it }
            }
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { swipeStore() }.getOrNull()?.map?.collect { _swipeShortcuts.value = it }
        }
    }

    /** What a swipe up on this app's icon does now (null = nothing; the swipe opens All apps). */
    fun swipeActionOf(entry: AppEntry): com.cahangir.launcher.core.model.SwipeAction? =
        com.cahangir.launcher.core.model.SwipeAction.decode(_swipeShortcuts.value[com.cahangir.launcher.core.model.AppUsage.idOf(entry.key)])

    /** Sets what a swipe up on this app's icon does; null goes back to normal. */
    fun setSwipeAction(entry: AppEntry, action: com.cahangir.launcher.core.model.SwipeAction?) {
        val value = action?.let(com.cahangir.launcher.core.model.SwipeAction::encode)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { swipeStore().setRaw(entry.key, value) }
        }
        _messages.tryEmit(UiMessage(if (action == null) R.string.swipe_cleared else R.string.swipe_set_any, entry.label))
    }

    /** The menu's arrow beside a shortcut: makes it the swipe action, or clears it when it already is. */
    fun toggleSwipeShortcut(entry: AppEntry, info: android.content.pm.ShortcutInfo) {
        val now = swipeActionOf(entry)
        setSwipeAction(entry, if (now == com.cahangir.launcher.core.model.SwipeAction.Shortcut(info.id)) null else com.cahangir.launcher.core.model.SwipeAction.Shortcut(info.id))
    }

    /** Called off the main thread by "Swipe up opens…": this app's shortcuts, pinned ones included. */
    fun swipeChoices(entry: AppEntry): List<android.content.pm.ShortcutInfo> = appRepository.swipeShortcuts(entry)

    fun hasWhatsApp(): String? = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull(appRepository::isInstalled)

    /** A swipe up on the icon: does the chosen action. */
    fun openSwipeShortcut(entry: AppEntry) {
        if (_editor.value != null) return
        val action = swipeActionOf(entry) ?: return
        val unavailable = { _messages.tryEmit(UiMessage(R.string.message_shortcut_unavailable)) }
        when (action) {
            is com.cahangir.launcher.core.model.SwipeAction.Shortcut -> viewModelScope.launch {
                val info = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { appRepository.swipeShortcuts(entry).firstOrNull { it.id == action.id } }
                if (info == null || !appRepository.startShortcut(info)) unavailable()
            }
            is com.cahangir.launcher.core.model.SwipeAction.OpenApp -> {
                val target = apps.value.firstOrNull { com.cahangir.launcher.core.model.AppUsage.idOf(it.key) == action.appId }
                if (target == null) _messages.tryEmit(UiMessage(R.string.message_app_unavailable, action.label)) else requestLaunch(target)
            }
            is com.cahangir.launcher.core.model.SwipeAction.Contact -> {
                val intent = when (action.how) {
                    com.cahangir.launcher.core.model.SwipeAction.How.CALL -> android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", action.number, null))
                    com.cahangir.launcher.core.model.SwipeAction.How.SMS -> android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", action.number, null))
                    com.cahangir.launcher.core.model.SwipeAction.How.WHATSAPP -> {
                        val digits = com.cahangir.launcher.core.model.SwipeAction.whatsappDigits(action.number)
                        if (digits == null) null
                        else android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://api.whatsapp.com/send?phone=$digits"))
                            .apply { hasWhatsApp()?.let { setPackage(it) } }
                    }
                }
                if (intent == null || !appRepository.startIntent(intent)) unavailable()
            }
            is com.cahangir.launcher.core.model.SwipeAction.Link -> {
                val url = com.cahangir.launcher.core.model.SwipeAction.normalizeUrl(action.url)
                if (url == null || !appRepository.startIntent(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))) unavailable()
            }
        }
    }

    /**
     * Smart dock slot: the app usually opened at this part of the week that is not already in the dock. Null when the
     * slot is off, the dock is full, or nothing stands out yet (it learns from the first few days of use).
     */
    val dockSuggestion: StateFlow<AppEntry?> =
        combine(dockApps, config.filterNotNull(), _day, usage, _editor) { dock, c, d, u, e ->
            if (e != null || !c.dock.smartSlot || !c.dock.visible || dock.size >= c.dock.maxApps) return@combine null
            val installed = apps.value.associateBy { it.key }
            val slot = usageSlot(d.nowMillis)
            u.suggest(slot, dock.map { it.key }.toSet(), installed.keys)?.let { installed[it] }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun usageSlot(nowMillis: Long): Int {
        val t = java.time.Instant.ofEpochMilli(nowMillis).atZone(java.time.ZoneId.systemDefault())
        return com.cahangir.launcher.core.model.AppUsage.slotOf(t.dayOfWeek.value, t.hour * 60 + t.minute)
    }

    fun updateDay(glance: HomeGlance?, nowMillis: Long) { _day.value = DayNow(glance, nowMillis) }

    /** A day mode chosen by hand on the mode chip, until it runs out. */
    val modeOverride: StateFlow<DayModes.Override?> =
        preferences.modeOverride.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The day mode on now (null = the usual panel). The editor always shows and edits the usual panel. */
    val activeMode: StateFlow<DayMode?> =
        combine(config.filterNotNull(), _day, modeOverride, _editor) { c, d, o, e ->
            if (e != null) null else DayModes.resolve(c.modes, d.nowMin, d.glance?.current, o, d.nowMillis)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val panelApps: StateFlow<List<AppEntry>> =
        combine(apps, config.filterNotNull(), activeMode) { apps, c, mode ->
            val byKey = homeEntries(apps, c)
            panelFor(c, mode).visibleApps(byKey.keys).mapNotNull { byKey[it] }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The panel as [mode] shows it: its own apps (when it has its own set), every other setting from the panel. */
    private fun panelFor(c: LauncherConfig, mode: DayMode?) = c.appsPanel.copy(apps = DayModes.panelApps(c, mode))

    /** Where each app is (dock, panel, hidden, distracting), for long-press menus. */
    val membership: StateFlow<AppMembership> =
        combine(config.filterNotNull(), preferences.focus, apps, activeMode) { c, f, all, mode ->
            AppMembership(
                games = all.asSequence().filter { c.applications.isGame(it.key, it.category) }.mapTo(HashSet()) { it.key },
                dock = c.dock.apps.toSet(),
                panel = DayModes.panelApps(c, mode).toSet(),
                hidden = c.applications.hiddenApps.toSet(),
                distracting = f.distractingPackages,
                folderOf = c.applications.folders.flatMap { folder -> folder.apps.map { it to folder.name } }.toMap(),
                hasFolders = c.applications.folders.isNotEmpty(),
                desktop = c.home.desktop.mapNotNullTo(HashSet()) { it.app },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AppMembership())

    private val _arranging = MutableStateFlow(false)
    /** All apps is in arrange mode (tap an item, then tap where it goes). */
    val arranging: StateFlow<Boolean> = _arranging.asStateFlow()

    private val _folderPrompt = MutableStateFlow<FolderPrompt?>(null)
    val folderPrompt: StateFlow<FolderPrompt?> = _folderPrompt.asStateFlow()

    private val backStack = MutableStateFlow(listOf(Screen.Home))
    val screen: StateFlow<Screen> = backStack.map { it.last() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Screen.Home)


    private val _pendingLaunch = MutableStateFlow<PendingLaunch?>(null)
    val pendingLaunch: StateFlow<PendingLaunch?> = _pendingLaunch.asStateFlow()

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
        // First run: suggest panel apps from the user's own default apps (calendar, maps, ...), exactly once.
        viewModelScope.launch {
            val c = savedConfig.filterNotNull().first()
            if (c.appsPanel.initialized) return@launch
            appsLoaded.first { it }
            configRepository.update {
                if (it.appsPanel.initialized) it
                else it.copy(
                    appsPanel = it.appsPanel.copy(
                        apps = defaultApps.suggestPanel(apps.value, exclude = it.dock.apps.toSet(), max = it.appsPanel.appSlots),
                        initialized = true,
                    ),
                )
            }
        }
    }

    // --- Navigation ---------------------------------------------------------

    fun navigate(target: Screen) {
        if (target != Screen.Apps) _arranging.value = false
        if (backStack.value.last() != target) backStack.value = backStack.value + target
        _voiceOpen.value = false
    }

    // --- Tools and Settings hubs ----------------------------------------------------------------

    /** Hub pages over home, bottom to top (see [HubStack]): Back pops the top page. */
    private val _hubStack = MutableStateFlow<List<Hub>>(emptyList())
    /** The whole stack, for the predictive Back gesture (enabled while any hub page is open). */
    val hubStack: StateFlow<List<Hub>> = _hubStack.asStateFlow()
    /** The visible hub page: Tools sheet, Settings page, Cahangir menu or an explanation page. */
    val hub: StateFlow<Hub> = _hubStack.map { it.lastOrNull() ?: Hub.None }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Hub.None)

    private val _cahangirInfo = MutableStateFlow<CahangirEntry?>(null)
    /** The menu entry whose explanation page is open. */
    val cahangirInfo: StateFlow<CahangirEntry?> = _cahangirInfo.asStateFlow()

    fun openTools() {
        if (_editor.value != null) return
        _voiceOpen.value = false
        _hubStack.value = HubStack.openRoot(Hub.Tools)
    }

    fun openSettings() {
        if (_editor.value != null) return
        _hubStack.value = HubStack.push(_hubStack.value, Hub.Settings)
    }

    /** The C logo of the assistant capsule: opens the Cahangir menu (Chat, Voice, Calendar, Flight Mode, …). */
    fun openCahangirMenu() {
        if (_editor.value != null) return
        _voiceOpen.value = false
        _hubStack.value = HubStack.openRoot(Hub.Cahangir)
    }

    /** Calendar (the Workspace page): today, plan, tasks and reminders, timetable, alarms and goals. */
    fun openCalendar() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Workspace) }

    fun openTasks() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Tasks) }
    fun openDevices() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Devices) }

    /** Any page that opens in its own window ([AWAY_PAGES]). */
    fun openPage(page: Hub) { _hubStack.value = HubStack.push(_hubStack.value, page) }

    /** A Cahangir menu row or quick action. Chat and voice replace the menu; Settings and info pages stack on it. */
    fun openCahangirDestination(destination: CahangirDestination) {
        when (destination) {
            CahangirDestination.TextChat -> { closeHub(); openAssistant() }
            CahangirDestination.Voice -> { closeHub(); openVoice() }
            CahangirDestination.Calendar -> openCalendar()
            CahangirDestination.Settings -> openSettings()
            CahangirDestination.Tasks -> _hubStack.value = HubStack.push(_hubStack.value, Hub.Tasks)
            CahangirDestination.Devices -> _hubStack.value = HubStack.push(_hubStack.value, Hub.Devices)
            CahangirDestination.Status -> _hubStack.value = HubStack.push(_hubStack.value, Hub.Status)
            CahangirDestination.Memory -> _hubStack.value = HubStack.push(_hubStack.value, Hub.Memory)
            CahangirDestination.Flight -> _hubStack.value = HubStack.push(_hubStack.value, Hub.Flight)
            CahangirDestination.WakeVoice -> _hubStack.value = HubStack.push(_hubStack.value, Hub.WakeVoice)
            is CahangirDestination.Info -> {
                _cahangirInfo.value = destination.entry
                _hubStack.value = HubStack.push(_hubStack.value, Hub.CahangirInfo)
            }
        }
    }

    fun closeHub() { _hubStack.value = emptyList() }

    /**
     * A Cahangir page was opened on home: the pages from the first of them on move to their own task, and home closes its
     * sheets and pages (it is what shows when the user goes back from the pages).
     */
    /** Back from another app: the home sheets and pages that were open (never the Cahangir pages, which have their own task). */
    fun restoreHubs(stack: List<Hub>) {
        if (_editor.value != null) return
        _hubStack.value = stack.filter { it != Hub.None && !it.opensAway }
    }

    fun handOffPages(): List<Hub> {
        val stack = _hubStack.value
        val from = stack.indexOfFirst { it.opensAway }
        if (from < 0) return emptyList()
        _hubStack.value = emptyList()
        return stack.drop(from).filter { it.opensAway }
    }

    // --- Widgets (Tools → Widgets) -------------------------------------------

    /** A step of adding a widget that needs the Activity: the system bind dialog, then the widget's own setup. */
    sealed interface WidgetStep {
        data class Bind(val id: Int, val intent: android.content.Intent) : WidgetStep
        data class Configure(val id: Int) : WidgetStep
    }

    private val _widgetStep = MutableStateFlow<WidgetStep?>(null)
    val widgetStep: StateFlow<WidgetStep?> = _widgetStep.asStateFlow()
    private var pendingWidget: Pair<Int, String>? = null

    fun openWidgets() { widgetSpot = null; _hubStack.value = HubStack.push(_hubStack.value, Hub.Widgets) }

    /** Where the next widget goes: the home cell of the long press that opened New › Widget (null = first free space). */
    private var widgetSpot: com.cahangir.launcher.core.config.HomeSpot? = null

    /** New › Widget on the home: the widget list, and the picked widget lands at [at]. */
    fun openWidgetsAt(at: com.cahangir.launcher.core.config.HomeSpot?) {
        openWidgets()
        widgetSpot = at
    }

    /** New › Section on the home: a new, empty screen right after screen [afterPage] (saved at once). */
    fun insertHomeSection(afterPage: Int) {
        if (lockedNow(savedConfig.value)) return
        viewModelScope.launch {
            var added = false
            configRepository.update { c ->
                val next = HomeGrid.insertPage(c.home, afterPage)
                added = next.pages > c.home.pages
                c.copy(home = next)
            }
            _messages.tryEmit(UiMessage(if (added) R.string.message_section_added else R.string.message_sections_full))
        }
    }

    fun addWidget(info: android.appwidget.AppWidgetProviderInfo) {
        val w = widgets
        val id = w.allocate()
        pendingWidget = id to info.provider.flattenToString()
        if (w.bindIfAllowed(id, info)) afterBind(id, info)
        else _widgetStep.value = WidgetStep.Bind(id, w.bindIntent(id, info))
    }

    fun onWidgetBound(ok: Boolean) {
        val (id, _) = pendingWidget ?: return
        _widgetStep.value = null
        val info = widgets.info(id)
        if (!ok || info == null) cancelWidget() else afterBind(id, info)
    }

    private fun afterBind(id: Int, info: android.appwidget.AppWidgetProviderInfo) {
        if (widgets.needsConfiguration(info)) _widgetStep.value = WidgetStep.Configure(id) else commitWidget()
    }

    /** The widget's own setup screen closed ([ok] = the user finished it). */
    fun onWidgetConfigured(ok: Boolean) {
        _widgetStep.value = null
        if (ok) commitWidget() else cancelWidget()
    }

    private fun commitWidget() {
        val (id, provider) = pendingWidget ?: return
        pendingWidget = null
        val spot = widgetSpot
        widgetSpot = null
        val info = widgets.info(id)
        viewModelScope.launch {
            var placed = true
            configRepository.update { c ->
                if (c.home.widgets.size >= com.cahangir.launcher.core.config.HomeLayout.MAX_WIDGETS) return@update c
                // The widget's own size rules (in cells of this grid), then the first free space; a new home screen if none.
                val s = info?.let { widgets.spans(it, c.home.gridColumns, c.home.gridRows) }
                val w = com.cahangir.launcher.core.config.HomeWidget(id, provider,
                    minCols = s?.minCols ?: 0, minRows = s?.minRows ?: 0, maxCols = s?.maxCols ?: 0, maxRows = s?.maxRows ?: 0,
                    defCols = s?.defCols ?: 0, defRows = s?.defRows ?: 0)
                // New › Widget from a long press: the pressed cell, or the free space nearest to it.
                val at = spot?.let { sp ->
                    val ws = w.spec(c.home.gridColumns, c.home.gridRows)
                    HomeGrid.findFreeNear(c.home, null, ws.defCols, ws.defRows, sp.col, sp.gridRow(c.home.gridRows).coerceAtMost(c.home.totalRows - 1))
                        ?: HomeGrid.findFreeNear(c.home, null, ws.minCols, ws.minRows, sp.col, sp.gridRow(c.home.gridRows).coerceAtMost(c.home.totalRows - 1))
                }
                val placedW = if (at == null) w else w.copy(col = at.col, row = at.row, colSpan = at.colSpan, rowSpan = at.rowSpan)
                var home = HomeGrid.place(c.home.copy(widgets = c.home.widgets + placedW))
                while (home.widgets.first { it.id == id }.col < 0 && home.pages < HomeGrid.MAX_PAGES) home = HomeGrid.place(home.copy(pages = home.pages + 1))
                placed = home.widgets.first { it.id == id }.col >= 0
                c.copy(home = home)
            }
            _messages.tryEmit(UiMessage(if (placed) R.string.message_added_to_home else R.string.widgets_no_room))
        }
    }

    private fun cancelWidget() {
        pendingWidget?.let { widgets.delete(it.first) }
        pendingWidget = null
        _widgetStep.value = null
    }

    fun removeWidget(id: Int) {
        widgets.delete(id)
        viewModelScope.launch { configRepository.update { c -> c.copy(home = c.home.copy(widgets = c.home.widgets.filterNot { it.id == id })) } }
    }


    private val _appsInGames = MutableStateFlow(false)
    /** All apps should open on the Games view (Tools → Games). Reset when All apps closes. */
    val appsInGames: StateFlow<Boolean> = _appsInGames.asStateFlow()

    fun requestGames() { _appsInGames.value = true }

    private val _appsSearch = MutableStateFlow(false)
    /** All apps should open with its search field focused (a home gesture). Reset when All apps closes. */
    val appsSearch: StateFlow<Boolean> = _appsSearch.asStateFlow()

    fun requestSearch() { _appsSearch.value = true }

    fun clearSearchRequest() { _appsSearch.value = false }

    /** A short message (toast) from outside the view model, e.g. a home gesture that needs setup. */
    fun say(@StringRes text: Int) { _messages.tryEmit(UiMessage(text)) }

    /**
     * "Hey Cahangir, WhatsApp-ı aç" / "open Chrome": opens the named app at once, on the phone, through the same pause
     * rules as a tap. False when the words do not ask to open an installed app (they then go to the assistant).
     */
    fun openAppByWords(text: String): Boolean {
        val target = com.cahangir.launcher.core.voice.OpenAppCommand.match(
            text, apps.value.map { com.cahangir.launcher.core.voice.OpenAppCommand.Target(it, it.label) },
        ) ?: return false
        LaunchTrace.opening(card = false)
        requestLaunch(target.key)
        return true
    }

    /** Opens an app by its key (a home gesture), through the same pause rules as a tap. */
    fun launchKey(key: AppKey) {
        val entry = apps.value.firstOrNull { it.key == key }
        if (entry == null) _messages.tryEmit(UiMessage(R.string.gesture_app_missing)) else requestLaunch(entry)
    }

    /**
     * Tools / the widget picker → "Add to home": [type] goes to the first screen with room, or a new screen when every
     * screen is full (persisted directly). The message says which screen when it is not the first.
     */
    fun addModuleToHome(type: ModuleType) {
        val c = savedConfig.value ?: return
        val (next, page) = HomeGrid.addModule(c.home, type) ?: run {
            _messages.tryEmit(UiMessage(R.string.message_no_space))
            return
        }
        viewModelScope.launch { configRepository.update { it.copy(home = next) } }
        if (page == 0) _messages.tryEmit(UiMessage(R.string.message_added_to_home))
        else _messages.tryEmit(UiMessage(R.string.message_added_to_screen, (page + 1).toString()))
    }

    fun removeModuleFromHome(type: ModuleType) {
        viewModelScope.launch {
            configRepository.update { cfg ->
                val m = cfg.home.modules.firstOrNull { it.type == type.key } ?: return@update cfg
                cfg.copy(home = cfg.home.update(m.id) { it.copy(visible = false) })
            }
        }
    }

    private val _homeArrange = MutableStateFlow<String?>(null)
    /** The home item (grid id) being moved or resized in place after a long-press, or null. */
    val homeArrange: StateFlow<String?> = _homeArrange.asStateFlow()

    fun arrangeOnHome(gridId: String?) { _homeArrange.value = gridId }

    /** In-place arrange (outside the editor): saved at once, like Android's own home screen. */
    fun moveHomeItem(id: String, col: Int, row: Int) {
        viewModelScope.launch { configRepository.update { it.copy(home = HomeGrid.move(it.home, id, col, row)) } }
    }

    fun resizeHomeItem(id: String, colSpan: Int, rowSpan: Int) {
        viewModelScope.launch { configRepository.update { it.copy(home = HomeGrid.resize(it.home, id, colSpan, rowSpan)) } }
    }

    /** Long-press → Remove: a widget is deleted, a module is hidden (Tools → Add to home brings it back). */
    fun removeHomeItem(id: String) {
        if (_homeArrange.value == id) _homeArrange.value = null
        val widgetId = HomeWidget.idOf(id)
        if (widgetId != null) { removeWidget(widgetId); return }
        viewModelScope.launch { configRepository.update { c -> c.copy(home = c.home.update(id) { it.copy(visible = false) }) } }
    }

    /** Edit mode: move / resize a module on the grid (part of the undoable editor draft). */
    fun moveModule(id: String, col: Int, row: Int) = editDraft(null) { it.copy(home = HomeGrid.move(it.home, id, col, row)) }

    fun resizeModule(id: String, colSpan: Int, rowSpan: Int) = editDraft(null) { it.copy(home = HomeGrid.resize(it.home, id, colSpan, rowSpan)) }

    /** Back closes one layer, in the order defined (and unit-tested) in [BackOrder]. */
    /** The plan (schedule engine), opened from Tasks & Reminders (Back returns there). */
    fun openPlan() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Plan) }

    /** Alarm setup and defaults, opened from Tasks & Reminders (Back returns there). */
    fun openAlarms() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Alarms) }
    fun openTimetable() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Timetable) }

    fun back() {
        val step = BackOrder.next(
            hubDepth = _hubStack.value.size,
            voiceOpen = _voiceOpen.value,
            chatOpen = false, // the chat is a page of its own now
            arranging = _arranging.value,
            screenDepth = backStack.value.size,
            editorOpen = _editor.value != null,
        )
        when (step) {
            BackStep.POP_HUB -> _hubStack.value = HubStack.pop(_hubStack.value)
            BackStep.CLOSE_VOICE -> _voiceOpen.value = false
            BackStep.CLOSE_CHAT -> Unit
            BackStep.EXIT_ARRANGE -> _arranging.value = false
            BackStep.POP_SCREEN -> { backStack.value = backStack.value.dropLast(1); _appsInGames.value = false; _appsSearch.value = false }
            // Every change shows on home at once, so going back keeps what is seen; ✕ is the way to drop it.
            BackStep.CANCEL_EDITOR -> if (_editor.value?.session?.isDirty == true) {
                saveEditor(); _messages.tryEmit(UiMessage(R.string.line_kept))
            } else cancelEditor()
            BackStep.NOTHING -> Unit // Home is the root: never finish the launcher.
        }
    }

    /**
     * Set by [goHome] when the launcher comes back from an app: All apps was left open behind that app, so it closes
     * at once instead of playing its 300 ms closing animation while you already want to tap the next icon (Launcher3
     * and One UI animate the Home key only when home is already in front). Read once by [takeInstantClose].
     */
    @Volatile private var instantClose = false

    /** Every press of the Home key, for the one-line home (its pages are not screens of the back stack). */
    data class HomeKey(val count: Int = 0, val instant: Boolean = false)
    private val _homeKey = MutableStateFlow(HomeKey())
    val homeKey: StateFlow<HomeKey> = _homeKey.asStateFlow()

    /** The one-line home turned to (or away from) its Apps page. */
    fun onAppsPage(shown: Boolean) {
        if (shown) navigate(Screen.Apps)
        else if (backStack.value.last() == Screen.Apps) {
            _arranging.value = false; _appsInGames.value = false; _appsSearch.value = false
            backStack.value = listOf(Screen.Home)
        }
    }

    fun updateLine(change: (com.cahangir.launcher.core.config.LineConfig) -> com.cahangir.launcher.core.config.LineConfig) {
        viewModelScope.launch { configRepository.update { it.copy(line = change(it.line)) } }
    }

    /** The look of the home screen, from Settings or the classic home's menu: at once, and home shows it. */
    fun setLineHome(on: Boolean) {
        viewModelScope.launch {
            configRepository.update { it.copy(line = it.line.copy(enabled = on)) }
            closeHub()
            goHome()
            _messages.tryEmit(UiMessage(if (on) R.string.look_now_line else R.string.look_now_classic))
        }
    }

    /** True once after [goHome] with instant = true closed All apps. */
    fun takeInstantClose(): Boolean = instantClose.also { instantClose = false }

    /**
     * System Home action: close overlays. An open editor is kept so unsaved work is never lost silently.
     * [instant]: the launcher was not in front (coming back from an app), so nothing animates.
     */
    /** The one-line home's own way to its first page, without waiting for a frame. */
    var homeNow: (() -> Unit)? = null

    fun goHome(instant: Boolean = false) {
        if (instant) homeNow?.invoke()
        _homeKey.value = HomeKey(_homeKey.value.count + 1, instant)
        instantClose = instant && backStack.value.lastOrNull() == Screen.Apps
        closeHub()
        _appsInGames.value = false
        _appsSearch.value = false
        backStack.value = listOf(Screen.Home)
        _voiceOpen.value = false
        _pendingLaunch.value = null
        _arranging.value = false
        _folderPrompt.value = null
        _homeArrange.value = null
    }

    // --- Apps ---------------------------------------------------------------

    /** True when a tap on [entry] opens it right away (no editor, no folder, no mindful pause or Focus question). */
    fun launchesAtOnce(entry: AppEntry): Boolean {
        if (_editor.value != null || HomeFolders.isFolder(entry.key)) return false
        if (guardVerdict(entry.key.packageName) != null) return false
        val now = System.currentTimeMillis()
        val c = savedConfig.value
        val pause = if (c != null) {
            DayModes.pauseFor(c.pause, c.modes, focus.value, entry.key.packageName, now, minuteOfDay(now), _day.value.glance?.current)
        } else if (focus.value.shouldConfirmLaunch(entry.key.packageName, now)) {
            DayModes.Pause(DayModes.PauseReason.Focus(focus.value.remainingMinutes(now)), 0)
        } else null
        return pause == null
    }

    /** [from]: the pressed icon, so the app opens out of it (null: the system's default opening). */
    fun requestLaunch(entry: AppEntry, from: LaunchFrom? = null) {
        if (_editor.value != null) return // never launch while editing
        if (HomeFolders.isFolder(entry.key)) return // a folder on home opens in place, never as an app
        if (blockedHere(entry.key.packageName)) return // locked Focus or a used-up daily limit: the block card instead
        val now = System.currentTimeMillis()
        val c = savedConfig.value
        val pause = if (c != null) {
            DayModes.pauseFor(c.pause, c.modes, focus.value, entry.key.packageName, now, minuteOfDay(now), _day.value.glance?.current)
        } else if (focus.value.shouldConfirmLaunch(entry.key.packageName, now)) {
            DayModes.Pause(DayModes.PauseReason.Focus(focus.value.remainingMinutes(now)), 0)
        } else null
        if (pause != null) _pendingLaunch.value = PendingLaunch(entry, pause) else launchNow(entry, from)
    }

    fun confirmPendingLaunch() {
        _pendingLaunch.value?.let { launchNow(it.entry) }
        _pendingLaunch.value = null
    }

    fun dismissPendingLaunch() {
        _pendingLaunch.value = null
    }

    private fun launchNow(entry: AppEntry, from: LaunchFrom? = null) {
        LaunchTrace.requested(entry.key.packageName)
        if (!appRepository.launch(entry, from?.bounds, from?.options)) {
            _messages.tryEmit(UiMessage(R.string.message_app_unavailable, entry.label))
            return
        }
        noteOpened(entry.key.packageName)
        if (usageReady) {
            val slot = usageSlot(System.currentTimeMillis())
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { usageStore().record(entry.key, slot) } }
        }
    }

    fun openAppInfo(entry: AppEntry) {
        if (!appRepository.openAppInfo(entry)) _messages.tryEmit(UiMessage(R.string.message_app_unavailable, entry.label))
    }

    /** Called off the main thread by the app menu. Empty unless Cahangir is the default home app. */
    fun loadShortcuts(entry: AppEntry): List<android.content.pm.ShortcutInfo> = appRepository.shortcuts(entry)

    fun shortcutIcon(info: android.content.pm.ShortcutInfo, densityDpi: Int) = appRepository.shortcutIcon(info, densityDpi)

    fun startShortcut(info: android.content.pm.ShortcutInfo) {
        if (_editor.value != null) return
        if (blockedHere(info.`package`)) return
        if (!appRepository.startShortcut(info)) _messages.tryEmit(UiMessage(R.string.message_shortcut_unavailable))
    }

    fun canUninstall(entry: AppEntry): Boolean = appRepository.canUninstall(entry)

    fun requestUninstall(entry: AppEntry) {
        if (!appRepository.requestUninstall(entry)) _messages.tryEmit(UiMessage(R.string.message_app_unavailable, entry.label))
    }

    // --- Dock (quick actions from app menus; applied directly, not via the editor) ----------

    /** Installed apps plus the folders that can show on home (see [homeEntries]). */
    private val installedKeys: Set<AppKey>
        get() = savedConfig.value?.let { homeEntries(apps.value, it).keys } ?: apps.value.mapTo(HashSet()) { it.key }

    /** Panel edits go to the panel that shows now: the day mode's own set, or the usual panel apps. */
    fun addToPanel(entry: AppEntry) = addPanel(entry, confirm = false)

    private fun addPanel(entry: AppEntry, confirm: Boolean) {
        val c = savedConfig.value ?: return
        if (lockedNow(c)) return
        val installed = installedKeys
        val mode = activeMode.value
        when (panelFor(c, mode).add(entry.key, installed)) {
            is ListEdit.Changed -> viewModelScope.launch {
                if (confirm) _messages.tryEmit(UiMessage(R.string.message_added_to_panel, entry.label))
                configRepository.update { cfg ->
                    (panelFor(cfg, mode).add(entry.key, installed) as? ListEdit.Changed)?.let { DayModes.withPanelApps(cfg, mode, it.value.apps) } ?: cfg
                }
            }
            ListEdit.Full -> _messages.tryEmit(UiMessage(R.string.message_panel_full))
            ListEdit.AlreadyPresent -> if (confirm) _messages.tryEmit(UiMessage(R.string.message_already_in_panel, entry.label))
        }
    }

    fun removeFromPanel(key: AppKey) {
        if (lockedNow(savedConfig.value)) return
        val mode = activeMode.value
        viewModelScope.launch { configRepository.update { DayModes.withPanelApps(it, mode, DayModes.panelApps(it, mode) - key) } }
    }

    fun toggleHidden(entry: AppEntry) {
        val hiding = savedConfig.value?.applications?.hiddenApps?.contains(entry.key) == false
        viewModelScope.launch { configRepository.update { it.copy(applications = it.applications.toggleHidden(entry.key)) } }
        if (hiding) _messages.tryEmit(UiMessage(R.string.message_app_hidden, entry.label))
    }

    /** All apps › ⋮ › Layout: the Applications grid's own settings, saved at once. */
    // --- The home desktop (icons lying freely on the home screens) ---------------------------------------------

    /** Apps and folders the desktop can show, by key (folders with apps; empty folders are drawn by name). */
    val desktopEntries: StateFlow<Map<AppKey, AppEntry>> =
        combine(apps, config.filterNotNull()) { apps, c -> homeEntries(apps, c) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private fun cells(c: LauncherConfig) = com.cahangir.launcher.core.config.Desktop.Cells(c.home.gridColumns, c.home.gridRows)
    private fun blocked(c: LauncherConfig) = com.cahangir.launcher.core.config.Desktop.blocked(c.home)

    private fun updateDesktop(transform: (LauncherConfig, List<com.cahangir.launcher.core.config.DesktopIcon>) -> List<com.cahangir.launcher.core.config.DesktopIcon>?) {
        viewModelScope.launch {
            var full = false
            configRepository.update { c ->
                val next = transform(c, c.home.desktop)
                if (next == null) { full = true; c } else c.copy(home = c.home.copy(desktop = next))
            }
            if (full) _messages.tryEmit(UiMessage(R.string.desktop_full))
        }
    }

    private fun newDesktopId() = "d" + System.currentTimeMillis().toString(36) + (0..999).random()

    fun addToDesktop(entry: AppEntry) {
        val kind = if (HomeFolders.isFolder(entry.key)) com.cahangir.launcher.core.config.Desktop.FOLDER else com.cahangir.launcher.core.config.Desktop.APP
        updateDesktop { c, icons ->
            if (icons.any { it.app == entry.key }) icons
            else com.cahangir.launcher.core.config.Desktop.added(icons,
                com.cahangir.launcher.core.config.DesktopIcon(newDesktopId(), kind, entry.key, name = entry.label), 0, c.home.pages, cells(c), blocked(c))
        }
    }

    fun removeFromDesktop(entry: AppEntry) = updateDesktop { _, icons -> icons.filterNot { it.app == entry.key } }

    fun removeDesktopIcons(ids: Set<String>) {
        // A file's lasting read right is given back with its icon.
        savedConfig.value?.home?.desktop?.filter { it.id in ids && it.uri != null }?.forEach { i ->
            runCatching { appRepository.releaseUri(i.uri!!) }
        }
        updateDesktop { _, icons -> icons.filterNot { it.id in ids } }
    }

    fun moveDesktopIcons(ids: Set<String>, dx: Float, dy: Float) =
        updateDesktop { c, icons -> com.cahangir.launcher.core.config.Desktop.moved(icons, ids, dx, dy, true, cells(c), blocked(c)) }

    /** A file on the desktop: at [at] (the cell of the long press that asked for it) or the nearest free cell. */
    fun addDesktopFile(uri: String, name: String, mime: String?, at: com.cahangir.launcher.core.config.HomeSpot? = null) = updateDesktop { c, icons ->
        com.cahangir.launcher.core.config.Desktop.added(icons,
            com.cahangir.launcher.core.config.DesktopIcon(newDesktopId(), com.cahangir.launcher.core.config.Desktop.FILE, uri = uri, name = name, mime = mime),
            at?.page?.coerceIn(0, c.home.pages - 1) ?: 0, c.home.pages, cells(c), blocked(c), at?.let { it.col to it.row })
    }

    /** A new, empty folder on the desktop (an All apps folder; drop apps on it to fill it), at [at] when known. */
    fun newDesktopFolder(name: String, at: com.cahangir.launcher.core.config.HomeSpot? = null) {
        val id = "f" + System.currentTimeMillis().toString(36)
        viewModelScope.launch {
            var full = false
            configRepository.update { c ->
                val folders = c.applications.folders + com.cahangir.launcher.core.config.AppFolder(id, name)
                val icon = com.cahangir.launcher.core.config.DesktopIcon(newDesktopId(), com.cahangir.launcher.core.config.Desktop.FOLDER, HomeFolders.key(id), name = name)
                val icons = com.cahangir.launcher.core.config.Desktop.added(c.home.desktop, icon, at?.page?.coerceIn(0, c.home.pages - 1) ?: 0,
                    c.home.pages, cells(c), blocked(c), at?.let { it.col to it.row })
                if (icons == null) { full = true; c }
                else c.copy(applications = c.applications.copy(folders = folders), home = c.home.copy(desktop = icons))
            }
            if (full) _messages.tryEmit(UiMessage(R.string.desktop_full))
        }
    }

    /**
     * From a folder opened on home: the app leaves the folder. A folder on the desktop puts the app next to itself on the
     * desktop (and, emptied, gives the app its own cell); elsewhere the app goes back to All apps.
     */
    fun takeOutOfHomeFolder(folderId: String, entry: AppEntry) {
        viewModelScope.launch {
            configRepository.update { c ->
                val apps = c.applications.removeFromFolder(entry.key)
                val folderIcon = c.home.desktop.firstOrNull { it.app == HomeFolders.key(folderId) }
                val gone = apps.folder(folderId) == null
                val desktop = when {
                    folderIcon == null -> c.home.desktop
                    c.home.desktop.any { it.app == entry.key } -> if (gone) c.home.desktop - folderIcon else c.home.desktop
                    gone -> c.home.desktop.map { if (it.id == folderIcon.id) it.copy(id = newDesktopId(), kind = com.cahangir.launcher.core.config.Desktop.APP, app = entry.key, name = entry.label) else it }
                    else -> com.cahangir.launcher.core.config.Desktop.added(c.home.desktop,
                        com.cahangir.launcher.core.config.DesktopIcon(newDesktopId(), com.cahangir.launcher.core.config.Desktop.APP, entry.key, name = entry.label),
                        folderIcon.page, c.home.pages, cells(c), blocked(c), com.cahangir.launcher.core.config.Desktop.cell(folderIcon, cells(c))) ?: c.home.desktop
                }
                c.copy(applications = apps, home = c.home.copy(desktop = desktop))
            }
        }
    }

    /** A desktop app dropped on a desktop folder: it goes into the folder and leaves the desktop. */
    fun dropDesktopOnFolder(iconId: String, folderId: String) {
        viewModelScope.launch {
            configRepository.update { c ->
                val icon = c.home.desktop.firstOrNull { it.id == iconId } ?: return@update c
                val key = icon.app ?: return@update c
                if (HomeFolders.isFolder(key)) return@update c
                c.copy(applications = c.applications.addToFolder(folderId, key), home = c.home.copy(desktop = c.home.desktop - icon))
            }
        }
    }

    fun tidyDesktop() {
        val labels = desktopEntries.value
        updateDesktop { c, icons -> com.cahangir.launcher.core.config.Desktop.arranged(icons, cells(c), blocked(c)) { i -> i.app?.let { labels[it]?.label } ?: i.name } }
    }

    fun setDesktopSnap(on: Boolean) {
        viewModelScope.launch { configRepository.update { c ->
            val icons = if (on) com.cahangir.launcher.core.config.Desktop.moved(c.home.desktop, c.home.desktop.mapTo(HashSet()) { it.id }, 0f, 0f, true, cells(c)) else c.home.desktop
            c.copy(home = c.home.copy(desktopSnap = on, desktop = icons))
        } }
    }

    /** A desktop file in another app (an own file may be edited there); says so when no app on the phone opens it. */
    fun openDesktopFile(icon: com.cahangir.launcher.core.config.DesktopIcon, open: (String, String?) -> Boolean) {
        val uri = icon.uri ?: return
        if (!open(uri, icon.mime)) _messages.tryEmit(UiMessage(R.string.desktop_file_cant_open, icon.name))
    }

    /** A desktop file got a new name (and, for an own file renamed on disk, a new address). */
    fun updateDesktopFile(id: String, uri: String, name: String) = updateDesktop { _, icons ->
        icons.map { if (it.id == id) it.copy(uri = uri, name = name.take(80)) else it }
    }

    fun openWallpaperPicker() {
        val pick = android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SET_WALLPAPER), null)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        appRepository.startIntent(pick)
    }

    /** Home sections: folds section [i] to a one-line bar, or opens it again (kept in the layout). */
    fun toggleHomeSection(i: Int) {
        viewModelScope.launch {
            configRepository.update { c ->
                val folded = c.home.collapsedSections
                c.copy(home = c.home.copy(collapsedSections = if (i in folded) folded - i else (folded + i).distinct()))
            }
        }
    }

    fun updateApplications(change: (com.cahangir.launcher.core.config.AppsScreenConfig) -> com.cahangir.launcher.core.config.AppsScreenConfig) {
        viewModelScope.launch { configRepository.update { it.copy(applications = change(it.applications)) } }
    }

    fun setAppSort(sort: AppSort) {
        viewModelScope.launch { configRepository.update { it.copy(applications = it.applications.copy(sort = sort)) } }
    }

    // --- Arrange and folders (applied directly and persisted; each is reversible) ---------------

    fun setArranging(on: Boolean) {
        if (on && screen.value != Screen.Apps) navigate(Screen.Apps)
        _arranging.value = on
    }

    /** The grid's current item ids, exactly as the Applications screen shows them. */
    private fun displayedIds(c: AppsScreenConfig): List<String> =
        AppGrid.build(apps.value, c, { it.key }, { it.label }, { it.installedAt }, { c.isGame(it.key, it.category) }).map { it.id }

    private fun updateApps(transform: (AppsScreenConfig) -> AppsScreenConfig) {
        viewModelScope.launch { configRepository.update { it.copy(applications = transform(it.applications)) } }
    }

    /**
     * Drag-and-drop in All apps (One UI behaviour): an app dropped onto another app creates a
     * folder ([folderName]) holding both; onto a folder it joins the folder; onto the Games tile it
     * is marked as a game. Persisted immediately; every result can be undone from the menus.
     */
    fun dropOnGridItem(draggedId: String, targetId: String, folderName: String) {
        if (draggedId == targetId) return
        // A folder dropped on a folder goes inside it (folders in folders, up to three levels).
        if (AppsScreenConfig.isFolderId(draggedId) && AppsScreenConfig.isFolderId(targetId)) {
            val child = AppsScreenConfig.folderIdOf(draggedId)
            val into = AppsScreenConfig.folderIdOf(targetId)
            val a = savedConfig.value?.applications ?: return
            if (a.canNest(child, into)) {
                updateApps { it.nestFolder(child, into) }
                _messages.tryEmit(UiMessage(R.string.message_folder_nested, a.folder(child)?.name.orEmpty()))
            } else _messages.tryEmit(UiMessage(R.string.message_folder_too_deep))
            return
        }
        val byId = apps.value.associateBy { AppsScreenConfig.appId(it.key) }
        val dragged = byId[draggedId] ?: return // the Games tile can be moved, not merged
        val target = byId[targetId]
        updateApps { a ->
            when {
                targetId == AppsScreenConfig.GAMES_ID -> a.setGame(dragged.key, dragged.category, true)
                AppsScreenConfig.isFolderId(targetId) -> a.addToFolder(AppsScreenConfig.folderIdOf(targetId), dragged.key)
                target != null -> a.createFolderFrom("f" + System.currentTimeMillis().toString(36), folderName, dragged.key, target.key, displayedIds(a))
                else -> a
            }
        }
        when {
            targetId == AppsScreenConfig.GAMES_ID -> _messages.tryEmit(UiMessage(R.string.message_moved_to_games, dragged.label))
            target != null -> _messages.tryEmit(UiMessage(R.string.message_folder_created, folderName))
        }
    }

    fun toggleGame(entry: AppEntry) {
        val wasGame = savedConfig.value?.applications?.isGame(entry.key, entry.category) == true
        updateApps { it.toggleGame(entry.key, entry.category) }
        _messages.tryEmit(UiMessage(if (wasGame) R.string.message_removed_from_games else R.string.message_moved_to_games, entry.label))
    }

    fun moveGridItem(id: String, targetId: String) = updateApps { a ->
        val ids = displayedIds(a)
        val to = ids.indexOf(targetId)
        if (to < 0) a else a.moveItem(ids, id, to)
    }

    fun requestCreateFolder(entry: AppEntry) { _folderPrompt.value = FolderPrompt.Create(entry) }
    fun requestChooseFolder(entry: AppEntry) { _folderPrompt.value = FolderPrompt.Choose(entry) }
    fun requestRenameFolder(id: String) {
        val f = savedConfig.value?.applications?.folders?.firstOrNull { it.id == id } ?: return
        _folderPrompt.value = FolderPrompt.Rename(id, f.name)
    }
    fun requestDeleteFolder(id: String) {
        val f = savedConfig.value?.applications?.folders?.firstOrNull { it.id == id } ?: return
        _folderPrompt.value = FolderPrompt.Delete(id, f.name)
    }
    fun dismissFolderPrompt() { _folderPrompt.value = null }

    fun createFolder(entry: AppEntry, name: String) {
        _folderPrompt.value = null
        val id = "f" + System.currentTimeMillis().toString(36)
        updateApps { it.createFolder(id, name, entry.key, displayedIds(it)) }
    }

    fun addToFolder(entry: AppEntry, folderId: String) {
        _folderPrompt.value = null
        updateApps { it.addToFolder(folderId, entry.key) }
    }

    fun removeFromFolder(entry: AppEntry) = updateApps { it.removeFromFolder(entry.key) }

    /** A new, empty folder inside [parentId] (named [name]); returns its id. */
    fun createSubfolder(parentId: String, name: String): String {
        val id = "f" + System.currentTimeMillis().toString(36)
        updateApps { it.createSubfolder(parentId, id, name) }
        return id
    }

    /** Takes folder [id] out of the folder it is in, to the top level of All apps. */
    fun unnestFolder(id: String) = updateApps { it.unnestFolder(id) }

    /** Moves [entry] into folder [folderId] (from an open folder onto one of its folders). */
    fun moveToFolder(entry: AppEntry, folderId: String) = updateApps { it.addToFolder(folderId, entry.key) }

    fun moveInFolder(folderId: String, key: AppKey, target: AppKey) = updateApps { it.moveInFolder(folderId, key, target) }

    fun renameFolder(id: String, name: String) {
        _folderPrompt.value = null
        updateApps { it.renameFolder(id, name) }
    }

    fun deleteFolder(id: String) {
        _folderPrompt.value = null
        updateApps { it.deleteFolder(id) }
        // A deleted folder also leaves the usual panel and the dock (day-mode sets just stop showing it).
        val k = HomeFolders.key(id)
        viewModelScope.launch { configRepository.update { it.copy(dock = it.dock.remove(k), appsPanel = it.appsPanel.copy(apps = it.appsPanel.apps - k)) } }
    }

    /** All apps › folder menu: puts the folder on the Apps panel or the dock, or takes it off again. */
    fun toggleFolderHome(folderId: String, zone: IconZone) {
        val c = savedConfig.value ?: return
        val entry = homeEntries(apps.value, c)[HomeFolders.key(folderId)] ?: return
        val m = membership.value
        when (zone) {
            IconZone.PANEL -> if (entry.key in m.panel) removeFromPanel(entry.key) else addPanel(entry, confirm = true)
            IconZone.DOCK -> if (entry.key in m.dock) removeFromDock(entry.key) else addDock(entry, confirm = true)
        }
    }

    fun addToDock(entry: AppEntry) = addDock(entry, confirm = false)

    private fun addDock(entry: AppEntry, confirm: Boolean) {
        val c = savedConfig.value ?: return
        if (lockedNow(c)) return
        val installed = installedKeys
        when (val result = c.dock.add(entry.key, installed)) {
            is DockConfig.AddResult.Added -> viewModelScope.launch {
                if (confirm) _messages.tryEmit(UiMessage(R.string.message_added_to_dock, entry.label))
                configRepository.update { cfg ->
                    (cfg.dock.add(entry.key, installed) as? DockConfig.AddResult.Added)?.let { cfg.copy(dock = it.dock) } ?: cfg
                }
            }
            DockConfig.AddResult.Full -> _messages.tryEmit(UiMessage(R.string.message_dock_full))
            DockConfig.AddResult.AlreadyInDock -> if (confirm) _messages.tryEmit(UiMessage(R.string.message_already_in_dock, entry.label))
        }
    }

    /** All apps → an app dropped on the "Home panel" or "Dock" target at the top (says what happened). */
    fun dropFromApps(entry: AppEntry, zone: IconZone) = when (zone) {
        IconZone.PANEL -> addPanel(entry, confirm = true)
        IconZone.DOCK -> addDock(entry, confirm = true)
    }

    /** The home layout lock: while on, nothing on home is added, moved or removed by accident (Settings still work). */
    fun setLayoutLocked(locked: Boolean) {
        viewModelScope.launch { configRepository.update { it.copy(lockLayout = locked) } }
        say(if (locked) R.string.message_layout_locked else R.string.message_layout_unlocked)
    }

    /** True (and says so) when the home layout is locked. */
    private fun lockedNow(c: LauncherConfig?): Boolean {
        if (c?.lockLayout != true) return false
        say(R.string.layout_locked_notice)
        return true
    }

    fun removeFromDock(key: AppKey) {
        if (lockedNow(savedConfig.value)) return
        viewModelScope.launch { configRepository.update { it.copy(dock = it.dock.remove(key)) } }
    }

    /**
     * Drag-and-drop of an app icon on home: reorder inside the Apps panel or the dock, or move it between them
     * (swapping with the icon it lands on when the other place is full). See [IconMoves.drop].
     */
    fun dropHomeIcon(from: IconZone, key: AppKey, to: IconZone, target: AppKey?) {
        val c = savedConfig.value ?: return
        if (lockedNow(c)) return
        val installed = installedKeys
        val mode = activeMode.value
        when (IconMoves.drop(panelFor(c, mode), c.dock, installed, from, key, to, target)) {
            is IconMoves.Result.Moved -> viewModelScope.launch {
                configRepository.update { cfg ->
                    (IconMoves.drop(panelFor(cfg, mode), cfg.dock, installed, from, key, to, target) as? IconMoves.Result.Moved)
                        ?.let { DayModes.withPanelApps(cfg.copy(dock = it.dock), mode, it.panel.apps) } ?: cfg
                }
            }
            IconMoves.Result.Full -> _messages.tryEmit(UiMessage(if (to == IconZone.DOCK) R.string.message_dock_full else R.string.message_panel_full))
            IconMoves.Result.Unchanged -> Unit
        }
    }

    // --- Day modes and "Start" on plan blocks ----------------------------------------------

    /** The mode chip: [auto] = follow the plan again; otherwise [mode] (null = Normal) until the end of the day. */
    fun chooseMode(mode: DayMode?, auto: Boolean) {
        val now = System.currentTimeMillis()
        viewModelScope.launch { preferences.setModeOverride(if (auto) null else DayModes.Override(mode, endOfDay(now))) }
    }

    /**
     * "Start" on a plan block: Focus for the rest of it and/or the mode's start app, as the mode is set up.
     * A block started early switches to its mode until the block ends.
     */
    fun startBlock(span: DayRibbon.Span) {
        if (_editor.value != null) return
        val c = savedConfig.value ?: return
        val now = System.currentTimeMillis()
        val nowMin = minuteOfDay(now)
        val plan = DayModes.startPlan(c.modes, span, nowMin) ?: return
        if (!plan.doesSomething) {
            _messages.tryEmit(UiMessage(R.string.start_nothing_set))
            openEditor(EditorSection.MODES)
            return
        }
        if (span.startMin > nowMin) viewModelScope.launch { preferences.setModeOverride(DayModes.Override(plan.mode, atMinute(now, span.endMin))) }
        plan.focusMinutes?.let { startFocus(it) }
        val app = plan.app?.let { key -> apps.value.firstOrNull { it.key == key } }
        when {
            app != null -> launchNow(app)
            plan.app != null -> _messages.tryEmit(UiMessage(R.string.start_app_missing))
            else -> _messages.tryEmit(UiMessage(R.string.start_focus_started))
        }
    }

    // --- Home Editor --------------------------------------------------------

    fun openEditor(section: EditorSection = EditorSection.CLOCK) {
        val c = savedConfig.value ?: return
        closeHub()
        _homeArrange.value = null
        backStack.value = listOf(Screen.Home)
        _voiceOpen.value = false
        if (_editor.value == null) _editor.value = EditorUi(ConfigEditSession.start(c), section) else selectEditorSection(section)
    }

    fun selectEditorSection(section: EditorSection) {
        _editor.update { it?.copy(section = section) }
    }

    fun editDraft(coalesceKey: String?, transform: (LauncherConfig) -> LauncherConfig) {
        _editor.update { it?.copy(session = it.session.edit(coalesceKey, transform)) }
    }

    /** One more screen of space below the home grid (the "+" ring pull while placing widgets). */
    fun addHomePage() = editDraft(null) { it.copy(home = it.home.copy(pages = (it.home.pages + 1).coerceAtMost(HomeGrid.MAX_PAGES))) }

    fun undoEdit() = _editor.update { it?.copy(session = it.session.undo()) }

    fun redoEdit() = _editor.update { it?.copy(session = it.session.redo()) }

    fun saveEditor() {
        val ui = _editor.value ?: return
        viewModelScope.launch {
            configRepository.replace(ui.session.draft)
            _editor.value = null
        }
    }

    /** The whole home setup as a backup file's text (null until the config has loaded). */
    suspend fun backupText(mainSerial: Long, otherSerials: List<Long>): String? {
        val c = savedConfig.value ?: return null
        val distracting = preferences.focus.first().distractingPackages
        return LayoutBackup.export(c, distracting, mainSerial, otherSerials, System.currentTimeMillis())
    }

    /** Restores a backup file's text: replaces the home setup (keeping this phone's widgets) and closes the editor. */
    fun restoreBackup(text: String, mainSerial: Long, otherSerials: List<Long>) {
        viewModelScope.launch {
            val keep = savedConfig.value?.home?.widgets.orEmpty()
            val restored = try {
                LayoutBackup.restore(text, mainSerial, otherSerials, keep)
            } catch (e: IllegalArgumentException) {
                say(R.string.backup_invalid)
                return@launch
            }
            _editor.value = null
            configRepository.replace(restored.config)
            preferences.setDistracting(restored.distracting)
            if (restored.droppedWidgets > 0) _messages.tryEmit(UiMessage(R.string.backup_restored_widgets, restored.droppedWidgets.toString()))
            else say(R.string.backup_restored)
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

    private fun updateFocus(transform: (FocusState, Long) -> FocusState) {
        viewModelScope.launch { preferences.updateFocus { transform(it, System.currentTimeMillis()) } }
    }

    /** A new session is locked when the user last chose so (on by default, as asked). */
    fun startFocus(minutes: Int) = startFocus(minutes, guard?.settings?.value?.lockFocus ?: false)

    fun startFocus(minutes: Int, lock: Boolean) {
        if (guard != null && guard.settings.value.lockFocus != lock) guard.updateSettings { it.copy(lockFocus = lock) }
        // With the guard switched off (testing) a session is never locked.
        val locked = lock && (guard?.settings?.value?.enabled ?: true)
        updateFocus { f, now -> f.started(now, minutes, locked) }
    }

    fun pauseFocus() = updateFocus { f, now -> f.paused(now) }

    fun resumeFocus() = updateFocus { f, now -> f.resumed(now) }

    fun stopFocus() = updateFocus { f, now -> f.ended(now) }

    // --- Focus guard (locked sessions, daily limits, allowed chats, emergency exit) -----------------------------

    private val noGuardSettings = MutableStateFlow(com.cahangir.launcher.core.guard.GuardRules.Settings())
    private val noPass = MutableStateFlow(com.cahangir.launcher.core.guard.GuardRules.Pass())
    val guardSettings: StateFlow<com.cahangir.launcher.core.guard.GuardRules.Settings> = guard?.settings ?: noGuardSettings
    val guardPass: StateFlow<com.cahangir.launcher.core.guard.GuardRules.Pass> = guard?.pass ?: noPass
    val guardBlock: StateFlow<com.cahangir.launcher.data.guard.GuardBus.Block?> = com.cahangir.launcher.data.guard.GuardBus.block
    val recentChats: StateFlow<List<com.cahangir.launcher.core.guard.GuardRules.AllowedChat>> = guard?.recentChats ?: MutableStateFlow(emptyList())

    private val _usageToday = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** Today's time per app with a limit (refreshed when Focus opens). */
    val usageToday: StateFlow<Map<String, Long>> = _usageToday.asStateFlow()
    fun passesToday(): Int = guard?.passesToday() ?: 0
    fun hasUsageAccess(): Boolean = guard?.hasUsageAccess() ?: false

    /** [all]: every app that can be opened, not only the limited ones (the Limits screen shows the most used too). */
    fun refreshUsage(all: Boolean = false) {
        val g = guard ?: return
        val pkgs = g.settings.value.limits.keys + if (all) apps.value.mapTo(HashSet()) { it.key.packageName } else emptySet()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _usageToday.value = g.usedToday(pkgs) }
    }

    /** Why [pkg] may not open now, or null. */
    private fun guardVerdict(pkg: String): com.cahangir.launcher.core.guard.GuardRules.Verdict? {
        val g = guard ?: return null
        val now = System.currentTimeMillis()
        val v = com.cahangir.launcher.core.guard.GuardRules.verdict(pkg, g.ownPackage, now, java.time.ZoneId.systemDefault(),
            focus.value, g.settings.value, g.pass.value) { g.usedToday(setOf(it))[it] ?: 0L }
        return v.takeIf { it != com.cahangir.launcher.core.guard.GuardRules.Verdict.Allow }
    }

    /** Shows the block card instead of opening [pkg] when it may not open now; true if it did. */
    private fun blockedHere(pkg: String): Boolean {
        val v = guardVerdict(pkg) ?: return false
        com.cahangir.launcher.data.guard.GuardBus.show(com.cahangir.launcher.data.guard.GuardBus.Block(pkg, v, fromOutside = false))
        return true
    }

    fun dismissBlock() = com.cahangir.launcher.data.guard.GuardBus.clear()

    /** The emergency exit (double-tap, then hold): everything opens for a short while, then Focus comes back by itself. */
    fun emergencyExit() {
        val g = guard ?: return
        g.startPass()
        val b = com.cahangir.launcher.data.guard.GuardBus.block.value
        com.cahangir.launcher.data.guard.GuardBus.clear()
        // The app it was for opens now.
        b?.let { blocked -> apps.value.firstOrNull { it.key.packageName == blocked.pkg }?.let { launchNow(it) } }
    }

    /** Ends an emergency exit early: back to Focus. */
    fun endEmergencyExit() { guard?.endPass() }

    /** The whole guard on or off (asked for while testing). Off also unlocks a running session. */
    fun setGuardEnabled(on: Boolean) { guard?.setEnabled(on) }

    fun setAppLimit(pkg: String, minutes: Int) {
        guard?.updateSettings { com.cahangir.launcher.core.guard.GuardRules.setLimit(it, pkg, minutes, System.currentTimeMillis(), java.time.ZoneId.systemDefault()) }
        refreshUsage()
    }

    /** A chat that may still notify during a locked session. Not while one runs (that would loosen it). */
    fun addAllowedChat(chat: com.cahangir.launcher.core.guard.GuardRules.AllowedChat) {
        if (focus.value.isLocked(System.currentTimeMillis())) return
        guard?.updateSettings { it.copy(allowedChats = it.allowedChats + chat) }
    }

    fun removeAllowedChat(chat: com.cahangir.launcher.core.guard.GuardRules.AllowedChat) {
        guard?.updateSettings { it.copy(allowedChats = it.allowedChats - chat) }
    }

    fun setHoldNotifications(on: Boolean) {
        // During a locked session it can be turned on, not off.
        if (!on && focus.value.isLocked(System.currentTimeMillis())) return
        guard?.updateSettings { it.copy(holdNotifications = on) }
    }

    fun setPassMinutes(minutes: Int) {
        if (focus.value.isLocked(System.currentTimeMillis()) && minutes > (guard?.settings?.value?.passMinutes ?: 0)) return
        guard?.updateSettings { it.copy(passMinutes = minutes) }
    }

    /** Conversations of the distracting apps the user could allow: their shortcuts (WhatsApp chats) and recent notifications. Off the main thread. */
    fun chatCandidates(): List<com.cahangir.launcher.core.guard.GuardRules.AllowedChat> {
        val pkgs = focus.value.distractingPackages
        val fromShortcuts = apps.value.filter { it.key.packageName in pkgs }.distinctBy { it.key.packageName }.flatMap { entry ->
            appRepository.swipeShortcuts(entry).filter { !it.isDeclaredInManifest }.mapNotNull { info ->
                val label = (info.longLabel ?: info.shortLabel)?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                com.cahangir.launcher.core.guard.GuardRules.AllowedChat(info.`package`, info.id, label)
            }
        }
        return (fromShortcuts + recentChats.value).distinctBy { it.pkg + "|" + com.cahangir.launcher.core.guard.GuardRules.normalize(it.title) }
    }

    // --- The dock's recent strip -------------------------------------------------------------------------------

    /** This launcher's own launches today (memory only), for when Usage access isn't given. */
    private val ownOpened = java.util.ArrayDeque<Pair<String, Long>>()
    private fun noteOpened(pkg: String) {
        synchronized(ownOpened) {
            ownOpened.addLast(pkg to System.currentTimeMillis())
            while (ownOpened.size > 64) ownOpened.removeFirst()
        }
    }

    private val _recentApps = MutableStateFlow<List<AppEntry>>(emptyList())
    /** Apps opened today, the latest first (the dock's "›" strip). Refreshed each time the strip opens. */
    val recentApps: StateFlow<List<AppEntry>> = _recentApps.asStateFlow()

    fun refreshRecent() {
        val g = guard
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val dayStart = com.cahangir.launcher.core.guard.GuardRules.startOfDay(now, java.time.ZoneId.systemDefault())
            val own = synchronized(ownOpened) { ownOpened.filter { it.second >= dayStart } }
            val usage = runCatching { g?.openedToday() }.getOrNull().orEmpty()
            val pkgs = com.cahangir.launcher.core.model.RecentApps.order(
                com.cahangir.launcher.core.model.RecentApps.merge(usage, own), exclude = setOfNotNull(g?.ownPackage))
            val byPkg = apps.value.groupBy { it.key.packageName }
            _recentApps.value = pkgs.mapNotNull { p -> byPkg[p]?.minByOrNull { it.key.userSerial } }
        }
    }

    fun openUsageSettings() { guard?.openUsageSettings() }

    fun toggleDistracting(packageName: String) {
        viewModelScope.launch { preferences.toggleDistracting(packageName) }
    }

    // --- Assistant ----------------------------------------------------------

    fun openAssistant() {
        if (_editor.value != null) return
        _voiceOpen.value = false
        _hubStack.value = HubStack.push(_hubStack.value, Hub.Chat)
    }

    /** The Focus page (its own window, like the other pages). */
    fun openFocusPage() { _hubStack.value = HubStack.push(_hubStack.value, Hub.Focus) }

    private val _voiceOpen = MutableStateFlow(false)
    /**
     * The command sheet is open in voice mode. Speech is recognised by the system recognizer (RecognizerIntent);
     * this app records nothing itself and has no microphone permission.
     */
    val voiceOpen: StateFlow<Boolean> = _voiceOpen.asStateFlow()

    fun openVoice() {
        if (_editor.value != null) return
        _voiceOpen.value = true
    }

    fun closeVoice() {
        _voiceOpen.value = false
    }

    /** "Hey Cahangir" was heard: the voice panel opens on top of home, straight into listening for the command. */
    fun openVoiceFromWake() {
        if (_editor.value != null) return
        _hubStack.value = emptyList()
        _homeArrange.value = null
        openVoice()
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                LauncherViewModel(
                    container.appRepository,
                    container.configRepository,
                    container.preferences,
                    container.defaultApps,
                    container.wallpaperPalette.primaryColor,
                    container.wallpaperPalette.supportsDarkText,
                    { container.widgets },
                    { container.usage },
                    { container.swipeShortcuts },
                    container.guard,
                )
            }
        }
    }
}
