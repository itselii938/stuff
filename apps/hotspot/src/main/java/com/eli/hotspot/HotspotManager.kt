package com.eli.hotspot

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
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

                    val info = extractHotspotInfo(reservation)
                    if (info != null) {
                        callback.onStarted(info)
                    } else {
                        reservation.close()
                        this@HotspotManager.reservation = null
                        callback.onError(-1)
                    }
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

        val ip = getHotspotIpAddress() ?: "0.0.0.0"
        
        return if (ssid.isNotEmpty()) HotspotInfo(ssid, passphrase, ip) else null
    }

    private fun getHotspotIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            val interfaceList = interfaces.toList()
            
            // Priority 1: Known hotspot interface patterns
            val hotspotPatterns = listOf("ap", "softap", "swlan", "wigig")
            val hotspotInterfaces = interfaceList.filter { iface ->
                val name = iface.name.lowercase()
                hotspotPatterns.any { name.contains(it) } && iface.isUp && !iface.isLoopback
            }

            for (iface in hotspotInterfaces) {
                val ip = extractIpFromInterface(iface)
                if (ip != null) return ip
            }

            // Priority 2: Any non-loopback interface with private IP range
            for (iface in interfaceList) {
                if (iface.isLoopback || !iface.isUp) continue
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
            if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
            val ip = addr.hostAddress ?: ""
            // Remove IPv6 scope ID if present
            val cleanIp = ip.split('%')[0]
            if (addr.isSiteLocalAddress) {
                return cleanIp
            }
        }
        return null
    }
}
