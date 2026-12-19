package com.cahangir.launcher.core.cahangir

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * The "Paste from Claude" import list: plain text the user gets from a chat with Claude and pastes into Sources.
 * Read entirely on this phone (no server, no AI), every line is shown before anything is saved.
 *
 * ```
 * #cahangir v1
 * tapşırıq | Fizika: 3-cü fəsil məsələləri | 2026-12-14 | 90 dəq | yüksək
 * tapşırıq | Cahangir-i inkişaf etdirmək | vaxt qalsa | 60 dəq
 * görüş | Nigarla görüş | 2026-12-15 10:00-11:00 | yer: Gənclik
 * xatırlat | Kitabı qaytarmaq | 2026-12-16 09:00
 * dərs | Fizika (mühazirə) | bazar ertəsi 09:00-10:30 | otaq 3-205
 * dərs | Riyazi analiz S | 2026-12-21 | 09:00-10:20 | üst həftə | yer: 2-504
 * hədəf | Kiber təhlükəsizlik | həftədə 300 dəq | kiber
 * ```
 *
 * One item per line: kind | title | fields… Fields may come in any order and are recognised by their shape
 * (a date and/or time, a length, a priority, "vaxt qalsa", "həftədə N dəq", a category, "yer:" / "otaq", "qeyd:").
 * Lines that start with `#` are comments; bullets and code fences are ignored. English words work too
 * (task, event, reminder, lesson, goal; today, tomorrow; 90 min, 1.5 h; high, low; if time).
 * The format is documented in docs/import-format.md.
 */
object ImportFormat {
    const val HEADER = "#cahangir"
    const val MAX_ITEMS = 50

    enum class Kind { TASK, EVENT, REMINDER, LESSON, GOAL }

    enum class Problem {
        /** The first part is not one of the five kinds. */
        UNKNOWN_KIND,
        NO_TITLE,
        /** A part that matches no field shape (shown to the user with the text). */
        UNKNOWN_FIELD,
        BAD_DATE,
        /** A meeting or reminder needs a day and a start time. */
        NEEDS_DAY_AND_TIME,
        /** A lesson needs a weekday (or a date), a start and an end (or a length). */
        NEEDS_WEEKDAY_AND_TIME,
        /** A goal needs its weekly minutes ("həftədə 300 dəq"). */
        NEEDS_WEEKLY,
        /** The end is not after the start, or a length is outside 5 min…12 h. */
        BAD_LENGTH,
        IN_THE_PAST,
        TOO_MANY,
    }

    data class Entry(
        val kind: Kind,
        val title: String,
        val date: LocalDate? = null,
        /** Minutes after midnight. */
        val start: Int? = null,
        val end: Int? = null,
        val minutes: Int? = null,
        /** low / medium / high / urgent, or null when not given. */
        val priority: String? = null,
        /** "vaxt qalsa": a low-priority task with no deadline. */
        val optional: Boolean = false,
        /** 1 = Monday … 7 = Sunday (lessons). */
        val weekday: Int? = null,
        /** Lessons: [UPPER] or [LOWER] week only ("üst həftə" / "alt həftə"); null = every week. */
        val week: String? = null,
        val weeklyMinutes: Int? = null,
        val category: String? = null,
        val place: String? = null,
        val note: String? = null,
    ) {
        /** For events and lessons: the end, from a range or start + length. */
        val endMinute: Int? get() = end ?: if (start != null && minutes != null) start + minutes else null
    }

    data class Line(val number: Int, val text: String, val entry: Entry?, val problem: Problem?, val detail: String? = null)

    data class Parsed(val lines: List<Line>, val hasHeader: Boolean) {
        val entries: List<Entry> get() = lines.mapNotNull { it.entry }
        val problems: List<Line> get() = lines.filter { it.problem != null }
    }

    /** True when the pasted text is an import list (its first non-empty line, outside a code fence, is the header). */
    fun looksLikeImport(text: String): Boolean =
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("```") }.firstOrNull()
            ?.let { fold(it).startsWith(HEADER) } == true

    /** [nowMinute]: minutes after midnight now, so a reminder or meeting earlier today counts as past. */
    fun parse(text: String, today: LocalDate, nowMinute: Int? = null): Parsed {
        val out = ArrayList<Line>()
        var header = false
        var count = 0
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty() || line.startsWith("```")) return@forEachIndexed
            if (line.startsWith("#")) { if (fold(line).startsWith(HEADER)) header = true; return@forEachIndexed }
            val body = BULLET.replace(line, "").trim()
            if (body.isEmpty()) return@forEachIndexed
            if (count >= MAX_ITEMS) { out += Line(i + 1, body, null, Problem.TOO_MANY); return@forEachIndexed }
            count++
            out += parseLine(i + 1, body, today, nowMinute)
        }
        return Parsed(out, header)
    }

    private fun parseLine(number: Int, body: String, today: LocalDate, nowMinute: Int?): Line {
        val parts = body.split('|').map { it.trim() }
        val kind = KINDS[fold(parts[0])] ?: return Line(number, body, null, Problem.UNKNOWN_KIND, parts[0])
        val title = parts.getOrNull(1)?.trim().orEmpty()
        if (title.isEmpty()) return Line(number, body, null, Problem.NO_TITLE)
        var e = Entry(kind, title.take(300))
        for (part in parts.drop(2)) {
            if (part.isEmpty()) continue
            e = field(e, part, today) ?: return Line(number, body, null, Problem.UNKNOWN_FIELD, part)
            if (e.date == BAD) return Line(number, body, null, Problem.BAD_DATE, part)
        }
        // A lesson given a date ("2026-12-21") takes that date's weekday.
        if (kind == Kind.LESSON && e.weekday == null) e.date?.let { e = e.copy(weekday = it.dayOfWeek.value) }
        return check(e, today, nowMinute)?.let { Line(number, body, null, it) } ?: Line(number, body, e, null)
    }

    /** Reads one field into [e]; null when the part has no known shape. */
    private fun field(e: Entry, raw: String, today: LocalDate): Entry? {
        // "B.e." / "Ç.a." are read before folding: folded, Ç.a. (Tuesday) and C.a. (Thursday) look the same.
        val part = expandWeekday(raw)
        val f = fold(part)
        when (f) {
            in UPPER_WEEK -> return e.copy(week = UPPER)
            in LOWER_WEEK -> return e.copy(week = LOWER)
            in EVERY_WEEK -> return e.copy(week = null)
        }
        labelled(part, f, "yer", "place", "location")?.let { return e.copy(place = it) }
        labelled(part, f, "qeyd", "note")?.let { return e.copy(note = it) }
        labelled(part, f, "kateqoriya", "category")?.let { v -> return CATEGORIES[fold(v)]?.let { e.copy(category = it) } }
        if (f.startsWith("otaq ") || f.startsWith("room ")) return e.copy(place = part.trim())
        if (f in OPTIONAL) return e.copy(optional = true)
        PRIORITY[f]?.let { return e.copy(priority = it) }
        CATEGORIES[f]?.let { return e.copy(category = it) }
        WEEKLY.matchEntire(f)?.let { m -> return length(m.groupValues[1])?.let { e.copy(weeklyMinutes = it) } }
        length(f)?.let { return e.copy(minutes = it) }
        return dayAndTime(e, f, today)
    }

    /** A leading Azerbaijani weekday abbreviation ("B.e.", "Ç.a.", "Ç.", "C.a.", "C.", "Ş.", "B.") written out in full. */
    internal fun expandWeekday(part: String): String {
        val t = part.trim()
        val m = ABBREV.find(t.lowercase()) ?: return part
        val key = m.groupValues[1].replace(" ", "").replace(".", "")
        val name = ABBREVIATIONS[key] ?: return part
        return name + t.substring(m.range.last + 1)
    }

    private fun labelled(part: String, f: String, vararg labels: String): String? {
        for (l in labels) if (f.startsWith("$l:")) return part.substringAfter(':').trim().takeIf { it.isNotEmpty() }
        return null
    }

    /** "90 dəq", "1.5 saat", "1 saat 30 dəq", "2h", "45 min" → minutes. */
    private fun length(f: String): Int? {
        MIN_ONLY.matchEntire(f)?.let { return it.groupValues[1].toInt() }
        HOURS.matchEntire(f)?.let { m ->
            val h = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return (h * 60).toInt() + (m.groupValues[2].toIntOrNull() ?: 0)
        }
        return null
    }

    /** A date (ISO, today, tomorrow, a weekday) and/or a time or time range, e.g. "2026-12-15 10:00-11:30". */
    private fun dayAndTime(e: Entry, f: String, today: LocalDate): Entry? {
        var rest = f.trim()
        var date: LocalDate? = null
        var weekday: Int? = null
        ISO.find(rest)?.takeIf { it.range.first == 0 }?.let { m ->
            date = try { LocalDate.parse(m.value) } catch (_: DateTimeParseException) { BAD }
            rest = rest.substring(m.range.last + 1).trim()
        }
        if (date == null) {
            for ((words, offset) in RELATIVE) for (w in words) if (date == null && (rest == w || rest.startsWith("$w "))) {
                date = today.plusDays(offset.toLong()); rest = rest.removePrefix(w).trim()
            }
        }
        if (date == null) {
            for ((w, d) in WEEKDAYS) if (rest == w || rest.startsWith("$w ")) { weekday = d; rest = rest.removePrefix(w).trim(); break }
        }
        rest = rest.removePrefix("saat ").removePrefix("at ").trim()
        var start: Int? = null
        var end: Int? = null
        if (rest.isNotEmpty()) {
            val m = TIME_RANGE.matchEntire(rest) ?: return null
            start = minute(m.groupValues[1], m.groupValues[2]) ?: return null
            if (m.groupValues[3].isNotEmpty()) end = minute(m.groupValues[3], m.groupValues[4]) ?: return null
        }
        if (date == null && weekday == null && start == null) return null
        // A weekday on anything but a lesson means its next occurrence (today counts).
        val d = date ?: if (weekday != null && e.kind != Kind.LESSON) {
            today.plusDays(((weekday - today.dayOfWeek.value + 7) % 7).toLong())
        } else e.date
        return e.copy(date = d, weekday = weekday ?: e.weekday, start = start ?: e.start, end = end ?: e.end)
    }

    private fun minute(h: String, m: String): Int? {
        val hh = h.toInt(); val mm = m.toInt()
        return if (hh in 0..23 && mm in 0..59) hh * 60 + mm else null
    }

    private fun check(e: Entry, today: LocalDate, nowMinute: Int?): Problem? {
        val date = e.date
        val start = e.start
        val end = e.endMinute
        e.minutes?.let { if (it !in 5..720) return Problem.BAD_LENGTH }
        if (start != null && e.end != null && e.end <= start) return Problem.BAD_LENGTH
        return when (e.kind) {
            Kind.TASK -> if (!e.optional && date != null && date.isBefore(today)) Problem.IN_THE_PAST else null
            Kind.EVENT, Kind.REMINDER -> when {
                date == null || start == null -> Problem.NEEDS_DAY_AND_TIME
                date.isBefore(today) -> Problem.IN_THE_PAST
                date == today && nowMinute != null && (end ?: start) <= nowMinute -> Problem.IN_THE_PAST
                else -> null
            }
            Kind.LESSON -> when {
                e.weekday == null || start == null || end == null -> Problem.NEEDS_WEEKDAY_AND_TIME
                end > 24 * 60 -> Problem.BAD_LENGTH
                else -> null
            }
            Kind.GOAL -> when (val w = e.weeklyMinutes) {
                null -> Problem.NEEDS_WEEKLY
                !in 15..7 * 24 * 60 -> Problem.BAD_LENGTH
                else -> null
            }
        }
    }

    /** Lower case with Azerbaijani letters folded to ASCII, so "Tapşırıq", "TAPŞIRIQ" and "tapsiriq" all match. */
    fun fold(s: String): String = buildString(s.length) {
        for (c in s.trim()) append(
            when (c) {
                'Ə', 'ə' -> 'e'; 'I', 'ı', 'İ' -> 'i'; 'Ö', 'ö' -> 'o'; 'Ü', 'ü' -> 'u'
                'Ğ', 'ğ' -> 'g'; 'Ş', 'ş' -> 's'; 'Ç', 'ç' -> 'c'; '̇' -> null
                else -> c.lowercaseChar()
            } ?: continue,
        )
    }.replace(Regex("\\s+"), " ")

    /** Marker for a date that looked like a date but is not one (e.g. 2026-02-30). */
    private val BAD: LocalDate = LocalDate.MIN

    private val BULLET = Regex("""^(?:[-*•]\s+|\d{1,2}[.)]\s+)""")
    private val ISO = Regex("""\d{4}-\d{2}-\d{2}""")
    private val TIME_RANGE = Regex("""(\d{1,2})[:.](\d{2})(?:\s*[-–—]\s*(\d{1,2})[:.](\d{2}))?""")
    private val MIN_ONLY = Regex("""(\d{1,4})\s*(?:deq|deqiqe|dk|min|mins|minute|minutes)\.?""")
    private val HOURS = Regex("""(\d{1,2}(?:[.,]\d)?)\s*(?:saat|st|h|hr|hrs|hour|hours)\.?(?:\s*(\d{1,2})\s*(?:deq|deqiqe|dk|min|mins|minutes)\.?)?""")
    private val WEEKLY = Regex("""(?:heftede|hefte|weekly|per week|a week)\s+(.+)""")
    private val ABBREV = Regex("""^((?:b\.\s?e|ç\.\s?a|c\.\s?a|ç|c|ş|b)\.?)(?=\s|$)""")
    private val ABBREVIATIONS = mapOf(
        "be" to "bazar ertəsi", "ça" to "çərşənbə axşamı", "ç" to "çərşənbə", "ca" to "cümə axşamı", "c" to "cümə", "ş" to "şənbə", "b" to "bazar",
    )

    const val UPPER = "upper"
    const val LOWER = "lower"
    private val UPPER_WEEK = setOf("ust hefte", "ust heftede", "ust", "upper", "upper week", "ustun hefte")
    private val LOWER_WEEK = setOf("alt hefte", "alt heftede", "alt", "lower", "lower week")
    private val EVERY_WEEK = setOf("her hefte", "every week", "hemise")

    private val KINDS = mapOf(
        "tapsiriq" to Kind.TASK, "task" to Kind.TASK, "todo" to Kind.TASK,
        "gorus" to Kind.EVENT, "hadise" to Kind.EVENT, "tedbir" to Kind.EVENT, "event" to Kind.EVENT, "meeting" to Kind.EVENT,
        "xatirlat" to Kind.REMINDER, "xatirlatma" to Kind.REMINDER, "reminder" to Kind.REMINDER,
        "ders" to Kind.LESSON, "lesson" to Kind.LESSON, "class" to Kind.LESSON,
        "hedef" to Kind.GOAL, "goal" to Kind.GOAL,
    )
    private val OPTIONAL = setOf("vaxt qalsa", "vaxt olsa", "vaxt olanda", "if time", "optional")
    private val PRIORITY = mapOf(
        "tecili" to "urgent", "urgent" to "urgent",
        "yuksek" to "high", "vacib" to "high", "high" to "high",
        "orta" to "medium", "adi" to "medium", "normal" to "medium", "medium" to "medium",
        "asagi" to "low", "low" to "low",
    )
    /** Goal and task categories (the planner's learning groups work by these). */
    private val CATEGORIES = mapOf(
        "study" to "study", "oxu" to "study", "dersler" to "study", "imtahan" to "study",
        "cyber" to "cyber", "kiber" to "cyber",
        "sport" to "sport", "idman" to "sport",
        "growth" to "growth", "inkisaf" to "growth",
        "work" to "work", "is" to "work",
        "health" to "health", "saglamliq" to "health",
        "general" to "general", "umumi" to "general",
    )
    private val RELATIVE = listOf(
        listOf("bu gun", "bugun", "today") to 0,
        listOf("sabah", "tomorrow") to 1,
        listOf("birigun") to 2,
    )
    /** Longer names first, so "bazar ertesi" is not read as "bazar". */
    private val WEEKDAYS = listOf(
        "bazar ertesi" to 1, "cersenbe axsami" to 2, "cume axsami" to 4, "cersenbe" to 3, "cume" to 5, "senbe" to 6, "bazar" to 7,
        "monday" to 1, "tuesday" to 2, "wednesday" to 3, "thursday" to 4, "friday" to 5, "saturday" to 6, "sunday" to 7,
    )
}
