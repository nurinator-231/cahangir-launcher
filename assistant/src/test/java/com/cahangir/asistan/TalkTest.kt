package com.cahangir.asistan

import com.cahangir.asistan.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class TalkTest {
    private val now = LocalDateTime.of(2027, 1, 2, 18, 40)
    private fun p(s: String) = Commands.parse(s, now)
    private fun small(s: String) = Small.answer(Az.words(s).map(Az::fold), "Nurəli", 19, 0)

    @Test fun `greetings are answered, messages stay messages`() {
        for (s in listOf("salam", "Salam Cahangir", "salam necəsən", "necəsən bu gün", "sabahın xeyir", "çox sağ ol", "sağ ol kömək etdin", "afərin", "hələlik", "sən kimsən", "adın nədir", "mənim adım nədir", "mənə bir zarafat danış", "nə edirsən", "axşamın xeyir necəsən", "səni kim yaradıb")) { assertNotNull(s, small(s)); assertTrue(s, p(s) is Command.Unknown || p(s) is Command.Recall) }
        for (s in listOf("Camala salam de", "salam de Camala", "Zaura yaz ki sağ ol", "sabah imtahanım var", "Camal necədir", "bu gün çox yoruldum", "təyyarə necə uçur")) assertNull(s, small(s))
        assertTrue(p("Camala salam de") is Command.Message)
        assertFalse(small("hələlik")!!.stays)
    }

    @Test fun `time, sums, money`() {
        assertEquals(Command.Say("Saat 18:40"), p("saat neçədir"))
        assertEquals(Command.Say("Bu gün 2 yanvar, şənbə"), p("bu gün ayın neçəsidir")); assertEquals(Command.Say("Sabah 3 yanvar, bazar"), p("sabah hansı gündür"))
        assertEquals(Command.Say("Yeni ilə 364 gün qalıb"), p("yeni ilə neçə gün qalıb")); assertEquals(Command.Say("Novruza 77 gün qalıb"), p("Novruza nə qədər qalıb"))
        assertTrue(p("20 yanvara neçə gün qalıb").let { it is Command.Say && "18 gün" in it.text } || p("20 yanvara neçə gün qalıb") is Command.Unknown)
        assertEquals(Command.Say("30"), p("200-ün 15 faizi")); assertEquals(Command.Say("280, endirim 70"), p("350 manata 20 faiz endirim"))
        assertEquals(Command.Say("1 250"), p("yüz iyirmi beş vur on")); assertEquals(Command.Say("60"), p("beş vur on iki neçə edir"))
        assertEquals(Command.Money(100.0, "USD", "AZN"), p("100 dollar neçə manatdır")); assertEquals(Command.Money(50.0, "AZN", "TRY"), p("əlli manat neçə lirədir")); assertEquals(Command.Money(1.0, "EUR", "AZN"), p("avronun məzənnəsi")); assertEquals(Command.Money(3000.0, "RUB", "AZN"), p("üç min rubl neçə manat edir"))
        assertEquals(listOf(2500.0, 7.0), Num.all("iki min beş yüz yeddi".split(" ").dropLast(1) + listOf("və", "yeddi"), "iki min bes yuz ve yeddi".split(" ")).map { it.value })
        assertEquals("1 234 567,5", Num.say(1234567.5))
        assertTrue(p("Camal mənə əlli manat qaytarmalıdır qeyd elə") is Command.Remember)
    }

    @Test fun `weather, music, sound`() {
        assertEquals(Command.Weather("", 0), p("hava necədir")); assertEquals(Command.Weather("", 1), p("sabah hava necə olacaq")); assertEquals(Command.Weather("Gəncə", 0), p("Gəncədə hava necədir")); assertEquals(Command.Weather("", 1), p("sabah yağış yağacaq?")); assertEquals(Command.Weather("", 6), p("bu həftə hava necə olacaq"))
        assertTrue(p("bu gün hava soyuqdur") is Command.Unknown)
        assertEquals(Command.Media("next"), p("növbəti mahnı")); assertEquals(Command.Media("pause"), p("musiqini saxla")); assertEquals(Command.Media("play"), p("musiqi qoy")); assertEquals(Command.Media("next"), p("mahnını dəyiş"))
        assertEquals(Command.Play("Miri Yusif", "Spotify"), p("Spotify-da Miri Yusif çal")); assertEquals(Command.Play("Miri Yusif", ""), p("Miri Yusif mahnısı qoy"))
        assertEquals(Command.Volume(null, 1), p("səsi artır")); assertEquals(Command.Volume(50, 1), p("səsi 50 faiz elə")); assertEquals(Command.Volume(0, 1).to, (p("səsi bağla") as Command.Volume).to); assertEquals(-1, (p("səsi azalt") as Command.Volume).by)
        assertEquals(Command.Battery, p("batareya neçə faizdir")); assertEquals(-1, (p("ekranın parlaqlığını azalt") as Command.Bright).by)
        assertEquals("WIFI", (p("wifi ayarlarını aç") as Command.Setting).page); assertEquals("BLUETOOTH", (p("bluetooth-u aç") as Command.Setting).page)
        assertEquals(Command.Camera(true), p("selfi çək")); assertEquals(Command.Camera(false), p("şəkil çək")); assertTrue(p("mənə bir musiqi proqramı aç Spotify") is Command.Open); assertTrue(p("sabah on birdə bankla görüşüm var yadıma salarsan") is Command.Remind)
    }

    @Test fun `lists, calendar, repeating`() {
        assertEquals(Command.Shop(listOf("süd", "çörək"), 1), p("alış siyahısına süd və çörək yaz")); assertEquals(Command.Shop(emptyList(), 2), p("siyahıda nə var")); assertEquals(Command.Shop(listOf("süd"), -1), p("siyahıdan südü sil")); assertEquals(Command.Shop(emptyList(), 0), p("siyahını təmizlə"))
        assertEquals(Command.Agenda(1), p("sabah nəyim var")); assertEquals(Command.Agenda(0), p("bu gün təqvimdə nə var"))
        (p("təqvimə yaz sabah saat 10-da görüş") as Command.Event).let { assertEquals("Görüş", it.text); assertEquals(LocalDateTime.of(2027, 1, 3, 10, 0), it.at!!.at) }
        (p("hər gün səhər 9-da xatırlat ki, dərman al") as Command.Remind).let { assertEquals("1234567", it.every); assertEquals("Dərman al", it.text); assertEquals(LocalDateTime.of(2027, 1, 3, 9, 0), it.at!!.at) }
        (p("hər cümə axşamı saat 18:00-da xatırlat idman çantası") as Command.Remind).let { assertEquals("4", it.every); assertEquals(LocalDateTime.of(2027, 1, 7, 18, 0), it.at!!.at) }
        assertEquals(Command.Brief, p("günüm necədir")); assertEquals(Command.Route("28 May metrosuna"), p("28 May metrosuna yol göstər"))
        assertEquals(Command.Translate("sabah görüşərik", "ingilis"), p("sabah görüşərik ingiliscəyə çevir"))
        assertEquals(Command.PcDo("lock", ""), p("kompüteri kilidlə")); assertEquals(Command.PcDo("open", "chrome"), p("kompüterdə chrome aç")); assertEquals(Command.PcDo("pause", ""), p("kompüterdə musiqini saxla"))
        assertTrue(p("fizika faylını kompüterdən gətir") is Command.FromPc)
        assertEquals(Command.Know, p("haqqımda nə bilirsən"))
    }

    @Test fun `learns from a correction`() {
        assertEquals("Zaura yaz ki gəlmirəm", Lessons.correction("səhv başa düşdün, Zaura yaz ki gəlmirəm")); assertEquals("", Lessons.correction("səhv başa düşdün")); assertEquals("Camala zəng et", Lessons.correction("yox Camala zəng et dedim")); assertNull(Lessons.correction("yox sağ ol")); assertNull(Lessons.correction("Camala yaz ki səhv etdin"))
        val l = listOf(Lesson("Zaura ötür ki, gəlmirəm", "Zaura yaz ki, gəlmirəm", 1), Lesson("musiqi tətbiqini işə sal görüm", "Spotify aç", 2))
        assertEquals("Spotify aç", Lessons.same("Musiqi tətbiqini işə sal görüm!", l)!!.sentence)
        Lessons.alike("Camala ötür ki, dərsdəyəm", l) { p(it) }!!.let { assertFalse(it.sure); val c = p(it.sentence) as Command.Message; assertEquals("Camala", c.who); assertEquals("Dərsdəyəm", c.text) }
        assertNull(Lessons.alike("bu gün çox yoruldum", l) { p(it) })
        assertEquals(listOf("Zaura ötür ki, gəlmirəm = MESSAGE|Zaura|Gəlmirəm"), Lessons.examples("Ayselə ötür ki gəlirəm", l.take(1), { Brain.line(p(it)) }))
    }

    @Test fun `knows what was told, and not what must not be kept`() {
        assertEquals("Mən kompüter elmləri oxuyuram", Me.fact("bilirsən mən kompüter elmləri oxuyuram")); assertNotNull(Me.fact("ən çox futbol oynayıram")); assertNotNull(Me.fact("mənim itimin adı Tobidir")); assertNotNull(Me.fact("mən proqramçı olmaq istəyirəm"))
        for (s in listOf("mən nə oxuyuram", "bu gün çox yoruldum", "mənim kartımın nömrəsi 4169 7388 1234 5678", "mənim parolum salam123 dür", "mənim başım ağrıyır", "Camala yaz gəlirəm", "mən dərman içirəm")) assertNull(s, Me.fact(s))
        assertTrue(Private.holds("dolabın kodu 320")); assertFalse(Private.holds("kitabı Camala verdim"))
        val u = listOf(1L, 3L, 6L).map { Use("Spotify aç", it, 18) } + Use("Camala zəng et", 6, 18)
        assertEquals("Spotify aç", Habits.now(u, 8, 19)); assertNull(Habits.now(u, 8, 9)); assertNull(Habits.now(u + Use("Spotify aç", 8, 18), 8, 19)); assertNull(Habits.now(u, 40, 19))
    }

    @Test fun `talk never becomes an order`() {
        fun b(a: String, s: String) = Brain.command(a, s, now)
        assertNull("dostumla dalaşmışam", b("MESSAGE|dostum|dalaşmışam", "dostumla dalaşmışam")); assertNull("atam mənə hirslənib", b("MESSAGE|atam|hirslənib", "atam mənə hirslənib")); assertNull("Camal yaxşı oğlandır", b("MESSAGE|Camal|yaxşı oğlandır", "Camal yaxşı oğlandır")); assertNull("xətti cəbri necə öyrənim", b("STUDY|necə öyrənim", "xətti cəbri necə öyrənim")); assertNull("sabahkı imtahandan qorxuram", b("REMIND|imtahan|sabah", "sabahkı imtahandan qorxuram"))
        assertNotNull("Nigara de dərsə gəlmirəm bu gün", b("MESSAGE|Nigara|Dərsə gəlmirəm", "Nigara de dərsə gəlmirəm bu gün")); assertNotNull("anam bilsin ki yarım saata evdəyəm", b("MESSAGE|anam|yarım saata evdəyəm", "anam bilsin ki yarım saata evdəyəm")); assertNotNull("Aytənlə bir danışım", b("CALL|Aytən", "Aytənlə bir danışım")); assertNotNull("imtahana hazırlaşacağam heç kim narahat eləməsin", b("STUDY|45", "imtahana hazırlaşacağam heç kim narahat eləməsin"))
    }

    @Test fun `tells questions about the world from talk`() {
        for (s in listOf("Fransanın paytaxtı haradır", "Nizami Gəncəvi kimdir", "fotosintez nədir", "Bakının əhalisi neçə nəfərdir", "Ay Yerdən nə qədər uzaqdır", "Python dilini kim yaradıb", "Titanik nə vaxt batıb", "insan bədənində neçə sümük var")) assertTrue(s, Lookup.asks(s))
        for (s in listOf("necəsən bu gün", "xətti cəbri necə öyrənim", "sabahkı imtahandan qorxuram", "anama nə hədiyyə alım", "sən məni sevirsən", "bu gün nə bişirim", "həyatın mənası nədir səncə", "Camal yaxşı oğlandır", "qəhvə içim yoxsa çay")) assertFalse(s, Lookup.asks(s))
        val of = listOf(Lookup.Page("Süleyman və qoca əkinçi", "Böyük Azərbaycan şairi Nizami Gəncəvi tərəfindən yazılıb. Nizami Gəncəvi onu sonra dəyişib.", ""))
        assertEquals("Nizami Gəncəvi", Lookup.spelled("Nizami Gencevi", of)); assertNull(Lookup.spelled("Nizami Gəncəvi", of)); assertNull(Lookup.spelled("Sabir", of))
        assertEquals("Fransanın paytaxtı", Lookup.words("Fransanın paytaxtı haradır?")); assertNull(Lookup.answer("YOXDUR")); assertNull(Lookup.answer("Mətnə əsasən, bu məlumat verilmir.")); assertEquals("Paytaxtı Parisdir.", Lookup.answer("Mətnə əsasən, paytaxtı Parisdir."))
    }

    @Test fun smallThingsPeopleSay() {
        assertEquals(Command.Until("fizika imtahanına"), p("fizika imtahanına nə qədər qalıb")); assertEquals(Command.Say("1 010"), p("250 vur 4 üstəgəl 10")); assertEquals(Command.Say("14"), p("iki üstəgəl üç vur dörd"))
        assertEquals("Camala", (p("salam Camala yaz ki gəlirəm") as Command.Message).who); assertEquals(Command.FromPc(""), p("kompüterdən gələnlər")); assertEquals(Command.Search("aptek", "xəritə"), p("ən yaxın aptek haradadır"))
        assertEquals(Command.Wrong(""), p("düz deyil")); assertEquals("zaura zəng elə", Lessons.swap("yox Camala deyil zaura", "Camala zəng elə")); assertNull(Lessons.swap("yox bu düz deyil ona", "Camala zəng elə"))
        assertEquals(8, (p("hər bazar ertəsi 8-də xatırlat zibili at") as Command.Remind).at!!.at.hour); assertEquals(100, (p("səsi tam aç") as Command.Volume).to)
    }

    @Test fun likesOnlyWhenTheyHelp() {
        val f = listOf(Fact("Narıncı rəngi sevirəm", 1, true), Fact("Kompüter elmləri oxuyuram", 2, true))
        assertEquals(listOf("Kompüter elmləri oxuyuram"), Me.known("bu gün hava soyuqdur", f)); assertTrue("Narıncı rəngi sevirəm" in Me.known("hansı rəngdə kurtka alım", f))
        assertEquals("Salam!", Chat.tidy("Salam! \uD83D\uDE02"))
    }
}
