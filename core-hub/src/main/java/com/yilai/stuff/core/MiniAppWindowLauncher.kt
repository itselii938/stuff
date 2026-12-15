package com.yilai.stuff.core

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import android.view.KeyEvent
import android.view.Window

object MiniAppWindowLauncher {

    fun launch(context: Context, appId: String, extras: (Intent.() -> Unit)? = null): Boolean {
        val spec = MiniAppRegistry.byId(appId) ?: return false
        if (!MiniAppController.isEnabled(context, appId)) {
            Toast.makeText(context, "${spec.name} is disabled", Toast.LENGTH_SHORT).show()
            return false
        }
        val isolated = StuffHubPrefs.isIsolated(context, appId)
        val targetClass = if (isolated) spec.isolatedActivityClass else spec.mainActivityClass
        // Opened on purpose, so whatever it did last time stops counting against it.
        runCatching { StuffAppHealth.clear(context, appId) }
        val intent = Intent().apply {
            component = ComponentName(context.packageName, targetClass)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            extras?.invoke(this)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to open ${spec.name}: ${e.message}", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Closes any running Recents task for [appId] so toggling process isolation never leaves
     * both the main process and an isolated process touching the same local DB/DataStore.
     */
    fun closeMiniAppTask(context: Context, appId: String) {
        val spec = MiniAppRegistry.byId(appId) ?: return
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val targetClasses = setOf(spec.mainActivityClass, spec.isolatedActivityClass)
        am.appTasks.forEach { task ->
            val baseClass = runCatching { task.taskInfo?.baseIntent?.component?.className }.getOrNull()
            if (baseClass in targetClasses) {
                runCatching { task.finishAndRemoveTask() }
            }
        }
    }
}

/**
 * Automatically brands each mini-app's Recents card with its own title and icon.
 */
class StuffTaskBrandingCallback : Application.ActivityLifecycleCallbacks {

    private val originalWindows = HashMap<Activity, Window.Callback>()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (MiniAppController.blockIfDisabled(activity)) return
        val spec = MiniAppRegistry.byActivityClass(activity.javaClass.name) ?: return
        // The handler reads this to blame the right app when one dies inside the shell's process.
        runCatching { StuffAppHealth.noteForeground(spec.id) }
        runCatching {
            val desc = ActivityManager.TaskDescription.Builder()
                .setLabel(spec.name)
                .setIcon(spec.iconRes)
                .build()
            activity.setTaskDescription(desc)
        }
    }

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) {
        StuffHubPrefs.refresh(activity)
        if (MiniAppRegistry.byActivityClass(activity.javaClass.name) == null) return
        val component = activity as? ComponentActivity ?: return
        if (!StuffResume.enabled(activity)) return
        if (originalWindows.containsKey(activity)) return

        // Back keys are taken at the window level: the app's own Compose BackHandlers would pop a
        // screen before anything else sees the press, and the dispatcher has no way to jump ahead.
        runCatching {
            val original = activity.window.callback
            activity.window.callback = object : Window.Callback by original {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                        if (event.action == KeyEvent.ACTION_UP) {
                            StuffResume.pressBack(activity, component.onBackPressedDispatcher)
                        }
                        return true
                    }
                    return original.dispatchKeyEvent(event)
                }
            }
            originalWindows[activity] = original
        }
    }

    override fun onActivityPaused(activity: Activity) {
        runCatching {
            originalWindows.remove(activity)?.let { activity.window.callback = it }
        }
        val spec = MiniAppRegistry.byActivityClass(activity.javaClass.name) ?: return
        if (StuffAppHealth.foregroundApp() == spec.id) StuffAppHealth.noteForeground(null)
    }

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        if (MiniAppRegistry.byActivityClass(activity.javaClass.name) == null) return
        runCatching { StuffResume.saveFromSystem(activity, outState) }
    }

    override fun onActivityDestroyed(activity: Activity) = Unit
}
