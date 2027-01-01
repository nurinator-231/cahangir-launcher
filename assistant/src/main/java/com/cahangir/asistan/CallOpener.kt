package com.cahangir.asistan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.CallRedirectionService
import android.telecom.PhoneAccountHandle
import com.cahangir.asistan.core.Motion

/**
 * Android asks here before each call the user places. The call to 22426447 is stopped before it reaches the network and the
 * assistant opens instead; every other call goes on untouched, at once. Nothing is read, kept or sent.
 */
class CallOpener : CallRedirectionService() {
    override fun onPlaceCall(handle: Uri, account: PhoneAccountHandle, interactive: Boolean) {
        if (handle.schemeSpecificPart.orEmpty().filter { it.isDigit() } != Motion.NUMBER) { placeCallUnmodified(); return }
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val asked = SystemClock.elapsedRealtime()
        try { startActivity(open) } catch (_: Exception) {}
        cancelCall()
        // Should this phone not let a service open a screen, a note opens it with one tap.
        val app = applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            if (MainActivity.seenAt >= asked) return@postDelayed
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("open", "Açılış", NotificationManager.IMPORTANCE_HIGH))
            nm.notify(1, Notification.Builder(app, "open").setSmallIcon(R.drawable.mark_mono).setContentTitle("Cahangir").setContentText("Açmaq üçün toxun")
                .setAutoCancel(true).setTimeoutAfter(20_000).setContentIntent(PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_IMMUTABLE)).build())
        }, 1200)
    }
}
