package com.cahangir.launcher.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Who answers a long-press on home. A home item (module or widget) opens its own menu on a long-press, an app inside
 * the apps panel opens the app's menu, and empty home space opens the editor: only one of them may react to one press.
 * The item marks [onItem] as soon as a finger lands on it; an app inside it calls [claim] when its own menu opens.
 */
class LongPressClaim {
    /** A finger is down on a home item (so empty-space long-press must not open the editor). */
    var onItem: Boolean = false
    /** Something inside the item (an app) already answered this long-press. */
    var claimed: Boolean = false

    fun claim() { claimed = true }
}

/** Provided by the home screen; null elsewhere (nothing to coordinate with). */
val LocalLongPressClaim = staticCompositionLocalOf<LongPressClaim?> { null }
