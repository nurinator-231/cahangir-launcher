package com.cahangir.launcher.core.notify

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import com.cahangir.launcher.core.system.NotificationHub
import com.cahangir.launcher.wake.WakeBus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NotificationHubTest {
    private fun note(pkg: String, id: Int, title: String, at: Long, ongoing: Boolean = false): StatusBarNotification {
        val n = Notification.Builder(RuntimeEnvironment.getApplication(), "c").setContentTitle(title).setOngoing(ongoing).build()
        return StatusBarNotification(pkg, pkg, id, null, 1, 1, 0, n, Process.myUserHandle(), at)
    }

    @After fun clean() { NotificationHub.setConnected(false); WakeBus.launcherVisible(false) }

    @Test fun nothingIsPutTogetherWhileHomeIsOutOfSight() {
        WakeBus.launcherVisible(false)
        val first = note("app.chat", 1, "One", 10)
        NotificationHub.posted(first, "own")
        NotificationHub.posted(note("app.chat", 2, "Two", 20), "own")
        assertEquals(0, NotificationHub.apps.value.size)
        WakeBus.launcherVisible(true); NotificationHub.show()
        assertEquals(2, NotificationHub.apps.value["app.chat"]!!.count)
        assertEquals("Two", NotificationHub.apps.value["app.chat"]!!.latest[0].title)
        NotificationHub.removed(first.key)
        assertEquals(1, NotificationHub.apps.value["app.chat"]!!.count)
    }

    @Test fun ownAndOngoingOnesDontCountAndAnAnswerReplacesItsNote() {
        WakeBus.launcherVisible(true)
        NotificationHub.replaceAll(arrayOf(note("own", 1, "Mine", 1), note("app.music", 1, "Song", 2, ongoing = true), note("app.chat", 1, "One", 3)), "own")
        assertEquals(setOf("app.chat"), NotificationHub.apps.value.keys)
        NotificationHub.posted(note("app.chat", 1, "Again", 4), "own")
        assertEquals(1, NotificationHub.apps.value["app.chat"]!!.count)
        assertEquals("Again", NotificationHub.apps.value["app.chat"]!!.latest[0].title)
        NotificationHub.posted(note("app.chat", 1, "Call", 5, ongoing = true), "own")
        assertEquals(0, NotificationHub.apps.value.size)
    }
}
