package com.cahangir.asistan.core

/** An app that carries messages to people: what it is called, and what can be done in it. */
data class Way(val name: String, val packages: List<String>, private val said: Set<String>, /** The chat opens with the words already in it. */ val ready: Boolean = false, /** Contacts are known there by their phone number. */ val byNumber: Boolean = false, /** The last part of the contact row it adds to the phone's own contacts. */ val row: String = "") {
    fun isSaid(folded: String): Boolean = Az.stems(folded).any { it in said } || said.any { folded == it + "la" || folded == it + "le" || folded == it + "nan" || folded == it + "nen" }
}

object Ways {
    const val WHATSAPP = "WhatsApp"; const val TELEGRAM = "Telegram"; const val SMS = "SMS"; const val MAIL = "E-poçt"
    val all = listOf(
        Way(WHATSAPP, listOf("com.whatsapp", "com.whatsapp.w4b"), setOf("whatsapp", "whatsap", "vatsap", "vatsapp", "votsap", "votsapp", "vp", "wp", "watsap", "vatsab"), true, true, "com.whatsapp.profile"),
        Way(TELEGRAM, listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"), setOf("telegram", "teleqram", "telegramm", "telgram", "telqram", "teleqramm", "tg"), true, true, "org.telegram.messenger.android.profile"),
        Way("Instagram", listOf("com.instagram.android"), setOf("instagram", "instaqram", "insta", "instagramm", "instqram")),
        Way("Messenger", listOf("com.facebook.orca"), setOf("messenger", "mesencer", "messencer", "mesenger", "facebook", "feysbuk", "fb")),
        Way("Viber", listOf("com.viber.voip"), setOf("viber", "vayber", "vaybr"), false, true, "com.viber.voip.viber_number_message"),
        Way("Signal", listOf("org.thoughtcrime.securesms"), setOf("signal", "siqnal"), false, true, "org.thoughtcrime.securesms.contact"),
        Way("Snapchat", listOf("com.snapchat.android"), setOf("snapchat", "snap", "snepcat", "snapcat")),
        Way("Discord", listOf("com.discord"), setOf("discord", "diskord")),
        Way("TikTok", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), setOf("tiktok", "tiktak", "tikitok")),
        Way("X", listOf("com.twitter.android"), setOf("twitter", "tvitter", "tviter")),
        Way("LinkedIn", listOf("com.linkedin.android"), setOf("linkedin", "linkdin", "linkedn")),
        Way("VK", listOf("com.vkontakte.android"), setOf("vkontakte", "vk")),
        Way("Teams", listOf("com.microsoft.teams"), setOf("teams", "tims")),
        Way("Slack", listOf("com.Slack"), setOf("slack", "slek")),
        Way(MAIL, emptyList(), setOf("mail", "email", "gmail", "imeyl", "meyl", "epoct", "poct"), true),
        Way(SMS, emptyList(), setOf("smsle", "smsnen", "esemes"), true, true),
    )
    fun of(name: String) = all.firstOrNull { it.name == name }
    fun byPackage(p: String) = all.firstOrNull { p in it.packages }
    fun named(folded: String): Way? = all.firstOrNull { it.isSaid(folded) }
}
