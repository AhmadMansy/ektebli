package com.sanabelapps.ektebli.kb

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** The answer to a sum that was just typed: "250*3" is 750. */
object Sums {
    /** [over]: the sum as typed, [answer] in the same digits, [asked]: it ends with "=", so the answer goes after it. */
    class Sum(val over: String, val answer: String, val asked: Boolean)

    private const val OPS = "+-*/×÷−"
    private val TAIL = Regex("(?:(?<![^ ])-)?[0-9٠-٩(][0-9٠-٩+\\-*/×÷−%.,٫٬() ]*=? ?$")
    private val DATE = Regex("\\d{1,4}([/-])\\d{1,2}\\1\\d{1,4}")
    private val PHONE = Regex("0\\d+(-\\d+)*|\\d{3,}(-\\d{3,}){2,}")

    fun of(before: String): Sum? {
        val line = before.substringAfterLast('\n').takeLast(80)
        val over = TAIL.find(line)?.value ?: return null
        val at = line.length - over.length
        if (at > 0 && line[at - 1].let { it.isLetterOrDigit() || it in "/.:" }) return null // the end of something else
        val asked = over.trimEnd().endsWith('=')
        val eastern = over.any { it in '٠'..'٩' }
        val s = over.trimEnd(' ', '=').map { if (it in '٠'..'٩') '0' + (it - '٠') else if (it == '٫') '.' else it }.joinToString("").replace(Regex("[,٬](?=\\d{3})"), "")
        if (s.isEmpty() || s.last() !in "0123456789)%" || DATE.matches(s) || PHONE.matches(s)) return null
        if (s.drop(1).none { it in OPS } && '%' !in s) return null
        val n = runCatching { Reader(s.replace(" ", "")).all() }.getOrNull() ?: return null
        var out = n.setScale(if (n.abs() < BigDecimal("0.01")) 6 else 4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        if (out.length > 18) return null
        if (eastern) out = out.map { if (it in '0'..'9') '٠' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")
        return Sum(over, out, asked)
    }

    private class Reader(val s: String) {
        var i = 0
        fun all() = sum().also { check(i == s.length) }

        fun sum(): BigDecimal {
            var a = product().first
            while (i < s.length && s[i] in "+-−") {
                val plus = s[i++] == '+'
                val (b, percent) = product()
                // 200+10% is 220
                val by = if (percent) a * b else b
                a = if (plus) a + by else a - by
            }
            return a
        }

        /** The number, and whether it was only a percentage. */
        fun product(): Pair<BigDecimal, Boolean> {
            var (a, percent) = one()
            while (i < s.length && s[i] in "*/×÷") {
                val times = s[i++] in "*×"
                val b = one().first
                a = if (times) a * b else a.divide(b, MathContext.DECIMAL64)
                percent = false
            }
            return a to percent
        }

        fun one(): Pair<BigDecimal, Boolean> {
            if (s[i] in "-−") { i++; return one().let { -it.first to it.second } }
            var n = if (s[i] == '(') { i++; sum().also { check(s[i++] == ')') } } else {
                val from = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                BigDecimal(s.substring(from, i))
            }
            var percent = false
            if (i < s.length && s[i] == '%') { i++; n = n.movePointLeft(2); percent = true }
            return n to percent
        }
    }
}
