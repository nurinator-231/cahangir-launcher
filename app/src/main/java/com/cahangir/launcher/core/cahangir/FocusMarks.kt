package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonObject
import java.time.ZoneId

/**
 * Focus that turns itself on: a calendar item can carry a mark ([ItemAlerts.Rule.focus], "fokus" in a pasted list or the
 * switch in the item's editor), and while such an item lasts a Focus session runs (asked for 2026-12-26: "I study, and it
 * knows by itself that Instagram has to close"). Which apps are held back is the user's own list on Focus; whether the
 * session is locked is the setting there. Pure, unit-tested; the Android side is `data/cahangir/FocusAlarms`.
 */
object FocusMarks {
    const val PREFIX = "focus:"
    /** A rest shorter than this is not worth a session. */
    private const val SHORTEST_MS = 60_000L

    data class Span(val key: String, val title: String, val start: Long, val end: Long)

    /**
     * Marked items that touch [from, to): events and lessons (every week of a repeating one), and open study sessions,
     * marked themselves or through their task. [marked]: "events:<id>", "plan_blocks:<id>", "tasks:<id>".
     */
    fun spans(events: List<JsonObject>, blocks: List<JsonObject>, tasks: List<JsonObject>, marked: Set<String>, from: Long, to: Long, zone: ZoneId): List<Span> {
        if (marked.isEmpty()) return emptyList()
        val out = ArrayList<Span>()
        fun add(entity: String, id: String, title: String, start: Long, end: Long) {
            if (end > from && start < to && end - start >= SHORTEST_MS) out += Span("$PREFIX$entity:$id:$start", title, start, end)
        }
        for (e in events) {
            val id = e.str("id") ?: continue
            if (ItemAlerts.target("events", id) !in marked || e.flag("deleted") || e.flag("all_day")) continue
            val first = e.long("start_at") ?: continue
            val length = (e.long("end_at") ?: continue) - first
            val moved = ItemAlerts.exceptions(e).moved.associateBy { it.start }
            ItemAlerts.eventStarts(e, from - maxOf(length, DAY_MS), to, zone).forEach { s -> add("events", id, e.str("title").orEmpty(), s, moved[s]?.end ?: (s + length)) }
        }
        val titles = tasks.associate { it.str("id").orEmpty() to it.str("title").orEmpty() }
        for (b in blocks) {
            val id = b.str("id") ?: continue
            val task = b.str("task_id")
            if (ItemAlerts.target("plan_blocks", id) !in marked && (task == null || ItemAlerts.target("tasks", task) !in marked)) continue
            if (b.flag("deleted") || b.str("status") == "done" || b.str("status") == "skipped") continue
            add("plan_blocks", id, titles[task].orEmpty().ifBlank { b.str("title").orEmpty() }, b.long("start_at") ?: continue, b.long("end_at") ?: continue)
        }
        return out.sortedBy { it.start }
    }

    /** Running now and not begun yet (once begun it is never begun again, so an emergency exit or an end by hand stays). */
    fun due(spans: List<Span>, begun: Set<String>, now: Long): List<Span> = spans.filter { it.start <= now && it.end - now >= SHORTEST_MS && it.key !in begun }

    /** When the next one starts, or null. */
    fun next(spans: List<Span>, now: Long): Long? = spans.filter { it.start > now }.minOfOrNull { it.start }

    private const val DAY_MS = 86_400_000L
}
