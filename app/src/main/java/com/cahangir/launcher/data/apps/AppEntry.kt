package com.cahangir.launcher.data.apps

import android.os.UserHandle
import com.cahangir.launcher.core.model.AppKey

/** A launchable activity as shown in the drawer and dock. */
data class AppEntry(
    val key: AppKey,
    val label: String,
    val user: UserHandle,
)
