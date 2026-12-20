package com.cahangir.launcher.core.cahangir

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject

/**
 * Two things are never at the same time (the user's rule). This finds the nearest free time for something that would
 * land on another item, and the overlaps already on a day, so Cahangir can offer "move it to the next free time" or move
 * a flexible study session by itself. Pure, unit-tested in FreeSlotTest.
 */
object FreeSlot {
    data class Span(val start: Long, val end: Long, val id: String? = null, val title: String = "", val type: String = "") {
        fun overlaps(s: Long, e: Long) = start < e && s < end
    }

    /** Waking window of a day in minutes after midnight (default 08:00–22:00), from the planning settings. */
    fun interface Waking { fun of(day: LocalDate): Pair<Int, Int> }

    val DEFAULT_WAKING = Waking { 8 * 60 to 22 * 60 }
    private const val STEP = 5 * 60_000L
    private const val DAY = 86_400_000L

    /**
     * The first start at or after [from] where [length] fits between [busy] spans, inside the waking window of its day,
     * looking at most [days] days ahead; null when nothing fits. Starts are on 5-minute steps.
     */
    fun next(busy: List<Span>, length: Long, from: Long, zone: ZoneId, waking: Waking = DEFAULT_WAKING, days: Int = 7, gap: Long = 0L): Long? {
        if (length <= 0) return null
        val sorted = busy.sortedBy { it.start }
        var day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        repeat(days + 1) {
            val (wake, sleep) = waking.of(day)
            if (sleep > wake) {
                val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val open = maxOf(dayStart + wake * 60_000L, from)
                val close = dayStart + sleep * 60_000L
                var t = ceilStep(open)
                while (t + length <= close) {
                    val clash = sorted.firstOrNull { it.overlaps(t - gap, t + length + gap) }
                    if (clash == null) return t
                    t = ceilStep(clash.end + gap)
                }
            }
            day = day.plusDays(1)
        }
        return null
    }

    private fun ceilStep(ms: Long): Long = ((ms + STEP - 1) / STEP) * STEP

    /**
     * Timed items of one planner.js dayAgenda that overlap (pairs, each once, earlier first). Only things that take time
     * count: events that block time (not all-day, not informational) and study sessions. Reminders and deadlines are
     * moments, birthdays and holidays are information: they never clash.
     */
    fun overlaps(items: List<JsonObject>): List<Pair<Span, Span>> {
        val timed = items.mapNotNull { spanOf(it) }.sortedBy { it.start }
        val out = mutableListOf<Pair<Span, Span>>()
        for (i in timed.indices) for (j in i + 1 until timed.size) {
            if (timed[j].start >= timed[i].end) break
            if (timed[i].id != timed[j].id) out += timed[i] to timed[j]
        }
        return out
    }

    /** The span of an agenda item when it takes time, else null. */
    fun spanOf(item: JsonObject): Span? {
        val type = item.str("type") ?: return null
        val start = item.long("start") ?: return null
        val end = item.long("end") ?: return null
        if (end <= start) return null
        val takesTime = when (type) {
            "event" -> !item.flag("all_day") && (item["blocks"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" } ?: true)
            "block" -> item.str("status") != "done" && item.str("status") != "skipped"
            else -> false
        }
        return if (takesTime) Span(start, end, item.str("id"), item.str("title").orEmpty(), type) else null
    }

    /** Busy spans of several days of agenda (for [next]); [exclude] = the item being moved. */
    fun busyOf(days: Collection<JsonObject>, exclude: String? = null): List<Span> =
        days.flatMap { d -> (d["items"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::spanOf) } }
            .filter { it.id == null || it.id != exclude }.distinctBy { Triple(it.id, it.start, it.end) }

    const val ONE_DAY = DAY
}
