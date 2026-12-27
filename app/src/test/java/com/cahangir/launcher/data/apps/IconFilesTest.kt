package com.cahangir.launcher.data.apps

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Process
import com.cahangir.launcher.core.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class IconFilesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun app(stamp: Int, cls: String = "Main") = AppEntry(AppKey("app.one", cls, 0), "One", Process.myUserHandle(), stamp = stamp)
    private fun icon(color: Int) = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).also { it.eraseColor(color) }

    @Test fun comesBackAsItWasAndOnlyForThisVersion() {
        val f = IconFiles(folder.root, 48)
        f.write(f.name(app(1), 0), icon(Color.RED))
        f.write(f.name(app(1, "Other"), 0), icon(Color.GREEN))
        f.write(f.name(app(1), 7), icon(Color.BLUE))
        assertEquals(Color.RED, f.read(f.name(app(1), 0))!!.getPixel(20, 20))
        assertNull("updated: drawn anew", f.read(f.name(app(2), 0)))
        f.write(f.name(app(2), 0), icon(Color.WHITE))
        assertNull("the old version's file is gone", f.read(f.name(app(1), 0)))
        assertNotNull("another icon of the same app stays", f.read(f.name(app(1, "Other"), 0)))
        assertNotNull("and another look of this one", f.read(f.name(app(1), 7)))
    }

    @Test fun aBrokenFileIsNoIcon() {
        val f = IconFiles(folder.root, 48)
        java.io.File(folder.root, f.name(app(1), 0)).writeText("no picture")
        assertNull(f.read(f.name(app(1), 0)))
    }

    @Test fun theAppListComesBackFromItsFile() {
        val me = Process.myUserHandle()
        val list = listOf(
            AppEntry(AppKey("app.one", "app.one.Main", 0), "One\tand two", me, 4, 123L, -7),
            AppEntry(AppKey("app.two", "app.two.Main", 10), "Əla", me, -1, 5L, 9),
        )
        val back = AppListFile.read(AppListFile.write(list)) { me }
        assertEquals(list.map { it.copy(label = it.label.replace('\t', ' ')) }, back)
        assertEquals("a profile that is gone", 1, AppListFile.read(AppListFile.write(list)) { if (it == 0L) me else null }.size)
        assertEquals(0, AppListFile.read("something else") { me }.size)
    }
}
