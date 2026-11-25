package com.yilai.ai.worker

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Enables background screen locking (`DevicePolicyManager.lockNow()`) and device owner reboot.
 */
class WorkerDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, WorkerDeviceAdminReceiver::class.java)
    }
}
