package com.cahangir.launcher.wake

import kotlin.math.sqrt

/**
 * Says whether anything can be heard at all, with nothing but the loudness of the microphone's small pieces. Until then the
 * speech detector (its engine alone takes about 12 MB) stays out of memory: a quiet room needs no engine. It opens
 * easily (a miss would lose the wake phrase, a false one only loads the engine for a while) and remembers the last half
 * second, so the first sound of the phrase isn't lost.
 */
class SoundGate(private val holdPieces: Int = 625, private val rememberPieces: Int = 18) {
    private var floor = 0f
    private var quietFor = Int.MAX_VALUE / 2
    private val before = ArrayDeque<FloatArray>()

    /** Heard something in the last [holdPieces] pieces (20 s). */
    val open: Boolean get() = quietFor < holdPieces

    /** Takes the next piece; true when it, or one shortly before it, was louder than the room. */
    fun hear(piece: FloatArray): Boolean {
        var sum = 0f
        for (v in piece) sum += v * v
        val loud = sqrt(sum / piece.size.coerceAtLeast(1))
        if (floor == 0f) floor = loud.coerceIn(LEAST, 0.02f)
        // The room's own sound: down at once, up slowly, so a steady fan stops counting and a word does not.
        floor = if (loud < floor) floor + (loud - floor) * 0.2f else floor * 1.004f
        floor = floor.coerceAtLeast(LEAST / 4)
        if (loud > maxOf(floor * 2f, LEAST)) quietFor = 0 else if (quietFor < holdPieces) quietFor++
        before.addLast(piece)
        while (before.size > rememberPieces) before.removeFirst()
        return open
    }

    /** What was heard just now, oldest first, the newest piece included; for an engine that has only just been made. */
    fun last(): List<FloatArray> = before.toList()

    fun reset() { quietFor = Int.MAX_VALUE / 2; before.clear() }

    private companion object {
        /** Quieter than a whisper across the room. */
        const val LEAST = 0.0008f
    }
}
