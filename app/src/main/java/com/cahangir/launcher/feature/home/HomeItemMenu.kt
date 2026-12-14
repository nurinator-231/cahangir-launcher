package com.cahangir.launcher.feature.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.OptionsDivider
import com.cahangir.launcher.designsystem.OptionsItem
import com.cahangir.launcher.designsystem.OptionsMenu
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.ui.LongPressClaim

/**
 * What a long-press on a home item (a module or a native widget) can do, right where it sits:
 * resize or move just that item in place, open its settings, or remove it from home.
 */
@Stable
class HomeItemActions(
    /** The grid id being arranged in place (only that item shows its move/resize controls), or null. */
    val arranging: String?,
    val onArrange: (String?) -> Unit,
    val onMove: (id: String, col: Int, row: Int) -> Unit,
    val onResize: (id: String, colSpan: Int, rowSpan: Int) -> Unit,
    /** Removes a module (hides it) or a widget (deletes it) by its grid id. */
    val onRemove: (String) -> Unit,
    val onSettings: (EditorSection) -> Unit,
)

/**
 * Long-press on a home item, seen before the item's own content (so it also works over a native widget, which gets a
 * cancel once the press is taken). Moving the finger or lifting it before the timeout leaves the press to the content.
 * If something inside (an app in the apps panel) answered the press first, nothing happens here.
 */
internal fun Modifier.homeItemLongPress(claim: LongPressClaim, onLongPress: () -> Unit): Modifier = pointerInput(claim) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        claim.onItem = true
        claim.claimed = false
        try {
        val slop = viewConfiguration.touchSlop
        var ended = false
        // A little after the standard long-press time, so an app inside the panel answers first and claims it.
        val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis + LONG_PRESS_GRACE_MS) {
            while (!ended) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed || change.isConsumed ||
                    (change.position - down.position).getDistance() > slop) ended = true
            }
        } == null
        if (timedOut && !claim.claimed) {
            onLongPress()
            // The item owns the rest of this press: the content (and a widget's own view) sees it cancelled.
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                if (event.changes.none { it.pressed }) break
            }
        }
        } finally {
            claim.onItem = false
        }
    }
}

private const val LONG_PRESS_GRACE_MS = 60L

/** The item's menu: a solid raised sheet (the lightest layer), anchored to the item. */
@Composable
internal fun HomeItemMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    isWidget: Boolean,
    onArrange: () -> Unit,
    onSettings: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    OptionsMenu(expanded, onDismiss) {
        OptionsItem(stringResource(R.string.home_item_arrange), { onDismiss(); onArrange() }, CahangirIcons.Resize)
        if (onSettings != null) OptionsItem(stringResource(R.string.home_item_settings), { onDismiss(); onSettings() }, CahangirIcons.Settings)
        OptionsDivider()
        OptionsItem(
            stringResource(if (isWidget) R.string.home_item_remove_widget else R.string.home_item_remove),
            { onDismiss(); onRemove() }, CahangirIcons.Trash,
        )
    }
}
