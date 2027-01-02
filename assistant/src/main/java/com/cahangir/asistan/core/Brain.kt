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
REMEMBER
RECALL
WAIT|name
STUDY|minutes
NIGHT|time
MISSED
VIEWS
PLANS
PC|file name
TORCH|on
TORCH|off
ASK
REMEMBER = the sentence tells a fact to keep. RECALL = the user asks where or to whom something of theirs went.
Rules: copy names, texts and times from the sentence, do not invent or translate them. Write times as HH:MM or as they were said. MISSED = who wrote, what is new. WAIT = tell the user when that person writes. VIEWS = views of the user's YouTube videos. PC = get a file from the computer. STUDY = quiet phone for studying. NIGHT = going to sleep. ASK = a question about the world, or anything that fits nothing above.
Examples:
Camala bir zəng vurasan = CALL|Camal
Zaura xəbər elə ki dərsə gecikirəm = MESSAGE|Zaur|Dərsə gecikirəm
gecə on ikidə Aytənin ad günüdür təbrik elə onu = MESSAGE|Aytən|Ad günün mübarək|00:00
mənə instaqram lazımdır = OPEN|Instagram
makaron qoymuşam on dəqiqəyə hazır olacaq = TIMER|10
yaddan çıxmasın sabah saat onda həkimə getməliyəm = REMIND|Həkimə getməliyəm|sabah 10:00
maşının açarı şkafdadır bunu unutma = REMEMBER
qayçını hara qoydum görəsən = RECALL
Ayseldən xəbər çıxan kimi mənə de = WAIT|Aysel
səkkizdə məni yuxudan elə = ALARM|08:00
səs-küy olmasın oxumalıyam = STUDY|45
telefonumu sakitləşdir imtahana hazırlaşıram = STUDY|45
bu gün mənə yazan olubmu = MISSED
referat masaüstündə idi onu mənə çatdır = PC|referat
Fransanın paytaxtı haradır = ASK
""".trim()

    fun question(said: String) = "$said ="

    /** The same with what the user has corrected before, nearest last. */
    fun prompt(lessons: List<String>) = if (lessons.isEmpty()) PROMPT else PROMPT + "\nThis user's own way of speaking:\n" + lessons.joinToString("\n")

    /** [c] as the model would have to write it; null for what it never writes. */
    fun line(c: Command): String? = when (c) {
        is Command.Call -> "CALL|${c.who}"; is Command.Message -> "MESSAGE|${c.who}|${c.text}" + (c.at?.let { "|%02d:%02d".format(it.at.hour, it.at.minute) } ?: "")
        is Command.Open -> "OPEN|${c.app}"; is Command.Timer -> "TIMER|${c.seconds / 60}"; is Command.Alarm -> "ALARM|%02d:%02d".format(c.hour, c.minute)
        is Command.Remind -> "REMIND|${c.text}" + (c.at?.let { "|%02d:%02d".format(it.at.hour, it.at.minute) } ?: ""); is Command.Remember -> "REMEMBER"; is Command.Recall -> "RECALL"; is Command.Wait -> "WAIT|${c.who}"
        is Command.Study -> "STUDY|${c.minutes ?: 45}"; is Command.Night -> "NIGHT|" + (c.at?.let { "%02d:%02d".format(it.at.hour, it.at.minute) } ?: ""); Command.Missed -> "MISSED"; Command.Views -> "VIEWS"; Command.Plans -> "PLANS"; is Command.FromPc -> "PC|${c.file}"
        is Command.Torch -> "TORCH|" + if (c.on) "on" else "off"; else -> null
    }

    /** Null when the answer is not one of our lines, or holds something that was not said. */
    fun command(answer: String, said: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Command? {
        val line = answer.replace(Regex("(?s)<think>.*?</think>"), "").lines().map { it.trim().trim('`', '*') }.firstOrNull { it.substringBefore('|').trim() in WORDS } ?: return null
        val p = line.split('|').map { it.trim() }
        fun a(i: Int) = p.getOrElse(i) { "" }
        fun time(i: Int) = a(i).takeIf { it.isNotEmpty() }?.let { t -> val w = Az.words(t).map(Az::fold); When.find(w, now) ?: When.find(listOf("saat") + w, now) }
        fun name(i: Int) = a(i).takeIf { it.isNotEmpty() && wasSaid(it, said, 1.0) }
        // A number the user did not say is the model's invention; when exactly one was said, it is that one.
        val numbers = Az.numbers(Az.words(said).map(Az::fold)); val hour = Az.words(said).map(Az::fold).any { it.startsWith("saat") }
        fun minutes(t: String): Int? { val n = t.filter(Char::isDigit).toIntOrNull(); return if (numbers.isEmpty() || n in numbers || (n == 30 && "yarım" in said.lowercase()) || (hour && n != null && n / 60 in numbers)) n else numbers.singleOrNull()?.let { if (hour) it * 60 else it } }
        val asked = Az.words(said).map(Az::fold).any { it in ASKS }
        fun kept(): Command = When.find(Az.words(said).map(Az::fold), now)?.let { f -> Command.Remind(Az.words(said).filterIndexed { i, _ -> i !in f.used }.joinToString(" ").replace(Regex("(?iu)[ ,]+(yadımdan çıxmasın|yaddan çıxmasın|qaçırmayım|unutmayım|unutma)[.!]?$"), "").replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }, f) } ?: Command.Remember(said.trim().replace(Regex("(?iu)[ ,]+((bunu |onu )?(unutma|yadından çıxmasın|bilmiş ol|yadda qalsın|yadında olsun))[.!]?$"), "").replaceFirstChar { if (it == 'i') "İ" else it.uppercase() })
        // Talk is not an order: "dostumla dalaşmışam" names someone too. Each kind of action needs a word that asks for it.
        val f = Az.words(said).map(Az::fold)
        fun asksFor(vararg s: String) = f.any { w -> s.any { w.startsWith(it) } }
        when (p[0]) {
            "MESSAGE" -> if (!asksFor("yaz", "mesaj", "de", "catdir", "bildir", "xeber", "gonder", "yolla", "tebrik", "bilsin", "at", "soyle", "ismaric", "cavab", "salam", "xatirlat", "ver") || (f.none { it == "ki" } && !asksFor("yaz", "mesaj", "catdir", "bildir", "xeber", "gonder", "yolla", "tebrik", "bilsin", "soyle", "cavab", "deyin", "deyersen", "deye", "salam") && f.none { it == "de" || it == "at" })) return null
            "CALL" -> if (!asksFor("zeng", "danis", "yig", "ses", "telefon", "nomre", "elaqe", "cagir", "vur")) return null
            "REMIND" -> if (!asksFor("unut", "yad", "xatirlat", "xeber", "deyersen", "oyad", "oyat", "durquz", "qalx", "yuxudan", "qacir", "imtahanim", "gorus") && f.none { it == "gerek" || it.startsWith("lazim") || Regex(".*(mali|meli)(yam|yem|yiq)?").matches(it) }) return null
            "STUDY" -> if (f.any { it in ASKS && it != "kim" } || !(asksFor("sakit", "sustur", "narahat", "mane", "ses", "hazirlas") || f.any { Regex("(oxu|calis|oyren).*(acam|ecem|acagam|eceyem|maliyam|meliyem|mag)").matches(it) } || (asksFor("ders") && asksFor("basl")))) return null
            "PC" -> if (!asksFor("getir", "gonder", "at", "lazim", "kecir", "fayl", "sened", "tap", "yolla", "cek", "catdir", "ver")) return null
            "NIGHT" -> if (!asksFor("yat", "gece", "yuxu", "yuxum")) return null
            "WAIT" -> if (!asksFor("yaz", "mesaj", "cavab", "xeber", "zeng", "ses", "gel")) return null
        }
        return when (p[0]) {
            "CALL" -> name(1)?.let { Command.Call(it) }
            // After "ki" the message is the user's own words, whatever the model made of them.
            "MESSAGE" -> name(1)?.let { n -> val own = Regex("(?iu)\\ski[ ,]+(.+)$").find(said)?.groupValues?.get(1)?.trim()
                if (a(3).isNotEmpty() && time(3) == null) null else Command.Message(n, (own ?: a(2)).replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }, if (own != null && a(3).isNotEmpty() && Az.fold(a(3)) in Az.fold(own)) null else time(3)) }
            "OPEN" -> a(1).takeIf { it.isNotEmpty() }?.let { Command.Open(it) }
            "TIMER" -> minutes(a(1))?.takeIf { it in 1..600 }?.let { Command.Timer(it * 60) }
            "ALARM" -> time(1)?.let { f -> (f.other?.takeIf { it.hour in 4..11 } ?: f.at).let { Command.Alarm(it.hour, it.minute) } }
            // "səhər yeddidə məni durquz" is a clock, whatever the model calls it.
            "REMIND" -> if (Az.words(said).map(Az::fold).any { w -> listOf("oyad", "oyat", "durquz", "durmali", "qalxmali", "yuxudan").any { w.startsWith(it) } } && (When.find(f, now) ?: time(2)) != null)
                (When.find(f, now) ?: time(2))!!.let { f -> (f.other?.takeIf { it.hour in 4..11 } ?: f.at).let { Command.Alarm(it.hour, it.minute) } } else a(1).takeIf { wasSaid(it, said, .5) }?.let { Command.Remind(it, time(2)) }
            // The user's own words are kept, not the model's.
            "REMEMBER" -> if (asked) Command.Recall(said) else if (When.find(f, now) != null || asksFor("unut", "yad", "bilmis", "qeyd", "qoy", "ver", "qal", "borc", "kod", "ad", "nomre", "saxla", "goturub", "apar", "ustunde", "altinda", "icinde")) kept() else null
            // A question has a question word in it; without one, something was told.
            "RECALL" -> if (asked) Command.Recall(said) else if (asksFor("unut", "yad", "qoy", "ver", "qal", "borc", "gil", "saxla", "bilmis", "ustunde", "altinda", "icinde")) kept() else null
            "WAIT" -> name(1)?.takeIf { Az.fold(it).let { n -> n != "hec kim" && n != "kimse" } }?.let { Command.Wait(it) }
            "STUDY" -> Command.Study(minutes(a(1))?.takeIf { it in 5..600 })
            "NIGHT" -> Command.Night(time(1))
            "MISSED" -> Command.Missed
            "VIEWS" -> Command.Views
            "PLANS" -> Command.Plans
            "PC" -> a(1).takeIf { wasSaid(it, said, .5) }?.let { f -> Command.FromPc(Az.words(f).filter { w -> Az.fold(w).let { x -> x !in PC_WORDS && !x.startsWith("komputer") && !x.startsWith("noutbuk") && !x.startsWith("fayl") } }.joinToString(" ").ifEmpty { f }) }
            "TORCH" -> Command.Torch(Az.fold(a(1)) != "off")
            else -> null
        }
    }

    /** True when at least [part] of the words in [text] stand in [said], in any form. */
    fun wasSaid(text: String, said: String, part: Double): Boolean {
        val t = Az.words(text).map(Az::fold); if (t.isEmpty()) return false
        val s = Az.words(said).map(Az::fold)
        return t.count { a -> s.any { b -> a == b || Az.stems(a).any { x -> x.length > 2 && x in Az.stems(b) } || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))) } } >= t.size * part
    }

    private val ASKS = setOf("harada", "harda", "hara", "haraya", "hardadir", "haradadir", "kime", "kimdedir", "kimde", "ne", "nece", "necedir", "nedir", "kim", "kimdir", "hansi", "hansidir", "neceye", "necenci", "niye", "haradaydi", "neydi")
    private val PC_WORDS = setOf("qalib", "onu", "mene", "at", "atarsan", "lazimdir", "lazim", "gonder", "getir", "var", "idi", "bir", "senedi", "olan", "masaustunde", "masaustundeki")
    private val WORDS = setOf("CALL", "MESSAGE", "OPEN", "TIMER", "ALARM", "REMIND", "REMEMBER", "RECALL", "WAIT", "STUDY", "NIGHT", "MISSED", "VIEWS", "PLANS", "PC", "TORCH")
}
