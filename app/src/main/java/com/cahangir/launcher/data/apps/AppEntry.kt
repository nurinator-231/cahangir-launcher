package com.cahangir.launcher.data.apps

import android.os.UserHandle
import com.cahangir.launcher.core.model.AppKey

/** A launchable activity as shown in Applications, the panel and the dock. */
data class AppEntry(
    val key: AppKey,
    val label: String,
    val user: UserHandle,
    /** System app category (`ApplicationInfo.category`), or [android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED]. */
    val category: Int = -1,
    /** When the package was first installed, for the "Newest" sort. */
    val installedAt: Long = 0L,
    /** Changes with every install and update of the app (its folder on the phone is new then): which saved icon still fits. */
    val stamp: Int = 0,
)
