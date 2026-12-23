package com.fsck.k9.ui.messagelist

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Computes what the AI writes (« 45,90 + 12,50 * 2 »): a small model understands the question but counts badly. */
internal object ExactMath {
    private const val DECIMALS = 2

    /** The result, or null when [expression] is not a calculation. */
    fun compute(expression: String): BigDecimal? {
        val clean = expression.replace(Regex("(?i)euros?|eur|€"), "").replace(Regex("[\\s\\u00A0\\u202F]+"), "")
            .replace('×', '*').replace('x', '*').replace('÷', '/').replace(':', '/').replace('−', '-').replace(',', '.')
        if (clean.isEmpty()) return null
        return runCatching { Reader(clean).readAll() }.getOrNull()
    }

    /** « 1234,5 »: written the French way, with two decimals at most. */
    fun write(value: BigDecimal): String =
        value.setScale(DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
            .let { if (it.scale() == 1) it.setScale(DECIMALS) else it }
            .toPlainString().replace('.', ',')

    private class Reader(private val text: String) {
        private var at = 0

        fun readAll(): BigDecimal = sum().also { require(at == text.length) }

        private fun next(vararg signs: Char): Char? = text.getOrNull(at)?.takeIf { it in signs }?.also { at++ }

        private fun sum(): BigDecimal {
            var total = product()
            while (true) {
                total = when (next('+', '-')) {
                    '+' -> total + product()
                    '-' -> total - product()
                    else -> return total
                }
            }
        }

        private fun product(): BigDecimal {
            var total = factor()
            while (true) {
                total = when (next('*', '/')) {
                    '*' -> total.multiply(factor())
                    '/' -> total.divide(factor(), MathContext.DECIMAL64)
                    else -> return total
                }
            }
        }

        private fun factor(): BigDecimal {
            if (next('-') != null) return factor().negate()
            if (next('(') != null) return sum().also { require(next(')') != null) }
            val start = at
            while (at < text.length && (text[at].isDigit() || text[at] == '.')) at++
            val number = BigDecimal(text.substring(start, at))
            return if (next('%') != null) number.divide(BigDecimal(100)) else number
        }
    }
}
