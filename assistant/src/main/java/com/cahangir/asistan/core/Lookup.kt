package com.cahangir.asistan.core

import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

/** Questions about the world: read in Wikipedia first, and only then answered. What the model believes by itself is not passed on as a fact. */
object Lookup {
    data class Page(val title: String, val text: String, val link: String, /** The same thing in Wikidata, where the numbers stand. */ val item: String = "")

    private val ASK = setOf("ne", "nedir", "nedi", "neydi", "kim", "kimdir", "kimdi", "kimler", "harada", "haradir", "haradadir", "harda", "hardadir", "nece", "necedir", "necenci", "neceye", "necedi", "hansi", "hansidir", "niye", "qeder", "qederdir", "vaxt", "zaman", "haqqinda", "melumat", "danis", "de", "deyin", "mene", "izah", "ele", "et", "olub", "olur", "edir", "edib", "ver", "bilirsen", "nefer", "neferdir", "demekdir", "deyilir", "ve", "bir", "bu", "o", "men", "sen", "cahangir", "idi", "sozu", "anadan", "dogulub", "bitib", "batib", "qurulub", "tikilib", "yaranib", "neyi", "hundurluyu", "derinliyi", "uzunlugu", "sureti", "paytaxti", "ehalisi", "yaradib", "istehsal", "uzaqdir", "hundurdur")
    private val WORLD = setOf("nedir", "nedi", "kimdir", "kimdi", "haradir", "haradadir", "hardadir", "necenci", "niye", "hansidir", "demekdir")
    private val OWN = listOf("men", "menim", "mene", "meni", "sen", "senin", "sene", "seni", "sence", "mence", "bizim", "biz")

    /** Whether it asks for a fact of the world rather than for advice, an opinion or something of the user's own. */
    fun asks(said: String): Boolean {
        val w = Az.words(said).map(Az::fold); if (w.size !in 2..16) return false
        if (w.any { it in OWN } || w.any { Regex(".*(im|um|am|em|ayim|eyim|acam|ecem|sam|sem|san|sen)").matches(it) && it.length > 4 && it !in setOf("sistem", "proqram", "alqoritm", "problem", "islam", "adam", "alem") && Az.stems(it).size > 1 }) return false
        val t = " " + w.joinToString(" ") + " "
        return w.any { it in WORLD } || Exact.can(said) || w.last() == "qederdir" || Regex(" (kim|ne vaxt|nece nefer|nece il|nece kilometr|ne qeder|hansi il\\w*|hansi olke\\w*|hansi seher\\w*|haqqinda) ").containsMatchIn(t) || (w.any { it == "nece" } && w.last().let { it == "var" && w.size > 3 || it.endsWith("dir") || it.endsWith("ir") || it.endsWith("ur") || it.endsWith("ib") || it.endsWith("ub") })
    }

    /** "Bakının əhalisi" → "Bakı": the thing itself, whose page holds the answer more often than a page about the question. */
    private fun thing(said: String): String { val w = Az.words(said).map { it.trim('?', '.', ',', '!', '"') }.filter { Az.fold(it) !in ASK }; val big = w.filterIndexed { i, x -> x.first().isUpperCase() || x.first().isDigit() ||
            // "Qız qalası": the second half of a name is written small.
            (i > 0 && w[i - 1].first().isUpperCase() && Regex(".{2,}(sı|si|su|sü)").matches(x) && !Exact.can(x)) }.ifEmpty { w }
        return big.mapIndexed { i, x -> if (i == big.lastIndex) listOf("nın", "nin", "nun", "nün", "ın", "in", "un", "ün", "sını", "sini").firstOrNull { x.endsWith(it) && x.length - it.length >= 2 }?.let { x.dropLast(it.length) } ?: x else x }.joinToString(" ") }
    /** What to search for, the surest first. "X nədir", "X kimdir" ask for the page X itself. */
    internal fun queries(said: String): List<String> = listOf(thing(said), words(said)).filter { it.isNotBlank() }.distinct()
    /** Whether the first sentence of the page answers it as it stands, without the model. */
    fun plain(said: String): Boolean { val w = Az.words(said).map(Az::fold); return w.size <= 6 && (w.last() in setOf("nedir", "nedi", "kimdir", "kimdi", "demekdir") || (w.last() == "olub" && w[w.size - 2] == "kim")) && w.none { it.startsWith("haqqinda") } }
    /** Whether the page is the very thing that was asked about: no word of its name is new. */
    fun fits(said: String, p: Page): Boolean { val q = Az.words(said).map(Az::fold).flatMap { Az.stems(it) }.toSet(); return Az.words(p.title.substringBefore(" (")).map(Az::fold).all { a -> Az.stems(a).any { it in q } } }
    /** The first sentences of a page, up to about [most] letters. */
    fun opening(p: Page, most: Int = 260): String { val t = p.text.replace(Regex("\\s*\\((?:[^()]|\\([^()]*\\))*\\)"), "").replace(Regex("\\s+([,.;])"), "$1"); val s = Regex("(?<=[.!?])\\s+(?=[A-ZƏÇŞÖÜĞİ])").split(t); var o = ""; for (x in s) { if (o.isNotEmpty() && o.length + x.length > most) break; o = if (o.isEmpty()) x else "$o $x" }; return if (o.length > most * 2) o.take(most * 2).substringBeforeLast(' ') + "…" else o }

    private val OWN_WORDS = ASK - setOf("hundurluyu", "derinliyi", "uzunlugu", "sureti", "paytaxti", "ehalisi", "yaradib", "istehsal", "uzaqdir")
    fun words(said: String) = Az.words(said).filter { Az.fold(it) !in OWN_WORDS }.joinToString(" ") { it.trim('?', '.', ',', '!', '"') }

    /** "Azərbaycanın" may be Azərbaycan or Azərbayca; "Bakının" Bakı or Bakın: each is tried as a page's name. */
    private fun names(said: String): List<String> { val a = thing(said); val last = Az.words(said).map { it.trim('?', '.', ',', '!', '"') }.firstOrNull { x -> x.startsWith(a.split(' ').last()) && x != a.split(' ').last() } ?: return listOf(a)
        val m = Regex("n[ıiuü]n$").find(last) ?: return listOf(a); return listOf(a, (a.split(' ').dropLast(1) + last.dropLast(2)).joinToString(" ")).filter { it.isNotBlank() }.distinct() }

    /** The pages that fit a question in Azerbaijani, the thing itself first. */
    fun pages(said: String, get: (String) -> String): List<Page> {
        val names = names(said); val own = read(get(address("az", "titles=" + (names + words(said)).distinct().joinToString("%7C") { URLEncoder.encode(it, "UTF-8") } + "&redirects=1")), said, "az").sortedByDescending { fits(said, it) }
        val more = queries(said).let { q -> if (own.any { fits(said, it) }) q.take(1) else q }.flatMap { find(it, "az", get, 2) }
        val all = (own + more).distinctBy { it.title }
        // "Gencevi" typed for "Gəncəvi": the pages that only speak of it show how the name is written.
        val right = if (all.any { fits(said, it) }) null else names.firstNotNullOfOrNull { n -> spelled(n, all) }
        val meant = right?.let { r -> read(get(address("az", "titles=" + URLEncoder.encode(r, "UTF-8") + "&redirects=1")), said, "az") }.orEmpty()
        return (meant + all).distinctBy { it.title }.take(3)
    }
    /** How the pages write this name, when they write it otherwise than it was typed. */
    internal fun spelled(name: String, pages: List<Page>): String? { val n = Az.words(name); if (n.isEmpty()) return null; val f = n.map(Az::fold)
        return pages.flatMap { p -> Regex("[\\p{L}-]+").findAll(p.title + " . " + p.text).map { it.value }.toList().windowed(n.size) }.filter { w -> w.first().first().isUpperCase() && w.map(Az::fold) == f }.map { it.joinToString(" ") }.filter { it != n.joinToString(" ") }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key }
    private fun address(lang: String, how: String) = "https://$lang.wikipedia.org/w/api.php?action=query&format=xml&$how&prop=extracts%7Cpageprops&ppprop=wikibase_item&exintro=1&explaintext=1&exlimit=6&exchars=1100"

    /** [get] fetches an address. The fitting pages, the best first. */
    fun find(query: String, lang: String, get: (String) -> String, most: Int = 3): List<Page> = if (query.isBlank()) emptyList() else read(get(address(lang, "generator=search&gsrlimit=6&gsrsearch=" + URLEncoder.encode(query, "UTF-8"))), query, lang).take(most)
    private fun read(x: String, query: String, lang: String): List<Page> {
        val d = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(x.byteInputStream()).getElementsByTagName("page")
        val q = Az.words(query).map(Az::fold).map { Az.stems(it) }; val items = HashMap<String, String>()
        return (0 until d.length).map { d.item(it) as org.w3c.dom.Element }.map { e -> e.getElementsByTagName("pageprops").let { if (it.length > 0) items[e.getAttribute("title")] = (it.item(0) as org.w3c.dom.Element).getAttribute("wikibase_item") }; Triple(e.getAttribute("index").toIntOrNull() ?: 9, e.getAttribute("title"), e.getElementsByTagName("extract").let { if (it.length > 0) it.item(0).textContent.trim() else "" }) }
            .filter { it.third.length > 30 && "dəqiqləşdirmə" !in it.second && "(disambiguation)" !in it.second && "mənalarda gələ bilər" !in it.third && "mənalarada gələ" !in it.third && "may refer to" !in it.third.take(200) }.sortedByDescending { (i, t, _) ->
                val w = Az.words(t.substringBefore(" (")).map(Az::fold); val hit = w.count { a -> q.any { s -> a in s || Az.stems(a).any { b -> b.length > 2 && b in s } } }
                // A title made only of the question's own words is the page itself.
                hit * 2.0 / maxOf(1, w.size) + hit * .6 - i * .25
            }.map { (_, t, e) -> Page(t, e.replace(Regex("\\s+"), " "), "https://$lang.wikipedia.org/wiki/" + URLEncoder.encode(t.replace(' ', '_'), "UTF-8"), items[t].orEmpty()) }
    }

    const val SEARCHER = "You turn an Azerbaijani question into a short English Wikipedia search. Answer with the search words only."
    const val READER = "Sən verilən mətndən dəqiq cavab tapan köməkçisən. Azərbaycan dilində, bir-iki qısa cümlə ilə cavab verirsən. Mətndə olmayanı əlavə etmirsən."
    fun question(said: String, pages: List<Page>) = pages.joinToString("\n\n") { "${it.title}: ${it.text}" } + "\n\nSual: $said\nCavab mətndə yoxdursa, yalnız YOXDUR yaz."
    private val NONE = listOf("yoxdur", "verilmir", "qeyd olunm", "qeyd edilm", "gosterilm", "bilmirem", "tapilm", "deyilmir")
    /** Null when the text did not hold it. */
    fun answer(a: String): String? { val t = Chat.tidy(a); val f = Az.fold(t); return if (t.isEmpty() || NONE.any { it in f }) null else t.replace(Regex("^(Mətnə (əsasən|görə),? *)", RegexOption.IGNORE_CASE), "").replaceFirstChar { if (it == 'i') "İ" else it.uppercase() } }
}
