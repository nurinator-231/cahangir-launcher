package com.cahangir.launcher.core.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.NotificationsConfig
import com.cahangir.launcher.core.notify.NotificationRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * Notifications as home shows them: how many each app has and its newest ones (for dots and the long-press
 * preview). Filled by [NotificationsService] only while the user has given Cahangir Notification access.
 * Everything stays in memory: nothing is saved and nothing leaves the phone.
 */
object NotificationHub {
    data class Note(val key: String, val title: String, val text: String, val postedAt: Long)
    data class AppNotes(val count: Int, val latest: List<Note>)

    private val _apps = MutableStateFlow<Map<String, AppNotes>>(emptyMap())
    val apps: StateFlow<Map<String, AppNotes>> = _apps.asStateFlow()
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    /** What a tap on a notification opens, while this process lives (a held one included). */
    private val intents = ConcurrentHashMap<String, PendingIntent>()

    fun isAllowed(context: Context): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    internal fun setConnected(on: Boolean) {
        _connected.value = on
        if (!on) { synchronized(all) { all.clear() }; _apps.value = emptyMap(); intents.clear() }
    }

    internal fun remember(key: String, intent: PendingIntent?) { if (intent != null) intents[key] = intent }

    internal fun intentFor(key: String): PendingIntent? = intents[key]

    /** What is on the phone now, by key. Kept up one by one: asking Android for all of them again at every change is dear. */
    private val all = HashMap<String, Pair<String, Note>>()
    private var changed = false

    internal fun replaceAll(list: Array<StatusBarNotification>, ownPkg: String) {
        synchronized(all) { all.clear() }
        list.forEach { put(it, ownPkg) }
        changed(true)
    }

    private fun put(sbn: StatusBarNotification, ownPkg: String): Boolean {
        val n = sbn.notification
        if (sbn.packageName == ownPkg || sbn.isOngoing || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return synchronized(all) { all.remove(sbn.key) != null }
        // Keep what taps open bounded: past a few hundred, only the notifications on screen now.
        if (intents.size > 400) synchronized(all) { intents.keys.retainAll(all.keys) }
        remember(sbn.key, n.contentIntent)
        val note = noteOf(sbn)
        return synchronized(all) { all.put(sbn.key, sbn.packageName to note) != sbn.packageName to note }
    }

    internal fun posted(sbn: StatusBarNotification, ownPkg: String) = changed(put(sbn, ownPkg))
    internal fun removed(key: String) = changed(synchronized(all) { all.remove(key) != null })

    /** While home is out of sight nothing is put together; [show] does it once on the way back. */
    private fun changed(really: Boolean) {
        if (!really) return
        changed = true
        if (com.cahangir.launcher.wake.WakeBus.isLauncherVisible) show()
    }

    fun show() {
        if (!changed) return
        changed = false
        _apps.value = synchronized(all) { all.values.toList() }.groupBy({ it.first }, { it.second }).mapValues { (_, l) ->
            AppNotes(l.size, l.sortedByDescending { it.postedAt }.take(3))
        }
    }

    internal fun noteOf(sbn: StatusBarNotification): Note {
        val n = sbn.notification
        val e = n.extras
        val secret = n.visibility == Notification.VISIBILITY_SECRET
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        return Note(sbn.key, if (secret) "" else title, if (secret) "" else text, sbn.postTime)
    }

    /** Opens what the notification would open; false when that is gone (then the caller opens the app). */
    fun open(key: String): Boolean = intents[key]?.let { pi ->
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(null, 0, null, null, null, null, opts.toBundle())
            } else pi.send()
            true
        }.getOrDefault(false)
    } ?: false
}

/** The notification settings as the listener reads them (the launcher writes them here whenever they change). */
object NotificationPrefs {
    private const val FILE = "cahangir_notifications"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun save(context: Context, cfg: NotificationsConfig) {
        if (cfg == known) return
        known = cfg
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("config", json.encodeToString(NotificationsConfig.serializer(), cfg)).apply()
    }

    /** Read once; every notification asks for it. */
    @Volatile private var known: NotificationsConfig? = null

    fun config(context: Context): NotificationsConfig = known ?: read(context).also { known = it }

    private fun read(context: Context): NotificationsConfig = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("config", null)
        ?.let { runCatching { json.decodeFromString(NotificationsConfig.serializer(), it) }.getOrNull() } ?: NotificationsConfig()

    // Held notifications, on this phone only, until they are delivered.
    @Synchronized fun held(context: Context): List<NotificationRules.Held> =
        NotificationRules.decode(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("held", null))

    @Synchronized fun hold(context: Context, h: NotificationRules.Held) {
        val next = NotificationRules.add(held(context), h)
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("held", NotificationRules.encode(next)).apply()
    }

    @Synchronized fun take(context: Context): List<NotificationRules.Held> {
        val list = held(context)
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove("held").apply()
        return list
    }
}

/**
 * Cahangir's notification listener. It runs only after the user turns on Notification access for Cahangir in
 * Android's settings. It reads what notifications say for dots and previews, and holds those of the apps the user
 * chose for batching until the next delivery time. Android has already played their sound by then: for quiet
 * batching the user sets those apps to Silent, and the batch itself arrives with sound.
 */
class NotificationsService : NotificationListenerService() {
    override fun onListenerConnected() {
        NotificationHub.setConnected(true)
        com.cahangir.launcher.data.guard.GuardStore.of(this).deliverHeldIfOver()
        refresh()
        BatchDelivery.schedule(this)
    }

    override fun onListenerDisconnected() = NotificationHub.setConnected(false)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        UseLog.add(UseLog.What.NOTES)
        val n = sbn.notification
        val cfg = NotificationPrefs.config(this)
        val fgs = (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        if (focusHides(sbn, fgs)) { NotificationHub.removed(sbn.key); return }
        if (NotificationRules.shouldHold(cfg, sbn.packageName, packageName, n.category, sbn.isOngoing, fgs)) {
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) == 0) {
                val note = NotificationHub.noteOf(sbn)
                NotificationHub.remember(sbn.key, n.contentIntent)
                NotificationPrefs.hold(this, NotificationRules.Held(sbn.packageName, note.title, note.text, sbn.postTime, sbn.key))
            }
            runCatching { cancelNotification(sbn.key) }
            BatchDelivery.schedule(this)
            NotificationHub.removed(sbn.key)
            return
        }
        NotificationHub.posted(sbn, packageName)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) = NotificationHub.removed(sbn.key)

    /**
     * During a locked Focus session: notifications of distracting apps are taken off the screen and kept for the end
     * of the session, except chats the user chose (they stay, even though their app is blocked). Group summaries are
     * left alone (removing one would remove an allowed chat inside it). Android has already played the first sound.
     */
    private fun focusHides(sbn: StatusBarNotification, fgs: Boolean): Boolean {
        val guard = com.cahangir.launcher.data.guard.GuardStore.of(this)
        val now = System.currentTimeMillis()
        val focus = guard.focus.value
        if (!focus.isLocked(now) || sbn.packageName !in focus.distractingPackages) return false
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false
        val e = n.extras
        val conversation = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val shortcutId = if (Build.VERSION.SDK_INT >= 26) n.shortcutId else null
        val chatName = conversation ?: title
        if (!chatName.isNullOrBlank() && n.visibility != Notification.VISIBILITY_SECRET) {
            guard.sawChat(com.cahangir.launcher.core.guard.GuardRules.AllowedChat(sbn.packageName, shortcutId.orEmpty(), chatName))
        }
        val settings = guard.settings.value
        val allowed = com.cahangir.launcher.core.guard.GuardRules.isAllowedChat(settings.allowedChats, sbn.packageName, shortcutId, conversation, title)
        if (!com.cahangir.launcher.core.guard.GuardRules.shouldHideDuringFocus(settings, focus, now, sbn.packageName, packageName, n.category,
                sbn.isOngoing, fgs, allowed)) return false
        val note = NotificationHub.noteOf(sbn)
        NotificationHub.remember(sbn.key, n.contentIntent)
        guard.hold(NotificationRules.Held(sbn.packageName, note.title, note.text, sbn.postTime, sbn.key))
        runCatching { cancelNotification(sbn.key) }
        return true
    }

    private fun refresh() {
        runCatching { NotificationHub.replaceAll(activeNotifications ?: emptyArray(), packageName) }
    }
}

/** Delivers held notifications together at the chosen times. */
object BatchDelivery {
    private const val CHANNEL = "batched"
    private const val GROUP = "cahangir_batch"
    private const val SUMMARY_ID = 72_000

    /** Sets the next delivery alarm (inexact: Android may shift it by a few minutes to save battery). */
    fun schedule(context: Context) {
        val cfg = NotificationPrefs.config(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(context, 0, Intent(context, BatchDeliveryReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (!cfg.batching) {
            am.cancel(pi)
            // Batching turned off: nothing may stay held.
            if (NotificationPrefs.held(context).isNotEmpty()) deliver(context)
            return
        }
        val at = NotificationRules.nextDelivery(cfg.deliveryTimes, System.currentTimeMillis(), java.time.ZoneId.systemDefault())
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Posts one notification per app (newest lines inside) under a summary. False if Android blocks notifications. */
    fun deliver(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return deliver(context, NotificationPrefs.take(context))
    }

    /** Delivers [held] (a batch, or what a locked Focus session hid) the same way. */
    fun deliver(context: Context, held: List<NotificationRules.Held>): Boolean {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        if (held.isEmpty()) return true
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.notif_batch_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val pm = context.packageManager
        val groups = NotificationRules.group(held)
        groups.forEachIndexed { i, g ->
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(g.pkg, 0)).toString() }.getOrDefault(g.pkg)
            val newest = g.latest.first()
            val open = NotificationHub.openIntent(newest.key) ?: pm.getLaunchIntentForPackage(g.pkg)?.let {
                PendingIntent.getActivity(context, 1000 + i, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val style = NotificationCompat.InboxStyle()
            g.latest.forEach { h -> style.addLine(listOf(h.title, h.text).filter { it.isNotBlank() }.joinToString(": ")) }
            if (g.count > g.latest.size) style.setSummaryText(context.getString(R.string.notif_batch_more, g.count - g.latest.size))
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notif_batch_app_title, label, g.count))
                .setContentText(listOf(newest.title, newest.text).filter { it.isNotBlank() }.joinToString(": "))
                .setStyle(style)
                .setWhen(newest.postedAt)
                .setGroup(GROUP)
                .setAutoCancel(true)
                .apply { if (open != null) setContentIntent(open) }
                .build()
            runCatching { nm.notify(SUMMARY_ID + 1 + (g.pkg.hashCode() and 0xFFF), n) }
        }
        val summary = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_batch_summary, held.size))
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(SUMMARY_ID, summary) }
        return true
    }
}

internal fun NotificationHub.openIntent(key: String): PendingIntent? = if (key.isBlank()) null else intentFor(key)

/** Fires at a delivery time: deliver, then set the next one. */
class BatchDeliveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BatchDelivery.deliver(context)
        BatchDelivery.schedule(context)
    }
}
