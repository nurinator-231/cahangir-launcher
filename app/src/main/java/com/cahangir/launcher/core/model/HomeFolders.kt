package com.cahangir.launcher.core.model

/**
 * A folder from All apps placed on the Apps panel or the dock. It is stored there as an ordinary [AppKey] whose user
 * serial ([USER]) no real user has, so the panel, dock, drag-and-drop and backup code keep working unchanged.
 * A folder that is deleted or left empty simply stops showing, like an uninstalled app.
 */
object HomeFolders {
    const val PACKAGE = "cahangir.home.folder"
    const val USER = -1L

    fun key(folderId: String): AppKey = AppKey(PACKAGE, folderId, USER)

    /** The folder id, or null when [key] is a real app. */
    fun idOf(key: AppKey): String? = if (key.packageName == PACKAGE && key.userSerial == USER && key.className.isNotEmpty()) key.className else null

    fun isFolder(key: AppKey): Boolean = idOf(key) != null

    /** Keys of the folders that can show on home: those that still hold at least one installed app. */
    fun <A> shown(folders: List<Pair<String, List<A>>>): Set<AppKey> =
        folders.asSequence().filter { it.second.isNotEmpty() }.mapTo(HashSet()) { key(it.first) }
}
