package com.cahangir.asistan

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.cahangir.asistan.core.Az
import com.cahangir.asistan.core.Inbox
import com.cahangir.asistan.core.Note
import com.cahangir.asistan.core.Ways

/**
 * Reads the messages that stand among the notifications now, of whatever app. Android connects it only while the assistant is open
 * (see the manifest: no automatic connection) and it lets go when the screen closes, so nothing runs or listens in between.
 * The one exception is asked for by the user: while "Camal yazanda mənə de" waits, it stays connected, and looks only for that name.
 * Nothing it reads is saved or sent anywhere.
 */
class InboxReader : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() { main.post { live = this; ready?.let { ready = null; it() }; look(); if (!wanted && Plans.waiting(this).isEmpty()) letGo() } }
    override fun onListenerDisconnected() { main.post { if (live === this) live = null } }
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }
    override fun onNotificationPosted(n: StatusBarNotification?) { if (n != null && n.packageName != packageName) main.post { look() } }

    /** Whether someone who is waited for has written since. */
    private fun look() {
        val waited = Plans.waiting(this)
        if (waited.isEmpty()) return
        val talks = Inbox.talks(all().flatMap(::messages))
        for (p in waited) {
            val since = p.text.toLongOrNull() ?: 0
            val note = talks.flatMap { it.notes }.filter { it.at > since && (Az.fold(it.from) == Az.fold(p.who) || (it.chat.isNotEmpty() && Az.fold(it.chat) == Az.fold(p.who))) }.maxByOrNull { it.at } ?: continue
            if (Plans.take(this, p.id) != null) Notice.wrote(this, p, note.text)
        }
        if (!wanted && Plans.waiting(this).isEmpty()) letGo()
    }
    override fun onNotificationRemoved(n: StatusBarNotification?) {}

    private fun letGo() { live = null; try { requestUnbind() } catch (_: Exception) {} }

    private fun all(): List<StatusBarNotification> = try { activeNotifications.orEmpty().filter { it.packageName != packageName } } catch (_: Exception) { emptyList() }

    companion object {
        /** What the app calls itself; the known ones by one name. */
        private val names = HashMap<String, String>()
        private fun app(pkg: String): String = names.getOrPut(pkg) { Ways.byPackage(pkg)?.name ?: live?.packageManager?.let { pm -> try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { null } } ?: pkg.substringAfterLast('.') }
        /** An SMS counts only from someone in the contacts: codes of banks and shops are nobody's message, and are never read out. */
        private fun known(c: Context, name: String): Boolean { if (System.currentTimeMillis() - bookAt > 60_000) { book = Phone(c).contacts().map { Az.fold(it.name) }.toSet(); bookAt = System.currentTimeMillis() }; return Az.fold(name) in book }
        private var book = emptySet<String>(); private var bookAt = 0L
        /** How many notifications each app has now. */
        fun count(packages: List<String>): Int = live?.all().orEmpty().count { it.packageName in packages && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 && !it.isOngoing }
        private var live: InboxReader? = null
        private var wanted = false
        private var ready: (() -> Unit)? = null

        private fun me(c: Context) = ComponentName(c, InboxReader::class.java)
        fun allowed(c: Context) = c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me(c))
        fun settings(c: Context): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, me(c).flattenToString())
        val connected get() = live != null

        /** While someone is waited for the reader stays, also after the screen closes. */
        fun keep(c: Context) { if (live == null && allowed(c)) try { requestRebind(me(c)) } catch (_: Exception) {} }
        fun loosen(c: Context) { if (!wanted && Plans.waiting(c).isEmpty()) live?.letGo() }

        /** [then] runs when the notifications can be read. */
        fun open(c: Context, then: () -> Unit) {
            wanted = true; ready = then
            if (live != null) { ready = null; then() } else if (allowed(c)) try { requestRebind(me(c)) } catch (_: Exception) {}
        }
        fun close() { wanted = false; ready = null; live?.let { if (Plans.waiting(it).isEmpty()) it.letGo() } }
        /** After a moment's reading in the background; the screen may have opened meanwhile. */
        fun closeQuietly() { if (MainActivity.visible) return; close() }

        fun notes(): List<Note> = live?.all().orEmpty().flatMap(::messages)

        private fun answer(key: String): Pair<Notification.Action, RemoteInput>? = live?.all()?.firstOrNull { it.key == key }?.notification?.actions.orEmpty().firstNotNullOfOrNull { a ->
            // An action that asks for the phone's lock first is left to the user.
            if (Build.VERSION.SDK_INT >= 31 && a.isAuthenticationRequired) null else a.remoteInputs?.firstOrNull { it.allowFreeFormInput }?.let { a to it }
        }
        fun canReply(key: String) = answer(key) != null

        /** Answers with the notification's own reply field, as the user could from the notification shade. */
        fun reply(c: Context, key: String, text: String): Boolean {
            val (a, field) = answer(key) ?: return false
            return try {
                val i = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                RemoteInput.addResultsToIntent(a.remoteInputs, i, Bundle().apply { putCharSequence(field.resultKey, text) })
                RemoteInput.setResultsSource(i, RemoteInput.SOURCE_FREE_FORM_INPUT)
                a.actionIntent.send(c, 0, i); true
            } catch (_: PendingIntent.CanceledException) { false }
        }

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
            val me = live ?: return emptyList()
            val sms = s.packageName == android.provider.Telephony.Sms.getDefaultSmsPackage(me)
            val app = if (sms) Ways.SMS else app(s.packageName)
            val title = Inbox.plain((e.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString())
            val style = e.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Parcelable::class.java)?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
            if (style.isNotEmpty()) {
                val named = (e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: "").toString().let(Inbox::plain)
                val group = e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                // A message without a sender is the user's own answer.
                return style.filter { !sms || known(me, it.senderPerson?.name?.toString() ?: title) }.filter { it.senderPerson != null && !it.text.isNullOrBlank() }.map {
                    Note(app, it.senderPerson?.name?.toString()?.ifBlank { null } ?: title, if (group) named.ifEmpty { title } else "", it.text.toString().trim(), it.timestamp, s.key)
                }
            }
            val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT) ?: "").toString().trim()
            // Without the messages themselves only what calls itself a message counts; "WhatsApp Web is active" and likes don't.
            return if (n.category == Notification.CATEGORY_MESSAGE && (!sms || known(me, title)) && title.isNotEmpty() && text.isNotEmpty()) listOf(Note(app, title, "", text, s.postTime, s.key)) else emptyList()
        }
    }
}
