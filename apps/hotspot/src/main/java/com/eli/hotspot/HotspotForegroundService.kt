package com.eli.hotspot

import android.app.*
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.yilai.stuff.core.hotspot.HotspotActiveSession
import com.yilai.stuff.core.hotspot.HotspotNfcPayload
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class HotspotForegroundService : Service() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "hotspot"))
    }

    private lateinit var hotspotManager: HotspotManager
    private lateinit var upstreamResolver: UpstreamNetworkResolver
    private lateinit var clientRegistry: HotspotClientRegistry
    private lateinit var socksProxyServer: ProxyServer
    private lateinit var httpProxyServer: HttpProxyServer
    private lateinit var hostDnsServer: HostDnsServer
    private lateinit var bleManager: BleManager
    private val monitorExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private var monitorFuture: ScheduledFuture<*>? = null
    private val binder = LocalBinder()

    var hotspotInfo: HotspotManager.HotspotInfo? = null
        private set
    var isServiceRunning = false
        private set

    interface ServiceListener {
        fun onHotspotStatusChanged(running: Boolean, info: HotspotManager.HotspotInfo?)
        fun onClientsChanged(count: Int, names: List<String>)
        fun onError(error: Int)
    }

    var listener: ServiceListener? = null

    inner class LocalBinder : Binder() {
        fun getService(): HotspotForegroundService = this@HotspotForegroundService
    }

    override fun onCreate() {
        super.onCreate()
        hotspotManager = HotspotManager(this)
        bleManager = BleManager(this)
        upstreamResolver = UpstreamNetworkResolver(this)
        clientRegistry = HotspotClientRegistry { count, names ->
            if (isServiceRunning) {
                updateNotification()
                publishHotspotCapsule(count)
            }
            listener?.onClientsChanged(count, names)
        }

        socksProxyServer = ProxyServer(1080, upstreamResolver, clientRegistry)
        httpProxyServer = HttpProxyServer(
            port = 8080,
            upstream = upstreamResolver,
            registry = clientRegistry,
            hostNameProvider = { HotspotIdentity.name(this).ifBlank { "Stuff" } },
            hostIpProvider = { hotspotInfo?.ipAddress.orEmpty() }
        )
        hostDnsServer = HostDnsServer(5353, upstreamResolver, clientRegistry)

        bleManager.listener = object : BleManager.BleListener {
            override fun onConnectionRequest(device: BluetoothDevice, onResult: (Boolean) -> Unit) {
                showConnectionRequestNotification(device, onResult)
            }

            override fun onHostFound(device: BluetoothDevice, ssid: String?) {
                // Not used in service
            }
        }
    }

    private val pendingRequests = ConcurrentHashMap<String, (Boolean) -> Unit>()

    private fun showConnectionRequestNotification(device: BluetoothDevice, onResult: (Boolean) -> Unit) {
        val address = device.address
        pendingRequests[address] = onResult
        
        val allowIntent = Intent(this, HotspotForegroundService::class.java).apply {
            action = ACTION_ALLOW_CONNECT
            putExtra("device_address", address)
        }
        val denyIntent = Intent(this, HotspotForegroundService::class.java).apply {
            action = ACTION_DENY_CONNECT
            putExtra("device_address", address)
        }

        // Use address hash as request code to avoid intent collisions for different devices
        val requestCode = address.hashCode()
        val allowPending = PendingIntent.getService(this, requestCode, allowIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val denyPending = PendingIntent.getService(this, requestCode + 1, denyIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.connection_request_title))
            .setContentText(getString(R.string.connection_request_content, address))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .addAction(android.R.drawable.checkbox_on_background, getString(R.string.allow), allowPending)
            .addAction(android.R.drawable.ic_delete, getString(R.string.deny), denyPending)
            .setDeleteIntent(denyPending) // Auto-deny if notification is dismissed to prevent memory leaks
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        val manager = getSystemService(NotificationManager::class.java)
        // Use hash as notification ID to show multiple notifications if needed
        manager.notify(NOTIFICATION_ID_REQUEST + requestCode, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val address = intent?.getStringExtra("device_address")
        
        when (action) {
            ACTION_START -> {
                startHotspotAndProxy()
            }
            ACTION_STOP -> {
                stopHotspotAndProxy()
                stopSelf()
            }
            ACTION_TOGGLE -> {
                if (isServiceRunning) {
                    stopHotspotAndProxy()
                    stopSelf()
                } else {
                    startHotspotAndProxy()
                }
            }
            ACTION_ALLOW_CONNECT -> {
                address?.let {
                    pendingRequests.remove(it)?.invoke(true)
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.cancel(NOTIFICATION_ID_REQUEST + it.hashCode())
                }
            }
            ACTION_DENY_CONNECT -> {
                address?.let {
                    pendingRequests.remove(it)?.invoke(false)
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.cancel(NOTIFICATION_ID_REQUEST + it.hashCode())
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startHotspotAndProxy() {
        if (isServiceRunning) {
            listener?.onHotspotStatusChanged(true, hotspotInfo)
            return
        }
        isServiceRunning = true
        publishHotspotState(true)
        createNotificationChannel()
        
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        
        startForeground(NOTIFICATION_ID, createNotification(null), type)

        hotspotManager.startHotspot(object : HotspotManager.HotspotCallback {
            override fun onStarted(info: HotspotManager.HotspotInfo) {
                hotspotInfo = info
                socksProxyServer.start()
                httpProxyServer.start()
                hostDnsServer.start()
                bleManager.startAdvertising(info)
                HotspotActiveSession.set(
                    this@HotspotForegroundService,
                    HotspotNfcPayload(
                        ssid = info.ssid,
                        passphrase = info.passphrase,
                        hostIp = info.ipAddress,
                        name = HotspotIdentity.name(this@HotspotForegroundService).ifBlank { info.ssid }
                    )
                )
                startClientMonitor()
                updateNotification()
                listener?.onHotspotStatusChanged(true, info)
            }

            override fun onStopped() {
                isServiceRunning = false
                hotspotInfo = null
                stopClientMonitor()
                clientRegistry.clear()
                HotspotActiveSession.clear(this@HotspotForegroundService)
                publishHotspotState(false)
                socksProxyServer.stop()
                httpProxyServer.stop()
                hostDnsServer.stop()
                bleManager.stopAdvertising()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                listener?.onHotspotStatusChanged(false, null)
            }

            override fun onError(error: Int) {
                isServiceRunning = false
                listener?.onError(error)
                stopHotspotAndProxy()
                stopSelf()
            }
        })
    }

    private fun stopHotspotAndProxy() {
        stopClientMonitor()
        hotspotManager.stopHotspot()
        socksProxyServer.stop()
        httpProxyServer.stop()
        hostDnsServer.stop()
        bleManager.stopAdvertising()
        clientRegistry.clear()
        HotspotActiveSession.clear(this)
        isServiceRunning = false
        hotspotInfo = null
        publishHotspotState(false)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        listener?.onHotspotStatusChanged(false, null)
    }

    private fun startClientMonitor() {
        stopClientMonitor()
        monitorFuture = monitorExecutor.scheduleWithFixedDelay({
            clientRegistry.pruneStale()
            val arpPeers = readSoftApArpPeers()
            if (arpPeers.isNotEmpty()) {
                clientRegistry.syncArpPeers(arpPeers)
            }
        }, 4, 5, TimeUnit.SECONDS)
    }

    private fun stopClientMonitor() {
        monitorFuture?.cancel(true)
        monitorFuture = null
    }

    private fun readSoftApArpPeers(): Set<String> {
        val hostIp = hotspotInfo?.ipAddress.orEmpty()
        val prefix = hostIp.substringBeforeLast('.', "")
        if (prefix.isBlank()) return emptySet()
        return runCatching {
            val file = File("/proc/net/arp")
            if (!file.canRead()) return emptySet()
            file.readLines().drop(1).mapNotNull { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size < 4) return@mapNotNull null
                val ip = cols[0]
                val flags = cols[2]
                if (flags != "0x0" && ip.startsWith("$prefix.") && ip != hostIp) ip else null
            }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun publishHotspotState(running: Boolean) {
        runCatching {
            val file = java.io.File(applicationContext.filesDir, STATE_FILE_NAME)
            file.writeText(if (running) "1" else "0")
        }
        runCatching {
            val broadcast = Intent(ACTION_STATE_CHANGED).apply {
                setPackage(packageName)
                putExtra(EXTRA_RUNNING, running)
            }
            sendBroadcast(broadcast)
        }
        if (running) {
            publishHotspotCapsule(getActiveClientCount())
        } else {
            com.yilai.stuff.core.StuffLiveCapsuleStore.remove(this, "hotspot")
        }
    }

    private fun publishHotspotCapsule(clients: Int) {
        val name = HotspotIdentity.name(this).ifBlank { "Hotspot" }
        com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
            this,
            com.yilai.stuff.core.StuffLiveCapsule(
                id = "hotspot",
                appId = "hotspot",
                priority = 30,
                title = name,
                subtitle = clientSummary(clients),
                badgeText = "$clients",
                iconKey = "hotspot",
                accentArgb = 0xFF2DD4BF,
                actions = listOf(
                    com.yilai.stuff.core.StuffCapsuleAction(
                        id = "hotspot_stop",
                        label = "Stop",
                        iconKey = "stop",
                        serviceClass = HotspotForegroundService::class.java.name,
                        action = ACTION_STOP
                    )
                )
            )
        )
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hotspot",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun clientSummary(count: Int): String = when {
        count <= 0 -> "No phones connected"
        count == 1 -> "1 phone connected"
        else -> "$count phones connected"
    }

    private fun updateNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, createNotification())
    }

    private fun createNotification(content: String? = null): Notification {
        val pendingIntent = Intent(this, MainActivity::class.java).let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        
        val stopIntent = Intent(this, HotspotForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE)

        val count = getActiveClientCount()
        val text = content ?: if (hotspotInfo != null) {
            "${hotspotInfo?.ssid}, ${clientSummary(count).replaceFirstChar { it.lowercase() }}"
        } else {
            "Hotspot is active"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Hotspot active")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop hotspot", stopPending)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        stopHotspotAndProxy()
        monitorExecutor.shutdownNow()
        super.onDestroy()
    }

    fun getActiveClientCount(): Int = clientRegistry.count()

    fun getConnectedClientNames(): List<String> = clientRegistry.clientNames()

    companion object {
        const val ACTION_START = "com.yilai.hotspot.START"
        const val ACTION_STOP = "com.yilai.hotspot.STOP"
        const val ACTION_TOGGLE = "com.yilai.hotspot.TOGGLE"
        const val ACTION_STATE_CHANGED = "com.yilai.hotspot.STATE_CHANGED"
        const val EXTRA_RUNNING = "running"
        const val STATE_FILE_NAME = "stuff_hotspot_state.txt"
        const val ACTION_ALLOW_CONNECT = "com.yilai.hotspot.ALLOW"
        const val ACTION_DENY_CONNECT = "com.yilai.hotspot.DENY"
        private const val NOTIFICATION_ID = 1
        private const val NOTIFICATION_ID_REQUEST = 1000
        private const val CHANNEL_ID = "hotspot_channel"
    }
}
