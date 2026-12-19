package com.yilai.stuff.core.sideload

import android.content.Context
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
    val slot: Int,
    val versionCode: Int = 0,
    val developerId: String = "",
    val verifiedDeveloper: Boolean = false
)

object StuffSideloadStore {
    private const val RECORD_FILE = ".stuff_record.json"
    private const val MAX_ZIP_BYTES = 24L * 1024L * 1024L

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
                slot = rec.optInt("slot", 0).coerceIn(0, 3),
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
        val inspected = inspectBundle(zipBytes)
            ?: return Result.failure(IllegalArgumentException("Missing or invalid manifest.json"))
        val (manifest, sha) = inspected
        if (manifest.kind != StuffSideloadManifest.KIND_WEB) {
            return Result.failure(IllegalArgumentException("Expected a web .stuffapp bundle"))
        }
        val targetDir = File(sideloadRoot(context), manifest.id)
        val existingSlot = runCatching {
            val prevRec = File(targetDir, RECORD_FILE)
            if (prevRec.exists()) JSONObject(prevRec.readText()).optInt("slot", -1).takeIf { it in 0..3 } else null
        }.getOrNull()
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalPath
        var totalExtracted = 0L
        runCatching {
            ZipInputStream(zipBytes.inputStream()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val outFile = File(targetDir, entry.name)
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
            targetDir.deleteRecursively()
            return Result.failure(err)
        }
        val entryFile = File(targetDir, manifest.entry)
        if (!entryFile.exists()) {
            targetDir.deleteRecursively()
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
        val slot = existingSlot ?: (listInstalled(context).size % 4)
        val record = SideloadedAppRecord(
            manifest = manifest,
            sha256 = sha,
            signatureVerified = sigOk,
            rootDir = targetDir,
            installedAtMs = System.currentTimeMillis(),
            slot = slot,
            versionCode = versionCode,
            developerId = developerId,
            verifiedDeveloper = verifiedDeveloper
        )
        writeRecord(targetDir, record)
        return Result.success(record)
    }

    fun wrapInstalledApk(
        context: Context,
        packageName: String,
        label: String
    ): Result<SideloadedAppRecord> {
        if (!isAllowedForActiveProfile(context)) {
            return Result.failure(IllegalStateException("Guest profile cannot wrap sideloaded apps"))
        }
        val cert = StuffSideloadVerifier.installedApkCertSha256(context, packageName)
            ?: return Result.failure(IllegalArgumentException("Could not read signing certificate for $packageName"))
        val safeId = "apk." + packageName.lowercase().replace(Regex("[^a-z0-9._-]"), "_").take(34)
        val manifest = StuffSideloadManifest(
            id = safeId,
            name = label.ifBlank { packageName },
            version = "1.0",
            kind = StuffSideloadManifest.KIND_APK,
            entry = "",
            packageName = packageName,
            certSha256 = cert
        )
        val targetDir = File(sideloadRoot(context), manifest.id)
        if (!targetDir.exists()) targetDir.mkdirs()
        File(targetDir, "manifest.json").writeText(manifest.toJson().toString())
        val record = SideloadedAppRecord(
            manifest = manifest,
            sha256 = cert,
            signatureVerified = true,
            rootDir = targetDir,
            installedAtMs = System.currentTimeMillis(),
            slot = 0
        )
        writeRecord(targetDir, record)
        return Result.success(record)
    }

    fun uninstall(context: Context, appId: String): Boolean {
        val dir = File(sideloadRoot(context), appId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    fun toMiniAppSpecs(context: Context, defaultIconRes: Int): List<MiniAppSpec> {
        return listInstalled(context).map { rec ->
            val m = rec.manifest
            val slotClass = "com.yilai.stuff.SideloadHostActivity${rec.slot}"
            MiniAppSpec(
                id = m.id,
                name = m.name,
                defaultFolder = "Sideloaded",
                mainActivityClass = slotClass,
                isolatedActivityClass = slotClass,
                iconRes = defaultIconRes,
                defaultIsolated = true,
                role = MiniAppRole.SIDELOADED,
                sideloadKind = m.kind,
                sideloadPackage = m.packageName.ifBlank { null },
                sideloadCertSha256 = m.certSha256.ifBlank { null },
                sideloadRootDir = rec.rootDir.absolutePath,
                sideloadEntry = m.entry,
                sideloadSlot = rec.slot,
                sideloadCapabilities = m.capabilities
            )
        }
    }

    private fun writeRecord(dir: File, record: SideloadedAppRecord) {
        val obj = JSONObject().apply {
            put("sha256", record.sha256)
            put("signatureVerified", record.signatureVerified)
            put("installedAtMs", record.installedAtMs)
            put("slot", record.slot)
            put("versionCode", record.versionCode)
            put("developerId", record.developerId)
            put("verifiedDeveloper", record.verifiedDeveloper)
        }
        File(dir, RECORD_FILE).writeText(obj.toString())
    }
}
