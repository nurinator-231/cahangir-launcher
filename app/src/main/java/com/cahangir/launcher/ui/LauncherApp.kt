package com.cahangir.launcher.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.assistant.AssistantPanel
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.core.system.rememberMinuteClock
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.ThemeResolver
import com.cahangir.launcher.feature.drawer.AppDrawer
import com.cahangir.launcher.feature.editor.EditorActions
import com.cahangir.launcher.feature.editor.HomeEditorPanel
import com.cahangir.launcher.feature.focus.FocusScreen
import com.cahangir.launcher.feature.home.HomeEditing
import com.cahangir.launcher.feature.home.HomeScreen

private val enterPanel = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 12 }
private val exitPanel = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 12 }
private val enterSheet = fadeIn(tween(140)) + slideInVertically(tween(220)) { it / 3 }
private val exitSheet = fadeOut(tween(120)) + slideOutVertically(tween(180)) { it / 3 }

@Composable
fun LauncherApp(vm: LauncherViewModel) {
    val config by vm.config.collectAsStateWithLifecycle()
    val wallpaperPrimary by vm.wallpaperPrimary.collectAsStateWithLifecycle()
    val themeConfig = config?.theme ?: ThemeConfig()
    val tokens = remember(themeConfig, wallpaperPrimary) { ThemeResolver.resolve(themeConfig, wallpaperPrimary) }
    CahangirTheme(tokens) { LauncherContent(vm, wallpaperPrimary) }
}

@Composable
private fun LauncherContent(vm: LauncherViewModel, wallpaperPrimary: Int?) {
    val config by vm.config.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val appsLoaded by vm.appsLoaded.collectAsStateWithLifecycle()
    val dockApps by vm.dockApps.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val assistantOpen by vm.assistantOpen.collectAsStateWithLifecycle()
    val assistantReply by vm.assistantReply.collectAsStateWithLifecycle()
    val pendingLaunch by vm.pendingLaunch.collectAsStateWithLifecycle()
    val now by rememberMinuteClock()
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.messages.collect { msg ->
            val text = if (msg.arg != null) context.getString(msg.text, msg.arg) else context.getString(msg.text)
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    // Always enabled: on Home it swallows Back so the launcher never finishes.
    BackHandler { vm.back() }

    val c = config ?: return // Config loads in a few ms; the wallpaper shows meanwhile.
    val dockKeys = remember(dockApps) { dockApps.mapTo(HashSet()) { it.key } }
    val actions = remember(vm) {
        AppActions(
            launch = vm::requestLaunch,
            addToDock = vm::addToDock,
            removeFromDock = { vm.removeFromDock(it.key) },
            toggleDistracting = { vm.toggleDistracting(it.key.packageName) },
            openInfo = vm::openAppInfo,
        )
    }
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
    val editing = editor?.let { e -> HomeEditing(selected = e.section, onSelect = vm::selectEditorSection) }

    Box(Modifier.fillMaxSize()) {
        HomeScreen(
            config = c,
            focus = focus,
            dockApps = dockApps,
            nowMillis = now,
            actions = actions,
            editing = editing,
            onOpenDrawer = { vm.navigate(Screen.Drawer) },
            onOpenEditor = { vm.openEditor() },
            onOpenFocus = { vm.navigate(Screen.Focus) },
            onOpenAssistant = vm::openAssistant,
        )

        AnimatedVisibility(visible = editor != null, enter = enterSheet, exit = exitSheet) {
            val e = editor
            if (e != null) HomeEditorPanel(e.session, e.section, apps, wallpaperPrimary, editorActions)
        }

        AnimatedVisibility(visible = screen == Screen.Drawer, enter = enterPanel, exit = exitPanel) {
            AppDrawer(
                apps = apps,
                loaded = appsLoaded,
                dockKeys = dockKeys,
                distracting = focus.distractingPackages,
                actions = actions,
                onClose = vm::back,
            )
        }
        AnimatedVisibility(visible = screen == Screen.Focus, enter = enterPanel, exit = exitPanel) {
            FocusScreen(
                focus = focus,
                nowMillis = now,
                apps = apps,
                onStart = vm::startFocus,
                onStop = vm::stopFocus,
                onToggleDistracting = vm::toggleDistracting,
                onBack = vm::back,
            )
        }
        if (assistantOpen) {
            AssistantPanel(replyRes = assistantReply, onAsk = vm::askAssistant, onDismiss = vm::closeAssistant)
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
