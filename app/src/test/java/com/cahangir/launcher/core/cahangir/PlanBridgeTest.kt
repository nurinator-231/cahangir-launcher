package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The full path the Plan page uses: stored rows -> PlanBridge.input -> planner.js plan()/replan() on Rhino -> Preview. */
class PlanBridgeTest {
    private val originalTz = TimeZone.getDefault()
    @After fun restoreTz() = TimeZone.setDefault(originalTz)

    private val engine = PlannerEngine { listOf("planner.js" to java.io.File("src/main/assets/planner/planner.js").readText()) }

    private fun at(day: Int, h: Int, m: Int = 0): Long = Calendar.getInstance().apply { clear(); set(2026, Calendar.NOVEMBER, day, h, m) }.timeInMillis
    private fun task(id: String, vararg extra: Pair<String, Any?>) =
        jsonObjectOf("id" to id, "title" to id, "category" to "study", "priority" to "medium", "status" to "todo", "created_at" to 1, *extra)

    @Test fun planProposesExplainedSessionsAndHonestCapacity() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val tasks = listOf(task("essay", "title" to "Write the essay", "estimated_minutes" to 120, "deadline" to at(16, 23, 59)), task("notes", "title" to "Organize notes"))
        val events = listOf(jsonObjectOf("id" to "lec", "title" to "Lecture", "start_at" to at(14, 10), "end_at" to at(14, 12)))
        val p = PlanBridge.parsePlan(engine.callJson("plan", PlannerEngine.jsonArg(PlanBridge.input(tasks, events, emptyList(), at(14, 8), "en"))))
        assertTrue(p.add.isNotEmpty())
        assertTrue("every session explains itself", p.add.all { it.reason.isNotBlank() })
        assertTrue("no session overlaps the lecture", p.add.none { it.start < at(14, 12) && it.end > at(14, 10) })
        assertEquals(setOf("notes"), p.estimated) // its duration was estimated, not invented as the user's
        assertEquals("estimated", p.analysis.getValue("notes").durationSource)
        assertTrue(p.quality!!.valid)
        assertTrue(p.capacity!!.availableMinutes > 0)
    }

    @Test fun birthdaysBecomeYearlyMidnightReminderProposalsOnRhino() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val r = Proposals.fromParse(engine.callJson("parse", "Anamın ad günü iyunun 12-sidir. Toyumuzun ildönümü 20 avqust", at(29, 22).toDouble()))
        val items = r.items.filterIsInstance<Proposals.ReminderProposal>()
        assertEquals(listOf("Anamın ad günü", "Toyumuzun ildönümü"), items.map { it.title })
        assertEquals(0, r.items.count { it is Proposals.TaskProposal })
        val june12 = Calendar.getInstance().apply { clear(); set(2027, Calendar.JUNE, 12, 0, 0) }.timeInMillis
        assertEquals(june12, items[0].due)
        val repeat = CahangirJson.parseToJsonElement(items[0].repeat!!) as JsonObject
        assertEquals("yearly", repeat.str("type"))
        // The alarm side then moves it exactly one year on, at 00:00 again.
        val next = ReminderRules.nextDue(june12, repeat, june12, java.time.ZoneId.of("Asia/Baku"))
        assertEquals(Calendar.getInstance().apply { clear(); set(2028, Calendar.JUNE, 12, 0, 0) }.timeInMillis, next)
    }

    @Test fun planningAgainAfterSavingNeverDuplicatesSessions() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val tasks = listOf(task("essay", "estimated_minutes" to 120, "deadline" to at(16, 23, 59)), task("read", "estimated_minutes" to 45, "priority" to "high"))
        val first = PlanBridge.parsePlan(engine.callJson("plan", PlannerEngine.jsonArg(PlanBridge.input(tasks, emptyList(), emptyList(), at(14, 8), "en"))))
        assertTrue(first.add.isNotEmpty())
        // Saved exactly as CahangirRepository.applyPlan stores them.
        val saved = first.add.map { s -> jsonObjectOf("id" to s.id, "task_id" to s.taskId, "start_at" to s.start, "end_at" to s.end, "status" to "confirmed", "locked" to 0) }
        val again = PlanBridge.parsePlan(engine.callJson("plan", PlannerEngine.jsonArg(PlanBridge.input(tasks, emptyList(), saved, at(14, 8), "en"))))
        assertTrue("nothing new to add: ${again.add}", again.add.isEmpty())
        assertTrue(again.remove.isEmpty())
        assertTrue(again.isEmpty)
        // Each task's minutes are planned once, in total.
        assertEquals(120L, first.add.filter { it.taskId == "essay" }.sumOf { (it.end - it.start) / 60_000 })
        assertEquals(45L, first.add.filter { it.taskId == "read" }.sumOf { (it.end - it.start) / 60_000 })
    }

    @Test fun completedTaskSessionsCleanedLocallyAreNotReplanned() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val tasks = listOf(task("essay", "estimated_minutes" to 60, "status" to "done"))
        val blocks = listOf(jsonObjectOf("id" to "b1", "task_id" to "essay", "start_at" to at(14, 15), "end_at" to at(14, 16), "status" to "confirmed", "locked" to 0))
        val changes = PlanUpkeep.afterTaskClosed(blocks, "essay", at(14, 9), completed = true)
        assertEquals(listOf<PlanUpkeep.Change>(PlanUpkeep.Change.Delete("b1")), changes)
        val p = PlanBridge.parsePlan(engine.callJson("plan", PlannerEngine.jsonArg(PlanBridge.input(tasks, emptyList(), emptyList(), at(14, 9), "en"))))
        assertTrue("a done task gets no new sessions", p.add.isEmpty())
    }

    @Test fun replanAfterOverrunMovesTheNextSessionAndRecordsHistory() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val tasks = listOf(task("py", "title" to "Study Python", "estimated_minutes" to 60), task("rep", "title" to "Write report", "estimated_minutes" to 60))
        val blocks = listOf(
            jsonObjectOf("id" to "b1", "task_id" to "py", "start_at" to at(14, 9), "end_at" to at(14, 10), "status" to "confirmed", "locked" to 0),
            jsonObjectOf("id" to "b2", "task_id" to "rep", "start_at" to at(14, 10, 15), "end_at" to at(14, 11, 15), "status" to "confirmed", "locked" to 0),
        )
        val change = jsonObjectOf("type" to "overrun", "block_id" to "b1", "actual_minutes" to 100)
        val p = PlanBridge.parseReplan(engine.callJson("replan", PlannerEngine.jsonArg(PlanBridge.input(tasks, emptyList(), blocks, at(14, 10, 40), "en")),
            PlannerEngine.jsonArg(CahangirJson.encodeToString(JsonObject.serializer(), change))))
        assertEquals(listOf("b2"), p.moved.map { it.blockId })
        assertTrue(p.moved.single().toStart >= at(14, 10, 40))
        assertEquals("done", p.changedBlocks.single { it.str("id") == "b1" }.str("status"))
        assertEquals(100L, p.history!!.long("actual_minutes"))
        assertTrue(p.summary!!.contains("moved"))
    }

    @Test fun barberGivenOnlyADayIsPlannedThatDayInOpeningHours() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val tasks = listOf(task("b", "title" to "Bərbərə getmək", "category" to "personal", "deadline" to at(15, 23, 59)))
        val prefs = jsonObjectOf("waking" to jsonObjectOf("default" to listOf("07:00", "23:00")))
        val p = PlanBridge.parsePlan(engine.callJson("plan", PlannerEngine.jsonArg(PlanBridge.input(tasks, emptyList(), emptyList(), at(14, 9), "az", prefs = prefs))))
        val s = p.add.single()
        assertTrue("on the day it was given for", s.start >= at(15, 10) && s.end <= at(15, 19))
        assertEquals(45L * 60_000, s.end - s.start)
        assertEquals("kind", p.analysis.getValue("b").durationSource)
    }

    @Test fun historyLearnsTimeOfDayFromSessionsAndPastEvents() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val tasks = mapOf("t" to task("t"))
        val done = jsonObjectOf("id" to "b", "task_id" to "t", "status" to "done", "start_at" to at(10, 16), "end_at" to at(10, 17),
            "actual_start" to at(10, 16, 30), "actual_end" to at(10, 17, 30))
        val past = jsonObjectOf("id" to "e1", "title" to "Bərbər", "start_at" to at(1, 15), "end_at" to at(1, 16))
        val weekly = jsonObjectOf("id" to "e2", "title" to "Fizika", "start_at" to at(2, 9), "recurrence" to "{\"type\":\"weekly\"}")
        val future = jsonObjectOf("id" to "e3", "title" to "Bərbər", "start_at" to at(20, 15))
        val h = PlanBridge.history(listOf(done), tasks, listOf(past, weekly, future), at(14, 9))
        assertEquals(2, h.size)
        assertEquals(15L * 60, h[0].long("start_minute")); assertEquals("Bərbər", h[0].str("title"))
        assertEquals(16L * 60 + 30, h[1].long("start_minute")); assertEquals(60L, h[1].long("actual_minutes"))
    }

    @Test fun historyComesFromCompletedSessionsWithRealTimes() {
        val tasks = mapOf("t" to task("t"))
        val done = jsonObjectOf("id" to "b", "task_id" to "t", "status" to "done", "start_at" to 0L, "end_at" to 3_600_000L,
            "actual_start" to 0L, "actual_end" to 6_000_000L)
        val planned = jsonObjectOf("id" to "c", "task_id" to "t", "status" to "confirmed", "start_at" to 0L, "end_at" to 3_600_000L)
        val h = PlanBridge.history(listOf(done, planned), tasks)
        assertEquals(1, h.size)
        assertEquals(60L, h[0].long("estimated_minutes")); assertEquals(100L, h[0].long("actual_minutes")); assertEquals("study", h[0].str("category"))
    }
}
