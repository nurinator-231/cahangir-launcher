package com.cahangir.asistan.core

data class Person(val id: Long, val name: String, val number: String)

/** Who is meant by "anama" or "Camala". */
object People {
    sealed interface Found {
        /** Sure enough to go on; the name is still shown before anything happens. */
        data class One(val person: Person, val remembered: Boolean) : Found
        /** The user picks, and the pick is remembered. */
        data class Some(val people: List<Person>) : Found
        data object None : Found
    }

    /** People save the same parent under any of these. */
    private val SAME = listOf(setOf("ana", "anam", "mama", "mamam", "anacan", "anacigim"), setOf("ata", "atam", "papa", "papam", "atacan"))
    private val RELATION = SAME.flatten().toSet() + setOf("qardas", "qardasim", "baci", "bacim", "nene", "nenem", "baba", "babam", "emi", "emim",
        "dayi", "dayim", "xala", "xalam", "bibi", "bibim", "muellim", "dost", "dostum")

    /** The forms under which a said name is kept and looked up: "Camala" → camala, camal. */
    fun keys(said: String): Set<String> {
        val w = Az.fold(said).split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty()) return emptySet()
        val head = w.dropLast(1)
        return Az.stems(w.last()).map { (head + it).joinToString(" ") }.filter { it.length >= 2 }.toSet()
    }

    /** The shortest form, for showing in the list of remembered names. */
    fun label(said: String): String = said.trim().split(' ').let { words ->
        val last = words.last()
        val cut = Az.stems(Az.fold(last)).minOf { it.length }
        (words.dropLast(1) + last.filter { it.isLetterOrDigit() }.take(cut)).joinToString(" ").lowercase()
    }

    fun find(said: String, remembered: Map<String, Person>, contacts: List<Person>): Found {
        val keys = keys(said)
        if (keys.isEmpty()) return Found.None
        keys.filter { it in remembered }.maxByOrNull { it.length }?.let { return Found.One(remembered.getValue(it), true) }

        val head = Az.fold(said).split(' ').filter { it.isNotEmpty() }.dropLast(1)
        val lasts = keys.map { it.substringAfterLast(' ') }
        val relation = head.isEmpty() && keys.any { it in RELATION }
        val same = SAME.filter { g -> keys.any { it in g } }.flatten().toSet()
        val scored = contacts.mapNotNull { p ->
            val name = Az.fold(p.name)
            val parts = name.split(' ')
            val hit = lasts.filter { it in parts }.maxOfOrNull { it.length } ?: 0
            val s = when {
                name in keys -> 1000 + name.length
                name in same -> 900
                relation -> 0 // "Ana Mariya" is not my mother
                hit >= 2 && head.all { it in parts } -> 500 + hit
                head.isEmpty() && lasts.any { l -> parts.any { Az.near(l, it) } } -> 100
                else -> 0
            }
            if (s > 0) p to s else null
        }
        val top = scored.maxOfOrNull { it.second } ?: return Found.None
        val best = scored.filter { it.second == top }.map { it.first }.distinctBy { it.id }
        // One letter off is a guess: it is offered, never taken.
        return if (best.size == 1 && top > 100) Found.One(best[0], false) else Found.Some(best.sortedBy { it.name }.take(8))
    }

    /** The list to pick from: every typed word must begin a word of the name, or the digits stand in the number. */
    fun search(typed: String, contacts: List<Person>): List<Person> {
        val w = Az.fold(typed).split(' ').filter { it.isNotEmpty() }
        return contacts.map { it to Az.fold(it.name) }.filter { (p, name) ->
            w.all { q -> name.split(' ').any { it.startsWith(q) } || (q.length > 2 && q.all(Char::isDigit) && q in p.number.filter(Char::isDigit)) }
        }.sortedBy { it.second }.map { it.first }
    }

    /** Digits for a WhatsApp link: 050 123 45 67 → 994501234567. Null when it can't be a full number. */
    fun whatsApp(number: String): String? {
        val d = number.filter { it.isDigit() }
        return when {
            number.trim().startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            d.startsWith("994") && d.length == 12 -> d
            d.startsWith("0") && d.length == 10 -> "994" + d.drop(1)
            d.length == 9 -> "994$d"
            else -> d
        }.takeIf { it.length in 10..15 }
    }
}
