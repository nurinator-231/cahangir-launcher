package com.cahangir.asistan.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Moments as they are said: "00:00-da", "saat 3:55-də", "sabah səhər 9-da", "yarım saatdan sonra", "31 dekabrda axşam 8-də". */
object When {
    /** [at] and the words it was said with; [other] is the same hour in the other half of the day, when that was left open. */
    data class Found(val at: LocalDateTime, val used: Set<Int>, val other: LocalDateTime? = null)

    private val MONTHS = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr")
    private val DAYS = listOf("bazar ertesi", "cersenbe axsami", "cersenbe", "cume axsami", "cume", "senbe", "bazar")
    private val CLOCK = Regex("(\\d{1,2})[:.](\\d{2})(da|de|a|e|ya|ye|ucun)?")
    private val HOUR = Regex("(\\d{1,2})(da|de)")
    private val MORNING = setOf("seher", "seherki", "sehere", "tezden", "obasdan")
    private val NIGHT = setOf("gece", "geceyarisi")
    private val LATE = setOf("axsam", "axsama", "gunorta", "gunortadan", "gunduz")

    private fun number(w: String): Int? = w.takeWhile(Char::isDigit).toIntOrNull() ?: Az.numbers(listOf(w)).singleOrNull()

    /** [w] are folded words. Null when no moment was said. */
    fun find(w: List<String>, now: LocalDateTime): Found? {
        span(w, now)?.let { return it }
        val used = sortedSetOf<Int>()
        var time: LocalTime? = null
        var open = false // the half of the day was not said
        for (i in w.indices) {
            // "altı yarımda", "8 yarımda"
            if (i > 0 && (w[i] == "yarimda" || (w[i] == "yarim" && w.getOrNull(i - 2) == "saat"))) { val n = number(w[i - 1]); if (n != null && n in 0..23) { time = LocalTime.of(n, 30); used += i; used += i - 1; open = n in 1..12; break } }
            val m = CLOCK.matchEntire(w[i])
            if (m != null && m.groupValues[1].toInt() < 24 && m.groupValues[2].toInt() < 60) {
                time = LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()); used += i; open = m.groupValues[1].length == 1 || m.groupValues[1].toInt() in 10..12; break
            }
            // "0000da", "1930da": a recognizer that lost the colon.
            val four = Regex("(\\d{2})(\\d{2})(da|de)").matchEntire(w[i])
            if (four != null && four.groupValues[1].toInt() < 24 && four.groupValues[2].toInt() < 60) { time = LocalTime.of(four.groupValues[1].toInt(), four.groupValues[2].toInt()); used += i; break }
            if (w[i].startsWith("geceyarisi") || (w[i] == "gece" && w.getOrNull(i + 1)?.startsWith("yari") == true)) { time = LocalTime.MIDNIGHT; used += i; if (w[i] == "gece") used += i + 1; break }
            val h = HOUR.matchEntire(w[i])?.groupValues?.get(1)?.toInt()
            if (h != null && (h < 24 || (h < 60 && w.getOrNull(i - 1)?.let { it.length <= 2 && it.all(Char::isDigit) && it.toInt() < 24 } == true))) {
                // "8 30-da": the hour stands in the word before.
                val before = w.getOrNull(i - 1)?.takeIf { it.all(Char::isDigit) }?.toIntOrNull()
                if (before != null && before < 24 && h < 60) { time = LocalTime.of(before, h); used += i - 1 } else time = LocalTime.of(h, 0)
                used += i; open = time.hour in 1..12; break
            }
            if (h == null && w[i].length > 3 && (w[i].endsWith("da") || w[i].endsWith("de"))) {
                // "səkkizdə", "on birdə"
                val n = Az.numbers(w.subList(maxOf(0, i - 1), i + 1)).lastOrNull().takeIf { Az.numbers(listOf(w[i].dropLast(2))).isNotEmpty() }
                if (n != null && n < 24 && Az.numbers(listOf(w[i])).isNotEmpty()) { time = LocalTime.of(n, 0); used += i; if (Az.numbers(w.subList(maxOf(0, i - 1), i)).isNotEmpty() && i > 0) used += i - 1; open = n in 1..12; break }
            }
            if (w[i] == "saat" && i + 1 < w.size && !CLOCK.matches(w[i + 1])) {
                val a = number(w[i + 1]) ?: continue
                if (a !in 0..23) continue
                if (w.getOrNull(i + 2)?.let { it == "yarim" || it == "yarimda" } == true) { time = LocalTime.of(a, 30); used += i + 1; used += i + 2; open = a in 1..12; break }
                val b = w.getOrNull(i + 2)?.takeIf { x -> x.all(Char::isDigit) || HOUR.matches(x) }?.let(::number)?.takeIf { it < 60 }
                time = LocalTime.of(a, b ?: 0); used += i + 1; if (b != null) used += i + 2; open = a in 1..12; break
            }
        }
        var day: LocalDate? = null
        for (i in w.indices) {
            if (w[i] == "sabah" || w[i] == "sabahki") { day = now.toLocalDate().plusDays(1); used += i }
            else if (w[i].startsWith("birigun") || w[i].startsWith("birisigun")) { day = now.toLocalDate().plusDays(2); used += i }
            else if (w[i] == "bugun" || (w[i] == "bu" && w.getOrNull(i + 1) in setOf("gun", "axsam", "gece"))) { day = now.toLocalDate(); used += i; if (w[i] == "bu" && w[i + 1] == "gun") used += i + 1 }
            else {
                val m = MONTHS.indexOfFirst { w[i] == it || w[i] == it + "da" || w[i] == it + "de" || w[i] == it + "in" || w[i] == it + "un" }
                val d = if (m >= 0 && i > 0) number(w[i - 1]) else null
                if (d != null && d in 1..31) day = try { LocalDate.of(now.year, m + 1, d).let { if (it < now.toLocalDate()) it.plusYears(1) else it } } catch (_: Exception) { null }?.also { used += i; used += i - 1 } ?: day
            }
        }
        val joined = w.joinToString(" ")
        if (day == null) DAYS.withIndex().firstOrNull { (_, n) -> Regex("(^| )$n( gunu)?( |$)").containsMatchIn(joined) }?.let { (k, n) ->
            var d = now.toLocalDate().plusDays(1); while (d.dayOfWeek.value - 1 != k) d = d.plusDays(1)
            day = d; val first = w.indexOf(n.split(' ').first()); for (j in first until minOf(w.size, first + n.split(' ').size + 1)) used += j
        }
        val part = w.indices.filter { w[it] in MORNING || w[it] in NIGHT || w[it] in LATE }
        if (time == null) {
            if (part.isEmpty()) { if (day == null || day == now.toLocalDate()) return null }
            else if (day == null && part.none { w[it].startsWith("axsam") }) return null
            time = when { part.isEmpty() -> LocalTime.of(9, 0); part.any { w[it] in MORNING } -> LocalTime.of(9, 0); part.any { w[it].startsWith("gun") } -> LocalTime.of(14, 0); else -> LocalTime.of(20, 0) }
            open = false
        }
        if (part.isNotEmpty()) {
            used += part
            open = false
            if (part.any { w[it] in LATE } && time.hour in 1..11) time = time.plusHours(12)
            if (part.any { w[it] in NIGHT } && time.hour == 12) time = time.minusHours(12)
            if (part.any { w[it] in NIGHT } && time.hour in 9..11) time = time.plusHours(12)
        }
        for (i in w.indices) if (w[i] == "saat" && (i + 1) in used) used += i
        val twin = if (open && time.hour in 1..12) LocalTime.of((time.hour + 12) % 24, time.minute) else null
        fun next(t: LocalTime): LocalDateTime {
            val d = day ?: return now.toLocalDate().atTime(t).let { if (it <= now) it.plusDays(1) else it }
            // "sabah gecə saat 1-də" said in the evening is the night that is coming.
            return d.atTime(t)
        }
        val a = next(time); val b = twin?.let(::next)
        return when {
            b == null -> Found(a, used)
            // On a named day an hour like 8 is more often waking hours than 2 is.
            day != null -> if (time.hour in 1..6 && b > now) Found(b, used, a) else Found(a, used, b)
            b < a -> Found(b, used, a)
            else -> Found(a, used, b)
        }
    }

    /** "10 dəqiqədən sonra", "2 saat sonra", "yarım saatdan sonra", "saat yarımdan sonra". */
    private fun span(w: List<String>, now: LocalDateTime): Found? {
        for (i in w.indices) {
            val unit = when { w[i].startsWith("deqiqe") -> 1L; w[i] == "saat" || w[i].startsWith("saatdan") || w[i].startsWith("saatda") -> 60L; else -> continue }
            val last = i + if (w.getOrNull(i + 1) in setOf("sonra", "sonraya")) 1 else continue
            if (w.getOrNull(i - 1) == "yarim" && unit == 60L) return Found(now.plusMinutes(30), setOf(i - 1, i, last))
            val n = if (i > 0) Az.numbers(w.subList(maxOf(0, i - 2), i)).lastOrNull() else null
            val from = if (i > 1 && Az.numbers(listOf(w[i - 2])).isNotEmpty() && Az.numbers(listOf(w[i - 1])).isNotEmpty() && !w[i - 1].first().isDigit()) i - 2 else i - 1
            return Found(now.plusMinutes((n ?: 1) * unit), ((if (n == null) i else from)..last).toSet())
        }
        return null
    }

    private val MONTH_NAMES = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr")
    /** "bu gün 19:30", "sabah 00:00", "5 yanvar 09:00" */
    fun say(at: LocalDateTime, now: LocalDateTime): String {
        val t = "%02d:%02d".format(at.hour, at.minute)
        return when (at.toLocalDate()) {
            now.toLocalDate() -> "bu gün $t"
            now.toLocalDate().plusDays(1) -> if (at.hour < 5) "bu gecə $t" else "sabah $t"
            now.toLocalDate().minusDays(1) -> "dünən $t"
            else -> "${at.dayOfMonth} ${MONTH_NAMES[at.monthValue - 1]} $t"
        }
    }
    fun day(at: LocalDateTime, now: LocalDateTime) = when (at.toLocalDate()) { now.toLocalDate() -> "bu gün"; now.toLocalDate().minusDays(1) -> "dünən"; else -> "${at.dayOfMonth} ${MONTH_NAMES[at.monthValue - 1]}" + if (at.year != now.year) " ${at.year}" else "" }
}
