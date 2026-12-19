package com.cahangir.launcher.data.cahangir

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.R
import com.cahangir.launcher.assistant.AzSpeech
import java.util.Locale

/**
 * The lesson-start reminder: one quiet notification and, when the phone's sound is on, one short spoken sentence
 * ("Riyazi analiz dərsi başlayır, otaq 2-504") with the phone's own text-to-speech. Never an alarm (alarms are for
 * tasks, as asked). With the phone on Vibrate or Silent it only buzzes once (Vibrate) or stays silent, so it never
 * speaks up in class. The engine is started for the sentence and shut down right after it.
 */
object LessonVoice {
    private const val TAG = "CahangirLessonVoice"
    private const val CHANNEL = "lesson_start"
    @Volatile private var tts: TextToSpeech? = null

    fun announce(context: Context, key: String, title: String, place: String) {
        val app = context.applicationContext
        val sentence = if (place.isNotBlank()) app.getString(R.string.lesson_voice_spoken_room, title, place.removePrefix("otaq ").trim())
            else app.getString(R.string.lesson_voice_spoken, title)
        notifyQuietly(app, key, sentence)
        val audio = app.getSystemService(AudioManager::class.java)
        when (audio?.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> speak(app, sentence)
            AudioManager.RINGER_MODE_VIBRATE -> runCatching {
                app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            else -> Unit
        }
    }

    private fun notifyQuietly(context: Context, key: String, text: String) {
        if (!ReminderAlarms.notificationsAllowed(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.lesson_voice_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(context, 5, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.lesson_voice_title))
            .setContentText(text)
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(30 * 60_000L)
            .build()
        runCatching { nm.notify(key.hashCode(), n) }
    }

    private fun speak(context: Context, sentence: String) {
        tts?.shutdown()
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            val t = engine ?: return@TextToSpeech
            if (status != TextToSpeech.SUCCESS) { t.shutdown(); if (tts === t) tts = null; return@TextToSpeech }
            val az = Locale.forLanguageTag("az-AZ")
            val tr = Locale.forLanguageTag("tr-TR")
            var text = sentence
            if (t.isLanguageAvailable(az) >= TextToSpeech.LANG_AVAILABLE) t.language = az
            else if (t.isLanguageAvailable(tr) >= TextToSpeech.LANG_AVAILABLE) { t.language = tr; text = AzSpeech.forTurkishVoice(sentence) }
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = finish(t)
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = finish(t)
            })
            if (t.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "lesson") != TextToSpeech.SUCCESS) finish(t)
        }
        tts = engine
    }

    private fun finish(t: TextToSpeech) {
        runCatching { t.shutdown() }.onFailure { Log.w(TAG, "TTS shutdown failed", it) }
        if (tts === t) tts = null
    }
}
