package com.cahangir.launcher.feature.editor

import androidx.compose.ui.semantics.heading

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cahangir.launcher.R
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Stable
import androidx.compose.ui.semantics.contentDescription
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.feature.home.AppsPanel
import com.cahangir.launcher.feature.home.Dock
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppMembership
import com.cahangir.launcher.core.config.ConfigEditSession
import com.cahangir.launcher.core.system.SystemActions
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing

class EditorActions(
    val edit: ConfigEdit,
    val select: (EditorSection) -> Unit,
    val undo: () -> Unit,
    val redo: () -> Unit,
    val save: () -> Unit,
    val cancel: () -> Unit,
    val openFocus: () -> Unit,
    /** The saved home setup as a backup file's text (main profile serial, other profiles' serials). */
    val backupText: suspend (Long, List<Long>) -> String? = { _, _ -> null },
    /** Replaces the home setup with a backup file's text. */
    val restoreBackup: (String, Long, List<Long>) -> Unit = { _, _, _ -> },
    /** A short message (a toast on home). */
    val say: (Int) -> Unit = {},
)

/**
 * What the editor needs to render live previews with the *real* home components. The app lists
 * are derived from the draft config, so the preview runs the exact same layout logic as home.
 */
@Stable
class EditorPreview(
    val dockApps: List<AppEntry>,
    val panelApps: List<AppEntry>,
    val membership: AppMembership,
    val actions: AppActions,
)

/** How much of a wide screen the editor takes; the page stands in the rest. */
const val EDITOR_PART = 0.46f

@Composable
fun HomeEditorPanel(
    session: ConfigEditSession,
    section: EditorSection,
    apps: List<AppEntry>,
    wallpaperPrimary: Int?,
    actions: EditorActions,
    preview: EditorPreview,
    /** The page of the one-line home that is in front (Customise changes this one). */
    linePage: String = "home",
    /** Brings another page of it to the front. */
    onLinePage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    // Layout editing happens on the home itself: the sheet starts folded so every module is reachable.
    var collapsed by remember(section) { mutableStateOf(section == EditorSection.MODULES) }
    var isDefaultHome by remember { mutableStateOf(SystemActions.isDefaultHome(context)) }
    var gestureService by remember { mutableStateOf(com.cahangir.launcher.core.system.HomeActionsService.isEnabled(context)) }
    var notifAccess by remember { mutableStateOf(com.cahangir.launcher.core.system.NotificationHub.isAllowed(context)) }
    var notifWaiting by remember { mutableStateOf(0) }
    var privacyStatus by remember { mutableStateOf(PrivacyStatus.read(context)) }
    LifecycleResumeEffect(Unit) {
        privacyStatus = PrivacyStatus.read(context)
        isDefaultHome = SystemActions.isDefaultHome(context)
        gestureService = com.cahangir.launcher.core.system.HomeActionsService.isEnabled(context)
        notifAccess = com.cahangir.launcher.core.system.NotificationHub.isAllowed(context)
        notifWaiting = com.cahangir.launcher.core.system.NotificationPrefs.held(context).size
        onPauseOrDispose { }
    }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    // Backup: the system file picker saves or opens a JSON file the user chooses (nothing leaves the phone by itself).
    val backupScope = androidx.compose.runtime.rememberCoroutineScope()
    var restoreText by remember { mutableStateOf<String?>(null) }
    val saveBackup = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) backupScope.launch {
            val (main, others) = com.cahangir.launcher.data.backup.BackupFiles.profiles(context)
            val text = actions.backupText(main, others)
            val ok = text != null && com.cahangir.launcher.data.backup.BackupFiles.write(context, uri, text)
            actions.say(if (ok) R.string.backup_saved else R.string.backup_save_failed)
        }
    }
    val openBackup = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) backupScope.launch {
            val text = com.cahangir.launcher.data.backup.BackupFiles.read(context, uri)
            if (text == null) actions.say(R.string.backup_invalid) else restoreText = text
        }
    }
    restoreText?.let { text ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { restoreText = null },
            containerColor = CahangirColors.SurfaceRaised,
            title = { Text(stringResource(R.string.backup_restore_title)) },
            text = { Text(stringResource(R.string.backup_restore_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    restoreText = null
                    val (main, others) = com.cahangir.launcher.data.backup.BackupFiles.profiles(context)
                    actions.restoreBackup(text, main, others)
                }) { Text(stringResource(R.string.backup_restore_confirm)) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { restoreText = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // Which day mode the Day modes page shows (the one on now is not known here: Class first).
    var editingMode by remember { mutableStateOf(com.cahangir.launcher.core.config.DayMode.CLASS) }
    val listState = rememberLazyListState()
    LaunchedEffect(section) { listState.scrollToItem(0) }
    val draft = session.draft
    val sheetShape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)
    val title = stringResource(R.string.editor_title)
    val flat = com.cahangir.launcher.designsystem.LocalThemeTokens.current.flat

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // On the one-line home the whole page stands above the sheet, made small.
        val pageAbove = session.draft.line.enabled && section.showsPage
        val contentHeight = maxHeight * if (pageAbove) 0.37f else 0.46f
        // With the phone on its side the page stands on the left and this beside it, as high as the screen.
        val wide = maxWidth > maxHeight * 1.12f
        val sheetShape = if (wide) RoundedCornerShape(topStart = Radii.sheet, bottomStart = if (collapsed) 0.dp else Radii.sheet) else sheetShape
        Column(
            Modifier
                .align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter)
                .then(if (!wide) Modifier.fillMaxWidth() else if (collapsed) Modifier.fillMaxWidth(EDITOR_PART) else Modifier.fillMaxWidth(EDITOR_PART).fillMaxHeight())
                .clip(sheetShape)
                // Near-opaque: the home above the sheet is the preview; content must not ghost through the controls.
                .background(Brush.verticalGradient(listOf(CahangirColors.OverlayTop.copy(alpha = if (flat) 1f else 0.97f), CahangirColors.OverlayBottom.copy(alpha = if (flat) 1f else 0.98f))))
                .border(0.5.dp, CahangirColors.Hairline, sheetShape)
                .then(if (wide && !collapsed) Modifier.statusBarsPadding() else Modifier)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Bottom))
                .semantics { paneTitle = title },
        ) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.m, top = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // No visible title: on a phone it would squeeze the actions. The pane title names the sheet for TalkBack.
                IconAction(CahangirIcons.Close, stringResource(R.string.editor_cancel), actions.cancel, tint = CahangirColors.TextPrimary)
                IconAction(CahangirIcons.Undo, stringResource(R.string.editor_undo), actions.undo, enabled = session.canUndo, tint = CahangirColors.TextPrimary)
                IconAction(CahangirIcons.Redo, stringResource(R.string.editor_redo), actions.redo, enabled = session.canRedo, tint = CahangirColors.TextPrimary)
                Spacer(Modifier.weight(1f))
                IconAction(
                    if (collapsed) CahangirIcons.ChevronUp else CahangirIcons.ChevronDown,
                    stringResource(if (collapsed) R.string.editor_expand else R.string.editor_collapse),
                    { collapsed = !collapsed },
                    tint = CahangirColors.TextPrimary,
                )
                Spacer(Modifier.width(Spacing.xs))
                PillButton(stringResource(R.string.editor_save), actions.save)
            }
            // One category at a time (chosen in Settings or by tapping an item on home): no tab maze.
            Column(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)) {
                Text(
                    stringResource(section.label),
                    style = MaterialTheme.typography.titleLarge,
                    color = CahangirColors.TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(when (section) { EditorSection.MODULES -> R.string.layout_edit_hint; EditorSection.LINE -> R.string.line_customise_hint; else -> R.string.editor_tap_hint }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CahangirColors.TextMuted,
                )
            }
            if (!collapsed && !pageAbove && !wide && (section == EditorSection.DOCK || section == EditorSection.APPS_PANEL)) {
                LivePreview(section, draft, preview)
            }
            if (!collapsed) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().then(if (wide) Modifier.weight(1f) else Modifier.height(contentHeight)),
                    contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = Spacing.xl),
                ) {
                    when (section) {
                        EditorSection.CLOCK -> clockSection(draft.clock, actions.edit)
                        EditorSection.DOCK -> dockSection(draft.dock, apps, actions.edit)
                        EditorSection.APPS_PANEL -> appsPanelSection(draft.appsPanel, apps, actions.edit)
                        EditorSection.APPLICATIONS -> {
                            applicationsSection(draft.applications, apps, actions.edit)
                            searchSection(draft.search, actions.edit)
                        }
                        EditorSection.MODULES -> modulesSection(draft.home, actions.edit)
                        EditorSection.THEME -> themeSection(draft.theme, wallpaperPrimary, actions.edit, classic = !draft.line.enabled)
                        EditorSection.LINE -> lineSection(draft, linePage, actions.edit, actions.select, onLinePage)
                        EditorSection.GESTURES -> gesturesSection(
                            draft.gestures, apps,
                            GestureServiceUi(
                                enabled = gestureService,
                                openAccessibility = { SystemActions.openAccessibilitySettings(context) },
                                openAppInfo = { SystemActions.openOwnAppInfo(context) },
                            ),
                            actions.edit,
                        )
                        EditorSection.ICONS -> iconsSection(draft.icons, apps, actions.edit)
                        EditorSection.PRIVACY -> privacySection(
                            privacyStatus,
                            PrivacyLinks(
                                notifications = { SystemActions.openNotificationAccess(context) },
                                accessibility = { SystemActions.openAccessibilitySettings(context) },
                                appInfo = { SystemActions.openOwnAppInfo(context) },
                                alarms = { SystemActions.openExactAlarmSettings(context) },
                            ),
                        )
                        EditorSection.NOTIFICATIONS -> notificationsSection(
                            draft.notifications, apps,
                            NotificationsUi(
                                accessOn = notifAccess,
                                waiting = notifWaiting,
                                openAccess = { com.cahangir.launcher.core.system.SystemActions.openNotificationAccess(context) },
                                openAppNotifications = { pkg -> com.cahangir.launcher.core.system.SystemActions.openAppNotificationSettings(context, pkg) },
                                deliverNow = {
                                    if (com.cahangir.launcher.core.system.BatchDelivery.deliver(context)) notifWaiting = 0
                                    else actions.say(R.string.notif_deliver_blocked)
                                },
                            ),
                            actions.edit,
                        )
                        EditorSection.MODES -> {
                            modesSection(draft, apps, editingMode, { editingMode = it }, actions.edit)
                            pauseSection(draft.pause, actions.edit)
                        }
                        EditorSection.GENERAL -> generalSection(
                            config = draft,
                            isDefaultHome = isDefaultHome,
                            version = version,
                            edit = actions.edit,
                            onChooseHome = { SystemActions.openHomeSettings(context) },
                            onWallpaper = { SystemActions.openWallpaperPicker(context) },
                            onOpenFocus = actions.openFocus,
                            onRestoreAll = { actions.edit(null) { it.restoredDefaults() } },
                            onSaveBackup = { saveBackup.launch(backupFileName()) },
                            onOpenBackup = { openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(Spacing.m))
            }
        }
    }
}

/**
 * The dock and the panel sit low on the home screen, under this sheet, so their sections show a
 * live preview here. It is the real component at the real home width, not an illustration:
 * row wrapping, icon sizes and the All apps tile behave exactly as on home.
 */
@Composable
private fun LivePreview(section: EditorSection, draft: LauncherConfig, preview: EditorPreview) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = draft.home.horizontalPaddingDp.dp, vertical = Spacing.xs)
    ) {
        Text(
            stringResource(R.string.editor_live_preview).uppercase(),
            style = CahangirType.eyebrow,
            color = CahangirColors.TextMuted,
            modifier = Modifier.padding(start = Spacing.xs, bottom = Spacing.xs),
        )
        when (section) {
            EditorSection.DOCK -> Dock(draft.dock, preview.dockApps, preview.membership, preview.actions, enabled = false, onOpenAll = {})
            EditorSection.APPS_PANEL -> AppsPanel(
                config = draft.appsPanel, apps = preview.panelApps, membership = preview.membership,
                actions = preview.actions, enabled = false, onOpenAll = {}, onEdit = null,
            )
            else -> Unit
        }
    }
}

/** cahangir-home-2026-12-16.json */
private fun backupFileName(): String =
    "cahangir-home-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date()) + ".json"
