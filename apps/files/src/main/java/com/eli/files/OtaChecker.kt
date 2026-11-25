package com.eli.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OtaChecker(private val context: Context) {
    companion object {
        private const val BASE = "https://ota-wogongzuo.cloud.run"
    }

    data class UpdateInfo(
        val available: Boolean,
        val versionCode: Int,
        val versionName: String,
        val changelog: String,
        val downloadUrl: String,
        val sha256: String
    )

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val pkg = context.packageName
            val current = context.packageManager
                .getPackageInfo(pkg, 0).longVersionCode.toInt()

            val url = URL("$BASE/api/check/$pkg?versionCode=$current")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10_000

            if (conn.responseCode != 200) return@withContext null

            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            if (!json.getBoolean("updateAvailable")) return@withContext null

            UpdateInfo(
                available = true,
                versionCode = json.getInt("versionCode"),
                versionName = json.getString("versionName"),
                changelog = json.getString("changelog"),
                downloadUrl = json.getString("downloadUrl"),
                sha256 = json.getString("sha256")
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun downloadAndInstall(info: UpdateInfo) {
        withContext(Dispatchers.IO) {
            val apkFile = File(context.cacheDir, "update.apk")
            val url = URL(info.downloadUrl)
            url.openStream().use { input ->
                apkFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            val digest = MessageDigest.getInstance("SHA-256")
                .digest(apkFile.readBytes())
                .joinToString("") { "%02x".format(it) }
            require(digest == info.sha256) { "APK checksum mismatch" }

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
        }
    }
}