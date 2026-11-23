package com.cahangir.launcher.core.model

import java.text.Normalizer
import java.util.Locale

/** Case- and accent-insensitive app search. Ranking: label prefix, word prefix, substring. */
object AppSearch {
    private val combiningMarks = Regex("\\p{Mn}+")
    private val wordSeparators = charArrayOf(' ', '-', '_', '.', '&')

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .lowercase(Locale.ROOT)
            .replace('ı', 'i')

    fun <T> filter(items: List<T>, query: String, label: (T) -> String): List<T> {
        val q = normalize(query.trim())
        if (q.isEmpty()) return items
        return items.mapNotNull { item ->
            val l = normalize(label(item))
            val rank = when {
                l.startsWith(q) -> 0
                l.split(*wordSeparators).any { it.startsWith(q) } -> 1
                l.contains(q) -> 2
                else -> return@mapNotNull null
            }
            rank to item
        }.sortedBy { it.first }.map { it.second } // stable: keeps alphabetical order within a rank
    }
}
