package com.eli.calendar

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eli.calendar.data.CalendarReminderReceiver
import com.eli.calendar.ui.CalendarApp
import com.yilai.stuff.core.StuffThemeRoot

/**
 * Host only. No layout, no state, no business rules. Everything lives in ui/, domain/ and data/.
 */
open class MainActivity : ComponentActivity() {
    private var initialEventId by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "calendar"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        initialEventId = intent?.getStringExtra(CalendarReminderReceiver.EXTRA_EVENT_ID)
        enableEdgeToEdge()
        setContent {
            StuffThemeRoot {
                CalendarApp(initialEventId = initialEventId)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(CalendarReminderReceiver.EXTRA_EVENT_ID)?.let {
            initialEventId = it
        }
    }
}
