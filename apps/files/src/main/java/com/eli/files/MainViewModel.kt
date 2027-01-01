package com.eli.files

import android.app.Application
import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import java.io.File
import android.os.Environment

class MainViewModel(
    application: Application,
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle()
) : AndroidViewModel(application) {
    private val idManager = IdManager(application)

    var userId by mutableStateOf(idManager.getUserId())
    var selectedFileUri by mutableStateOf<Uri?>(null)
    var selectedFileName by mutableStateOf<String?>(savedStateHandle["selected_file_name"])
    var selectedFileBytes by mutableStateOf<ByteArray?>(null)
    
    var peers by mutableStateOf<List<WifiP2pDevice>>(emptyList())
    var connectionInfo by mutableStateOf<WifiP2pInfo?>(null)
    var peerIp by mutableStateOf<String?>(null)

    var statusMessage by mutableStateOf("Ready")

    var uploadProgress by mutableFloatStateOf(0f)
    var totalBytesTransferred by mutableLongStateOf(0L)
    var totalBytesExpected by mutableLongStateOf(0L)
    var isTransferring by mutableStateOf(value = false)

    private var receiverJob: Job? = null
    private var lastCapsulePostMs: Long = 0L

    internal fun publishTransferCapsule(fileName: String, progress: Float, active: Boolean) {
        val appCtx = getApplication<Application>()
        if (!active) {
            com.yilai.stuff.core.StuffLiveCapsuleStore.remove(appCtx, "files_transfer")
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastCapsulePostMs < 250L && progress < 1f) return
        lastCapsulePostMs = now
        val pct = (progress * 100f).toInt().coerceIn(0, 100)
        com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
            appCtx,
            com.yilai.stuff.core.StuffLiveCapsule(
                id = "files_transfer",
                appId = "files",
                priority = 65,
                title = fileName,
                subtitle = "Transferring",
                badgeText = "$pct%",
                iconKey = "transfer",
                accentArgb = 0xFF60A5FA,
                progress = progress.coerceIn(0f, 1f)
            )
        )
    }

    val wifiDirectManager = WifiDirectManager(
        application,
        onPeersChanged = { peers = it },
        onConnectionInfo = { info ->
            connectionInfo = info
            if (info.groupFormed) {
                val host = info.groupOwnerAddress?.hostAddress
                if (!info.isGroupOwner && host != null) {
                    peerIp = host
                    viewModelScope.launch { FileTransfer.ping(host) }
                }
                
                startServer()
                checkAndSendFile()
            }
        },
    )

    fun checkAndSendFile() {
        val ip = peerIp
        val bytes = selectedFileBytes
        val name = selectedFileName
        if (ip != null && bytes != null && name != null && !isTransferring) {
            viewModelScope.launch {
                statusMessage = "Sending to peer..."
                isTransferring = true
                val success = FileTransfer.sendFile(ip, userId, name, bytes) { transferred, total ->
                    totalBytesTransferred = transferred
                    totalBytesExpected = total
                    uploadProgress = if (total > 0) transferred.toFloat() / total else 0f
                    publishTransferCapsule(name, uploadProgress, true)
                }
                publishTransferCapsule(name, 1f, false)
                statusMessage = if (success) "Sent to peer!" else "Send failed"
                isTransferring = false
                if (success) {
                    selectedFileBytes = null
                    selectedFileName = null
                }
            }
        }
    }

    fun sendToPeer(device: WifiP2pDevice) {
        statusMessage = "Connecting..."
        wifiDirectManager.connect(device)
    }

    fun startServer() {
        if (receiverJob?.isActive == true) return
        statusMessage = "Connected. Ready to send/receive."
        receiverJob = viewModelScope.launch {
            FileTransfer.startServer(
                onClientConnected = { ip -> 
                    if (ip.isNotEmpty() && peerIp != ip) {
                        peerIp = ip
                        checkAndSendFile()
                    }
                },
                onProgress = { transferred, total ->
                    totalBytesTransferred = transferred
                    totalBytesExpected = total
                    uploadProgress = if (total > 0) transferred.toFloat() / total else 0f
                    isTransferring = true
                    publishTransferCapsule("Receiving file", uploadProgress, true)
                },
                onReceived = { peerUserId, fileName, content ->
                    publishTransferCapsule(fileName, 1f, false)
                    statusMessage = "Received from $peerUserId. Saving..."
                    viewModelScope.launch {
                        val success = withContext(Dispatchers.IO) {
                            try {
                                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                                val safeName = File(fileName).name
                                if (safeName.isBlank() || safeName == "." || safeName == "..") {
                                    return@withContext false
                                }
                                val rootCanonical = downloadsDir.canonicalFile
                                val file = File(rootCanonical, safeName).canonicalFile
                                if (!file.path.startsWith(rootCanonical.path + File.separator)) {
                                    return@withContext false
                                }
                                file.writeBytes(content)
                                true
                            } catch (e: Exception) {
                                false
                            }
                        }
                        statusMessage = if (success) "Saved to Downloads!" else "Save failed"
                        isTransferring = false
                    }
                }
            )
        }
    }

    fun handleFileSelection(uri: Uri, name: String, bytes: ByteArray) {
        selectedFileUri = uri
        selectedFileName = name
        selectedFileBytes = bytes
        uploadProgress = 0f
        totalBytesTransferred = 0L
        totalBytesExpected = 0L
    }

    override fun onCleared() {
        super.onCleared()
        wifiDirectManager.unregister()
    }
}
