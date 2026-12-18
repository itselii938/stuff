package com.eli.hotspot

import java.util.concurrent.ConcurrentHashMap

/**
 * Single deduplicated registry of phones connected to this host hotspot across
 * explicit Stuff control pings (`/ _stuff/hello`), proxy traffic, and SoftAp ARP neighbors.
 */
class HotspotClientRegistry(
    private val staleTimeoutMs: Long = 45_000L,
    private val onChanged: (count: Int, names: List<String>) -> Unit = { _, _ -> }
) {
    data class ClientEntry(
        val ip: String,
        val name: String,
        val lastSeenMs: Long,
        val explicit: Boolean
    )

    private val clients = ConcurrentHashMap<String, ClientEntry>()
    @Volatile
    private var lastSnapshot: List<String> = emptyList()

    fun register(ip: String, name: String?, nowMs: Long = System.currentTimeMillis()) {
        if (ip.isBlank()) return
        val cleanName = name?.trim()?.takeIf { it.isNotBlank() } ?: ip
        clients.compute(ip) { _, prev ->
            ClientEntry(
                ip = ip,
                name = if (cleanName != ip) cleanName else (prev?.name ?: ip),
                lastSeenMs = nowMs,
                explicit = true
            )
        }
        notifyIfChanged()
    }

    fun touch(ip: String, nowMs: Long = System.currentTimeMillis()) {
        if (ip.isBlank()) return
        clients.compute(ip) { _, prev ->
            if (prev == null) {
                ClientEntry(ip = ip, name = ip, lastSeenMs = nowMs, explicit = false)
            } else {
                prev.copy(lastSeenMs = nowMs)
            }
        }
        notifyIfChanged()
    }

    fun unregister(ip: String) {
        if (ip.isBlank()) return
        if (clients.remove(ip) != null) {
            notifyIfChanged()
        }
    }

    fun syncArpPeers(arpIps: Set<String>, nowMs: Long = System.currentTimeMillis()) {
        var changed = false
        for (ip in arpIps) {
            if (ip.isBlank()) continue
            if (!clients.containsKey(ip)) {
                clients[ip] = ClientEntry(ip = ip, name = ip, lastSeenMs = nowMs, explicit = false)
                changed = true
            }
        }
        if (changed) notifyIfChanged()
    }

    fun pruneStale(nowMs: Long = System.currentTimeMillis()) {
        val expired = clients.entries
            .filter { nowMs - it.value.lastSeenMs > staleTimeoutMs }
            .map { it.key }
        if (expired.isNotEmpty()) {
            expired.forEach { clients.remove(it) }
            notifyIfChanged()
        }
    }

    fun count(): Int = clients.size

    fun clientNames(): List<String> = clients.values
        .sortedBy { it.name.lowercase() }
        .map { it.name }

    fun clear() {
        val hadAny = clients.isNotEmpty()
        clients.clear()
        if (hadAny) notifyIfChanged()
    }

    private fun notifyIfChanged() {
        val snapshot = clientNames()
        if (snapshot != lastSnapshot) {
            lastSnapshot = snapshot
            onChanged(snapshot.size, snapshot)
        }
    }
}
