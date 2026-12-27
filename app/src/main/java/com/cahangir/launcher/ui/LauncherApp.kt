package com.cahangir.launcher.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import com.cahangir.launcher.designsystem.backPeek
import com.cahangir.launcher.designsystem.rememberBackPeek
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.cahangir.launcher.designsystem.Motion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cahangir.launcher.core.cahangir.HomeGlance
import com.cahangir.launcher.core.config.ModuleType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.cahangir.launcher.R
import com.cahangir.launcher.assistant.AssistantPanel
import com.cahangir.launcher.feature.cahangir.CahangirInfoPage
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import com.cahangir.launcher.feature.cahangir.DevicesPage
import com.cahangir.launcher.feature.cahangir.MemoryPage
import com.cahangir.launcher.feature.cahangir.StatusPage
import com.cahangir.launcher.feature.cahangir.TasksPage
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.feature.cahangir.CahangirMenuSheet
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.core.system.rememberMinuteClock
import com.cahangir.launcher.feature.home.DayModeUi
import com.cahangir.launcher.feature.focus.MindfulPause
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.ThemeResolver
import com.cahangir.launcher.feature.apps.AppsExpansion
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.feature.apps.ApplicationsScreen
import com.cahangir.launcher.feature.apps.AppsScreenCallbacks
import com.cahangir.launcher.feature.apps.FolderPromptDialog
import com.cahangir.launcher.feature.editor.EditorPreview
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.feature.home.HomeCallbacks
import com.cahangir.launcher.feature.editor.EditorActions
import com.cahangir.launcher.feature.editor.HomeEditorPanel
import com.cahangir.launcher.feature.home.HomeEditing
import com.cahangir.launcher.feature.home.HomeItemActions
import com.cahangir.launcher.feature.home.HomeScreen
import com.cahangir.launcher.feature.hub.HubActions
import com.cahangir.launcher.feature.hub.SettingsPage
import com.cahangir.launcher.feature.hub.ToolsSheet
import com.cahangir.launcher.core.system.SystemActions
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.sync.withLock

/** Hub pages that cover home completely (home content fades out under them). */
private val FULL_PAGES = setOf(Hub.Widgets, Hub.Workspace, Hub.Settings, Hub.CahangirInfo, Hub.Tasks, Hub.Devices, Hub.Status, Hub.Memory, Hub.Plan, Hub.Alarms, Hub.Timetable, Hub.Flight, Hub.WakeVoice)

// Pages: a shared-axis move in depth. The new page grows from 94 % and rises a little while the old one recedes;
// springs, so a page closed while still opening reverses from where it is instead of jumping.
internal val enterPanel = fadeIn(tween(180, easing = Motion.Emphasized)) +
    scaleIn(Motion.surfaceSpring(), initialScale = 0.94f) + slideInVertically(Motion.surfaceSpring()) { it / 16 }
internal val exitPanel = fadeOut(tween(140)) + scaleOut(Motion.surfaceSpring(), targetScale = 0.97f) + slideOutVertically(Motion.surfaceSpring()) { it / 24 }
// Sheets come up from the bottom edge on a spring and leave the same way (or with the finger, see sheetDrag).
private val enterSheet = fadeIn(tween(160)) + slideInVertically(Motion.surfaceSpring()) { it / 2 }
private val exitSheet = fadeOut(tween(160)) + slideOutVertically(Motion.surfaceSpring()) { it / 2 }

@Composable
fun LauncherApp(vm: LauncherViewModel, cahangir: CahangirViewModel) {
    val config by vm.config.collectAsStateWithLifecycle()
    val wallpaperPrimary by vm.wallpaperPrimary.collectAsStateWithLifecycle()
    val wallpaperDarkText by vm.wallpaperDarkText.collectAsStateWithLifecycle()
    // Notification dots and previews: the listener fills the hub; settings go to where the listener reads them.
    val context = LocalContext.current
    val notifApps by com.cahangir.launcher.core.system.NotificationHub.apps.collectAsStateWithLifecycle()
    val notifCfg = config?.notifications
    LaunchedEffect(notifCfg) {
        if (notifCfg != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.cahangir.launcher.core.system.NotificationPrefs.save(context, notifCfg)
            runCatching { com.cahangir.launcher.core.system.BatchDelivery.schedule(context) }
        }
    }
    val homeFolders by vm.homeFolders.collectAsStateWithLifecycle()
    val swipeShortcuts by vm.swipeShortcuts.collectAsStateWithLifecycle()
    val badges = remember(notifApps, notifCfg) { notifCfg?.let { AppBadges(notifApps, it.dots, it.badgeStyle, it.preview) } ?: AppBadges() }
    LiquidFrame(config?.theme ?: ThemeConfig(), wallpaperPrimary, wallpaperDarkText, config?.line) {
        val iconColors = com.cahangir.launcher.core.icons.IconRenderer.Colors(
            accent = CahangirColors.Accent.toArgb(),
            plate = CahangirColors.SurfaceRaised.copy(alpha = 1f).toArgb(),
        )
        val iconConfig = config?.icons ?: com.cahangir.launcher.core.config.IconsConfig()
        val iconStyle = remember(iconConfig, iconColors) { com.cahangir.launcher.data.apps.IconStyle(iconConfig, iconColors) }
        val launchCard = rememberLaunchCard()
        val folderScope = rememberCoroutineScope()
        val folderHost = remember { FolderHost(folderScope) }
        androidx.compose.runtime.CompositionLocalProvider(
            LocalAppBadges provides badges, LocalIconStyle provides iconStyle, LocalHomeFolders provides homeFolders,
            LocalLaunchCard provides launchCard, LocalFolders provides folderHost, LocalSwipeShortcuts provides swipeShortcuts,
        ) {
            // Home's own icons stay in memory; with them, the settings and the app list home is whole and may be shown.
            val homeApps by vm.dockApps.collectAsStateWithLifecycle()
            val appsKnown by vm.appsLoaded.collectAsStateWithLifecycle()
            val icons = LocalIconCache.current
            LaunchedEffect(homeApps, iconStyle, appsKnown, config != null) {
                if (config == null || !appsKnown) return@LaunchedEffect
                icons.pin(homeApps, iconStyle)
                com.cahangir.launcher.HomeReady.done = true
            }
            LauncherContent(vm, cahangir, wallpaperPrimary)
            // Above everything: the app growing out of its icon (LaunchCard.kt).
            LaunchCardOverlay(launchCard)
        }
    }
}

/**
 * The user's theme and Cahangir Liquid around [content]: colours from the theme and the wallpaper, the launcher's own
 * wallpaper (if the user picked one) drawn first and read by every glass surface. Home and the Cahangir pages (their own
 * task, see CahangirPagesActivity) share it, so both look the same.
 */
@Composable
internal fun LiquidFrame(
    themeConfig: ThemeConfig, wallpaperPrimary: Int?, wallpaperDarkText: Boolean?,
    /** The one-line home's look, when it is on: windows then wear the colours of the page they belong to ([kind]). */
    lineConfig: LineConfig? = null,
    kind: LinePageKind = LinePageKind.HOME,
    content: @Composable () -> Unit,
) {
    val line = lineConfig?.takeIf { it.enabled }
    val tokens = remember(themeConfig, wallpaperPrimary, wallpaperDarkText, line?.palette, line?.glass, line?.pages, kind) {
        if (line != null) com.cahangir.launcher.designsystem.LineTheme.shell(line, themeConfig, kind)
        else ThemeResolver.resolve(themeConfig, wallpaperPrimary, wallpaperDarkText)
    }
    val liquidCfg = themeConfig.liquid
    val appContext = LocalContext.current.applicationContext
    val liquidBackdrop = remember { com.cahangir.launcher.designsystem.LiquidBackdrop() }
    val ownWallpaper by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, liquidCfg.ownWallpaper && (line == null || line.glass), liquidCfg.wallpaperStamp) {
        // Without glass the pages have their own grounds: no picture and no blurred copies are kept in memory.
        value = if (liquidCfg.ownWallpaper && (line == null || line.glass)) WallpaperShare.picture(appContext, liquidCfg.wallpaperStamp) else null
    }
    // Blurred copies are made once per picture / frost value, off the main thread, and shared by every glass surface
    // (and by home and the Cahangir pages, which are two windows: one copy in memory, not two).
    LaunchedEffect(ownWallpaper, liquidCfg.frost) {
        val bmp = ownWallpaper
        liquidBackdrop.sharp = bmp
        if (bmp == null) { liquidBackdrop.blurs = emptyList(); return@LaunchedEffect }
        val dm = appContext.resources.displayMetrics
        val radiiPx = com.cahangir.launcher.designsystem.liquidBlurRadiiDp(liquidCfg).map { it * dm.density }
        liquidBackdrop.blurs = WallpaperShare.blurs(bmp, radiiPx) {
            com.cahangir.launcher.designsystem.buildBlurs(bmp.asAndroidBitmap(), maxOf(dm.widthPixels, dm.heightPixels), radiiPx)
        }
    }
    val liquidEnv = remember(liquidCfg, ownWallpaper) {
        com.cahangir.launcher.designsystem.LiquidEnv(liquidCfg, liquidBackdrop, ownWallpaper != null)
    }
    CahangirTheme(tokens) {
        androidx.compose.runtime.CompositionLocalProvider(com.cahangir.launcher.designsystem.LocalLiquid provides liquidEnv) {
            Box(Modifier.fillMaxSize()) {
                ownWallpaper?.let { com.cahangir.launcher.designsystem.LiquidWallpaper(it, liquidBackdrop) }
                content()
            }
        }
    }
}

@Composable
private fun LauncherContent(vm: LauncherViewModel, cahangir: CahangirViewModel, wallpaperPrimary: Int?) {
    val config by vm.config.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val appsLoaded by vm.appsLoaded.collectAsStateWithLifecycle()
    val dockApps by vm.dockApps.collectAsStateWithLifecycle()
    val dockSuggestion by vm.dockSuggestion.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val pendingLaunch by vm.pendingLaunch.collectAsStateWithLifecycle()
    val activeMode by vm.activeMode.collectAsStateWithLifecycle()
    val modeOverride by vm.modeOverride.collectAsStateWithLifecycle()
    val now by rememberMinuteClock()
    val livePass by vm.guardPass.collectAsStateWithLifecycle()
    val recentApps by vm.recentApps.collectAsStateWithLifecycle()
    val desktopEntries by vm.desktopEntries.collectAsStateWithLifecycle()
    // During an emergency exit the Focus clock stands still; home shows it as it was when the exit started.
    val shownFocus = com.cahangir.launcher.core.guard.GuardRules.shownFocus(focus, livePass, now)
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.messages.collect { msg ->
            val text = if (msg.arg != null) context.getString(msg.text, msg.arg) else context.getString(msg.text)
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    // A command reply that needs the phone: replan with the local planner, or open a page.
    LaunchedEffect(cahangir) {
        cahangir.commandEvents.collect { action ->
            when (action) {
                is com.cahangir.launcher.core.cahangir.Command.Action.PlanUpkeep -> Unit // handled by the repository after sync
                else -> { vm.closeVoice(); PageRequests.pageFor(action)?.let(vm::openPage) }
            }
        }
    }

    // Adding a widget: the system's bind permission dialog, then the widget's own setup screen.
    val widgetStep by vm.widgetStep.collectAsStateWithLifecycle()
    val bindWidget = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { r -> vm.onWidgetBound(r.resultCode == android.app.Activity.RESULT_OK) }
    LaunchedEffect(widgetStep) {
        when (val step = widgetStep) {
            is LauncherViewModel.WidgetStep.Bind -> runCatching { bindWidget.launch(step.intent) }.onFailure { vm.onWidgetBound(false) }
            is LauncherViewModel.WidgetStep.Configure -> {
                val activity = context as? android.app.Activity
                if (activity == null || !vm.widgets.startConfiguration(activity, step.id)) vm.onWidgetConfigured(false)
            }
            null -> Unit
        }
    }

    // Always enabled: on Home it swallows Back so the launcher never finishes.
    BackHandler { vm.back() }
    // Over it, while a hub page is open: the predictive Back gesture draws its progress on that page (it shrinks and
    // follows the finger), committing closes it, cancelling springs it back. The gesture itself is the system's.
    val backPeek = rememberBackPeek()
    val hubForBack by vm.hubStack.collectAsStateWithLifecycle()
    androidx.activity.compose.PredictiveBackHandler(enabled = hubForBack.isNotEmpty()) { events ->
        val page = hubForBack.lastOrNull()
        try {
            var started = false
            events.collect { e -> if (!started) { backPeek.start(page, e); started = true } else backPeek.move(e) }
            vm.back()
            backPeek.committed()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            backPeek.cancel()
            throw e
        }
    }

    val c = config ?: return // Config loads in a few ms; the wallpaper shows meanwhile.
    val panelApps by vm.panelApps.collectAsStateWithLifecycle()
    val membership by vm.membership.collectAsStateWithLifecycle()
    val expansion = remember { AppsExpansion() }
    val lineOn = c.line.enabled
    val appsOpen = screen == Screen.Apps
    LaunchedEffect(appsOpen, lineOn) {
        if (!appsOpen) vm.clearSearchRequest()
        // On the one-line home All apps is a page, not a panel that opens over home.
        if (lineOn) { vm.takeInstantClose(); expansion.closeNow() } else if (!appsOpen && vm.takeInstantClose()) expansion.closeNow() else expansion.animateTo(appsOpen)
    }
    // Leaving the launcher (an app opened) drops the keyboard focus, e.g. of the All apps search. Otherwise Android
    // gives the focused search field the keyboard again when the launcher window regains focus on the way back home,
    // and a quick swipe out of an app could bring the keyboard up over the home screen (user report 2026-12-19).
    // The manifest's stateAlwaysHidden keeps the window itself from opening the keyboard on focus as well.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
        onStopOrDispose { focusManager.clearFocus(force = true) }
    }
    val startWithSearch by vm.appsSearch.collectAsStateWithLifecycle()

    val classic by rememberUpdatedState(!lineOn)
    val prepareApps = remember(expansion) { { fromPanel: Boolean -> if (classic) expansion.prepare(fromPanel) } }
    val arranging by vm.arranging.collectAsStateWithLifecycle()
    val folderPrompt by vm.folderPrompt.collectAsStateWithLifecycle()
    val appsCallbacks = remember(vm) {
        AppsScreenCallbacks(
            close = vm::back,
            sort = vm::setAppSort,
            settings = { vm.openEditor(EditorSection.APPLICATIONS) },
            setArranging = vm::setArranging,
            move = vm::moveGridItem,
            deleteFolder = vm::requestDeleteFolder,
            drop = vm::dropOnGridItem,
            update = vm::updateApplications,
            dropHome = vm::dropFromApps,
            folderHome = vm::toggleFolderHome,
            openPlan = vm::openPlan,
            say = vm::say,
        )
    }
    val actions = remember(vm, expansion) {
        AppActions(
            launch = { vm.requestLaunch(it) },
            launchFrom = { entry, from -> vm.requestLaunch(entry, from) },
            launchesAtOnce = vm::launchesAtOnce,
            addToDock = vm::addToDock,
            removeFromDock = { vm.removeFromDock(it.key) },
            addToPanel = vm::addToPanel,
            removeFromPanel = { vm.removeFromPanel(it.key) },
            addToDesktop = vm::addToDesktop,
            removeFromDesktop = vm::removeFromDesktop,
            toggleHidden = vm::toggleHidden,
            createFolder = vm::requestCreateFolder,
            chooseFolder = vm::requestChooseFolder,
            removeFromFolder = vm::removeFromFolder,
            arrange = {
                if (!expansion.isVisible) prepareApps(false)
                vm.setArranging(true)
            },
            toggleDistracting = { vm.toggleDistracting(it.key.packageName) },
            openInfo = vm::openAppInfo,
            loadShortcuts = vm::loadShortcuts,
            shortcutIcon = vm::shortcutIcon,
            startShortcut = vm::startShortcut,
            toggleSwipeShortcut = vm::toggleSwipeShortcut,
            openSwipeShortcut = vm::openSwipeShortcut,
            swipeChoices = vm::swipeChoices,
            setSwipeAction = vm::setSwipeAction,
            otherApps = { vm.apps.value },
            whatsApp = vm::hasWhatsApp,
            canUninstall = vm::canUninstall,
            uninstall = vm::requestUninstall,
            toggleGame = vm::toggleGame,
        )
    }
    // Gestures read the newest settings at the moment they fire (the callbacks themselves are made once).
    val gestureConfig by rememberUpdatedState(c.gestures)
    val gestureContext = LocalContext.current
    val homeCallbacks = remember(vm, expansion) {
        HomeCallbacks(
            openApps = { fromPanel ->
                prepareApps(fromPanel)
                vm.navigate(Screen.Apps)
            },
            openEditor = vm::openEditor,
            openFocus = vm::openFocusPage,
            openAssistant = vm::openAssistant,
            startFocus = vm::startFocus,
            pauseFocus = vm::pauseFocus,
            resumeFocus = vm::resumeFocus,
            endFocus = vm::stopFocus,
            openTools = vm::openTools,
            openCahangirMenu = vm::openCahangirMenu,
            openVoice = vm::openVoice,
            openPlan = vm::openPlan,
            openTasks = vm::openTasks,
            openCalendar = vm::openCalendar,
            openTimetable = vm::openTimetable,
            startBlock = vm::startBlock,
            chooseMode = vm::chooseMode,
            gesture = { g ->
                runHomeGesture(gestureConfig.setup(g), gestureContext, vm) {
                    prepareApps(false)
                    vm.navigate(Screen.Apps)
                }
            },
            layoutLocked = { vm.say(R.string.layout_locked_notice) },
            planTomorrow = {
                PageRequests.post(Hub.Plan, PageRequests.Request.Day(System.currentTimeMillis() + 86_400_000L))
                vm.openPlan()
            },
            moveOpenToTomorrow = {
                // Only a proposal: the plan opens on its preview, and nothing moves until Confirm.
                PageRequests.post(Hub.Plan, PageRequests.Request.Day(System.currentTimeMillis() + 86_400_000L))
                PageRequests.post(Hub.Plan, PageRequests.Request.Replan(com.cahangir.launcher.core.cahangir.jsonObjectOf("type" to "move_unfinished", "to" to "tomorrow")))
                vm.openPlan()
            },
            toggleSection = vm::toggleHomeSection,
        )
    }
    val hubContext = LocalContext.current
    val hubActions = remember(vm, expansion) {
        HubActions(
            close = vm::closeHub,
            addModule = vm::addModuleToHome,
            removeModule = vm::removeModuleFromHome,
            editLayout = { vm.openEditor(EditorSection.MODULES) },
            openSection = vm::openEditor,
            openSettings = vm::openSettings,
            openWidgets = vm::openWidgets,
            openWallpaper = { vm.closeHub(); SystemActions.openWallpaperPicker(hubContext) },
            openGames = {
                vm.closeHub()
                vm.requestGames()
                prepareApps(false)
                vm.navigate(Screen.Apps)
            },
            openFocus = { vm.closeHub(); vm.openFocusPage() },
            toggleLock = { locked -> vm.setLayoutLocked(locked) },
            setLine = vm::setLineHome,
        )
    }
    val hub by vm.hub.collectAsStateWithLifecycle()
    val cahangirInfo by vm.cahangirInfo.collectAsStateWithLifecycle()
    val voiceOpen by vm.voiceOpen.collectAsStateWithLifecycle()
    val startInGames by vm.appsInGames.collectAsStateWithLifecycle()
    val editorActions = remember(vm) {
        EditorActions(
            edit = vm::editDraft,
            select = vm::selectEditorSection,
            undo = vm::undoEdit,
            redo = vm::redoEdit,
            save = vm::saveEditor,
            cancel = vm::cancelEditor,
            openFocus = vm::openFocusPage,
            backupText = vm::backupText,
            restoreBackup = vm::restoreBackup,
            say = vm::say,
        )
    }
    // Today's plan on home (the day widgets, day modes and the mindful pause), refreshed while home is in front
    // (and every 15 minutes there). Nothing that needs it on = no plan requests at all.
    val dayWidgets = c.home.modules.any { it.visible && it.moduleType?.cahangir == true }
    val lessonWidget = lineOn || c.home.modules.any { it.visible && it.moduleType == ModuleType.NEXT_LESSON }
    // The dial is the day, so the one-line home always reads the plan.
    val planAware = lineOn || dayWidgets || c.modes.enabled || (c.pause.enabled && c.pause.duringBlocks)
    val workspace by cahangir.workspace.collectAsStateWithLifecycle()
    // What universal search can find in the plan: this week's blocks and the upcoming items.
    val planItems = remember(workspace) {
        workspace.week.flatMap { day -> day.spans.map { com.cahangir.launcher.core.search.PlanItem(day.date, it.startMin, it.title, it.kind) } } +
            workspace.upcoming.map { com.cahangir.launcher.core.search.PlanItem(it.date, null, it.title, it.kind) }
    }
    val glanceScope = rememberCoroutineScope()
    if (planAware) LifecycleResumeEffect(Unit) {
        cahangir.onPageOpened()
        // Coming back home is when the next tap comes: the plan is looked at after a short wait, and counted again only
        // when something in it can have changed (refreshForHome).
        val job = glanceScope.launch {
            // First what is needed for the screen itself; after a new start the plan is already there as it was last time.
            delay(if (cahangir.workspace.value.loaded) GLANCE_RESUME_WAIT_MS else GLANCE_START_WAIT_MS)
            cahangir.refreshForHome(lessonWidget)?.join()
            launch {
                cahangir.revision.drop(1).collectLatest { delay(GLANCE_RESUME_WAIT_MS); cahangir.refreshForHome(lessonWidget)?.join() }
            }
            while (true) { delay(GLANCE_REFRESH_MS); cahangir.refreshForHome(lessonWidget)?.join() }
        }
        onPauseOrDispose { job.cancel() }
    }
    // Midnight passed with home in front.
    val today = remember(now) { java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
    LaunchedEffect(today) { if (planAware && cahangir.workspace.value.loaded) cahangir.refreshForHome(lessonWidget) }
    val homeGlance = workspace.today?.takeIf { planAware && it.date == java.time.LocalDate.now() }?.let { d ->
        val t = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
        HomeGlance.of(d, t.hour * 60 + t.minute)
    }
    LaunchedEffect(homeGlance, now) { vm.updateDay(homeGlance, now) }
    // The Cahangir list widgets (Next lesson, Tasks, Birthdays & holidays): what they read, handed down to home.
    val homeTasks by cahangir.tasks.collectAsStateWithLifecycle()
    val homeLessons by cahangir.upcomingLessons.collectAsStateWithLifecycle()
    LaunchedEffect(lessonWidget) { if (lessonWidget) cahangir.refreshLessons() }
    val cahangirHome = remember(homeTasks, homeLessons, workspace) {
        com.cahangir.launcher.feature.home.CahangirHomeData(
            lessons = homeLessons,
            tasks = homeTasks,
            occasions = workspace.upcoming.takeIf { workspace.loaded }?.map {
                com.cahangir.launcher.feature.home.Occasion(it.date, it.title, it.kind == "birthday")
            },
        )
    }
    val manualMode = modeOverride?.let { it.untilMillis > now } == true
    val dayModeUi = DayModeUi(activeMode, manualMode, c.modes.showChip)
    val homeArrange by vm.homeArrange.collectAsStateWithLifecycle()
    val itemActions = remember(vm, homeArrange) {
        HomeItemActions(
            arranging = homeArrange,
            onArrange = vm::arrangeOnHome,
            onMove = vm::moveHomeItem,
            onResize = vm::resizeHomeItem,
            onRemove = vm::removeHomeItem,
            onSettings = { section -> vm.arrangeOnHome(null); vm.openEditor(section) },
        )
    }
    // Customise works on the pages; every other section still marks and moves what it edits on the home grid.
    val editing = editor?.takeIf { it.section != EditorSection.LINE || !lineOn }?.let { e ->
        HomeEditing(selected = e.section, onSelect = vm::selectEditorSection, onMove = vm::moveModule, onResize = vm::resizeModule,
            onAddPage = vm::addHomePage)
    }

    // Overlays are translucent so the wallpaper still shows; the home *content* fades out under
    // them so its text never ghosts through Applications or Focus. Draw-phase only (no recomposition).
    val focusCover by animateFloatAsState(
        if (hub in FULL_PAGES) 1f else 0f, tween(Motion.MEDIUM), label = "focusCover",
    )
    // The home grid and All apps, the same two screens for both homes: the classic one stacks them, the one-line home
    // stands them on its pages.
    val board: @Composable (active: Boolean) -> Unit = {
        androidx.compose.runtime.CompositionLocalProvider(com.cahangir.launcher.feature.home.LocalCahangirHome provides cahangirHome) {
        HomeScreen(
            config = c,
            focus = shownFocus,
            dockApps = dockApps,
            dockSuggestion = dockSuggestion,
            panelApps = panelApps,
            membership = membership,
            nowMillis = now,
            actions = actions,
            callbacks = homeCallbacks,
            expansion = expansion,
            embedded = lineOn,
            editing = editing,
            // The layout lock: no item menus (arrange / remove) and no icon dragging on home.
            itemActions = itemActions.takeIf { !c.lockLayout },
            glance = homeGlance,
            onDropIcon = if (c.lockLayout) null else vm::dropHomeIcon,
            dayMode = dayModeUi,
            wrapUp = workspace.wrapUp.takeIf { planAware },
            desktop = com.cahangir.launcher.feature.home.DesktopActions(
                entryOf = { k -> desktopEntries[k] },
                folderName = { id -> c.applications.folders.firstOrNull { it.id == id }?.name },
                move = vm::moveDesktopIcons,
                remove = { ids ->
                    // Files this desktop made go with their icon (they live nowhere else); picked files stay where they are.
                    c.home.desktop.filter { it.id in ids && it.uri != null && com.cahangir.launcher.data.apps.DesktopFiles.isOwn(context, it.uri) }
                        .forEach { com.cahangir.launcher.data.apps.DesktopFiles.delete(context, it.uri!!) }
                    vm.removeDesktopIcons(ids)
                },
                openFile = { icon -> vm.openDesktopFile(icon) { uri, mime -> com.cahangir.launcher.data.apps.DesktopFiles.openElsewhere(context, uri, mime) } },
                isOwnFile = { uri -> com.cahangir.launcher.data.apps.DesktopFiles.isOwn(context, uri) },
                newFile = { kind, at ->
                    val base = context.getString(if (kind == com.cahangir.launcher.core.model.NewFiles.DOCX) R.string.desktop_new_docx_name else R.string.desktop_new_txt_name)
                    val made = com.cahangir.launcher.data.apps.DesktopFiles.create(context, kind, base)
                    if (made != null) vm.addDesktopFile(made.first, made.second, com.cahangir.launcher.core.model.NewFiles.mime(kind), at)
                },
                rename = { icon, typed ->
                    val uri = icon.uri
                    if (uri != null && com.cahangir.launcher.data.apps.DesktopFiles.isOwn(context, uri)) {
                        com.cahangir.launcher.data.apps.DesktopFiles.rename(context, uri, typed)?.let { (u, n) -> vm.updateDesktopFile(icon.id, u, n) }
                    } else if (uri != null && typed.isNotBlank()) vm.updateDesktopFile(icon.id, uri, typed.trim())
                },
                dropOnFolder = vm::dropDesktopOnFolder,
                addFile = vm::addDesktopFile,
                newFolder = { at -> vm.newDesktopFolder(context.getString(R.string.folder_new_inside_name), at) },
                newWidget = vm::openWidgetsAt,
                newSection = vm::insertHomeSection,
                tidy = vm::tidyDesktop,
                setSnap = vm::setDesktopSnap,
                wallpaper = vm::openWallpaperPicker,
                lineHome = if (lineOn) null else ({ vm.setLineHome(true) }),
            ),
            recent = com.cahangir.launcher.feature.home.RecentStrip(
                apps = recentApps,
                usageAccess = remember(recentApps) { vm.hasUsageAccess() },
                onOpen = vm::refreshRecent,
                onUsageAccess = vm::openUsageSettings,
            ),
        )
    }
    }
    val grid: @Composable (com.cahangir.launcher.feature.apps.AppsStage?, active: Boolean) -> Unit = { stage, active ->
            ApplicationsScreen(
                apps = apps,
                loaded = appsLoaded,
                config = c.applications,
                membership = membership,
                actions = actions,
                expansion = expansion,
                open = active,
                stage = stage,
                arranging = arranging,
                callbacks = appsCallbacks,
                startInGames = startInGames,
                startWithSearch = startWithSearch,
                homeDrop = c.applications.dropToHome && !c.lockLayout,
                search = c.search,
                planItems = planItems,
            )
    }
    // Open folders, wherever their tile is. Home asked for from the launcher itself folds them up; from an app they are gone.
    val folders = LocalFolders.current
    val folderActions = remember(vm) {
        FolderActions(
            rename = vm::renameFolder, delete = vm::requestDeleteFolder,
            createInside = { vm.createSubfolder(it, context.getString(R.string.folder_new_inside_name)) },
            unnest = vm::unnestFolder, move = vm::moveInFolder, moveTo = vm::moveToFolder, takeOut = vm::takeOutOfHomeFolder,
        )
    }
    val homeKey by vm.homeKey.collectAsStateWithLifecycle()
    LaunchedEffect(homeKey, editor != null) { if (homeKey.instant) folders?.drop() else folders?.closeAll() }
    // Which page Customise changes, whether "Hey Cahangir" may listen on the page in front, and a question typed on
    // Cahangir's page (its answer opens in the panel).
    var linePage by rememberSaveable { mutableStateOf("home") }
    var lineWanted by remember { mutableStateOf<String?>(null) }
    var lineListens by remember { mutableStateOf(true) }
    var asked by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        if (lineOn) Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = 1f - focusCover }) {
            LineHome(
                vm, cahangir,
                LineHomeData(
                    config = c, now = now, focus = shownFocus, apps = apps, dockApps = dockApps, suggestion = dockSuggestion,
                    membership = membership,
                    recent = com.cahangir.launcher.feature.home.RecentStrip(
                        apps = recentApps, usageAccess = remember(recentApps) { vm.hasUsageAccess() },
                        onOpen = vm::refreshRecent, onUsageAccess = vm::openUsageSettings,
                    ),
                    dayMode = dayModeUi, workspace = workspace, planItems = planItems, section = editor?.section,
                    clear = hub == Hub.None && !voiceOpen && !asked && widgetStep == null && folderPrompt == null,
                    folder = folders?.isOpen == true,
                ),
                actions, homeCallbacks,
                onAsk = { words -> if (!vm.openAppByWords(words)) { cahangir.send(words); asked = true } },
                onFront = { linePage = it }, wanted = lineWanted, onWanted = { lineWanted = null }, onListening = { lineListens = it },
                board = board, grid = { stage, active -> grid(stage, active) },
            )
        } else {
        // Home is gone before the Applications content appears (revealContent), so the two grids never overlap mid-swipe.
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = 1f - maxOf((expansion.progress.value * 2.5f).coerceAtMost(1f), focusCover)
            // Applications leaving through the top (an upward swipe home): home rises in after it from just below.
            if (expansion.exitUp) translationY = expansion.progress.value * size.height * 0.05f
        }) {
            board(true)
        }
        }

        if (folders != null) FolderWindows(folders, c.applications, apps, membership, actions, folderActions)

        AnimatedVisibility(visible = editor != null, enter = enterSheet, exit = exitSheet) {
            val e = editor
            if (e != null) {
                HomeEditorPanel(
                    session = e.session,
                    section = e.section,
                    apps = apps,
                    wallpaperPrimary = wallpaperPrimary,
                    actions = editorActions,
                    preview = EditorPreview(dockApps, panelApps, membership, actions),
                    linePage = linePage, onLinePage = { lineWanted = it },
                )
            }
        }

        // Applications stays composed once the app list is loaded, so a swipe up only moves the reveal: composing the grid
        // on the gesture's first frame cost a 60-90 ms frame on the S25. While hidden it draws nothing (alpha 0) and sits
        // under home (zIndex -1), so it never takes a touch.
        val appsShown = expansion.isVisible || appsOpen
        if (!lineOn && (appsShown || appsLoaded)) Box(Modifier.zIndex(if (appsShown) 0f else -1f).graphicsLayer { alpha = if (appsShown) 1f else 0f }) {
            grid(null, appsOpen)
        }
        AnimatedVisibility(visible = hub == Hub.Tools, modifier = Modifier.backPeek(backPeek, Hub.Tools), enter = enterSheet, exit = exitSheet) {
            ToolsSheet(c, hubActions)
        }
        AnimatedVisibility(visible = hub == Hub.Settings, modifier = Modifier.backPeek(backPeek, Hub.Settings), enter = enterPanel, exit = exitPanel) {
            SettingsPage(hubActions, lineOn, onBack = vm::back)
        }
        AnimatedVisibility(visible = hub == Hub.Widgets, modifier = Modifier.backPeek(backPeek, Hub.Widgets), enter = enterPanel, exit = exitPanel) {
            com.cahangir.launcher.feature.hub.WidgetsPage(
                host = vm.widgets,
                placed = c.home.widgets,
                onAdd = vm::addWidget,
                onRemove = vm::removeWidget,
                onBack = vm::back,
                gridColumns = c.home.gridColumns,
                gridRows = c.home.gridRows,
                cahangir = com.cahangir.launcher.feature.hub.CahangirWidgetChoices(
                    onHome = c.home.modules.filter { it.visible }.mapNotNull { it.moduleType }.toSet(),
                    add = vm::addModuleToHome,
                    remove = vm::removeModuleFromHome,
                ),
            )
        }
        // Calendar and the other Cahangir pages open in their own windows (CahangirPagesActivity), so each shows in Recents
        // and comes back where it was left; home hands the pages over and goes back to itself.
        LaunchedEffect(hub) {
            if (hub.opensAway) {
                val pages = vm.handOffPages()
                pages.lastOrNull()?.let { CahangirPagesActivity.open(hubContext, it) }
            }
        }
        // Cahangir menu and the explanation page of an entry that has no screen yet.
        AnimatedVisibility(visible = hub == Hub.Cahangir, modifier = Modifier.backPeek(backPeek, Hub.Cahangir), enter = enterSheet, exit = exitSheet) {
            val connection by cahangir.connection.collectAsStateWithLifecycle()
            val ws by cahangir.workspace.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) { cahangir.onPageOpened(); cahangir.refreshWorkspace() }
            val glance = ws.today?.let { d ->
                val nowMin = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
                com.cahangir.launcher.feature.cahangir.CalendarGlance(
                    freeMinutes = d.freeMinutes, dayOff = !d.hasWaking,
                    next = d.spans.filter { it.kind != "free" && it.startMin >= nowMin }.minByOrNull { it.startMin }
                        ?.let { "%02d:%02d %s".format(it.startMin / 60, it.startMin % 60, it.title).trim() },
                )
            }
            CahangirMenuSheet(connected = connection is Connection.Paired, glance = glance, onDestination = vm::openCahangirDestination, onClose = vm::closeHub)
        }
        AnimatedVisibility(visible = hub == Hub.CahangirInfo, modifier = Modifier.backPeek(backPeek, Hub.CahangirInfo), enter = enterPanel, exit = exitPanel) {
            cahangirInfo?.let { CahangirInfoPage(it, onBack = vm::back) }
        }
        folderPrompt?.let { prompt ->
            FolderPromptDialog(
                prompt = prompt,
                folders = c.applications.folders,
                onCreate = vm::createFolder,
                onAddTo = vm::addToFolder,
                onRename = vm::renameFolder,
                onDelete = vm::deleteFolder,
                onNewFolderFor = vm::requestCreateFolder,
                onDismiss = vm::dismissFolderPrompt,
            )
        }
        // "Hey Cahangir" listens only on the bare home screen (wake/HomeWake.kt): any page, panel, the app drawer,
        // or the editor stops it. A wake opens the voice panel. (panelUsesMic is for the background groundwork,
        // wake/WakeService.kt, which leaves the microphone to this panel; the pages say so themselves.)
        val homeShown = screen == Screen.Home && hub == Hub.None && !voiceOpen && editor == null &&
            widgetStep == null && !asked && (!lineOn || lineListens)
        LaunchedEffect(homeShown) { com.cahangir.launcher.wake.WakeBus.homeShown(homeShown) }
        LaunchedEffect(voiceOpen) { com.cahangir.launcher.wake.WakeBus.panelUsesMic(voiceOpen) }
        LaunchedEffect(Unit) { com.cahangir.launcher.wake.WakeBus.wakes.collect { vm.openVoiceFromWake() } }
        if (voiceOpen) {
            AssistantPanel(cahangir, onDismiss = vm::closeVoice, startWithVoice = true, openApp = vm::openAppByWords)
        } else if (asked) {
            AssistantPanel(cahangir, onDismiss = { asked = false }, openApp = vm::openAppByWords)
        }

        // The warm evening dim over the launcher (never over other apps): it grows after the evening starts and ends in
        // the morning. Draw-only: it takes no touches and no accessibility focus. Off while the editor shows true colors.
        val dimTarget = if (editor != null) 0f else {
            val t = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
            com.cahangir.launcher.core.cahangir.Evening.dimLevel(c.evening, c.modes.eveningStartMin, t.hour * 60 + t.minute,
                manualEvening = manualMode && activeMode == com.cahangir.launcher.core.config.DayMode.EVENING)
        }
        val dim by animateFloatAsState(dimTarget, tween(1200), label = "eveningDim")
        if (dim > 0.001f) Box(Modifier.fillMaxSize().drawBehind { drawRect(EVENING_DIM_COLOR, alpha = dim) })

        MindfulPause(pendingLaunch, onOpen = vm::confirmPendingLaunch, onStay = vm::dismissPendingLaunch)
        // A locked Focus session or a used-up daily limit: why the app didn't open, with the emergency exit.
        val guardBlock by vm.guardBlock.collectAsStateWithLifecycle()
        val blockSettings by vm.guardSettings.collectAsStateWithLifecycle()
        com.cahangir.launcher.feature.focus.GuardBlockPopup(
            block = guardBlock,
            entryOf = { pkg -> apps.firstOrNull { it.key.packageName == pkg } },
            passMinutes = blockSettings.passMinutes,
            focusFraction = shownFocus.remainingFraction(now),
            onBack = vm::dismissBlock,
            onEmergency = vm::emergencyExit,
        )
        if (editor?.confirmDiscard == true) {
            AlertDialog(
                onDismissRequest = vm::keepEditing,
                containerColor = CahangirColors.SurfaceRaised,
                title = { Text(stringResource(R.string.editor_discard_title)) },
                text = { Text(stringResource(R.string.editor_discard_body)) },
                confirmButton = { TextButton(onClick = vm::confirmDiscard) { Text(stringResource(R.string.editor_discard)) } },
                dismissButton = { TextButton(onClick = vm::keepEditing) { Text(stringResource(R.string.editor_keep_editing)) } },
            )
        }
    }
}

private const val GLANCE_REFRESH_MS = 30 * 60_000L
private const val GLANCE_START_WAIT_MS = 2_500L
private const val GLANCE_RESUME_WAIT_MS = 900L

/** A deep amber: over the screen it both dims and warms (less blue light from this launcher in the evening). */
private val EVENING_DIM_COLOR = androidx.compose.ui.graphics.Color(0xFF2A1300)

/**
 * The launcher's own wallpaper and its blurred copies, shared by every window of the app (home and the Cahangir pages),
 * so the picture is decoded and blurred once. Keyed by the wallpaper's stamp and the blur radii.
 */
internal object WallpaperShare {
    private val lock = kotlinx.coroutines.sync.Mutex()
    private var stamp: Long? = null
    private var picture: androidx.compose.ui.graphics.ImageBitmap? = null
    private var blurKey: Pair<androidx.compose.ui.graphics.ImageBitmap, List<Float>>? = null
    private var blurs: List<Pair<Float, androidx.compose.ui.graphics.ImageBitmap>> = emptyList()

    suspend fun picture(context: android.content.Context, wallpaperStamp: Long): androidx.compose.ui.graphics.ImageBitmap? = lock.withLock {
        if (stamp == wallpaperStamp && picture != null) return@withLock picture
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.cahangir.launcher.data.wallpaper.OwnWallpaper.load(context) }
        stamp = wallpaperStamp; picture = loaded; blurKey = null; blurs = emptyList()
        loaded
    }

    suspend fun blurs(
        picture: androidx.compose.ui.graphics.ImageBitmap, radiiPx: List<Float>,
        build: () -> List<Pair<Float, androidx.compose.ui.graphics.ImageBitmap>>,
    ): List<Pair<Float, androidx.compose.ui.graphics.ImageBitmap>> = lock.withLock {
        val key = picture to radiiPx
        if (blurKey == key) return@withLock blurs
        val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { build() }
        blurKey = key; blurs = made
        made
    }
}
