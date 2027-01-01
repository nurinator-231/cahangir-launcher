package com.cahangir.asistan

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Brain
import com.cahangir.asistan.core.Motion
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * The model on the phone (Gemma 4 E2B, Apache-2.0). Downloaded only by the user's button, loaded only when a sentence is not
 * understood by the plain rules, and given back when the screen closes. Nothing said to it leaves the phone.
 */
class Mind(private val a: MainActivity) {
    private val prefs = a.getSharedPreferences("mind", Context.MODE_PRIVATE)
    private val file = File(a.getExternalFilesDir(null), "gemma-4-E2B-it.litertlm")
    private val main = Handler(Looper.getMainLooper())
    private val one = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var talk: Conversation? = null
    private var broken = false

    val ready get() = !broken && prefs.getBoolean("checked", false) && file.length() == SIZE

    private fun loading(): Int? { // percent, while it downloads
        val id = prefs.getLong("job", -1); if (id < 0) return null
        a.getSystemService(DownloadManager::class.java).query(DownloadManager.Query().setFilterById(id)).use { q ->
            if (!q.moveToFirst()) return null
            return when (q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL, DownloadManager.STATUS_FAILED -> null
                else -> (q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)).coerceAtLeast(0) * 100 / SIZE).toInt()
            }
        }
    }

    fun state() = if (ready) "hazırdır" else loading()?.let { "yüklənir, %$it" } ?: if (file.length() == SIZE) "yoxla" else "yüklə"

    // ---- answering ----

    private fun load(gpu: Boolean): Engine {
        // A driver that crashes takes the app with it: the mark left behind keeps us from trying it again.
        if (gpu) prefs.edit().putBoolean("gpuTrying", true).commit()
        val e = Engine(EngineConfig(modelPath = file.path, backend = if (gpu) Backend.GPU() else Backend.CPU(), cacheDir = a.codeCacheDir.path))
        e.initialize()
        if (gpu) prefs.edit().putBoolean("gpuTrying", false).commit()
        return e
    }

    private fun fresh(e: Engine) = e.createConversation(ConversationConfig(systemInstruction = Contents.of(Brain.PROMPT), samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)))

    private fun gpuGood(): Boolean { if (prefs.getBoolean("gpuTrying", false)) prefs.edit().putBoolean("gpu", false).putBoolean("gpuTrying", false).commit(); return prefs.getBoolean("gpu", false) }

    /** Begins loading, when words come that the rules don't know. */
    fun prepare() { if (ready && engine == null) one.execute { open() } }
    private fun open(): Engine? = engine ?: try { load(gpuGood()).also { engine = it } } catch (_: Throwable) { try { if (prefs.getBoolean("gpu", false)) { prefs.edit().putBoolean("gpu", false).commit(); load(false).also { engine = it } } else { broken = true; null } } catch (_: Throwable) { broken = true; null } }

    /** [then] on the main thread; null when it could not answer. */
    fun ask(question: String, then: (String?) -> Unit) = one.execute {
        val e = open()
        val r = if (e == null) null else try { answer(e, question) } catch (_: Throwable) { null }
        main.post { then(r) }
    }
    private fun answer(e: Engine, question: String): String { val c = fresh(e); talk = c; return try { c.sendMessage(question).toString() } finally { talk = null; c.close() } }

    /** Gives the memory back. */
    fun close() {
        try { talk?.cancelProcess() } catch (_: Throwable) {}
        one.execute { val e = engine; engine = null; try { e?.close() } catch (_: Throwable) {} }
    }

    /** After [close]: its thread ends when the memory is back. */
    fun end() { close(); one.shutdown() }

    // ---- the screen ----

    fun screen(d: Doing, show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button) {
        if (ready) {
            val last = prefs.getString("result", null)
            show("Telefondakı AI", "Gemma 4 E2B, 2,5 GB. Sadə qaydalar cümləni tutmayanda işə düşür, asistan bağlananda yaddaşdan çıxır." + if (last != null) "\n\nSon sınaq: $last" else "\n\nAzərbaycancanı nə qədər tutduğunu bir dəfə sınayaq: 12 cümlə, bir-iki dəqiqə.",
                arrayOf(back, Button("Sına", true) { test(show, back) }), listOf(Row("Sil, 2,5 GB boşalsın") { close(); file.delete(); prefs.edit().clear().apply(); screen(d, show, back) }))
            return
        }
        val now = loading()
        if (now != null) {
            show("Yüklənir, %$now", "Asistanı bağlaya bilərsən, yükləmə davam edir. Bildirişlərdə də görünür.", arrayOf(back, Button("Dayandır") { a.getSystemService(DownloadManager::class.java).remove(prefs.getLong("job", -1)); prefs.edit().remove("job").apply(); file.delete(); screen(d, show, back) }), emptyList())
            val mine = a.turn
            a.main.postDelayed({ if (mine == a.turn) screen(d, show, back) }, 3000)
            return
        }
        if (file.length() == SIZE) { check(d, show, back); return }
        val free = a.getExternalFilesDir(null)?.usableSpace ?: 0
        show("Telefondakı AI", "Sərbəst danışığı başa düşmək üçün Google-un açıq modeli, Gemma 4 E2B. Hər şey telefonda qalır, internetsiz işləyir.\n\nYükləmə 2,5 GB, yalnız Wi-Fi ilə. Boş yer: ${free shr 30} GB." + if (free < SIZE + (1L shl 30)) " Azı 3,5 GB lazımdır." else "",
            if (free < SIZE + (1L shl 30)) arrayOf(back) else arrayOf(back, Button("Yüklə", true) { download(); screen(d, show, back) }), emptyList())
    }

    private fun download() {
        file.delete(); prefs.edit().remove("checked").apply()
        val id = a.getSystemService(DownloadManager::class.java).enqueue(DownloadManager.Request(Uri.parse(URL)).setTitle("Cahangir: telefondakı AI").setAllowedOverMetered(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setDestinationInExternalFilesDir(a, null, file.name))
        prefs.edit().putLong("job", id).apply()
    }

    /** The file must be exactly the one that was tested. */
    private fun check(d: Doing, show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button) {
        show("Yoxlayıram", "Yüklənən faylın tam olduğuna baxıram, bir neçə saniyə.", arrayOf(back), emptyList())
        val mine = a.turn
        a.animate(120_000.0, { x -> a.ui.stage.show(9.0, Motion.Live(orbit = (x * 60) % 1.0)) })
        one.execute {
            val h = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 20)
            // Null when it could not be read: 2.5 GB are not thrown away for that.
            val ok: Boolean? = try { file.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; h.update(b, 0, n) } }; h.digest().joinToString("") { "%02x".format(it) } == SHA } catch (_: Exception) { null }
            main.post {
                if (ok == true) { prefs.edit().putBoolean("checked", true).apply(); broken = false } else if (ok == false) file.delete()
                if (mine != a.turn) return@post
                a.rest()
                if (ok == true) screen(d, show, back) else if (ok == null) show("Faylı oxuya bilmədim", "Silmədim. Asistanı bağlayıb yenidən aç, sonra bir də yoxla.", arrayOf(back), emptyList()) else show("Fayl yarımçıq gəlib", "Sildim. Yenidən yükləyək.", arrayOf(back, Button("Yüklə", true) { download(); screen(d, show, back) }), emptyList())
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
            prefs.edit().putBoolean("gpu", best != null && best === gpu).putBoolean("gpuTrying", false).apply()
            val line = best?.let { "${TEST.size} cümlədən ${it.first} düz, biri orta hesabla %.1f saniyə".format(it.second / 1000.0) } ?: "işləmədi"
            prefs.edit().putString("result", line).apply()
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
        const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
        const val SIZE = 2_481_831_936L
        const val SHA = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"
        private val TEST = listOf("anamla danışmaq istəyirəm" to "Call", "Zaura çatdır ki sabah gəlmirəm" to "Message", "gecə on ikidə Nigarın ad günüdür onu təbrik elə" to "Message", "yutuba girmək istəyirəm" to "Open",
            "yumurta qaynadıram səkkiz dəqiqə say" to "Timer", "axşam səkkizdə paltarı yuyucudan çıxarmağı unutmayım" to "Remind", "pasportum rəfin üstündədir bilmiş ol" to "Remember", "Camaldan mesaj gəlsə dərhal mənə bildir" to "Wait",
            "imtahana hazırlaşacağam heç kim narahat eləməsin" to "Study", "telefona baxmamışam nə baş verib" to "Missed", "kompüterdəki xətti cəbr sənədi lazımdır" to "FromPc", "Camala yaz ki şəklini atsın" to "Message")
    }
}
