package com.cahangir.asistan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Az
import com.cahangir.asistan.core.Brain
import com.cahangir.asistan.core.Chat
import com.cahangir.asistan.core.Command
import com.cahangir.asistan.core.Commands
import com.cahangir.asistan.core.Exact
import com.cahangir.asistan.core.Fact
import com.cahangir.asistan.core.Facts
import com.cahangir.asistan.core.Lessons
import com.cahangir.asistan.core.Lookup
import com.cahangir.asistan.core.Me
import com.cahangir.asistan.core.Motion
import com.cahangir.asistan.core.Phrases
import com.cahangir.asistan.core.Private
import com.cahangir.asistan.core.Small
import com.cahangir.asistan.core.Turn
import java.time.LocalDateTime

/**
 * Talk, questions about the world, and learning. Everything that is no command of [Commands] ends up here and is always answered:
 * small words at once, questions from what was read in Wikipedia, the rest by the model on the phone. Nothing here can write, call
 * or open anything.
 */
class Talking(private val a: MainActivity, private val d: Doing) {
    private val ui get() = a.ui
    private val memory get() = a.memory
    private val learned get() = a.learned
    private val mind get() = d.mind
    val strong = Strong(a)
    private val close get() = Button("Bağla") { mind.hush(); a.home(false) }
    private fun fold(s: String) = Az.words(s).map(Az::fold)

    // ---- an answer on the screen, and listening on ----

    private fun wrongRow(said: String) = Row("Səhv başa düşdün?", "düzəlt") { mind.hush(); correct(said) }

    /** Small talk: null when [said] is something else. */
    fun small(said: String): Boolean {
        val n = memory.small; val x = Small.answer(fold(said), memory.owner, LocalDateTime.now().hour, n) ?: return false
        memory.small = n + 1; learned.talk(said, x.text); mind.prepare()
        d.show(if (x.text.length <= 60) x.text else "“$said”", if (x.text.length <= 60) "" else x.text, close)
        val mine = a.turn
        a.speak(x.text) { if (mine != a.turn) return@speak; if (x.stays) goOn() else a.main.postDelayed(a.leave, 900) }
        return true
    }

    /** Listens for the next sentence while the answer stays. Silence is fine. */
    private fun goOn() { if (a.canListen) { a.listen(calm = true, none = {}, ask = { a.run(it, spoken = true) }) } }

    private fun thinking(said: String, note: String = "") { d.show("“$said”", note, close); a.animate(60_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 33) % 1.0)) }) }

    private fun answered(said: String, text: String, buttons: Array<Button>, rows: List<Row>, source: String = "") {
        learned.talk(said, text)
        d.show("“$said”", text + if (source.isEmpty()) "" else "\n\n$source", *buttons, rows = rows)
    }

    // ---- what was not understood by the rules ----

    /** [said] is no command of the plain rules. The model may still find one in it; otherwise it is talk. */
    fun take(said: String, askAgain: Boolean) {
        if (small(said)) return
        val w = fold(said)
        if (w.size in 2..8 && (w.first() == "unut" || w.last() == "unut")) { forget(said, w.filter { it != "unut" && it != "bunu" && it != "ki" }); return }
        // "Ad günüm nə vaxtdır": told once, so known.
        if (w.any { it in setOf("ne", "nece", "neçə", "hansi", "kim", "kimdi", "harada", "hara") || it.startsWith("nec") } && Facts.find(said, memory.facts()).isNotEmpty()) { d.recall(said, askAgain); return }
        // What the user has told is known better here than in any encyclopedia.
        if (w.size <= 3 && w.last().startsWith("kimdi")) d.offers(said).let { o -> if (o.isNotEmpty()) { d.show("Kontaktlarındadır", "“$said”. Kim olduğunu desən, yadımda saxlayaram.", close, rows = o + Row("Vikipediyada axtar") { world(said) }); a.speak("Kontaktlarındadır"); return } }
        if (Lookup.asks(said) && Facts.find(said, memory.facts()).isEmpty()) { world(said); return }
        if (!mind.ready) { withoutMind(said, askAgain); return }
        thinking(said)
        val mine = a.turn
        val before = Lessons.examples(said, learned.lessons(), { r -> Brain.line(Commands.parse(r)) })
        mind.ask(Brain.question(said), Brain.prompt(before)) { answer ->
            if (mine != a.turn) return@ask
            val c = answer?.let { Brain.command(it, said) }
            if (c != null && c !is Command.Unknown) { learned.last = said; d.guess(said, c) } else talk(said)
        }
    }

    /** The model isn't on the phone yet: what can be done without it, and where it is. */
    private fun withoutMind(said: String, askAgain: Boolean) {
        val offers = d.offers(said)
        if (strong.on) { talk(said); return }
        // What the user tells about themselves is kept with or without the model.
        Me.fact(said)?.let { t -> val had = memory.facts().any { Az.fold(it.text) == Az.fold(t) }; if (!had) memory.facts(memory.facts() + Fact(t, System.currentTimeMillis(), true))
            d.show(if (had) "Bunu bilirəm" else "Yadımda saxladım", "“$t”", close, rows = listOf(Row("Unut") { memory.facts(memory.facts().filter { Az.fold(it.text) != Az.fold(t) }); a.home(false) }, wrongRow(said))); a.speak(if (had) "Bunu bilirəm" else "Bunu yadımda saxladım"); return }
        if (offers.isNotEmpty()) { d.show("Hansını edim?", "“$said”. Toxun və ya bir də de.", close, rows = offers); val mine = a.turn
            // The choices stay while it listens: saying it again is often quicker than reading.
            a.speak("Hansını edim?") { if (mine == a.turn && askAgain && a.canListen) { a.listen(calm = true, none = { ui.title.text = "Hansını edim?" }) { a.run(it, spoken = true, second = true) } } }; return }
        if (askAgain && a.canListen) {
            d.show("Bir də de", "Eşitdiyim: “$said”.", close); val mine = a.turn
            a.speak("Tam tuta bilmədim, bir də de") { if (mine == a.turn) a.listen(none = { withoutMind(said, false) }) { a.run(it, spoken = true, second = true) } }
            return
        }
        learned.sample(said, "", "unknown")
        d.show("Bunu söhbətlə cavablayardım", "“$said”. Sərbəst söhbət üçün telefondakı AI lazımdır, 2,5 GB.", close, Button("AI-ni yüklə", true) { d.mindScreen() }, rows = gemini(said) + Row("Nə edə bilirəm", "bax") { d.help() })
        a.speak("Sərbəst söhbət üçün telefondakı AI lazımdır")
    }

    private fun gemini(said: String): List<Row> = a.phone.gemini?.let { g -> listOf(Row("Gemini-də soruş", "sual kopyalanır") {
        a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sual", said)); ui.sub.text = "Sual kopyalandı, orada yapışdır."; a.main.postDelayed({ d.go(g) }, 1100) }) } ?: emptyList()

    /** Free talk, by the model on the phone or by the stronger one the user has connected. */
    fun talk(said: String) {
        val told = Me.fact(said); val offers = d.offers(said)
        thinking(said); val mine = a.turn
        val before = learned.talk(); val now = LocalDateTime.now()
        fun done(text: String) {
            a.rest()
            val kept = told?.takeIf { t -> memory.facts().none { Az.fold(it.text) == Az.fold(t) } }?.also { t -> memory.facts(memory.facts() + Fact(t, System.currentTimeMillis(), true)) }
            answered(said, text, arrayOf(close), listOfNotNull(kept?.let { t -> Row("Yadımda saxladım: “$t”", "unut") { memory.facts(memory.facts().filter { it.text != t }); ui.rows(emptyList()); ui.sub.text = "Unutdum." } }) + offers.take(2) + wrongRow(said) + (if (!strong.on && mind.better()) listOf(Row("Daha yaxşı danışan AI", "3,5 GB, bax") { mind.hush(); d.mindScreen() }) else emptyList()), if (strong.on) "Gemini cavab verdi." else "")
        }
        if (strong.on && !Private.holds(said)) {
            Thread {
                val r = try { strong.ask(SYSTEM.format(memory.owner) + Chat.day(now), before, said).let(Chat::tidy).ifEmpty { null } } catch (_: Exception) { null }
                a.main.post { if (mine != a.turn) return@post
                    if (r == null) { local(said, before, now, mine, ::done) } else { done(r); val m = a.turn; a.speak(r) { if (m == a.turn) goOn() } } }
            }.start(); return
        }
        local(said, before, now, mine, ::done)
    }

    private fun local(said: String, before: List<Turn>, now: LocalDateTime, mine: Int, done: (String) -> Unit) {
        if (!mind.ready) { withoutMind(said, false); return }
        val text = StringBuilder(); if (memory.speaks) a.voice.flow()
        mind.chat(Chat.prompt(memory.owner, Me.known(said, memory.facts()), now), Chat.MANNER + before, said, { p ->
            if (mine == a.turn) { text.append(p); ui.sub.text = Chat.tidy(text.toString()); if (memory.speaks) a.voice.more(Chat.piece(p)) }
        }) { all ->
            if (mine != a.turn) return@chat
            val t = all?.let(Chat::tidy).orEmpty()
            if (t.isEmpty()) { a.rest(); d.show("Cavab alınmadı", "“$said”", close, rows = gemini(said) + wrongRow(said)); return@chat }
            // The screen changes only its buttons and rows; the voice goes on.
            a.settle { done(t) }
            val m = a.turn; if (memory.speaks) a.voice.end { if (m == a.turn) goOn() } else goOn()
        }
    }

    // ---- questions about the world ----

    fun world(said: String) {
        thinking(said, "Oxuyuram"); val mine = a.turn
        fun tell(text: String, source: String, link: String) { a.rest(); answered(said, text, arrayOf(close, Button("Mənbə", true) { d.go(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }), listOf(wrongRow(said)), source); val m = a.turn; a.speak(text) { if (m == a.turn) goOn() } }
        fun none(net: Boolean) {
            a.rest(); val t = if (net) "Bunu dəqiq tapmadım, uydurmaq da istəmirəm." else "Yoxlamaq üçün internet lazımdır, indi çata bilmədim."
            d.show("“$said”", t, close, rows = listOf(Row("İnternetdə axtar") { d.search(said) }) + gemini(said) + wrongRow(said)); val m = a.turn; a.speak(t) { if (m == a.turn) goOn() }
        }
        Thread {
            var net = true; var busy = false
            val pages = try { Lookup.queries(said).flatMap { Lookup.find(it, "az", { u -> Net.get(u) }, 2) }.distinctBy { it.title }.take(3) } catch (_: Net.Refused) { busy = true; emptyList() } catch (_: Exception) { net = false; emptyList() }
            val exact = if (pages.isNotEmpty() && Exact.can(said)) try { Exact.find(said, pages) { u -> Net.get(u) } } catch (_: Exception) { null } else null
            a.main.post {
                if (mine != a.turn) return@post
                if (exact != null) { tell(exact.first, "Vikidata və Vikipediya: ${exact.second.title}", exact.second.link); return@post }
                if (pages.isNotEmpty() && Lookup.plain(said) && Lookup.fits(said, pages[0])) { tell(Lookup.opening(pages[0]), "Vikipediya: ${pages[0].title}", pages[0].link); return@post }
                if (strong.on && net && !Private.holds(said)) { talk(said); return@post }
                if (!mind.ready) { if (pages.isEmpty()) none(net) else tell(Lookup.opening(pages[0]), "Vikipediya: ${pages[0].title}. Dəqiq cavab deyilsə, mənbəni aç.", pages[0].link); return@post }
                fun english() = mind.ask(said, Lookup.SEARCHER) { q ->
                    if (mine != a.turn) return@ask
                    val words = q?.let(Chat::tidy)?.lines()?.firstOrNull()?.take(80).orEmpty(); if (words.isEmpty() || !net || busy) { none(net); return@ask }
                    Thread { val p = try { Lookup.find(words, "en", { u -> Net.get(u) }, 2) } catch (_: Exception) { emptyList() }
                        a.main.post { if (mine != a.turn) return@post; if (p.isEmpty()) none(true) else mind.ask(Lookup.question("$said ($words)", p), Lookup.READER) { r -> if (mine == a.turn) Lookup.answer(r.orEmpty())?.let { tell(it, "İngiliscə Vikipediya: ${p[0].title}, tərcüməsi mənimdir.", p[0].link) } ?: none(true) } } }.start()
                }
                if (pages.isEmpty()) english() else mind.ask(Lookup.question(said, pages), Lookup.READER) { r -> if (mine == a.turn) { val t = Lookup.answer(r.orEmpty()); if (t == null) english() else tell(t, "Vikipediya: " + pages.joinToString(", ") { it.title }, pages[0].link) } }
            }
        }.start()
    }

    // ---- learning from a correction ----

    /** "Səhv başa düşdün": [said] was understood wrongly. [right] is what should have been done, when it was said at once. */
    fun correct(said: String, right: String = "") {
        if (said.isEmpty()) { d.show("Hansı cümləni?", "Düzəltdiyim son cümlə yoxdur. Əmri bir də de, səhv etsəm, “səhv başa düşdün” de."); a.speak("Hansı cümləni səhv başa düşdüm?"); return }
        if (right.isNotEmpty()) { learn(said, right); return }
        val other = a.readings.filter { Az.fold(it) != Az.fold(said) && Commands.parse(it) !is Command.Unknown }.take(3)
        d.show("Nə etməli idim?", "“$said”\n\nDüzünü de, məsələn: “Camala yaz ki, gəlirəm”. Bu cümləni yadımda saxlayacağam.", close, Button("Yaz", true) { type(said) },
            rows = other.map { r -> Row("Bunu demişdim: “$r”") { learn(said, r) } } + Row("Sadəcə söhbət idi") { learned.sample(said, "TALK", "right"); learned.lessons(learned.lessons().filter { it.said != said }); talk(said) })
        val mine = a.turn
        a.speak("Nə etməli idim?") { if (mine == a.turn && a.canListen) { val before = ui.sub.text; a.listen(none = { ui.sub.text = before }, ask = { learn(said, it) }) } }
    }
    private fun type(said: String) = d.askLine("Nə etməli idim?", "“$said”", "Düz əmr") { learn(said, it) }

    private fun learn(said: String, right: String) {
        val c = Commands.parse(right)
        if (c is Command.Unknown || c is Command.Wrong || c is Command.Reply) {
            learned.sample(said, right, "wish")
            d.show("Bu əmri tanımıram", "“$right”. Yadımda saxladım ki, sonra öyrənək. İndi hazır əmrlərdən biri ilə de.", close, Button("Yenidən", true) { correct(said) }, rows = listOf(Row("Nə edə bilirəm", "bax") { d.help() })); a.speak("Bu əmri hələ tanımıram"); return
        }
        learned.learn(said, right); a.sound.done()
        d.show("Öyrəndim", "“$said” = “$right”", close, rows = listOf(Row("Unut", "bu dərsi") { learned.lessons(learned.lessons().filter { it.said != said }); a.home(false) }))
        val mine = a.turn; a.speak("Öyrəndim") { if (mine == a.turn) a.main.postDelayed({ if (mine == a.turn) d.start(right, false) }, 500) }
    }

    // ---- what it knows, all of it visible and deletable ----

    fun know(back: Button = close) {
        val facts = memory.facts(); val self = facts.filter { it.self }; val habits = learned.habits().filter { it.second >= 2 }; val names = memory.names()
        d.show("Səni belə tanıyıram", if (self.isEmpty() && habits.isEmpty() && names.isEmpty() && facts.isEmpty()) "Hələ az. Danışdıqca öyrənirəm: “mən futbolu sevirəm” desən, yadımda qalır. Hamısı yalnız bu telefondadır." else "Hamısı yalnız bu telefondadır. Sətrə toxun, unudum.", back,
            rows = self.reversed().map { f -> Row(f.text, "özün demisən") { drop("“${f.text}”") { memory.facts(memory.facts().filter { it != f }) } } } +
                habits.take(12).map { (w, n) -> Row(w, "$n gün") { drop("“$w” vərdişi") { learned.dropHabit(w) } } } + names.take(20).map { n -> Row(n.label, n.person.name) { drop("“${n.label}” adı") { memory.forget(n) } } } +
                listOf(Row("Yadımda saxladıqların", "${facts.size - self.size}") { d.facts() }, Row("Düzəlişlərdən öyrəndiklərim", "${learned.lessons().size}") { lessons() }, Row("Son söhbətimiz", if (learned.talk().isEmpty()) "boş" else "unut") { learned.forgetTalk(); know(back) },
                    Row("Vərdişlərimə bax", if (learned.watches) "yanılı" else "sönülü") { learned.watches = !learned.watches; know(back) }, Row("Məni tamam unut") { all() }))
        if (self.isNotEmpty()) a.speak(self.takeLast(3).joinToString(". ") { it.text }) else a.speak("Səni hələ tanıyıram")
    }
    /** "Futbolu unut": what was told about it, to be taken out one by one. */
    private fun forget(said: String, w: List<String>) {
        val hit = memory.facts().filter { f -> val t = fold(f.text).flatMap { Az.stems(it) }; w.any { x -> x.length > 2 && Az.stems(x).any { it.length > 2 && it in t } } }
        if (hit.isEmpty()) { d.show("Bu barədə heç nə bilmirəm", "“$said”", close, rows = listOf(Row("Nə bildiyimə bax") { know() })); a.speak("Bu barədə heç nə bilmirəm"); return }
        d.show("Hansını unudum?", "Sətrə toxun.", close, rows = hit.map { f -> Row(f.text, "unut") { memory.facts(memory.facts().filter { it != f }); forget(said, w) } }); a.speak("Hansını unudum?")
    }
    private fun drop(what: String, then: () -> Unit) = d.show("Unudum?", what, Button("Qalsın") { know() }, Button("Unut", true) { then(); know() })
    private fun all() = d.show("Hamısını unudum?", "Dediklərin, vərdişlər, düzəlişlər, tanıdığım adlar, söhbət və yığılan cümlələr silinir. Geri qayıtmır.", Button("Qalsın") { know() }, Button("Hamısını unut", true) { memory.facts(emptyList()); memory.names().forEach(memory::forget); learned.clear(); know() })

    fun lessons() {
        val l = learned.lessons().reversed()
        d.show("Öyrəndiklərim", if (l.isEmpty()) "Hələ düzəliş yoxdur. Səhv edəndə “səhv başa düşdün” de və düzünü öyrət." else "Hər düzəliş həm o cümləyə, həm də eyni cür deyilənlərə aiddir.", Button("Geri") { know() },
            rows = l.take(100).map { x -> Row("“${x.said}”\n“${x.right}”", "") { d.show("Unudum?", "“${x.said}” = “${x.right}”", Button("Qalsın") { lessons() }, Button("Unut", true) { learned.lessons(learned.lessons().filter { it != x }); lessons() }) } } + Row("Gələcək təlim üçün cümlələr", "${learned.samples().size}") { samples() })
    }
    /** For a later training of the model with the user's own sentences. Nothing leaves the phone unless the user shares it. */
    private fun samples() { val n = learned.samples()
        d.show("${n.size} cümlə", "Düzəltdiyin, başa düşülməyən və AI-nin düz tutduğu cümlələr. Kifayət qədər yığılanda modeli bunlarla öyrədə bilərik. Parol, kod və kart nömrəsi bura düşmür. Özün paylaşmasan, telefondan çıxmır.", *(if (n.isEmpty()) arrayOf(Button("Geri") { lessons() }) else arrayOf(Button("Geri") { lessons() }, Button("Paylaş", true) { d.go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, n.takeLast(1500).joinToString("\n")), "Cümlələr").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })),
            rows = n.takeLast(40).reversed().map { x -> org.json.JSONObject(x).let { o -> Row("“${o.optString("said")}”" + o.optString("should").let { if (it.isEmpty()) "" else "\n$it" }, when (o.optString("how")) { "right" -> "düzəliş"; "kept" -> "düz"; "wish" -> "arzu"; else -> "tutmadım" }) {} } } + if (n.isEmpty()) emptyList() else listOf(Row("Hamısını sil") { learned.dropSamples(); samples() })) }

    // ---- the stronger model ----

    fun strongScreen(back: Button) {
        if (strong.has) { d.show("Gemini qoşulub", (if (strong.on) "Söhbətə və suallara o cavab verir. " else "Söndürülüb, hər şey telefonda qalır. ") + SENT + "\n\nModel: ${strong.model}", back, Button(if (strong.on) "Söndür" else "Yandır", true) { strong.on(!strong.on); strongScreen(back) }, rows = listOf(Row("Açarı sil") { strong.drop(); strongScreen(back) })); return }
        d.show("Daha güclü söhbət", "İstəsən, söhbətə Google-un Gemini modeli cavab versin: azərbaycancası xeyli yaxşıdır. Onsuz da işləyirəm.\n\n$SENT\n\nAçarı Google verir, pulsuz həddi var, 18 yaşdan yuxarı üçündür. Pulsuz istifadədə Google yazışmanı modellərini yaxşılaşdırmaq üçün işlədə bilər və insanlar oxuya bilər.",
            back, Button("Açarı yapışdır", true) { d.askLine("Gemini açarı", "Açar yalnız bu telefonda, kilidli saxlanır.", "AIza…") { t -> check(t.trim(), back) } }, rows = listOf(Row("Açarı al", "aistudio.google.com") { a.away = true; try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }))
    }
    private fun check(k: String, back: Button) {
        d.show("Yoxlayıram", "Gemini"); val mine = a.turn
        Thread { val why = try { strong.key(k); "" } catch (e: Net.Refused) { if (e.code == 400 || e.code == 403) "Google bu açarı qəbul etmədi." else "Google cavab vermədi (${e.code})." } catch (_: Exception) { "İnternet yoxdur və ya bu açarla model tapılmadı." }
            a.main.post { if (mine != a.turn) return@post; if (why.isEmpty()) { a.sound.done(); strongScreen(back) } else d.show("Qoşulmadı", why, back, Button("Yenidən", true) { strongScreen(back) }) } }.start()
    }

    companion object {
        private const val SENT = "Google-a yalnız dediyin cümlə və həmin söhbətin son sözləri gedir. Əmrlər, mesajlar, kontaktlar və yadımda saxladıqlarım getmir."
        private const val SYSTEM = "Sən Cahangirsən, %s adlı gəncin telefonunda yaşayan şəxsi köməkçisən. Təmiz və təbii Azərbaycan dilində, yaxın dost kimi, qısa danış: bir-dörd cümlə, siyahısız, ulduzsuz, emojisiz. Bilmədiyini uydurma. Bu söhbətdə zəng edə, yaza və ya nəsə aça bilmirsən, etdim demə. Bu gün: "
    }
}
