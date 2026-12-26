package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LineDial
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LinePalette
import com.cahangir.launcher.core.config.LineSide
import com.cahangir.launcher.core.config.UiDensity
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.LineTheme
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.ui.linePageTitle
import com.cahangir.launcher.ui.lineSideTitle
import kotlin.math.roundToInt

/** Customise: the page in front first (its name, colours, place and neighbours), then the look of all of them. */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.lineSection(config: LauncherConfig, pageId: String, edit: ConfigEdit, select: (EditorSection) -> Unit, show: (String) -> Unit) {
    val line = config.line
    val e: (String?, (LineConfig) -> LineConfig) -> Unit = { key, f -> edit(key) { it.copy(line = f(it.line)) } }
    if (!line.enabled) {
        item { LookGroup(line, e) }
        return
    }
    val page = line.page(pageId) ?: line.pages.first()
    val p: (String?, (LinePage) -> LinePage) -> Unit = { key, f -> e(key) { it.update(page.id, f) } }
    // Colours first: they are what most people come here for, and every page is one tap away.
    item(key = "colours") {
        EditorGroup(stringResource(R.string.line_colours)) {
            PageDots(line, page.id, show)
            AnyColorRow(stringResource(R.string.line_colour_of, linePageTitle(page)), page.accent, LineTheme.swatches, LineTheme.accent(page.copy(accent = null)), "line.acc.${page.id}") { key, v -> p(key) { it.copy(accent = v) } }
            AnyColorRow(stringResource(R.string.line_ground), page.ground, LineTheme.grounds, LineTheme.ground(line, page.copy(ground = null)), "line.gr.${page.id}") { key, v -> p(key) { it.copy(ground = v) } }
            Text(stringResource(R.string.line_ground_hint), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
            ChoiceRow(stringResource(R.string.line_palette), LinePalette.entries, line.palette, { stringResource(when (it) { LinePalette.NIGHT -> R.string.line_night; LinePalette.PAPER -> R.string.line_paper; LinePalette.BLACK -> R.string.line_black }) }) { v -> e(null) { it.copy(palette = v) } }
        }
    }
    item(key = "page-${page.id}") {
        EditorGroup(linePageTitle(page)) {
            val order = line.shown.indexOfFirst { it.id == page.id }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.line_place, order + 1, line.shown.size), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                IconAction(CahangirIcons.ChevronUp, stringResource(R.string.line_move_up), { e(null) { it.move(page.id, -1) } }, enabled = order > 0, tint = CahangirColors.TextPrimary)
                IconAction(CahangirIcons.ChevronDown, stringResource(R.string.line_move_down), { e(null) { it.move(page.id, 1) } }, enabled = order < line.shown.size - 1, tint = CahangirColors.TextPrimary)
                if (page.kind == LinePageKind.PANEL) IconAction(CahangirIcons.Trash, stringResource(R.string.line_remove), { e(null) { it.remove(page.id) } }, tint = CahangirColors.Danger)
                else if (page.kind != LinePageKind.HOME && page.kind != LinePageKind.APPS)
                    IconAction(CahangirIcons.EyeOff, stringResource(R.string.line_hide), { p(null) { it.copy(visible = false) } }, tint = CahangirColors.TextPrimary)
            }
            CahangirTextField(page.name, { v -> p("line.name.${page.id}") { it.copy(name = v.take(LinePage.MAX_NAME)) } }, linePageTitle(page.copy(name = "")), clearDescription = stringResource(R.string.editor_color_default))
            val sides = LineSide.entries
            if (page.kind == LinePageKind.PANEL) ChoiceRow(stringResource(R.string.line_middle), sides - LineSide.NONE, page.centre, { lineSideTitle(it) }) { s -> p(null) { it.copy(centre = s) } }
            ChoiceRow(stringResource(R.string.line_left_side), sides, page.left, { lineSideTitle(it) }) { s -> p(null) { it.copy(left = s) } }
            ChoiceRow(stringResource(R.string.line_right_side), sides, page.right, { lineSideTitle(it) }) { s -> p(null) { it.copy(right = s) } }
        }
    }
    when (page.kind) {
        LinePageKind.HOME -> {
            item(key = "dial") {
                EditorGroup(stringResource(R.string.line_dial)) {
                    ChoiceRow(null, LineDial.entries, line.dial, { stringResource(when (it) { LineDial.ARC -> R.string.line_dial_arc; LineDial.RING -> R.string.line_dial_ring; LineDial.LINE -> R.string.line_dial_line }) }) { d -> e(null) { it.copy(dial = d) } }
                    SwitchRow(stringResource(R.string.line_dial_waking), line.dialWaking, { v -> e(null) { it.copy(dialWaking = v) } }, stringResource(R.string.line_dial_waking_hint))
                    SwitchRow(stringResource(R.string.line_dial_hours), line.dialHours, { v -> e(null) { it.copy(dialHours = v) } })
                }
            }
            item(key = "clock") {
                EditorGroup(stringResource(R.string.editor_clock)) {
                    SettingSlider(stringResource(R.string.line_size), line.clockSizeSp, 64f..140f, line.clockSizeSp.roundToInt().toString(), { v -> e("line.cs") { it.copy(clockSizeSp = v) } })
                    SettingSlider(stringResource(R.string.line_thickness), line.clockWeight.toFloat(), 100f..800f, line.clockWeight.toString(), { v -> e("line.cw") { it.copy(clockWeight = (v / 10).roundToInt() * 10) } })
                    SwitchRow(stringResource(R.string.line_show_date), line.showDate, { v -> e(null) { it.copy(showDate = v) } })
                    SwitchRow(stringResource(R.string.line_show_next), line.showNext, { v -> e(null) { it.copy(showNext = v) } })
                    SwitchRow(stringResource(R.string.line_show_hint), line.showHint, { v -> e(null) { it.copy(showHint = v) } }, stringResource(R.string.line_show_hint_about))
                }
            }
            item(key = "arc") {
                EditorGroup(stringResource(R.string.line_arc_apps)) {
                    SwitchRow(stringResource(R.string.line_show_apps), line.showApps, { v -> e(null) { it.copy(showApps = v) } })
                    SettingSlider(stringResource(R.string.line_app_count), config.dock.maxApps.coerceAtMost(9).toFloat(), 3f..9f, config.dock.maxApps.coerceAtMost(9).toString(), { v -> edit("line.n") { it.copy(dock = it.dock.copy(maxApps = v.roundToInt())) } }, steps = 5)
                    SettingSlider(stringResource(R.string.line_size), line.iconSizeDp, 40f..64f, line.iconSizeDp.roundToInt().toString(), { v -> e("line.is") { it.copy(iconSizeDp = v) } })
                    SwitchRow(stringResource(R.string.line_labels), line.iconLabels, { v -> e(null) { it.copy(iconLabels = v) } })
                    SwitchRow(stringResource(R.string.line_recent_key), line.recentKey, { v -> e(null) { it.copy(recentKey = v) } })
                    SwitchRow(stringResource(R.string.line_board_dock), line.boardDock, { v -> e(null) { it.copy(boardDock = v) } })
                    PillButton(stringResource(R.string.line_choose_arc), { select(EditorSection.DOCK) }, primary = false)
                }
            }
        }
        LinePageKind.APPS -> item(key = "apps") {
            EditorGroup(stringResource(R.string.line_page_apps)) {
                SwitchRow(stringResource(R.string.line_letters), line.letters, { v -> e(null) { it.copy(letters = v) } }, stringResource(R.string.line_letters_hint))
                SwitchRow(stringResource(R.string.line_keyboard), line.searchKeyboard, { v -> e(null) { it.copy(searchKeyboard = v) } })
                PillButton(stringResource(R.string.line_more_apps), { select(EditorSection.APPLICATIONS) }, primary = false)
            }
        }
        LinePageKind.FLIGHT -> item(key = "flight") {
            EditorGroup(stringResource(R.string.line_page_flight)) {
                SwitchRow(stringResource(R.string.line_tilt), line.tiltHorizon, { v -> e(null) { it.copy(tiltHorizon = v) } }, stringResource(R.string.line_tilt_hint))
            }
        }
        else -> Unit
    }
    item(key = "look") {
        EditorGroup(stringResource(R.string.line_look)) {
            ChoiceRow(stringResource(R.string.line_weight), listOf(0, 1, 2, 3), line.weight, { stringResource(listOf(R.string.line_w0, R.string.line_w1, R.string.line_w2, R.string.line_w3)[it]) }) { v -> e(null) { it.copy(weight = v) } }
            SwitchRow(stringResource(R.string.line_glass), line.glass, { v -> e(null) { it.copy(glass = v) } }, stringResource(R.string.line_glass_hint))
            if (line.glass) PillButton(stringResource(R.string.line_glass_more), { select(EditorSection.THEME) }, primary = false)
            val theme = config.theme
            SettingSlider(stringResource(R.string.editor_corner_radius), theme.cornerScale, 0f..1.6f, "${(theme.cornerScale * 100).roundToInt()}%", { v -> edit("theme.r") { it.copy(theme = it.theme.copy(cornerScale = v)) } })
            ChoiceRow(stringResource(R.string.theme_density), UiDensity.entries, theme.density, {
                stringResource(when (it) { UiDensity.COMPACT -> R.string.density_compact; UiDensity.COMFORTABLE -> R.string.density_comfortable; UiDensity.SPACIOUS -> R.string.density_spacious })
            }) { d -> edit(null) { it.copy(theme = it.theme.copy(density = d)) } }
            SwitchRow(stringResource(R.string.theme_strong_contrast), theme.strongTextContrast, { v -> edit(null) { it.copy(theme = it.theme.copy(strongTextContrast = v)) } })
            SwitchRow(stringResource(R.string.line_alive), line.alive, { v -> e(null) { it.copy(alive = v) } }, stringResource(R.string.line_alive_hint))
            SwitchRow(stringResource(R.string.line_haptics), line.haptics, { v -> e(null) { it.copy(haptics = v) } })
        }
    }
    item(key = "pages") {
        EditorGroup(stringResource(R.string.line_pages)) {
            ChoiceRow(stringResource(R.string.line_start_page), line.shown, line.shown.firstOrNull { it.id == line.startPage } ?: line.shown.first(), { linePageTitle(it) }) { v -> e(null) { it.copy(startPage = v.id) } }
            if (line.startPage == "home") ChoiceRow(stringResource(R.string.line_start_screen), listOf(-1, 0, 1), line.startSide, { s ->
                val h = line.pages.first { it.kind == LinePageKind.HOME }
                if (s == 0) stringResource(R.string.line_dial) else lineSideTitle(if (s < 0) h.left else h.right)
            }) { v -> e(null) { it.copy(startSide = v) } }
            val gone = line.pages.filter { !it.visible }
            if (gone.isNotEmpty()) {
                Text(stringResource(R.string.line_hidden_pages), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    gone.forEach { h -> PillButton(linePageTitle(h), { e(null) { it.update(h.id) { x -> x.copy(visible = true) } } }, primary = false) }
                }
            }
            if (line.pages.size < LineConfig.MAX_PAGES) {
                Text(stringResource(R.string.line_add_page), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    (LineSide.entries - LineSide.NONE - LineSide.FOLDERS - LineSide.SEARCH).forEach { s -> PillButton(lineSideTitle(s), { e(null) { it.add(s) } }, primary = false) }
                }
            }
        }
    }
    item(key = "more") {
        EditorGroup(stringResource(R.string.line_more)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                listOf(EditorSection.MODULES, EditorSection.DOCK, EditorSection.APPS_PANEL, EditorSection.ICONS, EditorSection.GESTURES, EditorSection.MODES, EditorSection.NOTIFICATIONS, EditorSection.GENERAL)
                    .forEach { s -> PillButton(stringResource(s.label), { select(s) }, primary = false) }
            }
        }
    }
    item(key = "reset") { PillButton(stringResource(R.string.line_reset), { e(null) { LineConfig(swiped = true) } }, primary = false, modifier = Modifier.padding(bottom = Spacing.l)) }
    item(key = "classic") { LookGroup(line, e) }
}

@Composable
private fun LookGroup(line: LineConfig, e: (String?, (LineConfig) -> LineConfig) -> Unit) {
    EditorGroup(stringResource(R.string.look_title)) {
        HomeLookChoice(line.enabled, { v -> e(null) { it.copy(enabled = v) } })
        Text(stringResource(R.string.look_hint), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
    }
}

/** Every page as its two colours; a tap brings it up above, ready to be changed. */
@Composable
private fun PageDots(line: LineConfig, current: String, show: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        line.shown.forEach { pg ->
            val on = pg.id == current
            Column(
                Modifier.clip(MaterialTheme.shapes.medium).then(if (on) Modifier.background(CahangirColors.AccentContainer) else Modifier)
                    .selectable(selected = on, role = Role.Tab, onClick = { show(pg.id) }).padding(horizontal = 9.dp, vertical = Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val ground = LineTheme.ground(line, pg)
                Box(Modifier.size(34.dp).clip(CircleShape).border(1.dp, CahangirColors.Hairline, CircleShape).background(ground), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(LineTheme.accentOn(LineTheme.accent(pg), ground)))
                }
                Text(linePageTitle(pg), style = MaterialTheme.typography.labelLarge, color = if (on) CahangirColors.TextPrimary else CahangirColors.TextSecondary, maxLines = 1)
            }
        }
    }
}

/** Ready colours, the page's own one first, and any other from three sliders behind the last circle. */
@Composable
internal fun AnyColorRow(label: String, selected: Long?, swatches: List<Long>, own: Color, key: String, onSelect: (String?, Long?) -> Unit) {
    val custom = selected != null && selected !in swatches
    var open by remember(key) { mutableStateOf(custom) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Dot(own, selected == null, stringResource(R.string.editor_color_default)) { open = false; onSelect(null, null) }
            swatches.filter { Color(it) != own }.forEach { argb -> Dot(Color(argb), selected == argb, stringResource(R.string.editor_color_swatch, String.format("#%06X", argb and 0xFFFFFF))) { open = false; onSelect(null, argb) } }
            Dot(if (custom) Color(selected!!) else CahangirColors.SurfaceMuted, custom, stringResource(R.string.line_any_colour), plus = true) { open = !open }
        }
        if (open) {
            val now = Color(selected ?: (own.toArgb().toLong() and 0xFFFFFFFFL))
            val hsv = remember(key, open) { FloatArray(3).also { android.graphics.Color.colorToHSV(now.toArgb(), it) } }
            var h by remember(hsv) { mutableStateOf(hsv[0]) }
            var s by remember(hsv) { mutableStateOf(hsv[1]) }
            var v by remember(hsv) { mutableStateOf(hsv[2]) }
            fun send() = onSelect(key, android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL)
            SettingSlider(stringResource(R.string.line_hue), h, 0f..360f, h.roundToInt().toString(), { h = it; send() })
            SettingSlider(stringResource(R.string.line_saturation), s, 0f..1f, "${(s * 100).roundToInt()}%", { s = it; send() })
            SettingSlider(stringResource(R.string.line_lightness), v, 0f..1f, "${(v * 100).roundToInt()}%", { v = it; send() })
        }
    }
}

@Composable
private fun Dot(color: Color, selected: Boolean, description: String, plus: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .border(if (selected) 2.dp else 1.dp, if (selected) CahangirColors.Accent else CahangirColors.Hairline, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = description }
            .padding(5.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) { if (plus) Icon(CahangirIcons.Plus, null, tint = if (color.luminance() > 0.5f) Color.Black else Color.White, modifier = Modifier.size(18.dp)) }
}
