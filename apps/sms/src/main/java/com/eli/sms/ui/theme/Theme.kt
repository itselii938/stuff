package com.eli.sms.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffColorScheme

@Composable
fun SmsTheme(
    darkTheme: Boolean = StuffThemeHelper.isDarkTheme(),
    dynamicColor: Boolean = StuffThemeHelper.useDynamicColor(),
    accentColorKey: String = "System",
    oledBlackMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = rememberStuffColorScheme(context)

    com.yilai.stuff.core.StuffThemeRoot {
        MaterialTheme(
            typography = Typography,
            content = content
        )
    }
}
