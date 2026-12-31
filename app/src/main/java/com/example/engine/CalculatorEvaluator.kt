package com.example.engine

import java.math.BigDecimal
import java.math.RoundingMode

object CalculatorEvaluator {

    fun evaluate(expression: String): String? {
        val cleaned = expression
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace(" ", "")
        if (cleaned.isEmpty()) return null

        return try {
            val parser = Parser(cleaned)
            val value = parser.parseExpression()
            if (parser.hasRemaining()) return null
            if (value.isNaN() || value.isInfinite()) return null

            val bd = BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros()
            if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
        } catch (_: Throwable) {
            null
        }
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun hasRemaining(): Boolean = pos < src.length

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < src.length) {
                when (src[pos]) {
                    '+' -> {
                        pos++
                        x += parseTerm()
                    }
                    '-' -> {
                        pos++
                        x -= parseTerm()
                    }
                    else -> return x
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < src.length) {
                when (src[pos]) {
                    '*' -> {
                        pos++
                        x *= parseFactor()
                    }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw ArithmeticException("Divide by zero")
                        x /= divisor
                    }
                    '%' -> {
                        pos++
                        x /= 100.0
                    }
                    else -> return x
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end")
            when (src[pos]) {
                '+' -> {
                    pos++
                    return parseFactor()
                }
                '-' -> {
                    pos++
                    return -parseFactor()
                }
                '(' -> {
                    pos++
                    val x = parseExpression()
                    if (pos < src.length && src[pos] == ')') pos++
                    return x
                }
                else -> {
                    val start = pos
                    while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) {
                        pos++
                    }
                    if (start == pos) throw IllegalArgumentException("Invalid char at $pos")
                    return src.substring(start, pos).toDouble()
                }
            }
        }
    }
}
