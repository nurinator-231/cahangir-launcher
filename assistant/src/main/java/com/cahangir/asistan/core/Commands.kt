package com.cahangir.asistan.core

/** What a sentence asks for. People and apps are still words here; [People] and [Apps] find which one is meant. */
sealed interface Command {
    data class Open(val app: String) : Command
    /** [who]: words as said, or [number] when digits were said. */
    data class Call(val who: String, val number: String? = null) : Command
    /** [text] is empty when only the person was said. */
    data class Message(val who: String, val text: String) : Command
    data class Alarm(val hour: Int, val minute: Int) : Command
    data class Timer(val seconds: Int) : Command
    data class Torch(val on: Boolean) : Command
    /** Who wrote: [app] and [who] are empty when not said. */
    data class Inbox(val app: String, val who: String) : Command
    /** Not one of ours. */
    data class Unknown(val text: String) : Command
}

/**
 * Azerbaijani commands understood on the phone with plain rules: no model, no network, no waiting.
 * The first verb decides, so "anama yaz ki, zəng edəcəm" is a message and not a call.
 */
object Commands {
    private val CALL = setOf("zeng", "zengi", "zengele", "zenget", "zengvur")
    private val CALL_ALONE = setOf("yig", "yigin", "yigarsan", "yigsana")
    private val WRITE = setOf("yaz", "yazin", "yazarsan", "yazsana", "yazgilan", "mesaj", "mesaji", "ismaric", "gonder", "yolla")
    private val TELL = setOf("de", "deyin", "deyersen", "deginen")
    private val OPEN = setOf("ac", "acin", "acarsan", "acsana", "baslat", "gir", "kec")
    private val CHAT_APP = Regex("(whats? ?app?|vats? ?ap+|votsap+|vp|wp)(da|dan|de|den|a|i)?")
    /** Words around a name that say nothing about who is meant. */
    private val FILLER = setOf("hey", "ay", "ey", "cahangir", "zehmet", "olmasa", "xahis", "edirem", "bir", "indi", "tez", "mene",
        "bu", "elaqe", "nomresine", "nomresini", "telefondan", "menim", "ele", "et", "vur", "edersen", "elersen", "elesene", "aca", "bilersen")

    fun parse(said: String): Command {
        val raw = Az.words(said)
        val w = raw.map(Az::fold)
        if (w.isEmpty()) return Command.Unknown(said)

        val call = w.indices.firstOrNull { w[it] in CALL || (w[it] in CALL_ALONE && it > 0) } ?: Int.MAX_VALUE
        val write = w.indices.firstOrNull { i ->
            (w[i] in WRITE && w.subList(0, i).any { it !in FILLER }) || (w[i] in TELL && i > 0 && w.getOrNull(i + 1) == "ki")
        } ?: Int.MAX_VALUE
        val joined = " " + w.joinToString(" ") + " "
        // "zəngli saat qoy", "məni 7-də oyat": not the call verb, because the words there are "zengli" and "oyat".
        val clock = w.indices.firstOrNull { w[it].startsWith("zengli") || w[it].startsWith("budilnik") || w[it].startsWith("oyat") || w[it].startsWith("alarm") || w[it].startsWith("taymer") } ?: Int.MAX_VALUE
        val first = minOf(call, write, clock)
        val inbox = inbox(w)
        if (inbox >= 0 && inbox <= first) return inboxOf(raw, w)

        if (first == write && write != Int.MAX_VALUE) return message(raw, w, write)
        if (first == clock && clock != Int.MAX_VALUE) clock(w)?.let { return it }
        if (call != Int.MAX_VALUE) {
            val before = name(raw.subList(0, call), w.subList(0, call))
            val who = before.ifEmpty { name(raw.drop(call + 1), w.drop(call + 1)) }
            val digits = who.filter { it.isDigit() || it == '+' }
            return Command.Call(who, digits.takeIf { it.length >= 3 })
        }
        if (w.any { it.startsWith("fener") || it.startsWith("fanar") }) {
            if (w.any { it.startsWith("sondur") || it.startsWith("bagla") }) return Command.Torch(false)
            if (w.any { it.startsWith("yandir") || it in OPEN }) return Command.Torch(true)
        }
        val open = w.indices.lastOrNull { w[it] in OPEN } ?: if (" ise sal " in joined) w.lastIndexOf("ise") else if (" daxil ol " in joined) w.lastIndexOf("daxil") else -1
        if (open >= 0) {
            val app = name(raw.subList(0, open), w.subList(0, open)).ifEmpty { name(raw.drop(open + 1), w.drop(open + 1)) }
            if (app.isNotEmpty()) return Command.Open(app)
        }
        return Command.Unknown(said.trim())
    }

    private val ASKED = setOf("var", "varmi", "gelib", "gelibmi", "oxu", "oxusana", "goster", "ne", "nedir")
    /** Where "kim yazıb", "mesajları oxu", "bildiriş var" begins; -1 when nothing like it was said. */
    private fun inbox(w: List<String>): Int {
        val wrote = w.indexOfFirst { it.startsWith("yazib") || it.startsWith("yazmis") || it == "yazdi" || it == "yazan" }
        if (wrote >= 0) return wrote
        if (w.any { it.startsWith("yaz") || it.startsWith("gonder") || it == "yolla" } || w.none { it in ASKED }) return -1
        return w.indexOfFirst { it.startsWith("mesaj") || it.startsWith("bildiris") || it.startsWith("ismaric") }
    }

    private val INSTA = Regex("(instaqram|instagram|insta)(da|dan|a|in|i)?")
    private val INBOX_WORDS = ASKED + setOf("kim", "kimse", "kimler", "yeni", "mene", "son", "axirinci", "bu", "gun", "nece", "dene", "hansi", "oldu", "olub")
    private fun inboxOf(raw: List<String>, w: List<String>): Command {
        val app = when { w.any { CHAT_APP.matches(it) } -> com.cahangir.asistan.core.Inbox.WHATSAPP; w.any { INSTA.matches(it) } -> com.cahangir.asistan.core.Inbox.INSTAGRAM; else -> "" }
        val who = w.indices.filter { i -> w[i] !in INBOX_WORDS && w[i] !in FILLER && !CHAT_APP.matches(w[i]) && !INSTA.matches(w[i]) &&
            listOf("yaz", "mesaj", "bildiris", "ismaric").none { w[i].startsWith(it) } }
        return Command.Inbox(app, clean(who.map { raw[it] }))
    }

    /** Of several readings of one sentence, the first that is a command about someone or something we [know]; else any command; else the first. */
    fun best(all: List<String>, know: (Command) -> Boolean): String? {
        val able = all.map { it to parse(it) }.filter { it.second !is Command.Unknown }
        return (able.firstOrNull { know(it.second) } ?: able.firstOrNull())?.first ?: all.firstOrNull()
    }

    private fun message(raw: List<String>, w: List<String>, verb: Int): Command {
        val keep = w.indices.filter { it < verb && w[it] !in FILLER && !CHAT_APP.matches(w[it]) }
        var at = verb + 1
        // "mesaj yaz ki", "yaz WhatsApp-dan ki": everything up to the message itself.
        while (at < w.size && (w[at] in WRITE || w[at] in TELL || w[at] == "ki" || CHAT_APP.matches(w[at]))) at++
        val text = raw.drop(at).joinToString(" ").trim(' ', ',', ':')
        if (text.isNotEmpty() || keep.size <= 1) return Command.Message(clean(keep.map { raw[it] }), sentence(text))
        // "Camala gəlirəm yaz": the verb came last, the first word in the dative is the person.
        val end = keep.indexOfFirst { Az.stems(w[it]).size > 1 && w[it].last() in "ae" }.takeIf { it >= 0 } ?: return Command.Message(clean(keep.map { raw[it] }), "")
        return Command.Message(clean(keep.take(end + 1).map { raw[it] }), sentence(keep.drop(end + 1).joinToString(" ") { raw[it] }))
    }

    private fun sentence(t: String) = t.replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }

    private fun clock(w: List<String>): Command? {
        val n = Az.numbers(w)
        if (w.any { it.startsWith("taymer") }) {
            val v = n.firstOrNull()?.takeIf { it > 0 } ?: return null
            val unit = when { w.any { it.startsWith("saniye") } -> 1; w.any { it.startsWith("saat") } -> 3600; else -> 60 }
            return Command.Timer(v * unit)
        }
        var h = n.firstOrNull() ?: return null
        val m = n.getOrNull(1) ?: 0
        if (h < 12 && w.any { it.startsWith("axsam") || it.startsWith("gunorta") }) h += 12
        return if (h in 0..23 && m in 0..59) Command.Alarm(h, m) else null
    }

    private fun name(raw: List<String>, w: List<String>) = clean(raw.filterIndexed { i, _ -> w[i] !in FILLER })
    private fun clean(words: List<String>) = words.joinToString(" ").trim(' ', ',', '.', '!', '?', ':')
}
