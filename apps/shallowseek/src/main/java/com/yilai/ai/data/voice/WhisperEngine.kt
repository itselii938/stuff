package com.yilai.ai.data.voice

import android.content.Context
import android.util.Log
import com.yilai.whisper.WhisperBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Single resident whisper.cpp context. Dictation is serialized because one context
 * cannot run two transcriptions at once.
 */
object WhisperEngine {

    private const val TAG = "WhisperEngine"
    const val MODEL_FILE_NAME = "ggml-base.en-q5_1.bin"

    private val mutex = Mutex()
    private var handle: Long = 0L

    fun modelDir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

    fun modelFile(context: Context): File = File(modelDir(context), MODEL_FILE_NAME)

    fun hasModel(context: Context): Boolean = modelFile(context).isFile

    fun isLoaded(): Boolean = handle != 0L

    suspend fun transcribe(context: Context, pcm: FloatArray, language: String = "en"): String =
        mutex.withLock {
            ensureLoaded(context)
            if (handle == 0L) return ""
            withContext(Dispatchers.Default) {
                runCatching { WhisperBridge.nativeTranscribe(handle, pcm, language) }
                    .onFailure { Log.w(TAG, "transcribe failed", it) }
                    .getOrDefault("")
            }
        }

    private suspend fun ensureLoaded(context: Context) {
        if (handle != 0L) return
        val file = modelFile(context)
        if (!file.isFile) return
        withContext(Dispatchers.IO) {
            val loaded = WhisperBridge.nativeInit(file.absolutePath)
            if (loaded != 0L) {
                handle = loaded
                Log.i(TAG, "whisper model loaded")
            } else {
                Log.e(TAG, "whisper model failed to load: ${file.absolutePath}")
            }
        }
    }

    fun release() {
        if (handle != 0L) {
            WhisperBridge.nativeRelease(handle)
            handle = 0L
        }
    }
}
