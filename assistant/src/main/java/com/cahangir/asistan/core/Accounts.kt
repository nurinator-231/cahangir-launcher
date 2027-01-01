package com.cahangir.asistan.core

/** One of the user's own pages somewhere: [site] is a name from [Sites], [name] what stands in its address. */
data class Account(val site: String, val name: String)

/** A place where people have pages. [link] holds the page's address with * for the name. */
class Site(val name: String, val link: String, private val hosts: List<String>, private val said: Set<String>, val packages: List<String> = emptyList(), /** Numbers can be read without an account. */ val open: Boolean = false) {
    fun page(n: String) = link.replace("*", n)
    fun isSaid(folded: String) = Az.stems(folded).any { it in said || it.removeSuffix("im") in said || it.removeSuffix("m") in said }
    fun holds(host: String) = hosts.any { host == it || host.endsWith(".$it") }
}

object Sites {
    const val YOUTUBE = "YouTube"; const val TELEGRAM = "Telegram kanalı"; const val GITHUB = "GitHub"; const val INSTAGRAM = "Instagram"; const val CHESS = "Chess.com"; const val LICHESS = "Lichess"; const val BLUESKY = "Bluesky"; const val STEAM = "Steam"; const val WEB = "Sayt"
    val all = listOf(
        Site(YOUTUBE, "https://www.youtube.com/@*", listOf("youtube.com", "youtu.be"), setOf("youtube", "yutub", "yutup", "yutube"), listOf("com.google.android.youtube"), true),
        Site(INSTAGRAM, "https://www.instagram.com/*", listOf("instagram.com", "instagr.am"), setOf("instagram", "instaqram", "insta"), listOf("com.instagram.android")),
        Site("TikTok", "https://www.tiktok.com/@*", listOf("tiktok.com"), setOf("tiktok", "tiktak"), listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
        Site(TELEGRAM, "https://t.me/*", listOf("t.me", "telegram.me"), setOf("telegram", "teleqram"), listOf("org.telegram.messenger", "org.telegram.messenger.web"), true),
        Site("Facebook", "https://www.facebook.com/*", listOf("facebook.com", "fb.com", "fb.me"), setOf("facebook", "feysbuk", "fb"), listOf("com.facebook.katana", "com.facebook.lite")),
        Site("X", "https://x.com/*", listOf("x.com", "twitter.com"), setOf("twitter", "tvitter", "x"), listOf("com.twitter.android")),
        Site("Threads", "https://www.threads.com/@*", listOf("threads.com", "threads.net"), setOf("threads", "treds"), listOf("com.instagram.barcelona")),
        Site("LinkedIn", "https://www.linkedin.com/in/*", listOf("linkedin.com"), setOf("linkedin", "linkdin"), listOf("com.linkedin.android")),
        Site("Snapchat", "https://www.snapchat.com/add/*", listOf("snapchat.com"), setOf("snapchat", "snap"), listOf("com.snapchat.android")),
        Site(GITHUB, "https://github.com/*", listOf("github.com"), setOf("github", "githab", "qithab"), listOf("com.github.android"), true),
        Site("Twitch", "https://www.twitch.tv/*", listOf("twitch.tv"), setOf("twitch", "tvic"), listOf("tv.twitch.android.app")),
        Site("Pinterest", "https://www.pinterest.com/*", listOf("pinterest.com", "pin.it"), setOf("pinterest"), listOf("com.pinterest")),
        Site("Reddit", "https://www.reddit.com/user/*", listOf("reddit.com"), setOf("reddit"), listOf("com.reddit.frontpage")),
        Site(BLUESKY, "https://bsky.app/profile/*", listOf("bsky.app"), setOf("bluesky"), listOf("xyz.blueskyweb.app"), true),
        Site("SoundCloud", "https://soundcloud.com/*", listOf("soundcloud.com"), setOf("soundcloud"), listOf("com.soundcloud.android")),
        Site(CHESS, "https://www.chess.com/member/*", listOf("chess.com"), setOf("chess", "sahmat"), listOf("com.chess"), true),
        Site(LICHESS, "https://lichess.org/@/*", listOf("lichess.org"), setOf("lichess", "lices"), listOf("org.lichess.mobileV2", "org.lichess.mobileapp"), true),
        Site(STEAM, "https://steamcommunity.com/id/*", listOf("steamcommunity.com"), setOf("steam", "stim"), listOf("com.valvesoftware.android.steam.community"), true),
    )
    fun of(name: String) = all.firstOrNull { it.name == name }
    fun named(folded: String) = all.firstOrNull { it.isSaid(folded) }

    sealed interface Seen {
        data class One(val account: Account) : Seen
        /** A name without saying where. */
        data class Name(val name: String) : Seen
        data class TelegramKey(val id: Int, val hash: String) : Seen
        data class InstagramKey(val token: String) : Seen
        /** A link that leads to something other than a page of someone. */
        data object NotAPage : Seen
        data object Nothing : Seen
    }

    private val SKIP = setOf("channel", "c", "user", "in", "add", "profile", "member", "id", "company", "s", "profiles", "@", "people")
    private val NOT_NAMES = setOf("p", "reel", "reels", "watch", "shorts", "video", "status", "groups", "share", "stories", "explore", "results", "playlist", "feed", "home", "login", "joinchat", "search", "hashtag", "events", "photo", "pin", "r")

    /** Whatever was typed, pasted or shared: a link, "instagram cahangir", "@cahangir", or the keys from Telegram's and Instagram's own sites. */
    fun read(typed: String): Seen {
        val t = typed.trim()
        val hash = Regex("(?<![0-9a-zA-Z])[0-9a-f]{32}(?![0-9a-zA-Z])").find(t)
        if (hash != null) Regex("(?<![0-9a-zA-Z])\\d{4,10}(?![0-9a-zA-Z])").find(t.replace(hash.value, " "))?.let { return Seen.TelegramKey(it.value.toInt(), hash.value) }
        Regex("(?<![0-9a-zA-Z])IG[A-Za-z0-9_-]{60,}").find(t)?.let { return Seen.InstagramKey(it.value) }
        // A bare word with a dot and a slash is a link too.
        val link = Regex("(?i)(?:https?://)?((?:[a-z0-9-]+\\.)+[a-z]{2,})(/[^\\s?#]*)").find(t)
        if (link != null) {
            val host = link.groupValues[1].lowercase().removePrefix("www.").removePrefix("m.")
            val s = all.firstOrNull { it.holds(host) } ?: return if (link.value.startsWith("http")) Seen.One(Account(WEB, link.value.substringAfter("://").trimEnd('/'))) else Seen.Nothing
            val parts = link.groupValues[2].split('/').filter { it.isNotEmpty() }
            val at = parts.indexOfFirst { it !in SKIP }; val name = parts.getOrNull(at)?.removePrefix("@")?.trim().orEmpty()
            if (name.isEmpty() || name.lowercase() in NOT_NAMES || (s.name == TELEGRAM && name.startsWith("+")) || !Regex("[\\p{L}\\p{N}._%-]+").matches(name)) return Seen.NotAPage
            return Seen.One(Account(s.name, name))
        }
        val w = Az.words(t); val f = w.map(Az::fold)
        val i = f.indices.firstOrNull { named(f[it]) != null }
        val rest = w.filterIndexed { k, _ -> k != i && f[k] !in setOf("hesabim", "kanalim", "adim", "profilim", "hesabi", "kanali", "profil", "hesab", "kanal", "da", "de") }
        if (rest.size > 3) return Seen.Nothing
        val name = rest.joinToString("").removePrefix("@").trim(',', '.', ':')
        if (!Regex("[\\p{L}\\p{N}._-]{2,60}").matches(name)) return Seen.Nothing
        return if (i != null) Seen.One(Account(named(f[i])!!.name, name)) else Seen.Name(name)
    }
}
