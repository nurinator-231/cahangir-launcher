package com.cahangir.asistan

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.HapticFeedbackConstants
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Apps
import com.cahangir.asistan.core.Az
import com.cahangir.asistan.core.Brain
import com.cahangir.asistan.core.Command
import com.cahangir.asistan.core.Commands
import com.cahangir.asistan.core.Fact
import com.cahangir.asistan.core.Facts
import com.cahangir.asistan.core.Inbox
import com.cahangir.asistan.core.Motion
import com.cahangir.asistan.core.People
import com.cahangir.asistan.core.Person
import com.cahangir.asistan.core.Phrase
import com.cahangir.asistan.core.Phrases
import com.cahangir.asistan.core.When
import java.time.LocalDateTime

/** Does what a sentence asks for, and shows each step on the one screen of [a]. */
class Doing(private val a: MainActivity) {
    private val ui get() = a.ui
    private val memory get() = a.memory
    private val phone get() = a.phone
    private val minds = lazy { Mind(a) }
    val mind by minds
    private val sender by lazy { Sender(a) }

    /** The conversations that were just told, so that "Camala de ki…" and "cavab yaz ki…" answer there. */
    private var talks = emptyList<Inbox.Talk>()
    private var current: Inbox.Talk? = null
    /** What is left of a sentence that stands for several things. */
    private val queue = ArrayDeque<Command>()
    /** The model chose this command: it gets more time to be stopped. */
    private var guessed = false
    private var said = ""

    fun forget() { talks = emptyList(); current = null; queue.clear(); guessed = false }
    fun closed() { if (minds.isInitialized()) mind.close() }
    fun ended() { if (minds.isInitialized()) mind.end() }

    private val close get() = Button("Bağla") { a.home(false) }

    /** A new picture of the screen. */
    private fun show(title: String, note: String = "", vararg buttons: Button = arrayOf(close), rows: List<Row> = emptyList()) {
        a.fresh(); a.rest(); a.backWorks(true); a.hideKeyboard(); ui.center(); ui.words(true); ui.line(); ui.typed.setText("")
        ui.title.text = title; ui.sub.text = note; ui.buttons(*buttons); ui.rows(rows)
    }

    private fun say(title: String, note: String = "", speak: String = title) { show(title, note); a.speak(speak) }

    /** Something was done. With more to do it goes on; otherwise the assistant leaves by itself. */
    private fun done(title: String, note: String = "", speak: String = title) {
        show(title, note); used()
        val mine = a.turn
        a.speak(speak) {
            if (mine != a.turn) return@speak
            if (queue.isNotEmpty()) a.main.postDelayed({ if (mine == a.turn) act(queue.removeFirst(), false) }, 350)
            else if (talks.isNotEmpty()) stay()
            // Long enough to read what stands there.
            else a.main.postDelayed(a.leave, (900L + 45L * (title.length + note.length)).coerceIn(1800, 7000))
        }
    }

    /** Listens for what comes next while the screen stays as it is. Silence is fine. */
    private fun stay() { if (a.canListen) a.listen(none = { ui.sub.text = ui.sub.text.toString().removeSuffix("Eşitmədim, bir də de.").trim() }) { a.run(it, spoken = true) } }

    private fun used() { if (!memory.used) memory.used = true }

    /** Opens something else; the assistant leaves the screen and ends. */
    private fun go(intent: Intent): Boolean = try { a.startActivity(intent); used(); a.finishAndRemoveTask(); true }
    catch (_: Exception) { say("Açılmadı", "Telefonda buna uyğun app tapılmadı."); false }

    private fun now() = LocalDateTime.now()

    // ---- from a sentence to a command ----

    fun start(text: String, askAgain: Boolean) {
        said = text; guessed = false; queue.clear()
        val own = Phrases.find(text, memory.phrases())
        if (own != null) { queue.addAll(Phrases.order(own.steps.map { Commands.parse(it) })); act(queue.removeFirst(), false); return }
        act(Commands.parse(text), askAgain)
    }

    private fun act(c: Command, askAgain: Boolean) {
        when (c) {
            is Command.Open -> {
                val app = Apps.find(c.app, a.apps.get())
                if (app == null) say("Belə app tapmadım", "“${c.app}” telefonda görünmür.")
                else { ui.title.text = app.second; ui.sub.text = ""; go(app.first) }
            }
            is Command.Call -> if (c.number != null) confirmCall(Person(0, c.number, c.number), c.who) else find(c.who, "Kimə zəng edim?") { p, w -> confirmCall(p, w) }
            is Command.Message -> {
                val t = current
                if (c.who.isEmpty() && t != null && c.at == null) answer(t, c.text)
                else find(c.who, "Kimə yazım?") { p, w -> if (c.text.isEmpty()) askText(p) { message(p, it, c.at, w) } else message(p, c.text, c.at, w) }
            }
            is Command.Reply -> current?.let { answer(it, c.text) } ?: find("", "Kimə yazım?") { p, w -> message(p, c.text, null, w) }
            is Command.Alarm -> clock(phone.alarm(c.hour, c.minute), "Zəngli saat %02d:%02d".format(c.hour, c.minute))
            is Command.Timer -> clock(phone.timer(c.seconds), "Taymer " + if (c.seconds % 60 == 0) "${c.seconds / 60} dəqiqə" else "${c.seconds} saniyə")
            is Command.Torch -> if (phone.torch(c.on)) done(if (c.on) "Fənər yandı" else "Fənər söndü") else say("Fənər işləmədi", "Kamera başqa app-da açıq ola bilər.")
            is Command.Inbox -> inbox(c.app, c.who)
            Command.Missed -> missed()
            is Command.Remind -> remind(c.text, c.at)
            is Command.Study -> study(c.minutes)
            Command.StudyEnd -> { Plans.drop(a, Plan.Kind.STUDY); Quiet.end(a); missed("Dərs bitdi. ") }
            is Command.Night -> night(c.at)
            is Command.Wait -> wait(c.who)
            is Command.Remember -> remember(c.text)
            is Command.Recall -> recall(c.question, askAgain)
            is Command.Teach -> teach(c)
            Command.Views -> views()
            is Command.FromPc -> Pc(a, this).bring(c.file)
            Command.Plans -> plans()
            Command.Help -> help()
            is Command.Say -> { show(c.text, ""); a.speak(c.text) }
            is Command.Unknown -> unknown(c.text, askAgain)
        }
    }

    /** The clock app takes it without a screen of its own; where it shows one, that is the result. */
    private fun clock(i: Intent, title: String) = try { a.startActivity(i); done(title, "Saat app-ına ötürüldü.") } catch (_: Exception) { say("Saat app-ı tapılmadı") }

    private fun unknown(text: String, askAgain: Boolean) {
        if (mind.ready) { think(text, askAgain); return }
        notUnderstood(text, askAgain)
    }

    private fun think(text: String, askAgain: Boolean) {
        show("Fikirləşirəm", "“$text”")
        val mine = a.turn
        // The ball goes round for as long as it takes; at most 40 s.
        a.animate(40_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 22) % 1.0)) }) { if (mine == a.turn) notUnderstood(text, false) }
        mind.ask(Brain.question(text)) { answer ->
            if (mine != a.turn) return@ask
            a.rest()
            val c = answer?.let { Brain.command(it, text) }
            if (c == null || c is Command.Unknown) notUnderstood(text, askAgain && answer?.trim()?.startsWith("ASK") != true) else { guessed = true; act(c, false) }
        }
    }

    /** Questions about the world are Gemini's: a model small enough for the phone states wrong things as facts. */
    private fun gemini(text: String): Array<Button> {
        val g = phone.gemini ?: return arrayOf(close)
        return arrayOf(close, Button("Gemini-də soruş", true) {
            a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sual", text))
            ui.sub.text = "Sual kopyalandı, orada yapışdır."; a.main.postDelayed({ go(g) }, 1100)
        })
    }

    /** A sentence the recognizer got wrong looks the same as one we can't do, so a spoken one may be said once more, without a touch. */
    private fun notUnderstood(text: String, askAgain: Boolean) {
        queue.clear()
        val buttons = gemini(text)
        val offers = offers(text)
        if (offers.isNotEmpty() && (!askAgain || !a.canListen)) { show("Hansını edim?", "“$text”", *buttons, rows = offers); a.speak("Hansını edim?"); return }
        if (!askAgain || !a.canListen) { show("Bunu hələ bacarmıram", "“$text”", *buttons); a.speak("Bunu hələ bacarmıram"); return }
        show("Başa düşmədim", "Eşitdiyim: “$text”. Bir də de.", *buttons, rows = offers)
        val mine = a.turn
        a.speak("Başa düşmədim, bir də de") { if (mine == a.turn) a.listen(none = { notUnderstood(text, false) }) { a.run(it, spoken = true, second = true) } }
    }

    /** Someone or some app was named, only the verb was not caught: what it can have been, one touch away. */
    private fun offers(text: String): List<Row> {
        val w = Az.words(text); if (w.size > 14) return emptyList()
        Apps.named(w.map(Az::fold))?.let { i -> Apps.find(w[i], a.apps.get())?.let { app -> return listOf(Row("${app.second} aç") { go(app.first) }) } }
        fun who(i: Int) = People.find(w[i].trim(',', '.', ':', '?', '!'), memory.map(), phone.contacts()) as? People.Found.One
        val at = w.indices.firstOrNull { Az.fold(w[it]).length >= 3 && who(it) != null } ?: return emptyList()
        val name = w[at].trim(',', '.', ':', '?', '!'); val p = who(at)!!.person
        val rest = w.filterIndexed { i, _ -> i != at }.joinToString(" ").replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }
        return listOf(if (rest.isEmpty()) Row("${p.name}: mesaj yaz") { askText(p) { message(p, it, null, name) } } else Row("${p.name}: “$rest” yaz") { message(p, rest, null, name) }, Row("${p.name}: zəng et") { confirmCall(p, name) })
    }

    // ---- people ----

    private fun find(said: String, question: String, then: (Person, String) -> Unit) {
        if (said.isEmpty()) {
            show(question, "", close, Button("Kontakt seç", true) { a.pick { then(it, "") } })
            val mine = a.turn
            a.speak(question) { if (mine == a.turn && a.canListen) a.listen { find(it, question, then) } }
            return
        }
        // Someone who has just been told about: the name in the notification is enough.
        when (val f = People.find(said, memory.map(), phone.contacts())) {
            is People.Found.One -> then(f.person, said)
            is People.Found.Some -> {
                show("Hansı?", "Birini seç, yadımda saxlayacağam.", close, Button("Başqası") { a.pick { memory.remember(said, it); then(it, said) } },
                    rows = f.people.map { p -> Row(p.name, p.number) { memory.remember(said, p); then(p, said) } })
                a.speak("Hansı?")
            }
            People.Found.None -> {
                show("“${People.label(said)}” kimdir?", "Kontaktı bir dəfə seç, sonra özüm tanıyacağam.", close, Button("Kontakt seç", true) { a.pick { memory.remember(said, it); then(it, said) } })
                a.speak("${People.label(said)} kimdir?")
            }
        }
    }

    private fun wrong(said: String, then: (Person, String) -> Unit) = Button("Bu deyil") {
        show("Bəs kimdir?", "", close, Button("Kontakt seç", true) { a.pick { memory.remember(said, it); then(it, said) } })
    }

    /** The ring closes; until then it can be stopped. Nothing leaves before it is closed. */
    private fun closeRing(ms: Double, then: () -> Unit) {
        a.rest()
        a.animate(if (guessed) ms + 1600 else ms, { x -> ui.stage.show(9.0, Motion.Live(close = x)) }) { ui.performHapticFeedback(HapticFeedbackConstants.CONFIRM); then() }
    }
    private val stop get() = Button("Dayandır", true) { a.home(false) }
    private fun short(name: String) = name.split(' ').first().let { if (it.length > 11) it.take(10) + "…" else it }

    private fun confirmCall(p: Person, said: String) {
        val direct = phone.can(android.Manifest.permission.CALL_PHONE)
        val b = if (said.isEmpty() || p.id == 0L) arrayOf(stop) else arrayOf(wrong(said, ::confirmCall), stop)
        show(if (direct) "Zəng edirəm" else "Nömrəni açıram", p.name, *b)
        ui.center(short(p.name), if (p.name == p.number) "" else p.number)
        a.speak(if (p.id == 0L) "Zəng edirəm" else "${p.name}, zəng edirəm")
        closeRing(2400.0) { go(phone.call(p.number)) }
    }

    // ---- messages ----

    private fun askText(p: Person, then: (String) -> Unit) {
        show("Nə yazım?", "Kimə: ${p.name}")
        val mine = a.turn
        a.speak("Nə yazım?") { if (mine == a.turn) a.listen { then(it) } }
    }

    private fun message(p: Person, text: String, at: When.Found?, said: String) {
        if (at != null) { schedule(p, text, at.at, at.other, said); return }
        // A notification from this person can be answered as it is, without opening WhatsApp.
        val talk = (talks + Inbox.talks(InboxReader.notes())).firstOrNull { !it.group && Az.fold(it.name) == Az.fold(p.name) && InboxReader.canReply(it.last.key) }
        if (talk != null) answer(talk, text) else whatsApp(p, text, said)
    }

    /** Sends through the notification's own reply. */
    private fun answer(t: Inbox.Talk, text: String) {
        if (!InboxReader.canReply(t.last.key)) {
            val p = (People.find(t.name, memory.map(), phone.contacts()) as? People.Found.One)?.person
            if (p != null && t.app == Inbox.WHATSAPP && !t.group) whatsApp(p, text, "")
            else show("Buradan cavab olmur", "${t.name}: bildiriş bağlanıb. Söhbəti aç, orada yaz.", close, Button("${t.app}-da aç", true) { open(t) })
            return
        }
        if (text.isEmpty()) { show("Nə yazım?", "Kimə: ${t.name}"); val mine = a.turn; a.speak("Nə yazım?") { if (mine == a.turn) a.listen { answer(t, it) } }; return }
        show("“$text”", "Kimə: ${t.name}${if (t.group) " qrupu" else ""}, ${t.app}. Halqa bağlananda göndərirəm.", stop)
        ui.center(short(t.name), t.app)
        a.speak(if (guessed) "${t.name} üçün: $text" else "${t.name} üçün göndərirəm")
        closeRing(if (t.group) 3600.0 else 2400.0) {
            if (InboxReader.reply(a, t.last.key, text)) { a.sound.done(); done("Göndərildi", "${t.name}: “$text”") } else whatsAppOr(t, text)
        }
    }
    private fun whatsAppOr(t: Inbox.Talk, text: String) { say("Göndərilmədi", "${t.name}: bildiriş artıq yoxdur. Mətn: “$text”") }

    private fun whatsApp(p: Person, text: String, said: String) {
        val app = phone.whatsApp ?: return say("WhatsApp tapılmadı", "Telefonda WhatsApp quraşdırılmayıb.")
        val digits = People.whatsApp(p.number) ?: return say("Nömrə WhatsApp üçün uyğun deyil", "${p.name}: ${p.number}")
        val alone = sender.on
        val b = if (said.isEmpty()) arrayOf(stop) else arrayOf(wrong(said) { q, s -> whatsApp(q, text, s) }, stop)
        show("“$text”", "Kimə: ${p.name}. " + if (alone) "Halqa bağlananda özüm göndərirəm." else "Göndəri WhatsApp-da sən basırsan.", *b)
        ui.center(short(p.name), "WhatsApp")
        a.speak(if (alone) "${p.name} üçün göndərirəm" else "${p.name} üçün hazırdır")
        closeRing(if (alone) 3000.0 else 1800.0) { if (alone) sender.expect(app, p.name, digits, text); go(phone.chat(app, digits, text)) }
    }

    private fun schedule(p: Person, text: String, at: LocalDateTime, other: LocalDateTime?, said: String) {
        if (People.whatsApp(p.number) == null) return say("Nömrə WhatsApp üçün uyğun deyil", "${p.name}: ${p.number}")
        val t = When.say(at, now())
        show("“$text”", "${p.name}, $t", *(if (said.isEmpty()) arrayOf(stop) else arrayOf(wrong(said) { q, s -> schedule(q, text, at, other, s) }, stop)),
            rows = other?.takeIf { it > now() }?.let { o -> listOf(Row("Yox, ${When.say(o, now())}", "dəyiş") { schedule(p, text, o, at, said) }) }.orEmpty())
        ui.center("%02d:%02d".format(at.hour, at.minute), short(p.name))
        a.speak("${p.name}, $t")
        closeRing(4200.0) {
            Plans.add(a, Plan.Kind.MESSAGE, Notice.ms(at), p.name, p.number, text)
            done("Yadımdadır", "${p.name}, $t: “$text”\n" + if (sender.on) "Telefon o vaxt açıq olsa, özüm göndərəcəyəm. Kilidli olsa, bildiriş gələcək, bir dəfə toxunacaqsan." else "O vaxt ondan gələn mesaj bildirişdə olsa, özüm göndərəcəyəm. Yoxsa bildiriş gələcək, bir dəfə toxunacaqsan.")
        }
    }

    // ---- who wrote ----

    fun open(t: Inbox.Talk) { a.voice.stop(); if (InboxReader.show(t.last.key)) a.finishAndRemoveTask() else ui.sub.text = "Bu bildiriş artıq yoxdur." }

    /** Runs [then] with the reader connected, or asks for its permission. */
    private fun reading(then: () -> Unit) {
        if (!InboxReader.allowed(a)) { askInbox(); return }
        if (InboxReader.connected) { then(); return }
        show("Baxıram")
        val mine = a.turn; var open = true
        InboxReader.open(a) { if (open && mine == a.turn) { open = false; then() } }
        a.main.postDelayed({ if (open && mine == a.turn) { open = false; say("Bildirişləri oxuya bilmədim", "Asistanı bağlayıb yenidən aç.") } }, 4000)
    }

    /** "Nə qaçırmışam?": everything in a few sentences, and then it listens for answers. */
    fun missed(before: String = "") = reading {
        val all = Inbox.talks(InboxReader.notes())
        talks = all; current = all.singleOrNull()
        if (all.isEmpty()) { done("Heç nə qaçırmamısan", "WhatsApp və Instagram-da yeni bildiriş yoxdur.", before + "Heç nə qaçırmamısan"); return@reading }
        show(Inbox.names(all), hintFor(all), rows = talkRows(all))
        val mine = a.turn
        a.speak(before + Inbox.aloud(all)) { if (mine == a.turn) stay() }
    }
    private fun hintFor(all: List<Inbox.Talk>) = all.firstOrNull { !it.group }?.let { "Cavab üçün de: “${Az.dative(it.name.split(' ').first())} yaz ki…”" } ?: ""
    private fun talkRows(all: List<Inbox.Talk>) = all.take(30).map { t -> Row(t.name + "\n" + t.last.text.replace('\n', ' ').let { if (it.length > 60) it.take(58) + "…" else it }, if (t.notes.size > 1) "${t.app}, ${t.notes.size}" else t.app) { read(t) } }

    private fun inbox(app: String, who: String) = reading {
        val all = Inbox.talks(InboxReader.notes()).filter { app.isEmpty() || it.app == app }
        val some = if (who.isEmpty()) all else Inbox.of(who, all, memory.map(), phone.contacts())
        talks = some; used()
        if (some.size == 1) { read(some[0]); return@reading }
        // Only what still stands among the notifications can be seen, and the words say so.
        if (some.isEmpty()) { done(if (who.isEmpty()) "Yeni mesaj yoxdur" else "${who.replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }}: yeni mesaj yoxdur", "Yalnız silinməmiş bildirişlərə baxıram."); return@reading }
        show(Inbox.names(some), hintFor(some), rows = talkRows(some))
        val mine = a.turn
        a.speak(Inbox.names(some)) { if (mine == a.turn) stay() }
    }

    fun read(t: Inbox.Talk) {
        current = t; if (t !in talks) talks = talks + t
        show(t.name, Inbox.read(t), close, Button("${t.app}-da aç", true) { open(t) })
        val mine = a.turn
        a.speak(t.name + ". " + Inbox.read(t).replace("\n", ". ") + if (InboxReader.canReply(t.last.key)) ". Cavab verim?" else "") {
            if (mine != a.turn || !a.canListen) return@speak
            ui.sub.text = Inbox.read(t) + "\n\nCavabını de."
            a.listen(none = { ui.sub.text = Inbox.read(t) }) { heard -> replied(t, heard) }
        }
    }

    /** After reading one conversation any sentence is the answer, unless it is clearly a command of ours or a no. */
    private fun replied(t: Inbox.Talk, heard: String) {
        val w = Az.words(heard).map(Az::fold)
        if (w.size <= 3 && w.any { it in setOf("yox", "lazim", "sonra", "bagla", "besdir", "dayan") } && w.none { it == "gelirem" }) { a.home(false); return }
        when (val c = Commands.parse(heard)) {
            is Command.Reply -> answer(t, c.text)
            // Whatever was heard becomes the message, so it is read back and there is more time to stop it.
            is Command.Unknown, is Command.Recall, is Command.Say -> { guessed = true; answer(t, heard.trim().replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }) }
            else -> a.run(heard, spoken = true)
        }
    }

    fun askInbox(tried: Boolean = false) {
        show("Kim yazıb, oxuyum?", if (!tried) "Açılan səhifədə Cahangir Asistana icazə ver. Mesajlar telefondan çıxmır."
            else "Düymə boz idisə: app məlumatı, sağ yuxarıda üç nöqtə, “Allow restricted settings”. Sonra yenidən yoxla.",
            Button("Lazım deyil") { memory.noInbox = true; a.home(false) }, Button(if (tried) "Yenidən" else "İcazə ver", true) { ask(InboxReader.settings(a), INBOX) },
            rows = if (tried) listOf(Row("App məlumatı", "aç") { ask(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null)), INBOX) }) else emptyList())
    }

    private fun ask(i: Intent, code: Int) = a.leaveFor { a.startActivityForResult(i, code) }

    // ---- later ----

    private fun askWhen(question: String, note: String, then: (LocalDateTime, LocalDateTime?) -> Unit) {
        show(question, note)
        val mine = a.turn
        a.speak(question) { if (mine == a.turn) a.listen { heard ->
            val w = Az.words(heard).map(Az::fold)
            val f = When.find(w, now()) ?: When.find(listOf("saat") + w, now())
            if (f == null) askWhen("Vaxtı tutmadım", "Məsələn: “axşam 8-də” və ya “yarım saatdan sonra”.", then) else then(f.at, f.other)
        } }
    }

    private fun remind(text: String, at: When.Found?) {
        if (text.isEmpty()) { show("Nəyi xatırladım?"); val mine = a.turn; a.speak("Nəyi xatırladım?") { if (mine == a.turn) a.listen { remind(it, at) } }; return }
        if (at == null) { askWhen("Nə vaxt?", "“$text”") { t, o -> reminder(text, t, o) }; return }
        reminder(text, at.at, at.other)
    }
    private fun reminder(text: String, at: LocalDateTime, other: LocalDateTime?) {
        val p = Plans.add(a, Plan.Kind.REMIND, Notice.ms(at), text = text); val t = When.say(at, now())
        done("Xatırladacağam", "$t: “$text”", "$t xatırladacağam")
        if (other != null && other > now() && queue.isEmpty()) ui.rows(listOf(Row("Yox, ${When.say(other, now())}", "dəyiş") { Plans.take(a, p.id); reminder(text, other, at) }))
    }

    private fun wait(who: String) = reading {
        find(who, "Kimi gözləyim?") { p, _ ->
            val t = now(); val until = if (t.hour < 17) t.withHour(20).withMinute(0) else t.plusHours(3)
            Plans.add(a, Plan.Kind.WAIT, Notice.ms(until), p.name, text = "${System.currentTimeMillis()}")
            done("${p.name} yazanda deyəcəyəm", "${When.say(until, t)} olanadək yazmasa, onu da xatırladacağam.")
        }
    }

    fun plans() {
        val all = Plans.all(a); val due = Plans.due(a)
        if (all.isEmpty() && due.isEmpty()) { done("Gözləyən heç nə yoxdur", "Məsələn: “00:00-da Camala yaz ki, ad günün mübarək”."); return }
        show("Gözləyənlər", rows = due.map { p -> Row("${p.who}\n“${p.text}”", "vaxtı çatıb") {
            show(p.who, "“${p.text}”", Button("Sil") { Notice.done(a, p.id); plans() }, Button("Göndər", true) { Notice.done(a, p.id); whatsApp(Person(1, p.who, p.number), p.text, "") })
        } } + all.map { p ->
            val t = When.say(Notice.time(p.at), now())
            when (p.kind) {
                Plan.Kind.MESSAGE -> Row("${p.who}\n“${p.text}”", t) { plan(p) }
                Plan.Kind.REMIND -> Row(p.text, t) { plan(p) }
                Plan.Kind.STUDY -> Row("Dərs rejimi bitir", t) { plan(p) }
                Plan.Kind.NIGHT -> Row("Gecə sakitliyi bitir", t) { plan(p) }
                Plan.Kind.WAIT -> Row("${p.who} yazanda de", "$t-dək") { plan(p) }
            }
        })
    }

    private fun plan(p: Plan) {
        fun again(at: Long = p.at, text: String = p.text) { if (Plans.take(a, p.id) != null) Plans.add(a, p.kind, at, p.who, p.number, text); plans() }
        val editable = p.kind == Plan.Kind.MESSAGE || p.kind == Plan.Kind.REMIND
        show(if (p.kind == Plan.Kind.MESSAGE) p.who else if (p.kind == Plan.Kind.REMIND) "Xatırlatma" else "Dayandırılsın?", (if (editable) "“${p.text}”\n" else "") + When.say(Notice.time(p.at), now()),
            Button("Qalsın") { plans() }, Button("Sil", true) { Plans.take(a, p.id); if (p.kind == Plan.Kind.STUDY || p.kind == Plan.Kind.NIGHT) Quiet.end(a); InboxReader.loosen(a); plans() },
            rows = if (!editable) emptyList() else listOf(Row("Vaxtı dəyiş") { askWhen("Nə vaxt?", "“${p.text}”") { t, _ -> again(at = Notice.ms(t)) } },
                Row("Mətni dəyiş") { show("Nə yazım?", "İndi: “${p.text}”"); val mine = a.turn; a.speak("Nə yazım?") { if (mine == a.turn) a.listen { again(text = it.replaceFirstChar { c -> if (c == 'i') "İ" else c.uppercase() }) } } }))
    }

    // ---- study and night ----

    private fun askQuiet(tried: Boolean = false) = show("Telefonu susdura bilim?", if (tried) "İcazə verilməyib. Siyahıda Cahangir Asistanı tap və yandır." else "Açılan səhifədə “Narahat etmə” icazəsini Cahangir Asistana ver. Bir dəfə lazımdır.", close, Button("İcazə ver", true) { ask(Quiet.settings(), QUIET) })
    private var after: (() -> Unit)? = null

    private fun study(minutes: Int?) {
        if (!Quiet.allowed(a)) { after = { study(minutes) }; askQuiet(); return }
        val m = minutes ?: memory.studyMinutes
        memory.studyMinutes = m
        Plans.drop(a, Plan.Kind.STUDY); Quiet.start(a)
        val end = now().plusMinutes(m.toLong()); Plans.add(a, Plan.Kind.STUDY, Notice.ms(end))
        val t = "%02d:%02d".format(end.hour, end.minute); val file = memory.studyFile
        used()
        show("$m dəqiqə sakitlik", "$t-də bitir, onda kim yazdığını deyəcəyəm." + if (file != null) "\n${file.second} açılır." else "", close, Button("Dərsi bitir") { act(Command.StudyEnd, false) },
            rows = if (file != null) emptyList() else listOf(Row("Dərsdə açılacaq fayl", "seç") { pickFile() }))
        val mine = a.turn
        a.speak("Uğurlar. $m dəqiqə sakitlik") { if (mine == a.turn) { if (queue.isNotEmpty()) act(queue.removeFirst(), false) else if (file != null) openFile(file) else a.main.postDelayed(a.leave, 6000) } }
    }
    fun pickFile() = ask(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "application/*", "text/*", "image/*")), FILE)
    private fun openFile(f: Pair<String, String>) {
        val uri = Uri.parse(f.first)
        try { a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.contentResolver.getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)); a.finishAndRemoveTask() }
        catch (_: Exception) { ui.sub.text = "${f.second} açılmadı, yəqin yeri dəyişib."; ui.rows(listOf(Row("Dərsdə açılacaq fayl", "yenidən seç") { pickFile() })) }
    }

    /** Alarm, quiet until then, and what will still happen tonight: one sentence before sleep. */
    private fun night(at: When.Found?) {
        val t = at?.at ?: memory.wakeAt?.let { val (h, m) = it.split(':').map(String::toInt); now().withHour(h).withMinute(m).withSecond(0).withNano(0).let { x -> if (x <= now()) x.plusDays(1) else x } }
        if (t == null) { askWhen("Saat neçədə oyadım?", "Bir dəfə de, sonra özüm bilərəm.") { x, o -> night(When.Found(if (o != null && o.hour in 4..11) o else x, emptySet())) }; return }
        if (!Quiet.allowed(a)) { after = { night(at) }; askQuiet(); return }
        memory.wakeAt = "${t.hour}:${t.minute}"; memory.slept = true
        val ok = try { a.startActivity(phone.alarm(t.hour, t.minute)); true } catch (_: Exception) { false }
        Plans.drop(a, Plan.Kind.NIGHT); Quiet.start(a); Plans.add(a, Plan.Kind.NIGHT, Notice.ms(t) - 60_000)
        val tonight = Plans.all(a).filter { it.kind == Plan.Kind.MESSAGE && it.at < Notice.ms(t) }
        done("Gecən xeyrə, ${memory.owner}", (if (ok) "%02d:%02d-də oyadacağam. O vaxta kimi telefon susur.".format(t.hour, t.minute) else "Saat app-ı tapılmadı, zəngli saat qurulmadı.") +
            tonight.joinToString("") { "\n${When.say(Notice.time(it.at), now())}: ${it.who}, “${it.text}”" }, "Gecən xeyrə")
    }

    // ---- remembering ----

    private fun remember(text: String) {
        if (text.isEmpty()) { show("Nəyi yadımda saxlayım?"); val mine = a.turn; a.speak("Nəyi yadımda saxlayım?") { if (mine == a.turn) a.listen { remember(it) } }; return }
        memory.facts(memory.facts() + Fact(text, System.currentTimeMillis()))
        done("Yadımda saxladım", "“$text”")
    }

    private fun recall(question: String, askAgain: Boolean) {
        val f = Facts.find(question, memory.facts())
        if (f.isEmpty()) { if (memory.facts().isEmpty()) notUnderstood(question, askAgain) else { show("Bunu mənə deməmisən", "“$question”", *gemini(question)); a.speak("Bunu mənə deməmisən") }; return }
        val day = When.day(Notice.time(f[0].at), now())
        show("“${f[0].text}”", "${day.replaceFirstChar { it.uppercase() }} demisən.", close, rows = f.drop(1).take(5).map { Row(it.text, When.day(Notice.time(it.at), now())) { fact(it) } })
        a.speak(f[0].text)
    }
    private fun fact(f: Fact) = show("“${f.text}”", When.say(Notice.time(f.at), now()), Button("Qalsın") { facts() }, Button("Unut", true) { memory.facts(memory.facts() - f); facts() })
    private fun facts() { val all = memory.facts().reversed(); show("Yadımda saxladıqlarım", if (all.isEmpty()) "Hələ heç nə. De: “Yadında saxla, …”" else "", back(), rows = all.take(100).map { f -> Row(f.text, When.day(Notice.time(f.at), now())) { fact(f) } }) }

    private fun teach(c: Command.Teach) {
        val steps = c.steps.map { it to Commands.parse(it) }
        val bad = steps.firstOrNull { it.second is Command.Unknown || it.second is Command.Reply || it.second is Command.Recall }
        if (bad != null) { say("Bir hissəsini başa düşmədim", "“${bad.first}”"); return }
        if (steps.count { Phrases.leaves(it.second) } > 1) { say("Ekranı dəyişən iki iş bir yerdə olmur", "Zəng, app və indi gedən mesajdan yalnız biri ola bilər."); return }
        memory.phrases(memory.phrases().filter { Az.fold(it.said) != Az.fold(c.phrase) } + Phrase(c.phrase, c.steps))
        done("Öyrəndim", "“${c.phrase}” deyəndə:\n" + c.steps.joinToString("\n") { "• $it" })
    }
    private fun phrases(): Unit = show("Mənim sözlərim", "Yenisi üçün de: “Evə gedirəm deyəndə mamama yaz ki, çıxdım, sonra xəritəni aç”.", back(), rows = memory.phrases().map { p ->
        Row("“${p.said}”\n" + p.steps.joinToString(", "), "") { show("“${p.said}” unudulsun?", p.steps.joinToString("\n"), Button("Qalsın") { phrases() }, Button("Unut", true) { memory.phrases(memory.phrases() - p); phrases() }) }
    })

    // ---- YouTube ----

    fun views() {
        val channel = memory.channel
        if (channel == null) { askLine("Kanalın hansıdır?", "YouTube-dakı adını yaz, məsələn @cahangir, ya da linkini. Hesaba giriş lazım deyil.", "@kanal") { memory.channel = it; memory.views = null; views() }; return }
        show("Baxıram", channel)
        val mine = a.turn
        a.animate(20_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 12) % 1.0)) })
        Views.load(channel, memory.views) { r ->
            if (mine != a.turn) return@load
            a.rest()
            if (r.videos.isEmpty()) { show("Kanalı oxuya bilmədim", r.problem, close, Button("Kanalı dəyiş", true) { memory.channel = null; views() }); return@load }
            memory.views = r.keep
            val total = r.videos.sumOf { it.views }; val more = r.videos.sumOf { it.more }
            show("${Views.spaced(total)} baxış", "${r.name}, son ${r.videos.size} video" + if (r.first) "" else if (more > 0) ". ${r.since} baxandan bəri +${Views.spaced(more)}" else ". ${r.since} baxandan bəri dəyişməyib",
                rows = r.videos.map { v -> Row(v.title, Views.spaced(v.views) + if (v.more > 0) "  +${Views.spaced(v.more)}" else "") { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${v.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
            val top = r.videos.maxBy { if (r.first) it.views else it.more }
            a.speak("Son ${r.videos.size} videoda $total baxış" + (if (!r.first && more > 0) ", $more yeni. Ən çox: ${top.title}" else ""))
        }
    }

    /** One line to type, in place of the usual one. */
    fun askLine(title: String, note: String, hint: String, then: (String) -> Unit) {
        show(title, note); ui.buttons(); ui.line(hint, "Bağla")
        a.entering = { t -> a.hideKeyboard(); then(t) }
        ui.typed.requestFocus()
    }

    // ---- touched notifications ----

    /** True when [i] came from one of our notifications and its matter is on the screen now. */
    fun touched(i: Intent?): Boolean {
        fun s(k: String) = i?.getStringExtra(k).orEmpty()
        if (i?.action == Intent.ACTION_SEND) {
            val uri = i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) ?: return false
            a.intent = Intent(); ui.words(true); Pc(a, this).put(uri); return true
        }
        if (i?.getStringExtra("key") != memory.key) return false
        when (i.action) {
            Notice.SEND -> {
                a.intent = Intent(); ui.words(true); a.rest()
                Notice.done(a, i.getIntExtra("id", 0))
                val p = Person(1, s("who"), s("number"))
                whatsApp(p, s("text"), "")
            }
            Notice.AGAIN -> { a.intent = Intent(); ui.words(true); a.getSystemService(android.app.NotificationManager::class.java).cancel(i.getIntExtra("id", 0)); reminder(s("text"), now().plusMinutes(10), null) }
            Notice.MISSED -> { a.intent = Intent(); missed() }
            Notice.READ -> { a.intent = Intent(); inbox("", s("who")) }
            Notice.WRITE -> { a.intent = Intent(); find(s("who"), "Kimə yazım?") { p, w -> askText(p) { message(p, it, null, w) } } }
            Notice.MIND -> { a.intent = Intent(); ui.words(true); a.rest(); mindScreen() }
            else -> return false
        }
        return true
    }

    /** Back from another screen that [ask] opened. */
    fun back(code: Int, ok: Boolean, data: Intent?): Boolean {
        when (code) {
            INBOX -> if (InboxReader.allowed(a)) { InboxReader.open(a) {}; missed() } else askInbox(tried = true)
            QUIET -> if (Quiet.allowed(a)) { val f = after; after = null; f?.invoke() ?: a.home(false) } else askQuiet(tried = true)
            FILE -> {
                val uri = data?.data
                if (ok && uri != null) {
                    try { a.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                    val name = try { a.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null } ?: "fayl"
                    memory.studyFile = uri.toString() to name.replace('\n', ' ')
                    if (Plans.all(a).any { it.kind == Plan.Kind.STUDY }) openFile(memory.studyFile!!) else settings()
                } else settings()
            }
            else -> return false
        }
        return true
    }

    // ---- what it can do, and settings ----

    private val examples = listOf("Nə qaçırmışam?", "00:00-da Camala yaz ki, ad günün mübarək", "Camal yazanda mənə de", "Dərsə başlayıram", "Yadında saxla, kitabı Camala verdim", "Kitab kimdədir?",
        "Gecən xeyrə, 7-də oyat", "YouTube baxışlarım", "Fizika faylını kompüterdən gətir", "Axşam 8-də xatırlat ki, dərmanı al", "Evə gedirəm deyəndə mamama yaz ki, çıxdım, sonra xəritəni aç")
    fun hint(): String = "Məsələn: “${examples[(System.currentTimeMillis() / 60_000 % examples.size).toInt()]}”"
    fun help() { show("Belə deyə bilərsən", rows = examples.map { e -> Row(e) { ui.rows(emptyList()); show("“$e”", "Bunu elə bu sözlərlə de. Yalnız adı və vaxtı dəyiş.") } }); a.speak("Belə deyə bilərsən") }

    private fun back() = Button("Geri") { settings() }

    fun settings() {
        val names = memory.names()
        show("Ayarlar", rows = a.todo().filter { it.note != "qoş" } + listOfNotNull(
            Row("Nə edə bilirəm", "bax") { help() },
            Row("Gözləyənlər", "${Plans.all(a).size + Plans.due(a).size}") { plans() },
            Row("Yadımda saxladıqlarım", "${memory.facts().size}") { facts() },
            Row("Mənim sözlərim", "${memory.phrases().size}") { phrases() },
            Row("Tanıdığım adlar", "${names.size}") { names() },
            Row("Uzun giriş", listOf("gündə bir dəfə", "hər dəfə", "heç vaxt")[memory.opening]) { memory.opening = (memory.opening + 1) % 3; settings() },
            Row("Açan nömrə", memory.number) { number() },
            Row("Səsli cavab", if (memory.speaks) "yanılı" else "sönülü") { memory.speaks = !memory.speaks; settings() },
            if (InboxReader.allowed(a)) Row("Açılanda kim yazıb", listOf("demə", "yalnız göstər", "adları de")[memory.news]) { memory.news = (memory.news + 2) % 3; settings() }
            else Row("WhatsApp və Instagram-da kim yazıb", "qoş") { memory.noInbox = false; askInbox() },
            Row("Dərsdə açılacaq fayl", memory.studyFile?.second ?: "seç") { pickFile() },
            Row("YouTube kanalı", memory.channel ?: "yaz") { memory.channel = null; views() },
            Row("Telefondakı AI", mind.state()) { mindScreen() },
            Row("Kompüter", if (memory.pc == null) "qoş" else "qoşulub") { Pc(a, this).screen() },
            Row("WhatsApp mesajı özü getsin", if (sender.on) "yanılı" else "sönülü") { senderScreen() },
            if (a.ear.record.isEmpty()) null else Row("Son dinləmənin qeydi", "kopyala") { a.copyRecord() },
        ))
    }

    private fun names(): Unit = show("Tanıdığım adlar", if (memory.names().isEmpty()) "“Anama zəng elə” deyəndə bir dəfə soruşub yadımda saxlayıram." else "", back(), rows = memory.names().map { n ->
        Row(n.label, n.person.name) { show("“${n.label}” unudulsun?", "İndi: ${n.person.name}", Button("Qalsın") { names() }, Button("Unut", true) { memory.forget(n); names() }) }
    })

    /** The number that opens us; the digits at the start of the opening follow it. */
    private fun number() = askLine("Hansı nömrə ilə açılım?", "İndi: ${memory.number}. 3 ilə 12 arası rəqəm. Heç kimin nömrəsi olmasın, çünki ona zəng getməyəcək.", "Yeni nömrə") { t ->
        val d = t.filter(Char::isDigit)
        val urgent = d in setOf("101", "102", "103", "104", "112", "911") || try { a.getSystemService(TelephonyManager::class.java).isEmergencyNumber(d) } catch (_: Exception) { false }
        val owner = phone.contacts().firstOrNull { p -> p.number.filter(Char::isDigit).let { it == d || (d.length >= 7 && it.endsWith(d)) } && p.name != "Cahangir" }
        when {
            d.length !in 3..12 -> say("Bu alınmır", "3 ilə 12 arası rəqəm olmalıdır.")
            urgent -> say("Bu nömrə olmaz", "$d təcili xidmət nömrəsidir, ona zəng həmişə getməlidir.")
            owner != null -> say("Bu nömrə olmaz", "Bu, ${owner.name} adlı kontaktındır. Ona zəng getməzdi.")
            else -> { memory.number = d; memory.contactSaved = false; memory.openedOn = 0; ui.stage.number = d; show("$d", "İndi bu nömrə ilə açılıram, girişdə də bu rəqəmlər görünəcək. “Cahangir” kontaktını yenilə.", close, Button("Kontaktı saxla", true) { a.saveContact() }) }
        }
    }

    private fun screen(t: String, n: String, b: Array<out Button>, r: List<Row>) = show(t, n, *b, rows = r)
    private fun mindScreen() = mind.screen(this, ::screen, back())
    private fun senderScreen() = sender.screen(::screen, back())

    companion object { const val INBOX = 11; const val QUIET = 12; const val FILE = 13 }
}
