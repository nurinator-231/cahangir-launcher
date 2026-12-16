package com.cahangir.launcher.data.cahangir

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.RingQueue
import com.cahangir.launcher.core.cahangir.Ringing
import com.cahangir.launcher.feature.alarm.AlarmActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What an alarm sounds like. Today: the chosen alarm tone, looping. Later (Part 16.5): Cahangir
 * speaking an Azerbaijani briefing via TTS, possibly followed by the tone. The service does not care.
 */
interface AlarmSound {
    fun start()
    fun stop()
}

/** Loops an alarm tone on the ALARM stream (alarm volume, plays in silent mode like a clock app) and vibrates. */
class ToneAlarmSound(private val context: Context, private val soundUri: String?, private val vibrate: Boolean) : AlarmSound {
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    override fun start() {
        if (player != null) return
        val am = context.getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build().also { am.requestAudioFocus(it) }
        val candidates = listOfNotNull(
            soundUri?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        for (uri in candidates) {
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(attrs)
                p.setDataSource(context, uri)
                p.isLooping = true
                p.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                p.prepare()
                p.start()
                player = p
                break
            } catch (e: Exception) {
                Log.w(TAG, "Alarm sound unavailable, trying the next one")
                p.release()
            }
        }
        if (vibrate) {
            val v = context.getSystemService(VibratorManager::class.java).defaultVibrator
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0)
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)) else @Suppress("DEPRECATION") v.vibrate(effect, attrs)
        }
    }

    override fun stop() {
        player?.runCatching { stop(); release() }
        player = null
        context.getSystemService(VibratorManager::class.java).defaultVibrator.cancel()
        focus?.let { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
    }

    private companion object { const val TAG = "CahangirAlarm" }
}

/**
 * Rings due alarm-style reminders until the user stops them (Part 16). A foreground service of type
 * mediaPlayback: dismissing its notification does not stop the sound; Stop, Snooze or Done do.
 * The queue is persisted (AlarmPrefs), so the service resumes ringing if Android restarts it (START_STICKY).
 */
class AlarmService : Service() {
    private val prefs by lazy { AlarmPrefs.get(this) }
    private var sound: AlarmSound? = null
    private val main = Handler(Looper.getMainLooper())
    private val autoSilence = Runnable { silenceAll() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(EXTRA_ID)
        when (intent?.action) {
            ACTION_RING -> update(prefs.ringing().add(Ringing(id ?: return stopIfIdle(), intent.getStringExtra(EXTRA_TEXT).orEmpty(), System.currentTimeMillis())))
            ACTION_STOP -> update(prefs.ringing().remove(id ?: prefs.ringing().current?.id ?: ""))
            ACTION_SNOOZE -> {
                val target = id ?: prefs.ringing().current?.id
                val minutes = intent.getIntExtra(EXTRA_MINUTES, prefs.settings.value.snoozeMinutes)
                if (target != null && ItemAlerts.isAlertKey(target)) {
                    val text = prefs.ringing().items.firstOrNull { it.id == target }?.text
                    alertJob { ItemAlarms.snooze(this, target, minutes, text) }
                } else if (target != null && target != TEST_ID) repoJob { repo -> repo.snoozeReminder(target, minutes) }
                update(prefs.ringing().remove(target ?: ""))
            }
            ACTION_DONE -> {
                val target = id ?: prefs.ringing().current?.id
                if (target != null && ItemAlerts.isAlertKey(target)) alertJob { ItemAlarms.done(this, target) }
                else if (target != null && target != TEST_ID) repoJob { repo -> repo.completeReminder(target) }
                update(prefs.ringing().remove(target ?: ""))
            }
            ACTION_RETAIN -> update(prefs.ringing().retain(intent.getStringArrayExtra(EXTRA_ACTIVE)?.toSet().orEmpty()))
            else -> update(prefs.ringing()) // null intent: restarted by the system after process death
        }
        return START_STICKY
    }

    private fun stopIfIdle(): Int { update(prefs.ringing()); return START_STICKY }

    private fun update(q: RingQueue) {
        prefs.saveRinging(q)
        _ringing.value = q.items
        val current = q.current
        if (current == null) {
            main.removeCallbacks(autoSilence)
            sound?.stop(); sound = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val notification = buildNotification(this, current, q.items.size)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIFICATION_ID, notification)
        if (sound == null) {
            val s = prefs.settings.value
            sound = ToneAlarmSound(this, s.soundUri, s.vibrate).also { it.start() }
            main.removeCallbacks(autoSilence)
            if (s.autoSilenceMinutes > 0) main.postDelayed(autoSilence, s.autoSilenceMinutes * 60_000L)
        }
    }

    /** Auto-silence (only if the user chose it): stop ringing, leave a "missed" notification for each alarm. */
    private fun silenceAll() {
        val items = prefs.ringing().items
        update(RingQueue())
        items.forEach { ReminderAlarms.postNotification(this, it.id, it.text, missed = true) }
    }

    private fun repoJob(block: suspend (CahangirRepository) -> Unit) {
        val container = (applicationContext as CahangirApplication).container
        container.appScopeForJobs.launch {
            try { block(container.cahangir) } catch (e: Exception) { Log.e("CahangirAlarm", "Alarm action failed", e) }
        }
    }

    /** Calendar-item alerts keep their state in [ItemAlertPrefs]; the work is small but touches the disk. */
    private fun alertJob(block: () -> Unit) {
        val container = (applicationContext as CahangirApplication).container
        container.appScopeForJobs.launch { try { block() } catch (e: Exception) { Log.e("CahangirAlarm", "Alert action failed", e) } }
    }

    override fun onDestroy() {
        main.removeCallbacks(autoSilence)
        sound?.stop(); sound = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "cahangir_alarms"
        private const val NOTIFICATION_ID = 0xCA1A
        const val ACTION_RING = "com.cahangir.launcher.alarm.RING"
        const val ACTION_STOP = "com.cahangir.launcher.alarm.STOP"
        const val ACTION_SNOOZE = "com.cahangir.launcher.alarm.SNOOZE"
        const val ACTION_DONE = "com.cahangir.launcher.alarm.DONE"
        private const val ACTION_RETAIN = "com.cahangir.launcher.alarm.RETAIN"
        const val EXTRA_ID = "id"
        const val EXTRA_TEXT = "text"
        const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_ACTIVE = "active"
        /** "Test alarm" from the settings page: rings like a real alarm, but has no reminder behind it. */
        const val TEST_ID = "cahangir-test-alarm"

        private val _ringing = MutableStateFlow<List<Ringing>>(emptyList())
        /** What is ringing now (the alarm screen observes this). */
        val ringing: StateFlow<List<Ringing>> = _ringing.asStateFlow()

        /**
         * Starts ringing [id]. Returns false when Android does not allow it (a foreground service may only start
         * from the background after an exact alarm): the caller then posts a normal notification instead.
         */
        fun ring(context: Context, id: String, text: String): Boolean = try {
            context.startForegroundService(Intent(context, AlarmService::class.java).setAction(ACTION_RING).putExtra(EXTRA_ID, id).putExtra(EXTRA_TEXT, text))
            true
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= 31 && e is ForegroundServiceStartNotAllowedException) Log.w("CahangirAlarm", "Not allowed to start ringing from the background")
            else Log.e("CahangirAlarm", "Could not start ringing", e)
            false
        }

        fun command(context: Context, action: String, id: String? = null, minutes: Int? = null) {
            if (AlarmPrefs.get(context).ringing().isEmpty) return
            val i = Intent(context, AlarmService::class.java).setAction(action).apply { id?.let { putExtra(EXTRA_ID, it) }; minutes?.let { putExtra(EXTRA_MINUTES, it) } }
            runCatching { context.startService(i) }.onFailure { Log.w("CahangirAlarm", "Alarm command not delivered", it) }
        }

        /** Stops alarms whose reminder is no longer active here (completed, deleted, moved to another device). */
        fun retainActive(context: Context, activeReminders: Set<String>, keepTest: Boolean = true) {
            val q = AlarmPrefs.get(context).ringing()
            // Calendar-item alerts ("alert:…") are not reminders: they ring until the user stops them.
            val alerts = if (keepTest) q.items.map { it.id }.filter(ItemAlerts::isAlertKey) else emptyList()
            val active = (if (keepTest) activeReminders + TEST_ID else activeReminders) + alerts
            if (q.isEmpty || q.items.all { it.id in active }) return
            val i = Intent(context, AlarmService::class.java).setAction(ACTION_RETAIN).putExtra(EXTRA_ACTIVE, active.toTypedArray())
            runCatching { context.startService(i) }.onFailure { AlarmPrefs.get(context).saveRinging(q.retain(active)) }
        }

        fun stopAll(context: Context) {
            val q = AlarmPrefs.get(context).ringing()
            if (!q.isEmpty) retainActive(context, emptySet(), keepTest = false)
        }

        /** After a reboot nothing rings any more: turn alarms that were ringing into missed notifications. */
        fun recoverAfterBoot(context: Context) {
            val prefs = AlarmPrefs.get(context)
            val q = prefs.ringing()
            if (q.isEmpty) return
            prefs.saveRinging(RingQueue())
            q.items.forEach { ReminderAlarms.postNotification(context, it.id, it.text, missed = true) }
        }

        private fun buildNotification(context: Context, r: Ringing, count: Int): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.alarm_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null) // the service plays the alarm itself, on the alarm stream
                    enableVibration(false)
                    description = context.getString(R.string.alarm_channel_description)
                })
            }
            val screen = PendingIntent.getActivity(context, 7, Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            fun action(a: String, req: Int) = PendingIntent.getService(context, req, Intent(context, AlarmService::class.java).setAction(a).putExtra(EXTRA_ID, r.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val snooze = AlarmPrefs.get(context).settings.value.snoozeMinutes
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.alarm_title))
                .setContentText(r.text + if (count > 1) " (+${count - 1})" else "")
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setShowWhen(true).setWhen(r.since)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setFullScreenIntent(screen, true)
                .setContentIntent(screen)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.alarm_stop), action(ACTION_STOP, 11)).build())
                .addAction(Notification.Action.Builder(null, context.getString(R.string.alarm_snooze_n, snooze), action(ACTION_SNOOZE, 12)).build())
                .build()
        }
    }
}
