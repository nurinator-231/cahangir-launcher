package com.cahangir.launcher.core.model

import kotlinx.serialization.Serializable

/**
 * What the smart dock slot learns: how often each app is opened in each part of the week, on this phone only.
 * Pure Kotlin (unit-tested); [com.cahangir.launcher.data.apps.UsageStore] keeps it in the app's private storage.
 *
 * A "slot" is weekday or weekend × one of six parts of the day (night, early, morning, afternoon, late afternoon,
 * evening), so classes in the morning and Duolingo in the evening are told apart without tracking exact times. Old
 * habits fade: every [FADE_EVERY] launches all counts are halved.
 */
@Serializable
data class AppUsage(
    /** Slot → app key ("package/class/profile") → weighted count. */
    val counts: Map<Int, Map<String, Float>> = emptyMap(),
    val launches: Int = 0,
) {
    fun record(key: AppKey, slot: Int): AppUsage {
        val id = idOf(key)
        val inSlot = counts[slot].orEmpty()
        var next = counts + (slot to (inSlot + (id to (inSlot[id] ?: 0f) + 1f)))
        val n = launches + 1
        if (n % FADE_EVERY == 0) {
            next = next.mapValues { (_, apps) -> apps.mapValues { it.value / 2f }.filterValues { it >= 0.25f } }.filterValues { it.isNotEmpty() }
        }
        return AppUsage(trim(next), n)
    }

    /**
     * The app to suggest now: the most opened in [slot], not in [exclude], opened there at least [MIN_COUNT] times.
     * Null when nothing stands out (the slot then stays empty rather than showing a guess).
     */
    fun suggest(slot: Int, exclude: Set<AppKey>, installed: Set<AppKey>): AppKey? {
        val skip = exclude.map(::idOf).toSet()
        val byId = installed.associateBy(::idOf)
        return counts[slot].orEmpty().entries
            .filter { it.key !in skip && it.value >= MIN_COUNT && it.key in byId }
            .maxByOrNull { it.value }
            ?.let { byId[it.key] }
    }

    companion object {
        const val FADE_EVERY = 200
        const val MIN_COUNT = 2f
        private const val MAX_PER_SLOT = 30

        fun idOf(key: AppKey) = "${key.packageName}/${key.className}/${key.userSerial}"

        /** [dayOfWeek] 1 = Monday … 7 = Sunday; [minuteOfDay] 0..1439. */
        fun slotOf(dayOfWeek: Int, minuteOfDay: Int): Int {
            val weekend = if (dayOfWeek >= 6) 1 else 0
            val part = when (minuteOfDay / 60) {
                in 0..5 -> 0
                in 6..8 -> 1
                in 9..12 -> 2
                in 13..16 -> 3
                in 17..19 -> 4
                else -> 5
            }
            return weekend * 6 + part
        }

        /** Keeps each slot to its most used apps, so the stored file stays small. */
        private fun trim(counts: Map<Int, Map<String, Float>>) =
            counts.mapValues { (_, apps) -> if (apps.size <= MAX_PER_SLOT) apps else apps.entries.sortedByDescending { it.value }.take(MAX_PER_SLOT).associate { it.key to it.value } }
    }
}
