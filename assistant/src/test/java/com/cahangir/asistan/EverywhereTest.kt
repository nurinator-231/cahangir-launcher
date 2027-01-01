package com.cahangir.asistan

import com.cahangir.asistan.core.*
import org.junit.Assert.*
import org.junit.Test

class EverywhereTest {
    private fun p(s: String) = Commands.parse(s)

    @Test fun `the app that was said carries the message`() {
        for ((s, app) in listOf("telegramdan camala yaz ki salam" to "Telegram", "camala teleqramda yazki salam" to "Telegram", "Camala Telegram-la yaz ki salam" to "Telegram", "camala instagramdan yaz ki salam" to "Instagram", "viberdən camala yaz salam" to "Viber",
            "camala vatsapda yaz ki salam" to "WhatsApp", "camala signalda yaz ki salam" to "Signal", "camala messencerdə yaz ki salam" to "Messenger", "diskordda camala yaz ki salam" to "Discord", "camala yaz telegramdan ki salam" to "Telegram", "camala smslə yaz ki salam" to "SMS", "camala yaz ki salam" to ""))
            (p(s) as Command.Message).let { assertEquals(s, listOf("camala", "Salam", app), listOf(it.who.lowercase(), it.text, it.app)) }
        assertEquals(Command.Message("camala", "Telegrama baxsın"), p("camala yaz ki telegrama baxsın"))
        assertEquals("Telegram", (p("00:00da telegramdan camala yaz ki ad günün mübarək") as Command.Message).app)
        assertEquals(Command.Inbox("Telegram", ""), p("telegramda kim yazıb"))
        assertEquals(Command.Inbox("Instagram", ""), p("instagramda kim yazıb"))
    }

    @Test fun `a name inside a user name`() {
        val t = Inbox.talks(listOf(Note("Instagram", "leyla_07", "", "bax", 1), Note("Instagram", "nigar.q", "", "gəl", 2)))
        assertEquals(listOf("leyla_07"), Inbox.of("leylaya", t, emptyMap(), emptyList()).map { it.name }); assertEquals(0, Inbox.of("zaura", t, emptyMap(), emptyList()).size)
    }

    @Test fun `own accounts`() {
        for (s in listOf("hesablarıma bax", "sosial şəbəkələrim necədir", "hesablarim", "neçə izləyicim var")) assertEquals(s, Command.Accounts(), p(s))
        assertEquals(Command.Accounts("Instagram"), p("instagramda neçə izləyicim var")); assertEquals(Command.Accounts("Instagram"), p("instagramıma bax")); assertEquals(Command.Accounts("GitHub"), p("githubıma bax"))
        assertEquals(Command.Connect("Telegram"), p("telegramı qoş")); assertEquals(Command.Connect("TikTok"), p("tiktok hesabımı əlavə et")); assertEquals(Command.Connect(""), p("hesab əlavə et"))
        assertEquals(Command.Views, p("youtube baxışlarım")); assertTrue(p("instagrama bax") is Command.Open); assertTrue(p("instagramı aç") is Command.Open)
    }

    private fun one(s: String) = (Sites.read(s) as Sites.Seen.One).account.let { it.site to it.name }
    @Test fun `any link is recognised`() {
        assertEquals("YouTube" to "cahangir", one("https://www.youtube.com/@cahangir?si=abc")); assertEquals("YouTube" to "UCabc-123", one("youtube.com/channel/UCabc-123"))
        assertEquals("Instagram" to "nur.eli", one("Mənim profilim https://www.instagram.com/nur.eli?igsh=xx==")); assertEquals("TikTok" to "nur", one("https://www.tiktok.com/@nur?_t=1"))
        assertEquals("Telegram kanalı" to "durov", one("t.me/durov")); assertEquals("Telegram kanalı" to "durov", one("https://t.me/s/durov")); assertEquals("X" to "nur", one("https://x.com/nur")); assertEquals("LinkedIn" to "nur-eli-1", one("https://www.linkedin.com/in/nur-eli-1/"))
        assertEquals("GitHub" to "nurinator-231", one("github nurinator-231")); assertEquals("Instagram" to "nureli", one("instaqramım @nureli")); assertEquals("Sayt" to "misal.az/men", one("https://misal.az/men"))
        assertEquals(Sites.Seen.Name("cahangir"), Sites.read("@cahangir")); assertEquals(Sites.Seen.NotAPage, Sites.read("https://www.instagram.com/p/Cxyz/")); assertEquals(Sites.Seen.NotAPage, Sites.read("https://t.me/+abcdef"))
        assertEquals(Sites.Seen.TelegramKey(1234567, "0123456789abcdef0123456789abcdef"), Sites.read("App api_id: 1234567\nApp api_hash: 0123456789abcdef0123456789abcdef"))
        assertTrue(Sites.read("IG" + "aB3_".repeat(20)) is Sites.Seen.InstagramKey); assertEquals(Sites.Seen.Nothing, Sites.read("salam necəsən bu gün hava"))
    }

    @Test fun `numbers from what is public`() {
        assertEquals(Numbers.Stat(12, "izləyici", "5 açıq layihə"), Numbers.github("{\"login\":\"a\",\"public_repos\":5,\"followers\":12}"))
        assertEquals(Numbers.Stat(12_400, "abunəçi", "son yazıya 980 baxış"), Numbers.telegram("<span class=\"counter_value\">12.4K</span> <span class=\"counter_type\">subscribers</span> x <span class=\"tgme_widget_message_views\">1.2K</span><span class=\"tgme_widget_message_views\">980</span>"))
        assertEquals(1500L, Numbers.chess("{\"chess_rapid\":{\"last\":{\"rating\":1500,\"date\":1}}}")!!.main); assertEquals(1612L, Numbers.lichess("{\"perfs\":{\"blitz\":{\"games\":3,\"rating\":1612}}}")!!.main)
        assertNull(Numbers.telegram("<html></html>"))
    }
}
