package com.eli.appstore.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun AppStoreTheme(content: @Composable () -> Unit) {
    com.yilai.stuff.core.StuffThemeRoot {
        MaterialTheme(
            typography = Typography,
            content = content
        )
    }
}
