package com.cahangir.launcher.core.config

import kotlinx.serialization.Serializable

/** The outline app icons are cut to. SYSTEM keeps each icon as the app ships it. */
@Serializable
enum class IconShape { SYSTEM, CIRCLE, SQUIRCLE, ROUNDED, TEARDROP }

/** The colour of monochrome (themed) icons. */
@Serializable
enum class IconTint { ACCENT, WHITE }

/**
 * How app icons look everywhere (home, dock, All apps, folders, search). Defaults keep the icons exactly as the
 * apps ship them, so turning this on is always the user's choice.
 */
@Serializable
data class IconsConfig(
    val shape: IconShape = IconShape.SYSTEM,
    /** Package of an installed icon pack, or null for the apps' own icons. */
    val pack: String? = null,
    /** One-colour icons from the app's themed layer (Android 13+); apps without one are shown in grey. */
    val monochrome: Boolean = false,
    val monoTint: IconTint = IconTint.ACCENT,
    /** A soft top light and bottom shade on each icon, like the glass keys elsewhere. */
    val depth: Boolean = false,
) {
    fun sanitized() = copy(pack = pack?.trim()?.takeIf { it.isNotEmpty() && it.length <= 200 })
}
