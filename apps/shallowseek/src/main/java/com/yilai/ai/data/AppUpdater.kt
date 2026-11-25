package com.yilai.ai.data

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Play-safe update checker and companion-store helper for ShallowSeek.
 *
 * APK installs (`REQUEST_INSTALL_PACKAGES`) live in AI Worker (`com.yilai.ai.worker`). When AI
 * Worker is absent, ShallowSeek can open App Store / App Store Lite, open Play Store for its own
 * listing, or save `AppStore.apk` cleanly into public `Downloads/` via `MediaStore.Downloads` so
 * the user can open Files and install App Store -> AI Worker.
 */
object AppUpdater {
    const val SHALLOWSEEK_PACKAGE = "com.yilai.ai"
    const val WORKER_PACKAGE = "com.yilai.ai.worker"
    const val APPSTORE_PACKAGE = "com.yilai.appstore"
    const val APPSTORE_LITE_PACKAGE = "com.yilai.appstore.lite"
    const val PLAY_STORE_PACKAGE = "com.android.vending"
    const val DEFAULT_OTA_BASE_URL = "https://ota-wogongzuo.cloud.run"

    data class InstalledVersion(
        val packageName: String,
        val displayName: String,
        val versionCode: Long,
        val versionName: String,
    )

    data class AvailableAppUpdate(
        val packageName: String,
        val displayName: String,
        val installedCode: Long,
        val installedVersionName: String,
        val versionCode: Long,
        val versionName: String,
        val changelog: String,
        val downloadUrl: String,
        val fileSize: Long,
        val sha256: String?,
    ) {
        fun toTargetJson(): JSONObject = JSONObject()
            .put("packageName", packageName)
            .put("displayName", displayName)
            .put("versionName", versionName)
            .put("downloadUrl", downloadUrl)
            .put("fileSize", fileSize)
            .put("sha256", sha256 ?: JSONObject.NULL)
    }

    data class StoreAvailability(
        val hasWorker: Boolean,
        val hasAppStore: Boolean,
        val hasAppStoreLite: Boolean,
        val hasPlayStore: Boolean,
    )

    fun serializeTargets(targets: List<AvailableAppUpdate>): String =
        JSONArray().apply { targets.forEach { put(it.toTargetJson()) } }.toString()

    fun normalizeBaseUrl(raw: String?): String {
        val cleaned = raw?.trim()?.trimEnd('/').orEmpty()
        if (cleaned.isEmpty()) return DEFAULT_OTA_BASE_URL
        if (cleaned.contains("ota.wogongzuo.dev", ignoreCase = true)) return DEFAULT_OTA_BASE_URL
        return cleaned
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean =
        installedVersion(context, packageName) != null

    fun detectStores(context: Context): StoreAvailability = StoreAvailability(
        hasWorker = WorkerBridge(context).isInstalled() || isPackageInstalled(context, WORKER_PACKAGE),
        hasAppStore = isPackageInstalled(context, APPSTORE_PACKAGE),
        hasAppStoreLite = isPackageInstalled(context, APPSTORE_LITE_PACKAGE),
        hasPlayStore = isPackageInstalled(context, PLAY_STORE_PACKAGE),
    )

    fun installedVersion(context: Context, packageName: String): InstalledVersion? = runCatching {
        val pm = context.packageManager
        val lookupPkg = when (packageName) {
            SHALLOWSEEK_PACKAGE, WORKER_PACKAGE, APPSTORE_PACKAGE -> context.packageName
            else -> packageName
        }
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(lookupPkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(lookupPkg, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        val label = when (packageName) {
            WORKER_PACKAGE -> "AI Worker"
            APPSTORE_PACKAGE -> "App Store"
            APPSTORE_LITE_PACKAGE -> "App Store Lite"
            else -> "ShallowSeek"
        }
        InstalledVersion(
            packageName = packageName,
            displayName = label,
            versionCode = code,
            versionName = info.versionName ?: code.toString(),
        )
    }.getOrNull()

    fun resolveDownloadUrl(baseUrl: String, rawUrl: String): String {
        val normalizedBase = normalizeBaseUrl(baseUrl)
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "$normalizedBase/apk/$SHALLOWSEEK_PACKAGE/latest?source=inapp"
        if (trimmed.startsWith("/")) return "$normalizedBase$trimmed"
        if (trimmed.contains("ota.wogongzuo.dev", ignoreCase = true)) {
            return trimmed.replace(Regex("https?://ota\\.wogongzuo\\.dev", RegexOption.IGNORE_CASE), normalizedBase)
        }
        return trimmed
    }

    fun appStoreApkDownloadUrl(baseUrl: String, packageName: String = APPSTORE_PACKAGE): String =
        "${normalizeBaseUrl(baseUrl)}/apk/$packageName/latest?source=downloads"

    fun checkUpdate(baseUrl: String, installed: InstalledVersion): AvailableAppUpdate? {
        val normalizedBase = normalizeBaseUrl(baseUrl)
        val url = "$normalizedBase/api/check/${installed.packageName}?versionCode=${installed.versionCode}"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
        }
        val body = try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Update check failed (HTTP $code)")
            text
        } finally {
            conn.disconnect()
        }
        val json = JSONObject(body)
        if (!json.optBoolean("updateAvailable", false)) return null
        val remoteCode = json.optLong("versionCode", 0L)
        if (remoteCode <= installed.versionCode) return null
        val verName = json.optString("versionName", remoteCode.toString()).trim().ifEmpty { remoteCode.toString() }
        val rawDl = json.optString("downloadUrl", "/apk/${installed.packageName}/latest")
        val dlUrl = resolveDownloadUrl(normalizedBase, rawDl).let { u ->
            if ("source=" in u) u else if ("?" in u) "$u&source=inapp" else "$u?source=inapp"
        }
        return AvailableAppUpdate(
            packageName = installed.packageName,
            displayName = installed.displayName,
            installedCode = installed.versionCode,
            installedVersionName = installed.versionName,
            versionCode = remoteCode,
            versionName = verName,
            changelog = json.optString("changelog", "").trim(),
            downloadUrl = dlUrl,
            fileSize = json.optLong("fileSize", 0L).coerceAtLeast(0L),
            sha256 = json.optString("sha256", "").trim().takeIf { it.isNotEmpty() },
        )
    }

    /** Fetches optional metadata (`sha256`, `fileSize`) for saving a store APK to `Downloads/`. */
    private fun fetchLatestMetadata(baseUrl: String, packageName: String): Pair<Long, String?> {
        val url = "${normalizeBaseUrl(baseUrl)}/api/latest/$packageName"
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching 0L to null
                val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val size = obj.optLong("fileSize", 0L).coerceAtLeast(0L)
                val sha = obj.optString("sha256", "").trim().takeIf { it.isNotEmpty() }
                size to sha
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(0L to null)
    }

    /**
     * Downloads the App Store APK into public `Downloads/` using `MediaStore.Downloads` so no
     * storage permission or `REQUEST_INSTALL_PACKAGES` is needed on ShallowSeek.
     */
    fun downloadAppStoreToDownloads(
        context: Context,
        baseUrl: String,
        packageName: String = APPSTORE_PACKAGE,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): String {
        val (expectedSize, expectedSha) = fetchLatestMetadata(baseUrl, packageName)
        var currentUrl = appStoreApkDownloadUrl(baseUrl, packageName)
        val displayName = if (packageName == APPSTORE_LITE_PACKAGE) "AppStoreLite.apk" else "AppStore.apk"

        var conn: HttpURLConnection? = null
        val resolver = context.contentResolver
        var insertedUri: Uri? = null
        var completed = false
        try {
            for (hop in 0 until 6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 60_000
                }
                val code = c.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = c.getHeaderField("Location").orEmpty()
                    c.disconnect()
                    if (loc.isBlank()) error("Redirect without Location header")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                } else {
                    conn = c
                    break
                }
            }
            val activeConn = conn ?: error("Too many redirects while downloading App Store")
            val status = activeConn.responseCode
            if (status !in 200..299) error("Download failed (HTTP $status)")

            val headerLen = activeConn.getHeaderFieldLong("Content-Length", -1L).coerceAtLeast(0L)
            val totalBytes = if (headerLen > 0L) headerLen else expectedSize

            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create $displayName in Downloads.")
            insertedUri = uri

            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReported = 0L
            onProgress(0L, totalBytes)

            activeConn.inputStream.use { input ->
                val out = resolver.openOutputStream(uri, "w") ?: error("Could not write to Downloads.")
                out.use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        digest.update(buf, 0, read)
                        downloaded += read
                        if (downloaded - lastReported >= 96 * 1024 || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastReported = downloaded
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, totalBytes.coerceAtLeast(downloaded))

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedSha != null && !actualSha.equals(expectedSha, ignoreCase = true)) {
                error("Downloaded $displayName failed integrity check.")
            }

            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            completed = true
            return displayName
        } finally {
            conn?.disconnect()
            if (!completed && insertedUri != null) {
                runCatching { resolver.delete(insertedUri, null, null) }
            }
        }
    }

    fun openPackage(context: Context, packageName: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching { context.startActivity(launch) }.isSuccess
    }

    fun openPlayStoreForApp(context: Context, packageName: String = SHALLOWSEEK_PACKAGE): Boolean {
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(marketIntent) }.isSuccess) return true
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(webIntent) }.isSuccess
    }

    fun openFilesApp(context: Context): Boolean {
        val candidates = listOf(
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES),
            Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}
