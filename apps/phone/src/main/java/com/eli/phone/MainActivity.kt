package com.eli.phone

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

open class MainActivity : ComponentActivity() {
    private var initialDialNumber by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        extractDialUri(intent)
        setContent {
            com.yilai.stuff.core.StuffThemeRoot {
                PhoneAppRoot(initialDialNumber = initialDialNumber)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDialUri(intent)
    }

    private fun extractDialUri(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "tel") {
            initialDialNumber = data.schemeSpecificPart.orEmpty()
        }
    }
}