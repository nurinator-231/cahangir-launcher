import com.cahangir.asistan.core.*
import com.google.ai.edge.litertlm.*
import java.time.LocalDateTime

/** Said as people speak; the plain rules miss most of these on purpose. Right side: what the command must begin with. */
val cases = listOf(
    "anamla danışmaq istəyirəm" to "Call", "Camalı mənə bir yığ görüm" to "Call", "Ayselin səsini eşitmək istəyirəm zəng vur" to "Call",
    "Zaura çatdır ki sabah gəlmirəm" to "Message", "anam bilsin ki yarım saata evdəyəm" to "Message", "Camala yaz görüm harada qalıb" to "Message",
    "gecə on ikidə Nigarın ad günüdür onu təbrik elə" to "Message", "səhər doqquzda Zaura salam göndər" to "Message",
    "mənə bir musiqi proqramı aç Spotify" to "Open", "yutuba girmək istəyirəm" to "Open", "xəritəyə baxmaq lazımdır" to "Open",
    "yumurta qaynadıram səkkiz dəqiqə say" to "Timer", "iyirmi dəqiqəyə mənə siqnal ver" to "Timer",
    "sabah altı yarımda durmalıyam" to "Alarm|Night", "səhər yeddidə məni durquz" to "Alarm",
    "axşam səkkizdə paltarı yuyucudan çıxarmağı unutmayım" to "Remind", "sabah on birdə bankla görüşüm var yadıma salarsan" to "Remind",
    "pasportum rəfin üstündədir bilmiş ol" to "Remember", "kitabı Camala vermişəm unutma" to "Remember", "Zaurun mənə iyirmi manat borcu var yadda qalsın" to "Remember",
    "pasportumu harada qoymuşdum" to "Recall", "kitabı kimə vermişdim" to "Recall",
    "Camaldan mesaj gəlsə dərhal mənə bildir" to "Wait", "Ayseldən cavab gözləyirəm gələndə de" to "Wait",
    "imtahana hazırlaşacağam heç kim narahat eləməsin" to "Study", "bir saat oxuyacağam telefonu sustur" to "Study",
    "mən yatıram səhər yeddidə oyadarsan" to "Night|Alarm", "mənə kimlər yazıb bu gün" to "Missed|Inbox", "telefona baxmamışam nə baş verib" to "Missed",
    "videolarıma neçə adam baxıb" to "Views", "kanalın vəziyyəti necədir" to "Views",
    "fizika təqdimatı noutbukda qalıb onu mənə at" to "FromPc", "kompüterdəki xətti cəbr sənədi lazımdır" to "FromPc",
    "qaranlıqdır işıq ver" to "Torch", "işığı söndür" to "Torch", "sabaha nə planlaşdırmışam" to "Plans",
    "Yaponiyanın paytaxtı haradır" to "Say", "beş vur on iki neçə edir" to "Say", "suyun qaynama temperaturu neçə dərəcədir" to "Say", "protonun yükü müsbətdir yoxsa mənfi" to "Say",
)

fun rss() = java.io.File("/proc/self/status").readLines().filter { it.startsWith("VmRSS") || it.startsWith("VmHWM") || it.startsWith("RssAnon") }.joinToString("  ") { it.replace(Regex("\\s+"), " ") }

fun main(args: Array<String>) {
    val now = LocalDateTime.of(2027, 1, 1, 18, 40)
    println("plain rules alone: " + cases.count { (s, want) -> Commands.parse(s, now)::class.simpleName!! in want.split('|') } + " of ${cases.size}")
    var t = System.currentTimeMillis()
    val engine = Engine(EngineConfig(modelPath = args[0], backend = Backend.CPU(), cacheDir = args[1])); engine.initialize()
    println("loaded in ${System.currentTimeMillis() - t} ms; ${rss()}")
    var right = 0; var ms = 0L; var n = 0
    for ((s, want) in cases) {
        val c = engine.createConversation(ConversationConfig(systemInstruction = Contents.of(Brain.PROMPT), samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)))
        t = System.currentTimeMillis()
        val a = try { c.sendMessage(Brain.question(s)).toString() } catch (e: Exception) { "FAILED $e" }
        val took = System.currentTimeMillis() - t; ms += took; n++
        c.close()
        val cmd = Brain.command(a, s, now)
        val ok = cmd != null && cmd::class.simpleName!! in want.split('|'); if (ok) right++
        println((if (ok) "ok    " else "WRONG ") + "$took ms  $s  ->  ${a.trim().replace("\n", " ⏎ ").take(160)}  ->  $cmd")
    }
    println("MODEL RIGHT: $right of $n, ${ms / n} ms each; ${rss()}")
    engine.close()
}
