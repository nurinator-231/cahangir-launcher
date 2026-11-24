package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModuleInstance
import com.cahangir.launcher.core.config.ModuleType
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.IconTile
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.SectionHeader
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.apps.AppsExpansion
import com.cahangir.launcher.feature.apps.panelHandOff
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppMembership

/** Editing state passed to the home screen while the Home Editor is open. */
data class HomeEditing(val selected: EditorSection?, val onSelect: (EditorSection) -> Unit)

/** Home-level navigation and Focus controls, passed down once. */
@Stable
class HomeCallbacks(
    val openApps: (fromPanel: Boolean) -> Unit,
    val openEditor: (EditorSection) -> Unit,
    val openFocus: () -> Unit,
    val openAssistant: () -> Unit,
    val startFocus: (Int) -> Unit,
    val pauseFocus: () -> Unit,
    val resumeFocus: () -> Unit,
    val endFocus: () -> Unit,
)

@Composable
fun HomeScreen(
    config: LauncherConfig,
    focus: FocusState,
    dockApps: List<AppEntry>,
    panelApps: List<AppEntry>,
    membership: AppMembership,
    nowMillis: Long,
    actions: AppActions,
    callbacks: HomeCallbacks,
    expansion: AppsExpansion,
    editing: HomeEditing?,
) {
    val interactive = editing == null
    val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val openApps by rememberUpdatedState(callbacks.openApps)
    // Swipe up → All apps. The module column scrolls when it is taller than the screen; an upward
    // drag that the column does not consume (it is at its end, or not scrollable) opens All apps.
    val swipeUp = remember(swipeThresholdPx) {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f) {
                    pulled -= available.y
                    if (pulled > swipeThresholdPx) {
                        pulled = Float.NEGATIVE_INFINITY // once per gesture
                        openApps(true)
                    }
                } else if (available.y > 0f) pulled = 0f
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    val gestures = if (!interactive) Modifier else Modifier
        .nestedScroll(swipeUp)
        .pointerInput(Unit) { detectTapGestures(onLongPress = { callbacks.openEditor(EditorSection.CLOCK) }) }

    Box(Modifier.fillMaxSize().then(gestures)) {
        // Gentle scrims only where text and the dock sit; the middle stays pure wallpaper.
        val scrim = CahangirColors.Scrim
        Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(scrim, Color.Transparent))))
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(240.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, scrim))),
        )

        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = config.home.horizontalPaddingDp.dp)) {
            val modules = config.home.modules.filter { it.visible && it.moduleType != null }
            val clockFirst = modules.firstOrNull()?.moduleType == ModuleType.CLOCK
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                // The editor control shares the first row with the clock (top-right), as in the design.
                Box(Modifier.fillMaxWidth()) {
                    if (clockFirst) {
                        Editable(editing, EditorSection.CLOCK) {
                            Box(Modifier.padding(end = 56.dp)) { ClockModule(config.clock, nowMillis) }
                        }
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(top = Spacing.s)) {
                        if (interactive) {
                            IconTile(CahangirIcons.Tune, stringResource(R.string.open_editor), { callbacks.openEditor(EditorSection.CLOCK) })
                        } else {
                            Spacer(Modifier.size(48.dp))
                        }
                    }
                }
                if (clockFirst) Spacer(Modifier.height(config.home.moduleSpacingDp.dp + Spacing.s))
                (if (clockFirst) modules.drop(1) else modules).forEach { module ->
                    Module(module, config, focus, panelApps, membership, nowMillis, actions, callbacks, expansion, editing)
                    Spacer(Modifier.height(config.home.moduleSpacingDp.dp))
                }
            }
            Spacer(Modifier.height(Spacing.s))
            if (!config.hasVisibleAllAppsEntry()) {
                // The dock and panel can both be hidden, but All apps must stay reachable by a visible control.
                FallbackAllApps({ callbacks.openApps(false) }, enabled = interactive)
                Spacer(Modifier.height(Spacing.m))
            }
            if (config.dock.visible) {
                Editable(editing, EditorSection.DOCK) {
                    Column {
                        if (config.home.showSectionLabels) {
                            SectionHeader(stringResource(R.string.dock_title), onWallpaper = true)
                            Spacer(Modifier.height(Spacing.xs))
                        }
                        Dock(config.dock, dockApps, membership, actions, enabled = interactive, onOpenAll = { callbacks.openApps(false) })
                    }
                }
            }
            Spacer(Modifier.height(Spacing.m))
        }
    }
}

@Composable
private fun Module(
    module: ModuleInstance,
    config: LauncherConfig,
    focus: FocusState,
    panelApps: List<AppEntry>,
    membership: AppMembership,
    nowMillis: Long,
    actions: AppActions,
    callbacks: HomeCallbacks,
    expansion: AppsExpansion,
    editing: HomeEditing?,
) {
    val interactive = editing == null
    when (module.moduleType) {
        ModuleType.CLOCK -> Editable(editing, EditorSection.CLOCK) { ClockModule(config.clock, nowMillis) }
        ModuleType.FOCUS -> Editable(editing, EditorSection.MODULES) { FocusModule(module, focus, nowMillis, callbacks, interactive) }
        ModuleType.ASSISTANT -> Editable(editing, EditorSection.MODULES) { AssistantModule(module, callbacks.openAssistant.takeIf { interactive }) }
        ModuleType.APPS_PANEL -> Editable(editing, EditorSection.APPS_PANEL) {
            AppsPanel(
                config = config.appsPanel,
                apps = panelApps,
                membership = membership,
                actions = actions,
                enabled = interactive,
                onOpenAll = { callbacks.openApps(true) },
                onEdit = { callbacks.openEditor(EditorSection.APPS_PANEL) }.takeIf { interactive },
                surfaceModifier = Modifier
                    .onGloballyPositioned { expansion.panelBounds = it.boundsInWindow() }
                    .panelHandOff(expansion),
            )
        }
        null -> Unit
    }
}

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
