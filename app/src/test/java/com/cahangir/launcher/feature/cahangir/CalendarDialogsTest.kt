package com.cahangir.launcher.feature.cahangir

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.cahangir.CalendarNote
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.NoteTarget
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.core.cahangir.WeekReset
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.ThemeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The new calendar dialogs are laid out and answer taps (an earlier build crashed while measuring a layout). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class CalendarDialogsTest {
    @get:Rule val compose = createComposeRule()
    private fun host(content: @Composable () -> Unit) = compose.setContent { CahangirTheme(ThemeResolver.resolve(ThemeConfig(), null)) { content() } }
    private val monday = java.time.LocalDate.of(2026, 12, 21).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun week() = WeekReset.Contents(monday, mapOf(
        WeekReset.Part.SESSIONS to List(5) { WeekReset.Item("plan_blocks", "b$it", "Fizika $it", monday + it) },
        WeekReset.Part.TASKS to listOf(WeekReset.Item("tasks", "t1", "Hesabat", monday)),
        WeekReset.Part.LESSONS to listOf(WeekReset.Item("events", "l1", "Cəbr", monday, monday))))

    @Test fun clearingAWeekCountsWhatGoesAndAsksNothingElse() {
        var cleared: Set<WeekReset.Part>? = null
        host { WeekClearDialog(week(), { cleared = it }, {}) }
        // Lessons start off, so six things go.
        compose.onNodeWithText("Lessons, this week only").assertIsOff()
        compose.onNodeWithText("Study sessions").assertIsOn()
        compose.onNodeWithText("Clear 6 items").assertExists()
        compose.onNodeWithText("Tasks due this week").performClick()
        compose.onNodeWithText("Clear 5 items").performScrollTo().performClick()
        assertEquals(setOf(WeekReset.Part.SESSIONS), cleared)
    }

    @Test fun anEmptyWeekHasNothingToClear() {
        host { WeekClearDialog(WeekReset.Contents(monday, emptyMap()), {}, {}) }
        compose.onNodeWithText("Close").assertExists()
        compose.onNodeWithText("Clear", substring = false).assertDoesNotExist()
    }

    private val target = NoteTarget("events", "e1", "Fizika", monday + 9 * 3_600_000L, monday + 10 * 3_600_000L, false, "event")

    @Test fun aNoteTakesAReasonAndWords() {
        var saved: String? = null
        host { NoteDialog(target, "", { saved = it }, {}) }
        compose.onNodeWithText("Save").assertDoesNotExist() // nothing written yet
        compose.onNodeWithText("Səhv vaxtdadır").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("X")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals("Səhv vaxtdadır", saved!!.replace("X", ""))
    }

    @Test fun theListOfNotesCopiesAndDeletes() {
        val note = CalendarNote("n1", target, "Uyğun deyil")
        var deleted: CalendarNote? = null
        var all = false
        host { NotesDialog(listOf(note), waiting = 1, onEdit = {}, onDelete = { deleted = it }, onDeleteAll = { all = true }, onDismiss = {}) }
        compose.onNodeWithText("Copy all").performScrollTo().performClick()
        compose.onNodeWithText("Notes copied").assertExists()
        val clip = org.robolectric.RuntimeEnvironment.getApplication().getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text
        assertEquals(true, clip.contains("| Fizika | görüş | Uyğun deyil"))
        compose.onNodeWithContentDescription("Delete Uyğun deyil?").performScrollTo().performClick()
        assertEquals(note, deleted)
        compose.onNodeWithText("Delete all notes").performScrollTo().performClick()
        assertEquals(false, all) // asks first
        compose.onNodeWithText("Delete").performClick()
        assertEquals(true, all)
    }

    @Test fun theSoundFollowsTheKindUntilOneIsChosen() {
        var rule: ItemAlerts.Rule? = null
        host {
            var r by remember { mutableStateOf<ItemAlerts.Rule?>(null) }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(8.dp)) {
                AlertChooser(r, ItemAlerts.Kind.EVENT, KindSounds(ItemAlerts.DEFAULTS)) { r = it; rule = it }
            }
        }
        compose.onNodeWithText("Voice").assertIsSelected()
        compose.onNodeWithText("Alarm").assertIsNotSelected().performClick()
        assertEquals(ItemAlerts.Rule(10, ReminderStyle.ALARM), rule)
        compose.onNodeWithText("Alarm").assertIsSelected()
        compose.onNodeWithText("Off").performScrollTo().performClick()
        assertEquals(ItemAlerts.Rule.OFF, rule)
        compose.onNode(hasText("As Events", substring = true)).performScrollTo().performClick()
        assertNull(rule)
    }

    @Test fun everyKindHasARowOnTheAlarmsPage() {
        host {
            Column(Modifier.verticalScroll(rememberScrollState())) { ItemAlerts.Kind.entries.forEach { k -> KindSoundRow(k, ItemAlerts.DEFAULTS.getValue(k)) {} } }
        }
        compose.onNodeWithText("Waking up").assertExists()
        compose.onNodeWithText("Somewhere to be").performScrollTo().performClick() // unfolds the times
        compose.onNodeWithText("60 min before").performScrollTo().assertExists()
    }

    /**
     * Under Robolectric a text field in an AlertDialog asks for frames without end, so the clock is moved by hand here. Measuring
     * is still waited for: a layout that never settles fails these tests.
     */
    private fun hostByHand(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        host(content)
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test fun theEventEditorIsLaidOutWithSoundAndNote() {
        hostByHand { EventEditorDialog(null, monday, monday + 3_600_000L, null, KindSounds(ItemAlerts.DEFAULTS), note = { NoteKey("Uyğun deyil") {} }, onSave = {}, onDelete = {}, onDismiss = {}) }
        compose.onNodeWithText("How Cahangir tells you").assertExists()
        compose.onNodeWithText("Your note: Uyğun deyil").assertExists()
    }

    @Test fun theLessonEditorIsLaidOutWithItsSound() {
        hostByHand { LessonDialog(null, 1, { _, _ -> }, null, {}, sounds = KindSounds(ItemAlerts.DEFAULTS)) }
        compose.onNodeWithText("How Cahangir tells you").assertExists()
    }

    /** The new parts inside the kind of dialog the editors use, with no text field. */
    @Test fun theSoundAndTheNoteFitInADialog() {
        host {
            AlertDialog(onDismissRequest = {}, confirmButton = {}, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    AlertChooser(null, ItemAlerts.Kind.LESSON, KindSounds(ItemAlerts.DEFAULTS)) {}
                    NoteKey("Uyğun deyil") {}
                }
            })
        }
        compose.onNodeWithText("How Cahangir tells you").assertExists()
        compose.onNodeWithText("Your note: Uyğun deyil").assertExists()
    }
}
