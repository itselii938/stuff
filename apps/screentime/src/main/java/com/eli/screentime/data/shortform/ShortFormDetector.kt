package com.eli.screentime.data.shortform

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Context-aware short-form video feed detector designed for low CPU overhead on budget devices:
 *
 * 1. Tier-1 (zero view-tree traversal): checks Activity/Window className from TYPE_WINDOW_STATE_CHANGED
 *    (e.g., WeChat Channels `com.tencent.mm.plugin.finder.ui.*` leaves Chats 100% untouched).
 * 2. Tier-2 (targeted O(1) resource-id lookups): uses findAccessibilityNodeInfosByViewId() ONLY
 *    for the active enabled platform's known short-form container IDs, while explicitly checking
 *    safe/messaging view IDs first so DMs and chats are never falsely blocked.
 */
object ShortFormDetector {

    /**
     * Pure JVM-testable URL matcher for browser address bars.
     */
    fun isShortFormUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim().lowercase()
        if (url.isBlank()) return false
        return url.contains("youtube.com/shorts") ||
            url.contains("youtu.be/shorts") ||
            url.contains("instagram.com/reel") ||
            url.contains("instagram.com/reels") ||
            url.contains("facebook.com/reel") ||
            url.contains("fb.watch/") ||
            url.contains("tiktok.com") ||
            url.contains("douyin.com") ||
            url.contains("snapchat.com/spotlight")
    }

    /**
     * Tier-1 fast-path check using only packageName + window className (no view tree access).
     */
    fun detectFromWindowClass(
        platform: ShortFormPlatform,
        packageName: String,
        className: String?
    ): Boolean {
        if (className.isNullOrBlank()) return false
        val cls = className.lowercase()
        return when (platform) {
            ShortFormPlatform.WECHAT_CHANNELS -> {
                packageName == "com.tencent.mm" && (
                    cls.contains("plugin.finder.ui.") ||
                        cls.contains("finderhomeui") ||
                        cls.contains("findertimelineui") ||
                        cls.contains("findersharefeed") ||
                        cls.contains("finderfeedui")
                    )
            }
            ShortFormPlatform.FACEBOOK_REELS -> {
                (packageName == "com.facebook.katana" || packageName == "com.facebook.lite") && (
                    cls.contains("fbshorts") || cls.contains("reelsviewer")
                    )
            }
            else -> false
        }
    }

    /**
     * Tier-2 targeted node check using findAccessibilityNodeInfosByViewId (no full-tree traversal).
     */
    fun detectFromRootNode(
        platform: ShortFormPlatform,
        packageName: String,
        root: AccessibilityNodeInfo?
    ): Boolean {
        if (root == null) return false
        return when (platform) {
            ShortFormPlatform.YOUTUBE_SHORTS -> detectYouTubeShorts(packageName, root)
            ShortFormPlatform.INSTAGRAM_REELS -> detectInstagramReels(root)
            ShortFormPlatform.WECHAT_CHANNELS -> detectWeChatChannelsNode(root)
            ShortFormPlatform.TIKTOK_DOUYIN -> detectTikTokOrDouyinFeed(packageName, root)
            ShortFormPlatform.FACEBOOK_REELS -> detectFacebookReels(packageName, root)
            ShortFormPlatform.SNAPCHAT_SPOTLIGHT -> detectSnapchatSpotlight(root)
            ShortFormPlatform.BROWSER_SHORTS -> detectBrowserShortsUrl(packageName, root)
        }
    }

    private fun detectYouTubeShorts(pkg: String, root: AccessibilityNodeInfo): Boolean {
        val ids = listOf(
            "$pkg:id/reel_recycler",
            "$pkg:id/reel_player_page_container",
            "$pkg:id/reel_watch_fragment_root",
            "$pkg:id/shorts_video_title_view",
            "$pkg:id/reel_dyn_remix"
        )
        return hasAnyVisibleViewId(root, ids)
    }

    private fun detectInstagramReels(root: AccessibilityNodeInfo): Boolean {
        // Explicit safe guard: never trigger if user is in Direct Messages / Inbox / Thread
        val safeMessageIds = listOf(
            "com.instagram.android:id/row_thread_composer_edittext",
            "com.instagram.android:id/direct_thread_header",
            "com.instagram.android:id/direct_inbox_recycler_view",
            "com.instagram.android:id/message_list"
        )
        if (hasAnyVisibleViewId(root, safeMessageIds)) return false

        val reelsIds = listOf(
            "com.instagram.android:id/clips_viewer_view_pager",
            "com.instagram.android:id/clips_video_container",
            "com.instagram.android:id/clips_author_info_component"
        )
        return hasAnyVisibleViewId(root, reelsIds)
    }

    private fun detectWeChatChannelsNode(root: AccessibilityNodeInfo): Boolean {
        // Explicit safe guard: never trigger inside WeChat Chats / Message composer
        val safeChatIds = listOf(
            "com.tencent.mm:id/bkk", // chat input
            "com.tencent.mm:id/chatting_content_et"
        )
        if (hasAnyVisibleViewId(root, safeChatIds)) return false

        val finderIds = listOf(
            "com.tencent.mm:id/finder_feed_container",
            "com.tencent.mm:id/finder_timeline_recycler_view"
        )
        return hasAnyVisibleViewId(root, finderIds)
    }

    private fun detectTikTokOrDouyinFeed(pkg: String, root: AccessibilityNodeInfo): Boolean {
        // Allow Inbox / Direct Messages / Search / Profile so user can reply to messages
        val safeTexts = listOf("Inbox", "Direct messages", "消息", "私信")
        for (text in safeTexts) {
            val found = runCatching { root.findAccessibilityNodeInfosByText(text) }.getOrNull()
            if (!found.isNullOrEmpty()) {
                val isSelectedTab = found.any { it.isSelected && it.isVisibleToUser }
                if (isSelectedTab) return false
            }
        }
        // Check common message composer / chat views
        val safeIds = listOf(
            "$pkg:id/msg_input",
            "$pkg:id/chat_input_edit_text",
            "$pkg:id/im_msg_edit"
        )
        if (hasAnyVisibleViewId(root, safeIds)) return false

        // Feed player containers on TikTok / Douyin
        val feedIds = listOf(
            "$pkg:id/viewpager",
            "$pkg:id/feed_pager",
            "$pkg:id/video_view",
            "$pkg:id/player_view"
        )
        return hasAnyVisibleViewId(root, feedIds)
    }

    private fun detectFacebookReels(pkg: String, root: AccessibilityNodeInfo): Boolean {
        val reelsIds = listOf(
            "$pkg:id/fb_shorts_viewer_container",
            "$pkg:id/reels_viewer_container",
            "$pkg:id/fb_shorts_video_player"
        )
        return hasAnyVisibleViewId(root, reelsIds)
    }

    private fun detectSnapchatSpotlight(root: AccessibilityNodeInfo): Boolean {
        // Preserve Chat input
        val safeChatIds = listOf(
            "com.snapchat.android:id/chat_input_text_field",
            "com.snapchat.android:id/ngs_chat_icon_container"
        )
        if (hasAnyVisibleViewId(root, listOf("com.snapchat.android:id/chat_input_text_field"))) return false

        val spotlightIds = listOf(
            "com.snapchat.android:id/spotlight_view_count",
            "com.snapchat.android:id/spotlight_feed_container",
            "com.snapchat.android:id/opera_page_view_spotlight"
        )
        if (hasAnyVisibleViewId(root, spotlightIds)) return true

        // Fallback: check if the Spotlight bottom tab itself is currently selected
        val tabs = runCatching { root.findAccessibilityNodeInfosByText("Spotlight") }.getOrNull()
        return tabs?.any { it.isSelected && it.isVisibleToUser } == true
    }

    private fun detectBrowserShortsUrl(pkg: String, root: AccessibilityNodeInfo): Boolean {
        val urlBarIds = when (pkg) {
            "com.android.chrome", "com.brave.browser", "com.kiwibrowser.browser", "com.vivaldi.browser" ->
                listOf("$pkg:id/url_bar")
            "com.sec.android.app.sbrowser" ->
                listOf("$pkg:id/location_bar_edit_text", "$pkg:id/url_bar")
            "org.mozilla.firefox", "org.mozilla.fenix" ->
                listOf("$pkg:id/mozac_browser_toolbar_url_view", "$pkg:id/url_bar_title")
            "com.microsoft.emmx" ->
                listOf("$pkg:id/url_bar", "$pkg:id/location_bar_edit_text")
            "com.opera.browser" ->
                listOf("$pkg:id/url_field")
            else -> listOf("$pkg:id/url_bar")
        }
        for (id in urlBarIds) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull() ?: continue
            for (node in nodes) {
                val text = node.text?.toString() ?: node.contentDescription?.toString() ?: continue
                if (isShortFormUrl(text)) return true
            }
        }
        return false
    }

    private fun hasAnyVisibleViewId(root: AccessibilityNodeInfo, ids: List<String>): Boolean {
        for (id in ids) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull() ?: continue
            if (nodes.any { it.isVisibleToUser }) return true
        }
        return false
    }
}
