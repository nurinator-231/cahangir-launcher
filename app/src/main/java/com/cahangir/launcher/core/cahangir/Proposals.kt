package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Turns a planner.js `parse()` result into proposals the user reviews before anything is saved
 * (nothing the planner understood is stored without confirmation). Tasks map to tasks; fixed
 * commitments (events) become reminders at their start time, because this launcher stores tasks
 * and reminders only. Questions are shown as they are (the planner asks instead of guessing).
 */
object Proposals {
    sealed interface Item { val title: String }
    data class TaskProposal(override val title: String, val deadline: Long?, val estimatedMinutes: Int?, val priority: String, val category: String) : Item
    data class ReminderProposal(override val title: String, val due: Long, val repeat: String?) : Item

    data class Result(val items: List<Item>, val questions: List<String>)

    private val PRIORITIES = setOf("low", "medium", "high", "urgent")

    fun fromParse(json: String): Result {
        val o = CahangirJson.parseToJsonElement(json) as? JsonObject ?: return Result(emptyList(), emptyList())
        val tasks = (o["tasks"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject) }.mapNotNull { t ->
            val title = t.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            TaskProposal(title.take(500), t.long("deadline"), t.long("estimated_minutes")?.toInt(), t.str("priority")?.takeIf { it in PRIORITIES } ?: "medium", t.str("category") ?: "general")
        }
        val events = (o["events"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject) }.mapNotNull { e ->
            val title = e.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val start = e.long("start_at") ?: return@mapNotNull null
            val rec = e["recurrence"]?.takeIf { it is JsonObject }?.toString() ?: e.str("recurrence")
            ReminderProposal(title.take(2000), start, rec)
        }
        // Birthdays / anniversaries: yearly reminders at 00:00 (planner.js "reminders", present only when found).
        val yearly = (o["reminders"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject) }.mapNotNull { r ->
            val text = r.str("text")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val due = r.long("due") ?: return@mapNotNull null
            ReminderProposal(text.take(2000), due, r["repeat"]?.takeIf { it is JsonObject }?.toString() ?: r.str("repeat"))
        }
        val questions = (o["questions"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("text") }
        return Result(tasks + events + yearly, questions)
    }
}
