package com.eli.towerdefense

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.badlogic.gdx.backends.android.AndroidFragmentApplication
import com.eli.towerdefense.ui.TowerDefenseApp
import com.yilai.stuff.core.StuffThemeRoot

open class MainActivity : FragmentActivity(), AndroidFragmentApplication.Callbacks {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "towerdefense"))
    }

    private lateinit var bridge: AndroidPlatformBridge

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        bridge = AndroidPlatformBridge(this) {
            com.eli.towerdefense.gl.BattlefieldSession.settings.hapticsEnabled
        }
        com.eli.towerdefense.gl.BattlefieldSession.attachBridge(bridge)
        setContent {
            StuffThemeRoot {
                TowerDefenseApp(onExitApp = { finish() })
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && bridge.panicButtonEnabled) {
            moveTaskToBack(true)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun exit() {
        finish()
    }
}
