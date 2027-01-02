package com.cahangir.asistan

import com.cahangir.asistan.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class LaterTest {
    private val now = LocalDateTime.of(2027, 1, 1, 18, 40) // Friday
    private fun p(s: String) = Commands.parse(s, now)
    private fun at(s: String) = When.find(Az.words(s).map(Az::fold), now)?.at?.toString()

    @Test fun moments() {
        assertEquals("2027-01-02T00:00", at("00:00-da"))
        assertEquals("2027-01-02T03:55", at("saat 3:55-də"))
        assertEquals("2027-01-02T09:00", at("sabah 9-da"))
        assertEquals("2027-01-02T15:00", at("sabah saat 3-də"))
        assertEquals("2027-01-01T20:00", at("axşam 8-də"))
        assertEquals("2027-01-01T20:00", at("səkkizdə"))
        assertEquals("2027-01-01T18:50", at("10 dəqiqədən sonra"))
        assertEquals("2027-01-01T18:55", at("on beş dəqiqədən sonra"))
        assertEquals("2027-01-01T19:10", at("yarım saatdan sonra"))
        assertEquals("2027-01-01T20:40", at("iki saatdan sonra"))
        assertEquals("2027-01-02T00:00", at("gecə yarısı"))
        assertEquals("2027-01-05T09:30", at("5 yanvarda 09:30-da"))
        assertEquals("2027-03-08T09:00", at("8 mart səhər"))
        assertEquals("2027-01-04T20:30", at("bazar ertəsi axşam 8:30-da"))
        assertEquals("2027-01-02T00:30", at("gecə 12:30-da"))
        assertEquals("2027-01-02T01:00", at("gecə 1-də"))
        assertEquals("2027-01-01T23:30", at("23 30-da"))
        assertNull(at("anama yaz ki gəlirəm")); assertNull(at("Camala iki çörək al"))
    }

    private fun m(s: String) = (p(s) as Command.Message).let { Triple(it.who, it.text, it.at?.at?.toString()?.drop(5)) }
    @Test fun `messages for later`() {
        assertEquals(Triple("Camala", "Ad günün mübarək", "01-02T00:00"), m("00:00-da Camala yaz ki, ad günün mübarək"))
        assertEquals(Triple("Zaura", "Oyan", "01-02T03:55"), m("saat 3:55-də Zaura mesaj at ki oyan"))
        assertEquals(Triple("Camala", "Ad günün mübarək", "01-02T00:00"), m("Camala 00:00-da bunu yaz ad günün mübarək"))
        assertEquals(Triple("Camala", "5-də gəl", null), m("Camala yaz ki, 5-də gəl"))
        assertEquals(Triple("Camala", "", "01-02T09:00"), m("sabah 9-da Camala mesaj yaz"))
        assertEquals(Triple("anama", "Gecikirəm", "01-01T18:50"), m("10 dəqiqədən sonra anama yaz ki gecikirəm"))
        assertEquals(Command.Reply("Gəlirəm"), p("yaz ki, gəlirəm")); assertEquals(Command.Reply("Yoldayam"), p("de ki yoldayam"))
        assertEquals(Command.Reply("Olar"), p("cavab yaz ki olar"))
    }

    @Test fun `the rest`() {
        assertEquals(Command.Remember("Kitabı Camala verdim"), p("Yadında saxla, kitabı Camala verdim"))
        assertEquals(Command.Remember("Kitabı Camala verdim"), p("yadında saxla ki kitabı Camala verdim"))
        assertEquals(Command.Recall("kitab kimdədir"), p("kitab kimdədir"))
        assertEquals(Command.Recall("açar haradadır?"), p("açar haradadır?"))
        assertEquals(Command.Wait("Camal"), p("Camal yazanda mənə de")); assertEquals(Command.Wait("anam"), p("anam yazsa mənə xəbər ver"))
        assertEquals(Command.Missed, p("Nə qaçırmışam?")); assertEquals(Command.Missed, p("nə var nə yox"))
        assertEquals(Command.Study(null), p("Dərsə başlayıram")); assertEquals(Command.Study(40), p("40 dəqiqə dərsə başlayıram")); assertEquals(Command.Study(60), p("1 saat dərs rejimi"))
        assertEquals(Command.StudyEnd, p("dərsi bitir"))
        assertEquals("2027-01-02T07:00", (p("gecən xeyrə, 7-də oyat") as Command.Night).at?.at.toString())
        assertEquals(Command.Views, p("YouTube-da neçə baxış var")); assertEquals(Command.Open("YouTube-u"), p("YouTube-u aç"))
        assertEquals(Command.FromPc("Fizika"), p("Fizika faylını kompüterdən gətir")); assertEquals(Command.FromPc("xətti cəbr"), p("kompüterdən xətti cəbr faylını göndər".replace("göndər", "gətir")))
        assertEquals(Command.Plans, p("gözləyən mesajları göstər"))
        (p("saat 8-də mənə xatırlat ki, dərmanı al") as Command.Remind).let { assertEquals("Dərmanı al", it.text); assertEquals("2027-01-01T20:00", it.at?.at.toString()) }
        (p("sabah 10-da zəngi xatırlat") as Command.Remind).let { assertEquals("Zəngi", it.text) }
        assertEquals(Command.Teach("evə gedirəm", listOf("mamama yaz ki çıxdım", "xəritəni aç")), p("evə gedirəm deyəndə mamama yaz ki çıxdım, sonra xəritəni aç"))
        assertEquals(Command.Message("Camala", "Dərsə başlayıram"), p("Camala yaz ki dərsə başlayıram"))
        assertEquals(Command.Message("Camala", "Nə qaçırmışam"), p("Camala yaz ki nə qaçırmışam"))
        assertEquals(Command.Weather("", 1), p("sabah hava necə olacaq"))
    }

    @Test fun `what the model says is checked`() {
        fun b(a: String, s: String) = Brain.command(a, s, now)
        assertEquals(Command.Remember("Zaurun mənə iyirmi manat borcu var"), b("REMEMBER|Zaur|iyirmi manat", "Zaurun mənə iyirmi manat borcu var yadda qalsın"))
        assertEquals(Command.Recall("pasportumu harada qoymuşdum"), b("REMEMBER|x", "pasportumu harada qoymuşdum"))
        assertEquals(Command.Alarm(7, 0), b("REMIND|oyadarsan|səhər 07:00", "mən yatıram səhər yeddidə oyadarsan"))
        assertEquals(Command.FromPc("fizika təqdimatı"), b("PC|fizika təqdimatı noutbukda qalıb onu mənə at", "fizika təqdimatı noutbukda qalıb onu mənə at"))
        assertNull(b("CALL|Nigar", "anamla danışmaq istəyirəm")); assertNull(b("ASK", "x")); assertNull(b("blah", "x"))
        assertEquals("2027-01-02T00:00", (b("MESSAGE|Nigar|Ad günün mübarək|00:00", "gecə on ikidə Nigarın ad günüdür təbrik elə") as Command.Message).at?.at.toString())
    }

    @Test fun `sums and small talk`() {
        assertEquals(Command.Say("60"), p("beş vur on iki neçə edir")); assertEquals(Command.Say("30"), p("120 böl 4")); assertEquals(Command.Say("2,5"), p("10 böl 4"))
        assertEquals(Command.Wait("Camal"), p("Camaldan mesaj gəlsə dərhal mənə bildir")); assertEquals(Command.Study(null), p("imtahana hazırlaşacağam heç kim narahat eləməsin"))
        assertEquals(Command.Views, p("videolarıma neçə adam baxıb")); assertEquals(Command.Plans, p("sabaha nə planlaşdırmışam"))
        assertEquals(Command.Recall("pasportumu harada qoymuşdum"), p("pasportumu harada qoymuşdum"))
        assertEquals("Camala", Az.dative("Camal")); assertEquals("Mamaya", Az.dative("Mama")); assertEquals("Nərminə", Az.dative("Nərmin"))
    }

    @Test fun `facts are found`() {
        val f = listOf(Fact("Kitabı Camala verdim", 1), Fact("Maşının açarı şkafdadır", 2), Fact("Kitabı Zaura verdim", 3))
        assertEquals("Kitabı Zaura verdim", Facts.find("kitab kimdədir", f).first().text); assertEquals("Maşının açarı şkafdadır", Facts.find("açar haradadır?", f).single().text); assertTrue(Facts.find("pasport haradadır", f).isEmpty())
    }

    @Test fun `more ways of saying it`() {
        assertEquals(Command.Wait("müəllim"), p("müəllim yazan kimi səs ver")); assertEquals(Command.Wait("Nigar"), p("Nigar cavab versə xəbərim olsun"))
        assertEquals(Command.Message("anama", "Çörək alacağam"), p("anama deyərsən çörək alacağam"))
        assertEquals(Command.Open("xəritəyə"), p("xəritəyə baxmaq lazımdır")); assertEquals(Command.Open("qalereyanı"), p("şəkillərimə baxım qalereyanı göstər"))
        (p("çay dəmləyirəm beş dəqiqədən sonra de") as Command.Remind).let { assertEquals("Çay dəmləyirəm", it.text); assertEquals("2027-01-01T18:45", it.at!!.at.toString()) }
        fun b(a: String, s: String) = Brain.command(a, s, now)
        assertEquals(Command.Timer(2400), b("TIMER|10", "qırx dəqiqəlik vaxt tut"))
        (b("REMEMBER", "axşam doqquzda televizorda futbol var qaçırmayım") as Command.Remind).let { assertEquals("Televizorda futbol var", it.text); assertEquals("2027-01-01T21:00", it.at!!.at.toString()) }
        assertEquals("2027-01-03T09:00", (b("REMEMBER", "bazar günü nənəmgilə getməliyəm yadımdan çıxmasın") as Command.Remind).at!!.at.toString())
        assertEquals(Command.Message("Camala", "Mən yoldayam on dəqiqəyə çatıram"), b("MESSAGE|Camala|on dəqiqəyə çatıram", "Camala bildir ki mən yoldayam on dəqiqəyə çatıram"))
    }

    @Test fun `said in other words still`() {
        assertEquals(Command.Call("qardaşıma"), p("qardaşıma telefon aç")); assertEquals(Command.Open("telefon"), p("telefon aç"))
        assertEquals(Command.Message("Zaura", "Pulu qaytarsın"), p("Zaura xatırlat ki pulu qaytarsın"))
        (p("mənə xatırlat ki sabah saat 10-da həkimə gedim") as Command.Remind).let { assertEquals("Həkimə gedim", it.text) }
        (p("bu axşam onda Camala at ki oyuna girsin") as Command.Message).let { assertEquals("Camala", it.who); assertEquals("Oyuna girsin", it.text); assertEquals("2027-01-01T22:00", it.at!!.at.toString()) }
        assertEquals(Command.Timer(2700), p("toyuğu sobaya qoydum qırx beş dəqiqə vaxt ver")); assertEquals(Command.Timer(1800), p("yarım saatlıq geri sayım başlat"))
        (p("sabah axşam zibili atmağı deyərsən mənə") as Command.Remind).let { assertEquals("Zibili atmağı", it.text); assertEquals("2027-01-02T20:00", it.at!!.at.toString()) }
        (p("sabah günorta ikidə kuryer gələcək xəbərdar elə məni") as Command.Remind).let { assertEquals("Kuryer gələcək", it.text); assertEquals("2027-01-02T14:00", it.at!!.at.toString()) }
        assertEquals(Command.Recall("dolabın kodu neçə idi"), p("dolabın kodu neçə idi"))
        assertEquals(Command.Remember("Çətirim Zaurgildə qalıb"), Brain.command("RECALL|Zaur", "çətirim Zaurgildə qalıb", now))
    }

    @Test fun `third round`() {
        assertEquals(Command.FromPc("cəbr mühazirəsini"), p("kompüterdən cəbr mühazirəsini göndər")); assertEquals("Camala", (p("Camala yaz ki kompüterdən göndər") as Command.Message).who)
        assertEquals(Command.Study(60), p("bir saat heç kim mənə mane olmasın")); assertEquals(Command.Wait("Camal"), p("Camaldan cavab gələn kimi de"))
        assertEquals("2027-01-02T06:30", (p("gecən xeyrə səhər altı yarımda durmalıyam") as Command.Night).at!!.at.toString())
        assertEquals("2027-01-01T20:30", (p("axşam saat 8 yarımda mənə dərsi xatırlat") as Command.Remind).at!!.at.toString())
        assertNull((p("çörəyi sobadan çıxarmalıyam unutdurma") as Command.Remind).at)
        assertEquals("2027-01-01T19:10", (p("yarım saatdan sonra mənə dərsi xatırlat") as Command.Remind).at!!.at.toString())
    }

    @Test fun `a moment is not a person`() {
        (p("2 deqiqeden sonra xatirlat ki derman al") as Command.Remind).let { assertEquals("Derman al", it.text); assertEquals("2027-01-01T18:42", it.at!!.at.toString()) }
        (p("2 dəqiqədən sonra Camala yaz ki gəlirəm") as Command.Message).let { assertEquals("Camala", it.who); assertEquals("2027-01-01T18:42", it.at!!.at.toString()) }
        (p("axşam 8-də Zaura xatırlat ki dərs var") as Command.Message).let { assertEquals("Zaura", it.who); assertEquals("2027-01-01T20:00", it.at!!.at.toString()) }
    }
}
