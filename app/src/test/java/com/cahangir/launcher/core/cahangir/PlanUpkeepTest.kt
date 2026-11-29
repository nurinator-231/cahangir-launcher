package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanUpkeepTest {
    private val now = 1_000_000_000L
    private val min = 60_000L
    private fun block(id: String, task: String, start: Long, end: Long, vararg extra: Pair<String, Any?>) =
        jsonObjectOf("id" to id, "task_id" to task, "start_at" to start, "end_at" to end, "status" to "confirmed", "locked" to 0, *extra)

    private val blocks = listOf(
        block("past", "t", now - 120 * min, now - 60 * min),
        block("running", "t", now - 30 * min, now + 30 * min),
        block("future", "t", now + 60 * min, now + 120 * min),
        block("pinned", "t", now + 180 * min, now + 240 * min, "locked" to 1),
        block("done", "t", now + 300 * min, now + 360 * min, "status" to "done"),
        block("skipped", "t", now + 400 * min, now + 460 * min, "status" to "skipped"),
        block("other", "x", now + 60 * min, now + 120 * min),
        block("gone", "t", now + 60 * min, now + 120 * min, "deleted" to 1),
    )

    @Test fun completingATaskFinishesTheRunningSessionAndRemovesFutureOnes() {
        val c = PlanUpkeep.afterTaskClosed(blocks, "t", now, completed = true)
        assertEquals(listOf(
            PlanUpkeep.Change.Finish("running", now - 30 * min, now),
            PlanUpkeep.Change.Delete("future"),
            PlanUpkeep.Change.Delete("pinned"),
        ), c)
    }

    @Test fun deletingATaskRemovesRunningAndFutureSessionsButKeepsHistory() {
        val c = PlanUpkeep.afterTaskClosed(blocks, "t", now, completed = false)
        assertEquals(listOf("running", "future", "pinned"), c.map { it.blockId })
        assertTrue(c.all { it is PlanUpkeep.Change.Delete })
    }

    @Test fun otherTasksAreNeverTouched() {
        assertTrue(PlanUpkeep.afterTaskClosed(blocks, "nope", now, completed = true).isEmpty())
    }

    @Test fun staleOnlyWithOpenTasksChangedAfterTheLastPlan() {
        val open = jsonObjectOf("id" to "a", "status" to "todo", "updated_at" to now)
        val done = jsonObjectOf("id" to "b", "status" to "done", "updated_at" to now + 10)
        assertTrue("never planned", PlanUpkeep.isStale(listOf(open), emptyList(), null))
        assertFalse("nothing open to plan", PlanUpkeep.isStale(listOf(done), emptyList(), null))
        assertFalse(PlanUpkeep.isStale(listOf(open), emptyList(), now))
        assertTrue("a task edit after the plan", PlanUpkeep.isStale(listOf(open, done), emptyList(), now + 5))
        assertTrue("an event edit after the plan", PlanUpkeep.isStale(listOf(open), listOf(jsonObjectOf("id" to "e", "updated_at" to now + 20)), now + 5))
    }
}
