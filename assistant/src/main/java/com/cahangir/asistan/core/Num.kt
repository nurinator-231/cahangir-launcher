package com.cahangir.asistan.core

/** Whole numbers as they are said, of any size: "yüz əlli", "iki min beş yüz", "120", "3,5". */
object Num {
    private val SMALL = mapOf("sifir" to 0, "bir" to 1, "iki" to 2, "uc" to 3, "dord" to 4, "bes" to 5, "alti" to 6, "yeddi" to 7, "sekkiz" to 8, "doqquz" to 9,
        "on" to 10, "iyirmi" to 20, "otuz" to 30, "qirx" to 40, "elli" to 50, "altmis" to 60, "yetmis" to 70, "seksen" to 80, "doxsan" to 90)

    /** [value] and the words it took. */
    data class Found(val value: Double, val from: Int, val to: Int)

    private fun word(f: String): Int? { if (f == "yuz") return 100; if (f == "min") return 1000; if (f == "milyon") return 1_000_000; return SMALL[f] ?: Az.stems(f).firstNotNullOfOrNull { s -> if (s == "yuz") 100 else SMALL[s]?.takeIf { s.length > 2 } } }

    /** [raw] are the words as written, [w] the same folded. */
    fun all(raw: List<String>, w: List<String>): List<Found> {
        val out = ArrayList<Found>(); var i = 0
        while (i < w.size) {
            val d = Regex("^(\\d{1,3}(?: \\d{3})+|\\d+)(?:[.,](\\d+))?").find(raw[i])
            if (d != null && ':' !in raw[i]) {
                var v = (d.groupValues[1] + (if (d.groupValues[2].isEmpty()) "" else "." + d.groupValues[2])).toDouble(); var j = i + 1
                while (j < w.size) { val m = word(w[j]); if (m == 1000 || m == 1_000_000 || (m == 100 && v < 10)) { v *= m; j++ } else break }
                out += Found(v, i, j); i = j; continue
            }
            if (word(w[i]) == null) { i++; continue }
            var total = 0L; var part = 0L; var j = i; var last = Long.MAX_VALUE
            while (j < w.size) {
                val m = word(w[j])?.toLong() ?: break
                when {
                    m == 100L -> { part = maxOf(1, part) * 100; last = 100 }
                    m >= 1000L -> { total += maxOf(1, part) * m; part = 0; last = m }
                    // "beş on": two numbers, not one.
                    m < last && (last == Long.MAX_VALUE || last >= 100 || (last >= 10 && m < 10)) -> { part += m; last = m }
                    else -> break
                }
                j++
            }
            out += Found((total + part).toDouble(), i, j); i = j
        }
        return out
    }

    /** 1234567.5 → "1 234 567,5" */
    fun say(v: Double, digits: Int = 2): String {
        val s = java.math.BigDecimal(v).setScale(digits, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        val whole = s.substringBefore('.').let { val minus = it.startsWith("-"); (if (minus) "-" else "") + it.trimStart('-').reversed().chunked(3).joinToString(" ").reversed() }
        return if ('.' in s) whole + "," + s.substringAfter('.') else whole
    }
}
