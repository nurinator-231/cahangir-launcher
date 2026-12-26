package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import androidx.compose.ui.text.input.ImeAction
import com.cahangir.launcher.core.config.AppSort
import com.cahangir.launcher.core.config.HomeGrid
import com.cahangir.launcher.core.config.AppsPanelConfig
import com.cahangir.launcher.core.config.AppsScreenConfig
import com.cahangir.launcher.core.config.DatePosition
import com.cahangir.launcher.core.config.DockRowMode
import com.cahangir.launcher.core.config.ListEdit
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.core.config.ClockBackground
import com.cahangir.launcher.core.config.ClockConfig
import com.cahangir.launcher.core.config.ClockFont
import com.cahangir.launcher.core.config.ClockStylePreset
import com.cahangir.launcher.core.config.DateStyle
import com.cahangir.launcher.core.config.DockAlign
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.core.config.HomeLayout
import com.cahangir.launcher.core.config.HorizontalAlign
import com.cahangir.launcher.core.config.HourFormat
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModuleSize
import com.cahangir.launcher.core.config.ModuleType
import com.cahangir.launcher.core.config.SurfaceStyle
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.core.config.ThemePreset
import com.cahangir.launcher.core.config.UiDensity
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.LocalThemeTokens
import com.cahangir.launcher.designsystem.ThemeResolver
import com.cahangir.launcher.ui.AppIcon
import kotlin.math.roundToInt

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"
private fun dp(v: Float) = "${v.roundToInt()} dp"
private fun sp(v: Float) = "${v.roundToInt()} sp"

@Composable
private fun alignLabel(a: HorizontalAlign) = stringResource(
    when (a) { HorizontalAlign.START -> R.string.align_start; HorizontalAlign.CENTER -> R.string.align_center; HorizontalAlign.END -> R.string.align_end },
)

@Composable
private fun surfaceLabel(s: SurfaceStyle) = stringResource(
    when (s) { SurfaceStyle.GLASS -> R.string.surface_glass; SurfaceStyle.SOLID -> R.string.surface_solid; SurfaceStyle.NONE -> R.string.surface_none },
)

// ---------------------------------------------------------------------------------------------
// Clock
// ---------------------------------------------------------------------------------------------

fun LazyListScope.clockSection(c: ClockConfig, edit: ConfigEdit) {
    val e: (String?, (ClockConfig) -> ClockConfig) -> Unit = { key, f -> edit(key) { it.copy(clock = f(it.clock)) } }
    /** Typography edits switch the preset label to "Custom". */
    val t: (String?, (ClockConfig) -> ClockConfig) -> Unit = { key, f -> e(key) { f(it).copy(preset = ClockStylePreset.CUSTOM) } }
    item {
        EditorGroup(stringResource(R.string.editor_presets)) {
            ChoiceRow(null, ClockStylePreset.entries, c.preset, { clockPresetLabel(it) }) { p ->
                if (p != ClockStylePreset.CUSTOM) e(null) { it.withPreset(p) }
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_typography)) {
            ChoiceRow(stringResource(R.string.clock_font), ClockFont.entries, c.font, { fontLabel(it) }) { f -> t(null) { it.copy(font = f) } }
            SettingSlider(stringResource(R.string.clock_size), c.sizeSp, 32f..140f, sp(c.sizeSp), { v -> t("clock.size") { it.copy(sizeSp = v) } })
            SettingSlider(stringResource(R.string.clock_weight), c.weight.toFloat(), 100f..900f, "${c.weight}", { v -> t("clock.weight") { it.copy(weight = v.roundToInt()) } }, steps = 7)
            SettingSlider(stringResource(R.string.clock_letter_spacing), c.letterSpacingEm, -0.1f..0.3f, "%.2f em".format(c.letterSpacingEm), { v -> t("clock.ls") { it.copy(letterSpacingEm = v) } })
            SettingSlider(stringResource(R.string.clock_line_height), c.lineHeightScale, 0.8f..1.6f, "%.2f×".format(c.lineHeightScale), { v -> t("clock.lh") { it.copy(lineHeightScale = v) } })
            SettingSlider(stringResource(R.string.clock_date_size), c.dateSizeSp, 11f..32f, sp(c.dateSizeSp), { v -> e("clock.ds") { it.copy(dateSizeSp = v) } })
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_format)) {
            ChoiceRow(stringResource(R.string.clock_hour_format), HourFormat.entries, c.hourFormat, {
                stringResource(when (it) { HourFormat.SYSTEM -> R.string.hour_system; HourFormat.H12 -> R.string.hour_12; HourFormat.H24 -> R.string.hour_24 })
            }) { h -> e(null) { it.copy(hourFormat = h) } }
            SwitchRow(stringResource(R.string.clock_seconds), c.showSeconds, { v -> e(null) { it.copy(showSeconds = v) } }, stringResource(R.string.clock_seconds_hint))
            SwitchRow(stringResource(R.string.clock_show_date), c.showDate, { v -> e(null) { it.copy(showDate = v) } })
            if (c.showDate) {
                ChoiceRow(stringResource(R.string.clock_date_position), DatePosition.entries, c.datePosition, {
                    stringResource(if (it == DatePosition.ABOVE) R.string.date_above else R.string.date_below)
                }) { pos -> e(null) { it.copy(datePosition = pos) } }
                SwitchRow(stringResource(R.string.clock_date_caps), c.dateAllCaps, { v -> e(null) { it.copy(dateAllCaps = v) } })
                SwitchRow(stringResource(R.string.clock_weekday), c.showWeekday, { v -> e(null) { it.copy(showWeekday = v) } })
                ChoiceRow(stringResource(R.string.clock_date_style), DateStyle.entries, c.dateStyle, {
                    stringResource(when (it) { DateStyle.LONG -> R.string.date_long; DateStyle.MEDIUM -> R.string.date_medium; DateStyle.SHORT -> R.string.date_short; DateStyle.NUMERIC -> R.string.date_numeric })
                }) { d -> e(null) { it.copy(dateStyle = d) } }
                SwitchRow(stringResource(R.string.clock_compact), c.compact, { v -> e(null) { it.copy(compact = v) } }, stringResource(R.string.clock_compact_hint))
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_appearance)) {
            ColorRow(stringResource(R.string.clock_color), c.color, { v -> e(null) { it.copy(color = v) } }, CahangirColors.WallpaperText)
            SwitchRow(stringResource(R.string.clock_accent_date), c.accentDate, { v -> e(null) { it.copy(accentDate = v) } })
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(stringResource(R.string.clock_caption), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                CahangirTextField(
                    value = c.caption,
                    onValueChange = { v -> e("clock.caption") { it.copy(caption = v) } },
                    placeholder = stringResource(R.string.clock_caption_placeholder),
                    leadingIcon = CahangirIcons.Sparkle,
                    imeAction = ImeAction.Done,
                    onImeAction = {},
                    clearDescription = stringResource(R.string.clear_text),
                    modifier = Modifier.fillMaxWidth(),
                )
                HintText(stringResource(R.string.clock_caption_hint, ClockConfig.MAX_CAPTION))
            }
            SettingSlider(stringResource(R.string.editor_opacity), c.opacity, 0.3f..1f, pct(c.opacity), { v -> e("clock.op") { it.copy(opacity = v) } })
            SwitchRow(stringResource(R.string.clock_shadow), c.shadow, { v -> e(null) { it.copy(shadow = v) } }, stringResource(R.string.clock_shadow_hint))
            ChoiceRow(stringResource(R.string.editor_background), ClockBackground.entries, c.background, {
                stringResource(if (it == ClockBackground.NONE) R.string.surface_none else R.string.surface_glass)
            }) { b -> e(null) { it.copy(background = b) } }
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_position)) {
            ChoiceRow(stringResource(R.string.editor_alignment), HorizontalAlign.entries, c.align, { alignLabel(it) }) { a -> e(null) { it.copy(align = a) } }
            SettingSlider(stringResource(R.string.editor_width), c.widthFraction, 0.4f..1f, pct(c.widthFraction), { v -> e("clock.w") { it.copy(widthFraction = v) } })
            SettingSlider(stringResource(R.string.clock_top_offset), c.topOffsetDp, 0f..240f, dp(c.topOffsetDp), { v -> e("clock.top") { it.copy(topOffsetDp = v) } })
        }
    }
    item { PillButton(stringResource(R.string.editor_reset_clock), { e(null) { ClockConfig() } }, primary = false) }
}

@Composable
private fun clockPresetLabel(p: ClockStylePreset) = stringResource(
    when (p) {
        ClockStylePreset.MINIMAL -> R.string.clock_preset_minimal
        ClockStylePreset.ELEGANT -> R.string.clock_preset_elegant
        ClockStylePreset.DIGITAL -> R.string.clock_preset_digital
        ClockStylePreset.EDITORIAL -> R.string.clock_preset_editorial
        ClockStylePreset.FUTURISTIC -> R.string.clock_preset_futuristic
        ClockStylePreset.CLASSIC -> R.string.clock_preset_classic
        ClockStylePreset.MONOSPACED -> R.string.clock_preset_monospaced
        ClockStylePreset.CUSTOM -> R.string.clock_preset_custom
    },
)

@Composable
private fun fontLabel(f: ClockFont) = stringResource(
    when (f) {
        ClockFont.SANS -> R.string.font_sans
        ClockFont.SANS_CONDENSED -> R.string.font_condensed
        ClockFont.SERIF -> R.string.font_serif
        ClockFont.MONO -> R.string.font_mono
        ClockFont.SERIF_MONO -> R.string.font_serif_mono
    },
)

// ---------------------------------------------------------------------------------------------
// Dock
// ---------------------------------------------------------------------------------------------

fun LazyListScope.dockSection(d: DockConfig, apps: List<AppEntry>, edit: ConfigEdit) {
    val installed = apps.mapTo(HashSet()) { it.key }
    val byKey = apps.associateBy { it.key }
    val visible = d.visibleApps(installed).mapNotNull { byKey[it] }
    val e: (String?, (DockConfig) -> DockConfig) -> Unit = { key, f -> edit(key) { it.copy(dock = f(it.dock)) } }

    item {
        EditorGroup(stringResource(R.string.editor_dock_apps)) {
            SwitchRow(stringResource(R.string.dock_visible), d.visible, { v -> e(null) { it.copy(visible = v) } }, stringResource(R.string.dock_visible_hint))
            SettingSlider(
                stringResource(R.string.dock_max_apps), d.maxApps.toFloat(), DockConfig.MIN_APPS.toFloat()..DockConfig.MAX_APPS.toFloat(),
                "${d.maxApps}", { v -> e("dock.max") { it.copy(maxApps = v.roundToInt()) } }, steps = DockConfig.MAX_APPS - DockConfig.MIN_APPS - 1,
            )
            if (visible.isEmpty()) HintText(stringResource(R.string.dock_empty_hint))
            visible.forEachIndexed { index, entry ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(entry, 36.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                    IconAction(CahangirIcons.ChevronUp, stringResource(R.string.move_up), { e(null) { it.move(entry.key, -1, installed) } }, enabled = index > 0, size = 40.dp)
                    IconAction(CahangirIcons.ChevronDown, stringResource(R.string.move_down), { e(null) { it.move(entry.key, 1, installed) } }, enabled = index < visible.lastIndex, size = 40.dp)
                    IconAction(CahangirIcons.Close, stringResource(R.string.action_remove_from_dock), { e(null) { it.remove(entry.key) } }, size = 40.dp)
                }
            }
            HintText(stringResource(R.string.dock_count, visible.size, d.maxApps))
        }
    }
    val full = visible.size >= d.maxApps
    item { Text(stringResource(R.string.dock_add_apps), style = MaterialTheme.typography.labelMedium, color = CahangirColors.AccentMuted, modifier = Modifier.padding(start = Spacing.xs, bottom = Spacing.s)) }
    if (full) {
        item { Box(Modifier.padding(bottom = Spacing.l)) { HintText(stringResource(R.string.message_dock_full)) } }
    } else {
        val candidates = apps.filter { it.key !in d.apps }
        items(candidates, key = { "dock-add-" + it.key.encode() }) { entry ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { e(null) { cfg -> (cfg.add(entry.key, installed) as? DockConfig.AddResult.Added)?.dock ?: cfg } }
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(entry, 32.dp)
                Spacer(Modifier.width(Spacing.m))
                Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.action_add), style = MaterialTheme.typography.labelLarge, color = CahangirColors.Accent)
            }
        }
        item { Spacer(Modifier.padding(bottom = Spacing.l)) }
    }
    item {
        EditorGroup(stringResource(R.string.editor_layout)) {
            ChoiceRow(stringResource(R.string.dock_rows), DockRowMode.entries, d.rowMode, {
                stringResource(when (it) { DockRowMode.AUTO -> R.string.dock_rows_auto; DockRowMode.ONE_ROW -> R.string.dock_rows_one; DockRowMode.TWO_ROWS -> R.string.dock_rows_two })
            }) { m -> e(null) { it.copy(rowMode = m) } }
            HintText(stringResource(R.string.dock_rows_hint))
            SettingSlider(stringResource(R.string.dock_row_spacing), d.rowSpacingDp, 0f..24f, dp(d.rowSpacingDp), { v -> e("dock.rs") { it.copy(rowSpacingDp = v) } })
            SwitchRow(stringResource(R.string.dock_all_apps_button), d.showAllAppsButton, { v -> e(null) { it.copy(showAllAppsButton = v) } }, stringResource(R.string.dock_all_apps_button_hint))
            SwitchRow(stringResource(R.string.dock_smart_slot), d.smartSlot, { v -> e(null) { it.copy(smartSlot = v) } }, stringResource(R.string.dock_smart_slot_hint))
            SwitchRow(stringResource(R.string.dock_recent_strip), d.recentStrip, { v -> e(null) { it.copy(recentStrip = v) } }, stringResource(R.string.dock_recent_strip_hint))
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_size)) {
            SettingSlider(stringResource(R.string.dock_icon_size), d.iconSizeDp, 36f..68f, dp(d.iconSizeDp), { v -> e("dock.icon") { it.copy(iconSizeDp = v) } })
            SettingSlider(stringResource(R.string.dock_spacing), d.itemSpacingDp, 0f..24f, dp(d.itemSpacingDp), { v -> e("dock.sp") { it.copy(itemSpacingDp = v) } })
            // "Dock height" drives the dock's top/bottom padding; the value shown is the resulting row height.
            val rowHeight = d.rowHeightDp(LocalThemeTokens.current.spacingScale)
            SettingSlider(stringResource(R.string.dock_height), d.verticalPaddingDp, 0f..24f, stringResource(R.string.dock_height_value, rowHeight.roundToInt()), { v -> e("dock.h") { it.copy(verticalPaddingDp = v) } })
            HintText(stringResource(R.string.dock_height_hint))
            SettingSlider(stringResource(R.string.editor_width), d.widthFraction, 0.5f..1f, pct(d.widthFraction), { v -> e("dock.w") { it.copy(widthFraction = v) } })
            SettingSlider(stringResource(R.string.editor_corner_radius), d.cornerRadiusDp, 0f..40f, dp(d.cornerRadiusDp), { v -> e("dock.r") { it.copy(cornerRadiusDp = v) } })
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_appearance)) {
            ChoiceRow(stringResource(R.string.editor_background), SurfaceStyle.entries, d.background, { surfaceLabel(it) }) { s -> e(null) { it.copy(background = s) } }
            if (d.background != SurfaceStyle.NONE) {
                SettingSlider(stringResource(R.string.editor_opacity), d.backgroundOpacity, 0f..1f, pct(d.backgroundOpacity), { v -> e("dock.op") { it.copy(backgroundOpacity = v) } })
                SettingSlider(stringResource(R.string.editor_elevation), d.elevationDp, 0f..16f, dp(d.elevationDp), { v -> e("dock.el") { it.copy(elevationDp = v) } })
            }
            SwitchRow(stringResource(R.string.dock_labels), d.showLabels, { v -> e(null) { it.copy(showLabels = v) } })
            if (d.showLabels) {
                SettingSlider(stringResource(R.string.dock_label_size), d.labelSizeSp, 9f..14f, sp(d.labelSizeSp), { v -> e("dock.ls") { it.copy(labelSizeSp = v) } })
            }
            ChoiceRow(stringResource(R.string.editor_alignment), DockAlign.entries, d.align, {
                stringResource(when (it) { DockAlign.SPREAD -> R.string.align_spread; DockAlign.CENTER -> R.string.align_center; DockAlign.START -> R.string.align_start; DockAlign.END -> R.string.align_end })
            }) { a -> e(null) { it.copy(align = a) } }
        }
    }
    item {
        PillButton(stringResource(R.string.editor_reset_dock), {
            e(null) { DockConfig(apps = it.apps, initialized = true, maxApps = it.maxApps, visible = it.visible) }
        }, primary = false)
    }
}

// ---------------------------------------------------------------------------------------------
// Modules
// ---------------------------------------------------------------------------------------------

@Composable
private fun moduleLabel(t: ModuleType) = stringResource(
    when (t) {
        ModuleType.CLOCK -> R.string.module_clock
        ModuleType.FOCUS -> R.string.module_focus
        ModuleType.ASSISTANT -> R.string.module_assistant
        ModuleType.APPS_PANEL -> R.string.module_apps_panel
        ModuleType.DAY_TIME -> R.string.module_day_time
        ModuleType.NEXT_UP -> R.string.module_next_up
        ModuleType.AGENDA -> R.string.module_agenda
        ModuleType.NEXT_LESSON -> R.string.module_next_lesson
        ModuleType.TASKS -> R.string.module_tasks
        ModuleType.OCCASIONS -> R.string.module_occasions
    },
)

fun LazyListScope.modulesSection(home: HomeLayout, edit: ConfigEdit) {
    val e: (String?, (HomeLayout) -> HomeLayout) -> Unit = { key, f -> edit(key) { it.copy(home = f(it.home)) } }
    val known = home.modules.filter { it.moduleType != null }
    item {
        EditorGroup(stringResource(R.string.editor_modules_on_home)) {
            HintText(stringResource(R.string.layout_edit_hint))
            known.forEach { module ->
                val type = module.moduleType ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(moduleLabel(type), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                        Text(
                            if (module.visible && module.isPlaced) stringResource(R.string.layout_module_size, module.colSpan, module.rowSpan)
                            else stringResource(if (module.visible) R.string.layout_no_space else R.string.layout_hidden),
                            style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted,
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = module.visible,
                        onCheckedChange = { v -> e(null) { it.update(module.id) { m -> m.copy(visible = v, col = if (v) -1 else m.col) } } },
                    )
                    IconAction(CahangirIcons.Close, stringResource(R.string.editor_remove_module, moduleLabel(type)), { e(null) { it.remove(module.id) } }, size = 40.dp)
                }
            }
            if (known.isEmpty()) HintText(stringResource(R.string.editor_no_modules))
        }
    }
    item {
        EditorGroup(stringResource(R.string.layout_grid)) {
            SettingSlider(
                stringResource(R.string.layout_grid_rows), home.gridRows.toFloat(), HomeGrid.MIN_ROWS.toFloat()..HomeGrid.MAX_ROWS.toFloat(),
                "${home.gridRows}", { v -> e("home.rows") { it.copy(gridRows = v.roundToInt()) } }, steps = HomeGrid.MAX_ROWS - HomeGrid.MIN_ROWS - 1,
            )
            SettingSlider(
                stringResource(R.string.layout_grid_columns), home.gridColumns.toFloat(), HomeGrid.MIN_COLUMNS.toFloat()..HomeGrid.MAX_COLUMNS.toFloat(),
                "${home.gridColumns}", { v -> e("home.cols") { it.copy(gridColumns = v.roundToInt()) } }, steps = HomeGrid.MAX_COLUMNS - HomeGrid.MIN_COLUMNS - 1,
            )
            SettingSlider(
                stringResource(R.string.layout_pages), home.pages.toFloat(), 1f..HomeGrid.MAX_PAGES.toFloat(),
                "${home.pages}", { v -> e("home.pages") { it.copy(pages = v.roundToInt()) } }, steps = HomeGrid.MAX_PAGES - 2,
            )
            if (home.pages > 1) HintText(stringResource(R.string.layout_pages_hint))
            PillButton(stringResource(R.string.layout_tidy), { e(null) { HomeGrid.reflow(it) } }, primary = false)
        }
    }
    if (home.pages > 1) item {
        // Each home screen is a named section in normal use (feature/home/SectionedHome.kt).
        EditorGroup(stringResource(R.string.sections_title)) {
            for (i in 0 until home.pages) {
                val fallback = com.cahangir.launcher.feature.home.sectionName(home.copy(sectionNames = emptyList()), i)
                com.cahangir.launcher.designsystem.CahangirTextField(
                    value = home.sectionNames.getOrNull(i).orEmpty(),
                    onValueChange = { v -> e("home.section$i") { l ->
                        val names = List(maxOf(l.pages, l.sectionNames.size)) { l.sectionNames.getOrNull(it).orEmpty() }.toMutableList()
                        names[i] = v.take(com.cahangir.launcher.core.config.HomeSections.MAX_NAME)
                        l.copy(sectionNames = names)
                    } },
                    placeholder = fallback,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SwitchRow(stringResource(R.string.sections_panels), home.sectionPanels, { v -> e(null) { it.copy(sectionPanels = v) } }, stringResource(R.string.sections_panels_hint))
            SwitchRow(stringResource(R.string.sections_snap), home.sectionSnap, { v -> e(null) { it.copy(sectionSnap = v) } }, stringResource(R.string.sections_snap_hint))
            SwitchRow(stringResource(R.string.sections_roll), home.rollEffect, { v -> e(null) { it.copy(rollEffect = v) } }, stringResource(R.string.sections_roll_hint))
            if (home.collapsedSections.isNotEmpty()) PillButton(stringResource(R.string.sections_unfold_all), { e(null) { it.copy(collapsedSections = emptyList()) } }, primary = false)
        }
    }
    val addable = home.addableTypes()
    if (addable.isNotEmpty()) {
        item {
            EditorGroup(stringResource(R.string.editor_add_module)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    addable.forEach { type -> PillButton("+ " + moduleLabel(type), { e(null) { it.add(type) } }, primary = false) }
                }
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_layout)) {
            SettingSlider(stringResource(R.string.layout_side_margin), home.horizontalPaddingDp, 0f..48f, dp(home.horizontalPaddingDp), { v -> e("home.pad") { it.copy(horizontalPaddingDp = v) } })
            SwitchRow(stringResource(R.string.layout_section_labels), home.showSectionLabels, { v -> e(null) { it.copy(showSectionLabels = v) } })
        }
    }
    item { PillButton(stringResource(R.string.editor_reset_layout), { e(null) { HomeLayout() } }, primary = false) }
}

// ---------------------------------------------------------------------------------------------
// Theme
// ---------------------------------------------------------------------------------------------

@Composable
private fun presetLabel(p: ThemePreset) = stringResource(
    when (p) {
        ThemePreset.MIDNIGHT_NAVY -> R.string.theme_midnight_navy
        ThemePreset.DEEP_GRAPHITE -> R.string.theme_deep_graphite
        ThemePreset.OCEAN_BLUE -> R.string.theme_ocean_blue
        ThemePreset.FROSTED_GLASS -> R.string.theme_frosted_glass
        ThemePreset.MINIMAL_DARK -> R.string.theme_minimal_dark
        ThemePreset.LIGHT_MIST -> R.string.theme_light_mist
        ThemePreset.ADAPTIVE_WALLPAPER -> R.string.theme_adaptive
    },
)

fun LazyListScope.themeSection(theme: ThemeConfig, wallpaperPrimary: Int?, edit: ConfigEdit, classic: Boolean = true) {
    val e: (String?, (ThemeConfig) -> ThemeConfig) -> Unit = { key, f -> edit(key) { it.copy(theme = f(it.theme)) } }
    if (!classic) {
        // The one-line home has its own colours; only the glass itself is shared.
        item { HintText(stringResource(R.string.line_theme_classic)) }
        item { LiquidGlassGroup(theme.liquid) { key, f -> e(key) { it.copy(liquid = f(it.liquid)) } } }
        return
    }
    item {
        EditorGroup(stringResource(R.string.editor_presets)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                ThemePreset.entries.forEach { preset ->
                    val selected = preset == theme.preset
                    val colors = ThemeResolver.previewColors(preset, wallpaperPrimary)
                    Column(
                        Modifier
                            .width(96.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(if (selected) 2.dp else 1.dp, if (selected) CahangirColors.Accent else CahangirColors.Hairline, RoundedCornerShape(16.dp))
                            .selectable(selected = selected, role = Role.RadioButton) { e(null) { it.copy(preset = preset, accent = null) } }
                            .padding(Spacing.s),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors[0]).padding(Spacing.s),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(colors[1]))
                            Box(Modifier.size(18.dp).clip(CircleShape).background(colors[2]))
                        }
                        Spacer(Modifier.size(6.dp))
                        Text(presetLabel(preset), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextPrimary, maxLines = 2)
                    }
                }
            }
            if (theme.preset == ThemePreset.ADAPTIVE_WALLPAPER && wallpaperPrimary == null) HintText(stringResource(R.string.theme_adaptive_unavailable))
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_appearance)) {
            ColorRow(stringResource(R.string.theme_accent), theme.accent, { v -> e(null) { it.copy(accent = v) } }, ThemeResolver.previewColors(theme.preset, wallpaperPrimary)[2])
            SettingSlider(stringResource(R.string.theme_surface_opacity), theme.surfaceOpacity, 0.4f..1.4f, pct(theme.surfaceOpacity), { v -> e("theme.op") { it.copy(surfaceOpacity = v) } })
            SettingSlider(stringResource(R.string.editor_corner_radius), theme.cornerScale, 0f..1.6f, pct(theme.cornerScale), { v -> e("theme.r") { it.copy(cornerScale = v) } })
            SettingSlider(stringResource(R.string.theme_glass_depth), theme.glassDepth, 0f..1.5f, pct(theme.glassDepth), { v -> e("theme.glass") { it.copy(glassDepth = v) } })
            HintText(stringResource(R.string.theme_glass_depth_hint))
            SettingSlider(stringResource(R.string.theme_shadow), theme.shadowStrength, 0f..2f, pct(theme.shadowStrength), { v -> e("theme.sh") { it.copy(shadowStrength = v) } })
            ChoiceRow(stringResource(R.string.theme_density), UiDensity.entries, theme.density, {
                stringResource(when (it) { UiDensity.COMPACT -> R.string.density_compact; UiDensity.COMFORTABLE -> R.string.density_comfortable; UiDensity.SPACIOUS -> R.string.density_spacious })
            }) { d -> e(null) { it.copy(density = d) } }
            SwitchRow(stringResource(R.string.theme_strong_contrast), theme.strongTextContrast, { v -> e(null) { it.copy(strongTextContrast = v) } })
        }
    }
    item { LiquidGlassGroup(theme.liquid) { key, f -> e(key) { it.copy(liquid = f(it.liquid)) } } }
    item { PillButton(stringResource(R.string.editor_reset_theme), { e(null) { ThemeConfig(liquid = it.liquid) } }, primary = false) }
}

// ---------------------------------------------------------------------------------------------
// General (home app, wallpaper, focus, restore)
// ---------------------------------------------------------------------------------------------

fun LazyListScope.generalSection(
    config: LauncherConfig,
    isDefaultHome: Boolean,
    version: String,
    edit: ConfigEdit,
    onChooseHome: () -> Unit,
    onWallpaper: () -> Unit,
    onOpenFocus: () -> Unit,
    onRestoreAll: () -> Unit,
    onSaveBackup: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
) {
    item {
        EditorGroup(stringResource(R.string.settings_home_app)) {
            HintText(stringResource(if (isDefaultHome) R.string.settings_is_default else R.string.settings_not_default))
            PillButton(stringResource(R.string.settings_choose_home), onChooseHome)
        }
    }
    item {
        EditorGroup(stringResource(R.string.layout_lock_title)) {
            SwitchRow(
                stringResource(R.string.layout_lock_switch), config.lockLayout,
                { v -> edit(null) { it.copy(lockLayout = v) } },
                stringResource(R.string.layout_lock_hint),
            )
        }
    }
    item {
        EditorGroup(stringResource(R.string.settings_wallpaper)) {
            PillButton(stringResource(R.string.settings_change_wallpaper), onWallpaper, primary = false)
            SettingSlider(
                stringResource(R.string.wallpaper_dim), config.theme.wallpaperDim, 0f..2.5f, pct(config.theme.wallpaperDim),
                { v -> edit("theme.dim") { it.copy(theme = it.theme.copy(wallpaperDim = v)) } },
            )
            HintText(stringResource(R.string.wallpaper_dim_hint))
        }
    }
    item {
        EditorGroup(stringResource(R.string.focus_title)) {
            HintText(stringResource(R.string.focus_limitation))
            PillButton(stringResource(R.string.settings_open_focus), onOpenFocus, primary = false)
        }
    }
    item {
        EditorGroup(stringResource(R.string.backup_title)) {
            HintText(stringResource(R.string.backup_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PillButton(stringResource(R.string.backup_save), onSaveBackup)
                PillButton(stringResource(R.string.backup_open), onOpenBackup, primary = false)
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_restore)) {
            HintText(stringResource(R.string.editor_restore_hint))
            PillButton(stringResource(R.string.editor_restore_all), onRestoreAll, primary = false)
        }
    }
    item { HintText(stringResource(R.string.settings_version, version)) }
}

/** Every customization back to defaults; the user's dock apps are kept. Undoable until Save. */
fun LauncherConfig.restoredDefaults(): LauncherConfig =
    LauncherConfig(
        legacyImported = true,
        dock = DockConfig(apps = dock.apps, initialized = true),
        appsPanel = AppsPanelConfig(apps = appsPanel.apps, initialized = true),
        applications = AppsScreenConfig(hiddenApps = applications.hiddenApps, folders = applications.folders, order = applications.order),
    )

// ---------------------------------------------------------------------------------------------
// Applications Panel
// ---------------------------------------------------------------------------------------------

/** Ordered app list with move/remove controls, shared by the panel and dock sections. */
@Composable
private fun OrderedApps(visible: List<AppEntry>, onMove: (AppEntry, Int) -> Unit, onRemove: (AppEntry) -> Unit, removeLabel: Int) {
    visible.forEachIndexed { index, entry ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(entry, 36.dp)
            Spacer(Modifier.width(Spacing.m))
            Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
            IconAction(CahangirIcons.ChevronUp, stringResource(R.string.move_up_app, entry.label), { onMove(entry, -1) }, enabled = index > 0, size = 40.dp)
            IconAction(CahangirIcons.ChevronDown, stringResource(R.string.move_down_app, entry.label), { onMove(entry, 1) }, enabled = index < visible.lastIndex, size = 40.dp)
            IconAction(CahangirIcons.Close, stringResource(removeLabel) + ": " + entry.label, { onRemove(entry) }, size = 40.dp)
        }
    }
}

fun LazyListScope.appsPanelSection(p: AppsPanelConfig, apps: List<AppEntry>, edit: ConfigEdit) {
    val installed = apps.mapTo(HashSet()) { it.key }
    val byKey = apps.associateBy { it.key }
    val visible = p.visibleApps(installed).mapNotNull { byKey[it] }
    val e: (String?, (AppsPanelConfig) -> AppsPanelConfig) -> Unit = { key, f -> edit(key) { it.copy(appsPanel = f(it.appsPanel)) } }

    item {
        EditorGroup(stringResource(R.string.panel_apps)) {
            HintText(stringResource(R.string.panel_tile_explainer, p.appSlots, p.capacity))
            if (visible.isEmpty()) HintText(stringResource(R.string.panel_empty_hint))
            OrderedApps(visible, { entry, d -> e(null) { it.move(entry.key, d, installed) } }, { entry -> e(null) { it.remove(entry.key) } }, R.string.action_remove_from_panel)
            HintText(stringResource(R.string.dock_count, visible.size, p.appSlots))
        }
    }
    item { SectionLabel(stringResource(R.string.dock_add_apps)) }
    if (visible.size >= p.appSlots) {
        item { Box(Modifier.padding(bottom = Spacing.l)) { HintText(stringResource(R.string.message_panel_full)) } }
    } else {
        items(apps.filter { it.key !in p.apps }, key = { "panel-add-" + it.key.encode() }) { entry ->
            AddAppRow(entry) { e(null) { cfg -> (cfg.add(entry.key, installed) as? ListEdit.Changed)?.value ?: cfg } }
        }
        item { Spacer(Modifier.padding(bottom = Spacing.l)) }
    }
    item {
        EditorGroup(stringResource(R.string.panel_grid)) {
            SettingSlider(
                stringResource(R.string.panel_columns), p.columns.toFloat(), AppsPanelConfig.MIN_COLUMNS.toFloat()..AppsPanelConfig.MAX_COLUMNS.toFloat(), "${p.columns}",
                { v -> e("panel.cols") { it.copy(columns = v.roundToInt()) } }, steps = AppsPanelConfig.MAX_COLUMNS - AppsPanelConfig.MIN_COLUMNS - 1,
            )
            SettingSlider(
                stringResource(R.string.panel_rows), p.rows.toFloat(), AppsPanelConfig.MIN_ROWS.toFloat()..AppsPanelConfig.MAX_ROWS.toFloat(), "${p.rows}",
                { v -> e("panel.rows") { it.copy(rows = v.roundToInt()) } }, steps = AppsPanelConfig.MAX_ROWS - AppsPanelConfig.MIN_ROWS - 1,
            )
            SettingSlider(stringResource(R.string.dock_icon_size), p.iconSizeDp, 36f..68f, dp(p.iconSizeDp), { v -> e("panel.icon") { it.copy(iconSizeDp = v) } })
            SettingSlider(stringResource(R.string.dock_row_spacing), p.rowSpacingDp, 0f..24f, dp(p.rowSpacingDp), { v -> e("panel.rs") { it.copy(rowSpacingDp = v) } })
            SwitchRow(stringResource(R.string.dock_labels), p.showLabels, { v -> e(null) { it.copy(showLabels = v) } })
            if (p.showLabels) {
                SettingSlider(stringResource(R.string.dock_label_size), p.labelSizeSp, 9f..14f, sp(p.labelSizeSp), { v -> e("panel.ls") { it.copy(labelSizeSp = v) } })
            }
            SwitchRow(stringResource(R.string.panel_show_header), p.showHeader, { v -> e(null) { it.copy(showHeader = v) } })
            ChoiceRow(stringResource(R.string.panel_tile_position), listOf(false, true), p.tileFirst, {
                stringResource(if (it) R.string.panel_tile_first else R.string.panel_tile_last)
            }) { v -> e(null) { it.copy(tileFirst = v) } }
        }
    }
    item {
        EditorGroup(stringResource(R.string.editor_appearance)) {
            ChoiceRow(stringResource(R.string.editor_background), SurfaceStyle.entries, p.background, { surfaceLabel(it) }) { s -> e(null) { it.copy(background = s) } }
            if (p.background != SurfaceStyle.NONE) {
                SettingSlider(stringResource(R.string.editor_opacity), p.backgroundOpacity, 0f..1f, pct(p.backgroundOpacity), { v -> e("panel.op") { it.copy(backgroundOpacity = v) } })
                SettingSlider(stringResource(R.string.editor_elevation), p.elevationDp, 0f..16f, dp(p.elevationDp), { v -> e("panel.el") { it.copy(elevationDp = v) } })
            }
            SettingSlider(stringResource(R.string.editor_corner_radius), p.cornerRadiusDp, 0f..40f, dp(p.cornerRadiusDp), { v -> e("panel.r") { it.copy(cornerRadiusDp = v) } })
        }
    }
    item { PillButton(stringResource(R.string.editor_reset_panel), { e(null) { AppsPanelConfig(apps = it.apps, initialized = true) } }, primary = false) }
}

@Composable
private fun AddAppRow(entry: AppEntry, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onAdd).padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(entry, 32.dp)
        Spacer(Modifier.width(Spacing.m))
        Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.action_add), style = MaterialTheme.typography.labelLarge, color = CahangirColors.Accent)
    }
}

// ---------------------------------------------------------------------------------------------
// Applications (full screen)
// ---------------------------------------------------------------------------------------------

fun LazyListScope.applicationsSection(a: AppsScreenConfig, apps: List<AppEntry>, edit: ConfigEdit) {
    val e: (String?, (AppsScreenConfig) -> AppsScreenConfig) -> Unit = { key, f -> edit(key) { it.copy(applications = f(it.applications)) } }
    val byKey = apps.associateBy { it.key }
    item {
        EditorGroup(stringResource(R.string.panel_grid)) {
            ChoiceRow(stringResource(R.string.panel_columns), listOf(0, 3, 4, 5, 6), a.columns, {
                if (it == 0) stringResource(R.string.apps_columns_auto) else "$it"
            }) { n -> e(null) { it.copy(columns = n) } }
            ChoiceRow(stringResource(R.string.panel_rows), listOf(0, 3, 4, 5, 6, 7, 8), a.rows, {
                if (it == 0) stringResource(R.string.apps_columns_auto) else "$it"
            }) { n -> e(null) { it.copy(rows = n) } }
            HintText(stringResource(R.string.apps_pages_hint))
            SettingSlider(stringResource(R.string.dock_icon_size), a.iconSizeDp, 40f..64f, dp(a.iconSizeDp), { v -> e("apps.icon") { it.copy(iconSizeDp = v) } })
            SwitchRow(stringResource(R.string.dock_labels), a.showLabels, { v -> e(null) { it.copy(showLabels = v) } })
        }
    }
    item {
        EditorGroup(stringResource(R.string.apps_organize)) {
            ChoiceRow(stringResource(R.string.apps_sort), AppSort.entries, a.sort, {
                stringResource(com.cahangir.launcher.feature.apps.sortLabel(it))
            }) { v -> e(null) { it.copy(sort = v) } }
            HintText(stringResource(R.string.apps_arrange_explainer))
            SwitchRow(stringResource(R.string.apps_categories), a.showCategories, { v -> e(null) { it.copy(showCategories = v) } }, stringResource(R.string.apps_categories_hint))
            SwitchRow(stringResource(R.string.apps_drop_to_home), a.dropToHome, { v -> e(null) { it.copy(dropToHome = v) } }, stringResource(R.string.apps_drop_to_home_hint))
        }
    }
    item {
        EditorGroup(stringResource(R.string.games_title)) {
            SwitchRow(stringResource(R.string.games_separate), a.separateGames, { v -> e(null) { it.copy(separateGames = v) } }, stringResource(R.string.games_separate_hint))
            val count = apps.count { a.isGame(it.key, it.category) }
            HintText(stringResource(R.string.games_count_hint, count))
        }
    }
    item {
        EditorGroup(stringResource(R.string.apps_hidden_title)) {
            HintText(stringResource(R.string.apps_hidden_explainer))
            val hidden = a.hiddenApps.mapNotNull { byKey[it] }
            if (hidden.isEmpty()) HintText(stringResource(R.string.apps_hidden_none))
            hidden.forEach { entry ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(entry, 36.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                    IconAction(CahangirIcons.Eye, stringResource(R.string.action_unhide) + ": " + entry.label, { e(null) { it.toggleHidden(entry.key) } }, size = 40.dp)
                }
            }
        }
    }
    item { PillButton(stringResource(R.string.editor_reset_apps), { e(null) { AppsScreenConfig(hiddenApps = it.hiddenApps, folders = it.folders, order = it.order) } }, primary = false) }
}
