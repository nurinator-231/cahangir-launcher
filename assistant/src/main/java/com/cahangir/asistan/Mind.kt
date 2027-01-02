package com.cahangir.asistan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.Fetch.Model
import com.cahangir.asistan.core.Brain
import com.cahangir.asistan.core.Chat
import com.cahangir.asistan.core.Turn
import com.cahangir.asistan.core.Motion
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import java.util.concurrent.Executors

/**
 * The model on the phone (Gemma 4 E2B or, if the user wants, the bigger E4B; Apache-2.0). Downloaded only by the user's button, loaded only when a sentence is not
 * understood by the plain rules, and given back when the screen closes. Nothing said to it leaves the phone.
 */
class Mind(private val a: MainActivity) {
    private val prefs = a.getSharedPreferences("mind", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val one = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var talk: Conversation? = null
    private var broken = false

    private fun has(m: Model) = prefs.getBoolean(m.checked, false) && Fetch.whole(a, m).length() == m.size
    /** The one that answers: the big one once it is whole, unless the user went back to the small one. */
    private val model get() = if (has(Model.E4B) && (prefs.getBoolean("useBig", true) || !has(Model.E2B))) Model.E4B else Model.E2B
    private val file get() = Fetch.whole(a, model)
    private fun key(k: String) = if (model == Model.E4B) k + "Big" else k
    private val size get() = Fetch.target(a).size
    /** The big one needs about 3.5 GB of memory while it thinks. */
    private val roomy by lazy { android.app.ActivityManager.MemoryInfo().also { a.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }.totalMem > 9_000_000_000L }

    val ready get() = !broken && has(model)

    /** Said at most three times: this phone could carry the one that talks better. */
    fun better(): Boolean { if (!roomy || !ready || model == Model.E4B || has(Model.E4B) || loading) return false; val n = prefs.getInt("better", 0); if (n >= 3) return false; prefs.edit().putInt("better", n + 1).apply(); return true }

    private val loading get() = Fetch.wanted(a) || prefs.getLong("job", -1) >= 0
    fun state() = if (loading && Fetch.target(a) == Model.E4B) "böyüyü yüklənir, %${Fetch.percent(a)}" else if (ready) "hazırdır" else if (loading) "yüklənir, %${Fetch.percent(a)}" else if (Fetch.whole(a).length() == size) "yoxla" else if (Fetch.have(a) > 0) "yarımçıq, %${Fetch.percent(a)}" else "yüklə"

    // ---- answering ----

    private fun load(gpu: Boolean): Engine {
        // A driver that crashes takes the app with it: the mark left behind keeps us from trying it again.
        if (gpu) prefs.edit().putBoolean("gpuTrying", true).commit()
        val e = Engine(EngineConfig(modelPath = file.path, backend = if (gpu) Backend.GPU() else Backend.CPU(), cacheDir = a.codeCacheDir.path))
        e.initialize()
        if (gpu) prefs.edit().putBoolean("gpuTrying", false).commit()
        return e
    }

    private fun fresh(e: Engine, system: String = Brain.PROMPT, before: List<Turn> = emptyList()) = e.createConversation(ConversationConfig(systemInstruction = Contents.of(Chat.safe(system)),
        initialMessages = before.map { if (it.mine) Message.model(Chat.safe(it.text)) else Message.user(Chat.safe(it.text)) }, samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)))

    private fun gpuGood(): Boolean { if (prefs.getBoolean("gpuTrying", false)) prefs.edit().putBoolean(key("gpu"), false).putBoolean("gpuTrying", false).commit(); return prefs.getBoolean(key("gpu"), false) }

    /** Begins loading, when words come that the rules don't know. */
    fun prepare() { if (ready && engine == null) one.execute { open() } }
    private fun open(): Engine? = engine ?: try { load(gpuGood()).also { engine = it } } catch (_: Throwable) { try { if (prefs.getBoolean(key("gpu"), false)) { prefs.edit().putBoolean(key("gpu"), false).commit(); load(false).also { engine = it } } else { broken = true; null } } catch (_: Throwable) { broken = true; null } }

    /** [then] on the main thread; null when it could not answer. */
    fun ask(question: String, system: String = Brain.PROMPT, then: (String?) -> Unit) = one.execute {
        val e = open()
        val r = if (e == null) null else try { answer(e, question, system) } catch (_: Throwable) { null }
        main.post { then(r) }
    }
    private fun answer(e: Engine, question: String, system: String = Brain.PROMPT): String { val c = fresh(e, system); talk = c; return try { c.sendMessage(Chat.safe(question)).toString() } finally { talk = null; c.close() } }

    /** An answer in pieces as it is being written; [then] with the whole, null when it failed. Both on the main thread. */
    fun chat(system: String, before: List<Turn>, said: String, piece: (String) -> Unit, then: (String?) -> Unit) = one.execute {
        val e = open(); if (e == null) { main.post { then(null) }; return@execute }
        val all = StringBuffer(); var good = false; val over = java.util.concurrent.CountDownLatch(1)
        try {
            val c = fresh(e, system, before); talk = c
            try {
                c.sendMessageAsync(Chat.safe(said), object : MessageCallback {
                    override fun onMessage(message: Message) { val t = message.toString(); all.append(t); main.post { piece(t) } }
                    override fun onDone() { good = true; over.countDown() }
                    override fun onError(throwable: Throwable) { over.countDown() }
                })
                // Reading everything before the first word can be long on a slow phone; after it, small models sometimes go on and on.
                var end = SystemClock.elapsedRealtime() + 150_000; var begun = false
                while (!over.await(1, java.util.concurrent.TimeUnit.SECONDS)) { if (!begun && all.isNotEmpty()) { begun = true; end = SystemClock.elapsedRealtime() + 45_000 }; if (SystemClock.elapsedRealtime() > end) break }
                if (over.count > 0) { c.cancelProcess(); over.await(5, java.util.concurrent.TimeUnit.SECONDS) }
            } finally { talk = null; c.close() }
        } catch (_: Throwable) {}
        main.post { then(all.toString().takeIf { it.isNotBlank() && (good || all.length > 20) }) }
    }
    /** Stops what is being written now. */
    fun hush() { try { talk?.cancelProcess() } catch (_: Throwable) {} }

    /** What a picture shows, or the writing in it. The eyes need more memory, so they are opened for this one look and closed again. */
    fun look(picture: String, question: String, then: (String?) -> Unit) = one.execute {
        val r = try {
            engine?.close(); engine = null
            Engine(EngineConfig(modelPath = file.path, backend = Backend.CPU(), visionBackend = Backend.CPU(), cacheDir = a.codeCacheDir.path)).use { e -> e.initialize()
                e.createConversation(ConversationConfig(samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0))).use { c -> c.sendMessage(Contents.of(Content.ImageFile(picture), Content.Text(Chat.safe(question)))).toString() } }
        } catch (_: Throwable) { null }
        main.post { then(r) }
    }

    /** Gives the memory back. */
    fun close() {
        try { talk?.cancelProcess() } catch (_: Throwable) {}
        one.execute { val e = engine; engine = null; try { e?.close() } catch (_: Throwable) {} }
    }

    /** After [close]: its thread ends when the memory is back. */
    fun end() { close(); one.shutdown() }

    // ---- the screen ----

    fun screen(d: Doing, show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button) {
        val again = { screen(d, show, back) }
        val record = Row("Yükləmənin qeydi", "kopyala") { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("qeyd", Fetch.record(a))); a.ui.sub.text = "Kopyalandı." }
        if (loading) { follow(show, back, record, again); return }
        if (ready) {
            val last = prefs.getString(key("result"), null); val big = model == Model.E4B; val both = has(Model.E2B) && has(Model.E4B); val half = Fetch.target(a) == Model.E4B && !has(Model.E4B) && Fetch.have(a) > 0
            show("Telefondakı AI", "Gemma 4 ${model.name}, ${model.gb}. Sadə qaydalar cümləni tutmayanda işə düşür, asistan bağlananda yaddaşdan çıxır." + if (last != null) "\n\nSon sınaq: $last" else "\n\nAzərbaycancanı nə qədər tutduğunu bir dəfə sınayaq: 12 cümlə, bir-iki dəqiqə.",
                arrayOf(back, Button("Sına", true) { test(show, back) }), listOfNotNull(
                    if (!has(Model.E4B)) Row("Daha yaxşı danışan böyük AI", if (half) "yarımçıq, %${Fetch.percent(a)}" else Model.E4B.gb) { offer(show, back, again) } else null,
                    if (both) Row(if (big) "Kiçiyə keç, daha sürətli" else "Böyüyə keç, daha yaxşı danışır") { swap(!big); again() } else null,
                    if (both) (if (big) Model.E2B else Model.E4B).let { m -> Row("İşlənməyəni sil", m.gb) { remove(m); again() } } else null,
                    if (!both) Row("Sil", "${model.gb} boşalsın") { Fetch.drop(a); remove(model); again() } else null))
            return
        }
        if (Fetch.target(a) == Model.E4B && !has(Model.E4B) && Fetch.whole(a).length() != size) Fetch.target(a, Model.E2B)
        if (Fetch.whole(a).length() == size) { check(d, show, back); return }
        val have = Fetch.have(a); val need = size - have + (500L shl 20); val free = a.getExternalFilesDir(null)?.usableSpace ?: 0
        val room = free >= need; val metered = Fetch.net(a) == Fetch.Net.METERED
        val left = "%.1f GB".format(java.util.Locale.ROOT, (size - have) / 1e9).replace('.', ',')
        show("Telefondakı AI", "Sərbəst danışığı başa düşmək üçün Google-un açıq modeli, Gemma 4 E2B. Hər şey telefonda qalır, internetsiz işləyir.\n\n" +
            (if (have > 0) "${Fetch.mb(have)} / ${Fetch.mb(size)} MB gəlib, qalanı $left." else "Yükləmə 2,5 GB, Wi-Fi ilə.") + " Boş yer: ${free / 1_000_000_000} GB." + if (!room) " Azı ${need / 1_000_000} MB lazımdır." else "",
            if (!room) arrayOf(back) else arrayOf(back, Button(if (have > 0) "Davam et" else "Yüklə", true) { Fetch.start(a, false); again() }),
            listOfNotNull(if (room && metered) Row(if (Fetch.onWifi(a)) "Limitli Wi-Fi ilə yüklə" else "Mobil internetlə yüklə", left) { Fetch.start(a, true); again() } else null, if (have > 0) Row("Yarımçıq faylı sil") { Fetch.drop(a); again() } else null, if (have > 0) record else null))
    }

    private fun swap(big: Boolean) { close(); prefs.edit().putBoolean("useBig", big).commit(); broken = false }
    private fun remove(m: Model) { close(); Fetch.whole(a, m).delete(); val k = if (m == Model.E4B) "Big" else ""; prefs.edit().remove(m.checked).remove("gpu$k").remove("result$k").apply(); if (m == Model.E4B) Fetch.target(a, Model.E2B); broken = false }

    /** The bigger model: what it gives and what it costs, before anything is downloaded. */
    private fun offer(show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button, again: () -> Unit) {
        val m = Model.E4B; if (Fetch.target(a) != m && !Fetch.wanted(a)) Fetch.target(a, m)
        val have = Fetch.have(a); val need = m.size - have + (500L shl 20); val free = a.getExternalFilesDir(null)?.usableSpace ?: 0; val metered = Fetch.net(a) == Fetch.Net.METERED
        show("Böyük AI, ${m.gb}", "Azərbaycanca söhbəti sınaqlarımızda kiçikdən aydın yaxşı oldu. Əvəzində iki-dörd dəfə yavaş düşünür və açıq olanda 3,5 GB-a qədər yaddaş tutur. Əmrlər olduğu kimi qalır. Gələnə qədər kiçik AI işləyir.\n\nBoş yer: ${free / 1_000_000_000} GB." + (if (free < need) " Azı ${need / 1_000_000} MB lazımdır." else "") + if (!roomy) "\n\nBu telefonun yaddaşı ona azdır, yükləməyi məsləhət görmürəm." else "",
            if (free < need) arrayOf(Button("Geri") { again() }) else arrayOf(Button("Geri") { again() }, Button(if (have > 0) "Davam et" else "Yüklə", true) { prefs.edit().putBoolean("useBig", true).apply(); Fetch.start(a, false); again() }),
            listOfNotNull(if (free >= need && metered) Row(if (Fetch.onWifi(a)) "Limitli Wi-Fi ilə yüklə" else "Mobil internetlə yüklə", m.gb) { Fetch.start(a, true); again() } else null, if (have > 0) Row("Yarımçıq faylı sil") { Fetch.drop(a); again() } else null))
    }

    /** The download as it goes: what it does or waits for, and how much has come. */
    private fun follow(show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button, record: Row, again: () -> Unit) {
        val wait = Fetch.step
        val rows = listOfNotNull(
            if (wait == Fetch.Step.WAIT_WIFI) Row(if (Fetch.onWifi(a)) "Yenə də yüklə" else "Mobil internetlə yüklə", "${Fetch.mb(size - Fetch.have(a))} MB") { Fetch.start(a, true); again() } else null,
            if (wait in setOf(Fetch.Step.NO_NET, Fetch.Step.WAIT_WIFI, Fetch.Step.RETRY, Fetch.Step.NO_SPACE)) Row("Yenidən cəhd et", "") { Fetch.start(a); a.main.postDelayed({ again() }, 400) } else null, record)
        Fetch.measure(a)
        show(Fetch.title(a), Fetch.line(a) + "\n\nAsistanı bağlaya bilərsən, yükləmə davam edir. Bildirişlərdə də görünür.", arrayOf(back, Button("Dayandır") { Fetch.pause(a); again() }), rows)
        val mine = a.turn
        fun tick() { a.main.postDelayed({
            if (mine != a.turn) return@postDelayed
            if (!loading || Fetch.step != wait) { again(); return@postDelayed }
            Fetch.measure(a); a.ui.title.text = Fetch.title(a); if (a.ui.sub.text.toString() != "Kopyalandı.") a.ui.sub.text = Fetch.line(a) + "\n\nAsistanı bağlaya bilərsən, yükləmə davam edir. Bildirişlərdə də görünür."
            tick()
        }, 1000) }
        tick()
    }

    /** The file must be exactly the one that was tested. */
    private fun check(d: Doing, show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button) {
        show("Yoxlayıram", "Yüklənən faylın tam olduğuna baxıram, bir neçə saniyə.", arrayOf(back), emptyList())
        val mine = a.turn
        a.animate(120_000.0, { x -> a.ui.stage.show(9.0, Motion.Live(orbit = (x * 60) % 1.0)) })
        one.execute {
            val f = Fetch.whole(a); val m = Fetch.target(a); val ok = Fetch.right(f, m)
            main.post {
                if (ok == true) { prefs.edit().putBoolean(m.checked, true).apply(); broken = false } else if (ok == false) f.delete()
                if (mine != a.turn) return@post
                a.rest()
                if (ok == true) screen(d, show, back) else if (ok == null) show("Faylı oxuya bilmədim", "Silmədim. Asistanı bağlayıb yenidən aç, sonra bir də yoxla.", arrayOf(back), emptyList()) else show("Fayl yarımçıq gəlib", "Sildim. Yenidən yükləyək.", arrayOf(back, Button("Yüklə", true) { Fetch.start(a); screen(d, show, back) }), emptyList())
            }
        }
    }

    /** Twelve sentences, first on the processor, then on the graphics chip; the faster one stays when it is as right. */
    private fun test(show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button) {
        show("Sınayıram", "0 / ${TEST.size}", arrayOf(back), emptyList())
        val mine = a.turn; val log = StringBuilder("${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}\n")
        a.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        a.animate(900_000.0, { x -> a.ui.stage.show(9.0, Motion.Live(orbit = (x * 450) % 1.0)) })
        fun tell(s: String) = main.post { if (mine == a.turn) a.ui.sub.text = s }
        one.execute {
            fun round(gpu: Boolean): Pair<Int, Long>? = try {
                engine?.close(); engine = null
                var t = SystemClock.elapsedRealtime(); val e = load(gpu); engine = e
                log.append("${if (gpu) "GPU" else "CPU"}: yükləndi ${SystemClock.elapsedRealtime() - t} ms\n")
                var right = 0; var sum = 0L
                TEST.forEachIndexed { i, (s, want) ->
                    if (mine != a.turn) throw InterruptedException()
                    t = SystemClock.elapsedRealtime(); val r = answer(e, Brain.question(s)); val took = SystemClock.elapsedRealtime() - t; sum += took
                    val c = Brain.command(r, s); val ok = c != null && c.toString().substringBefore('(') == want; if (ok) right++
                    log.append("${if (ok) "+" else "-"} $took ms  $s  ->  ${r.trim().take(120)}\n"); tell("${if (gpu) "İkinci üsul, " else ""}${i + 1} / ${TEST.size}, düz: $right")
                }
                right to sum / TEST.size
            } catch (x: Throwable) { log.append("${if (gpu) "GPU" else "CPU"}: $x\n"); null }
            val cpu = round(false); val gpu = if (mine == a.turn) round(true) else null
            val best = if (gpu != null && (cpu == null || (gpu.first >= cpu.first && gpu.second < cpu.second))) gpu else cpu
            prefs.edit().putBoolean(key("gpu"), best != null && best === gpu).putBoolean("gpuTrying", false).apply()
            val line = best?.let { "${TEST.size} cümlədən ${it.first} düz, biri orta hesabla %.1f saniyə".format(it.second / 1000.0) } ?: "işləmədi"
            prefs.edit().putString(key("result"), line).apply()
            try { engine?.close() } catch (_: Throwable) {}; engine = null
            main.post {
                a.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (mine != a.turn) return@post
                a.rest()
                show(if (best == null) "İşləmədi" else "${best.first} / ${TEST.size}", line, arrayOf(back, Button("Nəticəni kopyala", true) {
                    a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sınaq", log.toString())); a.ui.sub.text = "Kopyalandı."
                }), emptyList())
            }
        }
    }

    companion object {
        private val TEST = listOf("anamla danışmaq istəyirəm" to "Call", "Zaura çatdır ki sabah gəlmirəm" to "Message", "gecə on ikidə Nigarın ad günüdür onu təbrik elə" to "Message", "yutuba girmək istəyirəm" to "Open",
            "yumurta qaynadıram səkkiz dəqiqə say" to "Timer", "axşam səkkizdə paltarı yuyucudan çıxarmağı unutmayım" to "Remind", "pasportum rəfin üstündədir bilmiş ol" to "Remember", "Camaldan mesaj gəlsə dərhal mənə bildir" to "Wait",
            "imtahana hazırlaşacağam heç kim narahat eləməsin" to "Study", "telefona baxmamışam nə baş verib" to "Missed", "kompüterdəki xətti cəbr sənədi lazımdır" to "FromPc", "Camala yaz ki şəklini atsın" to "Message")
    }
}
