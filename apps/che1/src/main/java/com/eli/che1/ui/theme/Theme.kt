package com.eli.che1.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.yilai.stuff.core.StuffThemeHelper

@Composable
fun Che1Theme(
    darkTheme: Boolean = StuffThemeHelper.isDarkTheme(),
    dynamicColor: Boolean = StuffThemeHelper.useDynamicColor(),
    content: @Composable () -> Unit
) {
    com.yilai.stuff.core.StuffThemeRoot {
        MaterialTheme(
            typography = Typography,
            content = content
        )
    }
}
