package com.cahangir.launcher.core.cahangir

/**
 * Timetable from a photo (pure, unit-tested; OCR itself happens in data/cahangir/TimetableOcr).
 *
 * Input: OCR text lines with their boxes. The grid is found from the time-range headers ("9:00-10:20" → columns) and the
 * weekday labels in the left column (rows). Every other line goes to the cell under it. A cell can hold several stacked
 * entries (sub-groups or alternating weeks); those become [Cell.options] the user must choose from — nothing uncertain is
 * accepted silently: [Flag]s mark cells that need a look.
 *
 * Saved lessons are ordinary synced `events` (source "timetable", weekly recurrence), so the planner already treats them as
 * fixed time and every device sees them; no server change is needed.
 */
object Timetable {
    data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val cx get() = (left + right) / 2
        val cy get() = (top + bottom) / 2
    }

    /** One class. [day]: 1 = Monday … 7 = Sunday. Times in minutes after midnight. */
    data class Lesson(
        val day: Int, val start: Int, val end: Int, val title: String,
        val kind: String? = null, val room: String? = null, val teacher: String? = null,
        /** [WEEK_UPPER] or [WEEK_LOWER]: only in that week of the university's two-week cycle; null = every week. */
        val week: String? = null,
    )

    enum class Flag { MULTIPLE_OPTIONS, UNCLEAR_LETTERS, NO_ROOM }

    data class Cell(val day: Int, val start: Int, val end: Int, val options: List<Lesson>, val flags: Set<Flag>)

    data class Draft(val cells: List<Cell>, val columns: Int, val days: List<Int>) {
        val needsReview: Boolean get() = cells.any { it.flags.isNotEmpty() }
    }

    private val TIME_RANGE = Regex("""(\d{1,2})[:.](\d{2})\s*[-–—]\s*(\d{1,2})[:.](\d{2})""")
    private val ROOM = Regex("""\b(\d{1,2}-k?\d{3})\b""", RegexOption.IGNORE_CASE)
    /** A lesson type written at the end of the name: "S", "(S)", "seminar", "mühazirə", "laboratoriya", "lab"... */
    private val KIND_TAIL = Regex("""(?:^|[\s,;·-])\(?(m|s|l|mühazirə|muhazire|mühazire|muhazirə|lecture|seminar|məşğələ|mesgele|məşgələ|laboratoriya|laboratoriya işi|lab)\)?\.?$""", RegexOption.IGNORE_CASE)
    private val SURNAME = Regex("""^\p{Lu}\p{L}*(ov|ova|ev|eva|yev|yeva|zadə|zade|li|lı|lu|lü|bəyli|beyli)$""")

    private fun kindLetter(word: String): String? = when (fold(word).trim('(', ')', '.')) {
        "m", "muhazire", "lecture" -> "M"
        "s", "seminar", "mesgele" -> "S"
        "l", "lab", "laboratoriya", "laboratoriya isi" -> "L"
        else -> null
    }

    /**
     * The lesson type written into the name ("Xarici dil S", "Fizika (M)", "Fizika seminar") becomes the lesson's type
     * and leaves the name. A lesson that already has a type is returned as it is.
     */
    fun withKind(l: Lesson): Lesson {
        if (l.kind != null) return l
        val m = KIND_TAIL.find(l.title.trim()) ?: return l
        val k = kindLetter(m.groupValues[1]) ?: return l
        val rest = l.title.trim().substring(0, m.range.first).trim().trimEnd(',', ';', '·', '-').trim()
        return if (rest.isEmpty()) l else l.copy(title = rest, kind = k)
    }

    /**
     * Tidies a name read from a photo: the type words and stray numbers leave it, a teacher's name that slipped into it
     * ("Məmmədov Xanlar", even split as "Məmm Ədov Xanlar") becomes the teacher, and words or names printed twice are
     * kept once. Returns the name, the type (or null) and the teacher (or null).
     */
    fun tidyName(raw: String, teacherIn: String?): Triple<String, String?, String?> {
        var kind: String? = null
        var teacher = teacherIn
        val words = raw.split(Regex("""\s+""")).filter { it.isNotBlank() }.toMutableList()
        // Type words anywhere ("5 seminar"), single letters only at the end.
        val kept = mutableListOf<String>()
        words.forEachIndexed { i, w ->
            val k = kindLetter(w)
            val single = fold(w).trim('(', ')', '.').length == 1
            when {
                k != null && (!single || i == words.lastIndex) -> { if (kind == null) kind = k }
                w.all { it.isDigit() } -> Unit
                else -> kept += w
            }
        }
        // A person: a surname (also one the OCR split in two: "Məmm Ədov") with the capitalized name beside it.
        fun isCap(w: String) = w.firstOrNull()?.isUpperCase() == true
        val person = BooleanArray(kept.size)
        for (k in kept.indices) {
            if (person[k] || !isCap(kept[k]) || !SURNAME.matches(kept[k])) continue
            // The first half of a surname the OCR split ("Məmm" + "Ədov"): a short capitalized piece just before it.
            val head = if (k > 0 && !person[k - 1] && isCap(kept[k - 1]) && kept[k - 1].length <= 5 && SURNAME.matches(kept[k - 1] + kept[k].lowercase())) k - 1 else k
            val from: Int; val to: Int
            when {
                k + 1 < kept.size && isCap(kept[k + 1]) && !person[k + 1] -> { from = head; to = k + 1 }       // "Məmmədov Xanlar"
                head == k && k > 0 && isCap(kept[k - 1]) && !person[k - 1] && kept[k - 1].length > 5 -> { from = k; to = k } // a title word before: not the name
                head == k && k > 0 && isCap(kept[k - 1]) && !person[k - 1] -> { from = k - 1; to = k }  // "Xanlar Məmmədov"
                else -> { from = head; to = k }
            }
            if (to == from && head == k) continue // a lone capitalized word ending like a surname is not enough
            for (x in from..to) person[x] = true
            if (teacher == null) teacher = kept.subList(from, to + 1).joinToString(" ")
        }
        val out = kept.filterIndexed { x, _ -> !person[x] }.ifEmpty { kept }
        if (out === kept && person.any { it }) teacher = teacherIn
        // Words printed twice in a row ("Fizika Fizika", "Xarici dil Xarici dil") once.
        val dedup = mutableListOf<String>()
        for (w in out) if (dedup.isEmpty() || fold(dedup.last()) != fold(w)) dedup += w
        val half = dedup.size / 2
        val name = if (dedup.size >= 2 && dedup.size % 2 == 0 && dedup.subList(0, half).map(::fold) == dedup.subList(half, dedup.size).map(::fold))
            dedup.subList(0, half).joinToString(" ") else dedup.joinToString(" ")
        return Triple(name.ifBlank { raw.trim() }, kind, teacher)
    }
    private val PERSON = Regex("""^[\p{Lu}?][\p{L}?]+\s+[\p{Lu}?][\p{L}?]+$""")

    /** Lower-case, Azerbaijani letters and their ASCII spellings folded (ç/ch→c, ş/sh→s, x/kh→x), '?' removed. */
    fun fold(s: String): String = s.lowercase()
        .replace('ə', 'e').replace('ı', 'i').replace('ö', 'o').replace('ü', 'u').replace('ğ', 'g').replace('ç', 'c').replace('ş', 's')
        .replace("ch", "c").replace("sh", "s").replace("kh", "x").replace("?", "")
        .replace(Regex("""\s+"""), " ").trim()

    /** Weekday of a label (1 = Monday), tolerant to OCR and transliteration; null if it is not a weekday. */
    fun dayOf(label: String): Int? {
        val t = fold(label)
        return when {
            Regex("""^bazar ?ert""").containsMatchIn(t) || t.startsWith("monday") -> 1
            Regex("""^c?er?s?enbe ?ax""").containsMatchIn(t) || Regex("""^cersenbe ?a""").containsMatchIn(t) || t.startsWith("tuesday") -> 2
            Regex("""^c?er?s?enbe$""").containsMatchIn(t) || t.startsWith("wednesday") -> 3
            Regex("""^cume ?ax""").containsMatchIn(t) || t.startsWith("thursday") -> 4
            t == "cume" || t.startsWith("friday") -> 5
            t == "senbe" || t.startsWith("saturday") -> 6
            t == "bazar" || t.startsWith("sunday") -> 7
            else -> null
        }
    }

    private data class Col(val start: Int, val end: Int, val cx: Int)
    private data class Row(val day: Int, val cy: Int)

    fun parse(lines: List<OcrLine>): Draft {
        // Columns: one per distinct time range (the image may print each header twice, large and small).
        val headers = lines.mapNotNull { l -> TIME_RANGE.find(l.text)?.let { m -> l to m } }
        val cols = headers
            .map { (l, m) -> Col(m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt(), m.groupValues[3].toInt() * 60 + m.groupValues[4].toInt(), l.cx) }
            .groupBy { it.start to it.end }.map { (_, same) -> same.first().copy(cx = same.map { it.cx }.average().toInt()) }
            .filter { it.end > it.start }
            .sortedBy { it.cx }
        if (cols.isEmpty()) return Draft(emptyList(), 0, emptyList())
        val headerBottom = headers.maxOf { it.first.bottom }
        val colWidth = if (cols.size > 1) (cols.last().cx - cols.first().cx) / (cols.size - 1) else Int.MAX_VALUE / 4
        val firstColLeft = cols.first().cx - colWidth / 2

        val dayLines = lines.filter { it.cx < firstColLeft && it.top > headerBottom - 5 }.mapNotNull { l -> dayOf(l.text)?.let { Row(it, l.cy) } }
            .distinctBy { it.day }.sortedBy { it.cy }
        if (dayLines.isEmpty()) return Draft(emptyList(), cols.size, emptyList())
        val rowPitch = if (dayLines.size > 1) (dayLines.last().cy - dayLines.first().cy) / (dayLines.size - 1) else Int.MAX_VALUE / 4

        fun rowOf(y: Int): Row? = dayLines.minByOrNull { kotlin.math.abs(it.cy - y) }?.takeIf { kotlin.math.abs(it.cy - y) <= rowPitch / 2 + rowPitch / 10 }
        fun colOf(x: Int): Col? = cols.minByOrNull { kotlin.math.abs(it.cx - x) }?.takeIf { x >= firstColLeft && kotlin.math.abs(it.cx - x) <= colWidth / 2 + colWidth / 10 }

        val content = lines.filter { it.top > headerBottom && it.cx >= firstColLeft && TIME_RANGE.find(it.text) == null && dayOf(it.text) == null && it.text.isNotBlank() }
        val byCell = content.groupBy { l -> rowOf(l.cy)?.day to colOf(l.cx) }.filterKeys { it.first != null && it.second != null }

        val cells = byCell.map { (key, cellLines) ->
            val (day, col) = key
            val options = splitEntries(cellLines.sortedBy { it.top }).map { lessonOf(day!!, col!!, it) }.filter { it.title.isNotBlank() }
            val flags = buildSet {
                if (options.size > 1) add(Flag.MULTIPLE_OPTIONS)
                if (options.any { AzText.looksBroken(it.title) || it.teacher?.let(AzText::looksBroken) == true }) add(Flag.UNCLEAR_LETTERS)
                if (options.any { it.room == null }) add(Flag.NO_ROOM)
            }
            Cell(day!!, col!!.start, col.end, options, flags)
        }.filter { it.options.isNotEmpty() }.sortedWith(compareBy({ it.day }, { it.start }))
        return Draft(cells, cols.size, dayLines.map { it.day }.sorted())
    }

    /** Stacked entries end with their room code ("5-k408"); text after the last room starts a new entry only if it has a room. */
    private fun splitEntries(lines: List<OcrLine>): List<List<OcrLine>> {
        val out = mutableListOf<MutableList<OcrLine>>(mutableListOf())
        for (l in lines) {
            out.last().add(l)
            if (ROOM.containsMatchIn(l.text)) out.add(mutableListOf())
        }
        if (out.last().isEmpty()) out.removeAt(out.lastIndex)
        // Trailing lines without a room belong to the entry above (e.g. "seminar" printed under the room).
        if (out.size > 1 && out.last().none { ROOM.containsMatchIn(it.text) }) { val tail = out.removeAt(out.lastIndex); out.last().addAll(tail) }
        return out
    }

    private fun lessonOf(day: Int, col: Col, entry: List<OcrLine>): Lesson {
        var room: String? = null
        var teacher: String? = null
        val words = mutableListOf<String>()
        for (l in entry) {
            var t = l.text.trim()
            ROOM.find(t)?.let { m -> room = room ?: m.groupValues[1].lowercase(); t = t.replace(m.value, " ").trim() }
            if (t.isEmpty()) continue
            if (teacher == null && PERSON.matches(t) && words.isEmpty() && entry.size > 1) { teacher = t; continue }
            words += t
        }
        val (title, kind, found) = tidyName(words.joinToString(" ").replace(Regex("""\s+"""), " ").trim(), teacher)
        teacher = found
        // The Latin OCR model has no "ə" and drops ş/ı/ğ/ç/ö/ü: put them back where it is certain (see AzText).
        return Lesson(day, col.start, col.end, AzText.repair(title), kind, room, teacher?.let(AzText::repair))
    }

    // ---- Comparing a new timetable with the current one --------------------------------------------------------------

    data class Diff(
        val added: List<Lesson>, val removed: List<Lesson>,
        val timeChanged: List<Pair<Lesson, Lesson>>, val roomChanged: List<Pair<Lesson, Lesson>>, val unchanged: List<Lesson>,
    ) {
        val isEmpty get() = added.isEmpty() && removed.isEmpty() && timeChanged.isEmpty() && roomChanged.isEmpty()
    }

    private fun key(l: Lesson) = fold(l.title) + "|" + (l.kind ?: "")

    /** Same subject (title + kind) on the same day is the same lesson; it may have moved in time or room. */
    fun diff(current: List<Lesson>, next: List<Lesson>): Diff {
        val left = current.toMutableList()
        val added = mutableListOf<Lesson>(); val time = mutableListOf<Pair<Lesson, Lesson>>()
        val room = mutableListOf<Pair<Lesson, Lesson>>(); val same = mutableListOf<Lesson>()
        // Exact slot matches first, then the same subject at another time that day.
        val pending = mutableListOf<Lesson>()
        for (n in next) {
            val exact = left.firstOrNull { it.day == n.day && it.start == n.start && key(it) == key(n) }
            if (exact == null) { pending += n; continue }
            left.remove(exact)
            if ((exact.room ?: "") != (n.room ?: "")) room += exact to n else same += n
        }
        for (n in pending) {
            val moved = left.firstOrNull { it.day == n.day && key(it) == key(n) }
            if (moved == null) { added += n; continue }
            left.remove(moved); time += moved to n
        }
        return Diff(added, left, time, room, same)
    }

    // ---- Lessons <-> synced events -------------------------------------------------------------------------------------

    const val SOURCE = "timetable"

    const val WEEK_UPPER = "upper"
    const val WEEK_LOWER = "lower"
    private const val TWO_WEEKS_MS = 14 * 86_400_000L

    /** Whether the week starting [monday] is an upper ("üst") week, counted in two-week steps from [upperMonday]. */
    fun isUpperWeek(monday: java.time.LocalDate, upperMonday: java.time.LocalDate): Boolean =
        Math.floorMod(java.time.temporal.ChronoUnit.WEEKS.between(upperMonday.with(java.time.DayOfWeek.MONDAY), monday.with(java.time.DayOfWeek.MONDAY)), 2L) == 0L

    /**
     * The event for [lesson]: first occurrence on its weekday on/after [weekStartMonday] (local midnight), repeating weekly;
     * an upper- or lower-week lesson starts in its own kind of week ([upperMonday] = a Monday of an upper week) and repeats
     * every two weeks (an "interval" repeat, which planner.js and the server already understand).
     */
    fun toEvent(lesson: Lesson, weekStartMonday: java.time.LocalDate, zone: java.time.ZoneId, upperMonday: java.time.LocalDate? = null): kotlinx.serialization.json.JsonObject {
        var monday = weekStartMonday
        if (lesson.week != null && upperMonday != null && isUpperWeek(monday, upperMonday) != (lesson.week == WEEK_UPPER)) monday = monday.plusDays(7)
        val date = monday.plusDays((lesson.day - 1).toLong())
        val start = date.atStartOfDay(zone).plusMinutes(lesson.start.toLong()).toInstant().toEpochMilli()
        val end = date.atStartOfDay(zone).plusMinutes(lesson.end.toLong()).toInstant().toEpochMilli()
        val notes = listOfNotNull(lesson.kind?.let { "kind:$it" }, lesson.teacher?.let { "teacher:$it" }, lesson.week?.let { "week:$it" }).joinToString("\n")
        val repeat = if (lesson.week != null && upperMonday != null) "{\"type\":\"interval\",\"ms\":$TWO_WEEKS_MS}" else "{\"type\":\"weekly\"}"
        return jsonObjectOf("title" to lesson.title, "start_at" to start, "end_at" to end, "all_day" to 0, "location" to (lesson.room ?: ""),
            "recurrence" to repeat, "notes" to notes, "source" to SOURCE, "confirmed" to 1)
    }

    /** Two lessons that would be in class at the same time: same weekday, overlapping times, and weeks that meet. */
    fun clashes(a: Lesson, b: Lesson): Boolean =
        a.day == b.day && a.start < b.end && b.start < a.end && (a.week == null || b.week == null || a.week == b.week)

    /** A lesson as saved: its event id and when that row was first made (to tell older from newer). */
    data class Saved(val id: String, val lesson: Lesson, val createdAt: Long)

    /**
     * What a clean-up removes so no two lessons are in class at the same time: going from the newest to the oldest, a
     * lesson that clashes with one already kept is removed (so an upper and a lower lesson in the same slot both stay).
     */
    fun clashCleanup(saved: List<Saved>): List<Saved> {
        val kept = ArrayList<Lesson>()
        val removed = ArrayList<Saved>()
        for (s in saved.sortedByDescending { it.createdAt }) {
            if (kept.any { clashes(it, s.lesson) }) removed += s else kept += s.lesson
        }
        return removed.sortedWith(compareBy({ it.lesson.day }, { it.lesson.start }))
    }

    /** For each new lesson (by index), the saved lessons it clashes with (that are not the very same lesson). */
    fun clashesWithSaved(new: List<Lesson>, saved: List<Lesson>): Map<Int, List<Lesson>> = new.withIndex().mapNotNull { (i, n) ->
        saved.filter { clashes(it, n) && !sameLesson(it, n) }.takeIf { it.isNotEmpty() }?.let { i to it }
    }.toMap()

    /** The same class: day, start, title (any case) and kind of week. */
    fun sameLesson(a: Lesson, b: Lesson): Boolean = a.day == b.day && a.start == b.start && a.title.equals(b.title, ignoreCase = true) && a.week == b.week

    fun fromEvent(e: kotlinx.serialization.json.JsonObject, zone: java.time.ZoneId): Lesson? {
        if (e.str("source") != SOURCE || e.flag("deleted")) return null
        val start = java.time.Instant.ofEpochMilli(e.long("start_at") ?: return null).atZone(zone)
        val end = java.time.Instant.ofEpochMilli(e.long("end_at") ?: return null).atZone(zone)
        val notes = e.str("notes").orEmpty().lines()
        // withKind: a type left in the name by an older import ("Xarici dil S") shows as the type.
        return withKind(Lesson(start.dayOfWeek.value, start.hour * 60 + start.minute, end.hour * 60 + end.minute, e.str("title").orEmpty(),
            notes.firstOrNull { it.startsWith("kind:") }?.removePrefix("kind:"), e.str("location")?.takeIf { it.isNotBlank() },
            notes.firstOrNull { it.startsWith("teacher:") }?.removePrefix("teacher:"),
            notes.firstOrNull { it.startsWith("week:") }?.removePrefix("week:")?.takeIf { it == WEEK_UPPER || it == WEEK_LOWER }))
    }
}
