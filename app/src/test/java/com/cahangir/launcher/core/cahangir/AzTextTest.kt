package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AzTextTest {
    @Test fun lostSchwaFromTheLatinOcrIsPutBack() {
        // The two titles from the user's calendar (Dec 16).
        assertEquals("Proqramlaşdırmanın Əsasları-1", AzText.repair("Proqramlasdirmanin ?saslari-1"))
        assertEquals("Proqramlaşdırmanın Əsasları-15", AzText.repair("Programlasdirmanin 7saslari-15"))
        assertEquals("Əhmədov Saleh", AzText.repair("?hm?dov Saleh"))
        assertEquals("Məmmədov Xanlar", AzText.repair("M?mm?dov Xanlar"))
        assertEquals("Xətti cəbr", AzText.repair("X?tti c?br"))
        assertEquals("Xarici dildə işgüzar və akademik kommunikasiya -1", AzText.repair("Xarici dild? isgüzar v? akademik kommunikasiya -1"))
    }

    @Test fun lostMarksAreRestoredOnlyForKnownWords() {
        assertEquals("Fizika", AzText.repair("Fizika"))
        assertEquals("Riyazi analiz-1", AzText.repair("Riyazi analiz-1"))
        assertEquals("Kompüter şəbəkələri", AzText.repair("Kompyuter sebekeleri"))
        assertEquals("Azərbaycan tarixi", AzText.repair("azerbaycan tarixi"))
        assertEquals("XƏTTİ CƏBR", AzText.repair("XETTI CEBR"))
        // Names and unknown words stay as they are; rooms, numbers and times too.
        assertEquals("Imanov Nurlan", AzText.repair("Imanov Nurlan"))
        assertEquals("5-k408 09:00-10:20", AzText.repair("5-k408 09:00-10:20"))
        assertEquals("Room 17", AzText.repair("Room 17"))
    }

    @Test fun brokenTextIsRecognised() {
        assertTrue(AzText.looksBroken("X?tti c?br"))
        assertFalse(AzText.looksBroken("Xətti cəbr"))
        assertFalse(AzText.looksBroken(AzText.repair("X?tti c?br")))
    }
}
