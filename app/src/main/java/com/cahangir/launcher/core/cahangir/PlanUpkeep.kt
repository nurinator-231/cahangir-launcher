package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonObject

/**
 * Keeps saved plan sessions (plan_blocks) consistent with task changes made outside the planner, without a
 * planner run: a completed or deleted task must not keep sessions in the agenda. Pure, so it is unit-tested.
 * Anything that needs new times (a changed deadline, a new task) is a fresh "Make plan" preview instead,
 * which [isStale] tells the Plan page to offer.
 */
object PlanUpkeep {
    sealed class Change {
        abstract val blockId: String
        /** A future session of a closed task: removed (tombstone, synced). */
        data class Delete(override val blockId: String) : Change()
        /** The session running right now when the task was completed: done, ending now (duration learning). */
        data class Finish(override val blockId: String, val actualStart: Long, val actualEnd: Long) : Change()
    }

    /**
     * Sessions of [taskId] to change when the task is completed ([completed] = true) or deleted. Past sessions,
     * done and skipped ones are history and stay. A running session is finished when the task is completed and
     * removed when it is deleted. Pinned sessions are included: the pin protected a time for work that is over.
     */
    fun afterTaskClosed(blocks: List<JsonObject>, taskId: String, now: Long, completed: Boolean): List<Change> = blocks
        .filter { it.str("task_id") == taskId && !it.flag("deleted") && it.str("status") != "done" && it.str("status") != "skipped" }
        .mapNotNull { b ->
            val id = b.str("id") ?: return@mapNotNull null
            val start = b.long("start_at") ?: return@mapNotNull null
            val end = b.long("end_at") ?: return@mapNotNull null
            when {
                end <= now -> null
                start < now && completed -> Change.Finish(id, b.long("actual_start") ?: start, now)
                else -> Change.Delete(id)
            }
        }

    /** Tasks that still have a session ahead (not done/skipped/deleted, ending after [now]), in any week. */
    fun tasksWithFutureSessions(blocks: List<JsonObject>, now: Long): Set<String> = blocks
        .filter { !it.flag("deleted") && it.str("status") != "done" && it.str("status") != "skipped" && (it.long("end_at") ?: 0) > now }
        .mapNotNull { it.str("task_id") }.toSet()

    /**
     * Whether the saved plan may be out of date: a task or event changed after the last confirmed plan
     * ([lastPlanAt], null = never planned) while there are open tasks to plan.
     */
    fun isStale(tasks: List<JsonObject>, events: List<JsonObject>, lastPlanAt: Long?): Boolean {
        val open = tasks.any { !it.flag("deleted") && it.str("status") != "done" }
        if (!open) return false
        if (lastPlanAt == null) return true
        return (tasks + events).any { (it.long("updated_at") ?: 0) > lastPlanAt }
    }
}
