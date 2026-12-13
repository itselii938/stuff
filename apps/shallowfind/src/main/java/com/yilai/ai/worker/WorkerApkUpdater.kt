package com.yilai.ai.worker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Owns OTA APK downloads and package installer handoffs on behalf of ShallowFind so the main
 * Play-Store-facing app does not declare REQUEST_INSTALL_PACKAGES.
 */
object WorkerApkUpdater {

    data class UpdateTarget(
        val packageName: String,
        val displayName: String,
        val versionName: String,
        val downloadUrl: String,
        val fileSize: Long,
        val sha256: String?,
    )

    enum class Stage { IDLE, DOWNLOADING, READY_TO_INSTALL, ERROR }

    data class Status(
        val active: Boolean = false,
        val stage: Stage = Stage.IDLE,
        val packageName: String = "",
        val displayName: String = "",
        val versionName: String = "",
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val apkPath: String? = null,
        val statusText: String? = null,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("active", active)
            .put("stage", stage.name)
            .put("packageName", packageName)
            .put("displayName", displayName)
            .put("versionName", versionName)
            .put("downloadedBytes", downloadedBytes)
            .put("totalBytes", totalBytes)
            .put("apkPath", apkPath ?: JSONObject.NULL)
            .put("statusText", statusText ?: JSONObject.NULL)
    }

    private const val PREFS_NAME = "worker_apk_updater"
    private const val KEY_READY_STATUS = "ready_status_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var downloadJob: Job? = null
    @Volatile private var currentStatus = Status()

    fun getStatus(context: Context? = null): Status {
        val cur = currentStatus
        if (cur.stage != Stage.IDLE || context == null) return cur
        val restored = loadPersistedStatus(context.applicationContext) ?: return cur
        currentStatus = restored
        return restored
    }

    fun startUpdates(context: Context, targetsJson: String): JSONObject {
        val targets = parseTargets(targetsJson)
        if (targets.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "no_targets")
        }
        val appCtx = context.applicationContext
        clearPersistedStatus(appCtx)
        val ordered = orderTargets(targets, appCtx.packageName)
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val downloaded = mutableListOf<Pair<UpdateTarget, File>>()
            try {
                for (target in ordered) {
                    currentStatus = Status(
                        active = true,
                        stage = Stage.DOWNLOADING,
                        packageName = target.packageName,
                        displayName = target.displayName,
                        versionName = target.versionName,
                        downloadedBytes = 0L,
                        totalBytes = target.fileSize,
                        statusText = "Downloading ${target.displayName} ${target.versionName}…",
                    )
                    val file = downloadApk(appCtx, target) { dl, tot ->
                        currentStatus = Status(
                            active = true,
                            stage = Stage.DOWNLOADING,
                            packageName = target.packageName,
                            displayName = target.displayName,
                            versionName = target.versionName,
                            downloadedBytes = dl,
                            totalBytes = tot,
                            statusText = "Downloading ${target.displayName} ${target.versionName}…",
                        )
                    }
                    downloaded += target to file
                }

                val first = downloaded.first()
                val second = downloaded.getOrNull(1)
                val launchRes = launchInstaller(appCtx, first.second)

                val readyTarget = second ?: first
                val readyStatus = Status(
                    active = true,
                    stage = Stage.READY_TO_INSTALL,
                    packageName = readyTarget.first.packageName,
                    displayName = readyTarget.first.displayName,
                    versionName = readyTarget.first.versionName,
                    downloadedBytes = readyTarget.second.length(),
                    totalBytes = readyTarget.second.length(),
                    apkPath = readyTarget.second.absolutePath,
                    statusText = when {
                        launchRes == "needs_permission" ->
                            "Allow installs in ShallowFind settings, then tap Install"
                        second != null ->
                            "After ShallowFind updates, tap Install for ShallowFind ${second.first.versionName}"
                        else ->
                            "${readyTarget.first.displayName} ${readyTarget.first.versionName} ready to install"
                    },
                )
                persistStatus(appCtx, readyStatus)
                currentStatus = readyStatus
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val first = ordered.first()
                currentStatus = Status(
                    active = true,
                    stage = Stage.ERROR,
                    packageName = first.packageName,
                    displayName = first.displayName,
                    versionName = first.versionName,
                    statusText = t.message ?: "Update download failed.",
                )
            }
        }
        return JSONObject().put("ok", true).put("queued", ordered.size)
    }

    fun installReady(context: Context): JSONObject {
        val appCtx = context.applicationContext
        val st = getStatus(appCtx)
        val path = st.apkPath ?: return JSONObject().put("ok", false).put("error", "no_apk")
        val file = File(path)
        if (!file.exists()) {
            clearPersistedStatus(appCtx)
            currentStatus = st.copy(stage = Stage.ERROR, statusText = "Downloaded APK no longer exists.")
            return JSONObject().put("ok", false).put("error", "missing_file")
        }
        val res = launchInstaller(appCtx, file)
        return when (res) {
            "needs_permission" -> {
                currentStatus = st.copy(statusText = "Allow installs in ShallowFind settings, then tap Install")
                JSONObject().put("ok", true).put("result", res)
            }
            "launched" -> JSONObject().put("ok", true).put("result", res)
            else -> {
                currentStatus = st.copy(stage = Stage.ERROR, statusText = "Could not open package installer.")
                JSONObject().put("ok", false).put("result", res)
            }
        }
    }

    fun dismiss(context: Context? = null) {
        downloadJob?.cancel()
        downloadJob = null
        currentStatus = Status()
        context?.let { clearPersistedStatus(it.applicationContext) }
    }

    internal fun orderTargets(targets: List<UpdateTarget>, selfPackage: String): List<UpdateTarget> =
        targets.sortedBy { if (it.packageName == selfPackage) 0 else 1 }

    internal fun parseTargets(raw: String): List<UpdateTarget> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val list = ArrayList<UpdateTarget>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pkg = obj.optString("packageName", "").trim()
            val url = obj.optString("downloadUrl", "").trim()
            if (pkg.isEmpty() || url.isEmpty()) continue
            list.add(
                UpdateTarget(
                    packageName = pkg,
                    displayName = obj.optString("displayName", pkg).trim().ifEmpty { pkg },
                    versionName = obj.optString("versionName", "").trim(),
                    downloadUrl = url,
                    fileSize = obj.optLong("fileSize", 0L).coerceAtLeast(0L),
                    sha256 = obj.optString("sha256", "").trim().takeIf { it.isNotEmpty() },
                ),
            )
        }
        return list
    }

    private fun persistStatus(context: Context, status: Status) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_READY_STATUS, status.toJson().toString())
            .apply()
    }

    private fun loadPersistedStatus(context: Context): Status? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_READY_STATUS, null)
            ?: return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val stage = runCatching { Stage.valueOf(obj.optString("stage")) }.getOrNull() ?: return null
        if (stage != Stage.READY_TO_INSTALL) return null
        val apkPath = obj.optString("apkPath", "").trim().takeIf { it.isNotEmpty() } ?: return null
        if (!File(apkPath).exists()) {
            clearPersistedStatus(context)
            return null
        }
        return Status(
            active = obj.optBoolean("active", true),
            stage = stage,
            packageName = obj.optString("packageName", ""),
            displayName = obj.optString("displayName", ""),
            versionName = obj.optString("versionName", ""),
            downloadedBytes = obj.optLong("downloadedBytes", 0L),
            totalBytes = obj.optLong("totalBytes", 0L),
            apkPath = apkPath,
            statusText = obj.optString("statusText", "").takeIf { it.isNotEmpty() },
        )
    }

    private fun clearPersistedStatus(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_READY_STATUS)
            .apply()
    }

    private fun downloadApk(
        context: Context,
        target: UpdateTarget,
        onProgress: (Long, Long) -> Unit,
    ): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVer = target.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "latest" }
        val destFile = File(dir, "${target.packageName}-$safeVer.apk")
        val partFile = File(dir, "${target.packageName}-$safeVer.apk.part")

        var currentUrl = target.downloadUrl
        var conn: HttpURLConnection? = null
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
            val activeConn = conn ?: error("Too many redirects while downloading update")
            val status = activeConn.responseCode
            if (status !in 200..299) {
                error("Download failed (HTTP $status)")
            }
            val headerLen = activeConn.getHeaderFieldLong("Content-Length", -1L).coerceAtLeast(0L)
            val totalBytes = if (headerLen > 0L) headerLen else target.fileSize

            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReported = 0L
            onProgress(0L, totalBytes)

            activeConn.inputStream.use { input ->
                FileOutputStream(partFile, false).use { output ->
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
            val expectedSha = target.sha256?.lowercase()
            if (expectedSha != null && actualSha != expectedSha) {
                partFile.delete()
                error("Downloaded update failed integrity check.")
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            return destFile
        } finally {
            conn?.disconnect()
            if (partFile.exists() && !destFile.exists()) {
                partFile.delete()
            }
        }
    }

    private fun launchInstaller(context: Context, apkFile: File): String {
        if (!apkFile.exists()) return "failed"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return if (runCatching { context.startActivity(permIntent) }.isSuccess) {
                "needs_permission"
            } else {
                "failed"
            }
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        }.getOrNull() ?: return "failed"

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(installIntent) }.isSuccess) "launched" else "failed"
    }
}
