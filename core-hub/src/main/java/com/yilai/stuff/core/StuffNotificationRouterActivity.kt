package com.yilai.stuff.core

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle

/**
 * Invisible target for notification taps. Resolves the notification's route id through
 * [MiniAppRegistry] and opens that mini-app, otherwise falls back to the hub.
 */
class StuffNotificationRouterActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val route = intent.getStringExtra(StuffPush.EXTRA_ROUTE)
        val extras = intent.getBundleExtra(StuffPush.EXTRA_ROUTE_EXTRAS)
        val opened = if (!route.isNullOrBlank()) {
            runCatching {
                MiniAppWindowLauncher.launch(this, route) { extras?.let { putExtras(it) } }
            }.getOrDefault(false)
        } else {
            false
        }
        if (!opened) {
            runCatching {
                startActivity(
                    Intent().apply {
                        component = ComponentName(packageName, "com.yilai.stuff.StuffLauncherActivity")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
            }
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
