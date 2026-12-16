package com.cahangir.launcher.core.search

/**
 * System settings pages search can open directly ("wifi", "batareya", "bluetooth"...). Pure: the Android intent
 * action for each lives with the UI. Keywords in English and Azerbaijani.
 */
enum class SettingsShortcut(val keywords: List<String>) {
    WIFI(listOf("wifi", "wi-fi", "wireless", "internet", "simsiz", "şəbəkə")),
    BLUETOOTH(listOf("bluetooth", "bt", "qulaqlıq", "headphones")),
    MOBILE_DATA(listOf("mobile data", "data", "sim", "mobil internet", "mobil data")),
    HOTSPOT(listOf("hotspot", "tethering", "modem", "paylaşım")),
    AIRPLANE(listOf("airplane", "flight mode", "uçuş rejimi", "təyyarə")),
    DISPLAY(listOf("display", "brightness", "screen", "ekran", "parlaqlıq", "dark mode", "qaranlıq")),
    SOUND(listOf("sound", "volume", "ringtone", "vibrate", "səs", "zəng səsi", "titrəmə")),
    BATTERY(listOf("battery", "power saving", "batareya", "enerji", "şarj")),
    NOTIFICATIONS(listOf("notifications", "bildirişlər", "bildiriş")),
    DO_NOT_DISTURB(listOf("do not disturb", "dnd", "narahat etməyin", "sakit")),
    APPS(listOf("apps", "applications", "tətbiqlər", "proqramlar")),
    STORAGE(listOf("storage", "memory", "yaddaş", "space")),
    LOCATION(listOf("location", "gps", "məkan", "yer")),
    SECURITY(listOf("security", "lock screen", "fingerprint", "təhlükəsizlik", "kilid", "barmaq izi")),
    PRIVACY(listOf("privacy", "permissions", "məxfilik", "icazələr")),
    ACCESSIBILITY(listOf("accessibility", "əlçatanlıq")),
    DATE_TIME(listOf("date", "time", "tarix", "saat", "vaxt")),
    LANGUAGE(listOf("language", "keyboard", "dil", "klaviatura")),
    NFC(listOf("nfc", "contactless", "temassız", "ödəniş")),
    DEVELOPER(listOf("developer options", "usb debugging", "tərtibatçı")),
    ABOUT(listOf("about phone", "telefon haqqında", "model", "android version")),
    HOME_APP(listOf("default home", "launcher", "home app", "əsas ekran")),
    ;

    companion object {
        /** Up to [limit] shortcuts whose keywords match [query] (at least 2 characters), best first. */
        fun match(query: String, limit: Int = 3): List<SettingsShortcut> {
            val q = SearchText.normalize(query)
            if (q.length < 2) return emptyList()
            return entries.mapNotNull { s ->
                val score = s.keywords.minOfOrNull { k ->
                    val n = SearchText.normalize(k)
                    when {
                        n == q -> 0
                        n.startsWith(q) -> 1
                        n.split(' ').any { it.startsWith(q) } -> 2
                        q.length >= 4 && n.contains(q) -> 3
                        else -> Int.MAX_VALUE
                    }
                } ?: Int.MAX_VALUE
                if (score == Int.MAX_VALUE) null else s to score
            }.sortedBy { it.second }.take(limit).map { it.first }
        }
    }
}
