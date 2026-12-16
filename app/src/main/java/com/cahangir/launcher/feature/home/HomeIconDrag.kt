package com.cahangir.launcher.feature.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import com.cahangir.launcher.core.config.IconZone
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.ui.AppDrag
import com.cahangir.launcher.ui.LongPressClaim

/**
 * Drag-and-drop of app icons on home (window coordinates): hold an icon in the Apps panel or the dock, move it, and
 * drop it on another icon to take its place, on the other place to move it there, or on empty space for the end.
 * One instance per home screen; the panel and the dock register their bounds and get one [AppDrag] per icon.
 */
@Stable
class HomeIconDrag(
    /** Shared with the home screen, so a press on a dock icon never also opens the editor. */
    val claim: LongPressClaim,
    private val onDrop: (from: IconZone, key: AppKey, to: IconZone, target: AppKey?) -> Unit,
) {
    var dragged by mutableStateOf<Pair<IconZone, AppEntry>?>(null)
        private set
    var draggedSize by mutableStateOf<Dp?>(null)
        private set
    var pointer by mutableStateOf(Offset.Unspecified)
        private set

    /** Each visible icon's bounds, by place and app. */
    val bounds = mutableMapOf<Pair<IconZone, AppKey>, Rect>()
    /** Each place's whole surface (its empty space is a drop target too). */
    val zones = mutableMapOf<IconZone, Rect>()
    private val cache = HashMap<Pair<IconZone, AppKey>, AppDrag>()

    /** Where a drop would land right now: the place and the icon under the finger (null = its empty space). */
    fun target(): Pair<IconZone, AppKey?>? {
        val d = dragged ?: return null
        if (!pointer.isSpecified) return null
        val zone = zones.entries.firstOrNull { it.value.contains(pointer) }?.key ?: return null
        val icon = bounds.entries.firstOrNull { (k, r) -> k.first == zone && k.second != d.second.key && r.contains(pointer) }?.key?.second
        return zone to icon
    }

    fun dragFor(zone: IconZone, entry: AppEntry, iconSize: Dp): AppDrag = cache.getOrPut(zone to entry.key) {
        AppDrag(
            onStart = { p -> dragged = zone to entry; draggedSize = iconSize; pointer = p },
            onMove = { p -> pointer = p },
            onEnd = { finish(drop = true) },
            onCancel = { finish(drop = false) },
        )
    }

    private fun finish(drop: Boolean) {
        val d = dragged
        val t = if (drop) target() else null
        dragged = null
        pointer = Offset.Unspecified
        if (d != null && t != null) onDrop(d.first, d.second.key, t.first, t.second)
    }
}

/** Provided by the interactive home screen only (never in the editor's previews). */
val LocalHomeIconDrag = staticCompositionLocalOf<HomeIconDrag?> { null }

/** Marks a press on this icon as "on an item", so the home screen's empty-space long-press stays out of it. */
internal fun Modifier.claimsPress(claim: LongPressClaim): Modifier = pointerInput(claim) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        claim.onItem = true
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            claim.onItem = false
        }
    }
}
