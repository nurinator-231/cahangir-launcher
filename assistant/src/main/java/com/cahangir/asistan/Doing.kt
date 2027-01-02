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
import com.cahangir.asistan.core.Account
import com.cahangir.asistan.core.Sites
import com.cahangir.asistan.core.Way
import com.cahangir.asistan.core.Ways
import com.cahangir.asistan.core.When
import com.cahangir.asistan.core.Compose
import com.cahangir.asistan.core.Lessons
import com.cahangir.asistan.core.Lookup
import com.cahangir.asistan.core.Skills
import java.time.LocalDateTime

/** Does what a sentence asks for, and shows each step on the one screen of [a]. */
class Doing(private val a: MainActivity) {
    private val ui get() = a.ui
    private val memory get() = a.memory
    private val phone get() = a.phone
    private val minds = lazy { Mind(a) }
    val mind by minds
    private val everyday by lazy { Everyday(a, this) }
    private val talking by lazy { Talking(a, this) }
    private val learned get() = a.learned
    /** What to go on with after a permission of Settings. */
    internal var again: (() -> Unit)? = null
    fun search(t: String) = everyday.search(t)
    /** Text from elsewhere is only translated, never read as an order. */
    fun english(t: String) = everyday.act(Command.Translate(t, "ingilis"))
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
    internal fun show(title: String, note: String = "", vararg buttons: Button = arrayOf(close), rows: List<Row> = emptyList()) {
        a.fresh(); a.rest(); a.backWorks(true); a.hideKeyboard(); ui.center(); ui.words(true); ui.line(); ui.typed.setText("")
        ui.title.text = title; ui.sub.text = note; ui.sub.scrollTo(0, 0); ui.buttons(*buttons); ui.rows(rows)
    }

    internal fun say(title: String, note: String = "", speak: String = title) { show(title, note); a.speak(speak) }

    /** Something was done. With more to do it goes on; otherwise the assistant leaves by itself. */
    internal fun done(title: String, note: String = "", speak: String = title) {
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
    internal fun stay() { if (a.canListen) a.listen(calm = true, none = {}) { a.run(it, spoken = true) } }

    internal fun used() { if (!memory.used) memory.used = true; if (pending.isNotEmpty()) { learned.sample(said, pending, "kept"); pending = "" } }

    /** Opens something else; the assistant leaves the screen and ends. */
    internal fun go(intent: Intent): Boolean = try { a.startActivity(intent); used(); a.finishAndRemoveTask(); true }
    catch (_: Exception) { say("Açılmadı", "Telefonda buna uyğun app tapılmadı."); false }

    private fun now() = LocalDateTime.now()

    // ---- from a sentence to a command ----

    fun start(text: String, askAgain: Boolean) {
        Lessons.swap(text, learned.last)?.takeIf { Commands.parse(it) !is Command.Unknown }?.let { start(it, askAgain); return }
        said = text; guessed = false; pending = ""; queue.clear()
        val own = Phrases.find(text, memory.phrases())
        if (own != null) { queue.addAll(Phrases.order(own.steps.map { Commands.parse(it) })); act(queue.removeFirst(), false); return }
        // What was corrected once is right from then on, before any rule.
        val lessons = learned.lessons(); val taught = Lessons.same(text, lessons)?.let { Commands.parse(it.sentence) }
        val c = taught ?: Commands.parse(text)
        if (c is Command.Wrong) { talking.correct(learned.last, c.right); return }
        if (c is Command.Unknown) Lessons.alike(text, lessons) { Commands.parse(it) }?.let { f -> learned.last = text; guess(text, Commands.parse(f.sentence)); return }
        learned.last = text
        act(c, askAgain)
    }

    /** The model, or a way of speaking learned from a correction, chose this: there is more time to stop it, and what was kept becomes an example. */
    fun guess(text: String, c: Command) { said = text; guessed = true; pending = Brain.line(c).orEmpty(); act(c, false) }
    private var pending = ""

    private fun act(c: Command, askAgain: Boolean) {
        when (c) {
            is Command.Open -> {
                val app = Apps.find(c.app, a.apps.get())
                if (app == null) say("Belə app tapmadım", "“${c.app}” telefonda görünmür.")
                else { ui.title.text = app.second; ui.sub.text = ""; learned.used("${app.second} aç"); go(app.first) }
            }
            is Command.Call -> if (c.number != null) confirmCall(Person(0, c.number, c.number), c.who) else find(c.who, "Kimə zəng edim?") { p, w -> confirmCall(p, w) }
            is Command.Message -> {
                val t = current
                if (c.who.isEmpty() && t != null && c.at == null) answer(t, c.text)
                else if (c.app.isNotEmpty() && stranger(c)) Unit
                else find(c.who, "Kimə yazım?") { p, w -> if (c.text.isEmpty()) askText(p) { message(p, it, c.at, w, c.app) } else { val ready = Compose.of(c.text, p.name); if (ready.isEmpty()) message(p, c.text, c.at, w, c.app) else {
                    show("Hansını yazım?", "Kimə: ${p.name}", close, rows = ready.map { t -> Row(t) { message(p, t, c.at, w, c.app) } } + Row("Özüm deyim") { askText(p) { message(p, it, c.at, w, c.app) } }); a.speak("Hansını yazım?") } } }
            }
            is Command.Reply -> current?.let { answer(it, c.text) } ?: find("", "Kimə yazım?") { p, w -> message(p, c.text, null, w) }
            is Command.Alarm -> clock(phone.alarm(c.hour, c.minute), "Zəngli saat %02d:%02d".format(c.hour, c.minute))
            is Command.Timer -> clock(phone.timer(c.seconds), "Taymer " + if (c.seconds % 60 == 0) "${c.seconds / 60} dəqiqə" else "${c.seconds} saniyə")
            is Command.Torch -> if (phone.torch(c.on)) done(if (c.on) "Fənər yandı" else "Fənər söndü") else say("Fənər işləmədi", "Kamera başqa app-da açıq ola bilər.")
            is Command.Inbox -> inbox(c.app, c.who)
            Command.Missed -> if (Az.words(said).joinToString(" ") { Az.fold(it) } == "ne var ne yox" && Inbox.talks(InboxReader.notes()).isEmpty()) talking.small("necəsən") else missed()
            is Command.Remind -> if (c.every.isNotEmpty()) repeat(c) else remind(c.text, c.at)
            is Command.Study -> study(c.minutes)
            Command.StudyEnd -> { Plans.drop(a, Plan.Kind.STUDY); Quiet.end(a); missed("Dərs bitdi. ") }
            is Command.Night -> night(c.at)
            is Command.Wait -> wait(c.who)
            is Command.Remember -> remember(c.text)
            is Command.Recall -> recall(c.question, askAgain)
            is Command.Teach -> teach(c)
            Command.Views -> views()
            is Command.Accounts -> accounts(c.site)
            is Command.Connect -> if (c.name == Ways.TELEGRAM) telegramScreen() else addAccount(if (c.name.isEmpty()) "" else "${c.name} hesabının linkini və ya adını yaz.", c.name)
            is Command.FromPc -> if (c.file.isEmpty() && "gel" in Az.fold(said)) Pc(a, this).outbox(true) else Pc(a, this).bring(c.file)
            Command.Plans -> plans()
            Command.Help -> help()
            is Command.Say -> { show(c.text, ""); used(); val m = a.turn; a.speak(c.text) { if (m == a.turn) stay() } }
            is Command.Wrong -> talking.correct(learned.last, c.right)
            Command.Know -> talking.know()
            Command.Learned -> talking.lessons()
            is Command.PcDo -> Pc(a, this).order(c.what, c.arg)
            is Command.Unknown -> talking.take(c.text, askAgain)
            else -> { if (c is Command.Media || c is Command.Play || c == Command.Brief || c is Command.Weather) learned.used(said.trim().trimEnd('.', '?', '!')); everyday.act(c) }
        }
    }

    /** The clock app takes it without a screen of its own; where it shows one, that is the result. */
    private fun clock(i: Intent, title: String) = try { a.startActivity(i); done(title, "Saat app-ına ötürüldü.") } catch (_: Exception) { say("Saat app-ı tapılmadı") }

    /** Someone or some app was named, only the verb was not caught: what it can have been, one touch away. */
    internal fun offers(text: String): List<Row> {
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
    private val stop get() = Button("Dayandır", true) { stopped() }
    /** Stopped before anything left. If it was understood wrongly, this is the moment to teach it. */
    private fun stopped() { val t = said; pending = ""; if (t.isEmpty()) { a.home(false); return }
        show("Dayandırdım", "“$t”. Heç nə getmədi.", close, Button("Düzünü öyrət", true) { talking.correct(t) }) }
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

    /** Someone who is no contact but has just written in the app that was named, like a friend on Instagram. */
    private fun stranger(c: Command.Message): Boolean {
        if (c.at != null || c.text.isEmpty() || c.who.isEmpty()) return false
        val t = Inbox.of(c.who, Inbox.talks(InboxReader.notes()).filter { it.app == c.app && !it.group }, memory.map(), phone.contacts()).singleOrNull() ?: return false
        answer(t, c.text); return true
    }

    /** [app]: the one that was said. Otherwise the one this person is always written to in, or where they have just written, or where they can be found. */
    private fun message(p: Person, text: String, at: When.Found?, said: String, app: String = "") {
        if (app.isNotEmpty()) memory.way(p.name, app)
        val use = app.ifEmpty { memory.way(p.name) }
        if (at != null) { schedule(p, text, at.at, at.other, said, use); return }
        // A notification from this person can be answered as it is, without opening anything.
        val talk = (talks + Inbox.talks(InboxReader.notes())).firstOrNull { !it.group && (app.isEmpty() || it.app == app) && Az.fold(it.name) == Az.fold(p.name) && InboxReader.canReply(it.last.key) }
        if (talk != null) answer(talk, text) else write(p, text, said, use)
    }

    /** The apps [p] can be written to in, the best first. */
    private fun ways(p: Person, use: String): List<Way> {
        val known = phone.reach(p).keys; val here = phone.installed()
        val first = Ways.of(use)?.takeIf { it in here || (it.name == Ways.TELEGRAM && Tele.ready(a)) }
        return (listOfNotNull(first) + here.filter { it in known } + here.filter { known.isEmpty() && it.name == Ways.WHATSAPP } + listOfNotNull(Ways.of(Ways.TELEGRAM)?.takeIf { Tele.ready(a) }) + listOfNotNull(Ways.of(Ways.SMS))).distinct()
    }

    private fun write(p: Person, text: String, said: String, use: String) {
        if (use.isNotEmpty() && Ways.of(use)?.let { w -> phone.pkg(w) == null && w.packages.isNotEmpty() && !(w.name == Ways.TELEGRAM && Tele.ready(a)) } == true) {
            val other = ways(p, "").firstOrNull()
            show("$use tapılmadı", "Telefonda $use quraşdırılmayıb.", *listOfNotNull(close, other?.let { Button("${it.name} ilə", true) { memory.way(p.name, it.name); write(p, text, said, it.name) } }).toTypedArray()); a.speak("$use tapılmadı"); return
        }
        val all = ways(p, use); val w = all.firstOrNull() ?: return say("Yazmağa app tapılmadı", "Telefonda mesaj app-ı yoxdur.")
        // Only where nothing was said: the other ways stand there, one touch away, and the choice stays for this person.
        val rows = if (use.isNotEmpty()) emptyList() else all.drop(1).filter { it.name != Ways.SMS }.take(2).map { o -> Row("${o.name} ilə", "həmişə") { memory.way(p.name, o.name); write(p, text, said, o.name) } }
        if (w.name == Ways.TELEGRAM && Tele.ready(a)) { telegram(p, text, said, rows); return }
        if (w.name == Ways.WHATSAPP) { whatsApp(p, text, said, rows); return }
        val (go, far) = phone.way(w, p, text) ?: return say(if (w.name == Ways.MAIL) "E-poçt ünvanı yoxdur" else "${w.name} bu adam üçün açılmadı", p.name)
        ringTo(p, text, w.name, said, rows, when (far) { Phone.Far.READY -> "Mətn hazır gəlir, göndəri ${w.name}-da sən basırsan."; Phone.Far.COPIED -> "${w.name} mətni özü qəbul etmir, kopyalayıram: söhbətdə yapışdır."; Phone.Far.PICK -> "${w.name} adamı özü soruşur: ${short(p.name)} seç, mətn hazırdır." }, 1800.0) {
            if (far == Phone.Far.COPIED) copy(text); this.go(go)
        }
    }
    internal fun copy(t: String) = a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("mesaj", t))

    private fun ringTo(p: Person, text: String, app: String, said: String, rows: List<Row>, note: String, ms: Double, then: () -> Unit) {
        val b = if (said.isEmpty()) arrayOf(stop) else arrayOf(wrong(said) { q, s -> write(q, text, s, app) }, stop)
        show("“$text”", "Kimə: ${p.name}, $app. $note", *b, rows = rows)
        ui.center(short(p.name), app)
        a.speak(if ("özüm" in note) "${p.name} üçün göndərirəm" else "${p.name} üçün hazırdır")
        closeRing(if (rows.isEmpty()) ms else ms + 900, then)
    }

    private fun telegram(p: Person, text: String, said: String, rows: List<Row>) {
        val digits = People.whatsApp(p.number) ?: return say("Nömrə Telegram üçün uyğun deyil", "${p.name}: ${p.number}")
        ringTo(p, text, Ways.TELEGRAM, said, rows, "Halqa bağlananda özüm göndərirəm.", 2400.0) {
            show("Göndərirəm", "${p.name}, Telegram"); val mine = a.turn
            a.animate(60_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 30) % 1.0)) })
            Tele.send(a, digits, text) { ok, why ->
                if (mine != a.turn) { if (!ok) Notice.toSend(a, Plan(90_000 + (System.currentTimeMillis() % 9000).toInt(), Plan.Kind.MESSAGE, System.currentTimeMillis(), p.name, p.number, text, Ways.TELEGRAM), true); return@send }
                a.rest()
                if (ok) { a.sound.done(); done("Göndərildi", "${p.name}, Telegram: “$text”") }
                else { show("Göndərilmədi", why, close, Button("Telegram-da aç", true) { phone.way(Ways.of(Ways.TELEGRAM)!!, p, text)?.let { go(it.first) } ?: say("Telegram tapılmadı") }); a.speak("Göndərilmədi") }
            }
        }
    }

    /** Sends through the notification's own reply. */
    private fun answer(t: Inbox.Talk, text: String) {
        if (!InboxReader.canReply(t.last.key)) {
            val p = (People.find(t.name, memory.map(), phone.contacts()) as? People.Found.One)?.person
            if (p != null && Ways.of(t.app) != null && !t.group) write(p, text, "", t.app)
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

    private fun whatsApp(p: Person, text: String, said: String, rows: List<Row> = emptyList()) {
        val app = phone.whatsApp ?: return say("WhatsApp tapılmadı", "Telefonda WhatsApp quraşdırılmayıb.")
        val digits = People.whatsApp(p.number) ?: return say("Nömrə WhatsApp üçün uyğun deyil", "${p.name}: ${p.number}")
        val alone = sender.on
        val b = if (said.isEmpty()) arrayOf(stop) else arrayOf(wrong(said) { q, s -> whatsApp(q, text, s) }, stop)
        show("“$text”", "Kimə: ${p.name}. " + if (alone) "Halqa bağlananda özüm göndərirəm." else "Göndəri WhatsApp-da sən basırsan.", *b, rows = rows)
        ui.center(short(p.name), "WhatsApp")
        a.speak(if (alone) "${p.name} üçün göndərirəm" else "${p.name} üçün hazırdır")
        closeRing((if (alone) 3000.0 else 1800.0) + if (rows.isEmpty()) 0 else 900) { if (alone) sender.expect(app, p.name, digits, text); go(phone.chat(app, digits, text)) }
    }

    private fun schedule(p: Person, text: String, at: LocalDateTime, other: LocalDateTime?, said: String, use: String = "") {
        val w = ways(p, use).firstOrNull() ?: return say("Yazmağa app tapılmadı", "Telefonda mesaj app-ı yoxdur.")
        val digits = People.whatsApp(p.number) ?: if (w.byNumber && w.name != Ways.SMS) return say("Nömrə ${w.name} üçün uyğun deyil", "${p.name}: ${p.number}") else ""
        val t = When.say(at, now())
        show("“$text”", "${p.name}, $t, ${w.name}", *(if (said.isEmpty()) arrayOf(stop) else arrayOf(wrong(said) { q, s -> schedule(q, text, at, other, s, use) }, stop)),
            rows = other?.takeIf { it > now() }?.let { o -> listOf(Row("Yox, ${When.say(o, now())}", "dəyiş") { schedule(p, text, o, at, said, use) }) }.orEmpty())
        ui.center("%02d:%02d".format(at.hour, at.minute), short(p.name))
        a.speak("${p.name}, $t")
        closeRing(4200.0) {
            fun here(why: String = "") {
                Plans.add(a, Plan.Kind.MESSAGE, Notice.ms(at), p.name, p.number, text, w.name)
                done("Yadımdadır", "${p.name}, $t: “$text”\n$why" + if (sender.on && w.name == Ways.WHATSAPP) "Telefon o vaxt açıq olsa, özüm göndərəcəyəm. Kilidli olsa, bildiriş gələcək, bir dəfə toxunacaqsan." else "O vaxt ondan gələn mesaj bildirişdə olsa, özüm göndərəcəyəm. Yoxsa bildiriş gələcək, bir dəfə toxunacaqsan.")
            }
            // Telegram's own server keeps it until then. Under half a minute it would only be late.
            if (w.name != Ways.TELEGRAM || !Tele.ready(a) || Notice.ms(at) - System.currentTimeMillis() < 30_000) { here(); return@closeRing }
            show("Telegram-a verirəm", "${p.name}, $t"); val mine = a.turn
            a.animate(60_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 30) % 1.0)) })
            val ms = Notice.ms(at)
            Tele.later(a, digits, text, ms) { mark, why ->
                // Also when the screen has gone meanwhile, nothing is lost.
                if (mine != a.turn) { Plans.add(a, Plan.Kind.MESSAGE, ms, p.name, p.number, text, w.name, mark.orEmpty()); return@later }
                a.rest()
                if (mark == null) here("$why ") else { Plans.add(a, Plan.Kind.MESSAGE, ms, p.name, p.number, text, w.name, mark); done("Yadımdadır", "${p.name}, $t: “$text”\nTelegram vaxtında özü göndərəcək, telefon sönülü olsa da.") }
            }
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
        if (all.isEmpty()) { done("Heç nə qaçırmamısan", "Heç bir app-da oxunmamış mesaj bildirişi yoxdur.", before + "Heç nə qaçırmamısan"); return@reading }
        show(Inbox.names(all), hintFor(all), rows = talkRows(all))
        val mine = a.turn
        a.speak(before + Inbox.aloud(all)) { if (mine == a.turn) stay() }
    }
    private fun hintFor(all: List<Inbox.Talk>) = all.firstOrNull { !it.group && it.name.all { c -> c.isLetter() || c == ' ' } }?.let { "Cavab üçün de: “${Az.dative(it.name.split(' ').first())} yaz ki…”" } ?: if (all.any { !it.group }) "Cavab üçün adına toxun." else ""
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

    internal fun ask(i: Intent, code: Int) = a.leaveFor { a.startActivityForResult(i, code) }

    // ---- later ----

    internal fun askWhen(question: String, note: String, then: (LocalDateTime, LocalDateTime?) -> Unit) {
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

    /** "Hər gün səhər 9-da xatırlat ki…" */
    private fun repeat(c: Command.Remind) {
        if (c.text.isEmpty()) { show("Nəyi xatırladım?"); val mine = a.turn; a.speak("Nəyi xatırladım?") { if (mine == a.turn) a.listen { repeat(c.copy(text = it)) } }; return }
        if (c.at == null) { askWhen("Saat neçədə?", "“${c.text}”, ${Skills.sayDays(c.every)}") { t, _ -> repeat(c.copy(at = When.Found(Skills.first(t, c.every), emptySet()))) }; return }
        Plans.add(a, Plan.Kind.REMIND, Notice.ms(c.at.at), text = c.text, every = c.every); val t = "${Skills.sayDays(c.every)} %02d:%02d".format(c.at.at.hour, c.at.at.minute)
        done("Xatırladacağam", "$t: “${c.text}”. Dayandırmaq üçün “gözləyənlər” de.", "$t xatırladacağam")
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
            show(p.who, "“${p.text}”", Button("Sil") { Notice.done(a, p.id); plans() }, Button("Göndər", true) { Notice.done(a, p.id); write(Person(1, p.who, p.number), p.text, "", p.way.ifEmpty { Ways.WHATSAPP }) })
        } } + all.map { p ->
            val t = When.say(Notice.time(p.at), now())
            when (p.kind) {
                Plan.Kind.MESSAGE -> Row("${p.who}${if (p.way.isEmpty()) "" else ", " + p.way}\n“${p.text}”", t) { plan(p) }
                Plan.Kind.REMIND -> Row(p.text, if (p.every.isEmpty()) t else Skills.sayDays(p.every) + " " + t.takeLast(5)) { plan(p) }
                Plan.Kind.STUDY -> Row("Dərs rejimi bitir", t) { plan(p) }
                Plan.Kind.NIGHT -> Row("Gecə sakitliyi bitir", t) { plan(p) }
                Plan.Kind.WAIT -> Row("${p.who} yazanda de", "$t-dək") { plan(p) }
            }
        })
    }

    private fun plan(p: Plan) {
        /** What Telegram already holds is taken back there first. */
        fun back(then: () -> Unit) {
            if (p.mark.isEmpty()) { then(); return }
            show("Telegram-dan geri alıram", "${p.who}: “${p.text}”"); val mine = a.turn
            Tele.cancel(a, p.mark, p.text) { ok, why -> if (mine != a.turn) { if (ok) Plans.take(a, p.id); return@cancel }; if (ok) then() else { show("Geri ala bilmədim", "$why Telegram-da söhbəti açıb planlaşdırılmış mesajı özün silə bilərsən.", Button("Geri") { plans() }, Button("Siyahıdan çıxar", true) { Plans.take(a, p.id); plans() }); a.speak("Geri ala bilmədim") } }
        }
        fun again(at: Long = p.at, text: String = p.text) = back {
            if (Plans.take(a, p.id) != null) { if (p.mark.isNotEmpty()) { schedule(Person(1, p.who, p.number), text, Notice.time(at), null, "", p.way); return@back }; Plans.add(a, p.kind, at, p.who, p.number, text, p.way, every = p.every) }; plans() }
        val editable = p.kind == Plan.Kind.MESSAGE || p.kind == Plan.Kind.REMIND
        show(if (p.kind == Plan.Kind.MESSAGE) p.who else if (p.kind == Plan.Kind.REMIND) "Xatırlatma" else "Dayandırılsın?", (if (editable) "“${p.text}”\n" else "") + When.say(Notice.time(p.at), now()),
            Button("Qalsın") { plans() }, Button("Sil", true) { back { Plans.take(a, p.id); if (p.kind == Plan.Kind.STUDY || p.kind == Plan.Kind.NIGHT) Quiet.end(a); InboxReader.loosen(a); plans() } },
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

    internal fun remember(text: String) {
        if (text.isEmpty()) { show("Nəyi yadımda saxlayım?"); val mine = a.turn; a.speak("Nəyi yadımda saxlayım?") { if (mine == a.turn) a.listen { remember(it) } }; return }
        memory.facts(memory.facts() + Fact(text, System.currentTimeMillis()))
        done("Yadımda saxladım", "“$text”")
    }

    internal fun recall(question: String, askAgain: Boolean) {
        val f = Facts.find(question, memory.facts())
        // Nothing of the user's own was told about it: then it is a question about the world, or talk.
        if (f.isEmpty() && talking.small(question)) return
        if (f.isEmpty()) { if (Lookup.asks(question)) talking.world(question) else if (memory.facts().isNotEmpty() && Az.words(question).map(Az::fold).any { it.endsWith("um") || it.endsWith("im") || it.startsWith("qoy") || it.startsWith("ver") || it.startsWith("yad") }) { show("Bunu mənə deməmisən", "“$question”. De: “Yadında saxla, …”, bir də unutmaram."); a.speak("Bunu mənə deməmisən") } else if (guessed || !mind.ready) talking.talk(question) else talking.take(question, askAgain); return }
        val day = When.day(Notice.time(f[0].at), now())
        show("“${f[0].text}”", "${day.replaceFirstChar { it.uppercase() }} demisən.", close, rows = f.drop(1).take(5).map { Row(it.text, When.day(Notice.time(it.at), now())) { fact(it) } })
        a.speak(f[0].text)
    }
    private fun fact(f: Fact) = show("“${f.text}”", When.say(Notice.time(f.at), now()), Button("Qalsın") { facts() }, Button("Unut", true) { memory.facts(memory.facts() - f); facts() })
    internal fun facts() { val all = memory.facts().reversed(); show("Yadımda saxladıqlarım", if (all.isEmpty()) "Hələ heç nə. De: “Yadında saxla, …”" else "", back(), rows = all.take(100).map { f -> Row(f.text, When.day(Notice.time(f.at), now())) { fact(f) } }) }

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
        if (channel == null) { addAccount("YouTube kanalının linkini və ya adını yaz."); return }
        show("Baxıram", channel)
        val mine = a.turn
        a.animate(20_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 12) % 1.0)) })
        Views.load(channel, memory.views) { r ->
            if (mine != a.turn) return@load
            a.rest()
            if (r.videos.isEmpty()) { show("Kanalı oxuya bilmədim", r.problem, close, Button("Kanalı dəyiş", true) { addAccount("YouTube kanalının linkini və ya adını yaz.") }); return@load }
            memory.views = r.keep
            val total = r.videos.sumOf { it.views }; val more = r.videos.sumOf { it.more }
            show("${Views.spaced(total)} baxış", "${r.name}, son ${r.videos.size} video" + if (r.first) "" else if (more > 0) ". ${r.since} baxandan bəri +${Views.spaced(more)}" else ". ${r.since} baxandan bəri dəyişməyib",
                rows = r.videos.map { v -> Row(v.title, Views.spaced(v.views) + if (v.more > 0) "  +${Views.spaced(v.more)}" else "") { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${v.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
            val top = r.videos.maxBy { if (r.first) it.views else it.more }
            a.speak("Son ${r.videos.size} videoda $total baxış" + (if (!r.first && more > 0) ", $more yeni. Ən çox: ${top.title}" else ""))
        }
    }

    // ---- own pages, and the apps that carry messages: one place for all ----

    fun accounts(site: String = "") {
        val all = Pages.all(a).filter { site.isEmpty() || it.site == site }
        if (all.isEmpty() && site.isNotEmpty()) { addAccount("$site hesabının linkini və ya adını yaz."); return }
        val got = HashMap<Account, Pages.Look>(); var tube: Views.Result? = null
        fun spaced(n: Long) = Views.spaced(n)
        fun note(x: Account): String {
            val news = InboxReader.count(Sites.of(x.site)?.packages.orEmpty()).let { if (it > 0) "$it bildiriş" else "" }
            if (x.site == Sites.YOUTUBE) return tube?.let { t -> if (t.videos.isEmpty()) "oxunmadı" else spaced(t.videos.sumOf { it.views }) + " baxış" + t.videos.sumOf { it.more }.let { if (it > 0) "  +${spaced(it)}" else "" } } ?: "…"
            if (!Pages.readable(a, x)) return news.ifEmpty { "aç" }
            val l = got[x] ?: return "…"
            return l.stat?.let { "${spaced(it.main)} ${it.word}" + if (l.more > 0) "  +${spaced(l.more)}" else if (l.more < 0) "  −${spaced(-l.more)}" else "" } ?: l.problem.ifEmpty { "aç" }
        }
        fun draw(stay: Boolean = true) = ui.rows((if (site.isEmpty()) listOf(Row("Mesaj yaza bildiyim app-lar", "bax") { carriers() }) else emptyList()) + all.map { x -> Row("${x.site}\n${x.name}", note(x)) { if (x.site == Sites.YOUTUBE) views() else account(x, got[x]) } } + (if (site.isEmpty()) listOf(Row("Hesab əlavə et", "link və ya ad") { addAccount() }) else emptyList()), stay)
        show(if (site.isEmpty()) "Hesabların" else site, if (all.isEmpty()) "Hələ boşdur. Bir link kifayətdir, hansı sayt olduğunu özüm tanıyıram." else ""); draw(false); used()
        if (all.isEmpty()) return
        val mine = a.turn; var waits = 1 + if (all.any { it.site == Sites.YOUTUBE }) 1 else 0
        a.animate(30_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 15) % 1.0)) })
        fun over() { if (--waits > 0 || mine != a.turn) return
            a.rest()
            val news = all.mapNotNull { x -> if (x.site == Sites.YOUTUBE) tube?.videos?.sumOf { it.more }?.takeIf { it > 0 }?.let { "YouTube-da $it yeni baxış" } else got[x]?.takeIf { it.more > 0 }?.let { "${x.site}: ${it.more} artıb" } }
            ui.sub.text = if (news.isEmpty()) "" else "Son baxandan bəri artanlar + ilə yazılıb."
            a.speak(if (news.isEmpty()) "Hesabların buradadır" else news.take(3).joinToString(". ")) }
        all.firstOrNull { it.site == Sites.YOUTUBE }?.let { Views.load(memory.channel ?: it.name, memory.views) { t -> if (t.videos.isNotEmpty()) memory.views = t.keep; if (mine == a.turn) { tube = t; draw(); over() } } }
        Pages.look(a, all.filter { it.site != Sites.YOUTUBE && Pages.readable(a, it) }, { l -> if (mine == a.turn) { got[l.account] = l; draw() } }) { over() }
    }

    private fun account(x: Account, l: Pages.Look?) {
        val s = l?.stat
        show(if (s != null) "${Views.spaced(s.main)} ${s.word}" else x.site, listOf("${x.site}, ${x.name}", s?.more.orEmpty(), if (s != null && l.more != 0L) "Son baxandan bəri ${if (l.more > 0) "+" else "−"}${Views.spaced(kotlin.math.abs(l.more))}" else "", if (s == null) l?.problem.orEmpty().ifEmpty { if (x.site == Sites.WEB) "" else "${x.site} rəqəmləri kənar app-a vermir. Səhifəni açıram, bildirişlərini sayıram." } else "").filter { it.isNotEmpty() }.joinToString("\n"),
            Button("Geri") { accounts() }, Button("Aç", true) { go(phone.page(x)) },
            rows = listOfNotNull(if (x.site == Sites.INSTAGRAM && s == null) Row("Rəqəmləri də göstər", "açar lazımdır") { instagramHelp() } else null, Row("Bu hesabı siyahıdan çıxar") { Pages.drop(a, x); accounts() }))
    }

    /** One line for everything: the place is recognised from what is written. */
    fun addAccount(ask: String = "", hint: String = if ("YouTube" in ask) Sites.YOUTUBE else "") {
        askLine("Hansı hesab?", ask.ifEmpty { "Profilinin linkini yapışdır və ya yaz: “instagram cahangir”. Hansı sayt olduğunu özüm tanıyıram. Parol lazım deyil." }, "Link və ya ad") { t -> added(t, hint) }
    }
    fun added(t: String, hint: String = "") {
        // Asked for while the views were wanted: on to the views.
        fun on() = if (hint == Sites.YOUTUBE) views() else accounts()
        when (val f = Sites.read(t)) {
            is Sites.Seen.One -> { Pages.add(a, f.account); on() }
            is Sites.Seen.Name -> if (hint.isNotEmpty()) { Pages.add(a, Account(hint, f.name)); on() } else show("“${f.name}” haradadır?", "", close, rows = Sites.all.map { s -> Row(s.name) { Pages.add(a, Account(s.name, f.name)); accounts() } })
            is Sites.Seen.TelegramKey -> { Tele.key(a, f.id, f.hash); telegramEnter() }
            is Sites.Seen.InstagramKey -> { show("Yoxlayıram", "Instagram"); val mine = a.turn; Pages.instagramKey(a, f.token) { x -> if (mine != a.turn) return@instagramKey; if (x != null) accounts() else show("Instagram açarı qəbul etmədi", "Açarı bütöv kopyaladığına bax.", close, Button("Yenidən", true) { addAccount() }) } }
            Sites.Seen.NotAPage -> show("Bu, profil linki deyil", "Profilini aç, “Paylaş” düyməsindən linki kopyala.", close, Button("Yenidən", true) { addAccount(if (hint.isEmpty()) "" else "$hint hesabının linkini və ya adını yaz.") })
            Sites.Seen.Nothing -> show("Tanımadım", "Link yapışdır və ya belə yaz: “tiktok cahangir”.", close, Button("Yenidən", true) { addAccount() })
        }
    }

    private fun instagramHelp() = show("Instagram rəqəmləri", "Instagram onları yalnız Professional hesaba və öz açarı ilə verir. Açar Meta-nın developer saytında alınır: app yarat, Instagram API bölməsində öz hesabına “Generate token” bas. Açarı kopyalayıb “Hesab əlavə et” sətrinə yapışdır.",
        Button("Geri") { accounts() }, Button("Sayta get", true) { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.facebook.com/apps/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })

    /** What can be done in each messaging app on this phone, said as it is. */
    private fun carriers() {
        show("Mesajların", "“Camala yaz” deyəndə app-ı özüm seçirəm: kontaktın harada varsa, ora. Adını da deyə bilərsən: “Camala Telegram-dan yaz ki…”. Gələn mesaja cavabı hər app-da özüm göndərirəm.", Button("Geri") { accounts() }, rows = phone.installed().filter { it.name != Ways.MAIL }.map { w ->
            Row(w.name, when (w.name) { Ways.TELEGRAM -> if (Tele.ready(a)) "özüm göndərirəm" else "qoş"; Ways.WHATSAPP -> if (sender.on) "özüm göndərirəm" else "sən toxunursan"; Ways.SMS -> "mətni hazırlayıram"; else -> "cavab, açmaq" }) {
                when (w.name) { Ways.TELEGRAM -> telegramScreen(); Ways.WHATSAPP -> senderScreen()
                    else -> show(w.name, if (w.name == Ways.SMS) "Mətni hazır açıram, göndəri sən basırsan, çünki SMS pulludur. Bank və mağaza kodlarını oxumuram." else "Gələn mesaja bildirişdən özüm cavab verirəm. Yeni mesajda ${w.name}-ı mətnlə açıram, qalanını sən edirsən: ${w.name} kənar app-a bundan artığını vermir.", Button("Geri") { carriers() }) } } })
    }

    // ---- Telegram ----

    private val toCarriers get() = Button("Geri") { Tele.giveUp(); carriers() }
    private fun telegramScreen() {
        if (Tele.ready(a)) { show("Telegram qoşulub", "${Tele.who(a)}. Mesajı özüm göndərirəm, dediyin saatda da, telefon kilidli və ya sönülü olsa belə. Söhbətlərini oxumuram, yalnız göndərəndə qoşuluram.", Button("Geri") { carriers() }, rows = listOf(Row("Telegram-dan çıx") { show("Çıxıram", ""); val mine = a.turn; Tele.leave(a) { if (mine == a.turn) carriers() } })); return }
        if (Tele.hasKey(a)) { telegramEnter(); return }
        show("Telegram-ı qoş", "Onda mesajı heç nəyə toxunmadan, telefon kilidli olanda da göndərirəm. Telegram buna icazə verir, yalnız pulsuz açar istəyir:\n\n1. Sayta nömrənlə gir, “API development tools” aç.\n2. Formu doldur, adı Cahangir olsun.\n3. api_id və api_hash-i kopyala, bura yapışdır.",
            toCarriers, Button("Açarı yapışdır", true) { askLine("Telegram açarı", "api_id və api_hash, ikisini bir sətirdə.", "1234567 0123abc…") { t -> val k = Sites.read(t); if (k is Sites.Seen.TelegramKey) { Tele.key(a, k.id, k.hash); telegramEnter() } else show("Açarı tanımadım", "api_id rəqəmdir, api_hash 32 işarədir. İkisini birlikdə yapışdır.", toCarriers, Button("Yenidən", true) { telegramScreen() }) } },
            rows = listOf(Row("Telegram-ın saytı", "my.telegram.org") { a.away = true; try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://my.telegram.org/apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }))
    }
    private fun telegramEnter() { show("Telegram-a qoşuluram", ""); val mine = a.turn; Tele.enter(a) { ask, why -> if (mine == a.turn) telegramNext(ask, why) } }
    private fun telegramNext(ask: Tele.Ask, why: String) {
        a.rest()
        fun wait(go: ((Tele.Ask, String) -> Unit) -> Unit) { show("Gözlə", "Telegram"); val mine = a.turn; go { x, w -> if (mine == a.turn) telegramNext(x, w) } }
        val wrong = if (why.isEmpty()) "" else "$why\n"
        when (ask) {
            Tele.Ask.READY -> { a.sound.done(); show("Telegram qoşuldu", "${Tele.who(a)}. İndi “Telegram-dan … yaz ki…” desən, özüm göndərirəm.", Button("Yaxşı", true) { carriers() }); a.speak("Telegram qoşuldu") }
            Tele.Ask.PHONE -> askLine("Telegram nömrən", wrong + "Ölkə kodu ilə. Yalnız Telegram-a gedir.", "+994…") { t -> wait { Tele.phone(a, People.whatsApp(t)?.let { "+$it" } ?: t.trim(), it) } }.also { ui.rows(listOf(Row("Açarı dəyiş") { Tele.giveUp(); Tele.forget(a); telegramScreen() })) }
            Tele.Ask.CODE -> { a.away = true; askLine("Telegram kodu", wrong + if (Tele.codeInApp) "Kod Telegram app-ına gəldi. Onu heç kimə vermə, yalnız bura yaz." else "Kod gəldi, bura yaz.", "Kod") { t -> wait { Tele.code(a, t.filter(Char::isDigit), it) } } }
            Tele.Ask.PASSWORD -> { askLine("Telegram parolu", wrong + "İki addımlı giriş parolun. Saxlamıram, yalnız Telegram-a gedir." + if (Tele.hint.isEmpty()) "" else "\nİpucu: ${Tele.hint}", "Parol") { t -> wait { Tele.password(a, t, it) } }; ui.secret(true) }
            Tele.Ask.OTHER -> show("Telegram qoşulmadı", why, toCarriers, Button("Yenidən", true) { telegramEnter() }, rows = listOf(Row("Başqa açar yapışdır") { Tele.forget(a); telegramScreen() }))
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
        // "Cahangirdən soruş" on marked words or on a picture.
        if (i?.action == Intent.ACTION_PROCESS_TEXT || (i?.action == Intent.ACTION_SEND && i.component?.className.orEmpty().endsWith("ToAsk"))) {
            val t = i?.getCharSequenceExtra(if (i.action == Intent.ACTION_SEND) Intent.EXTRA_TEXT else Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty(); val u = i?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == "content" }
            a.intent = Intent(); ui.words(true); a.rest(); if (u != null) Asked(a, this).picture(u) else Asked(a, this).words(t); return true
        }
        if (i?.action == Intent.ACTION_SEND) {
            val uri = i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == "content" } ?: run {
                val t = s(Intent.EXTRA_TEXT); val f = Sites.read(t); a.intent = Intent(); ui.words(true); a.rest()
                if (f is Sites.Seen.One) show(f.account.site, "${f.account.name}. Bu, sənin hesabındır? Hesablarına əlavə edim?", close, Button("Əlavə et", true) { added(t) }) else show("Bu, profil linki deyil", "Profilinin linkini paylaş.", close)
                return true
            }
            a.intent = Intent(); ui.words(true); Pc(a, this).put(uri); return true
        }
        if (i?.getStringExtra("key") != memory.key) return false
        when (i.action) {
            Notice.SEND -> {
                a.intent = Intent(); ui.words(true); a.rest()
                Notice.done(a, i.getIntExtra("id", 0))
                val p = Person(1, s("who"), s("number"))
                write(p, s("text"), "", s("way").ifEmpty { Ways.WHATSAPP })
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
            WRITE -> { val f = again; again = null; if (Settings.System.canWrite(a)) f?.invoke() ?: a.home(false) else a.home(false) }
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

    private val groups = listOf(
        "Söhbət və suallar" to listOf("Salam, necəsən?", "Bu gün çox yoruldum", "Nizami Gəncəvi kimdir?", "Fotosintez nədir?", "Zarafat danış", "İngiliscəyə tərcümə elə: sabah görüşək"),
        "Günün" to listOf("Günüm necədir?", "Sabah hava necə olacaq?", "Sabah nə işim var?", "Cümə saat 3-ə təqvimə görüş yaz", "Yeni ilə neçə gün qalıb?"),
        "Zəng və mesaj" to listOf("Camala yaz ki, 10 dəqiqəyə çatıram", "Mamama zəng elə", "Ayselə ad günü təbriki yaz", "00:00-da Camala yaz ki, ad günün mübarək", "Camala Telegramdan yaz ki, salam", "Nə qaçırmışam?", "Camal yazanda mənə de"),
        "Yaddaş və siyahı" to listOf("Yadında saxla, kitabı Camala verdim", "Kitab kimdədir?", "Siyahıya süd və çörək yaz", "Siyahıda nə var?", "Hər gün səhər 9-da xatırlat ki, su iç", "15 dəqiqə sonra xatırlat ki, çayı söndür", "5 dəqiqəlik taymer qoy"),
        "Telefon" to listOf("Növbəti mahnı", "Səsi azalt", "Parlaqlığı 40 faiz elə", "Batareya neçə faizdir?", "Selfi çəkək", "28 May metrosuna yol göstər", "YouTube-da Arduino axtar", "Fənəri yandır"),
        "Hesab və pul" to listOf("100 dollar neçə manatdır?", "15 vur 12", "300-ün 20 faizi"),
        "Dərs" to listOf("40 dəqiqə dərsə başlayıram", "Dərsi bitir"),
        "Hesabların" to listOf("YouTube baxışlarım", "Hesablarıma bax"),
        "Kompüter" to listOf("Fizika faylını kompüterdən gətir", "Kompüterdə Word aç", "Kompüteri kilidlə", "Kompüterdə səsi azalt"),
        "Məni öyrət" to listOf("Səhv başa düşdün", "Məni necə tanıyırsan?", "Nə öyrənmisən?", "Evə gedirəm deyəndə 5 dəqiqəlik taymer qoy, sonra musiqini dayandır"))
    private val examples = groups.flatMap { it.second }

    fun hint(): String = "Məsələn: “${examples[(System.currentTimeMillis() / 60_000 % examples.size).toInt()]}”"
    fun help() { show("Belə deyə bilərsən", "Sözbəsöz demək lazım deyil. Başqa app-da söz seçib və ya şəkil paylaşıb “Cahangirdən soruş” da edə bilərsən.", rows = groups.map { (g, l) -> Row(g, l[0]) { part(g, l) } }); a.speak("Belə deyə bilərsən") }
    private fun part(g: String, l: List<String>) { show(g, "", Button("Geri") { help() }, rows = l.map { e -> Row(e) { show("“$e”", "Adı, vaxtı və sözləri öz istədiyin kimi dəyiş.", Button("Geri") { part(g, l) }) } }) }

    private fun back() = Button("Geri") { settings() }

    fun settings() {
        val names = memory.names()
        show("Ayarlar", rows = a.todo().filter { it.note != "qoş" } + listOfNotNull(
            Row("Nə edə bilirəm", "bax") { help() },
            Row("Səni necə tanıyıram", "${memory.facts().size + learned.lessons().size}") { talking.know(back()) },
            Row("Hesablarım və mesajlar", Pages.all(a).size.let { if (it == 0) "əlavə et" else "$it" }) { accounts() },
            Row("Gözləyənlər", "${Plans.all(a).size + Plans.due(a).size}") { plans() },
            Row("Mənim sözlərim", "${memory.phrases().size}") { phrases() },
            Row("Tanıdığım adlar", "${names.size}") { names() },
            Row("Uzun giriş", listOf("gündə bir dəfə", "hər dəfə", "heç vaxt")[memory.opening]) { memory.opening = (memory.opening + 1) % 3; settings() },
            Row("Açan nömrə", memory.number) { number() },
            Row("Səsli cavab", if (memory.speaks) "yanılı" else "sönülü") { memory.speaks = !memory.speaks; settings() },
            if (InboxReader.allowed(a)) Row("Açılanda kim yazıb", listOf("demə", "yalnız göstər", "adları de")[memory.news]) { memory.news = (memory.news + 2) % 3; settings() }
            else Row("Mənə kim yazıb", "qoş") { memory.noInbox = false; askInbox() },
            Row("Dərsdə açılacaq fayl", memory.studyFile?.second ?: "seç") { pickFile() },
            Row("Telefondakı AI", mind.state()) { mindScreen() },
            Row("Daha güclü söhbət", if (talking.strong.on) "Gemini" else "sönülü") { talking.strongScreen(back()) },
            Row("Kompüter", if (memory.pc == null) "qoş" else "qoşulub") { Pc(a, this).screen() },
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
    internal fun mindScreen() = mind.screen(this, ::screen, back())
    private fun senderScreen() = sender.screen(::screen, Button("Geri") { carriers() })

    companion object { const val INBOX = 11; const val QUIET = 12; const val FILE = 13; const val WRITE = 14 }
}
