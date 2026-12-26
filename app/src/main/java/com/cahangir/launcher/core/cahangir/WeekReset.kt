package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.ZoneId

/**
 * "Clear this week" (asked 2026-12-26: a plan the user doesn't like can be wiped after a question). Pure and
 * unit-tested; [com.cahangir.launcher.data.cahangir.CahangirRepository] does the deleting and the bringing back.
 *
 * What repeats keeps repeating: a weekly event or lesson only leaves this one week. What is done stays (it is what
 * happened, and the planner learns from it), and so do birthdays, holidays, repeating reminders and undated tasks.
 */
object WeekReset {
    /** What can be cleared, each on or off in the question. Lessons start off: the timetable is not a plan. */
    enum class Part(val onByDefault: Boolean) { SESSIONS(true), EVENTS(true), TASKS(true), REMINDERS(true), LESSONS(false) }

    /** One thing in the week. [scheduled]: for a repeating event, this week's own start in the series (only it is skipped). */
    data class Item(val entity: String, val id: String, val title: String, val start: Long, val scheduled: Long? = null)

    data class Contents(val weekStart: Long, val items: Map<Part, List<Item>>) {
        val isEmpty: Boolean get() = items.values.all { it.isEmpty() }
        val present: List<Part> get() = Part.entries.filter { !items[it].isNullOrEmpty() }
        fun of(parts: Collection<Part>): List<Item> = parts.flatMap { items[it].orEmpty() }
    }

    /** Local midnights of the Monday of [day]'s week and of the Monday after it. */
    fun weekOf(day: Long, zone: ZoneId): Pair<Long, Long> {
        val monday = java.time.Instant.ofEpochMilli(day).atZone(zone).toLocalDate().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        fun ms(d: java.time.LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        return ms(monday) to ms(monday.plusDays(7))
    }

    /** Noon of the week's Sunday (its last day, for showing the range). */
    fun lastDay(weekStart: Long): Long = weekStart + 6 * 86_400_000L + 43_200_000L

    fun contents(day: Long, events: List<JsonObject>, blocks: List<JsonObject>, tasks: List<JsonObject>, reminders: List<JsonObject>, zone: ZoneId): Contents {
        val (from, to) = weekOf(day, zone)
        val titles = tasks.associate { it.str("id") to it.str("title").orEmpty() }
        val fixed = ArrayList<Item>()
        val lessons = ArrayList<Item>()
        for (e in events) {
            if (e.flag("deleted")) continue
            val id = e.str("id") ?: continue
            val repeats = ItemAlerts.recurrence(e) != null
            val exc = ItemAlerts.exceptions(e)
            ItemAlerts.eventStarts(e, from, to, zone).forEach { s ->
                val item = Item("events", id, e.str("title").orEmpty(), s, if (repeats) ItemAlerts.scheduledStart(exc, s) else null)
                if (e.str("source") == Timetable.SOURCE) lessons.add(item) else fixed.add(item)
            }
        }
        val sessions = blocks.filter { !it.flag("deleted") && it.str("status") != "done" }.mapNotNull { b ->
            val s = b.long("start_at")?.takeIf { it in from until to } ?: return@mapNotNull null
            Item("plan_blocks", b.str("id") ?: return@mapNotNull null, titles[b.str("task_id")].orEmpty().ifBlank { b.str("title").orEmpty() }, s)
        }
        val due = tasks.filter { !it.flag("deleted") && it.str("status") != "done" }.mapNotNull { t ->
            val d = t.long("deadline")?.takeIf { it in from until to } ?: return@mapNotNull null
            Item("tasks", t.str("id") ?: return@mapNotNull null, t.str("title").orEmpty(), d)
        }
        val reminding = reminders.filter { !it.flag("deleted") && !it.flag("done") && ReminderRules.parseRepeat(it) == null }.mapNotNull { r ->
            val at = ReminderRules.effectiveTime(r)?.takeIf { it in from until to } ?: return@mapNotNull null
            Item("reminders", r.str("id") ?: return@mapNotNull null, r.str("text").orEmpty(), at)
        }
        return Contents(from, mapOf(Part.SESSIONS to sessions.sortedBy { it.start }, Part.EVENTS to fixed.sortedBy { it.start },
            Part.TASKS to due.sortedBy { it.start }, Part.REMINDERS to reminding.sortedBy { it.start }, Part.LESSONS to lessons.sortedBy { it.start }))
    }

    /**
     * What a clear took away, kept on this phone so the week can come back: whole [rows] (entity to document with its
     * id), the single weeks of repeating events ([skipped]: event id to their old exceptions for those starts), and this
     * phone's own choices for them (sounds, reminder styles, "remind me at"), which vanish with the items.
     */
    data class Undo(
        val weekStart: Long,
        val count: Int,
        val rows: List<Pair<String, JsonObject>>,
        val skipped: Map<String, ItemAlerts.Exceptions> = emptyMap(),
        val sounds: Map<String, String> = emptyMap(),
        val styles: Map<String, String> = emptyMap(),
        val remindAt: Map<String, Long> = emptyMap(),
    ) {
        fun encode(): String = CahangirJson.encodeToString(JsonObject.serializer(), jsonObjectOf(
            "week" to weekStart, "count" to count,
            "rows" to JsonArray(rows.map { (e, row) -> jsonObjectOf("entity" to e, "row" to row) }),
            "skipped" to jsonObjectOf(*skipped.map { (id, x) -> id to x.toJson() }.toTypedArray()),
            "sounds" to jsonObjectOf(*sounds.toList().toTypedArray()), "styles" to jsonObjectOf(*styles.toList().toTypedArray()),
            "remind_at" to jsonObjectOf(*remindAt.toList().toTypedArray())))

        companion object {
            fun decode(s: String?): Undo? = try {
                (s?.takeIf { it.isNotBlank() }?.let { CahangirJson.parseToJsonElement(it) } as? JsonObject)?.let { o ->
                    fun strings(k: String) = (o[k] as? JsonObject)?.let { m -> m.keys.mapNotNull { id -> m.str(id)?.let { id to it } }.toMap() }.orEmpty()
                    Undo(o.long("week") ?: return null, (o.long("count") ?: 0L).toInt(),
                        (o["rows"] as? JsonArray).orEmpty().mapNotNull { r ->
                            val e = r as? JsonObject ?: return@mapNotNull null
                            (e.str("entity") ?: return@mapNotNull null) to (e["row"] as? JsonObject ?: return@mapNotNull null)
                        },
                        strings("skipped").mapValues { (_, x) -> ItemAlerts.exceptions(jsonObjectOf("exceptions" to x)) },
                        strings("sounds"), strings("styles"),
                        (o["remind_at"] as? JsonObject)?.let { m -> m.keys.mapNotNull { id -> m.long(id)?.let { id to it } }.toMap() }.orEmpty())
                }
            } catch (_: Exception) { null }
        }
    }

    /** What skipping [starts] (starts in the series) replaces in [exc]: nothing for a plain week, the move for a moved one. */
    fun before(exc: ItemAlerts.Exceptions, starts: Collection<Long>): ItemAlerts.Exceptions =
        ItemAlerts.Exceptions(starts.toSet(), exc.moved.filter { it.from in starts })

    /** [now] with the weeks of [before] back in: no longer skipped, and at the time they had been moved to. */
    fun unskip(now: ItemAlerts.Exceptions, before: ItemAlerts.Exceptions): ItemAlerts.Exceptions =
        ItemAlerts.Exceptions(now.cancelled - before.cancelled, now.moved.filter { it.from !in before.cancelled } + before.moved)
}
