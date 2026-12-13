package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The universal command input (home chat box and microphone). Typed text and a speech transcript take the
 * same path: [Command.Request] → server pipeline (or the offline fallback) → [Command.Reply].
 *
 * Honesty rules (unit-tested):
 *  - [Saved.SERVER] only when the server answered `executed` with `saved = server`.
 *  - [Saved.PHONE] when the item exists only on this phone, waiting to sync. Never shown as saved on the server.
 *  - [Saved.NONE] for questions, answers, cancellations and failures.
 */
object Command {

    enum class Channel(val wire: String) { TEXT("text"), VOICE("voice") }

    enum class Status { EXECUTED, CLARIFY, CONFIRM, ANSWERED, CLIENT_ACTION, CANCELLED, REJECTED, OFFLINE_PREVIEW }

    enum class Saved { SERVER, PHONE, NONE }

    /** One labelled line of the compact preview ("Time" → "10:00"). Keys are stable; the UI localises them. */
    data class PreviewLine(val key: String, val value: String)

    sealed interface Action {
        /** Open the Plan page with a replan preview for [change] (planner.js on the phone; nothing changes until confirmed). */
        data class Replan(val change: JsonObject?) : Action
        data class Open(val target: String) : Action
        /** A task was completed on the server: its future sessions go (PlanUpkeep) after the next sync. */
        data class PlanUpkeep(val taskId: String) : Action
        /** The user tapped a created item: open it (a task or reminder in its edit dialog, a meeting in the plan). */
        data class OpenItem(val entity: String, val id: String) : Action
    }

    /**
     * One thing the server understood from a message ("Belə başa düşdüm …"), shown before anything is saved and
     * editable by the user. After saving, [id] is set. [estimate] is a learned hint only; [minutes] is what the user
     * stated or chose, and only that is stored. [raw] keeps fields this version does not know, sent back untouched.
     */
    data class Item(
        val entity: String,
        val title: String,
        val date: String? = null,
        val time: String? = null,
        val minutes: Int? = null,
        val estimate: Int? = null,
        val priority: String = "medium",
        val optional: Boolean = false,
        val note: String? = null,
        val problem: String? = null,
        val id: String? = null,
        val raw: JsonObject = JsonObject(emptyMap()),
    ) {
        val isTask: Boolean get() = entity == TASKS
        /** Meetings and reminders need a day and a time; a task needs only a name. */
        val complete: Boolean get() = title.isNotBlank() && (isTask || (date != null && time != null))

        /** What goes back to the server: the original object with the user's edits on top. */
        fun toWire(): JsonObject = raw.with("entity" to entity, "title" to title.trim().take(300), "date" to date, "time" to time,
            "minutes" to minutes, "priority" to priority, "optional" to (optional && isTask))

        companion object {
            const val TASKS = "tasks"
            const val EVENTS = "events"
            const val REMINDERS = "reminders"
            val PRIORITIES = listOf("low", "medium", "high", "urgent")
            private val DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")
            private val TIME = Regex("""^([01]\d|2[0-3]):[0-5]\d$""")

            fun parse(o: JsonObject): Item? {
                val entity = o.str("entity")?.takeIf { it == TASKS || it == EVENTS || it == REMINDERS } ?: return null
                val title = o.str("title")?.takeIf { it.isNotBlank() } ?: return null
                return Item(
                    entity = entity, title = title,
                    date = o.str("date")?.takeIf { DATE.matches(it) },
                    time = o.str("time")?.takeIf { TIME.matches(it) },
                    minutes = o.long("minutes")?.toInt()?.takeIf { it in 5..720 },
                    estimate = o.long("estimate")?.toInt()?.takeIf { it in 5..720 },
                    priority = o.str("priority")?.takeIf { it in PRIORITIES } ?: "medium",
                    optional = o.flag("optional"),
                    note = o.str("note"), problem = o.str("problem"), id = o.str("id"), raw = o,
                )
            }
        }
    }

    data class Reply(
        val status: Status,
        val message: String,
        val sessionId: String? = null,
        val options: List<String> = emptyList(),
        val title: String? = null,
        val category: String? = null,
        val preview: List<PreviewLine> = emptyList(),
        val entity: String? = null,
        val id: String? = null,
        val saved: Saved = Saved.NONE,
        val action: Action? = null,
        val note: String? = null,
        /** Offline fallback only: what would be saved on this phone if the user confirms. */
        val offline: Proposals.Result? = null,
        /** Several things from one message: to confirm (and edit) when [status] is CONFIRM, with ids when EXECUTED. */
        val items: List<Item> = emptyList(),
    ) {
        val waitsForUser: Boolean get() = status == Status.CLARIFY || status == Status.CONFIRM || status == Status.OFFLINE_PREVIEW
    }

    private val PREVIEW_KEYS = listOf("date", "time", "duration", "status", "notify")

    /** Parses the server's answer (contract `assistant_command`). Unknown fields are ignored. */
    fun parse(o: JsonObject): Reply {
        val status = when (o.str("status")) {
            "executed" -> Status.EXECUTED
            "needs_clarification" -> Status.CLARIFY
            "needs_confirmation" -> Status.CONFIRM
            "answered" -> Status.ANSWERED
            "client_action" -> Status.CLIENT_ACTION
            "cancelled" -> Status.CANCELLED
            else -> Status.REJECTED
        }
        val p = o["preview"] as? JsonObject
        val lines = if (p == null) emptyList() else PREVIEW_KEYS.mapNotNull { k -> p.str(k)?.takeIf { it.isNotBlank() }?.let { PreviewLine(k, it) } }
        val a = o["client_action"] as? JsonObject
        val action = when (a?.str("type")) {
            "replan" -> Action.Replan(a["change"] as? JsonObject)
            "open" -> a.str("target")?.let { Action.Open(it) }
            // With task_id: a finished task's sessions go after sync. With date (a changed day): re-plan now.
            "plan_upkeep" -> a.str("task_id")?.let { Action.PlanUpkeep(it) } ?: a.str("date")?.let { Action.Replan(null) }
            else -> null
        }
        val saved = if (status == Status.EXECUTED && o.str("saved") == "server") Saved.SERVER else Saved.NONE
        return Reply(
            status = status,
            message = o.str("message") ?: "",
            sessionId = o.str("session_id")?.takeIf { status == Status.CLARIFY || status == Status.CONFIRM },
            options = (o["options"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.take(6),
            title = p?.str("title"),
            category = p?.str("category"),
            preview = lines,
            entity = o.str("entity"),
            id = o.str("id"),
            saved = saved,
            action = action,
            note = o.str("note"),
            items = (o["items"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(Item::parse) }.take(10),
        )
    }

    /**
     * Offline (or server older than schema 6): the shared planner on the phone understood [result]. Nothing is
     * saved yet; the user confirms, then the items are stored on this phone and wait to sync.
     */
    fun offlinePreview(result: Proposals.Result, offlineMessage: String, nothingMessage: String): Reply =
        if (result.items.isEmpty()) Reply(Status.REJECTED, result.questions.firstOrNull() ?: nothingMessage)
        else Reply(Status.OFFLINE_PREVIEW, offlineMessage, title = result.items.first().title, offline = result,
            preview = result.items.drop(1).map { PreviewLine("also", it.title) })

    /** After the user confirmed the offline preview: honest wording is the caller's string, the flag is fixed here. */
    fun savedOnPhone(message: String, count: Int): Reply = Reply(Status.EXECUTED, message, saved = Saved.PHONE,
        preview = listOf(PreviewLine("count", count.toString())))

    /** Yes / no words the confirmation buttons send (the server understands both languages). */
    const val YES = "bəli"
    const val CANCEL = "ləğv et"
}
