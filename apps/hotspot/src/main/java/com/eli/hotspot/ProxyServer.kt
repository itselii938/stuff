package com.eli.hotspot

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ProxyServer(
    private val port: Int = 1080,
    private val upstream: UpstreamNetworkResolver,
    private val registry: HotspotClientRegistry
) {
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var threadPool: ExecutorService? = null
    private val running = AtomicBoolean(false)

    fun start() {
        if (running.getAndSet(true)) return
        val newScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val newPool = Executors.newCachedThreadPool()
        scope = newScope
        threadPool = newPool

        newScope.launch {
            try {
                val srv = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("0.0.0.0", port), 100)
                }
                serverSocket = srv
                Log.d(TAG, "SOCKS5 server started on 0.0.0.0:$port")
                while (running.get()) {
                    val clientSocket = srv.accept()
                    clientSocket.soTimeout = 15_000
                    newPool.execute { handleClient(clientSocket, newPool) }
                }
            } catch (e: Exception) {
                if (running.get()) Log.e(TAG, "Server error", e)
            } finally {
                stop()
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope?.cancel()
        scope = null
        threadPool?.shutdownNow()
        threadPool = null
    }

    private fun handleClient(clientSocket: Socket, pool: ExecutorService) {
        val clientIp = clientSocket.inetAddress?.hostAddress.orEmpty()
        if (clientIp.isNotBlank()) registry.touch(clientIp)
        try {
            val clientIn = DataInputStream(clientSocket.getInputStream())
            val clientOut = clientSocket.getOutputStream()

            val version = clientIn.read()
            if (version != 5) {
                clientSocket.close()
                return
            }
            val nMethods = clientIn.readUnsignedByte()
            val methods = ByteArray(nMethods)
            clientIn.readFully(methods)

            clientOut.write(byteArrayOf(0x05, 0x00))
            clientOut.flush()

            clientIn.read() // ver
            val cmd = clientIn.read()
            clientIn.read() // rsv
            val atyp = clientIn.read()

            if (cmd != 0x01) {
                clientOut.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                clientSocket.close()
                return
            }

            val targetHost: String = when (atyp) {
                0x01 -> {
                    val addr = ByteArray(4)
                    clientIn.readFully(addr)
                    InetAddress.getByAddress(addr).hostAddress ?: ""
                }
                0x03 -> {
                    val len = clientIn.readUnsignedByte()
                    val host = ByteArray(len)
                    clientIn.readFully(host)
                    String(host)
                }
                0x04 -> {
                    val addr = ByteArray(16)
                    clientIn.readFully(addr)
                    InetAddress.getByAddress(addr).hostAddress ?: ""
                }
                else -> {
                    clientSocket.close()
                    return
                }
            }
            val portHigh = clientIn.readUnsignedByte()
            val portLow = clientIn.readUnsignedByte()
            val targetPort = (portHigh shl 8) or portLow

            var targetSocket: Socket? = null
            try {
                targetSocket = upstream.openSocket(targetHost, targetPort, 10_000)
                val targetIn = targetSocket.getInputStream()
                val targetOut = targetSocket.getOutputStream()

                clientOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                clientOut.flush()

                clientSocket.soTimeout = 0
                targetSocket.soTimeout = 0

                val sockRef = targetSocket
                pool.execute {
                    val normalEof = pipe(clientIn, targetOut) {
                        if (clientIp.isNotBlank()) registry.touch(clientIp)
                    }
                    if (normalEof) {
                        runCatching { sockRef.shutdownOutput() }
                    } else {
                        runCatching { sockRef.close() }
                        runCatching { clientSocket.close() }
                    }
                }

                val normalEof = pipe(targetIn, clientOut) {
                    if (clientIp.isNotBlank()) registry.touch(clientIp)
                }
                if (normalEof) {
                    runCatching { clientSocket.shutdownOutput() }
                } else {
                    runCatching { targetSocket.close() }
                    runCatching { clientSocket.close() }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect to $targetHost:$targetPort", e)
                runCatching {
                    clientOut.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    clientOut.flush()
                }
            } finally {
                runCatching { targetSocket?.close() }
                runCatching { clientSocket.close() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Client handler error", e)
        } finally {
            runCatching { clientSocket.close() }
        }
    }

    private fun pipe(input: InputStream, output: OutputStream, onProgress: () -> Unit): Boolean {
        val buffer = ByteArray(32768)
        var lastUpdate = 0L
        return try {
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                output.write(buffer, 0, bytesRead)
                output.flush()
                val now = System.currentTimeMillis()
                if (now - lastUpdate > 2000) {
                    onProgress()
                    lastUpdate = now
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val TAG = "ProxyServer"
    }
}
