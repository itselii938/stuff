package com.yilai.ai.data.local

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

enum class LocalModelFormat(val label: String) {
    LITERT("LiteRT-LM"),
    GGUF("GGUF"),
}

enum class RamFit(val label: String) {
    RECOMMENDED("Recommended"),
    TIGHT("Tight RAM"),
    TOO_LARGE("Too large"),
}

enum class LocalBackendPref(val prefValue: String, val label: String) {
    AUTO("auto", "Auto (CPU ≤6 GB, GPU 8 GB+)"),
    CPU("cpu", "CPU (Safe / Low Peak RAM)"),
    GPU("gpu", "GPU (Faster, Fallback CPU)");

    companion object {
        fun fromPref(raw: String?): LocalBackendPref =
            entries.firstOrNull { it.prefValue.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
    }
}

enum class LocalToolsMode(val prefValue: String, val label: String) {
    OFF("off", "Off (Fastest)"),
    BASIC("basic", "Basic (Time, Battery, Web)"),
    ALL("all", "All Phone Tools");

    companion object {
        fun fromPref(raw: String?): LocalToolsMode =
            entries.firstOrNull { it.prefValue.equals(raw?.trim(), ignoreCase = true) } ?: BASIC
    }
}

data class DeviceRamProfile(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val recommendedContextTokens: Int,
    val recommendedBackend: LocalBackendPref,
)

@Serializable
data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val repoId: String,
    val fileName: String,
    val revision: String = "main",
    val expectedBytes: Long = 0L,
    val sha256: String? = null,
    val minTotalRamMb: Long = 3500L,
    val estimatedRuntimeRamMb: Long = 1800L,
    val supportsThinking: Boolean = true,
    val supportsVision: Boolean = false,
    val supportsAudio: Boolean = false,
    val defaultContextTokens: Int = 2048,
    val maxContextTokens: Int = 4096,
    val description: String = "",
    val isStarterPreset: Boolean = false,
    val isLocalImport: Boolean = false,
    val directUrl: String? = null,
    val localFileName: String? = null,
) {
    fun modelFormat(): LocalModelFormat {
        val candidate = (localFileName ?: fileName.ifBlank { directUrl?.substringBefore('?').orEmpty() })
        return if (candidate.endsWith(".gguf", ignoreCase = true) ||
            fileName.endsWith(".gguf", ignoreCase = true) ||
            directUrl.orEmpty().substringBefore('?').endsWith(".gguf", ignoreCase = true)
        ) {
            LocalModelFormat.GGUF
        } else {
            LocalModelFormat.LITERT
        }
    }

    fun safeDiskFileName(): String {
        val explicit = localFileName?.trim()?.substringAfterLast('/')?.substringAfterLast('\\')
        if (!explicit.isNullOrBlank()) {
            val cleaned = sanitizeSegment(explicit.removePrefix("."))
            if (cleaned.endsWith(".litertlm", ignoreCase = true) ||
                cleaned.endsWith(".task", ignoreCase = true) ||
                cleaned.endsWith(".gguf", ignoreCase = true)
            ) {
                return cleaned
            }
            return "$cleaned.litertlm"
        }
        val ext = when {
            fileName.endsWith(".gguf", ignoreCase = true) -> ".gguf"
            fileName.endsWith(".task", ignoreCase = true) -> ".task"
            else -> ".litertlm"
        }
        val base = sanitizeSegment(id.ifBlank { fileName.substringBeforeLast('.') }).ifBlank { "local_model" }
        return if (base.endsWith(ext, ignoreCase = true)) base else "$base$ext"
    }

    fun resolveDownloadUrl(hfBaseUrl: String): String? {
        val direct = directUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (direct != null) return direct
        if (isLocalImport || repoId.isBlank() || fileName.isBlank()) return null

        val base = LocalModelCatalog.normalizeHfBaseUrl(hfBaseUrl)
        val cleanRepo = repoId.trim().trim('/')
        val cleanRev = revision.trim().ifBlank { "main" }
        val encodedFile = fileName.trim().trimStart('/').split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/") { encodePathSegment(it) }
        if (cleanRepo.isBlank() || encodedFile.isBlank()) return null
        return "$base/$cleanRepo/resolve/${encodePathSegment(cleanRev)}/$encodedFile?download=true"
    }

    fun resolveTreeApiUrl(hfBaseUrl: String): String? {
        if (repoId.isBlank() || isLocalImport) return null
        val base = LocalModelCatalog.normalizeHfBaseUrl(hfBaseUrl)
        val cleanRepo = repoId.trim().trim('/')
        val cleanRev = revision.trim().ifBlank { "main" }
        return "$base/api/models/$cleanRepo/tree/${encodePathSegment(cleanRev)}?recursive=true"
    }

    companion object {
        private fun sanitizeSegment(raw: String): String {
            var s = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            while (s.contains("..")) {
                s = s.replace("..", "_")
            }
            return s.trim('_').trimStart('.')
        }

        internal fun encodePathSegment(seg: String): String =
            URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}

object RamFitEstimator {
    private const val ONE_MIB = 1024L * 1024L

    fun profileFrom(totalBytes: Long, availableBytes: Long): DeviceRamProfile {
        val totalMb = (totalBytes / ONE_MIB).coerceAtLeast(0L)
        val availMb = (availableBytes / ONE_MIB).coerceAtLeast(0L)
        val recCtx = if (totalMb in 1L..5200L) 2048 else if (totalMb in 5201L..7000L) 2048 else 4096
        val recBackend = if (totalMb > 7000L) LocalBackendPref.GPU else LocalBackendPref.CPU
        return DeviceRamProfile(
            totalRamMb = totalMb,
            availableRamMb = availMb,
            recommendedContextTokens = recCtx,
            recommendedBackend = recBackend,
        )
    }

    fun assessFit(spec: LocalModelSpec, profile: DeviceRamProfile): RamFit {
        if (profile.totalRamMb in 1L until spec.minTotalRamMb) {
            return RamFit.TOO_LARGE
        }
        if (profile.totalRamMb in 1L..4800L && spec.estimatedRuntimeRamMb >= 1500L) {
            return RamFit.TIGHT
        }
        if (profile.availableRamMb > 0L && profile.availableRamMb < spec.estimatedRuntimeRamMb + 350L) {
            return RamFit.TIGHT
        }
        return RamFit.RECOMMENDED
    }
}

object HfRepoTreeParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseModelFiles(
        repoId: String,
        revision: String = "main",
        jsonBody: String,
    ): List<LocalModelSpec> {
        val cleanRepo = repoId.trim().trim('/')
        if (cleanRepo.isBlank() || jsonBody.isBlank()) return emptyList()
        val element = runCatching { json.parseToJsonElement(jsonBody) }.getOrNull() as? JsonArray
            ?: return emptyList()

        return element.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val type = obj["type"]?.jsonPrimitive?.content
            if (type != null && type != "file") return@mapNotNull null
            val path = obj["path"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (!isAndroidModelFile(path)) return@mapNotNull null

            val lfsObj = obj["lfs"] as? JsonObject
            val sha256 = lfsObj?.get("oid")?.jsonPrimitive?.content
                ?.trim()
                ?.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' } }
                ?.lowercase()
            val bytes = lfsObj?.get("size")?.jsonPrimitive?.longOrNull
                ?: obj["size"]?.jsonPrimitive?.longOrNull
                ?: 0L

            buildSpecForRepoFile(cleanRepo, revision.trim().ifBlank { "main" }, path, bytes, sha256)
        }.sortedWith(
            compareBy<LocalModelSpec>(
                { if (it.fileName.endsWith(".litertlm", ignoreCase = true)) 0 else 1 },
                { it.expectedBytes.takeIf { b -> b > 0L } ?: Long.MAX_VALUE },
                { it.fileName.lowercase() },
            ),
        )
    }

    internal fun hasGgufFiles(jsonBody: String): Boolean {
        if (jsonBody.isBlank()) return false
        val element = runCatching { json.parseToJsonElement(jsonBody) }.getOrNull() as? JsonArray
            ?: return false
        return element.any { item ->
            val obj = item as? JsonObject ?: return@any false
            val type = obj["type"]?.jsonPrimitive?.content
            val path = obj["path"]?.jsonPrimitive?.content?.trim().orEmpty()
            (type == null || type == "file") && path.lowercase().endsWith(".gguf")
        }
    }

    internal fun isAndroidModelFile(path: String): Boolean {
        val lower = path.lowercase()
        val supportedExt = lower.endsWith(".litertlm") || lower.endsWith(".task") || lower.endsWith(".gguf")
        if (!supportedExt) return false
        if (lower.contains("-web.") || lower.contains("_web.") || lower.contains("webgpu") || lower.contains(".wasm")) {
            return false
        }
        // Keep text-only on 4-6 GB phones: skip separate vision/audio projector blobs and multi-part GGUF shards.
        if (lower.contains("mmproj")) return false
        if (Regex(".*-\\d{5}-of-\\d{5}\\.gguf$").matches(lower)) return false
        return true
    }

    private fun buildSpecForRepoFile(
        repoId: String,
        revision: String,
        filePath: String,
        bytes: Long,
        sha256: String?,
    ): LocalModelSpec {
        val shortFile = filePath.substringAfterLast('/')
        val isGguf = shortFile.endsWith(".gguf", ignoreCase = true)
        val sizeMb = if (bytes > 0L) bytes / (1024L * 1024L) else 0L
        val (minTotalRamMb, estRuntimeRamMb, defaultCtx) = if (isGguf) {
            when {
                sizeMb in 1L..900L -> Triple(2200L, (sizeMb + 350L).coerceAtLeast(700L), 2048)
                sizeMb in 901L..1900L -> Triple(3000L, (sizeMb + 400L).coerceAtLeast(1200L), 2048)
                sizeMb in 1901L..3200L -> Triple(3500L, (sizeMb + 450L).coerceAtLeast(1700L), 2048)
                sizeMb > 3200L -> Triple(5400L, (sizeMb + 550L).coerceAtLeast(2500L), 2048)
                else -> Triple(3500L, 1800L, 2048)
            }
        } else {
            when {
                sizeMb in 1L..900L -> Triple(2200L, 850L, 2048)
                sizeMb in 901L..1800L -> Triple(3000L, 1300L, 2048)
                sizeMb in 1801L..3000L -> Triple(3500L, 1800L, 2048)
                sizeMb > 3000L -> Triple(5400L, (sizeMb * 11L / 10L).coerceAtLeast(2400L), 2048)
                else -> Triple(3500L, 1800L, 2048)
            }
        }
        val lowerRepoAndFile = "$repoId/$filePath".lowercase()
        val supportsThinking = lowerRepoAndFile.contains("gemma-4") ||
            lowerRepoAndFile.contains("gemma4") ||
            lowerRepoAndFile.contains("qwen3") ||
            lowerRepoAndFile.contains("r1") ||
            lowerRepoAndFile.contains("think") ||
            lowerRepoAndFile.contains("reason") ||
            lowerRepoAndFile.contains("gpt-oss")
        val id = "${repoId.replace('/', '_')}__${filePath.replace('/', '_')}".lowercase()
        return LocalModelSpec(
            id = id,
            displayName = shortFile.substringBeforeLast('.'),
            repoId = repoId,
            fileName = filePath,
            revision = revision,
            expectedBytes = bytes,
            sha256 = sha256,
            minTotalRamMb = minTotalRamMb,
            estimatedRuntimeRamMb = estRuntimeRamMb,
            supportsThinking = supportsThinking,
            supportsVision = false,
            defaultContextTokens = defaultCtx,
            maxContextTokens = 4096,
            description = "$repoId ($filePath)",
        )
    }
}

sealed interface ParsedModelInput {
    data class DirectFile(val spec: LocalModelSpec) : ParsedModelInput
    data class HfRepo(val repoId: String, val revision: String = "main") : ParsedModelInput
    data class Invalid(val reason: String) : ParsedModelInput
}

object LocalModelCatalog {
    const val DEFAULT_HF_BASE_URL = "https://huggingface.co"

    val STARTER_MODELS: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "gemma-4-e2b-it-litert",
            displayName = "Gemma 4 E2B IT (LiteRT-LM)",
            repoId = "litert-community/gemma-4-E2B-it-litert-lm",
            fileName = "gemma-4-E2B-it.litertlm",
            revision = "main",
            expectedBytes = 2_770_000_000L,
            minTotalRamMb = 3500L,
            estimatedRuntimeRamMb = 1800L,
            supportsThinking = true,
            supportsVision = false,
            supportsAudio = false,
            defaultContextTokens = 2048,
            maxContextTokens = 4096,
            description = "LiteRT-LM quantized Gemma 4 E2B with mmap PLE weights & thinking tokens.",
            isStarterPreset = true,
        ),
        LocalModelSpec(
            id = "gemma4-e2b-it-abliterated-gguf-q4ks",
            displayName = "Gemma 4 E2B Abliterated (GGUF Q4_K_S)",
            repoId = "mradermacher/gemma4-E2B-it-abliterated-GGUF",
            fileName = "gemma4-E2B-it-abliterated.Q4_K_S.gguf",
            revision = "main",
            expectedBytes = 2_900_000_000L,
            minTotalRamMb = 3500L,
            estimatedRuntimeRamMb = 1750L,
            supportsThinking = true,
            supportsVision = false,
            supportsAudio = false,
            defaultContextTokens = 2048,
            maxContextTokens = 4096,
            description = "llama.cpp + KleidiAI with mmap PLE & Q8_0 KV cache (text-only, 4-6 GB phones).",
            isStarterPreset = true,
        ),
    )

    val SUGGESTED_HF_REPOS: List<String> = listOf(
        "mradermacher/gemma4-E2B-it-abliterated-GGUF",
        "litert-community/gemma-4-E2B-it-litert-lm",
        "nqd145/Gemma-4-E2B-it-abliterated-litertlm",
        "DuoNeural/Gemma-4-Abliterated-LiteRT",
        "litert-community/Gemma3-1B-IT",
        "litert-community/Qwen2.5-1.5B-Instruct",
    )

    fun isSupportedModelExtension(fileNameOrPath: String): Boolean {
        val clean = fileNameOrPath.substringBefore('?').substringBefore('#').lowercase()
        return clean.endsWith(".gguf") || clean.endsWith(".litertlm") || clean.endsWith(".task")
    }

    fun normalizeHfBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return DEFAULT_HF_BASE_URL
        if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://127.0.0.1", ignoreCase = true) ||
            trimmed.startsWith("http://localhost", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            return trimmed
        }
        return "https://$trimmed"
    }

    fun normalizeRepoId(raw: String): String {
        var cleaned = stripHfCliCommand(raw.trim()).first
        cleaned = cleaned.replace(Regex("^hf://", RegexOption.IGNORE_CASE), "")
        cleaned = Regex("^https?://[^/]+/").replace(cleaned, "")
        cleaned = cleaned.substringBefore("/tree/").substringBefore("/blob/").substringBefore("/resolve/").substringBefore('?')
        val segments = cleaned.trim('/').split('/').filter { it.isNotBlank() }
        return if (segments.size >= 2) "${segments[0]}/${segments[1]}" else cleaned.trim('/')
    }

    /**
     * Parses a pasted direct download URL, Hugging Face file/repo URL, `hf://` URI, `hf download ...`
     * CLI command, or `org/repo` specifier into either a downloadable [LocalModelSpec] or an [HfRepo].
     */
    fun parseModelInput(raw: String, hfBaseUrl: String = DEFAULT_HF_BASE_URL): ParsedModelInput {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParsedModelInput.Invalid("Paste a model URL (.gguf, .litertlm, .task) or Hugging Face repo.")
        }

        val (target, revOverride) = stripHfCliCommand(trimmed)
        val revisionFallback = revOverride?.ifBlank { null } ?: "main"

        if (target.startsWith("hf://", ignoreCase = true)) {
            val withoutScheme = target.replace(Regex("^hf://", RegexOption.IGNORE_CASE), "").trim('/')
            val parts = withoutScheme.split('/').filter { it.isNotBlank() }
            if (parts.size < 2) {
                return ParsedModelInput.Invalid("Invalid hf:// URI. Expected hf://org/repo[/file.gguf].")
            }
            val repoId = "${parts[0]}/${parts[1]}"
            if (parts.size >= 3 && isSupportedModelExtension(parts.last())) {
                val filePath = parts.drop(2).joinToString("/")
                return ParsedModelInput.DirectFile(buildHfFileSpec(repoId, revisionFallback, filePath))
            }
            return ParsedModelInput.HfRepo(repoId, revisionFallback)
        }

        if (target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true)) {
            val parsedUrl = runCatching { URL(target) }.getOrNull()
                ?: return ParsedModelInput.Invalid("Invalid URL syntax.")
            val host = parsedUrl.host.lowercase()
            val normalizedBaseHost = runCatching { URL(normalizeHfBaseUrl(hfBaseUrl)).host.lowercase() }.getOrNull()
            val isHfHost = host == "huggingface.co" ||
                host == "www.huggingface.co" ||
                host == "hf.co" ||
                host.endsWith("hf-mirror.com") ||
                (normalizedBaseHost != null && host == normalizedBaseHost)

            val rawPath = parsedUrl.path.orEmpty().trim('/')
            val pathParts = rawPath.split('/').filter { it.isNotBlank() }

            if (isHfHost && pathParts.size >= 2) {
                val repoId = "${pathParts[0]}/${pathParts[1]}"
                val kind = pathParts.getOrNull(2)?.lowercase()
                if ((kind == "blob" || kind == "resolve" || kind == "raw") && pathParts.size >= 5) {
                    val rev = decodeUrlSegment(pathParts[3]).ifBlank { revisionFallback }
                    val filePath = pathParts.drop(4).joinToString("/") { decodeUrlSegment(it) }
                    if (!isSupportedModelExtension(filePath)) {
                        return ParsedModelInput.Invalid("Unsupported model file format. Pick a .gguf, .litertlm, or .task file.")
                    }
                    if (!HfRepoTreeParser.isAndroidModelFile(filePath)) {
                        return ParsedModelInput.Invalid("Skipping mmproj or split shard. Pick a standalone .gguf, .litertlm, or .task file.")
                    }
                    val customMirrorUrl = if (host != "huggingface.co" && host != "www.huggingface.co" && host != "hf.co" && host != normalizedBaseHost) {
                        convertHfBlobUrlToResolve(target)
                    } else {
                        null
                    }
                    return ParsedModelInput.DirectFile(buildHfFileSpec(repoId, rev, filePath, customMirrorUrl))
                }
                if (kind == "tree") {
                    val rev = pathParts.getOrNull(3)?.let { decodeUrlSegment(it) }?.ifBlank { revisionFallback } ?: revisionFallback
                    return ParsedModelInput.HfRepo(repoId, rev)
                }
                if (pathParts.size == 2) {
                    return ParsedModelInput.HfRepo(repoId, revisionFallback)
                }
            }

            // Arbitrary direct download URL (CDN, NAS, GitHub releases, S3, custom server)
            val candidateName = extractFileNameFromUrl(parsedUrl)
            if (candidateName.isNullOrBlank() || !isSupportedModelExtension(candidateName)) {
                return ParsedModelInput.Invalid("URL must point to a .gguf, .litertlm, or .task file (or a Hugging Face repo).")
            }
            if (!HfRepoTreeParser.isAndroidModelFile(candidateName)) {
                return ParsedModelInput.Invalid("Skipping mmproj or multi-part shard URL. Paste a single standalone model file URL.")
            }

            val id = "url_${shortSha256(target)}"
            val isGguf = candidateName.endsWith(".gguf", ignoreCase = true)
            val lower = target.lowercase()
            return ParsedModelInput.DirectFile(
                LocalModelSpec(
                    id = id,
                    displayName = candidateName.substringBeforeLast('.').take(48),
                    repoId = host.ifBlank { "custom-url" },
                    fileName = candidateName,
                    revision = revisionFallback,
                    minTotalRamMb = 3500L,
                    estimatedRuntimeRamMb = if (isGguf) 1750L else 1800L,
                    supportsThinking = lower.contains("gemma-4") || lower.contains("gemma4") ||
                        lower.contains("qwen3") || lower.contains("r1") || lower.contains("think"),
                    supportsVision = false,
                    defaultContextTokens = 2048,
                    maxContextTokens = 4096,
                    description = "Direct URL (${host.ifBlank { "web" }})",
                    directUrl = target,
                ),
            )
        }

        val noQuery = target.substringBefore('?').substringBefore('#').trim('/')
        val parts = noQuery.split('/').filter { it.isNotBlank() }
        if (parts.size >= 3 && isSupportedModelExtension(parts.last())) {
            val repoId = "${parts[0]}/${parts[1]}"
            val filePath = parts.drop(2).joinToString("/")
            if (!HfRepoTreeParser.isAndroidModelFile(filePath)) {
                return ParsedModelInput.Invalid("Skipping mmproj or split shard. Pick a standalone .gguf, .litertlm, or .task file.")
            }
            return ParsedModelInput.DirectFile(buildHfFileSpec(repoId, revisionFallback, filePath))
        }
        if (parts.size >= 2) {
            return ParsedModelInput.HfRepo("${parts[0]}/${parts[1]}", revisionFallback)
        }

        return ParsedModelInput.Invalid("Paste a .gguf/.litertlm/.task URL or enter a repo like org/model.")
    }

    private fun buildHfFileSpec(
        repoId: String,
        revision: String,
        filePath: String,
        directUrlOverride: String? = null,
    ): LocalModelSpec {
        val shortFile = filePath.substringAfterLast('/')
        val lower = "$repoId/$filePath".lowercase()
        val id = "${repoId.replace('/', '_')}__${filePath.replace('/', '_')}".lowercase()
        return LocalModelSpec(
            id = id,
            displayName = shortFile.substringBeforeLast('.').take(48),
            repoId = repoId,
            fileName = filePath,
            revision = revision,
            minTotalRamMb = 3500L,
            estimatedRuntimeRamMb = if (shortFile.endsWith(".gguf", ignoreCase = true)) 1750L else 1800L,
            supportsThinking = lower.contains("gemma-4") || lower.contains("gemma4") ||
                lower.contains("qwen3") || lower.contains("r1") || lower.contains("think") || lower.contains("gpt-oss"),
            supportsVision = false,
            defaultContextTokens = 2048,
            maxContextTokens = 4096,
            description = "$repoId ($filePath)",
            directUrl = directUrlOverride,
        )
    }

    private fun stripHfCliCommand(raw: String): Pair<String, String?> {
        val tokens = raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size >= 2 && (tokens[0].equals("hf", ignoreCase = true) ||
                tokens[0].equals("huggingface-cli", ignoreCase = true))
        ) {
            val valueFlags = setOf(
                "--local-dir", "--revision", "--cache-dir", "--token",
                "--include", "--exclude", "--repo-type", "--max-workers", "--local-dir-use-symlinks",
            )
            var rev: String? = null
            val positionals = mutableListOf<String>()
            var idx = 1
            if (tokens.getOrNull(idx)?.equals("download", ignoreCase = true) == true) {
                idx++
            }
            while (idx < tokens.size) {
                val tok = tokens[idx]
                when {
                    tok.startsWith("--revision=", ignoreCase = true) -> {
                        rev = tok.substringAfter('=').trim('"', '\'')
                    }
                    tok.equals("--revision", ignoreCase = true) -> {
                        rev = tokens.getOrNull(idx + 1)?.trim('"', '\'')
                        idx++
                    }
                    valueFlags.any { tok.equals(it, ignoreCase = true) } -> {
                        idx++
                    }
                    tok.startsWith("-") -> {
                        // Ignore boolean flags like --quiet / --force-download
                    }
                    else -> {
                        positionals += tok.trim('"', '\'')
                    }
                }
                idx++
            }
            val combined = when {
                positionals.size >= 2 -> "${positionals[0].trimEnd('/')}/${positionals[1].trimStart('/')}"
                positionals.size == 1 -> positionals[0]
                else -> raw.trim()
            }
            return combined to rev
        }
        return raw.trim().trim('"', '\'') to null
    }

    private fun convertHfBlobUrlToResolve(url: String): String =
        url.replaceFirst(Regex("/blob/", RegexOption.IGNORE_CASE), "/resolve/")

    private fun extractFileNameFromUrl(url: URL): String? {
        val rawPathName = decodeUrlSegment(url.path.orEmpty().trim('/').substringAfterLast('/'))
        if (isSupportedModelExtension(rawPathName)) return rawPathName
        val query = url.query.orEmpty()
        for (pair in query.split('&')) {
            val k = pair.substringBefore('=').lowercase()
            val v = decodeUrlSegment(pair.substringAfter('=', "")).substringAfterLast('/')
            if ((k == "filename" || k == "file" || k == "name") && isSupportedModelExtension(v)) {
                return v
            }
        }
        return rawPathName.takeIf { it.isNotBlank() }
    }

    private fun decodeUrlSegment(seg: String): String =
        runCatching { URLDecoder.decode(seg, StandardCharsets.UTF_8.name()) }.getOrDefault(seg)

    private fun shortSha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }
}
