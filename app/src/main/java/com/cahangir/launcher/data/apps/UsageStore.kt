package com.cahangir.launcher.data.apps

import android.content.Context
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.AppUsage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * Keeps [AppUsage] (which app is opened in which part of the week) in this app's private preferences. Nothing leaves
 * the phone and it is not part of the layout backup. Read once at start; [record] is called off the main thread.
 */
class UsageStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("app_usage", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _usage = MutableStateFlow(load())
    val usage: StateFlow<AppUsage> = _usage.asStateFlow()

    private fun load(): AppUsage =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(AppUsage.serializer(), it) }.getOrNull() } ?: AppUsage()

    @Synchronized
    fun record(key: AppKey, slot: Int) {
        val next = _usage.value.record(key, slot)
        _usage.value = next
        prefs.edit().putString(KEY, json.encodeToString(AppUsage.serializer(), next)).apply()
    }

    private companion object {
        const val KEY = "usage_v1"
    }
}
