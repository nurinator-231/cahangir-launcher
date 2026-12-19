package com.cahangir.launcher.core.voice

import java.util.Locale

/**
 * "Hey Cahangir, WhatsApp-ı aç": a spoken or typed request to open an installed app, understood on the phone itself
 * (no server, instant). Pure Kotlin, unit-tested.
 *
 * It answers only when the sentence has an open verb ("aç", "açın", "başlat", "işə sal", "open", "launch", "start")
 * and names an installed app; anything else goes to the normal command pipeline. Azerbaijani case endings stuck to
 * the name are allowed ("WhatsApp-ı", "Chrome'u", "kameranı"), and a name of several words must appear in order.
 * When two apps match, the longer name wins ("Google Maps" over "Google").
 */
object OpenAppCommand {
    private val VERBS = listOf("aç", "açın", "açarsan", "açsana", "başlat", "işə sal", "ise sal", "open", "launch", "start")
    /** Case endings and the like that speech recognizers glue to a name. */
    private val SUFFIXES = listOf("i", "u", "ü", "ni", "nu", "nü", "yi", "yu", "yü", "a", "ə", "ya", "yə", "na", "nə")
    /** Words that may precede the verb and say nothing about which app. */
    private val FILLER = setOf("hey", "ay", "ae", "cahangir", "zəhmət", "olmasa", "proqramini", "proqrami", "tətbiqini",
        "tətbiqi", "app", "the", "please", "bir", "mənə", "menə", "zehmet")

    data class Target<K>(val key: K, val label: String)

    /** The app [text] asks to open, or null. [apps]: every launchable app's key and visible name. */
    fun <K> match(text: String, apps: List<Target<K>>): Target<K>? {
        val said = normalize(text)
        if (VERBS.none { v -> containsWord(said, normalize(v)) }) return null
        val words = said.split(' ').filter { it.isNotEmpty() && it !in FILLER }
        var best: Target<K>? = null
        var bestLength = 0
        for (app in apps) {
            val name = normalize(app.label).split(' ').filter { it.isNotEmpty() }
            if (name.isEmpty() || name.joinToString("").length < 2) continue
            if (matchesName(words, name) && name.joinToString(" ").length > bestLength) {
                best = app
                bestLength = name.joinToString(" ").length
            }
        }
        return best
    }

    /** True when the words of [name] appear in [words] in a row, the last one possibly with a case ending. */
    private fun matchesName(words: List<String>, name: List<String>): Boolean {
        if (words.size < name.size) return false
        for (start in 0..words.size - name.size) {
            var ok = true
            for (i in name.indices) {
                val w = words[start + i]
                val n = name[i]
                val last = i == name.lastIndex
                if (!(w == n || (last && SUFFIXES.any { s -> w == n + s }))) { ok = false; break }
            }
            if (ok) return true
        }
        return false
    }

    private fun containsWord(said: String, verb: String): Boolean =
        " $said ".contains(" $verb ")

    /**
     * Lower case with ı and i folded together (a recognizer writes "İnstagramı", "instagrami" or "INSTAGRAMI" for the
     * same word), no punctuation; apostrophes and hyphens are dropped so endings join the name.
     */
    fun normalize(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace("\u0307", "")
            .replace('ı', 'i')
            .replace(Regex("[-'’`´]"), "")
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
