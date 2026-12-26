package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.ZoneId

/**
 * "When its time comes, wake me": alerts for calendar items that are not reminders — fixed events (lessons, meetings),
 * planned study sessions and tasks whose deadline has a time. Pure and unit-tested; the Android side is
 * `data/cahangir/ItemAlarms`.
 *
 * Like the reminders' ringing style, these alerts are a choice of THIS phone (kept locally, not synced): a default per
 * kind ([Kind]) and, per item, an override set in the item editor. Nothing is written to the synced data, so the server
 * and the other devices are not affected.
 *
 * An alert's key is "alert:<entity>:<id>:<occurrence start>", so every week of a weekly lesson is its own alert and
 * moving an item makes a new key (it rings again at the new time).
 */
object ItemAlerts {
    const val PREFIX = "alert:"

    /**
     * What kind of moment it is; each kind has its own sound and time (Alarms page). REMIND: a task's own "remind me at"
     * moment. LESSON: a timetable lesson. WAKE, SLEEP, MEAL and GO (somewhere to be) are read from the title and place
     * ([AlertKinds]). REMINDER: a reminder (its own time; only the sound is a setting).
     */
    enum class Kind(val key: String) {
        EVENT("event"), SESSION("session"), DEADLINE("deadline"), REMIND("remind"), LESSON("lesson"),
        WAKE("wake"), SLEEP("sleep"), MEAL("meal"), GO("go"), REMINDER("reminder");
        /** Whether "N minutes before" makes sense: the others have an exact moment of their own. */
        val timed: Boolean get() = this != WAKE && this != SLEEP && this != REMIND && this != REMINDER
    }

    /** [offsetMinutes] before the start (0 = at the start); null = no alert. [style]: how; DEFAULT = as its kind. */
    data class Rule(val offsetMinutes: Int?, val style: ReminderStyle = ReminderStyle.DEFAULT, /** Focus runs while the item lasts ([FocusMarks]). */ val focus: Boolean = false) {
        val on: Boolean get() = offsetMinutes != null
        /** Told as its kind; the rule is only there for [focus]. */
        val asKind: Boolean get() = offsetMinutes == AS_KIND
        fun encode(): String = (offsetMinutes?.let { "$it|${style.name}" } ?: "off") + if (focus) (if (on) "|" else "||") + FOCUS else ""

        /** The same choice with [on] for Focus; null when nothing of its own is left. */
        fun withFocus(on: Boolean): Rule? = copy(focus = on).takeIf { on || !asKind }

        companion object {
            val OFF = Rule(null)
            fun decode(s: String?): Rule? {
                if (s.isNullOrBlank()) return null
                val parts = s.split('|')
                val focus = parts.getOrNull(2) == FOCUS
                if (parts[0] == "off") return OFF.copy(focus = focus)
                val offset = parts[0].toIntOrNull()?.takeIf { it in 0..24 * 60 || it == AS_KIND && focus } ?: return null
                val style = parts.getOrNull(1)?.let { n -> ReminderStyle.entries.firstOrNull { it.name == n } } ?: ReminderStyle.DEFAULT
                return Rule(offset, style, focus)
            }

            private const val AS_KIND = -1
            private const val FOCUS = "focus"
            /** Focus while it lasts, told as its kind. */
            val FOCUS_ONLY = Rule(AS_KIND, focus = true)
        }
    }

    /** What the editor offers: at the start, or this many minutes before. */
    val OFFSETS = listOf(0, 5, 10, 15, 30, 60)

    /**
     * Out of the box (the user's rule, 2026-12-26): an alarm rings only to wake up and to go to bed; everything else is
     * said once and its notification stays; meals and breaks make no sound. Somewhere to be is said ahead of time.
     */
    val DEFAULTS: Map<Kind, Rule> = mapOf(
        Kind.WAKE to Rule(0, ReminderStyle.ALARM), Kind.SLEEP to Rule(0, ReminderStyle.ALARM),
        Kind.LESSON to Rule(0, ReminderStyle.VOICE), Kind.GO to Rule(30, ReminderStyle.VOICE), Kind.EVENT to Rule(10, ReminderStyle.VOICE),
        Kind.SESSION to Rule(0, ReminderStyle.VOICE), Kind.DEADLINE to Rule(0, ReminderStyle.VOICE), Kind.REMIND to Rule(0, ReminderStyle.VOICE),
        Kind.REMINDER to Rule(0, ReminderStyle.VOICE), Kind.MEAL to Rule(0, ReminderStyle.NOTIFICATION))

    /** A deadline given only as a day ("by Friday") rings that morning at this minute of the day, unless changed. */
    const val DAY_ONLY_DEFAULT_MINUTE = 9 * 60

    /** The entity of a task's "remind me at" alert, so its override and key never mix with the deadline's. */
    const val REMIND_ENTITY = "task_remind"

    /** An alert stays "due" this long after its item started; later it is skipped (the phone was off, say). */
    const val LATE_LIMIT_MS = 15 * 60_000L

    /** Older than this when it fires → shown as a missed notification, never rung. */
    const val MISSED_AFTER_MS = 10 * 60_000L

    data class Occurrence(val kind: Kind, val entity: String, val id: String, val title: String, val start: Long, val place: String = "",
                          /** A deadline with no hour: [start] is only the minute the day's tasks are said. */ val dayOnly: Boolean = false) {
        val target: String get() = target(entity, id)
    }

    data class Alert(val key: String, val occurrence: Occurrence, val trigger: Long, val rule: Rule)

    fun target(entity: String, id: String) = "$entity:$id"

    fun key(o: Occurrence) = PREFIX + o.entity + ":" + o.id + ":" + o.start

    fun isAlertKey(id: String) = id.startsWith(PREFIX)

    /**
     * Timed items starting in [from, to): events (weekly ones expanded, with their exceptions, like planner.js), open
     * study sessions, open tasks' deadlines and open tasks' own "remind me at" moments ([remindAt]: task id → ms).
     * A day-only deadline (stored as 23:59) has no moment of its own: it rings that day at [dayOnlyMinute] (null = not at all).
     */
    fun occurrences(events: List<JsonObject>, blocks: List<JsonObject>, tasks: List<JsonObject>, from: Long, to: Long, zone: ZoneId,
                    dayOnlyMinute: Int? = DAY_ONLY_DEFAULT_MINUTE, remindAt: Map<String, Long> = emptyMap()): List<Occurrence> {
        val out = mutableListOf<Occurrence>()
        val taskTitles = tasks.associate { (it.str("id") ?: "") to (it.str("title") ?: "") }
        for (e in events) {
            if (e.flag("deleted") || e.flag("all_day")) continue
            val id = e.str("id") ?: continue
            val title = e.str("title").orEmpty()
            val place = e.str("location").orEmpty()
            val kind = AlertKinds.of(if (e.str("source") == Timetable.SOURCE) Kind.LESSON else Kind.EVENT, title, place)
            eventStarts(e, from, to, zone).forEach { out += Occurrence(kind, "events", id, title, it, place) }
        }
        for (b in blocks) {
            if (b.flag("deleted") || b.str("status") == "done" || b.str("status") == "skipped") continue
            val id = b.str("id") ?: continue
            val start = b.long("start_at") ?: continue
            val title = taskTitles[b.str("task_id")].orEmpty().ifBlank { b.str("title").orEmpty() }
            if (start in from until to) out += Occurrence(AlertKinds.of(Kind.SESSION, title), "plan_blocks", id, title, start)
        }
        for (t in tasks) {
            if (t.flag("deleted") || t.str("status") == "done") continue
            val id = t.str("id") ?: continue
            val title = t.str("title").orEmpty()
            remindAt[id]?.let { at -> if (at in from until to) out += Occurrence(AlertKinds.of(Kind.REMIND, title), REMIND_ENTITY, id, title, at) }
            val deadline = t.long("deadline") ?: continue
            val dayOnly = PlanCalendar.isDayOnly(deadline, java.util.TimeZone.getTimeZone(zone))
            val moment = if (!dayOnly) deadline
                else dayOnlyMinute?.let { dayOnlyMoment(deadline, it, zone) } ?: continue
            // "By Friday" is never a time to wake up or to leave: a day-only deadline stays a deadline.
            val kind = if (dayOnly) Kind.DEADLINE else AlertKinds.of(Kind.DEADLINE, title)
            if (moment in from until to) out += Occurrence(kind, "tasks", id, title, moment, dayOnly = dayOnly)
        }
        return out.sortedBy { it.start }
    }

    /** The day of a day-only deadline at [minute] (local), e.g. Friday 09:00. */
    fun dayOnlyMoment(deadline: Long, minute: Int, zone: ZoneId): Long =
        java.time.Instant.ofEpochMilli(deadline).atZone(zone).toLocalDate().atStartOfDay(zone)
            .plusMinutes(minute.coerceIn(0, 24 * 60 - 1).toLong()).toInstant().toEpochMilli()

    /** Start times of [e] in [from, to): a single event, or every valid week of a repeating one (cancelled skipped, moved moved). */
    fun eventStarts(e: JsonObject, from: Long, to: Long, zone: ZoneId): List<Long> {
        val start = e.long("start_at") ?: return emptyList()
        val rec = recurrence(e) ?: return if (start in from until to) listOf(start) else emptyList()
        val exc = exceptions(e)
        val cancelled = exc.cancelled
        val moved = exc.moved.associateBy { it.from }
        val validFrom = e.long("valid_from"); val validUntil = e.long("valid_until")
        val out = mutableListOf<Long>()
        var s = start
        // Moved occurrences can land before their original date: start the walk a week early.
        val walkFrom = from - 8 * 86_400_000L
        if (s < walkFrom) ReminderRules.nextDue(s, rec, walkFrom - 1, zone)?.let { s = it }
        var guard = 0
        while (s < to + 8 * 86_400_000L && guard++ < 1000) {
            val valid = (validFrom == null || s >= validFrom) && (validUntil == null || s <= validUntil)
            if (valid && s !in cancelled) {
                val at = moved[s]?.start ?: s
                if (at in from until to) out += at
            }
            val next = ReminderRules.nextDue(s, rec, s, zone) ?: break
            if (next <= s) break
            s = next
        }
        return out.sorted()
    }

    fun recurrence(e: JsonObject): JsonObject? = when (val v = e["recurrence"]) {
        is JsonObject -> v
        is JsonPrimitive -> v.contentOrNull?.takeIf { v.isString && it.isNotBlank() }?.let {
            try { CahangirJson.parseToJsonElement(it) as? JsonObject } catch (_: Exception) { null }
        }
        else -> null
    }?.takeIf { it.str("type") != null }

    data class Moved(val from: Long, val start: Long, val end: Long)
    data class Exceptions(val cancelled: Set<Long> = emptySet(), val moved: List<Moved> = emptyList()) {
        fun toJson(): String = CahangirJson.encodeToString(JsonObject.serializer(), JsonObject(mapOf(
            "cancelled" to JsonArray(cancelled.sorted().map { JsonPrimitive(it) }),
            "moved" to JsonArray(moved.sortedBy { it.from }.map { jsonObjectOf("from" to it.from, "start" to it.start, "end" to it.end) }),
        )))
    }

    fun exceptions(e: JsonObject): Exceptions {
        val o = when (val v = e["exceptions"]) {
            is JsonObject -> v
            is JsonPrimitive -> v.contentOrNull?.takeIf { it.isNotBlank() }?.let { try { CahangirJson.parseToJsonElement(it) as? JsonObject } catch (_: Exception) { null } }
            else -> null
        } ?: return Exceptions()
        val cancelled = (o["cancelled"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong() }?.toSet().orEmpty()
        val moved = (o["moved"] as? JsonArray)?.mapNotNull { m ->
            val mo = m as? JsonObject ?: return@mapNotNull null
            Moved(mo.long("from") ?: return@mapNotNull null, mo.long("start") ?: return@mapNotNull null, mo.long("end") ?: return@mapNotNull null)
        }.orEmpty()
        return Exceptions(cancelled, moved)
    }

    /**
     * One occurrence of a weekly event moved to [newStart, newEnd). [scheduled] is the occurrence's ORIGINAL start (as
     * the series makes it); moving an already-moved occurrence replaces its entry; moving it back home removes it.
     */
    fun withMoved(exc: Exceptions, scheduled: Long, newStart: Long, newEnd: Long): Exceptions =
        exc.copy(cancelled = exc.cancelled - scheduled, moved = exc.moved.filter { it.from != scheduled } + Moved(scheduled, newStart, newEnd))

    fun withCancelled(exc: Exceptions, scheduled: Long): Exceptions = exc.copy(cancelled = exc.cancelled + scheduled, moved = exc.moved.filter { it.from != scheduled })

    /** The series' own start for an occurrence shown at [shownStart] (undoes a move). */
    fun scheduledStart(exc: Exceptions, shownStart: Long): Long = exc.moved.firstOrNull { it.start == shownStart }?.from ?: shownStart

    /**
     * The rule of [o]: the item's own choice, else its kind's; a choice that left the sound "as its kind" gets the kind's
     * sound. A task's "remind me at" follows the sound chosen for the task (never its "off" or its minutes before).
     */
    fun ruleOf(o: Occurrence, overrides: Map<String, Rule>, defaults: Map<Kind, Rule>): Rule {
        val kind = defaults[o.kind] ?: DEFAULTS.getValue(o.kind)
        val own = overrides[o.target]
            ?: if (o.entity == REMIND_ENTITY) overrides[target("tasks", o.id)]?.takeIf { it.on }?.copy(offsetMinutes = 0) else null
        return withKindStyle(own ?: kind, kind, o.kind)
    }

    /** [rule] with its sound filled in: DEFAULT means the kind's own ([kindRule]). */
    fun withKindStyle(rule: Rule, kindRule: Rule, kind: Kind): Rule = when {
        rule.asKind -> withKindStyle(kindRule, kindRule, kind).copy(focus = rule.focus)
        rule.style != ReminderStyle.DEFAULT -> rule
        kindRule.style != ReminderStyle.DEFAULT -> rule.copy(style = kindRule.style)
        else -> rule.copy(style = DEFAULTS.getValue(kind).style)
    }

    /** Each occurrence with its rule ([ruleOf]). Items whose rule is off drop out. */
    fun alerts(occurrences: List<Occurrence>, overrides: Map<String, Rule>, defaults: Map<Kind, Rule>): List<Alert> = occurrences.mapNotNull { o ->
        val rule = ruleOf(o, overrides, defaults)
        val offset = rule.offsetMinutes ?: return@mapNotNull null
        Alert(key(o), o, o.start - offset * 60_000L, rule)
    }

    /**
     * The item's own rule for what a pasted line asks ([sound], minutes [before]; null = not said), or null when that is
     * what its kind does anyway: then the item keeps following its kind.
     */
    fun ruleFor(sound: ReminderStyle?, before: Int?, kindRule: Rule, kind: Kind): Rule? {
        val asKind = withKindStyle(kindRule, kindRule, kind)
        val wish = Rule((before ?: asKind.offsetMinutes ?: 0).coerceIn(0, 24 * 60), sound ?: ReminderStyle.DEFAULT)
        return wish.takeIf { !asKind.on || wish.offsetMinutes != asKind.offsetMinutes || (sound != null && sound != asKind.style) }
    }

    /** Said once by Cahangir (its notification stays), not rung. */
    fun isSpoken(a: Alert): Boolean = a.rule.style == ReminderStyle.VOICE

    /** Whole minutes from [now] to the item's start, never negative: what "N minutes" says when the alert came late. */
    fun minutesLeft(a: Alert, now: Long): Int = ((a.occurrence.start - now + 30_000L) / 60_000L).toInt().coerceAtLeast(0)

    /** Alerts to fire now: their time has come, they have not fired yet, and their item has not long started. */
    fun due(alerts: List<Alert>, fired: Set<String>, now: Long): List<Alert> =
        alerts.filter { it.trigger <= now && it.key !in fired && now < it.occurrence.start + LATE_LIMIT_MS }

    /** The next moment anything needs to happen (an alert or a snoozed alert), or null. */
    fun nextTrigger(alerts: List<Alert>, fired: Set<String>, snoozed: Collection<Long>, now: Long): Long? =
        (alerts.asSequence().filter { it.key !in fired && now < it.occurrence.start + LATE_LIMIT_MS }.map { maxOf(it.trigger, now) } + snoozed.asSequence())
            .minOrNull()

    fun missed(a: Alert, now: Long): Boolean = now - a.trigger > MISSED_AFTER_MS
}
