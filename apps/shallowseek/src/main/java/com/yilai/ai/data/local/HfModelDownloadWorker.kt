package com.yilai.ai.data.local

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.yilai.ai.R
import com.yilai.ai.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Resumable Hugging Face model downloader running under WorkManager + `dataSync` foreground service.
 *
 * Handles:
 * - Manual HTTP 301/302/303/307/308 redirects, stripping `Authorization` on cross-host CDNs
 * - Fresh URL resolution on every resume so signed LFS/Xet CDN URLs never expire mid-transfer
 * - HTTP 206 append vs 200 restart vs ETag mismatch reset vs 416 already-complete handling
 * - Usable disk space guard (+512 MB reserve) and full-file SHA-256 verification before rename
 * - HTML error payload guard + safe `.part` flush on pause/cancellation/stop
 */
class HfModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    internal sealed interface TransferOutcome {
        data class Success(val finalFile: File) : TransferOutcome
        data object Retry : TransferOutcome
        data class Failure(val errorMessage: String) : TransferOutcome
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelId = inputData.getString(KEY_MODEL_ID)?.trim().orEmpty()
        if (modelId.isEmpty()) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to "Missing model ID"))
        }

        val modelStore = ModelStoreRepository(applicationContext)
        val settingsRepo = SettingsRepository(applicationContext)
        val spec = modelStore.getSpecById(modelId)
            ?: return@withContext Result.failure(workDataOf(KEY_MODEL_ID to modelId, KEY_ERROR to "Unknown model: $modelId"))

        val hfBaseUrl = LocalModelCatalog.normalizeHfBaseUrl(
            inputData.getString(KEY_HF_BASE_URL) ?: settingsRepo.hfBaseUrl.first(),
        )
        val hfToken = settingsRepo.hfToken.first().trim().takeIf { it.isNotEmpty() }

        val notifId = NOTIF_ID_BASE + (abs(modelId.hashCode()) % 1000)
        ensureNotificationChannel()
        runCatching { setForeground(buildForegroundInfo(notifId, spec.displayName, "Starting download...", 0, true)) }

        when (
            val outcome = executeResumableTransfer(
                modelStore = modelStore,
                initialSpec = spec,
                hfBaseUrl = hfBaseUrl,
                hfToken = hfToken,
                runAttemptCount = runAttemptCount,
                isStopped = { isStopped },
                onProgress = { downloaded, total, percent, stage ->
                    setProgress(
                        workDataOf(
                            KEY_MODEL_ID to modelId,
                            KEY_DOWNLOADED_BYTES to downloaded,
                            KEY_TOTAL_BYTES to total,
                            KEY_PERCENT to percent,
                            KEY_STAGE to stage,
                        ),
                    )
                    val statusLine = when (stage) {
                        "verifying" -> "Verifying SHA-256 checksum..."
                        else -> if (total > 0L) {
                            "${DownloadValidator.formatBytes(downloaded)} / ${DownloadValidator.formatBytes(total)} ($percent%)"
                        } else {
                            "${DownloadValidator.formatBytes(downloaded)} downloaded"
                        }
                    }
                    runCatching {
                        setForeground(
                            buildForegroundInfo(
                                notifId,
                                spec.displayName,
                                statusLine,
                                percent,
                                stage == "verifying" || total <= 0L,
                            ),
                        )
                    }
                },
            )
        ) {
            is TransferOutcome.Success -> {
                val len = outcome.finalFile.length()
                LocalInferenceRuntime.notifyWorkerModelsChanged(applicationContext)
                Result.success(
                    workDataOf(
                        KEY_MODEL_ID to modelId,
                        KEY_DOWNLOADED_BYTES to len,
                        KEY_TOTAL_BYTES to len,
                        KEY_PERCENT to 100,
                        KEY_STAGE to "done",
                    ),
                )
            }
            TransferOutcome.Retry -> Result.retry()
            is TransferOutcome.Failure -> Result.failure(
                workDataOf(KEY_MODEL_ID to modelId, KEY_ERROR to outcome.errorMessage),
            )
        }
    }

    private fun ensureNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Local Model Downloads",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Background progress while downloading local AI models"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundInfo(
        notificationId: Int,
        modelName: String,
        contentText: String,
        percent: Int,
        indeterminate: Boolean,
    ): ForegroundInfo {
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_miniapp_shallowseek)
            .setContentTitle("Downloading $modelName")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .addAction(0, "Pause", cancelIntent)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notif)
        }
    }

    companion object {
        const val KEY_MODEL_ID = "model_id"
        const val KEY_HF_BASE_URL = "hf_base_url"
        const val KEY_ERROR = "error"
        const val KEY_DOWNLOADED_BYTES = "downloaded_bytes"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_PERCENT = "percent"
        const val KEY_STAGE = "stage"

        const val TAG_ALL_DOWNLOADS = "hf_model_download"
        private const val CHANNEL_ID = "shallowseek_model_downloads"
        private const val NOTIF_ID_BASE = 7400
        private const val MAX_REDIRECTS = 10

        fun workNameFor(modelId: String): String = "hf_model_download_$modelId"

        fun enqueueDownload(
            context: Context,
            spec: LocalModelSpec,
            hfBaseUrl: String,
            wifiOnly: Boolean,
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresStorageNotLow(true)
                .build()

            val request = OneTimeWorkRequestBuilder<HfModelDownloadWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .addTag(TAG_ALL_DOWNLOADS)
                .addTag("model_${spec.id}")
                .setInputData(
                    Data.Builder()
                        .putString(KEY_MODEL_ID, spec.id)
                        .putString(KEY_HF_BASE_URL, hfBaseUrl)
                        .build(),
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                workNameFor(spec.id),
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun pauseDownload(context: Context, modelId: String) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workNameFor(modelId))
        }

        fun observeAllDownloads(context: Context): Flow<List<WorkInfo>> =
            WorkManager.getInstance(context.applicationContext).getWorkInfosByTagFlow(TAG_ALL_DOWNLOADS)

        internal suspend fun executeResumableTransfer(
            modelStore: ModelStoreRepository,
            initialSpec: LocalModelSpec,
            hfBaseUrl: String,
            hfToken: String?,
            runAttemptCount: Int = 0,
            minValidSizeBytes: Long = 1024L,
            safetyReserveBytes: Long = DownloadValidator.DEFAULT_SAFETY_RESERVE_BYTES,
            isStopped: () -> Boolean = { false },
            onProgress: suspend (downloaded: Long, total: Long, percent: Int, stage: String) -> Unit = { _, _, _, _ -> },
        ): TransferOutcome {
            var spec = initialSpec
            if (spec.sha256.isNullOrBlank() && spec.directUrl.isNullOrBlank() && !spec.isLocalImport) {
                modelStore.fetchHfRepoModels(spec.repoId, spec.revision, hfBaseUrl, hfToken)
                    .getOrNull()
                    ?.firstOrNull { it.fileName == spec.fileName }
                    ?.let { discovered ->
                        spec = spec.copy(
                            expectedBytes = discovered.expectedBytes.takeIf { it > 0L } ?: spec.expectedBytes,
                            sha256 = discovered.sha256 ?: spec.sha256,
                        )
                        modelStore.upsertSpec(spec)
                    }
            }

            val initialUrl = spec.resolveDownloadUrl(hfBaseUrl)
                ?: return TransferOutcome.Failure("Invalid download URL")

            val finalFile = modelStore.modelFileFor(spec)
            val partFile = modelStore.partFileFor(spec)
            val sidecar = modelStore.readSidecar(spec)
            var existingBytes = if (partFile.isFile) partFile.length() else 0L
            var expectedTotal = maxOf(spec.expectedBytes, sidecar?.totalBytes ?: 0L)
            val expectedSha = spec.sha256 ?: sidecar?.expectedSha256

            if (!DownloadValidator.hasEnoughStorage(
                    modelStore.getUsableFreeBytes(),
                    expectedTotal,
                    existingBytes,
                    safetyReserveBytes,
                )
            ) {
                return TransferOutcome.Failure("Insufficient free storage. Keep at least 512 MB spare above model size.")
            }

            val openResult = openWithSafeRedirects(initialUrl, hfToken, existingBytes)
            if (openResult.isFailure) {
                val err = openResult.exceptionOrNull()
                return if (isTransientNetworkError(err) && runAttemptCount < 3) {
                    TransferOutcome.Retry
                } else {
                    TransferOutcome.Failure(err?.message ?: "Connection failed")
                }
            }

            val conn = openResult.getOrThrow()
            try {
                val code = conn.responseCode
                val contentRange = conn.getHeaderField("Content-Range")
                val contentLength = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                val responseEtag = conn.getHeaderField("ETag")

                val check = DownloadValidator.validateResumeResponse(
                    httpCode = code,
                    contentRangeHeader = contentRange,
                    contentLengthHeader = contentLength,
                    responseEtag = responseEtag,
                    savedEtag = sidecar?.etag,
                    existingPartBytes = existingBytes,
                    knownExpectedBytes = expectedTotal,
                )

                expectedTotal = check.totalExpectedBytes.coerceAtLeast(expectedTotal)
                if (check.action == RangeAction.ERROR) {
                    return TransferOutcome.Failure(check.errorMessage)
                }

                if (check.action == RangeAction.RESTART_FULL) {
                    partFile.delete()
                    existingBytes = 0L
                }

                modelStore.writeSidecar(
                    spec,
                    DownloadSidecarMeta(
                        modelId = spec.id,
                        etag = responseEtag ?: sidecar?.etag,
                        totalBytes = expectedTotal,
                        expectedSha256 = expectedSha,
                        resolvedFromUrl = initialUrl,
                    ),
                )

                if (check.action != RangeAction.ALREADY_COMPLETE) {
                    if (!DownloadValidator.hasEnoughStorage(
                            modelStore.getUsableFreeBytes(),
                            expectedTotal,
                            existingBytes,
                            safetyReserveBytes,
                        )
                    ) {
                        return TransferOutcome.Failure("Insufficient storage for ${DownloadValidator.formatBytes(expectedTotal)}.")
                    }

                    val appendMode = check.action == RangeAction.APPEND_PARTIAL && existingBytes > 0L
                    val out = FileOutputStream(partFile, appendMode)
                    var downloaded = existingBytes
                    var lastUiUpdateMs = 0L
                    var checkedHead = existingBytes > 0L

                    try {
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(1024 * 128)
                            while (!isStopped()) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (!checkedHead) {
                                    checkedHead = true
                                    val sample = buffer.copyOf(minOf(read, 256))
                                    if (DownloadValidator.looksLikeHtmlOrErrorPayload(sample)) {
                                        throw IllegalStateException("Server returned HTML/JSON error instead of model weights.")
                                    }
                                    if (spec.modelFormat() == LocalModelFormat.GGUF && !DownloadValidator.isValidGgufHeader(sample)) {
                                        throw IllegalStateException("Downloaded file is not a valid GGUF model (missing GGUF magic header).")
                                    }
                                }
                                out.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (now - lastUiUpdateMs >= 400L) {
                                    lastUiUpdateMs = now
                                    val pct = if (expectedTotal > 0L) ((downloaded * 100L) / expectedTotal).toInt().coerceIn(0, 99) else 0
                                    onProgress(downloaded, expectedTotal, pct, "downloading")
                                    modelStore.notifyFilesChanged()
                                }
                            }
                        }
                        out.flush()
                        out.fd.sync()
                    } catch (ce: CancellationException) {
                        runCatching {
                            out.flush()
                            out.fd.sync()
                        }
                        modelStore.notifyFilesChanged()
                        throw ce
                    } catch (t: Throwable) {
                        runCatching {
                            out.flush()
                            out.fd.sync()
                        }
                        modelStore.notifyFilesChanged()
                        return if (isTransientNetworkError(t) && runAttemptCount < 4) {
                            TransferOutcome.Retry
                        } else {
                            TransferOutcome.Failure(t.message ?: "Download interrupted")
                        }
                    } finally {
                        runCatching { out.close() }
                    }

                    if (isStopped()) {
                        modelStore.notifyFilesChanged()
                        return TransferOutcome.Failure("Paused")
                    }
                }

                val partLen = partFile.length()
                if (partLen < minValidSizeBytes || (expectedTotal > 0L && partLen < expectedTotal)) {
                    return TransferOutcome.Retry
                }

                if (spec.modelFormat() == LocalModelFormat.GGUF && !DownloadValidator.isValidGgufFile(partFile)) {
                    partFile.delete()
                    modelStore.sidecarFileFor(spec).delete()
                    modelStore.notifyFilesChanged()
                    return TransferOutcome.Failure("Downloaded file is not a valid GGUF binary (missing GGUF header).")
                }

                if (!expectedSha.isNullOrBlank()) {
                    onProgress(partLen, maxOf(expectedTotal, partLen), 99, "verifying")
                    val actualSha = computeSha256Hex(partFile, isStopped)
                    if (!DownloadValidator.verifySha256Hex(actualSha, expectedSha)) {
                        partFile.delete()
                        modelStore.sidecarFileFor(spec).delete()
                        modelStore.notifyFilesChanged()
                        return TransferOutcome.Failure("SHA-256 verification failed. Corrupted partial file removed.")
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    return TransferOutcome.Failure("Failed to move model into private storage.")
                }
                modelStore.sidecarFileFor(spec).delete()
                modelStore.refreshCapabilitiesFromDisk(spec.id)
                modelStore.notifyFilesChanged()

                return TransferOutcome.Success(finalFile)
            } finally {
                conn.disconnect()
            }
        }

        internal fun openWithSafeRedirects(
            startUrl: String,
            hfToken: String?,
            rangeOffset: Long,
        ): kotlin.Result<HttpURLConnection> = runCatching {
            val originHost = runCatching { URL(startUrl).host }.getOrNull()
            var currentUrl = startUrl
            var hops = 0
            while (hops < MAX_REDIRECTS) {
                val targetUrl = URL(currentUrl)
                val conn = (targetUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("Accept-Encoding", "identity")
                    if (rangeOffset > 0L) {
                        setRequestProperty("Range", "bytes=$rangeOffset-")
                    }
                    if (!hfToken.isNullOrBlank() && DownloadValidator.shouldForwardAuthHeader(originHost, targetUrl.host)) {
                        setRequestProperty("Authorization", "Bearer $hfToken")
                    }
                }
                val code = conn.responseCode
                if (DownloadValidator.isRedirectStatus(code)) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) {
                        throw IllegalStateException("HTTP $code redirect missing Location header")
                    }
                    currentUrl = URL(targetUrl, location).toString()
                    hops++
                    continue
                }
                return@runCatching conn
            }
            throw IllegalStateException("Too many redirects ($MAX_REDIRECTS) while resolving model URL")
        }

        private fun computeSha256Hex(file: File, isStopped: () -> Boolean): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1024 * 1024)
            FileInputStream(file).use { input ->
                while (!isStopped()) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        private fun isTransientNetworkError(t: Throwable?): Boolean {
            val msg = t?.message?.lowercase().orEmpty()
            return t is java.io.IOException &&
                !msg.contains("http 401") &&
                !msg.contains("http 403") &&
                !msg.contains("http 404")
        }
    }
}
