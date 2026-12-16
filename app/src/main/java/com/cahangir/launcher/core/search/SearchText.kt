package com.cahangir.launcher.core.search

/** Search matching that ignores case and Azerbaijani/Turkish letters (`ders` finds `Dərs`, `cal` finds `Çal`). */
object SearchText {
    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text.lowercase()) sb.append(
            when (c) {
                'ə' -> 'e'; 'ı' -> 'i'; 'ö' -> 'o'; 'ü' -> 'u'; 'ş' -> 's'; 'ç' -> 'c'; 'ğ' -> 'g'; 'â' -> 'a'; 'î' -> 'i'
                else -> c
            },
        )
        return sb.toString().trim()
    }

    /** True when every word of [query] starts a word in [text] (or appears inside it, for longer words). */
    fun matches(text: String, query: String): Boolean {
        val q = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (q.isEmpty()) return false
        val t = normalize(text)
        val words = t.split(' ', '-', '/', '·', ',', '.').filter { it.isNotEmpty() }
        return q.all { part -> words.any { it.startsWith(part) } || (part.length >= 3 && t.contains(part)) }
    }
}
