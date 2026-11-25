package com.eli.che1.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.eli.che1.shared.ObdTransport
import com.eli.che1.shared.ObdTransportMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

class ClassicRfcommObdTransport(
    context: Context,
    private val adapter: BluetoothAdapter,
    private val device: BluetoothDevice,
    override val name: String
) : ObdTransport {

    private val appContext = context.applicationContext
    override val isSimulated: Boolean = false
    override val mode: ObdTransportMode = ObdTransportMode.CLASSIC_RFCOMM

    private val commandMutex = Mutex()
    private var socket: BluetoothSocket? = null
    private var readerScope: CoroutineScope? = null
    private var incomingBytes: Channel<Int>? = null

    @Volatile
    private var connected: Boolean = false

    override val isConnected: Boolean
        get() = connected && socket?.isConnected == true

    override suspend fun connect() {
        withContext(Dispatchers.IO) {
            if (!hasConnectPermission()) {
                throw SecurityException("BLUETOOTH_CONNECT permission is required")
            }
            cancelDiscoverySafe()

            val activeSocket = connectWithFallback()
            val channel = Channel<Int>(capacity = Channel.UNLIMITED)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope.launch {
                try {
                    val input = activeSocket.inputStream
                    while (true) {
                        val nextByte = input.read()
                        if (nextByte == -1) {
                            channel.close()
                            break
                        }
                        channel.trySend(nextByte)
                    }
                } catch (e: IOException) {
                    channel.close(e)
                } finally {
                    connected = false
                }
            }

            socket = activeSocket
            incomingBytes = channel
            readerScope = scope
            connected = true
        }
    }

    override suspend fun sendCommand(command: String, timeoutMs: Long): String =
        commandMutex.withLock {
            withContext(Dispatchers.IO) {
                val activeSocket = socket ?: throw IOException("RFCOMM socket is not connected")
                val channel = incomingBytes ?: throw IOException("RFCOMM stream closed")
                if (!connected || !activeSocket.isConnected) {
                    throw IOException("RFCOMM socket disconnected")
                }

                // Drain any stale bytes before sending the new command
                while (channel.tryReceive().isSuccess) {
                    // discard stale prompt/echo bytes
                }

                val payload = (command.trim() + "\r").toByteArray(Charsets.US_ASCII)
                activeSocket.outputStream.write(payload)
                activeSocket.outputStream.flush()

                val buffer = StringBuilder()
                val completed = withTimeoutOrNull(timeoutMs) {
                    while (true) {
                        val result = channel.receiveCatching()
                        val b = result.getOrNull()
                            ?: throw (result.exceptionOrNull() ?: IOException("OBD-II stream closed"))
                        val ch = (b and 0xFF).toChar()
                        buffer.append(ch)
                        if (ch == '>') {
                            return@withTimeoutOrNull true
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }

                if (completed != true && buffer.isEmpty()) {
                    throw IOException("Timed out waiting for ELM327 response to $command")
                }
                buffer.toString()
            }
        }

    override suspend fun disconnect() {
        withContext(Dispatchers.IO) {
            connected = false
            readerScope?.cancel()
            readerScope = null
            incomingBytes?.close()
            incomingBytes = null
            runCatching { socket?.close() }
            socket = null
        }
    }

    private fun hasConnectPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun cancelDiscoverySafe() {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
            runCatching { adapter.cancelDiscovery() }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectWithFallback(): BluetoothSocket {
        val secureSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        val secureOk = connectSocketWithTimeout(secureSocket)
        if (secureOk) return secureSocket

        val insecureSocket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
        val insecureOk = connectSocketWithTimeout(insecureSocket)
        if (insecureOk) return insecureSocket

        throw IOException("Unable to connect RFCOMM SPP to $name")
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectSocketWithTimeout(candidate: BluetoothSocket): Boolean {
        return withContext(Dispatchers.IO) {
            val connectJob: Job = launch {
                runCatching { candidate.connect() }
            }
            val finished = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                connectJob.join()
                candidate.isConnected
            }
            if (finished == true) {
                true
            } else {
                runCatching { candidate.close() }
                connectJob.cancel()
                false
            }
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CONNECT_TIMEOUT_MS = 8_000L
    }
}
