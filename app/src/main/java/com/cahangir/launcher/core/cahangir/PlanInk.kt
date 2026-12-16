package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * The pen layer over a day's timeline: lines and short notes the user draws to think a day through ("from here to
 * here is study", "leave by 18:30"). Temporary and private: kept on this phone per day, never synced, never read by
 * the planner.
 *
 * Every point is anchored to the timeline, not to the screen: x is a fraction (0..1) of the lanes' width and y is the
 * minute of the day. So a line drawn at 14:00 stays at 14:00 at any zoom, and grows and shrinks with the hours.
 */
object PlanInk {
    /** Pen: a plain line. Marker: wide and see-through, for marking a span of time. */
    enum class Tool { PEN, MARKER }

    @Serializable
    data class Point(val x: Float, val minute: Float)

    @Serializable
    data class Stroke(val tool: Tool = Tool.PEN, val color: Long, val points: List<Point>)

    @Serializable
    data class Note(val id: String, val x: Float, val minute: Float, val text: String, val color: Long)

    @Serializable
    data class Day(val strokes: List<Stroke> = emptyList(), val notes: List<Note> = emptyList()) {
        val isEmpty: Boolean get() = strokes.isEmpty() && notes.isEmpty()
    }

    /** The colours on the toolbar (ARGB), first = default. Picked to read on the dark glass and to differ from each other. */
    val COLORS: List<Long> = listOf(0xFF5EEAD4, 0xFFFBBF24, 0xFFF87171, 0xFF93C5FD, 0xFFF5F5F4)

    const val MAX_POINTS = 600
    const val MAX_STROKES = 400
    const val MAX_NOTES = 60
    const val MAX_NOTE_LENGTH = 120
    const val MINUTES_PER_DAY = 24 * 60f

    /** Zoom: dp per hour on the timeline. */
    const val MIN_HOUR_DP = 40f
    const val MAX_HOUR_DP = 200f
    const val DEFAULT_HOUR_DP = 64f

    fun clampHour(dp: Float): Float = dp.coerceIn(MIN_HOUR_DP, MAX_HOUR_DP)

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = false }

    fun encode(day: Day): String = json.encodeToString(Day.serializer(), day)

    /** Unreadable text gives an empty day (the layer is a scratchpad, never worth failing for). */
    fun decode(text: String?): Day = if (text.isNullOrBlank()) Day() else
        try { sanitize(json.decodeFromString(Day.serializer(), text)) } catch (_: Exception) { Day() }

    /** Clamps every point into the day and drops what is too small or too much. */
    fun sanitize(day: Day): Day = Day(
        strokes = day.strokes.mapNotNull { s -> s.copy(points = s.points.map(::clampPoint).take(MAX_POINTS)).takeIf { it.points.isNotEmpty() } }.takeLast(MAX_STROKES),
        notes = day.notes.filter { it.text.isNotBlank() }.map { it.copy(x = it.x.coerceIn(0f, 1f), minute = it.minute.coerceIn(0f, MINUTES_PER_DAY), text = it.text.take(MAX_NOTE_LENGTH)) }.takeLast(MAX_NOTES),
    )

    fun clampPoint(p: Point) = Point(p.x.coerceIn(0f, 1f), p.minute.coerceIn(0f, MINUTES_PER_DAY))

    /**
     * Thins a freshly drawn line: keeps a point only when it is at least [minPx] (on screen) from the last kept one,
     * and always keeps the last point. [widthPx] and [hourPx] turn the model back into screen distance.
     */
    fun thin(points: List<Point>, widthPx: Float, hourPx: Float, minPx: Float = 2.5f): List<Point> {
        if (points.size <= 2) return points
        val out = ArrayList<Point>(points.size)
        out += points.first()
        for (i in 1 until points.size - 1) if (distancePx(out.last(), points[i], widthPx, hourPx) >= minPx) out += points[i]
        out += points.last()
        return out.take(MAX_POINTS)
    }

    fun distancePx(a: Point, b: Point, widthPx: Float, hourPx: Float): Float =
        hypot((a.x - b.x) * widthPx, (a.minute - b.minute) / 60f * hourPx)

    /** Does the eraser at [at] (radius [radiusPx] on screen) touch [stroke]? Checks each segment, not only the points. */
    fun hits(stroke: Stroke, at: Point, widthPx: Float, hourPx: Float, radiusPx: Float): Boolean {
        val pts = stroke.points
        if (pts.size == 1) return distancePx(pts[0], at, widthPx, hourPx) <= radiusPx
        val px = at.x * widthPx; val py = at.minute / 60f * hourPx
        for (i in 0 until pts.size - 1) {
            val ax = pts[i].x * widthPx; val ay = pts[i].minute / 60f * hourPx
            val bx = pts[i + 1].x * widthPx; val by = pts[i + 1].minute / 60f * hourPx
            if (segmentDistance(px, py, ax, ay, bx, by) <= radiusPx) return true
        }
        return false
    }

    private fun segmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** The day without every stroke the eraser at [at] touches. */
    fun erase(day: Day, at: Point, widthPx: Float, hourPx: Float, radiusPx: Float): Day {
        val kept = day.strokes.filterNot { hits(it, at, widthPx, hourPx, radiusPx) }
        return if (kept.size == day.strokes.size) day else day.copy(strokes = kept)
    }

    fun addStroke(day: Day, stroke: Stroke): Day =
        if (stroke.points.isEmpty()) day else day.copy(strokes = (day.strokes + stroke.copy(points = stroke.points.map(::clampPoint))).takeLast(MAX_STROKES))

    /** Adds or replaces (same id) a note; blank text removes it. */
    fun putNote(day: Day, note: Note): Day {
        val others = day.notes.filter { it.id != note.id }
        val text = note.text.trim().take(MAX_NOTE_LENGTH)
        return day.copy(notes = if (text.isEmpty()) others else (others + note.copy(text = text, x = note.x.coerceIn(0f, 1f),
            minute = note.minute.coerceIn(0f, MINUTES_PER_DAY))).takeLast(MAX_NOTES))
    }

    fun removeNote(day: Day, id: String): Day = day.copy(notes = day.notes.filter { it.id != id })

    /** The earliest minute anything is drawn at (so the timeline can open there), or null. */
    fun firstMinute(day: Day): Float? = (day.strokes.flatMap { s -> s.points.map { it.minute } } + day.notes.map { it.minute }).minOrNull()

    /**
     * A pinch: the new hour height, and how far to scroll so that the content under the fingers stays under them.
     * [focusY] is the fingers' distance (px) from the top of the hours; returns (newHourDp, scrollByPx).
     */
    fun zoomAround(hourDp: Float, factor: Float, focusY: Float): Pair<Float, Float> {
        val next = clampHour(hourDp * factor)
        val ratio = next / hourDp
        return next to (if (abs(ratio - 1f) < 1e-4f) 0f else focusY * (ratio - 1f))
    }

    /** Undo history: newest last, bounded. */
    fun push(history: List<Day>, day: Day, limit: Int = 40): List<Day> = (history + day).takeLast(max(1, limit))
}
