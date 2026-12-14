package com.cahangir.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CahangirMenuModelTest {
    @Test fun calendarFirstThenTheOtherSectionsAndNoAssistantRow() {
        assertEquals(
            listOf(
                CahangirEntry.CALENDAR, CahangirEntry.FLIGHT_MODE, CahangirEntry.VOICE_WAKE, CahangirEntry.MEMORY,
                CahangirEntry.DEVICES, CahangirEntry.SYSTEM_STATUS, CahangirEntry.SETTINGS,
            ),
            CahangirMenu.entries,
        )
        assertEquals(CahangirEntry.CALENDAR, CahangirMenu.featured)
        assertTrue(CahangirEntry.CALENDAR !in CahangirMenu.rows)
        assertEquals(CahangirMenu.entries.size - 1, CahangirMenu.rows.size)
        // Chat is the Chat key at the top: no row leads to it a second time.
        assertTrue(CahangirMenu.entries.none { CahangirMenu.destination(it) == CahangirDestination.TextChat })
    }

    @Test fun everyEntryLeadsToAWorkingScreen() {
        val usable = CahangirMenu.entries.filter { CahangirMenu.availability(it) != EntryAvailability.NOT_AVAILABLE }
        assertEquals(CahangirMenu.entries, usable)
        assertEquals(CahangirDestination.Calendar, CahangirMenu.destination(CahangirEntry.CALENDAR))
        assertEquals(CahangirDestination.Flight, CahangirMenu.destination(CahangirEntry.FLIGHT_MODE))
        assertEquals(CahangirDestination.WakeVoice, CahangirMenu.destination(CahangirEntry.VOICE_WAKE))
        assertEquals(CahangirDestination.Settings, CahangirMenu.destination(CahangirEntry.SETTINGS))
        assertEquals(CahangirDestination.Devices, CahangirMenu.destination(CahangirEntry.DEVICES))
        assertEquals(CahangirDestination.Status, CahangirMenu.destination(CahangirEntry.SYSTEM_STATUS))
        assertEquals(CahangirDestination.Memory, CahangirMenu.destination(CahangirEntry.MEMORY))
    }

    @Test fun serverFeaturesSayOfflineUntilPaired() {
        assertEquals(EntryAvailability.OFFLINE, CahangirMenu.availability(CahangirEntry.MEMORY, connected = false))
        assertEquals(EntryAvailability.AVAILABLE, CahangirMenu.availability(CahangirEntry.MEMORY, connected = true))
        // Local-first features never depend on the server.
        for (e in listOf(CahangirEntry.CALENDAR, CahangirEntry.DEVICES, CahangirEntry.SYSTEM_STATUS)) {
            assertEquals(EntryAvailability.AVAILABLE, CahangirMenu.availability(e, connected = false))
        }
        // Flight Mode uses Cahangir Copilot, not the CahangirAI server: it opens either way.
        assertEquals(EntryAvailability.AVAILABLE, CahangirMenu.availability(CahangirEntry.FLIGHT_MODE, connected = false))
    }

    @Test fun voiceAndChatAreSeparateQuickActions() {
        assertEquals(CahangirDestination.Voice, CahangirMenu.quickVoice)
        assertEquals(CahangirDestination.TextChat, CahangirMenu.quickChat)
        assertTrue(CahangirMenu.quickVoice != CahangirMenu.quickChat)
    }
}

class AssistantCapsuleLayoutTest {
    @Test fun oneColumnShowsTheLogoAndWiderShowsAllThreeTargets() {
        assertEquals(AssistantCapsule.Layout.LOGO_ONLY, AssistantCapsule.layoutFor(1))
        (2..5).forEach { assertEquals(AssistantCapsule.Layout.FULL, AssistantCapsule.layoutFor(it)) }
    }
}

class HubStackAndBackOrderTest {
    private enum class Page { TOOLS, SETTINGS, CAHANGIR, INFO }

    @Test fun settingsReturnsToTheHubThatOpenedIt() {
        val fromTools = HubStack.push(HubStack.openRoot(Page.TOOLS), Page.SETTINGS)
        assertEquals(listOf(Page.TOOLS), HubStack.pop(fromTools))
        val fromMenu = HubStack.push(HubStack.openRoot(Page.CAHANGIR), Page.SETTINGS)
        assertEquals(listOf(Page.CAHANGIR), HubStack.pop(fromMenu))
        assertEquals(emptyList<Page>(), HubStack.pop(HubStack.pop(fromMenu)))
    }

    @Test fun infoPageReturnsToTheMenu() {
        val stack = HubStack.push(HubStack.openRoot(Page.CAHANGIR), Page.INFO)
        assertEquals(listOf(Page.CAHANGIR), HubStack.pop(stack))
        assertEquals(stack, HubStack.push(stack, Page.INFO)) // no duplicate on top
    }

    @Test fun backClosesLayersInTheDocumentedOrder() {
        fun next(hub: Int = 0, voice: Boolean = false, chat: Boolean = false, arrange: Boolean = false, screens: Int = 1, editor: Boolean = false) =
            BackOrder.next(hub, voice, chat, arrange, screens, editor)
        assertEquals(BackStep.POP_HUB, next(hub = 1, voice = true, chat = true, arrange = true, screens = 2, editor = true))
        assertEquals(BackStep.CLOSE_VOICE, next(voice = true, chat = true, arrange = true, screens = 2, editor = true))
        assertEquals(BackStep.CLOSE_CHAT, next(chat = true, arrange = true, screens = 2, editor = true))
        assertEquals(BackStep.EXIT_ARRANGE, next(arrange = true, screens = 2, editor = true))
        assertEquals(BackStep.POP_SCREEN, next(screens = 2, editor = true))
        assertEquals(BackStep.CANCEL_EDITOR, next(editor = true))
        assertEquals(BackStep.NOTHING, next())
    }
}
