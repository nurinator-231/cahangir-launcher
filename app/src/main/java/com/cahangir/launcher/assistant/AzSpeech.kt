package com.cahangir.launcher.assistant

/**
 * Phones rarely ship an Azerbaijani text-to-speech voice (Google's engine lists none), but almost all have Turkish.
 * Azerbaijani written in the Latin alphabet reads well with a Turkish voice once the few letters Turkish lacks are
 * replaced with the Turkish letter that sounds closest: ə → e, x → h, q → g (Azerbaijani q is a hard g).
 */
object AzSpeech {
    fun forTurkishVoice(text: String): String {
        val out = StringBuilder(text.length)
        for (ch in text) {
            out.append(
                when (ch) {
                    'ə' -> 'e'; 'Ə' -> 'E'
                    'x' -> 'h'; 'X' -> 'H'
                    'q' -> 'g'; 'Q' -> 'G'
                    else -> ch
                },
            )
        }
        return out.toString()
    }
}
