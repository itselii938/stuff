package com.eli.maps

import android.os.Bundle
import android.preference.PreferenceManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.eli.maps.ui.MapsScreen
import com.yilai.stuff.core.StuffResume
import com.yilai.stuff.core.StuffThemeRoot
import org.osmdroid.config.Configuration

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "maps"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        Configuration.getInstance().load(applicationContext, PreferenceManager.getDefaultSharedPreferences(applicationContext))
        Configuration.getInstance().userAgentValue = "StuffSuperApp/1.6"
        setContent {
            StuffThemeRoot {
                MapsScreen()
            }
        }
    }
}