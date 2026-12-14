package com.cahangir.launcher.wake

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens for "Hey / Ay / Ae Cahangir" while voice wake is on. A foreground service of type microphone: Android
 * shows its notification and the green microphone dot the whole time, so listening is never hidden.
 *
 * Everything stays on the phone. Nothing is recorded or sent; only after the wake phrase does the usual voice panel
 * open, and that panel's speech recognition is the phone's own (Google), as before.
 *
 * Android 14+ only lets a microphone service start while the app is in front, so [MainActivity] starts it when the
 * launcher is shown. If Android stops it later, it starts again the next time the home screen appears.
 */
class WakeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var worker: HandlerThread
    private lateinit var workerHandler: Handler
    @Volatile private var engine: WakeEngine? = null
    @Volatile private var matcher: WakeMatcher? = null
    private var mic: MicCapture? = null
    @Volatile private var pausedAfterWake = false
    private val resumeAfterWake = Runnable { pausedAfterWake = false; applyMic() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        worker = HandlerThread("cahangir-wake").also { it.start() }
        workerHandler = Handler(worker.looper)
        scope.launch { WakeBus.holdMic.collect { held -> if (!held && pausedAfterWake) { main.removeCallbacks(resumeAfterWake); main.postDelayed(resumeAfterWake, 800) }; applyMic() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            WakeStore(this).enabled = false
            shutdown()
            return START_NOT_STICKY
        }
        val store = WakeStore(this)
        val profile = store.profile()
        if (!store.enabled || profile == null || !hasMicPermission(this)) { shutdown(); return START_NOT_STICKY }
        try {
            startForeground(NOTIFICATION_ID, listeningNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Started while the app was in the background (Android 14+ refuses this for the microphone).
            Log.w(TAG, "Could not start listening now", e)
            shutdown()
            return START_NOT_STICKY
        }
        if (engine == null || profile != currentProfile) {
            currentProfile = profile
            workerHandler.post {
                engine?.close()
                engine = runCatching { WakeEngine(applicationContext, store.speakerModel.takeIf { store.speakerModelReady() }) }
                    .onFailure { Log.e(TAG, "Wake engine failed", it) }.getOrNull()
                matcher = WakeMatcher(profile)
                main.post { applyMic() }
            }
        } else {
            applyMic()
        }
        return START_NOT_STICKY
    }

    private var currentProfile: WakeProfile? = null

    /** Opens or releases the microphone so it is free whenever the voice panel or voice setup needs it. */
    private fun applyMic() {
        val shouldListen = engine != null && !pausedAfterWake && !WakeBus.holdMic.value
        val running = mic?.isRunning == true
        if (shouldListen && !running) {
            val m = MicCapture { chunk -> workerHandler.post { onChunk(chunk) } }
            mic = m
            WakeBus.state(if (m.start()) WakeState.LISTENING else WakeState.NO_MICROPHONE)
        } else if (!shouldListen && running) {
            mic?.stop()
            mic = null
            WakeBus.state(WakeState.PAUSED)
        } else if (!shouldListen) {
            WakeBus.state(WakeState.PAUSED)
        }
    }

    /** On the worker thread. */
    private fun onChunk(chunk: FloatArray) {
        val e = engine ?: return
        val m = matcher ?: return
        if (pausedAfterWake) return
        for (heard in e.accept(chunk)) {
            if (heard.seconds < WakeCalibration.MIN_SECONDS) continue
            val phrase = m.match(heard.features)
            if (!phrase.accepted) continue
            val voice = heard.embedding?.let { m.voiceSimilarity(it) } ?: 1f
            if (!m.voiceAccepted(voice)) { Log.d(TAG, "Wake phrase heard, but not your voice (%.2f)".format(voice)); continue }
            e.reset()
            main.post { onWake() }
            return
        }
    }

    private fun onWake() {
        pausedAfterWake = true
        mic?.stop(); mic = null
        WakeBus.state(WakeState.PAUSED)
        // Listen again once the panel closes (holdMic goes false), or after a while if no panel ever opened.
        main.removeCallbacks(resumeAfterWake)
        main.postDelayed(resumeAfterWake, RESUME_WITHOUT_PANEL_MS)
        if (WakeBus.isLauncherVisible) {
            WakeBus.woke()
            return
        }
        val open = Intent(this, MainActivity::class.java).setAction(ACTION_WAKE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // Android may refuse to bring an app forward on its own; the notification below then lets you tap in,
        // and over the lock screen it opens the launcher by itself.
        runCatching { startActivity(open) }
        postWakeNotification(open)
    }

    private fun shutdown() {
        main.removeCallbacks(resumeAfterWake)
        mic?.stop(); mic = null
        WakeBus.state(WakeState.OFF)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mic?.stop(); mic = null
        main.removeCallbacks(resumeAfterWake)
        scope.cancel()
        val e = engine
        engine = null
        workerHandler.post { e?.close() }
        worker.quitSafely()
        WakeBus.state(WakeState.OFF)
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
        const val ACTION_WAKE = "com.cahangir.launcher.action.WAKE"
        private const val ACTION_TURN_OFF = "com.cahangir.launcher.action.WAKE_OFF"
        private const val CHANNEL_LISTEN = "wake_listening"
        private const val CHANNEL_WAKE = "wake_heard"
        private const val NOTIFICATION_ID = 4101
        const val WAKE_NOTIFICATION_ID = 4102
        private const val RESUME_WITHOUT_PANEL_MS = 30_000L

        fun hasMicPermission(context: Context) =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        /** Starts listening if it is on. Call while the launcher is in front (Android 14+ rule for the microphone). */
        fun startIfEnabled(context: Context) {
            val store = WakeStore(context)
            if (!store.enabled || !hasMicPermission(context)) return
            runCatching { context.startForegroundService(Intent(context, WakeService::class.java)) }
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
