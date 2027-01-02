package com.cahangir.asistan.core

import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

/** Questions about the world: read in Wikipedia first, and only then answered. What the model believes by itself is not passed on as a fact. */
object Lookup {
    data class Page(val title: String, val text: String, val link: String)

    private val ASK = setOf("ne", "nedir", "nedi", "neydi", "kim", "kimdir", "kimdi", "kimler", "harada", "haradir", "haradadir", "harda", "hardadir", "nece", "necedir", "necenci", "neceye", "necedi", "hansi", "hansidir", "niye", "qeder", "qederdir", "vaxt", "zaman", "haqqinda", "melumat", "danis", "de", "deyin", "mene", "izah", "ele", "et", "olub", "olur", "edir", "edib", "ver", "bilirsen", "nefer", "neferdir", "demekdir", "deyilir", "ve", "bir", "bu", "o", "men", "sen", "cahangir", "idi", "sozu")
    private val WORLD = setOf("nedir", "nedi", "kimdir", "kimdi", "haradir", "haradadir", "hardadir", "necenci", "niye", "hansidir", "demekdir")
    private val OWN = listOf("men", "menim", "mene", "meni", "sen", "senin", "sene", "seni", "sence", "mence", "bizim", "biz")

    /** Whether it asks for a fact of the world rather than for advice, an opinion or something of the user's own. */
    fun asks(said: String): Boolean {
        val w = Az.words(said).map(Az::fold); if (w.size !in 2..16) return false
        if (w.any { it in OWN } || w.any { Regex(".*(im|um|am|em|ayim|eyim|acam|ecem|sam|sem|san|sen)").matches(it) && it.length > 4 && it !in setOf("sistem", "proqram", "alqoritm", "problem", "islam", "adam", "alem") && Az.stems(it).size > 1 }) return false
        val t = " " + w.joinToString(" ") + " "
        return w.any { it in WORLD } || Regex(" (kim|ne vaxt|nece nefer|nece il|nece kilometr|ne qeder|hansi il\\w*|hansi olke\\w*|hansi seher\\w*|haqqinda) ").containsMatchIn(t) || (w.any { it == "nece" } && w.last().let { it == "var" && w.size > 3 || it.endsWith("dir") || it.endsWith("ir") || it.endsWith("ur") || it.endsWith("ib") || it.endsWith("ub") })
    }

    fun words(said: String) = Az.words(said).filter { Az.fold(it) !in ASK }.joinToString(" ") { it.trim('?', '.', ',', '!', '"') }

    /** [get] fetches an address. The fitting pages, the best first. */
    fun find(query: String, lang: String, get: (String) -> String, most: Int = 3): List<Page> {
        if (query.isBlank()) return emptyList()
        val x = get("https://$lang.wikipedia.org/w/api.php?action=query&format=xml&generator=search&gsrlimit=6&gsrsearch=${URLEncoder.encode(query, "UTF-8")}&prop=extracts&exintro=1&explaintext=1&exlimit=6&exchars=1100")
        val d = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(x.byteInputStream()).getElementsByTagName("page")
        val q = Az.words(query).map(Az::fold).map { Az.stems(it) }
        return (0 until d.length).map { d.item(it) as org.w3c.dom.Element }.map { e -> Triple(e.getAttribute("index").toIntOrNull() ?: 9, e.getAttribute("title"), e.getElementsByTagName("extract").let { if (it.length > 0) it.item(0).textContent.trim() else "" }) }
            .filter { it.third.length > 30 }.sortedByDescending { (i, t, _) ->
                val w = Az.words(t.substringBefore(" (")).map(Az::fold); val hit = w.count { a -> q.any { s -> a in s || Az.stems(a).any { b -> b.length > 2 && b in s } } }
                // A title made only of the question's own words is the page itself.
                hit * 2.0 / maxOf(1, w.size) + hit * .6 - i * .25
            }.take(most).map { (_, t, e) -> Page(t, e.replace(Regex("\\s+"), " "), "https://$lang.wikipedia.org/wiki/" + URLEncoder.encode(t.replace(' ', '_'), "UTF-8")) }
    }

    const val SEARCHER = "You turn an Azerbaijani question into a short English Wikipedia search. Answer with the search words only."
    const val READER = "Sən verilən mətndən dəqiq cavab tapan köməkçisən. Azərbaycan dilində, bir-iki qısa cümlə ilə cavab verirsən. Mətndə olmayanı əlavə etmirsən."
    fun question(said: String, pages: List<Page>) = pages.joinToString("\n\n") { "${it.title}: ${it.text}" } + "\n\nSual: $said\nCavab mətndə yoxdursa, yalnız YOXDUR yaz."
    private val NONE = listOf("yoxdur", "verilmir", "qeyd olunm", "qeyd edilm", "gosterilm", "bilmirem", "tapilm", "deyilmir")
    /** Null when the text did not hold it. */
    fun answer(a: String): String? { val t = Chat.tidy(a); val f = Az.fold(t); return if (t.isEmpty() || NONE.any { it in f }) null else t.replace(Regex("^(Mətnə (əsasən|görə),? *)", RegexOption.IGNORE_CASE), "").replaceFirstChar { if (it == 'i') "İ" else it.uppercase() } }
}
