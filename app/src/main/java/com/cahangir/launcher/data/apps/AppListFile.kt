package com.cahangir.launcher.data.apps

import android.os.UserHandle
import com.cahangir.launcher.core.model.AppKey

/** The app list as text, one app a line, so a new start has it before Android has been asked. Pure, unit-tested. */
internal object AppListFile {
    private const val HEAD = "apps 1"

    fun write(apps: List<AppEntry>): String = buildString {
        appendLine(HEAD)
        apps.forEach { a ->
            append(listOf(a.key.packageName, a.key.className, a.key.userSerial, a.category, a.installedAt, a.stamp, a.label.replace('\t', ' ').replace('\n', ' ')).joinToString("\t")).append('\n')
        }
    }

    /** Apps of a profile that is gone ([user] gives null) and lines that cannot be read are left out. */
    fun read(text: String, user: (Long) -> UserHandle?): List<AppEntry> {
        val lines = text.lineSequence().iterator()
        if (!lines.hasNext() || lines.next() != HEAD) return emptyList()
        val users = HashMap<Long, UserHandle?>()
        val out = ArrayList<AppEntry>()
        for (l in lines) {
            val p = l.split('\t')
            if (p.size != 7) continue
            val serial = p[2].toLongOrNull() ?: continue
            val who = users.getOrPut(serial) { user(serial) } ?: continue
            out += AppEntry(AppKey(p[0], p[1], serial), p[6], who, p[3].toIntOrNull() ?: -1, p[4].toLongOrNull() ?: 0L, p[5].toIntOrNull() ?: 0)
        }
        return out
    }
}
