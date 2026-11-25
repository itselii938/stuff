package com.eli.revenge.data

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class UpdateStatus {
    object Idle : UpdateStatus()
    object Checking : UpdateStatus()
    data class Available(val info: OtaUpdateInfo) : UpdateStatus()
    data class Downloading(val progressPct: Int) : UpdateStatus()
    data class ReadyToInstall(val apkFile: File, val info: OtaUpdateInfo) : UpdateStatus()
    data class Error(val message: String) : UpdateStatus()
}

data class OtaUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val changelog: String,
    val downloadUrl: String,
    val sha256: String
)

class UpdateManager(
    private val context: Context
) {
    companion object {
        private const val BASE_URL = "https://ota-wogongzuo.cloud.run"
        private const val TAG = "RevengeUpdateManager"
    }

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status = _status.asStateFlow()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getCurrentVersionCode(): Int {
        return try {
            val pkg = context.packageName
            context.packageManager.getPackageInfo(pkg, 0).longVersionCode.toInt()
        } catch (_: Exception) {
            1
        }
    }

    fun getCurrentVersionName(): String {
        return try {
            val pkg = context.packageName
            context.packageManager.getPackageInfo(pkg, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    suspend fun checkForUpdates(): OtaUpdateInfo? = withContext(Dispatchers.IO) {
        _status.value = UpdateStatus.Checking
        try {
            val pkg = context.packageName
            val current = getCurrentVersionCode()
            val checkUrl = "$BASE_URL/api/check/$pkg?versionCode=$current"

            Log.d(TAG, "Checking OTA updates at $checkUrl")
            val conn = (URL(checkUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
            }

            if (conn.responseCode != 200) {
                Log.d(TAG, "OTA server responded with code: ${conn.responseCode}")
                _status.value = UpdateStatus.Idle
                return@withContext null
            }

            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(responseText)
            val updateAvailable = json.optBoolean("updateAvailable", false)

            if (!updateAvailable) {
                Log.d(TAG, "App is already up to date")
                _status.value = UpdateStatus.Idle
                return@withContext null
            }

            val info = OtaUpdateInfo(
                versionCode = json.getInt("versionCode"),
                versionName = json.optString("versionName", ""),
                changelog = json.optString("changelog", "Bug fixes and improvements"),
                downloadUrl = json.getString("downloadUrl"),
                sha256 = json.getString("sha256")
            )
            _status.value = UpdateStatus.Available(info)
            info
        } catch (e: Exception) {
            Log.e(TAG, "Error checking OTA updates", e)
            _status.value = UpdateStatus.Error(e.message ?: "Failed to check for updates")
            null
        }
    }

    suspend fun downloadUpdate(info: OtaUpdateInfo) = withContext(Dispatchers.IO) {
        _status.value = UpdateStatus.Downloading(0)
        val apkFile = File(context.cacheDir, "update.apk")
        if (apkFile.exists()) apkFile.delete()

        try {
            val request = Request.Builder().url(info.downloadUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw Exception("Download failed with HTTP ${response.code}")
                }

                val body = response.body ?: throw Exception("Empty response body from update server")
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L

                body.byteStream().use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(8192)
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            downloadedBytes += bytesRead
                            if (totalBytes > 0) {
                                val pct = ((downloadedBytes * 100) / totalBytes).toInt()
                                _status.value = UpdateStatus.Downloading(pct)
                            }
                        }
                    }
                }
            }

            // Verify SHA-256
            if (info.sha256.isNotBlank()) {
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(apkFile.readBytes())
                    .joinToString("") { "%02x".format(it) }

                if (!digest.equals(info.sha256, ignoreCase = true)) {
                    apkFile.delete()
                    throw Exception("APK checksum verification failed. Corrupted download.")
                }
            }

            _status.value = UpdateStatus.ReadyToInstall(apkFile, info)
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading update", e)
            _status.value = UpdateStatus.Error(e.message ?: "Download failed")
        }
    }

    fun installApk(apkFile: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch package installer", e)
            _status.value = UpdateStatus.Error(e.message ?: "Failed to launch installer")
        }
    }
}
