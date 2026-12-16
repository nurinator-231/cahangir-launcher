package com.cahangir.launcher.core.notify

import com.cahangir.launcher.core.config.BadgeStyle
import com.cahangir.launcher.core.config.NotificationsConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId

/**
 * What the notification listener decides, without Android (unit-tested): which notifications are held for a
 * batch, when the next batch goes out, how a batch is summed up, and what a badge says.
 */
object NotificationRules {

    /** A notification held for the next batch. Kept on the phone only, until it is delivered. */
    @Serializable
    data class Held(val pkg: String, val title: String, val text: String, val postedAt: Long, val key: String = "")

    /** One app's share of a batch: [count] held, newest first in [latest]. */
    data class AppBatch(val pkg: String, val count: Int, val latest: List<Held>)

    const val MAX_HELD = 200
    const val LATEST_PER_APP = 5
    private const val MAX_TEXT = 300

    /** Android categories that must never wait: calls, alarms, timers, navigation, media, progress, system. */
    val NEVER_HOLD = setOf("call", "alarm", "reminder", "navigation", "transport", "progress", "service", "sys", "stopwatch", "err", "status", "location_sharing")

    /**
     * Whether a newly posted notification is held for the batch: batching on, the app chosen, not this launcher, not
     * ongoing or a foreground service, and not a category that must never wait.
     */
    fun shouldHold(cfg: NotificationsConfig, pkg: String, ownPkg: String, category: String?, ongoing: Boolean, foregroundService: Boolean): Boolean =
        cfg.batching && pkg != ownPkg && pkg in cfg.batchedApps && !ongoing && !foregroundService && category !in NEVER_HOLD

    /** The first delivery time after [now] (today or tomorrow), as epoch millis. */
    fun nextDelivery(times: List<Int>, now: Long, zone: ZoneId): Long {
        val clean = times.ifEmpty { listOf(18 * 60) }.sorted()
        val t = Instant.ofEpochMilli(now).atZone(zone)
        val today = t.toLocalDate()
        val nowMin = t.hour * 60 + t.minute
        val next = clean.firstOrNull { it > nowMin }
        val day = if (next != null) today else today.plusDays(1)
        val min = next ?: clean.first()
        return day.atTime(min / 60, min % 60).atZone(zone).toInstant().toEpochMilli()
    }

    /** Adds [h] to the held list: one entry per notification key (an update replaces it), capped to the newest. */
    fun add(held: List<Held>, h: Held): List<Held> {
        val clean = h.copy(title = h.title.take(MAX_TEXT), text = h.text.take(MAX_TEXT))
        val rest = if (clean.key.isBlank()) held else held.filterNot { it.key == clean.key && it.pkg == clean.pkg }
        return (rest + clean).sortedBy { it.postedAt }.takeLast(MAX_HELD)
    }

    /** The batch by app: most held first, each app's newest first. */
    fun group(held: List<Held>): List<AppBatch> = held.groupBy { it.pkg }
        .map { (pkg, list) -> AppBatch(pkg, list.size, list.sortedByDescending { it.postedAt }.take(LATEST_PER_APP)) }
        .sortedWith(compareByDescending<AppBatch> { it.count }.thenByDescending { it.latest.first().postedAt })

    /** What a badge shows: nothing for a dot (or no notifications), else the count, "99+" past 99. */
    fun badgeText(count: Int, style: BadgeStyle): String? = when {
        count <= 0 -> null
        style == BadgeStyle.DOT -> ""
        count > 99 -> "99+"
        else -> count.toString()
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(held: List<Held>): String = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Held.serializer()), held)

    fun decode(raw: String?): List<Held> =
        raw?.let { runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Held.serializer()), it) }.getOrNull() }.orEmpty()
}
