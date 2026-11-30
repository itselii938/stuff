package com.eli.appstore.ui

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eli.appstore.data.InstalledAppInfo
import com.eli.appstore.utils.ApiConfig
import com.eli.appstore.utils.CommandAccessibilityService
import com.eli.appstore.utils.DeviceAdminReceiver
import com.eli.appstore.utils.ShizukuHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.Locale

class MainViewModel : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _isBatteryOptimized = MutableStateFlow(false)
    val isBatteryOptimized: StateFlow<Boolean> = _isBatteryOptimized

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps

    private val _isDeviceOwner = MutableStateFlow(false)
    val isDeviceOwner: StateFlow<Boolean> = _isDeviceOwner

    private val _isDeviceAdmin = MutableStateFlow(false)
    val isDeviceAdmin: StateFlow<Boolean> = _isDeviceAdmin

    private val _automatedKillPackages = MutableStateFlow<Set<String>>(emptySet())
    val automatedKillPackages: StateFlow<Set<String>> = _automatedKillPackages

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun checkAdminStatus(context: Context) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)
        _isDeviceAdmin.value = dpm.isAdminActive(adminComponent)
        _isDeviceOwner.value = dpm.isDeviceOwnerApp(context.packageName)
    }

    fun checkBatteryOptimization(context: Context) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        _isBatteryOptimized.value = !powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun fetchInstalledApps(context: Context) {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
                val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)
                val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)

                // System apps are only worth listing when they can actually be
                // opened. This keeps Calendar, Camera and Contacts while leaving
                // the hundreds of background providers out.
                val launcherPackages = pm.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    0
                ).mapNotNull { it.activityInfo?.packageName }.toSet()
                packages.filter {
                    val isSystem = (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
                    val ours = it.packageName.startsWith("com.eli.") ||
                        it.packageName.startsWith("com.yilai.")
                    !isSystem || ours || it.packageName in launcherPackages
                }.map { pkg ->
                    val label = pkg.applicationInfo?.loadLabel(pm)?.toString() ?: pkg.packageName
                    val isEnabled = pkg.applicationInfo?.enabled ?: true
                    val isHidden = runCatching {
                        if (dpm.isDeviceOwnerApp(context.packageName)) {
                            dpm.isApplicationHidden(adminComponent, pkg.packageName)
                        } else false
                    }.getOrDefault(false)

                    val isSuspended = runCatching {
                        if (dpm.isDeviceOwnerApp(context.packageName)) {
                            dpm.isPackageSuspended(adminComponent, pkg.packageName)
                        } else false
                    }.getOrDefault(false)

                    InstalledAppInfo(
                        packageInfo = pkg,
                        label = label,
                        isEnabled = isEnabled,
                        isHidden = isHidden,
                        isSuspended = isSuspended,
                        isAutomatedKillActive = _automatedKillPackages.value.contains(pkg.packageName)
                    )
                }.sortedBy { it.label.lowercase() }
            }
            _installedApps.value = apps
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun killApp(context: Context, packageName: String) {
        if (context.checkSelfPermission(android.Manifest.permission.KILL_BACKGROUND_PROCESSES) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.killBackgroundProcesses(packageName)
    }

    fun setPackageState(context: Context, packageName: String, enable: Boolean, onResult: (String) -> Unit) {
        viewModelScope.launch {
            if (ShizukuHelper.hasPermission()) {
                val cmd = if (enable) "pm enable $packageName" else "pm disable-user --user 0 $packageName"
                val res = ShizukuHelper.runShell(cmd)
                fetchInstalledApps(context)
                onResult(
                    if (res.isSuccess) {
                        if (enable) "Package enabled (Shizuku)" else "Package frozen (Shizuku)"
                    } else {
                        "Shizuku failed: ${res.combined}"
                    }
                )
                return@launch
            }
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)
            if (dpm.isDeviceOwnerApp(context.packageName)) {
                try {
                    dpm.setApplicationHidden(adminComponent, packageName, !enable)
                    fetchInstalledApps(context)
                    onResult(if (enable) "Package enabled" else "Package disabled")
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error setting package state", e)
                    onResult("Failed: ${e.message}")
                }
            } else {
                onResult("Requires Shizuku or Device Owner")
            }
        }
    }

    fun forceStopPackage(context: Context, packageName: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            if (ShizukuHelper.hasPermission()) {
                val res = ShizukuHelper.runShell("am force-stop $packageName")
                onResult(if (res.isSuccess) "Force stopped $packageName" else "Failed: ${res.combined}")
            } else {
                onResult("Requires Shizuku permission")
            }
        }
    }

    fun clearPackageData(context: Context, packageName: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            if (ShizukuHelper.hasPermission()) {
                val res = ShizukuHelper.runShell("pm clear $packageName")
                onResult(if (res.isSuccess) "Cleared data for $packageName" else "Failed: ${res.combined}")
                return@launch
            }
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)
            if (dpm.isDeviceOwnerApp(context.packageName) && Build.VERSION.SDK_INT >= 28) {
                try {
                    dpm.clearApplicationUserData(adminComponent, packageName, context.mainExecutor) { _, ok ->
                        onResult(if (ok) "Cleared data for $packageName" else "Failed to clear data")
                    }
                } catch (e: Exception) {
                    onResult("Failed: ${e.message}")
                }
            } else {
                onResult("Requires Shizuku or Device Owner")
            }
        }
    }

    fun uninstallPackageCommand(context: Context, packageName: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            if (ShizukuHelper.hasPermission()) {
                val res = ShizukuHelper.runShell("pm uninstall --user 0 $packageName")
                fetchInstalledApps(context)
                onResult(if (res.isSuccess) "Uninstalled $packageName (Shizuku)" else "Failed: ${res.combined}")
            } else {
                runCatching {
                    val intent = Intent(Intent.ACTION_DELETE).apply {
                        data = Uri.parse("package:$packageName")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.onFailure { e ->
                    onResult("Cannot uninstall: ${e.message}")
                }
            }
        }
    }

    fun clearApkCaches(context: Context, onResult: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            var freed = 0L
            val targets = listOf(
                File(context.filesDir, "apk_cache"),
                File(context.cacheDir, "updates"),
                File(context.cacheDir, "exported_apks"),
                File(context.cacheDir, "publish")
            )
            targets.forEach { dir ->
                if (dir.exists()) {
                    dir.walkBottomUp().forEach { f ->
                        if (f.isFile) {
                            freed += f.length()
                            f.delete()
                        }
                    }
                }
            }
            val mb = String.format(Locale.US, "%.2f MB", freed / (1024.0 * 1024.0))
            withContext(Dispatchers.Main) {
                onResult("Cleared $mb of cached APKs")
            }
        }
    }

    fun pingOtaServer(context: Context, onResult: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!context.packageName.endsWith(".beta")) {
                withContext(Dispatchers.Main) { onResult("Beta channel only.") }
                return@launch
            }
            val base = ApiConfig.baseUrl(context).trimEnd('/')
            val client = ApiConfig.otaClient()
            val start = System.currentTimeMillis()
            val msg = try {
                val req = Request.Builder().url("$base/_bridge/status").build()
                client.newCall(req).execute().use { resp ->
                    val ms = System.currentTimeMillis() - start
                    val body = resp.body?.string().orEmpty()
                    val mode = if (body.contains("\"bridgeConnected\":true")) "Bridge Active" else "Direct"
                    if (resp.isSuccessful) "Online ($mode) · ${ms} ms" else "HTTP ${resp.code} · ${ms} ms"
                }
            } catch (e: Exception) {
                "Unreachable: ${e.javaClass.simpleName}"
            }
            withContext(Dispatchers.Main) {
                onResult(msg)
            }
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expectedComponentName = ComponentName(context, CommandAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val colonSplitter = TextUtils.SimpleStringSplitter(':')
        colonSplitter.setString(enabledServices)
        while (colonSplitter.hasNext()) {
            val componentNameString = colonSplitter.next()
            val enabledComponent = ComponentName.unflattenFromString(componentNameString)
            if (enabledComponent != null && enabledComponent == expectedComponentName) {
                return true
            }
        }
        return false
    }

    fun toggleAppHidden(context: Context, packageName: String, currentHidden: Boolean) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)
        if (dpm.isDeviceOwnerApp(context.packageName)) {
            runCatching {
                dpm.setApplicationHidden(adminComponent, packageName, !currentHidden)
                fetchInstalledApps(context)
            }.onFailure { Log.e("MainViewModel", "Error toggling app hidden state", it) }
        }
    }

    fun toggleAppSuspended(context: Context, packageName: String, currentSuspended: Boolean) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)
        if (dpm.isDeviceOwnerApp(context.packageName)) {
            runCatching {
                dpm.setPackagesSuspended(adminComponent, arrayOf(packageName), !currentSuspended)
                fetchInstalledApps(context)
            }.onFailure { Log.e("MainViewModel", "Error toggling app suspended state", it) }
        }
    }
}
