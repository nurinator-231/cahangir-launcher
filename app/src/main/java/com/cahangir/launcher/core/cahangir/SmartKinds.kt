package com.cahangir.launcher.core.cahangir

/**
 * Knows when a calendar line is really a birthday or a holiday, so it lands in Birthdays or Holidays and not among
 * tasks, events or reminders (the user's rule, 2026-12-20: "it must recognise them and file them there").
 * Pure and rule-only (no network, no model), unit-tested in SmartKindsTest.
 *
 * A title is a birthday when, after the birthday words ("ad günü", "doğum günü", "birthday") are taken out, only a
 * name is left ("Anamın ad günü", "Nigar ad günü", "Leyla's birthday"). Work to do around a birthday stays a task
 * ("Anama ad günü hədiyyəsi almaq", "Ad günü tortunu sifariş etmək"): an infinitive (-maq/-mək) or a gift/cake word
 * means it is a job, not the day itself. A title is a holiday when it names a public holiday (Novruz, Yeni il, Qurban,
 * Ramazan, Müstəqillik günü…) or uses "bayram" / "tətil" / "holiday", again only when it is not a job.
 */
object SmartKinds {
    enum class Kind { BIRTHDAY, HOLIDAY }

    data class Guess(val kind: Kind, /** BIRTHDAY: the person ("Anam", "Nigar"); HOLIDAY: the title as written. */ val name: String)

    fun classify(title: String): Guess? {
        val t = title.trim()
        if (t.isEmpty()) return null
        val f = ImportFormat.fold(t)
        if (isJob(f)) return null
        BIRTHDAY.find(f)?.let { m ->
            val person = personOf(t) ?: return null
            return Guess(Kind.BIRTHDAY, person)
        }
        if (HOLIDAY_WORDS.any { Regex("""(^|[^a-z])$it""").containsMatchIn(f) }) return Guess(Kind.HOLIDAY, t)
        return null
    }

    /** A public holiday by its name (official kind), not just any "bayram" or vacation the user names. */
    fun isPublicHoliday(title: String): Boolean {
        val f = ImportFormat.fold(title)
        return HOLIDAY_WORDS.filter { it !in PERSONAL_WORDS }.any { Regex("""(^|[^a-z])$it""").containsMatchIn(f) }
    }

    /** "Anamın ad günü" → "Anam"; "Ad günü: Nigar" → "Nigar"; null when no name is left or it is too long to be one. */
    private fun personOf(original: String): String? {
        val words = original.trim().split(Regex("""\s+"""))
        val kept = words.filterNot { w ->
            val fw = ImportFormat.fold(w).trim(' ', ':', '-', ',', '.', '!', '(', ')')
            fw in BIRTHDAY_PARTS || fw.isEmpty()
        }
        if (kept.isEmpty() || kept.size > 4) return null
        val name = kept.joinToString(" ").trim(' ', ':', '-', ',', '.', '!', '(', ')')
        return stripPossessive(name).takeIf { it.isNotBlank() }
    }

    /** "Anamın" → "Anam", "Nigarın" → "Nigar". Not perfect for every name (the review shows the name and it can be edited). */
    internal fun stripPossessive(name: String): String {
        val last = name.substringAfterLast(' ')
        val head = name.dropLast(last.length)
        val apostrophe = Regex("""['’]s$|['’](?:nın|nin|nun|nün|ın|in|un|ün)$""", RegexOption.IGNORE_CASE)
        if (apostrophe.containsMatchIn(last)) return head + last.replace(apostrophe, "")
        // Only words of 6+ letters lose a bare suffix, so short names ("Elin", "Aynur") stay as they are.
        val bare = Regex("""(?<=\p{L}{3})(?:nın|nin|nun|nün|ın|in|un|ün)$""")
        return if (last.length >= 6 && bare.containsMatchIn(last)) head + last.replace(bare, "") else name
    }

    private fun isJob(f: String): Boolean =
        Regex("""\p{L}{2,}(?:maq|mek)\b""").containsMatchIn(f) || JOB_WORDS.any { Regex("""(^|[^a-z])$it""").containsMatchIn(f) }

    private val BIRTHDAY = Regex("""(?:^|[^a-z])(?:(?:ad|dogum) ?gun|birthday|b-?day)""")
    private val BIRTHDAY_PARTS = setOf("ad", "gunu", "gunu:", "gunudur", "gununuz", "dogum", "birthday", "birthday:", "bday", "b-day", "gun", "of",
        "happy", "mubarek", "toy", "partiyasi", "party")
    private val JOB_WORDS = listOf("hediyye", "tort", "tebrik", "zeng", "sifaris", "al ", "almaq", "gift", "cake", "buy ", "call ", "hazirla",
        "planla", "konsert", "tedbiri", "gorus", "meeting", "imtahan", "ders")
    private val PERSONAL_WORDS = setOf("bayram", "holiday", "tetil", "qeyri-is gunu", "qeyri is gunu", "istirahet gunu")
    /** Folded words that make a title a holiday (public holidays of Azerbaijan and common ones). */
    private val HOLIDAY_WORDS = listOf(
        "bayram", "novruz", "yeni il", "yeni ili", "qurban", "ramazan", "musteqillik gunu", "qelebe gunu", "zefer gunu",
        "konstitusiya gunu", "respublika gunu", "milli dircelis", "silahli quvveler gunu", "dovlet bayragi gunu",
        "hemreylik gunu", "qadinlar gunu", "8 mart", "milli qurtulus", "sehidler gunu", "anim gunu", "milli matem",
        "milad", "christmas", "new year", "holiday", "tetil", "qeyri-is gunu", "qeyri is gunu", "istirahet gunu",
    )
}
