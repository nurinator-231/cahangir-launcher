package com.cahangir.launcher.core.notify

import com.cahangir.launcher.core.config.BadgeStyle
import com.cahangir.launcher.core.config.NotificationsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationRulesTest {
    private val zone = ZoneId.of("Asia/Baku")
    private fun ms(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private val on = NotificationsConfig(batching = true, batchedApps = listOf("com.chat"))

    @Test fun holdsOnlyChosenAppsWhenBatchingIsOn() {
        assertTrue(NotificationRules.shouldHold(on, "com.chat", "com.cahangir.launcher", "msg", ongoing = false, foregroundService = false))
        assertFalse(NotificationRules.shouldHold(on, "com.other", "com.cahangir.launcher", "msg", false, false))
        assertFalse(NotificationRules.shouldHold(on.copy(batching = false), "com.chat", "com.cahangir.launcher", "msg", false, false))
        assertFalse(NotificationRules.shouldHold(on.copy(batchedApps = listOf("com.cahangir.launcher")), "com.cahangir.launcher", "com.cahangir.launcher", null, false, false))
    }

    @Test fun callsAlarmsOngoingAndServicesAlwaysComeThrough() {
        listOf("call", "alarm", "reminder", "navigation", "progress").forEach {
            assertFalse(it, NotificationRules.shouldHold(on, "com.chat", "x", it, false, false))
        }
        assertFalse(NotificationRules.shouldHold(on, "com.chat", "x", "msg", ongoing = true, foregroundService = false))
        assertFalse(NotificationRules.shouldHold(on, "com.chat", "x", "msg", ongoing = false, foregroundService = true))
        assertTrue(NotificationRules.shouldHold(on, "com.chat", "x", null, false, false))
    }

    @Test fun nextDeliveryIsLaterTodayOrFirstTomorrow() {
        val times = listOf(21 * 60, 12 * 60 + 30, 18 * 60)
        assertEquals(ms(16, 12, 30), NotificationRules.nextDelivery(times, ms(16, 9), zone))
        assertEquals(ms(16, 18), NotificationRules.nextDelivery(times, ms(16, 12, 30), zone))
        assertEquals(ms(17, 12, 30), NotificationRules.nextDelivery(times, ms(16, 22), zone))
        assertEquals(ms(17, 18), NotificationRules.nextDelivery(emptyList(), ms(16, 19), zone))
    }

    @Test fun addReplacesUpdatesTrimsTextAndKeepsTheNewest() {
        val a = NotificationRules.Held("com.chat", "Aysel", "salam", 1, key = "k1")
        val a2 = a.copy(text = "x".repeat(500), postedAt = 2)
        val list = NotificationRules.add(NotificationRules.add(emptyList(), a), a2)
        assertEquals(1, list.size)
        assertEquals(300, list.single().text.length)
        var many = emptyList<NotificationRules.Held>()
        repeat(NotificationRules.MAX_HELD + 10) { i -> many = NotificationRules.add(many, NotificationRules.Held("p", "t", "", i.toLong(), "k$i")) }
        assertEquals(NotificationRules.MAX_HELD, many.size)
        assertEquals(10L, many.first().postedAt)
    }

    @Test fun groupPutsBusiestAppFirstAndNewestFirstInside() {
        val held = listOf(
            NotificationRules.Held("a", "1", "", 1), NotificationRules.Held("b", "2", "", 2),
            NotificationRules.Held("b", "3", "", 3), NotificationRules.Held("c", "4", "", 9),
        )
        val g = NotificationRules.group(held)
        assertEquals(listOf("b", "c", "a"), g.map { it.pkg })
        assertEquals(2, g.first().count)
        assertEquals("3", g.first().latest.first().title)
    }

    @Test fun badgeTextFollowsTheStyle() {
        assertNull(NotificationRules.badgeText(0, BadgeStyle.COUNT))
        assertEquals("", NotificationRules.badgeText(4, BadgeStyle.DOT))
        assertEquals("4", NotificationRules.badgeText(4, BadgeStyle.COUNT))
        assertEquals("99+", NotificationRules.badgeText(150, BadgeStyle.COUNT))
    }

    @Test fun heldListSurvivesSavingAndBadDataIsEmpty() {
        val held = listOf(NotificationRules.Held("com.chat", "Aysel", "ə ğ ı ö ş ü ç", 5, "k"))
        assertEquals(held, NotificationRules.decode(NotificationRules.encode(held)))
        assertEquals(emptyList<NotificationRules.Held>(), NotificationRules.decode("not json"))
        assertEquals(emptyList<NotificationRules.Held>(), NotificationRules.decode(null))
    }

    @Test fun sanitizedKeepsAtLeastOneDeliveryTime() {
        val s = NotificationsConfig(deliveryTimes = listOf(1000, 1007, 1000, -5)).sanitized()
        assertEquals(listOf(0, 990, 1005), s.deliveryTimes)
        assertEquals(listOf(18 * 60), NotificationsConfig(deliveryTimes = emptyList()).sanitized().deliveryTimes)
    }
}
