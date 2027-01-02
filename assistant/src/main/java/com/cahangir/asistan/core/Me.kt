package com.cahangir.asistan.core

/** What the user tells about themselves while talking, kept in their own words. Nothing is concluded; questions, wishes of the moment, codes, health, money and beliefs are left out. */
object Me {
    private val ABOUT = listOf("sevirem", "sevmirem", "xosuma", "xoslayiram", "yasayiram", "oxuyuram", "isleyirem", "oyrenirem", "dogulmusam", "maraqlaniram", "mesgulam", "toplayiram", "oynayiram", "duzeldirem", "duzeldirik", "qururam", "qururuq", "ceyirem", "cekirem", "cekirik", "olacagam", "telebeyem", "muellimem")
    private val MINE = listOf("menim", "bizim")
    private val WISH = Regex("(olmaq|qurmaq|yaratmaq|oyrenmek|acmaq) isteyirem$")
    private val OUT = listOf("xeste", "agri", "derman", "hekim", "depres", "allergi", "maas", "borc", "pulum", "kredit", "manat", "dollar", "din", "namaz", "allah", "siyas", "partiya", "secki", "sevgili", "oldur", "olum", "intihar", "ozume qesd", "polis", "mehkeme", "indi", "bu gun", "dunen", "sabah", "hirs", "qorx", "yorul", "yuxum", "acam", "sixil")
    private val ASK = setOf("ne", "nece", "niye", "kim", "hansi", "harada", "haradan", "hara", "neye", "nedir", "mi", "sence", "olar", "bilerem", "bilersen", "gorum")

    fun fact(said: String): String? {
        val w = Az.words(said).map(Az::fold); val t = w.joinToString(" ")
        if (w.size !in 3..16 || said.trim().endsWith("?") || w.any { it in ASK || it.endsWith("mi") && it.length > 5 } || OUT.any { " $it" in " $t" } || Private.holds(said)) return null
        val own = w.any { x -> ABOUT.any { x == it } } || WISH.containsMatchIn(t) || (w.any { it in MINE } && (w.last().endsWith("dir") || w.last().endsWith("dur") || w.last() == "var")) ||
            Regex("^(menim )?(ad gunum|dogum gunum|adim|soyadim|qardasim|bacim|dostum|itim|pisiyim|hobbim|arzum|meqsedim)").containsMatchIn(t)
        if (!own) return null
        val from = Az.words(said).dropWhile { Az.fold(it) in setOf("bilirsen", "yaxsi", "he", "yox", "amma", "bax", "cahangir", "ve") }
        return from.joinToString(" ").trim(' ', ',', '.').replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }.takeIf { from.size >= 3 }
    }

    private val LIFE = listOf("oxuyuram", "isleyirem", "yasayiram", "telebe", "adim", "duzeldir", "qurur")
    private val ADVICE = listOf("ne edim", "ne elem", "neyle", "meslehet", "ideya", "fikir ver", "hansi", "sixil", "darix", "ne alim", "sence", "teklif", "bos vaxt", "hara ged")

    /**
     * What to tell the model about the user: what fits the sentence, and how they live. What they like is added only when they ask for
     * advice; told every time, a small model puts a favourite colour into every answer.
     */
    fun known(said: String, facts: List<Fact>, most: Int = 6): List<String> {
        val t = Az.words(said).joinToString(" ") { Az.fold(it) }; val self = facts.filter { it.self }.sortedByDescending { it.at }
        val life = self.filter { f -> Az.fold(f.text).let { x -> LIFE.any { it in x } } }.take(2)
        return (Facts.find(said, facts).take(4) + life + if (ADVICE.any { it in t }) self.take(4) else emptyList()).distinct().filter { !Private.holds(it.text) }.take(most).map { it.text }
    }
}
