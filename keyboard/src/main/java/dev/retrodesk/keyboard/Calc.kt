package dev.retrodesk.keyboard

import java.util.Locale

/** The sum just before the cursor, such as "12*4=", worked out for the suggestion strip. */
object Calc {
    private val TAIL = Regex("([0-9.()+\\-*/×÷ ]{3,})=$")
    private val DATE = Regex("\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}")

    fun answer(before: String): String? {
        val m = TAIL.find(before) ?: return null
        // Not the tail of a word such as "v1.2-3", and not a date.
        if (m.range.first > 0 && before[m.range.first - 1].isLetter() && before[m.range.first] != ' ') return null
        val expr = m.groupValues[1].replace(" ", "").replace('×', '*').replace('÷', '/')
        if (DATE.matches(expr)) return null
        if (expr.drop(1).none { it in "+-*/" }) return null
        var i = 0
        var depth = 0
        fun sum(): Double {
            fun factor(): Double {
                check(++depth < 40)
                val c = expr[i]
                val v = when (c) {
                    '-' -> { i++; -factor() }
                    '+' -> { i++; factor() }
                    '(' -> { i++; val inner = sum(); check(expr[i++] == ')'); inner }
                    else -> {
                        val start = i
                        while (i < expr.length && (expr[i].isDigit() || expr[i] == '.')) i++
                        expr.substring(start, i).toDouble()
                    }
                }
                depth--
                return v
            }
            fun term(): Double {
                var v = factor()
                while (i < expr.length && (expr[i] == '*' || expr[i] == '/')) v = if (expr[i++] == '*') v * factor() else v / factor()
                return v
            }
            var v = term()
            while (i < expr.length && (expr[i] == '+' || expr[i] == '-')) v = if (expr[i++] == '+') v + term() else v - term()
            return v
        }
        val v = runCatching { sum().also { check(i == expr.length) } }.getOrNull() ?: return null
        if (v.isNaN() || v.isInfinite()) return null
        return if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString()
        else String.format(Locale.ROOT, "%.8f", v).trimEnd('0').trimEnd('.')
    }
}
