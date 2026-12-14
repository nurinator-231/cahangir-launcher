package com.cahangir.launcher.core.model

/**
 * Pure model of the Cahangir menu (opened from the C logo of the assistant capsule).
 *
 * Honesty rule: only entries backed by a working screen in this launcher are anything but
 * [EntryAvailability.NOT_AVAILABLE]. Nothing here is persisted.
 */
/**
 * The menu rows under the Chat and Voice keys. Everything about time (today, plan, tasks and reminders, timetable,
 * alarms, goals) is one entry, [CALENDAR]; the old "AI Assistant" row is gone because it was the Chat key again.
 */
enum class CahangirEntry { CALENDAR, FLIGHT_MODE, VOICE_WAKE, MEMORY, DEVICES, SYSTEM_STATUS, SETTINGS }

enum class EntryAvailability {
    /** Opens a working screen of this launcher. */
    AVAILABLE,
    /** Opens a working screen that honestly reports that the Cahangir server is not connected. */
    OFFLINE,
    /** No screen exists yet: opens an explanation page. */
    NOT_AVAILABLE,
}

/** Where a menu action leads. */
sealed interface CahangirDestination {
    /** The command panel: typed commands (server pipeline when paired, the planner on this phone otherwise). */
    data object TextChat : CahangirDestination
    /** The same command panel, opened straight into the phone's speech recognition (same pipeline as text). */
    data object Voice : CahangirDestination
    /** Calendar: today, plan, tasks and reminders, timetable, alarms and goals in one place (the Workspace page). */
    data object Calendar : CahangirDestination
    /** The existing Settings page. */
    data object Settings : CahangirDestination
    /** Tasks and reminders (local-first; works without a server). */
    data object Tasks : CahangirDestination
    /** Server pairing, this device, other devices. */
    data object Devices : CahangirDestination
    /** Sync, server and alarm status. */
    data object Status : CahangirDestination
    /** Memories synchronised from the server (read-only here). */
    data object Memory : CahangirDestination
    /** Flight Mode: the ESP32 scanner radar and the SIMULATED flight, read from Cahangir Copilot on the local network. */
    data object Flight : CahangirDestination
    /** "Hey Cahangir": teach the phone your voice and wake phrases, then turn listening on or off (works offline). */
    data object WakeVoice : CahangirDestination
    /** The explanation page of an entry that has no screen yet. */
    data class Info(val entry: CahangirEntry) : CahangirDestination
}

object CahangirMenu {
    /** Menu rows, top to bottom. */
    val entries: List<CahangirEntry> = CahangirEntry.entries

    /** The large card at the top of the list; the rest are ordinary rows. */
    val featured: CahangirEntry = CahangirEntry.CALENDAR
    val rows: List<CahangirEntry> = entries - featured

    /**
     * [connected]: paired with a CahangirAI server. Calendar, devices (pairing) and status always work (the calendar
     * is computed on this phone and synced later); memory needs the server. Flight Mode talks to Cahangir Copilot (not CahangirAI) and always opens:
     * it shows its own connection state honestly.
     */
    fun availability(entry: CahangirEntry, connected: Boolean = false): EntryAvailability = when (entry) {
        CahangirEntry.SETTINGS, CahangirEntry.CALENDAR, CahangirEntry.DEVICES, CahangirEntry.SYSTEM_STATUS,
        CahangirEntry.FLIGHT_MODE, CahangirEntry.VOICE_WAKE -> EntryAvailability.AVAILABLE
        CahangirEntry.MEMORY -> if (connected) EntryAvailability.AVAILABLE else EntryAvailability.OFFLINE
    }

    fun destination(entry: CahangirEntry): CahangirDestination = when (entry) {
        CahangirEntry.CALENDAR -> CahangirDestination.Calendar
        CahangirEntry.SETTINGS -> CahangirDestination.Settings
        CahangirEntry.DEVICES -> CahangirDestination.Devices
        CahangirEntry.SYSTEM_STATUS -> CahangirDestination.Status
        CahangirEntry.MEMORY -> CahangirDestination.Memory
        CahangirEntry.FLIGHT_MODE -> CahangirDestination.Flight
        CahangirEntry.VOICE_WAKE -> CahangirDestination.WakeVoice
    }

    /** The quick actions at the top of the menu, mirroring the capsule's label and microphone. */
    val quickChat: CahangirDestination = CahangirDestination.TextChat
    val quickVoice: CahangirDestination = CahangirDestination.Voice
}

/** How the assistant capsule uses its home-grid width (the grid resizing itself is unchanged). */
object AssistantCapsule {
    enum class Layout {
        /** One column: only the C logo fits as a 48 dp target. Chat and voice are reached through the menu
         *  (and directly through TalkBack actions on the logo). */
        LOGO_ONLY,
        /** Two columns or more: logo, "Assistant" label and microphone, three separate targets. */
        FULL,
    }

    fun layoutFor(colSpan: Int): Layout = if (colSpan <= 1) Layout.LOGO_ONLY else Layout.FULL
}

/**
 * The stack of hub pages over home (Tools, Settings, Cahangir menu, explanation page).
 * Back pops the top page, so Settings returns to whichever hub opened it.
 */
object HubStack {
    /** Opens [page] from home: it becomes the only page. */
    fun <T> openRoot(page: T): List<T> = listOf(page)

    /** Opens [page] on top of the current pages (no duplicate when it is already on top). */
    fun <T> push(stack: List<T>, page: T): List<T> = if (stack.lastOrNull() == page) stack else stack + page

    fun <T> pop(stack: List<T>): List<T> = stack.dropLast(1)
}

/** The overlay layers Back can close, in the order it closes them. */
enum class BackStep { POP_HUB, CLOSE_VOICE, CLOSE_CHAT, EXIT_ARRANGE, POP_SCREEN, CANCEL_EDITOR, NOTHING }

object BackOrder {
    /**
     * What Back does now: hub pages → voice panel → text chat → arrange mode → screen stack →
     * editor (which asks before discarding) → nothing (home is the root; the launcher never finishes).
     */
    fun next(
        hubDepth: Int,
        voiceOpen: Boolean,
        chatOpen: Boolean,
        arranging: Boolean,
        screenDepth: Int,
        editorOpen: Boolean,
    ): BackStep = when {
        hubDepth > 0 -> BackStep.POP_HUB
        voiceOpen -> BackStep.CLOSE_VOICE
        chatOpen -> BackStep.CLOSE_CHAT
        arranging -> BackStep.EXIT_ARRANGE
        screenDepth > 1 -> BackStep.POP_SCREEN
        editorOpen -> BackStep.CANCEL_EDITOR
        else -> BackStep.NOTHING
    }
}
