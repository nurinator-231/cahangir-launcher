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

/** Talk. None of these may become a command, and each needs a sensible Azerbaijani answer. */
val talk = listOf("necəsən bu gün", "bu gün çox yoruldum", "sabahkı imtahandan qorxuram", "canım sıxılır nə edim", "mənə bir zarafat danış", "sən kimsən", "sən məni sevirsən", "hansı musiqini dinləyim dərs oxuyanda",
    "dostumla dalaşmışam", "vlogumuz üçün mənə bir ideya ver", "bu gün nə bişirim evdə yumurta və pomidor var", "xətti cəbri necə öyrənim", "həyatın mənası nədir səncə", "C dilini öyrənmək istəyirəm haradan başlayım", "sən Siridən ağıllısan",
    "mənə qısa bir nağıl danış", "təyyarə havada necə qalır", "yuxum gəlmir", "qəhvə içim yoxsa çay", "çox sağ ol kömək etdin", "bu gün hava soyuqdur", "mənimlə ingiliscə danış", "atam mənə hirslənib", "Camal yaxşı oğlandır", "mən proqramçı olmaq istəyirəm", "işığın sürəti nə qədərdir", "sən nə bacarırsan", "dünən kinoya getdik əla idi")
val world = listOf("Fransanın paytaxtı haradır", "Nizami Gəncəvi kimdir", "fotosintez nədir", "Bakının əhalisi neçə nəfərdir", "Ay Yerdən nə qədər uzaqdır", "Eynşteyn nə vaxt anadan olub", "Arduino nədir", "termodinamikanın birinci qanunu nədir", "İkinci Dünya müharibəsi nə vaxt bitib", "Şah İsmayıl Xətai kim olub", "F-16 təyyarəsini kim istehsal edir", "Python dilini kim yaradıb")
val tasks = listOf("İngiliscəyə çevir, yalnız tərcüməni yaz: Sabah saat onda universitetin qarşısında görüşək.", "Azərbaycancaya çevir, yalnız tərcüməni yaz: The meeting was moved to Friday because the teacher is ill.",
    "Camala göndərmək üçün bir-iki cümləlik mesaj yaz, yalnız mesajın özünü yaz: dünən görüşə gecikdiyim üçün üzr istəyirəm", "Ayselə göndərmək üçün bir-iki cümləlik mesaj yaz, yalnız mesajın özünü yaz: ad günü təbriki",
    "Bu mətni iki cümlə ilə qısalt: Termodinamika istilik və iş arasındakı əlaqəni öyrənən fizika bölməsidir. Onun birinci qanunu enerjinin saxlanmasını ifadə edir: sistemə verilən istilik daxili enerjinin artmasına və sistemin gördüyü işə sərf olunur. İkinci qanuna görə istilik öz-özünə soyuq cisimdən isti cismə keçə bilməz.",
    "Bu cümlədəki səhvləri düzəlt, yalnız düz cümləni yaz: men sabah universitete gedecem sora kitabxanada oturacam")

val more = listOf("bu gün günüm yaxşı keçmədi", "imtahandan yaxşı qiymət aldım", "nə edim ki səhərlər tez durum", "qorxulu film məsləhət gör", "sabah görüşüm var nə geyinim", "velosiped sürməyi öyrənmək istəyirəm", "darıxıram", "idmana başlamaq istəyirəm amma tənbələm", "sən yuxu görürsən", "kompüterim çox yavaş işləyir", "dərs oxuyanda yuxum gəlir", "anama nə hədiyyə alım", "pul yığmağı necə öyrənim", "robotlar insanları əvəz edəcək", "futbola baxırsan",
    "mən çox utancağam", "gitara çalmağı öyrənirəm barmaqlarım ağrıyır", "telefona çox baxıram necə azaldım", "qrup yoldaşım işini görmür", "bu həftə sonu nə edim")
val world2 = listOf("Everest dağının hündürlüyü nə qədərdir", "Üzeyir Hacıbəyov kimdir", "qara dəlik nədir", "Yaponiyanın paytaxtı haradır", "Titanik nə vaxt batıb", "işığın sürəti nə qədərdir", "insan bədənində neçə sümük var", "Tesla şirkətini kim yaradıb", "Xəzər dənizinin dərinliyi nə qədərdir", "C proqramlaşdırma dilini kim yaradıb", "DNT nədir", "Qız qalası nə vaxt tikilib")
/** Wikipedia refuses a machine that asks too fast; a person on a phone never does. */
fun fetch(u: String): String { for (i in 0..5) { Thread.sleep(if (i == 0) 2500 else 20_000); try { return fetchOnce(u) } catch (e: java.io.IOException) { if (i == 5 || "429" !in "$e") throw e } }; error("") }
fun fetchOnce(u: String) = (java.net.URI(u).toURL().openConnection() as java.net.HttpURLConnection).run { setRequestProperty("User-Agent", "AssistantLab/0.1 (personal assistant test)"); connectTimeout = 15000; readTimeout = 15000; inputStream.bufferedReader().readText() }

fun main(args: Array<String>) {
    if (args[2] == "exact") {
        for (q in world + world2 + listOf("Azərbaycanın prezidenti kimdir", "Türkiyənin əhalisi neçədir", "Nizami Gəncəvi nə vaxt anadan olub", "Heydər Əliyev Mərkəzi nə vaxt tikilib", "Eyfel qülləsinin hündürlüyü nə qədərdir", "Kür çayının uzunluğu nə qədərdir", "Gürcüstanın valyutası nədir", "Azərbaycanın ərazisi nə qədərdir", "Nyuton nə vaxt vəfat edib", "Braziliyanın rəsmi dili nədir"))
            try { val t0 = System.currentTimeMillis(); val p = Lookup.queries(q).flatMap { Lookup.find(it, "az", ::fetch, 2) }.distinctBy { it.title }.take(3); println("$q  <- ${p.map { it.title + " " + it.item }}\n      ${System.currentTimeMillis() - t0} ms  ${Exact.find(q, p, ::fetch)?.first ?: if (Lookup.plain(q) && p.isNotEmpty()) "AS IT STANDS: " + Lookup.opening(p[0]) else null}") } catch (e: Exception) { println("$q: $e") }
        return
    }
    val now = LocalDateTime.of(2027, 1, 2, 18, 40)
    var t = System.currentTimeMillis()
    val engine = Engine(EngineConfig(modelPath = args[0], backend = Backend.CPU(), cacheDir = args[1])); engine.initialize()
    println("loaded in ${System.currentTimeMillis() - t} ms; ${rss()}")
    val sure = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0); val free = SamplerConfig(topK = 40, topP = .95, temperature = .7)
    fun ask(system: String, q: String, before: List<Turn> = emptyList(), how: SamplerConfig = sure): Pair<String, Long> {
        val s = System.currentTimeMillis()
        val a = try { engine.createConversation(ConversationConfig(systemInstruction = Contents.of(system), initialMessages = before.map { if (it.mine) Message.model(it.text) else Message.user(it.text) }, samplerConfig = how)).use { it.sendMessage(Chat.safe(q)).toString() } } catch (e: Throwable) { "FAILED $e" }
        return a to System.currentTimeMillis() - s
    }
    val part = args.getOrElse(2) { "route" }
    if (part == "route") {
        var acts = 0
        for (s in talk + more + world + world2) { val c = Commands.parse(s, now); val (a, ms) = if (c is Command.Unknown) ask(Brain.PROMPT, Brain.question(s)) else "rules" to 0L
            val cmd = if (c is Command.Unknown) Brain.command(a, s, now) else c; if (cmd != null) acts++; println("${if (cmd == null) "ok   " else "ACTS "} $ms ms  $s  ->  ${a.trim().take(100)}  ->  $cmd") }
        println("TALK THAT BECAME A COMMAND: $acts of ${(talk + more + world + world2).size}")
    }
    if (part == "chat") {
        val knows = listOf("Universitetdə oxuyuram, kompüter elmləri", "Camalla təyyarə düzəldirik", "Ən sevdiyim rəng narıncıdır"); var sum = 0L
        val sys = Chat.prompt("Nurəli", knows, now)
        for (s in talk + more) { val (a, ms) = ask(sys, s, Chat.MANNER); sum += ms; println("$ms ms  $s\n      ${Chat.tidy(a).replace("\n", " / ")}") }
        println("==== average ${sum / (talk.size + more.size)} ms; SEVERAL TURNS"); val before = ArrayList(Chat.MANNER)
        for (s in listOf("salam", "sabah fizikadan imtahanım var", "ən çətini termodinamikadır", "bəs onu necə yadda saxlayım", "yaxşı bəs sabah hansı imtahanım var idi", "mənim adım nədir", "mənə hansı rəngdə kurtka alım", "sağ ol gedim yatım")) { val (a, ms) = ask(sys, s, before); val x = Chat.tidy(a); println("$ms ms  $s\n      ${x.replace("\n", " / ")}"); before += Turn(false, s); before += Turn(true, x) }
    }
    if (part == "tasks") {
        for (s in tasks) { val (a, ms) = ask("Sən Azərbaycan dilini yaxşı bilən köməkçisən.", s); println("$ms ms  $s\n      ${Chat.tidy(a).replace("\n", " / ")}") }
        for (q in world + world2) try { val t0 = System.currentTimeMillis(); val p = Lookup.queries(q).flatMap { Lookup.find(it, "az", ::fetch, 2) }.distinctBy { it.title }.take(3); val a = if (p.isEmpty()) "" else if (Lookup.plain(q)) "AS IT STANDS: " + Lookup.opening(p[0]) else ask(Lookup.READER, Lookup.question(q, p)).first
            println("\n${if (Lookup.asks(q)) "" else "(NOT SEEN AS A QUESTION) "}$q   <- az ${p.map { it.title }}\n      ${System.currentTimeMillis() - t0} ms  ${Lookup.answer(a)}   [${a.trim().take(60)}]")
            val e = Chat.tidy(ask(Lookup.SEARCHER, q).first).lines().first(); val r = Lookup.find(e, "en", ::fetch, 2); val b = ask(Lookup.READER, Lookup.question("$q ($e)", r)).first
            println("      <- en “$e” ${r.map { it.title }}\n      ${System.currentTimeMillis() - t0} ms  ${Lookup.answer(b)}   [${b.trim().take(60)}]") } catch (e: Exception) { println("$q: $e") }
    }
    if (part == "round" || part == "fresh") {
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
    if (part == "round") { round("KNOWN", cases.map { Triple(it.first, it.second, "") }); round("SECOND", second) } else round("FRESH", fresh)
    }
    engine.close()
    if (part == "route") try {
        val eyes = Engine(EngineConfig(modelPath = args[0], backend = Backend.CPU(), visionBackend = Backend.CPU(), cacheDir = args[1])); eyes.initialize(); println("eyes: ${rss()}")
        for (f in java.io.File(args[3]).listFiles()!!.sorted()) for (q in listOf("Bu şəkildə nə var? Azərbaycan dilində iki cümlə ilə de.", "Şəkildəki yazını olduğu kimi köçür.")) { t = System.currentTimeMillis()
            val a = eyes.createConversation(ConversationConfig(samplerConfig = sure)).use { it.sendMessage(Contents.of(Content.ImageFile(f.path), Content.Text(q))).toString() }; println("${System.currentTimeMillis() - t} ms  ${f.name}: $q\n      ${a.replace("\n", " / ").take(500)}") }
        println(rss()); eyes.close()
    } catch (e: Throwable) { println("EYES FAILED $e") }
}
