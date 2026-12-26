package com.cahangir.launcher.ui

import com.cahangir.launcher.core.cahangir.Command
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject

/**
 * What home, the chat or another page asks a Cahangir page to do as it opens: show a day, propose a new plan, open one
 * item. Every page is a window with its own state, so the request waits here until that window is in front and takes it.
 * In memory only: a request nobody took is gone with the process.
 */
object PageRequests {
    sealed interface Request {
        /** Plan: this day selected. */
        data class Day(val ms: Long) : Request
        /** Plan: a preview for [change] (null = a whole new plan); nothing is saved before Confirm. */
        data class Replan(val change: JsonObject?) : Request
        /** Tasks: this task or reminder open in its editor. */
        data class Item(val entity: String, val id: String) : Request
    }

    private val waiting = LinkedHashMap<Hub, List<Request>>()
    private val _posted = MutableStateFlow(0)
    /** Changes with every request, so a page already in front looks again. */
    val posted: StateFlow<Int> = _posted.asStateFlow()

    fun post(page: Hub, request: Request) {
        synchronized(waiting) { waiting[page] = waiting[page].orEmpty() + request }
        _posted.value++
    }

    /** The requests for [page], in the order they were made; each is handed out once. */
    fun take(page: Hub): List<Request> = synchronized(waiting) { waiting.remove(page).orEmpty() }

    /** The page a command reply asks for, with what to do there already posted; null when it opens nothing. */
    fun pageFor(action: Command.Action): Hub? = when (action) {
        is Command.Action.Replan -> { post(Hub.Plan, Request.Replan(action.change)); Hub.Plan }
        is Command.Action.Open -> when (action.target) {
            "plan" -> Hub.Plan
            "tasks", "reminders" -> Hub.Tasks
            "timetable" -> Hub.Timetable
            "devices" -> Hub.Devices
            else -> Hub.Workspace
        }
        is Command.Action.OpenItem -> if (action.entity == "events") Hub.Plan else { post(Hub.Tasks, Request.Item(action.entity, action.id)); Hub.Tasks }
        is Command.Action.PlanUpkeep -> null
    }
}
