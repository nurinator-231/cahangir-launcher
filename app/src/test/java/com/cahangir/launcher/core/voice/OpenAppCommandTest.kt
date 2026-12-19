package com.cahangir.launcher.core.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenAppCommandTest {
    private val apps = listOf("WhatsApp", "Chrome", "Google", "Google Maps", "Kamera", "AzTU LMS", "Telegram", "Instagram")
        .map { OpenAppCommand.Target(it, it) }

    private fun open(text: String) = OpenAppCommand.match(text, apps)?.key

    @Test fun plainName() = assertEquals("WhatsApp", open("WhatsApp aç"))
    @Test fun caseEndingWithHyphen() = assertEquals("WhatsApp", open("Hey Cahangir, WhatsApp-ı aç"))
    @Test fun caseEndingGlued() = assertEquals("Kamera", open("kameranı aç"))
    @Test fun apostropheEnding() = assertEquals("Chrome", open("Chrome'u açın"))
    @Test fun verbFirstEnglish() = assertEquals("Telegram", open("open telegram"))
    @Test fun longerNameWins() = assertEquals("Google Maps", open("Google Maps-ı aç"))
    @Test fun multiWordName() = assertEquals("AzTU LMS", open("AzTU LMS-i aç zəhmət olmasa"))
    @Test fun capitalDottedI() = assertEquals("Instagram", open("INSTAGRAMI AÇ"))
    @Test fun noVerbNoMatch() = assertNull(open("WhatsApp-da kimdən mesaj var"))
    @Test fun unknownAppNoMatch() = assertNull(open("Facebook aç"))
    @Test fun planningSentenceNotTaken() = assertNull(open("sabah saat 4-də boşam?"))
}
