package com.eli.lan.models

import android.graphics.Bitmap
import com.eli.lan.engine.reader.ReaderArticle
import java.util.UUID

data class TabModel(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val title: String = "New Tab",
    val favicon: Bitmap? = null,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isReaderModeActive: Boolean = false,
    val readerArticle: ReaderArticle? = null,
    val lastAccessed: Long = System.currentTimeMillis()
)
