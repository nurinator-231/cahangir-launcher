package com.cahangir.launcher.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class SoundGateTest {
    private val noise = java.util.Random(4)
    private fun quiet(level: Float = 0.0004f) = FloatArray(512) { (noise.nextGaussian() * level).toFloat() }
    private fun voice(level: Float) = FloatArray(512) { level * sin(it * 0.08f) }

    @Test fun aQuietRoomKeepsItShut() {
        val g = SoundGate()
        repeat(4000) { assertFalse(g.hear(quiet())) }
    }

    @Test fun aSoftVoiceOpensItAtOnceAndNothingBeforeItIsLost() {
        val g = SoundGate()
        repeat(300) { g.hear(quiet()) }
        val first = voice(0.004f)
        assertTrue(g.hear(first))
        assertEquals("half a second from before it, and the piece itself", 18, g.last().size)
        assertTrue(g.last().last() === first)
    }

    @Test fun shutsAfterTwentySecondsOfQuiet() {
        val g = SoundGate()
        repeat(100) { g.hear(quiet()) }
        g.hear(voice(0.05f))
        repeat(620) { assertTrue(g.hear(quiet())) }
        repeat(10) { g.hear(quiet()) }
        assertFalse(g.open)
    }

    @Test fun getsUsedToAFanButStillHearsAVoiceOverIt() {
        val g = SoundGate()
        repeat(100) { g.hear(quiet()) }
        repeat(1500) { g.hear(quiet(0.003f)) }
        assertFalse("the fan alone", g.open)
        assertTrue(g.hear(voice(0.03f)))
    }
}
