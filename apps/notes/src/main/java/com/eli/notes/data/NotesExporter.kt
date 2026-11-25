package com.eli.notes.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object NotesExporter {
    private const val MAX_STEM_LENGTH = 64
    private const val STALE_EXPORT_AGE_MS = 24L * 60L * 60L * 1000L
    private val INVALID_FILENAME_CHARS = Regex("[/\\\\:*?\"<>|\\u0000-\\u001F\\u007F]")
    private val MULTI_UNDERSCORES = Regex("_+")

    fun sanitizeExportFilename(title: String): String {
        var stem = title.trim()
        if (stem.endsWith(".md", ignoreCase = true)) {
            stem = stem.dropLast(3)
        }
        stem = stem
            .replace(INVALID_FILENAME_CHARS, "_")
            .replace(Regex("\\s+"), "_")
            .replace(MULTI_UNDERSCORES, "_")
            .trim('.', '_', '-', ' ')
        if (stem.length > MAX_STEM_LENGTH) {
            stem = stem.take(MAX_STEM_LENGTH).trim('.', '_', '-', ' ')
        }
        if (stem.isBlank()) {
            stem = "note"
        }
        return "$stem.md"
    }

    fun buildExportMarkdown(note: NoteItem): String {
        val trimmedTitle = note.title.trim()
        return if (trimmedTitle.isNotEmpty() && !note.content.trimStart().startsWith("# ")) {
            if (note.content.isEmpty()) {
                "# $trimmedTitle\n"
            } else {
                "# $trimmedTitle\n\n${note.content}"
            }
        } else {
            note.content
        }
    }

    fun writeExportFile(
        cacheDir: File,
        note: NoteItem,
        nowMs: Long = System.currentTimeMillis()
    ): File {
        val exportsDir = File(cacheDir, "exports").apply { mkdirs() }
        val fileName = sanitizeExportFilename(note.title)
        val targetFile = File(exportsDir, fileName)

        // Prune stale export files older than 24h
        exportsDir.listFiles()?.forEach { existing ->
            if (existing.isFile &&
                existing.name != targetFile.name &&
                nowMs - existing.lastModified() > STALE_EXPORT_AGE_MS
            ) {
                runCatching { existing.delete() }
            }
        }

        targetFile.writeText(buildExportMarkdown(note), Charsets.UTF_8)
        return targetFile
    }

    fun createMarkdownShareIntent(context: Context, note: NoteItem): Intent {
        val exportFile = writeExportFile(context.cacheDir, note)
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, exportFile)
        val subject = note.title.trim().ifBlank { "Note" }
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(exportFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createPlainTextShareIntent(note: NoteItem): Intent {
        val subject = note.title.trim().ifBlank { "Note" }
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, buildExportMarkdown(note))
        }
    }
}
