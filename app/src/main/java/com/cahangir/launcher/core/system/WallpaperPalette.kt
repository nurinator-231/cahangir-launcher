package com.cahangir.launcher.core.system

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
    private var started = false

    fun start() {
        if (started) return
        started = true
        manager.addOnColorsChangedListener({ colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) _primary.value = colors?.primaryColor?.toArgb()
        }, Handler(Looper.getMainLooper()))
        scope.launch(Dispatchers.IO) {
            _primary.value = runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb() }.getOrNull()
        }
    }
}
