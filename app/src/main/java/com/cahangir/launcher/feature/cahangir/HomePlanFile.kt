package com.cahangir.launcher.feature.cahangir

import com.cahangir.launcher.core.cahangir.CahangirJson
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.Timetable
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import com.cahangir.launcher.data.cahangir.LessonAt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate

/**
 * Today and tomorrow as home last showed them, kept as a small file on this phone: after Android has ended the launcher
 * the dial stands there complete in the first frame, and the plan is counted anew only afterwards. Pure, unit-tested.
 */
internal object HomePlanFile {
    class Saved(val today: DayRibbon?, val tomorrow: DayRibbon?, val lessons: List<LessonAt>?)

    fun write(today: DayRibbon?, tomorrow: DayRibbon?, lessons: List<LessonAt>?): String =
        CahangirJson.encodeToString(JsonObject.serializer(), jsonObjectOf(
            "v" to 1, "today" to today?.let(::day), "tomorrow" to tomorrow?.let(::day),
            "lessons" to lessons?.let { l -> JsonArray(l.map { jsonObjectOf("a" to it.start, "b" to it.end, "day" to it.lesson.day, "s" to it.lesson.start, "e" to it.lesson.end, "t" to it.lesson.title, "k" to it.lesson.kind, "r" to it.lesson.room, "p" to it.lesson.teacher, "w" to it.lesson.week) }) },
        ))

    /** A day that has passed is left out; yesterday's tomorrow is today. */
    fun read(text: String, now: LocalDate): Saved {
        val o = runCatching { CahangirJson.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return Saved(null, null, null)
        val days = listOfNotNull(day(o["today"]), day(o["tomorrow"]))
        val lessons = (o["lessons"] as? JsonArray)?.mapNotNull { e ->
            val l = e as? JsonObject ?: return@mapNotNull null
            LessonAt(l.n("a") ?: return@mapNotNull null, l.n("b") ?: return@mapNotNull null,
                Timetable.Lesson(l.i("day"), l.i("s"), l.i("e"), l.t("t").orEmpty(), l.t("k"), l.t("r"), l.t("p"), l.t("w")))
        }
        return Saved(days.firstOrNull { it.date == now }, days.firstOrNull { it.date == now.plusDays(1) }, lessons)
    }

    private fun day(d: DayRibbon) = jsonObjectOf(
        "d" to d.date.toString(), "a" to d.wakeMin, "b" to d.sleepMin, "f" to d.freeMinutes, "server" to d.fromServer,
        "i" to JsonArray(d.info.map(::JsonPrimitive)),
        "s" to JsonArray(d.spans.map { jsonObjectOf("a" to it.startMin, "b" to it.endMin, "k" to it.kind, "t" to it.title) }),
    )

    private fun day(e: Any?): DayRibbon? = runCatching {
        val o = e as? JsonObject ?: return null
        DayRibbon(LocalDate.parse(o.t("d")), o.i("a"), o.i("b"),
            (o["s"] as JsonArray).map { s -> (s as JsonObject).let { DayRibbon.Span(it.i("a"), it.i("b"), it.t("k").orEmpty(), it.t("t").orEmpty()) } },
            (o["i"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }, o.i("f"), (o["server"] as? JsonPrimitive)?.contentOrNull == "true")
    }.getOrNull()

    private fun JsonObject.t(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.i(k: String) = (this[k] as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonObject.n(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
}
