package com.cahangir.asistan.core

import java.time.LocalDateTime

/** What a sentence asks for. People and apps are still words here; [People] and [Apps] find which one is meant. */
sealed interface Command {
    data class Open(val app: String) : Command
    /** [who]: words as said, or [number] when digits were said. */
    data class Call(val who: String, val number: String? = null) : Command
    /** [text] is empty when only the person was said; with [at] it waits until then. */
    data class Message(val who: String, val text: String, val at: When.Found? = null, /** Name of the [Way] that was said. */ val app: String = "") : Command
    /** An answer in the conversation that was just read out. */
    data class Reply(val text: String) : Command
    /** [text] is empty when only the moment was said. */
    data class Remind(val text: String, val at: When.Found?, /** Days of the week it comes again on, "135". */ val every: String = "") : Command
    data object Missed : Command
    /** [minutes] null: as long as last time. */
    data class Study(val minutes: Int?) : Command
    data object StudyEnd : Command
    data class Night(val at: When.Found?) : Command
    /** Tell when [who] writes. */
    data class Wait(val who: String) : Command
    data class Remember(val text: String) : Command
    data class Recall(val question: String) : Command
    /** When [phrase] is said, do [steps]. */
    data class Teach(val phrase: String, val steps: List<String>) : Command
    data object Views : Command
    /** The user's own pages; [site] is empty for all of them. */
    data class Accounts(val site: String = "") : Command
    /** "telegramı qoş", "tiktok hesabımı əlavə et" */
    data class Connect(val name: String) : Command
    data class FromPc(val file: String) : Command
    data object Help : Command
    /** An answer of the model on the phone. */
    data class Say(val text: String) : Command
    /** What is set to happen later. */
    data object Plans : Command
    data class Alarm(val hour: Int, val minute: Int) : Command
    data class Timer(val seconds: Int) : Command
    data class Torch(val on: Boolean) : Command
    /** Who wrote: [app] and [who] are empty when not said. */
    data class Inbox(val app: String, val who: String) : Command
    data class Media(val what: String) : Command
    data class Play(val what: String, val app: String) : Command
    /** [to] in percent, or one step in the direction of [by]. */
    data class Volume(val to: Int?, val by: Int) : Command
    data class Bright(val to: Int?, val by: Int) : Command
    data object Battery : Command
    data class Setting(val page: String, val said: String) : Command
    data class Camera(val front: Boolean, val video: Boolean = false) : Command
    /** [day] 0 is today; 6 the whole week. */
    data class Weather(val place: String, val day: Int) : Command
    data class Money(val sum: Double, val from: String, val to: String) : Command
    /** [how]: 1 add, -1 take out, 0 empty the list, 2 show it. */
    data class Shop(val things: List<String>, val how: Int) : Command
    data class Agenda(val day: Int) : Command
    data class Event(val text: String, val at: When.Found?) : Command
    data object Brief : Command
    data class Route(val place: String) : Command
    data class Search(val text: String, val where: String) : Command
    data class Translate(val text: String, val to: String) : Command
    /** Something done on the user's computer. */
    /** How long until something that stands in the calendar. */
    data class Until(val what: String) : Command
    data class PcDo(val what: String, val arg: String) : Command
    /** What it knows about the user, and what it has learned from corrections. */
    data object Know : Command
    data object Learned : Command
    /** "səhv başa düşdün, …": [right] is empty when it was not said. */
    data class Wrong(val right: String) : Command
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
    /** "mesaj at ki", "bunu yaz": said around the verb, not part of the message. */
    private val AFTER = setOf("at", "atarsan", "atsana", "bunu", "ona")
    private val OPEN = setOf("ac", "acin", "acarsan", "acsana", "baslat", "gir", "kec")
    private fun chatApp(w: String) = Ways.named(w) != null
    /** Words around a name that say nothing about who is meant. */
    private val FILLER = setOf("hey", "ay", "ey", "cahangir", "zehmet", "olmasa", "xahis", "edirem", "bir", "indi", "tez", "mene",
        "bu", "elaqe", "nomresine", "nomresini", "telefondan", "menim", "ele", "et", "vur", "edersen", "elersen", "elesene", "aca", "bilersen")

    fun parse(said: String, now: LocalDateTime = LocalDateTime.now()): Command {
        val tidy = Tidy.of(said)
        val raw = tidy.raw
        val w = tidy.w
        if (w.isEmpty()) return Command.Unknown(said)
        // "Salam, Camala yaz ki…": the greeting is for the assistant.
        val hi = w.takeWhile { it in setOf("salam", "hey", "cahangir", "buyur", "zehmet", "olmasa", "xahis", "edirem") }.size
        if (hi in 1 until w.size - 1) parse(raw.drop(hi).joinToString(" "), now).let { if (it !is Command.Unknown) return it }
        teach(raw, w)?.let { return it }
        Lessons.correction(said)?.let { return Command.Wrong(it) }

        // "mənə de ki nə qaçırmışam", "mənə de görüm kim yazıb"
        val ask = w.indices.takeWhile { w[it] in setOf("mene", "de", "deyin", "ki", "gorum", "gorek", "hey", "cahangir") }.size
        if (ask in 2 until w.size && w.take(ask).let { "mene" in it && ("de" in it || "deyin" in it) }) parse(raw.drop(ask).joinToString(" "), now).let { if (it !is Command.Unknown) return it }
        // What stands after "çevir" is text, whatever it says.
        if (w.size > 2 && Skills.turns(w)) Skills.parse(raw, w, now)?.let { if (it is Command.Translate) return it }
        timer(w)?.let { return it }
        val call = w.indices.firstOrNull { w[it] in CALL || (w[it] == "telefon" && it > 0 && w.getOrNull(it + 1) in setOf("ac", "acarsan", "acsana", "ele", "et", "edersen", "vur")) || (w[it] in CALL_ALONE && it > 0) } ?: Int.MAX_VALUE
        // "sonra" and "axşama" end like a person who is spoken to, but they are the moment.
        val moment = When.find(w, now)?.used.orEmpty()
        val write = w.indices.firstOrNull { i ->
            // "Camala de gəlirəm", "Camala salam de": written with e it is the verb, with ə it is only an ending.
            (w[i] == "de" && i > 0 && raw[i].lowercase().trim(',', ':', '.') == "de" && moment.isEmpty() && w.none { it == "mene" || it == "meni" || it.startsWith("yazan") || it.startsWith("yazsa") || it.startsWith("gels") } && if (i + 1 < w.size) i == 1 && toPerson(w[0]) else w.size in 3..12 && toPerson(w[0])) ||
            // "yaz Camala gəlirəm"
            (w[i] in WRITE && (i + 1 until minOf(i + 3, w.size)).any { toPerson(w[it]) && (i + 1 until it).all { k -> w[k] in WRITE || w[k] in AFTER } }) ||
            (w[i] in WRITE && (w.subList(0, i).any { it !in FILLER } || w.getOrNull(i + 1) == "ki")) || (w[i] in TELL && (w.getOrNull(i + 1) == "ki" || (i > 0 && i + 1 < w.size && w[i] != "de" && i - 1 !in moment && w[i - 1].last() in "ae"))) ||
                // "Zaura xatırlat ki", "Camala at ki": to someone, so a message.
                (w.getOrNull(i + 1) == "ki" && i > 0 && (w[i].startsWith("xatirlat") || w[i] in setOf("at", "atarsan", "catdir", "bildir", "ele", "ver")) && (0 until i).any { k -> k !in moment && w[k].let { it != "mene" && it !in FILLER && it.last() in "ae" && Az.stems(it).size > 1 && !it.endsWith("da") && !it.endsWith("de") } })
        } ?: Int.MAX_VALUE
        val joined = " " + w.joinToString(" ") + " "
        // "zəngli saat qoy", "məni 7-də oyat": not the call verb, because the words there are "zengli" and "oyat".
        val clock = w.indices.firstOrNull { w[it].startsWith("zengli") || w[it].startsWith("budilnik") || w[it].startsWith("oyat") || w[it].startsWith("alarm") || w[it].startsWith("taymer") } ?: Int.MAX_VALUE
        val first = minOf(call, write, clock)
        if (write == Int.MAX_VALUE && call == Int.MAX_VALUE || w.any { it.startsWith("siyahi") || it.startsWith("teqvime") }) Skills.parse(raw, w, now)?.let { return it }
        later(raw, w, write, now)?.let { return it }
        val inbox = inbox(w)
        if (inbox >= 0 && inbox <= first) return inboxOf(raw, w)

        if (first == write && write != Int.MAX_VALUE) return message(raw, w, write, now)
        if (first == clock && clock != Int.MAX_VALUE) clock(w)?.let { return it }
        // "anamla danışmaq istəyirəm", "Camalnan danışım"
        val talk = w.indices.firstOrNull { i -> i > 0 && w[i].startsWith("danis") && w[i - 1].let { it.length > 4 && (it.endsWith("la") || it.endsWith("le") || it.endsWith("nan") || it.endsWith("nen")) && it !in setOf("menimle", "menle", "mennen", "bizimle", "seninle", "onunla", "bununla") } }
        if (talk != null && call == Int.MAX_VALUE) return Command.Call(clean(name(raw.subList(0, talk), w.subList(0, talk)).split(' ').let { n -> n.dropLast(1) + n.last().dropLast(if (Az.fold(n.last()).last() == 'n') 3 else 2) }))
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
        // Only an app's name, or "instagrama bax".
        if (w.size <= 2 || (w.size == 3 && w.last() == "bax")) Apps.named(w)?.let { i -> if (w.indices.all { it == i || w[it] in FILLER || w[it] == "bax" || w[it] == "baxaq" }) return Command.Open(raw[i]) }
        sum(w)?.let { return Command.Say(it) }
        // "xəritəyə baxmaq lazımdır", "qalereyanı göstər"
        if (w.size <= 7 && w.any { it in setOf("lazimdir", "goster", "baxim", "baxaq", "baxmaq", "girim", "girmek", "isteyirem", "kecim") }) Apps.named(w)?.let { return Command.Open(raw[it]) }
        return recall(raw, w) ?: Command.Unknown(said.trim())
    }

    private fun toPerson(w: String) = w.length >= 4 && w.last() in "ae" && Az.stems(w).size > 1 && w !in FILLER && !w.endsWith("da") && !w.endsWith("de") && !w.endsWith("dan") && !w.endsWith("den")

    private val ASKED = setOf("var", "varmi", "gelib", "gelibmi", "oxu", "oxusana", "goster", "ne", "nedir")
    /** Where "kim yazıb", "mesajları oxu", "bildiriş var" begins; -1 when nothing like it was said. */
    private fun inbox(w: List<String>): Int {
        val wrote = w.indexOfFirst { it.startsWith("yazib") || it.startsWith("yazmis") || it == "yazdi" || it == "yazan" }
        if (wrote >= 0) return wrote
        if (w.any { it.startsWith("yaz") || it.startsWith("gonder") || it == "yolla" } || w.none { it in ASKED }) return -1
        return w.indexOfFirst { it.startsWith("mesaj") || it.startsWith("bildiris") || it.startsWith("ismaric") }
    }

    private val INBOX_WORDS = ASKED + setOf("kim", "kimse", "kimler", "yeni", "mene", "son", "axirinci", "bu", "gun", "nece", "dene", "hansi", "oldu", "olub")
    private fun inboxOf(raw: List<String>, w: List<String>): Command {
        val app = w.firstNotNullOfOrNull { Ways.named(it) }?.name ?: ""
        val who = w.indices.filter { i -> w[i] !in INBOX_WORDS && w[i] !in FILLER && !chatApp(w[i]) &&
            listOf("yaz", "mesaj", "bildiris", "ismaric").none { w[i].startsWith(it) } }
        return Command.Inbox(app, clean(who.map { raw[it] }))
    }

    /** Of several readings of one sentence, the first that is a command about someone or something we [know]; else any command; else the first. */
    fun best(all: List<String>, know: (Command) -> Boolean): String? {
        val able = all.map { it to parse(it) }.filter { it.second !is Command.Unknown }
        return (able.firstOrNull { know(it.second) } ?: able.firstOrNull())?.first ?: all.firstOrNull()
    }

    /** "evə gedirəm deyəndə mamama yaz ki çıxdım, sonra xəritəni aç" */
    private fun teach(raw: List<String>, w: List<String>): Command? {
        val i = w.indexOfFirst { it == "deyende" || it == "desem" }
        if (i <= 0 || i == w.lastIndex) return null
        val phrase = raw.subList(0, i).filterIndexed { k, _ -> w[k] != "men" && w[k] != "sene" }.joinToString(" ").trim(' ', ',', '"', '“', '”', '.')
        val steps = ArrayList<MutableList<String>>().apply { add(ArrayList()) }
        for (k in i + 1 until w.size) {
            if (w[k] == "sonra" && w.getOrNull(k - 1)?.startsWith("deqiqe") != true && w.getOrNull(k - 1)?.startsWith("saat") != true) { if (steps.last().lastOrNull()?.let(Az::fold) == "ve") steps.last().removeAt(steps.last().lastIndex); steps.add(ArrayList()) }
            else steps.last().add(raw[k])
        }
        val all = steps.map { clean(it) }.filter { it.isNotEmpty() }
        return if (phrase.isEmpty() || all.isEmpty()) null else Command.Teach(phrase, all)
    }

    /** The newer abilities. [write]: where a message verb stands; what comes after it is the message's own words. */
    private fun later(raw: List<String>, w: List<String>, write: Int, now: LocalDateTime): Command? {
        val head = w.subList(0, minOf(w.size, if (write == Int.MAX_VALUE) w.size else write + 1))
        val text = " " + head.joinToString(" ") + " "
        fun has(vararg s: String) = s.any { " $it" in text }
        fun rest(used: Set<Int>, vararg drop: String) = raw.filterIndexed { i, _ -> i !in used && w[i] !in drop }.joinToString(" ").trim(' ', ',', ':', '.', '?')

        if (has("yadinda saxla", "yadda saxla", "yaddasina yaz", "qeyd ele", "qeyd et ")) {
            val i = head.indexOfFirst { it == "saxla" || it == "yaz" || it == "ele" || it == "et" }.let { if (it >= 0) it else head.indexOfFirst { h -> h.startsWith("saxla") || h.startsWith("yaz") || h.startsWith("ele") } }.coerceAtLeast(0)
            val before = raw.subList(0, i).filterIndexed { k, _ -> w[k] !in setOf("yadinda", "yadda", "yaddasina", "qeyd", "bunu", "hey", "cahangir") }
            val after = raw.drop(i + 1).dropWhile { Az.fold(it) == "ki" }
            return Command.Remember(sentence(clean(after.ifEmpty { before })))
        }
        val remind = w.indexOfFirst { it.startsWith("xatirlat") || it.startsWith("yadima sal") || it == "unutdurma" }.let { if (it >= 0) it else if (" yadima sal" in text) w.indexOf("yadima") else -1 }
        if (remind >= 0 && remind < write) {
            val every = Skills.every(w)
            val at = When.find(w.mapIndexed { i, x -> if (every != null && i in every.second) "-" else x }, now)?.let { f -> if (every == null) f else 
                    // "Hər gün 8-də": of the two, the one in the day. No one is asked each time.
                    f.copy(at = Skills.first(listOfNotNull(f.at, f.other).let { l -> l.firstOrNull { it.hour in 7..18 } ?: f.at }.let { if (it <= now) it.plusDays(1) else it }, every.first), other = null) }
            val t = rest(at?.used.orEmpty() + every?.second.orEmpty() + w.indices.filter { it == remind || (w[remind] == "yadima" && it == remind + 1) }, "mene", "ki", "bunu", "hey", "cahangir", "zehmet", "olmasa")
            return Command.Remind(sentence(t), at, every?.first ?: "")
        }
        // "Camaldan mesaj gəlsə mənə bildir"
        val from = w.indexOfFirst { it.length > 4 && (it.endsWith("dan") || it.endsWith("den")) }
        if (from >= 0 && w.any { it.startsWith("mesaj") || it.startsWith("cavab") || it == "nese" } && w.any { it == "gelse" || it == "gelende" || it == "gelen" || it == "gozleyirem" }) return Command.Wait(raw[from].trim(',', '.').dropLast(3))
        // "5 dəqiqədən sonra de çay hazırdır"
        if (write == Int.MAX_VALUE) w.indexOfFirst { it == "de" || it == "deyin" }.takeIf { it > 0 && it < w.lastIndex && raw[it].lowercase().startsWith("de") }?.let { d -> When.find(w.subList(0, d), now)?.let { f ->
            if (f.used.size >= d - 1) return Command.Remind(sentence(rest(f.used + d, "mene", "ki")), f) } }
        // "çay qoymuşam, 5 dəqiqədən sonra de"
        if (write == Int.MAX_VALUE && w.last() in setOf("de", "deyersen", "denen") && w.size > 3) When.find(w, now)?.let { f -> val t = rest(f.used + w.lastIndex, "mene", "ki"); if (t.isNotEmpty()) return Command.Remind(sentence(t), f) }
        val wrote = w.indexOfFirst { it == "yazanda" || it == "yazsa" }.let { if (it >= 0) it else w.indices.firstOrNull { i -> (w[i] == "yazan" && w.getOrNull(i + 1) == "kimi") || (w[i] == "cavab" && w.getOrNull(i + 1) in setOf("verse", "verende", "yazsa")) } ?: -1 }
        if (wrote > 0 && w.drop(wrote).any { it == "de" || it == "deyersen" || it.startsWith("xeber") || it == "bildir" || it == "ses" }) return Command.Wait(name(raw.subList(0, wrote), w.subList(0, wrote)))
        // "ikidə kuryer gələcək xəbərdar elə məni", "sabah zibili atmağı deyərsən mənə"
        if (write == Int.MAX_VALUE && w.any { it == "mene" || it == "meni" } && w.any { it.startsWith("xeberdar") || it == "deyersen" || it == "bildir" || it == "de" || it == "xeber" }) When.find(w, now)?.let { f ->
            val t = rest(f.used, "mene", "meni", "xeberdar", "xeber", "deyersen", "bildir", "de", "ele", "et", "ver", "elersen", "edersen", "ki"); if (t.isNotEmpty()) return Command.Remind(sentence(t), f) }
        if (w.any { it == "gozle" } && w.any { it.startsWith("cavab") }) return Command.Wait(name(raw, w.map { if (it == "gozle" || it.startsWith("cavab")) "bir" else it }).let { s -> s.split(' ').filter { Az.fold(it) != "bir" && Az.fold(it) != "gozle" && !Az.fold(it).startsWith("cavab") }.joinToString(" ") })
        if (has("qacirmisam", "ne bas ver", "ne var ne yox", "yenilik", "xulase", "ne olub", "neler olub")) return Command.Missed
        if (has("gecen xeyre", "geceniz xeyre", "yatiram", "yatmaga gedirem")) return Command.Night(When.find(w, now)?.let { f -> if (f.other != null && f.other.hour in 4..11) When.Found(f.other, f.used) else f })
        if (has("imtahana hazirlas", "narahat elemesin", "narahat etmesin", "mane olmasin") || (has("telefonu sustur", "telefonumu sustur", "telefonu sakitlesdir") && write == Int.MAX_VALUE)) return Command.Study(Az.numbers(w).firstOrNull()?.let { n -> if (has("saat")) n * 60 else n }?.takeIf { it in 5..600 })
        if (has("ders", "oxumag")) {
            if (has("bitir ", "bitdi", "qurtardi", "bitti", "dayandir")) return Command.StudyEnd
            if (has("basl", "rejim")) return Command.Study(Az.numbers(w).firstOrNull()?.let { n -> if (has("saat")) n * 60 else n }?.takeIf { it in 5..600 })
        }
        if (write == Int.MAX_VALUE && w.size <= 6 && w.any { it.startsWith("qos") || (it == "elave" && w.any { f -> f.startsWith("hesab") || f.startsWith("kanal") || f.startsWith("profil") }) }) {
            val n = w.firstNotNullOfOrNull { f -> if (Ways.named(f)?.name == Ways.TELEGRAM && w.none { it.startsWith("kanal") }) Ways.TELEGRAM else Sites.named(f)?.name }
            if (n != null || w.any { it.startsWith("hesab") }) return Command.Connect(n ?: "")
        }
        // "hesablarıma bax", "sosial şəbəkələrim necədir", "instagramda neçə izləyicim var"
        if (write == Int.MAX_VALUE && (has("hesablarim", "sosial") || (has("izleyici", "abunec", "takipci", "follower") ) || (w.size <= 4 && w.any { f -> Sites.named(f) != null && (f.endsWith("ima") || f.endsWith("imi") || f.endsWith("im")) } && has("bax", "nece", "veziyyet", "goster")))) {
            val site = w.firstNotNullOfOrNull { Sites.named(it) }?.name ?: ""
            return Command.Accounts(site)
        }
        if ((has("video", "kanal") && has("bax", "izle", "veziyyet", "nece")) || has("baxis", "nece baxan", "kanalim")) return Command.Views
        if (has("komputerden gelen", "pcden gelen", "komputerden ne gel")) return Command.FromPc("")
        val pc = w.indexOfFirst { it.startsWith("komputer") || it == "pcden" || it.startsWith("noutbuk") || it.startsWith("laptop") }
        if (pc >= 0 && (write == Int.MAX_VALUE || (w[write] in setOf("gonder", "yolla") && w[pc].let { it.endsWith("dan") || it.endsWith("den") } && w.getOrNull(write + 1) != "ki" && w.subList(0, write).none { it != "mene" && it != "telefona" && it.last() in "ae" && Az.stems(it).size > 1 })) && w.any { it in setOf("getir", "gonder", "tap", "yukle", "cek", "getirsene", "ver") }) {
            return Command.FromPc(rest(setOf(pc), "getir", "gonder", "tap", "yukle", "cek", "getirsene", "ver", "mene", "fayli", "faylini", "faylimi", "fayl", "telefona"))
        }
        if (has("ne ede bilirsen", "neler bacarirsan", "ne bacarirsan", "komek ele")) return Command.Help
        if (has("planlarim", "planlasdirmisam", "gozleyen mesaj", "planlasdirilmis", "xatirlatmalar", "ne planlas")) return Command.Plans
        return null
    }

    /** "qırx beş dəqiqə vaxt ver", "yarım saatlıq geri sayım başlat" */
    private fun timer(w: List<String>): Command? {
        val said = w.indices.any { i -> (w[i] == "vaxt" && w.getOrNull(i + 1) in setOf("ver", "tut", "qoy")) || (w[i] == "geri" && w.getOrNull(i + 1)?.startsWith("say") == true) }
        if (!said) return null
        val u = w.indexOfFirst { it.startsWith("deqiqe") || it.startsWith("saniye") || it.startsWith("saat") }; if (u < 1) return null
        val unit = when { w[u].startsWith("saniye") -> 1; w[u].startsWith("saat") -> 3600; else -> 60 }
        if (w[u - 1] == "yarim") return Command.Timer(unit / 2)
        return Az.numbers(w.subList(maxOf(0, u - 2), u)).lastOrNull()?.takeIf { it > 0 }?.let { Command.Timer(it * unit) }
    }

    /** "beş vur on iki neçə edir", "120 böl 4": done exactly here, because a model on a phone guesses at sums. */
    private fun sum(w: List<String>): String? {
        val signs = mapOf("vur" to '*', "vuraq" to '*', "x" to '*', "*" to '*', "ustegel" to '+', "topla" to '+', "arti" to '+', "+" to '+', "cix" to '-', "cixaq" to '-', "minus" to '-', "bol" to '/', "bolek" to '/')
        val at = w.indices.filter { w[it] in signs }; if (at.isEmpty() || at[0] == 0) return null
        val edges = listOf(-1) + at + w.size
        val n = edges.zipWithNext { a, b -> w.subList(a + 1, b).let { p -> Num.all(p, p).singleOrNull()?.value } ?: return null }.toMutableList(); val o = at.map { signs[w[it]]!! }.toMutableList()
        fun take(which: String) { var i = 0; while (i < o.size) if (o[i] in which) { val a = n[i]; val b = n.removeAt(i + 1); n[i] = when (o.removeAt(i)) { '*' -> a * b; '/' -> a / b; '+' -> a + b; else -> a - b } } else i++ }
        take("*/"); take("+-")
        return if (n[0].isNaN() || n[0].isInfinite()) "Sıfıra bölmək olmaz" else Num.say(n[0], 3)
    }

    private fun recall(raw: List<String>, w: List<String>): Command? {
        val text = " " + w.joinToString(" ") + " "
        val ask = setOf("harada", "harda", "hardadir", "haradadir", "hara", "kimdedir", "kimde", "nedir", "necedir", "neceydi", "haradaydi", "kime", "ne", "necenci", "kim", "haraya")
        if (w.size > 2 && w.last() == "idi" && w[w.size - 2] in ask + "nece" + "hansi") return Command.Recall(raw.joinToString(" "))
        return if (w.any { it in ask } && (raw.last().endsWith("?") || w.last() in ask || listOf(" yadinda", " haraya qoy", " kime ver", " harada qoy", " harda qoy", " haraya").any { it in text })) Command.Recall(raw.joinToString(" ")) else null
    }

    private fun message(raw: List<String>, w: List<String>, verb: Int, now: LocalDateTime): Command {
        val ki = (verb until w.size).firstOrNull { w[it] == "ki" } ?: (verb + 1)
        val app = w.take(maxOf(ki, verb + 2).coerceAtMost(w.size)).firstNotNullOfOrNull { Ways.named(it) }?.name ?: ""
        return when (val c = addressed(raw, w, verb, now)) { is Command.Message -> c.copy(app = app); else -> c }
    }

    private fun addressed(raw: List<String>, w: List<String>, verb: Int, now: LocalDateTime): Command {
        // A moment said before the message's own words is when to send it; one said inside them belongs to them.
        var start = verb + 1
        while (start < w.size && (w[start] in WRITE || w[start] in TELL || w[start] in AFTER)) start++
        val moment = When.find(w.subList(0, start), now)
        val keep = w.indices.filter { it < verb && it !in moment?.used.orEmpty() && w[it] !in FILLER && !chatApp(w[it]) && !(moment != null && w[it] == "saat") && w[it] !in setOf("cavab", "men", "ona", "bunu", "xeber", "mesaj", "mesaji") }
        var at = verb + 1
        // "mesaj yaz ki", "yaz WhatsApp-dan ki": everything up to the message itself.
        while (at < w.size && (at == verb + 1 || w[at - 1] != "ki") && (w[at] in WRITE || w[at] in TELL || w[at] == "ki" || w[at] in AFTER || chatApp(w[at]))) at++
        val text = raw.drop(at).joinToString(" ").trim(' ', ',', ':')
        // "yaz Camala ki gəlirəm", "mesaj at Camala: gəlirəm"
        if (keep.isEmpty() && w.subList(verb, at).none { it == "ki" }) {
            val ki = (at + 1..minOf(at + 3, w.lastIndex - 1)).firstOrNull { w[it] == "ki" }
            if (ki != null && toPerson(w[ki - 1])) return Command.Message(clean(raw.subList(at, ki)), sentence(raw.drop(ki + 1).joinToString(" ").trim(' ', ',', ':')), moment)
            if (at < w.size && toPerson(w[at])) return Command.Message(clean(listOf(raw[at])), sentence(raw.drop(at + 1).joinToString(" ").trim(' ', ',', ':')), moment)
        }
        if (keep.isEmpty() && moment == null && text.isNotEmpty()) return Command.Reply(sentence(text))
        if (text.isNotEmpty() || keep.size <= 1) return Command.Message(clean(keep.map { raw[it] }), sentence(text), moment)
        // "Camala gəlirəm yaz": the verb came last, the first word in the dative is the person.
        // "10 dəqiqəyə çatıram Camala yaz"
        if (!toPerson(w[keep[0]]) && toPerson(w[keep.last()]) && keep.last() == verb - 1) return Command.Message(clean(listOf(raw[keep.last()])), sentence(keep.dropLast(1).joinToString(" ") { raw[it] }), moment)
        val end = keep.indexOfFirst { Az.stems(w[it]).size > 1 && w[it].last() in "ae" }.takeIf { it >= 0 } ?: return Command.Message(clean(keep.map { raw[it] }), "", moment)
        return Command.Message(clean(keep.take(end + 1).map { raw[it] }), sentence(keep.drop(end + 1).joinToString(" ") { raw[it] }), moment)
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
