package com.eli.appstore.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import java.util.zip.ZipInputStream

object VerifiedCatalogVerifier {

    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,40}$")

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyEd25519(
        payload: ByteArray,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean {
        if (signatureBase64.isBlank() || publicKeyBase64.isBlank()) return false
        return runCatching {
            val sigBytes = Base64.getDecoder().decode(signatureBase64.trim())
            val keyBytes = Base64.getDecoder().decode(publicKeyBase64.trim())
            val pubKey = KeyFactory.getInstance("Ed25519")
                .generatePublic(X509EncodedKeySpec(keyBytes))
            val sig = Signature.getInstance("Ed25519")
            sig.initVerify(pubKey)
            sig.update(payload)
            sig.verify(sigBytes)
        }.getOrDefault(false)
    }

    fun parseAndVerifyCatalog(
        rawEnvelopeJson: String,
        pinnedRootKeysBase64: List<String> = VerifiedStoreConfig.PINNED_ROOT_PUBLIC_KEYS_BASE64
    ): Result<VerifiedCatalogDocument> {
        if (pinnedRootKeysBase64.isEmpty()) {
            return Result.failure(IllegalStateException("Store verification keys are not configured yet."))
        }
        val envelope = runCatching { MiniJson.parse(rawEnvelopeJson) as? Map<*, *> }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid store catalog JSON."))
        val catalogJson = (envelope["catalogJson"] as? String).orEmpty()
        val rootSig = (envelope["signature"] as? String).orEmpty().trim()
        if (catalogJson.isBlank() || rootSig.isBlank()) {
            return Result.failure(SecurityException("Catalog is missing signed payload or signature."))
        }
        val payloadBytes = catalogJson.toByteArray(Charsets.UTF_8)
        val trusted = pinnedRootKeysBase64.any { key -> verifyEd25519(payloadBytes, rootSig, key) }
        if (!trusted) {
            return Result.failure(SecurityException("Catalog signature does not match any pinned Stuff root key."))
        }

        val doc = runCatching { MiniJson.parse(catalogJson) as? Map<*, *> }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid inner catalog payload."))
        val schemaVersion = (doc["schemaVersion"] as? Number)?.toInt() ?: 1
        val generatedAt = (doc["generatedAt"] as? String).orEmpty()

        val devsMap = LinkedHashMap<String, VerifiedDeveloper>()
        val rawDevs = doc["developers"] as? List<*> ?: emptyList<Any?>()
        for (item in rawDevs) {
            val d = item as? Map<*, *> ?: continue
            val devId = (d["id"] as? String).orEmpty().trim()
            val name = (d["displayName"] as? String).orEmpty().trim()
            val pub = (d["publicKey"] as? String).orEmpty().trim()
            val site = (d["website"] as? String).orEmpty().trim()
            if (devId.isNotEmpty() && name.isNotEmpty() && pub.isNotEmpty()) {
                devsMap[devId] = VerifiedDeveloper(devId, name, pub, site)
            }
        }

        val apps = mutableListOf<VerifiedAppEntry>()
        val rawApps = doc["apps"] as? List<*> ?: emptyList<Any?>()
        for (item in rawApps) {
            val a = item as? Map<*, *> ?: continue
            val id = (a["id"] as? String).orEmpty().trim()
            val name = (a["name"] as? String).orEmpty().trim()
            val version = (a["version"] as? String).orEmpty().trim().ifEmpty { "1.0.0" }
            val versionCode = (a["versionCode"] as? Number)?.toInt() ?: 1
            val summary = (a["summary"] as? String).orEmpty().trim()
            val devId = (a["developerId"] as? String).orEmpty().trim()
            val bundleUrl = (a["bundleUrl"] as? String).orEmpty().trim()
            val sha256 = (a["sha256"] as? String).orEmpty().trim().lowercase(Locale.US)
            val sig = (a["signature"] as? String).orEmpty().trim()
            val caps = ((a["capabilities"] as? List<*>) ?: emptyList<Any?>())
                .mapNotNull { (it as? String)?.trim()?.lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
                .toSet()

            if (!ID_REGEX.matches(id) || name.isEmpty() || devId.isEmpty() ||
                !bundleUrl.startsWith("https://", ignoreCase = true) ||
                sha256.length != 64 || sig.isEmpty()
            ) {
                continue
            }
            apps.add(
                VerifiedAppEntry(
                    id = id,
                    name = name,
                    version = version,
                    versionCode = versionCode,
                    summary = summary,
                    developerId = devId,
                    bundleUrl = bundleUrl,
                    sha256 = sha256,
                    signatureBase64 = sig,
                    capabilities = caps
                )
            )
        }

        return Result.success(
            VerifiedCatalogDocument(
                schemaVersion = schemaVersion,
                generatedAt = generatedAt,
                developers = devsMap,
                apps = apps
            )
        )
    }

    fun verifyBundleForInstall(
        app: VerifiedAppEntry,
        catalog: VerifiedCatalogDocument,
        zipBytes: ByteArray
    ): Result<VerifiedAppEntry> {
        val dev = catalog.developers[app.developerId]
            ?: return Result.failure(SecurityException("Developer '${app.developerId}' is not in the verified allowlist."))

        val actualSha = sha256Hex(zipBytes)
        if (!actualSha.equals(app.sha256, ignoreCase = true)) {
            return Result.failure(SecurityException("Bundle SHA-256 mismatch."))
        }

        if (!verifyEd25519(zipBytes, app.signatureBase64, dev.publicKeyBase64)) {
            return Result.failure(SecurityException("Developer Ed25519 signature verification failed."))
        }

        val manifestRaw = readManifestJsonFromZip(zipBytes)
            ?: return Result.failure(IllegalArgumentException("Bundle is missing manifest.json."))
        val manifest = runCatching { MiniJson.parse(manifestRaw) as? Map<*, *> }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Bundle manifest.json is invalid."))

        val mId = (manifest["id"] as? String).orEmpty().trim()
        val mKind = (manifest["kind"] as? String).orEmpty().trim().ifEmpty { "web" }
        if (mId != app.id) {
            return Result.failure(SecurityException("Manifest id '$mId' does not match catalog id '${app.id}'."))
        }
        if (mKind != "web") {
            return Result.failure(SecurityException("Verified store bundles must have kind 'web'."))
        }
        val mCaps = ((manifest["capabilities"] as? List<*>) ?: emptyList<Any?>())
            .mapNotNull { (it as? String)?.trim()?.lowercase(Locale.US) }
            .toSet()
        val disallowed = mCaps - VerifiedStoreConfig.ALLOWED_CAPABILITIES
        if (disallowed.isNotEmpty()) {
            return Result.failure(SecurityException("Manifest declares unsupported capabilities: ${disallowed.joinToString()}"))
        }

        return Result.success(app)
    }

    private const val MAX_MANIFEST_BYTES = 256 * 1024

    private fun readManifestJsonFromZip(zipBytes: ByteArray): String? {
        return runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.trimStart('/')
                    if (!entry.isDirectory && name == "manifest.json") {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8 * 1024)
                        var total = 0
                        while (true) {
                            val read = zis.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_MANIFEST_BYTES) return@use null
                            out.write(buf, 0, read)
                        }
                        return@use out.toByteArray().toString(Charsets.UTF_8)
                    }
                }
                null
            }
        }.getOrNull()
    }

    private class MiniJson(private val src: String) {
        private var pos = 0

        companion object {
            fun parse(input: String): Any? = MiniJson(input).parseValue()
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return map }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                map[key] = parseValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == '}') { pos++; break }
                break
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++
            skipWs()
            if (pos < src.length && src[pos] == ']') { pos++; return list }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == ']') { pos++; break }
                break
            }
            return list
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') return ""
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') break
                if (ch == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= src.length) {
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else sb.append(ch)
            }
            return sb.toString()
        }

        private fun parseBoolean(): Boolean =
            if (src.startsWith("true", pos)) { pos += 4; true } else { pos += 5; false }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] in "-+.eE")) pos++
            val token = src.substring(start, pos)
            return token.toLongOrNull() ?: token.toDoubleOrNull() ?: 0
        }
    }
}
