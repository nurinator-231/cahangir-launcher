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

    @Test fun onlyChatAndSettingsLeadToWorkingScreens() {
        val usable = CahangirMenu.entries.filter { CahangirMenu.availability(it) != EntryAvailability.NOT_AVAILABLE }
        assertEquals(listOf(CahangirEntry.AI_ASSISTANT, CahangirEntry.SETTINGS), usable)
        assertEquals(EntryAvailability.OFFLINE, CahangirMenu.availability(CahangirEntry.AI_ASSISTANT))
        assertEquals(CahangirDestination.TextChat, CahangirMenu.destination(CahangirEntry.AI_ASSISTANT))
        assertEquals(CahangirDestination.Settings, CahangirMenu.destination(CahangirEntry.SETTINGS))
    }

    @Test fun everyUnavailableEntryOpensItsExplanationPage() {
        CahangirMenu.entries.filter { CahangirMenu.availability(it) == EntryAvailability.NOT_AVAILABLE }.forEach {
            assertEquals(CahangirDestination.Info(it), CahangirMenu.destination(it))
        }
    }

    @Test fun voiceAlwaysLeadsToTheUnavailableStateAndChatIsSeparate() {
        assertEquals(CahangirDestination.VoiceUnavailable, CahangirMenu.quickVoice)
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
