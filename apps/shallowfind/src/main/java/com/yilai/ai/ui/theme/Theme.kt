package com.yilai.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun AITheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme(),
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = com.yilai.stuff.core.StuffThemeHelper.useDynamicColor(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = com.yilai.stuff.core.rememberStuffColorScheme(),
        typography = Typography,
        content = content,
    )
}