package com.cahangir.asistan

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Motion
import com.cahangir.asistan.core.Wire
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The user's own computer, where "Cahangir" for Windows runs: looks for files there and brings them. Direct, over their own network. */
class Pc(private val a: MainActivity, private val d: Doing) {
    private val ui get() = a.ui
    private val close get() = Button("Bağla") { a.home(false) }
    private val main = Handler(Looper.getMainLooper())

    private fun <T> work(job: () -> T, then: (T?, String) -> Unit) {
        val mine = a.turn
        Thread { val r = try { job() to "" } catch (x: Exception) { null to (x.message ?: "") }; main.post { if (mine == a.turn) { a.rest(); then(r.first, r.second) } } }.start()
    }
    private fun show(title: String, note: String = "", vararg b: Button = arrayOf(close), rows: List<Row> = emptyList()) {
        a.fresh(); a.rest(); a.backWorks(true); a.hideKeyboard(); ui.center(); ui.words(true); ui.line(); ui.title.text = title; ui.sub.text = note; ui.buttons(*b); ui.rows(rows)
    }
    private fun busy(title: String, note: String) { show(title, note); a.animate(60_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 36) % 1.0)) }) }

    private fun allowed(then: () -> Unit) {
        // Android 17 asks before an app may speak with other devices on the same network.
        if (Build.VERSION.SDK_INT < 37 || a.phone.can(LOCAL)) { then(); return }
        a.granted = { if (a.phone.can(LOCAL)) then() else show("Şəbəkə icazəsi lazımdır", "Kompüterlə eyni Wi-Fi-da danışmaq üçün Android bu icazəni istəyir.", close, Button("Yenidən", true) { allowed(then) }) }
        a.leaveFor { a.requestPermissions(arrayOf(LOCAL), MainActivity.LOCAL) }
    }

    fun screen() {
        val pc = saved(a)
        if (pc == null) {
            d.askLine("Kompüteri qoşaq", "Kompüterdə Cahangiri aç, orada “Telefonu qoş” yaz. Çıxan 16 işarəli kodu bura yaz. İkisi eyni Wi-Fi-da olsun.", "XXXX XXXX XXXX XXXX") { t ->
                val code = Wire.code(t)
                if (code == null) show("Kod belə deyil", "16 hərf və rəqəm olmalıdır.", close, Button("Yenidən", true) { screen() }) else allowed { pair(code) }
            }
        } else show(pc.optString("name"), "Qoşulub. “Fizika faylını kompüterdən gətir” de. Kompüterdən göndərdiyin fayllar asistanı açanda gəlir.", close, rows = listOf(
            Row("Kompüterdən gələnlərə bax") { outbox(true) }, Row("Ayır", "") { a.memory.pc = null; screen() }))
    }

    private fun pair(code: String) {
        busy("Kompüteri axtarıram", "Eyni Wi-Fi-da olan Cahangiri tapıram.")
        work({
            val key = Wire.key(code)
            val w = connect(around(), key) ?: throw IllegalStateException("")
            w.use { val h = JSONObject(it.run { send("{\"do\":\"hello\"}"); takeText() }); JSONObject().put("name", h.getString("name")).put("key", Base64.encodeToString(key, Base64.NO_WRAP)).put("ips", h.getJSONArray("ips")) }
        }) { r, _ ->
            if (r == null) show("Tapılmadı", "Kompüterdə Cahangir açıq olsun, ikisi eyni Wi-Fi-da olsun, kod düz olsun. Universitet Wi-Fi-ı cihazları bir-birindən ayıra bilər, onda telefonun hotspot-u işləyir.", close, Button("Yenidən", true) { screen() })
            else { a.memory.pc = r.toString(); a.sound.done(); show("Qoşuldu", r.getString("name")) }
        }
    }

    private fun <T> talk(job: (Wire) -> T): T {
        val pc = saved(a) ?: throw IllegalStateException("")
        val w = open(a, 1500) ?: throw IllegalStateException("${pc.optString("name")} görünmür. Kompüter və orada Cahangir açıq, ikisi eyni şəbəkədə olmalıdır.")
        return w.use(job)
    }

    fun bring(what: String) {
        if (saved(a) == null) { screen(); return }
        if (what.isEmpty()) { show("Hansı faylı?"); val mine = a.turn; a.speak("Hansı faylı?") { if (mine == a.turn) a.listen { bring(it) } }; return }
        allowed {
            busy("Axtarıram", "“$what”")
            work({ talk { w -> w.send(JSONObject().put("do", "find").put("q", what).toString()); files(JSONObject(w.takeText())) } }) { r, why ->
                when {
                    r == null -> { show("Kompüterə çatmadım", why); a.speak("Kompüterə çatmadım") }
                    r.isEmpty() -> { show("Belə fayl tapmadım", "“$what”. Kompüterdə axtardığım qovluqlar orada “qovluqlar” yazanda görünür."); a.speak("Belə fayl tapmadım") }
                    r.size == 1 || r[0].sure -> get(r[0])
                    else -> { show("Hansı?", "", close, rows = r.map { f -> Row(f.name, "${size(f.size)}\n${f.place}") { get(f) } }); a.speak("Hansı?") }
                }
            }
        }
    }

    /** Something to be done on the computer itself: its sound, music, lock, an app. */
    fun order(what: String, arg: String) {
        if (saved(a) == null) { screen(); return }
        fun send() = allowed { busy("Kompüterə deyirəm", "")
            work({ talk { w -> w.send(JSONObject().put("do", "order").put("what", what).put("arg", arg).toString()); JSONObject(w.takeText()) } }) { r, why ->
                if (r == null) { show("Kompüterə çatmadım", why); a.speak("Kompüterə çatmadım") } else if (r.has("error")) { val e = r.getString("error").let { if (it == "?") "Kompüterdəki Cahangir köhnədir, yenisini aç." else it }; show("Alınmadı", e); a.speak("Alınmadı") } else d.done(r.optString("ok", "Oldu"), "Kompüterdə") } }
        if (what == "off" || what == "sleep") show(if (what == "off") "Kompüteri söndürüm?" else "Kompüteri yatırım?", if (what == "off") "Açıq qalan işlər saxlanmaya bilər. 30 saniyə vaxt verirəm, orada dayandıra bilərsən." else "", close, Button(if (what == "off") "Söndür" else "Yatır", true) { send() }) else send()
    }

    class Found(val id: String, val name: String, val size: Long, val place: String, val sure: Boolean)
    private fun files(o: JSONObject): List<Found> { val l = o.getJSONArray("files"); return (0 until l.length()).map { i -> l.getJSONObject(i).run { Found(getString("id"), getString("name"), getLong("size"), optString("place"), optBoolean("sure")) } } }
    private fun size(n: Long) = when { n < 1 shl 20 -> "${maxOf(1, n shr 10)} KB"; n < 1L shl 30 -> "${n shr 20} MB"; else -> "%.1f GB".format(n / 1073741824.0) }

    private fun get(f: Found) {
        show("Gətirirəm", "${f.name}, ${size(f.size)}"); var part = 0.0
        a.animate(3_600_000.0, { _ -> ui.stage.show(9.0, Motion.Live(close = part)) })
        work({ talk { w -> receive(a, w, f) { part = it } } }) { uri, why ->
            if (uri == null) { show("Gəlmədi", why.ifEmpty { "Əlaqə kəsildi. Yarımçıq faylı sildim." }); return@work }
            a.sound.done(); show("Gəldi", "${f.name}\nDownloads/Cahangir", close, Button("Aç", true) { view(uri, f.name) }); a.speak("Gəldi")
        }
    }

    private fun view(uri: Uri, name: String) = try {
        a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type(name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)); a.finishAndRemoveTask()
    } catch (_: Exception) { ui.sub.text = "Bu faylı açan app tapılmadı. Fayl Downloads/Cahangir qovluğundadır." }

    /** What was sent from the computer. Asked quietly on opening; [loud]: the user asked. */
    fun outbox(loud: Boolean) = allowed {
        busy("Baxıram", "")
        work({ talk { w -> w.send("{\"do\":\"outbox\"}"); files(JSONObject(w.takeText())) } }) { r, why ->
            if (r == null) show("Kompüterə çatmadım", why)
            else if (r.isEmpty()) show("Gələn fayl yoxdur", "Kompüterdə “telefona göndər …” yaz.")
            else show("Kompüterdən gələnlər", "", close, rows = r.map { f -> Row(f.name, size(f.size)) { get(f) } })
        }
    }

    /** Shared from another app: to the computer's Cahangir folder. */
    fun put(uri: Uri) {
        if (saved(a) == null) { screen(); return }
        allowed {
            val (name, size) = try { a.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) (it.getString(0) ?: "fayl") to it.getLong(1) else null } ?: ("fayl" to 0L) } catch (_: Exception) { show("Faylı oxuya bilmədim", "Göndərən app onu verə bilmədi. Oradan bir də paylaş."); return@allowed }
            show("Kompüterə göndərirəm", name); var part = 0.0
            a.animate(3_600_000.0, { _ -> ui.stage.show(9.0, Motion.Live(close = part)) })
            work({ talk { w ->
                w.send(JSONObject().put("do", "put").put("name", name).put("size", size).toString()); if (w.takeText() != "ok") throw IllegalStateException("Kompüter qəbul etmədi.")
                var sent = 0L; val b = ByteArray(1 shl 18)
                a.contentResolver.openInputStream(uri)!!.use { i -> while (true) { val n = i.read(b); if (n < 0) break; w.send(b, n); sent += n; if (size > 0) part = sent.toDouble() / size } }
                w.send(ByteArray(0)); JSONObject(w.takeText()).getString("place")
            } }) { r, why -> if (r == null) show("Getmədi", why.ifEmpty { "Əlaqə kəsildi." }) else { a.sound.done(); show("Kompüterdədir", "$name\n$r"); a.main.postDelayed(a.leave, 2500) } }
        }
    }

    companion object {
        private const val LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"
        fun saved(c: Context): JSONObject? = Memory(c).pc?.let { try { JSONObject(it) } catch (_: Exception) { null } }

        /** Computers that answer on this network. */
        private fun around(): List<String> = try {
            DatagramSocket().use { s ->
                s.broadcast = true; s.soTimeout = 300; val q = "CAHANGIR1?".toByteArray(); val seen = LinkedHashSet<String>()
                val ways = java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")
                repeat(4) {
                    ways.forEach { w -> try { s.send(DatagramPacket(q, q.size, w, Wire.PORT)) } catch (_: Exception) {} }
                    val end = System.currentTimeMillis() + 500; val b = DatagramPacket(ByteArray(64), 64)
                    while (System.currentTimeMillis() < end) try { s.receive(b); if (String(b.data, 0, b.length).startsWith("CAHANGIR1!")) seen += b.address.hostAddress!! } catch (_: java.net.SocketTimeoutException) {}
                    if (seen.isNotEmpty()) return seen.toList()
                }
                seen.toList()
            }
        } catch (_: Exception) { emptyList() }

        /** On opening: how many files wait on the computer. Quick and silent; nothing happens when it is not there. */
        fun glance(c: Context, then: (Int) -> Unit) {
            val pc = saved(c) ?: return
            if (Build.VERSION.SDK_INT >= 37 && !Phone(c).can(LOCAL)) return
            val main = Handler(Looper.getMainLooper())
            Thread {
                try {
                    val ips = pc.getJSONArray("ips").let { l -> (0 until l.length()).map(l::getString) }
                    connect(ips, Base64.decode(pc.getString("key"), Base64.NO_WRAP), 900)?.use { w -> w.send("{\"do\":\"hello\"}"); val n = JSONObject(w.takeText()).optInt("outbox"); if (n > 0) main.post { then(n) } }
                } catch (_: Exception) {}
            }.start()
        }

        /** Every address at once; the first that answers with the right code wins. */
        private fun connect(hosts: List<String>, key: ByteArray, wait: Int = 2500): Wire? {
            if (hosts.isEmpty()) return null
            val pool = Executors.newFixedThreadPool(minOf(8, hosts.size)); val all = ExecutorCompletionService<Wire?>(pool)
            hosts.forEach { h -> all.submit { try { Wire.call(h, Wire.PORT, key, wait) } catch (_: Exception) { null } } }
            var won: Wire? = null
            for (i in hosts.indices) { val w = all.poll(wait + 4500L, TimeUnit.MILLISECONDS)?.get() ?: continue; if (won == null) won = w else w.close(); if (won != null) break }
            pool.shutdown()
            return won
        }

        fun open(c: Context, wait: Int): Wire? {
            val pc = saved(c) ?: return null; val key = Base64.decode(pc.getString("key"), Base64.NO_WRAP)
            val ips = pc.getJSONArray("ips").let { l -> (0 until l.length()).map(l::getString) }
            connect(ips, key, wait)?.let { return it }
            // Another address since last time.
            val now = around().filter { it !in ips }
            if (now.isEmpty()) return connect(ips, key, wait + 2000)  // a network that was asleep answers the second time
            return connect(now, key, wait)?.also { Memory(c).pc = pc.put("ips", JSONArray(now + ips.take(6))).toString() }
        }

        private fun type(name: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

        private fun receive(c: Context, w: Wire, f: Found, progress: (Double) -> Unit): Uri {
            w.send(JSONObject().put("do", "get").put("id", f.id).toString())
            val size = JSONObject(w.takeText()).let { if (it.has("error")) throw IllegalStateException(it.getString("error")) else it.getLong("size") }
            val r = c.contentResolver
            val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, f.name); put(MediaStore.Downloads.MIME_TYPE, type(f.name)); put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Cahangir"); put(MediaStore.Downloads.IS_PENDING, 1)
            }) ?: throw IllegalStateException("Telefonda yer açılmadı.")
            try {
                var got = 0L
                r.openOutputStream(uri)!!.use { o -> while (true) { val b = w.take(); if (b.isEmpty()) break; o.write(b); got += b.size; progress(if (size > 0) got.toDouble() / size else 1.0) } }
                if (got != size) throw IllegalStateException("")
                r.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                return uri
            } catch (e: Exception) { r.delete(uri, null, null); throw e }
        }
    }
}
