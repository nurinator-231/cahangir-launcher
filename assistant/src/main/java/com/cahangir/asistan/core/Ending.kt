package com.cahangir.asistan.core

/**
 * Decides when a spoken sentence is over, without waiting for the recognizer to notice: some never say so, or only much later.
 * Times in ms from any clock. Pure Kotlin.
 */
class Ending(private val start: Long) {
    enum class Act { WAIT, /** Ask the recognizer for its final words. */ STOP, /** Go on with what there is. */ TAKE, NOTHING }

    var text = ""; private set
    private var textAt = start
    private var loudAt = 0L
    private var loudFor = 0L
    private var levelAt = 0L
    private var floor = Float.NaN
    private var endedAt = 0L
    private var stoppedAt = 0L

    fun words(t: String, now: Long) { if (t.isNotBlank() && t != text) { text = t; textAt = now } }

    /** Loud means clearly above the quietest the room has been. */
    fun level(db: Float, now: Long) {
        floor = if (floor.isNaN() || db < floor) db else floor + (db - floor) * .01f
        if (db > floor + 4f) { if (levelAt > 0) loudFor += (now - levelAt).coerceIn(0, 200); loudAt = now }
        levelAt = now
    }

    /** The recognizer itself noticed the end; its words may still be on the way. */
    fun ended(now: Long) { if (endedAt == 0L) endedAt = now }

    fun stopped(now: Long) { if (stoppedAt == 0L) stoppedAt = now }

    fun next(now: Long): Act {
        if (text.isNotEmpty()) {
            if (stoppedAt > 0) return if (now - stoppedAt >= AFTER_STOP) Act.TAKE else Act.WAIT
            // A voice still heard after the last new word holds it open, but not for ever: a noisy room is loud too.
            val talking = maxOf(textAt, minOf(loudAt, textAt + 1500))
            return if (now - talking >= quiet(text)) Act.STOP else Act.WAIT
        }
        if (stoppedAt > 0) return if (now - stoppedAt >= WORDS_LATE) Act.NOTHING else Act.WAIT
        if (endedAt > 0) return if (now - endedAt >= WORDS_LATE) Act.NOTHING else Act.WAIT
        if (loudFor >= 400 && now - loudAt >= 2500 && now - start >= 4000) return Act.STOP
        return if (now - start >= SILENCE) Act.NOTHING else Act.WAIT
    }

    companion object {
        const val AFTER_STOP = 700L
        const val WORDS_LATE = 4000L
        const val SILENCE = 10_000L

        /** How long it must be quiet after these words: short when they already make a command, longer where more is likely to come. */
        fun quiet(text: String): Long = when (val c = Commands.parse(text)) {
            is Command.Call -> if (c.who.isEmpty()) 1800 else 900
            is Command.Open, is Command.Torch, is Command.Timer -> 900
            is Command.Inbox -> 1200
            is Command.Alarm -> 1200
            is Command.Message, is Command.Reply, is Command.Remember, is Command.Teach -> 2000
            is Command.Remind -> if (c.text.isEmpty() || c.at == null) 1800 else 1300
            is Command.Wait, is Command.FromPc -> 1000
            Command.Missed, Command.StudyEnd, Command.Views, is Command.Accounts, is Command.Connect, Command.Plans, Command.Help, is Command.Study, is Command.Night, is Command.Recall, is Command.Say -> 1300
            is Command.Shop, is Command.Event, is Command.Translate, is Command.Wrong, is Command.Play, is Command.Search, is Command.Route -> 1800
            Command.Battery, is Command.Until, Command.Brief, Command.Know, Command.Learned, is Command.Media, is Command.Volume, is Command.Bright, is Command.Setting, is Command.Camera, is Command.Weather, is Command.Money, is Command.Agenda, is Command.PcDo -> 1000
            is Command.Unknown -> 1800
        }
    }
}
