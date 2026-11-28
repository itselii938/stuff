package com.yilai.stuff.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

object StuffThemeHelper {
    @Composable
    fun isDarkTheme(): Boolean {
        val state by StuffHubPrefs.stateFlow.collectAsState()
        return when (state.themeMode) {
            StuffThemeMode.SYSTEM -> isSystemInDarkTheme()
            StuffThemeMode.LIGHT -> false
            StuffThemeMode.DARK -> true
        }
    }

    @Composable
    fun useDynamicColor(): Boolean {
        val state by StuffHubPrefs.stateFlow.collectAsState()
        return state.dynamicColor
    }
}

object StuffHandoffs {
    const val EXTRA_OPEN_URI = "com.yilai.stuff.EXTRA_OPEN_URI"
    const val EXTRA_OPEN_URL = "com.yilai.stuff.EXTRA_OPEN_URL"
    const val EXTRA_OPEN_PATH = "com.yilai.stuff.EXTRA_OPEN_PATH"

    fun openInPhotos(context: Context, uri: Uri? = null): Boolean {
        return MiniAppWindowLauncher.launch(context, "photos") {
            action = Intent.ACTION_VIEW
            if (uri != null) {
                putExtra(EXTRA_OPEN_URI, uri.toString())
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun openInLanBrowser(context: Context, url: String): Boolean {
        return MiniAppWindowLauncher.launch(context, "lan") {
            putExtra(EXTRA_OPEN_URL, url)
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
        }
    }

    fun openInFiles(context: Context, path: String? = null): Boolean {
        return MiniAppWindowLauncher.launch(context, "files") {
            if (path != null) putExtra(EXTRA_OPEN_PATH, path)
        }
    }

    fun openSms(context: Context, phoneNumber: String? = null, body: String? = null): Boolean {
        val number = phoneNumber?.trim().orEmpty()
        val uri = if (number.isNotEmpty()) Uri.parse("smsto:${Uri.encode(number)}") else Uri.parse("smsto:")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            `package` = context.packageName
            if (!body.isNullOrBlank()) {
                putExtra("sms_body", body)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            MiniAppWindowLauncher.launch(context, "sms")
        }
    }

    fun openDialer(context: Context, phoneNumber: String? = null): Boolean {
        val number = phoneNumber?.trim().orEmpty()
        if (number.isNotEmpty()) {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                `package` = context.packageName
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                return true
            }
        }
        return MiniAppWindowLauncher.launch(context, "phone")
    }

    fun openNotes(context: Context): Boolean = MiniAppWindowLauncher.launch(context, "notes")

    fun openMiniApp(context: Context, miniAppId: String): Boolean =
        MiniAppWindowLauncher.launch(context, miniAppId)
}

data class StuffOtaRelease(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val changelog: String,
    val sha256: String = "",
    val fileSize: Long = 0L
)

object StuffOtaUpdater {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.MINUTES)
        .build()

    suspend fun checkForUpdate(context: Context): Result<StuffOtaRelease?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!context.packageName.endsWith(".beta")) return@runCatching null
            val baseUrl = StuffHubPrefs.refresh(context).otaBaseUrl.trimEnd('/')
            val pkg = context.packageName
            android.util.Log.d("StuffOta", "check pkg=$pkg base=$baseUrl")
            val req = Request.Builder().url("$baseUrl/api/latest/$pkg").build()
            val body = client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                android.util.Log.d("StuffOta", "response code=${resp.code} body=${text.take(240)}")
                if (!resp.isSuccessful) error("Update check failed: HTTP ${resp.code}")
                if (text.isBlank()) error("Update check returned an empty response")
                text
            }
            if (body.isBlank()) return@runCatching null
            val json = JSONObject(body)
            val remoteCode = json.optInt("versionCode", 0)
            val currentCode = context.packageManager.getPackageInfo(pkg, 0).longVersionCode.toInt()
            if (remoteCode <= currentCode) return@runCatching null
            val apkPath = json.optString("downloadUrl", json.optString("apkUrl", ""))
            val fullUrl = if (apkPath.startsWith("http")) apkPath else "$baseUrl/${apkPath.trimStart('/')}"
            StuffOtaRelease(
                versionName = json.optString("versionName", remoteCode.toString()),
                versionCode = remoteCode,
                apkUrl = fullUrl,
                changelog = json.optString("changelog", ""),
                sha256 = json.optString("sha256", ""),
                fileSize = json.optLong("fileSize", 0L)
            )
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        release: StuffOtaRelease,
        onProgress: (Float) -> Unit = {},
        onBytes: (Long, Long) -> Unit = { _, _ -> },
        onPreparing: () -> Unit = {}
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

                val rawFile = File(updatesDir, "stuff-${release.versionName}.download")
                val apkFile = File(updatesDir, "stuff-${release.versionName}.apk")
                val req = Request.Builder().url(release.apkUrl).build()
                var finalUrlPath = release.apkUrl
                var isZipResponse = false

                client.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Download failed: HTTP ${resp.code}" }
                    finalUrlPath = resp.request.url.encodedPath
                    val contentType = resp.header("Content-Type").orEmpty()
                    val disposition = resp.header("Content-Disposition").orEmpty()
                    isZipResponse = finalUrlPath.endsWith(".zip", ignoreCase = true) ||
                        contentType.contains("zip", ignoreCase = true) ||
                        disposition.contains(".zip", ignoreCase = true)
                    val body = resp.body!!
                    val headerTotal = body.contentLength()
                    val total = if (headerTotal > 0L) headerTotal else release.fileSize
                    onBytes(0L, total)
                    if (total <= 0L) onProgress(-1f)
                    body.byteStream().use { input ->
                        rawFile.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            var readTotal = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                readTotal += n
                                onBytes(readTotal, total)
                                if (total > 0L) onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    onProgress(1f)
                }

                if (release.sha256.isNotBlank()) {
                    val digest = MessageDigest.getInstance("SHA-256")
                    rawFile.inputStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            digest.update(buf, 0, n)
                        }
                    }
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    check(actual.equals(release.sha256, ignoreCase = true)) {
                        "Downloaded APK checksum mismatch"
                    }
                }

                onPreparing()
                if (isZipResponse) {
                    extractApkFromZip(rawFile, apkFile)
                    rawFile.delete()
                } else {
                    if (apkFile.exists()) apkFile.delete()
                    check(rawFile.renameTo(apkFile)) { "Failed to prepare downloaded APK" }
                }
                check(apkFile.exists() && apkFile.length() > 0L) { "Extracted APK is empty" }

                if (!context.packageManager.canRequestPackageInstalls()) {
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(permIntent)
                    val appLabel = context.applicationInfo.loadLabel(context.packageManager)
                    error("Grant install permission for $appLabel, then tap Install again.")
                }

                val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(installIntent)
            }
        }

    internal fun isZipArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val b0 = input.read()
                val b1 = input.read()
                b0 == 'P'.code && b1 == 'K'.code
            }
        }.getOrDefault(false)
    }

    internal fun extractApkFromZip(zipFile: File, destApkFile: File): File {
        destApkFile.parentFile?.mkdirs()
        if (destApkFile.exists()) destApkFile.delete()
        var extracted = false
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val entryName = entry.name
                val validName = !entry.isDirectory &&
                    !entryName.contains("..") &&
                    !entryName.startsWith("/") &&
                    entryName.endsWith(".apk", ignoreCase = true)
                if (validName) {
                    destApkFile.outputStream().use { output -> zis.copyTo(output) }
                    extracted = destApkFile.length() > 0L
                    zis.closeEntry()
                    break
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        check(extracted) { "No valid APK found inside zip archive" }
        return destApkFile
    }
}
