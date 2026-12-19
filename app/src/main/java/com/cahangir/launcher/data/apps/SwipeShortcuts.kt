package com.cahangir.launcher.data.apps

import android.content.Context
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.AppUsage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Swipe the icon": per app, the one shortcut that a quick swipe up on its icon opens (chosen in the long-press menu).
 * Only apps with a choice here catch the swipe; on every other icon a swipe up still opens All apps.
 * App id → encoded SwipeAction (a shortcut, another app, a contact or a link), in this app's private preferences.
 */
class SwipeShortcuts(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("icon_swipe", Context.MODE_PRIVATE)
    private val _map = MutableStateFlow(load())
    val map: StateFlow<Map<String, String>> = _map.asStateFlow()

    private fun load(): Map<String, String> =
        prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    /** [value] is an encoded [com.cahangir.launcher.core.model.SwipeAction]; null clears it. */
    @Synchronized
    fun setRaw(key: AppKey, value: String?) {
        val id = AppUsage.idOf(key)
        val next = if (value == null) _map.value - id else _map.value + (id to value)
        _map.value = next
        prefs.edit().apply { if (value == null) remove(id) else putString(id, value) }.apply()
    }
}
