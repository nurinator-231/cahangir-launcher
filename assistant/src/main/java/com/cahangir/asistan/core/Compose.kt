package com.cahangir.asistan.core

/** "Ayselə təbrik yaz": the words for the messages people ask to be written for them. Written by hand, because these go to others. */
object Compose {
    private val KINDS: List<Pair<Regex, (String) -> List<String>>> = listOf(
        Regex("^(ad gun\\w*|dogum gun\\w*)( gozel| bir)*( tebrik\\w*| mesaj\\w*| tebriki mesaj\\w*)*$") to { n -> listOf("$n, ad günün mübarək! Sənə möhkəm sağlamlıq, sevinc və arzularının gerçəkləşməsini arzulayıram.", "Ad günün mübarək, $n! Yeni yaşın sənə uğur və xoş günlər gətirsin.") },
        Regex("^yeni il( bayram\\w*)?( tebrik\\w*| mesaj\\w*)*$") to { n -> listOf("$n, yeni ilin mübarək! Bu il sənə sağlamlıq, uğur və çoxlu sevinc gətirsin.", "Yeni ilin xeyirli olsun, $n!") },
        Regex("^novruz( bayram\\w*)?( tebrik\\w*| mesaj\\w*)*$") to { n -> listOf("$n, Novruz bayramın mübarək! Evinizdən ruzi, sevinc və bərəkət əskik olmasın.", "Novruzun mübarək, $n! Hər günün bayram olsun.") },
        Regex("^(bir |gozel )?(tebrik\\w*)( mesaj\\w*)?$") to { n -> listOf("$n, təbrik edirəm! Uğurların daim olsun.", "Səni ürəkdən təbrik edirəm, $n!") },
        Regex("^(uzrxahliq|uzr)( mesaj\\w*)?( iste\\w*)?$") to { n -> listOf("$n, üzr istəyirəm. Səni incitmək istəməmişdim.", "Məni bağışla, $n. Haqlısan, səhv etmişəm.") },
        Regex("^(tesekkur|minnetdarliq)( mesaj\\w*)?( et\\w*)?$") to { n -> listOf("$n, çox sağ ol! Köməyin mənim üçün çox dəyərlidir.", "Təşəkkür edirəm, $n!") },
        Regex("^(bassagligi)( mesaj\\w*)?$") to { n -> listOf("$n, Allah rəhmət eləsin. Dərdinə şərikəm, bir şey lazım olsa, yanındayam.") },
    )
    /** Ready messages when [text] only names what should be written; empty when it is the message itself. */
    fun of(text: String, name: String): List<String> { val t = Az.words(text).joinToString(" ") { Az.fold(it) }; val n = name.split(' ').first(); return KINDS.firstOrNull { it.first.matches(t) }?.second?.invoke(n).orEmpty() }
}
