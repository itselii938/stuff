package com.eli.feedback

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yilai.stuff.core.StuffThemeRoot

/**
 * Host only. The screen lives in ui/FeedbackUi.kt.
 */
open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            StuffThemeRoot {
                FeedbackScreen()
            }
        }
    }
}
