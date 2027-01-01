package com.yilai.ai.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import com.yilai.ai.data.voice.WhisperEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Dictation through whisper.cpp. Records until the caller stops it or the input goes
 * quiet, then transcribes offline. No platform speech service and no Play services.
 */
object VoiceInput {

    private const val TAG = "VoiceInput"
    private const val SAMPLE_RATE = 16_000
    private const val SILENCE_AFTER_SPEECH_MS = 1_200L
    private const val MAX_RECORD_MS = 30_000L
    private const val NO_SPEECH_MS = 5_000L
    private const val SPEECH_RMS = 0.015

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var job: Job? = null
    @Volatile
    private var stopRequested = false

    fun listen(
        context: Context,
        onPartial: (String) -> Unit = {},
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            mainHandler.post { onError("Microphone access needed") }
            return
        }
        if (!WhisperEngine.hasModel(appContext)) {
            mainHandler.post { onError("Voice model not downloaded yet") }
            return
        }
        job?.cancel()
        stopRequested = false
        job = scope.launch {
            val pcm = runCatching { recordUntilSilence(appContext) }
                .onFailure { Log.w(TAG, "record failed", it) }
                .getOrNull()
            if (pcm == null || pcm.size < SAMPLE_RATE / 4) {
                mainHandler.post { onError("Didn't catch that") }
                return@launch
            }
            val text = WhisperEngine.transcribe(appContext, pcm).trim()
            mainHandler.post {
                if (text.isBlank()) onError("Didn't catch that") else onResult(text)
            }
        }
    }

    fun stop() {
        stopRequested = true
    }

    fun release() {
        stopRequested = true
        job?.cancel()
        job = null
    }

    /** Null when the clip never crossed the speech threshold, so whisper never sees silence. */
    private fun recordUntilSilence(context: Context): FloatArray? {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return null
        val bufferSize = maxOf(minBuffer, SAMPLE_RATE / 2 * 2)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            return null
        }
        val chunks = ArrayList<ShortArray>(64)
        var totalSamples = 0
        val startedAt = System.currentTimeMillis()
        var speechStarted = false
        var lastSpeechAt = startedAt

        try {
            recorder.startRecording()
            val buffer = ShortArray(bufferSize / 2)
            while (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                if (stopRequested) break
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue
                chunks.add(buffer.copyOf(read))
                totalSamples += read
                val rms = rms(buffer, read)
                val now = System.currentTimeMillis()
                if (rms >= SPEECH_RMS) {
                    speechStarted = true
                    lastSpeechAt = now
                }
                if (!speechStarted && now - startedAt >= NO_SPEECH_MS) break
                if (speechStarted && now - lastSpeechAt >= SILENCE_AFTER_SPEECH_MS) break
                if (now - startedAt >= MAX_RECORD_MS) break
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }

        if (!speechStarted) return null

        val out = FloatArray(totalSamples)
        var offset = 0
        for (chunk in chunks) {
            for (sample in chunk) {
                if (offset < out.size) {
                    out[offset++] = sample / 32768.0f
                }
            }
        }
        return if (offset == out.size) out else out.copyOf(offset)
    }

    private fun rms(buffer: ShortArray, read: Int): Float {
        if (read <= 0) return 0f
        var sum = 0.0
        for (i in 0 until read) {
            val v = buffer[i] / 32768.0
            sum += v * v
        }
        return sqrt(sum / read).toFloat()
    }
}
