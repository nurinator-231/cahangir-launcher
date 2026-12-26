package com.cahangir.launcher.feature.cahangir

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.ThemeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/**
 * The event and lesson editors open and are laid out with the new choices. Under Robolectric the Compose test rule never
 * calls an AlertDialog with a text field idle, so these run a plain activity for a second of its own clock instead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xxhdpi")
class EditorDialogsTest {
    private class Shown(val texts: List<String>, val height: Int, val unsettled: Boolean)

    private fun show(content: @Composable () -> Unit): Shown {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { CahangirTheme(ThemeResolver.resolve(ThemeConfig(), null)) { content() } }
        repeat(10) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }
        val root = roots(ShadowDialog.getLatestDialog().window!!.decorView).single()
        val texts = ArrayList<String>()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }; n.children.forEach(::walk) }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return Shown(texts, root.view.height, root.hasPendingMeasureOrLayout).also { activity.finish() }
    }

    private fun roots(v: View): List<ViewRootForTest> =
        (if (v is ViewRootForTest) listOf(v) else emptyList()) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { roots(g.getChildAt(it)) } }.orEmpty())

    private val monday = 1_798_000_000_000L
    /** What the framework's own dialog does with a text field; the editors must settle no worse. */
    private fun plain() = show { AlertDialog({}, {}, text = { BasicTextField("", {}) }) }

    @Test fun theEventEditorShowsTheSoundAndTheNote() {
        val s = show { EventEditorDialog(null, monday, monday + 3_600_000L, null, KindSounds(ItemAlerts.DEFAULTS), note = { NoteKey("Uyğun deyil") {} }, onSave = {}, onDelete = {}, onDismiss = {}) }
        assertTrue("${s.texts}", s.texts.containsAll(listOf("How Cahangir tells you", "Your note: Uyğun deyil", "Save")))
        assertTrue(s.height > 0)
        assertEquals(plain().unsettled, s.unsettled)
    }

    @Test fun theLessonEditorShowsTheSound() {
        val s = show { LessonDialog(null, 1, { _, _ -> }, null, {}, sounds = KindSounds(ItemAlerts.DEFAULTS)) }
        assertTrue("${s.texts}", s.texts.containsAll(listOf("How Cahangir tells you", "Save")))
        assertTrue(s.height > 0)
        assertEquals(plain().unsettled, s.unsettled)
    }
}
