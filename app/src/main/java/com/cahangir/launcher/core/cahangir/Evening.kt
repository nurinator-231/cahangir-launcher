package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.config.EveningConfig

/**
 * The evening, without any UI (unit-tested): what today's wrap-up says, and how strong the warm dim is now.
 */
object Evening {

    /** A task as the wrap-up needs it. */
    data class Task(val title: String, val status: String?, val completedAt: Long?, val deadline: Long?, val deleted: Boolean = false)

    /** A planned session as the wrap-up needs it ([title] already resolved from its task). */
    data class Block(val title: String, val status: String?, val start: Long, val end: Long, val deleted: Boolean = false)

    /** Tomorrow's first commitment or session: [startMin] minutes from midnight. */
    data class Next(val title: String, val startMin: Int, val kind: String)

    data class WrapUp(
        /** Tasks finished today. */
        val doneTasks: Int,
        val sessionsDone: Int,
        val sessionsPlanned: Int,
        /** Up to [MAX_OPEN] titles of what is still open from today (due today or earlier, or a session that passed undone). */
        val stillOpen: List<String>,
        val openCount: Int,
        val tomorrow: Next?,
    ) {
        /** Nothing happened and nothing is waiting: the pill would only say "0". */
        val isEmpty: Boolean get() = doneTasks == 0 && sessionsPlanned == 0 && openCount == 0 && tomorrow == null
    }

    const val MAX_OPEN = 3
    private const val DAY_MS = 86_400_000L

    /**
     * Today's wrap-up at [now]. [dayStart] is today's local midnight; [tomorrowSpans] are tomorrow's ribbon spans
     * from the plan when known (else tomorrow's first session comes from [blocks]).
     */
    fun wrapUp(tasks: List<Task>, blocks: List<Block>, dayStart: Long, now: Long, tomorrowSpans: List<DayRibbon.Span>?): WrapUp {
        val dayEnd = dayStart + DAY_MS
        val live = tasks.filter { !it.deleted }
        val done = live.count { it.status == "done" && (it.completedAt ?: -1) in dayStart until dayEnd }
        val openTasks = live.filter { it.status != "done" && it.status != "cancelled" && (it.deadline ?: Long.MAX_VALUE) < dayEnd }
            .sortedBy { it.deadline }
        val todayBlocks = blocks.filter { !it.deleted && it.start in dayStart until dayEnd }
        val sessionsDone = todayBlocks.count { it.status == "done" }
        val missedBlocks = todayBlocks.filter { it.end <= now && it.status != "done" && it.status != "skipped" }.sortedBy { it.start }
        val open = (openTasks.map { it.title } + missedBlocks.map { it.title })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        val next = tomorrowSpans
            ?.filter { it.kind != "free" && it.endMin > it.startMin && it.startMin < 24 * 60 }
            ?.minByOrNull { it.startMin }
            ?.let { Next(it.title, it.startMin, it.kind) }
            ?: blocks.filter { !it.deleted && it.status != "done" && it.status != "skipped" && it.start in dayEnd until dayEnd + DAY_MS }
                .minByOrNull { it.start }
                ?.let { Next(it.title, ((it.start - dayEnd) / 60_000L).toInt(), "work") }
        return WrapUp(done, sessionsDone, todayBlocks.size, open.take(MAX_OPEN), open.size, next)
    }

    /**
     * How strong the warm dim is (0..[EveningConfig.MAX_STRENGTH]%, as 0..0.6) at [nowMin]. It grows from
     * [eveningStartMin] over the ramp and stays until [EveningConfig.dimEndMin] the next morning. An evening chosen by
     * hand on the mode chip ([manualEvening]) dims at full strength whatever the time.
     */
    fun dimLevel(cfg: EveningConfig, eveningStartMin: Int, nowMin: Int, manualEvening: Boolean): Float {
        if (!cfg.warmDim) return 0f
        val c = cfg.sanitized()
        val max = c.dimStrength / 100f
        val since = when {
            nowMin >= eveningStartMin -> nowMin - eveningStartMin
            nowMin < c.dimEndMin -> nowMin + 24 * 60 - eveningStartMin
            else -> -1
        }
        if (since < 0) return if (manualEvening) max else 0f
        val ramp = if (c.rampMinutes == 0) 1f else (since.toFloat() / c.rampMinutes).coerceIn(0f, 1f)
        // A gentle start: the first minutes barely change anything.
        val eased = ramp * ramp * (3f - 2f * ramp)
        return if (manualEvening) max else max * eased
    }
}
