package com.cahangir.launcher.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.cahangir.launcher.designsystem.Motion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.ThemeResolver
import com.cahangir.launcher.feature.apps.AppsExpansion
import com.cahangir.launcher.feature.apps.ApplicationsScreen
import com.cahangir.launcher.feature.apps.AppsScreenCallbacks
import com.cahangir.launcher.feature.apps.FolderPromptDialog
import com.cahangir.launcher.feature.editor.EditorPreview
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.feature.home.HomeCallbacks
import com.cahangir.launcher.feature.editor.EditorActions
import com.cahangir.launcher.feature.editor.HomeEditorPanel
import com.cahangir.launcher.feature.focus.FocusScreen
import com.cahangir.launcher.feature.home.HomeEditing
import com.cahangir.launcher.feature.home.HomeScreen
import com.cahangir.launcher.feature.hub.HubActions
import com.cahangir.launcher.feature.hub.SettingsPage
import com.cahangir.launcher.feature.hub.ToolsSheet
import com.cahangir.launcher.core.system.SystemActions

/** Hub pages that cover home completely (home content fades out under them). */
private val FULL_PAGES = setOf(Hub.Widgets, Hub.Workspace, Hub.Settings, Hub.CahangirInfo, Hub.Tasks, Hub.Devices, Hub.Status, Hub.Memory, Hub.Plan, Hub.Alarms, Hub.Timetable)

private val enterPanel = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 12 }
private val exitPanel = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 12 }
private val enterSheet = fadeIn(tween(140)) + slideInVertically(tween(220)) { it / 3 }
private val exitSheet = fadeOut(tween(120)) + slideOutVertically(tween(180)) { it / 3 }

@Composable
fun LauncherApp(vm: LauncherViewModel, cahangir: CahangirViewModel) {
    val config by vm.config.collectAsStateWithLifecycle()
    val wallpaperPrimary by vm.wallpaperPrimary.collectAsStateWithLifecycle()
    val wallpaperDarkText by vm.wallpaperDarkText.collectAsStateWithLifecycle()
    val themeConfig = config?.theme ?: ThemeConfig()
    val tokens = remember(themeConfig, wallpaperPrimary, wallpaperDarkText) { ThemeResolver.resolve(themeConfig, wallpaperPrimary, wallpaperDarkText) }
    CahangirTheme(tokens) { LauncherContent(vm, cahangir, wallpaperPrimary) }
}

@Composable
private fun LauncherContent(vm: LauncherViewModel, cahangir: CahangirViewModel, wallpaperPrimary: Int?) {
    val config by vm.config.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val appsLoaded by vm.appsLoaded.collectAsStateWithLifecycle()
    val dockApps by vm.dockApps.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val assistantOpen by vm.assistantOpen.collectAsStateWithLifecycle()
    val pendingLaunch by vm.pendingLaunch.collectAsStateWithLifecycle()
    val now by rememberMinuteClock()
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
                is com.cahangir.launcher.core.cahangir.Command.Action.Replan -> {
                    vm.closeAssistant(); vm.closeVoice(); vm.openCommandTarget("plan")
                    action.change?.let(cahangir::proposeReplan) ?: cahangir.proposePlan()
                }
                is com.cahangir.launcher.core.cahangir.Command.Action.Open -> {
                    vm.closeAssistant(); vm.closeVoice(); vm.openCommandTarget(action.target)
                }
                is com.cahangir.launcher.core.cahangir.Command.Action.PlanUpkeep -> Unit // handled by the repository after sync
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

    val c = config ?: return // Config loads in a few ms; the wallpaper shows meanwhile.
    val panelApps by vm.panelApps.collectAsStateWithLifecycle()
    val membership by vm.membership.collectAsStateWithLifecycle()
    val expansion = remember { AppsExpansion() }
    val appsOpen = screen == Screen.Apps
    LaunchedEffect(appsOpen) { expansion.animateTo(appsOpen) }

    val arranging by vm.arranging.collectAsStateWithLifecycle()
    val folderPrompt by vm.folderPrompt.collectAsStateWithLifecycle()
    val appsCallbacks = remember(vm) {
        AppsScreenCallbacks(
            close = vm::back,
            sort = vm::setAppSort,
            settings = { vm.openEditor(EditorSection.APPLICATIONS) },
            setArranging = vm::setArranging,
            move = vm::moveGridItem,
            renameFolder = vm::requestRenameFolder,
            deleteFolder = vm::requestDeleteFolder,
            drop = vm::dropOnGridItem,
        )
    }
    val actions = remember(vm, expansion) {
        AppActions(
            launch = vm::requestLaunch,
            addToDock = vm::addToDock,
            removeFromDock = { vm.removeFromDock(it.key) },
            addToPanel = vm::addToPanel,
            removeFromPanel = { vm.removeFromPanel(it.key) },
            toggleHidden = vm::toggleHidden,
            createFolder = vm::requestCreateFolder,
            chooseFolder = vm::requestChooseFolder,
            removeFromFolder = vm::removeFromFolder,
            arrange = {
                if (!expansion.isVisible) expansion.prepare(false)
                vm.setArranging(true)
            },
            toggleDistracting = { vm.toggleDistracting(it.key.packageName) },
            openInfo = vm::openAppInfo,
            loadShortcuts = vm::loadShortcuts,
            shortcutIcon = vm::shortcutIcon,
            startShortcut = vm::startShortcut,
            canUninstall = vm::canUninstall,
            uninstall = vm::requestUninstall,
            toggleGame = vm::toggleGame,
        )
    }
    val homeCallbacks = remember(vm, expansion) {
        HomeCallbacks(
            openApps = { fromPanel ->
                expansion.prepare(fromPanel)
                vm.navigate(Screen.Apps)
            },
            openEditor = vm::openEditor,
            openFocus = { vm.navigate(Screen.Focus) },
            openAssistant = vm::openAssistant,
            startFocus = vm::startFocus,
            pauseFocus = vm::pauseFocus,
            resumeFocus = vm::resumeFocus,
            endFocus = vm::stopFocus,
            openTools = vm::openTools,
            openCahangirMenu = vm::openCahangirMenu,
            openVoice = vm::openVoice,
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
                expansion.prepare(false)
                vm.navigate(Screen.Apps)
            },
            openFocus = { vm.closeHub(); vm.navigate(Screen.Focus) },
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
            openFocus = { vm.navigate(Screen.Focus) },
        )
    }
    val editing = editor?.let { e ->
        HomeEditing(selected = e.section, onSelect = vm::selectEditorSection, onMove = vm::moveModule, onResize = vm::resizeModule)
    }

    // Overlays are translucent so the wallpaper still shows; the home *content* fades out under
    // them so its text never ghosts through Applications or Focus. Draw-phase only (no recomposition).
    val focusCover by animateFloatAsState(
        if (screen == Screen.Focus || hub in FULL_PAGES) 1f else 0f, tween(Motion.MEDIUM), label = "focusCover",
    )
    Box(Modifier.fillMaxSize()) {
        // Home is gone before the Applications content appears (revealContent), so the two grids never overlap mid-swipe.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - maxOf((expansion.progress.value * 2.5f).coerceAtMost(1f), focusCover) }) {
        HomeScreen(
            config = c,
            focus = focus,
            dockApps = dockApps,
            panelApps = panelApps,
            membership = membership,
            nowMillis = now,
            actions = actions,
            callbacks = homeCallbacks,
            expansion = expansion,
            editing = editing,
        )
        }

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
                )
            }
        }

        // Applications stays composed once the app list is loaded, so a swipe up only moves the reveal: composing the grid
        // on the gesture's first frame cost a 60-90 ms frame on the S25. While hidden it draws nothing (alpha 0) and sits
        // under home (zIndex -1), so it never takes a touch.
        val appsShown = expansion.isVisible || appsOpen
        if (appsShown || appsLoaded) Box(Modifier.zIndex(if (appsShown) 0f else -1f).graphicsLayer { alpha = if (appsShown) 1f else 0f }) {
            ApplicationsScreen(
                apps = apps,
                loaded = appsLoaded,
                config = c.applications,
                membership = membership,
                actions = actions,
                expansion = expansion,
                open = appsOpen,
                arranging = arranging,
                callbacks = appsCallbacks,
                startInGames = startInGames,
            )
        }
        AnimatedVisibility(visible = hub == Hub.Tools, enter = enterSheet, exit = exitSheet) {
            ToolsSheet(c, hubActions)
        }
        AnimatedVisibility(visible = hub == Hub.Settings, enter = enterPanel, exit = exitPanel) {
            SettingsPage(hubActions, onBack = vm::back)
        }
        AnimatedVisibility(visible = hub == Hub.Widgets, enter = enterPanel, exit = exitPanel) {
            com.cahangir.launcher.feature.hub.WidgetsPage(
                host = vm.widgets,
                placed = c.home.widgets,
                onAdd = vm::addWidget,
                onRemove = vm::removeWidget,
                onMove = vm::moveWidget,
                onHeight = vm::setWidgetHeight,
                onBack = vm::back,
            )
        }
        // The C logo opens the Workspace; its "More" key stacks the old Cahangir menu on top.
        AnimatedVisibility(visible = hub == Hub.Workspace, enter = enterPanel, exit = exitPanel) {
            com.cahangir.launcher.feature.cahangir.WorkspacePage(
                cahangir,
                onBack = vm::back,
                links = com.cahangir.launcher.feature.cahangir.WorkspaceLinks(
                    tasks = vm::openTasks,
                    plan = vm::openPlan,
                    timetable = vm::openTimetable,
                    alarms = vm::openAlarms,
                    devices = vm::openDevices,
                    more = vm::openCahangirMoreMenu,
                    command = vm::openAssistant,
                    voice = vm::openVoice,
                ),
            )
        }
        // Cahangir menu and the explanation page of an entry that has no screen yet.
        AnimatedVisibility(visible = hub == Hub.Cahangir, enter = enterSheet, exit = exitSheet) {
            val connection by cahangir.connection.collectAsStateWithLifecycle()
            CahangirMenuSheet(connected = connection is Connection.Paired, onDestination = vm::openCahangirDestination, onClose = vm::closeHub)
        }
        AnimatedVisibility(visible = hub == Hub.CahangirInfo, enter = enterPanel, exit = exitPanel) {
            cahangirInfo?.let { CahangirInfoPage(it, onBack = vm::back) }
        }
        AnimatedVisibility(visible = hub == Hub.Tasks, enter = enterPanel, exit = exitPanel) { TasksPage(cahangir, onBack = vm::back, onOpenPlan = vm::openPlan, onOpenAlarms = vm::openAlarms, onOpenTimetable = vm::openTimetable) }
        AnimatedVisibility(visible = hub == Hub.Plan, enter = enterPanel, exit = exitPanel) { com.cahangir.launcher.feature.cahangir.PlanPage(cahangir, onBack = vm::back, onOpenTimetable = vm::openTimetable) }
        AnimatedVisibility(visible = hub == Hub.Timetable, enter = enterPanel, exit = exitPanel) { com.cahangir.launcher.feature.cahangir.TimetablePage(cahangir, onBack = vm::back) }
        AnimatedVisibility(visible = hub == Hub.Alarms, enter = enterPanel, exit = exitPanel) { com.cahangir.launcher.feature.alarm.AlarmSettingsPage(cahangir, onBack = vm::back) }
        AnimatedVisibility(visible = hub == Hub.Devices, enter = enterPanel, exit = exitPanel) { DevicesPage(cahangir, onBack = vm::back) }
        AnimatedVisibility(visible = hub == Hub.Status, enter = enterPanel, exit = exitPanel) { StatusPage(cahangir, onBack = vm::back) }
        AnimatedVisibility(visible = hub == Hub.Memory, enter = enterPanel, exit = exitPanel) { MemoryPage(cahangir, onBack = vm::back) }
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
        AnimatedVisibility(visible = screen == Screen.Focus, enter = enterPanel, exit = exitPanel) {
            FocusScreen(
                focus = focus,
                nowMillis = now,
                apps = apps,
                onStart = vm::startFocus,
                onPause = vm::pauseFocus,
                onResume = vm::resumeFocus,
                onStop = vm::stopFocus,
                onToggleDistracting = vm::toggleDistracting,
                onBack = vm::back,
            )
        }
        if (assistantOpen) {
            AssistantPanel(cahangir, onDismiss = vm::closeAssistant)
        }
        if (voiceOpen) {
            AssistantPanel(cahangir, onDismiss = vm::closeVoice, startWithVoice = true)
        }

        pendingLaunch?.let { entry ->
            AlertDialog(
                onDismissRequest = vm::dismissPendingLaunch,
                containerColor = CahangirColors.SurfaceRaised,
                title = { Text(stringResource(R.string.focus_confirm_title)) },
                text = { Text(stringResource(R.string.focus_confirm_body, entry.label)) },
                confirmButton = { TextButton(onClick = vm::confirmPendingLaunch) { Text(stringResource(R.string.focus_open_anyway)) } },
                dismissButton = { TextButton(onClick = vm::dismissPendingLaunch) { Text(stringResource(R.string.focus_stay_focused)) } },
            )
        }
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
