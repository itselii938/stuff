package com.eli.camera.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.yilai.stuff.core.StuffThemeHelper

@Composable
fun CameraTheme(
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
