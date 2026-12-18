package com.eli.hotspot

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class HttpProxyServer(
    private val port: Int = 8080,
    private val upstream: UpstreamNetworkResolver,
    private val registry: HotspotClientRegistry,
    private val hostNameProvider: () -> String = { "Stuff" },
    private val hostIpProvider: () -> String = { "" }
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
                Log.d(TAG, "HTTP Server started on 0.0.0.0:$port")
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
        try {
            val clientIn = clientSocket.getInputStream()
            val clientOut = clientSocket.getOutputStream()

            val header = readHeader(clientIn)
            if (header.isEmpty()) return

            val lines = header.split("\r\n")
            val firstLine = lines[0]
            val parts = firstLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val url = parts[1]

            if (handleStuffControl(method, url, lines, clientIp, clientOut)) {
                return
            }

            if (clientIp.isNotBlank()) {
                registry.touch(clientIp)
            }

            if (method == "CONNECT") {
                handleConnect(url, clientSocket, clientOut, clientIp, pool)
            } else {
                handleDirectHttp(lines, clientSocket, clientIn, clientOut, clientIp, pool)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Client handler error", e)
        } finally {
            runCatching { clientSocket.close() }
        }
    }

    private fun handleStuffControl(
        method: String,
        url: String,
        lines: List<String>,
        clientIp: String,
        clientOut: OutputStream
    ): Boolean {
        val path = url.substringBefore('?')
        if (!path.startsWith("/_stuff/")) return false

        when (path) {
            "/_stuff/hello" -> {
                val deviceHeader = lines.firstOrNull {
                    it.startsWith("X-Stuff-Device:", ignoreCase = true)
                }?.substringAfter(":")?.trim()
                registry.register(clientIp, deviceHeader)
            }
            "/_stuff/ping" -> {
                registry.touch(clientIp)
            }
            "/_stuff/bye" -> {
                registry.unregister(clientIp)
            }
        }

        val body = JSONObject()
            .put("ok", true)
            .put("host", hostNameProvider())
            .put("ip", hostIpProvider())
            .put("clients", registry.count())
            .toString()
            .toByteArray(Charsets.UTF_8)

        val resp = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: application/json\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        clientOut.write(resp.toByteArray(Charsets.UTF_8))
        clientOut.write(body)
        clientOut.flush()
        return true
    }

    private fun handleConnect(
        authority: String,
        clientSocket: Socket,
        clientOut: OutputStream,
        clientIp: String,
        pool: ExecutorService
    ) {
        val colonIdx = authority.lastIndexOf(':')
        val rawHost = if (colonIdx > 0) authority.substring(0, colonIdx) else authority
        val host = rawHost.removePrefix("[").removeSuffix("]")
        val port = if (colonIdx > 0) authority.substring(colonIdx + 1).toIntOrNull() ?: 443 else 443

        var targetSocket: Socket? = null
        try {
            targetSocket = upstream.openSocket(host, port, 10_000)

            clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
            clientOut.flush()

            val targetIn = targetSocket.getInputStream()
            val targetOut = targetSocket.getOutputStream()

            clientSocket.soTimeout = 0
            targetSocket.soTimeout = 0

            val sockRef = targetSocket
            pool.execute {
                val normalEof = pipe(clientSocket.getInputStream(), targetOut) {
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
            Log.e(TAG, "Failed to connect to $host:$port", e)
            runCatching {
                clientOut.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
                clientOut.flush()
            }
        } finally {
            runCatching { targetSocket?.close() }
            runCatching { clientSocket.close() }
        }
    }

    private fun handleDirectHttp(
        lines: List<String>,
        clientSocket: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        clientIp: String,
        pool: ExecutorService
    ) {
        val parts = lines[0].split(" ")
        if (parts.size < 3) return
        val method = parts[0]
        val urlString = parts[1]
        val version = parts[2]

        var contentLength = 0
        for (line in lines) {
            if (line.startsWith("content-length:", ignoreCase = true)) {
                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
            }
        }

        var targetSocket: Socket? = null
        try {
            val url = java.net.URL(urlString)
            val host = url.host
            val port = if (url.port != -1) url.port else 80

            targetSocket = upstream.openSocket(host, port, 10_000)
            targetSocket.soTimeout = 0
            val targetOut = targetSocket.getOutputStream()
            val targetIn = targetSocket.getInputStream()

            val path = if (url.file.isEmpty()) "/" else url.file
            targetOut.write("$method $path $version\r\n".toByteArray())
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

            val sockRef = targetSocket
            if (contentLength > 0) {
                pool.execute {
                    pipeWithLength(clientIn, targetOut, contentLength) {
                        if (clientIp.isNotBlank()) registry.touch(clientIp)
                    }
                    runCatching { sockRef.shutdownOutput() }
                }
            } else {
                runCatching { targetSocket.shutdownOutput() }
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
            Log.e(TAG, "Failed direct HTTP", e)
            runCatching {
                clientOut.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
                clientOut.flush()
            }
        } finally {
            runCatching { targetSocket?.close() }
            runCatching { clientSocket.close() }
        }
    }

    private fun readHeader(input: InputStream): String {
        val headerBuilder = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) break
            headerBuilder.append(b.toChar())
            if (headerBuilder.endsWith("\r\n\r\n")) break
            if (headerBuilder.length > 8192) break
        }
        return headerBuilder.toString()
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

    private fun pipeWithLength(input: InputStream, output: OutputStream, length: Int, onProgress: () -> Unit) {
        val buffer = ByteArray(32768)
        var remaining = length
        var lastUpdate = 0L
        runCatching {
            while (remaining > 0) {
                val toRead = minOf(remaining, buffer.size)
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
        }
    }

    companion object {
        private const val TAG = "HttpProxyServer"
    }
}
