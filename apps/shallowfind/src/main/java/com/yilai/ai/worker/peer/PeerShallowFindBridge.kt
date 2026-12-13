package com.yilai.ai.worker.peer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Process
import android.util.Log
import com.yilai.ai.peer.IPeerInferenceService
import com.yilai.ai.peer.IPeerStreamCallback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Maintains an authenticated signature-checked Binder connection from `ShallowFind` to
 * `com.yilai.ai/.peer.PeerInferenceService`, keeping ShallowFind elevated during background
 * inference without duplicating native libraries or multi-GB model weights.
 */
class PeerShallowFindBridge(context: Context) {

    private val appContext = context.applicationContext
    private val bindMutex = Mutex()

    @Volatile private var service: IPeerInferenceService? = null
    @Volatile private var pendingBind: CompletableDeferred<IPeerInferenceService?>? = null
    @Volatile private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val iface = IPeerInferenceService.Stub.asInterface(binder)
            service = iface
            pendingBind?.complete(iface)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            pendingBind?.complete(null)
            pendingBind = null
        }

        override fun onBindingDied(name: ComponentName?) {
            service = null
            bound = false
            pendingBind?.complete(null)
            pendingBind = null
        }
    }

    private fun targetPackage(): String = appContext.packageName

    fun isShallowFindInstalled(): Boolean = true

    suspend fun getService(): IPeerInferenceService? {
        service?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        if (!isShallowFindInstalled()) return null

        return bindMutex.withLock {
            service?.takeIf { it.asBinder().isBinderAlive }?.let { return@withLock it }

            val deferred = CompletableDeferred<IPeerInferenceService?>()
            pendingBind = deferred

            val intent = Intent().apply {
                component = ComponentName(targetPackage(), PEER_SERVICE_CLASS)
            }
            val ok = runCatching {
                appContext.bindService(
                    intent,
                    connection,
                    Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT,
                )
            }.onFailure { t ->
                Log.w(TAG, "bindService failed", t)
            }.getOrDefault(false)

            if (!ok) {
                pendingBind = null
                return@withLock null
            }
            bound = true
            val resolved = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
            pendingBind = null
            resolved
        }
    }

    suspend fun fetchModelsSnapshot(): JSONObject? {
        val svc = getService() ?: return null
        return runCatching {
            val raw = svc.getModelsJson()
            JSONObject(raw)
        }.onFailure { t ->
            Log.w(TAG, "getModelsJson failed", t)
            if (t is android.os.DeadObjectException) {
                service = null
            }
        }.getOrNull()
    }

    suspend fun startInference(requestJson: String, callback: IPeerStreamCallback): Boolean {
        val svc = getService() ?: return false
        return runCatching {
            svc.startInference(requestJson, callback)
        }.onFailure { t ->
            Log.w(TAG, "startInference IPC failed", t)
            if (t is android.os.DeadObjectException) {
                service = null
            }
        }.getOrDefault(false)
    }

    suspend fun cancelInference(requestId: String) {
        val svc = service?.takeIf { it.asBinder().isBinderAlive } ?: return
        runCatching { svc.cancelInference(requestId) }
    }

    fun unbind() {
        if (bound) {
            runCatching { appContext.unbindService(connection) }
            bound = false
        }
        service = null
    }

    companion object {
        private const val TAG = "PeerShallowFindBridge"
        private const val SHALLOWFIND_PACKAGE = "com.yilai.ai"
        private const val PEER_SERVICE_CLASS = "com.yilai.ai.peer.PeerInferenceService"
        private const val BIND_TIMEOUT_MS = 4_000L
    }
}
