package com.cahangir.launcher.core.cahangir

/**
 * What the Cahangir home widgets show, worked out from today's [DayRibbon] at minute [nowMin] (from local midnight):
 * how much of the waking day is left, how much of that is still free, and what is on now or next. Pure, unit-tested.
 */
data class HomeGlance(
    val wakeMin: Int,
    val sleepMin: Int,
    val nowMin: Int,
    /** No planning today (the waking window is empty). */
    val dayOff: Boolean,
    /** Waking minutes left today (0 once the day is over). */
    val leftMin: Int,
    /** Free minutes left today (not taken by a commitment or a planned session). */
    val freeLeftMin: Int,
    /** 0..1: how far through the waking day it is. */
    val progress: Float,
    /** The commitment or session happening now, if any. */
    val current: DayRibbon.Span?,
    /** The next commitment or session that starts later today, if any. */
    val next: DayRibbon.Span?,
    /** Commitments and sessions still to start today, soonest first. */
    val upcoming: List<DayRibbon.Span>,
    val spans: List<DayRibbon.Span>,
) {
    companion object {
        fun of(day: DayRibbon, nowMin: Int): HomeGlance {
            val wake = day.wakeMin
            val sleep = day.sleepMin
            val dayOff = !day.hasWaking
            val from = nowMin.coerceAtLeast(wake)
            val left = if (dayOff) 0 else (sleep - from).coerceAtLeast(0)
            val taken = day.spans.filter { it.kind != "free" && it.endMin > it.startMin }
            val free = day.spans.filter { it.kind == "free" && it.endMin > it.startMin }
            val freeLeft = when {
                dayOff || left == 0 -> 0
                // The plan's own free intervals (they already respect buffers and the waking window).
                free.isNotEmpty() -> free.sumOf { (minOf(it.endMin, sleep) - maxOf(it.startMin, from)).coerceAtLeast(0) }
                // Otherwise: the rest of the waking day minus what is taken (overlaps counted once).
                else -> left - takenMinutes(taken, from, sleep)
            }
            val total = (sleep - wake).coerceAtLeast(1)
            return HomeGlance(
                wakeMin = wake, sleepMin = sleep, nowMin = nowMin, dayOff = dayOff,
                leftMin = left,
                freeLeftMin = freeLeft.coerceIn(0, left),
                progress = if (dayOff) 0f else ((nowMin - wake).toFloat() / total).coerceIn(0f, 1f),
                current = taken.filter { nowMin >= it.startMin && nowMin < it.endMin }.minByOrNull { it.endMin },
                next = taken.filter { it.startMin > nowMin }.minByOrNull { it.startMin },
                upcoming = taken.filter { it.startMin > nowMin }.sortedBy { it.startMin },
                spans = day.spans,
            )
        }

        /** Minutes of [from, to) covered by any of [spans], each minute counted once. */
        private fun takenMinutes(spans: List<DayRibbon.Span>, from: Int, to: Int): Int {
            var total = 0
            var reach = from
            for (s in spans.sortedBy { it.startMin }) {
                val a = maxOf(s.startMin, reach)
                val b = minOf(s.endMin, to)
                if (b > a) { total += b - a; reach = b }
            }
            return total
        }

        /** "2 h 05 min" style parts: hours and minutes of [minutes]. */
        fun split(minutes: Int): Pair<Int, Int> = (minutes.coerceAtLeast(0) / 60) to (minutes.coerceAtLeast(0) % 60)
    }
}
