package com.cahangir.asistan.core

/** A sentence that was understood wrongly and how the user said it should have been. */
data class Lesson(val said: String, val right: String, val at: Long)

/**
 * Learning from a correction. The same sentence is right from then on; and when only a few words differed ("Zaura çatdır ki, gəlmirəm" →
 * "Zaura yaz ki, gəlmirəm"), the same words in another sentence are read the same way ("Camala çatdır ki, dərsdəyəm").
 */
object Lessons {
    private fun words(s: String) = Az.words(s).map { it.trim('.', ',', '!', '?', ':', ';', '"', '“', '”') }.filter { Az.fold(it).isNotEmpty() }
    private fun key(s: String) = words(s).map(Az::fold).filter { it != "cahangir" && it != "hey" }.joinToString(" ")
    /** Words so common that they prove nothing about what was meant. */
    private val THIN = setOf("bir", "bu", "o", "men", "sen", "mene", "sene", "onu", "ona", "de", "da", "ve", "ki", "ne", "var", "yox", "ele", "et", "olsun", "gorum", "indi", "sabah", "saat", "ucun", "ile")

    /** [sure]: the very same sentence; otherwise the same way of saying it, so there should be time to stop it. */
    data class Found(val sentence: String, val sure: Boolean)

    fun same(said: String, all: List<Lesson>): Found? { val k = key(said); return all.lastOrNull { key(it.said) == k }?.let { Found(it.right, true) } }

    /** The wrong middle and the right middle between what both sentences share at their ends; null when too little or too much differs. */
    private fun difference(l: Lesson): Triple<List<String>, List<String>, Pair<Boolean, Boolean>>? {
        val a = words(l.said); val b = words(l.right); val fa = a.map(Az::fold); val fb = b.map(Az::fold)
        var p = 0; while (p < minOf(a.size, b.size) && fa[p] == fb[p]) p++
        var s = 0; while (s < minOf(a.size, b.size) - p && fa[fa.size - 1 - s] == fb[fb.size - 1 - s]) s++
        val x = fa.subList(p, a.size - s); val y = b.subList(p, b.size - s)
        if (x.isEmpty() || x.size > 4 || y.size > 5 || p + s == 0) return null
        if (x.none { it.length >= 4 && it !in THIN }) return null
        return Triple(x, y, (p > 0) to (s > 0))
    }

    /** The same way of speaking in another sentence. [parse] must make a command of the same kind out of it as out of the lesson. */
    fun alike(said: String, all: List<Lesson>, parse: (String) -> Command): Found? {
        val a = words(said); val f = a.map(Az::fold)
        for (l in all.asReversed()) {
            val (x, y, sides) = difference(l) ?: continue
            val i = (0..f.size - x.size).firstOrNull { k -> f.subList(k, k + x.size) == x } ?: continue
            if (sides.first != (i > 0) || sides.second != (i + x.size < f.size)) continue
            val s = (a.subList(0, i) + y + a.subList(i + x.size, a.size)).joinToString(" ")
            val c = parse(s); val was = parse(l.right)
            if (c !is Command.Unknown && c::class == was::class) return Found(s, false)
        }
        return null
    }

    /** Up to [most] lessons nearest to [said], as lines for the model's examples. */
    fun examples(said: String, all: List<Lesson>, line: (String) -> String?, most: Int = 5): List<String> {
        val q = Az.words(said).map(Az::fold).filter { it !in THIN }.flatMap { Az.stems(it) }.toSet()
        return all.filter { !Private.holds(it.said) }.map { l -> l to Az.words(l.said).map(Az::fold).count { w -> w !in THIN && Az.stems(w).any { it in q } } }
            .sortedWith(compareByDescending<Pair<Lesson, Int>> { it.second }.thenByDescending { it.first.at }).take(most).mapNotNull { (l, _) -> line(l.right)?.let { "${l.said} = $it" } }
    }

    private val WRONG = listOf("sehv basa dusdun", "sehv basa dusdu", "sehv basa dusmusen", "duz basa dusmedin", "sehv etdin", "sehv eledin", "sehvdir", "sehv oldu", "ele demedim", "ele demirem", "bunu demedim", "bele demedim", "onu demedim", "basqa sey dedim", "yanlis basa dusdun")
    /** "yox, Zaura yaz dedim", "səhv başa düşdün, Camala zəng et": null when it is no correction, else what should have been done (empty when not said). */
    /** "Yox, Camala deyil, Zaura": [last] with the one word changed; null when it is something else. */
    fun swap(said: String, last: String): String? {
        val f = words(said).filter { Az.fold(it) !in setOf("yox", "ki", "ona") }; val k = f.indexOfFirst { Az.fold(it) in setOf("deyil", "yox") }
        if (k != 1 || f.size != 3) return null
        val l = words(last); val i = l.indexOfFirst { Az.fold(it) == Az.fold(f[0]) || Az.stems(Az.fold(it)).any { s -> s.length > 2 && s in Az.stems(Az.fold(f[0])) } }; if (i < 0) return null
        return l.mapIndexed { n, x -> if (n == i) f[2] else x }.joinToString(" ")
    }

    fun correction(said: String): String? {
        val a = words(said); val f = a.map(Az::fold); val t = f.joinToString(" ")
        for (m in WRONG) { val n = m.split(' ').size; val i = (0..f.size - n).firstOrNull { k -> f.subList(k, k + n).joinToString(" ") == m } ?: continue
            if (i > 2) continue
            return trim(a.drop(i + n)) }
        if (f.size >= 3 && f.first() == "yox" && (f.last() == "dedim" || f.last() == "deyirem" || f.last() == "demisdim")) return trim(a.subList(1, a.size - 1))
        return if (t in setOf("yox sehv", "sehv", "duz deyil", "duzgun deyil", "bu duz deyil", "yox duz deyil", "bu deyildi", "yox bu deyil", "bunu demirem", "yox ele yox", "ele yox")) "" else null
    }
    private fun trim(w: List<String>) = w.dropWhile { Az.fold(it) in setOf("men", "deyirdim", "dedim", "ki", "gerek", "demek", "isteyirdim", "yox") }.dropLastWhile { Az.fold(it) in setOf("dedim", "deyirem", "demisdim", "deyirdim", "demek", "isteyirdim") }.joinToString(" ")
}
