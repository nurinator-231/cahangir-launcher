package com.cahangir.launcher.feature.cahangir

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Assert.assertEquals
import com.cahangir.launcher.core.cahangir.CahangirJson
import com.cahangir.launcher.core.cahangir.PlanCalendar
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.data.cahangir.TaskItem
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.ThemeResolver
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class PlanScreenTest {
    @get:Rule val compose = createComposeRule()
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 12, 10, 20, 0) }.timeInMillis
    private fun at(day: Long, h: Int, m: Int = 0) = day + h * 3_600_000L + m * 60_000L
    private fun day(d: Int) = PlanCalendar.dayStart(Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, d, 12, 0) }.timeInMillis)
    private fun agenda(dayMs: Long, items: String) = CahangirJson.parseToJsonElement("""{"day":$dayMs,"items":[$items],"free":[],"free_minutes":0}""") as JsonObject
    private fun ui(): PlanUi {
        val d12 = day(12); val d13 = day(13); val d14 = day(14); val d15 = day(15)
        val days = HashMap<Long, JsonObject>()
        val grid = PlanCalendar.monthGrid(d12, Calendar.getInstance().firstDayOfWeek)
        for (g in grid + List(7) { PlanCalendar.addDays(d12, it) }) days[g] = agenda(g, "")
        days[d12] = agenda(d12, """{"type":"event","id":"e1","title":"Linear algebra lecture","start":${at(d12, 9)},"end":${at(d12, 10, 30)}},
            {"type":"block","id":"b1","task_id":"t1","title":"Thesis: literature review","start":${at(d12, 11)},"end":${at(d12, 12, 30)},"status":"confirmed","reason":"Due Friday, high priority"},
            {"type":"event","id":"e2","title":"Team call","start":${at(d12, 11, 30)},"end":${at(d12, 12)}},
            {"type":"reminder","id":"r1","title":"Call mum","start":${at(d12, 18)},"end":${at(d12, 18)}}""")
        days[d14] = agenda(d14, """{"type":"event","id":"e3","title":"Aysel's birthday","start":$d14,"end":${PlanCalendar.addDays(d14, 1)},"all_day":true},
            {"type":"deadline","id":"t2","title":"Physics report","start":${at(d14, 23, 59)},"end":${at(d14, 23, 59)}}""")
        days[d15] = agenda(d15, """{"type":"block","id":"b2","task_id":"t1","title":"Thesis: outline","start":${at(d15, 16)},"end":${at(d15, 17)},"status":"confirmed"}""")
        days[day(18)] = agenda(day(18), """{"type":"event","id":"e4","title":"Exam","start":${at(day(18), 10)},"end":${at(day(18), 12)}}""")
        return PlanUi(month = PlanCalendar.monthStart(d12), selected = d12, days = days, plannedTasks = setOf("t1"))
    }
    private val tasks = listOf(TaskItem("t3", "Renew passport", "medium", null, false, false, null).let { it })
    private val selected = mutableListOf<Long>()
    private var proposed = 0
    private var added = 0

    private fun host() {
        compose.setContent {
            CahangirTheme(ThemeResolver.resolve(ThemeConfig(), null)) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1E3A5F), Color(0xFF0E1A2B))))) {
                    PlanScreen(ui(), tasks, canUndo = true, stale = false,
                        actions = PlanActions({ proposed++ }, {}, {}, { selected += it }, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, { added++ }), nowMs = now)
                }
            }
        }
    }

    @Test fun agendaShowsTheSelectedDayAndTheNextOnes() {
        host()
        compose.onNodeWithText("December").assertExists()
        compose.onNodeWithText("Linear algebra lecture").assertExists()
        compose.onNodeWithText("Thesis: literature review").assertExists()
        compose.onNodeWithText("1 task has no time yet").assertExists()
        // Further down the (lazy) list: Dec 13, tomorrow, has nothing.
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Tomorrow"))
        compose.onNodeWithText("Tomorrow").assertExists()
        compose.onAllNodesWithText("Nothing planned").onFirst().assertExists()
    }

    @Test fun tappingADaySelectsItAndTheKeysWork() {
        host()
        compose.onNodeWithContentDescription(android.text.format.DateFormat.format("EEEE d MMMM", java.util.Date(day(18))).toString()).performClick()
        assertEquals(listOf(day(18)), selected)
        compose.onNodeWithText("Make plan").performClick()
        assertEquals(1, proposed)
        compose.onNodeWithContentDescription("Add a task or event").performClick()
        assertEquals(1, added)
    }

    @Test fun dayViewShowsATimeline() {
        host()
        compose.onNodeWithText("Day").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(android.text.format.DateFormat.format("EEEE, d MMMM", java.util.Date(day(12))).toString()).assertExists()
        compose.onNodeWithText("Team call").assertExists()
    }

    @Test fun theOptionsHoldOnlyPlanActions() {
        host()
        compose.onNodeWithContentDescription("Plan options").performClick()
        compose.onNodeWithText("Undo last change").assertExists()
        compose.onNodeWithText("Timetable").assertExists()
    }

    @Test fun theMenuOffersNotesAndClearingAndANoteShowsOnItsItem() {
        var asked = 0; var restored = 0; var notes = 0
        val key = "events:e1:${at(day(12), 9)}"
        compose.setContent {
            CahangirTheme(ThemeResolver.resolve(ThemeConfig(), null)) {
                PlanScreen(ui(), tasks, canUndo = true, stale = false, actions = PlanActions({}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {},
                    clearWeek = { asked++ }, restoreWeek = { restored++ }, openNotes = { notes++ }), nowMs = now,
                    notice = "5 items cleared from the week.", noticeUndo = true, canRestoreWeek = true, notes = mapOf(key to "Səhv vaxtdadır"))
            }
        }
        compose.onNodeWithText("Səhv vaxtdadır").assertExists()
        compose.onNodeWithText("UNDO").performClick()
        assertEquals(1, restored)
        compose.onNodeWithContentDescription("Plan options").performClick()
        compose.onNodeWithText("Clear this week…").performClick()
        assertEquals(1, asked)
        compose.onNodeWithContentDescription("Plan options").performClick()
        compose.onNodeWithText("Notes (1)").performClick()
        assertEquals(1, notes)
        assertEquals(1, restored)
    }
}
