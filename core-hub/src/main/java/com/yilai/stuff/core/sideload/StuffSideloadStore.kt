package com.yilai.stuff.core.sideload

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.yilai.stuff.core.MiniAppRole
import com.yilai.stuff.core.MiniAppSpec
import com.yilai.stuff.core.profiles.StuffProfileRegistry
import com.yilai.stuff.core.profiles.StuffStorage
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class SideloadedAppRecord(
    val manifest: StuffSideloadManifest,
    val sha256: String,
    val signatureVerified: Boolean,
    val rootDir: File,
    val installedAtMs: Long,
    val versionCode: Int = 0,
    val developerId: String = "",
    val verifiedDeveloper: Boolean = false
)

object StuffSideloadStore {
    private const val RECORD_FILE = ".stuff_record.json"
    const val MAX_ZIP_BYTES = 24L * 1024L * 1024L
    private const val MAX_APK_BYTES = 256L * 1024L * 1024L

    /** The APK a wrapped or imported app runs from, kept inside the app's own Stuff-storage dir. */
    const val APK_COPY_NAME = "base.apk"

    fun isAllowedForActiveProfile(context: Context): Boolean {
        val active = StuffProfileRegistry.activeProfile(context)
        return active?.isGuest != true
    }

    fun sideloadRoot(context: Context): File {
        val base = File(StuffStorage.activeProfileRoot(context), "sideloaded")
        if (!base.exists()) base.mkdirs()
        return base
    }

    fun listInstalled(context: Context): List<SideloadedAppRecord> {
        if (!isAllowedForActiveProfile(context)) return emptyList()
        val root = sideloadRoot(context)
        val dirs = root.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val recFile = File(dir, RECORD_FILE)
            val manFile = File(dir, "manifest.json")
            if (!recFile.exists() || !manFile.exists()) return@mapNotNull null
            val manifest = StuffSideloadManifest.parse(manFile.readText()) ?: return@mapNotNull null
            val rec = runCatching { JSONObject(recFile.readText()) }.getOrNull() ?: return@mapNotNull null
            SideloadedAppRecord(
                manifest = manifest,
                sha256 = rec.optString("sha256"),
                signatureVerified = rec.optBoolean("signatureVerified", false),
                rootDir = dir,
                installedAtMs = rec.optLong("installedAtMs", 0L),
                versionCode = rec.optInt("versionCode", 0),
                developerId = rec.optString("developerId", ""),
                verifiedDeveloper = rec.optBoolean("verifiedDeveloper", false)
            )
        }.sortedBy { it.manifest.name.lowercase() }
    }

    fun inspectBundle(zipBytes: ByteArray): Pair<StuffSideloadManifest, String>? {
        val sha = StuffSideloadVerifier.sha256Hex(zipBytes)
        var manifestRaw: String? = null
        ZipInputStream(zipBytes.inputStream()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name.trimStart('/')
                if (!entry.isDirectory && name == "manifest.json") {
                    manifestRaw = zis.readBytes().toString(Charsets.UTF_8)
                    break
                }
            }
        }
        val manifest = manifestRaw?.let { StuffSideloadManifest.parse(it) } ?: return null
        return manifest to sha
    }

    fun installWebBundle(
        context: Context,
        input: InputStream,
        versionCode: Int = 0,
        developerId: String = "",
        verifiedDeveloper: Boolean = false
    ): Result<SideloadedAppRecord> =
        installWebBundleBytes(context, input.readBytes(), versionCode, developerId, verifiedDeveloper)

    fun installWebBundleBytes(
        context: Context,
        zipBytes: ByteArray,
        versionCode: Int = 0,
        developerId: String = "",
        verifiedDeveloper: Boolean = false
    ): Result<SideloadedAppRecord> {
        if (!isAllowedForActiveProfile(context)) {
            return Result.failure(IllegalStateException("Guest profile cannot install sideloaded apps"))
        }
        if (zipBytes.size > MAX_ZIP_BYTES) {
            return Result.failure(IllegalArgumentException("Bundle exceeds 24 MB limit"))
        }
        val inspected = runCatching { inspectBundle(zipBytes) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Missing or invalid manifest.json"))
        val (manifest, sha) = inspected
        if (manifest.kind != StuffSideloadManifest.KIND_WEB) {
            return Result.failure(IllegalArgumentException("Expected a web .stuffapp bundle"))
        }
        val root = sideloadRoot(context)
        val targetDir = File(root, manifest.id)
        val pid = runCatching { android.os.Process.myPid() }.getOrDefault(0)
        val stagingDir = File(root, ".${manifest.id}.staging.$pid")
        val backupDir = File(root, ".${manifest.id}.bak.$pid")
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        stagingDir.mkdirs()
        val canonicalRoot = stagingDir.canonicalPath
        var totalExtracted = 0L
        runCatching {
            ZipInputStream(zipBytes.inputStream()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val outFile = File(stagingDir, entry.name)
                    val canonicalDest = outFile.canonicalPath
                    if (!canonicalDest.startsWith(canonicalRoot + File.separator)) {
                        throw SecurityException("Blocked unsafe path in bundle: ${entry.name}")
                    }
                    outFile.parentFile?.mkdirs()
                    val data = zis.readBytes()
                    totalExtracted += data.size
                    if (totalExtracted > MAX_ZIP_BYTES * 2) {
                        throw IllegalArgumentException("Extracted bundle too large")
                    }
                    outFile.writeBytes(data)
                }
            }
        }.onFailure { err ->
            stagingDir.deleteRecursively()
            return Result.failure(err)
        }
        val entryFile = File(stagingDir, manifest.entry)
        if (!entryFile.exists()) {
            stagingDir.deleteRecursively()
            return Result.failure(IllegalArgumentException("Entry file '${manifest.entry}' not found"))
        }
        val sigOk = if (verifiedDeveloper) {
            true
        } else if (manifest.isSigned) {
            StuffSideloadVerifier.verifyEd25519(
                entryFile.readBytes(),
                manifest.signatureBase64,
                manifest.publicKeyBase64
            )
        } else false
        val record = SideloadedAppRecord(
            manifest = manifest,
            sha256 = sha,
            signatureVerified = sigOk,
            rootDir = targetDir,
            installedAtMs = System.currentTimeMillis(),
            versionCode = versionCode,
            developerId = developerId,
            verifiedDeveloper = verifiedDeveloper
        )
        writeRecord(stagingDir, record)
        // Swap staging into targetDir only after extraction and validation succeed.
        if (backupDir.exists()) backupDir.deleteRecursively()
        val hadExisting = targetDir.exists()
        if (hadExisting && !targetDir.renameTo(backupDir)) {
            stagingDir.deleteRecursively()
            return Result.failure(IllegalStateException("Could not prepare existing app directory for update"))
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (hadExisting) backupDir.renameTo(targetDir)
            stagingDir.deleteRecursively()
            return Result.failure(IllegalStateException("Could not move staged bundle into place"))
        }
        if (backupDir.exists()) backupDir.deleteRecursively()
        return Result.success(record)
    }

    /**
     * Wraps an already installed app. The APK itself is copied into Stuff's storage and from then
     * on that copy is what Stuff manages; the system install is only needed to be able to run it.
     */
    fun wrapInstalledApk(
        context: Context,
        packageName: String,
        label: String
    ): Result<SideloadedAppRecord> {
        if (!isAllowedForActiveProfile(context)) {
            return Result.failure(IllegalStateException("Guest profile cannot wrap sideloaded apps"))
        }
        val pm = context.packageManager
        val appInfo = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("$packageName is not installed"))
        val source = File(appInfo.sourceDir.orEmpty())
        if (!source.isFile) {
            return Result.failure(IllegalStateException("Could not read the APK of $packageName"))
        }
        val cert = StuffSideloadVerifier.installedApkCertSha256(context, packageName)
            ?: return Result.failure(IllegalArgumentException("Could not read signing certificate for $packageName"))
        return importApkCopy(context, source, packageName, label, cert)
    }

    /** Copies a loose `.apk` stream into Stuff's storage; metadata is read from the copy. */
    fun importApkStream(context: Context, input: InputStream): Result<SideloadedAppRecord> {
        if (!isAllowedForActiveProfile(context)) {
            return Result.failure(IllegalStateException("Guest profile cannot import APKs"))
        }
        val tmp = File(context.cacheDir, "stuff-import-${System.nanoTime()}.apk")
        return try {
            var total = 0L
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_APK_BYTES) {
                        return Result.failure(IllegalArgumentException("APK exceeds the 256 MB limit"))
                    }
                    out.write(buf, 0, n)
                }
            }
            importApkCopy(context, tmp, null, null, null)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tmp.delete() }
        }
    }

    private fun importApkCopy(
        context: Context,
        sourceApk: File,
        packageName: String?,
        label: String?,
        certSha256: String?
    ): Result<SideloadedAppRecord> {
        val archive = archiveInfo(context, sourceApk)
            ?: return Result.failure(IllegalArgumentException("Not a readable APK"))
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: archive.packageName
            ?: return Result.failure(IllegalArgumentException("APK has no package name"))
        val cert = certSha256 ?: archiveCertSha256(archive)
            ?: return Result.failure(IllegalArgumentException("Could not read signing certificate"))
        val displayName = label?.takeIf { it.isNotBlank() }
            ?: archive.applicationInfo?.nonLocalizedLabel?.toString()?.takeIf { it.isNotBlank() }
            ?: pkg
        val safeId = "apk." + pkg.lowercase().replace(Regex("[^a-z0-9._-]"), "_").take(34)
        val manifest = StuffSideloadManifest(
            id = safeId,
            name = displayName,
            version = archive.versionName?.takeIf { it.isNotBlank() } ?: "1.0",
            kind = StuffSideloadManifest.KIND_APK,
            entry = "",
            packageName = pkg,
            certSha256 = cert
        )
        val targetDir = File(sideloadRoot(context), manifest.id)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()
        val dest = File(targetDir, APK_COPY_NAME)
        val copied = runCatching {
            sourceApk.inputStream().use { input -> dest.outputStream().use { out -> input.copyTo(out) } }
        }
        if (copied.isFailure) {
            targetDir.deleteRecursively()
            return Result.failure(copied.exceptionOrNull() ?: IllegalStateException("Could not copy APK"))
        }
        val sha = runCatching { StuffSideloadVerifier.sha256Hex(dest) }.getOrDefault("")
        File(targetDir, "manifest.json").writeText(manifest.toJson().toString())
        val record = SideloadedAppRecord(
            manifest = manifest,
            sha256 = sha,
            signatureVerified = true,
            rootDir = targetDir,
            installedAtMs = System.currentTimeMillis()
        )
        writeRecord(targetDir, record)
        return Result.success(record)
    }

    /** Stuff's own APK copy for a wrapped or imported app, or null if there is none. */
    fun apkCopyFor(record: SideloadedAppRecord): File? =
        File(record.rootDir, APK_COPY_NAME).takeIf { it.isFile }

    fun recordById(context: Context, appId: String): SideloadedAppRecord? =
        runCatching { listInstalled(context).firstOrNull { it.manifest.id == appId } }.getOrNull()

    internal fun isSafeUninstallTarget(root: File, appId: String): Boolean {
        if (!StuffSideloadManifest.isValidId(appId)) return false
        val rootPath = runCatching { root.canonicalPath }.getOrNull() ?: return false
        val targetPath = runCatching { File(root, appId).canonicalPath }.getOrNull() ?: return false
        return targetPath.startsWith(rootPath + File.separator)
    }

    fun uninstall(context: Context, appId: String): Boolean {
        val root = sideloadRoot(context)
        if (!isSafeUninstallTarget(root, appId)) return false
        val dir = File(root, appId)
        val record = if (dir.exists()) recordById(context, appId) else null
        val deleted = if (dir.exists()) dir.deleteRecursively() else false
        if (deleted && record?.manifest?.kind == StuffSideloadManifest.KIND_APK) {
            val pkg = record.manifest.packageName
            if (pkg.isNotBlank()) offerSystemUninstall(context, pkg)
        }
        return deleted
    }

    /**
     * Wrapped APKs still have to be installed by Android to run. Removing one from Stuff also asks
     * the system to remove that install, so the two copies do not drift apart.
     */
    private fun offerSystemUninstall(context: Context, packageName: String) {
        if (StuffSideloadVerifier.installedApkCertSha256(context, packageName) == null) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun toMiniAppSpecs(context: Context, defaultIconRes: Int): List<MiniAppSpec> {
        return listInstalled(context).map { rec ->
            val m = rec.manifest
            MiniAppSpec(
                id = m.id,
                name = m.name,
                defaultFolder = "Sideloaded",
                mainActivityClass = StuffSideloadSlots.POOLED_CLASS,
                isolatedActivityClass = StuffSideloadSlots.POOLED_CLASS,
                iconRes = defaultIconRes,
                defaultIsolated = true,
                role = MiniAppRole.SIDELOADED,
                sideloadKind = m.kind,
                sideloadPackage = m.packageName.ifBlank { null },
                sideloadCertSha256 = m.certSha256.ifBlank { null },
                sideloadRootDir = rec.rootDir.absolutePath,
                sideloadEntry = m.entry,
                sideloadCapabilities = m.capabilities
            )
        }
    }

    private fun archiveInfo(context: Context, apk: File): PackageInfo? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }.getOrNull()

    private fun archiveCertSha256(info: PackageInfo): String? =
        runCatching {
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.let { StuffSideloadVerifier.sha256Hex(it.toByteArray()) }
        }.getOrNull()

    private fun writeRecord(dir: File, record: SideloadedAppRecord) {
        val obj = JSONObject().apply {
            put("sha256", record.sha256)
            put("signatureVerified", record.signatureVerified)
            put("installedAtMs", record.installedAtMs)
            put("versionCode", record.versionCode)
            put("developerId", record.developerId)
            put("verifiedDeveloper", record.verifiedDeveloper)
        }
        File(dir, RECORD_FILE).writeText(obj.toString())
    }
}
