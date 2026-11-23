package com.cahangir.launcher.feature.editor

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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cahangir.launcher.R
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
)

@Composable
fun HomeEditorPanel(
    session: ConfigEditSession,
    section: EditorSection,
    apps: List<AppEntry>,
    wallpaperPrimary: Int?,
    actions: EditorActions,
) {
    val context = LocalContext.current
    var collapsed by remember { mutableStateOf(false) }
    var isDefaultHome by remember { mutableStateOf(SystemActions.isDefaultHome(context)) }
    LifecycleResumeEffect(Unit) {
        isDefaultHome = SystemActions.isDefaultHome(context)
        onPauseOrDispose { }
    }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val listState = rememberLazyListState()
    LaunchedEffect(section) { listState.scrollToItem(0) }
    val draft = session.draft
    val sheetShape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val contentHeight = maxHeight * 0.46f
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(sheetShape)
                .background(Brush.verticalGradient(listOf(CahangirColors.OverlayTop, CahangirColors.OverlayBottom)))
                .border(0.5.dp, CahangirColors.Hairline, sheetShape)
                .navigationBarsPadding(),
        ) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.m, top = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction(CahangirIcons.Close, stringResource(R.string.editor_cancel), actions.cancel, tint = CahangirColors.TextPrimary)
                Text(
                    stringResource(R.string.editor_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = CahangirColors.TextPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconAction(CahangirIcons.Undo, stringResource(R.string.editor_undo), actions.undo, enabled = session.canUndo, tint = CahangirColors.TextPrimary)
                IconAction(CahangirIcons.Redo, stringResource(R.string.editor_redo), actions.redo, enabled = session.canRedo, tint = CahangirColors.TextPrimary)
                IconAction(
                    if (collapsed) CahangirIcons.ChevronUp else CahangirIcons.ChevronDown,
                    stringResource(if (collapsed) R.string.editor_expand else R.string.editor_collapse),
                    { collapsed = !collapsed },
                    tint = CahangirColors.TextPrimary,
                )
                Spacer(Modifier.width(Spacing.xs))
                PillButton(stringResource(R.string.editor_save), actions.save)
            }
            // Category tabs
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                EditorSection.entries.forEach { s ->
                    val selected = s == section
                    Box(
                        Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .background(if (selected) CahangirColors.Accent else CahangirColors.SurfaceMuted)
                            .selectable(selected = selected, role = Role.Tab) {
                                actions.select(s)
                                collapsed = false
                            }
                            .padding(horizontal = Spacing.l, vertical = Spacing.s),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(s.label),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) CahangirColors.OnAccent else CahangirColors.TextSecondary,
                        )
                    }
                }
            }
            if (!collapsed) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().height(contentHeight),
                    contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = Spacing.xl),
                ) {
                    when (section) {
                        EditorSection.CLOCK -> clockSection(draft.clock, actions.edit)
                        EditorSection.DOCK -> dockSection(draft.dock, apps, actions.edit)
                        EditorSection.MODULES -> modulesSection(draft.home, actions.edit)
                        EditorSection.THEME -> themeSection(draft.theme, wallpaperPrimary, actions.edit)
                        EditorSection.GENERAL -> generalSection(
                            config = draft,
                            isDefaultHome = isDefaultHome,
                            version = version,
                            edit = actions.edit,
                            onChooseHome = { SystemActions.openHomeSettings(context) },
                            onWallpaper = { SystemActions.openWallpaperPicker(context) },
                            onOpenFocus = actions.openFocus,
                            onRestoreAll = { actions.edit(null) { it.restoredDefaults() } },
                        )
                    }
                }
            } else {
                Text(
                    stringResource(R.string.editor_collapsed_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CahangirColors.TextMuted,
                    modifier = Modifier.padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.l),
                )
            }
        }
    }
}
