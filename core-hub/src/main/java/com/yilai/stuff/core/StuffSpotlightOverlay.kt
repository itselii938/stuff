package com.yilai.stuff.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.pow

/**
 * Safe inline expression evaluator for App Drawer search.
 * Only evaluates inputs that contain at least one arithmetic operator.
 */
object StuffSpotlightMath {
    private val operatorChars = setOf('+', '-', '*', '/', '^', '%')

    fun evaluate(raw: String): String? {
        val expr = raw.trim().replace("×", "*").replace("÷", "/")
        if (expr.isEmpty() || expr.none { it in operatorChars }) return null
        val parser = Parser(expr)
        val result = parser.parseExpression() ?: return null
        parser.skipWhitespace()
        if (!parser.isAtEnd) return null
        if (!result.isFinite()) return null
        return formatResult(result)
    }

    private fun formatResult(value: Double): String {
        val bd = BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString()
    }

    private class Parser(private val src: String) {
        private var pos = 0

        val isAtEnd: Boolean get() = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseExpression(): Double? {
            var left = parseTerm() ?: return null
            while (true) {
                skipWhitespace()
                if (pos >= src.length) break
                val op = src[pos]
                if (op != '+' && op != '-') break
                pos++
                val right = parseTerm() ?: return null
                left = if (op == '+') left + right else left - right
            }
            return left
        }

        private fun parseTerm(): Double? {
            var left = parsePower() ?: return null
            while (true) {
                skipWhitespace()
                if (pos >= src.length) break
                val op = src[pos]
                if (op != '*' && op != '/' && op != '%') break
                pos++
                val right = parsePower() ?: return null
                left = when (op) {
                    '*' -> left * right
                    '/' -> if (right == 0.0) return null else left / right
                    '%' -> if (right == 0.0) return null else left % right
                    else -> left
                }
            }
            return left
        }

        private fun parsePower(): Double? {
            val base = parseUnary() ?: return null
            skipWhitespace()
            if (pos < src.length && src[pos] == '^') {
                pos++
                val exp = parsePower() ?: return null
                return base.pow(exp)
            }
            return base
        }

        private fun parseUnary(): Double? {
            skipWhitespace()
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) {
                val sign = if (src[pos] == '-') -1.0 else 1.0
                pos++
                val v = parseUnary() ?: return null
                return sign * v
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Double? {
            skipWhitespace()
            if (pos >= src.length) return null
            if (src[pos] == '(') {
                pos++
                val inner = parseExpression() ?: return null
                skipWhitespace()
                if (pos >= src.length || src[pos] != ')') return null
                pos++
                return inner
            }
            val start = pos
            var seenDot = false
            while (pos < src.length && (src[pos].isDigit() || (src[pos] == '.' && !seenDot))) {
                if (src[pos] == '.') seenDot = true
                pos++
            }
            if (pos == start) return null
            return src.substring(start, pos).toDoubleOrNull()
        }
    }
}

/**
 * Hands a prompt (and optional staged URI) directly to ShallowFind.
 * ShallowFind persists pending shares across sign-in / Temp Chat / Local Mode walls.
 */
fun launchShallowFindPrompt(
    context: Context,
    prompt: String,
    uriString: String? = null,
    mimeType: String? = null
) {
    val cleanPrompt = prompt.trim()
    MiniAppWindowLauncher.launch(context, "shallowfind") {
        action = Intent.ACTION_SEND
        type = mimeType ?: if (uriString != null) "*/*" else "text/plain"
        if (cleanPrompt.isNotBlank()) {
            putExtra(Intent.EXTRA_TEXT, cleanPrompt)
        }
        if (!uriString.isNullOrBlank()) {
            putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
