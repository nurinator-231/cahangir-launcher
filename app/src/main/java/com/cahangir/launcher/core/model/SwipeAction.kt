package com.cahangir.launcher.core.model

/**
 * What a quick swipe up on an app icon does (chosen by the user in the icon's menu). Stored as one short string per
 * app in [com.cahangir.launcher.data.apps.SwipeShortcuts]. Pure Kotlin, unit-tested.
 */
sealed interface SwipeAction {
    /** One of this app's own shortcuts (manifest, dynamic, or one pinned to Cahangir, e.g. a WhatsApp group). */
    data class Shortcut(val id: String) : SwipeAction
    /** Another app. [appId] is [AppUsage.idOf] of its key. */
    data class OpenApp(val appId: String, val label: String) : SwipeAction
    /** A contact, picked from the phone's contacts: call, text, or a WhatsApp chat. */
    data class Contact(val how: How, val number: String, val name: String) : SwipeAction
    /** A web address the user typed (https only). */
    data class Link(val url: String) : SwipeAction

    enum class How { CALL, SMS, WHATSAPP }

    companion object {
        private const val SEP = '\u001f'

        fun encode(a: SwipeAction): String = when (a) {
            is Shortcut -> listOf("s", a.id)
            is OpenApp -> listOf("a", a.appId, a.label)
            is Contact -> listOf("c", a.how.name, a.number, a.name)
            is Link -> listOf("u", a.url)
        }.joinToString(SEP.toString())

        /** Older builds stored a bare shortcut id. Unknown or broken values read as null (nothing set). */
        fun decode(s: String?): SwipeAction? {
            if (s.isNullOrEmpty()) return null
            if (SEP !in s) return Shortcut(s)
            val p = s.split(SEP)
            return when (p[0]) {
                "s" -> p.getOrNull(1)?.let(::Shortcut)
                "a" -> if (p.size >= 3) OpenApp(p[1], p[2]) else null
                "c" -> if (p.size >= 4) runCatching { Contact(How.valueOf(p[1]), p[2], p[3]) }.getOrNull() else null
                "u" -> p.getOrNull(1)?.let { normalizeUrl(it) }?.let(::Link)
                else -> null
            }
        }

        /**
         * A typed address made safe to open: "example.com" becomes "https://example.com"; anything that is not a plain
         * http(s) address (javascript:, file:, intent: …) or has spaces is refused (null).
         */
        fun normalizeUrl(text: String): String? {
            val t = text.trim()
            if (t.isEmpty() || t.any { it.isWhitespace() }) return null
            val withScheme = if ("://" in t) t else "https://$t"
            val scheme = withScheme.substringBefore("://").lowercase()
            if (scheme != "https" && scheme != "http") return null
            val host = withScheme.substringAfter("://").substringBefore('/').substringBefore('?')
            return if (host.isNotEmpty() && '.' in host) withScheme else null
        }

        /** Digits for a WhatsApp chat link ("+994 50 123 45 67" → "994501234567"); null when too short to be a number. */
        fun whatsappDigits(e164OrNumber: String): String? = e164OrNumber.filter { it.isDigit() }.takeIf { it.length >= 7 }
    }
}
