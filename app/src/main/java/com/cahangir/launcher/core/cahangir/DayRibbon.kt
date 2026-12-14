package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The model behind the Today time ribbon: the waking window, what occupies it and what is free, plus all-day
 * information (birthdays, holidays) that is shown but never subtracted. Built from the server's availability
 * (contract `planning_availability`) or, offline, from planner.js `dayAgenda` on this phone. Pure, unit-tested.
 */
data class DayRibbon(
    val date: LocalDate,
    val wakeMin: Int,
    val sleepMin: Int,
    val spans: List<Span>,
    val info: List<String>,
    val freeMinutes: Int,
    val fromServer: Boolean,
) {
    /** [kind]: busy (commitment) | work (planned session) | free. Minutes from local midnight. */
    data class Span(val startMin: Int, val endMin: Int, val kind: String, val title: String)

    val hasWaking: Boolean get() = sleepMin > wakeMin

    companion object {
        private fun minuteOf(ms: Long, day: LocalDate, zone: ZoneId): Int {
            val t = Instant.ofEpochMilli(ms).atZone(zone)
            return when {
                t.toLocalDate().isBefore(day) -> 0
                t.toLocalDate().isAfter(day) -> 24 * 60
                else -> t.hour * 60 + t.minute
            }
        }

        private fun spans(arr: JsonArray?, kind: String, day: LocalDate, zone: ZoneId): List<Span> = arr.orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val s = o.long("start") ?: return@mapNotNull null
            val en = o.long("end") ?: return@mapNotNull null
            Span(minuteOf(s, day, zone), minuteOf(en, day, zone), kind, o.str("title") ?: "")
        }

        /** One element of the server's `days` array. */
        fun fromServer(day: JsonObject, zone: ZoneId): DayRibbon? {
            val date = day.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
            val waking = day["waking"] as? JsonObject
            val wake = waking?.long("start")?.let { minuteOf(it, date, zone) } ?: 0
            val sleep = waking?.long("end")?.let { minuteOf(it, date, zone) } ?: 0
            val info = (day["info"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("title") }
            return DayRibbon(
                date, wake, sleep,
                spans(day["busy"] as? JsonArray, "busy", date, zone) + spans(day["work"] as? JsonArray, "work", date, zone) +
                    spans(day["free"] as? JsonArray, "free", date, zone),
                info, (day.long("free_minutes") ?: 0).toInt(), fromServer = true,
            )
        }

        /**
         * planner.js `dayAgenda` result (offline). Its free intervals already respect the waking window; all-day
         * events without a busy time_behavior are listed as information, like the server does. [info] adds the
         * local birthdays and holidays of that day (planner.js does not know them).
         */
        fun fromAgenda(agenda: JsonObject, date: LocalDate, zone: ZoneId, wakeMin: Int, sleepMin: Int, info: List<String>): DayRibbon {
            val items = (agenda["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val busy = mutableListOf<Span>()
            val allDay = mutableListOf<String>()
            for (o in items) {
                val s = o.long("start") ?: continue
                val e = o.long("end") ?: continue
                when (o.str("type")) {
                    "event" -> {
                        val blocks = o["blocks"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" } ?: !o.flag("all_day")
                        if (blocks) busy += Span(minuteOf(s, date, zone), minuteOf(e, date, zone), "busy", o.str("title") ?: "")
                        else allDay += o.str("title") ?: ""
                    }
                    "block" -> busy += Span(minuteOf(s, date, zone), minuteOf(e, date, zone), "work", o.str("title") ?: "")
                }
            }
            val free = spans(agenda["free"] as? JsonArray, "free", date, zone)
            return DayRibbon(date, wakeMin, sleepMin, busy + free, allDay.filter { it.isNotBlank() } + info,
                (agenda.long("free_minutes") ?: free.sumOf { it.endMin - it.startMin }.toLong()).toInt(), fromServer = false)
        }

        /** Birthdays and holidays of [date] from local rows (Feb 29 birthdays follow their feb29_rule in other years). */
        fun localInfo(date: LocalDate, birthdays: List<JsonObject>, holidays: List<JsonObject>): List<String> {
            val out = mutableListOf<String>()
            for (b in birthdays) if (birthdayOn(b, date)) out += b.str("person") ?: continue
            for (h in holidays) if (holidayOn(h, date)) out += h.str("title") ?: continue
            return out
        }

        fun birthdayOn(b: JsonObject, date: LocalDate): Boolean {
            val m = b.long("month")?.toInt() ?: return false
            val d = b.long("day")?.toInt() ?: return false
            if (m == 2 && d == 29 && !date.isLeapYear) {
                return if (b.str("feb29_rule") == "mar1") date.monthValue == 3 && date.dayOfMonth == 1 else date.monthValue == 2 && date.dayOfMonth == 28
            }
            return date.monthValue == m && date.dayOfMonth == d
        }

        fun holidayOn(h: JsonObject, date: LocalDate): Boolean {
            val start = h.str("start_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
            val end = h.str("end_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: start
            if (h.flag("yearly")) {
                val s = runCatching { start.withYear(date.year) }.getOrNull() ?: return false
                val e = runCatching { end.withYear(date.year + (end.year - start.year)) }.getOrNull() ?: s
                return !date.isBefore(s) && !date.isAfter(e)
            }
            return !date.isBefore(start) && !date.isAfter(end)
        }
    }
}
