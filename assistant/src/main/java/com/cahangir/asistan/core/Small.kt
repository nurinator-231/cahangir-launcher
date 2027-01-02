package com.cahangir.asistan.core

/**
 * The words people say to someone rather than to a machine: greetings, thanks, "necəsən". Answered at once, without the model.
 * Only a sentence made of nothing else counts, so "Camala salam de" stays a message.
 */
object Small {
    /** [stays]: the assistant listens on; otherwise it leaves after the answer. */
    data class Answer(val text: String, val stays: Boolean = true)

    private val AROUND = setOf("cahangir", "ay", "a", "ey", "hey", "de", "da", "dostum", "qardas", "qaqa", "qaqas", "brat", "sene", "seni", "bes", "ve", "cox", "bir", "bu", "gun", "bugun", "indi", "men", "sen", "ele", "yaxsi", "onda", "ne", "her", "sey", "ucun", "aleykum", "aleykim", "eleykum", "eleykim")
    private val HI = setOf("salam", "salamlar", "selam", "slm", "aleykumsalam", "eleykumsalam", "salamaleykum", "salameleykum", "privet", "hello", "hi", "sabahin", "seherin", "axsamin", "gunun", "geceniz", "sabahiniz", "axsaminiz", "gununuz", "xeyir", "xeyre", "gunaydin", "xos", "gordum", "gorduk")
    private val HOW = setOf("necesen", "necesiz", "nece", "netersen", "neynirsen", "neynesen", "edirsen", "keyfin", "isler", "islerin", "gedir", "kefin", "veziyyetin", "halin", "vaxtin", "kecir", "nagarirsan", "nagayrirsan", "yaxsisan", "yaxsisanmi", "var", "yox")
    private val THANKS = setOf("sagol", "sag", "ol", "sagolasan", "sagolun", "tesekkur", "tesekkurler", "edirem", "minnetdaram", "spasibo", "var", "olasan", "komek", "etdin", "komeyin", "allah", "razi", "olsun")
    private val GOOD = setOf("ela", "ela", "super", "afferin", "aferin", "halal", "halaldi", "sene", "qesengsen", "qeseng", "gozel", "gozelsen", "aglisan", "agillisan", "agilli", "bravo", "maladec", "yaxsisan", "alasan", "elasan", "mohtesem", "mohtesemsen", "dahisen", "oldu", "alindi")
    private val BYE = setOf("hele", "helelik", "gorusenedek", "goruserik", "gorusenecen", "sagliqla", "qal", "qalin", "bagla", "baglan", "get", "gede", "bilersen", "besdir", "lazim", "deyil", "bay", "bye", "poka", "sagol", "sag", "ol")

    private fun only(w: List<String>, s: Set<String>, vararg key: String) = w.any { it in key } && w.all { it in s || it in AROUND }

    /** [n] grows with every answer, so that the same words are not said twice in a row. [part]: hour of the day. */
    fun answer(w: List<String>, owner: String, hour: Int, n: Int): Answer? {
        if (w.isEmpty() || w.size > 8) return null
        fun pick(vararg s: String) = s[Math.floorMod(n, s.size)]
        val t = " " + w.joinToString(" ") + " "
        val how = w.any { it in setOf("necesen", "necesiz", "netersen", "neynirsen", "nagarirsan", "nagayrirsan", "yaxsisan", "yaxsisanmi") } || " ne edirsen " in t || " keyfin nece" in t || " kefin nece" in t || " isler nece" in t || " islerin nece" in t
        val hi = w.any { it in setOf("salam", "salamlar", "selam", "slm", "aleykumsalam", "eleykumsalam", "salamaleykum", "salameleykum", "privet", "hello", "hi", "gunaydin") } || Regex(" (sabahin|seherin|axsamin|gunun|sabahiniz|axsaminiz|gununuz) xeyir ").containsMatchIn(t)
        if (hi && w.all { it in HI || it in HOW || it in AROUND }) {
            val day = when (hour) { in 5..10 -> "Sabahın xeyir"; in 11..17 -> "Salam"; in 18..22 -> "Axşamın xeyir"; else -> "Salam" }
            return Answer(if (how) pick("$day, $owner! Yaxşıyam, sən necəsən?", "Salam, $owner! Hər şey qaydasındadır. Səndə nə var, nə yox?", "$day! Mən yaxşıyam. Günün necə keçir?")
                else pick("$day, $owner! Necəsən?", "Salam, $owner! Nə edək?", "$day! Eşidirəm səni.", "Salam! Günün necə keçir?"))
        }
        if (how && w.all { it in HOW || it in AROUND }) return Answer(pick("Yaxşıyam, sağ ol. Sən necəsən?", "Əla! Sənə kömək etməyə hazıram. Səndə nə var?", "Hər şey qaydasındadır. Sənin günün necə keçir?"))
        if (only(w, BYE, "helelik", "gorusenedek", "gorusenecen", "goruserik", "bagla", "baglan", "sagliqla", "bay", "bye", "poka", "besdir") && w.size <= 5 && " lazim " !in t) return Answer(pick("Hələlik, $owner!", "Görüşənədək!", "Sağlıqla qal!"), false)
        if ((" sag ol " in t || w.any { it in setOf("sagol", "sagolasan", "sagolun", "tesekkur", "tesekkurler", "minnetdaram", "spasibo") }) && w.all { it in THANKS || it in GOOD || it in AROUND }) return Answer(pick("Dəyməz, $owner.", "Nə demək, həmişə.", "Buyur, buradayam."))
        if (only(w, GOOD, "afferin", "aferin", "halal", "halaldi", "bravo", "maladec", "qesengsen", "gozelsen", "aglisan", "agillisan", "elasan", "alasan", "mohtesemsen", "dahisen")) return Answer(pick("Sağ ol, $owner! Səninlə işləmək xoşdur.", "Sevindim! Sən öyrədirsən, mən öyrənirəm.", "Təşəkkür edirəm!"))
        if (" kimsen" in t && w.size <= 4 || t.contains(" adin ned") || t.contains(" adin ney") || " ozunu tanit" in t) return Answer("Mən Cahangirəm, $owner, sənin öz köməkçin. Telefonunda yaşayıram: zəng edirəm, yazıram, xatırladıram, söhbət də edirəm.")
        if (w.size <= 6 && w.any { it.startsWith("seni") || it == "sen" || it == "sene" } && w.any { it.startsWith("yarat") || it.startsWith("yarad") || it.startsWith("duzeld") || it.startsWith("qurub") || it.startsWith("yazib") } && w.any { it == "kim" }) return Answer("Məni sən qurdurmusan, $owner. Fikir sənindir, kodumu süni intellekt yazıb.")
        if (Regex(" (menim )?adim ne(dir|di|ydi)? ").containsMatchIn(t) || (" men kimem " in t)) return Answer("Sən Nurəlisən.".replace("Nurəli", owner))
        if (w.any { it.startsWith("zarafat") || it.startsWith("lətif") || it.startsWith("letif") || it.startsWith("anekdot") } && w.size <= 6 && w.any { it in setOf("danis", "de", "et", "ele", "soyle", "danisarsan", "deyersen") }) return Answer(JOKES[Math.floorMod(n, JOKES.size)])
        return null
    }

    private val JOKES = listOf(
        "Proqramçı dükana gedir. Evdən deyirlər: “Bir çörək al, yumurta olsa, on dənə”. O, on çörəklə qayıdır: “Yumurta var idi”.",
        "Müəllim soruşur: “Niyə gecikmisən?” Tələbə deyir: “Yolda nişan var idi: “Ehtiyatlı ol, məktəb”. Mən də yavaş getdim”.",
        "Wi-Fi ilə telefon evləndi. Toy yaxşı keçdi, amma əlaqə zəif idi.",
        "Telefonum mənə dedi: “Yaddaşım dolub”. Dedim: “Mənim də, imtahan həftəsidir”.",
        "Fizika müəllimi soruşur: “İşıq nə ilə yayılır?” Arxa sıradan səs gəlir: “Kommunal borcu ödəyəndə, çox sürətlə”.",
        "Zəngli saatla yarışırdıq. Hər səhər o qalib gəlir, mən də “beş dəqiqə də” deyib apellyasiya verirəm.",
        "Robot həkimə gedir: “Həkim, hər şeyi unuduram”. Həkim: “Nə vaxtdan?” Robot: “Nə nə vaxtdan?”",
    )
}
