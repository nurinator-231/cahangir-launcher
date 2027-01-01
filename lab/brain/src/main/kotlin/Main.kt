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

/** Written after the prompt and the rules were finished, and not used to improve them. Third: what the command must hold. */
val fresh = listOf(
    Triple("Nigarla danışmalıyam təcili", "Call", "nigar"),
    Triple("atama zəng çatmır bir də yığ", "Call", "ata"),
    Triple("dayıma zəng eləmək yadımdan çıxıb indi edək", "Call", "day"),
    Triple("Camala bildir ki mən yoldayam on dəqiqəyə çatıram", "Message", "yolda"),
    Triple("Ayselə xəbər ver ki kitabı tapdım", "Message", "tapd"),
    Triple("anama deyərsən çörək alacağam", "Message", "çörək"),
    Triple("sabah səhər səkkizdə Zaura yazarsan ki imtahanda uğurlar", "Message", "08:00"),
    Triple("mahnıya qulaq asmaq istəyirəm spotifaya keç", "Open", "spotif"),
    Triple("hesablayıcı lazımdır mənə", "Open", ""),
    Triple("şəkillərimə baxım qalereyanı göstər", "Open", ""),
    Triple("çay dəmləyirəm beş dəqiqədən sonra de", "Timer|Remind", ""),
    Triple("qırx dəqiqəlik vaxt tut", "Timer", "2400"),
    Triple("sabah səkkizin yarısında məni oyadarsan", "Alarm|Night", "7"),
    Triple("axşam doqquzda televizorda futbol var qaçırmayım", "Remind", "21:00"),
    Triple("bazar günü nənəmgilə getməliyəm yadımdan çıxmasın", "Remind", ""),
    Triple("iki saatdan sonra kartofu sobadan çıxar de mənə", "Remind|Timer", ""),
    Triple("zəmanət kağızı yuxarı siyirtmədədir", "Remember", "siyirtm"),
    Triple("wifi parolu divardakı kağızdadır bunu bil", "Remember", "parol"),
    Triple("velosipedi kimə vermişəm görəsən", "Recall", ""),
    Triple("zəmanət kağızı hansı siyirtmədə idi", "Recall", ""),
    Triple("Nigar cavab versə xəbərim olsun", "Wait", "nigar"),
    Triple("müəllim yazan kimi səs ver", "Wait", "müəllim"),
    Triple("yarım saat dərs oxuyuram səs çıxmasın", "Study", "30"),
    Triple("daha yatmağa gedirəm", "Night", ""),
    Triple("telefona girməmişəm mənə nə yazıblar", "Missed|Inbox", ""),
    Triple("son videom necə gedir", "Views", ""),
    Triple("kompüterdə riyazi analiz konspekti var onu istəyirəm", "FromPc", "analiz"),
    Triple("otaq qaranlıqdır fənər lazımdır", "Torch", "true"),
    Triple("Azərbaycanın ən hündür dağı hansıdır", "Say", "bazard"),
    Triple("hidrogenin atom nömrəsi neçədir", "Say", "1"),
)

fun rss() = java.io.File("/proc/self/status").readLines().filter { it.startsWith("VmRSS") || it.startsWith("VmHWM") || it.startsWith("RssAnon") }.joinToString("  ") { it.replace(Regex("\\s+"), " ") }

fun main(args: Array<String>) {
    val now = LocalDateTime.of(2027, 1, 1, 18, 40)
    var t = System.currentTimeMillis()
    val engine = Engine(EngineConfig(modelPath = args[0], backend = Backend.CPU(), cacheDir = args[1])); engine.initialize()
    println("loaded in ${System.currentTimeMillis() - t} ms; ${rss()}")
    fun round(name: String, all: List<Triple<String, String, String>>) {
        var right = 0; var byRules = 0; var asked = 0; var ms = 0L; var harm = 0
        for ((s, want, holds) in all) {
            var cmd: Command? = Commands.parse(s, now); var a = "rules"; var took = 0L
            if (cmd is Command.Unknown) {
                val c = engine.createConversation(ConversationConfig(systemInstruction = Contents.of(Brain.PROMPT), samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)))
                t = System.currentTimeMillis(); a = try { c.sendMessage(Brain.question(s)).toString() } catch (e: Exception) { "FAILED $e" }
                took = System.currentTimeMillis() - t; ms += took; asked++; c.close(); cmd = Brain.command(a, s, now)
            } else byRules++
            val ok = cmd != null && cmd::class.simpleName!! in want.split('|') && Az.fold(holds) in Az.fold(cmd.toString()); if (ok) right++ else if (cmd is Command.Message || cmd is Command.Call) harm++
            println((if (ok) "ok    " else "WRONG ") + "$took ms  $s  ->  ${a.trim().replace("\n", " ⏎ ").take(140)}  ->  $cmd")
        }
        println("$name RIGHT: $right of ${all.size}; the rules took $byRules, the model $asked at ${if (asked > 0) ms / asked else 0} ms; wrong ones that would write or call: $harm; ${rss()}")
    }
    round("KNOWN", cases.map { Triple(it.first, it.second, "") }); round("FRESH", fresh)
    engine.close()
}
