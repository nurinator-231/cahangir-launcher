package com.cahangir.launcher.core.cahangir

import java.util.Locale

/**
 * Repairs Azerbaijani text that went through a Latin-only OCR model (ML Kit's Latin recognizer reads timetable photos).
 * That model has no "Ə/ə": it prints "?" or "7" in its place ("?saslari", "7saslari"), and it drops the other
 * Azerbaijani marks (ş→s, ı→i, ğ→g, ç→c, ö→o, ü→u). Pure and unit-tested.
 *
 * Two passes, both conservative:
 * 1. Lost "ə": "?" or "7" at the start of a word before lowercase letters becomes "Ə"; "?" after a letter becomes "ə".
 * 2. Lost marks: a word whose folded form (see [Timetable.fold]) matches a known university-timetable word, alone or
 *    with a common suffix, is replaced by its correct spelling (case kept). Words not in the list are left as they are,
 *    so names and unknown words are never "corrected" into something else.
 */
object AzText {
    private val AZ = Locale.forLanguageTag("az")
    private const val LOWER = "a-zəıöüğçşi"

    /** Stems (folded → correct). Longer stems also match with a suffix; see [SUFFIXES]. */
    private val STEMS: Map<String, String> = listOf(
        "proqramlasdirma" to "proqramlaşdırma", "programlasdirma" to "proqramlaşdırma", "proqramlasdirmanin" to "proqramlaşdırmanın",
        "esas" to "əsas", "xetti" to "xətti", "cebr" to "cəbr", "riyazi" to "riyazi", "riyaziyyat" to "riyaziyyat", "analiz" to "analiz",
        "fizika" to "fizika", "fiziki" to "fiziki", "azerbaycan" to "Azərbaycan", "tarix" to "tarix", "muhazire" to "mühazirə",
        "mesgele" to "məşğələ", "laboratoriya" to "laboratoriya", "informatika" to "informatika", "kompyuter" to "kompüter",
        "komputer" to "kompüter", "sebeke" to "şəbəkə", "sistem" to "sistem", "emeliyyat" to "əməliyyat", "tehlukesizlik" to "təhlükəsizlik",
        "tehlukesizliy" to "təhlükəsizliy", "kiber" to "kiber", "melumat" to "məlumat", "texnologiya" to "texnologiya",
        "muhendislik" to "mühəndislik", "elektronika" to "elektronika", "diskret" to "diskret", "ehtimal" to "ehtimal",
        "statistika" to "statistika", "nezeriyye" to "nəzəriyyə", "alqoritm" to "alqoritm", "verilen" to "verilən", "struktur" to "struktur",
        "terbiye" to "tərbiyə", "mulki" to "mülki", "mudafie" to "müdafiə", "heyat" to "həyat", "fealiyyet" to "fəaliyyət",
        "isguzar" to "işgüzar", "akademik" to "akademik", "kommunikasiya" to "kommunikasiya", "xarici" to "xarici", "giris" to "giriş",
        "tetbiq" to "tətbiq", "hesablama" to "hesablama", "metod" to "metod", "edebiyyat" to "ədəbiyyat", "felsefe" to "fəlsəfə",
        "iqtisadiyyat" to "iqtisadiyyat", "mexanika" to "mexanika", "elektrik" to "elektrik", "maqnetizm" to "maqnetizm", "optika" to "optika",
        "kvant" to "kvant", "kimya" to "kimya", "biologiya" to "biologiya", "ingilis" to "ingilis", "alman" to "alman",
        "multikulturalizm" to "multikulturalizm", "seminar" to "seminar", "praktik" to "praktik", "muasir" to "müasir",
        "dovlet" to "dövlət", "huquq" to "hüquq", "psixologiya" to "psixologiya", "menecment" to "menecment", "iqtisadi" to "iqtisadi",
        "muhendis" to "mühəndis", "qrafika" to "qrafika", "dizayn" to "dizayn", "vebsayt" to "vebsayt", "sebekeler" to "şəbəkələr",
    ).toMap()

    /** Short words: exact matches only (with a suffix they would catch unrelated words). */
    private val WORDS: Map<String, String> = listOf(
        "ve" to "və", "ucun" to "üçün", "dil" to "dil", "dili" to "dili", "dilde" to "dildə", "dilinde" to "dilində", "dilin" to "dilin",
        "baza" to "baza", "bazasi" to "bazası", "esasi" to "əsası", "esaslari" to "əsasları", "esaslar" to "əsaslar", "mesgelesi" to "məşğələsi",
        "muhazire" to "mühazirə", "ders" to "dərs", "dersi" to "dərsi", "otaq" to "otaq", "fenn" to "fənn", "fenni" to "fənni",
    ).toMap()

    /** Folded suffixes tried after a stem, longest first; vowels follow the stem's vowel harmony ([harmonize]). */
    private val SUFFIXES = listOf("larinin", "lerinin", "larin", "lerin", "lari", "leri", "sinin", "sini", "lar", "ler", "nin", "nun",
        "inin", "si", "su", "ni", "in", "da", "de", "i", "a", "e")

    private val WORD = Regex("""[\p{L}?7]+""")
    private val LEADING_SCHWA = Regex("""^[?7](?=[$LOWER]{2,})""")
    private val INNER_SCHWA = Regex("""(?<=\p{L})\?(?=\p{L})""")
    private val LEADING_Q = Regex("""^\?(?=[$LOWER])""")
    /** Word-final "?" after a letter: in a timetable that is a lost "ə" ("dild?" → "dildə", "v?" → "və"), not a question. */
    private val FINAL_SCHWA = Regex("""(?<=\p{L})\?$""")

    /** True when [s] still shows signs of lost letters (a "?" inside a word). */
    fun looksBroken(s: String): Boolean = WORD.findAll(s).any { '?' in it.value && it.value.any(Char::isLetter) }

    fun repair(s: String): String = WORD.replace(s) { m -> repairWord(m.value) }

    private fun repairWord(raw: String): String {
        // A word that is only digits and "7"s, or has no letters, is not ours to touch.
        if (raw.none { it.isLetter() }) return raw
        var w = raw
        if (LEADING_SCHWA.containsMatchIn(w)) w = "Ə" + w.substring(1)
        w = INNER_SCHWA.replace(w, "ə")
        w = LEADING_Q.replace(w, "Ə")
        w = FINAL_SCHWA.replace(w, "ə")
        if (w.any { !it.isLetter() }) return w
        val folded = Timetable.fold(w)
        val fixed = WORDS[folded] ?: STEMS[folded] ?: stemWithSuffix(folded) ?: return w
        return matchCase(w, fixed)
    }

    private fun stemWithSuffix(folded: String): String? {
        for (suffix in SUFFIXES) {
            if (!folded.endsWith(suffix)) continue
            val stem = STEMS[folded.removeSuffix(suffix)] ?: continue
            if (stem.length < 5) continue
            return stem + harmonize(stem, suffix)
        }
        return null
    }

    /** Each suffix vowel follows the vowel before it: back (a ı o u) → a/ı(u), front (ə e i ö ü) → ə/i(ü). */
    private fun harmonize(stem: String, suffix: String): String {
        var last = stem.lowercase(AZ).lastOrNull { it in "aıoueəiöü" } ?: return suffix
        val out = StringBuilder()
        for (c in suffix) {
            val back = last in "aıou"
            val rounded = last in "ouöü"
            val v = when (c) {
                'a', 'e' -> if (back) 'a' else 'ə'
                'i' -> when { back && rounded -> 'u'; back -> 'ı'; rounded -> 'ü'; else -> 'i' }
                'u' -> if (back) 'u' else 'ü'
                else -> c
            }
            out.append(v)
            if (v in "aıoueəiöü") last = v
        }
        return out.toString()
    }

    private fun matchCase(original: String, fixed: String): String {
        val letters = original.filter { it.isLetter() }
        return when {
            letters.length > 1 && letters.all { it.isUpperCase() } -> fixed.uppercase(AZ)
            original.firstOrNull()?.isUpperCase() == true -> fixed.replaceFirstChar { it.titlecase(AZ) }
            fixed.first().isUpperCase() -> fixed // proper names (Azərbaycan) keep their capital
            else -> fixed
        }
    }
}
