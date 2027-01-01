package com.cahangir.asistan

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextWatcher
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.cahangir.asistan.core.Apps
import com.cahangir.asistan.core.Command
import com.cahangir.asistan.core.Commands
import com.cahangir.asistan.core.Inbox
import com.cahangir.asistan.core.Motion
import com.cahangir.asistan.core.People
import com.cahangir.asistan.core.Person
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row

/**
 * Opens, greets, listens to one sentence, does it and goes away. Leaving the screen ends it: nothing of it keeps running.
 */
class MainActivity : Activity() {
    private lateinit var ui: Screen
    private lateinit var phone: Phone
    private lateinit var memory: Memory
    private lateinit var ear: Ear
    private lateinit var voice: Voice
    private lateinit var sound: Sound
    private val main = Handler(Looper.getMainLooper())

    private var motion: Run? = null
    /** Counts what is on the screen; an answer that belongs to an earlier screen is dropped. */
    private var turn = 0
    private var opening = false
    /** Set while another screen works for us (permission, contact picker); leaving for it does not end the assistant. */
    private var away = false
    private var picking: ((Person) -> Unit)? = null
    /** Set while the typing line searches the contacts. */
    private var searching: ((String) -> Unit)? = null
    private var waveLevel = 0f
    /** Reading 200 names takes a moment, so it is done while the opening plays. */
    private val apps = java.util.concurrent.FutureTask { phone.apps() }
    private val back = OnBackInvokedCallback { home(listen = false) }
    private var backOn = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        seenAt = SystemClock.elapsedRealtime()
        phone = Phone(this); memory = Memory(this); ear = Ear(this); voice = Voice(this); sound = Sound(this)
        window.setDecorFitsSystemWindows(false)
        ui = Screen(this)
        setContentView(ui)
        ui.setOnApplyWindowInsetsListener { _, i ->
            val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); val k = i.getInsets(WindowInsets.Type.ime())
            ui.insetTop = s.top; ui.insetBottom = maxOf(s.bottom, k.bottom); ui.insetSide = maxOf(s.left, s.right); ui.requestLayout(); ui.stage.invalidate()
            WindowInsets.CONSUMED
        }
        // While it listens a touch means "that was all"; it never throws away words already heard.
        ui.touch.setOnClickListener { if (opening) skip() else if (!ear.listening) listen() else if (ear.hasWords) ear.finish() }
        ui.more.setOnClickListener { if (searching != null) home(false) else settings() }
        ui.typed.setOnEditorActionListener { v, _, _ ->
            val t = v.text.toString().trim()
            if (searching != null) hideKeyboard()
            else if (t.isNotEmpty()) { hideKeyboard(); v.setText(""); run(t) }
            true
        }
        ui.typed.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable) { searching?.invoke(s.toString()) }
        })
        ui.typed.setOnFocusChangeListener { _, on -> if (on && !opening && searching == null) { ear.stop(); voice.stop(); listened(); ui.sub.text = "Yaz, sonra Enter bas." } }
        Thread(apps).start()
        open()
    }

    /** Called again while open: it greets again. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); seenAt = SystemClock.elapsedRealtime(); open() }

    override fun onResume() { super.onResume(); seenAt = SystemClock.elapsedRealtime(); away = false }

    override fun onStart() { super.onStart(); InboxReader.open(this) {} }

    override fun onStop() {
        super.onStop()
        InboxReader.close()
        ear.stop(); voice.stop()
        if (!away && !isChangingConfigurations) finishAndRemoveTask()
    }

    override fun onDestroy() {
        turn++
        main.removeCallbacksAndMessages(null); motion?.cancel(); ear.stop(); voice.release(); sound.release()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (opening) { if (e.action == MotionEvent.ACTION_UP) skip(); return true }
        return super.dispatchTouchEvent(e)
    }

    // ---- the opening ----

    private fun open() {
        fresh(); opening = true
        ui.words(false); ui.center()
        greeting()
        val full = memory.fullOpening
        val from = if (full) 0.0 else Motion.SHORT_FROM
        val still = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        ui.stage.show(from)
        ui.post {
            if (!opening) return@post
            if (still) { skip(); return@post }
            sound.opening(from)
            var landed = false; var greeted = false
            animate((Motion.END - from) * 1000, { x ->
                val t = Motion.mix(from, Motion.END, x)
                ui.stage.show(t)
                if (!landed && t > 3.08) { landed = true; ui.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
                if (!greeted && t > Motion.GREET) { greeted = true; greet(true) }
            }) { opening = false; ui.stage.show(9.0) }
        }
    }

    private fun skip() { motion?.cancel(); opening = false; ui.stage.show(9.0); greet(false) }

    private fun greeting() {
        ui.title.text = "Buyurun, ${memory.owner}"; ui.sub.text = ""
        ui.buttons(); ui.rows(todo())
    }

    private fun greet(animate: Boolean) {
        val mine = turn
        val talks = if (memory.news > 0) Inbox.talks(InboxReader.notes()) else emptyList()
        if (talks.isNotEmpty()) ui.rows(listOf(Row(Inbox.names(talks), "bax") { inbox("", "") }) + todo())
        ui.words(true, animate)
        val new = talks.filter { it.last.at > memory.told }
        talks.maxOfOrNull { it.last.at }?.let { if (it > memory.told) memory.told = it }
        speak("Buyurun, ${memory.owner}" + if (memory.news == 2 && new.isNotEmpty()) ". ${Inbox.names(new)}." else "") { hear(mine) }
    }

    /** The microphone opens when the greeting has been said and the C has come to rest. */
    private fun hear(mine: Int) {
        if (mine != turn) return
        if (opening) { main.postDelayed({ hear(mine) }, 100); return }
        if (canListen && !ui.typed.hasFocus()) listen(greeting = true) else idle()
    }

    private val canListen get() = phone.can(Manifest.permission.RECORD_AUDIO) && ear.available
    private fun idle() { ui.sub.text = if (canListen) "Danışmaq üçün C-yə toxun." else if (todo().isNotEmpty()) "Əvvəl bunları bir dəfə hazırlayaq:" else "Nə lazımdır, yaz." }

    private fun home(listen: Boolean) {
        fresh(); ui.center(); ui.words(true); greeting(); rest()
        if (listen && canListen) listen() else idle()
    }

    /** A new screen: whatever the old one was doing stops. */
    private fun fresh() { turn++; main.removeCallbacksAndMessages(null); motion?.cancel(); ear.stop(); voice.stop(); opening = false; backWorks(false); if (searching != null) { searching = null; ui.line(); ui.typed.setText(""); hideKeyboard() } }
    private fun rest() = ui.stage.show(9.0)

    private fun backWorks(on: Boolean) {
        if (on == backOn) return
        backOn = on
        if (on) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back)
        else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
    }

    /** A clock of its own: with Android's animations switched off a ValueAnimator would end at once, and a call would go out without its ring. */
    private inner class Run(val ms: Double, val step: (Double) -> Unit, val end: () -> Unit) : Choreographer.FrameCallback {
        private var from = 0L
        private var over = false
        override fun doFrame(now: Long) {
            if (over) return
            if (from == 0L) from = now
            val x = ((now - from) / 1e6 / ms).coerceAtMost(1.0)
            step(x)
            if (over) return
            if (x < 1) Choreographer.getInstance().postFrameCallback(this) else { over = true; end() }
        }
        fun cancel() { over = true }
    }

    private fun animate(ms: Double, step: (Double) -> Unit, end: () -> Unit = {}) {
        motion?.cancel()
        motion = Run(ms, step, end).also { Choreographer.getInstance().postFrameCallback(it) }
    }

    private fun speak(text: String, then: () -> Unit = {}) { if (memory.speaks) voice.say(text, then) else main.post(then) }

    // ---- listening ----

    /**
     * Nothing has to be pressed after speaking: [Ear] notices the end of the sentence. When nothing came out of it, it listens
     * once more by itself. [ask]: a question this sentence answers; without it the sentence is a command. [none]: shown instead
     * of the usual words when nothing was heard.
     */
    private fun listen(greeting: Boolean = false, none: (() -> Unit)? = null, ask: ((String) -> Unit)? = null) {
        if (!phone.can(Manifest.permission.RECORD_AUDIO)) { askPermissions(); return }
        if (!ear.available) { ui.sub.text = "Bu telefonda səs tanıması yoxdur. Yaz."; return }
        if (greeting) { fresh(); ui.sub.text = "Dinləyirəm" } else if (ask == null) { fresh(); ui.center(); ui.buttons(); ui.rows(emptyList()); ui.title.text = "Dinləyirəm"; ui.sub.text = "" } else { voice.stop(); ear.stop() }
        ui.words(true); backWorks(true); hideKeyboard()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hearing(turn, false, false, none, ask)
    }

    private fun hearing(mine: Int, again: Boolean, google: Boolean, none: (() -> Unit)?, ask: ((String) -> Unit)?) {
        waveLevel = 0f
        // The C moves with the voice; still when it is quiet.
        var level = 0.0
        animate(30_000.0, { x -> level += (waveLevel * .36 - level) * .12; ui.stage.show(9.0, Motion.Live(wave = level, phase = x * 220)) }) { ear.finish() }
        fun once(google: Boolean) {
            motion?.cancel(); rest()
            if (ask == null) ui.title.text = "Dinləyirəm"
            ui.sub.text = "Eşitmədim, bir də de."
            // A recognizer that has just been closed answers "busy" when asked at once.
            main.postDelayed({ if (mine == turn) hearing(mine, true, google, none, ask) }, 350)
        }
        ear.start(google, object : Ear.Events {
            override fun loud(level: Float) { waveLevel = level }
            override fun partly(text: String) { if (mine == turn) { if (ask == null) { ui.title.text = text; ui.rows(emptyList()); ui.sub.text = "" } else ui.sub.text = text } }
            override fun heard(all: List<String>) {
                if (mine != turn) return
                val text = if (ask == null) Commands.best(all, ::knows) else all.firstOrNull()
                when {
                    text != null -> { listened(); if (ask != null) ask(text) else run(text, spoken = true) }
                    !again -> once(google)
                    none != null -> { listened(); none() }
                    else -> lost("Eşitmədim. C-yə toxun və ya yaz.")
                }
            }
            override fun failed(why: Int) {
                if (mine != turn) return
                if (!again && why != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { once(true); return }
                lost(when (why) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "Səsi tanımaq üçün internet lazımdır. Yaza bilərsən."
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Telefonun səs tanıması azərbaycancanı tapmadı. Yaza bilərsən."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofona icazə lazımdır."
                    else -> "Səs tanıması cavab vermədi (kod $why). Bir də toxun və ya yaz."
                })
            }
        })
    }

    /** Whether the person in this command is someone we can find. */
    private fun knows(c: Command) = when (c) {
        is Command.Call -> c.number != null || (c.who.isNotEmpty() && People.find(c.who, memory.map(), phone.contacts()) != People.Found.None)
        is Command.Message -> c.who.isNotEmpty() && People.find(c.who, memory.map(), phone.contacts()) != People.Found.None
        is Command.Open -> Apps.find(c.app, apps.get()) != null
        else -> true
    }

    /** Twice nothing. The record says what the recognizer did; it leaves the phone only if the user pastes it somewhere. */
    private fun lost(why: String) {
        listened(); home(listen = false); ui.sub.text = why
        ui.buttons(Button("Qeydi kopyala") { copyRecord() })
    }

    private fun copyRecord() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("dinləmə qeydi", ear.record.toString()))
        ui.sub.text = "Dinləmə qeydi kopyalandı."
    }

    private fun listened() { motion?.cancel(); rest(); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    // ---- commands ----

    /** [spoken]: said, not typed; [second]: already asked to say it again. */
    private fun run(text: String, spoken: Boolean = false, second: Boolean = false) {
        fresh(); backWorks(true)
        ui.center(); ui.words(true); ui.title.text = text; ui.sub.text = ""; ui.rows(emptyList()); ui.buttons(Button("Bağla") { home(false) })
        animate(620.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = Motion.io(x) * .999)) }) { rest(); act(Commands.parse(text), spoken && !second) }
    }

    private fun act(c: Command, askAgain: Boolean) {
        when (c) {
            is Command.Open -> {
                val app = Apps.find(c.app, apps.get())
                if (app == null) say("Belə app tapmadım", "“${c.app}” telefonda görünmür.")
                else { say("${app.second} açılır", ""); main.postDelayed({ go(app.first) }, 350) }
            }
            is Command.Call -> if (c.number != null) confirmCall(Person(0, c.number, c.number), c.who) else find(c.who, "Kimə zəng edim?") { p, said -> confirmCall(p, said) }
            is Command.Message -> find(c.who, "Kimə yazım?") { p, said -> if (c.text.isEmpty()) askText(p, said) else confirmMessage(p, c.text, said) }
            is Command.Alarm -> { say("Zəngli saat: %02d:%02d".format(c.hour, c.minute), "Saat app-ına ötürüldü."); main.postDelayed({ go(phone.alarm(c.hour, c.minute)) }, 900) }
            is Command.Timer -> { say("Taymer: " + if (c.seconds % 60 == 0) "${c.seconds / 60} dəqiqə" else "${c.seconds} saniyə", "Saat app-ına ötürüldü."); main.postDelayed({ go(phone.timer(c.seconds)) }, 900) }
            is Command.Torch -> if (phone.torch(c.on)) { used(); say(if (c.on) "Fənər yandı" else "Fənər söndü", "") } else say("Fənər işləmədi", "Kamera başqa app-da açıq ola bilər.")
            is Command.Inbox -> inbox(c.app, c.who)
            is Command.Unknown -> unknown(c.text, askAgain)
        }
    }

    private fun say(title: String, note: String) {
        ui.title.text = title; ui.sub.text = note; ui.buttons(Button("Bağla") { home(false) }); ui.rows(emptyList()); speak(title)
    }

    // ---- who wrote ----

    private fun inbox(app: String, who: String) {
        fresh(); rest(); backWorks(true); ui.center(); ui.words(true); ui.rows(emptyList())
        if (!InboxReader.allowed(this)) { askInbox(); return }
        if (!InboxReader.connected) {
            // Android connects the reader a moment after the screen opens.
            ui.title.text = "Baxıram"; ui.sub.text = ""; ui.buttons(Button("Bağla") { home(false) })
            val mine = turn; var open = true
            InboxReader.open(this) { if (open && mine == turn) { open = false; inbox(app, who) } }
            main.postDelayed({ if (open && mine == turn) { open = false; say("Bildirişləri oxuya bilmədim", "Asistanı bağlayıb yenidən aç.") } }, 4000)
            return
        }
        val all = Inbox.talks(InboxReader.notes()).filter { app.isEmpty() || it.app == app }
        val talks = if (who.isEmpty()) all else Inbox.of(who, all, memory.map(), phone.contacts())
        used()
        if (talks.size == 1 && (who.isNotEmpty() || all.size == 1)) { read(talks[0]); return }
        // Only what still stands among the notifications can be seen, and the words say so.
        if (talks.isEmpty()) { say(if (who.isEmpty()) "Yeni mesaj yoxdur" else "${who.replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }}: yeni mesaj yoxdur", "Yalnız silinməmiş bildirişlərə baxıram."); return }
        ui.title.text = Inbox.names(talks); ui.sub.text = ""; ui.buttons(Button("Bağla") { home(false) })
        ui.rows(talks.take(30).map { t -> Row(t.name, if (t.notes.size > 1) "${t.app}, ${t.notes.size}" else t.app) { read(t) } })
        speak(Inbox.names(talks))
    }

    private fun read(t: Inbox.Talk) {
        fresh(); rest(); backWorks(true); ui.center(); ui.words(true); ui.rows(emptyList())
        ui.title.text = t.name; ui.sub.text = Inbox.read(t)
        ui.buttons(Button("Bağla") { home(false) }, Button("${t.app}-da aç", true) {
            voice.stop()
            if (InboxReader.show(t.last.key)) finishAndRemoveTask() else ui.sub.text = "Bu bildiriş artıq yoxdur."
        })
        speak(t.name + ". " + Inbox.read(t).replace("\n", ". "))
    }

    private fun askInbox(tried: Boolean = false) {
        ui.title.text = "Kim yazıb, oxuyum?"
        ui.sub.text = if (!tried) "Açılan səhifədə Cahangir Asistana icazə ver. Mesajlar telefondan çıxmır."
            else "Düymə boz idisə: app məlumatı, sağ yuxarıda üç nöqtə, “Allow restricted settings”. Sonra yenidən yoxla."
        ui.buttons(Button("Lazım deyil") { memory.noInbox = true; home(false) }, Button(if (tried) "Yenidən" else "İcazə ver", true) { leaveFor { startActivityForResult(InboxReader.settings(this), INBOX) } })
        if (tried) ui.rows(listOf(Row("App məlumatı", "aç") { leaveFor { startActivityForResult(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)), INBOX) } }))
    }

    private fun used() { if (!memory.used) memory.used = true }

    /** Opens something else; the assistant leaves the screen and ends. */
    private fun go(intent: Intent): Boolean = try { startActivity(intent); used(); finishAndRemoveTask(); true }
    catch (_: Exception) { say("Açılmadı", "Telefonda buna uyğun app tapılmadı."); false }

    /** A sentence the recognizer got wrong looks the same as one we can't do, so a spoken one may be said once more, without a touch. */
    private fun unknown(text: String, askAgain: Boolean) {
        ui.title.text = "Bunu hələ bacarmıram"; ui.sub.text = "“$text”"
        val g = phone.gemini
        if (g == null) ui.buttons(Button("Bağla") { home(false) })
        else ui.buttons(Button("Bağla") { home(false) }, Button("Gemini-də soruş", true) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sual", text))
            ui.sub.text = "Sual kopyalandı, orada yapışdır."; main.postDelayed({ go(g) }, 1100)
        })
        if (!askAgain || !canListen) { speak("Bunu hələ bacarmıram"); return }
        ui.title.text = "Başa düşmədim"; ui.sub.text = "Eşitdiyim: “$text”. Bir də de."
        val mine = turn
        speak("Başa düşmədim, bir də de") { if (mine == turn) listen(none = { unknown(text, false) }) { run(it, spoken = true, second = true) } }
    }

    // ---- people ----

    private fun find(said: String, question: String, then: (Person, String) -> Unit) {
        if (said.isEmpty()) {
            ui.title.text = question; ui.sub.text = ""; ui.buttons(Button("Bağla") { home(false) }, Button("Kontakt seç", true) { pick { then(it, "") } })
            val mine = turn
            speak(question) { if (mine == turn && canListen) listen { find(it, question, then) } }
            return
        }
        when (val f = People.find(said, memory.map(), phone.contacts())) {
            is People.Found.One -> then(f.person, said)
            is People.Found.Some -> {
                ui.title.text = "Hansı?"; ui.sub.text = "Birini seç, yadımda saxlayacağam."
                ui.rows(f.people.map { p -> Row(p.name, p.number) { memory.remember(said, p); then(p, said) } })
                ui.buttons(Button("Bağla") { home(false) }, Button("Başqası") { pick { memory.remember(said, it); then(it, said) } })
                speak("Hansı?")
            }
            People.Found.None -> {
                ui.title.text = "“${People.label(said)}” kimdir?"; ui.sub.text = "Kontaktı bir dəfə seç, sonra özüm tanıyacağam."; ui.rows(emptyList())
                ui.buttons(Button("Bağla") { home(false) }, Button("Kontakt seç", true) { pick { memory.remember(said, it); then(it, said) } })
                speak("${People.label(said)} kimdir?")
            }
        }
    }

    /** The list of contacts in our own look, with a search; the phone's own picker only when contacts may not be read. */
    private fun pick(then: (Person) -> Unit) {
        val all = phone.contacts()
        if (all.isEmpty()) { picking = then; leaveFor { startActivityForResult(phone.pick, PICK) }; return }
        fresh(); rest(); backWorks(true); ui.center(); ui.words(true)
        ui.title.text = "Kontakt seç"; ui.sub.text = ""; ui.buttons(); ui.line("Ad yaz", "Bağla")
        val show = { typed: String ->
            val found = People.search(typed, all)
            ui.rows(found.take(40).map { p -> Row(p.name, p.number) { fresh(); backWorks(true); then(p) } })
            ui.sub.text = if (found.isEmpty()) "Belə ad tapılmadı." else if (found.size > 40) "Daha ${found.size - 40} nəfər var, adı yaz." else ""
        }
        show(""); searching = show
    }

    private fun wrong(said: String, then: (Person, String) -> Unit) = Button("Bu deyil") {
        motion?.cancel(); voice.stop(); rest(); ui.center()
        ui.title.text = "Bəs kimdir?"; ui.sub.text = ""
        ui.buttons(Button("Bağla") { home(false) }, Button("Kontakt seç", true) { pick { memory.remember(said, it); then(it, said) } })
    }

    /** The ring closes; until then it can be stopped. Nothing leaves before it is closed. */
    private fun closeRing(ms: Double, then: () -> Unit) {
        rest()
        animate(ms, { x -> ui.stage.show(9.0, Motion.Live(close = x)) }) { ui.performHapticFeedback(HapticFeedbackConstants.CONFIRM); then() }
    }

    private fun confirmCall(p: Person, said: String) {
        val stop = Button("Dayandır", true) { home(false) }
        val direct = phone.can(Manifest.permission.CALL_PHONE)
        ui.rows(emptyList()); ui.center(short(p.name), if (p.name == p.number) "" else p.number)
        ui.title.text = if (direct) "Zəng edirəm" else "Nömrəni açıram"; ui.sub.text = p.name
        if (said.isEmpty() || p.id == 0L) ui.buttons(stop) else ui.buttons(wrong(said, ::confirmCall), stop)
        voice.stop(); speak(if (p.id == 0L) "Zəng edirəm" else "${p.name}, zəng edirəm")
        closeRing(3200.0) { go(phone.call(p.number)) }
    }

    private fun short(name: String) = name.split(' ').first().let { if (it.length > 11) it.take(10) + "…" else it }

    private fun askText(p: Person, said: String) {
        ui.rows(emptyList()); ui.title.text = "Nə yazım?"; ui.sub.text = "Kimə: ${p.name}"; ui.buttons(Button("Bağla") { home(false) })
        val mine = turn
        speak("Nə yazım?") { if (mine == turn) listen { confirmMessage(p, it, said) } }
    }

    private fun confirmMessage(p: Person, text: String, said: String) {
        val app = phone.whatsApp ?: return say("WhatsApp tapılmadı", "Telefonda WhatsApp quraşdırılmayıb.")
        val digits = People.whatsApp(p.number) ?: return say("Nömrə WhatsApp üçün uyğun deyil", "${p.name}: ${p.number}")
        ui.rows(emptyList()); ui.center(short(p.name), "WhatsApp")
        ui.title.text = "“$text”"; ui.sub.text = "Kimə: ${p.name}. Göndəri WhatsApp-da sən basırsan."
        val stop = Button("Dayandır", true) { home(false) }
        if (said.isEmpty()) ui.buttons(stop) else ui.buttons(wrong(said) { q, s -> confirmMessage(q, text, s) }, stop)
        voice.stop(); speak("${p.name} üçün hazırdır")
        closeRing(2400.0) { go(phone.chat(app, digits, text)) }
    }

    // ---- first set-up and settings ----

    private val permissions = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.POST_NOTIFICATIONS)
    private val permitted get() = permissions.take(3).all(phone::can)

    private fun todo(): List<Row> = buildList {
        if (!permitted) add(Row("Mikrofon, kontakt və zəng icazəsi", "ver") { askPermissions() })
        if (phone.numberPossible && !phone.numberOn) add(Row("22426447 ilə açılsın", "yandır") { askNumber() })
        if (!memory.contactSaved) add(Row("Nömrəni “Cahangir” kimi saxla", "saxla") { saveContact() })
        if (!memory.noInbox && !InboxReader.allowed(this@MainActivity)) add(Row("WhatsApp və Instagram-da kim yazıb", "qoş") { connectInbox() })
    }

    private fun connectInbox() { fresh(); rest(); backWorks(true); ui.center(); ui.words(true); ui.rows(emptyList()); askInbox() }

    private var refused = false
    private fun askPermissions() {
        if (refused) leaveFor { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
        else leaveFor { requestPermissions(permissions.filterNot(phone::can).toTypedArray(), PERMISSIONS) }
    }

    private fun askNumber() = leaveFor { startActivityForResult(phone.askNumber(), ROLE) }

    private fun saveContact() = leaveFor {
        startActivityForResult(Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.NAME, "Cahangir").putExtra(ContactsContract.Intents.Insert.PHONE, Motion.NUMBER).putExtra("finishActivityOnSaveCompleted", true), CONTACT)
    }

    private fun leaveFor(start: () -> Unit) {
        fresh(); rest(); away = true
        try { start() } catch (_: Exception) { away = false; home(false); ui.sub.text = "Telefon bu pəncərəni açmadı." }
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, granted: IntArray) { 
        super.onRequestPermissionsResult(code, names, granted)
        // After two refusals Android shows no question any more; then the app's page in Settings is the way.
        refused = permissions.take(3).any { !phone.can(it) && !shouldShowRequestPermissionRationale(it) } && granted.isNotEmpty()
        home(false)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        when (code) {
            PICK -> {
                val then = picking; picking = null
                val p = data?.data?.takeIf { result == RESULT_OK }?.let(phone::picked)
                if (p != null && then != null) { fresh(); backWorks(true); ui.words(true); then(p) }
                else { home(false); ui.sub.text = if (result == RESULT_OK) "Bu kontaktın nömrəsini oxuya bilmədim." else "Kontakt seçilmədi." }
            }
            // Contacts apps often answer "cancelled" even after saving, so the line goes away once they were opened.
            CONTACT -> { memory.contactSaved = true; home(false) }
            INBOX -> if (InboxReader.allowed(this)) { InboxReader.open(this) {}; inbox("", "") } else { connectInbox(); askInbox(tried = true) }
            else -> home(false)
        }
    }

    private fun settings() {
        fresh(); rest(); backWorks(true); hideKeyboard(); ui.typed.clearFocus(); ui.center()
        ui.title.text = "Ayarlar"; ui.sub.text = ""
        ui.buttons(Button("Bağla") { home(false) })
        ui.rows(todo().filter { it.note != "qoş" } + listOf(
            Row("Giriş", if (memory.fullOpening) "tam, 3,7 saniyə" else "qısa, 2,3 saniyə") { memory.fullOpening = !memory.fullOpening; settings() },
            Row("Səsli cavab", if (memory.speaks) "yanılı" else "sönülü") { memory.speaks = !memory.speaks; settings() },
            if (InboxReader.allowed(this)) Row("Açılanda kim yazıb", listOf("demə", "yalnız göstər", "adları de")[memory.news]) { memory.news = (memory.news + 2) % 3; settings() }
            else Row("WhatsApp və Instagram-da kim yazıb", "qoş") { memory.noInbox = false; connectInbox() },
        ) + (if (ear.record.isEmpty()) emptyList() else listOf(Row("Son dinləmənin qeydi", "kopyala") { copyRecord() })) + memory.names().map { n -> Row(n.label, n.person.name) { forget(n) } })
        if (memory.names().isNotEmpty()) ui.sub.text = "Yadımda qalan adlar aşağıdadır."
    }

    private fun forget(n: Memory.Name) {
        ui.title.text = "“${n.label}” unudulsun?"; ui.sub.text = "İndi: ${n.person.name}"; ui.rows(emptyList())
        ui.buttons(Button("Qalsın") { settings() }, Button("Unut", true) { memory.forget(n); settings() })
    }

    private fun hideKeyboard() { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(ui.windowToken, 0); ui.typed.clearFocus() }

    companion object {
        private const val PICK = 1; private const val ROLE = 2; private const val CONTACT = 3; private const val PERMISSIONS = 4; private const val INBOX = 5
        /** When the screen was last opened, for [CallOpener]. */
        @Volatile var seenAt = 0L
    }
}
