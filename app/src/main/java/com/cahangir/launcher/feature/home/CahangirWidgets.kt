package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.HomeGlance
import com.cahangir.launcher.data.cahangir.LessonAt
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/*
 * Four more Cahangir home widgets: Today's list, Next lesson, Tasks and Birthdays & holidays. Like Day time and Next up
 * they read only what Cahangir already has on this phone (the day's plan, the timetable, tasks, birthdays and holidays),
 * never invent anything, and stay still: the words change as the day moves, nothing loops. Each adapts to its grid size:
 * one row = the first item only; taller = as many rows as fit, then "+N more".
 */

/** A birthday or a holiday that is coming. */
data class Occasion(val date: LocalDate, val title: String, val birthday: Boolean)

/** What the Cahangir list widgets show, kept fresh by home (LauncherApp) while a widget that needs it is on home. */
data class CahangirHomeData(
    /** null = not read yet. */
    val lessons: List<LessonAt>? = null,
    val tasks: List<TaskItem> = emptyList(),
    /** null = not read yet (the plan has not loaded). */
    val occasions: List<Occasion>? = null,
)

val LocalCahangirHome = compositionLocalOf { CahangirHomeData() }

private val ROW = 26.dp

/** How many list rows fit under a widget's eyebrow line. */
private fun rowsFit(height: Dp): Int = (((height - 22.dp) / (ROW + 4.dp)).toInt()).coerceAtLeast(1)

@Composable
private fun Eyebrow(text: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, maxLines = 1, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1)
    }
}

/** One list row: a short coloured mark, the main words, and a quiet note at the end (a time, a day, a count). */
@Composable
private fun ListLine(mark: Color, title: String, note: String?, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(ROW).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(mark))
        Spacer(Modifier.width(Spacing.s))
        Text(
            title, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (strong) CahangirColors.TextPrimary else CahangirColors.TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (note != null) {
            Spacer(Modifier.width(Spacing.s))
            Text(note, style = MaterialTheme.typography.labelMedium, color = if (strong) CahangirColors.Accent else CahangirColors.TextMuted, maxLines = 1)
        }
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun More(n: Int) {
    if (n > 0) Text(pluralStringResource(R.plurals.widget_more, n, n), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1)
}

/** Today's list: what is on now, then everything still to start today, in order. */
@Composable
internal fun AgendaModule(glance: HomeGlance?, onOpen: (() -> Unit)?) {
    GlassCard(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val narrow = maxWidth < 150.dp
            val fit = rowsFit(maxHeight)
            when {
                glance == null -> EmptyGlance(narrow)
                glance.dayOff -> GlanceWords(stringResource(R.string.glance_today), stringResource(R.string.glance_day_off), null, narrow)
                else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val items: List<Pair<DayRibbon.Span, Boolean>> = listOfNotNull(glance.current?.let { it to true }) +
                        glance.upcoming.filter { it != glance.current }.map { it to false }
                    Eyebrow(stringResource(R.string.glance_today), if (items.isEmpty()) null else items.size.toString())
                    if (items.isEmpty()) Quiet(stringResource(R.string.widget_agenda_empty))
                    else {
                        val shown = if (items.size > fit) items.take((fit - 1).coerceAtLeast(1)) else items
                        shown.forEach { (span, now) ->
                            val title = span.title.ifBlank { stringResource(R.string.glance_untitled) }
                            ListLine(
                                kindColor(span.kind), title,
                                if (now) stringResource(R.string.widget_now) else clock(span.startMin),
                                strong = now,
                            )
                        }
                        More(items.size - shown.size)
                    }
                }
            }
        }
    }
}

/** Next lesson: the class going on (with what is left of it) or the next one, its room, type and when it starts. */
@Composable
internal fun NextLessonModule(data: CahangirHomeData, nowMillis: Long, onOpen: (() -> Unit)?) {
    GlassCard(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            val narrow = maxWidth < 150.dp
            val tall = maxHeight > 120.dp
            val lessons = data.lessons
            val eyebrow = stringResource(R.string.module_next_lesson)
            val next = lessons?.firstOrNull { it.end > nowMillis }
            when {
                lessons == null -> GlanceWords(eyebrow, stringResource(R.string.glance_loading), null, narrow)
                next == null -> GlanceWords(eyebrow, stringResource(R.string.widget_lesson_none), if (narrow) null else stringResource(R.string.widget_lesson_add), narrow)
                else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    val zone = ZoneId.systemDefault()
                    val start = Instant.ofEpochMilli(next.start).atZone(zone)
                    val end = Instant.ofEpochMilli(next.end).atZone(zone)
                    val now = next.start <= nowMillis
                    val whenText = when {
                        now -> stringResource(R.string.glance_peek_now, durationText(((next.end - nowMillis) / 60_000L).toInt().coerceAtLeast(1)))
                        else -> whenLabel(start.toLocalDate(), start.hour * 60 + start.minute, nowMillis)
                    }
                    Text(whenText.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, maxLines = 1)
                    Text(
                        next.lesson.title, style = if (narrow) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                        color = CahangirColors.TextPrimary, maxLines = if (narrow) 2 else 1, overflow = TextOverflow.Ellipsis,
                    )
                    val time = "${clock(start.hour * 60 + start.minute)}–${clock(end.hour * 60 + end.minute)}"
                    val detail = listOfNotNull(time, next.lesson.room?.takeIf { it.isNotBlank() }, kindName(next.lesson.kind)).joinToString(" · ")
                    if (!narrow || tall) Text(detail, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (tall && !narrow) {
                        // Two rows: the lesson after it too.
                        lessons.firstOrNull { it.start >= next.end }?.let { after ->
                            val a = Instant.ofEpochMilli(after.start).atZone(zone)
                            Spacer(Modifier.height(Spacing.s))
                            ListLine(CahangirColors.TextMuted, after.lesson.title, whenLabel(a.toLocalDate(), a.hour * 60 + a.minute, nowMillis))
                        }
                    }
                }
            }
        }
    }
}

/** "In 25 min" today, "Tomorrow 09:00", or the weekday and time. */
@Composable
private fun whenLabel(date: LocalDate, startMin: Int, nowMillis: Long): String {
    val now = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault())
    val today = now.toLocalDate()
    return when (date) {
        today -> stringResource(R.string.glance_in, durationText((startMin - (now.hour * 60 + now.minute)).coerceAtLeast(1)))
        today.plusDays(1) -> stringResource(R.string.widget_tomorrow_at, clock(startMin))
        else -> "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${clock(startMin)}"
    }
}

@Composable
private fun kindName(kind: String?): String? = when (kind?.trim()?.uppercase()) {
    "M" -> stringResource(R.string.widget_kind_m)
    "S" -> stringResource(R.string.widget_kind_s)
    "L" -> stringResource(R.string.widget_kind_l)
    else -> null
}

/** Tasks: open tasks, overdue and soonest due first, then by priority; the count of all open ones in the corner. */
@Composable
internal fun TasksModule(data: CahangirHomeData, nowMillis: Long, onOpen: (() -> Unit)?) {
    GlassCard(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = rowsFit(maxHeight)
            val open = data.tasks.filter { !it.done }.sortedWith(compareBy<TaskItem>({ it.deadline ?: Long.MAX_VALUE }, { priorityRank(it.priority) }))
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow(stringResource(R.string.module_tasks), if (open.isEmpty()) null else pluralStringResource(R.plurals.widget_tasks_open, open.size, open.size))
                if (open.isEmpty()) Quiet(stringResource(R.string.widget_tasks_none))
                else {
                    val shown = if (open.size > fit) open.take((fit - 1).coerceAtLeast(1)) else open
                    shown.forEach { t ->
                        val overdue = t.deadline != null && t.deadline < nowMillis
                        ListLine(
                            if (overdue) CahangirColors.Danger else priorityColor(t.priority), t.title,
                            t.deadline?.let { dueLabel(it, nowMillis) }, strong = overdue,
                        )
                    }
                    More(open.size - shown.size)
                }
            }
        }
    }
}

private fun priorityRank(p: String): Int = when (p) { "urgent" -> 0; "high" -> 1; "medium" -> 2; else -> 3 }

@Composable
private fun priorityColor(p: String): Color = when (p) {
    "urgent", "high" -> CahangirColors.Accent
    "medium" -> CahangirColors.TextSecondary
    else -> CahangirColors.TextMuted
}

@Composable
private fun dueLabel(deadline: Long, nowMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(deadline).atZone(zone)
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    return when {
        deadline < nowMillis -> stringResource(R.string.widget_due_overdue)
        d.toLocalDate() == today -> clock(d.hour * 60 + d.minute)
        d.toLocalDate() == today.plusDays(1) -> stringResource(R.string.widget_tomorrow)
        d.toLocalDate().isBefore(today.plusDays(7)) -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        else -> "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}"
    }
}

/** Birthdays & holidays: the next ones in the coming month, with how many days are left. */
@Composable
internal fun OccasionsModule(data: CahangirHomeData, onOpen: (() -> Unit)?) {
    GlassCard(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = rowsFit(maxHeight)
            val list = data.occasions
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow(stringResource(R.string.widget_occasions_eyebrow))
                when {
                    list == null -> Quiet(stringResource(R.string.glance_loading))
                    list.isEmpty() -> Quiet(stringResource(R.string.widget_occasions_none))
                    else -> {
                        val today = LocalDate.now()
                        val shown = if (list.size > fit) list.take((fit - 1).coerceAtLeast(1)) else list
                        shown.forEach { o ->
                            val days = java.time.temporal.ChronoUnit.DAYS.between(today, o.date).toInt()
                            val note = when (days) {
                                0 -> stringResource(R.string.widget_today)
                                1 -> stringResource(R.string.widget_tomorrow)
                                else -> pluralStringResource(R.plurals.widget_in_days, days, days)
                            }
                            val title = if (o.birthday) stringResource(R.string.widget_birthday_of, o.title) else o.title
                            OccasionLine(o.birthday, title, note, strong = days == 0)
                        }
                        More(list.size - shown.size)
                    }
                }
            }
        }
    }
}

@Composable
private fun OccasionLine(birthday: Boolean, title: String, note: String, strong: Boolean) {
    Row(Modifier.fillMaxWidth().height(ROW).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        // A bright dot for a birthday, a faint one for a holiday.
        Box(
            Modifier.size(8.dp).clip(CircleShape).then(
                if (birthday) Modifier.background(CahangirColors.Accent)
                else Modifier.background(CahangirColors.TextMuted.copy(alpha = 0.25f)),
            ),
        )
        Spacer(Modifier.width(Spacing.s))
        Text(
            title, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (strong) CahangirColors.TextPrimary else CahangirColors.TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.s))
        Text(note, style = MaterialTheme.typography.labelMedium, color = if (strong) CahangirColors.Accent else CahangirColors.TextMuted, maxLines = 1)
    }
}
