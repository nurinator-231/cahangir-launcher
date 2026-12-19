package com.cahangir.launcher.core.guard

import com.cahangir.launcher.core.model.FocusState
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Focus guard rules, without Android (unit-tested): whether an app may open now (locked Focus, daily limits, the
 * emergency pass), how much an app was used today from Android's usage events, and which chats may still notify
 * during a locked Focus session.
 */
object GuardRules {

    /** A daily limit for one app. [minutes] holds today; a looser value waits in [next] until [nextFromDay]. */
    @Serializable
    data class Limit(
        val minutes: Int,
        /** A raised or removed limit (0 = no limit) that starts on [nextFromDay] (epoch day), so it can't undo today's. */
        val next: Int? = null,
        val nextFromDay: Long = 0L,
    ) {
        /** The limit in force on [day] (epoch day); 0 = no limit. */
        fun minutesOn(day: Long): Int = if (next != null && day >= nextFromDay) next else minutes

        /** Moves a [next] value that has started into [minutes]. */
        fun settled(day: Long): Limit = if (next != null && day >= nextFromDay) Limit(next) else this
    }

    /** A chat whose notifications still show during a locked Focus session, even when its app is blocked. */
    @Serializable
    data class AllowedChat(
        val pkg: String,
        /** The conversation's shortcut id (WhatsApp: the chat's id); empty when only the name is known. */
        val shortcutId: String = "",
        val title: String,
    )

    @Serializable
    data class Settings(
        val limits: Map<String, Limit> = emptyMap(),
        val allowedChats: List<AllowedChat> = emptyList(),
        /** Lock new Focus sessions (no pause or end until the time is up). Remembered from the last start. */
        val lockFocus: Boolean = true,
        /** During a locked session, hide distracting apps' notifications (allowed chats excepted) until it ends. */
        val holdNotifications: Boolean = true,
        /** The longest an emergency exit lasts, in minutes. */
        val passMinutes: Int = DEFAULT_PASS_MINUTES,
        /**
         * The whole guard on or off (asked for while testing): off = nothing is blocked or hidden anywhere, no session
         * is locked, and new sessions are plain (they only ask before a distracting app).
         */
        val enabled: Boolean = true,
    ) {
        fun sanitized(): Settings = copy(
            limits = limits.filterValues { it.minutes in 0..MAX_LIMIT && (it.next ?: 0) in 0..MAX_LIMIT }
                .filterValues { it.minutes > 0 || (it.next ?: 0) > 0 },
            allowedChats = allowedChats.filter { it.pkg.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { chatKey(it.pkg, it.shortcutId, it.title) }.take(MAX_CHATS),
            passMinutes = passMinutes.coerceIn(1, MAX_PASS_MINUTES),
        )
    }

    /** Runtime state of an emergency exit. */
    @Serializable
    data class Pass(
        val until: Long = 0L,
        /** An app the guard watches was opened during the pass: returning home ends it. */
        val used: Boolean = false,
        /**
         * How much the locked session's end was moved out when the pass started (the whole pass length; 0 = no locked
         * session). The Focus clock stands still during the pass: what is unused is taken back when it ends early.
         */
        val added: Long = 0L,
    ) {
        fun active(now: Long): Boolean = until > now

        /** Time the Focus clock holds still now (the rest of the pass, when the session was moved out). */
        fun heldMillis(now: Long): Long = if (added > 0L && active(now)) until - now else 0L

        /** The moment to show the Focus clock at: during a pass, the clock stays where it was when the pass started. */
        fun focusClock(now: Long): Long = now + heldMillis(now)
    }

    sealed interface Verdict {
        data object Allow : Verdict
        data class Focus(val minutesLeft: Int) : Verdict
        data class Limit(val limitMinutes: Int) : Verdict
    }

    const val MAX_LIMIT = 24 * 60
    const val MAX_CHATS = 40
    const val DEFAULT_PASS_MINUTES = 10
    const val MAX_PASS_MINUTES = 30
    val limitChoices = listOf(15, 30, 45, 60, 90, 120, 180)
    val passChoices = listOf(5, 10, 15)

    /** Packages that are never blocked: this launcher, the system UI and the phone's core screens. */
    val NEVER_BLOCK = setOf(
        "android", "com.android.systemui", "com.android.phone", "com.android.server.telecom",
        "com.samsung.android.incallui", "com.google.android.dialer", "com.samsung.android.dialer",
        "com.android.emergency", "com.sec.android.emergencymode.service", "com.samsung.android.emergency",
    )

    /** Whether a locked session is running now (distracting apps blocked, no pause or end). */
    fun lockedFocus(focus: FocusState, now: Long): Boolean = focus.isLocked(now)

    /** Whether [pkg] may open now. [usedTodayMillis] is asked only when a limit applies. */
    fun verdict(
        pkg: String,
        ownPkg: String,
        now: Long,
        zone: ZoneId,
        focus: FocusState,
        settings: Settings,
        pass: Pass,
        usedTodayMillis: (String) -> Long,
    ): Verdict {
        if (pkg == ownPkg || pkg in NEVER_BLOCK) return Verdict.Allow
        if (!settings.enabled) return Verdict.Allow
        if (pass.active(now)) return Verdict.Allow
        if (focus.isLocked(now) && pkg in focus.distractingPackages) return Verdict.Focus(focus.remainingMinutes(now))
        val limit = limitToday(settings, pkg, now, zone)
        if (limit > 0 && usedTodayMillis(pkg) >= limit * 60_000L) return Verdict.Limit(limit)
        return Verdict.Allow
    }

    /** Today's limit for [pkg] in minutes (0 = none). */
    fun limitToday(settings: Settings, pkg: String, now: Long, zone: ZoneId): Int =
        settings.limits[pkg]?.minutesOn(epochDay(now, zone)) ?: 0

    /**
     * Sets a limit. A tighter one (or a first one) holds at once; a looser one (higher, or removed with 0) starts
     * tomorrow, so a limit can't be lifted on the day it was reached.
     */
    fun setLimit(settings: Settings, pkg: String, minutes: Int, now: Long, zone: ZoneId): Settings {
        val day = epochDay(now, zone)
        val m = minutes.coerceIn(0, MAX_LIMIT)
        val current = settings.limits[pkg]?.settled(day)
        val todays = current?.minutes ?: 0
        val next: Limit? = when {
            todays == 0 -> if (m == 0) null else Limit(m)
            m != 0 && m <= todays -> Limit(m)
            else -> Limit(todays, next = m, nextFromDay = day + 1)
        }
        val limits = if (next == null) settings.limits - pkg else settings.limits + (pkg to next)
        return settings.copy(limits = limits)
    }

    fun epochDay(now: Long, zone: ZoneId): Long = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()

    fun startOfDay(now: Long, zone: ZoneId): Long =
        LocalDate.ofEpochDay(epochDay(now, zone)).atStartOfDay(zone).toInstant().toEpochMilli()

    /** Starts an emergency exit. With a locked session ([lockedSession]) the Focus clock stands still for the pass. */
    fun startPass(settings: Settings, now: Long, lockedSession: Boolean = false): Pass {
        val length = settings.passMinutes.coerceIn(1, MAX_PASS_MINUTES) * 60_000L
        return Pass(until = now + length, added = if (lockedSession) length else 0L)
    }

    /** The locked session moved out by the whole pass when it starts (the clock stands still, the lock holds). */
    fun withPassStarted(focus: FocusState, pass: Pass): FocusState = if (pass.added <= 0L) focus else
        focus.copy(activeUntilMillis = focus.activeUntilMillis + pass.added,
            startedAtMillis = if (focus.startedAtMillis > 0L) focus.startedAtMillis + pass.added else 0L)

    /**
     * The session as the home screen shows it: during an exit that moved the end out, the time left stands still where
     * it was when the exit started. Still running and still locked (the held part is always shorter than what is left).
     */
    fun shownFocus(focus: FocusState, pass: Pass, now: Long): FocusState {
        val held = pass.heldMillis(now)
        if (held <= 0L || !focus.isActive(now)) return focus
        return focus.copy(activeUntilMillis = (focus.activeUntilMillis - held).coerceAtLeast(now + 1L),
            startedAtMillis = if (focus.startedAtMillis > 0L) focus.startedAtMillis - held else 0L)
    }

    /** When the pass ends at [now]: the part of it that was not used is taken back from the session. */
    fun withPassEnded(focus: FocusState, pass: Pass, now: Long): FocusState {
        val unused = pass.heldMillis(now)
        if (unused <= 0L || focus.activeUntilMillis <= 0L) return focus
        return focus.copy(activeUntilMillis = focus.activeUntilMillis - unused,
            startedAtMillis = if (focus.startedAtMillis > 0L) focus.startedAtMillis - unused else 0L)
    }

    // --- Usage --------------------------------------------------------------

    /** One of Android's usage events, reduced to what counting needs. */
    data class UsageEvent(val pkg: String, val kind: Kind, val at: Long)

    enum class Kind { RESUMED, PAUSED, SCREEN_OFF }

    /**
     * Foreground time of [pkg] between [dayStart] and [now] from usage events in time order: from each RESUMED to
     * the next PAUSED (or screen off). An app already open at [dayStart] counts from there.
     */
    fun foregroundMillis(events: List<UsageEvent>, pkg: String, dayStart: Long, now: Long): Long {
        var total = 0L
        var since: Long? = null
        var seenAny = false
        for (e in events) {
            if (e.at > now) break
            when {
                e.kind == Kind.SCREEN_OFF -> {
                    since?.let { total += (e.at - it).coerceAtLeast(0) }
                    since = null
                }
                e.pkg != pkg -> Unit
                e.kind == Kind.RESUMED -> {
                    seenAny = true
                    if (since == null) since = maxOf(e.at, dayStart)
                }
                e.kind == Kind.PAUSED -> {
                    // A pause with no resume before it today: the app was open since the day began.
                    val start = since ?: if (!seenAny) dayStart else null
                    seenAny = true
                    start?.let { total += (e.at - it).coerceAtLeast(0) }
                    since = null
                }
            }
        }
        since?.let { total += (now - it).coerceAtLeast(0) }
        return total
    }

    // --- Notifications ------------------------------------------------------

    private fun chatKey(pkg: String, shortcutId: String, title: String) = "$pkg|${shortcutId.ifBlank { normalize(title) }}"

    /** Names are compared without case, spaces at the ends or repeated spaces. */
    fun normalize(title: String): String = title.trim().replace(Regex("\\s+"), " ").lowercase()

    /**
     * Whether a notification belongs to an allowed chat: the same app and the same conversation shortcut id when both
     * are known, else the same chat name (the conversation title of a group, or the notification title).
     */
    fun isAllowedChat(chats: List<AllowedChat>, pkg: String, shortcutId: String?, conversationTitle: String?, title: String?): Boolean =
        chats.any { c ->
            c.pkg == pkg && (
                (c.shortcutId.isNotBlank() && !shortcutId.isNullOrBlank() && c.shortcutId == shortcutId) ||
                    namesMatch(c.title, conversationTitle) || namesMatch(c.title, title) ||
                    // Older group notifications read "Group: Sender" or "Sender @ Group".
                    namesMatch(c.title, title?.substringBefore(": ")) || namesMatch(c.title, title?.substringAfterLast(" @ "))
                )
        }

    private fun namesMatch(a: String, b: String?): Boolean = !b.isNullOrBlank() && normalize(a) == normalize(b)

    /** Android categories that always come through (calls, alarms and the like). */
    val NEVER_HIDE = setOf("call", "alarm", "reminder", "navigation", "transport", "progress", "service", "sys", "stopwatch", "err", "status", "location_sharing")

    /** Whether a notification is hidden until the locked session ends. */
    fun shouldHideDuringFocus(
        settings: Settings,
        focus: FocusState,
        now: Long,
        pkg: String,
        ownPkg: String,
        category: String?,
        ongoing: Boolean,
        foregroundService: Boolean,
        allowedChat: Boolean,
    ): Boolean = settings.enabled && settings.holdNotifications && focus.isLocked(now) && pkg != ownPkg && pkg in focus.distractingPackages &&
        !ongoing && !foregroundService && category !in NEVER_HIDE && !allowedChat
}
