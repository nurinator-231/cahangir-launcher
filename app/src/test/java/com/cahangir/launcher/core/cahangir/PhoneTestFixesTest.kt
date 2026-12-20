package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.config.HomeGrid
import com.cahangir.launcher.core.config.HomeLayout
import com.cahangir.launcher.core.config.ModuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixes from the phone test of APK #115 (2026-12-20). */
class PhoneTestFixesTest {
    private fun lesson(title: String, kind: String? = null) = Timetable.Lesson(2, 9 * 60, 10 * 60 + 20, title, kind)

    @Test fun typeLetterInTheNameBecomesTheType() {
        assertEquals(lesson("Xarici dil", "S"), Timetable.withKind(lesson("Xarici dil S")))
        assertEquals(lesson("Fizika", "M"), Timetable.withKind(lesson("Fizika (M)")))
        assertEquals(lesson("Fizika", "L"), Timetable.withKind(lesson("Fizika laboratoriya")))
        assertEquals(lesson("Xətti cəbr", "S"), Timetable.withKind(lesson("Xətti cəbr seminar")))
        // Already typed, or no type in the name: unchanged.
        assertEquals(lesson("Xarici dil S", "M"), Timetable.withKind(lesson("Xarici dil S", "M")))
        assertEquals(lesson("Mobil proqramlar"), Timetable.withKind(lesson("Mobil proqramlar")))
        assertEquals(lesson("Lab"), Timetable.withKind(lesson("Lab")))
    }

    @Test fun photoNameLosesTeacherNumbersAndRepeats() {
        val (name, kind, teacher) = Timetable.tidyName("Fizika 5 seminar Məmmədov Xanlar", null)
        assertEquals("Fizika", name); assertEquals("S", kind); assertEquals("Məmmədov Xanlar", teacher)
        val split = Timetable.tidyName("Fizika Məmm Ədov Xanlar", null)
        assertEquals("Fizika", split.first)
        assertEquals("Xarici dil", Timetable.tidyName("Xarici dil Xarici dil", null).first)
        // A name with no subject left is kept as it was.
        assertEquals("Məmmədov Xanlar", Timetable.tidyName("Məmmədov Xanlar", null).first)
        assertNull(Timetable.tidyName("Riyazi analiz", null).third)
    }

    @Test fun addedWidgetGoesToAScreenWithRoomOrANewOne() {
        val full = HomeGrid.place(HomeLayout().let { l ->
            // Fill the first screen with clocks' worth of modules by giving the apps panel the whole screen.
            l.copy(modules = l.modules.map { if (it.type == ModuleType.APPS_PANEL.key) it.copy(col = 0, row = 0, colSpan = l.gridColumns, rowSpan = l.gridRows) else it.copy(visible = false) })
        })
        val added = HomeGrid.addModule(full, ModuleType.NEXT_UP)
        assertNotNull(added)
        val (layout, page) = added!!
        assertEquals(1, page)
        assertTrue(layout.pages >= 2)
        val m = layout.modules.first { it.type == ModuleType.NEXT_UP.key }
        assertTrue(m.visible && m.isPlaced && m.row >= layout.gridRows)
    }
}
