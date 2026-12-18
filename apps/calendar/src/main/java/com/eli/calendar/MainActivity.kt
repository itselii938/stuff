package com.eli.calendar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.eli.calendar.ui.CalendarApp
import com.yilai.stuff.core.StuffThemeRoot

/**
 * Host only. No layout, no state, no business rules. Everything lives in ui/, domain/ and data/.
 */
open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "calendar"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            StuffThemeRoot {
                CalendarApp()
            }
        }
    }
}
