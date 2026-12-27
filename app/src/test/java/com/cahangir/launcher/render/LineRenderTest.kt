package com.cahangir.launcher.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.os.Process
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.core.config.AppFolder
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.LineDial
import com.cahangir.launcher.core.config.LinePalette
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.apps.IconStyle
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.ui.CahangirPagesActivity
import com.cahangir.launcher.ui.FakeKeyStore
import com.cahangir.launcher.ui.Hub
import com.cahangir.launcher.ui.LauncherViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * The whole launcher, started as on the phone and walked through page by page with real swipes. Every page and side
 * must draw (a crash at start or on a page fails here), and each one is kept as a picture: app/build/renders.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-450dpi")
class LineRenderTest {
    private companion object { const val ON_ITS_SIDE = "w853dp-h384dp-land-450dpi" }

    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<CahangirApplication>()
    @Before fun keys() = FakeKeyStore.install()

    private val names = listOf(
        "Bolt", "Brave", "Calendar", "Camera", "Chrome", "Clock", "Codigo", "Contacts", "Discord", "Drive", "Files", "Gallery", "Gmail", "Instagram",
        "Kindle", "Maps", "Messages", "Music", "Notes", "Phone", "Photos", "Play Store", "Settings", "Spotify", "Steam", "Telegram", "Termux", "WhatsApp", "Yandex Go", "YouTube",
    )
    private val entries = names.map { AppEntry(AppKey("app.${it.lowercase().replace(" ", "")}", "Main", 0), it, Process.myUserHandle()) }

    private fun key(name: String) = entries.first { it.label == name }.key

    private fun setup(): LauncherConfig {
        val d = LauncherConfig()
        return d.copy(
            legacyImported = true,
            dock = d.dock.copy(apps = listOf("Phone", "WhatsApp", "Camera", "Chrome", "Spotify").map(::key), initialized = true),
            appsPanel = d.appsPanel.copy(apps = listOf("Telegram", "YouTube", "Gmail", "Maps", "Gallery", "Drive", "Notes", "Settings").map(::key), initialized = true),
            applications = d.applications.copy(folders = listOf(
                AppFolder("f1", "Study", listOf("Drive", "Codigo", "Notes", "Kindle").map(::key)),
                AppFolder("f2", "Talk", listOf("WhatsApp", "Telegram", "Discord").map(::key)),
            )),
            line = d.line.copy(swiped = true),
        )
    }

    private fun walk(config: LauncherConfig, steps: LauncherWalk.() -> Unit) {
        val c = app.container
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        fun at(h: Int, m: Int = 0) = day + (h * 60 + m) * 60_000L
        runBlocking {
            c.configRepository.replace(config)
            c.cahangir.createEvent("Fizika", at(9), at(10, 30), "", "", false)
            c.cahangir.createEvent("Xətti cəbr", at(12), at(13, 30), "", "", false)
            c.cahangir.createEvent("Camal ilə görüş", at(17), at(18), "", "", false)
            c.cahangir.createEvent("Riyazi analiz", at(24 + 10), at(24 + 11, 30), "", "", false)
            c.cahangir.createTask("ADIAK slaydlarını bitirmək", at(20), "high", 60)
            c.cahangir.createTask("Kitabı qaytarmaq", at(24 + 18), "medium", 15)
            c.cahangir.createTask("F405 kabelini yoxlamaq", null, "low", 20)
        }
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            LauncherWalk(scenario).apply { fakeApps(); plan(); rest(2500) }.steps()
        }
    }

    private inner class LauncherWalk(val scenario: ActivityScenario<MainActivity>) {
        lateinit var vm: LauncherViewModel

        fun fakeApps() {
            rest(300)
            val repo = app.container.appRepository
            fun <T> field(o: Any, name: String): T { val f = o.javaClass.getDeclaredField(name); f.isAccessible = true; @Suppress("UNCHECKED_CAST") return f.get(o) as T }
            val cache: LruCache<Pair<AppKey, Any>, ImageBitmap> = field(app.container.iconCache, "cache")
            entries.forEachIndexed { i, e -> cache.put(e.key to IconStyle().cacheKey, icon(e.label, i)) }
            field<MutableStateFlow<List<AppEntry>>>(repo, "_apps").value = entries
            field<MutableStateFlow<Boolean>>(repo, "_loaded").value = true
            scenario.onActivity { vm = ViewModelProvider(it)[LauncherViewModel::class.java] }
        }

        /** The planner runs in the background: wait for the day before the first picture. */
        fun plan() {
            lateinit var cahangir: CahangirViewModel
            scenario.onActivity { cahangir = ViewModelProvider(it)[CahangirViewModel::class.java] }
            repeat(150) { if (cahangir.workspace.value.today?.spans?.any { it.kind != "free" } == true) return; Thread.sleep(150); rest(300) }
            println("PLAN never came: ${cahangir.workspace.value}")
        }

        /** Lets [ms] pass on the screen, and background work catch up. */
        fun rest(ms: Long = 1600) {
            repeat((ms / 100).toInt()) {
                compose.mainClock.advanceTimeBy(100)
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(12)
            }
        }

        fun root() = compose.onAllNodes(isRoot()).onFirst()

        fun swipe(from: Offset, to: Offset) {
            root().performTouchInput {
                down(Offset(width * from.x, height * from.y))
                for (i in 1..10) moveTo(Offset(width * (from.x + (to.x - from.x) * i / 10f), height * (from.y + (to.y - from.y) * i / 10f)), delayMillis = 14)
                up()
            }
            rest()
        }

        /** A finger that stays down: from one place to another, frame by frame, with a picture while it is still there. */
        fun held(from: Offset, to: Offset, name: String, frames: Int = 40) {
            root().performTouchInput { down(Offset(width * from.x, height * from.y)) }
            for (i in 1..frames) {
                root().performTouchInput { moveTo(Offset(width * (from.x + (to.x - from.x) * i / frames), height * (from.y + (to.y - from.y) * i / frames)), delayMillis = 16) }
                compose.mainClock.advanceTimeBy(16)
            }
            shot(name)
            root().performTouchInput { up() }
        }

        /** The long-press menu of an app on the Apps page (a popup is a root of its own). */
        fun hold(label: String) {
            next()
            compose.onAllNodesWithText(label).onFirst().performTouchInput { down(center.copy(y = center.y - 60f)) }
            rest(900)
            compose.onAllNodesWithText(label).onFirst().performTouchInput { up() }
            rest(500)
            File("build/renders", "29-app-menu-popup.png").outputStream().use { compose.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        /** A swipe whose movement arrives late and all at once, after the phone was busy: every movement carries its own time. */
        fun late(a: Offset, b: Offset, moves: Boolean = true, ms: Long = 136) {
            val t = android.os.SystemClock.uptimeMillis()
            fun send(make: (at: (Float) -> Offset) -> android.view.MotionEvent) = scenario.onActivity {
                val v = it.window.decorView
                val e = make { f -> Offset(v.width * (a.x + (b.x - a.x) * f), v.height * (a.y + (b.y - a.y) * f)) }
                e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                v.dispatchTouchEvent(e); e.recycle()
            }
            send { at -> android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, at(0f).x, at(0f).y, 0) }
            if (moves) compose.mainClock.advanceTimeBy(260)
            if (moves) send { at ->
                android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_MOVE, at(0.2f).x, at(0.2f).y, 0).apply {
                    addBatch(t + 70, at(0.45f).x, at(0.45f).y, 1f, 1f, 0); addBatch(t + 100, at(0.75f).x, at(0.75f).y, 1f, 1f, 0); addBatch(t + 130, at(1f).x, at(1f).y, 1f, 1f, 0)
                }
            }
            send { at -> android.view.MotionEvent.obtain(t, t + ms, android.view.MotionEvent.ACTION_UP, at(1f).x, at(1f).y, 0) }
            rest()
        }

        /** One movement of a finger with its own times; [end] = how it ends (up, or taken away by the system). */
        fun stroke(from: Offset, to: Offset, steps: Int, stepMs: Long, end: Int = android.view.MotionEvent.ACTION_UP, frames: Boolean = true) {
            var t = android.os.SystemClock.uptimeMillis()
            val down = t
            fun send(action: Int, f: Float) = scenario.onActivity {
                val v = it.window.decorView
                val e = android.view.MotionEvent.obtain(down, t, action, v.width * (from.x + (to.x - from.x) * f), v.height * (from.y + (to.y - from.y) * f), 0)
                e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                v.dispatchTouchEvent(e); e.recycle()
            }
            send(android.view.MotionEvent.ACTION_DOWN, 0f)
            for (i in 1..steps) { t += stepMs; if (frames) compose.mainClock.advanceTimeBy(stepMs); send(android.view.MotionEvent.ACTION_MOVE, i / steps.toFloat()) }
            t += 2; send(end, 1f)
        }

        /** Where the pages stand: "page 1.0, side 0.0". Whole numbers = at rest on a screen. */
        fun place(): String {
            val s = com.cahangir.launcher.feature.line.LineState.last!!.get()!!
            var id = ""
            scenario.onActivity { id = vm.config.value!!.line.shown[s.page.target.toInt().coerceIn(0, 4)].id }
            return "page ${s.page.value}, side ${s.side(id).value}"
        }

        fun next() = swipe(Offset(0.5f, 0.46f), Offset(0.5f, 0.06f))
        fun toRight() = swipe(Offset(0.8f, 0.16f), Offset(0.15f, 0.16f))
        fun toLeft() = swipe(Offset(0.2f, 0.16f), Offset(0.85f, 0.16f))

        fun shot(name: String) {
            val out = File("build/renders").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { root().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        fun edit(section: EditorSection) { scenario.onActivity { vm.openEditor(section) }; rest() }
        fun closeEditor() { scenario.onActivity { vm.cancelEditor() }; rest() }
        fun go(block: LauncherViewModel.() -> Unit) { scenario.onActivity { vm.block() }; rest() }
    }

    private fun icon(label: String, i: Int): ImageBitmap {
        val b = Bitmap.createBitmap(158, 158, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = android.graphics.Color.HSVToColor(floatArrayOf((i * 47f) % 360f, 0.55f, 0.72f))
        c.drawCircle(79f, 79f, 76f, p)
        p.color = android.graphics.Color.WHITE; p.textSize = 78f; p.textAlign = Paint.Align.CENTER
        c.drawText(label.take(1), 79f, 106f, p)
        return b.asImageBitmap()
    }

    /** Holding an app opens its own menu; holding an empty place opens Customise. */
    @Test fun holding() = walk(setup()) {
        root().performTouchInput { down(Offset(width * 0.5f, height * 0.5f)) }
        rest(900)
        root().performTouchInput { up() }
        rest(600)
        assertEquals(EditorSection.LINE, vm.editor.value?.section)
        closeEditor()
        hold("Bolt")
        assertEquals("the app's menu is open", 2, compose.onAllNodes(isRoot()).fetchSemanticsNodes().size)
        assertEquals(null, vm.editor.value)
    }

    /** Swiping past the first or last page of apps opens what lies beside them. */
    @Test fun theAppsGridHandsOver() = walk(setup()) {
        next()
        toLeft(); shot("05-folders"); compose.onNodeWithText("Folders").assertExists()
        toRight(); toRight(); toRight(); shot("06-search")
    }

    /** With glass, over a wallpaper of one's own colours, and while Focus runs. */
    @Test fun glassAndRunningFocus() = walk(setup().let { it.copy(line = it.line.copy(glass = true)) }) {
        shot("60-glass-home"); next(); shot("61-glass-apps"); next()
        go { startFocus(25, false) }; shot("62-focus-running")
        next(); next(); shot("63-glass-cahangir")
    }

    /** The Cahangir pages in their own windows wear the colours of the page they belong to. */
    @Test fun pageWindows() = windows("70")

    @Test @Config(qualifiers = ON_ITS_SIDE) fun pageWindowsOnTheirSide() = windows("w70")

    private fun windows(prefix: String) {
        val c = app.container
        runBlocking { c.configRepository.replace(setup()) }
        compose.mainClock.autoAdvance = false
        for (page in listOf(Hub.Workspace, Hub.Plan, Hub.Tasks, Hub.Focus, Hub.Flight, Hub.Status, Hub.Chat)) {
            ActivityScenario.launch<CahangirPagesActivity>(CahangirPagesActivity.intentFor(app, page)).use {
                repeat(if (page == Hub.Flight) 60 else 20) { compose.mainClock.advanceTimeBy(100); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(60) }
                File("build/renders").mkdirs()
                File("build/renders", "$prefix-window-${page.name.lowercase()}.png").outputStream().use { o ->
                    compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, o)
                }
            }
        }
    }

    @Test fun everyPage() = walk(setup()) {
        shot("01-home")
        toLeft(); shot("02-board"); toRight()
        toRight(); shot("03-tasks"); toLeft()
        next(); shot("04-apps")
        next(); shot("07-focus")
        toLeft(); shot("08-limits"); toRight()
        toRight(); shot("09-modes"); toLeft()
        next(); shot("10-flight")
        toLeft(); shot("11-devices"); toRight()
        toRight(); shot("12-air"); toLeft()
        next(); shot("13-cahangir")
        toLeft(); shot("14-today"); toRight()
        toRight(); shot("15-everything"); toLeft()
    }

    /** A stroke that arrives as a press and an end only, begun on an app: a swipe, and the app under it stays closed. */
    @Test fun aStrokeOverAnAppIsNoTap() = walk(setup()) {
        // During Focus a tap on a held-back app asks first: that question is the sign that it was tapped.
        go { stopFocus(); toggleDistracting("app.whatsapp"); startFocus(25, false) }
        val icon = Offset(0.3f, 0.8f)
        repeat(3) {
            late(icon, icon.copy(y = 0.45f), moves = false)
            assertEquals("the app was opened by a swipe", null, vm.pendingLaunch.value)
            assertTrue("the page turned", place().startsWith("page 1.0"))
            go { goHome() }
        }
        // The phone stood still for so long that it can't be told how the finger went: still no tap.
        late(icon, icon.copy(y = 0.45f), moves = false, ms = 420)
        assertEquals("the app was opened by a slow stroke", null, vm.pendingLaunch.value)
        go { goHome() }
        late(icon, icon.copy(x = 0.8f), moves = false)
        assertEquals("the app was opened by a swipe to the side", null, vm.pendingLaunch.value)
        go { goHome() }
        root().performTouchInput { down(Offset(width * icon.x, height * icon.y)); advanceEventTime(60); up() }
        rest(600)
        assertEquals("a tap still opens it", "app.whatsapp", vm.pendingLaunch.value?.entry?.key?.packageName)
        go { dismissPendingLaunch(); toggleDistracting("app.whatsapp"); stopFocus() }
    }

    /** Held at the end of the dial the day goes on into tomorrow; let go, it comes back. And the line: the battery when the charger comes, and back after a while. */
    @Test fun tomorrowAndTheLivingLine() = walk(setup()) {
        go { stopFocus() }
        val s = com.cahangir.launcher.feature.line.LineState.last!!.get()!!
        root().performTouchInput { down(Offset(width * 0.5f, height * 0.69f)) }
        fun to(x: Float, y: Float) { root().performTouchInput { moveTo(Offset(width * x, height * y), delayMillis = 16) }; compose.mainClock.advanceTimeBy(16) }
        for (i in 1..30) to(0.5f + 0.485f * i / 30, 0.69f + 0.155f * i / 30 * i / 30)
        compose.mainClock.advanceTimeBy(100); shot("l1-end-of-today")
        compose.onNodeWithText("Hold here for tomorrow").assertExists()
        rest(1000)
        assertEquals("tomorrow is open", 1, s.ahead)
        for (i in 1..30) to(0.985f - 0.62f * i / 30, 0.845f - 0.14f * i / 30)
        assertEquals("its events are on the dial, also without the server", listOf("Riyazi analiz"), s.liveNow()!!.day.spans.filter { !it.planned }.map { it.title })
        rest(300); shot("l2-tomorrow")
        root().performTouchInput { up() }
        rest(600); shot("l3-tomorrow-left")
        rest(4500)
        assertEquals("back to today", 0, s.ahead)
        scenario.onActivity { s.plugged(0.62f) }
        compose.mainClock.advanceTimeBy(900); shot("l4-plugged-in")
        rest(6000)
        assertEquals(0f, s.charging.value, 0f)
        val now = s.time.value.toInt()
        scenario.onActivity { s.returned((now - 200).coerceAtLeast(0), now) }
        compose.mainClock.advanceTimeBy(500); shot("l5-back-after-a-while"); compose.mainClock.advanceTimeBy(900); shot("l6-back")
        rest(4000); shot("l7-as-before")
    }

    private fun folderSetup() = setup().let { c ->
        c.copy(applications = c.applications.copy(folders = listOf(
            AppFolder("f1", "Study", listOf("Drive", "Codigo", "Notes", "Kindle").map(::key)),
            AppFolder("f2", "Talk", listOf("WhatsApp", "Telegram", "Discord", "Messages", "Phone").map(::key)),
            AppFolder("f3", "Everything else", entries.map { it.key }.filter { k -> listOf("Drive", "Codigo", "Notes", "Kindle", "WhatsApp", "Telegram", "Discord", "Messages", "Phone", "Bolt", "Steam", "Spotify").none { key(it) == k } }),
            AppFolder("f4", "Inside", listOf("Bolt", "Steam").map(::key), parent = "f1"),
        )))
    }

    private fun LauncherWalk.tapOn(label: String) {
        compose.onAllNodesWithText(label).onFirst().performTouchInput { down(center.copy(y = center.y - 60f)); advanceEventTime(50); up() }
    }

    /** A folder opens where it lies, on the Folders screen too: the page stays, and the window grows out of its tile. */
    @Test fun foldersOpenWhereTheyLie() = walk(folderSetup()) {
        next(); toLeft(); shot("f01-folders")
        val before = place()
        // The small icons are never gone, not even in the first frames (a phone's emulator showed an empty tile, 2026-12-27).
        fun colour(): Int { val b = root().captureToImage().asAndroidBitmap(); var n = 0
            for (y in 0 until b.height step 3) for (x in 0 until b.width step 3) { val c = b.getPixel(x, y); val l = listOf(c shr 16 and 255, c shr 8 and 255, c and 255); if (l.max() - l.min() > 50) n++ }
            return n }
        val still = colour()
        tapOn("Talk")
        val moving = (1..4).map { compose.mainClock.advanceTimeBy(16); colour() }; shot("f02-first-frames")
        assertTrue("icons on the way: $moving of $still", moving.all { it > still * 0.88f })
        compose.mainClock.advanceTimeBy(16); shot("f02-growing"); compose.mainClock.advanceTimeBy(80); shot("f03-growing-on")
        rest(1500); shot("f04-open")
        compose.onNodeWithText("Discord").assertExists()
        assertEquals("the Folders screen is still there", before, place())
        // A swipe beside it closes it and turns nothing.
        swipe(Offset(0.5f, 0.95f), Offset(0.5f, 0.7f))
        rest(1200); shot("f05-closed")
        compose.onNodeWithText("Discord").assertDoesNotExist()
        assertEquals(before, place())
        tapOn("Everything else"); rest(1500); shot("f06-many")
        swipe(Offset(0.85f, 0.3f), Offset(0.4f, 0.3f))
        rest(1500); shot("f07-next-page")
        compose.onNodeWithText("Play Store").assertIsDisplayed()
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.mainClock.advanceTimeBy(60); shot("f08-going-back"); rest(1200)
        tapOn("Study"); rest(1500); shot("f09-one-inside")
        tapOn("Inside"); rest(1500); shot("f10-inside")
        compose.onNodeWithText("Steam").assertExists()
        go { goHome() }
        compose.onNodeWithText("Steam").assertDoesNotExist()
        // The same folder from the grid of apps.
        next(); shot("f11-grid")
        tapOn("Study"); rest(1500); shot("f12-from-the-grid")
    }

    @Test @Config(qualifiers = ON_ITS_SIDE) fun foldersOnItsSide() = walk(folderSetup()) {
        next(); toLeft(); tapOn("Everything else"); rest(1500); shot("wf1-many")
    }

    /** The phone on its side: every page and every screen beside it, both other dials, the editor and the sheets. */
    @Test @Config(qualifiers = ON_ITS_SIDE) fun onItsSide() = walk(setup()) {
        shot("w01-home")
        toLeft(); shot("w02-board"); toRight()
        toRight(); shot("w03-tasks"); toLeft()
        next(); shot("w04-apps")
        toLeft(); shot("w05-folders"); toRight()
        toRight(); shot("w06-search"); toLeft()
        next(); go { stopFocus() }; shot("w07-focus")
        toLeft(); shot("w08-limits"); toRight()
        toRight(); shot("w09-modes"); toLeft()
        next(); shot("w10-flight")
        toLeft(); shot("w11-devices"); toRight()
        toRight(); shot("w12-air"); toLeft()
        next(); shot("w13-cahangir")
        toLeft(); shot("w14-today"); toRight()
        toRight(); shot("w15-everything"); toLeft()
    }

    @Test @Config(qualifiers = ON_ITS_SIDE) fun onItsSideRest() = walk(setup()) {
        edit(EditorSection.LINE); shot("w20-customise-home"); closeEditor()
        edit(EditorSection.MODULES); shot("w22-edit-board"); closeEditor()
        edit(EditorSection.CLOCK); shot("w23-edit-clock"); closeEditor()
        go { openSettings() }; shot("w24-settings"); go { back() }
        go { openTools() }; shot("w25-tools"); go { back() }
        go { openVoice() }; shot("w26-voice"); go { closeVoice() }
        go { openCahangirMenu() }; shot("w27-menu"); go { closeHub() }
        go { goHome() }; rest()
        go { updateLine { it.copy(dial = LineDial.RING) } }; shot("w30-ring")
        go { updateLine { it.copy(dial = LineDial.LINE) } }; shot("w31-line")
        go { updateLine { it.copy(dial = LineDial.ARC) } }
        held(Offset(0.72f, 0.4f), Offset(0.9f, 0.55f), "w32-dial-held")
        go { setLineHome(false) }; shot("w40-classic")
    }

    @Test fun customise() = walk(setup()) {
        edit(EditorSection.LINE); shot("20-customise-home")
        for (n in 1..5) { swipe(Offset(0.02f, 0.93f), Offset(0.02f, 0.58f)); shot("20-customise-home-$n") }
        closeEditor()
        next(); edit(EditorSection.LINE); shot("21-customise-apps"); closeEditor()
        edit(EditorSection.MODULES); shot("22-edit-board"); closeEditor()
        edit(EditorSection.DOCK); shot("23-edit-dock"); closeEditor()
        go { openSettings() }; shot("24-settings"); go { back() }
        go { openTools() }; shot("25-tools"); go { back() }
        go { openVoice() }; shot("26-voice"); go { closeVoice() }
        go { openCahangirMenu() }; shot("27-menu"); go { closeHub() }
        go { openWidgets() }; shot("28-widgets"); go { closeHub() }
    }

    @Test fun paper() = walk(setup().let { it.copy(line = it.line.copy(palette = LinePalette.PAPER, dial = LineDial.RING)) }) {
        shot("30-paper-home")
        toRight(); shot("31-paper-tasks"); toLeft()
        next(); shot("32-paper-apps"); next(); shot("33-paper-focus"); next(); shot("34-paper-flight"); next(); shot("35-paper-cahangir")
        edit(EditorSection.LINE); shot("36-paper-customise")
    }

    @Test fun blackStraight() = walk(setup().let { it.copy(line = it.line.copy(palette = LinePalette.BLACK, dial = LineDial.LINE, weight = 0)) }) {
        shot("40-black-home"); next(); next(); shot("41-black-focus")
    }

    @Test fun freshStartAndClassicHome() = walk(LauncherConfig()) {
        shot("50-fresh")
        go { updateLine { it.copy(enabled = false) } }; shot("51-classic")
        go { updateLine { it.copy(enabled = true) } }; shot("52-back")
    }

    /** The hand, the letters and the ring under a finger; what the hand offers when it is let go; a swipe over the ring. */
    @Test fun underTheFinger() = walk(setup()) {
        go { stopFocus() } // another test's session outlives it in this process
        held(Offset(0.5f, 0.69f), Offset(0.79f, 0.735f), "80-dial-held")
        rest(300); shot("81-dial-left")
        val add = compose.onAllNodesWithText("Add at", substring = true)
        if (add.fetchSemanticsNodes().isNotEmpty()) { add.onFirst().performTouchInput { down(center); up() }; rest(900); shot("82-add-at"); root().performTouchInput { down(Offset(width * 0.5f, height * 0.02f)); up() }; rest(900) }
        rest(3500)
        next(); held(Offset(0.93f, 0.25f), Offset(0.93f, 0.55f), "83-letters-held"); rest(500); shot("84-letters-left"); rest(1500)
        next()
        // Up along the right side of the ring, not on its knob: the next page, and the time stays.
        swipe(Offset(0.862f, 0.43f), Offset(0.862f, 0.1f)); shot("85-after-ring-swipe")
        compose.onNodeWithText("Roll").assertIsDisplayed()
        swipe(Offset(0.5f, 0.2f), Offset(0.5f, 0.6f)); compose.onNodeWithText("25").assertIsDisplayed()
        held(Offset(0.852f, 0.382f), Offset(0.8f, 0.55f), "86-ring-held"); rest(900); shot("87-ring-left")
    }

    /**
     * The phone is busy for a moment while a swipe starts on an instrument: the wait for a resting finger ends before
     * its movement arrives. It is still a swipe: the page turns, and neither the hand nor the time was taken.
     */
    @Test fun aSwipeOnABusyPhone() = walk(setup()) {
        go { stopFocus() }
        late(Offset(0.5f, 0.69f), Offset(0.5f, 0.3f)); shot("88-late-home-swipe")
        compose.onNodeWithText("Swipe in any direction").assertDoesNotExist()
        next()
        late(Offset(0.862f, 0.43f), Offset(0.862f, 0.1f)); shot("89-late-ring-swipe")
        compose.onNodeWithText("Roll").assertIsDisplayed()
        swipe(Offset(0.5f, 0.2f), Offset(0.5f, 0.6f)); compose.onNodeWithText("25").assertIsDisplayed()
        // Only a press and an end, nothing between: over the ring, and beside it back again.
        late(Offset(0.862f, 0.43f), Offset(0.862f, 0.1f), moves = false); compose.onNodeWithText("Roll").assertIsDisplayed()
        late(Offset(0.5f, 0.2f), Offset(0.5f, 0.6f), moves = false); compose.onNodeWithText("25").assertIsDisplayed()
    }

    /** Nothing an app was carried to (another app, a place at the top) keeps the pages from turning afterwards. */
    @Test fun aCarriedAppLeavesThePagesFree() = walk(setup()) {
        fun carry(from: String, to: Offset?, onto: String?) {
            val c = compose.onAllNodesWithText(from).onFirst().fetchSemanticsNode().boundsInRoot.center
            val g = onto?.let { compose.onAllNodesWithText(it).onFirst().fetchSemanticsNode().boundsInRoot.center }
            root().performTouchInput { down(Offset(c.x, c.y - 60f)) }
            rest(800)
            root().performTouchInput {
                val b = g?.let { Offset(it.x, it.y - 60f) } ?: Offset(width * to!!.x, height * to.y)
                for (i in 1..10) moveTo(Offset(c.x + (b.x - c.x) * i / 10f, c.y - 60f + (b.y - c.y + 60f) * i / 10f), delayMillis = 16)
            }
            rest(300)
            root().performTouchInput { up() }
            rest()
        }
        val said = StringBuilder()
        var turned = 0
        fun turns(what: String) {
            val a = Offset(0.2f, 0.72f); val b = Offset(0.8f, 0.72f)
            for ((name, go) in listOf<Pair<String, () -> Unit>>("swipe" to { swipe(a, b) }, "all at once" to { late(a, b) }, "slow and all at once" to { late(a, b, ms = 420) }, "press and end" to { late(a, b, moves = false) })) {
                go(); val p = place()
                said.append("\n$what, $name: $p")
                val side = p.substringAfter("side ").toFloat()
                if (side < -0.5f) { turned++; toRight(); said.append(" and back: ${place()}") }
                else if (side > 0.5f) toLeft()
            }
        }
        next(); turns("before"); shot("f19-before-the-carry"); println("CARRIED: $said")
        carry("Contacts", null, "Files"); shot("f20-carried"); turns("onto an app")
        carry("Maps", Offset(0.25f, 0.16f), null); turns("to the top")
        println("CARRIED: $said")
        assertEquals("$said", 12, turned)
    }

    /**
     * Quick swipes in every direction, one into the other, some of them taken away by the system half way (the user's
     * phone, 2026-12-26: pages stood still between two screens). Whatever the fingers did, it ends on a whole screen.
     */
    @Test fun fastSwipesAlwaysEndOnAScreen() = fastSwipes(7)

    @Test @Config(qualifiers = ON_ITS_SIDE) fun fastSwipesOnItsSide() = fastSwipes(11)

    private fun fastSwipes(seed: Long) = walk(setup()) {
        go { stopFocus() }
        val r = java.util.Random(seed)
        val bad = ArrayList<String>()
        fun f(a: Float, b: Float) = a + (b - a) * r.nextFloat()
        repeat(40) { round ->
            val log = StringBuilder()
            repeat(2 + r.nextInt(6)) {
                val from = Offset(f(0.12f, 0.88f), f(0.16f, 0.88f))
                val far = f(0.12f, 0.6f)
                val to = when (r.nextInt(5)) {
                    0 -> from.copy(y = (from.y - far).coerceAtLeast(0.02f)); 1 -> from.copy(y = (from.y + far).coerceAtMost(0.97f))
                    2 -> from.copy(x = (from.x - far).coerceAtLeast(0.02f)); 3 -> from.copy(x = (from.x + far).coerceAtMost(0.98f))
                    else -> Offset((from.x + f(-0.5f, 0.5f)).coerceIn(0.02f, 0.98f), (from.y + f(-0.4f, 0.4f)).coerceIn(0.02f, 0.97f))
                }
                val end = if (r.nextInt(6) == 0) android.view.MotionEvent.ACTION_CANCEL else android.view.MotionEvent.ACTION_UP
                log.append("\n  $from -> $to ${if (end == android.view.MotionEvent.ACTION_CANCEL) "cancelled" else ""}")
                stroke(from, to, 2 + r.nextInt(7), 4L + r.nextInt(12), end, frames = r.nextInt(4) != 0)
                compose.mainClock.advanceTimeBy(r.nextInt(8) * 16L)
            }
            scenario.onActivity { while (vm.hub.value != Hub.None) vm.back(); vm.closeVoice(); if (vm.editor.value != null) vm.cancelEditor() }
            rest(2600)
            val p = place()
            if (!Regex("page -?\\d\\.0, side -?\\d\\.0").matches(p)) { bad += "round $round: $p$log"; shot("99-stuck-$round") }
        }
        println("FAST SWIPES: ${bad.size} of 40 rounds stood between screens\n" + bad.joinToString("\n"))
        assertEquals(bad.joinToString("\n"), 0, bad.size)
    }

    /** One's own colours reach every part of a page; both looks can be chosen from Settings, from either side. */
    @Test fun coloursAndLooks() = walk(setup().let { it.copy(line = it.line.update("focus") { p -> p.copy(accent = 0xFFE05BA5) }.update("cahangir") { p -> p.copy(accent = 0xFF3FCF7F) }) }) {
        next(); next(); shot("90-own-focus"); go { startFocus(25, false) }; shot("91-own-focus-running"); next(); next(); shot("92-own-cahangir")
        go { setLineHome(false) }; shot("93-classic")
        go { openSettings() }; shot("94-classic-settings")
        compose.onNodeWithText("One line").performTouchInput { down(center); up() }
        rest(2500); shot("95-line-again")
        compose.onNodeWithText("Swipe in any direction").assertDoesNotExist()
    }
}
