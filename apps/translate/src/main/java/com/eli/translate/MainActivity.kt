package com.eli.translate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.eli.translate.ui.TranslateApp
import com.yilai.stuff.core.StuffAppIntents
import com.yilai.stuff.core.StuffThemeRoot

/**
 * Host only. No layout, no state, no business rules.
 */
open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        val initialText = if (savedInstanceState == null) {
            StuffAppIntents.readTranslateText(intent)
        } else {
            null
        }
        setContent {
            StuffThemeRoot {
                TranslateApp(initialText = initialText)
            }
        }
    }
}
