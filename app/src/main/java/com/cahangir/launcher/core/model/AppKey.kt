package com.cahangir.launcher.core.model

import kotlinx.serialization.Serializable

/**
 * Stable, persistable identity of a launchable activity for a specific user profile.
 * Encoded as `package/class#userSerial` (none of those characters are legal in
 * package or class names, which keeps decoding unambiguous).
 */
@Serializable
data class AppKey(
    val packageName: String,
    val className: String,
    val userSerial: Long,
) {
    fun encode(): String = "$packageName/$className#$userSerial"

    companion object {
        fun decode(raw: String): AppKey? {
            val slash = raw.indexOf('/')
            val hash = raw.lastIndexOf('#')
            if (slash <= 0 || hash <= slash + 1) return null
            val serial = raw.substring(hash + 1).toLongOrNull() ?: return null
            return AppKey(raw.substring(0, slash), raw.substring(slash + 1, hash), serial)
        }
    }
}

/** Legacy (0.1.0) dock encoding `key|key|key`. Only used to import old preferences. */
object LegacyDockCodec {
    fun encode(keys: List<AppKey>): String = keys.joinToString("|") { it.encode() }

    fun decode(raw: String?): List<AppKey> =
        raw.orEmpty().split('|').mapNotNull { AppKey.decode(it) }.distinct()
}

/** Returns a copy with the element at [index] moved by [delta] positions, or the same list if out of range. */
fun <T> List<T>.moved(index: Int, delta: Int): List<T> {
    val target = index + delta
    if (index !in indices || target !in indices) return this
    return toMutableList().apply { add(target, removeAt(index)) }
}
