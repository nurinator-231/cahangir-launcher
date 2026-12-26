package com.cahangir.launcher.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.LiquidBackdrop
import com.cahangir.launcher.designsystem.LiquidEnv
import com.cahangir.launcher.designsystem.LiquidWallpaper
import com.cahangir.launcher.designsystem.LocalLiquid
import com.cahangir.launcher.designsystem.ThemeResolver
import com.cahangir.launcher.designsystem.buildBlurs
import com.cahangir.launcher.designsystem.liquidBlurRadiiDp
import com.cahangir.launcher.feature.cahangir.CahangirMenuSheet
import com.cahangir.launcher.feature.cahangir.CalendarGlance
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Real screens drawn to PNG on the JVM at the S25's size (1080 x 2340), so a design change can be looked at before an
 * APK exists. The wallpaper is a drawn test card: lines and blocks show whether the glass really bends what lies behind.
 * Output: app/build/renders.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-450dpi")
class RenderScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun wallpaper(): Bitmap {
        val b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.rgb(14, 30, 54))
        p.color = Color.rgb(196, 206, 220); c.drawRect(0f, 1500f, 1080f, 1720f, p)
        p.color = Color.rgb(220, 70, 40); c.drawRect(90f, 1380f, 520f, 1440f, p)
        p.color = Color.rgb(90, 130, 190); p.strokeWidth = 6f
        for (i in 0..18) c.drawLine(0f, i * 130f, 1080f, i * 130f + 200f, p)
        return b
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        val theme = ThemeConfig()
        val bmp = wallpaper()
        val dm = compose.activity.resources.displayMetrics
        val backdrop = LiquidBackdrop().apply {
            sharp = bmp.asImageBitmap()
            blurs = buildBlurs(bmp, 2340, liquidBlurRadiiDp(theme.liquid).map { it * dm.density })
        }
        compose.setContent {
            CahangirTheme(ThemeResolver.resolve(theme, null)) {
                CompositionLocalProvider(LocalLiquid provides LiquidEnv(theme.liquid, backdrop, true)) {
                    Box(Modifier.fillMaxSize()) { LiquidWallpaper(bmp.asImageBitmap(), backdrop); content() }
                }
            }
        }
        compose.waitForIdle()
        val out = File("build/renders").apply { mkdirs() }
        File(out, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun cahangirMenu() = shot("cahangir-menu") {
        CahangirMenuSheet(connected = true, glance = CalendarGlance(225, "12:00 Xətti cəbr"), onDestination = {}, onClose = {})
    }
}
