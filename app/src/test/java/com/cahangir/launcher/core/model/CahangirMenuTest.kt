package com.cahangir.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CahangirMenuModelTest {
    @Test fun entriesAreTheAgreedSevenInOrder() {
        assertEquals(
            listOf(
                CahangirEntry.FLIGHT_MODE, CahangirEntry.AI_ASSISTANT, CahangirEntry.MEMORY, CahangirEntry.TASKS_REMINDERS,
                CahangirEntry.DEVICES, CahangirEntry.SYSTEM_STATUS, CahangirEntry.SETTINGS,
            ),
            CahangirMenu.entries,
        )
    }

    @Test fun everyEntryExceptFlightModeLeadsToAWorkingScreen() {
        val usable = CahangirMenu.entries.filter { CahangirMenu.availability(it) != EntryAvailability.NOT_AVAILABLE }
        assertEquals(CahangirMenu.entries - CahangirEntry.FLIGHT_MODE, usable)
        assertEquals(CahangirDestination.TextChat, CahangirMenu.destination(CahangirEntry.AI_ASSISTANT))
        assertEquals(CahangirDestination.Settings, CahangirMenu.destination(CahangirEntry.SETTINGS))
        assertEquals(CahangirDestination.Tasks, CahangirMenu.destination(CahangirEntry.TASKS_REMINDERS))
        assertEquals(CahangirDestination.Devices, CahangirMenu.destination(CahangirEntry.DEVICES))
        assertEquals(CahangirDestination.Status, CahangirMenu.destination(CahangirEntry.SYSTEM_STATUS))
        assertEquals(CahangirDestination.Memory, CahangirMenu.destination(CahangirEntry.MEMORY))
    }

    @Test fun serverFeaturesSayOfflineUntilPaired() {
        for (e in listOf(CahangirEntry.AI_ASSISTANT, CahangirEntry.MEMORY)) {
            assertEquals(EntryAvailability.OFFLINE, CahangirMenu.availability(e, connected = false))
            assertEquals(EntryAvailability.AVAILABLE, CahangirMenu.availability(e, connected = true))
        }
        // Local-first features never depend on the server.
        for (e in listOf(CahangirEntry.TASKS_REMINDERS, CahangirEntry.DEVICES, CahangirEntry.SYSTEM_STATUS)) {
            assertEquals(EntryAvailability.AVAILABLE, CahangirMenu.availability(e, connected = false))
        }
        assertEquals(EntryAvailability.NOT_AVAILABLE, CahangirMenu.availability(CahangirEntry.FLIGHT_MODE, connected = true))
    }

    @Test fun voiceAlwaysLeadsToTheUnavailableStateAndChatIsSeparate() {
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

    @Test fun moreListsOnlyWhatTheWorkspaceLacks() {
        // Chat and Voice are in the Workspace header; Tasks and Devices are its destinations; Flight Mode does not exist yet.
        assertEquals(listOf(CahangirEntry.MEMORY, CahangirEntry.SYSTEM_STATUS, CahangirEntry.SETTINGS), CahangirMenu.more)
        assertTrue(CahangirMenu.more.none { CahangirMenu.availability(it, connected = true) == EntryAvailability.NOT_AVAILABLE })
        assertTrue(CahangirMenu.more.none { CahangirMenu.destination(it) == CahangirDestination.TextChat })
    }
}
