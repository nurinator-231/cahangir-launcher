package com.cahangir.launcher.core.system

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Primary color of the current system wallpaper (public API, no permission), for the
 * Adaptive Wallpaper theme. Event driven via OnColorsChangedListener; never reads pixels.
 */
class WallpaperPalette(context: Context, private val scope: CoroutineScope) {
    private val manager = WallpaperManager.getInstance(context)
    private val _primary = MutableStateFlow<Int?>(null)
    val primaryColor: StateFlow<Int?> = _primary.asStateFlow()

    /** The wallpaper's own hint (HINT_SUPPORTS_DARK_TEXT): whether dark text reads well on it. Null = unknown. */
    private val _darkText = MutableStateFlow<Boolean?>(null)
    val supportsDarkText: StateFlow<Boolean?> = _darkText.asStateFlow()

    private fun publish(colors: WallpaperColors?) {
        _primary.value = colors?.primaryColor?.toArgb()
        _darkText.value = colors?.let { it.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 }
    }
    private var started = false

    fun start() {
        if (started) return
        started = true
        manager.addOnColorsChangedListener({ colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) publish(colors)
        }, Handler(Looper.getMainLooper()))
        scope.launch(Dispatchers.IO) {
            publish(runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull())
        }
    }
}
