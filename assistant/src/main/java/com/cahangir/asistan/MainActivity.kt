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
    internal lateinit var ui: Screen
    internal lateinit var phone: Phone
    internal lateinit var memory: Memory
    internal lateinit var learned: Learned
    /** Everything the recognizer took the last sentence for, the likeliest first. */
    internal var readings = emptyList<String>()
    private var keeps = false
    /** A new picture of the screen while the voice goes on. */
    internal fun settle(draw: () -> Unit) { keeps = true; try { draw() } finally { keeps = false } }
    internal lateinit var ear: Ear
    internal lateinit var voice: Voice
    internal lateinit var sound: Sound
    internal val main = Handler(Looper.getMainLooper())

    internal var motion: Run? = null
    internal lateinit var doing: Doing
    /** Counts what is on the screen; an answer that belongs to an earlier screen is dropped. */
    internal var turn = 0
    internal var opening = false
    /** Set while another screen works for us (permission, contact picker); leaving for it does not end the assistant. */
    internal var away = false
    internal var picking: ((Person) -> Unit)? = null
    /** Set while the typing line searches the contacts. */
    internal var searching: ((String) -> Unit)? = null
    /** Set while the typing line answers a question. */
    internal var entering: ((String) -> Unit)? = null
    internal var granted: (() -> Unit)? = null
    internal var waveLevel = 0f
    /** The turn in which the greeting stands on the screen. */
    internal var greeted = -1
    private var fromPc: Row? = null
    /** Reading 200 names takes a moment, so it is done while the opening plays. */
    internal val apps = java.util.concurrent.FutureTask { phone.apps() }
    private val back = OnBackInvokedCallback { home(listen = false) }
    private var backOn = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        seenAt = SystemClock.elapsedRealtime()
        phone = Phone(this); memory = Memory(this); learned = Learned(this); ear = Ear(this); voice = Voice(this); sound = Sound(this); doing = Doing(this)
        window.setDecorFitsSystemWindows(false)
        ui = Screen(this)
        setContentView(ui)
        ui.stage.number = memory.number
        ui.setOnApplyWindowInsetsListener { _, i ->
            val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); val k = i.getInsets(WindowInsets.Type.ime())
            ui.insetTop = s.top; ui.insetBottom = maxOf(s.bottom, k.bottom); ui.insetSide = maxOf(s.left, s.right); ui.requestLayout(); ui.stage.invalidate()
            WindowInsets.CONSUMED
        }
        // While it listens a touch means "that was all"; it never throws away words already heard.
        ui.touch.setOnClickListener { if (opening) skip() else if (!ear.listening) listen() else if (ear.hasWords) ear.finish() }
        ui.more.setOnClickListener { if (searching != null || entering != null) home(false) else doing.settings() }
        ui.typed.setOnEditorActionListener { v, _, _ ->
            val t = v.text.toString().trim()
            val enter = entering
            if (enter != null) { if (t.isNotEmpty()) { entering = null; enter(t) } }
            else if (searching != null) hideKeyboard()
            else if (t.isNotEmpty()) { hideKeyboard(); v.setText(""); run(t) }
            true
        }
        ui.typed.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable) { searching?.invoke(s.toString()) }
        })
        ui.typed.setOnFocusChangeListener { _, on -> if (on && !opening && searching == null && entering == null) {
            // A new turn, so that a second listening that was about to begin does not take the line away from the hand.
            ear.stop(); voice.stop(); turn++; greeted = turn; listened(); ui.title.text = hello; ui.sub.text = "Yaz, sonra Enter bas."
        } }
        Thread(apps).start()
        open(intent)
    }

    /** Called again while open: it greets again. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); seenAt = SystemClock.elapsedRealtime(); open(intent) }

    override fun onResume() { super.onResume(); seenAt = SystemClock.elapsedRealtime(); away = false }

    override fun onStart() { super.onStart(); visible = true; Fetch.shown(this, true); InboxReader.open(this) { if (greeted == turn) news() } }

    override fun onStop() {
        super.onStop()
        visible = false; Fetch.shown(this, false); InboxReader.close(); doing.closed()
        ear.stop(); voice.stop()
        if (!away && !isChangingConfigurations) finishAndRemoveTask()
    }

    override fun onDestroy() {
        turn++
        main.removeCallbacksAndMessages(null); motion?.cancel(); ear.stop(); voice.release(); sound.release(); doing.ended()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        main.removeCallbacks(leave)
        if (opening) { if (e.action == MotionEvent.ACTION_UP) skip(); return true }
        return super.dispatchTouchEvent(e)
    }

    // ---- the opening ----

    /**
     * Once a day the whole opening with its greeting; the other times it listens from the first moment while the C comes to rest,
     * so that saying something is never slower than doing it by hand. A touched notification goes straight to its matter.
     */
    internal fun open(from: Intent?) {
        fresh(); fromPc = null; doing.forget(); ui.words(false); ui.center(); ui.stage.number = memory.number
        greeting()
        if (doing.touched(from)) return
        val today = java.time.LocalDate.now().toEpochDay()
        val full = memory.opening == 1 || (memory.opening == 0 && memory.openedOn != today) || memory.slept
        memory.openedOn = today
        val still = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (!full || still) { quick(still); return }
        opening = true
        ui.stage.show(0.0)
        ui.post {
            if (!opening) return@post
            sound.opening(0.0)
            var landed = false; var greeted = false
            animate(Motion.END * 1000, { x ->
                val t = Motion.END * x
                ui.stage.show(t)
                if (!landed && t > 3.08) { landed = true; ui.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
                if (!greeted && t > Motion.GREET) { greeted = true; greet(true) }
            }) { opening = false; ui.stage.show(9.0) }
        }
    }

    private fun quick(still: Boolean) {
        ui.stage.show(if (still) 9.0 else LEAD); ui.words(true, !still)
        ui.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (canListen) { listen(greeting = true, lead = !still) } else { rest(); idle() }
        greeted = turn; news()
    }

    /** What waits for the user: due messages, who wrote, a file from the computer. */
    private fun waiting(talks: List<Inbox.Talk> = if (memory.news > 0) Inbox.talks(InboxReader.notes()) else emptyList()) =
        Notice.due(this).map { (title, go) -> Row(title, "göndər") { try { go.send() } catch (_: Exception) {} } } +
            (if (talks.isEmpty()) emptyList() else listOf(Row(Inbox.names(talks), "oxu") { doing.missed() })) + listOfNotNull(fromPc) + offer()

    /** One thing that is usually done at this hour, or the day after a night's sleep. */
    private fun offer(): List<Row> = if (morning) listOf(Row("Günüm necədir?", "xülasə") { run("Günüm necədir") }) else learned.usual()?.let { w -> listOf(Row(w, "adətən bu vaxt") { run(w) }) } ?: emptyList()
    private var morning = false

    /** Who wrote, as one line to touch. */
    internal fun news(): List<Inbox.Talk> {
        val talks = if (memory.news > 0) Inbox.talks(InboxReader.notes()) else emptyList()
        // Words already heard are not covered.
        fun rows() = if (ear.hasWords) Unit else ui.rows(waiting(talks) + todo())
        if (waiting(talks).isNotEmpty()) rows()
        if (fromPc == null) { val mine = turn; Pc.glance(this) { n -> if (mine == turn && greeted == turn) { fromPc = Row("Kompüterdən $n fayl gəlib", "götür") { Pc(this, doing).outbox(true) }; rows() } } }
        val newest = talks.maxOfOrNull { it.last.at } ?: return emptyList()
        return talks.filter { it.last.at > memory.told }.also { memory.told = maxOf(memory.told, newest) }
    }

    internal fun skip() { motion?.cancel(); opening = false; ui.stage.show(9.0); greet(false) }

    /** After "gecən xeyrə" the next opening says good morning instead. */
    private val hello get() = (if (memory.slept) "Sabahın xeyir, " else "Buyurun, ") + memory.owner

    internal fun greeting() {
        ui.title.text = hello; ui.sub.text = ""
        ui.buttons(); ui.rows(todo())
    }

    internal fun greet(animate: Boolean) {
        val mine = turn
        ui.words(true, animate)
        greeted = turn
        morning = memory.slept
        val new = news(); val hi = hello
        memory.slept = false
        speak(hi + if (memory.news == 2 && new.isNotEmpty()) ". ${Inbox.names(new)}." else "") { hear(mine) }
    }

    /** The microphone opens when the greeting has been said and the C has come to rest. */
    internal fun hear(mine: Int) {
        if (mine != turn) return
        if (opening) { main.postDelayed({ hear(mine) }, 100); return }
        if (canListen && !ui.typed.hasFocus()) listen(greeting = true) else idle()
    }

    internal val canListen get() = phone.can(Manifest.permission.RECORD_AUDIO) && ear.available
    internal fun idle() { ui.sub.text = if (canListen) "Danışmaq üçün C-yə toxun.\n${doing.hint()}" else if (todo().isNotEmpty()) "Əvvəl bunları bir dəfə hazırlayaq:" else "Nə lazımdır, yaz." }

    internal fun home(listen: Boolean) {
        fresh(); ui.center(); ui.words(true); greeting(); rest()
        if (listen && canListen) listen() else idle()
    }

    /** A new screen: whatever the old one was doing stops. */
    internal fun fresh() { turn++; main.removeCallbacksAndMessages(null); motion?.cancel(); ear.stop(); if (!keeps) voice.stop(); opening = false; backWorks(false); if (searching != null || entering != null) { searching = null; entering = null; ui.line(); ui.typed.setText(""); hideKeyboard() } }
    internal fun rest() = ui.stage.show(9.0)

    internal fun backWorks(on: Boolean) {
        if (on == backOn) return
        backOn = on
        if (on) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back)
        else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
    }

    /** A clock of its own: with Android's animations switched off a ValueAnimator would end at once, and a call would go out without its ring. */
    internal inner class Run(val ms: Double, val step: (Double) -> Unit, val end: () -> Unit) : Choreographer.FrameCallback {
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

    internal fun animate(ms: Double, step: (Double) -> Unit, end: () -> Unit = {}) {
        motion?.cancel()
        motion = Run(ms, step, end).also { Choreographer.getInstance().postFrameCallback(it) }
    }

    internal fun speak(text: String, force: Boolean = false, then: () -> Unit = {}) { if (memory.speaks || force) voice.say(text, then) else main.post(then) }

    // ---- listening ----

    /**
     * Nothing has to be pressed after speaking: [Ear] notices the end of the sentence. When nothing came out of it, it listens
     * once more by itself. [ask]: a question this sentence answers; without it the sentence is a command. [none]: shown instead
     * of the usual words when nothing was heard.
     */
    /** [calm]: after an answer. Silence is fine then and leaves the answer as it stands; what is heard goes into the title. */
    internal fun listen(greeting: Boolean = false, lead: Boolean = false, calm: Boolean = false, none: (() -> Unit)? = null, ask: ((String) -> Unit)? = null) {
        if (!phone.can(Manifest.permission.RECORD_AUDIO)) { askPermissions(); return }
        if (!ear.available) { ui.sub.text = "Bu telefonda səs tanıması yoxdur. Yaz."; return }
        if (greeting) { if (!lead) fresh(); ui.sub.text = "Dinləyirəm"; greeted = turn } else if (ask == null) { fresh(); ui.center(); ui.buttons(); ui.rows(emptyList()); ui.title.text = "Dinləyirəm"; ui.sub.text = "" } else { voice.stop(); ear.stop() }
        ui.words(true); backWorks(true); hideKeyboard()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hearing(turn, false, false, none, ask, lead, calm)
    }

    internal fun hearing(mine: Int, again: Boolean, google: Boolean, none: (() -> Unit)?, ask: ((String) -> Unit)?, lead: Boolean = false, calm: Boolean = false) {
        waveLevel = 0f
        // The C moves with the voice; still when it is quiet.
        var level = 0.0
        animate(30_000.0, { x ->
            level += (waveLevel * .36 - level) * .12
            val t = if (lead) LEAD + x * 30 * 1.5 else 9.0
            ui.stage.show(if (t < Motion.END) t else 9.0, Motion.Live(wave = level, phase = x * 220))
        }) { ear.finish() }
        fun once(google: Boolean) {
            motion?.cancel(); rest()
            if (ask == null) ui.title.text = "Dinləyirəm"
            ui.sub.text = "Eşitmədim, bir də de."
            // A recognizer that has just been closed answers "busy" when asked at once.
            main.postDelayed({ if (mine == turn) hearing(mine, true, google, none, ask) }, 350)
        }
        ear.start(google, object : Ear.Events {
            override fun loud(level: Float) { waveLevel = level }
            override fun partly(text: String) { if (mine == turn) { if (ask == null && text.count { it == ' ' } >= 2 && Commands.parse(text) is Command.Unknown) doing.mind.prepare(); if (ask == null) { ui.title.text = text; ui.rows(emptyList()); ui.sub.text = "" } else if (calm) ui.title.text = text else ui.sub.text = text } }
            override fun heard(all: List<String>) {
                if (mine != turn) return
                if (ask == null) readings = all
                val text = if (ask == null) Commands.best(all, ::knows) else all.firstOrNull()
                when {
                    text != null -> { listened(); if (ask != null) ask(text) else run(text, spoken = true) }
                    calm -> { listened(); none?.invoke() }
                    !again -> once(google)
                    none != null -> { listened(); none() }
                    else -> lost("Eşitmədim. C-yə toxun və ya yaz.")
                }
            }
            override fun failed(why: Int) {
                if (mine != turn) return
                if (calm) { listened(); none?.invoke(); return }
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
    internal fun knows(c: Command) = when (c) {
        is Command.Call -> c.number != null || (c.who.isNotEmpty() && People.find(c.who, memory.map(), phone.contacts()) != People.Found.None)
        is Command.Message -> c.who.isNotEmpty() && People.find(c.who, memory.map(), phone.contacts()) != People.Found.None
        is Command.Open -> Apps.find(c.app, apps.get()) != null
        else -> true
    }

    /** Twice nothing. The record says what the recognizer did; it leaves the phone only if the user pastes it somewhere. */
    internal fun lost(why: String) {
        listened(); home(listen = false); ui.sub.text = why
        // What waits (messages, a file from the computer) stays on the screen when nothing was heard.
        ui.rows(waiting() + todo() + Row("Dinləmənin qeydi", "kopyala") { copyRecord() })
    }

    internal fun copyRecord() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("dinləmə qeydi", ear.record.toString()))
        ui.sub.text = "Dinləmə qeydi kopyalandı."
    }

    internal fun listened() { motion?.cancel(); rest(); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    // ---- commands ----

    /** [spoken]: said, not typed; [second]: already asked to say it again. */
    internal fun run(text: String, spoken: Boolean = false, second: Boolean = false) {
        fresh(); backWorks(true)
        ui.center(); ui.words(true); ui.title.text = text; ui.sub.text = ""; ui.rows(emptyList()); ui.buttons(Button("Bağla") { home(false) })
        animate(420.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = Motion.io(x) * .999)) }) { rest(); doing.start(text, spoken && !second) }
    }

    /** Goes away by itself once something is done; any touch keeps it. */
    internal val leave = Runnable { if (!away) finishAndRemoveTask() }

    /** The list of contacts in our own look, with a search; the phone's own picker only when contacts may not be read. */
    internal fun pick(then: (Person) -> Unit) {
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

    // ---- first set-up and settings ----

    internal val permissions = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.POST_NOTIFICATIONS)
    internal val permitted get() = permissions.take(3).all(phone::can)

    internal fun todo(): List<Row> = buildList {
        if (!permitted) add(Row("Mikrofon, kontakt və zəng icazəsi", "ver") { askPermissions() })
        if (phone.numberPossible && !phone.numberOn) add(Row("${memory.number} ilə açılsın", "yandır") { askNumber() })
        if (!memory.contactSaved) add(Row("Nömrəni “Cahangir” kimi saxla", "saxla") { saveContact() })
        if (!memory.noInbox && !InboxReader.allowed(this@MainActivity)) add(Row("Mənə kim yazıb", "qoş") { doing.askInbox() })
    }


    internal var refused = false
    internal fun askPermissions() {
        if (refused) leaveFor { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
        else leaveFor { requestPermissions(permissions.filterNot(phone::can).toTypedArray(), PERMISSIONS) }
    }

    internal fun askNumber() = leaveFor { startActivityForResult(phone.askNumber(), ROLE) }

    internal fun saveContact() = leaveFor {
        startActivityForResult(Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.NAME, "Cahangir").putExtra(ContactsContract.Intents.Insert.PHONE, memory.number).putExtra("finishActivityOnSaveCompleted", true), CONTACT)
    }

    internal fun leaveFor(start: () -> Unit) {
        fresh(); rest(); away = true
        try { start() } catch (_: Exception) { away = false; home(false); ui.sub.text = "Telefon bu pəncərəni açmadı." }
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, granted: IntArray) { 
        super.onRequestPermissionsResult(code, names, granted)
        if (code == LOCAL) { val f = this.granted; this.granted = null; f?.invoke() ?: home(false); return }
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
            else -> if (!doing.back(code, result == RESULT_OK, data)) home(false)
        }
    }

    internal fun hideKeyboard() { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(ui.windowToken, 0); ui.typed.clearFocus() }

    companion object {
        private const val PICK = 1; private const val ROLE = 2; private const val CONTACT = 3; private const val PERMISSIONS = 4; internal const val LOCAL = 5
        /** Where in the opening the quick one begins: the line is already bending into the C. */
        private const val LEAD = 2.3
        @Volatile var visible = false
        /** When the screen was last opened, for [CallOpener]. */
        @Volatile var seenAt = 0L
    }
}
