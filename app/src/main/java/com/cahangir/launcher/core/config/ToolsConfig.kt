package com.cahangir.launcher.core.config

import kotlinx.serialization.Serializable

/**
 * The user's arrangement of the Tools hub: tile order and hidden tiles, by stable string id ([ToolId]).
 * Unknown ids (from a newer or older version) are ignored, new tools appear at the end, so the config never breaks.
 */
@Serializable
data class ToolsConfig(
    val order: List<String> = emptyList(),
    val hidden: List<String> = emptyList(),
) {
    fun sanitized(): ToolsConfig {
        val known = ToolId.ALL.toSet()
        return ToolsConfig(
            order = order.filter { it in known }.distinct(),
            hidden = hidden.filter { it in known && it !in ToolId.ALWAYS_VISIBLE }.distinct(),
        )
    }
}

/** Stable ids of the Tools tiles (persisted: never rename one). */
object ToolId {
    const val PLAN = "plan"
    const val TASKS = "tasks"
    const val TIMETABLE = "timetable"
    const val ALARMS = "alarms"
    const val ASSISTANT = "assistant"
    const val FOCUS = "focus"
    const val GAMES = "games"
    const val EDIT_LAYOUT = "edit_layout"
    const val THEME = "theme"
    const val WALLPAPER = "wallpaper"
    const val SETTINGS = "settings"

    /** Default order: daily planning first, then the launcher's own tools. */
    val ALL = listOf(PLAN, TASKS, TIMETABLE, ALARMS, ASSISTANT, FOCUS, GAMES, EDIT_LAYOUT, THEME, WALLPAPER, SETTINGS)

    /** Settings can never be hidden: it is the way back to every option, including restoring hidden tiles. */
    val ALWAYS_VISIBLE = setOf(SETTINGS)
}

/** Pure Tools arrangement rules (unit-tested). */
object ToolsLayout {
    /** Every tool in the user's order (known order first, then tools the stored order does not know yet). */
    fun fullOrder(c: ToolsConfig): List<String> {
        val s = c.sanitized()
        return s.order + ToolId.ALL.filter { it !in s.order }
    }

    fun visible(c: ToolsConfig): List<String> {
        val hidden = c.sanitized().hidden.toSet()
        return fullOrder(c).filter { it !in hidden }
    }

    fun hidden(c: ToolsConfig): List<String> {
        val hidden = c.sanitized().hidden.toSet()
        return fullOrder(c).filter { it in hidden }
    }

    /** Moves [id] one place earlier ([delta] = -1) or later (+1) among the visible tiles. */
    fun move(c: ToolsConfig, id: String, delta: Int): ToolsConfig {
        val vis = visible(c)
        val i = vis.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in vis.indices) return c.sanitized()
        val other = vis[j]
        val full = fullOrder(c).toMutableList()
        val a = full.indexOf(id)
        val b = full.indexOf(other)
        full[a] = other
        full[b] = id
        return c.sanitized().copy(order = full)
    }

    fun hide(c: ToolsConfig, id: String): ToolsConfig {
        val s = c.sanitized()
        if (id !in ToolId.ALL || id in ToolId.ALWAYS_VISIBLE || id in s.hidden) return s
        return s.copy(order = fullOrder(s), hidden = s.hidden + id)
    }

    /** Shows a hidden tile again, in its old place. */
    fun restore(c: ToolsConfig, id: String): ToolsConfig {
        val s = c.sanitized()
        return s.copy(order = fullOrder(s), hidden = s.hidden - id)
    }

    fun reset(): ToolsConfig = ToolsConfig()
}
