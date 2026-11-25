package com.eli.appstore.utils

import android.content.Context
import com.yilai.stuff.core.StuffHubPrefs
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object ApiConfig {
    fun baseUrl(context: Context): String {
        val raw = StuffHubPrefs.refresh(context).otaBaseUrl.trim()
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    fun otaClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
}
