package com.yilai.stuff.core.sideload

import org.json.JSONArray
import org.json.JSONObject

data class StuffSideloadManifest(
    val id: String,
    val name: String,
    val version: String,
    val kind: String = KIND_WEB,
    val entry: String = "index.html",
    val packageName: String = "",
    val certSha256: String = "",
    val capabilities: Set<String> = emptySet(),
    val signatureBase64: String = "",
    val publicKeyBase64: String = ""
) {
    val isSigned: Boolean
        get() = signatureBase64.isNotBlank() && publicKeyBase64.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("version", version)
        put("kind", kind)
        put("entry", entry)
        put("packageName", packageName)
        put("certSha256", certSha256)
        put("capabilities", JSONArray(capabilities.toList()))
        put("signature", signatureBase64)
        put("publicKey", publicKeyBase64)
    }

    companion object {
        const val KIND_WEB = "web"
        const val KIND_APK = "apk"
        private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,40}$")
        // Must match the methods StuffSideloadJsBridge actually implements in SideloadHostActivity.
        val ALLOWED_CAPABILITIES = setOf(
            "storage", "theme", "haptics", "clipboard", "capsule", "immersion"
        )

        fun isValidId(id: String): Boolean = ID_REGEX.matches(id)

        fun isSafeEntry(entry: String): Boolean {
            val trimmed = entry.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("/") || trimmed.contains("\\")) return false
            if (trimmed.split('/').any { it == ".." || it == "." }) return false
            return true
        }

        fun parse(rawJson: String): StuffSideloadManifest? = runCatching {
            val obj = JSONObject(rawJson)
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val version = obj.optString("version", "1.0.0").trim().ifEmpty { "1.0.0" }
            val kind = obj.optString("kind", KIND_WEB).trim().ifEmpty { KIND_WEB }
            val entry = obj.optString("entry", "index.html").trim().ifEmpty { "index.html" }
            if (!isValidId(id) || name.isEmpty()) return null
            if (kind != KIND_WEB && kind != KIND_APK) return null
            if (kind == KIND_WEB && !isSafeEntry(entry)) return null
            val pkg = obj.optString("packageName").trim()
            val cert = obj.optString("certSha256").trim().lowercase()
            if (kind == KIND_APK && pkg.isEmpty()) return null
            val capsArr = obj.optJSONArray("capabilities") ?: JSONArray()
            val caps = buildSet {
                for (i in 0 until capsArr.length()) {
                    val cap = capsArr.optString(i).trim().lowercase()
                    if (cap in ALLOWED_CAPABILITIES) add(cap)
                }
            }
            StuffSideloadManifest(
                id = id,
                name = name,
                version = version,
                kind = kind,
                entry = entry,
                packageName = pkg,
                certSha256 = cert,
                capabilities = caps,
                signatureBase64 = obj.optString("signature").trim(),
                publicKeyBase64 = obj.optString("publicKey").trim()
            )
        }.getOrNull()
    }
}
