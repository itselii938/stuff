package com.yilai.stuff.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.util.concurrent.atomic.AtomicBoolean

/** Watches for the device coming back online and drains the push mailbox when it does. */
object StuffConnectivityWatcher {

    @Volatile
    private var attached = false

    fun attach(context: Context) {
        if (attached) return
        attached = true
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        val online = AtomicBoolean(isOnline(cm))
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val wasOffline = !online.getAndSet(true)
                if (wasOffline) {
                    runCatching { StuffPush.postConnectivityRestored(appContext) }
                }
                runCatching { StuffPush.pollNow(appContext) }
            }

            override fun onLost(network: Network) {
                online.set(isOnline(cm))
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    private fun isOnline(cm: ConnectivityManager): Boolean {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
