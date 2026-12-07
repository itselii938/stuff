package com.yilai.ai.data.local

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.google.ai.edge.litertlm.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

enum class ModelInstallStatus {
    NOT_INSTALLED,
    PARTIAL,
    INSTALLED,
}

data class LocalModelEntry(
    val spec: LocalModelSpec,
    val status: ModelInstallStatus,
    val downloadedBytes: Long,
    val modelFile: File,
    val partFile: File,
    val ramFit: RamFit,
)

@Serializable
data class DownloadSidecarMeta(
    val modelId: String,
    val etag: String? = null,
    val totalBytes: Long = 0L,
    val expectedSha256: String? = null,
    val resolvedFromUrl: String = "",
)

/**
 * Manages on-device LLM model files under `filesDir/models/` (excluded from backup),
 * custom/imported model metadata, disk-space checks, HF repo listing, and a crash sentinel
 * that detects native OOM/SIGKILL crashes during model initialization.
 */
class ModelStoreRepository(context: Context) {
    private val appContext = context.applicationContext
    val modelsDir: File = File(appContext.filesDir, "models").apply { mkdirs() }
    private val catalogFile = File(appContext.filesDir, "local_models_catalog.json")
    private val crashPrefs = appContext.getSharedPreferences(CRASH_PREF_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val _catalogModels = MutableStateFlow<List<LocalModelSpec>>(loadCatalogLocked())
    val catalogModels: StateFlow<List<LocalModelSpec>> = _catalogModels.asStateFlow()

    private val _revisionTick = MutableStateFlow(0L)
    val revisionTick: StateFlow<Long> = _revisionTick.asStateFlow()

    fun notifyFilesChanged() {
        _revisionTick.value = _revisionTick.value + 1L
    }

    fun getDeviceRamProfile(): DeviceRamProfile {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        return RamFitEstimator.profileFrom(mi.totalMem, mi.availMem)
    }

    fun getUsableFreeBytes(): Long = runCatching {
        StatFs(modelsDir.absolutePath).availableBytes
    }.getOrElse { modelsDir.usableSpace }

    fun getSpecById(modelId: String?): LocalModelSpec? {
        if (modelId.isNullOrBlank()) return null
        return _catalogModels.value.firstOrNull { it.id == modelId }
    }

    fun modelFileFor(spec: LocalModelSpec): File = File(modelsDir, spec.safeDiskFileName())

    fun partFileFor(spec: LocalModelSpec): File = File(modelsDir, "${spec.safeDiskFileName()}.part")

    fun sidecarFileFor(spec: LocalModelSpec): File = File(modelsDir, "${spec.safeDiskFileName()}.meta.json")

    fun buildEntries(): List<LocalModelEntry> {
        val profile = getDeviceRamProfile()
        return _catalogModels.value.map { spec ->
            val file = modelFileFor(spec)
            val part = partFileFor(spec)
            val status = when {
                file.isFile && file.length() > 1024L -> ModelInstallStatus.INSTALLED
                part.isFile && part.length() > 0L -> ModelInstallStatus.PARTIAL
                else -> ModelInstallStatus.NOT_INSTALLED
            }
            val downloaded = when (status) {
                ModelInstallStatus.INSTALLED -> file.length()
                ModelInstallStatus.PARTIAL -> part.length()
                ModelInstallStatus.NOT_INSTALLED -> 0L
            }
            LocalModelEntry(
                spec = spec,
                status = status,
                downloadedBytes = downloaded,
                modelFile = file,
                partFile = part,
                ramFit = RamFitEstimator.assessFit(spec, profile),
            )
        }
    }

    fun firstInstalledModel(): LocalModelSpec? =
        buildEntries().firstOrNull { it.status == ModelInstallStatus.INSTALLED }?.spec

    @Synchronized
    fun upsertSpec(spec: LocalModelSpec) {
        val current = _catalogModels.value.toMutableList()
        val idx = current.indexOfFirst { it.id == spec.id }
        if (idx >= 0) {
            current[idx] = spec
        } else {
            current.add(spec)
        }
        persistCatalogLocked(current)
        _catalogModels.value = current
        notifyFilesChanged()
    }

    @Synchronized
    fun upsertOrMatchSpec(spec: LocalModelSpec): LocalModelSpec {
        val current = _catalogModels.value.toMutableList()
        val existingIdx = current.indexOfFirst { existing ->
            existing.id == spec.id ||
                (!existing.directUrl.isNullOrBlank() && existing.directUrl == spec.directUrl) ||
                (!existing.isLocalImport && !spec.isLocalImport &&
                    existing.repoId.equals(spec.repoId, ignoreCase = true) &&
                    existing.fileName == spec.fileName)
        }
        if (existingIdx >= 0) {
            return current[existingIdx]
        }
        current.add(spec)
        persistCatalogLocked(current)
        _catalogModels.value = current
        notifyFilesChanged()
        return spec
    }

    @Synchronized
    fun addDiscoveredSpecs(specs: List<LocalModelSpec>) {
        if (specs.isEmpty()) return
        val current = _catalogModels.value.toMutableList()
        for (spec in specs) {
            val idx = current.indexOfFirst {
                it.id == spec.id ||
                    (it.repoId.equals(spec.repoId, ignoreCase = true) && it.fileName == spec.fileName)
            }
            if (idx >= 0) {
                // Keep starter flag & local filename if updating preset metadata from HF.
                val existing = current[idx]
                current[idx] = existing.copy(
                    expectedBytes = spec.expectedBytes.takeIf { it > 0L } ?: existing.expectedBytes,
                    sha256 = spec.sha256 ?: existing.sha256,
                )
            } else {
                current.add(spec)
            }
        }
        persistCatalogLocked(current)
        _catalogModels.value = current
        notifyFilesChanged()
    }

    suspend fun deleteModelFiles(
        modelId: String,
        unloadIfActive: suspend (String) -> Unit,
    ): Boolean {
        val spec = getSpecById(modelId) ?: return false
        unloadIfActive(modelId)

        withContext(Dispatchers.IO) {
            modelFileFor(spec).delete()
            partFileFor(spec).delete()
            sidecarFileFor(spec).delete()
        }

        if (!spec.isStarterPreset) {
            synchronized(this) {
                val updated = _catalogModels.value.filterNot { it.id == modelId }
                persistCatalogLocked(updated)
                _catalogModels.value = updated
            }
        }
        notifyFilesChanged()
        return true
    }

    fun deletePartialDownload(modelId: String) {
        val spec = getSpecById(modelId) ?: return
        partFileFor(spec).delete()
        sidecarFileFor(spec).delete()
        notifyFilesChanged()
    }

    fun readSidecar(spec: LocalModelSpec): DownloadSidecarMeta? {
        val f = sidecarFileFor(spec)
        if (!f.isFile) return null
        return runCatching { json.decodeFromString<DownloadSidecarMeta>(f.readText()) }.getOrNull()
    }

    fun writeSidecar(spec: LocalModelSpec, meta: DownloadSidecarMeta) {
        runCatching {
            sidecarFileFor(spec).writeText(json.encodeToString(DownloadSidecarMeta.serializer(), meta))
        }
    }

    fun clearCrashSentinelIfMatches(modelId: String) {
        if (getCrashedLoadModelId() == modelId) {
            crashPrefs.edit().remove(KEY_LOADING_MODEL_ID).commit()
        }
    }

    fun setCrashSentinelLoading(modelId: String) {
        crashPrefs.edit().putString(KEY_LOADING_MODEL_ID, modelId).commit()
    }

    fun clearCrashSentinel() {
        crashPrefs.edit().remove(KEY_LOADING_MODEL_ID).commit()
    }

    fun getCrashedLoadModelId(): String? =
        crashPrefs.getString(KEY_LOADING_MODEL_ID, null)?.takeIf { it.isNotBlank() }

    /**
     * Fetches `.litertlm` / `.task` files inside a Hugging Face model repository via HF Hub Tree API.
     */
    suspend fun fetchHfRepoModels(
        rawRepoInput: String,
        revision: String = "main",
        hfBaseUrl: String,
        hfToken: String?,
    ): Result<List<LocalModelSpec>> = withContext(Dispatchers.IO) {
        val repoId = LocalModelCatalog.normalizeRepoId(rawRepoInput)
        if (!repoId.contains('/')) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a repo like org/model (e.g. litert-community/gemma-4-E2B-it-litert-lm)"),
            )
        }
        val cleanRev = revision.trim().ifBlank { "main" }
        val base = LocalModelCatalog.normalizeHfBaseUrl(hfBaseUrl)
        val url = "$base/api/models/$repoId/tree/${LocalModelSpec.encodePathSegment(cleanRev)}?recursive=true"
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (!hfToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer ${hfToken.trim()}")
                }
            }
            try {
                val code = conn.responseCode
                if (code == 401 || code == 403) {
                    throw IllegalStateException("Repo access requires a Hugging Face Read Token and license acceptance (HTTP $code).")
                }
                if (code !in 200..299) {
                    throw IllegalStateException("Hugging Face API returned HTTP $code for $repoId.")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val specs = HfRepoTreeParser.parseModelFiles(repoId, cleanRev, body)
                if (specs.isEmpty()) {
                    throw IllegalStateException("No Android .gguf, .litertlm, or .task files found in $repoId.")
                }
                specs
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Imports a user-selected `.litertlm` / `.task` file via SAF `OpenDocument` into private storage.
     */
    suspend fun importModelFromUri(
        uri: Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<LocalModelSpec> = withContext(Dispatchers.IO) {
        runCatching {
            val (rawName, sizeHint) = queryDisplayNameAndSize(uri)
            val safeDisplay = (rawName ?: "imported_model.litertlm").trim()
            val ext = when {
                safeDisplay.endsWith(".gguf", ignoreCase = true) -> ".gguf"
                safeDisplay.endsWith(".task", ignoreCase = true) -> ".task"
                else -> ".litertlm"
            }
            val id = "import_${UUID.randomUUID().toString().take(8)}"
            val targetName = "${id}_${safeDisplay.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._-]"), "_")}$ext"
            val tmpPart = File(modelsDir, "$targetName.part")
            val finalFile = File(modelsDir, targetName)

            val freeBytes = getUsableFreeBytes()
            if (sizeHint > 0L && !DownloadValidator.hasEnoughStorage(freeBytes, sizeHint, 0L)) {
                throw IllegalStateException(
                    "Not enough free storage to import ${DownloadValidator.formatBytes(sizeHint)} (need 512 MB spare).",
                )
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var totalCopied = 0L
            var headCaptured: ByteArray? = null

            try {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmpPart, false).use { output ->
                        val buf = ByteArray(1024 * 128)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (headCaptured == null) {
                                val sample = buf.copyOf(minOf(n, 256))
                                headCaptured = sample
                                if (DownloadValidator.looksLikeHtmlOrErrorPayload(sample)) {
                                    throw IllegalStateException("Selected file does not look like a binary model bundle.")
                                }
                                if (ext == ".gguf" && !DownloadValidator.isValidGgufHeader(sample)) {
                                    throw IllegalStateException("Selected .gguf file is missing a valid GGUF header.")
                                }
                            }
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            totalCopied += n
                            onProgress(totalCopied, sizeHint)
                        }
                        output.fd.sync()
                    }
                } ?: throw IllegalStateException("Could not open selected file.")

                if (totalCopied < 1024L) {
                    throw IllegalStateException("Selected file is too small ($totalCopied bytes).")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!tmpPart.renameTo(finalFile)) {
                    throw IllegalStateException("Failed to finalize imported model file.")
                }
            } catch (t: Throwable) {
                tmpPart.delete()
                throw t
            }

            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val probe = probeModelCapabilities(finalFile)
            val sizeMb = totalCopied / (1024L * 1024L)
            val spec = LocalModelSpec(
                id = id,
                displayName = safeDisplay.substringBeforeLast('.').take(48),
                repoId = "local-import",
                fileName = safeDisplay,
                expectedBytes = totalCopied,
                sha256 = shaHex,
                minTotalRamMb = if (sizeMb > 1800L) 3500L else 2200L,
                estimatedRuntimeRamMb = (sizeMb * 7L / 10L).coerceAtLeast(700L),
                supportsThinking = probe?.supportsThinking ?: true,
                supportsVision = probe?.supportsVision ?: false,
                supportsAudio = probe?.supportsAudio ?: false,
                defaultContextTokens = minOf(2048, probe?.maxContextTokens ?: 2048),
                maxContextTokens = (probe?.maxContextTokens ?: 4096)
                    .coerceAtMost(if (ext == ".gguf") 4096 else 8192),
                description = "Imported from device storage (${DownloadValidator.formatBytes(totalCopied)})",
                isStarterPreset = false,
                isLocalImport = true,
                localFileName = targetName,
            )
            upsertSpec(spec)
            spec
        }
    }

    data class ProbedModelInfo(
        val supportsVision: Boolean,
        val supportsAudio: Boolean,
        val supportsThinking: Boolean,
        val maxContextTokens: Int,
    )

    fun probeModelCapabilities(file: File): ProbedModelInfo? {
        if (!file.isFile) return null
        if (file.name.endsWith(".gguf", ignoreCase = true)) {
            return runCatching {
                val info = LlamaBridge.probeModel(appContext, file.absolutePath)
                if (!info.ok) return@runCatching null
                ProbedModelInfo(
                    supportsVision = false,
                    supportsAudio = false,
                    supportsThinking = info.supportsThinking,
                    maxContextTokens = info.nCtxTrain.takeIf { it > 0 }?.coerceAtMost(4096) ?: 4096,
                )
            }.getOrNull()
        }
        return runCatching {
            ModelInfo.from(file.absolutePath).use { info ->
                val modalities = info.inputModalities()
                val llmInfo = info as? ModelInfo.Llm
                ProbedModelInfo(
                    supportsVision = modalities.vision,
                    supportsAudio = modalities.audio,
                    supportsThinking = llmInfo?.supportsThinking() ?: false,
                    maxContextTokens = info.maxContextTokens().takeIf { it > 0 } ?: 4096,
                )
            }
        }.getOrNull()
    }

    fun refreshCapabilitiesFromDisk(modelId: String) {
        val spec = getSpecById(modelId) ?: return
        val file = modelFileFor(spec)
        val probe = probeModelCapabilities(file) ?: return
        val maxCap = if (spec.modelFormat() == LocalModelFormat.GGUF) 4096 else 16384
        val updated = spec.copy(
            supportsVision = probe.supportsVision,
            supportsAudio = probe.supportsAudio,
            supportsThinking = probe.supportsThinking || spec.supportsThinking,
            maxContextTokens = probe.maxContextTokens.coerceIn(1024, maxCap),
            expectedBytes = file.length(),
        )
        if (updated != spec) {
            upsertSpec(updated)
        }
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = -1L
        runCatching {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun loadCatalogLocked(): List<LocalModelSpec> {
        val saved = runCatching {
            if (catalogFile.isFile) {
                json.decodeFromString<List<LocalModelSpec>>(catalogFile.readText())
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())

        val merged = mutableListOf<LocalModelSpec>()
        val savedById = saved.associateBy { it.id }
        for (preset in LocalModelCatalog.STARTER_MODELS) {
            val existing = savedById[preset.id]
            merged.add(existing ?: preset)
        }
        val starterIds = LocalModelCatalog.STARTER_MODELS.map { it.id }.toSet()
        for (custom in saved) {
            if (custom.id !in starterIds) {
                merged.add(custom)
            }
        }
        return merged
    }

    private fun persistCatalogLocked(specs: List<LocalModelSpec>) {
        runCatching {
            val tmp = File(appContext.filesDir, "local_models_catalog.json.tmp")
            tmp.writeText(json.encodeToString(specs))
            tmp.renameTo(catalogFile)
        }
    }

    companion object {
        private const val CRASH_PREF_NAME = "local_model_crash_sentinel"
        private const val KEY_LOADING_MODEL_ID = "loading_model_id"
    }
}
