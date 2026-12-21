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
import java.io.File

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "maps"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        val osmConfig = Configuration.getInstance()
        osmConfig.load(applicationContext, PreferenceManager.getDefaultSharedPreferences(applicationContext))
        val osmBase = File(filesDir, "osmdroid")
        val osmCache = File(osmBase, "tiles")
        runCatching {
            osmBase.mkdirs()
            osmCache.mkdirs()
            osmConfig.osmdroidBasePath = osmBase
            osmConfig.osmdroidTileCache = osmCache
        }
        osmConfig.userAgentValue = "StuffSuperApp/1.6 (https://github.com/itselii938/stuff)"
        setContent {
            StuffThemeRoot {
                MapsScreen()
            }
        }
    }
}