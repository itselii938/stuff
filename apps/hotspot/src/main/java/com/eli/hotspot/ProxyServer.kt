package com.eli.hotspot

import android.util.Log
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.util.concurrent.Executors
import java.net.ServerSocket
import java.io.DataInputStream
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

class ProxyServer(private val port: Int = 1080) {
    private var serverSocket: ServerSocket? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val threadPool = Executors.newCachedThreadPool()
    private val activeClients = ConcurrentHashMap<String, Long>()
    private var running = false

    interface OnClientCountChangeListener {
        fun onClientCountChanged(count: Int)
    }

    var listener: OnClientCountChangeListener? = null

    fun start() {
        if (running) return
        running = true
        
        // Stale client cleanup
        scope.launch {
            while (running) {
                val now = System.currentTimeMillis()
                val iterator = activeClients.entries.iterator()
                var changed = false
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    if (now - entry.value > TimeUnit.SECONDS.toMillis(45)) {
                        iterator.remove()
                        changed = true
                    }
                }
                if (changed) {
                    listener?.onClientCountChanged(getActiveClientCount())
                }
                delay(10.seconds)
            }
        }

        scope.launch {
            try {
                serverSocket = ServerSocket(port, 100, InetAddress.getByName("0.0.0.0"))
                Log.d("ProxyServer", "Server started on 0.0.0.0:$port")
                while (running) {
                    val clientSocket = serverSocket?.accept() ?: break
                    clientSocket.soTimeout = 15000
                    Log.d("ProxyServer", "Accepted connection from ${clientSocket.remoteSocketAddress}")
                    threadPool.execute { handleClient(clientSocket) }
                }
            } catch (e: Exception) {
                if (running) Log.e("ProxyServer", "Server error", e)
            } finally {
                stop()
            }
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            Log.e("ProxyServer", "Error closing server socket", e)
        }
        serverSocket = null
        scope.cancel()
        threadPool.shutdownNow()
    }

    fun getActiveClientCount(): Int = activeClients.size

    private fun handleClient(clientSocket: Socket) {
        val clientIp = clientSocket.inetAddress.hostAddress ?: "unknown"
        activeClients[clientIp] = System.currentTimeMillis()
        listener?.onClientCountChanged(getActiveClientCount())
        try {
            val clientIn = DataInputStream(clientSocket.getInputStream())
            val clientOut = clientSocket.getOutputStream()

            // 1. Handshake
            val version = clientIn.read()
            if (version != 5) {
                Log.w("ProxyServer", "Unsupported SOCKS version: $version")
                clientSocket.close()
                return
            }
            val nMethods = clientIn.readUnsignedByte()
            val methods = ByteArray(nMethods)
            clientIn.readFully(methods)
            
            // Support no-auth (0x00)
            clientOut.write(byteArrayOf(0x05, 0x00))
            clientOut.flush()

            // 2. Request
            val ver = clientIn.read()
            val cmd = clientIn.read()
            val _rsv = clientIn.read() // unused
            val atyp = clientIn.read()

            if (cmd != 0x01) { // CONNECT only
                Log.w("ProxyServer", "Unsupported command: $cmd")
                clientOut.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                clientSocket.close()
                return
            }

            val targetHost: String
            when (atyp) {
                0x01 -> { // IPv4
                    val addr = ByteArray(4)
                    clientIn.readFully(addr)
                    targetHost = InetAddress.getByAddress(addr).hostAddress ?: ""
                }
                0x03 -> { // Domain name
                    val len = clientIn.readUnsignedByte()
                    val host = ByteArray(len)
                    clientIn.readFully(host)
                    targetHost = String(host)
                }
                0x04 -> { // IPv6
                    val addr = ByteArray(16)
                    clientIn.readFully(addr)
                    targetHost = InetAddress.getByAddress(addr).hostAddress ?: ""
                }
                else -> {
                    Log.w("ProxyServer", "Unsupported address type: $atyp")
                    clientSocket.close()
                    return
                }
            }
            val portHigh = clientIn.readUnsignedByte()
            val portLow = clientIn.readUnsignedByte()
            val targetPort = (portHigh shl 8) or portLow

            Log.d("ProxyServer", "Connecting to $targetHost:$targetPort")
            
            try {
                val targetSocket = Socket()
                targetSocket.connect(java.net.InetSocketAddress(targetHost, targetPort), 10000)
                val targetIn = targetSocket.getInputStream()
                val targetOut = targetSocket.getOutputStream()

                // Success response
                clientOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                clientOut.flush()

                Log.d("ProxyServer", "Piping started for $targetHost:$targetPort")

                // 3. Piping
                clientSocket.soTimeout = 0 // Remove timeout for tunneling
                targetSocket.soTimeout = 0
                
                threadPool.execute { 
                    val normalEof = pipe(clientIn, targetOut) { activeClients[clientIp] = System.currentTimeMillis() }
                    if (normalEof) {
                        try { targetSocket.shutdownOutput() } catch (e: Exception) {}
                    } else {
                        try { targetSocket.close() } catch (e: Exception) {}
                        try { clientSocket.close() } catch (e: Exception) {}
                    }
                }
                
                val normalEof = pipe(targetIn, clientOut) { activeClients[clientIp] = System.currentTimeMillis() }
                if (normalEof) {
                    try { clientSocket.shutdownOutput() } catch (e: Exception) {}
                } else {
                    try { targetSocket.close() } catch (e: Exception) {}
                    try { clientSocket.close() } catch (e: Exception) {}
                }
                
                // Ensure everything is closed if both streams finish
                try { targetSocket.close() } catch (e: Exception) {}
                try { clientSocket.close() } catch (e: Exception) {}
            } catch (e: Exception) {
                Log.e("ProxyServer", "Failed to connect to target: $targetHost:$targetPort", e)
                try {
                    clientOut.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    clientOut.flush()
                } catch (e2: Exception) {}
            }
        } catch (e: Exception) {
            Log.e("ProxyServer", "Client handler error", e)
        } finally {
            try {
                clientSocket.close()
            } catch (e: Exception) {}
            // We don't decrement immediately, let cleanup handle it or keep it until timeout
        }
    }

    private fun pipe(input: InputStream, output: OutputStream, onProgress: () -> Unit): Boolean {
        val buffer = ByteArray(32768) // Larger buffer for high speed
        var lastUpdate = 0L
        try {
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                output.write(buffer, 0, bytesRead)
                output.flush()
                val now = System.currentTimeMillis()
                if (now - lastUpdate > 2000) { // Update once every 2 seconds to reduce map writes
                    onProgress()
                    lastUpdate = now
                }
            }
            return true // Normal EOF
        } catch (e: Exception) {
            // Socket closed or error
            return false
        }
    }
}
