package app.olauncher.data

import java.math.BigDecimal
import java.math.MathContext

/** Works out sums like "12*4.5", "(3+4)/2", "200+10%" and "15% of 80". Null for anything else, including plain numbers. */
fun calculate(text: String): String? {
    val sum = text.lowercase().replace(Regex("%\\s*of\\b"), "%*").replace('×', '*').replace('x', '*').replace('÷', '/')
        .replace('−', '-').replace(Regex("[\\s,]"), "").removeSuffix("=")
    if (sum.none { it.isDigit() } || sum.drop(1).none { it in "+-*/^%" }) return null
    if (sum.any { !it.isDigit() && it !in "+-*/^%()." }) return null
    val value = try {
        SumReader(sum).read()
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (value.isNaN() || value.isInfinite()) return null
    // Hides the tiny errors of binary numbers: 0.1+0.2 is 0.3
    val rounded = BigDecimal(value).round(MathContext(12)).stripTrailingZeros()
    return if (rounded.signum() == 0) "0" else if (rounded.abs() >= BigDecimal("1e15")) rounded.toString() else rounded.toPlainString()
}

private class SumReader(private val text: String) {
    private var at = 0
    private var lastWasPercent = false

    fun read(): Double = sum().also { require(at == text.length) }

    private fun next(vararg symbols: Char): Char? = text.getOrNull(at)?.takeIf { it in symbols }?.also { at++ }

    private fun sum(): Double {
        var total = product()
        while (true) {
            val sign = next('+', '-') ?: return total
            val part = product()
            // As on a calculator, 200+10% adds a tenth of 200
            val amount = if (lastWasPercent) total * part else part
            total = if (sign == '+') total + amount else total - amount
            lastWasPercent = false
        }
    }

    private fun product(): Double {
        var total = signed()
        while (true) {
            val sign = next('*', '/') ?: return total
            val part = signed()
            total = if (sign == '*') total * part else total / part
            lastWasPercent = false
        }
    }

    private fun signed(): Double = when (next('-', '+')) {
        '-' -> -signed()
        '+' -> signed()
        else -> power()
    }

    private fun power(): Double {
        val base = percent()
        if (next('^') == null) return base
        return Math.pow(base, signed()).also { lastWasPercent = false }
    }

    private fun percent(): Double {
        var value = number()
        lastWasPercent = false
        while (next('%') != null) {
            value /= 100
            lastWasPercent = true
        }
        return value
    }

    private fun number(): Double {
        if (next('(') != null) return sum().also { require(next(')') != null) }
        val start = at
        while (text.getOrNull(at)?.let { it.isDigit() || it == '.' } == true) at++
        return requireNotNull(text.substring(start, at).toDoubleOrNull())
    }
}
