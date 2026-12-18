package com.eli.hotspot

import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight UDP DNS relay on port 5353 that forwards client DNS queries over the host's
 * validated upstream network.
 */
class HostDnsServer(
    private val port: Int = 5353,
    private val upstream: UpstreamNetworkResolver,
    private val registry: HotspotClientRegistry
) {
    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    private var workers: ExecutorService? = null
    private var acceptThread: Thread? = null

    fun start() {
        if (running.getAndSet(true)) return
        workers = Executors.newCachedThreadPool()
        acceptThread = Thread({
            try {
                val srv = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                socket = srv
                val buf = ByteArray(4096)
                while (running.get()) {
                    val pkt = DatagramPacket(buf, buf.size)
                    srv.receive(pkt)
                    val clientAddr = pkt.address ?: continue
                    val clientPort = pkt.port
                    val query = pkt.data.copyOfRange(0, pkt.length)
                    registry.touch(clientAddr.hostAddress.orEmpty())
                    workers?.execute {
                        forwardQuery(srv, clientAddr, clientPort, query)
                    }
                }
            } catch (e: Exception) {
                if (running.get()) {
                    Log.e(TAG, "DNS relay error", e)
                }
            }
        }, "StuffHostDns").apply {
            isDaemon = true
            start()
        }
    }

    private fun forwardQuery(
        serverSocket: DatagramSocket,
        clientAddr: InetAddress,
        clientPort: Int,
        query: ByteArray
    ) {
        for (resolverIp in UPSTREAM_RESOLVERS) {
            val outSock = runCatching { upstream.openDatagramSocket() }.getOrNull() ?: continue
            try {
                outSock.soTimeout = 2500
                val dst = InetAddress.getByName(resolverIp)
                outSock.send(DatagramPacket(query, query.size, dst, 53))
                val respBuf = ByteArray(4096)
                val respPkt = DatagramPacket(respBuf, respBuf.size)
                outSock.receive(respPkt)
                serverSocket.send(DatagramPacket(respBuf, respPkt.length, clientAddr, clientPort))
                return
            } catch (_: Exception) {
            } finally {
                runCatching { outSock.close() }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
        acceptThread?.interrupt()
        acceptThread = null
        workers?.shutdownNow()
        workers = null
    }

    companion object {
        private const val TAG = "HostDnsServer"
        private val UPSTREAM_RESOLVERS = arrayOf("1.1.1.1", "8.8.8.8")
    }
}
