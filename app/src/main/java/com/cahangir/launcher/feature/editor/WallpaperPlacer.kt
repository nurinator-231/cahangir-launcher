package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.WallpaperFrame
import com.cahangir.launcher.data.wallpaper.OwnWallpaper
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.LocalLiquid
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Theme › Liquid glass › Position and size: the launcher's own wallpaper, placed like on a phone's wallpaper picker.
 * The whole screen is the frame; the picture moves under one finger and changes size with a pinch, the Size slider or a
 * double tap. Zoomed out below "fill", the screen around the picture is a soft, darker copy of it. Nothing changes on
 * the home until Set wallpaper ([onSet] makes the screen picture from the picked one).
 */
@Composable
fun WallpaperPlacer(
    zoom: Float,
    x: Float,
    y: Float,
    saving: Boolean,
    failed: Boolean,
    onSet: (zoom: Float, x: Float, y: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    // A light copy of the picked picture (about the screen's long side): the placer never holds the full picture.
    val preview by produceState<ImageBitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            val (_, h) = OwnWallpaper.screenSize(context)
            OwnWallpaper.loadPreview(context, max(h, 1600))
        }
    }
    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The panels here sit over the picture being placed, not over the home: plain 3D glass, not the bending kind.
        CompositionLocalProvider(LocalLiquid provides LocalLiquid.current.copy(backdrop = null)) {
        var size by remember { mutableStateOf(IntSize.Zero) }
        var z by remember { mutableFloatStateOf(zoom) }
        var cx by remember { mutableFloatStateOf(x) }
        var cy by remember { mutableFloatStateOf(y) }
        Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { size = it }) {
            val bmp = preview
            if (bmp != null && size.width > 0) {
                val pw = bmp.width.toFloat()
                val ph = bmp.height.toFloat()
                val sw = size.width.toFloat()
                val sh = size.height.toFloat()
                val minZ = WallpaperFrame.minZoom(pw, ph, sw, sh)
                // An older value (another screen shape) is brought into range once the picture is known.
                LaunchedEffect(bmp) {
                    z = WallpaperFrame.clampZoom(z, pw, ph, sw, sh)
                    WallpaperFrame.clampCentre(cx, cy, z, pw, ph, sw, sh).let { (a, b) -> cx = a; cy = b }
                }
                val r = WallpaperFrame.region(z, cx, cy, pw, ph, sw, sh)
                val s = sw / r.width
                val outside = r.left < -0.5f || r.top < -0.5f || r.right > pw + 0.5f || r.bottom > ph + 0.5f
                if (outside) Canvas(Modifier.fillMaxSize().blur(28.dp)) {
                    val k = max(sw / pw, sh / ph)
                    val fw = pw * k
                    val fh = ph * k
                    drawImage(bmp, dstOffset = IntOffset(((sw - fw) / 2f).roundToInt(), ((sh - fh) / 2f).roundToInt()),
                        dstSize = IntSize(fw.roundToInt(), fh.roundToInt()), filterQuality = FilterQuality.Low)
                    drawRect(Color.Black.copy(alpha = 0.35f))
                }
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(bmp, size) {
                            detectTransformGestures { centroid, pan, factor, _ ->
                                val (nz, nx, ny) = WallpaperFrame.transformed(z, cx, cy, pan.x, pan.y, factor,
                                    centroid.x - pan.x, centroid.y - pan.y, pw, ph, sw, sh)
                                z = nz; cx = nx; cy = ny
                            }
                        }
                        .pointerInput(bmp, size, "tap") {
                            detectTapGestures(onDoubleTap = { p: Offset ->
                                // Double tap: twice the size about the tapped point, or back to fill.
                                val factor = if (z > 1.05f) 1f / z else 2f / z
                                val (nz, nx, ny) = WallpaperFrame.transformed(z, cx, cy, 0f, 0f, factor, p.x, p.y, pw, ph, sw, sh)
                                z = nz; cx = nx; cy = ny
                            })
                        },
                ) {
                    // Only the part of the picture inside the frame is drawn, at its place on the screen.
                    val ix0 = max(0f, r.left)
                    val iy0 = max(0f, r.top)
                    val ix1 = minOf(pw, r.right)
                    val iy1 = minOf(ph, r.bottom)
                    if (ix1 > ix0 && iy1 > iy0) drawImage(
                        bmp,
                        srcOffset = IntOffset(ix0.toInt(), iy0.toInt()),
                        srcSize = IntSize((ix1 - ix0).roundToInt().coerceAtLeast(1), (iy1 - iy0).roundToInt().coerceAtLeast(1)),
                        dstOffset = IntOffset(((ix0 - r.left) * s).roundToInt(), ((iy0 - r.top) * s).roundToInt()),
                        dstSize = IntSize(((ix1 - ix0) * s).roundToInt(), ((iy1 - iy0) * s).roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                val shape = RoundedCornerShape(24.dp)
                Text(
                    stringResource(R.string.liquid_place_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CahangirColors.TextPrimary,
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(Spacing.m)
                        .glass(shape, level = GlassLevel.Solid).padding(horizontal = Spacing.m, vertical = Spacing.s),
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(Spacing.m)
                        .glass(shape, level = GlassLevel.Solid).padding(Spacing.m),
                ) {
                    SettingSlider(stringResource(R.string.liquid_place_size), z, minZ..WallpaperFrame.MAX_ZOOM, "${(z * 100).roundToInt()}%", { v ->
                        val (nz, nx, ny) = WallpaperFrame.transformed(z, cx, cy, 0f, 0f, v / z, sw / 2f, sh / 2f, pw, ph, sw, sh)
                        z = nz; cx = nx; cy = ny
                    })
                    if (failed) HintText(stringResource(R.string.liquid_place_failed))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        PillButton(stringResource(R.string.liquid_place_reset), { z = 1f; cx = 0.5f; cy = 0.5f }, primary = false, enabled = !saving)
                        PillButton(stringResource(R.string.cancel), onDismiss, primary = false, enabled = !saving)
                        PillButton(
                            stringResource(if (saving) R.string.liquid_place_saving else R.string.liquid_place_set),
                            { onSet(z, cx, cy) }, Modifier.weight(1f), enabled = !saving,
                        )
                    }
                }
            }
        }
        }
    }
}
