package com.cahangir.launcher.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsLayoutTest {
    private val empty = ToolsConfig()

    @Test fun `defaults show every tool in the default order`() {
        assertEquals(ToolId.ALL, ToolsLayout.visible(empty))
        assertTrue(ToolsLayout.hidden(empty).isEmpty())
    }

    @Test fun `move swaps with the visible neighbour and is reversible`() {
        val moved = ToolsLayout.move(empty, ToolId.TASKS, -1)
        assertEquals(listOf(ToolId.TASKS, ToolId.PLAN), ToolsLayout.visible(moved).take(2))
        assertEquals(ToolId.ALL, ToolsLayout.visible(ToolsLayout.move(moved, ToolId.TASKS, 1)))
    }

    @Test fun `move skips hidden tiles and stops at the ends`() {
        val c = ToolsLayout.hide(empty, ToolId.TASKS)
        val moved = ToolsLayout.move(c, ToolId.TIMETABLE, -1)
        assertEquals(listOf(ToolId.TIMETABLE, ToolId.PLAN), ToolsLayout.visible(moved).take(2))
        assertEquals(ToolsLayout.visible(empty), ToolsLayout.visible(ToolsLayout.move(empty, ToolId.PLAN, -1)))
        assertEquals(ToolsLayout.visible(empty), ToolsLayout.visible(ToolsLayout.move(empty, ToolId.SETTINGS, 1)))
    }

    @Test fun `hide and restore keep the tile's place`() {
        val hidden = ToolsLayout.hide(empty, ToolId.GAMES)
        assertFalse(ToolId.GAMES in ToolsLayout.visible(hidden))
        assertEquals(listOf(ToolId.GAMES), ToolsLayout.hidden(hidden))
        assertEquals(ToolId.ALL, ToolsLayout.visible(ToolsLayout.restore(hidden, ToolId.GAMES)))
    }

    @Test fun `settings can never be hidden`() {
        assertTrue(ToolId.SETTINGS in ToolsLayout.visible(ToolsLayout.hide(empty, ToolId.SETTINGS)))
        assertTrue(ToolId.SETTINGS in ToolsLayout.visible(ToolsConfig(hidden = listOf(ToolId.SETTINGS))))
    }

    @Test fun `unknown ids are ignored and new tools are appended`() {
        val stored = ToolsConfig(order = listOf("future_tool", ToolId.SETTINGS, ToolId.PLAN, ToolId.PLAN), hidden = listOf("gone"))
        val vis = ToolsLayout.visible(stored)
        assertEquals(listOf(ToolId.SETTINGS, ToolId.PLAN), vis.take(2))
        assertEquals(ToolId.ALL.toSet(), vis.toSet())
        assertEquals(ToolId.ALL.size, vis.size)
    }

    @Test fun `config round-trips through the codec`() {
        val c = LauncherConfig(tools = ToolsLayout.hide(ToolsLayout.move(empty, ToolId.ALARMS, -2), ToolId.THEME))
        val back = ConfigCodec.decode(ConfigCodec.encode(c))
        assertEquals(c.tools.sanitized(), back.tools)
    }
}
