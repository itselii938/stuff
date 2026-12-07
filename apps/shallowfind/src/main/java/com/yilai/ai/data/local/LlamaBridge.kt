package com.yilai.ai.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
data class GgufProbeInfo(
    val ok: Boolean = false,
    val error: String = "",
    val desc: String = "",
    val nCtxTrain: Int = 0,
    val nParams: Long = 0L,
    val modelBytes: Long = 0L,
    val hasDecoder: Boolean = true,
    val explicitTemplate: Boolean = false,
    val supportsThinking: Boolean = false,
    val supportsTools: Boolean = false,
)

@Serializable
data class GgufLoadedInfo(
    val desc: String = "",
    val actualCtx: Int = 0,
    val nCtxTrain: Int = 0,
    val nBatch: Int = 0,
    val nUbatch: Int = 0,
    val nThreads: Int = 0,
    val mmap: Boolean = true,
    val kvK: String = "f16",
    val kvV: String = "f16",
    val supportsThinking: Boolean = false,
    val supportsTools: Boolean = false,
)

object LlamaBridge {
    interface StreamCallback {
        fun onDelta(thinkingUtf8: ByteArray, contentUtf8: ByteArray)
    }

    private val libraryLoaded = AtomicBoolean(false)
    private val backendInitialized = AtomicBoolean(false)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun ensureInitialized(context: Context?) {
        if (libraryLoaded.compareAndSet(false, true)) {
            try {
                System.loadLibrary("shallowfind_llama")
            } catch (t: Throwable) {
                libraryLoaded.set(false)
                throw t
            }
        }
        if (backendInitialized.compareAndSet(false, true)) {
            val libDir = context?.applicationInfo?.nativeLibraryDir.orEmpty()
            nativeInitBackend(libDir)
        }
    }

    fun getLastError(): String {
        if (!libraryLoaded.get()) return ""
        return runCatching { nativeGetLastError().decodeToString() }.getOrDefault("")
    }

    fun getBackendInfo(context: Context?): String {
        ensureInitialized(context)
        return runCatching { nativeGetBackendInfo().decodeToString() }.getOrDefault("")
    }

    fun probeModel(context: Context?, modelPath: String): GgufProbeInfo {
        ensureInitialized(context)
        val raw = nativeProbeModel(modelPath.encodeToByteArray()).decodeToString()
        if (raw.isBlank()) {
            return GgufProbeInfo(ok = false, error = getLastError().ifBlank { "Probe returned empty output" })
        }
        return runCatching { json.decodeFromString(GgufProbeInfo.serializer(), raw) }
            .getOrElse { GgufProbeInfo(ok = false, error = "Invalid probe metadata: ${it.message}") }
    }

    fun loadModel(
        context: Context?,
        modelPath: String,
        requestedCtx: Int,
        nBatch: Int,
        nUbatch: Int,
        nThreads: Int,
        useMmap: Boolean,
        useQ8Kv: Boolean,
    ): GgufLoadedInfo {
        ensureInitialized(context)
        val raw = nativeLoadModel(
            modelPathUtf8 = modelPath.encodeToByteArray(),
            requestedCtx = requestedCtx,
            nBatch = nBatch,
            nUbatch = nUbatch,
            nThreads = nThreads,
            useMmap = useMmap,
            useQ8Kv = useQ8Kv,
        ).decodeToString()
        if (raw.isBlank()) {
            val err = getLastError().ifBlank { "Unable to load GGUF model" }
            throw IllegalStateException(err)
        }
        return json.decodeFromString(GgufLoadedInfo.serializer(), raw)
    }

    fun generateStream(
        roles: Array<String>,
        contentsUtf8: Array<ByteArray>,
        enableThinking: Boolean,
        temperature: Float,
        maxOutputTokens: Int,
        callback: StreamCallback,
    ): Int {
        if (!libraryLoaded.get()) return -1
        return nativeGenerateStream(
            roles = roles,
            contentsUtf8 = contentsUtf8,
            enableThinking = enableThinking,
            temperature = temperature,
            maxOutputTokens = maxOutputTokens,
            callback = callback,
        )
    }

    fun cancelGeneration() {
        if (libraryLoaded.get()) {
            nativeCancelGeneration()
        }
    }

    fun unloadModel() {
        if (libraryLoaded.get()) {
            nativeUnloadModel()
        }
    }

    private external fun nativeInitBackend(nativeLibDir: String)
    private external fun nativeGetLastError(): ByteArray
    private external fun nativeGetBackendInfo(): ByteArray
    private external fun nativeProbeModel(modelPathUtf8: ByteArray): ByteArray
    private external fun nativeLoadModel(
        modelPathUtf8: ByteArray,
        requestedCtx: Int,
        nBatch: Int,
        nUbatch: Int,
        nThreads: Int,
        useMmap: Boolean,
        useQ8Kv: Boolean,
    ): ByteArray
    private external fun nativeGetLoadedInfo(): ByteArray
    private external fun nativeGenerateStream(
        roles: Array<String>,
        contentsUtf8: Array<ByteArray>,
        enableThinking: Boolean,
        temperature: Float,
        maxOutputTokens: Int,
        callback: StreamCallback,
    ): Int
    private external fun nativeCancelGeneration()
    private external fun nativeUnloadModel()
}
