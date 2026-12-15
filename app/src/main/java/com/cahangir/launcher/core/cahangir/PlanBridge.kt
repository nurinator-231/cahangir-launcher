package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Glue between the stored rows and the shared planner's plan()/replan()/dayAgenda() (planner.js on Rhino).
 * Pure: builds the JSON input and reads the JSON output into what the Plan page shows. Nothing here
 * writes data; the repository saves a preview only after the user confirms it.
 */
object PlanBridge {

    /** A session the planner proposes (or keeps). */
    data class Session(val id: String, val taskId: String, val start: Long, val end: Long, val reason: String, val json: JsonObject)

    data class Moved(val blockId: String, val taskId: String, val fromStart: Long, val toStart: Long, val toEnd: Long)

    data class Capacity(val neededMinutes: Int, val availableMinutes: Int, val availableTodayMinutes: Int, val shortMinutes: Int,
                        val shortages: List<Shortage>)
    data class Shortage(val taskId: String, val deadline: Long, val shortMinutes: Int)

    data class Quality(val valid: Boolean, val score: Int, val overloadedDays: Int, val deadlineRisks: Int, val lowConfidence: Int)

    data class Analysis(val taskId: String, val difficulty: Int, val difficultySource: String, val minutes: Int, val durationSource: String,
                        val confidence: Double, val score: Int, val label: String, val why: String, val energy: String)

    /** What plan() or replan() proposes; nothing is saved until the user confirms. */
    data class Preview(
        val add: List<Session>,
        val remove: List<String>,
        val keptCount: Int,
        val moved: List<Moved>,
        val messages: List<String>,
        val capacity: Capacity?,
        val quality: Quality?,
        val estimated: Set<String>,
        val analysis: Map<String, Analysis>,
        val summary: String?,
        /** replan(): the session the change was about, as the planner rewrote it (done/skipped/actual time). */
        val changedBlocks: List<JsonObject>,
        /** replan(): actual vs planned minutes for duration learning. */
        val history: JsonObject?,
    ) {
        val isEmpty: Boolean get() = add.isEmpty() && remove.isEmpty() && changedBlocks.isEmpty()
    }

    /**
     * Completed sessions with a recorded real duration become learning history
     * ({category, title, estimated_minutes = planned, actual_minutes}); oldest first, at most 50. The title lets
     * planner.js learn per subject ("Fizika" separately from other study work); start_minute (minute of the local day the
     * session really started) lets it learn the usual time of day. Past one-off events (not repeating, not all-day, last
     * [EVENT_HISTORY_DAYS] days) are added as {title, category, start_minute, from_event}: when the user went to the
     * barber or the doctor teaches when such things fit (planner.js learnedTimeFor; durations ignore them).
     */
    fun history(blocks: List<JsonObject>, tasks: Map<String, JsonObject>, events: List<JsonObject> = emptyList(), now: Long = System.currentTimeMillis()): List<JsonObject> =
        eventHistory(events, now) + sessionHistory(blocks, tasks)

    const val EVENT_HISTORY_DAYS = 120L

    fun eventHistory(events: List<JsonObject>, now: Long): List<JsonObject> = events
        .filter { e ->
            val s = e.long("start_at") ?: return@filter false
            !e.flag("deleted") && !e.flag("all_day") && e.str("recurrence").isNullOrBlank() && (e["recurrence"] as? JsonObject) == null &&
                s < now && s > now - EVENT_HISTORY_DAYS * 86_400_000L
        }
        .sortedBy { it.long("start_at") }
        .takeLast(50)
        .map { e -> jsonObjectOf("title" to (e.str("title") ?: ""), "category" to (e.str("category") ?: "general"),
            "start_minute" to PlanCalendar.minuteOfDay(e.long("start_at") ?: 0), "from_event" to true) }

    private fun sessionHistory(blocks: List<JsonObject>, tasks: Map<String, JsonObject>): List<JsonObject> = blocks
        .filter { it.str("status") == "done" && !it.flag("deleted") && it.long("actual_start") != null && it.long("actual_end") != null }
        .sortedBy { it.long("actual_end") }
        .takeLast(50)
        .mapNotNull { b ->
            val planned = ((b.long("end_at") ?: 0) - (b.long("start_at") ?: 0)) / 60_000
            val actual = ((b.long("actual_end") ?: 0) - (b.long("actual_start") ?: 0)) / 60_000
            if (planned <= 0 || actual <= 0) null
            else jsonObjectOf("category" to (tasks[b.str("task_id")]?.str("category") ?: "general"),
                "title" to (tasks[b.str("task_id")]?.str("title") ?: b.str("title") ?: ""), "estimated_minutes" to planned, "actual_minutes" to actual,
                "start_minute" to PlanCalendar.minuteOfDay(b.long("actual_start") ?: 0))
        }

    /**
     * The planner sees each session with its REAL end when it ran longer, so later work is placed after it;
     * the stored row keeps the planned times (for learning) and actual_start/actual_end separately.
     */
    private fun plannerBlock(b: JsonObject): JsonObject {
        val actualEnd = b.long("actual_end")
        return if (b.str("status") == "done" && actualEnd != null) b.with("end_at" to maxOf(actualEnd, b.long("start_at") ?: actualEnd)) else b
    }

    fun input(tasks: List<JsonObject>, events: List<JsonObject>, blocks: List<JsonObject>, now: Long, lang: String,
              history: List<JsonObject> = emptyList(), prefs: JsonObject? = null): String {
        val pairs = mutableListOf<Pair<String, Any?>>(
            "tasks" to JsonArray(tasks), "events" to JsonArray(events), "blocks" to JsonArray(blocks.map(::plannerBlock)),
            "now" to now, "lang" to lang, "history" to JsonArray(history),
        )
        if (prefs != null) pairs += "prefs" to prefs
        return CahangirJson.encodeToString(JsonObject.serializer(), jsonObjectOf(*pairs.toTypedArray()))
    }

    fun parsePlan(json: String): Preview = parse(CahangirJson.parseToJsonElement(json) as JsonObject, null)

    fun parseReplan(json: String): Preview {
        val r = CahangirJson.parseToJsonElement(json) as JsonObject
        return parse(r["plan"] as JsonObject, r)
    }

    private fun parse(p: JsonObject, replan: JsonObject?): Preview {
        val explanations = p["explanations"] as? JsonObject
        fun session(o: JsonObject) = Session(o.str("id") ?: "", o.str("task_id") ?: "", o.long("start_at") ?: 0, o.long("end_at") ?: 0,
            o.str("reason") ?: (explanations?.get(o.str("id") ?: "") as? JsonPrimitive)?.contentOrNullSafe() ?: "", o)
        val add = p.arr("add").map { session(it as JsonObject) }
        val remove = p.arr("remove").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() }
        val messages = (p.arr("conflicts") + p.arr("unscheduled")).mapNotNull { (it as? JsonObject)?.str("message") }
        val cap = (p["capacity"] as? JsonObject)?.let { c ->
            Capacity(c.int("needed_minutes"), c.int("available_minutes"), c.int("available_today_minutes"), c.int("short_minutes"),
                c.arr("shortages").map { s -> (s as JsonObject).let { Shortage(it.str("task_id") ?: "", it.long("deadline") ?: 0, it.int("short_minutes")) } })
        }
        val q = (p["quality"] as? JsonObject)?.let { Quality((it["valid"] as? JsonPrimitive)?.booleanOrNull ?: false, it.int("score"),
            it.arr("overloaded_days").size, it.int("deadline_risks"), it.arr("low_confidence").size) }
        val analysis = (p["analysis"] as? JsonObject)?.mapValues { (id, v) ->
            val a = v as JsonObject
            val d = a["difficulty"] as JsonObject; val du = a["duration"] as JsonObject; val pr = a["priority"] as JsonObject
            Analysis(id, d.int("level"), d.str("source") ?: "unknown", du.int("minutes"), du.str("source") ?: "unknown",
                (du["confidence"] as? JsonPrimitive)?.doubleOrNull ?: 0.0, pr.int("score"), pr.str("label") ?: "", a.str("priority_text") ?: "",
                a.str("energy") ?: "medium")
        } ?: emptyMap()
        val diff = replan?.get("diff") as? JsonObject
        val moved = diff?.arr("moved")?.map { m ->
            val o = m as JsonObject
            Moved(o.str("block_id") ?: "", o.str("task_id") ?: "", (o["from"] as JsonObject).long("start_at") ?: 0,
                (o["to"] as JsonObject).long("start_at") ?: 0, (o["to"] as JsonObject).long("end_at") ?: 0)
        } ?: emptyList()
        // replan() returns every block it was given; only the ones it changed (done/skipped) need saving.
        val changed = replan?.arr("blocks")?.mapNotNull { it as? JsonObject }?.filter { it.str("status") == "done" || it.str("status") == "skipped" } ?: emptyList()
        return Preview(add, remove, p.arr("keep").size, moved, messages, cap, q,
            p.arr("estimated").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() }.toSet(), analysis,
            replan?.str("summary"), changed, replan?.get("history_entry") as? JsonObject)
    }

    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray) ?: emptyList()
    private fun JsonObject.int(key: String): Int = (long(key) ?: (this[key] as? JsonPrimitive)?.doubleOrNull?.toLong() ?: 0L).toInt()
    private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is kotlinx.serialization.json.JsonNull) null else content
}
