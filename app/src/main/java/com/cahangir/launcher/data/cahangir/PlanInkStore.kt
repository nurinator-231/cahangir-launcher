package com.cahangir.launcher.data.cahangir

import android.content.Context
import com.cahangir.launcher.core.cahangir.PlanInk

/**
 * This phone's pen layer per day and the timeline's zoom ([PlanInk]). Local only: drawings are a scratchpad for
 * planning a day, so they are not synced and not sent anywhere. Days older than [KEEP_DAYS] are forgotten.
 */
class PlanInkStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cahangir_plan_ink", Context.MODE_PRIVATE)

    fun load(day: Long): PlanInk.Day = PlanInk.decode(prefs.getString(KEY + day, null))

    fun save(day: Long, ink: PlanInk.Day) {
        val e = prefs.edit()
        if (ink.isEmpty) e.remove(KEY + day) else e.putString(KEY + day, PlanInk.encode(ink))
        // Old days go when a new drawing is saved: the layer is for planning ahead, not an archive.
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
        prefs.all.keys.filter { it.startsWith(KEY) }.forEach { k -> k.removePrefix(KEY).toLongOrNull()?.let { if (it < cutoff) e.remove(k) } }
        e.apply()
    }

    var hourDp: Float
        get() = PlanInk.clampHour(prefs.getFloat(ZOOM, PlanInk.DEFAULT_HOUR_DP))
        set(value) { prefs.edit().putFloat(ZOOM, PlanInk.clampHour(value)).apply() }

    var hidden: Boolean
        get() = prefs.getBoolean(HIDDEN, false)
        set(value) { prefs.edit().putBoolean(HIDDEN, value).apply() }

    companion object {
        private const val KEY = "day."
        private const val ZOOM = "hour_dp"
        private const val HIDDEN = "hidden"
        private const val KEEP_DAYS = 45L
        @Volatile private var instance: PlanInkStore? = null
        fun get(context: Context): PlanInkStore = instance ?: synchronized(this) { instance ?: PlanInkStore(context).also { instance = it } }
    }
}
