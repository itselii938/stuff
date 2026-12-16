package com.yilai.pao.ui.theme

import androidx.compose.runtime.Composable
import com.yilai.stuff.core.StuffThemeRoot

@Composable
fun PaoTheme(content: @Composable () -> Unit) {
    StuffThemeRoot(content = content)
}
