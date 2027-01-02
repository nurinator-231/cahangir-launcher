package com.cahangir.asistan.core

/** What the user asked to be remembered, in their own words, and how it is found again. */
data class Fact(val text: String, val at: Long, /** Told about themselves in talk, not asked to be kept. */ val self: Boolean = false)

object Facts {
    private val EMPTY = setOf("harada", "hardadir", "haradadir", "hara", "haraya", "kimdedir", "kimde", "nedir", "necedir", "neceydi", "haradaydi", "kime", "ne", "necenci", "kim", "harda",
        "yadinda", "menim", "men", "mene", "bu", "o", "idi", "var", "ki", "ve", "ile", "ucun", "qoymusam", "qoydum", "vermisem", "verdim", "demisdim", "dedim", "de", "bir", "nece", "hansi", "saat")

    private fun roots(text: String): List<Set<String>> = Az.words(text).map(Az::fold).filter { it !in EMPTY && it.length > 1 }.map { Az.stems(it) }
    private fun same(a: Set<String>, b: Set<String>) = a.any { x -> x.length > 2 && x in b } || a.any { x -> b.any { y -> minOf(x.length, y.length) >= 5 && (x.startsWith(y) || y.startsWith(x)) } }

    /** Facts that share most of the question's words, the newest first among equals. */
    fun find(question: String, all: List<Fact>): List<Fact> {
        val q = roots(question)
        if (q.isEmpty()) return emptyList()
        val scored = all.map { f -> val r = roots(f.text); f to q.count { w -> r.any { same(w, it) } } }.filter { it.second > 0 }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second == top }.map { it.first }.sortedByDescending { it.at }
    }
}
