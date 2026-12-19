package com.cahangir.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.cahangir.launcher.core.model.NewFiles
import java.io.File

/**
 * Files made on the desktop (New › Text document / Word document). They live in Cahangir's own folder on the phone
 * (Android/data/…/files/Desktop, no storage permission needed) and are shared with other apps only through a content
 * address with a grant, for the one opening asked for.
 */
object DesktopFiles {
    private fun dir(context: Context): File =
        (context.getExternalFilesDir("Desktop") ?: File(context.filesDir, "desktop")).apply { mkdirs() }

    private fun authority(context: Context) = context.packageName + ".files"

    /** True for a file this desktop made (its address is Cahangir's own). */
    fun isOwn(context: Context, uri: String): Boolean = uri.startsWith("content://" + authority(context) + "/")

    private fun fileOf(context: Context, uri: String): File? = runCatching {
        val name = Uri.parse(uri).lastPathSegment ?: return null
        File(dir(context), name).takeIf { it.parentFile == dir(context) }
    }.getOrNull()

    /** Makes a new empty file of [kind]; returns its address and name, or null when it can't be written. */
    fun create(context: Context, kind: String, baseName: String): Pair<String, String>? = runCatching {
        val d = dir(context)
        val name = NewFiles.uniqueName(baseName, kind, d.list()?.toList().orEmpty())
        val file = File(d, name)
        if (kind == NewFiles.DOCX) file.writeBytes(NewFiles.docxBytes()) else file.writeText("")
        FileProvider.getUriForFile(context, authority(context), file).toString() to name
    }.getOrNull()

    /** Renames an own file (the extension stays); returns the new address and name, or null. */
    fun rename(context: Context, uri: String, typed: String): Pair<String, String>? = runCatching {
        val file = fileOf(context, uri) ?: return null
        val name = NewFiles.renamed(typed, file.extension) ?: return null
        if (name == file.name) return uri to name
        val target = File(dir(context), NewFiles.uniqueName(name.substringBeforeLast('.'), file.extension, dir(context).list()?.toList().orEmpty()))
        if (!file.renameTo(target)) return null
        FileProvider.getUriForFile(context, authority(context), target).toString() to target.name
    }.getOrNull()

    fun delete(context: Context, uri: String) { fileOf(context, uri)?.delete() }

    fun readText(context: Context, uri: String): String? =
        runCatching { context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()

    fun writeText(context: Context, uri: String, text: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(Uri.parse(uri), "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
    }.getOrDefault(false)

    /** Opens the file in another app: an editor first (it may write back), else a viewer; false when none is there. */
    fun openElsewhere(context: Context, uri: String, mime: String?): Boolean {
        val u = Uri.parse(uri)
        val own = isOwn(context, uri)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or
            (if (own) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        for (action in if (own) listOf(Intent.ACTION_EDIT, Intent.ACTION_VIEW) else listOf(Intent.ACTION_VIEW)) {
            val intent = Intent(action).setDataAndType(u, mime ?: "*/*").addFlags(flags)
            if (intent.resolveActivity(context.packageManager) == null) continue
            val chooser = Intent.createChooser(intent, null).addFlags(flags)
            if (runCatching { context.startActivity(chooser); true }.getOrDefault(false)) return true
        }
        return false
    }
}
