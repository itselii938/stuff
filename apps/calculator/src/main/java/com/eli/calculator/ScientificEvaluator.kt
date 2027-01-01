package com.eli.calculator

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Full scientific expression parser with DEG/RAD support, implicit multiplication,
 * factorial, roots, trig/inverse-trig, logs, powers, and constants (π, e).
 * Evaluates in real time as the user types without requiring '='.
 */
object ScientificEvaluator {

    sealed interface EvalResult {
        data class Ok(val value: Double) : EvalResult
        data class Error(val message: String) : EvalResult
    }

    fun evaluateDetailed(raw: String, useDegrees: Boolean = true): EvalResult {
        val cleaned = raw
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(" ", "")
        if (cleaned.isBlank()) return EvalResult.Error("")
        return try {
            val parser = Parser(cleaned, useDegrees)
            val value = parser.parseExpression()
            if (parser.pos != cleaned.length) {
                EvalResult.Error("Syntax error")
            } else if (value.isInfinite()) {
                EvalResult.Error("Cannot divide by 0")
            } else if (value.isNaN()) {
                EvalResult.Error("Math error")
            } else {
                EvalResult.Ok(value)
            }
        } catch (_: ArithmeticException) {
            EvalResult.Error("Cannot divide by 0")
        } catch (_: IllegalArgumentException) {
            EvalResult.Error("Syntax error")
        } catch (_: Exception) {
            EvalResult.Error("Error")
        }
    }

    fun evaluate(raw: String, useDegrees: Boolean = true): Double? =
        (evaluateDetailed(raw, useDegrees) as? EvalResult.Ok)?.value

    fun formatNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "Error"
        val rounded = if (abs(value - value.roundToLong()) < 1e-10 && abs(value) < 1e15) {
            value.roundToLong().toString()
        } else if (abs(value) >= 1e12 || (abs(value) > 0 && abs(value) < 1e-7)) {
            String.format(java.util.Locale.US, "%.8g", value)
        } else {
            String.format(java.util.Locale.US, "%.10f", value)
                .trimEnd('0')
                .trimEnd('.')
        }
        return if (rounded == "-0") "0" else rounded
    }

    private class Parser(private val s: String, private val deg: Boolean) {
        var pos = 0

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> break
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseUnary()
            while (pos < s.length) {
                when {
                    s[pos] == '*' -> { pos++; x *= parseUnary() }
                    s[pos] == '/' -> {
                        pos++
                        val divisor = parseUnary()
                        if (divisor == 0.0) throw ArithmeticException("Division by zero")
                        x /= divisor
                    }
                    s[pos] == '%' -> { pos++; x /= 100.0 }
                    // Implicit multiplication: 2π, 2(3+4), 2sin(30), (2)(3)
                    s[pos] == '(' || s[pos] == 'π' || s[pos] == '√' || s[pos].isLetter() -> {
                        x *= parseUnary()
                    }
                    else -> break
                }
            }
            return x
        }

        private fun parseUnary(): Double {
            if (pos < s.length) {
                if (s[pos] == '+') { pos++; return parseUnary() }
                if (s[pos] == '-') { pos++; return -parseUnary() }
                if (s[pos] == '√') { pos++; return sqrt(parseUnary()) }
            }
            return parsePower()
        }

        private fun parsePower(): Double {
            var x = parsePostfix()
            if (pos < s.length && s[pos] == '^') {
                pos++
                val exp = parseUnary() // right-associative and supports 2^-3
                x = x.pow(exp)
            }
            return x
        }

        private fun parsePostfix(): Double {
            var x = parsePrimary()
            while (pos < s.length && s[pos] == '!') {
                pos++
                x = factorial(x)
            }
            return x
        }

        private fun parsePrimary(): Double {
            if (pos >= s.length) throw IllegalArgumentException("Unexpected end")
            val c = s[pos]
            if (c == '(') {
                pos++
                val x = parseExpression()
                if (pos < s.length && s[pos] == ')') pos++
                return x
            }
            if (c == 'π') {
                pos++
                return PI
            }
            if (c.isDigit() || c == '.') {
                val start = pos
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                return s.substring(start, pos).toDouble()
            }
            if (c.isLetter()) {
                val start = pos
                while (pos < s.length && s[pos].isLetter()) pos++
                val name = s.substring(start, pos).lowercase()
                if (name == "pi") return PI
                if (name == "e") return Math.E
                val arg = if (pos < s.length && s[pos] == '(') {
                    pos++
                    val v = parseExpression()
                    if (pos < s.length && s[pos] == ')') pos++
                    v
                } else {
                    parseUnary()
                }
                return applyFunction(name, arg)
            }
            throw IllegalArgumentException("Unexpected char: $c")
        }

        private fun applyFunction(name: String, arg: Double): Double {
            val toRad = if (deg) PI / 180.0 else 1.0
            val fromRad = if (deg) 180.0 / PI else 1.0
            return when (name) {
                "sin" -> sin(arg * toRad)
                "cos" -> cos(arg * toRad)
                "tan" -> tan(arg * toRad)
                "asin" -> asin(arg) * fromRad
                "acos" -> acos(arg) * fromRad
                "atan" -> atan(arg) * fromRad
                "ln" -> ln(arg)
                "log" -> log10(arg)
                "sqrt" -> sqrt(arg)
                "abs" -> abs(arg)
                "exp" -> exp(arg)
                else -> throw IllegalArgumentException("Unknown fn: $name")
            }
        }

        private fun factorial(n: Double): Double {
            if (n < 0 || n > 170 || abs(n - n.roundToLong()) > 1e-9) return Double.NaN
            var acc = 1.0
            for (i in 2..n.roundToLong().toInt()) acc *= i
            return acc
        }
    }
}
