package com.cahangir.asistan

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Az
import com.cahangir.asistan.core.Command
import com.cahangir.asistan.core.Inbox
import com.cahangir.asistan.core.Motion
import com.cahangir.asistan.core.Num
import com.cahangir.asistan.core.Skills
import com.cahangir.asistan.core.When
import java.time.LocalDate

/** The everyday things: music, sound, weather, money, lists, the calendar and the day in one answer. */
class Everyday(private val a: MainActivity, private val d: Doing) {
    private val ui get() = a.ui
    private val learned get() = a.learned
    private val audio get() = a.getSystemService(AudioManager::class.java)
    private val close get() = Button("Bağla") { a.home(false) }

    private fun <T> load(title: String, job: () -> T, then: (T?) -> Unit) {
        d.show(title); val mine = a.turn; a.animate(30_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 18) % 1.0)) })
        Thread { val r = try { job() } catch (_: Exception) { null }; a.main.post { if (mine == a.turn) { a.rest(); then(r) } } }.start()
    }
    /** An answer: shown, said, and then it listens on, because one question is often followed by another. */
    private fun answer(title: String, note: String = "", aloud: String = title, rows: List<Row> = emptyList(), vararg b: Button = arrayOf(close)) { d.show(title, note, *b, rows = rows); d.used(); val m = a.turn; a.speak(aloud) { if (m == a.turn) d.stay() } }
    private fun view(u: String, pkg: String? = null) = Intent(Intent.ACTION_VIEW, Uri.parse(u)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    private fun able(i: Intent) = a.packageManager.resolveActivity(i, android.content.pm.PackageManager.ResolveInfoFlags.of(0)) != null

    fun act(c: Command) { when (c) {
        is Command.Media -> media(c.what)
        is Command.Play -> play(c.what, c.app)
        is Command.Volume -> volume(c)
        is Command.Bright -> bright(c)
        Command.Battery -> battery()
        is Command.Setting -> setting(c)
        is Command.Camera -> camera(c)
        is Command.Weather -> weather(c.place, c.day)
        is Command.Money -> money(c)
        is Command.Shop -> shop(c)
        is Command.Agenda -> agenda(c.day)
        is Command.Event -> event(c)
        is Command.Until -> until(c.what)
        Command.Brief -> brief()
        is Command.Route -> route(c.place)
        is Command.Search -> if (c.where == "xəritə") d.go(view("geo:0,0?q=" + Uri.encode(c.text))) else if (c.where == "YouTube") d.go(view("https://www.youtube.com/results?search_query=" + Uri.encode(c.text))) else search(c.text)
        is Command.Translate -> translate(c.text, c.to)
        else -> {}
    } }

    // ---- sound and light ----

    private fun media(what: String) {
        val code = when (what) { "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; else -> KeyEvent.KEYCODE_MEDIA_PLAY }
        val was = audio.isMusicActive
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        val title = when (what) { "next" -> "Növbəti mahnı"; "prev" -> "Əvvəlki mahnı"; "pause" -> "Musiqi dayandı"; else -> "Musiqi" }
        if (what == "pause") { if (was) d.done(title) else d.say("Musiqi çalmır"); return }
        d.show(title); val mine = a.turn
        // Nothing may have been waiting to play: say so instead of pretending.
        a.main.postDelayed({ if (mine == a.turn) { if (audio.isMusicActive) { d.used(); a.finishAndRemoveTask() } else d.show("Çalan app tapılmadı", "Əvvəl musiqi app-ını bir dəfə aç və ya “Spotify-da … çal” de.", close) } }, 1600)
    }

    private fun play(what: String, app: String) {
        val pkg = when (app) { "Spotify" -> "com.spotify.music"; "Deezer" -> "deezer.android.app"; "YouTube" -> "com.google.android.youtube"; else -> null }
        if (app == "YouTube") { d.go(view("https://www.youtube.com/results?search_query=" + Uri.encode(what))); return }
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, what).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val spotify = Intent(i).setPackage("com.spotify.music")
        when { pkg == null && able(spotify) -> d.go(spotify); able(i) -> d.go(i)
            pkg != null -> d.show("$app tapılmadı", "“$what” YouTube-da axtarım?", close, Button("YouTube", true) { play(what, "YouTube") })
            else -> play(what, "YouTube") }
    }

    private fun volume(c: Command.Volume) {
        val s = AudioManager.STREAM_MUSIC; val most = audio.getStreamMaxVolume(s); val now = audio.getStreamVolume(s)
        val to = c.to?.let { Math.round(it / 100f * most) } ?: (now + c.by * maxOf(1, most / 6))
        try { audio.setStreamVolume(s, to.coerceIn(0, most), 0) } catch (_: SecurityException) { d.say("Səsi dəyişə bilmədim", "“Narahat etmə” rejimi buna icazə vermir."); return }
        val p = audio.getStreamVolume(s) * 100 / most; d.done(if (p == 0) "Səs bağlıdır" else "Səs $p faiz", "Musiqi və video üçün")
    }

    private fun bright(c: Command.Bright) {
        if (!Settings.System.canWrite(a)) { d.show("Parlaqlığı dəyişə bilim?", "Açılan səhifədə Cahangir Asistana “sistem ayarlarını dəyişmək” icazəsini ver. Bir dəfə lazımdır, yalnız parlaqlıq üçündür.", close, Button("İcazə ver", true) { d.again = { bright(c) }; d.ask(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}")), Doing.WRITE) }); return }
        val r = a.contentResolver; val now = Settings.System.getInt(r, Settings.System.SCREEN_BRIGHTNESS, 128)
        val to = (c.to?.let { it * 255 / 100 } ?: if (c.by == 9) 255 else now + c.by * 55).coerceIn(4, 255)
        Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS_MODE, 0); Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS, to); d.done("Parlaqlıq ${to * 100 / 255} faiz")
    }

    private fun battery() {
        val b = a.getSystemService(BatteryManager::class.java); val p = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); val left = b.computeChargeTimeRemaining()
        answer("Batareya $p faiz", if (b.isCharging) "Dolur" + (if (left > 60_000) ", tam dolmağa təxminən ${left / 60_000} dəqiqə qalıb." else ".") else if (p <= 20) "Azdır, yaxın vaxtda şarja qoy." else "")
    }

    private fun setting(c: Command.Setting) {
        val (i, name) = when (c.page) {
            "WIFI" -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to "İnternet"; "BLUETOOTH" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth"; "AIRPLANE" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS) to "Uçuş rejimi"; "LOCATION" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "Məkan"
            "NFC" -> Intent(Settings.Panel.ACTION_NFC) to "NFC"; "HOTSPOT" -> Intent("android.settings.TETHER_SETTINGS") to "Hotspot"; "BATTERY" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY) to "Batareya"; "STORAGE" -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) to "Yaddaş"; "DISPLAY" -> Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Ekran"
            "SOUND" -> Intent(Settings.ACTION_SOUND_SETTINGS) to "Səs"; "NOTIFICATION" -> Intent(Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS) to "Bildirişlər"; "LANGUAGE" -> Intent(Settings.ACTION_LOCALE_SETTINGS) to "Dil"; "KEYBOARD" -> Intent(Settings.ACTION_INPUT_METHOD_SETTINGS) to "Klaviatura"
            "DEVELOPER" -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) to "Developer"; "SECURITY" -> Intent(Settings.ACTION_SECURITY_SETTINGS) to "Təhlükəsizlik"; else -> Intent(Settings.ACTION_SETTINGS) to "Ayarlar" }
        ui.title.text = name; i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); d.go(if (able(i)) i else Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun camera(c: Command.Camera) { d.go(Intent(if (c.video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (c.front) { putExtra("android.intent.extras.CAMERA_FACING", 1); putExtra("android.intent.extras.LENS_FACING_FRONT", 1); putExtra("android.intent.extra.USE_FRONT_CAMERA", true) } }) }

    fun search(t: String) { val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); d.go(if (able(i)) i else view("https://www.google.com/search?q=" + Uri.encode(t))) }
    private fun route(p: String) { val i = view("google.navigation:q=" + Uri.encode(p)); d.go(if (able(i)) i else view("geo:0,0?q=" + Uri.encode(p))) }

    private fun translate(t: String, to: String) {
        if (t.isEmpty()) { d.show("Nəyi tərcümə edim?"); val m = a.turn; a.speak("Nəyi tərcümə edim?") { if (m == a.turn && a.canListen) a.listen { translate(it, to) } }; return }
        val code = mapOf("ingilis" to "en", "rus" to "ru", "türk" to "tr", "alman" to "de", "fransız" to "fr", "ispan" to "es", "ərəb" to "ar", "Azərbaycan" to "az", "italyan" to "it", "koreya" to "ko", "yapon" to "ja", "çin" to "zh-CN")[to] ?: "en"
        val google = Row("Google Tərcümədə aç", "dəqiq yoxlamaq üçün") { d.go(view("https://translate.google.com/?sl=auto&tl=$code&op=translate&text=" + Uri.encode(t))) }
        // Into English the phone's own model is good; into other languages it was not, so those go to the one that is.
        if (to != "ingilis" || !d.mind.ready) { google.tap(); return }
        d.show("“$t”", "Çevirirəm", close); val mine = a.turn; a.animate(30_000.0, { x -> ui.stage.show(9.0, Motion.Live(orbit = (x * 18) % 1.0)) })
        d.mind.ask("İngiliscəyə çevir, yalnız tərcüməni yaz: $t", "You translate Azerbaijani into natural English. Answer with the translation only.") { r -> if (mine != a.turn) return@ask; a.rest(); val x = r?.let(com.cahangir.asistan.core.Chat::tidy).orEmpty()
            if (x.isEmpty()) google.tap() else { d.show(x, "“$t”", close, Button("Kopyala", true) { d.copy(x); ui.sub.text = "Kopyalandı." }, rows = listOf(google)); d.used() } }
    }

    // ---- weather and money ----

    private fun in_(city: String) = city + if (city.lowercase().lastOrNull { it in "aıouəeiöü" } in listOf('a', 'ı', 'o', 'u')) "da" else "də"
    private fun said(s: Net.Sky, day: Int): Pair<String, String> { val x = s.days[day.coerceIn(0, s.days.lastIndex)]
        return if (day == 0) "${s.now}°, ${Net.look(s.code)}" to "${in_(s.city)} hiss olunan ${s.feels}°, külək ${s.wind} km/saat. Gün ərzində ${x.low}…${x.high}°" + (if (x.rain >= 20) ", yağış ehtimalı ${x.rain} faiz." else ", yağış gözlənmir.")
        else "${x.low}…${x.high}°, ${Net.look(x.code)}" to "${in_(s.city)}, ${Skills.date(x.date)}." + if (x.rain >= 20) " Yağış ehtimalı ${x.rain} faiz." else " Yağış gözlənmir." }
    private fun tip(s: Net.Sky, day: Int): String { val x = s.days[day.coerceIn(0, s.days.lastIndex)]; return when { x.rain >= 50 -> " Çətir götür."; x.high <= 5 -> " Qalın geyin."; x.high >= 33 -> " Su götür."; else -> "" } }

    private fun weather(place: String, day: Int) {
        val city = place.ifEmpty { learned.city }
        load("Hava, $city", { Net.sky(city) }) { s ->
            if (s == null) { d.show("Havanı öyrənə bilmədim", "“$city” tapılmadı və ya internet yoxdur.", close, Button("Şəhəri dəyiş", true) { city() }); a.speak("Havanı öyrənə bilmədim"); return@load }
            val k = if (day >= 6) 0 else day; val (t, n) = said(s, k)
            val rows = s.days.drop(1).map { x -> Row(Skills.date(x.date).replaceFirstChar { it.uppercase() }, "${x.low}…${x.high}°, ${Net.look(x.code)}") {} } + Row("Şəhərim: ${learned.city}", "dəyiş") { city() }
            answer(t, n + tip(s, k) + "\nOpen-Meteo", "${if (k == 0) "İndi" else When.day(s.days[k].date.atStartOfDay(), LocalDate.now().atStartOfDay()).let { if (k == 1) "Sabah" else it }} " + t.replace("°", " dərəcə").replace("…", "-") + ". " + n.replace("°", " dərəcə").replace("…", "-") + tip(s, k), rows)
        }
    }
    private fun city() = d.askLine("Hansı şəhərdəsən?", "İndi: ${learned.city}. Hava üçün yalnız şəhərin adı göndərilir.", "Şəhər") { t -> learned.city = t.trim().replaceFirstChar { if (it == 'i') "İ" else it.uppercase() }; weather("", 0) }

    private fun money(c: Command.Money): Unit = load("Mərkəzi Bankın məzənnəsi", { Net.rates(a) }) { r ->
        val x = r?.first?.get(c.from); val y = r?.first?.get(c.to)
        if (r == null || x == null || y == null) { d.say("Məzənnəni oxuya bilmədim", "İnternet yoxdur və ya bu valyuta cədvəldə yoxdur."); return@load }
        val v = c.sum * x / y; val n = Num.say(v, if (v < 1) 4 else 2)
        answer("$n ${Skills.MONEY[c.to]}", "${Num.say(c.sum)} ${Skills.MONEY[c.from]}. Mərkəzi Bank, ${r.second}. Bankların alış-satışı fərqlənir.", "${Num.say(c.sum)} ${Skills.MONEY[c.from]} $n ${Skills.MONEY[c.to]} edir")
    }

    // ---- lists ----

    private fun shop(c: Command.Shop) {
        val all = learned.things()
        when (c.how) {
            1 -> { learned.things(all + c.things.filter { x -> all.none { Az.fold(it) == Az.fold(x) } }); d.done("Siyahıya yazdım", c.things.joinToString(", ")) }
            0 -> if (all.isEmpty()) d.say("Siyahı onsuz da boşdur") else d.show("Siyahını boşaldım?", all.joinToString(", "), Button("Qalsın") { list() }, Button("Boşalt", true) { learned.things(emptyList()); d.done("Siyahı boşdur") })
            -1 -> { val out = all.filter { x -> c.things.any { t -> Az.stems(Az.fold(x)).any { it in Az.stems(Az.fold(t)) } } }; if (out.isEmpty()) { d.say("Siyahıda belə şey yoxdur", c.things.joinToString(", ")) } else { learned.things(all - out.toSet()); d.done("Sildim", out.joinToString(", ")) } }
            else -> { list(); val x = learned.things(); d.used(); a.speak(if (x.isEmpty()) "Siyahı boşdur" else "Siyahıda ${x.size} şey var: " + x.take(12).joinToString(", ")) }
        }
    }
    private fun list() { val x = learned.things(); d.show("Siyahı", if (x.isEmpty()) "Boşdur. De: “siyahıya süd və çörək yaz”." else "Alanda toxun, silinsin.", close, rows = x.map { t -> Row(t, "aldım") { learned.things(learned.things() - t); list() } }) }

    // ---- the calendar and the day ----

    private class Item(val at: Long, val allDay: Boolean, val title: String)
    private fun calendar(day: LocalDate): List<Item> {
        if (!a.phone.can(Manifest.permission.READ_CALENDAR)) return emptyList()
        val from = Notice.ms(day.atStartOfDay()); val to = Notice.ms(day.plusDays(1).atStartOfDay()) - 1; val out = ArrayList<Item>()
        try { CalendarContract.Instances.query(a.contentResolver, arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.TITLE, CalendarContract.Instances.START_DAY, CalendarContract.Instances.END_DAY), from, to)?.use { q ->
            val julian = day.toEpochDay() + 2440588
            while (q.moveToNext()) { val whole = q.getInt(1) == 1; if (whole && julian !in q.getLong(3)..q.getLong(4)) continue; out += Item(q.getLong(0), whole, q.getString(2)?.ifBlank { null } ?: "Adsız") } } } catch (_: Exception) {}
        return out.distinctBy { it.title to it.at }.sortedWith(compareBy({ !it.allDay }, { it.at }))
    }
    private fun ours(day: LocalDate) = Plans.all(a).filter { Notice.time(it.at).toLocalDate() == day && (it.kind == Plan.Kind.REMIND || it.kind == Plan.Kind.MESSAGE) }.map { Item(it.at, false, if (it.kind == Plan.Kind.MESSAGE) "${it.who} üçün mesaj" else it.text) }
    private fun row(x: Item) = Row(x.title, if (x.allDay) "bütün gün" else Notice.time(x.at).let { "%02d:%02d".format(it.hour, it.minute) }) {}
    private fun aloud(x: Item) = if (x.allDay) x.title else Notice.time(x.at).let { "%02d:%02d".format(it.hour, it.minute) } + " " + x.title

    /** Asked once; without it the rest is still told. */
    private fun withCalendar(then: () -> Unit) {
        val p = Manifest.permission.READ_CALENDAR
        if (a.phone.can(p) || learned.askedCalendar) { then(); return }
        learned.askedCalendar = true
        d.show("Təqviminə baxım?", "Görüş və dərslərini deyə bilmək üçün. Yalnız oxuyuram, telefondan çıxmır.", Button("Lazım deyil") { then() }, Button("İcazə ver", true) { a.granted = { then() }; a.leaveFor { a.requestPermissions(arrayOf(p), MainActivity.LOCAL) } }); a.speak("Təqviminə baxım?")
    }

    private fun agenda(day: Int): Unit = withCalendar {
        val t = LocalDate.now().plusDays(day.toLong()); val all = (calendar(t) + ours(t)).sortedWith(compareBy({ !it.allDay }, { it.at }))
        val name = when (day) { 0 -> "Bu gün"; 1 -> "Sabah"; else -> Skills.date(t).replaceFirstChar { it.uppercase() } }
        answer(if (all.isEmpty()) "$name boşdur" else "$name ${all.size} iş", if (all.isEmpty() && !a.phone.can(Manifest.permission.READ_CALENDAR)) "Təqvimə icazə olmadığı üçün yalnız öz xatırlatmalarıma baxdım." else Skills.date(t), if (all.isEmpty()) "$name boşdur" else "$name: " + all.take(6).joinToString(". ", transform = ::aloud), all.map(::row) + if (a.phone.can(Manifest.permission.READ_CALENDAR)) emptyList() else listOf(Row("Təqvimə icazə", "ver") { learned.askedCalendar = false; agenda(day) }))
    }

    /** "Fizika imtahanına neçə gün qalıb?": looked for in the calendar, in what waits and in what was told. */
    private fun until(what: String): Unit = withCalendar {
        val ask = Az.words(what).map(Az::fold).filter { it.length > 2 }.map { Az.stems(it) }; val from = LocalDate.now()
        fun fits(t: String) = Az.words(t).map(Az::fold).flatMap { Az.stems(it) }.toSet().let { s -> ask.isNotEmpty() && ask.all { q -> q.any { x -> x in s || (x.length > 4 && s.any { it.startsWith(x.take(x.length - 1)) }) } } }
        load("Baxıram", { Plans.all(a).filter { it.kind == Plan.Kind.REMIND && fits(it.text) }.map { Item(it.at, false, it.text) }.minByOrNull { it.at } ?: (0..200).firstNotNullOfOrNull { k -> calendar(from.plusDays(k.toLong())).firstOrNull { fits(it.title) } } }) { x ->
            if (x == null) { val f = com.cahangir.asistan.core.Facts.find(what, a.memory.facts()); if (f.isNotEmpty()) { d.recall(what, false); return@load }
                answer("Nə vaxt olduğunu bilmirəm", "“$what” təqvimdə yoxdur. De: “təqvimə 9 yanvar saat 10-da $what yaz”.", "Nə vaxt olduğunu bilmirəm, təqvimdə yoxdur"); return@load }
            val day = Notice.time(x.at).toLocalDate(); val n = java.time.temporal.ChronoUnit.DAYS.between(from, day)
            answer(if (n <= 0L) "Bu gündür" else if (n == 1L) "Sabahdır" else "$n gün qalıb", "${x.title}, ${Skills.date(day)}" + if (x.allDay) "" else Notice.time(x.at).let { ", %02d:%02d".format(it.hour, it.minute) })
        }
    }

    private fun event(c: Command.Event) {
        if (c.at == null) { d.askWhen("Nə vaxt?", "“${c.text}”") { t, _ -> event(Command.Event(c.text, When.Found(t, emptySet()))) }; return }
        val s = Notice.ms(c.at.at)
        d.go(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, c.text).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, s + 3_600_000).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** "Günüm necədir?": weather, calendar, what waits, who wrote and the list, in one answer. */
    fun brief(): Unit = withCalendar {
        load("Gününə baxıram", { try { Net.sky(learned.city) } catch (_: Exception) { null } }) { s ->
            val today = LocalDate.now(); val late = java.time.LocalTime.now().hour >= 20; val day = if (late) today.plusDays(1) else today; val k = if (late) 1 else 0
            val now = System.currentTimeMillis(); val all = (calendar(day) + ours(day)).filter { late || it.allDay || it.at > now - 1_800_000 }.sortedWith(compareBy({ !it.allDay }, { it.at }))
            val talks = Inbox.talks(InboxReader.notes()); val due = Plans.due(a).size; val list = learned.things()
            val name = if (late) "Sabah" else "Bu gün"
            val parts = listOfNotNull(s?.let { x -> said(x, k).first.replace("°", " dərəcə").replace("…", "-").let { "$name ${in_(x.city)} $it." } + tip(x, k) },
                if (all.isEmpty()) "$name üçün yazılan iş yoxdur." else "$name ${all.size} iş var: " + all.take(5).joinToString(", ", transform = ::aloud) + ".", if (talks.isNotEmpty()) Inbox.names(talks) + "." else null, if (due > 0) "$due mesaj göndərilməyi gözləyir." else null, if (list.isNotEmpty()) "Siyahıda ${list.size} şey var." else null)
            val rows = listOfNotNull(s?.let { x -> Row("Hava, ${x.city}", said(x, k).first) { weather("", k) } }) + all.take(8).map(::row) + listOfNotNull(if (talks.isNotEmpty()) Row(Inbox.names(talks), "oxu") { d.missed() } else null, if (due > 0) Row("Göndərilməyi gözləyən mesaj", "$due") { d.plans() } else null, if (list.isNotEmpty()) Row("Siyahı", "${list.size}") { list() } else null)
            answer(if (late) "Sabahın" else "Günün", Skills.date(day).replaceFirstChar { it.uppercase() }, parts.joinToString(" "), rows)
        }
    }
}
