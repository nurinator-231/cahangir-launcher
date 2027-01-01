package com.cahangir.asistan.core

import java.util.Locale

/** Azerbaijani words as speech recognizers and people write them, brought to one form. Pure Kotlin. */
object Az {
    private const val FROM = "əışçğöüâ"
    private const val TO = "eiscgoua"

    /** Lower case, without the letters that are easily swapped (ə/e, ı/i, ş/s…), without punctuation inside or around. */
    fun fold(text: String): String {
        val out = StringBuilder(text.length)
        for (c in text.lowercase(Locale.ROOT)) {
            val i = FROM.indexOf(c)
            when {
                i >= 0 -> out.append(TO[i])
                c.isLetterOrDigit() || c == ':' || c == '+' -> out.append(c)
                c.isWhitespace() -> out.append(' ')
                // "Chrome-u", "WhatsApp'dan", and the dot that İ leaves behind: the ending joins the word.
            }
        }
        return out.toString().replace(Regex(" +"), " ").trim()
    }

    fun words(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { fold(it).isNotEmpty() }

    private fun vowel(c: Char) = c in "aeiou"

    /** Case endings (kimə, kimi, kimin, kimdən, kimdə), already folded; the letter they may follow keeps out nonsense. */
    private val AFTER_CONSONANT = listOf("a", "e", "i", "u", "in", "un", "dan", "den", "da", "de")
    private val AFTER_VOWEL = listOf("ya", "ye", "na", "ne", "ni", "nu", "yi", "yu", "nin", "nun", "dan", "den", "da", "de")

    private fun strip(w: String, endings: List<String>, afterVowel: Boolean): List<String> = endings.mapNotNull { e ->
        w.removeSuffix(e).takeIf { it.length < w.length && it.length >= 2 && vowel(it.last()) == afterVowel }
    }

    /** [folded] itself and what is left without its case ending and without "my": anama → anama, anam, ana. */
    fun stems(folded: String): Set<String> {
        val out = linkedSetOf(folded)
        out += strip(folded, AFTER_CONSONANT, false)
        out += strip(folded, AFTER_VOWEL, true)
        for (w in out.toList()) {
            out += strip(w, listOf("m"), true)
            out += strip(w, listOf("im", "um"), false)
        }
        return out
    }

    /** "Camal" → "Camala", "Mama" → "Mamaya", "Nərmin" → "Nərminə": to whom. */
    fun dative(name: String): String {
        val last = name.lowercase(Locale.forLanguageTag("az")).lastOrNull { it in "aıouəeiöü" } ?: return name
        val back = last in "aıou"
        return name + (if (name.last().lowercaseChar() in "aıouəeiöü") "y" else "") + if (back) "a" else "ə"
    }

    /** True when [a] and [b] differ by one letter at most (a slip of the recognizer). Only for words of 5 letters and more. */
    fun near(a: String, b: String): Boolean {
        if (a == b) return true
        if (minOf(a.length, b.length) < 5 || kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < minOf(a.length, b.length) && a[i] == b[i]) i++
        return when {
            a.length == b.length -> a.substring(i + 1) == b.substring(i + 1)
            a.length > b.length -> a.substring(i + 1) == b.substring(i)
            else -> a.substring(i) == b.substring(i + 1)
        }
    }

    private val ONES = mapOf("bir" to 1, "iki" to 2, "uc" to 3, "dord" to 4, "bes" to 5, "alti" to 6, "yeddi" to 7, "sekkiz" to 8, "doqquz" to 9)
    private val TENS = mapOf("on" to 10, "iyirmi" to 20, "otuz" to 30, "qirx" to 40, "elli" to 50, "altmis" to 60)

    /** The numbers said in [folded] words, in order: "7 30" → 7, 30; "on beş" → 15; "7:30a" → 7, 30. */
    fun numbers(folded: List<String>): List<Int> {
        val out = ArrayList<Int>()
        var ten = false
        for (w in folded) {
            val digits = Regex("\\d+").findAll(w).mapNotNull { it.value.toIntOrNull() }.toList()
            if (digits.isNotEmpty()) { out += digits; ten = false; continue }
            val s = stems(w)
            val t = s.firstNotNullOfOrNull { TENS[it] }
            val o = s.firstNotNullOfOrNull { ONES[it] }
            when {
                t != null -> { out += t; ten = true }
                o != null && ten -> { out[out.lastIndex] = out.last() + o; ten = false }
                o != null -> out += o
                else -> ten = false
            }
        }
        return out
    }
}
