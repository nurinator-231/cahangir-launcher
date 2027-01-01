package com.cahangir.asistan

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.cahangir.asistan.core.Inbox
import com.cahangir.asistan.core.Note

/**
 * Reads the WhatsApp and Instagram notifications that are on the phone now. Android connects it only while the assistant is open
 * (see the manifest: no automatic connection) and it lets go when the screen closes, so nothing runs or listens in between.
 * Nothing it reads is saved or sent anywhere.
 */
class InboxReader : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() { main.post { live = this; if (wanted) { ready?.invoke() } else letGo() } }
    override fun onListenerDisconnected() { main.post { if (live === this) live = null } }
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }
    override fun onNotificationPosted(n: StatusBarNotification?) {}
    override fun onNotificationRemoved(n: StatusBarNotification?) {}

    private fun letGo() { live = null; try { requestUnbind() } catch (_: Exception) {} }

    private fun all(): List<StatusBarNotification> = try { activeNotifications.orEmpty().filter { it.packageName in APPS } } catch (_: Exception) { emptyList() }

    companion object {
        private val APPS = mapOf("com.whatsapp" to Inbox.WHATSAPP, "com.whatsapp.w4b" to Inbox.WHATSAPP, "com.instagram.android" to Inbox.INSTAGRAM) +
            if (emulator) mapOf("com.android.shell" to Inbox.WHATSAPP) else emptyMap()
        private var live: InboxReader? = null
        private var wanted = false
        private var ready: (() -> Unit)? = null

        private fun me(c: Context) = ComponentName(c, InboxReader::class.java)
        fun allowed(c: Context) = c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me(c))
        fun settings(c: Context): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, me(c).flattenToString())
        val connected get() = live != null

        /** [then] runs when the notifications can be read. */
        fun open(c: Context, then: () -> Unit) {
            wanted = true; ready = then
            if (live != null) then() else if (allowed(c)) try { requestRebind(me(c)) } catch (_: Exception) {}
        }
        fun close() { wanted = false; ready = null; live?.letGo() }

        fun notes(): List<Note> = live?.all().orEmpty().flatMap(::messages)

        /** Opens what the notification itself would open: the conversation. */
        fun show(key: String): Boolean {
            val i = live?.all()?.firstOrNull { it.key == key }?.notification?.contentIntent ?: return false
            return try {
                val o = ActivityOptions.makeBasic()
                if (Build.VERSION.SDK_INT >= 34) o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                i.send(null, 0, null, null, null, null, o.toBundle()); true
            } catch (_: PendingIntent.CanceledException) { false }
        }

        private fun messages(s: StatusBarNotification): List<Note> {
            val n = s.notification; val e = n.extras
            if (s.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.visibility == Notification.VISIBILITY_SECRET) return emptyList()
            val app = APPS.getValue(s.packageName)
            val title = Inbox.plain((e.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString())
            val style = e.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Parcelable::class.java)?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
            if (style.isNotEmpty()) {
                val named = (e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: "").toString().let(Inbox::plain)
                val group = e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                // A message without a sender is the user's own answer.
                return style.filter { it.senderPerson != null && !it.text.isNullOrBlank() }.map {
                    Note(app, it.senderPerson?.name?.toString()?.ifBlank { null } ?: title, if (group) named.ifEmpty { title } else "", it.text.toString().trim(), it.timestamp, s.key)
                }
            }
            val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT) ?: "").toString().trim()
            // Without the messages themselves only what calls itself a message counts; "WhatsApp Web is active" and likes don't.
            return if (n.category == Notification.CATEGORY_MESSAGE && title.isNotEmpty() && text.isNotEmpty()) listOf(Note(app, title, "", text, s.postTime, s.key)) else emptyList()
        }
    }
}
