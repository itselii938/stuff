package com.eli.screentime.data.shortform

/**
 * Supported short-form video feeds that can be blocked or budgeted independently
 * while preserving messaging, chats, search, and long-form features in hybrid apps.
 */
enum class ShortFormPlatform(
    val id: String,
    val displayName: String,
    val description: String,
    val packages: Set<String>
) {
    YOUTUBE_SHORTS(
        id = "youtube_shorts",
        displayName = "YouTube Shorts",
        description = "Blocks Shorts player & feed; keeps long-form videos and search.",
        packages = setOf(
            "com.google.android.youtube",
            "app.revanced.android.youtube",
            "app.rvx.android.youtube"
        )
    ),
    INSTAGRAM_REELS(
        id = "instagram_reels",
        displayName = "Instagram Reels",
        description = "Blocks Reels feed; keeps Direct Messages, Stories, and Profile.",
        packages = setOf("com.instagram.android")
    ),
    WECHAT_CHANNELS(
        id = "wechat_channels",
        displayName = "WeChat Channels (视频号)",
        description = "Blocks Channels feed; keeps Chats, Contacts, and WeChat Pay.",
        packages = setOf("com.tencent.mm")
    ),
    TIKTOK_DOUYIN(
        id = "tiktok_douyin",
        displayName = "TikTok & Douyin (抖音)",
        description = "Blocks the vertical For You video feed; keeps Inbox & Messages.",
        packages = setOf(
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.ss.android.ugc.aweme"
        )
    ),
    FACEBOOK_REELS(
        id = "facebook_reels",
        displayName = "Facebook Reels",
        description = "Blocks Reels player; keeps main feed, Groups, and Messages.",
        packages = setOf("com.facebook.katana", "com.facebook.lite")
    ),
    SNAPCHAT_SPOTLIGHT(
        id = "snapchat_spotlight",
        displayName = "Snapchat Spotlight",
        description = "Blocks Spotlight feed; keeps Chat, Camera, and Map.",
        packages = setOf("com.snapchat.android")
    ),
    BROWSER_SHORTS(
        id = "browser_shorts",
        displayName = "Browser Shorts & Reels URLs",
        description = "Blocks youtube.com/shorts, instagram.com/reels, tiktok.com & douyin.com in browsers.",
        packages = setOf(
            "com.android.chrome",
            "com.sec.android.app.sbrowser",
            "org.mozilla.firefox",
            "org.mozilla.fenix",
            "com.microsoft.emmx",
            "com.brave.browser",
            "com.opera.browser",
            "com.vivaldi.browser",
            "com.kiwibrowser.browser"
        )
    );

    companion object {
        fun byId(id: String): ShortFormPlatform? = entries.firstOrNull { it.id == id }
        fun platformsForPackage(packageName: String): List<ShortFormPlatform> =
            entries.filter { packageName in it.packages }
    }
}
