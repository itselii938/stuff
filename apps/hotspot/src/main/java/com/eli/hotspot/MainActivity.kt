package com.eli.hotspot

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.MaterialTheme
import com.eli.hotspot.HotspotScreen

open class MainActivity : AppCompatActivity() {

    private lateinit var controller: HotspotController

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Hotspot)
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        controller = HotspotController(this)
        setContent {
            val scheme = com.yilai.stuff.core.rememberStuffColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                HotspotScreen(
                    ui = controller.state,
                    identityName = controller.identityName,
                    identityPass = controller.identityPass,
                    onSaveIdentity = controller::saveIdentity,
                    onToggle = controller::setToggle,
                    onJoinNearby = controller::joinNearby
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        controller.onStart()
    }

    override fun onStop() {
        super.onStop()
        controller.onStop()
    }

    override fun onDestroy() {
        controller.onDestroy()
        super.onDestroy()
    }
}
