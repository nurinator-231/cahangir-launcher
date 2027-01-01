package com.cahangir.asistan.core

/**
 * Hurried typing and a recognizer that hears words run together: "yazki", "camalayaz", "mesac", "gondər". Brings the words of a
 * command to the form [Commands] knows. What comes after the verb's "ki" is the user's own message and is never touched.
 */
internal object Tidy {
    class Words(val raw: List<String>, val w: List<String>)

    private val ZENG = setOf("zeng", "zenk", "zenq", "zeyng", "zanq", "zang", "zeeng", "zenng", "zng", "zenh", "zengi", "zengele", "zengele", "zenget", "zengvur", "zengelle", "zengeliyin", "zengedin", "zengelesene", "zengeyle")
    private val WRITE = setOf("yaz", "yazz", "yaaz", "yazin", "yazarsan", "yazasan", "yazsana", "yazgilan", "yazgilen", "yazarsiz", "yaziver")
    private val MESSAGE = setOf("mesaj", "mesaji", "mesac", "mesag", "messaj", "masaj", "mesj", "msj", "msaj", "mesas", "mesaz", "message", "sms", "smsi", "ismaric")
    private val SEND = setOf("gonder", "gonderin", "gondersene", "gonderersen", "gonderesen", "gondar", "gonde", "gonderr", "yolla", "yollayin", "yollasana", "yollayarsan", "yollagilan")
    private val TELL = setOf("de", "dey", "deyin", "deyersen", "deginen", "deyginen", "deynen", "degilen", "denen", "soyle", "soylersen")
    /** Verbs that may be followed by "ki" and words to pass on. */
    private val BEFORE_KI = setOf("at", "atarsan", "catdir", "bildir", "ele", "et", "ver", "saxla", "unutma")
    private val KI = setOf("ki", "ke", "kii", "qi", "gi", "k", "kki")
    private val LONG = listOf("xatirlat", "gonder", "yadinda", "komputerden", "qacirmisam", "deqiqeden", "deqiqe", "baslayiram", "baxislarim", "planlarim", "bildiris", "bildirisler", "yoxlayiram", "zengli", "taymer", "budilnik")
    private val PAIRS = listOf("yadinda" to "saxla", "yadda" to "saxla", "zengli" to "saat", "derse" to "basla", "derse" to "baslayiram", "ne" to "qacirmisam", "vaxt" to "ver", "geri" to "sayim", "mesaj" to "yaz", "mesaj" to "gonder", "mesaj" to "at", "zeng" to "ele", "zeng" to "et", "zeng" to "vur", "zeng" to "ac", "gecen" to "xeyre", "fener" to "yandir", "feneri" to "yandir", "feneri" to "sondur", "nece" to "baxis", "xeber" to "ver", "xeber" to "ele")

    private fun known(f: String) = f in ZENG || f in WRITE || f in MESSAGE || f in SEND || f in TELL || f in BEFORE_KI || f in LONG
    private fun passes(f: String) = f in WRITE || f in MESSAGE || f in SEND || f in TELL || f in BEFORE_KI || one(f).let { it == "gonder" || it.startsWith("xatirlat") }

    /** One word in the form the rules know. */
    private fun one(f: String): String = when {
        f == "zengi" || f == "zengle" -> f
        f in ZENG -> "zeng"
        f in MESSAGE && f != "mesaji" && f != "ismaric" -> "mesaj"
        f in SEND -> if (f.startsWith("yol")) "yolla" else "gonder"
        f == "dey" || f == "deynen" || f == "deyginen" || f == "degilen" || f.startsWith("soyle") -> "deyin"
        f in WRITE -> "yaz"
        f == "acc" || f == "ach" || f == "acginen" || f == "acgilan" || f == "aciver" -> "ac"
        f.startsWith("xatirla") || f.startsWith("hatirla") || f.startsWith("xatrla") || f.startsWith("yadimasal") -> if (f.startsWith("xatirlatma")) f else "xatirlat"
        f.startsWith("kampyut") || f.startsWith("kompyut") || f.startsWith("komput") || f.startsWith("kampyt") || f.startsWith("kampiut") -> "komputer" + Regex("(dan|den|de|da|e|i|in|deki)$").find(f)?.value.orEmpty()
        f.length < 5 || known(f) || LONG.any { f.startsWith(it) } -> f
        Az.near(f, "zengele") || Az.near(f, "zengvur") -> "zeng"
        else -> LONG.filter { it.length >= 6 && Az.near(f, it) }.singleOrNull() ?: f
    }

    /** [raw] cut where [n] letters of its folded form have passed. */
    private fun cut(raw: String, n: Int): Pair<String, String> {
        for (k in 1..raw.length) if (Az.fold(raw.substring(0, k)).length >= n) return raw.substring(0, k) to raw.substring(k).trimStart('\'', '’', '-', ',')
        return raw to ""
    }

    /** "camala" + [verb] written as one word. */
    private fun toWhom(f: String, verb: String): Int { val n = f.length - verb.length; return if (f.endsWith(verb) && n >= 4 && f[n - 1] in "ae" && Az.stems(f.substring(0, n)).size > 1) n else -1 }

    fun of(said: String): Words {
        val raw = ArrayList<String>(); val w = ArrayList<String>()
        fun put(r: String, f: String) { raw += r; w += f }
        var own = false // the message's own words have begun
        fun take(r: String) {
            val f = Az.fold(r)
            if (own || f.isEmpty()) { if (f.isNotEmpty()) put(r, f); return }
            // "camala ya ki gəlirəm": a letter lost in a hurry.
            if (f == "ki" && w.size > 1 && w.last() in setOf("ya", "yz", "az", "yas", "yac") && w[w.size - 2].last() in "ae") w[w.lastIndex] = "yaz"
            if (w.isNotEmpty() && f in KI && (f == "ki" || w.last() in setOf("yaz", "mesaj", "gonder", "yolla", "deyin", "xatirlat") || raw.last().lowercase() == "de")) { put(r, "ki"); own = passes(w[w.size - 2]); return }
            if (f.length > 3) for (k in listOf("ki", "kii", "ke", "qi")) if (f.endsWith(k) && passes(f.dropLast(k.length))) { val (a, b) = cut(r, f.length - k.length); take(a); put(b, "ki"); own = true; return }
            if (!known(f)) {
                for ((a, b) in PAIRS) if (f.length > a.length && (f == a + b || (f.startsWith(a + b) && f.length <= a.length + b.length + 2))) { val (x, y) = cut(r, a.length); put(x, a); take(y); return }
                for (v in VERBS) { val n = toWhom(f, v); if (n > 0) { val (x, y) = cut(r, n); put(x, f.substring(0, n)); take(y); return } }
            }
            // "yadında saxlaa", "yadımda sakla"
            if (w.isNotEmpty() && w.last().let { it == "yadinda" || it == "yadda" || it == "yadimda" } && Az.near(f, "saxla")) { if (w.last() == "yadimda") w[w.lastIndex] = "yadinda"; put(r, "saxla"); return }
            put(r, one(f))
        }
        // A sign between words without a space: "yaz:salam", "ki,gəlirəm".
        for (r in Az.words(said)) { val parts = if (own) listOf(r) else Regex("(?<=\\p{L})[,:;](?=\\p{L})").split(r); parts.forEach(::take) }
        return Words(raw, w)
    }

    private val VERBS = (ZENG - setOf("zengi", "zng") + setOf("yaz", "yazki", "yazz", "mesaj", "gonder", "deki")).sortedByDescending { it.length }
}
