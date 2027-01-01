package com.cahangir.asistan.core

/** Finds the installed app that was named ("İnstaqramı", "vatsapı", "Google Maps-ə"). */
object Apps {
    /** How names sound in Azerbaijani, next to how the apps write themselves. */
    private val SOUNDS = mapOf("instaqram" to "instagram", "insta" to "instagram", "vatsap" to "whatsapp", "vatsapp" to "whatsapp", "votsap" to "whatsapp",
        "whatsap" to "whatsapp", "yutub" to "youtube", "yutup" to "youtube", "feysbuk" to "facebook", "telegramm" to "telegram", "teleqram" to "telegram",
        "tiktak" to "tiktok", "kamera" to "camera", "qalereya" to "gallery", "ayarlar" to "settings", "parametrler" to "settings", "saat" to "clock",
        "teqvim" to "calendar", "xerite" to "maps", "xeriteler" to "maps", "mesajlar" to "messages", "telefon" to "phone", "kontaktlar" to "contacts",
        "kalkulyator" to "calculator", "hesablayici" to "calculator", "spotifa" to "spotify", "xrom" to "chrome", "qugl" to "google", "spotifay" to "spotify", "qeydler" to "notes", "fayllar" to "files",
        "cemini" to "gemini", "bolt" to "bolt")
    /** Words that mean an app and hardly anything else; where such a one stands in the sentence. */
    private val ONLY_APPS = setOf("instaqram", "instagram", "facebook", "insta", "vatsap", "vatsapp", "votsap", "whatsap", "whatsapp", "yutub", "yutup", "youtube", "feysbuk", "telegram", "teleqram", "tiktok", "tiktak", "kamera", "qalereya", "parametrler", "xerite", "teqvim",
        "kalkulyator", "hesablayici", "xrom", "chrome", "spotifay", "spotify", "spotifa", "cemini", "gemini", "netflix", "gmail")
    fun named(w: List<String>): Int? = w.indices.filter { i -> Az.stems(w[i]).any { it in ONLY_APPS } }.singleOrNull()

    private val EXTRA = setOf("app", "appi", "appini", "proqrami", "proqramini", "proqram", "tetbiqi", "tetbiqini", "oyunu", "oyununu")

    fun <K> find(said: String, apps: List<Pair<K, String>>): Pair<K, String>? {
        val words = Az.fold(said).split(' ').filter { it.isNotEmpty() && it !in EXTRA }
        if (words.isEmpty()) return null
        val last = Az.stems(words.last())
        val lasts = last + last.mapNotNull { SOUNDS[it] }
        val head = words.dropLast(1).map { SOUNDS[it] ?: it }
        val whole = lasts.map { (head + it).joinToString(" ") }
        fun tight(s: String) = s.replace(" ", "")
        var best: Pair<K, String>? = null
        var score = 0
        for (app in apps) {
            val name = Az.fold(app.second)
            val parts = name.split(' ')
            val s = when {
                whole.any { tight(it) == tight(name) } -> 1000 - name.length
                // All the said words stand in the app's name: "Maps" in "Google Maps"; the shorter name is the closer one.
                head.all { it in parts } && lasts.any { it.length >= 3 && it in parts } -> 500 - name.length
                whole.any { Az.near(tight(it), tight(name)) } -> 300 - name.length
                else -> 0
            }
            if (s > score) { score = s; best = app }
        }
        return best
    }
}
