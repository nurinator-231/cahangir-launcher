package com.cahangir.launcher.core.guard

import com.cahangir.launcher.core.guard.GuardRules.Kind
import com.cahangir.launcher.core.guard.GuardRules.UsageEvent
import com.cahangir.launcher.core.guard.GuardRules.Verdict
import com.cahangir.launcher.core.model.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Locked Focus, daily limits, the emergency pass, usage counting and allowed chats. */
class GuardRulesTest {
    private val zone = ZoneId.of("Asia/Baku")
    private val own = "com.cahangir.launcher"
    private fun at(h: Int, m: Int = 0, d: Int = 21) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun lockedSessionCantBePausedOrEnded() {
        val f = FocusState(distractingPackages = setOf("com.instagram.android")).started(at(9), 50, lock = true)
        assertTrue(f.isLocked(at(9, 10)))
        assertEquals(f, f.paused(at(9, 10)))
        assertEquals(f, f.ended(at(9, 10)))
        assertEquals(f, f.started(at(9, 10), 15, lock = false)) // not shortened by a new start
        // After the time is up it ends normally.
        assertFalse(f.isLocked(at(9, 51)))
        assertFalse(f.ended(at(9, 51)).hasSession(at(9, 51)))
        // A plain session still pauses.
        val plain = FocusState().started(at(9), 25)
        assertTrue(plain.paused(at(9, 5)).isPaused(at(9, 5)))
    }

    @Test fun verdicts() {
        val focus = FocusState(distractingPackages = setOf("com.instagram.android", "com.whatsapp")).started(at(9), 60, lock = true)
        val settings = GuardRules.Settings(limits = mapOf("com.google.android.youtube" to GuardRules.Limit(30)))
        val none = GuardRules.Pass()
        fun v(pkg: String, now: Long, pass: GuardRules.Pass = none, used: Long = 0) =
            GuardRules.verdict(pkg, own, now, zone, focus, settings, pass) { used }
        assertEquals(Verdict.Focus(50), v("com.whatsapp", at(9, 10)))
        assertEquals(Verdict.Allow, v("com.android.chrome", at(9, 10)))
        assertEquals(Verdict.Allow, v(own, at(9, 10)))
        assertEquals(Verdict.Allow, v("com.whatsapp", at(10, 1))) // the session is over
        // The emergency pass opens everything while it lasts.
        val pass = GuardRules.startPass(settings, at(9, 10))
        assertEquals(Verdict.Allow, v("com.whatsapp", at(9, 15), pass))
        assertEquals(Verdict.Focus(40), v("com.whatsapp", at(9, 20, ), pass))
        // Limits.
        assertEquals(Verdict.Allow, v("com.google.android.youtube", at(12), used = 29 * 60_000L))
        assertEquals(Verdict.Limit(30), v("com.google.android.youtube", at(12), used = 30 * 60_000L))
    }

    @Test fun focusClockStandsStillDuringAnExit() {
        val settings = GuardRules.Settings(passMinutes = 10)
        val focus = FocusState(distractingPackages = setOf("com.whatsapp")).started(at(9), 60, lock = true)
        // Exit at 9:20 with 40 min left: the end moves out by the whole pass (10 min).
        val pass = GuardRules.startPass(settings, at(9, 20), lockedSession = true)
        assertEquals(10 * 60_000L, pass.added)
        val moved = GuardRules.withPassStarted(focus, pass)
        assertEquals(at(10, 10), moved.activeUntilMillis)
        // Shown at 9:24: still 40 min left, still locked.
        val shown = GuardRules.shownFocus(moved, pass, at(9, 24))
        assertEquals(40, shown.remainingMinutes(at(9, 24)))
        assertTrue(shown.isLocked(at(9, 24)))
        assertEquals(40, moved.remainingMinutes(pass.focusClock(at(9, 24))))
        // Back at 9:24: the 6 unused minutes are taken back, so 40 min are left from 9:24.
        val back = GuardRules.withPassEnded(moved, pass, at(9, 24))
        assertEquals(at(10, 4), back.activeUntilMillis)
        assertEquals(40, back.remainingMinutes(at(9, 24)))
        // A pass used to the end keeps the whole extension.
        assertEquals(moved, GuardRules.withPassEnded(moved, pass, at(9, 31)))
        // Without a locked session nothing moves.
        val plain = GuardRules.startPass(settings, at(9, 20))
        assertEquals(0L, plain.added)
        assertEquals(focus, GuardRules.withPassStarted(focus, plain))
    }

    @Test fun guardOffBlocksAndHidesNothing() {
        val focus = FocusState(distractingPackages = setOf("com.whatsapp")).started(at(9), 60, lock = true)
        val off = GuardRules.Settings(limits = mapOf("yt" to GuardRules.Limit(15)), enabled = false)
        assertEquals(Verdict.Allow, GuardRules.verdict("com.whatsapp", own, at(9, 10), zone, focus, off, GuardRules.Pass()) { 0 })
        assertEquals(Verdict.Allow, GuardRules.verdict("yt", own, at(9, 10), zone, focus, off, GuardRules.Pass()) { 60 * 60_000L })
        assertFalse(GuardRules.shouldHideDuringFocus(off, focus, at(9, 10), "com.whatsapp", own, null, false, false, false))
    }

    @Test fun loosenedLimitsStartTomorrow() {
        var s = GuardRules.Settings()
        s = GuardRules.setLimit(s, "yt", 30, at(10), zone)
        assertEquals(30, GuardRules.limitToday(s, "yt", at(10), zone))
        s = GuardRules.setLimit(s, "yt", 15, at(11), zone) // tighter: now
        assertEquals(15, GuardRules.limitToday(s, "yt", at(11), zone))
        s = GuardRules.setLimit(s, "yt", 60, at(12), zone) // looser: tomorrow
        assertEquals(15, GuardRules.limitToday(s, "yt", at(12), zone))
        assertEquals(60, GuardRules.limitToday(s, "yt", at(8, d = 22), zone))
        s = GuardRules.setLimit(s, "yt", 0, at(13), zone) // removed: tomorrow
        assertEquals(15, GuardRules.limitToday(s, "yt", at(13), zone))
        assertEquals(0, GuardRules.limitToday(s, "yt", at(8, d = 22), zone))
        assertTrue(s.sanitized().limits.containsKey("yt"))
    }

    @Test fun foregroundTimeFromUsageEvents() {
        val day = at(0)
        val events = listOf(
            UsageEvent("yt", Kind.PAUSED, at(0, 10)), // open since midnight
            UsageEvent("yt", Kind.RESUMED, at(9)),
            UsageEvent("yt", Kind.PAUSED, at(9, 20)),
            UsageEvent("other", Kind.RESUMED, at(9, 20)),
            UsageEvent("yt", Kind.RESUMED, at(10)),
            UsageEvent("", Kind.SCREEN_OFF, at(10, 5)),
            UsageEvent("yt", Kind.RESUMED, at(11)),
        )
        assertEquals((10 + 20 + 5 + 15) * 60_000L, GuardRules.foregroundMillis(events, "yt", day, at(11, 15)))
    }

    @Test fun allowedChats() {
        val chats = listOf(
            GuardRules.AllowedChat("com.whatsapp", "120363@g.us", "AzTU 636s"),
            GuardRules.AllowedChat("com.whatsapp", "", "Ana"),
        )
        assertTrue(GuardRules.isAllowedChat(chats, "com.whatsapp", "120363@g.us", null, "Kimsə"))
        assertTrue(GuardRules.isAllowedChat(chats, "com.whatsapp", null, "azTU  636s ", "Nigar"))
        assertTrue(GuardRules.isAllowedChat(chats, "com.whatsapp", null, null, "AzTU 636s: Nigar"))
        assertTrue(GuardRules.isAllowedChat(chats, "com.whatsapp", null, null, "Ana"))
        assertFalse(GuardRules.isAllowedChat(chats, "com.whatsapp", "999@s.whatsapp.net", null, "Zaur"))
        assertFalse(GuardRules.isAllowedChat(chats, "org.telegram.messenger", null, null, "Ana"))

        val focus = FocusState(distractingPackages = setOf("com.whatsapp")).started(at(9), 60, lock = true)
        val s = GuardRules.Settings()
        fun hide(pkg: String, allowed: Boolean, category: String? = "msg") =
            GuardRules.shouldHideDuringFocus(s, focus, at(9, 30), pkg, own, category, ongoing = false, foregroundService = false, allowedChat = allowed)
        assertTrue(hide("com.whatsapp", allowed = false))
        assertFalse(hide("com.whatsapp", allowed = true))
        assertFalse(hide("com.whatsapp", allowed = false, category = "call"))
        assertFalse(hide("com.google.android.gm", allowed = false))
    }
}
