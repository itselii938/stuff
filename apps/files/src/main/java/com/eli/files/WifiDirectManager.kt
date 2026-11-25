package com.eli.files

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

class WifiDirectManager(
    private val context: Context,
    private val onPeersChanged: (List<WifiP2pDevice>) -> Unit,
    private val onConnectionInfo: (WifiP2pInfo) -> Unit,
) {
    private val manager: WifiP2pManager? = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel: WifiP2pManager.Channel? = manager?.initialize(context, Looper.getMainLooper(), null)
    
    private val peersMap = mutableMapOf<String, WifiP2pDevice>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    // Do nothing, we rely on DNS-SD for filtered peer discovery
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val p2pInfo = IntentCompat.getParcelableExtra(intent, WifiP2pManager.EXTRA_WIFI_P2P_INFO, WifiP2pInfo::class.java)
                    p2pInfo?.let { onConnectionInfo(it) }
                }
            }
        }
    }

    init {
        val intentFilter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, receiver, intentFilter, ContextCompat.RECEIVER_EXPORTED)
    }

    fun unregister() {
        try {
            context.unregisterReceiver(receiver)
        } catch (e: Exception) {
            Log.e("WifiDirect", "Error unregistering receiver", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun broadcastLocalService() {
        val m = manager ?: return
        val c = channel ?: return
        
        val record = mapOf("listenport" to "8888", "app" to "files")
        val serviceInfo = WifiP2pDnsSdServiceInfo.newInstance("_filesapp", "_tcp", record)
        
        m.clearLocalServices(c, object: WifiP2pManager.ActionListener {
            override fun onSuccess() {
                m.addLocalService(c, serviceInfo, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        Log.d("WifiDirect", "Added local service")
                    }
                    override fun onFailure(reason: Int) {
                        Log.e("WifiDirect", "Failed to add local service: $reason")
                    }
                })
            }
            override fun onFailure(reason: Int) {}
        })
    }

    @SuppressLint("MissingPermission")
    fun startServiceDiscovery() {
        val m = manager ?: return
        val c = channel ?: return
        
        peersMap.clear()
        
        val recordListener = WifiP2pManager.DnsSdTxtRecordListener { _, _, _ -> }

        val serviceListener = WifiP2pManager.DnsSdServiceResponseListener { instanceName, _, srcDevice ->
            if (instanceName == "_filesapp") {
                peersMap[srcDevice.deviceAddress] = srcDevice
                onPeersChanged(peersMap.values.toList())
            }
        }

        m.setDnsSdResponseListeners(c, serviceListener, recordListener)

        m.clearServiceRequests(c, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                val serviceRequest = WifiP2pDnsSdServiceRequest.newInstance()
                m.addServiceRequest(c, serviceRequest, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        m.discoverServices(c, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() {
                                Log.d("WifiDirect", "Service discovery initiated")
                            }
                            override fun onFailure(reason: Int) {
                                Log.e("WifiDirect", "Service discovery failed: $reason")
                            }
                        })
                    }
                    override fun onFailure(reason: Int) {}
                })
            }
            override fun onFailure(reason: Int) {}
        })
    }

    @SuppressLint("MissingPermission")
    fun requestPeers() {
        val m = manager ?: return
        val c = channel ?: return
        m.requestPeers(c) { peers ->
            onPeersChanged(peers.deviceList.toList())
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: WifiP2pDevice) {
        val m = manager ?: return
        val c = channel ?: return
        
        m.stopPeerDiscovery(c, null)
        
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
        }
        m.connect(
            c,
            config,
            object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.d("WifiDirect", "Connection initiated")
                }

                override fun onFailure(reason: Int) {
                    Log.e("WifiDirect", "Connection failed: $reason")
                }
            },
        )
    }

    fun requestConnectionInfo() {
        val m = manager ?: return
        val c = channel ?: return
        m.requestConnectionInfo(c) { info ->
            onConnectionInfo(info)
        }
    }

    fun disconnect() {
        val m = manager ?: return
        val c = channel ?: return
        m.removeGroup(c, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d("WifiDirect", "Disconnected")
            }

            override fun onFailure(reason: Int) {
                Log.e("WifiDirect", "Disconnect failed: $reason")
            }
        })
    }
}
