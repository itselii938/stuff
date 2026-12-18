package com.eli.hotspot

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Picks the host phone's active internet-capable upstream network (preferring cellular, then
 * validated non-VPN Wi-Fi) so proxy sockets bypass local-only hotspot routing.
 */
class UpstreamNetworkResolver(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun selectUpstreamNetwork(): Network? {
        val manager = cm ?: return null
        @Suppress("DEPRECATION")
        val all = manager.allNetworks
        var bestCell: Network? = null
        var bestWifi: Network? = null
        var bestOther: Network? = null
        for (net in all) {
            val caps = manager.getNetworkCapabilities(net) ?: continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                    if (validated) return net
                    if (bestCell == null) bestCell = net
                }
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                    if (validated && bestWifi == null) bestWifi = net
                }
                validated -> {
                    if (bestOther == null) bestOther = net
                }
            }
        }
        return bestWifi ?: bestOther ?: bestCell ?: manager.activeNetwork
    }

    fun openSocket(host: String, port: Int, connectTimeoutMs: Int = 10_000): Socket {
        val net = selectUpstreamNetwork()
        val sock = Socket()
        if (net != null) {
            runCatching { net.bindSocket(sock) }
            val resolved = runCatching { net.getAllByName(host).firstOrNull() }.getOrNull()
            if (resolved != null) {
                sock.connect(InetSocketAddress(resolved, port), connectTimeoutMs)
                return sock
            }
        }
        sock.connect(InetSocketAddress(host, port), connectTimeoutMs)
        return sock
    }

    fun openDatagramSocket(): DatagramSocket {
        val sock = DatagramSocket()
        selectUpstreamNetwork()?.let { net ->
            runCatching { net.bindSocket(sock) }
        }
        return sock
    }

    fun resolveHostAddress(host: String): InetAddress? {
        val net = selectUpstreamNetwork()
        if (net != null) {
            val resolved = runCatching { net.getAllByName(host).firstOrNull() }.getOrNull()
            if (resolved != null) return resolved
        }
        return runCatching { InetAddress.getByName(host) }.getOrNull()
    }
}
