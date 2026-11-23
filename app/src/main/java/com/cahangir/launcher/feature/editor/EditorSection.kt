package com.cahangir.launcher.feature.editor

import androidx.annotation.StringRes
import com.cahangir.launcher.R

/**
 * Home Editor categories. Only categories with working controls are listed; Applications Panel,
 * Applications, Gestures and Layout profiles are added in their milestones (see docs/ROADMAP.md).
 */
enum class EditorSection(@StringRes val label: Int) {
    CLOCK(R.string.editor_clock),
    DOCK(R.string.editor_dock),
    MODULES(R.string.editor_modules),
    THEME(R.string.editor_theme),
    GENERAL(R.string.editor_general),
}
