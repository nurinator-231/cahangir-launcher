package com.cahangir.launcher.core.model

import java.text.Normalizer
import java.util.Locale

/**
 * App search, case- and accent-insensitive (Azerbaijani ə, ı, ş, ç, ğ, ö, ü match e, i, s, c, g, o, u).
 * Ranking, best first: whole name prefix, a word's prefix, every typed word starts a word ("go ma" → Google Maps),
 * the initials ("gm" → Google Maps), anywhere in the name, then one typo in a word (queries of 4+ letters).
 */
object AppSearch {
    private val combiningMarks = Regex("\\p{Mn}+")
    private val wordSeparators = charArrayOf(' ', '-', '_', '.', '&', '+', ':', '/', '(', ')')

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .lowercase(Locale.ROOT)
            .replace('ı', 'i')
            .replace('ə', 'e')

    private fun words(l: String): List<String> = l.split(*wordSeparators).filter { it.isNotEmpty() }

    /** How well [label] matches [query] (lower is better), or null when it doesn't. Both are normalized. */
    fun rank(label: String, query: String): Int? {
        val l = label
        val q = query
        if (q.isEmpty()) return 0
        val ws = words(l)
        val qs = words(q)
        return when {
            l.startsWith(q) -> 0
            ws.any { it.startsWith(q) } -> 1
            qs.size > 1 && qs.all { part -> ws.any { it.startsWith(part) } } -> 2
            q.length >= 2 && qs.size == 1 && ws.size >= q.length && ws.joinToString("") { it.take(1) }.startsWith(q) -> 3
            l.contains(q) -> 4
            q.length >= 4 && qs.size == 1 && ws.any { w -> nearPrefix(w, q) } -> 5
            else -> null
        }
    }

    /** [word] starts with [q] give or take one letter (a wrong, missing, extra or swapped letter). */
    private fun nearPrefix(word: String, q: String): Boolean {
        if (word.length < q.length - 1) return false
        for (len in (q.length - 1)..(q.length + 1)) {
            if (len > word.length || len < 1) continue
            if (oneEdit(word.substring(0, len), q)) return true
        }
        return false
    }

    private fun oneEdit(a: String, b: String): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        if (a.length == b.length) {
            val diff = a.indices.filter { a[it] != b[it] }
            return diff.size == 1 || (diff.size == 2 && diff[1] == diff[0] + 1 && a[diff[0]] == b[diff[1]] && a[diff[1]] == b[diff[0]])
        }
        val (long, short) = if (a.length > b.length) a to b else b to a
        var i = 0
        while (i < short.length && long[i] == short[i]) i++
        return long.substring(i + 1) == short.substring(i)
    }

    fun <T> filter(items: List<T>, query: String, label: (T) -> String): List<T> {
        val q = normalize(query.trim()).replace(Regex("\\s+"), " ")
        if (q.isEmpty()) return items
        return items.mapNotNull { item -> rank(normalize(label(item)), q)?.let { it to item } }
            .sortedBy { it.first }.map { it.second } // stable: keeps the chosen order within a rank
    }
}
