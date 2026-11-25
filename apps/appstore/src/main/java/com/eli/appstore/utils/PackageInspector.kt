package com.eli.appstore.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PackageInspection(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val apkSizeBytes: Long,
    val sourceDir: String,
    val firstInstalled: String,
    val lastUpdated: String,
    val signingSha256: String,
    val permissions: List<String>
) {
    fun toSummaryText(): String = buildString {
        appendLine("App: $label")
        appendLine("Package: $packageName")
        appendLine("Version: $versionName (Build $versionCode)")
        appendLine("SDK: min $minSdk / target $targetSdk")
        appendLine("APK Size: ${formatSize(apkSizeBytes)}")
        appendLine("SHA-256 Cert: $signingSha256")
        appendLine("Installed: $firstInstalled")
        appendLine("Updated: $lastUpdated")
        appendLine("Source: $sourceDir")
        if (permissions.isNotEmpty()) {
            appendLine("Permissions (${permissions.size}):")
            permissions.forEach { appendLine("  - $it") }
        }
    }

    companion object {
        fun formatSize(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }
}

object PackageInspector {
    suspend fun inspect(context: Context, packageName: String): PackageInspection? = withContext(Dispatchers.IO) {
        try {
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS or
                (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
            val info = pm.getPackageInfo(packageName, flags)
            val appInfo = info.applicationInfo ?: return@withContext null
            val label = appInfo.loadLabel(pm).toString()
            val apkFile = File(appInfo.sourceDir)
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

            val certSha256 = try {
                val sigBytes = if (Build.VERSION.SDK_INT >= 28) {
                    info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                        ?: info.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
                } else null
                if (sigBytes != null) {
                    MessageDigest.getInstance("SHA-256").digest(sigBytes)
                        .joinToString(":") { "%02X".format(it) }
                } else "Unavailable"
            } catch (_: Exception) {
                "Unavailable"
            }

            PackageInspection(
                label = label,
                packageName = packageName,
                versionName = info.versionName ?: "unknown",
                versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else 0L,
                minSdk = appInfo.minSdkVersion,
                targetSdk = appInfo.targetSdkVersion,
                apkSizeBytes = if (apkFile.exists()) apkFile.length() else 0L,
                sourceDir = appInfo.sourceDir,
                firstInstalled = fmt.format(Date(info.firstInstallTime)),
                lastUpdated = fmt.format(Date(info.lastUpdateTime)),
                signingSha256 = certSha256,
                permissions = info.requestedPermissions?.toList()?.sorted() ?: emptyList()
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun exportAndShareApk(context: Context, packageName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val pm = context.packageManager
            val info = pm.getPackageInfo(packageName, 0)
            val appInfo = info.applicationInfo ?: return@withContext false
            val src = File(appInfo.sourceDir)
            if (!src.exists() || !src.canRead()) return@withContext false

            val safeLabel = appInfo.loadLabel(pm).toString()
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(40)
            val ver = (info.versionName ?: "1.0").replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outDir = File(context.cacheDir, "exported_apks").apply { mkdirs() }
            val outFile = File(outDir, "${safeLabel}_${ver}.apk")
            src.copyTo(outFile, overwrite = true)

            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${appInfo.loadLabel(pm)} ($ver)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share APK").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
