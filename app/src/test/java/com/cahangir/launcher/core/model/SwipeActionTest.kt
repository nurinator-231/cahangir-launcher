package com.cahangir.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeActionTest {
    @Test fun roundTrips() {
        listOf(
            SwipeAction.Shortcut("chat_42"),
            SwipeAction.OpenApp("com.whatsapp/com.whatsapp.Main/0", "WhatsApp"),
            SwipeAction.Contact(SwipeAction.How.WHATSAPP, "+994501234567", "Camal"),
            SwipeAction.Link("https://aztu.edu.az"),
        ).forEach { assertEquals(it, SwipeAction.decode(SwipeAction.encode(it))) }
    }

    @Test fun oldBareIdIsAShortcut() {
        assertEquals(SwipeAction.Shortcut("selfie"), SwipeAction.decode("selfie"))
        assertNull(SwipeAction.decode(null))
        assertNull(SwipeAction.decode("x\u001fbroken"))
    }

    @Test fun onlyPlainWebAddresses() {
        assertEquals("https://aztu.edu.az", SwipeAction.normalizeUrl(" aztu.edu.az "))
        assertEquals("http://a.b/c", SwipeAction.normalizeUrl("http://a.b/c"))
        assertNull(SwipeAction.normalizeUrl("javascript://alert(1)"))
        assertNull(SwipeAction.normalizeUrl("file:///sdcard/x"))
        assertNull(SwipeAction.normalizeUrl("not a link"))
        assertNull(SwipeAction.normalizeUrl("localhost"))
    }

    @Test fun whatsappNumber() {
        assertEquals("994501234567", SwipeAction.whatsappDigits("+994 50 123-45-67"))
        assertNull(SwipeAction.whatsappDigits("123"))
    }
}
