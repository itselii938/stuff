package com.eli.thekeyboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.eli.thekeyboard.ui.theme.KeyboardTheme
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.kit.StuffMiniAppHeader

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "keyboard"))
    }

    private lateinit var keyboardSettings: KeyboardSettings
    private val windowFocusTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        keyboardSettings = KeyboardSettings(this)
        enableEdgeToEdge()
        setContent {
            val themeOption by keyboardSettings.themeOption.collectAsState()
            val dynamicColor by keyboardSettings.dynamicColor.collectAsState()
            val colorTheme by keyboardSettings.colorTheme.collectAsState()

            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeOption) {
                KeyboardThemeOption.LIGHT -> false
                KeyboardThemeOption.DARK, KeyboardThemeOption.AMOLED_BLACK -> true
                KeyboardThemeOption.AUTO -> systemDark
            }
            val amoledBlack = themeOption == KeyboardThemeOption.AMOLED_BLACK
            val seedColor = Color(if (isDark) colorTheme.darkColor else colorTheme.lightColor)

            KeyboardTheme(
                darkTheme = isDark,
                amoledBlack = amoledBlack,
                dynamicColor = dynamicColor,
                seedColor = seedColor
            ) {
                StuffGlassHost(
                    modifier = Modifier.fillMaxSize(),
                    overlay = {
                        StuffMiniAppHeader(
                            title = "Keyboard",
                            subtitle = "English · 中文拼音 · 한국어 두벌식",
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                ) { sourceModifier ->
                    MainSettingsScreen(
                        modifier = sourceModifier.imePadding(),
                        keyboardSettings = keyboardSettings,
                        focusTick = windowFocusTick.intValue,
                        isDark = isDark
                    )
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            windowFocusTick.intValue++
        }
    }
}