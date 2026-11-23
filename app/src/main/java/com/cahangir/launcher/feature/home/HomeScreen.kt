package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.DockAlign
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.core.config.DockRows
import com.cahangir.launcher.core.config.HorizontalAlign
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModuleInstance
import com.cahangir.launcher.core.config.ModuleSize
import com.cahangir.launcher.core.config.ModuleType
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.onWallpaper
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppItem

/** Editing state passed to the home screen while the Home Editor is open. */
data class HomeEditing(val selected: EditorSection?, val onSelect: (EditorSection) -> Unit)

@Composable
fun HomeScreen(
    config: LauncherConfig,
    focus: FocusState,
    dockApps: List<AppEntry>,
    nowMillis: Long,
    actions: AppActions,
    editing: HomeEditing?,
    onOpenDrawer: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenFocus: () -> Unit,
    onOpenAssistant: () -> Unit,
) {
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    val gestures = if (editing != null) Modifier else Modifier
        .pointerInput(Unit) {
            var total = 0f
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total < -swipeThresholdPx) onOpenDrawer() },
            ) { _, dy -> total += dy }
        }
        .pointerInput(Unit) { detectTapGestures(onLongPress = { onOpenEditor() }) }

    Box(Modifier.fillMaxSize().then(gestures)) {
        // Gentle scrims only where text and the dock sit; the middle stays pure wallpaper.
        val scrim = CahangirColors.Scrim
        Box(Modifier.fillMaxWidth().height(200.dp).background(Brush.verticalGradient(listOf(scrim, Color.Transparent))))
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(200.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, scrim))),
        )

        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = config.home.horizontalPaddingDp.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (editing == null) {
                    IconAction(CahangirIcons.Tune, stringResource(R.string.open_editor), onOpenEditor, tint = CahangirColors.WallpaperText)
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }
            config.home.modules.filter { it.visible && it.moduleType != null }.forEach { module ->
                Editable(editing, sectionFor(module)) {
                    when (module.moduleType) {
                        ModuleType.CLOCK -> ClockModule(config.clock, nowMillis)
                        ModuleType.FOCUS -> FocusModule(module, focus, nowMillis, onOpenFocus.takeIf { editing == null })
                        ModuleType.ASSISTANT -> AssistantShortcut(module, onOpenAssistant.takeIf { editing == null })
                        null -> Unit
                    }
                }
                Spacer(Modifier.height(config.home.moduleSpacingDp.dp))
            }
            Spacer(Modifier.weight(1f))
            Editable(editing, EditorSection.DOCK) {
                if (config.dock.visible) {
                    Dock(config.dock, dockApps, focus.distractingPackages, actions, enabled = editing == null, onOpenDrawer)
                } else {
                    // The dock can be hidden, but "All apps" must never be reachable only by a gesture.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AllAppsButton(onOpenDrawer, enabled = editing == null, size = 48.dp)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.m))
        }
    }
}

private fun sectionFor(module: ModuleInstance): EditorSection =
    if (module.moduleType == ModuleType.CLOCK) EditorSection.CLOCK else EditorSection.MODULES

/** In edit mode: a tap selects the component's editor section, with a clear selection outline. */
@Composable
private fun Editable(editing: HomeEditing?, section: EditorSection, content: @Composable () -> Unit) {
    if (editing == null) {
        content()
        return
    }
    val shape = RoundedCornerShape(Radii.card)
    val selected = editing.selected == section
    Box(
        Modifier
            .clip(shape)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) CahangirColors.Accent else CahangirColors.WallpaperText.copy(alpha = 0.25f), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { editing.onSelect(section) }
            .padding(Spacing.xs),
    ) { content() }
}

private fun HorizontalAlign.toAlignment() = when (this) {
    HorizontalAlign.START -> Alignment.CenterStart
    HorizontalAlign.CENTER -> Alignment.Center
    HorizontalAlign.END -> Alignment.CenterEnd
}

@Composable
private fun FocusModule(module: ModuleInstance, focus: FocusState, nowMillis: Long, onOpen: (() -> Unit)?) {
    val active = focus.isActive(nowMillis)
    val status = if (active) stringResource(R.string.focus_minutes_left, focus.remainingMinutes(nowMillis))
    else stringResource(R.string.focus_inactive_hint)
    Box(Modifier.fillMaxWidth(), contentAlignment = module.align.toAlignment()) {
        GlassCard(
            modifier = if (module.size == ModuleSize.LARGE) Modifier.fillMaxWidth() else Modifier,
            contentPadding = PaddingValues(if (module.size == ModuleSize.SMALL) Spacing.m else Spacing.l),
            onClick = onOpen,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CahangirIcons.Focus, null, tint = if (active) CahangirColors.Accent else CahangirColors.TextMuted, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Spacing.m))
                if (module.size == ModuleSize.SMALL) {
                    Text(status, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary)
                } else {
                    Column {
                        Text(stringResource(R.string.focus_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                        Text(status, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantShortcut(module: ModuleInstance, onOpen: (() -> Unit)?) {
    val label = stringResource(R.string.assistant_shortcut)
    Box(Modifier.fillMaxWidth(), contentAlignment = module.align.toAlignment()) {
        when (module.size) {
            ModuleSize.SMALL -> IconAction(
                CahangirIcons.Sparkle, label, onOpen ?: {}, enabled = onOpen != null,
                tint = CahangirColors.Accent, background = CahangirColors.GlassTop, size = 52.dp,
            )
            else -> GlassCard(
                modifier = if (module.size == ModuleSize.LARGE) Modifier.fillMaxWidth() else Modifier,
                shape = CircleShape,
                contentPadding = PaddingValues(start = Spacing.l, end = Spacing.s, top = Spacing.s, bottom = Spacing.s),
                onClick = onOpen,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(CahangirIcons.Sparkle, null, tint = CahangirColors.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(Spacing.m))
                    Text(
                        label, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary,
                        modifier = if (module.size == ModuleSize.LARGE) Modifier.weight(1f) else Modifier,
                    )
                    Spacer(Modifier.width(Spacing.l))
                    Box(Modifier.size(36.dp).background(CahangirColors.AccentContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(CahangirIcons.Mic, null, tint = CahangirColors.Accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AllAppsButton(onClick: () -> Unit, enabled: Boolean, size: androidx.compose.ui.unit.Dp) {
    IconAction(
        CahangirIcons.Apps, stringResource(R.string.open_app_drawer), onClick,
        tint = CahangirColors.TextPrimary, background = CahangirColors.SurfaceMuted, size = size, enabled = enabled,
    )
}

/**
 * Responsive dock: items keep their configured size; when they don't fit on one line the dock
 * wraps into balanced rows (e.g. 10 apps on a narrow phone → 2 rows of 5–6) instead of shrinking.
 */
@Composable
private fun Dock(
    dock: DockConfig,
    apps: List<AppEntry>,
    distracting: Set<String>,
    actions: AppActions,
    enabled: Boolean,
    onOpenDrawer: () -> Unit,
) {
    val labelWidth = if (dock.showLabels) 64f else 0f
    val cellDp = maxOf(dock.iconSizeDp + 8f, labelWidth) + dock.itemSpacingDp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(dock.widthFraction),
            shape = RoundedCornerShape(Radii.scaled(dock.cornerRadiusDp.dp, 1f)),
            contentPadding = PaddingValues(horizontal = Spacing.s, vertical = dock.verticalPaddingDp.dp),
            style = dock.background,
            opacity = dock.backgroundOpacity,
            elevation = dock.elevationDp.dp,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val itemCount = apps.size + 1 // + All apps button
                val perRow = DockRows.perRow(maxWidth.value, cellDp)
                val rows = DockRows.split(itemCount, perRow)
                val arrangement = when (dock.align) {
                    DockAlign.SPREAD -> Arrangement.SpaceEvenly
                    DockAlign.CENTER -> Arrangement.spacedBy(dock.itemSpacingDp.dp, Alignment.CenterHorizontally)
                    DockAlign.START -> Arrangement.spacedBy(dock.itemSpacingDp.dp, Alignment.Start)
                    DockAlign.END -> Arrangement.spacedBy(dock.itemSpacingDp.dp, Alignment.End)
                }
                Column {
                    if (apps.isEmpty()) {
                        Text(
                            stringResource(R.string.dock_empty_hint),
                            style = MaterialTheme.typography.bodyMedium.onWallpaper,
                            color = CahangirColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs),
                        )
                    }
                    rows.forEach { range ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
                            range.forEach { index ->
                                if (index < apps.size) {
                                    val entry = apps[index]
                                    AppItem(
                                        entry = entry,
                                        iconSize = dock.iconSizeDp.dp,
                                        showLabel = dock.showLabels,
                                        inDock = true,
                                        distracting = entry.key.packageName in distracting,
                                        actions = actions,
                                        enabled = enabled,
                                        labelSize = dock.labelSizeSp.sp,
                                        modifier = if (dock.showLabels) Modifier.width(labelWidth.dp) else Modifier,
                                    )
                                } else {
                                    Box(Modifier.padding(vertical = Spacing.s)) {
                                        AllAppsButton(onOpenDrawer, enabled, dock.iconSizeDp.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
