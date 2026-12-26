package com.cahangir.launcher.feature.editor

import androidx.annotation.StringRes
import com.cahangir.launcher.R

/**
 * Home Editor categories. Only categories with working controls are listed; Gestures and
 * Layout profiles are added in their milestones (see docs/ROADMAP.md).
 */
enum class EditorSection(@StringRes val label: Int) {
    CLOCK(R.string.editor_clock),
    APPS_PANEL(R.string.editor_apps_panel),
    DOCK(R.string.editor_dock),
    MODULES(R.string.editor_modules),
    APPLICATIONS(R.string.editor_applications),
    THEME(R.string.editor_theme),
    LINE(R.string.line_customise),
    GENERAL(R.string.editor_general),
    MODES(R.string.editor_modes),
    GESTURES(R.string.editor_gestures),
    NOTIFICATIONS(R.string.editor_notifications),
    ICONS(R.string.editor_icons),
    PRIVACY(R.string.editor_privacy);

    /** On the one-line home: the page being changed stands small above the options. */
    val showsPage: Boolean get() = this == LINE || this == DOCK || this == APPLICATIONS || this == ICONS
}
