package com.cahangir.asistan

import com.cahangir.asistan.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private fun p(s: String) = Commands.parse(s)

    @Test fun `calls`() {
        assertEquals(Command.Call("Anama"), p("Anama zəng elə"))
        assertEquals(Command.Call("Camala"), p("Cahangir, zəhmət olmasa Camala zəng vur"))
        assertEquals(Command.Call("Elvin müəllimə"), p("Elvin müəllimə zəng et"))
        assertEquals(Command.Call("Tərlanı"), p("Tərlanı yığ"))
        assertEquals(Command.Call("anama"), p("zəng elə anama"))
        assertEquals(Command.Call("Anama"), p("Anama zəng aç"))
        assertEquals(Command.Call("anama"), p("anama zeng ele"))
        assertEquals("0501234567", (p("050 123 45 67 zəng elə") as Command.Call).number)
    }

    @Test fun `messages keep their own words`() {
        assertEquals(Command.Message("Camala", "10 dəqiqəyə çatıram"), p("Camala yaz ki, 10 dəqiqəyə çatıram"))
        assertEquals(Command.Message("anama", "Zəng edəcəm"), p("WhatsApp-dan anama yaz ki zəng edəcəm"))
        assertEquals(Command.Message("Anama", "Gecikirəm"), p("Anama de ki, gecikirəm"))
        assertEquals(Command.Message("Nigara", "Gecikirəm"), p("Nigara mesaj göndər ki gecikirəm"))
        assertEquals(Command.Message("Camala", "Faylı göndərsin"), p("Camala vatsapdan mesaj yaz ki faylı göndərsin"))
        assertEquals(Command.Message("Camala", "İndi gəlirəm"), p("Camala yaz indi gəlirəm"))
        assertEquals(Command.Message("Camala", ""), p("Camala mesaj yaz"))
        assertEquals(Command.Message("Camala", "Gəlirəm"), p("Camala gəlirəm yaz"))
        assertEquals(Command.Message("anama", "Məni 7-də oyat"), p("anama yaz ki məni 7-də oyat"))
    }

    @Test fun `hurried typing and words run together`() {
        for (s in listOf("camala yazki salam", "camala yazkı salam", "camala yaz kı salam", "camala yaz ke salam", "camala yaz salam", "camala yaz:salam", "camala yazki, salam", "camala deki salam", "camala dəki salam", "camala de ki salam", "camala de salam",
            "camala salam de", "camala salam yaz", "camala yazz ki salam", "camalayaz ki salam", "camalayazki salam", "camala mesac yaz salam", "camala mesaj yazki salam", "camala msj at salam", "camala sms yaz ki salam", "camala mesaj gondər ki salam", "camala mesaj göndar salam",
            "camala salam gonderki", "camala vatsapda yazki salam", "vatsapda camala yazki salam", "yaz camala salam", "yaz camala ki salam", "mesaj at camala ki salam", "mesaj yaz camala salam", "camala soyle ki salam", "camala yazarsanki salam", "camala çatdırki salam"))
            assertEquals(s, Command.Message("camala", "Salam"), p(s))
        for (s in listOf("camala zengele", "camala zəng ələ", "camala zenk ele", "camala zenq vur", "camala zeng", "camalazengele", "camala zəngəlo", "zeng et camala", "zengele camala")) assertEquals(s, Command.Call("camala"), p(s))
        assertEquals(Command.Message("camal", "Salam"), p("camal yazki salam"))
        assertEquals(Command.Call("camal"), p("camalla danismaq isteyirem"))
        for (s in listOf("nə qaçırmışam", "ne qacirmisam", "neqacirmisam", "ne qacrmisam", "mənə de ki nə qaçırmışam")) assertEquals(s, Command.Missed, p(s))
        for (s in listOf("derse baslayiram", "dersebaslayiram", "dərsə başlıram", "ders rejimi")) assertEquals(s, Command.Study(null), p(s))
        for (s in listOf("yadinda saxla açar şkafdadır", "yadindasaxla açar şkafdadır", "yadında saxlaki açar şkafdadır", "yadimda saxla açar şkafdadır")) assertEquals(s, Command.Remember("Açar şkafdadır"), p(s))
        for (s in listOf("5 deqiqeden sonra xatirlatki cay", "5 deqiqeden sonra xatirlad cay", "xatrlat 5 deqiqeden sonra cay", "5 deqiqeden sonra de cay")) assertEquals(s, "Cay", (p(s) as Command.Remind).text)
        for (s in listOf("instagram", "instagrama bax", "instagrami ach", "instagrami acc")) assertEquals(s, "Instagram", app(s))
        assertEquals(Command.Timer(600), p("10 deqiqe taymr qoy")); assertEquals(Command.Torch(true), p("feneryandir")); assertEquals(Command.FromPc("fizikani"), p("kampyuterden fizikani getir"))
        assertEquals(Command.Message("camala", "10 dəqiqəyə çatıram"), p("10 dəqiqəyə çatıram camala yaz"))
        // The message's own words stay as they are.
        assertEquals(Command.Message("camala", "Vatsapa baxsın"), p("camala yaz ki vatsapa baxsın"))
        assertEquals(Command.Message("camala", "Anama deki mesac yazsın"), p("camala yaz ki anama deki mesac yazsın"))
        for (s in listOf("evde deyilem", "salam necesen", "camal kimdir", "niyaz", "piyaz")) assertTrue(s, p(s).let { it is Command.Unknown || it is Command.Recall })
    }

    @Test fun `apps and small things`() {
        assertEquals(Command.Open("WhatsApp-ı"), p("WhatsApp-ı aç"))
        assertEquals(Command.Open("instaqramı"), p("mənə instaqramı aç"))
        assertEquals(Command.Open("kameranı"), p("kameranı işə sal"))
        assertEquals(Command.Open("YouTube-a"), p("YouTube-a gir"))
        assertEquals(Command.Timer(600), p("10 dəqiqəlik taymer qoy"))
        assertEquals(Command.Timer(900), p("on beş dəqiqə taymer qur"))
        assertEquals(Command.Alarm(7, 30), p("saat 7:30-a zəngli saat qoy"))
        assertEquals(Command.Alarm(7, 0), p("məni yeddidə oyat"))
        assertEquals(Command.Torch(true), p("fənəri yandır"))
        assertEquals(Command.Torch(false), p("fənəri söndür"))
        assertTrue(p("sabah hava necə olacaq") is Command.Unknown)
        assertTrue(p("") is Command.Unknown)
    }

    private val apps = listOf("WhatsApp", "WhatsApp Business", "Instagram", "YouTube", "YouTube Music", "Google Maps", "Maps Me", "Camera", "Birbank", "Cahangir").map { it to it }
    private fun app(s: String) = Apps.find((p(s) as Command.Open).app, apps)?.second

    @Test fun `finds the app`() {
        assertEquals("WhatsApp", app("WhatsApp-ı aç")); assertEquals("WhatsApp", app("vatsapı aç"))
        assertEquals("Instagram", app("İnstaqramı aç")); assertEquals("YouTube", app("yutuba gir"))
        assertEquals("YouTube Music", app("YouTube Music-i aç")); assertEquals("Camera", app("kameranı işə sal"))
        assertEquals("Birbank", app("birbankı aç")); assertEquals("Google Maps", app("Google Maps-i aç"))
        assertNull(Apps.find("Netflix-i", apps))
    }

    private val book = listOf(Person(1, "Mamam", "+994501112233"), Person(2, "Camal Usta", "0502223344"), Person(3, "Kamal", "0503334455"),
        Person(4, "Aysel İş", "0504445566"), Person(5, "Aysel Qonşu", "0505556677"), Person(6, "Ana Mariya", "0506667788"), Person(7, "Elvin Müəllim", "0507778899"))
    private fun who(s: String, mem: Map<String, Person> = emptyMap()) = People.find(s, mem, book)

    @Test fun `finds the person`() {
        assertEquals("Mamam", (who("anama") as People.Found.One).person.name)
        assertEquals("Camal Usta", (who("Camala") as People.Found.One).person.name)
        assertEquals("Elvin Müəllim", (who("Elvin müəllimə") as People.Found.One).person.name)
        assertEquals(2, (who("Ayselə") as People.Found.Some).people.size)
        assertEquals(People.Found.None, who("qardaşıma"))
        assertEquals(People.Found.None, who("Tərlana"))
        // One letter off is only offered.
        assertTrue(who("Jamala") is People.Found.Some)
    }

    @Test fun `remembers a name in every form`() {
        val zaur = Person(9, "Zaur 2", "0509998877")
        val mem = People.keys("qardaşıma").associateWith { zaur }
        for (s in listOf("qardaşıma", "qardaşımı", "qardaşım", "Qardaşıma")) assertEquals(zaur, (who(s, mem) as People.Found.One).person)
        // A remembered name wins over the phone book.
        assertEquals(zaur, (who("Camalı", People.keys("Camala").associateWith { zaur }) as People.Found.One).person)
        assertEquals("ana", People.label("Anama")); assertEquals("camal", People.label("Camala"))
        assertEquals("qardaş", People.label("qardaşıma"))
    }

    @Test fun `search in the list`() {
        assertEquals(listOf("Aysel İş", "Aysel Qonşu"), People.search("ays", book).map { it.name })
        assertEquals(listOf("Aysel Qonşu"), People.search("qonsu aysel", book).map { it.name })
        assertEquals(listOf("Kamal"), People.search("3334", book).map { it.name }); assertEquals(book.size, People.search("", book).size)
    }

    @Test fun `whatsapp numbers`() {
        assertEquals("994501234567", People.whatsApp("050 123 45 67")); assertEquals("994501234567", People.whatsApp("+994 50 123-45-67"))
        assertEquals("905321234567", People.whatsApp("0090 532 123 45 67")); assertNull(People.whatsApp("112"))
    }

    @Test fun `the number spells the name`() {
        val keys = listOf("ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ")
        assertEquals(Motion.NUMBER, Motion.NAME.map { c -> '2' + keys.indexOfFirst { c in it } }.joinToString(""))
    }

    @Test fun `the opening never jumps`() {
        val at = Motion.Place(384.0, 832.0, 192.0, 262.0, 111.0, 391.0)
        var last = Motion.frame(1.6, at)
        var t = 1.6
        while (t < 4) {
            t += 1 / 120.0
            val f = Motion.frame(t, at)
            assertTrue("line at $t", kotlin.math.hypot(f.mx - last.mx, f.my - last.my) < 9 && kotlin.math.abs(f.half - last.half) < 12)
            assertTrue("ball at $t", kotlin.math.hypot(f.dx - last.dx, f.dy - last.dy) < 9)
            last = f
        }
        assertEquals(192.0 + 111, last.dx, .01); assertEquals(262.0, last.dy, .01); assertEquals(1 / 111.0, last.k, 1e-9)
    }

    private fun end(words: List<Pair<Long, String>>, stopped: (Ending, Long) -> Unit = { _, _ -> }): Pair<Ending.Act, Long> {
        val e = Ending(0); var t = 0L
        while (true) {
            words.filter { it.first == t }.forEach { e.words(it.second, t) }
            val a = e.next(t)
            if (a == Ending.Act.STOP) { e.stopped(t); stopped(e, t) } else if (a != Ending.Act.WAIT) return a to t
            t += 100
        }
    }

    @Test fun `a sentence ends by itself when the recognizer stays silent`() {
        val said = listOf(500L to "Mamama", 900L to "Mamama zəng", 1300L to "Mamama zəng elə")
        assertEquals(Ending.Act.TAKE to 2900L, end(said))
        // A pause after the name alone does not cut the sentence.
        assertEquals(Ending.Act.TAKE to 4100L, end(listOf(500L to "Mamama", 2100L to "Mamama zəng", 2500L to "Mamama zəng elə")))
        assertEquals(Ending.Act.NOTHING to Ending.SILENCE, end(emptyList()))
    }

    @Test fun `a noisy room does not hold it open`() {
        val e = Ending(0); var t = 0L
        e.level(-2f, 0); e.words("mamama zəng elə", 0)
        while (e.next(t) == Ending.Act.WAIT) { t += 100; e.level(9f, t) }
        assertEquals(2400L, t)
    }

    @Test fun `mamama`() {
        for (n in listOf("Mamam", "Mama", "Ana", "Anam ❤")) assertEquals(n, (People.find((p("Mamama zəng elə") as Command.Call).who, emptyMap(), listOf(Person(1, n, "050"), Person(2, "Camal", "051"))) as People.Found.One).person.name)
        assertEquals("mamama zəng elə", Commands.best(listOf("mama zanbaq gələ", "mamama zəng elə")) { true })
        assertEquals("camala zəng elə", Commands.best(listOf("camada zəng elə", "camala zəng elə")) { it is Command.Call && it.who == "camala" })
        assertEquals("sabah hava", Commands.best(listOf("sabah hava"), { true }))
    }

    @Test fun `asks who wrote`() {
        fun i(s: String) = (p(s) as Command.Inbox).let { it.app to it.who }
        assertEquals("" to "", i("Kim yazıb?"))
        assertEquals("WhatsApp" to "", i("WhatsApp-da mənə kim yazıb"))
        assertEquals("Instagram" to "", i("İnstaqramda kim yazıb"))
        assertEquals("" to "Anam", i("Anam nə yazıb"))
        assertEquals("" to "", i("yeni mesaj var?"))
        assertEquals("" to "", i("mesajları oxu"))
        assertEquals("Instagram" to "", i("instagramda yeni bildiriş varmı"))
        assertTrue(p("Camala yaz ki, anam yazıb") is Command.Message)
        assertTrue(p("Camala mesaj yaz ki pul var") is Command.Message)
        assertTrue(p("Camala mesaj göndər, vaxtın var") is Command.Message)
    }

    private val notes = listOf(Note("WhatsApp", "Mamam", "", "haradasan", 10), Note("WhatsApp", "Mamam", "", "zəng elə", 20), Note("Instagram", "camal_23", "", "reels", 30),
        Note("WhatsApp", "Zaur", "636s", "dərs var?", 15), Note("WhatsApp", "Aysel", "636s", "yox", 16))

    @Test fun `says who wrote`() {
        val t = Inbox.talks(notes)
        assertEquals(listOf("camal_23", "Mamam", "636s"), t.map { it.name })
        assertEquals("camal_23, Mamam və 636s qrupu yazıb", Inbox.names(t))
        assertEquals("camal_23 və daha 2 söhbət yazıb", Inbox.names(t, 2))
        assertEquals("636s qrupunda yazıblar", Inbox.names(t.takeLast(1)))
        assertEquals("haradasan\nzəng elə", Inbox.read(t[1]))
        assertEquals("Zaur: dərs var?\nAysel: yox", Inbox.read(t[2]))
        assertEquals(listOf("Mamam"), Inbox.of("Anam", t, emptyMap(), listOf(Person(1, "Mamam", "050"))).map { it.name })
        assertEquals(listOf("636s"), Inbox.of("Zaur", t, emptyMap(), emptyList()).map { it.name })
        assertEquals("Camal", Inbox.plain("Camal (3 messages): ")); assertEquals("Camal (iş)", Inbox.plain("Camal (iş)"))
    }
}
