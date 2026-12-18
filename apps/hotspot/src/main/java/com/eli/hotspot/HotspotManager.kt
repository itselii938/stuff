package com.eli.hotspot

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.net.Inet4Address
import java.net.NetworkInterface

class HotspotManager(private val context: Context) {
    private val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    data class HotspotInfo(
        val ssid: String,
        val passphrase: String,
        val ipAddress: String
    )

    interface HotspotCallback {
        fun onStarted(info: HotspotInfo)
        fun onStopped()
        fun onError(error: Int)
    }

    @SuppressLint("MissingPermission")
    fun startHotspot(callback: HotspotCallback) {
        val handler = Handler(Looper.getMainLooper())
        
        // Note: Standard startLocalOnlyHotspot doesn't allow setting band in most cases
        // but we can try to use the SoftApConfiguration if the device supports it.
        // For now, we use the standard one and extract the band info.
        
        try {
            wifiManager.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) {
                    super.onStarted(reservation)
                    this@HotspotManager.reservation = reservation

                    val base = extractHotspotInfo(reservation)
                    if (base == null) {
                        reservation.close()
                        this@HotspotManager.reservation = null
                        callback.onError(-1)
                        return
                    }
                    awaitInterfaceIpAndNotify(base, callback)
                }

                override fun onStopped() {
                    super.onStopped()
                    reservation = null
                    callback.onStopped()
                }

                override fun onFailed(reason: Int) {
                    super.onFailed(reason)
                    callback.onError(reason)
                }
            }, handler)
        } catch (e: Exception) {
            Log.e("HotspotManager", "Failed to start LocalOnlyHotspot", e)
            callback.onError(-2)
        }
    }

    fun stopHotspot() {
        reservation?.close()
        reservation = null
    }

    private fun extractHotspotInfo(reservation: WifiManager.LocalOnlyHotspotReservation): HotspotInfo? {
        var ssid = ""
        var passphrase = ""

        val config = reservation.softApConfiguration
        if (config != null) {
            ssid = config.ssid ?: ""
            passphrase = config.passphrase ?: ""
        }

        if (ssid.startsWith("\"") && ssid.endsWith("\"")) {
            ssid = ssid.substring(1, ssid.length - 1)
        }

        val ip = getHotspotIpAddress() ?: "192.168.43.1"

        return if (ssid.isNotEmpty()) HotspotInfo(ssid, passphrase, ip) else null
    }

    private fun awaitInterfaceIpAndNotify(base: HotspotInfo, callback: HotspotCallback) {
        val main = Handler(Looper.getMainLooper())
        Thread({
            var resolved: String? = null
            for (attempt in 0 until 16) {
                if (reservation == null) return@Thread
                val ip = getSoftApInterfaceIp()
                if (ip != null) {
                    resolved = ip
                    break
                }
                Thread.sleep(150)
            }
            val finalIp = resolved ?: getHotspotIpAddress() ?: "192.168.43.1"
            main.post {
                if (reservation != null) {
                    callback.onStarted(base.copy(ipAddress = finalIp))
                }
            }
        }, "HotspotIpWaiter").start()
    }

    private fun getSoftApInterfaceIp(): String? {
        return runCatching {
            val hotspotPatterns = listOf("ap", "softap", "swlan", "wigig", "wlan1", "wlan2", "tether")
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (hotspotPatterns.any { name.contains(it) }) {
                    val ip = extractIpFromInterface(iface)
                    if (ip != null) return ip
                }
            }
            null
        }.getOrNull()
    }

    private fun getHotspotIpAddress(): String? {
        try {
            getSoftApInterfaceIp()?.let { return it }
            val interfaceList = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()

            // Priority 2: Any non-loopback non-wlan0 interface with private IPv4
            for (iface in interfaceList) {
                if (iface.isLoopback || !iface.isUp || iface.name.equals("wlan0", ignoreCase = true)) continue
                val ip = extractIpFromInterface(iface)
                if (ip != null) return ip
            }

            // Priority 3: Common Android defaults as fallback
            return "192.168.43.1"
        } catch (e: Exception) {
            Log.e("HotspotManager", "Error getting IP", e)
        }
        return null
    }

    private fun extractIpFromInterface(iface: NetworkInterface): String? {
        val addresses = iface.inetAddresses
        while (addresses.hasMoreElements()) {
            val addr = addresses.nextElement()
            if (addr !is Inet4Address || addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
            val cleanIp = addr.hostAddress?.split('%')?.get(0) ?: continue
            if (addr.isSiteLocalAddress) {
                return cleanIp
            }
        }
        return null
    }
}
