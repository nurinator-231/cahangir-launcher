package com.cahangir.asistan.core

/** What the public pages and interfaces of a few places say about an account; text in, numbers out. */
object Numbers {
    /** [main] is the number that matters most, with its word; [more] the others, in words. */
    data class Stat(val main: Long, val word: String, val more: String = "")

    private fun n(json: String, key: String) = Regex("\"$key\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()
    /** "12.4K", "1 234", "3M" */
    fun count(s: String): Long? { val m = Regex("([\\d.,\\s\u00a0]+)([KkMm]?)").find(s.trim()) ?: return null
        val d = m.groupValues[1].replace(Regex("[\\s\u00a0]"), ""); return when (m.groupValues[2].lowercase()) { "k" -> ((d.replace(',', '.').toDoubleOrNull() ?: return null) * 1_000).toLong(); "m" -> ((d.replace(',', '.').toDoubleOrNull() ?: return null) * 1_000_000).toLong(); else -> d.filter(Char::isDigit).toLongOrNull() } }

    fun github(j: String) = n(j, "followers")?.let { Stat(it, "izləyici", listOfNotNull(n(j, "public_repos")?.let { r -> "$r açıq layihə" }).joinToString()) }
    fun bluesky(j: String) = n(j, "followersCount")?.let { Stat(it, "izləyici", listOfNotNull(n(j, "postsCount")?.let { p -> "$p yazı" }).joinToString()) }
    /** t.me/s/name: the page anyone sees in a browser. */
    fun telegram(h: String): Stat? {
        val who = Regex("counter_value\">([^<]+)</span>\\s*<span class=\"counter_type\">(subscriber|member)s?").find(h)?.groupValues?.get(1)?.let(::count) ?: return null
        val views = Regex("tgme_widget_message_views\">([^<]+)<").findAll(h).mapNotNull { count(it.groupValues[1]) }.toList()
        return Stat(who, "abunəçi", if (views.isEmpty()) "" else "son yazıya ${views.last()} baxış")
    }
    fun chess(j: String): Stat? { val best = listOf("chess_rapid" to "rapid", "chess_blitz" to "blitz", "chess_bullet" to "bullet").mapNotNull { (k, w) -> j.substringAfter("\"$k\"", "").let { Regex("\"last\"\\s*:\\s*\\{\\s*\"rating\"\\s*:\\s*(\\d+)").find(it)?.groupValues?.get(1)?.toLong() }?.let { it to w } }
        return best.firstOrNull()?.let { (v, w) -> Stat(v, "xal, $w", best.drop(1).joinToString { "${it.second} ${it.first}" }) } }
    fun lichess(j: String): Stat? { val best = listOf("rapid", "blitz", "bullet").mapNotNull { k -> Regex("\"$k\"\\s*:\\s*\\{[^}]*\"rating\"\\s*:\\s*(\\d+)").find(j)?.groupValues?.get(1)?.toLong()?.let { it to k } }
        return best.firstOrNull()?.let { (v, w) -> Stat(v, "xal, $w", best.drop(1).joinToString { "${it.second} ${it.first}" }) } }
    fun steam(x: String): Stat? { if ("<steamID64>" !in x) return null
        val hours = Regex("<hoursPlayed2Wk>([\\d.,]+)<").find(x)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
        val games = Regex("<hoursPlayed>([\\d.,]+)<").findAll(x).mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }.sum()
        return Stat((hours ?: games).toLong(), "saat, son 2 həftə") }
    fun instagram(j: String) = n(j, "followers_count")?.let { Stat(it, "izləyici", listOfNotNull(n(j, "media_count")?.let { m -> "$m paylaşım" }).joinToString()) }
}
