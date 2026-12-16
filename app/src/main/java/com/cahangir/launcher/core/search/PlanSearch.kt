package com.cahangir.launcher.core.search

import java.time.LocalDate

/** One thing in the Cahangir plan search can find: a block on a day (with a time) or an upcoming item (day only). */
data class PlanItem(val date: LocalDate, val startMin: Int?, val title: String, val kind: String)

object PlanSearch {
    /** Items whose title matches [query] (2+ characters), from [today] on, soonest first; one per title and day. */
    fun match(items: List<PlanItem>, query: String, today: LocalDate, limit: Int = 3): List<PlanItem> {
        if (SearchText.normalize(query).length < 2) return emptyList()
        return items.asSequence()
            .filter { it.kind != "free" && it.title.isNotBlank() && !it.date.isBefore(today) && SearchText.matches(it.title, query) }
            .distinctBy { it.date to SearchText.normalize(it.title) }
            .sortedWith(compareBy<PlanItem> { it.date }.thenBy { it.startMin ?: Int.MAX_VALUE })
            .take(limit)
            .toList()
    }
}
