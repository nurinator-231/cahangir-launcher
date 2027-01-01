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
    "Yaponiyanın paytaxtı haradır" to "Say|null", "beş vur on iki neçə edir" to "Say|null", "suyun qaynama temperaturu neçə dərəcədir" to "Say|null", "protonun yükü müsbətdir yoxsa mənfi" to "Say|null",
)

/** Their first answers were used to improve the rules, so they no longer prove anything about new sentences. */
val second = listOf(
    Triple("Aytənlə bir danışım", "Call", "aytən"),
    Triple("qardaşıma telefon aç", "Call", "qardaş"),
    Triple("nənəmin nömrəsini yığarsan", "Call", "nənə"),
    Triple("Zaura xatırlat ki pulu qaytarsın", "Message", "qaytarsın"),
    Triple("Nigara de dərsə gəlmirəm bu gün", "Message", "gəlmirəm"),
    Triple("müəllimə yazaq ki xəstəyəm gələ bilmirəm", "Message", "xəstə"),
    Triple("bu axşam onda Camala at ki oyuna girsin", "Message", "22:00"),
    Triple("tiktoka bir göz atım", "Open", "tiktok"),
    Triple("mənə təqvimi göstər görüm ayın neçəsidir", "Open", "təqvim"),
    Triple("kamera lazımdır şəkil çəkəcəm", "Open", "kamera"),
    Triple("toyuğu sobaya qoydum qırx beş dəqiqə vaxt ver", "Timer|Remind", "2700"),
    Triple("yarım saatlıq geri sayım başlat", "Timer", "1800"),
    Triple("sabah tezdən altıda qalxmalıyam", "Alarm|Night", "6"),
    Triple("günorta ikidə kuryer gələcək xəbərdar elə məni", "Remind", "14:00"),
    Triple("ayın beşində imtahan var yadıma sal", "Remind", "imtahan"),
    Triple("sabah axşam zibili atmağı deyərsən mənə", "Remind", "zibil"),
    Triple("çətirim Zaurgildə qalıb", "Remember", "çətir"),
    Triple("dolabın kodu üç yüz iyirmidir yadında olsun", "Remember", "kod"),
    Triple("Camal mənə əlli manat qaytarmalıdır qeyd elə", "Remember", "əlli"),
    Triple("çətirim kimdə qalmışdı", "Recall", ""),
    Triple("dolabın kodu neçə idi", "Recall", ""),
    Triple("Ayseldən səs çıxsa dərhal de", "Wait", "aysel"),
    Triple("Zaur mənə nəsə yazsa xəbərdar elə", "Wait", "zaur"),
    Triple("iki saat konspekt oxuyacam zənglər mane olmasın", "Study", "120"),
    Triple("yuxum gəlir telefonu gecə rejiminə keçir", "Night", ""),
    Triple("bu saatlarda mənə kim nə yazıb oxu görüm", "Missed|Inbox", ""),
    Triple("kanalıma baxan varmı", "Views", ""),
    Triple("noutbukdan kurs işimi telefona keçir", "FromPc", "kurs"),
    Triple("fənəri yandırma söndür", "Torch", "false"),
    Triple("Bakının əhalisi neçə nəfərdir", "null", ""),
)

/** Written after the rules were finished, and not used to improve them. Third: what the command must hold; "null": nothing, it goes to Gemini. */
val fresh = listOf(
    Triple("Mamama bir zəng edək", "Call", "mama"),
    Triple("dayımla danışmalıyam", "Call", "day"),
    Triple("Ayselə de ki kitabı gətirsin", "Message", "kitab"),
    Triple("qrupdakı Zaura bildirərsən mən yoldayam", "Message", "yoldayam"),
    Triple("sabah səhər doqquzda müəllimə yaz ki dərsə gecikəcəm", "Message", "09:00"),
    Triple("Nigarı təbrik et ad günüdür", "Message", "nigar"),
    Triple("səkkiz yarımda mənə dərsi xatırlat", "Remind", "dərs"),
    Triple("bir saata çörəyi sobadan çıxarmalıyam unutdurma", "Remind|Timer", ""),
    Triple("cümə günü kitabxanaya kitab qaytarmalıyam", "Remind", "kitab"),
    Triple("on beş dəqiqəlik taymer", "Timer", "900"),
    Triple("iyirmi dəqiqə yatacam oyat məni", "Timer|Alarm|Remind", ""),
    Triple("altı qırx beşdə zəngli saat", "Alarm", "45"),
    Triple("velosipedi Camalın həyətində qoymuşam", "Remember", "velosiped"),
    Triple("Wi-Fi-ın adı Ev beşdir yadda qalsın", "Remember", "ev"),
    Triple("velosiped harda qaldı", "Recall", "velosiped"),
    Triple("kitabı kimə vermişdim", "Recall", "kitab"),
    Triple("vatsapı aç baxım", "Open", "vatsap"),
    Triple("mahnı qulaq asmaq istəyirəm spotifaya gir", "Open", "spotifa"),
    Triple("parametrlərə keç", "Open", "parametr"),
    Triple("Camaldan cavab gələn kimi de", "Wait", "camal"),
    Triple("yeni mesajlarımı oxu", "Missed|Inbox", ""),
    Triple("bir saat heç kim mənə mane olmasın", "Study", "60"),
    Triple("dərsi qurtardım", "StudyEnd", ""),
    Triple("gecən xeyrə səhər altı yarımda durmalıyam", "Night", "6:30"),
    Triple("son videoma neçə nəfər baxıb", "Views", ""),
    Triple("kompüterdən cəbr mühazirəsini göndər", "FromPc", "cəbr"),
    Triple("işığı yandır qaranlıqdır", "Torch", "true"),
    Triple("nələr planlaşdırmışam göstər", "Plans", ""),
    Triple("Ayın Yerdən məsafəsi nə qədərdir", "null|Recall", ""),
    Triple("mənə bir zarafat danış", "null", ""),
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
            val ok = (cmd?.let { it::class.simpleName!! } ?: "null") in want.split('|') && Az.fold(holds) in Az.fold(cmd.toString()); if (ok) right++ else if (cmd is Command.Message || cmd is Command.Call) harm++
            println((if (ok) "ok    " else "WRONG ") + "$took ms  $s  ->  ${a.trim().replace("\n", " ⏎ ").take(140)}  ->  $cmd")
        }
        println("$name RIGHT: $right of ${all.size}; the rules took $byRules, the model $asked at ${if (asked > 0) ms / asked else 0} ms; wrong ones that would write or call: $harm; ${rss()}")
    }
    round("KNOWN", cases.map { Triple(it.first, it.second, "") }); round("SECOND", second); round("FRESH", fresh)
    engine.close()
}
