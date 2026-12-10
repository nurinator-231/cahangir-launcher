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
            "plan_upkeep" -> a.str("task_id")?.let { Action.PlanUpkeep(it) }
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
