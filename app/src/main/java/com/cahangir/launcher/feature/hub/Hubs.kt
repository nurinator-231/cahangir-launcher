package com.cahangir.launcher.feature.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.stateDescription
import com.cahangir.launcher.core.config.ToolId
import com.cahangir.launcher.core.config.ToolsConfig
import com.cahangir.launcher.core.config.ToolsLayout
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
    val openWallpaper: () -> Unit,
    val openGames: () -> Unit,
    val openFocus: () -> Unit,
    /** Opens a Tools page that stacks on the hub (Plan, Tasks, Timetable, Alarms) or the assistant chat. */
    val openPage: (toolId: String) -> Unit = {},
    /** Changes the Tools arrangement (saved at once). */
    val editTools: ((ToolsConfig) -> ToolsConfig) -> Unit = {},
)

private fun ModuleType.icon(): ImageVector = when (this) {
    ModuleType.CLOCK -> CahangirIcons.Timer
    ModuleType.FOCUS -> CahangirIcons.Focus
    ModuleType.ASSISTANT -> CahangirIcons.Sparkle
    ModuleType.APPS_PANEL -> CahangirIcons.Apps
}

@Composable
private fun ModuleType.title(): String = stringResource(
    when (this) {
        ModuleType.CLOCK -> R.string.module_clock
        ModuleType.FOCUS -> R.string.module_focus
        ModuleType.ASSISTANT -> R.string.module_assistant
        ModuleType.APPS_PANEL -> R.string.module_apps_panel_short
    },
)

/** Icon and label of a Tools tile. */
private fun toolIcon(id: String): ImageVector = when (id) {
    ToolId.PLAN -> CahangirIcons.Plan
    ToolId.TASKS -> CahangirIcons.Checklist
    ToolId.TIMETABLE -> CahangirIcons.Calendar
    ToolId.ALARMS -> CahangirIcons.Bell
    ToolId.ASSISTANT -> CahangirIcons.Chat
    ToolId.FOCUS -> CahangirIcons.Focus
    ToolId.GAMES -> CahangirIcons.Gamepad
    ToolId.EDIT_LAYOUT -> CahangirIcons.Move
    ToolId.THEME -> CahangirIcons.Sparkle
    ToolId.WALLPAPER -> CahangirIcons.Eye
    else -> CahangirIcons.Settings
}

private fun toolLabel(id: String): Int = when (id) {
    ToolId.PLAN -> R.string.tools_plan
    ToolId.TASKS -> R.string.tools_tasks
    ToolId.TIMETABLE -> R.string.timetable_title
    ToolId.ALARMS -> R.string.alarm_settings_title
    ToolId.ASSISTANT -> R.string.assistant_short
    ToolId.FOCUS -> R.string.focus_title
    ToolId.GAMES -> R.string.games_title
    ToolId.EDIT_LAYOUT -> R.string.tools_edit_layout
    ToolId.THEME -> R.string.tools_theme
    ToolId.WALLPAPER -> R.string.tools_wallpaper
    else -> R.string.settings_title
}

/**
 * Tools (the top-right button): the single hub. What is on home (tap to add / take off), then every tool in the
 * user's own order. "Arrange" lets the user move tiles, hide them and bring hidden ones back; it is saved at once.
 */
@Composable
fun ToolsSheet(config: LauncherConfig, actions: HubActions) {
    var arranging by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    val tools = config.tools
    fun open(id: String) = when (id) {
        ToolId.EDIT_LAYOUT -> actions.editLayout()
        ToolId.THEME -> actions.openSection(EditorSection.THEME)
        ToolId.WALLPAPER -> actions.openWallpaper()
        ToolId.GAMES -> actions.openGames()
        ToolId.FOCUS -> actions.openFocus()
        ToolId.SETTINGS -> actions.openSettings()
        else -> actions.openPage(id)
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = actions.close),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)
        Column(
            Modifier
                .fillMaxWidth()
                .glass(shape, level = GlassLevel.Solid)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} // keep taps inside
                .navigationBarsPadding()
                .padding(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = Spacing.l),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (arranging) R.string.tools_arrange_title else R.string.tools_title),
                    style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (arranging) {
                    IconTile(CahangirIcons.Check, stringResource(R.string.tools_arrange_done), { arranging = false; selected = null }, size = 44.dp)
                } else {
                    IconTile(CahangirIcons.Tune, stringResource(R.string.tools_arrange), { arranging = true }, size = 44.dp)
                    IconTile(CahangirIcons.Close, stringResource(R.string.close), actions.close, size = 44.dp)
                }
            }
            Spacer(Modifier.height(Spacing.m))
            if (!arranging) {
                SectionLabel(stringResource(R.string.tools_add_to_home))
                // Every home item; the ones on home carry a check and are taken off with a tap.
                val onHome = config.home.modules.filter { it.visible }.mapNotNull { it.moduleType }.toSet()
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ModuleType.entries.forEach { type ->
                        val present = type in onHome
                        val state = stringResource(if (present) R.string.tools_on_home else R.string.tools_tap_to_add)
                        ToolTile(
                            icon = type.icon(), label = type.title(), checked = present, state = state, modifier = Modifier.weight(1f),
                        ) { if (present) actions.removeModule(type) else actions.addModule(type) }
                    }
                }
                Spacer(Modifier.height(Spacing.l))
            }
            val visible = ToolsLayout.visible(tools)
            visible.chunked(TOOL_COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    row.forEach { id ->
                        ToolTile(
                            icon = toolIcon(id), label = stringResource(toolLabel(id)), selected = arranging && selected == id,
                            modifier = Modifier.weight(1f),
                        ) { if (arranging) selected = if (selected == id) null else id else open(id) }
                    }
                    repeat(TOOL_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(Spacing.s))
            }
            if (arranging) {
                val sel = selected?.takeIf { it in visible }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        CahangirIcons.Back, stringResource(R.string.tools_move_earlier),
                        { sel?.let { id -> actions.editTools { ToolsLayout.move(it, id, -1) } } },
                        enabled = sel != null && visible.first() != sel,
                    )
                    IconTile(
                        CahangirIcons.ChevronRight, stringResource(R.string.tools_move_later),
                        { sel?.let { id -> actions.editTools { ToolsLayout.move(it, id, 1) } } },
                        enabled = sel != null && visible.last() != sel,
                    )
                    IconTile(
                        CahangirIcons.EyeOff, stringResource(R.string.tools_hide),
                        { sel?.let { id -> actions.editTools { ToolsLayout.hide(it, id) }; selected = null } },
                        enabled = sel != null && sel !in ToolId.ALWAYS_VISIBLE,
                    )
                    Spacer(Modifier.weight(1f))
                    IconTile(CahangirIcons.Undo, stringResource(R.string.tools_reset), { actions.editTools { ToolsLayout.reset() }; selected = null })
                }
                val hidden = ToolsLayout.hidden(tools)
                if (hidden.isNotEmpty()) {
                    Spacer(Modifier.height(Spacing.m))
                    SectionLabel(stringResource(R.string.tools_hidden))
                    hidden.chunked(TOOL_COLUMNS).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            row.forEach { id ->
                                ToolTile(
                                    icon = toolIcon(id), label = stringResource(toolLabel(id)), dimmed = true,
                                    state = stringResource(R.string.tools_show_again), modifier = Modifier.weight(1f),
                                ) { actions.editTools { ToolsLayout.restore(it, id) } }
                            }
                            repeat(TOOL_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Spacer(Modifier.height(Spacing.s))
                    }
                }
            }
        }
    }
}

private const val TOOL_COLUMNS = 4

/** A square glass tile: icon over a short label; a check badge for "on home", an accent ring when selected. */
@Composable
private fun ToolTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    checked: Boolean = false,
    selected: Boolean = false,
    dimmed: Boolean = false,
    /** Spoken state (TalkBack), e.g. "On home". */
    state: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Radii.small)
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .glass(shape, level = GlassLevel.Raised)
                .clip(shape)
                .then(if (checked || selected) Modifier.background(CahangirColors.AccentContainer.copy(alpha = 0.45f)) else Modifier)
                .then(if (selected) Modifier.border(1.5.dp, CahangirColors.Accent, shape) else Modifier)
                .clickable(onClick = onClick)
                .semantics { role = Role.Button; if (state != null) stateDescription = state }
                .padding(Spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val tint = if (dimmed) CahangirColors.TextMuted else CahangirColors.Accent
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                label, style = MaterialTheme.typography.labelMedium,
                color = if (dimmed) CahangirColors.TextMuted else CahangirColors.TextPrimary,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (checked) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp).clip(CircleShape).background(CahangirColors.Accent),
                contentAlignment = Alignment.Center,
            ) { Icon(CahangirIcons.Check, null, tint = CahangirColors.OnAccent, modifier = Modifier.size(12.dp)) }
        }
    }
}

/** One Settings category: its own page (the live-preview editor showing only that category). */
private data class SettingsEntry(val section: EditorSection, val icon: ImageVector, val title: Int, val summary: Int)

private val settingsEntries = listOf(
    SettingsEntry(EditorSection.MODULES, CahangirIcons.Move, R.string.settings_cat_layout, R.string.settings_cat_layout_sum),
    SettingsEntry(EditorSection.CLOCK, CahangirIcons.Timer, R.string.settings_cat_clock, R.string.settings_cat_clock_sum),
    SettingsEntry(EditorSection.APPS_PANEL, CahangirIcons.Apps, R.string.settings_cat_panel, R.string.settings_cat_panel_sum),
    SettingsEntry(EditorSection.DOCK, CahangirIcons.Pin, R.string.settings_cat_dock, R.string.settings_cat_dock_sum),
    SettingsEntry(EditorSection.APPLICATIONS, CahangirIcons.Gamepad, R.string.settings_cat_apps, R.string.settings_cat_apps_sum),
    SettingsEntry(EditorSection.THEME, CahangirIcons.Sparkle, R.string.settings_cat_theme, R.string.settings_cat_theme_sum),
    SettingsEntry(EditorSection.GENERAL, CahangirIcons.Settings, R.string.settings_cat_general, R.string.settings_cat_general_sum),
)

/** Settings: a calm list of categories. Each opens alone, with a live preview on the real home. */
@Composable
fun SettingsPage(actions: HubActions, onBack: () -> Unit) {
    OverlaySurface {
        PanelHeader(stringResource(R.string.settings_title), onBack, stringResource(R.string.back))
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            items(settingsEntries, key = { it.section.name }) { e ->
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
