package com.cahangir.launcher.core.cahangir

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject

/**
 * A pasted list is merged into what is already saved, never rebuilt from scratch (the user's rule, 2026-12-20): a line
 * that is already in Cahangir is not added twice, and a line that names a saved item with new details updates that item.
 * Pure (rows in, one decision per line out), unit-tested in ImportMergeTest. Lessons are matched by [Timetable] rules in
 * the ViewModel, so they are not handled here.
 */
object ImportMerge {
    sealed interface Action {
        /** Nothing like it is saved: added as a new item. */
        data object New : Action
        /** Exactly this is already saved ([id] in [entity]): skipped unless the user keeps it anyway. */
        data class Same(val entity: String, val id: String) : Action
        /** The same item with new details: [id] in [entity] is updated with [patch]; [what] names the changed fields. */
        data class Update(val entity: String, val id: String, val patch: Map<String, Any?>, val what: List<String>) : Action
    }

    /** Saved rows the list is compared with (live rows only). */
    data class Saved(
        val tasks: List<JsonObject> = emptyList(),
        val events: List<JsonObject> = emptyList(),
        val reminders: List<JsonObject> = emptyList(),
        val goals: List<JsonObject> = emptyList(),
        val birthdays: List<JsonObject> = emptyList(),
        val holidays: List<JsonObject> = emptyList(),
    )

    /** Minutes → epoch ms on [d] in [zone]. */
    fun at(d: LocalDate, minute: Int, zone: ZoneId): Long = d.atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant().toEpochMilli()

    fun decide(e: ImportFormat.Entry, saved: Saved, zone: ZoneId, today: LocalDate): Action {
        val key = ImportFormat.fold(e.title)
        fun same(o: JsonObject, field: String) = ImportFormat.fold(o.str(field).orEmpty()) == key
        fun dayOf(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        return when (e.kind) {
            ImportFormat.Kind.TASK -> {
                val old = saved.tasks.firstOrNull { same(it, "title") && it.str("status") != "done" } ?: return Action.New
                val id = old.str("id") ?: return Action.New
                val day = e.date ?: if (e.start != null) today else null
                val deadline = if (e.optional) null else day?.let { at(it, e.start ?: (23 * 60 + 59), zone) }
                val priority = if (e.optional) "low" else e.priority
                val patch = linkedMapOf<String, Any?>()
                val what = mutableListOf<String>()
                if (deadline != null && deadline != old.long("deadline")) { patch["deadline"] = deadline; what += "deadline" }
                if (priority != null && priority != old.str("priority")) { patch["priority"] = priority; what += "priority" }
                if (e.minutes != null && e.minutes.toLong() != old.long("estimated_minutes")) { patch["estimated_minutes"] = e.minutes; what += "length" }
                if (e.category != null && e.category != old.str("category")) { patch["category"] = e.category; what += "category" }
                if (patch.isEmpty()) Action.Same("tasks", id) else Action.Update("tasks", id, patch, what)
            }
            ImportFormat.Kind.EVENT -> {
                val day = e.date ?: return Action.New
                val start = e.start ?: return Action.New
                val s = at(day, start, zone)
                val t = at(day, e.endMinute ?: (start + 60), zone)
                // The same one-off meeting on the same day; a weekly event is the timetable's, not matched here.
                val old = saved.events.firstOrNull { same(it, "title") && it["recurrence"].let { r -> r == null || r is kotlinx.serialization.json.JsonNull } &&
                    dayOf(it.long("start_at")) == day } ?: return Action.New
                val id = old.str("id") ?: return Action.New
                val patch = linkedMapOf<String, Any?>()
                val what = mutableListOf<String>()
                if (s != old.long("start_at") || t != old.long("end_at")) { patch["start_at"] = s; patch["end_at"] = t; what += "time" }
                if (e.place != null && e.place != old.str("location")) { patch["location"] = e.place; what += "place" }
                if (patch.isEmpty()) Action.Same("events", id) else Action.Update("events", id, patch, what)
            }
            ImportFormat.Kind.REMINDER -> {
                val day = e.date ?: return Action.New
                val start = e.start ?: return Action.New
                val due = at(day, start, zone)
                val old = saved.reminders.firstOrNull { same(it, "text") && !it.flag("done") && dayOf(it.long("due")) == day } ?: return Action.New
                val id = old.str("id") ?: return Action.New
                if (old.long("due") == due) Action.Same("reminders", id) else Action.Update("reminders", id, mapOf("due" to due, "snooze" to null), listOf("time"))
            }
            ImportFormat.Kind.GOAL -> {
                val old = saved.goals.firstOrNull { same(it, "title") } ?: return Action.New
                val id = old.str("id") ?: return Action.New
                val patch = linkedMapOf<String, Any?>()
                val what = mutableListOf<String>()
                if (e.weeklyMinutes != null && e.weeklyMinutes.toLong() != old.long("weekly_minutes")) { patch["weekly_minutes"] = e.weeklyMinutes; what += "weekly" }
                if (e.priority != null && e.priority != old.str("priority")) { patch["priority"] = e.priority; what += "priority" }
                if (e.category != null && e.category != old.str("category")) { patch["category"] = e.category; what += "category" }
                if (patch.isEmpty()) Action.Same("goals", id) else Action.Update("goals", id, patch, what)
            }
            ImportFormat.Kind.BIRTHDAY -> {
                val d = e.date ?: return Action.New
                val old = saved.birthdays.firstOrNull { same(it, "person") } ?: return Action.New
                val id = old.str("id") ?: return Action.New
                val patch = linkedMapOf<String, Any?>()
                if (d.monthValue.toLong() != old.long("month") || d.dayOfMonth.toLong() != old.long("day")) { patch["month"] = d.monthValue; patch["day"] = d.dayOfMonth }
                if (e.year != null && e.year.toLong() != old.long("year")) patch["year"] = e.year
                if (patch.isEmpty()) Action.Same("birthdays", id) else Action.Update("birthdays", id, patch, listOf("date"))
            }
            ImportFormat.Kind.HOLIDAY -> {
                val d = e.date ?: return Action.New
                val old = saved.holidays.firstOrNull { h ->
                    same(h, "title") && (h.flag("yearly") || h.str("start_date")?.take(4) == d.year.toString())
                } ?: return Action.New
                val id = old.str("id") ?: return Action.New
                val start = d.toString()
                val end = e.endDate?.toString()
                if (old.str("start_date") == start && old.str("end_date") == end) Action.Same("holidays", id)
                else Action.Update("holidays", id, mapOf("start_date" to start, "end_date" to end), listOf("date"))
            }
            ImportFormat.Kind.LESSON -> Action.New
        }
    }
}
