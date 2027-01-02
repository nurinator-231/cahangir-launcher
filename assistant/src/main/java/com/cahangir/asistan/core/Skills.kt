package com.cahangir.asistan.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Everyday things beside messages and calls, by plain rules. Tried only where no message and no call was asked for. */
object Skills {
    private val MONTHS = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr")
    private val DAYS = listOf("bazar ertəsi", "çərşənbə axşamı", "çərşənbə", "cümə axşamı", "cümə", "şənbə", "bazar")
    fun date(d: LocalDate) = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}, ${DAYS[d.dayOfWeek.value - 1]}"

    private val SONG = listOf("musiqi", "mahni", "mahnı", "mahnini", "treki", "trek", "pleyer", "muzik", "muzika")
    private val MAKE = setOf("ele", "et", "eyle", "elesene", "qoy", "ver", "edersen", "elersen")
    val CURRENCY = mapOf("dollar" to "USD", "usd" to "USD", "avro" to "EUR", "evro" to "EUR", "euro" to "EUR", "eur" to "EUR", "manat" to "AZN", "azn" to "AZN", "lire" to "TRY", "lira" to "TRY", "try" to "TRY", "rubl" to "RUB", "ruble" to "RUB", "rub" to "RUB", "funt" to "GBP", "gbp" to "GBP", "lari" to "GEL", "tenge" to "KZT", "yuan" to "CNY", "frank" to "CHF", "dirhem" to "AED", "tumen" to "IRR")
    val MONEY = mapOf("USD" to "dollar", "EUR" to "avro", "AZN" to "manat", "TRY" to "lirə", "RUB" to "rubl", "GBP" to "funt", "GEL" to "lari", "KZT" to "tenge", "CNY" to "yuan", "CHF" to "frank", "AED" to "dirhəm", "IRR" to "İran rialı")
    private fun money(f: String) = (listOf(f) + Az.stems(f).filter { it.length > 3 }).firstNotNullOfOrNull { CURRENCY[it] } ?: CURRENCY.entries.firstOrNull { it.key.length >= 4 && f.startsWith(it.key) }?.value

    private val PAGES = listOf("wifi" to "WIFI", "vayfay" to "WIFI", "internet" to "WIFI", "bluetooth" to "BLUETOOTH", "blutuz" to "BLUETOOTH", "blutus" to "BLUETOOTH", "blutut" to "BLUETOOTH", "ucus" to "AIRPLANE", "teyyare" to "AIRPLANE", "samolyot" to "AIRPLANE", "gps" to "LOCATION", "mekan" to "LOCATION", "lokasiya" to "LOCATION", "konum" to "LOCATION",
        "nfc" to "NFC", "hotspot" to "HOTSPOT", "modem" to "HOTSPOT", "batareya" to "BATTERY", "enerjiye qenaet" to "BATTERY", "yaddas" to "STORAGE", "ekran" to "DISPLAY", "ses" to "SOUND", "bildiris" to "NOTIFICATION", "dil" to "LANGUAGE", "klaviatura" to "KEYBOARD", "gelistirici" to "DEVELOPER", "yenileme" to "UPDATE", "parol" to "SECURITY", "tehlukesizlik" to "SECURITY")

    fun parse(raw: List<String>, w: List<String>, now: LocalDateTime): Command? {
        val t = " " + w.joinToString(" ") + " "
        fun has(vararg s: String) = s.any { " $it" in t }
        fun any(vararg s: String) = w.any { x -> s.any { x.startsWith(it) } }
        fun rest(vararg drop: String, used: Set<Int> = emptySet()) = raw.filterIndexed { i, _ -> i !in used && w[i] !in drop }.joinToString(" ").trim(' ', ',', ':', '.', '?', '!')
        val asks = raw.last().endsWith("?") || w.any { it in setOf("nece", "necedir", "necedi", "neceyedir", "ne", "nedir", "nedi", "hansi", "qeder", "var", "varmi", "olacaq", "olacaqmi", "deyin", "de", "goster", "bax", "gosterin") || it.startsWith("necen") || it.startsWith("neced") || it.startsWith("neces") }
        val onPc = any("komputer", "noutbuk", "laptop", "pcde", "pcni")

        // ---- the computer, through the line between both ----
        if (onPc) {
            if (any("kilid")) return Command.PcDo("lock", "")
            if (any("sondur") && !any("musiqi", "mahni", "ses")) return Command.PcDo("off", "")
            if (any("yuxuya", "yatir", "yatsin", "yat")) return Command.PcDo("sleep", "")
            if (any("ses")) return Command.PcDo(if (has("bagla", "kes", "sondur", "sustur")) "mute" else if (any("artir", "qaldir", "ucalt", "coxalt")) "louder" else if (any("azalt", "endir", "al")) "quieter" else return null, "")
            if (SONG.any { s -> w.any { it.startsWith(s) } } || any("video")) return Command.PcDo(if (any("novbeti", "kec", "sonraki", "deyis")) "next" else if (any("evvelki")) "prev" else "pause", "")
            val at = w.indexOfFirst { it.startsWith("komputerde") || it.startsWith("noutbukda") || it == "pcde" }
            if (at >= 0 && w.last() in setOf("ac", "baslat", "acsana", "acarsan")) return rest("ac", "baslat", "acsana", "acarsan", "mene", used = setOf(at)).takeIf { it.isNotEmpty() }?.let { Command.PcDo("open", it) }
            return null
        }

        // ---- time ----
        if (w.size <= 5 && (has("saat nece") || t == " saat ")) return Command.Say("Saat %02d:%02d".format(now.hour, now.minute))
        val day = when { has("sabah") && !has("sabahin") -> 1L; has("birigun", "birisigun") -> 2L; has("dunen") -> -1L; else -> 0L }
        if (w.size <= 6 && w.none { it.startsWith("teqvim") } && (has("ayin nece") || has("tarix nece", "tarix ned") || has("hansi gundu", "hansi gundur", "gunlerden ne", "gunlerden hansi", "hefte nin nece", "heftenin nece", "heftenin hansi"))) return Command.Say(now.toLocalDate().plusDays(day).let { (if (day == 0L) "Bu gün " else if (day == 1L) "Sabah " else if (day == 2L) "Birigün " else "Dünən ") + date(it) })
        if (has("nece gun", "ne qeder", "ne qeder vaxt", "nece hefte") && any("qalib", "qaldi", "qalir", "var")) until(raw, w, now)?.let { return it }

        // ---- sums ----
        percent(raw, w)?.let { return it }

        // ---- money ----
        val sums = Num.all(raw, w); val coins = w.indices.filter { money(w[it]) != null }
        if (coins.isNotEmpty() && (coins.size > 1 || asks || any("mezenne", "kurs", "cevir")) && w.size <= 9 && !any("borc", "ver", "xercle", "maas")) {
            val from = money(w[coins.first()])!!; val to = coins.drop(1).firstNotNullOfOrNull { k -> money(w[k])?.takeIf { it != from } } ?: if (from == "AZN") "USD" else "AZN"
            return Command.Money(sums.firstOrNull { it.to <= coins.first() }?.value ?: 1.0, from, to)
        }
        if (w.size <= 4 && any("mezenne", "valyuta")) return Command.Money(1.0, "USD", "AZN")

        // ---- weather ----
        if (w.size <= 9 && (w.any { it == "hava" || it == "havasi" || it == "havalar" || it == "havani" || it == "temperatur" } && !has("hava alma", "hava hucum", "hava yolu", "hava liman") && (asks || w.size <= 3) && !any("suyun", "qaynama", "gunesin") || (any("yagis", "qar ", "kulek", "cetir") && any("yagacaq", "olacaq", "yagir", "yagar", "varmi", "goturum", "lazim")))) {
            val place = w.indices.firstOrNull { i -> w[i].length > 4 && !w[i].startsWith("hava") && raw[i].first().isLetter() && (w[i].endsWith("da") || w[i].endsWith("de") || w[i].endsWith("nin") || w[i].endsWith("nun")) && w[i] !in setOf("gunde", "seherde", "burada", "bizde", "colde", "axsamda") && When.find(listOf(w[i]), now) == null }
            return Command.Weather(place?.let { city(raw[it]) } ?: "", if (has("hefte", "heftelik", "gelen gunler", "nece gun")) 6 else day.toInt().coerceAtLeast(0))
        }

        // ---- sound, screen, battery ----
        if (any("batareya", "zaryadka", "zaryad", "enerji", "sarj") && (asks || w.size <= 2 || any("qalib")) && w.size <= 6) return Command.Battery
        if (any("parlaq", "isiqlig") || (has("ekran") && any("isiq", "qaranliq", "isiqlandir"))) return Command.Bright(sums.firstOrNull()?.value?.toInt()?.takeIf { it in 0..100 }, if (any("azalt", "endir", "qaranliq", "sal", "asagi")) -1 else if (any("maksimum", "sona", "axira")) 9 else 1)
        if (w.any { it == "ses" || it == "sesi" || it == "sesini" || it == "sesin" } && w.size <= 7 && w.none { it == "mesaj" || it == "yaz" }) {
            val n = sums.firstOrNull()?.value?.toInt()?.takeIf { it in 0..100 }
            if (any("artir", "qaldir", "ucalt", "coxalt", "maksimum", "axira", "sona", "azalt", "endir", "yarisi") || n != null || has("sesi bagla", "sesini bagla", "sesi kes", "sesini kes", "sesi ac", "sesini ac", "sesi al", "sesi tam", "sesini tam"))
                return Command.Volume(if (any("maksimum", "axira", "sona") || has("sesi tam", "sesini tam")) 100 else if (any("yarisi")) 50 else if (has("sesi bagla", "sesini bagla", "sesi kes", "sesini kes")) 0 else n, if (any("azalt", "endir", "al")) -1 else 1)
        }

        // ---- music ----
        val song = w.any { x -> SONG.any { x.startsWith(it) } }
        if (w.size <= 5 && (song || w.size <= 3)) {
            if ((song || w.size <= 2) && (any("novbeti") || has("sonraki")) && w.none { it.startsWith("ders") || it.startsWith("imtahan") || it.startsWith("gun") }) return Command.Media("next")
            if (song && any("evvelki")) return Command.Media("prev")
            if (song && any("saxla", "dayandir", "dayan", "kes", "sondur", "bagla", "pauza", "durdur")) return Command.Media("pause")
            if (song && any("deyis", "kec")) return Command.Media("next")
            if (song && (any("davam") || w.size <= 3 && any("oynat", "cal", "qoy", "baslat", "ac"))) return Command.Media("play")
            if (t == " pauza " || t == " davam ele " || t == " davam et ") return Command.Media(if (t == " pauza ") "pause" else "play")
        }
        // "Spotify-da Miri Yusif çal", "Rəqsanə mahnısını qoy"
        val play = w.indexOfLast { it in setOf("cal", "calsana", "calarsan", "oynat", "oxut", "sesindir", "sesletdir") || (it in setOf("qoy", "qoysana", "ac") && song) }
        if (play > 0 && w.none { it.startsWith("proqram") || it.startsWith("app") || it.startsWith("tetbiq") || it.startsWith("zeng") || it.startsWith("taymer") }) {
            val app = w.indices.firstOrNull { it < play && (w[it].startsWith("spotif") || w[it].startsWith("yutub") || w[it].startsWith("youtube") || w[it].startsWith("deezer")) }
            val what = raw.take(play).filterIndexed { i, _ -> i != app && w[i] !in setOf("mene", "bir", "music") && SONG.none { w[i].startsWith(it) } }.joinToString(" ").trim(' ', ',')
            if (what.isNotEmpty()) return Command.Play(what, app?.let { if (w[it].startsWith("y")) "YouTube" else if (w[it].startsWith("d")) "Deezer" else "Spotify" } ?: "")
        }

        // ---- lists ----
        list(raw, w)?.let { return it }

        // ---- the day ----
        if (w.size <= 7 && (t.endsWith(" ne vaxtdir ") || t.endsWith(" ne vaxtdi ") || t.endsWith(" ne zamandir ")) && any("imtahan", "ders", "gorus", "zacot", "kollokvium", "teqdimat", "bayram", "toy", "yarisma", "mehlet"))
            return Command.Until(raw.take(raw.size - 2).filter { Az.fold(it) != "menim" }.joinToString(" "))
        if (has("gunum nece", "gunume bax", "gunumu de", "bu gunu xulase", "gunun xulasesi", "gundelik xulase", "brifinq", "seher xulasesi", "gun xulasesi", "gunum haqqinda") || t == " xulase " || t == " xulase ver ") return Command.Brief
        if (w.none { it == "yadima" || (it.endsWith("im") && it.startsWith("gey")) || it == "edim" || it.startsWith("xatirlat") || it.startsWith("unut") } && any("teqvim", "cedvel", "gorus", "isim", "isler", "neyim", "derslerim", "dersim") && has("neyim var", "ne isim", "ne var", "isim var", "dersim var", "gorusum var", "nece ders", "hansi ders", "teqvimde", "teqvimime bax", "teqvimimde", "ne islerim", "gorusler")) {
            val at = When.find(w, now)?.at?.toLocalDate(); return Command.Agenda((at?.let { ChronoUnit.DAYS.between(now.toLocalDate(), it).toInt() } ?: day.toInt()).coerceIn(0, 60)) }
        if (t == " bu gun ne var " || t == " sabah ne var " || t == " bu gun neyim var ") return Command.Agenda(day.toInt())
        if (w.any { it.startsWith("teqvime") } && any("yaz", "elave", "qeyd", "sal", "qoy")) {
            val f = When.find(w, now); return Command.Event(rest("teqvime", "teqvimime", "yaz", "elave", "ele", "et", "qeyd", "sal", "qoy", "ki", "mene", used = f?.used.orEmpty()).replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }, f) }

        // ---- ways, search, pages of the settings, camera ----
        val to = w.indexOfFirst { it in setOf("yol", "yolu", "marsrut", "naviqasiya") }
        if (has("en yaxin ") && w.size <= 7 && w.none { it.startsWith("dost") || it.startsWith("dosdum") }) return Command.Search(rest("en", "yaxin", "harada", "haradadir", "hardadi", "haradadi", "hardadir", "goster", "tap", "mene", "bir", "var", "hara", "burada", "buralarda"), "xəritə")
        if (to >= 0 && any("goster", "ac", "qur", "ver", "cek", "nece") || has("nece gedim", "nece gede bil", "nece cat")) {
            val p = rest("yol", "yolu", "marsrut", "naviqasiya", "goster", "ac", "qur", "ver", "cek", "mene", "nece", "gedim", "gede", "bilerem", "catim", "gedirler", "apar", "piyada", "masinla", "qeder"); if (p.isNotEmpty()) return Command.Route(p) }
        val find = w.indexOfFirst { it.startsWith("axtar") || it == "qugulla" || it == "googlela" }
        if (find >= 0) { val where = if (any("yutub", "youtube")) "YouTube" else ""
            val q = raw.filterIndexed { i, _ -> i != find && w[i] !in setOf("internetde", "googleda", "qugulda", "googlede", "netde", "mene", "ver", "ele", "et", "bir", "ki") && !w[i].startsWith("yutub") && !w[i].startsWith("youtube") }.joinToString(" ").trim(' ', ',', ':'); if (q.isNotEmpty()) return Command.Search(q, where) }
        if (w.size <= 5 && (any("selfi") || (any("sekil") && any("cek") && !any("goster")))) return Command.Camera(any("selfi") || any("qabaq", "on"))
        if (w.size <= 5 && any("video") && w.any { it == "cek" || it == "cekim" || it == "cekek" }) return Command.Camera(false, true)
        if (w.size <= 6 && (any("ayar", "parametr", "setting") || w.last() in setOf("ac", "yandir", "sondur", "bagla", "qos", "acsana")))
            PAGES.firstOrNull { (k, _) -> if (' ' in k) has(k) else w.any { it.startsWith(k) } }?.let { (k, v) -> if (any("ayar", "parametr", "setting") || v in setOf("WIFI", "BLUETOOTH", "AIRPLANE", "LOCATION", "NFC", "HOTSPOT")) return Command.Setting(v, k) }

        // ---- words ----
        val tongue = w.indices.firstOrNull { LANGS.any { l -> w[it].startsWith(l.first) } && (w[it].endsWith("ce") || w[it].endsWith("ca") || w[it].endsWith("cede") || w[it].endsWith("dilinde") || w[it].endsWith("dilne") || w[it].endsWith("ceye") || w[it].endsWith("caya")) }
        if (tongue != null && (any("cevir", "tercume") || has("nece deyil", "ne demek", "nece dey", "nece olur", "nece yazilir"))) {
            val x = rest("cevir", "tercume", "ele", "ele:", "et:", "et", "mene", "bunu", "nece", "deyilir", "deyilir?", "deyirler", "demekdir", "ne", "olur", "yazilir", "sozu", "sozunu", "cumlesini", "dilinde", "dilne", "cevirsene", used = setOf(tongue)); return Command.Translate(x, LANGS.first { w[tongue].startsWith(it.first) }.second) }

        // ---- what it knows ----
        if (w.size <= 7 && (has("meni nece taniyirsan", "meni taniyirsan", "haqqimda ne bilirsen", "haqqimda neler bilirsen", "men kimem nedir", "menim haqqimda", "haqqimda ne yad"))) return Command.Know
        if (w.size <= 6 && has("ne oyrenmisen", "neler oyrenmisen", "ne oyrendin")) return Command.Learned
        return null
    }

    fun turns(w: List<String>) = w.take(3).any { x -> LANGS.any { x.startsWith(it.first) } } && w.take(5).any { it.startsWith("cevir") || it.startsWith("tercume") }
    private val LANGS = listOf("ingilis" to "ingilis", "rus" to "rus", "turk" to "türk", "alman" to "alman", "fransiz" to "fransız", "ispan" to "ispan", "ereb" to "ərəb", "azerbaycan" to "Azərbaycan", "italyan" to "italyan", "koreya" to "koreya", "yapon" to "yapon", "cin" to "çin")

    /** "Gəncədə" → "Gəncə", "Bakının" → "Bakı" */
    private fun city(r: String): String { val x = r.trim(',', '.', '?'); return listOf("nın", "nin", "nun", "nün", "dakı", "dəki", "da", "də", "de").firstOrNull { x.lowercase().endsWith(it) && x.length - it.length >= 3 }?.let { x.dropLast(it.length) }?.trimEnd('-', '\'') ?: x }

    private fun until(raw: List<String>, w: List<String>, now: LocalDateTime): Command? {
        val t = " " + w.joinToString(" ") + " "; val today = now.toLocalDate()
        fun left(d: LocalDate, name: String): Command { val n = ChronoUnit.DAYS.between(today, d); return Command.Say(if (n == 0L) "$name bu gündür" else "$name $n gün qalıb") }
        if (" yeni il" in t) return left(LocalDate.of(today.year + 1, 1, 1), "Yeni ilə")
        if (" novruz" in t) return left(LocalDate.of(today.year, 3, 20).let { if (it < today) it.plusYears(1) else it }, "Novruza")
        // "yanvarın 9-una": the day after its month.
        val m = w.indices.firstOrNull { i -> MONTHS.any { w[i].startsWith(Az.fold(it)) } }; val num = m?.let { i -> listOfNotNull(w.getOrNull(i + 1), w.getOrNull(i - 1)).firstNotNullOfOrNull { Regex("^\\d{1,2}").find(it)?.value?.toInt() } }
        if (m != null && num != null && num in 1..31) { val k = MONTHS.indexOfFirst { w[m].startsWith(Az.fold(it)) }; try { val d = LocalDate.of(today.year, k + 1, num).let { if (it < today) it.plusYears(1) else it }; return left(d, "$num ${MONTHS[k]}" + if (k == 3) "ə" else "a") } catch (_: java.time.DateTimeException) {} }
        val at = When.find(w, now)
        if (at == null) { val x = raw.filterIndexed { i, _ -> w[i] !in setOf("nece", "gun", "qalib", "qaldi", "qalir", "var", "ne", "qeder", "vaxt", "hefte", "daha", "hele", "menim") }.joinToString(" ").trim('?', ' ', ','); return if (x.length > 2) Command.Until(x) else null }
        val day = raw.filterIndexed { i, _ -> i in at.used }.joinToString(" ").trimEnd('?', ',')
        return if (at.at.toLocalDate() == today) null else left(at.at.toLocalDate(), day.replaceFirstChar { it.uppercase() })
    }

    /** "200-ün 15 faizi", "350 manata 20 faiz endirim" */
    private fun percent(raw: List<String>, w: List<String>): Command? {
        val p = w.indexOfFirst { it.startsWith("faiz") }; if (p < 1) return null
        val n = Num.all(raw, w); val r = n.firstOrNull { it.to == p } ?: return null; val whole = n.firstOrNull { it !== r } ?: return null
        val part = whole.value * r.value / 100
        return Command.Say(if (w.any { it.startsWith("endirim") || it.startsWith("cix") }) Num.say(whole.value - part) + ", endirim " + Num.say(part) else if (w.any { it.startsWith("elave") || it.startsWith("artir") || it == "ustegel" }) Num.say(whole.value + part) else Num.say(part))
    }

    private fun list(raw: List<String>, w: List<String>): Command? {
        val i = w.indexOfFirst { it.startsWith("siyahi") || it.startsWith("spisok") }; if (i < 0) return null
        if (w.any { it.startsWith("bosalt") || it.startsWith("temizle") }) return Command.Shop(emptyList(), 0)
        val verb = w.indexOfFirst { it in setOf("yaz", "elave", "sal", "at", "qoy", "qeyd") }; val drop = w.indexOfFirst { it in setOf("sil", "cixar", "cix", "aldim", "goturdum", "silersen") }
        val words = raw.filterIndexed { k, _ -> k != i && k != verb && k != drop && w[k] !in setOf("alis", "alisveris", "bazar", "bazarliq", "ele", "et", "mene", "dan", "ki", "menim", "market") }.joinToString(" ").trim(' ', ',', ':')
        if (verb < 0 && drop < 0) return if (w.size <= 6) Command.Shop(emptyList(), 2) else null
        val things = words.split(Regex("\\s*,\\s*|\\s+(?:və|ve|bir də|həm də)\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
            .map { x -> val l = x.split(' ').toMutableList(); val last = l.last(); for (e in listOf("nü", "nu", "ni", "nı", "ü", "u", "i", "ı")) if (drop >= 0 && last.lowercase().endsWith(e) && last.length - e.length >= 3) { l[l.lastIndex] = last.dropLast(e.length); break }; l.joinToString(" ") }
        return if (things.isEmpty()) Command.Shop(emptyList(), 2) else Command.Shop(things, if (drop >= 0) -1 else 1)
    }

    /** "hər gün", "hər cümə", "iş günləri": what the reminder repeats on, as days of the week 1..7; and the words it took. */
    fun every(w: List<String>): Pair<String, Set<Int>>? {
        val i = w.indexOf("her"); val t = w.joinToString(" ")
        if (i >= 0) {
            val n = w.getOrNull(i + 1) ?: return null
            if (n == "gun" || n == "gunu" || n == "seher" || n == "axsam" || n == "gece") return "1234567" to if (n.startsWith("gun")) setOf(i, i + 1) else setOf(i)
            val two = n + " " + w.getOrNull(i + 2).orEmpty()
            when { two.startsWith("bazar ertesi") -> return "1" to setOf(i, i + 1, i + 2); two.startsWith("cersenbe axsami") -> return "2" to setOf(i, i + 1, i + 2); two.startsWith("cume axsami") -> return "4" to setOf(i, i + 1, i + 2) }
            val d = when { n.startsWith("cersenbe") -> "3"; n.startsWith("cume") -> "5"; n.startsWith("senbe") -> "6"; n.startsWith("bazar") -> "7"; else -> return null }
            return d to (setOf(i, i + 1) + if (w.getOrNull(i + 2) == "gunu") setOf(i + 2) else emptySet())
        }
        val k = Regex("(^| )(is|hefte ici) gunleri").find(t) ?: return null
        val first = t.substring(0, k.range.first).split(' ').count { it.isNotEmpty() }
        return "12345" to (first until first + k.value.trim().split(' ').size).toSet()
    }

    /** The next time a repeating thing comes, after [at]. */
    fun next(at: LocalDateTime, days: String, now: LocalDateTime): LocalDateTime { var d = at; do d = d.plusDays(1) while (('0' + d.dayOfWeek.value) !in days || d <= now); return d }
    fun first(at: LocalDateTime, days: String): LocalDateTime { var d = at; while (('0' + d.dayOfWeek.value) !in days) d = d.plusDays(1); return d }
    fun sayDays(days: String) = when (days) { "1234567" -> "hər gün"; "12345" -> "iş günləri"; else -> days.map { "hər " + DAYS[it - '1'] }.joinToString(", ") }
}
