package com.cahangir.asistan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.cahangir.asistan.core.Az
import com.cahangir.asistan.core.Inbox

/** Android calls this at the minute of a plan, and after a restart, an update or a changed clock. */
class Bell : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == RING) { val p = Plans.take(c, i.data?.schemeSpecificPart?.toIntOrNull() ?: return) ?: return; fire(c, p); return }
        Sender.off(c)
        if (i.action == OFF) return
        val now = System.currentTimeMillis()
        for (p in Plans.all(c)) if (p.at > now) Plans.ring(c, p) else Plans.take(c, p.id)?.let { fire(c, it) }
        if (Plans.waiting(c).isNotEmpty()) InboxReader.keep(c)
    }

    private fun fire(c: Context, p: Plan) {
        // The phone was off: a message is not sent late without asking.
        val late = System.currentTimeMillis() - p.at > 3 * 60_000
        when (p.kind) {
            Plan.Kind.REMIND -> { Notice.remind(c, p, late)
                if (p.every.isNotEmpty()) Plans.add(c, p.kind, Notice.ms(com.cahangir.asistan.core.Skills.next(Notice.time(p.at), p.every, java.time.LocalDateTime.now())), text = p.text, every = p.every) }
            Plan.Kind.MESSAGE -> if (p.mark.isNotEmpty()) {} else if (late) Notice.toSend(c, p, true) else send(c, p)
            Plan.Kind.NIGHT -> Quiet.end(c)
            Plan.Kind.STUDY -> { Quiet.end(c); who(c) { names -> Notice.studyOver(c, names) } }
            Plan.Kind.WAIT -> { Notice.stillWaiting(c, p); InboxReader.loosen(c) }
        }
    }

    /** Without opening anything when [Plan.who] has a WhatsApp notification waiting, otherwise a notification that opens it ready. */
    private fun send(c: Context, p: Plan) = read(c) {
        // Telegram has had it since it was planned, and sends it itself.
        if (p.mark.isNotEmpty()) return@read
        val to = p.way.ifEmpty { Inbox.WHATSAPP }
        val talk = Inbox.talks(InboxReader.notes()).firstOrNull { !it.group && it.app == to && Az.fold(it.name) == Az.fold(p.who) }
        if (talk != null && InboxReader.reply(c, talk.last.key, p.text)) { Notice.sent(c, p); return@read }
        // Where the user has turned it on, and the phone is open in their hand, WhatsApp opens and the message goes. Never through the lock.
        val app = Phone(c).whatsApp; val digits = com.cahangir.asistan.core.People.whatsApp(p.number); val s = Sender(c)
        val inHand = c.getSystemService(android.os.PowerManager::class.java).isInteractive && !c.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (to == Inbox.WHATSAPP && s.on && inHand && app != null && digits != null) s.expect(app, p.who, digits, p.text, Phone(c).chat(app, digits, p.text)) { Notice.toSend(c, p, false) }
        else Notice.toSend(c, p, false)
    }

    private fun who(c: Context, then: (String) -> Unit) = read(c) { Inbox.talks(InboxReader.notes()).let { then(if (it.isEmpty()) "" else Inbox.names(it)) } }

    /** Connects the reader for a moment. [then] runs once, also when it can't be connected. */
    private fun read(c: Context, then: () -> Unit) {
        val hold = goAsync(); val main = Handler(Looper.getMainLooper()); var over = false
        fun end() { if (over) return; over = true; try { then() } finally { InboxReader.closeQuietly(); hold.finish() } }
        if (!InboxReader.allowed(c)) { end(); return }
        InboxReader.open(c) { end() }
        main.postDelayed({ end() }, 5000)
    }

    companion object { const val RING = "com.cahangir.asistan.RING"; const val OFF = "com.cahangir.asistan.OFF" }
}
