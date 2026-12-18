package com.cahangir.launcher.wake

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * [WakeMode.BACKGROUND]: listens for "Hey / Ay / Ae Cahangir" outside the
 * launcher. A foreground service of type microphone, so Android shows its notification and the green microphone dot
 * the whole time it runs.
 *
 * To spare the battery it listens only while the screen is on, and it leaves the microphone to any launcher panel that
 * needs it. The listening itself is [WakeListener], the same as on the home screen.
 *
 * Android 14+ only lets a microphone service start while the app is in front, so [startIfEnabled] is called when the
 * launcher is shown.
 */
class WakeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private var listener: WakeListener? = null
    private var pausedAfterWake = false
    private var screenOn = true
    private val resumeAfterWake = Runnable { pausedAfterWake = false; applyMic() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action != Intent.ACTION_SCREEN_OFF
            applyMic()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) })
        scope.launch { WakeBus.holdMic.collect { held -> if (!held && pausedAfterWake) { main.removeCallbacks(resumeAfterWake); main.postDelayed(resumeAfterWake, 800) }; applyMic() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            WakeStore(this).enabled = false
            shutdown()
            return START_NOT_STICKY
        }
        val store = WakeStore(this)
        if (store.mode != WakeMode.BACKGROUND || !store.enabled || store.profile() == null || !hasMicPermission(this)) {
            shutdown()
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, listeningNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Started while the app was in the background (Android 14+ refuses this for the microphone).
            Log.w(TAG, "Could not start listening now", e)
            shutdown()
            return START_NOT_STICKY
        }
        // Restart the listener only when a setting changed (a new sensitivity or a voice taught again). A plain return
        // to the home screen (MainActivity.onResume) does not come here while the service runs, so opening and closing
        // apps never restarts the microphone.
        if (intent?.getBooleanExtra(EXTRA_RELOAD, false) == true) listener?.stop()
        if (listener == null) listener = WakeListener(this) { onWake() }
        applyMic()
        return START_NOT_STICKY
    }

    /** Opens or releases the microphone: off while the screen is off, a panel uses it, or just after a wake. */
    private fun applyMic() {
        val l = listener ?: return
        val shouldListen = screenOn && !pausedAfterWake && !WakeBus.holdMic.value
        if (shouldListen && !l.isListening) l.start()
        else if (!shouldListen && l.isListening) l.stop()
        else if (!shouldListen) WakeBus.state(WakeState.PAUSED)
    }

    private fun onWake() {
        pausedAfterWake = true
        // Listen again once the panel closes (holdMic goes false), or after a while if no panel ever opened.
        main.removeCallbacks(resumeAfterWake)
        main.postDelayed(resumeAfterWake, RESUME_WITHOUT_PANEL_MS)
        if (WakeBus.isLauncherVisible) {
            WakeBus.woke()
            return
        }
        val open = Intent(this, MainActivity::class.java).setAction(ACTION_WAKE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // Android lets an app come forward on its own only if you allowed it to appear on top (setup page); otherwise
        // the notification below lets you tap in, and over the lock screen it opens the launcher by itself.
        runCatching { startActivity(open) }
        postWakeNotification(open)
    }

    private fun shutdown() {
        main.removeCallbacks(resumeAfterWake)
        listener?.close(); listener = null
        WakeBus.state(WakeState.OFF)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacks(resumeAfterWake)
        runCatching { unregisterReceiver(screen) }
        scope.cancel()
        listener?.close(); listener = null
        super.onDestroy()
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_LISTEN) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_LISTEN, getString(R.string.wake_channel_listening), NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            })
        }
        if (nm.getNotificationChannel(CHANNEL_WAKE) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_WAKE, getString(R.string.wake_channel_woke), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            })
        }
    }

    private fun listeningNotification(): Notification {
        channels()
        val home = PendingIntent.getActivity(this, 31, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val off = PendingIntent.getService(this, 32, Intent(this, WakeService::class.java).setAction(ACTION_TURN_OFF),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_LISTEN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.wake_listening_title))
            .setContentText(getString(R.string.wake_listening_text))
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(home)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.wake_turn_off), off).build())
            .build()
    }

    private fun postWakeNotification(open: Intent) {
        channels()
        val pi = PendingIntent.getActivity(this, 33, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL_WAKE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.wake_heard_title))
            .setContentText(getString(R.string.wake_heard_text))
            .setCategory(Notification.CATEGORY_CALL)
            .setAutoCancel(true)
            .setTimeoutAfter(RESUME_WITHOUT_PANEL_MS)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(WAKE_NOTIFICATION_ID, n) }
    }

    companion object {
        private const val TAG = "CahangirWake"
        /** Set by the setup page: a setting changed, so the running listener restarts with it. */
        private const val EXTRA_RELOAD = "com.cahangir.launcher.extra.WAKE_RELOAD"
        /** True from onCreate to onDestroy (same process as the launcher). */
        @Volatile private var running = false
        const val ACTION_WAKE = "com.cahangir.launcher.action.WAKE"
        private const val ACTION_TURN_OFF = "com.cahangir.launcher.action.WAKE_OFF"
        private const val CHANNEL_LISTEN = "wake_listening"
        private const val CHANNEL_WAKE = "wake_heard"
        private const val NOTIFICATION_ID = 4101
        const val WAKE_NOTIFICATION_ID = 4102
        private const val RESUME_WITHOUT_PANEL_MS = 30_000L

        fun hasMicPermission(context: Context) =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        /**
         * Starts background listening if it is on and [WakeMode.BACKGROUND] is chosen; otherwise makes sure the
         * service is not running (an earlier version always used it). Call while the launcher is in front: Android
         * 14+ only lets a microphone service start then.
         */
        fun startIfEnabled(context: Context, reload: Boolean = false) {
            val store = WakeStore(context)
            if (store.mode != WakeMode.BACKGROUND) { if (running) stop(context); return }
            if (!store.enabled || !hasMicPermission(context)) return
            // Already listening and nothing changed (the launcher just came back to front): leave it alone.
            if (running && !reload) return
            runCatching { context.startForegroundService(Intent(context, WakeService::class.java).putExtra(EXTRA_RELOAD, reload)) }
                .onFailure { Log.w(TAG, "Could not start listening", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeService::class.java))
        }

        fun dismissWakeNotification(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(WAKE_NOTIFICATION_ID)
        }
    }
}
