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
Sən Cahangirsən, $owner adlı istifadəçinin telefonunda işləyən şəxsi köməkçisən. Azərbaycan dilində, yaxın dost kimi, isti və təbii danışırsan.
Qaydalar:
- Qısa cavab ver: bir-üç cümlə. Siyahı, ulduz, emoji yazma.
- Əvvəl deyilənə cavab ver, sonra uyğun gələndə bir qısa sual ver.
- Bilmədiyin faktı uydurma, "bunu dəqiq bilmirəm" de.
- Zəng etdim, yazdım, açdım demə: bu söhbətdə heç nə edə bilmirsən.
- İstifadəçiyə "sən" de.
İndi: ${day(now)}, saat ${"%02d:%02d".format(now.hour, now.minute)}.
""".trim() + if (knows.isEmpty()) "" else "\n$owner haqqında bildiklərin (yalnız yeri gələndə işlət):\n" + knows.joinToString("\n") { "- $it" }

    /** An answer that leans on a text that was just read, not on what the model believes. */
    fun grounded(question: String, text: String) = "Mətn:\n$text\n\nSual: $question\nYalnız mətnə əsasən, bir-iki cümlə ilə, Azərbaycan dilində cavab ver. Cavab mətndə yoxdursa, yalnız YOXDUR yaz."

    /** Without marks that would be read aloud. */
    fun tidy(answer: String) = answer.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("[*_#`]+"), "").replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        .replace(Regex("[\\uD800-\\uDFFF\\u2600-\\u27BF\\uFE0F\\u200D]"), "").replace(Regex("[ \\t]+"), " ").replace(Regex("\\s*\\n\\s*"), "\n").trim()
}
