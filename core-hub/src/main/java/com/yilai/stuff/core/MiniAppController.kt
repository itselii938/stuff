package com.yilai.stuff.core

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import android.widget.Toast

/**
 * Turns a mini-app off for real, not just out of the launcher.
 *
 * Disabling flips every manifest component owned by that mini-app (activities, services,
 * receivers, providers) to the disabled state, stops anything already running, and closes its
 * Recents task. A disabled mini-app therefore can't be launched by the launcher, an external
 * intent, a boot broadcast or a background service, which is what "dormant" has to mean for
 * something like Worker with its daemon and notification listener.
 *
 * Ownership is resolved by package prefix, longest match wins, so com.yilai.ai.worker.* belongs
 * to Worker while com.yilai.ai.* stays with ShallowFind.
 */
object MiniAppController {

    fun isEnabled(context: Context, appId: String): Boolean {
        val spec = MiniAppRegistry.byId(appId) ?: return true
        if (spec.role != MiniAppRole.USER) return true
        return appId !in StuffHubPrefs.refresh(context).disabledAppIds
    }

    fun setEnabled(context: Context, appId: String, enabled: Boolean) {
        val spec = MiniAppRegistry.byId(appId) ?: return
        // OS and SYSTEM apps are furniture. They are not the user's to switch off.
        if (spec.role != MiniAppRole.USER) return
        StuffHubPrefs.setDisabled(context, appId, enabled)
        if (!enabled) {
            runCatching { MiniAppWindowLauncher.closeMiniAppTask(context, appId) }
            stopServices(context, spec)
        }
        applyComponentState(context, spec, enabled)
    }

    /** Re-applies the stored state after boot or an app update. */
    fun applyAll(context: Context) {
        val disabled = StuffHubPrefs.refresh(context).disabledAppIds
        val components = discoverComponents(context)
        MiniAppRegistry.allApps.forEach { spec ->
            if (spec.role != MiniAppRole.USER) return@forEach
            applyComponentState(context, spec, spec.id !in disabled, components)
        }
    }

    /** Called from the activity lifecycle so a disabled mini-app can never render its UI. */
    fun blockIfDisabled(activity: Activity): Boolean {
        val spec = MiniAppRegistry.byActivityClass(activity.javaClass.name) ?: return false
        if (spec.role != MiniAppRole.USER) return false
        if (isEnabled(activity, spec.id)) return false
        runCatching {
            Toast.makeText(activity, "${spec.name} is disabled", Toast.LENGTH_SHORT).show()
        }
        activity.finish()
        return true
    }

    private data class OwnedComponent(val name: ComponentName, val manifestEnabled: Boolean)

    private fun applyComponentState(
        context: Context,
        spec: MiniAppSpec,
        enabled: Boolean,
        components: List<OwnedComponent> = discoverComponents(context)
    ) {
        val pm = context.packageManager
        val target = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        components
            .filter { ownerOf(it.name.className)?.id == spec.id }
            .filter { enabled || it.manifestEnabled }
            .forEach { owned ->
                runCatching {
                    pm.setComponentEnabledSetting(
                        owned.name,
                        target,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
    }

    private fun stopServices(context: Context, spec: MiniAppSpec) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        @Suppress("DEPRECATION")
        val running = runCatching { am.getRunningServices(Int.MAX_VALUE) }.getOrDefault(emptyList())
        running
            .filter { ownerOf(it.service.className)?.id == spec.id }
            .forEach { info ->
                runCatching {
                    context.stopService(Intent().setComponent(info.service))
                }
            }
    }

    private fun discoverComponents(context: Context): List<OwnedComponent> {
        val pm = context.packageManager
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_DISABLED_COMPONENTS
        val info = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
            ?: return emptyList()
        val pkg = context.packageName
        val out = mutableListOf<OwnedComponent>()
        fun add(list: Array<out ComponentInfo>?) {
            list?.forEach { component ->
                if (ownerOf(component.name) != null) {
                    out += OwnedComponent(ComponentName(pkg, component.name), true)
                }
            }
        }
        add(info.activities)
        add(info.services)
        add(info.receivers)
        add(info.providers)
        return out
    }

    private fun ownerOf(className: String): MiniAppSpec? =
        MiniAppRegistry.allApps
            .filter { spec ->
                className == spec.mainActivityClass ||
                    className == spec.isolatedActivityClass ||
                    className.startsWith(spec.mainActivityClass.substringBeforeLast('.') + ".")
            }
            .maxByOrNull { it.mainActivityClass.substringBeforeLast('.').length }
}
