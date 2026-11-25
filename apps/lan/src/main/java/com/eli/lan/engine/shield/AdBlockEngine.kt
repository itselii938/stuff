package com.eli.lan.engine.shield

import java.util.concurrent.ConcurrentHashMap

class AdBlockEngine {

    private class TrieNode {
        val children = ConcurrentHashMap<String, TrieNode>()
        var isEndOfHost: Boolean = false
    }

    private val root = TrieNode()
    private val siteExceptions = ConcurrentHashMap<String, Boolean>()

    init {
        loadDefaultBlocklist()
    }

    fun extractHost(url: String): String? {
        val withoutScheme = when {
            url.startsWith("http://", ignoreCase = true) -> url.substring(7)
            url.startsWith("https://", ignoreCase = true) -> url.substring(8)
            else -> url
        }
        val hostPort = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = hostPort.substringBefore(':').trim()
        return host.lowercase().takeIf { it.isNotBlank() }
    }

    fun isBlocked(url: String, currentSiteHost: String? = null): Boolean {
        if (currentSiteHost != null && siteExceptions[currentSiteHost.lowercase()] == true) {
            return false // Whitelisted site
        }

        val host = extractHost(url) ?: return false
        val parts = host.split(".").reversed()

        var current = root
        for (part in parts) {
            val child = current.children[part] ?: return false
            if (child.isEndOfHost) {
                return true
            }
            current = child
        }
        return false
    }

    fun addHost(host: String) {
        val clean = host.trim().lowercase()
        if (clean.isBlank()) return
        val parts = clean.split(".").reversed()
        var current = root
        for (part in parts) {
            current = current.children.getOrPut(part) { TrieNode() }
        }
        current.isEndOfHost = true
    }

    fun setSiteException(host: String, allowAds: Boolean) {
        siteExceptions[host.lowercase()] = allowAds
    }

    fun isSiteWhitelisted(host: String): Boolean {
        return siteExceptions[host.lowercase()] == true
    }

    fun cleanTrackingParameters(url: String): String {
        val qIndex = url.indexOf('?')
        if (qIndex == -1) return url

        val base = url.substring(0, qIndex)
        val fullQuery = url.substring(qIndex + 1)
        val query = fullQuery.substringBefore('#')
        val fragment = if (fullQuery.contains('#')) "#" + fullQuery.substringAfter('#') else ""

        val trackingParams = setOf(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "msclkid", "mc_eid", "yclid", "_hsenc", "_hsmi",
            "igshid", "wickedid", "twclid"
        )

        val filteredPairs = query.split('&').filter { pair ->
            val key = pair.substringBefore('=').lowercase().trim()
            key !in trackingParams
        }

        return if (filteredPairs.isEmpty()) {
            base + fragment
        } else {
            base + "?" + filteredPairs.joinToString("&") + fragment
        }
    }

    private fun loadDefaultBlocklist() {
        val defaultAdHosts = listOf(
            // Major ad networks
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "adnxs.com",
            "rubiconproject.com",
            "pubmatic.com",
            "openx.net",
            "criteo.com",
            "criteo.net",
            "outbrain.com",
            "taboola.com",
            "scorecardresearch.com",
            "quantserve.com",
            "advertising.com",
            "popads.net",
            "popcash.net",
            "adcolony.com",
            "unityads.unity3d.com",
            "vungle.com",
            "ironsrc.com",
            "applovin.com",
            "amazon-adsystem.com",
            "flashtalking.com",
            "moatads.com",
            "bidswitch.net",
            "smartadserver.com",
            "inmobi.com",
            "chartbeat.com",
            "adroll.com",
            "casalemedia.com",
            "serving-sys.com",
            "zemanta.com",
            "mediav.com",
            "tanx.com",
            "alimama.com",
            "pos.baidu.com",
            "eclick.baidu.com",
            "yandexadexchange.net",
            "an.yandex.ru",

            // Trackers & Telemetry
            "branch.io",
            "adjust.com",
            "appsflyer.com",
            "kochava.com",
            "telemetry.mozilla.org",
            "adobedtm.com",
            "omtrdc.net",
            "hotjar.com",
            "mixpanel.com",
            "amplitude.com",
            "segment.io",
            "segment.com",
            "fullstory.com",
            "crazyegg.com",
            "optimizely.com",
            "mouseflow.com"
        )

        for (host in defaultAdHosts) {
            addHost(host)
        }
    }
}
