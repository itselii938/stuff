package com.yilai.stuff.core

/**
 * URL handling that both installs need: the beta app to talk to the update server, and the shared
 * preference store to reject a value that would break every later update check. Kept here, with no
 * network code attached, so validating a URL does not drag the updater into the stable build.
 */
object StuffUrls {

    fun normaliseBaseUrl(raw: String?, fallback: String): String {
        val trimmed = raw?.trim().orEmpty().trimEnd('/')
        if (trimmed.isBlank()) return fallback
        val parsed = runCatching { java.net.URI(trimmed) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return fallback
        if (parsed.host.isNullOrBlank()) return fallback
        return trimmed
    }

    fun resolveUrl(path: String?, base: String): String? {
        val p = path?.trim().orEmpty()
        if (p.isBlank()) return null
        if (p.startsWith("javascript:") || p.startsWith("data:")) return null
        if (p.startsWith("http://") || p.startsWith("https://")) return p
        if (!p.startsWith("/")) return null
        return base.trimEnd('/') + p
    }
}
