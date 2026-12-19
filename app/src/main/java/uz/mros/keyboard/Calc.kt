package uz.mros.keyboard

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.pow

/**
 * Yozish paytidagi kalkulyator: kursordan oldin "12+5×3=" kabi ifoda bo'lsa, javobni hisoblaydi.
 * Qo'llanadi: + − - × * x ÷ / ^ % ( ) va o'nli kasr (nuqta yoki vergul).
 */
object Calc {

    class Result(val expression: String, val value: String)

    private const val OPS = "+-−–×*÷/:^%"
    private const val ALLOWED = "0123456789.,()+-−–×*÷/:^% xX"

    /**
     * before — kursordan oldingi matn. Oxiri "=" (yoki "= ") bilan tugasa va undan oldin
     * kamida bitta amal bo'lgan ifoda bo'lsa — natija, aks holda null.
     */
    fun evaluateBefore(before: String): Result? {
        var end = before.length
        while (end > 0 && before[end - 1] == ' ') end--
        if (end == 0 || before[end - 1] != '=') return null
        end--
        var start = end
        while (start > 0 && before[start - 1] in ALLOWED && before[start - 1] != '\n') start--
        var expr = before.substring(start, end).trim()
        // "10:30 2+2=" — orasida amalsiz bo'shliq bo'lsa, ifoda faqat oxirgi qism
        expr = expr.split(Regex("(?<=[0-9)])\\s+(?=[0-9(])")).last().trim()
        // boshidagi ortiqcha belgilar (masalan "jami: 2+2=" dagi ":")
        while (expr.isNotEmpty() && expr[0] in "×*÷/:^%,.)xX+") expr = expr.substring(1).trimStart()
        if (expr.length < 3 || expr.length > 120) return null
        if (expr.none { it.isDigit() }) return null
        // kamida bitta amal (boshidagi minusdan tashqari) bo'lishi kerak — "2025=" hisoblanmaydi
        val body = expr.trimStart('-', '−', '–', '(')
        if (body.none { it in OPS || it == 'x' || it == 'X' }) return null
        val comma = expr.contains(',') && !expr.contains('.')
        val v = try {
            Parser(normalize(expr, comma)).parse()
        } catch (_: Exception) {
            return null
        }
        if (v.isNaN() || v.isInfinite()) return null
        return Result(expr, format(v, comma))
    }

    private fun normalize(e: String, comma: Boolean): String {
        val sb = StringBuilder()
        for (i in e.indices) {
            val c = e[i]
            when (c) {
                ' ' -> {}
                '−', '–' -> sb.append('-')
                '×', '*' -> sb.append('*')
                'x', 'X' -> {
                    // "3x4" — ko'paytirish; boshqa joyda x bo'lsa — ifoda emas
                    val prev = e.getOrNull(i - 1)
                    val next = e.getOrNull(i + 1)
                    if (prev != null && next != null && (prev.isDigit() || prev == ')' || prev == ' ') &&
                        (next.isDigit() || next == '(' || next == ' ')
                    ) sb.append('*') else throw IllegalArgumentException()
                }
                '÷', '/', ':' -> sb.append('/')
                ',' -> sb.append(if (comma) '.' else ',')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun format(v: Double, comma: Boolean): String {
        val s = if (abs(v) >= 1e21) {
            BigDecimal(v).round(MathContext(12)).toString()
        } else {
            var bd = BigDecimal(v).round(MathContext(15, RoundingMode.HALF_UP))
            if (bd.scale() > 10) bd = bd.setScale(10, RoundingMode.HALF_UP)
            bd = bd.stripTrailingZeros()
            if (bd.scale() < 0) bd = bd.setScale(0)
            bd.toPlainString().let { if (it == "-0") "0" else it }
        }
        return if (comma) s.replace('.', ',') else s
    }

    /** Oddiy rekursiv tahlilchi: + − dan × ÷ ustun, ^ undan ham ustun, % — yuzdan bir */
    private class Parser(val s: String) {
        var i = 0

        fun parse(): Double {
            val v = expr()
            if (i != s.length) throw IllegalArgumentException()
            return v
        }

        private fun peek(): Char = if (i < s.length) s[i] else '\u0000'

        private fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { i++; v += percentOf(v) { term() } }
                    '-' -> { i++; v -= percentOf(v) { term() } }
                    else -> return v
                }
            }
        }

        /** "200 + 10%" = 220 (kalkulyatorlardagidek): qo'shish/ayirishda foiz chapdagi songa nisbatan */
        private inline fun percentOf(base: Double, next: () -> Double): Double {
            val start = i
            val t = next()
            return if (lastPercent && lastPercentEnd == i && lastPercentStart == start) base * t else t
        }

        private var lastPercent = false
        private var lastPercentStart = -1
        private var lastPercentEnd = -1

        private fun term(): Double {
            var v = power()
            while (true) {
                when (peek()) {
                    '*' -> { i++; v *= power() }
                    '/' -> {
                        i++
                        val d = power()
                        if (d == 0.0) throw ArithmeticException()
                        v /= d
                    }
                    else -> return v
                }
            }
        }

        private fun power(): Double {
            val b = unary()
            if (peek() == '^') {
                i++
                return b.pow(power())
            }
            return b
        }

        private fun unary(): Double {
            if (peek() == '-') { i++; return -unary() }
            if (peek() == '+') { i++; return unary() }
            val start = i
            var v = atom()
            lastPercent = false
            while (peek() == '%') {
                i++
                v /= 100.0
                lastPercent = true
                lastPercentStart = start
                lastPercentEnd = i
            }
            return v
        }

        private fun atom(): Double {
            if (peek() == '(') {
                i++
                val v = expr()
                if (peek() == ')') i++   // yopilmagan qavs ham kechiriladi
                return v
            }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw IllegalArgumentException()
            val num = s.substring(st, i)
            if (num.count { it == '.' } > 1) throw IllegalArgumentException()
            return num.toDouble()
        }
    }
}
