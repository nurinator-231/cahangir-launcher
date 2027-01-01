package com.cahangir.asistan

import android.os.Handler
import android.os.Looper
import com.cahangir.asistan.core.When
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime

/** Public view counts of a channel's newest videos, from YouTube's own public feed: no account, no key, nothing about the user is sent. */
object Views {
    class Video(val id: String, val title: String, val views: Long, val more: Long)
    /** [keep] is stored for the next comparison; [since] says when the last one was. */
    class Result(val name: String, val videos: List<Video>, val keep: String, val since: String, val first: Boolean, val problem: String = "")

    fun spaced(n: Long) = "%,d".format(java.util.Locale.ROOT, n).replace(',', '\u202F')

    private fun get(url: String): String {
        var code = 0
        repeat(3) { n ->
            if (n > 0) Thread.sleep(700L * n)
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)"); c.setRequestProperty("Accept-Language", "en")
                code = c.responseCode
                if (code == 200) return c.inputStream.bufferedReader().readText()
            } finally { c.disconnect() }
        }
        throw IllegalStateException("YouTube cavabı: $code")
    }

    private val ID = Regex("UC[A-Za-z0-9_-]{22}")
    private fun channelId(said: String): String? {
        ID.find(said)?.let { return it.value }
        val handle = said.trim().substringAfterLast('@').substringBefore('/').substringBefore('?').replace(" ", "")
        if (handle.isEmpty()) return null
        val page = get("https://www.youtube.com/@" + URLEncoder.encode(handle, "UTF-8"))
        return Regex("channel_id=(${ID.pattern})|\"externalId\":\"(${ID.pattern})\"|youtube\\.com/channel/(${ID.pattern})").find(page)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
    }

    fun parse(feed: String): Pair<String, List<Triple<String, String, Long>>> {
        fun plain(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        val head = feed.substringBefore("<entry>")
        val name = Regex("<title>([^<]*)</title>").find(head)?.groupValues?.get(1).orEmpty()
        return plain(name) to feed.split("<entry>").drop(1).mapNotNull { e ->
            val id = Regex("<yt:videoId>([^<]+)<").find(e)?.groupValues?.get(1) ?: return@mapNotNull null
            Triple(id, plain(Regex("<title>([^<]*)</title>").find(e)?.groupValues?.get(1).orEmpty()), Regex("statistics views=\"(\\d+)\"").find(e)?.groupValues?.get(1)?.toLongOrNull() ?: 0)
        }
    }

    /** [then] runs on the main thread. */
    fun load(channel: String, last: String?, then: (Result) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val r = try {
                val old = last?.let { try { JSONObject(it) } catch (_: Exception) { null } }
                val id = old?.optString("channel")?.ifEmpty { null } ?: channelId(channel)
                if (id == null) Result("", emptyList(), "", "", true, "“$channel” adlı kanal tapılmadı.")
                else {
                    val (name, videos) = parse(get("https://www.youtube.com/feeds/videos.xml?channel_id=$id"))
                    val before = old?.optJSONObject("views"); val at = old?.optLong("at") ?: 0
                    val now = System.currentTimeMillis()
                    // Asked twice within the hour, the comparison stays with the earlier look.
                    val keep = if (before != null && now - at < 3_600_000) last else JSONObject().put("channel", id).put("at", now).put("views", JSONObject().apply { videos.forEach { put(it.first, it.third) } }).toString()
                    Result(name, videos.map { (v, t, n) -> Video(v, t, n, if (before == null) 0 else maxOf(0, n - before.optLong(v, 0))) }, keep!!, if (at > 0) When.say(Notice.time(at), LocalDateTime.now()) + "-də" else "", before == null,
                        if (videos.isEmpty()) "Kanalda açıq video görünmür." else "")
                }
            } catch (x: java.io.IOException) { Result("", emptyList(), "", "", true, "İnternet yoxdur və ya YouTube cavab vermədi.") }
            catch (x: Exception) { Result("", emptyList(), "", "", true, x.message ?: "Alınmadı.") }
            main.post { then(r) }
        }.start()
    }
}
