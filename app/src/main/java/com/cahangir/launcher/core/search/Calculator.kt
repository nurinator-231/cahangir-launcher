package com.cahangir.launcher.core.search

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.pow

/**
 * The calculator in search: `12*(3+4)`, `2^10`, `80*15%` → a number (`%` divides by 100). Pure, unit-tested.
 * Only answers input that is clearly arithmetic (digits and at least one operator), so a plain number or an app
 * name never shows a result. `×`, `÷`, `−` and a comma as the decimal mark (`2,5*4`) are accepted.
 */
object Calculator {
    /** The value, or null when [input] isn't arithmetic (or divides by zero, or overflows). */
    fun evaluate(input: String): Double? {
        val text = normalize(input) ?: return null
        val parser = Parser(text)
        val value = try { parser.expression() } catch (e: IllegalArgumentException) { return null }
        if (!parser.atEnd()) return null
        return value.takeIf { it.isFinite() }
    }

    /** A short, exact-looking result: `84`, `0.333333`, `1.5E12` for huge numbers. */
    fun format(value: Double): String {
        if (value == 0.0) return "0"
        if (abs(value) >= 1e15 || abs(value) < 1e-6) return "%.6g".format(java.util.Locale.ROOT, value).replace(Regex("\\.?0+(?=e|E|$)"), "")
        return BigDecimal(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    private fun normalize(input: String): String? {
        val s = input.trim()
            .replace('×', '*').replace('÷', '/').replace('−', '-').replace('x', '*').replace('X', '*')
            .replace(Regex("(?<=\\d),(?=\\d)"), ".")
            .replace(" ", "")
        if (s.isEmpty() || s.length > MAX_LENGTH) return null
        if (s.any { it !in ALLOWED }) return null
        if (s.none { it.isDigit() }) return null
        // Needs an operator between operands (a leading minus alone is just a number).
        val body = s.trimStart('-', '+', '(')
        if (body.none { it in "+-*/^%" }) return null
        return s
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun atEnd() = i >= s.length
        private fun peek() = if (i < s.length) s[i] else '\u0000'

        fun expression(): Double {
            var v = term()
            while (true) v = when (peek()) {
                '+' -> { i++; v + term() }
                '-' -> { i++; v - term() }
                else -> return v
            }
        }

        private fun term(): Double {
            var v = power()
            while (true) v = when (peek()) {
                '*' -> { i++; v * power() }
                '/' -> { i++; val d = power(); require(d != 0.0); v / d }
                else -> return v
            }
        }

        private fun power(): Double {
            val base = unary()
            if (peek() == '^') { i++; return base.pow(power()) } // right-associative
            return base
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> percent()
        }

        private fun percent(): Double {
            var v = primary()
            while (peek() == '%') { i++; v /= 100.0 }
            return v
        }

        private fun primary(): Double {
            if (peek() == '(') {
                i++
                val v = expression()
                require(peek() == ')')
                i++
                return v
            }
            val start = i
            while (peek().isDigit() || peek() == '.') i++
            require(i > start)
            return s.substring(start, i).toDoubleOrNull() ?: throw IllegalArgumentException()
        }
    }

    private const val MAX_LENGTH = 80
    private const val ALLOWED = "0123456789.+-*/^%()"
}
