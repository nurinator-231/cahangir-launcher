package com.cahangir.launcher.core.config

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionsTest {
    private val page = 1000f
    private val bar = 100f

    @Test fun heightsAndStarts() {
        val h = HomeSections.heights(3, listOf(1), page, bar)
        assertEquals(listOf(1000f, 100f, 1000f), h)
        assertEquals(listOf(0f, 1000f, 1100f), HomeSections.starts(h))
    }

    @Test fun snapsToTheNearestOrTheFlungSection() {
        val starts = listOf(0f, 1000f, 2000f)
        val max = 2000f
        assertEquals(1000f, HomeSections.snapTarget(800f, 0f, starts, max, 500f))
        assertEquals(0f, HomeSections.snapTarget(300f, 0f, starts, max, 500f))
        assertEquals(1000f, HomeSections.snapTarget(300f, 2000f, starts, max, 500f)) // flung on
        assertEquals(0f, HomeSections.snapTarget(700f, -2000f, starts, max, 500f)) // flung back
        assertEquals(2000f, HomeSections.snapTarget(2000f, 3000f, starts, max, 500f)) // already at the end
    }

    @Test fun currentSectionAndRoll() {
        val h = listOf(1000f, 1000f, 1000f)
        val s = HomeSections.starts(h)
        assertEquals(0, HomeSections.current(0f, s, h, 1000f))
        assertEquals(1, HomeSections.current(900f, s, h, 1000f))
        assertEquals(0f, HomeSections.rollOffset(1, 1000f, s, h, 1000f))
        assertEquals(-0.5f, HomeSections.rollOffset(0, 500f, s, h, 1000f))
    }

    @Test fun names() {
        val l = HomeLayout(sectionNames = listOf("Bu gün", " "))
        assertEquals("Bu gün", HomeSections.name(l, 0, "Today"))
        assertEquals("Focus", HomeSections.name(l, 1, "Focus"))
        assertEquals("Tools", HomeSections.name(l, 2, "Tools"))
    }
}
