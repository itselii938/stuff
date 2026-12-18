package com.yilai.stuff.core.hotspot

import android.content.Intent
import android.net.Network
import android.net.ProxyInfo
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Zero-root local VpnService on the joining phone. Routes all TCP via the host's SOCKS5 proxy
 * (or direct HTTP proxy for host:httpPort) and UDP:53 DNS queries via the host's DNS relay over
 * the `WifiNetworkSpecifier` network, while advertising `setHttpProxy` as well.
 */
class HotspotClientVpnService : VpnService() {

    private var tunFd: ParcelFileDescriptor? = null
    private var tunOut: FileOutputStream? = null
    private val writeLock = Any()
    private val running = AtomicBoolean(false)
    private var workers: ExecutorService? = null
    private var readerThread: Thread? = null
    private val flows = ConcurrentHashMap<FlowKey, TcpFlow>()
    private val seqGen = AtomicLong(100_000L)

    private data class FlowKey(val srcIp: Int, val srcPort: Int, val dstIp: Int, val dstPort: Int)

    private inner class TcpFlow(val key: FlowKey) {
        val serverSeqBase = seqGen.addAndGet(65_536L)
        @Volatile var serverSeq = serverSeqBase
        @Volatile var expectedClientSeq = 0L
        @Volatile var clientAckedSeq = serverSeqBase
        @Volatile var clientWindow = 65_535
        @Volatile var socket: Socket? = null
        @Volatile var closed = false
        @Volatile var connected = false
        @Volatile var clientFinReceived = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }
        startTunnel()
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        stopTunnel()
        onRevokedCallback?.invoke()
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private fun startTunnel() {
        val cfg = activeConfig
        if (cfg == null) {
            stopSelf()
            return
        }
        stopTunnel()

        val builder = Builder()
            .setSession("Stuff Hotspot")
            .setMtu(1400)
            .setMetered(false)
            .addAddress("10.214.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("10.214.0.1")
            .setUnderlyingNetworks(arrayOf(cfg.wifiNetwork))
            .setHttpProxy(ProxyInfo.buildDirectProxy(cfg.hostIp, cfg.httpPort))

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
            Log.w(TAG, "VpnService.establish() returned null")
            _isRunning.value = false
            stopSelf()
            return
        }

        tunFd = pfd
        tunOut = FileOutputStream(pfd.fileDescriptor)
        workers = Executors.newCachedThreadPool()
        running.set(true)
        _isRunning.value = true

        readerThread = Thread({ readLoop(pfd, cfg) }, "StuffHotspotVpnReader").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopTunnel() {
        running.set(false)
        _isRunning.value = false
        flows.values.forEach { flow ->
            flow.closed = true
            runCatching { flow.socket?.close() }
        }
        flows.clear()
        runCatching { tunOut?.close() }
        tunOut = null
        runCatching { tunFd?.close() }
        tunFd = null
        readerThread?.interrupt()
        readerThread = null
        workers?.shutdownNow()
        workers = null
    }

    private fun readLoop(pfd: ParcelFileDescriptor, cfg: TunnelConfig) {
        val input = FileInputStream(pfd.fileDescriptor)
        val buf = ByteArray(32768)
        while (running.get()) {
            val len = runCatching { input.read(buf) }.getOrElse { -1 }
            if (len <= 0) {
                if (!running.get()) break
                continue
            }
            val ip = HotspotIpv4Packet.parseIpv4(buf, len) ?: continue
            when (ip.protocol) {
                HotspotIpv4Packet.PROTO_TCP -> {
                    val tcp = HotspotIpv4Packet.parseTcp(buf, ip) ?: continue
                    handleTcp(ip, tcp, cfg)
                }
                HotspotIpv4Packet.PROTO_UDP -> {
                    val udp = HotspotIpv4Packet.parseUdp(buf, ip) ?: continue
                    if (udp.dstPort == 53) {
                        handleDnsUdp(ip, udp, cfg)
                    }
                }
            }
        }
    }

    private fun handleDnsUdp(
        ip: HotspotIpv4Packet.IpHeader,
        udp: HotspotIpv4Packet.UdpDatagram,
        cfg: TunnelConfig
    ) {
        val pool = workers ?: return
        pool.execute {
            val sock = DatagramSocket()
            try {
                protect(sock)
                cfg.wifiNetwork.bindSocket(sock)
                sock.soTimeout = 3000
                val hostAddr = InetAddress.getByName(cfg.hostIp)
                sock.send(DatagramPacket(udp.payload, udp.payload.size, hostAddr, cfg.dnsPort))
                val respBuf = ByteArray(4096)
                val respPkt = DatagramPacket(respBuf, respBuf.size)
                sock.receive(respPkt)
                val replyPayload = respBuf.copyOfRange(0, respPkt.length)
                val ipReply = HotspotIpv4Packet.buildUdpPacket(
                    srcIp = ip.dstIp,
                    dstIp = ip.srcIp,
                    srcPort = udp.dstPort,
                    dstPort = udp.srcPort,
                    payload = replyPayload
                )
                writeTun(ipReply)
            } catch (_: Exception) {
            } finally {
                runCatching { sock.close() }
            }
        }
    }

    private fun handleTcp(
        ip: HotspotIpv4Packet.IpHeader,
        tcp: HotspotIpv4Packet.TcpSegment,
        cfg: TunnelConfig
    ) {
        val key = FlowKey(ip.srcIp, tcp.srcPort, ip.dstIp, tcp.dstPort)
        val isSyn = (tcp.flags and HotspotIpv4Packet.TCP_SYN) != 0 &&
            (tcp.flags and HotspotIpv4Packet.TCP_ACK) == 0
        val isRst = (tcp.flags and HotspotIpv4Packet.TCP_RST) != 0
        val isFin = (tcp.flags and HotspotIpv4Packet.TCP_FIN) != 0
        val isAck = (tcp.flags and HotspotIpv4Packet.TCP_ACK) != 0

        if (isRst) {
            flows.remove(key)?.let {
                it.closed = true
                runCatching { it.socket?.close() }
            }
            return
        }

        if (isSyn) {
            flows.remove(key)?.let {
                it.closed = true
                runCatching { it.socket?.close() }
            }
            val flow = TcpFlow(key).apply {
                expectedClientSeq = (tcp.seq + 1L) and 0xFFFFFFFFL
                clientWindow = tcp.window.coerceAtLeast(1024)
            }
            flows[key] = flow
            openTcpUpstream(flow, cfg)
            return
        }

        val flow = flows[key] ?: return
        if (flow.closed) return

        if (isAck) {
            flow.clientAckedSeq = tcp.ack
            flow.clientWindow = tcp.window.coerceAtLeast(1024)
        }

        if (tcp.payload.isNotEmpty() && flow.connected) {
            if (tcp.seq == flow.expectedClientSeq) {
                flow.expectedClientSeq = (flow.expectedClientSeq + tcp.payload.size) and 0xFFFFFFFFL
                val out = runCatching { flow.socket?.getOutputStream() }.getOrNull()
                if (out != null) {
                    val ok = runCatching {
                        out.write(tcp.payload)
                        out.flush()
                        true
                    }.getOrDefault(false)
                    if (!ok) {
                        closeWithRst(flow)
                        return
                    }
                }
                sendTcpControl(flow, HotspotIpv4Packet.TCP_ACK)
            } else {
                sendTcpControl(flow, HotspotIpv4Packet.TCP_ACK)
            }
        }

        if (isFin && !flow.clientFinReceived) {
            flow.clientFinReceived = true
            flow.expectedClientSeq = (flow.expectedClientSeq + 1L) and 0xFFFFFFFFL
            sendTcpControl(flow, HotspotIpv4Packet.TCP_ACK)
            runCatching { flow.socket?.shutdownOutput() }
        }
    }

    private fun openTcpUpstream(flow: TcpFlow, cfg: TunnelConfig) {
        val pool = workers ?: return
        pool.execute {
            val sock = Socket()
            try {
                protect(sock)
                sock.setTcpNoDelay(true)
                cfg.wifiNetwork.bindSocket(sock)
                val hostIpInt = HotspotIpv4Packet.ipv4ToInt(cfg.hostIp)
                if (hostIpInt != null && flow.key.dstIp == hostIpInt && flow.key.dstPort == cfg.httpPort) {
                    sock.connect(InetSocketAddress(cfg.hostIp, cfg.httpPort), 8000)
                } else {
                    sock.connect(InetSocketAddress(cfg.hostIp, cfg.socksPort), 8000)
                    val out = sock.getOutputStream()
                    val inp = DataInputStream(sock.getInputStream())
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    out.flush()
                    val greeting = ByteArray(2)
                    inp.readFully(greeting)
                    if (greeting[0] != 0x05.toByte() || greeting[1] != 0x00.toByte()) {
                        throw IllegalStateException("SOCKS5 greeting rejected")
                    }
                    val ipBytes = HotspotIpv4Packet.intToBytes(flow.key.dstIp)
                    val req = byteArrayOf(
                        0x05, 0x01, 0x00, 0x01,
                        ipBytes[0], ipBytes[1], ipBytes[2], ipBytes[3],
                        ((flow.key.dstPort ushr 8) and 0xFF).toByte(),
                        (flow.key.dstPort and 0xFF).toByte()
                    )
                    out.write(req)
                    out.flush()
                    val hdr = ByteArray(4)
                    inp.readFully(hdr)
                    if (hdr[1] != 0x00.toByte()) {
                        throw IllegalStateException("SOCKS5 connect failed: ${hdr[1]}")
                    }
                    when (hdr[3].toInt() and 0xFF) {
                        0x01 -> inp.readFully(ByteArray(6))
                        0x03 -> {
                            val len = inp.readUnsignedByte()
                            inp.readFully(ByteArray(len + 2))
                        }
                        0x04 -> inp.readFully(ByteArray(18))
                    }
                }
                if (flow.closed || !running.get()) {
                    runCatching { sock.close() }
                    return@execute
                }
                flow.socket = sock
                flow.connected = true
                // Send SYN+ACK (consumes 1 sequence number)
                val synAck = HotspotIpv4Packet.buildTcpPacket(
                    srcIp = flow.key.dstIp,
                    dstIp = flow.key.srcIp,
                    srcPort = flow.key.dstPort,
                    dstPort = flow.key.srcPort,
                    seq = flow.serverSeq,
                    ack = flow.expectedClientSeq,
                    flags = HotspotIpv4Packet.TCP_SYN or HotspotIpv4Packet.TCP_ACK,
                    window = 65_535,
                    mssOption = 1360
                )
                flow.serverSeq = (flow.serverSeq + 1L) and 0xFFFFFFFFL
                writeTun(synAck)

                pumpUpstreamToTun(flow, sock)
            } catch (_: Exception) {
                closeWithRst(flow)
            }
        }
    }

    private fun pumpUpstreamToTun(flow: TcpFlow, sock: Socket) {
        val buf = ByteArray(1340)
        val inp = sock.getInputStream()
        try {
            while (running.get() && !flow.closed) {
                val n = inp.read(buf)
                if (n <= 0) break
                val chunk = buf.copyOfRange(0, n)
                var spins = 0
                while (running.get() && !flow.closed && spins < 40) {
                    val inFlight = (flow.serverSeq - flow.clientAckedSeq) and 0xFFFFFFFFL
                    if (inFlight < flow.clientWindow.toLong()) break
                    Thread.sleep(5)
                    spins++
                }
                val pkt = HotspotIpv4Packet.buildTcpPacket(
                    srcIp = flow.key.dstIp,
                    dstIp = flow.key.srcIp,
                    srcPort = flow.key.dstPort,
                    dstPort = flow.key.srcPort,
                    seq = flow.serverSeq,
                    ack = flow.expectedClientSeq,
                    flags = HotspotIpv4Packet.TCP_PSH or HotspotIpv4Packet.TCP_ACK,
                    window = 65_535,
                    payload = chunk
                )
                flow.serverSeq = (flow.serverSeq + n.toLong()) and 0xFFFFFFFFL
                writeTun(pkt)
            }
            if (!flow.closed && running.get()) {
                sendTcpControl(flow, HotspotIpv4Packet.TCP_FIN or HotspotIpv4Packet.TCP_ACK)
                flow.serverSeq = (flow.serverSeq + 1L) and 0xFFFFFFFFL
            }
        } catch (_: Exception) {
            if (!flow.closed) closeWithRst(flow)
        } finally {
            flows.remove(flow.key)
            flow.closed = true
            runCatching { sock.close() }
        }
    }

    private fun sendTcpControl(flow: TcpFlow, flags: Int) {
        val pkt = HotspotIpv4Packet.buildTcpPacket(
            srcIp = flow.key.dstIp,
            dstIp = flow.key.srcIp,
            srcPort = flow.key.dstPort,
            dstPort = flow.key.srcPort,
            seq = flow.serverSeq,
            ack = flow.expectedClientSeq,
            flags = flags,
            window = 65_535
        )
        writeTun(pkt)
    }

    private fun closeWithRst(flow: TcpFlow) {
        flows.remove(flow.key)
        if (!flow.closed) {
            flow.closed = true
            sendTcpControl(flow, HotspotIpv4Packet.TCP_RST or HotspotIpv4Packet.TCP_ACK)
        }
        runCatching { flow.socket?.close() }
    }

    private fun writeTun(packet: ByteArray) {
        synchronized(writeLock) {
            runCatching {
                tunOut?.write(packet)
            }
        }
    }

    data class TunnelConfig(
        val wifiNetwork: Network,
        val hostIp: String,
        val httpPort: Int = 8080,
        val socksPort: Int = 1080,
        val dnsPort: Int = 5353
    )

    companion object {
        private const val TAG = "HotspotClientVpn"
        const val ACTION_START = "com.yilai.stuff.hotspot.VPN_START"
        const val ACTION_STOP = "com.yilai.stuff.hotspot.VPN_STOP"

        @Volatile
        var activeConfig: TunnelConfig? = null

        @Volatile
        var onRevokedCallback: (() -> Unit)? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
