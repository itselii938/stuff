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
import java.util.concurrent.TimeUnit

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
            val req = Request.Builder().url(app.bundleUrl).get().build()
            val zipBytes = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Bundle download failed (${resp.code}).")
                }
                val bytes = resp.body?.bytes() ?: error("Empty bundle download.")
                if (bytes.size > 24L * 1024L * 1024L) {
                    error("Bundle exceeds 24 MB limit.")
                }
                bytes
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
