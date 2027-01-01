package com.eli.appstore.data

import android.content.Context
import com.eli.appstore.R
import com.eli.appstore.domain.VerifiedAppEntry
import com.eli.appstore.domain.VerifiedCatalogDocument
import com.eli.appstore.domain.VerifiedCatalogVerifier
import com.eli.appstore.domain.VerifiedStoreConfig
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.sideload.SideloadedAppRecord
import com.yilai.stuff.core.sideload.StuffSideloadStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private const val MAX_BUNDLE_BYTES = 24L * 1024L * 1024L

class VerifiedStoreRepository(private val context: Context) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isProfileAllowed(): Boolean = StuffSideloadStore.isAllowedForActiveProfile(context)

    fun listInstalledVerified(): Map<String, SideloadedAppRecord> =
        StuffSideloadStore.listInstalled(context).associateBy { it.manifest.id }

    suspend fun fetchCatalog(
        catalogUrl: String = VerifiedStoreConfig.CATALOG_URL,
        pinnedKeys: List<String> = VerifiedStoreConfig.PINNED_ROOT_PUBLIC_KEYS_BASE64
    ): Result<VerifiedCatalogDocument> = withContext(Dispatchers.IO) {
        if (pinnedKeys.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Store verification keys are not configured yet.")
            )
        }
        runCatching {
            val req = Request.Builder().url(catalogUrl).get().build()
            val body = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Unable to reach verified store (${resp.code}).")
                }
                resp.body?.string().orEmpty()
            }
            VerifiedCatalogVerifier.parseAndVerifyCatalog(body, pinnedKeys).getOrThrow()
        }
    }

    suspend fun installOrUpdate(
        app: VerifiedAppEntry,
        catalog: VerifiedCatalogDocument
    ): Result<SideloadedAppRecord> = withContext(Dispatchers.IO) {
        if (!isProfileAllowed()) {
            return@withContext Result.failure(IllegalStateException("Guest profile cannot install sideloaded apps."))
        }
        runCatching {
            if (!app.bundleUrl.startsWith("https://", ignoreCase = true)) {
                error("Bundle URL must use HTTPS.")
            }
            val req = Request.Builder().url(app.bundleUrl).get().build()
            val zipBytes = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Bundle download failed (${resp.code}).")
                }
                val body = resp.body ?: error("Empty bundle download.")
                val contentLength = body.contentLength()
                if (contentLength > MAX_BUNDLE_BYTES) {
                    error("Bundle exceeds 24 MB limit.")
                }
                body.byteStream().use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_BUNDLE_BYTES) {
                            error("Bundle exceeds 24 MB limit.")
                        }
                        out.write(buf, 0, read)
                    }
                    if (total == 0L) error("Empty bundle download.")
                    out.toByteArray()
                }
            }
            VerifiedCatalogVerifier.verifyBundleForInstall(app, catalog, zipBytes).getOrThrow()
            val record = StuffSideloadStore.installWebBundleBytes(
                context = context,
                zipBytes = zipBytes,
                versionCode = app.versionCode,
                developerId = app.developerId,
                verifiedDeveloper = true
            ).getOrThrow()
            MiniAppRegistry.syncSideloaded(context, R.mipmap.ic_miniapp_appstore)
            record
        }
    }

    fun uninstall(appId: String): Boolean {
        val removed = StuffSideloadStore.uninstall(context, appId)
        if (removed) {
            MiniAppRegistry.syncSideloaded(context, R.mipmap.ic_miniapp_appstore)
        }
        return removed
    }

    fun openInstalled(appId: String) {
        MiniAppRegistry.syncSideloaded(context, R.mipmap.ic_miniapp_appstore)
        MiniAppWindowLauncher.launch(context, appId)
    }
}
