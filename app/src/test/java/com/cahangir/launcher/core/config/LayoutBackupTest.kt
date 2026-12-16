package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutBackupTest {
    private val phone = AppKey("com.phone", "com.phone.Main", 0)
    private val mail = AppKey("com.mail", "com.mail.Main", 0)
    private val workMail = AppKey("com.mail", "com.mail.Main", 10)

    private fun sample() = LauncherConfig(
        dock = DockConfig(apps = listOf(phone, workMail), initialized = true),
        appsPanel = AppsPanelConfig(apps = listOf(mail), initialized = true),
        applications = AppsScreenConfig(
            folders = listOf(AppFolder("f1", "Work", listOf(workMail))),
            order = listOf(AppsScreenConfig.appId(phone), AppsScreenConfig.folderId("f1")),
        ),
        gestures = GesturesConfig().with(HomeGesture.SWIPE_LEFT, GestureSetup(GestureAction.OPEN_APP, mail)),
        lockLayout = true,
        home = HomeLayout(widgets = listOf(HomeWidget(id = 7, provider = "com.w/.Clock"))),
    )

    @Test fun sameProfilesRoundTripUnchanged() {
        val text = LayoutBackup.export(sample(), setOf("com.reels"), 0, listOf(10), 1L)
        val r = LayoutBackup.restore(text, 0, listOf(10))
        assertEquals(sample().dock.apps, r.config.dock.apps)
        assertEquals(sample().appsPanel.apps, r.config.appsPanel.apps)
        assertEquals(sample().applications.folders, r.config.applications.folders)
        assertEquals(mail, r.config.gestures.swipeLeft.app)
        assertTrue(r.config.lockLayout)
        assertEquals(setOf("com.reels"), r.distracting)
    }

    @Test fun profilesAreMappedToThisPhone() {
        val text = LayoutBackup.export(sample(), emptySet(), 0, listOf(10), 1L)
        val r = LayoutBackup.restore(text, 5, listOf(11))
        assertEquals(listOf(phone.copy(userSerial = 5), workMail.copy(userSerial = 11)), r.config.dock.apps)
        assertEquals(listOf(workMail.copy(userSerial = 11)), r.config.applications.folders.single().apps)
        assertEquals(AppsScreenConfig.appId(phone.copy(userSerial = 5)), r.config.applications.order.first())
        assertEquals(AppsScreenConfig.folderId("f1"), r.config.applications.order[1])
        assertEquals(mail.copy(userSerial = 5), r.config.gestures.swipeLeft.app)
    }

    @Test fun widgetsFromTheBackupAreCountedAndThisPhonesAreKept() {
        val text = LayoutBackup.export(sample(), emptySet(), 0, emptyList(), 1L)
        val mine = HomeWidget(id = 42, provider = "com.w/.Weather", col = 1, row = 1, colSpan = 2, rowSpan = 2)
        val r = LayoutBackup.restore(text, 0, emptyList(), keepWidgets = listOf(mine))
        assertEquals(1, r.droppedWidgets)
        assertEquals(listOf(42), r.config.home.widgets.map { it.id })
    }

    @Test fun serialMapNeedsOneOtherProfileOnEachSide() {
        assertEquals(mapOf(0L to 5L), LayoutBackup.serialMap(0, listOf(10, 12), 5, listOf(11)))
        assertEquals(mapOf(0L to 5L, 10L to 11L), LayoutBackup.serialMap(0, listOf(10), 5, listOf(11)))
        assertTrue(LayoutBackup.serialMap(0, emptyList(), 0, emptyList()).isEmpty())
    }

    @Test fun plainTextIsNeverTouched() {
        val map = mapOf(0L to 5L)
        assertEquals("Work #0", LayoutBackup.remapString("Work #0", map))
        assertEquals("folder:abc", LayoutBackup.remapString("folder:abc", map))
        assertEquals("a/b#x", LayoutBackup.remapString("a/b#x", map))
        assertEquals("app:com.a/com.a.M#5", LayoutBackup.remapString("app:com.a/com.a.M#0", map))
    }

    @Test fun otherFilesAreRefused() {
        listOf("", "not json", "{}", """{"format":"cahangir-launcher-layout","version":99,"config":{}}""").forEach { text ->
            val refused = try { LayoutBackup.restore(text, 0, emptyList()); false } catch (e: LayoutBackup.InvalidBackup) { true }
            assertTrue("should refuse: $text", refused)
        }
        assertFalse(LayoutBackup.FORMAT.isBlank())
    }
}
