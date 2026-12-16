package com.eli.calculator.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun CalculatorTheme(content: @Composable () -> Unit) {
    com.yilai.stuff.core.StuffThemeRoot {
        MaterialTheme(
            typography = Typography,
            content = content
        )
    }
}
