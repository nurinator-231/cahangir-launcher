package com.cahangir.launcher.feature.cahangir

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.AlertKinds
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass

/** The three ways Cahangir lets the user know (asked 2026-12-26): it rings, it says it once, or only a quiet notification. */
internal enum class Sound(val style: ReminderStyle, val icon: ImageVector, @param:StringRes val label: Int, @param:StringRes val hint: Int) {
    ALARM(ReminderStyle.ALARM, CahangirIcons.Bell, R.string.sound_alarm, R.string.sound_alarm_hint),
    VOICE(ReminderStyle.VOICE, CahangirIcons.Speaker, R.string.sound_voice, R.string.sound_voice_hint),
    SILENT(ReminderStyle.NOTIFICATION, CahangirIcons.EyeOff, R.string.sound_silent, R.string.sound_silent_hint);

    companion object { fun of(style: ReminderStyle) = entries.firstOrNull { it.style == style } ?: VOICE }
}

/** What each kind of moment does on this phone, and which kind an item is while its title is being typed. */
internal class KindSounds(private val defaults: Map<ItemAlerts.Kind, ItemAlerts.Rule>) {
    fun kind(base: ItemAlerts.Kind, title: String, place: String = "") = AlertKinds.of(base, title, place)
    fun rule(kind: ItemAlerts.Kind): ItemAlerts.Rule {
        val r = defaults[kind] ?: ItemAlerts.DEFAULTS.getValue(kind)
        return ItemAlerts.withKindStyle(r, r, kind)
    }
}

@StringRes
internal fun kindLabel(k: ItemAlerts.Kind): Int = when (k) {
    ItemAlerts.Kind.WAKE -> R.string.alert_kind_wake
    ItemAlerts.Kind.SLEEP -> R.string.alert_kind_sleep
    ItemAlerts.Kind.LESSON -> R.string.alert_kind_lesson
    ItemAlerts.Kind.GO -> R.string.alert_kind_go
    ItemAlerts.Kind.EVENT -> R.string.alert_kind_event
    ItemAlerts.Kind.SESSION -> R.string.alert_kind_session
    ItemAlerts.Kind.DEADLINE -> R.string.alert_kind_deadline
    ItemAlerts.Kind.REMIND -> R.string.alert_kind_remind
    ItemAlerts.Kind.REMINDER -> R.string.alert_kind_reminder
    ItemAlerts.Kind.MEAL -> R.string.alert_kind_meal
}

/**
 * Alarm | Voice | Silent, as three keys in one carved tray; the chosen one stands up out of it. [selected] null = none
 * lit. [compact]: icons only (a settings row), named for TalkBack.
 */
@Composable
internal fun SoundPicker(selected: Sound?, onPick: (Sound) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val tray = RoundedCornerShape(Radii.small)
    val cap = RoundedCornerShape(10.dp)
    val accent = CahangirColors.Accent
    Row(modifier.glass(tray, level = GlassLevel.Card, shadow = false).clip(tray).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Sound.entries.forEach { s ->
            val on = s == selected
            val name = stringResource(s.label)
            Column(
                (if (compact) Modifier.width(44.dp) else Modifier.weight(1f))
                    .heightIn(min = if (compact) 44.dp else 58.dp)
                    .then(if (on) Modifier.glass(cap, level = GlassLevel.Raised, shadow = false).border(1.5.dp, accent, cap) else Modifier)
                    .clip(cap)
                    .selectable(on, role = Role.RadioButton) { onPick(s) }
                    .then(if (compact) Modifier.semantics { contentDescription = name } else Modifier)
                    .padding(vertical = Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(s.icon, null, tint = if (on) accent else CahangirColors.TextSecondary, modifier = Modifier.size(20.dp))
                if (!compact) Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (on) CahangirColors.TextPrimary else CahangirColors.TextSecondary, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/**
 * How one item lets the user know: the sound (or "as its kind", which names the kind and what that does), and when.
 * [rule] null = everything as its [kind].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertChooser(rule: ItemAlerts.Rule?, kind: ItemAlerts.Kind, sounds: KindSounds, title: String? = null, onChange: (ItemAlerts.Rule?) -> Unit) {
    val kindRule = sounds.rule(kind)
    val shown = ItemAlerts.withKindStyle(rule ?: kindRule, kindRule, kind)
    val sound = Sound.of(shown.style)
    val asKind = rule == null || rule.asKind
    val focus = rule?.focus == true
    // The sound and Focus are two choices kept in one rule: changing one leaves the other.
    fun send(r: ItemAlerts.Rule?) = onChange(if (focus) r?.withFocus(true) ?: ItemAlerts.Rule.FOCUS_ONLY else r)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title ?: stringResource(R.string.sound_title), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary,
            modifier = Modifier.padding(top = Spacing.xs))
        SoundPicker(sound.takeIf { shown.on }, { s -> send(ItemAlerts.Rule(shown.offsetMinutes ?: kindRule.offsetMinutes ?: 0, s.style)) }, Modifier.fillMaxWidth())
        Text(stringResource(if (shown.on) sound.hint else R.string.alert_off_hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            ChoiceChip(stringResource(R.string.sound_as_kind, stringResource(kindLabel(kind)), kindRuleText(kindRule)), asKind, { send(null) })
            if (kind.timed) OffsetChips(shown.offsetMinutes.takeIf { !asKind }, off = rule != null && !rule.on) { m ->
                send(if (m == null) ItemAlerts.Rule.OFF else ItemAlerts.Rule(m, rule?.takeIf { it.on && !it.asKind }?.style ?: ReminderStyle.DEFAULT))
            } else ChoiceChip(stringResource(R.string.alert_off), rule != null && !rule.on, { send(ItemAlerts.Rule.OFF) })
        }
        if (kind != ItemAlerts.Kind.REMIND && kind != ItemAlerts.Kind.REMINDER) com.cahangir.launcher.feature.editor.SwitchRow(
            stringResource(R.string.item_focus), focus, { on -> onChange(if (on) rule?.withFocus(true) ?: ItemAlerts.Rule.FOCUS_ONLY else rule?.withFocus(false)) },
            stringResource(if (kind == ItemAlerts.Kind.DEADLINE) R.string.item_focus_task_hint else R.string.item_focus_hint),
        )
    }
}

/** "Voice, 10 min before" / "Off". */
@Composable
private fun kindRuleText(r: ItemAlerts.Rule): String = r.offsetMinutes?.let { m ->
    val s = stringResource(Sound.of(r.style).label)
    if (m == 0) s else stringResource(R.string.sound_and_time, s, offsetText(m))
} ?: stringResource(R.string.alert_off)

@Composable
internal fun offsetText(m: Int): String = if (m == 0) stringResource(R.string.alert_at_start) else stringResource(R.string.alert_before, m)

@Composable
private fun OffsetChips(selected: Int?, off: Boolean, onPick: (Int?) -> Unit) {
    ChoiceChip(stringResource(R.string.alert_off), off, { onPick(null) })
    ItemAlerts.OFFSETS.forEach { m -> ChoiceChip(offsetText(m), !off && selected == m, { onPick(m) }) }
}

/** Alarms page: one kind of moment, its sound as three small keys, and (opened by a tap on its name) when. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KindSoundRow(kind: ItemAlerts.Kind, rule: ItemAlerts.Rule, onChange: (ItemAlerts.Rule) -> Unit) {
    var open by rememberSaveable(kind) { mutableStateOf(false) }
    val shown = ItemAlerts.withKindStyle(rule, rule, kind)
    val shape = RoundedCornerShape(Radii.small)
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(shape).then(if (kind.timed) Modifier.clickable { open = !open } else Modifier).heightIn(min = 48.dp).padding(end = Spacing.s),
                verticalArrangement = Arrangement.Center) {
                Text(stringResource(kindLabel(kind)), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                if (kind.timed) Text(shown.offsetMinutes?.let { offsetText(it) } ?: stringResource(R.string.alert_off),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
            }
            SoundPicker(Sound.of(shown.style).takeIf { shown.on }, { onChange(ItemAlerts.Rule(shown.offsetMinutes ?: 0, it.style)) }, compact = true)
        }
        if (open && kind.timed) FlowRow(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            OffsetChips(shown.offsetMinutes, off = !shown.on) { m -> onChange(if (m == null) ItemAlerts.Rule.OFF else ItemAlerts.Rule(m, shown.style)) }
        }
    }
}
