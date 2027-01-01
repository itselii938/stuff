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
    @Volatile
    private var handle: Long = 0L

    fun modelDir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

    fun modelFile(context: Context): File = File(modelDir(context), MODEL_FILE_NAME)

    fun hasModel(context: Context): Boolean = modelFile(context).isFile

    fun isLoaded(): Boolean = handle != 0L

    suspend fun transcribe(context: Context, pcm: FloatArray, language: String = "en"): String =
        mutex.withLock {
            ensureLoaded(context)
            val currentHandle = handle
            if (currentHandle == 0L) return ""
            withContext(Dispatchers.Default) {
                runCatching { WhisperBridge.nativeTranscribe(currentHandle, pcm, language) }
                    .onFailure { Log.w(TAG, "transcribe failed", it) }
                    .getOrDefault("")
            }
        }

    private suspend fun ensureLoaded(context: Context) {
        if (handle != 0L) return
        val file = modelFile(context)
        if (!file.isFile) return
        val available = runCatching { WhisperBridge.isAvailable() }.getOrDefault(false)
        if (!available) {
            Log.w(TAG, "whisper native library unavailable")
            return
        }
        withContext(Dispatchers.IO) {
            val loaded = runCatching { WhisperBridge.nativeInit(file.absolutePath) }
                .onFailure { Log.e(TAG, "whisper nativeInit failed", it) }
                .getOrDefault(0L)
            if (loaded != 0L) {
                handle = loaded
                Log.i(TAG, "whisper model loaded")
            } else {
                Log.e(TAG, "whisper model failed to load: ${file.absolutePath}")
            }
        }
    }

    suspend fun release() {
        mutex.withLock {
            val currentHandle = handle
            if (currentHandle != 0L) {
                handle = 0L
                runCatching { WhisperBridge.nativeRelease(currentHandle) }
                    .onFailure { Log.w(TAG, "whisper nativeRelease failed", it) }
            }
        }
    }
}
