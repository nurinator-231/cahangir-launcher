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
 * görüş | Nigarla görüş | 2026-12-15 10:00-11:00 | yer: Gənclik | səs | 30 dəq əvvəl
 * xatırlat | Oyanmaq | 2026-12-16 07:00 | alarm
 * dərs | Fizika (mühazirə) | bazar ertəsi 09:00-10:30 | otaq 3-205
 * dərs | Riyazi analiz S | 2026-12-21 | 09:00-10:20 | üst həftə | yer: 2-504
 * hədəf | Kiber təhlükəsizlik | həftədə 300 dəq | kiber
 * ad günü | Nigar | 12 aprel
 * bayram | Novruz bayramı | 2027-03-20 - 2027-03-24
 * ```
 *
 * A birthday or holiday written as a task, meeting or reminder ("xatırlat | Anamın ad günü | 2027-01-05 09:00") is
 * recognised by [SmartKinds] and filed as a birthday or holiday. A comment line "# yeni cədvəl" says the lessons of the
 * list are the whole new timetable ([Parsed.newTimetable]).
 *
 * One item per line: kind | title | fields… Fields may come in any order and are recognised by their shape
 * (a date and/or time, a length, a priority, "vaxt qalsa", "həftədə N dəq", a category, "yer:" / "otaq", "qeyd:"), and
 * how Cahangir tells it: "alarm", "səs" or "səssiz", and "30 dəq əvvəl". Without one the item sounds as its kind does.
 * "fokus" turns Focus on by itself while a meeting, a lesson or a task's study session lasts ([FocusMarks]).
 * Lines that start with `#` are comments; bullets and code fences are ignored. English words work too
 * (task, event, reminder, lesson, goal; today, tomorrow; 90 min, 1.5 h; high, low; if time).
 * The format is documented in docs/import-format.md.
 */
object ImportFormat {
    const val HEADER = "#cahangir"
    const val MAX_ITEMS = 50

    enum class Kind { TASK, EVENT, REMINDER, LESSON, GOAL, BIRTHDAY, HOLIDAY }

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
        /** A birthday or holiday needs its day ("12 aprel", "2027-03-20"). */
        NEEDS_DATE,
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
        /** Holidays: the last day of a holiday of several days (inclusive). */
        val endDate: LocalDate? = null,
        /** Birthdays: the birth year, only when it was written. */
        val year: Int? = null,
        /** Holidays: every year on the same date ("hər il"). */
        val yearly: Boolean = false,
        /** "alarm", "səs" or "səssiz": how this phone lets the user know; null = as its kind ([AlertKinds]). */
        val sound: ReminderStyle? = null,
        /** "30 dəq əvvəl": minutes before the start that it is said or rung (0 = "vaxtında"); null = as its kind. */
        val before: Int? = null,
        /** "fokus": Focus runs by itself while the item lasts; "fokussuz" = not any more; null = not said. */
        val focus: Boolean? = null,
        /** Written as another kind and recognised as a birthday or holiday ([SmartKinds]); the review says so. */
        val recognisedFrom: Kind? = null,
    ) {
        /** For events and lessons: the end, from a range or start + length. */
        val endMinute: Int? get() = end ?: if (start != null && minutes != null) start + minutes else null

        /** The line itself says how it is told. */
        val hasAlert: Boolean get() = sound != null || before != null || focus != null
    }

    data class Line(val number: Int, val text: String, val entry: Entry?, val problem: Problem?, val detail: String? = null)

    data class Parsed(val lines: List<Line>, val hasHeader: Boolean,
                      /** "# yeni cədvəl": the lessons of this list replace the whole timetable. */
                      val newTimetable: Boolean = false) {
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
        var newTimetable = false
        var count = 0
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty() || line.startsWith("```")) return@forEachIndexed
            if (line.startsWith("#")) {
                val f = fold(line)
                if (f.startsWith(HEADER)) header = true
                if (NEW_TIMETABLE.any { it in f }) newTimetable = true
                return@forEachIndexed
            }
            val body = BULLET.replace(line, "").trim()
            if (body.isEmpty()) return@forEachIndexed
            if (count >= MAX_ITEMS) { out += Line(i + 1, body, null, Problem.TOO_MANY); return@forEachIndexed }
            count++
            out += parseLine(i + 1, body, today, nowMinute)
        }
        return Parsed(out, header, newTimetable)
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
        e = recognise(e)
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
            in YEARLY -> return e.copy(yearly = true)
        }
        labelled(part, f, "yer", "place", "location")?.let { return e.copy(place = it) }
        labelled(part, f, "qeyd", "note")?.let { return e.copy(note = it) }
        labelled(part, f, "kateqoriya", "category")?.let { v -> return CATEGORIES[fold(v)]?.let { e.copy(category = it) } }
        labelled(part, f, "bildiris", "ses", "alert", "sound")?.let { return alert(e, it.split(',', ';')) }
        alert(e, listOf(part))?.let { return it }
        // Only what takes time can hold a Focus session: a reminder is one moment, a goal or a birthday none.
        if (e.kind in LASTING) { if (f in FOCUS) return e.copy(focus = true); if (f in NO_FOCUS) return e.copy(focus = false) }
        if (f.startsWith("otaq ") || f.startsWith("room ")) return e.copy(place = part.trim())
        if (f in OPTIONAL) return e.copy(optional = true)
        PRIORITY[f]?.let { return e.copy(priority = it) }
        CATEGORIES[f]?.let { return e.copy(category = it) }
        WEEKLY.matchEntire(f)?.let { m -> return length(m.groupValues[1])?.let { e.copy(weeklyMinutes = it) } }
        length(f)?.let { return e.copy(minutes = it) }
        return dayAndTime(e, f, today)
    }

    /**
     * "alarm", "səssiz", "30 dəq əvvəl"… in [parts] → [e] told that way; null when a part says nothing of the kind. Only
     * things with a moment in the calendar have a sound; a reminder has its own exact time, so no "before".
     */
    private fun alert(e: Entry, parts: List<String>): Entry? {
        if (e.kind !in SOUNDING) return null
        return parts.map { fold(it) }.filter { it.isNotEmpty() }.fold(e) { acc, f ->
            val before = if (f in ON_TIME) 0 else BEFORE.matchEntire(f)?.let { length(it.groupValues[1]) }?.takeIf { it in 0..24 * 60 }
            when {
                before != null && e.kind != Kind.REMINDER -> acc.copy(before = before)
                else -> acc.copy(sound = SOUNDS[f] ?: return null)
            }
        }.takeIf { it.sound != null || it.before != null }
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
        var endDate: LocalDate? = null
        var year: Int? = null
        ISO_RANGE.matchEntire(rest)?.let { m ->
            val a = try { LocalDate.parse(m.groupValues[1]) } catch (_: DateTimeParseException) { BAD }
            val b = try { LocalDate.parse(m.groupValues[2]) } catch (_: DateTimeParseException) { BAD }
            return e.copy(date = if (b == BAD) BAD else a, endDate = b.takeIf { it != BAD }, year = a.year.takeIf { a != BAD })
        }
        ISO.find(rest)?.takeIf { it.range.first == 0 }?.let { m ->
            date = try { LocalDate.parse(m.value) } catch (_: DateTimeParseException) { BAD }
            year = date?.takeIf { it != BAD }?.year
            rest = rest.substring(m.range.last + 1).trim()
        }
        if (date == null) dayMonth(rest, today)?.let { (d, y, used) -> date = d; year = y; rest = rest.substring(used).trim() }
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
        return e.copy(date = d, weekday = weekday ?: e.weekday, start = start ?: e.start, end = end ?: e.end,
            endDate = endDate ?: e.endDate, year = year ?: e.year)
    }

    /**
     * "12 aprel", "aprel 12", "12 aprel 2005", "12.04.2005" → the date (without a year: its next occurrence, today
     * included), the year when written, and how many characters were read. A bare "12.04" is not read: it looks like a time.
     */
    private fun dayMonth(f: String, today: LocalDate): Triple<LocalDate, Int?, Int>? {
        fun at(day: Int, month: Int, year: Int?): LocalDate? {
            if (month !in 1..12 || day !in 1..31) return null
            val y = year ?: today.year
            val d = runCatching { LocalDate.of(y, month, day) }.getOrNull()
                ?: if (year == null && month == 2 && day == 29) LocalDate.of(y, 2, 28) else return BAD
            return if (year == null && d.isBefore(today)) runCatching { d.withYear(y + 1) }.getOrNull() ?: d.plusYears(1) else d
        }
        DOTTED.find(f)?.takeIf { it.range.first == 0 }?.let { m ->
            val y = m.groupValues[3].toInt()
            return at(m.groupValues[1].toInt(), m.groupValues[2].toInt(), y)?.let { Triple(it, y, m.range.last + 1) }
        }
        DAY_MONTH.find(f)?.takeIf { it.range.first == 0 }?.let { m ->
            val month = MONTHS[m.groupValues[2]] ?: return null
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()
            return at(m.groupValues[1].toInt(), month, y)?.let { Triple(it, y, m.range.last + 1) }
        }
        MONTH_DAY.find(f)?.takeIf { it.range.first == 0 }?.let { m ->
            val month = MONTHS[m.groupValues[1]] ?: return null
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()
            return at(m.groupValues[2].toInt(), month, y)?.let { Triple(it, y, m.range.last + 1) }
        }
        return null
    }

    /**
     * A task, meeting or reminder that is really a birthday or holiday becomes one ([SmartKinds]). A meeting with a time
     * that names a holiday ("Novruz konserti 19:00") stays a meeting: only lines without a time, or reminders, move.
     */
    private fun recognise(e: Entry): Entry {
        if (e.kind !in setOf(Kind.TASK, Kind.EVENT, Kind.REMINDER) || e.date == null || e.date == BAD) return e
        val g = SmartKinds.classify(e.title) ?: return e
        return when (g.kind) {
            SmartKinds.Kind.BIRTHDAY -> e.copy(kind = Kind.BIRTHDAY, title = g.name, recognisedFrom = e.kind, sound = null, before = null, focus = null, start = null, end = null, minutes = null)
            SmartKinds.Kind.HOLIDAY -> if (e.start == null || e.kind == Kind.REMINDER)
                e.copy(kind = Kind.HOLIDAY, recognisedFrom = e.kind, sound = null, before = null, focus = null, start = null, end = null, minutes = null) else e
        }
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
            // A birthday is every year, so a birth date long ago is right; only the day and month are needed.
            Kind.BIRTHDAY -> if (date == null) Problem.NEEDS_DATE else null
            Kind.HOLIDAY -> when {
                date == null -> Problem.NEEDS_DATE
                e.endDate != null && e.endDate.isBefore(date) -> Problem.BAD_DATE
                !e.yearly && (e.endDate ?: date).isBefore(today) -> Problem.IN_THE_PAST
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
    private val ISO_RANGE = Regex("""(\d{4}-\d{2}-\d{2})\s*(?:[-–—]|\.\.)\s*(\d{4}-\d{2}-\d{2})""")
    private val DOTTED = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{4})(?=\s|$)""")
    private val DAY_MONTH = Regex("""(\d{1,2})\s+([a-z]+)(?:\s+(\d{4}))?(?=\s|$)""")
    private val MONTH_DAY = Regex("""([a-z]+)\s+(\d{1,2})(?:,?\s+(\d{4}))?(?=\s|$)""")
    /** Folded month names (Azerbaijani, with the -da/-də forms people write, and English). */
    private val MONTHS: Map<String, Int> = buildMap {
        listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr")
            .forEachIndexed { i, m -> put(m, i + 1); put(m + "da", i + 1); put(m + "de", i + 1) }
        listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
            .forEachIndexed { i, m -> put(m, i + 1); put(m.take(3), i + 1) }
    }
    private val NEW_TIMETABLE = listOf("yeni cedvel", "new timetable", "cedvel: yeni", "cedvel yeni")
    private val YEARLY = setOf("her il", "her ilki", "yearly", "every year", "illik")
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
        "ad gunu" to Kind.BIRTHDAY, "ad gun" to Kind.BIRTHDAY, "dogum gunu" to Kind.BIRTHDAY, "birthday" to Kind.BIRTHDAY,
        "bayram" to Kind.HOLIDAY, "tetil" to Kind.HOLIDAY, "holiday" to Kind.HOLIDAY,
    )
    /** How an item is told, folded. "alarm" rings until stopped, "səs" is said once, "səssiz" only shows a notification. */
    private val SOUNDS: Map<String, ReminderStyle> = buildMap {
        listOf("alarm", "alarm calsin", "budilnik", "zengli saat", "zeng").forEach { put(it, ReminderStyle.ALARM) }
        listOf("ses", "sesli", "sesle", "seslendir", "seslendirsin", "bir defe de", "bir defe desin", "voice", "say", "spoken").forEach { put(it, ReminderStyle.VOICE) }
        listOf("sessiz", "sakit", "sessiz bildiris", "hec biri", "silent", "quiet").forEach { put(it, ReminderStyle.NOTIFICATION) }
    }
    private val SOUNDING = setOf(Kind.TASK, Kind.EVENT, Kind.REMINDER, Kind.LESSON)
    private val LASTING = setOf(Kind.TASK, Kind.EVENT, Kind.LESSON)
    private val FOCUS = setOf("fokus", "fokusla", "fokus rejimi", "fokus modu", "fokus: beli", "focus", "focus mode")
    private val NO_FOCUS = setOf("fokussuz", "fokus: yox", "no focus")
    private val BEFORE = Regex("""(.+?)\s+(?:evvel|qabaq|qabaqcadan|before|earlier|ahead)""")
    private val ON_TIME = setOf("vaxtinda", "baslayanda", "on time", "at start")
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
