package com.yilai.ai.data.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Fetches the whisper.cpp ggml model straight from the public whisper.cpp repo. */
object WhisperModelDownloader {

    private const val TAG = "WhisperModelDownload"
    private const val URL =
        "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en-q5_1.bin"
    private const val MIN_VALID_BYTES = 40L * 1024 * 1024

    data class State(
        val running: Boolean = false,
        val progress: Float = 0f,
        val ready: Boolean = false,
        val error: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    @Volatile
    private var job: Job? = null

    fun refresh(context: Context) {
        _state.value = _state.value.copy(ready = WhisperEngine.hasModel(context))
    }

    fun start(context: Context) {
        if (job?.isActive == true) return
        val appContext = context.applicationContext
        job = scope.launch {
            _state.value = State(running = true)
            val target = WhisperEngine.modelFile(appContext)
            val part = File(target.parentFile, target.name + ".part")
            runCatching {
                part.delete()
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(URL).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15_000
                        readTimeout = 30_000
                    }
                    conn.connect()
                    val code = conn.responseCode
                    if (code !in 200..299) error("HTTP $code")
                    val total = conn.contentLengthLong
                    conn.inputStream.use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var written = 0L
                            var lastTick = 0L
                            while (currentCoroutineContext().isActive) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                written += read
                                val now = System.currentTimeMillis()
                                if (now - lastTick > 400) {
                                    lastTick = now
                                    _state.value = _state.value.copy(
                                        progress = if (total > 0) written.toFloat() / total.toFloat() else 0f
                                    )
                                }
                            }
                            if (!currentCoroutineContext().isActive) error("Download cancelled")
                            if (written < MIN_VALID_BYTES) error("Download too small")
                        }
                    }
                } finally {
                    conn?.disconnect()
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) error("Could not move model into place")
            }.onFailure {
                Log.w(TAG, "download failed", it)
                part.delete()
                _state.value = State(running = false, ready = WhisperEngine.hasModel(appContext), error = it.message ?: "Download failed")
            }.onSuccess {
                _state.value = State(running = false, progress = 1f, ready = true)
            }
        }
    }
}
