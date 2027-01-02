package com.cahangir.asistan.core

/** What never goes into anything learned, nor to the model, nor to a stronger one: passwords, codes, cards. What the user asked to be remembered is still remembered, only not passed on. */
object Private {
    private val WORDS = listOf("parol", "sifre", "password", "pin", "cvv", "cvc", "otp", "iban", "kart nomre", "karti nomre", "kartin nomre", "tesdiq kod", "sms kod", "kodu", "kodum", "seriya nomre", "fin kod")
    private val DIGITS = Regex("(?:\\d[ -]?){6,}")
    fun holds(text: String): Boolean { val t = " " + Az.fold(text); return WORDS.any { " $it" in t } || DIGITS.containsMatchIn(text) }
}
