package com.cahangir.launcher.feature.editor

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.GlassMode
import com.cahangir.launcher.core.config.LiquidConfig
import com.cahangir.launcher.data.wallpaper.OwnWallpaper
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Theme › Liquid glass: the same five controls as the theme lab the user tuned on 2026-12-19, plus the mode and the
 * launcher's own wallpaper (the glass can only bend a picture the launcher draws itself).
 */
@Composable
fun LiquidGlassGroup(liquid: LiquidConfig, edit: (String?, (LiquidConfig) -> LiquidConfig) -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val currentEdit by rememberUpdatedState(edit)
    var failed by remember { mutableStateOf(false) }
    // Position and size (like a phone's wallpaper picker); it opens by itself after a new picture is picked.
    var placing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var placeFailed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { OwnWallpaper.save(context, uri) }
            failed = !ok
            if (ok) {
                currentEdit(null) { it.copy(ownWallpaper = true, wallpaperStamp = System.currentTimeMillis(), wallpaperZoom = 1f, wallpaperX = 0.5f, wallpaperY = 0.5f) }
                placeFailed = false
                placing = true
            }
        }
    }
    if (placing) WallpaperPlacer(
        zoom = liquid.wallpaperZoom, x = liquid.wallpaperX, y = liquid.wallpaperY, saving = saving, failed = placeFailed,
        onSet = { z, x, y ->
            saving = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { OwnWallpaper.render(context, z, x, y) }
                saving = false
                placeFailed = !ok
                if (ok) {
                    currentEdit(null) { it.copy(wallpaperZoom = z, wallpaperX = x, wallpaperY = y, wallpaperStamp = System.currentTimeMillis()) }
                    placing = false
                }
            }
        },
        onDismiss = { placing = false },
    )
    EditorGroup(stringResource(R.string.liquid_title)) {
        ChoiceRow(stringResource(R.string.liquid_mode), GlassMode.entries, liquid.mode, {
            stringResource(when (it) { GlassMode.REGULAR -> R.string.liquid_mode_regular; GlassMode.CLEAR -> R.string.liquid_mode_clear; GlassMode.SOLID -> R.string.liquid_mode_solid })
        }) { m -> edit(null) { it.copy(mode = m) } }
        HintText(stringResource(when (liquid.mode) {
            GlassMode.REGULAR -> R.string.liquid_mode_regular_hint
            GlassMode.CLEAR -> R.string.liquid_mode_clear_hint
            GlassMode.SOLID -> R.string.liquid_mode_solid_hint
        }))
        if (!liquid.ownWallpaper) HintText(stringResource(R.string.liquid_needs_wallpaper))
        if (Build.VERSION.SDK_INT < 33) HintText(stringResource(R.string.liquid_android12))
        if (failed) HintText(stringResource(R.string.liquid_wallpaper_failed))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(
                stringResource(if (liquid.ownWallpaper) R.string.liquid_change_wallpaper else R.string.liquid_pick_wallpaper),
                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            )
            if (liquid.ownWallpaper) PillButton(stringResource(R.string.liquid_place_wallpaper), { placeFailed = false; placing = true }, primary = false)
        }
        if (liquid.ownWallpaper) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(R.string.liquid_use_system_wallpaper), {
                edit(null) { it.copy(ownWallpaper = false) }
                scope.launch(Dispatchers.IO) { OwnWallpaper.clear(context) }
            }, primary = false)
        }
        SettingSlider(stringResource(R.string.liquid_refraction), liquid.refraction, 0f..2f, two(liquid.refraction), { v -> edit("liquid.refr") { it.copy(refraction = v) } })
        SettingSlider(stringResource(R.string.liquid_bezel), liquid.bezel, 6f..40f, "${liquid.bezel.roundToInt()} dp", { v -> edit("liquid.bezel") { it.copy(bezel = v.roundToInt().toFloat()) } })
        SettingSlider(stringResource(R.string.liquid_frost), liquid.frost, 0f..24f, "${liquid.frost.roundToInt()} dp", { v -> edit("liquid.frost") { it.copy(frost = v.roundToInt().toFloat()) } })
        SettingSlider(stringResource(R.string.liquid_dispersion), liquid.dispersion, 0f..0.3f, two(liquid.dispersion), { v -> edit("liquid.disp") { it.copy(dispersion = v) } })
        SettingSlider(stringResource(R.string.liquid_elevation), liquid.elevation, 0f..2f, two(liquid.elevation), { v -> edit("liquid.elev") { it.copy(elevation = v) } })
        PillButton(stringResource(R.string.liquid_reset), {
            edit(null) { it.copy(refraction = 1f, bezel = 23f, frost = 1f, dispersion = 0.04f, elevation = 1f) }
        }, primary = false)
    }
}

private fun two(v: Float) = "%.2f".format(v)
