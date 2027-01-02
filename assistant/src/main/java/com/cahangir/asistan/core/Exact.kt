package com.cahangir.asistan.core

/** "Bakının əhalisi neçədir", "Eynşteyn nə vaxt anadan olub": a number, a day or a name as it stands in Wikidata, read without any model. */
object Exact {
    private class Ask(val name: String, val props: List<String>, val words: Regex)
    private val ASKS = listOf(
        Ask("əhali", listOf("P1082"), Regex("ehali\\w*|nece (nefer|milyon|adam) yasayir")), Ask("paytaxt", listOf("P36"), Regex("paytaxt\\w*")),
        Ask("anadan olub", listOf("P569"), Regex("(ne vaxt|hansi il\\w*|necenci il\\w*|nece\\w*|harada) (anadan|dogul)\\w*|(anadan olub|dogulub|dogum (tarixi|gunu))")), Ask("vəfat edib", listOf("P570"), Regex("(vefat|olub(?= ne vaxt)|ne vaxt olub|ne vaxt oldu)")),
        Ask("hündürlük", listOf("P2044", "P2048"), Regex("hundurluy\\w*|nece metrdir")), Ask("dərinlik", listOf("P4511"), Regex("derinliy\\w*")), Ask("uzunluq", listOf("P2043"), Regex("uzunlug\\w*")), Ask("sahə", listOf("P2046"), Regex("sahesi\\w*|erazisi\\w*")),
        Ask("prezident", listOf("P35"), Regex("prezidenti\\w*")), Ask("valyuta", listOf("P38"), Regex("valyutasi\\w*|pul vahidi\\w*")), Ask("dil", listOf("P37"), Regex("(resmi|dovlet) dili\\w*")), Ask("kütlə", listOf("P2067"), Regex("kutlesi\\w*|cekisi\\w*")),
        Ask("istehsalçı", listOf("P176"), Regex("istehsal")), Ask("müəllif", listOf("P50"), Regex("muellifi\\w*|kim yazib")), Ask("yaradan", listOf("P112", "P61", "P170", "P287", "P178"), Regex("kim (yaradib|qurub|icad edib|ixtira edib|kesf edib)|yaradicisi\\w*|qurucusu\\w*")),
        Ask("yaranıb", listOf("P571"), Regex("(ne vaxt|hansi il\\w*|necenci il\\w*) (yaranib|yaradilib|tikilib|qurulub|insa)|tikilme tarixi")))
    private val MONTHS = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr")
    private val UNITS = mapOf("Q11573" to "m", "Q828224" to "km", "Q712226" to "km²", "Q174728" to "sm", "Q11570" to "kq", "Q191118" to "ton", "Q3710" to "fut", "Q35852" to "hektar", "Q25343" to "m²")

    private fun ask(said: String) = Az.words(said).map(Az::fold).joinToString(" ").let { t -> ASKS.firstOrNull { it.words.containsMatchIn(t) } }
    fun can(said: String) = ask(said) != null

    /** The answer and the page of the thing, or null when Wikidata doesn't say it. */
    fun find(said: String, pages: List<Lookup.Page>, get: (String) -> String): Pair<String, Lookup.Page>? {
        val a = ask(said) ?: return null
        for (p in pages.filter { it.item.isNotEmpty() }.take(2)) for (k in a.props) {
            val v = value(get("https://www.wikidata.org/w/api.php?action=wbgetclaims&format=xml&entity=${p.item}&property=$k"), get) ?: continue
            return "${p.title}, ${a.name}: $v" to p
        }
        return null
    }

    private class Claim(val rank: String, val main: String, val rest: String) { val at get() = Regex("property=\"P585\".*?time=\"([+-]\\d+)", RegexOption.DOT_MATCHES_ALL).find(rest)?.groupValues?.get(1)?.toInt(); val over get() = "property=\"P582\"" in rest }
    private fun value(x: String, get: (String) -> String): String? {
        val all = Regex("<claim .*?</claim>", RegexOption.DOT_MATCHES_ALL).findAll(x).map { m -> val t = m.value; val cut = t.indexOf("</mainsnak>").let { if (it < 0) t.length else it }; Claim(Regex("rank=\"(\\w+)\"").find(t)?.groupValues?.get(1).orEmpty(), t.substring(0, cut), t.substring(cut)) }.filter { it.rank != "deprecated" && "<value" in it.main }.toList()
        val good = (all.filter { it.rank == "preferred" }.ifEmpty { all.filter { !it.over }.ifEmpty { all } }); if (good.isEmpty()) return null
        val best = good.maxByOrNull { it.at ?: -9999 }!!
        fun of(c: Claim, n: String) = Regex("<value[^>]* $n=\"([^\"]*)\"").find(c.main)?.groupValues?.get(1)
        of(best, "amount")?.let { n -> val u = of(best, "unit").orEmpty().substringAfterLast('/'); val unit = if (u == "1" || u.isEmpty()) "" else UNITS[u] ?: return null
            return Num.say(n.toDoubleOrNull() ?: return null) + (if (unit.isEmpty()) "" else " $unit") + (best.at?.let { " ($it)" } ?: "") }
        of(best, "time")?.let { t -> val m = Regex("([+-])(\\d+)-(\\d\\d)-(\\d\\d)").find(t) ?: return null; val (s, y, mo, d) = m.destructured; val p = of(best, "precision")?.toIntOrNull() ?: 9; val year = y.toInt().toString() + (if (s == "-") " (e.ə.)" else "")
            return when { p >= 11 -> "${d.toInt()} ${MONTHS[mo.toInt() - 1]} $year"; p == 10 -> "${MONTHS[mo.toInt() - 1]} $year"; p == 9 -> year; p == 7 -> "${(y.toInt() + 99) / 100}-ci əsr"; else -> null } }
        val ids = good.filter { !it.over }.ifEmpty { good }.mapNotNull { of(it, "id") }.take(3); if (ids.isEmpty()) return null
        val l = get("https://www.wikidata.org/w/api.php?action=wbgetentities&format=xml&props=labels&languages=az%7Ctr%7Cen&ids=" + ids.joinToString("%7C"))
        return ids.mapNotNull { id -> Regex("<entity [^>]*id=\"$id\".*?</entity>", RegexOption.DOT_MATCHES_ALL).find(l)?.value?.let { e -> listOf("az", "tr", "en").firstNotNullOfOrNull { g -> Regex("<label language=\"$g\" value=\"([^\"]*)\"").find(e)?.groupValues?.get(1) } } }.joinToString(", ").replace("&#039;", "'").replace("&amp;", "&").takeIf { it.isNotEmpty() }
    }
}
