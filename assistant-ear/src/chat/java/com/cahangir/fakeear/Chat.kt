package com.cahangir.fakeear

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** A pretend chat: shows who and what, and writes to the log what would have been sent. Sends nothing anywhere. */
class Chat : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); show(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); show(i) }
    private fun show(i: Intent) {
        val number = i.data?.getQueryParameter("phone").orEmpty(); val text = i.data?.getQueryParameter("text").orEmpty()
        val wrong = Runtime.getRuntime().exec(arrayOf("getprop", "debug.chat")).inputStream.bufferedReader().readText().trim() == "wrong"
        val name = if (wrong) "Basqa Adam" else mapOf("994501112233" to "Mamam", "994502223344" to "Camal Usta", "994505556677" to "Zaur")[number] ?: number
        Log.i("FakeChat", "$packageName opened $name: $text" + (i.getStringExtra(Intent.EXTRA_TEXT)?.let { "shared: $it" } ?: ""))
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(40, 200, 40, 40)
            addView(TextView(context).apply { id = R.id.conversation_contact_name; this.text = name; textSize = 24f })
            val entry = EditText(context).apply { id = R.id.entry; setText(text) }; addView(entry)
            addView(Button(context).apply { id = R.id.send; this.text = "Send"; setOnClickListener { Log.i("FakeChat", "SENT to $name: ${entry.text}"); entry.setText("") } })
        })
    }
}

/** am broadcast -n com.whatsapp/com.cahangir.fakeear.Post --es who Mamam --es text "haradasan" [--es group 636s] */
class Post : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val who = i.getStringExtra("who") ?: return; val group = i.getStringExtra("group"); val chat = group ?: who
        val nm = c.getSystemService(NotificationManager::class.java)
        RemoteInput.getResultsFromIntent(i)?.getCharSequence("answer")?.let { Log.i("FakeChat", "${c.packageName} REPLY to $chat: $it"); nm.cancel(chat.hashCode()); all.remove(chat); return }
        val list = all.getOrPut(chat) { ArrayList() }
        list += Notification.MessagingStyle.Message(i.getStringExtra("text").orEmpty(), System.currentTimeMillis(), Person.Builder().setName(who).build())
        nm.createNotificationChannel(NotificationChannel("m", "Messages", NotificationManager.IMPORTANCE_HIGH))
        val answer = PendingIntent.getBroadcast(c, chat.hashCode(), Intent(c, Post::class.java).putExtra("who", who).apply { if (group != null) putExtra("group", group) }, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(chat.hashCode(), Notification.Builder(c, "m").setSmallIcon(android.R.drawable.ic_dialog_email).setCategory(Notification.CATEGORY_MESSAGE)
            .setStyle(Notification.MessagingStyle(Person.Builder().setName("Men").build()).also { s -> list.forEach(s::addMessage); if (group != null) { s.conversationTitle = group; s.isGroupConversation = true } })
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, Chat::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "Reply", answer).addRemoteInput(RemoteInput.Builder("answer").build()).build()).build())
        Log.i("FakeChat", "posted $chat")
    }
    companion object { private val all = HashMap<String, ArrayList<Notification.MessagingStyle.Message>>() }
}
