package com.eli.appstore.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.BufferedReader
import java.io.InputStreamReader

object DeviceDiagnostics {
    private const val MAX_LOG_CHARS = 120_000

    fun collectDeviceInfo(context: Context, targetAppQuery: String): Map<String, Any?> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val stat = try {
            StatFs(Environment.getDataDirectory().path)
        } catch (_: Exception) {
            null
        }
        val totalStorageMb = stat?.let { (it.blockCountLong * it.blockSizeLong) / (1024 * 1024) }
        val availStorageMb = stat?.let { (it.availableBlocksLong * it.blockSizeLong) / (1024 * 1024) }

        val dm = context.resources.displayMetrics
        val storePkg = try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (_: Exception) {
            null
        }

        val targetPkgInfo = resolveTargetPackage(context, targetAppQuery)

        return mapOf(
            "os" to mapOf(
                "androidVersion" to Build.VERSION.RELEASE,
                "sdkInt" to Build.VERSION.SDK_INT,
                "securityPatch" to Build.VERSION.SECURITY_PATCH,
                "incremental" to Build.VERSION.INCREMENTAL,
                "buildDisplay" to Build.DISPLAY,
                "fingerprint" to Build.FINGERPRINT,
                "skin" to detectSkinVersion()
            ),
            "hardware" to mapOf(
                "manufacturer" to Build.MANUFACTURER,
                "brand" to Build.BRAND,
                "model" to Build.MODEL,
                "device" to Build.DEVICE,
                "product" to Build.PRODUCT,
                "board" to Build.BOARD,
                "hardware" to Build.HARDWARE,
                "socModel" to (if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else "unknown"),
                "socManufacturer" to (if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else "unknown"),
                "supportedAbis" to Build.SUPPORTED_ABIS.toList(),
                "ramTotalMb" to (memInfo.totalMem / (1024 * 1024)),
                "ramAvailMb" to (memInfo.availMem / (1024 * 1024)),
                "storageTotalMb" to totalStorageMb,
                "storageAvailMb" to availStorageMb,
                "screen" to "${dm.widthPixels}x${dm.heightPixels} @ ${dm.densityDpi}dpi"
            ),
            "appStore" to mapOf(
                "packageName" to context.packageName,
                "versionName" to (storePkg?.versionName ?: "unknown"),
                "versionCode" to (if (Build.VERSION.SDK_INT >= 28) storePkg?.longVersionCode else null)
            ),
            "targetApp" to targetPkgInfo
        )
    }

    fun collectSystemLogs(): String {
        return try {
            val proc = ProcessBuilder("logcat", "-d", "-t", "400", "-v", "threadtime")
                .redirectErrorStream(true)
                .start()
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    if (sb.length + line.length + 1 > MAX_LOG_CHARS) {
                        sb.append("\n... [truncated]")
                        break
                    }
                    sb.append(line).append('\n')
                    line = reader.readLine()
                }
            }
            proc.waitFor()
            sb.toString()
        } catch (e: Exception) {
            "Failed to collect logcat: ${e.message}"
        }
    }

    private fun resolveTargetPackage(context: Context, query: String): Map<String, Any?>? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val pm = context.packageManager
        val direct = try {
            pm.getPackageInfo(trimmed, 0)
        } catch (_: Exception) {
            null
        }
        val pkg = direct ?: try {
            pm.getInstalledPackages(0).firstOrNull { info ->
                val label = info.applicationInfo?.loadLabel(pm)?.toString() ?: ""
                label.equals(trimmed, ignoreCase = true) || info.packageName.contains(trimmed, ignoreCase = true)
            }
        } catch (_: Exception) {
            null
        }
        return pkg?.let {
            mapOf(
                "packageName" to it.packageName,
                "versionName" to (it.versionName ?: "unknown"),
                "versionCode" to (if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else null)
            )
        }
    }

    private fun getProp(key: String): String {
        return try {
            val proc = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readLine()?.trim().orEmpty() }
            proc.waitFor()
            out
        } catch (_: Exception) {
            ""
        }
    }

    private fun detectSkinVersion(): String {
        val oneUi = getProp("ro.build.version.oneui")
        if (oneUi.isNotEmpty()) {
            val num = oneUi.toIntOrNull()
            val formatted = if (num != null && num >= 10000) {
                "${num / 10000}.${(num % 10000) / 100}"
            } else oneUi
            return "One UI $formatted"
        }
        val hyperOs = getProp("ro.mi.os.version.name")
        if (hyperOs.isNotEmpty()) return "HyperOS $hyperOs"
        val miui = getProp("ro.miui.ui.version.name")
        if (miui.isNotEmpty()) return "MIUI $miui"
        val oplus = getProp("ro.build.version.oplusrom")
        if (oplus.isNotEmpty()) return "ColorOS/OxygenOS $oplus"
        val emui = getProp("ro.build.version.emui")
        if (emui.isNotEmpty()) return emui
        val nothing = getProp("ro.nothing.version.id")
        if (nothing.isNotEmpty()) return "Nothing OS $nothing"
        return "Stock / AOSP (${Build.MANUFACTURER})"
    }
}
