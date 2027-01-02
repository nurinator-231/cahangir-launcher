package com.cahangir.asistan.core

/** Something the user did by voice or hand here. [what]: a sentence that does it again. */
data class Use(val what: String, val day: Long, val hour: Int)

/** What the user usually does at this hour. Kept on the phone, in the user's own words. */
object Habits {
    const val DAYS = 21
    /** Done on three different days of the last three weeks within an hour of now, and not yet today at this hour. */
    fun now(all: List<Use>, day: Long, hour: Int): String? {
        fun close(h: Int) = Math.floorMod(h - hour + 12, 24) - 12 in -1..1
        val near = all.filter { day - it.day in 0..DAYS && close(it.hour) }
        val today = near.filter { it.day == day }.map { it.what }.toSet()
        return near.filter { it.what !in today }.groupBy { it.what }.mapValues { (_, u) -> u.map { it.day }.toSet().size }.filter { it.value >= 3 }.maxByOrNull { it.value }?.key
    }
}
