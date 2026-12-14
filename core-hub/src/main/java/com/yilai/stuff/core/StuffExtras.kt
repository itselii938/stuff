package com.yilai.stuff.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object StuffThemeHelper {
    @Composable
    fun isDarkTheme(): Boolean {
        val state by StuffHubPrefs.stateFlow.collectAsState()
        return when (state.themeMode) {
            StuffThemeMode.SYSTEM -> isSystemInDarkTheme()
            StuffThemeMode.LIGHT -> false
            StuffThemeMode.DARK -> true
        }
    }

    @Composable
    fun useDynamicColor(): Boolean {
        val state by StuffHubPrefs.stateFlow.collectAsState()
        return state.dynamicColor
    }
}

object StuffHandoffs {
    const val EXTRA_OPEN_URI = "com.yilai.stuff.EXTRA_OPEN_URI"
    const val EXTRA_OPEN_URL = "com.yilai.stuff.EXTRA_OPEN_URL"
    const val EXTRA_OPEN_PATH = "com.yilai.stuff.EXTRA_OPEN_PATH"

    fun openInPhotos(context: Context, uri: Uri? = null): Boolean {
        return MiniAppWindowLauncher.launch(context, "photos") {
            action = Intent.ACTION_VIEW
            if (uri != null) {
                putExtra(EXTRA_OPEN_URI, uri.toString())
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun openInLanBrowser(context: Context, url: String): Boolean {
        return MiniAppWindowLauncher.launch(context, "lan") {
            putExtra(EXTRA_OPEN_URL, url)
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
        }
    }

    fun openInFiles(context: Context, path: String? = null): Boolean {
        return MiniAppWindowLauncher.launch(context, "files") {
            if (path != null) putExtra(EXTRA_OPEN_PATH, path)
        }
    }

    fun openSms(context: Context, phoneNumber: String? = null, body: String? = null): Boolean {
        val number = phoneNumber?.trim().orEmpty()
        val uri = if (number.isNotEmpty()) Uri.parse("smsto:${Uri.encode(number)}") else Uri.parse("smsto:")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            `package` = context.packageName
            if (!body.isNullOrBlank()) {
                putExtra("sms_body", body)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            MiniAppWindowLauncher.launch(context, "sms")
        }
    }

    fun openDialer(context: Context, phoneNumber: String? = null): Boolean {
        val number = phoneNumber?.trim().orEmpty()
        if (number.isNotEmpty()) {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                `package` = context.packageName
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                return true
            }
        }
        return MiniAppWindowLauncher.launch(context, "phone")
    }

    fun openNotes(context: Context): Boolean = MiniAppWindowLauncher.launch(context, "notes")

    fun openMiniApp(context: Context, miniAppId: String): Boolean =
        MiniAppWindowLauncher.launch(context, miniAppId)
}
