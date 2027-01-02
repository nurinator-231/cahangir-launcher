package com.cahangir.asistan

import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Brings the model's file, piece by piece: what has come is kept and the rest goes on from there, after a break, a lost network or
 * a closed app. Android's own download service only says "waiting"; this one always knows what for.
 */
object Fetch {
    enum class Step { IDLE, CONNECT, RUN, NO_NET, WAIT_WIFI, RETRY, NO_SPACE, CHECK }

    @Volatile var step = Step.IDLE; private set
    /** Why it waits or what the server said, in words for the screen. */
    @Volatile var why = ""; private set
    /** Bytes in a second, over the last few seconds. */
    @Volatile var speed = 0L; private set
    @Volatile private var thread: Thread? = null
    @Volatile private var job = false
    @Volatile private var seen = false
    @Volatile private var link: HttpURLConnection? = null
    private val lock = Object()

    private fun prefs(c: Context) = c.getSharedPreferences("mind", Context.MODE_PRIVATE)

    /** The two models that were tested: the small one does everything, the big one talks far better and thinks longer. */
    enum class Model(val size: Long, val sha: String, val checked: String) {
        E2B(2_481_831_936L, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415", "checked"),
        E4B(3_486_040_064L, "5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d", "checkedBig");
        val url get() = "https://huggingface.co/litert-community/gemma-4-$name-it-litert-lm/resolve/main/gemma-4-$name-it.litertlm"
        val gb get() = "%.1f GB".format(java.util.Locale.ROOT, size / 1e9).replace('.', ',')
    }
    /** The one that is being brought, or would be. */
    fun target(c: Context) = if (prefs(c).getBoolean("fetchBig", false)) Model.E4B else Model.E2B
    fun target(c: Context, m: Model) { if (target(c) != m) { pause(c); prefs(c).edit().putBoolean("fetchBig", m == Model.E4B).commit() } }
    fun whole(c: Context, m: Model) = File(c.getExternalFilesDir(null), "gemma-4-${m.name}-it.litertlm")
    fun whole(c: Context) = whole(c, target(c))
    private fun part(c: Context) = File(c.getExternalFilesDir(null), "gemma-4-${target(c).name}-it.part")
    private fun size(c: Context) = target(c).size

    /** The user has asked for it and has not stopped it. */
    fun wanted(c: Context) = prefs(c).getBoolean("want", false)
    fun mobile(c: Context) = prefs(c).getBoolean("mobile", false)
    fun have(c: Context) = part(c).length()
    private val live get() = job || seen

    /** From the user's touch, or again on opening while it is [wanted]. */
    fun start(c: Context, mobile: Boolean = mobile(c)) {
        val a = c.applicationContext
        prefs(a).edit().putBoolean("want", true).putBoolean("mobile", mobile).apply()
        seen = true
        schedule(a); go(a); nudge()
    }

    /** Stops; what has come stays. */
    fun pause(c: Context) {
        prefs(c).edit().putBoolean("want", false).apply(); note(c, "dayandırıldı")
        c.getSystemService(JobScheduler::class.java).cancel(JOB); cut()
    }

    fun drop(c: Context) { pause(c); part(c).delete() }

    /** Try at once instead of waiting for the next turn. */
    fun nudge() { synchronized(lock) { lock.notifyAll() } }
    private fun cut() { nudge(); val l = link; if (l != null) Thread { try { l.disconnect() } catch (_: Exception) {} }.start() }

    /** The app is in front, or no more. Without the screen only Android's job keeps it going. */
    fun shown(c: Context, on: Boolean) {
        seen = on
        if (prefs(c).getBoolean(target(c).checked, false)) { if (prefs(c).getLong("job", -1) >= 0) prefs(c).edit().remove("job").apply(); return }
        if (on && (wanted(c) || prefs(c).getLong("job", -1) >= 0)) start(c) else if (!on) nudge()
    }

    private fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        if (job) return
        // Where the network is already good, it is not left to Android to judge it: behind a VPN it may call a Wi-Fi metered.
        val kind = if (mobile(c) || net(c) == Net.GOOD) JobInfo.NETWORK_TYPE_ANY else JobInfo.NETWORK_TYPE_UNMETERED
        try {
            val b = JobInfo.Builder(JOB, ComponentName(c, FetchJob::class.java)).setRequiredNetworkType(kind).setEstimatedNetworkBytes((size(c) - have(c)).coerceAtLeast(1), 0)
            if (Build.VERSION.SDK_INT >= 34) b.setUserInitiated(true)
            note(c, "iş ${if (js.schedule(b.build()) == JobScheduler.RESULT_SUCCESS) "qəbul olundu" else "qəbul olunmadı"}, şəbəkə $kind")
        } catch (e: Exception) { note(c, "iş: $e") }
    }

    enum class Net { NONE, METERED, GOOD }
    fun net(c: Context): Net = try {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val n = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        when {
            n == null || !n.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> Net.NONE
            n.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) -> Net.GOOD
            // A VPN over a Wi-Fi without limits.
            @Suppress("DEPRECATION") (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && cm.allNetworks.mapNotNull(cm::getNetworkCapabilities).any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }) -> Net.GOOD
            else -> Net.METERED
        }
    } catch (_: Exception) { Net.GOOD }
    fun onWifi(c: Context) = try { val cm = c.getSystemService(ConnectivityManager::class.java); cm.activeNetwork?.let(cm::getNetworkCapabilities)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true } catch (_: Exception) { false }

    @Synchronized private fun go(c: Context) {
        if (thread?.isAlive == true) return
        tired = false
        thread = Thread({ try { adopt(c); loop(c) } catch (e: Throwable) { tired = true; note(c, "$e") } finally { step = Step.IDLE; speed = 0; link = null; done?.invoke() } }, "fetch").also { it.start() }
    }
    @Volatile private var done: (() -> Unit)? = null
    /** Nothing can be done now and nobody is looking: Android may try later. */
    @Volatile private var tired = false

    private fun rest(ms: Long) = synchronized(lock) { lock.wait(ms) }

    private fun loop(c: Context) {
        var failed = 0
        while (wanted(c) && live) {
            if (whole(c).length() == size(c)) { finish(c); return }
            val p = part(c)
            if (p.length() > size(c)) p.delete()
            if (p.length() == size(c)) { if (!p.renameTo(whole(c))) { note(c, "ad dəyişmədi"); set(Step.RETRY, "Faylı yerinə qoya bilmədim."); rest(10_000) }; continue }
            if ((c.getExternalFilesDir(null)?.usableSpace ?: 0) < size(c) - p.length() + SPARE) { set(Step.NO_SPACE, ""); rest(10_000); if (!seen) { tired = true; return }; continue }
            when (net(c)) { Net.NONE -> { set(Step.NO_NET, ""); rest(2000); continue }; Net.METERED -> if (!mobile(c)) { set(Step.WAIT_WIFI, ""); rest(2000); if (!seen) { tired = true; return }; continue }; else -> {} }
            val before = p.length()
            val trouble = try { pull(c, p) } catch (e: Exception) { note(c, "$e"); if (e is java.net.UnknownHostException) "Serverin ünvanı tapılmır." else if (e is java.net.SocketTimeoutException) "Server cavab vermir." else if (e is javax.net.ssl.SSLException) "Təhlükəsiz bağlantı qurulmur." else "Bağlantı kəsildi." }
            link = null; speed = 0
            if (p.length() > before) failed = 0
            if (trouble != null && wanted(c) && live) { set(Step.RETRY, trouble); rest(longArrayOf(2000, 5000, 15_000, 30_000, 60_000)[minOf(failed++, 4)]) }
        }
    }

    private fun set(s: Step, w: String) { if (step != s || why != w) { step = s; why = w; } }

    /** Null when all went well or it was told to stop. */
    private fun pull(c: Context, p: File): String? {
        set(Step.CONNECT, "")
        val from = p.length()
        val u = URL(target(c).url).openConnection() as HttpURLConnection; link = u
        u.connectTimeout = 20_000; u.readTimeout = 30_000
        u.setRequestProperty("Accept-Encoding", "identity"); u.setRequestProperty("User-Agent", "Cahangir"); if (from > 0) u.setRequestProperty("Range", "bytes=$from-")
        val code = u.responseCode
        note(c, "$from baytdan, cavab $code, ${u.url.host}, ${net(c)}")
        val start = when (code) { 200 -> 0L; 206 -> u.getHeaderField("Content-Range")?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull() ?: from; else -> { u.disconnect(); return "Server $code cavabı verdi." } }
        if (start > from) { u.disconnect(); return "Server yanlış yerdən göndərir." }
        val total = if (code == 200) u.contentLengthLong else u.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1
        if (total > 0 && total != size(c)) { u.disconnect(); return "Serverdəki fayl başqadır." }
        RandomAccessFile(p, "rw").use { f ->
            f.setLength(start); f.seek(start)
            u.inputStream.use { i ->
                val b = ByteArray(1 shl 18); var at = start; var t = SystemClock.elapsedRealtime(); var since = at
                while (wanted(c) && live) {
                    val n = i.read(b); if (n < 0) break
                    f.write(b, 0, n); at += n
                    if (step != Step.RUN) set(Step.RUN, "")
                    val now = SystemClock.elapsedRealtime()
                    if (now - t >= 1500) { val v = (at - since) * 1000 / (now - t); speed = if (speed == 0L) v else (speed * 2 + v) / 3; t = now; since = at; if (!mobile(c) && net(c) == Net.METERED) { u.disconnect(); return null } }
                }
                if (at > size(c)) { f.setLength(0); return "Fayl gözləniləndən böyük gəldi." }
                if (at < size(c) && wanted(c) && live) return "Bağlantı kəsildi."
            }
        }
        return null
    }

    private fun finish(c: Context) {
        set(Step.CHECK, "")
        val ok = right(whole(c), target(c)) { wanted(c) && live }
        note(c, "yoxlama: $ok")
        when (ok) {
            true -> prefs(c).edit().putBoolean(target(c).checked, true).putBoolean("want", false).putBoolean("fresh", true).apply()
            false -> { whole(c).delete(); set(Step.RETRY, "Fayl zədəli gəldi, yenidən yükləyirəm.") }
            null -> if (wanted(c) && live) prefs(c).edit().putBoolean("want", false).apply()
        }
        if (ok == false) loop(c)
    }

    /** The file must be exactly the one that was tested. Null when it could not be read: 2.5 GB are not thrown away for that. */
    fun right(f: File, m: Model, on: () -> Boolean = { true }): Boolean? = try {
        val h = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 20); var stopped = false
        f.inputStream().use { i -> while (true) { if (!on()) { stopped = true; break }; val n = i.read(b); if (n < 0) break; h.update(b, 0, n) } }
        if (stopped) null else h.digest().joinToString("") { "%02x".format(it) } == m.sha
    } catch (_: Exception) { null }

    /** A download begun by version 0.2 with Android's own service: what has come is taken over. */
    private fun adopt(c: Context) {
        val id = prefs(c).getLong("job", -1); if (id < 0) return
        val dm = c.getSystemService(DownloadManager::class.java)
        var bytes = 0L; var status = -1; var reason = -1
        try { dm.query(DownloadManager.Query().setFilterById(id)).use { q -> if (q.moveToFirst()) {
            status = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)); reason = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            bytes = q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)) } } } catch (e: Exception) { note(c, "$e") }
        note(c, "köhnə yükləmə: hal $status, səbəb $reason, $bytes bayt")
        if (status == DownloadManager.STATUS_SUCCESSFUL && whole(c).length() == size(c)) { prefs(c).edit().remove("job").apply(); return }
        val p = part(c)
        // Renamed first, because Android deletes the file together with its entry.
        val moved = bytes > 0 && p.length() == 0L && whole(c).length() >= bytes && whole(c).renameTo(p)
        try { dm.remove(id) } catch (e: Exception) { note(c, "$e") }
        prefs(c).edit().remove("job").apply()
        if (moved) { Thread.sleep(1500); try { RandomAccessFile(p, "rw").use { it.setLength(bytes) } } catch (e: Exception) { note(c, "$e"); p.delete() } } else if (whole(c).length() != size(c)) whole(c).delete()
        note(c, "götürüldü: ${p.length()}")
    }

    // ---- the record, for when something goes wrong on a phone we can't see ----

    @Synchronized fun note(c: Context, s: String) {
        val t = java.time.LocalTime.now().withNano(0)
        prefs(c).edit().putString("log", ((prefs(c).getString("log", "") ?: "").lines().filter { it.isNotEmpty() }.takeLast(50) + "$t $s").joinToString("\n")).apply()
    }
    fun record(c: Context) = "${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${net(c)}, wifi ${onWifi(c)}, ${have(c)} / ${size(c)}, $step $why, iş $job\n" + (prefs(c).getString("log", "") ?: "")

    // ---- Android's job ----

    const val JOB = 77
    private const val SPARE = 500L shl 20

    fun mb(b: Long) = "${b / 1_000_000}"
    fun percent(c: Context) = (have(c) * 100 / size(c)).toInt()
    fun title(c: Context) = when (step) {
        Step.NO_NET -> "İnternet gözləyirəm"; Step.WAIT_WIFI -> "Wi-Fi gözləyirəm"; Step.NO_SPACE -> "Yer çatmır"; Step.CHECK -> "Faylı yoxlayıram"
        else -> "Yüklənir, %${percent(c)}"
    }
    fun line(c: Context): String {
        val so = "${mb(have(c))} / ${mb(size(c))} MB"
        return when (step) {
            Step.RUN -> so + if (speed > 0) ", saniyədə %.1f MB, ".format(java.util.Locale.ROOT, speed / 1e6).replace('.', ',') + left() else ""
            Step.CONNECT, Step.IDLE -> "$so. Serverə qoşuluram."
            Step.NO_NET -> "$so. Telefonda internet yoxdur, gələn kimi davam edəcəyəm."
            Step.WAIT_WIFI -> "$so. " + if (onWifi(c)) "Bu Wi-Fi telefonda limitli sayılır." else "Telefon indi mobil internetdədir."
            Step.RETRY -> "$so. $why Özüm yenidən yoxlayıram."
            Step.NO_SPACE -> "$so. Azı ${(size(c) - have(c) + SPARE) / 1_000_000} MB boş yer lazımdır."
            Step.CHECK -> "Hamısı gəldi, tam olduğuna baxıram."
        }
    }
    private var leftBytes = 0L
    private fun left(): String { val s = leftBytes / speed.coerceAtLeast(1); return if (s < 90) "bir dəqiqəyə qədər qalıb" else "təxminən ${(s + 30) / 60} dəqiqə qalıb" }

    internal fun run(s: FetchJob, p: JobParameters) {
        val c = s.applicationContext; job = true; note(c, "iş başladı")
        s.tell(p); val ui = android.os.Handler(android.os.Looper.getMainLooper())
        val tick = object : Runnable { override fun run() { if (job) { leftBytes = size(c) - have(c); s.tell(p); ui.postDelayed(this, 2000) } } }
        ui.postDelayed(tick, 1000)
        done = { ui.post { if (job && wanted(c) && !tired) go(c) else if (job) {
            done = null; job = false; val more = wanted(c)
            if (!more && prefs(c).getBoolean(target(c).checked, false)) s.ready()
            note(c, "iş bitdi, davam: $more"); if (Build.VERSION.SDK_INT < 34) c.getSystemService(NotificationManager::class.java).cancel(JOB); s.jobFinished(p, more)
        } } }
        go(c); nudge()
        // The thread may have ended just before.
        ui.postDelayed({ if (job && thread?.isAlive != true) { if (wanted(c)) go(c) else done?.invoke() } }, 3000)
    }

    internal fun stopped(c: Context, reason: Int): Boolean {
        note(c, "iş dayandırıldı: $reason"); job = false; done = null
        // Stopped by the user in Android's list of running apps: that is a stop.
        if (reason == JobParameters.STOP_REASON_USER) prefs(c).edit().putBoolean("want", false).apply()
        if (!live) cut()
        return wanted(c)
    }

    fun measure(c: Context) { leftBytes = size(c) - have(c) }
}

/** Keeps the download going while the assistant is closed. Android shows its notification for as long as it runs. */
class FetchJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean { Fetch.run(this, p); return true }
    override fun onStopJob(p: JobParameters): Boolean = Fetch.stopped(this, p.stopReason)

    private fun channel(): String { getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("fetch", "AI-nin yüklənməsi", NotificationManager.IMPORTANCE_LOW)); return "fetch" }
    private fun open() = PendingIntent.getActivity(this, 76, Intent(this, MainActivity::class.java).setAction(Notice.MIND).putExtra("key", Memory(this).key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun note(title: String, text: String) = Notification.Builder(this, channel()).setSmallIcon(R.drawable.mark_mono).setColor(StageView.ORANGE).setContentTitle(title).setContentText(text).setContentIntent(open()).setOnlyAlertOnce(true)

    internal fun tell(p: JobParameters) {
        val n = note(Fetch.title(this), Fetch.line(this)).setProgress(100, Fetch.percent(this), Fetch.step == Fetch.Step.CHECK).setOngoing(true).build()
        try { if (Build.VERSION.SDK_INT >= 34) setNotification(p, Fetch.JOB, n, JOB_END_NOTIFICATION_POLICY_REMOVE) else getSystemService(NotificationManager::class.java).notify(Fetch.JOB, n) } catch (e: Exception) { Fetch.note(this, "$e") }
    }
    internal fun ready() { val nm = getSystemService(NotificationManager::class.java); nm.cancel(Fetch.JOB); nm.notify(Fetch.JOB + 1, note("Telefondakı AI hazırdır", "Toxun, bir dəfə sınayaq.").setAutoCancel(true).build()) }
}
