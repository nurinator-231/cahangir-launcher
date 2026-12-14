package com.cahangir.launcher.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AzSpeechTest {
    @Test
    fun replacesOnlyTheLettersTurkishLacks() {
        assertEquals("Saat 4-de boşsan. Sabah ikinci ders Riyaziyyat.", AzSpeech.forTurkishVoice("Saat 4-də boşsan. Sabah ikinci dərs Riyaziyyat."))
        assertEquals("Hatırladıcı: galib Gaya ile görüş", AzSpeech.forTurkishVoice("Xatırladıcı: qalib Qaya ilə görüş"))
        assertEquals("ğ ç ş ı ö ü İ", AzSpeech.forTurkishVoice("ğ ç ş ı ö ü İ"))
    }
}
