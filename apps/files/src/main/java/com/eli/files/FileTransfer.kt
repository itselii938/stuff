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
import kotlin.math.min

object FileTransfer {
    private const val PORT = 8888

    suspend fun sendFile(
        host: String,
        userId: String,
        fileName: String,
        content: ByteArray,
        onProgress: (Long, Long) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.bind(null)
                socket.connect(InetSocketAddress(host, PORT), 5000)
                val outputStream = socket.getOutputStream()
                val dataOutputStream = DataOutputStream(outputStream)

                dataOutputStream.writeUTF("PUSH")
                dataOutputStream.writeUTF(userId)
                dataOutputStream.writeUTF(fileName)
                dataOutputStream.writeInt(content.size)

                val totalSize = content.size.toLong()
                var bytesSent = 0L
                val bufferSize = 8192
                val inputStream = ByteArrayInputStream(content)
                val buffer = ByteArray(bufferSize)
                
                var lastNotifyTime = 0L

                var bytesRead: Int
                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    dataOutputStream.write(buffer, 0, bytesRead)
                    bytesSent += bytesRead
                    
                    val now = System.currentTimeMillis()
                    if ((now - lastNotifyTime) >= 100) {
                        onProgress(bytesSent, totalSize)
                        lastNotifyTime = now
                    }
                }
                dataOutputStream.flush()
                onProgress(totalSize, totalSize)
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
                
                val inputStream = DataInputStream(socket.getInputStream())
                inputStream.readUTF()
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
                
                val inputStream = DataInputStream(socket.getInputStream())
                val size = inputStream.readInt()
                if (size == -1) return@withContext null
                
                val totalSize = size.toLong()
                val content = ByteArray(size)
                var bytesReadTotal = 0
                val buffer = ByteArray(8192)
                var lastNotifyTime = 0L

                while (bytesReadTotal < size) {
                    val bytesToRead = min(buffer.size, size - bytesReadTotal)
                    val bytesRead = inputStream.read(buffer, 0, bytesToRead)
                    if (bytesRead == -1) break
                    
                    System.arraycopy(buffer, 0, content, bytesReadTotal, bytesRead)
                    bytesReadTotal += bytesRead
                    
                    val now = System.currentTimeMillis()
                    if (now - lastNotifyTime >= 100) {
                        onProgress(bytesReadTotal.toLong(), totalSize)
                        lastNotifyTime = now
                    }
                }
                onProgress(totalSize, totalSize)
                content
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
                    onClientConnected(socket.inetAddress.hostAddress ?: "")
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
                val dataInputStream = DataInputStream(s.getInputStream())
                val command = dataInputStream.readUTF()

                when (command) {
                    "PING" -> {
                        // Just connecting sets the IP on the server side
                    }
                    "PUSH" -> {
                        val userId = dataInputStream.readUTF()
                        val fileName = dataInputStream.readUTF()
                        val size = dataInputStream.readInt()
                        val totalSize = size.toLong()
                        
                        val content = ByteArray(size)
                        var bytesReadTotal = 0
                        val buffer = ByteArray(8192)
                        var lastNotifyTime = 0L

                        while (bytesReadTotal < size) {
                            val bytesToRead = min(buffer.size, size - bytesReadTotal)
                            val bytesRead = dataInputStream.read(buffer, 0, bytesToRead)
                            if (bytesRead == -1) break
                            
                            System.arraycopy(buffer, 0, content, bytesReadTotal, bytesRead)
                            bytesReadTotal += bytesRead
                            
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyTime >= 100) {
                                onProgress(bytesReadTotal.toLong(), totalSize)
                                lastNotifyTime = now
                            }
                        }
                        
                        onProgress(totalSize, totalSize)
                        onReceived(userId, fileName, content)
                    }
                    "LIST" -> {
                        val path = dataInputStream.readUTF()
                        val root = Environment.getExternalStorageDirectory()
                        val targetDir = if (path.isEmpty()) root else File(root, path)
                        
                        val filesArray = JSONArray()
                        targetDir.listFiles()?.forEach {
                            val obj = JSONObject()
                            obj.put("name", it.name)
                            obj.put("isDirectory", it.isDirectory)
                            obj.put("size", it.length())
                            obj.put("lastModified", it.lastModified())
                            filesArray.put(obj)
                        }
                        
                        val dataOutputStream = DataOutputStream(s.getOutputStream())
                        dataOutputStream.writeUTF(filesArray.toString())
                        dataOutputStream.flush()
                    }
                    "DOWNLOAD" -> {
                        val path = dataInputStream.readUTF()
                        val root = Environment.getExternalStorageDirectory()
                        val targetFile = File(root, path)
                        
                        val dataOutputStream = DataOutputStream(s.getOutputStream())
                        if (!targetFile.exists() || targetFile.isDirectory) {
                            dataOutputStream.writeInt(-1)
                            dataOutputStream.flush()
                            return
                        }
                        
                        val length = targetFile.length().toInt()
                        dataOutputStream.writeInt(length)
                        
                        val fileInputStream = FileInputStream(targetFile)
                        val buffer = ByteArray(8192)
                        var bytesRead: Int
                        while (fileInputStream.read(buffer).also { bytesRead = it } != -1) {
                            dataOutputStream.write(buffer, 0, bytesRead)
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
