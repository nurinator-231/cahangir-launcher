package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModeSetup
import com.cahangir.launcher.core.config.ModesConfig
import com.cahangir.launcher.core.config.PauseConfig
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.home.dayModeLabel
import com.cahangir.launcher.ui.AppIcon
import kotlin.math.roundToInt

/*
 * Day modes: how home follows today's plan (class, a planned session, the evening), what "Start" on a block does,
 * and the mindful pause before distracting apps. Everything here is optional and off-able one by one.
 */

fun LazyListScope.modesSection(
    draft: LauncherConfig,
    apps: List<AppEntry>,
    editing: DayMode,
    onPickMode: (DayMode) -> Unit,
    edit: ConfigEdit,
) {
    val m = draft.modes
    val setup = m.setup(editing)
    val byKey = apps.associateBy { it.key }
    val e: (String?, (ModesConfig) -> ModesConfig) -> Unit = { key, f -> edit(key) { it.copy(modes = f(it.modes)) } }
    val s: (String?, (ModeSetup) -> ModeSetup) -> Unit = { key, f -> e(key) { it.with(editing, f(it.setup(editing))) } }

    item {
        EditorGroup(stringResource(R.string.modes_group_auto)) {
            HintText(stringResource(R.string.modes_explainer))
            SwitchRow(stringResource(R.string.modes_follow_plan), m.enabled, { v -> e(null) { it.copy(enabled = v) } },
                description = stringResource(R.string.modes_follow_plan_hint))
            SettingSlider(
                stringResource(R.string.modes_evening_start), m.eveningStartMin.toFloat(),
                (15 * 60).toFloat()..(23 * 60 + 45).toFloat(), clockText(m.eveningStartMin),
                { v -> e("modes.evening") { it.copy(eveningStartMin = ((v / 15f).roundToInt() * 15)) } },
                steps = ((23 * 60 + 45 - 15 * 60) / 15) - 1,
            )
            SwitchRow(stringResource(R.string.modes_show_chip), m.showChip, { v -> e(null) { it.copy(showChip = v) } },
                description = stringResource(R.string.modes_show_chip_hint))
            SwitchRow(stringResource(R.string.modes_start_button), m.startButton, { v -> e(null) { it.copy(startButton = v) } },
                description = stringResource(R.string.modes_start_button_hint))
        }
    }
    item {
        val ev = draft.evening
        val v: (String?, (com.cahangir.launcher.core.config.EveningConfig) -> com.cahangir.launcher.core.config.EveningConfig) -> Unit =
            { key, f -> edit(key) { it.copy(evening = f(it.evening)) } }
        EditorGroup(stringResource(R.string.evening_group)) {
            SwitchRow(stringResource(R.string.evening_wrapup), ev.wrapUp, { on -> v(null) { it.copy(wrapUp = on) } },
                description = stringResource(R.string.evening_wrapup_hint))
            SwitchRow(stringResource(R.string.evening_dim), ev.warmDim, { on -> v(null) { it.copy(warmDim = on) } },
                description = stringResource(R.string.evening_dim_hint, clockText(m.eveningStartMin)))
            if (ev.warmDim) {
                SettingSlider(
                    stringResource(R.string.evening_dim_strength), ev.dimStrength.toFloat(),
                    com.cahangir.launcher.core.config.EveningConfig.MIN_STRENGTH.toFloat()..com.cahangir.launcher.core.config.EveningConfig.MAX_STRENGTH.toFloat(),
                    "${ev.dimStrength}%",
                    { x -> v("evening.strength") { it.copy(dimStrength = x.roundToInt()) } },
                )
                ChoiceRow(stringResource(R.string.evening_dim_ramp), listOf(0, 30, 60, 120), ev.rampMinutes,
                    { r -> if (r == 0) stringResource(R.string.evening_ramp_now) else if (r < 60) stringResource(R.string.evening_ramp_min, r) else stringResource(R.string.evening_ramp_hours, r / 60) },
                ) { r -> v(null) { it.copy(rampMinutes = r) } }
                ChoiceRow(stringResource(R.string.evening_dim_until), listOf(4 * 60, 5 * 60, 6 * 60, 7 * 60, 8 * 60), ev.dimEndMin, { clockText(it) }) { end ->
                    v(null) { it.copy(dimEndMin = end) }
                }
                HintText(stringResource(R.string.evening_dim_honest))
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.modes_group_mode)) {
            ChoiceRow(null, DayMode.entries, editing, { dayModeLabel(it) }) { onPickMode(it) }
            HintText(stringResource(
                when (editing) {
                    DayMode.CLASS -> R.string.modes_class_hint
                    DayMode.FOCUS -> R.string.modes_focus_hint
                    DayMode.EVENING -> R.string.modes_evening_hint
                },
            ))
            SwitchRow(stringResource(R.string.modes_mode_on, dayModeLabel(editing)), setup.enabled, { v -> s(null) { it.copy(enabled = v) } })
            if (editing != DayMode.EVENING) KeywordsField(editing, setup.keywords) { list -> s("modes.kw.$editing") { it.copy(keywords = list) } }
        }
    }
    if (!setup.enabled) return

    item {
        EditorGroup(stringResource(R.string.modes_group_panel)) {
            SwitchRow(
                stringResource(R.string.modes_own_panel), setup.customPanel,
                { v ->
                    // Turning it on starts from the usual panel apps, so the mode never begins empty.
                    s(null) { cur -> if (v && !cur.customPanel && cur.apps.isEmpty()) cur.copy(customPanel = true, apps = draft.appsPanel.apps) else cur.copy(customPanel = v) }
                },
                description = stringResource(R.string.modes_own_panel_hint),
            )
            if (setup.customPanel) {
                val chosen = setup.apps.mapNotNull { byKey[it] }
                if (chosen.isEmpty()) HintText(stringResource(R.string.panel_empty_hint))
                chosen.forEachIndexed { index, entry ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(entry, 34.dp)
                        Spacer(Modifier.width(Spacing.m))
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                        IconAction(CahangirIcons.ChevronUp, stringResource(R.string.move_up_app, entry.label),
                            { s(null) { it.copy(apps = it.apps.moved(entry.key, -1)) } }, enabled = index > 0, size = 40.dp)
                        IconAction(CahangirIcons.ChevronDown, stringResource(R.string.move_down_app, entry.label),
                            { s(null) { it.copy(apps = it.apps.moved(entry.key, 1)) } }, enabled = index < chosen.lastIndex, size = 40.dp)
                        IconAction(CahangirIcons.Close, stringResource(R.string.action_remove_from_panel),
                            { s(null) { it.copy(apps = it.apps - entry.key) } }, size = 40.dp)
                    }
                }
                AppPicker(
                    apps = apps.filter { it.key !in setup.apps },
                    full = setup.apps.size >= ModeSetup.MAX_APPS,
                    label = stringResource(R.string.dock_add_apps),
                ) { entry -> s(null) { it.copy(apps = it.apps + entry.key) } }
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.modes_group_start)) {
            HintText(stringResource(R.string.modes_start_explainer))
            SwitchRow(stringResource(R.string.modes_start_focus), setup.startFocus, { v -> s(null) { it.copy(startFocus = v) } },
                description = stringResource(R.string.modes_start_focus_hint))
            val start = setup.startApp?.let { byKey[it] }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (start != null) { AppIcon(start, 32.dp); Spacer(Modifier.width(Spacing.m)) }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.modes_start_app), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                    Text(
                        start?.label ?: stringResource(if (setup.startApp != null) R.string.modes_start_app_missing else R.string.modes_start_app_none),
                        style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, maxLines = 1,
                    )
                }
                if (setup.startApp != null) IconAction(CahangirIcons.Close, stringResource(R.string.modes_start_app_clear), { s(null) { it.copy(startApp = null) } }, size = 40.dp)
            }
            AppPicker(apps = apps, full = false, label = stringResource(R.string.modes_start_app_choose), suggested = setup.apps.toSet(), action = stringResource(R.string.modes_pick)) { entry ->
                s(null) { it.copy(startApp = entry.key) }
            }
        }
    }
}

/** The mindful pause, in Focus's own settings group style (shown in the same Day modes page). */
fun LazyListScope.pauseSection(p: PauseConfig, edit: ConfigEdit) {
    val e: (String?, (PauseConfig) -> PauseConfig) -> Unit = { key, f -> edit(key) { it.copy(pause = f(it.pause)) } }
    item {
        EditorGroup(stringResource(R.string.pause_group)) {
            HintText(stringResource(R.string.pause_explainer))
            SwitchRow(stringResource(R.string.pause_enabled), p.enabled, { v -> e(null) { it.copy(enabled = v) } })
            if (p.enabled) {
                SettingSlider(
                    stringResource(R.string.pause_seconds), p.seconds.toFloat(), 0f..PauseConfig.MAX_SECONDS.toFloat(),
                    if (p.seconds == 0) stringResource(R.string.pause_seconds_none) else stringResource(R.string.pause_seconds_value, p.seconds),
                    { v -> e("pause.s") { it.copy(seconds = v.roundToInt()) } }, steps = PauseConfig.MAX_SECONDS - 1,
                )
                SwitchRow(stringResource(R.string.pause_during_blocks), p.duringBlocks, { v -> e(null) { it.copy(duringBlocks = v) } },
                    description = stringResource(R.string.pause_during_blocks_hint))
            }
            HintText(stringResource(R.string.pause_honest))
        }
    }
}

@Composable
private fun KeywordsField(mode: DayMode, keywords: List<String>, onChange: (List<String>) -> Unit) {
    // Kept as typed (a trailing comma stays while typing); saved as the parsed list.
    var text by remember(mode) { mutableStateOf(keywords.joinToString(", ")) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(stringResource(R.string.modes_keywords), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        CahangirTextField(
            value = text,
            onValueChange = { v -> text = v; onChange(ModeSetup.parseKeywords(v)) },
            placeholder = stringResource(if (mode == DayMode.FOCUS) R.string.modes_keywords_focus_example else R.string.modes_keywords_class_example),
            leadingIcon = CahangirIcons.Search,
            imeAction = ImeAction.Done,
        )
        HintText(stringResource(R.string.modes_keywords_hint))
    }
}

/** A short search over the apps, with the first matches to tap. [suggested] apps come first. */
@Composable
internal fun AppPicker(
    apps: List<AppEntry>,
    full: Boolean,
    label: String,
    suggested: Set<AppKey> = emptySet(),
    action: String? = null,
    onPick: (AppEntry) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    if (full) { HintText(stringResource(R.string.message_panel_full)); return }
    if (!open) {
        PillButton(label, { open = true }, primary = false)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        CahangirTextField(value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.modes_search_apps), leadingIcon = CahangirIcons.Search)
        val q = query.trim()
        val matches = apps
            .filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) }
            .sortedWith(compareByDescending<AppEntry> { it.key in suggested }.thenBy { it.label.lowercase() })
            .take(PICKER_ROWS)
        matches.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPick(entry); open = false; query = "" }
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(entry, 30.dp)
                Spacer(Modifier.width(Spacing.m))
                Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                Text(action ?: stringResource(R.string.action_add), style = MaterialTheme.typography.labelLarge, color = CahangirColors.Accent)
            }
        }
        if (matches.isEmpty()) HintText(stringResource(R.string.modes_no_match))
        PillButton(stringResource(R.string.modes_picker_done), { open = false; query = "" }, primary = false)
    }
}

private const val PICKER_ROWS = 30

private fun List<AppKey>.moved(key: AppKey, delta: Int): List<AppKey> {
    val i = indexOf(key)
    val j = i + delta
    if (i < 0 || j !in indices) return this
    return toMutableList().apply { add(j, removeAt(i)) }
}

private fun clockText(min: Int) = "%02d:%02d".format(min / 60, min % 60)

/** An app chooser row for other settings pages (one pick, then it folds away). */
@Composable
internal fun AppPickerRow(apps: List<AppEntry>, current: AppKey?, onPick: (AppKey) -> Unit) {
    AppPicker(apps = apps, full = false, label = stringResource(R.string.modes_start_app_choose), action = stringResource(R.string.modes_pick)) { onPick(it.key) }
}
