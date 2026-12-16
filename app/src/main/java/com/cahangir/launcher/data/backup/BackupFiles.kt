package com.cahangir.launcher.data.backup

import android.content.Context
import android.net.Uri
import android.os.Process
import android.os.UserManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads and writes layout backup files the user picks (Storage Access Framework), and this phone's profiles. */
object BackupFiles {
    /** A backup is a few dozen KB; anything far bigger is not one. */
    private const val MAX_BYTES = 2 * 1024 * 1024

    /** This phone's main profile serial and its other profiles' (a work profile, a private space). */
    fun profiles(context: Context): Pair<Long, List<Long>> {
        val users = context.getSystemService(UserManager::class.java)
        val main = users.getSerialNumberForUser(Process.myUserHandle())
        val others = users.userProfiles.map { users.getSerialNumberForUser(it) }.filter { it != main && it >= 0 }
        return main to others
    }

    suspend fun write(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
    }

    suspend fun read(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readNBytesCompat(MAX_BYTES + 1)
                if (bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
