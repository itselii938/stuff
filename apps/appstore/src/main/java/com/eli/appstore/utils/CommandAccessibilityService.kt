package com.eli.appstore.utils

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class CommandAccessibilityService : AccessibilityService() {

    companion object {
        private val automatedPackages = mutableSetOf<String>()

        fun updatePackages(packages: Set<String>) {
            automatedPackages.clear()
            automatedPackages.addAll(packages)
        }
        
        fun isAutomated(packageName: String) = automatedPackages.contains(packageName)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (automatedPackages.isEmpty()) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val packageName = event.packageName?.toString()
            if (automatedPackages.contains(packageName)) {
                Log.d("CommandService", "Automated kill: Target $packageName detected.")
                // Move user to App Info page to perform force stop
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
            
            // If we are in the settings page of our target app, try to click 'Force Stop'
            if (packageName == "com.android.settings") {
                findAndClickForceStop(rootInActiveWindow)
            }
        }
    }

    private fun findAndClickForceStop(node: AccessibilityNodeInfo?) {
        if (node == null) return
        
        // This is a naive implementation as button names vary by Android version/language
        // In a real app, you'd check for resource IDs or specific text like "Force stop"
        val forceStopButtons = node.findAccessibilityNodeInfosByText("Force stop")
        if (forceStopButtons.isNullOrEmpty()) {
            val alternative = node.findAccessibilityNodeInfosByText("FORCE STOP")
            alternative?.forEach { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        } else {
            forceStopButtons.forEach { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        }
        
        // Often a confirmation dialog appears
        val okButtons = node.findAccessibilityNodeInfosByText("OK")
        okButtons?.forEach { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
    }

    override fun onInterrupt() {}
}
