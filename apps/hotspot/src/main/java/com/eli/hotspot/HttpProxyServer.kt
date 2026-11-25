package com.eli.hotspot

import android.util.Log
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

class HttpProxyServer(private val port: Int = 8080) {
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
                Log.d("HttpProxyServer", "HTTP Server started on 0.0.0.0:$port")
                while (running) {
                    val clientSocket = serverSocket?.accept() ?: break
                    clientSocket.soTimeout = 15000
                    threadPool.execute { handleClient(clientSocket) }
                }
            } catch (e: Exception) {
                if (running) Log.e("HttpProxyServer", "Server error", e)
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
            Log.e("HttpProxyServer", "Error closing server socket", e)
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
            val clientIn = clientSocket.getInputStream()
            val clientOut = clientSocket.getOutputStream()

            val header = readHeader(clientIn)
            if (header.isEmpty()) return

            val firstLine = header.split("\r\n")[0]
            val parts = firstLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0]
            val url = parts[1]

            if (method.uppercase() == "CONNECT") {
                // HTTPS Tunneling
                handleConnect(url, clientSocket, clientOut, clientIp)
            } else {
                handleDirectHttp(header, clientSocket, clientIn, clientOut, clientIp)
            }
        } catch (e: Exception) {
            Log.e("HttpProxyServer", "Client handler error", e)
        } finally {
            try { clientSocket.close() } catch (e: Exception) {}
        }
    }

    private fun handleConnect(url: String, clientSocket: Socket, clientOut: OutputStream, clientIp: String) {
        val hostPort = url.split(":")
        val host = hostPort[0]
        val port = if (hostPort.size > 1) hostPort[1].toInt() else 443

        try {
            val targetSocket = Socket()
            targetSocket.connect(java.net.InetSocketAddress(host, port), 10000)
            
            // Send 200 Connection Established
            clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
            clientOut.flush()

            val targetIn = targetSocket.getInputStream()
            val targetOut = targetSocket.getOutputStream()

            clientSocket.soTimeout = 0
            targetSocket.soTimeout = 0

            threadPool.execute { 
                val normalEof = pipe(clientSocket.getInputStream(), targetOut) { activeClients[clientIp] = System.currentTimeMillis() }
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

            try { targetSocket.close() } catch (e: Exception) {}
            try { clientSocket.close() } catch (e: Exception) {}
            
        } catch (e: Exception) {
            Log.e("HttpProxyServer", "Failed to connect to $host:$port", e)
            try {
                clientOut.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
                clientOut.flush()
            } catch (e2: Exception) {}
        }
    }

    private fun handleDirectHttp(header: String, clientSocket: Socket, clientIn: InputStream, clientOut: OutputStream, clientIp: String) {
        val lines = header.split("\r\n")
        val firstLine = lines[0]
        val parts = firstLine.split(" ")
        if (parts.size < 3) return
        val method = parts[0]
        val urlString = parts[1]
        val version = parts[2]
        
        var contentLength = 0
        for (line in lines) {
            val lower = line.lowercase()
            if (lower.startsWith("content-length:")) {
                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
            }
        }

        try {
            val url = java.net.URL(urlString)
            val host = url.host
            val port = if (url.port != -1) url.port else 80

            val targetSocket = Socket()
            targetSocket.connect(java.net.InetSocketAddress(host, port), 10000)
            targetSocket.soTimeout = 0
            val targetOut = targetSocket.getOutputStream()
            val targetIn = targetSocket.getInputStream()

            val path = if (url.file.isEmpty()) "/" else url.file
            val newFirstLine = "$method $path $version\r\n"
            
            targetOut.write(newFirstLine.toByteArray())
            for (i in 1 until lines.size) {
                if (lines[i].isNotEmpty()) {
                    val lower = lines[i].lowercase()
                    if (!lower.startsWith("proxy-connection:") && !lower.startsWith("connection:")) {
                        targetOut.write((lines[i] + "\r\n").toByteArray())
                    }
                }
            }
            targetOut.write("Connection: close\r\n\r\n".toByteArray())
            targetOut.flush()

            clientSocket.soTimeout = 0

            if (contentLength > 0) {
                threadPool.execute { 
                    pipeWithLength(clientIn, targetOut, contentLength) { activeClients[clientIp] = System.currentTimeMillis() }
                    try { targetSocket.shutdownOutput() } catch (e: Exception) {}
                }
            } else {
                try { targetSocket.shutdownOutput() } catch (e: Exception) {}
            }

            val normalEof = pipe(targetIn, clientOut) { activeClients[clientIp] = System.currentTimeMillis() }
            if (normalEof) {
                try { clientSocket.shutdownOutput() } catch (e: Exception) {}
            } else {
                try { targetSocket.close() } catch (e: Exception) {}
                try { clientSocket.close() } catch (e: Exception) {}
            }

            try { targetSocket.close() } catch (e: Exception) {}
            try { clientSocket.close() } catch (e: Exception) {}
            
        } catch (e: Exception) {
            Log.e("HttpProxyServer", "Failed to connect to direct HTTP", e)
            try {
                clientOut.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
                clientOut.flush()
            } catch (e2: Exception) {}
        }
    }

    private fun readHeader(input: InputStream): String {
        val headerBuilder = StringBuilder()
        
        while (true) {
            val byte = input.read()
            if (byte == -1) break
            headerBuilder.append(byte.toChar())
            if (headerBuilder.endsWith("\r\n\r\n")) break
            if (headerBuilder.length > 8192) break // Safety limit
        }
        return headerBuilder.toString()
    }

    private fun pipe(input: InputStream, output: OutputStream, onProgress: () -> Unit): Boolean {
        val buffer = ByteArray(32768)
        var lastUpdate = 0L
        try {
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
            return true
        } catch (e: Exception) {
            return false
        }
    }

    private fun pipeWithLength(input: InputStream, output: OutputStream, length: Int, onProgress: () -> Unit) {
        val buffer = ByteArray(32768)
        var remaining = length
        var lastUpdate = 0L
        try {
            while (remaining > 0) {
                val toRead = if (remaining > buffer.size) buffer.size else remaining
                val bytesRead = input.read(buffer, 0, toRead)
                if (bytesRead == -1) break
                output.write(buffer, 0, bytesRead)
                output.flush()
                remaining -= bytesRead
                
                val now = System.currentTimeMillis()
                if (now - lastUpdate > 2000) {
                    onProgress()
                    lastUpdate = now
                }
            }
        } catch (e: Exception) {}
    }
}
