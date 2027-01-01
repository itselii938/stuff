package com.eli.files

import android.os.Environment
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlin.math.min

object FileTransfer {
    private const val PORT = 8888
    private const val BUFFER_SIZE = 8192
    private const val MAX_TRANSFER_BYTES = 128L * 1024L * 1024L
    private const val MAX_LIST_BYTES = 16 * 1024 * 1024

    private fun resolveContainedFile(root: File, relativePath: String, allowRoot: Boolean): File? {
        return try {
            val rootCanonical = root.canonicalFile
            val rootPath = rootCanonical.path
            val candidate = if (relativePath.isEmpty()) rootCanonical else File(rootCanonical, relativePath)
            val resolved = candidate.canonicalFile
            val resolvedPath = resolved.path
            when {
                allowRoot && resolvedPath == rootPath -> resolved
                resolvedPath.startsWith(rootPath + File.separator) -> resolved
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeLengthPrefixedUtf8(output: DataOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    private fun readLengthPrefixedUtf8(input: DataInputStream): String? {
        val length = input.readInt()
        if (length < 0 || length > MAX_LIST_BYTES) return null
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private suspend fun readStreamBounded(
        input: InputStream,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit
    ): ByteArray? {
        if (expectedSize < 0L || expectedSize > MAX_TRANSFER_BYTES) return null
        val total = expectedSize.toInt()
        val output = ByteArrayOutputStream(min(total, BUFFER_SIZE))
        val buffer = ByteArray(BUFFER_SIZE)
        var bytesReadTotal = 0L
        var lastNotifyTime = 0L

        while (bytesReadTotal < expectedSize) {
            val toRead = min(buffer.size.toLong(), expectedSize - bytesReadTotal).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) return null
            output.write(buffer, 0, read)
            bytesReadTotal += read

            val now = System.currentTimeMillis()
            if (now - lastNotifyTime >= 100L) {
                val snap = bytesReadTotal
                withContext(Dispatchers.Main) { onProgress(snap, expectedSize) }
                lastNotifyTime = now
            }
        }
        withContext(Dispatchers.Main) { onProgress(expectedSize, expectedSize) }
        return output.toByteArray()
    }

    suspend fun sendFile(
        host: String,
        userId: String,
        fileName: String,
        content: ByteArray,
        onProgress: (Long, Long) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val totalSize = content.size.toLong()
        if (totalSize > MAX_TRANSFER_BYTES) return@withContext false
        try {
            Socket().use { socket ->
                socket.bind(null)
                socket.connect(InetSocketAddress(host, PORT), 5000)
                val dataOutputStream = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                dataOutputStream.writeUTF("PUSH")
                dataOutputStream.writeUTF(userId)
                dataOutputStream.writeUTF(File(fileName).name)
                dataOutputStream.writeLong(totalSize)

                var bytesSent = 0L
                val buffer = ByteArray(BUFFER_SIZE)
                var lastNotifyTime = 0L

                ByteArrayInputStream(content).use { inputStream ->
                    var bytesRead: Int
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        dataOutputStream.write(buffer, 0, bytesRead)
                        bytesSent += bytesRead

                        val now = System.currentTimeMillis()
                        if (now - lastNotifyTime >= 100L) {
                            val snap = bytesSent
                            withContext(Dispatchers.Main) { onProgress(snap, totalSize) }
                            lastNotifyTime = now
                        }
                    }
                }
                dataOutputStream.flush()
                withContext(Dispatchers.Main) { onProgress(totalSize, totalSize) }
                true
            }
        } catch (e: Exception) {
            Log.e("FileTransfer", "Send failed", e)
            false
        }
    }

    suspend fun listRemote(host: String, path: String): String? = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.bind(null)
                socket.connect(InetSocketAddress(host, PORT), 5000)
                val outputStream = DataOutputStream(socket.getOutputStream())
                outputStream.writeUTF("LIST")
                outputStream.writeUTF(path)
                outputStream.flush()

                val inputStream = DataInputStream(BufferedInputStream(socket.getInputStream()))
                readLengthPrefixedUtf8(inputStream)
            }
        } catch (e: Exception) {
            Log.e("FileTransfer", "List failed", e)
            null
        }
    }

    suspend fun downloadRemote(host: String, path: String, onProgress: (Long, Long) -> Unit): ByteArray? = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.bind(null)
                socket.connect(InetSocketAddress(host, PORT), 5000)
                val outputStream = DataOutputStream(socket.getOutputStream())
                outputStream.writeUTF("DOWNLOAD")
                outputStream.writeUTF(path)
                outputStream.flush()

                val inputStream = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val size = inputStream.readLong()
                if (size < 0L || size > MAX_TRANSFER_BYTES) return@withContext null

                readStreamBounded(inputStream, size, onProgress)
            }
        } catch (e: Exception) {
            Log.e("FileTransfer", "Download failed", e)
            null
        }
    }

    suspend fun ping(host: String) = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.bind(null)
                socket.connect(InetSocketAddress(host, PORT), 5000)
                val outputStream = DataOutputStream(socket.getOutputStream())
                outputStream.writeUTF("PING")
                outputStream.flush()
            }
        } catch (e: Exception) {
            Log.e("FileTransfer", "Ping failed", e)
        }
    }

    suspend fun startServer(
        onClientConnected: (String) -> Unit,
        onProgress: (Long, Long) -> Unit,
        onReceived: suspend (userId: String, fileName: String, content: ByteArray) -> Unit
    ) = withContext(Dispatchers.IO) {
        try {
            ServerSocket(PORT).use { serverSocket ->
                while (true) {
                    val socket = serverSocket.accept()
                    val remoteIp = socket.inetAddress.hostAddress ?: ""
                    withContext(Dispatchers.Main) { onClientConnected(remoteIp) }
                    launch {
                        handleClient(socket, onProgress, onReceived)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("FileTransfer", "Server failed", e)
        }
    }

    private suspend fun handleClient(
        socket: Socket,
        onProgress: (Long, Long) -> Unit,
        onReceived: suspend (userId: String, fileName: String, content: ByteArray) -> Unit
    ) {
        socket.use { s ->
            try {
                val dataInputStream = DataInputStream(BufferedInputStream(s.getInputStream()))
                val command = dataInputStream.readUTF()

                when (command) {
                    "PING" -> {
                        // Just connecting sets the IP on the server side
                    }
                    "PUSH" -> {
                        val userId = dataInputStream.readUTF()
                        val rawFileName = dataInputStream.readUTF()
                        val size = dataInputStream.readLong()
                        val content = readStreamBounded(dataInputStream, size, onProgress) ?: return
                        withContext(Dispatchers.Main) {
                            onReceived(userId, rawFileName, content)
                        }
                    }
                    "LIST" -> {
                        val path = dataInputStream.readUTF()
                        val root = Environment.getExternalStorageDirectory()
                        val targetDir = resolveContainedFile(root, path, allowRoot = true)

                        val dataOutputStream = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                        if (targetDir == null || !targetDir.exists() || !targetDir.isDirectory) {
                            dataOutputStream.writeInt(-1)
                            dataOutputStream.flush()
                            return
                        }

                        val filesArray = JSONArray()
                        targetDir.listFiles()?.forEach {
                            val obj = JSONObject()
                            obj.put("name", it.name)
                            obj.put("isDirectory", it.isDirectory)
                            obj.put("size", it.length())
                            obj.put("lastModified", it.lastModified())
                            filesArray.put(obj)
                        }

                        writeLengthPrefixedUtf8(dataOutputStream, filesArray.toString())
                    }
                    "DOWNLOAD" -> {
                        val path = dataInputStream.readUTF()
                        val root = Environment.getExternalStorageDirectory()
                        val targetFile = resolveContainedFile(root, path, allowRoot = false)

                        val dataOutputStream = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                        if (targetFile == null || !targetFile.exists() || targetFile.isDirectory) {
                            dataOutputStream.writeLong(-1L)
                            dataOutputStream.flush()
                            return
                        }

                        val length = targetFile.length()
                        if (length < 0L || length > MAX_TRANSFER_BYTES) {
                            dataOutputStream.writeLong(-1L)
                            dataOutputStream.flush()
                            return
                        }

                        dataOutputStream.writeLong(length)
                        FileInputStream(targetFile).use { fileInputStream ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            var bytesRead: Int
                            while (fileInputStream.read(buffer).also { bytesRead = it } != -1) {
                                dataOutputStream.write(buffer, 0, bytesRead)
                            }
                        }
                        dataOutputStream.flush()
                    }
                }
            } catch (e: Exception) {
                Log.e("FileTransfer", "Client handle error", e)
            }
        }
    }
}
