package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.cahangir.ItemAlerts.Kind

/**
 * What kind of moment a calendar item is, so it gets the right sound by itself (the user's rule, 2026-12-26): an alarm
 * only for waking up and going to bed (or where the user chose one), a spoken line for the rest, and no sound for meals
 * and breaks. Read from the title and the place; each kind's sound is a setting (Alarms) and every item can override it.
 *
 * A title counts as waking, sleeping or a meal only when that is ALL it says ("Yuxudan oyanmaq", "Nahar fasiləsi"):
 * "Nigarla nahar" is a meeting and "Yatmazdan əvvəl kitab oxumaq" is reading. Pure, tested in AlertKindsTest.
 */
object AlertKinds {
    private val FILLER = setOf("seher", "axsam", "gunorta", "gece", "tezden", "erken", "vaxti", "vaxt", "saati", "ucun", "ve", "hazirliq",
        "time", "to", "the", "go", "a", "in", "morning")
    private val WAKE = setOf("oyan", "oyanmaq", "oyanma", "oyanmaga", "yuxudan", "durmaq", "dur", "qalx", "qalxmaq", "wake", "up", "get", "wakeup")
    private val SLEEP = setOf("yat", "yatmaq", "yatma", "yatmaga", "yuxu", "yuxuya", "getmek", "sleep", "bed", "bedtime")
    private val MEAL = setOf("nahar", "yemek", "yemeyi", "sam", "qelyanalti", "fasile", "fasilesi", "istirahet", "dincelmek", "dincelme", "cay",
        "lunch", "breakfast", "dinner", "meal", "break", "rest")
    /** Words that alone decide: "dur" or "get" by itself says nothing. */
    private val WAKE_CORE = setOf("oyan", "oyanmaq", "oyanma", "oyanmaga", "yuxudan", "durmaq", "qalxmaq", "wake", "wakeup")
    private val SLEEP_CORE = setOf("yat", "yatmaq", "yatma", "yatmaga", "yuxu", "yuxuya", "sleep", "bed", "bedtime")
    private val GOING = setOf("getmek", "gedirem", "gedis", "yola", "cixmaq", "qayitmaq", "qayidis", "catmaq", "go", "leave", "travel")

    /**
     * The kind of an item saved as [base]. A lesson stays a lesson. "Remind me at" and reminders have their own exact
     * moment, so they never become [Kind.GO], which speaks ahead of time.
     */
    fun of(base: Kind, title: String, place: String = ""): Kind {
        if (base == Kind.LESSON) return base
        val words = ImportFormat.fold(title).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        fun only(set: Set<String>, core: Set<String>) = words.any { it in core } && words.all { it in set || it in FILLER }
        return when {
            words.isEmpty() -> base
            only(WAKE, WAKE_CORE) -> Kind.WAKE
            only(SLEEP, SLEEP_CORE) -> Kind.SLEEP
            only(MEAL, MEAL) -> Kind.MEAL
            base == Kind.REMIND || base == Kind.REMINDER -> base
            base == Kind.EVENT && place.isNotBlank() -> Kind.GO
            words.any { it in GOING } -> Kind.GO
            else -> base
        }
    }
}

/** The one Azerbaijani sentence Cahangir says for an alert (spoken text is always Azerbaijani, like its voice). */
object SpokenAlert {
    private const val MANY = 3

    /** "30 dəqiqə", "1 saat", "1 saat 15 dəqiqə". */
    fun span(minutes: Int): String {
        val h = minutes / 60; val m = minutes % 60
        return listOfNotNull(if (h > 0) "$h saat" else null, if (m > 0 || h == 0) "$m dəqiqə" else null).joinToString(" ")
    }

    /** [minutesLeft] until the item starts, counted when it is said (0 = now). */
    fun sentence(kind: Kind, title: String, place: String, minutesLeft: Int, dayOnly: Boolean = false): String {
        val t = title.trim().ifBlank { "Təqvimdəki iş" }
        val at = place.trim()
        val soon = minutesLeft > 0
        val ahead = if (soon) span(minutesLeft) + " sonra " else ""
        return when (kind) {
            Kind.LESSON -> {
                val lesson = if (ImportFormat.fold(t).endsWith("dersi")) t else "$t dərsi"
                "$ahead$lesson başlayır" + if (at.isNotEmpty()) ", otaq ${at.removePrefix("otaq ").trim()}" else ""
            }
            Kind.WAKE -> "Oyanmaq vaxtıdır"
            Kind.SLEEP -> "Yatmaq vaxtıdır"
            Kind.DEADLINE -> when {
                dayOnly -> "Bu gün üçün tapşırıq: $t"
                soon -> "$t üçün ${span(minutesLeft)} qalıb"
                else -> "$t üçün vaxt çatdı"
            }
            Kind.REMIND, Kind.REMINDER -> "Xatırladıram: $t"
            else -> (if (soon) "$ahead$t" else "$t vaxtıdır") + if (at.isNotEmpty()) ", yer: $at" else ""
        }
    }

    /** Several tasks due the same day, said once together instead of one after another. */
    fun dayTasks(titles: List<String>): String {
        val names = titles.map { it.trim() }.filter { it.isNotEmpty() }
        if (names.size == 1) return sentence(Kind.DEADLINE, names[0], "", 0, dayOnly = true)
        val more = names.size - MANY
        return "Bu gün üçün ${titles.size} tapşırıq var: " + names.take(MANY).joinToString(", ") + if (more > 0) " və daha $more" else ""
    }
}
