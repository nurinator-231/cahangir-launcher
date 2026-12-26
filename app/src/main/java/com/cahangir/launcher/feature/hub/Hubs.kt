package com.cahangir.launcher.feature.hub

import com.cahangir.launcher.designsystem.sheetGlass
import com.cahangir.launcher.designsystem.sheetDrag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModuleType
import com.cahangir.launcher.designsystem.CahangirColors
import androidx.compose.foundation.border
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconTile
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.editor.EditorSection

class HubActions(
    val close: () -> Unit,
    val addModule: (ModuleType) -> Unit,
    val removeModule: (ModuleType) -> Unit,
    val editLayout: () -> Unit,
    val openSection: (EditorSection) -> Unit,
    val openSettings: () -> Unit,
    val openWidgets: () -> Unit,
    val openWallpaper: () -> Unit,
    val openGames: () -> Unit,
    val openFocus: () -> Unit,
    /** Turns the home layout lock on (true) or off. */
    val toggleLock: (Boolean) -> Unit = {},
    /** The look of the home screen: the one-line pages or the classic grid. */
    val setLine: (Boolean) -> Unit = {},
)

internal fun ModuleType.icon(): ImageVector = when (this) {
    ModuleType.CLOCK -> CahangirIcons.Timer
    ModuleType.FOCUS -> CahangirIcons.Focus
    ModuleType.ASSISTANT -> CahangirIcons.Sparkle
    ModuleType.APPS_PANEL -> CahangirIcons.Apps
    ModuleType.DAY_TIME -> CahangirIcons.Pulse
    ModuleType.NEXT_UP -> CahangirIcons.Calendar
    ModuleType.AGENDA -> CahangirIcons.Checklist
    ModuleType.NEXT_LESSON -> CahangirIcons.Timer
    ModuleType.TASKS -> CahangirIcons.Check
    ModuleType.OCCASIONS -> CahangirIcons.Bell
}

@Composable
internal fun ModuleType.title(): String = stringResource(
    when (this) {
        ModuleType.CLOCK -> R.string.module_clock
        ModuleType.FOCUS -> R.string.module_focus
        ModuleType.ASSISTANT -> R.string.module_assistant
        ModuleType.APPS_PANEL -> R.string.module_apps_panel_short
        ModuleType.DAY_TIME -> R.string.module_day_time
        ModuleType.NEXT_UP -> R.string.module_next_up
        ModuleType.AGENDA -> R.string.module_agenda
        ModuleType.NEXT_LESSON -> R.string.module_next_lesson
        ModuleType.TASKS -> R.string.module_tasks
        ModuleType.OCCASIONS -> R.string.module_occasions
    },
)

/**
 * Tools (the top-right button): everything that can be put on home, plus quick ways to arrange,
 * restyle and set up the launcher. Settings live here instead of on the home screen itself.
 */
@Composable
fun ToolsSheet(config: LauncherConfig, actions: HubActions) {
    // Follows the finger: pull down to close, a short pull springs back (designsystem/Gestures.kt).
    val drag = com.cahangir.launcher.designsystem.rememberSheetDrag(actions.close)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = drag.scrim }.background(Color.Black.copy(alpha = 0.35f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = actions.close),
        )
        val shape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)
        Column(
            Modifier
                .fillMaxWidth()
                .sheetDrag(drag)
                .sheetGlass(shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} // keep taps inside
                .navigationBarsPadding()
                .padding(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = Spacing.l),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tools_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconTile(CahangirIcons.Close, stringResource(R.string.close), actions.close, size = 44.dp)
            }
            Spacer(Modifier.height(Spacing.m))
            SectionLabel(stringResource(R.string.tools_add_to_home))
            // Every home item; ones already on home show "On home" and can be taken off.
            val onHome = config.home.modules.filter { it.visible }.mapNotNull { it.moduleType }.toSet()
            ModuleType.entries.filter { !it.cahangir || it == ModuleType.DAY_TIME || it == ModuleType.NEXT_UP }.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    pair.forEach { type ->
                        val present = type in onHome
                        ToolTile(
                            icon = type.icon(),
                            title = type.title(),
                            subtitle = stringResource(if (present) R.string.tools_on_home else R.string.tools_tap_to_add),
                            highlighted = present,
                            modifier = Modifier.weight(1f),
                        ) { if (present) actions.removeModule(type) else actions.addModule(type) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(Spacing.s))
            }
            Text(
                stringResource(R.string.tools_add_hint), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted,
                modifier = Modifier.padding(horizontal = Spacing.xs),
            )
            Spacer(Modifier.height(Spacing.l))
            SectionLabel(stringResource(R.string.tools_quick))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                QuickTile(CahangirIcons.Move, stringResource(R.string.tools_edit_layout), Modifier.weight(1f), actions.editLayout)
                QuickTile(CahangirIcons.Sparkle, stringResource(R.string.tools_theme), Modifier.weight(1f)) { actions.openSection(if (config.line.enabled) EditorSection.LINE else EditorSection.THEME) }
                QuickTile(CahangirIcons.Eye, stringResource(R.string.tools_wallpaper), Modifier.weight(1f), actions.openWallpaper)
                QuickTile(CahangirIcons.Apps, stringResource(R.string.widgets_title), Modifier.weight(1f), actions.openWidgets)
            }
            Spacer(Modifier.height(Spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                QuickTile(CahangirIcons.Gamepad, stringResource(R.string.games_title), Modifier.weight(1f), actions.openGames)
                QuickTile(CahangirIcons.Focus, stringResource(R.string.focus_title), Modifier.weight(1f), actions.openFocus)
                QuickTile(CahangirIcons.Target, stringResource(R.string.tools_day_modes), Modifier.weight(1f)) { actions.openSection(EditorSection.MODES) }
                QuickTile(CahangirIcons.Settings, stringResource(R.string.settings_title), Modifier.weight(1f), actions.openSettings)
            }
            Spacer(Modifier.height(Spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                QuickTile(
                    CahangirIcons.Lock,
                    stringResource(if (config.lockLayout) R.string.tools_unlock_layout else R.string.tools_lock_layout),
                    Modifier.weight(1f),
                    highlighted = config.lockLayout,
                ) { actions.toggleLock(!config.lockLayout) }
                QuickTile(CahangirIcons.Pulse, stringResource(R.string.editor_gestures), Modifier.weight(1f)) { actions.openSection(EditorSection.GESTURES) }
                QuickTile(CahangirIcons.Bell, stringResource(R.string.editor_notifications), Modifier.weight(1f)) { actions.openSection(EditorSection.NOTIFICATIONS) }
                QuickTile(CahangirIcons.Shield, stringResource(R.string.editor_privacy), Modifier.weight(1f)) { actions.openSection(EditorSection.PRIVACY) }
            }
        }
    }
}

@Composable
private fun ToolTile(icon: ImageVector, title: String, subtitle: String, highlighted: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Row(
        modifier
            .heightIn(min = 64.dp)
            .glass(shape, level = GlassLevel.Raised)
            .clip(shape)
            .then(if (highlighted) Modifier.background(CahangirColors.AccentContainer.copy(alpha = 0.45f)) else Modifier)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (highlighted) CahangirColors.Accent else CahangirColors.TextPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = if (highlighted) CahangirColors.Accent else CahangirColors.TextMuted, maxLines = 1)
        }
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) =
    QuickTile(icon, label, modifier, highlighted = false, onClick = onClick)

/** A quick tile that can show an "on" state (an accent edge), like the layout lock. */
@Composable
private fun QuickTile(icon: ImageVector, label: String, modifier: Modifier, highlighted: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Column(
        modifier
            .heightIn(min = 76.dp)
            .glass(shape, level = GlassLevel.Raised)
            .then(if (highlighted) Modifier.border(1.5.dp, CahangirColors.Accent, shape) else Modifier)
            .clip(shape)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 2.dp, vertical = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** One Settings category: its own page (the live-preview editor showing only that category). */
private data class SettingsEntry(val section: EditorSection, val icon: ImageVector, val title: Int, val summary: Int)

private val settingsEntries = listOf(
    SettingsEntry(EditorSection.LINE, CahangirIcons.Tune, R.string.line_customise, R.string.line_settings_sum),
    SettingsEntry(EditorSection.MODULES, CahangirIcons.Move, R.string.settings_cat_layout, R.string.settings_cat_layout_sum),
    SettingsEntry(EditorSection.CLOCK, CahangirIcons.Timer, R.string.settings_cat_clock, R.string.settings_cat_clock_sum),
    SettingsEntry(EditorSection.APPS_PANEL, CahangirIcons.Apps, R.string.settings_cat_panel, R.string.settings_cat_panel_sum),
    SettingsEntry(EditorSection.MODES, CahangirIcons.Target, R.string.settings_cat_modes, R.string.settings_cat_modes_sum),
    SettingsEntry(EditorSection.GESTURES, CahangirIcons.Pulse, R.string.settings_cat_gestures, R.string.settings_cat_gestures_sum),
    SettingsEntry(EditorSection.NOTIFICATIONS, CahangirIcons.Bell, R.string.settings_cat_notifications, R.string.settings_cat_notifications_sum),
    SettingsEntry(EditorSection.DOCK, CahangirIcons.Pin, R.string.settings_cat_dock, R.string.settings_cat_dock_sum),
    SettingsEntry(EditorSection.APPLICATIONS, CahangirIcons.Gamepad, R.string.settings_cat_apps, R.string.settings_cat_apps_sum),
    SettingsEntry(EditorSection.THEME, CahangirIcons.Sparkle, R.string.settings_cat_theme, R.string.settings_cat_theme_sum),
    SettingsEntry(EditorSection.ICONS, CahangirIcons.Apps, R.string.settings_cat_icons, R.string.settings_cat_icons_sum),
    SettingsEntry(EditorSection.PRIVACY, CahangirIcons.Shield, R.string.settings_cat_privacy, R.string.settings_cat_privacy_sum),
    SettingsEntry(EditorSection.GENERAL, CahangirIcons.Settings, R.string.settings_cat_general, R.string.settings_cat_general_sum),
)

/** Settings: a calm list of categories. Each opens alone, with a live preview on the real home. */
@Composable
fun SettingsPage(actions: HubActions, line: Boolean, onBack: () -> Unit) {
    OverlaySurface {
        PanelHeader(stringResource(R.string.settings_title), onBack, stringResource(R.string.back))
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            item(key = "look") {
                com.cahangir.launcher.feature.editor.HomeLookChoice(line, actions.setLine, Modifier.padding(bottom = Spacing.s))
            }
            items(settingsEntries.filter { line || it.section != EditorSection.LINE }, key = { it.section.name }) { e ->
                val shape = RoundedCornerShape(Radii.card)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .glass(shape)
                        .clip(shape)
                        .clickable { actions.openSection(e.section) }
                        .semantics { role = Role.Button }
                        .padding(horizontal = Spacing.l, vertical = Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(CahangirColors.AccentContainer),
                        contentAlignment = Alignment.Center,
                    ) { Icon(e.icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(Spacing.l))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(e.title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                        Text(stringResource(e.summary), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(CahangirIcons.ChevronRight, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
