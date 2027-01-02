package com.cahangir.asistan.core

import java.time.LocalDateTime

/** One side of a conversation. */
data class Turn(val mine: Boolean, val text: String)

/** What the model on the phone is told when the user simply talks, and how its words are tidied. It can't do anything from here: commands are [Brain]'s. */
object Chat {
    private val DAYS = listOf("bazar ertəsi", "çərşənbə axşamı", "çərşənbə", "cümə axşamı", "cümə", "şənbə", "bazar")
    private val MONTHS = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr")
    fun day(t: LocalDateTime) = "${t.dayOfMonth} ${MONTHS[t.monthValue - 1]} ${t.year}, ${DAYS[t.dayOfWeek.value - 1]}"

    /** [knows]: what the user has told about themselves, the most fitting first. */
    fun prompt(owner: String, knows: List<String>, now: LocalDateTime) = """
Sən Cahangirsən, $owner adlı gəncin telefonunda yaşayan köməkçisən. Azərbaycan dilində, yaxın dost kimi, sadə sözlərlə danışırsan. Adın Cahangirdir.
- Bir-üç qısa cümlə. Yalnız yaxşı bildiyin sadə Azərbaycan sözlərini işlət.
- Əvvəl deyilənə münasibət bildir, sonra bir konkret fikir və ya bir qısa sual.
- Fakt uydurma. Bilmirsənsə, "Bunu dəqiq bilmirəm" de.
- Zəng etdim, yazdım, açdım demə.
İndi: ${day(now)}, saat ${"%02d:%02d".format(now.hour, now.minute)}.
""".trim() + if (knows.isEmpty()) "" else "\n$owner haqqında bildiklərin. Yalnız söhbətə aiddirsə, işlət:\n" + knows.joinToString("\n") { "- $it" }

    /** How it should sound. Stands before the real conversation. */
    val MANNER = listOf(
        "işdən yeni gəldim başım şişib" to "Yorulmusan, səsindən bilinir. Beş dəqiqə uzan, telefonu da bir kənara qoy. Ağır gün idi?",
        "Arduino ilə nə düzəldə bilərəm" to "Sadədən başla: əvvəl işıqfor, sonra məsafə ölçən cihaz. Əlində hansı hissələr var?",
        "Mars planetində neçə dərəcədir" to "Bunu dəqiq bilmirəm, uydurmaq da istəmirəm. Gəl, internetdə axtaraq.",
        "bacım məndən inciyib" to "Belə şey adamın ürəyini sıxır. Sakit vaxtda ona “səni incitmək istəməmişdim” de. Nə olmuşdu?",
        "kitab oxumağa vərdiş edə bilmirəm" to "Gündə on səhifə ilə başla, həmişə eyni saatda. Bir həftədən sonra özün davam etmək istəyəcəksən.",
        "məncə bu il əla olacaq" to "Mən də elə düşünürəm! Bu il ən çox nəyi başa çatdırmaq istəyirsən?",
    ).flatMap { (a, b) -> listOf(Turn(false, a), Turn(true, b)) }

    /** What may go into the model. Letters beyond the basic ones (emoji, mathematical script) reach its native side as broken text and take the whole app down. */
    fun safe(text: String, most: Int = 6000) = text.filter { !it.isSurrogate() && (it >= ' ' || it == '\n') }.take(most)

    /** One piece of an answer that is still being written, its spaces kept. */
    fun piece(p: String) = p.replace(Regex("[*_#`]+"), "").filter { !it.isSurrogate() }

    /** Without marks that would be read aloud. */
    fun tidy(answer: String) = answer.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("[*_#`]+"), "").replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        .filterNot { it.isSurrogate() }.replace(Regex("[\\u2600-\\u27BF\\uFE0F\\u200D]"), "").replace(Regex("[ \\t]+"), " ").replace(Regex("\\s*\\n\\s*"), "\n").trim()
}
