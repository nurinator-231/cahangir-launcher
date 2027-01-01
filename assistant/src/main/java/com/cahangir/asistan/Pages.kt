package com.cahangir.asistan

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.cahangir.asistan.core.Account
import com.cahangir.asistan.core.Numbers
import com.cahangir.asistan.core.Sites
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The user's own pages, and the numbers that can be had for them without a password: from public interfaces, and for Instagram with
 * the user's own key. What a place does not give, is not guessed.
 */
object Pages {
    class Look(val account: Account, val stat: Numbers.Stat?, /** More than at the last look. */ val more: Long, val problem: String = "")

    private fun prefs(c: Context) = c.getSharedPreferences("pages", Context.MODE_PRIVATE)
    fun all(c: Context): List<Account> = try { val a = JSONArray(prefs(c).getString("all", "[]")); (0 until a.length()).map { a.getJSONObject(it).let { o -> Account(o.getString("site"), o.getString("name")) } } } catch (_: Exception) { emptyList() }
        .let { l -> val old = Memory(c).channel; if (old != null && l.none { it.site == Sites.YOUTUBE }) listOf(Account(Sites.YOUTUBE, Sites.read(old).let { s -> if (s is Sites.Seen.One) s.account.name else old.removePrefix("@") })) + l else l }
    private fun save(c: Context, l: List<Account>) = prefs(c).edit().putString("all", JSONArray(l.map { JSONObject().put("site", it.site).put("name", it.name) }).toString()).commit()
    fun add(c: Context, a: Account) { save(c, all(c).filter { it != a && !(a.site == Sites.YOUTUBE && it.site == a.site) } + a); if (a.site == Sites.YOUTUBE) { Memory(c).channel = if (a.name.startsWith("UC") && a.name.length == 24) a.name else "@${a.name}"; Memory(c).views = null } }
    fun drop(c: Context, a: Account) { if (a.site == Sites.YOUTUBE) { Memory(c).channel = null; Memory(c).views = null }; if (a.site == Sites.INSTAGRAM) Safe(c)["instagram"] = null; save(c, all(c).filter { it != a }); prefs(c).edit().remove("was $a").apply() }

    fun readable(c: Context, a: Account) = Sites.of(a.site)?.open == true || (a.site == Sites.INSTAGRAM && Safe(c).has("instagram"))

    private fun get(url: String): String {
        val u = URL(url).openConnection() as HttpURLConnection
        try {
            u.connectTimeout = 7000; u.readTimeout = 7000; u.setRequestProperty("User-Agent", "Cahangir"); u.setRequestProperty("Accept-Language", "en")
            return when (val code = u.responseCode) { 200 -> u.inputStream.bufferedReader().readText(); 404 -> throw IllegalStateException("belə ad tapılmadı"); 400, 401, 403 -> throw IllegalStateException(if ("instagram" in url) "açarın vaxtı bitib, yenisini yapışdır" else "sayt indi vermir"); else -> throw IllegalStateException("sayt indi cavab vermir ($code)") }
        } finally { u.disconnect() }
    }

    private fun stat(c: Context, a: Account): Numbers.Stat? = when (a.site) {
        Sites.GITHUB -> Numbers.github(get("https://api.github.com/users/${a.name}"))
        Sites.TELEGRAM -> Numbers.telegram(get("https://t.me/s/${a.name}")) ?: throw IllegalStateException("açıq kanal deyil")
        Sites.BLUESKY -> Numbers.bluesky(get("https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=${a.name}"))
        Sites.CHESS -> Numbers.chess(get("https://api.chess.com/pub/player/${a.name.lowercase()}/stats"))
        Sites.LICHESS -> Numbers.lichess(get("https://lichess.org/api/user/${a.name}"))
        Sites.STEAM -> Numbers.steam(get("https://steamcommunity.com/${if (a.name.length == 17 && a.name.all(Char::isDigit)) "profiles" else "id"}/${a.name}?xml=1"))
        Sites.INSTAGRAM -> instagram(c)
        else -> null
    }

    private fun instagram(c: Context): Numbers.Stat? {
        val key = Safe(c)["instagram"] ?: return null; val p = prefs(c)
        // The key lives 60 days and is renewed on the way, once a week.
        if (System.currentTimeMillis() - p.getLong("igAt", 0) > 7 * 86_400_000L) try { JSONObject(get("https://graph.instagram.com/refresh_access_token?grant_type=ig_refresh_token&access_token=$key")).optString("access_token").let { if (it.length > 60) { Safe(c)["instagram"] = it; p.edit().putLong("igAt", System.currentTimeMillis()).apply() } } } catch (_: Exception) {}
        return Numbers.instagram(get("https://graph.instagram.com/me?fields=username,followers_count,media_count&access_token=${Safe(c)["instagram"]}"))
    }
    /** Whose key it is; null when Instagram does not take it. */
    fun instagramKey(c: Context, key: String, then: (Account?) -> Unit) { val main = Handler(Looper.getMainLooper()); Thread {
        val a = try { JSONObject(get("https://graph.instagram.com/me?fields=username&access_token=$key")).getString("username").let { Account(Sites.INSTAGRAM, it) } } catch (_: Exception) { null }
        if (a != null) { Safe(c)["instagram"] = key; prefs(c).edit().putLong("igAt", System.currentTimeMillis()).apply(); all(c).filter { it.site == Sites.INSTAGRAM && it != a && it.name.equals(a.name, true) }.forEach { o -> save(c, all(c) - o) }; add(c, a) }
        main.post { then(a) } }.start() }

    /** All at once; [each] on the main thread as they come, [end] when all have come. */
    fun look(c: Context, accounts: List<Account>, each: (Look) -> Unit, end: () -> Unit) {
        val main = Handler(Looper.getMainLooper()); val pool = Executors.newFixedThreadPool(4); val p = prefs(c)
        for (a in accounts) pool.execute {
            val l = try { val s = stat(c, a)
                if (s == null) Look(a, null, 0, if (readable(c, a)) "rəqəm oxunmadı" else "") else {
                    val was = p.getString("was $a", null)?.split(' ')?.mapNotNull(String::toLongOrNull); val now = System.currentTimeMillis()
                    // Within the hour the comparison stays with the earlier look.
                    if (was == null || was.size < 2 || now - was[0] > 3_600_000) p.edit().putString("was $a", "$now ${s.main}").apply()
                    Look(a, s, if (was != null && was.size > 1) s.main - was[1] else 0) }
            } catch (e: java.io.IOException) { Look(a, null, 0, "internet yoxdur") } catch (e: Exception) { Look(a, null, 0, e.message.orEmpty()) }
            main.post { each(l) }
        }
        pool.shutdown(); Thread { pool.awaitTermination(30, TimeUnit.SECONDS); main.post(end) }.start()
    }
}
