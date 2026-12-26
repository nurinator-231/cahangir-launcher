package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The calendar item a note is written on, as it stood when the note was written: its name, day and time are kept with
 * the note, so a note still makes sense after the item was moved or deleted. [kind]: event, lesson, block, deadline,
 * reminder, birthday or holiday. One week of a weekly lesson is its own target.
 */
data class NoteTarget(val entity: String, val id: String, val title: String, val start: Long, val end: Long, val allDay: Boolean, val kind: String) {
    val key: String get() = "$entity:$id:$start"
}

/** What the user thinks of one item in the calendar ("səhv vaxtdadır"), kept for planning the next week. */
data class CalendarNote(val id: String, val target: NoteTarget, val text: String) {
    val key: String get() = target.key
}

/**
 * Notes on calendar items (asked 2026-12-26). Pure and unit-tested: rows of the synced entity [ENTITY] in and out, and
 * the text that is copied into the chat that writes the next week's timetable. The text is Azerbaijani like that list.
 */
object CalendarNotes {
    const val ENTITY = "calendar_notes"
    const val MAX_TEXT = 500

    /** One tap instead of typing; several can be picked. They go into the note as written. */
    val QUICK = listOf("Səhv vaxtdadır", "Uyğun deyil", "Çox uzundur", "Çox qısadır", "Lazım deyil")

    /** Which synced rows an agenda item of [type] (planner.js dayAgenda, birthdays and holidays) belongs to. */
    fun entityOf(type: String?): String? = when (type) {
        "event" -> "events"
        "block" -> "plan_blocks"
        "deadline" -> "tasks"
        "reminder" -> "reminders"
        "birthday" -> "birthdays"
        "holiday" -> "holidays"
        else -> null
    }

    /** The target of an agenda item, or null for something that can't carry a note. */
    fun targetOf(item: JsonObject): NoteTarget? {
        val type = item.str("type")
        val entity = entityOf(type) ?: return null
        val id = item.str("id") ?: return null
        val start = item.long("start") ?: return null
        return NoteTarget(entity, id, item.str("title").orEmpty(), start, item.long("end") ?: start, item.flag("all_day"), type.orEmpty())
    }

    fun row(target: NoteTarget, text: String): JsonObject = jsonObjectOf("item_entity" to target.entity, "item_id" to target.id,
        "title" to target.title.take(500), "start_at" to target.start, "end_at" to target.end, "all_day" to if (target.allDay) 1 else 0,
        "kind" to target.kind, "note" to clean(text))

    fun of(row: JsonObject): CalendarNote? {
        val text = row.str("note")?.takeIf { it.isNotBlank() } ?: return null
        val start = row.long("start_at") ?: return null
        return CalendarNote(row.str("id") ?: return null, NoteTarget(row.str("item_entity") ?: return null, row.str("item_id") ?: return null,
            row.str("title").orEmpty(), start, row.long("end_at") ?: start, row.flag("all_day"), row.str("kind").orEmpty()), text)
    }

    /** One line, so a note never breaks the list it is copied in. */
    fun clean(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT)

    /** Adds [quick] to what is written, or takes it out again. */
    fun toggle(text: String, quick: String): String {
        val parts = text.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        return (if (has(text, quick)) parts.filterNot { it.equals(quick, ignoreCase = true) } else parts + quick).joinToString("; ")
    }

    fun has(text: String, quick: String): Boolean = text.split(';').any { it.trim().equals(quick, ignoreCase = true) }

    /**
     * The notes as text, by day and time, e.g.
     * ```
     * Cahangir təqvimi üçün qeydlər (2). Növbəti həftənin cədvəlini bunlara görə qur.
     *
     * 2026-12-28 09:00-10:20 | Fizika | dərs | Səhv vaxtdadır; səhər çox tezdir
     * 2026-12-29 | Hesabat | tapşırıq | Lazım deyil
     * ```
     */
    fun export(notes: List<CalendarNote>, zone: ZoneId): String {
        if (notes.isEmpty()) return ""
        val lines = notes.sortedBy { it.target.start }.map { n ->
            val t = n.target
            listOf(whenText(t, zone), t.title.replace('|', '/').ifBlank { "…" }, kindText(t.kind), n.text.replace('|', '/')).filter { it.isNotEmpty() }.joinToString(" | ")
        }
        return "Cahangir təqvimi üçün qeydlər (${notes.size}). Növbəti həftənin cədvəlini bunlara görə qur.\n\n" + lines.joinToString("\n")
    }

    private fun whenText(t: NoteTarget, zone: ZoneId): String {
        val s = Instant.ofEpochMilli(t.start).atZone(zone)
        fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { "%02d:%02d".format(java.util.Locale.ROOT, it.hour, it.minute) }
        val day: LocalDate = s.toLocalDate()
        return when {
            t.allDay -> "$day"
            t.end > t.start -> "$day ${hm(t.start)}-${hm(t.end)}"
            else -> "$day ${hm(t.start)}"
        }
    }

    private fun kindText(kind: String): String = when (kind) {
        "lesson" -> "dərs"
        "event" -> "görüş"
        "block" -> "oxu vaxtı"
        "deadline" -> "tapşırıq"
        "reminder" -> "xatırlatma"
        "birthday" -> "ad günü"
        "holiday" -> "bayram"
        else -> ""
    }
}
