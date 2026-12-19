package com.cahangir.launcher.core.model

/**
 * The dock's "recent" strip: apps opened today, the latest first, each once. From Android's usage events when the user
 * gave Usage access (so apps opened from a notification or another app count too), otherwise from this launcher's own
 * launches. Pure, unit-tested.
 */
object RecentApps {
    const val LIMIT = 8

    /** Packages that are never listed: the system UI, the phone's own launcher screens and settings panels. */
    val NEVER = setOf("android", "com.android.systemui", "com.sec.android.app.launcher", "com.google.android.apps.nexuslauncher",
        "com.android.launcher3", "com.samsung.android.app.cocktailbarservice")

    /** [opened] = (package, time) in any order; the newest first, each package once, without [exclude]. */
    fun order(opened: List<Pair<String, Long>>, exclude: Set<String>, limit: Int = LIMIT): List<String> =
        opened.asSequence()
            .filter { (pkg, _) -> pkg.isNotBlank() && pkg !in exclude && pkg !in NEVER }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
            .toList()

    /** Both sources together (an app opened from the launcher may not be in the usage events yet). */
    fun merge(usage: List<Pair<String, Long>>, launcher: List<Pair<String, Long>>): List<Pair<String, Long>> = usage + launcher
}
