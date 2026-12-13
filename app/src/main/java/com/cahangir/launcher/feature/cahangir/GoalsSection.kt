package com.cahangir.launcher.feature.cahangir

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.long
import com.cahangir.launcher.core.cahangir.str
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Goal categories, in the order the chips show them (same list as CahangirAI's GOAL_CATEGORIES). */
private val CATEGORIES = listOf("study" to R.string.goal_cat_study, "cyber" to R.string.goal_cat_cyber, "sport" to R.string.goal_cat_sport,
    "growth" to R.string.goal_cat_growth, "work" to R.string.goal_cat_work, "health" to R.string.goal_cat_health)

private fun categoryLabel(c: String?) = CATEGORIES.firstOrNull { it.first == c }?.second ?: R.string.goal_cat_general

private fun hm(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }

private fun hours(minutes: Long): String = if (minutes % 60 == 0L) "${minutes / 60}" else "%.1f".format(minutes / 60.0)

/**
 * Goals: weekly targets (physics exam prep, cyber security study, sport...). Each shows this week's minutes against
 * its target; below them, today's free time is offered to the goals furthest behind (planner.js suggestFreeTime on
 * this phone). "Add" saves a task and a session at that time; nothing is planned without a tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoalsSection(vm: CahangirViewModel) {
    LaunchedEffect(Unit) { vm.refreshGoals() }
    val ui by vm.goals.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Text(stringResource(R.string.goals_intro), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        if (ui.loaded && ui.goals.isEmpty()) {
            Text(stringResource(R.string.goals_none), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
        }
        ui.goals.forEach { g -> GoalCard(g) { g.str("id")?.let(vm::deleteGoal) } }
        OutlinePill(stringResource(R.string.goals_add), { adding = true }, icon = CahangirIcons.Plus)

        if (ui.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.xs))
            Text(stringResource(R.string.goals_suggestions), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
            if (ui.goals.isEmpty()) Text(stringResource(R.string.goals_defaults_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
            ui.suggestions.forEach { s -> SuggestionRow(s) { vm.acceptSuggestion(s) } }
        } else if (ui.loaded) {
            Text(stringResource(R.string.goals_no_room), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        }
    }
    if (adding) GoalDialog(onSave = { title, cat, minutes, deadline, prio -> vm.saveGoal(title, cat, minutes, deadline, prio); adding = false }, onDismiss = { adding = false })
}

@Composable
private fun GoalCard(g: JsonObject, onDelete: () -> Unit) {
    val weekly = g.long("weekly_minutes") ?: 0
    val done = g.long("done_minutes") ?: 0
    val fraction = if (weekly > 0) (done.toFloat() / weekly).coerceIn(0f, 1f) else 0f
    val shape = RoundedCornerShape(Radii.card)
    Column(Modifier.fillMaxWidth().glass(shape).clip(shape).padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.str("title") ?: "", style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val deadline = g.long("deadline")?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                val days = deadline?.let { ChronoUnit.DAYS.between(LocalDate.now(), it) }
                val meta = listOfNotNull(stringResource(categoryLabel(g.str("category"))),
                    days?.takeIf { it >= 0 }?.let { stringResource(R.string.goals_deadline_in, it.toInt()) })
                Text(meta.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
            }
            IconAction(CahangirIcons.Trash, stringResource(R.string.goals_delete), onDelete)
        }
        Spacer(Modifier.height(Spacing.s))
        // Progress as a groove carved into the glass with the done part lit, same language as the time ribbon.
        val label = stringResource(R.string.goals_progress, hours(done), hours(weekly))
        Box(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(CahangirColors.SurfaceMuted)
                .semantics { contentDescription = label },
        ) {
            if (fraction > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(RoundedCornerShape(5.dp)).background(CahangirColors.Accent))
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(label, style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted)
    }
}

@Composable
private fun SuggestionRow(s: JsonObject, onAccept: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Row(
        Modifier.fillMaxWidth().glass(shape, level = GlassLevel.Raised, shadow = false).clip(shape).padding(start = Spacing.m, end = Spacing.s, top = Spacing.s, bottom = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.str("title") ?: "", style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kind = when (s.str("kind")) {
                "deep" -> R.string.goals_kind_deep
                "focus" -> R.string.goals_kind_focus
                "sport" -> R.string.goals_kind_sport
                else -> R.string.goals_kind_review
            }
            Text("${hm(s.long("start") ?: 0)}–${hm(s.long("end") ?: 0)}  ·  ${stringResource(kind)}",
                style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        }
        Spacer(Modifier.width(Spacing.s))
        Keycap(stringResource(R.string.goals_take), onAccept, icon = CahangirIcons.Plus)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalDialog(onSave: (String, String, Int, Long?, String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("study") }
    var hoursPerWeek by rememberSaveable { mutableStateOf(3) }
    var deadline by rememberSaveable { mutableStateOf<String?>(null) }
    var priority by rememberSaveable { mutableStateOf("medium") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goals_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(title, { title = it }, stringResource(R.string.goals_name_hint))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    CATEGORIES.forEach { (key, label) -> ChoiceChip(stringResource(label), category == key, { category = key }) }
                }
                Text(stringResource(R.string.goals_hours_week), style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    listOf(1, 2, 3, 5, 8, 12).forEach { h -> ChoiceChip(stringResource(R.string.duration_h, h), hoursPerWeek == h, { hoursPerWeek = h }) }
                }
                Text(stringResource(R.string.goals_priority), style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    listOf("low" to R.string.goals_prio_low, "medium" to R.string.goals_prio_medium, "high" to R.string.goals_prio_high)
                        .forEach { (k, l) -> ChoiceChip(stringResource(l), priority == k, { priority = k }) }
                }
                OutlinePill(deadline?.let { stringResource(R.string.goals_deadline_set, it) } ?: stringResource(R.string.goals_deadline_pick), {
                    val d = deadline?.let(LocalDate::parse) ?: LocalDate.now().plusWeeks(4)
                    DatePickerDialog(context, { _, y, m, day -> deadline = LocalDate.of(y, m + 1, day).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }, icon = CahangirIcons.Calendar)
            }
        },
        confirmButton = {
            PillButton(stringResource(R.string.save), {
                if (title.isNotBlank()) {
                    val ms = deadline?.let { LocalDate.parse(it).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
                    onSave(title, category, hoursPerWeek * 60, ms, priority)
                }
            }, primary = title.isNotBlank())
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
