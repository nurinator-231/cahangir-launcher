package com.cahangir.launcher.core.model

import com.cahangir.launcher.core.config.AppsPanelConfig
import com.cahangir.launcher.core.config.ListEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFoldersTest {
    private val app = AppKey("com.example.mail", "com.example.mail.Main", 0)

    @Test fun keyRoundTrips() {
        val k = HomeFolders.key("f1abc")
        assertEquals("f1abc", HomeFolders.idOf(k))
        assertTrue(HomeFolders.isFolder(k))
        assertEquals(k, AppKey.decode(k.encode()))
    }

    @Test fun realAppsAreNotFolders() {
        assertNull(HomeFolders.idOf(app))
        // Same package but a real user serial: not a folder.
        assertNull(HomeFolders.idOf(AppKey(HomeFolders.PACKAGE, "f1", 0)))
        assertNull(HomeFolders.idOf(AppKey(HomeFolders.PACKAGE, "", HomeFolders.USER)))
    }

    @Test fun onlyFoldersWithAppsShow() {
        val shown = HomeFolders.shown(listOf("a" to listOf(app), "b" to emptyList()))
        assertEquals(setOf(HomeFolders.key("a")), shown)
    }

    @Test fun panelTakesFolderAndHidesItWhenGone() {
        val folder = HomeFolders.key("a")
        val installed = setOf(app, folder)
        val edit = AppsPanelConfig(columns = 2, rows = 2).add(folder, installed)
        assertTrue(edit is ListEdit.Changed)
        val panel = (edit as ListEdit.Changed).value
        assertEquals(listOf(folder), panel.visibleApps(installed))
        // Deleted or emptied folder: kept in the list, just not shown (like an uninstalled app).
        assertFalse(folder in panel.visibleApps(setOf(app)))
    }
}
