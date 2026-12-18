package com.eli.hotspot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yilai.stuff.core.StuffThemeRoot

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "hotspot"))
    }


    private lateinit var controller: HotspotController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        controller = HotspotController(this)
        setContent {
            StuffThemeRoot {
                HotspotScreen(
                    ui = controller.state,
                    identityName = controller.identityName,
                    identityPass = controller.identityPass,
                    onSaveIdentity = controller::saveIdentity,
                    onToggle = controller::setToggle,
                    onRetry = controller::retry,
                    onJoinNearby = controller::joinNearby,
                    onRetryJoin = controller::submitJoinPassword,
                    onDismissJoinRetry = controller::dismissJoinRetry,
                    onNfcPayload = controller::onNfcPayload,
                    onDisconnectClient = controller::disconnectClient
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

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        controller.onRequestPermissionsResult(requestCode, grantResults)
    }
}