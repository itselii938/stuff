package com.eli.recorder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            val scheme = com.yilai.stuff.core.rememberStuffColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                RecorderAppRoot()
            }
        }
    }
}
