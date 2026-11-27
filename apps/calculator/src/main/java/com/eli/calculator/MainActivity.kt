package com.eli.calculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.calculator.ui.theme.CalculatorTheme
import java.math.BigDecimal
import java.math.MathContext

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CalculatorTheme {
                CalculatorApp()
            }
        }
    }
}

@Composable
fun CalculatorApp(modifier: Modifier = Modifier) {
    var expression by remember { mutableStateOf(TextFieldValue("")) }
    var result by remember { mutableStateOf("") }
    val haptics = LocalHapticFeedback.current

    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.End
        ) {
            BasicTextField(
                value = expression,
                onValueChange = { expression = it },
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.End
                ),
                cursorBrush = SolidColor(scheme.primary),
                modifier = Modifier.fillMaxWidth(),
                readOnly = true
            )
            Text(
                text = if (result.isEmpty()) "0" else result,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp),
                color = if (result == "Error") scheme.error else scheme.onSurface,
                fontWeight = FontWeight.Light,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = result.isNotEmpty() && result != "Error") {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        clipboard.setText(AnnotatedString(result))
                    }
                    .padding(vertical = 4.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "Delete",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val text = expression.text
                            val selection = expression.selection
                            if (selection.start > 0) {
                                val newText = text.substring(0, selection.start - 1) + text.substring(selection.end)
                                expression = TextFieldValue(newText, TextRange(selection.start - 1))
                            }
                        }
                        .padding(9.dp)
                )
            }
        }

        val buttons = listOf(
            listOf("AC", "( )", "%", "\u00f7"),
            listOf("7", "8", "9", "\u00d7"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "+/-", "=")
        )

        buttons.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.forEach { buttonText ->
                    CalculatorButton(
                        text = buttonText,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when (buttonText) {
                                "AC" -> {
                                    expression = TextFieldValue("")
                                    result = ""
                                }
                                "=" -> {
                                    if (expression.text.isNotBlank()) {
                                        result = evaluateExpression(expression.text)
                                    }
                                }
                                "( )" -> expression = handleParentheses(expression)
                                "+/-" -> expression = handlePlusMinus(expression)
                                else -> {
                                    val ops = setOf("+", "-", "\u00d7", "\u00f7", "%")
                                    if (result.isNotEmpty() && result != "Error" && buttonText in ops && expression.text.isNotEmpty()) {
                                        val nextExpr = result + buttonText
                                        expression = TextFieldValue(nextExpr, TextRange(nextExpr.length))
                                        result = ""
                                    } else {
                                        val text = expression.text
                                        val selection = expression.selection
                                        val newText = text.substring(0, selection.start) + buttonText + text.substring(selection.end)
                                        expression = TextFieldValue(newText, TextRange(selection.start + buttonText.length))
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CalculatorButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDigit = text.firstOrNull()?.isDigit() == true || text == "."
    val isEquals = text == "="
    val isOperator = text in listOf("\u00f7", "\u00d7", "-", "+")

    val background = when {
        isEquals -> scheme.primary
        isOperator -> scheme.primaryContainer
        isDigit -> scheme.surfaceContainerHigh
        else -> scheme.surfaceContainerHighest
    }
    val content = when {
        isEquals -> scheme.onPrimary
        isOperator -> scheme.onPrimaryContainer
        isDigit -> scheme.onSurface
        else -> scheme.onSurfaceVariant
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1.12f)
            .clip(CircleShape)
            .background(background)
            .clickable { onClick() }
    ) {
        Text(
            text = text,
            fontSize = if (isDigit) 30.sp else 26.sp,
            color = content,
            fontWeight = if (isDigit) FontWeight.Normal else FontWeight.Medium
        )
    }
}

fun handleParentheses(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val selection = value.selection
    val openCount = text.count { it == '(' }
    val closeCount = text.count { it == ')' }

    // Logic: add ) if there's an open paren and char before cursor ends a number or group
    val before = text.take(selection.start)
    val charToAdd = if (openCount > closeCount && before.isNotEmpty() && (before.last().isDigit() || before.last() == ')')) ")" else "("
    
    val newText = text.substring(0, selection.start) + charToAdd + text.substring(selection.end)
    return TextFieldValue(newText, TextRange(selection.start + 1))
}

fun handlePlusMinus(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val selection = value.selection
    val pos = selection.start

    // Find the number at the cursor
    var start = pos
    while (start > 0 && (text[start - 1].isDigit() || text[start - 1] == '.')) {
        start--
    }
    var end = pos
    while (end < text.length && (text[end].isDigit() || text[end] == '.')) {
        end++
    }

    val number = text.substring(start, end)
    
    return if (start >= 2 && text.substring(start - 2, start) == "(-" && end < text.length && text[end] == ')') {
        // Toggle off: Remove (- and )
        val newText = text.substring(0, start - 2) + number + text.substring(end + 1)
        TextFieldValue(newText, TextRange(start - 2 + number.length))
    } else if (number.isNotEmpty()) {
        // Toggle on: Add (- and )
        val newText = text.substring(0, start) + "(-" + number + ")" + text.substring(end)
        TextFieldValue(newText, TextRange(start + 2 + number.length))
    } else {
        // Just insert (- if no number is found
        val newText = text.substring(0, pos) + "(-" + text.substring(pos)
        TextFieldValue(newText, TextRange(pos + 2))
    }
}

fun evaluateExpression(expression: String): String {
    return try {
        val sanitized = expression
            .replace("÷", "/")
            .replace("×", "*")
            .replace(" ", "")
        
        val result = object {
            var pos = -1
            var ch = 0

            fun nextChar() {
                ch = if (++pos < sanitized.length) sanitized[pos].code else -1
            }

            fun eat(charToEat: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == charToEat) {
                    nextChar()
                    return true
                }
                return false
            }

            fun parse(): Double {
                nextChar()
                val x = parseExpression()
                if (pos < sanitized.length) throw RuntimeException("Unexpected: " + ch.toChar())
                return x
            }

            fun parseExpression(): Double {
                var x = parseTerm()
                while (true) {
                    if (eat('+'.code)) x += parseTerm()
                    else if (eat('-'.code)) x -= parseTerm()
                    else return x
                }
            }

            fun parseTerm(): Double {
                var x = parseFactor()
                while (true) {
                    if (eat('*'.code)) x *= parseFactor()
                    else if (eat('/'.code)) x /= parseFactor()
                    else return x
                }
            }

            fun parseFactor(): Double {
                if (eat('+'.code)) return parseFactor()
                if (eat('-'.code)) return -parseFactor()

                var x: Double
                val startPos = pos
                if (eat('('.code)) {
                    x = parseExpression()
                    eat(')'.code)
                } else if (ch >= '0'.code && ch <= '9'.code || ch == '.'.code) {
                    while (ch >= '0'.code && ch <= '9'.code || ch == '.'.code) nextChar()
                    x = sanitized.substring(startPos, pos).toDouble()
                } else {
                    throw RuntimeException("Unexpected: " + ch.toChar())
                }

                if (eat('%'.code)) x /= 100.0
                return x
            }
        }.parse()
        
        if (result.isNaN() || result.isInfinite()) return "Error"
        val clean = BigDecimal(result, MathContext(12)).stripTrailingZeros()
        if (clean.scale() <= 0) {
            clean.toBigInteger().toString()
        } else {
            clean.toPlainString()
        }
    } catch (_: Exception) {
        "Error"
    }
}

@Preview(showBackground = true)
@Composable
fun CalculatorPreview() {
    CalculatorTheme {
        CalculatorApp()
    }
}
