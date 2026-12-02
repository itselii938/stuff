package com.yilai.stuff.core

import android.content.Context
import android.content.Intent

/**
 * Stuff-first custom share sheet entry point. Mini-apps call [shareIntent] or [shareText]
 * to present Stuff mini-app targets first, with an "Other" tile that falls back to the
 * Android system share sheet.
 */
object StuffShareSheet {
    const val SHARE_ACTIVITY_CLASS = "com.eli.launcher.StuffShareActivity"

    fun shareText(context: Context, text: String, subject: String? = null) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (!subject.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        shareIntent(context, sendIntent, subject ?: "Share")
    }

    fun shareIntent(context: Context, sendIntent: Intent, title: String = "Share") {
        val stuffIntent = Intent(sendIntent).apply {
            setClassName(context.packageName, SHARE_ACTIVITY_CLASS)
            putExtra("stuff_share_title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(stuffIntent) }.isSuccess
        if (!launched) {
            runCatching {
                context.startActivity(
                    Intent.createChooser(sendIntent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
