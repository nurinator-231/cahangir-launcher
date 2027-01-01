package com.cahangir.asistan.core

/** One message as its notification shows it. [chat] is the group's name, empty when the two are alone. */
data class Note(val app: String, val from: String, val chat: String, val text: String, val at: Long, val key: String = "")

/** Who wrote, from the notifications that are still on the phone. Pure Kotlin. */
object Inbox {
    const val WHATSAPP = Ways.WHATSAPP
    const val INSTAGRAM = "Instagram"

    /** One conversation: the newest first, its messages in the order they came. */
    data class Talk(val app: String, val name: String, val group: Boolean, val notes: List<Note>) {
        val last get() = notes.last()
        val people get() = notes.map { it.from }.distinct()
    }

    fun talks(notes: List<Note>): List<Talk> = notes.groupBy { it.app to it.chat.ifEmpty { it.from } }
        .map { (k, l) -> Talk(k.first, k.second, l.any { it.chat.isNotEmpty() }, l.sortedBy { it.at }.distinctBy { Triple(it.from, it.text, it.at) }) }
        .sortedByDescending { it.last.at }

    /** "Mama və Camal yazıb", "WhatsApp-da Mama, Camal və daha 3 nəfər yazıb": only names, never what was written. */
    fun names(talks: List<Talk>, most: Int = 3): String {
        if (talks.isEmpty()) return "Yeni mesaj yoxdur"
        val all = talks.map { if (it.group) "${it.name} qrupu" else it.name }.distinct()
        val shown = if (all.size > most) all.take(most - 1) else all
        val rest = all.size - shown.size
        val parts = shown + if (rest > 0) listOf("daha $rest söhbət") else emptyList()
        val who = if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " və " + parts.last()
        return if (parts.size == 1 && talks.first().group) "${who}nda yazıblar" else "$who yazıb"
    }

    /** Who wrote and what, short enough to listen to: the newest three with their last words, the others by name. */
    fun aloud(talks: List<Talk>): String {
        fun cut(s: String) = s.replace('\n', ' ').let { if (it.length > 140) it.take(140).substringBeforeLast(' ') + " və davamı" else it }
        val people = talks.filter { !it.group }; val groups = talks.filter { it.group }
        val first = people.take(3).joinToString(" ") { t -> "${t.name} yazır: ${t.notes.takeLast(2).joinToString(". ") { cut(it.text) }.trimEnd('.')}." }
        val more = if (people.size > 3) " Daha ${people.size - 3} nəfər də yazıb: ${people.drop(3).take(3).joinToString(", ") { it.name }}." else ""
        val g = if (groups.isEmpty()) "" else " " + groups.take(3).joinToString(" ") { "${it.name} qrupunda ${it.notes.size} mesaj var." }
        return (first + more + g).trim()
    }

    /** The last few messages of one conversation, as they are read out and shown. */
    fun read(t: Talk, most: Int = 4): String = t.notes.takeLast(most).joinToString("\n") { if (t.group) "${it.from}: ${it.text}" else it.text }

    /** The conversations with [said], who may be a remembered name, a contact or just the name in the notification. */
    fun of(said: String, talks: List<Talk>, remembered: Map<String, Person>, contacts: List<Person>): List<Talk> {
        val known = (People.find(said, remembered, contacts) as? People.Found.One)?.person?.name?.let(Az::fold)
        if (known != null) talks.filter { Az.fold(it.name) == known || it.people.any { p -> Az.fold(p) == known } }.let { if (it.isNotEmpty()) return it }
        val names = talks.flatMap { it.people + it.name }.distinct()
        val people = names.mapIndexed { i, n -> Person(i.toLong(), n, "") }
        val hit = when (val f = People.find(said, emptyMap(), people)) {
            is People.Found.One -> listOf(f.person.name)
            is People.Found.Some -> f.people.map { it.name }
            People.Found.None -> emptyList()
        }
        if (hit.isNotEmpty()) return talks.filter { it.name in hit || it.people.any { p -> p in hit } }
        // "Leylaya" is leyla_07 on Instagram.
        val stem = People.keys(said).filter { it.length >= 4 }; fun near(n: String) = Az.fold(n).let { f -> stem.any { f.startsWith(it) } }
        return talks.filter { near(it.name) || it.people.any(::near) }
    }

    /** "Camal (3 mesaj)" is how WhatsApp names a chat with more than one waiting; the count is not part of the name. */
    fun plain(title: String) = title.trim().removeSuffix(":").replace(Regex("\\s*\\(\\d+ [^)]*\\)$"), "").trim()
}
