package com.cahangir.asistan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import com.cahangir.asistan.core.When
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Our own notifications: reminders, messages that wait for a touch, an answer that was waited for. */
object Notice {
    fun time(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun said(ms: Long) = When.say(time(ms), LocalDateTime.now())

    private fun post(c: Context, id: Int, title: String, text: String, tap: PendingIntent?, loud: Boolean = true, more: Notification.Builder.() -> Unit = {}) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val channel = if (loud) "later" else "done"
        // Counted as an alarm, because it was asked for at this minute: it sounds also in study mode.
        if (loud) nm.createNotificationChannel(NotificationChannel(channel, "Xatırlatma və gözlənən mesajlar", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }) else nm.createNotificationChannel(NotificationChannel(channel, "Görülmüş işlər", NotificationManager.IMPORTANCE_LOW))
        nm.notify(id, Notification.Builder(c, channel).setSmallIcon(R.drawable.mark_mono).setColor(StageView.ORANGE).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
            // Each in a group of its own: Android would otherwise fold two of them into one, and a touch would only open the app.
            .setGroup("n$id").setContentIntent(tap ?: open(c, id, null))
            .setCategory(if (loud) Notification.CATEGORY_REMINDER else Notification.CATEGORY_STATUS).setVisibility(Notification.VISIBILITY_PRIVATE).apply(more).build())
    }

    private fun open(c: Context, id: Int, action: String?, more: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN).setData(Uri.parse("notice:$id")).putExtra("key", Memory(c).key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(more), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun id(p: Plan) = 1000 + p.id

    fun remind(c: Context, p: Plan, late: Boolean) = post(c, id(p), p.text, if (late) "${said(p.at)} üçün idi, telefon sönülü olub." else "Dediyin vaxtdır.", null) {
        addAction(Notification.Action.Builder(null, "10 dəqiqə sonra", open(c, id(p) + 500_000, AGAIN) { putExtra("text", p.text); putExtra("id", id(p)) }).build())
    }

    /** One touch opens the message ready in WhatsApp (and sends it, where the user has turned that on). */
    fun toSend(c: Context, p: Plan, late: Boolean) = post(c, id(p), if (late) "${p.who}: göndərilmədi" else "${p.who} üçün mesajın vaxtıdır",
        "“${p.text}”\n" + if (late) "${said(p.at)} üçün idi, telefon sönülü olub. Yenə də göndərmək üçün toxun." else "Göndərmək üçün toxun.",
        open(c, id(p), SEND) { putExtra("who", p.who); putExtra("number", p.number); putExtra("text", p.text); putExtra("id", id(p)) }) { addExtras(android.os.Bundle().apply { putBoolean("due", true) }) }

    /** Messages whose minute has come and that still wait for a touch. Android may fold notifications together, and then a touch only opens the app. */
    fun due(c: Context): List<Pair<String, PendingIntent>> = try {
        c.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.notification.extras.getBoolean("due") }.sortedBy { it.postTime }
            .mapNotNull { n -> n.notification.contentIntent?.let { (n.notification.extras.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString() to it } }
    } catch (_: Exception) { emptyList() }

    fun sent(c: Context, p: Plan) = post(c, id(p), "${p.who}: göndərildi", "“${p.text}”", null, loud = false)
    fun studyOver(c: Context, names: String) = post(c, 2, "Dərs bitdi", names.ifEmpty { "Heç kim yazmayıb." }.trimEnd('.') + if (names.isEmpty()) "." else ". Oxumaq üçün toxun.", open(c, 2, MISSED))
    fun wrote(c: Context, p: Plan, text: String) = post(c, id(p), "${p.who} yazdı", text, open(c, id(p), READ) { putExtra("who", p.who) })
    fun stillWaiting(c: Context, p: Plan) = post(c, id(p), "${p.who} hələ yazmayıb", "Gözləməyi dayandırdım. Özün yazmaq istəsən, toxun.", open(c, id(p), WRITE) { putExtra("who", p.who) })

    const val SEND = "send"; const val AGAIN = "again"; const val MISSED = "missed"; const val READ = "read"; const val WRITE = "write"
}
