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
    val fileSize: Long = 0L,
    val source: String = "",
    val relayUrl: String = "",
    val apkSha256: String = "",
    val deltaUrl: String = "",
    val deltaFromVersionCode: Int = 0,
    val deltaSha256: String = "",
    val deltaSize: Long = 0L
) {
    internal fun fingerprint(): String =
        "$versionCode:${sha256.ifBlank { "size-$fileSize" }}"
}

object StuffOtaUpdater {
    const val DEFAULT_PROXY_BASE = "https://ota-wogongzuo.cloud.run"
    const val PRIMARY_CATALOGUE_BASE = "https://files.wogongzuo.dev"

    private const val SOURCE_OBJECT_STORE = "Cloudflare"
    private const val SOURCE_PROXY = "Mac proxy"

    /** Refuse anything larger than this, mostly as a zip-bomb guard. */
    private const val MAX_APK_BYTES = 400L * 1024 * 1024

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.MINUTES)
        .build()

    private val checkClient = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private data class CatalogueSource(val label: String, val url: String, val base: String)

    /**
     * Tries the object store first, then the Cloud Run proxy. The proxy answers
     * from its mirrored catalogue when the Mac is asleep, so a dead home machine
     * or a filtered network never blocks an update check outright.
     */
    suspend fun checkForUpdate(context: Context): Result<StuffOtaRelease?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!context.packageName.endsWith(".beta")) return@runCatching null
            val pkg = context.packageName
            val proxyBase = normaliseBaseUrl(StuffHubPrefs.refresh(context).otaBaseUrl, DEFAULT_PROXY_BASE)
            val currentCode = context.packageManager.getPackageInfo(pkg, 0).longVersionCode.toInt()

            val failures = mutableListOf<String>()
            var hit: Pair<JSONObject, CatalogueSource>? = null
            for (source in catalogueSources(pkg, proxyBase)) {
                try {
                    val doc = fetchCatalogue(source)
                    val remoteCode = doc.optInt("versionCode", 0)
                    val link = doc.optString("downloadUrl", doc.optString("apkUrl", ""))
                    if (remoteCode <= 0 || link.isBlank()) {
                        failures += "${source.label}: catalogue missing version data"
                        continue
                    }
                    hit = doc to source
                    break
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (t: Throwable) {
                    failures += "${source.label}: ${t.message ?: t.javaClass.simpleName}"
                }
            }

            val resolved = hit ?: error(
                "Could not reach an update source. ${failures.joinToString(" · ").ifBlank { "No sources configured" }}"
            )
            val (json, source) = resolved
            val remoteCode = json.optInt("versionCode", 0)
            if (remoteCode <= currentCode) return@runCatching null

            val link = json.optString("downloadUrl", json.optString("apkUrl", ""))
            val downloadUrl = resolveUrl(link, source.base)
                ?: error("Update catalogue has an unusable download link")
            StuffOtaRelease(
                versionName = json.optString("versionName", remoteCode.toString()),
                versionCode = remoteCode,
                apkUrl = downloadUrl,
                changelog = json.optString("changelog", ""),
                sha256 = json.optString("sha256", ""),
                fileSize = json.optLong("fileSize", 0L),
                source = source.label,
                relayUrl = "$proxyBase/apk/$pkg/latest?relay=1&source=appstore",
                apkSha256 = json.optString("apkSha256", ""),
                deltaUrl = json.optJSONObject("delta")?.let { d ->
                    resolveUrl(d.optString("url", ""), source.base)
                }.orEmpty(),
                deltaFromVersionCode = json.optJSONObject("delta")?.optInt("fromVersionCode", 0) ?: 0,
                deltaSha256 = json.optJSONObject("delta")?.optString("sha256", "").orEmpty(),
                deltaSize = json.optJSONObject("delta")?.optLong("size", 0L) ?: 0L
            )
        }
    }

    private fun catalogueSources(pkg: String, proxyBase: String): List<CatalogueSource> = buildList {
        // Cloudflare's edge caches latest.json aggressively, so without a busting query the
        // in-app updater can keep seeing the previous release for hours after a publish.
        val bust = System.currentTimeMillis()
        add(
            CatalogueSource(
                SOURCE_OBJECT_STORE,
                "$PRIMARY_CATALOGUE_BASE/catalog/$pkg/latest.json?t=$bust",
                PRIMARY_CATALOGUE_BASE
            )
        )
        add(CatalogueSource(SOURCE_PROXY, "$proxyBase/api/latest/$pkg?t=$bust", proxyBase))
    }.distinctBy { it.base }

    private fun fetchCatalogue(source: CatalogueSource): JSONObject {
        val request = Request.Builder()
            .url(source.url)
            .header("Accept", "application/json")
            .build()
        val text = checkClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("HTTP ${response.code}")
            body
        }
        if (text.isBlank()) error("empty response")
        return JSONObject(text)
    }

    internal fun normaliseBaseUrl(value: String?, fallback: String): String {
        val candidate = value?.trim().orEmpty()
        if (candidate.isEmpty()) return fallback
        val parsed = runCatching { java.net.URI(candidate) }.getOrNull() ?: return fallback
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return fallback
        if (parsed.host.isNullOrBlank()) return fallback
        return candidate.trimEnd('/')
    }

    internal fun resolveUrl(raw: String, base: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (!trimmed.startsWith("/")) return null
        return base.trimEnd('/') + trimmed
    }

    suspend fun downloadOnly(
        context: Context,
        release: StuffOtaRelease
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "stuff-${release.versionCode}.apk")
            val markerFile = File(updatesDir, "stuff-${release.versionCode}.ready")

            updatesDir.listFiles()?.forEach { old ->
                if (old.name != apkFile.name && old.name != markerFile.name) {
                    runCatching { old.delete() }
                }
            }
            val cached = markerFile.isFile &&
                markerFile.readText().trim() == release.fingerprint() &&
                apkFile.isFile && apkFile.length() > 0L
            if (!cached) {
                markerFile.delete()
                val viaDelta = tryDelta(context, release, updatesDir, apkFile, {}, { _, _ -> })
                if (!viaDelta) downloadArchive(release, updatesDir, apkFile, {}, { _, _ -> })
                markerFile.writeText(release.fingerprint())
            }
            apkFile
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
                // Ask for install permission before moving 60 MB, not after.
                if (!context.packageManager.canRequestPackageInstalls()) {
                    requestInstallPermission(context)
                    error("Grant install permission for ${appLabel(context)}, then tap Install again.")
                }

                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val apkFile = File(updatesDir, "stuff-${release.versionCode}.apk")
                val markerFile = File(updatesDir, "stuff-${release.versionCode}.ready")

                updatesDir.listFiles()?.forEach { old ->
                    if (old.name != apkFile.name && old.name != markerFile.name) {
                        runCatching { old.delete() }
                    }
                }

                val cached = markerFile.isFile &&
                    markerFile.readText().trim() == release.fingerprint() &&
                    apkFile.isFile && apkFile.length() > 0L
                if (!cached) {
                    markerFile.delete()
                    val viaDelta = tryDelta(context, release, updatesDir, apkFile, onProgress, onBytes)
                    if (!viaDelta) downloadArchive(release, updatesDir, apkFile, onProgress, onBytes)
                    markerFile.writeText(release.fingerprint())
                } else {
                    onProgress(1f)
                }

                onPreparing()
                val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(installIntent)
            }
        }

    private fun requestInstallPermission(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun appLabel(context: Context): CharSequence =
        runCatching { context.applicationInfo.loadLabel(context.packageManager) }.getOrDefault("Stuff")

    /**
     * Try the delta path first. Returns true when it produced a verified APK, false whenever the
     * patch is missing or anything does not line up, in which case the caller falls back to the
     * full archive.
     */
    internal fun tryDelta(
        context: Context,
        release: StuffOtaRelease,
        updatesDir: File,
        apkFile: File,
        onProgress: (Float) -> Unit,
        onBytes: (Long, Long) -> Unit
    ): Boolean {
        if (release.deltaUrl.isBlank() || release.deltaFromVersionCode <= 0) return false
        val currentCode = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
        }.getOrNull() ?: return false
        if (currentCode != release.deltaFromVersionCode) return false
        val installed = File(context.applicationInfo.publicSourceDir)
        if (!installed.isFile || installed.length() <= 0L) return false

        val patchFile = File(updatesDir, "stuff-${release.versionCode}.patch")
        val builtFile = File(updatesDir, "stuff-${release.versionCode}.delta.apk")
        return try {
            patchFile.delete()
            builtFile.delete()
            downloadFile(release.deltaUrl, patchFile, release, onProgress, onBytes)
            if (release.deltaSha256.isNotBlank()) {
                val actual = sha256Hex(patchFile)
                if (!actual.equals(release.deltaSha256, ignoreCase = true)) error("Delta checksum mismatch")
            }
            StuffDelta.apply(installed, patchFile, builtFile)
            if (release.apkSha256.isNotBlank()) {
                val actual = sha256Hex(builtFile)
                if (!actual.equals(release.apkSha256, ignoreCase = true)) error("Patched APK checksum mismatch")
            }
            if (!isApkArchive(builtFile)) error("Patched file is not an APK")
            if (apkFile.exists()) apkFile.delete()
            if (!builtFile.renameTo(apkFile)) error("Could not place the patched APK")
            patchFile.delete()
            true
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            patchFile.delete()
            builtFile.delete()
            onBytes(0L, release.fileSize)
            onProgress(0f)
            false
        }
    }

    internal fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun downloadArchive(
        release: StuffOtaRelease,
        updatesDir: File,
        apkFile: File,
        onProgress: (Float) -> Unit,
        onBytes: (Long, Long) -> Unit
    ) {
        val rawFile = File(updatesDir, "stuff-${release.versionCode}.download")
        if (release.fileSize > 0L) {
            val needed = release.fileSize * 2 + 32L * 1024 * 1024
            if (updatesDir.usableSpace < needed) {
                error("Not enough free space for the update (${formatMegabytes(needed)} needed)")
            }
        }

        val attempts = buildList {
            if (release.source == SOURCE_PROXY) release.relayUrl.takeIf { it.isNotBlank() }?.let(::add)
            add(release.apkUrl)
            release.relayUrl.takeIf { it.isNotBlank() }?.let(::add)
        }.distinct()

        var last: Throwable? = null
        for (url in attempts) {
            try {
                rawFile.delete()
                onProgress(0f)
                downloadFile(url, rawFile, release, onProgress, onBytes)
                verifyChecksum(rawFile, release)
                onProgress(1f)
                prepareApk(rawFile, apkFile)
                rawFile.delete()
                return
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (t: Throwable) {
                last = t
                onBytes(0L, release.fileSize)
                onProgress(0f)
            }
        }
        rawFile.delete()
        throw last ?: IllegalStateException("Download failed")
    }

    private fun downloadFile(
        url: String,
        target: File,
        release: StuffOtaRelease,
        onProgress: (Float) -> Unit,
        onBytes: (Long, Long) -> Unit
    ) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("Accept-Encoding", "identity")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
            val body = response.body ?: error("Download returned no body")
            val headerTotal = body.contentLength()
            var total = if (headerTotal > 0L) headerTotal else release.fileSize
            onBytes(0L, total)
            if (total <= 0L) onProgress(-1f)

            var written = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        written += read
                        if (written > MAX_APK_BYTES) error("Download exceeded the size limit")
                        output.write(buffer, 0, read)
                        if (headerTotal <= 0L && total > 0L && written > total) {
                            total = -1L
                            onProgress(-1f)
                        }
                        onBytes(written, total)
                        if (total > 0L) {
                            onProgress((written.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }

            if (written == 0L) error("Download was empty")
            if (headerTotal > 0L && written != headerTotal) {
                error("Download stopped early at ${formatMegabytes(written)} of ${formatMegabytes(headerTotal)}")
            }
            if (release.sha256.isBlank() && release.fileSize > 0L && written != release.fileSize) {
                error("Download size mismatch: ${formatMegabytes(written)} of ${formatMegabytes(release.fileSize)}")
            }
        }
    }

    private fun verifyChecksum(file: File, release: StuffOtaRelease) {
        if (release.sha256.isBlank()) return
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        check(actual.equals(release.sha256, ignoreCase = true)) { "Downloaded APK checksum mismatch" }
    }

    /**
     * The download is either an APK already or a zip holding one. Decide from
     * the archive contents rather than a header, then check the result really
     * looks like an APK so an HTML captive portal page cannot reach the
     * installer.
     */
    internal fun prepareApk(archive: File, apkFile: File): File {
        if (!isZipArchive(archive)) error("Download was not an APK")
        if (isApkArchive(archive)) {
            if (apkFile.exists()) apkFile.delete()
            check(archive.renameTo(apkFile)) { "Failed to prepare downloaded APK" }
        } else {
            val extracted = extractApkFromZip(archive, apkFile)
                ?: error("No APK found inside the downloaded archive")
            if (extracted != apkFile) {
                if (apkFile.exists()) apkFile.delete()
                check(extracted.renameTo(apkFile)) { "Failed to prepare downloaded APK" }
            }
        }
        check(isApkArchive(apkFile)) { "Downloaded file is not an installable APK" }
        return apkFile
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

    /** A real APK always carries AndroidManifest.xml at the archive root. */
    internal fun isApkArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            java.util.zip.ZipFile(file).use { zip ->
                zip.entries().asSequence().any { !it.isDirectory && it.name == "AndroidManifest.xml" }
            }
        }.getOrDefault(false)
    }

    internal fun extractApkFromZip(zipFile: File, destApkFile: File): File? {
        destApkFile.parentFile?.mkdirs()
        if (destApkFile.exists()) destApkFile.delete()
        var extracted: File? = null
        java.util.zip.ZipFile(zipFile).use { zip ->
            val entry = zip.entries().asSequence().firstOrNull { entry ->
                !entry.isDirectory &&
                    !entry.name.contains("..") &&
                    !entry.name.startsWith("/") &&
                    entry.name.endsWith(".apk", ignoreCase = true)
            } ?: return null
            zip.getInputStream(entry).use { input ->
                destApkFile.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        written += read
                        if (written > MAX_APK_BYTES) error("APK inside the archive is too large")
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (destApkFile.length() > 0L) extracted = destApkFile
        }
        return extracted
    }

    private fun formatMegabytes(bytes: Long): String =
        "%.1f MB".format(bytes.toDouble() / (1024.0 * 1024.0))
}
