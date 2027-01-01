package com.cahangir.asistan.core

/**
 * What the model on the phone is asked, and how its answer becomes a command. It is asked only when the plain rules did not
 * understand. It may choose among our commands or answer in a sentence; it never acts by itself, and a name or a message text
 * that the user did not say is thrown away here.
 */
object Brain {
    val PROMPT = """
You turn one spoken Azerbaijani sentence into ONE line for a phone assistant. Speech recognition may have small mistakes. Answer with exactly one line, nothing else. Formats:
CALL|name
MESSAGE|name|text
MESSAGE|name|text|time
OPEN|app name
TIMER|minutes
ALARM|time
REMIND|what|time
REMEMBER|fact
RECALL|question
WAIT|name
STUDY|minutes
NIGHT|time
MISSED
VIEWS
PLANS
PC|file name
TORCH|on
TORCH|off
SAY|short answer in Azerbaijani
Rules: copy names, texts and times from the sentence, do not invent or translate them. Write times as HH:MM or as they were said. MISSED = who wrote, what is new. WAIT = tell the user when that person writes. VIEWS = views of the user's YouTube videos. PC = get a file from the computer. STUDY = quiet phone for studying. NIGHT = going to sleep. Use SAY only for a question you can answer yourself, in at most two short sentences; if you are not sure, answer SAY|Bunu bilmirəm.
Examples:
Camala bir zəng vurasan = CALL|Camal
Zaura xəbər elə ki dərsə gecikirəm = MESSAGE|Zaur|Dərsə gecikirəm
gecə on ikidə Aytənin ad günüdür təbrik elə onu = MESSAGE|Aytən|Ad günün mübarək|00:00
mənə instaqram lazımdır = OPEN|Instagram
makaron qoymuşam on dəqiqəyə hazır olacaq = TIMER|10
yaddan çıxmasın sabah saat onda həkimə getməliyəm = REMIND|Həkimə getməliyəm|sabah 10:00
maşının açarı şkafdadır bunu unutma = REMEMBER|Maşının açarı şkafdadır
telefonumu sakitləşdir imtahana hazırlaşıram = STUDY|45
bu gün mənə yazan olubmu = MISSED
Fransanın paytaxtı haradır = SAY|Fransanın paytaxtı Parisdir.
""".trim()

    fun question(said: String) = "$said ="

    /** Null when the answer is not one of our lines, or holds something that was not said. */
    fun command(answer: String, said: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Command? {
        val line = answer.replace(Regex("(?s)<think>.*?</think>"), "").lines().map { it.trim().trim('`', '*') }.firstOrNull { it.substringBefore('|').trim() in WORDS } ?: return null
        val p = line.split('|').map { it.trim() }
        fun a(i: Int) = p.getOrElse(i) { "" }
        fun time(i: Int) = a(i).takeIf { it.isNotEmpty() }?.let { t -> val w = Az.words(t).map(Az::fold); When.find(w, now) ?: When.find(listOf("saat") + w, now) }
        fun name(i: Int) = a(i).takeIf { it.isNotEmpty() && wasSaid(it, said, 1.0) }
        return when (p[0]) {
            "CALL" -> name(1)?.let { Command.Call(it) }
            "MESSAGE" -> name(1)?.let { n -> if (a(3).isNotEmpty() && time(3) == null) null else Command.Message(n, a(2), time(3)) }
            "OPEN" -> a(1).takeIf { it.isNotEmpty() }?.let { Command.Open(it) }
            "TIMER" -> a(1).filter(Char::isDigit).toIntOrNull()?.takeIf { it in 1..600 }?.let { Command.Timer(it * 60) }
            "ALARM" -> time(1)?.let { f -> (f.other?.takeIf { it.hour in 4..11 } ?: f.at).let { Command.Alarm(it.hour, it.minute) } }
            "REMIND" -> a(1).takeIf { wasSaid(it, said, .5) }?.let { Command.Remind(it, time(2)) }
            "REMEMBER" -> a(1).takeIf { wasSaid(it, said, .7) }?.let { Command.Remember(it) }
            "RECALL" -> Command.Recall(said)
            "WAIT" -> name(1)?.let { Command.Wait(it) }
            "STUDY" -> Command.Study(a(1).filter(Char::isDigit).toIntOrNull()?.takeIf { it in 5..600 })
            "NIGHT" -> Command.Night(time(1))
            "MISSED" -> Command.Missed
            "VIEWS" -> Command.Views
            "PLANS" -> Command.Plans
            "PC" -> a(1).takeIf { wasSaid(it, said, .5) }?.let { Command.FromPc(it) }
            "TORCH" -> Command.Torch(Az.fold(a(1)) != "off")
            "SAY" -> a(1).takeIf { it.isNotEmpty() }?.let { Command.Say(it) }
            else -> null
        }
    }

    /** True when at least [part] of the words in [text] stand in [said], in any form. */
    fun wasSaid(text: String, said: String, part: Double): Boolean {
        val t = Az.words(text).map(Az::fold); if (t.isEmpty()) return false
        val s = Az.words(said).map(Az::fold)
        return t.count { a -> s.any { b -> a == b || Az.stems(a).any { x -> x.length > 2 && x in Az.stems(b) } || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))) } } >= t.size * part
    }

    private val WORDS = setOf("CALL", "MESSAGE", "OPEN", "TIMER", "ALARM", "REMIND", "REMEMBER", "RECALL", "WAIT", "STUDY", "NIGHT", "MISSED", "VIEWS", "PLANS", "PC", "TORCH", "SAY")
}
