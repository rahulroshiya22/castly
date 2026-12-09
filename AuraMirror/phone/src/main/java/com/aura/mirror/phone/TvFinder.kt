package com.aura.mirror.phone

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import com.aura.mirror.protocol.AuraProtocol
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredTv(
    val name: String,
    val ip: String,
    val via: String = "Network",
    val latencyMs: Long = 0L
)

enum class ConnectionMode {
    AUTO,
    HOTSPOT,
    WIFI
}

/**
 * Discovers AuraMirrorTV across both Wi-Fi routers and Phone Mobile Hotspots.
 * - Reads local ARP neighbor table first for instant (<50ms) hotspot discovery
 * - Binds probes to local non-cellular IPv4 interfaces so 4G/5G data never steals packets
 * - Preserves full broadcast + NSD + subnet sweep compatibility
 */
class TvFinder(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private data class NetEndpoint(
        val ifaceName: String,
        val localAddr: Inet4Address,
        val prefix: String,
        val isLikelyHotspot: Boolean
    )

    fun findFirstTv(mode: ConnectionMode = ConnectionMode.AUTO, onResult: (DiscoveredTv?) -> Unit) {
        findAllTvs(mode, stopOnFirst = true) { list ->
            onResult(list.firstOrNull())
        }
    }

    fun findAllTvs(
        mode: ConnectionMode = ConnectionMode.AUTO,
        stopOnFirst: Boolean = false,
        onResult: (List<DiscoveredTv>) -> Unit
    ) {
        val foundMap = java.util.concurrent.ConcurrentHashMap<String, DiscoveredTv>()
        val delivered = AtomicBoolean(false)
        val probeBytes = AuraProtocol.DISCOVER_QUERY.toByteArray(Charsets.UTF_8)
        val startedMs = System.currentTimeMillis()

        fun addAndMaybeFinish(tv: DiscoveredTv) {
            foundMap.putIfAbsent(tv.ip, tv)
            if (stopOnFirst && delivered.compareAndSet(false, true)) {
                mainHandler.post { onResult(listOf(tv)) }
            }
        }

        fun finishAll() {
            if (delivered.compareAndSet(false, true)) {
                val sorted = foundMap.values.sortedBy { it.latencyMs }
                mainHandler.post { onResult(sorted) }
            }
        }

        var nsdMgr: NsdManager? = null
        var nsdListener: NsdManager.DiscoveryListener? = null
        if (mode != ConnectionMode.HOTSPOT) {
            try {
                nsdMgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
                nsdListener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String?) {}
                    override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                        if (serviceInfo == null || (stopOnFirst && delivered.get())) return
                        @Suppress("DEPRECATION")
                        nsdMgr?.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) {}
                            override fun onServiceResolved(si: NsdServiceInfo?) {
                                @Suppress("DEPRECATION")
                                val ip = si?.host?.hostAddress ?: return
                                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                                addAndMaybeFinish(DiscoveredTv(si.serviceName ?: "Smart TV", ip, "Wi-Fi", elapsed))
                            }
                        })
                    }
                    override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                    override fun onDiscoveryStopped(serviceType: String?) {}
                    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                }
                nsdMgr?.discoverServices("_auramirror._tcp.", NsdManager.PROTOCOL_DNS_SD, nsdListener)
            } catch (_: Exception) {
            }
        }

        Thread({
            var sock: DatagramSocket? = null
            var pool: java.util.concurrent.ExecutorService? = null
            try {
                val endpoints = getActiveEndpoints(mode)
                sock = if (endpoints.size == 1) {
                    DatagramSocket(0, endpoints.first().localAddr)
                } else {
                    DatagramSocket()
                }.apply {
                    broadcast = true
                    soTimeout = if (stopOnFirst) 1600 else 1100
                }
                val activeSocket = sock

                val arpIps = readArpNeighbors(endpoints.map { it.prefix })
                for (ip in arpIps) {
                    if (stopOnFirst && delivered.get()) break
                    try {
                        val addr = InetAddress.getByName(ip)
                        activeSocket.send(DatagramPacket(probeBytes, probeBytes.size, addr, AuraProtocol.DISCOVERY_PORT))
                    } catch (_: Exception) {
                    }
                }

                for (ep in endpoints) {
                    try {
                        val bcast = InetAddress.getByName("${ep.prefix}.255")
                        activeSocket.send(DatagramPacket(probeBytes, probeBytes.size, bcast, AuraProtocol.DISCOVERY_PORT))
                    } catch (_: Exception) {
                    }
                }
                if (mode != ConnectionMode.HOTSPOT) {
                    try {
                        activeSocket.send(
                            DatagramPacket(
                                probeBytes,
                                probeBytes.size,
                                InetAddress.getByName("255.255.255.255"),
                                AuraProtocol.DISCOVERY_PORT
                            )
                        )
                    } catch (_: Exception) {
                    }
                }

                val exec = Executors.newFixedThreadPool(8)
                pool = exec
                for (ep in endpoints) {
                    val targets = (1..254).map { "${ep.prefix}.$it" }.filterNot { it in arpIps }
                    for (batch in targets.chunked(32)) {
                        exec.execute {
                            for (ip in batch) {
                                if (stopOnFirst && delivered.get()) return@execute
                                try {
                                    val addr = InetAddress.getByName(ip)
                                    activeSocket.send(
                                        DatagramPacket(probeBytes, probeBytes.size, addr, AuraProtocol.DISCOVERY_PORT)
                                    )
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
                exec.shutdown()

                val respBuf = ByteArray(256)
                val collectWindowMs = if (stopOnFirst) 1900L else 1700L
                while (!(stopOnFirst && delivered.get()) && System.currentTimeMillis() - startedMs < collectWindowMs) {
                    try {
                        val resp = DatagramPacket(respBuf, respBuf.size)
                        activeSocket.receive(resp)
                        val text = String(resp.data, 0, resp.length, Charsets.UTF_8).trim()
                        if (text.startsWith(AuraProtocol.DISCOVER_PREFIX)) {
                            val parts = text.removePrefix(AuraProtocol.DISCOVER_PREFIX).split("|")
                            val name = parts.getOrNull(0)?.ifBlank { "Smart TV" } ?: "Smart TV"
                            val reportedIp = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
                                ?: resp.address.hostAddress.orEmpty()
                            if (reportedIp.isNotBlank()) {
                                val viaLabel = when (mode) {
                                    ConnectionMode.HOTSPOT -> "Hotspot"
                                    ConnectionMode.WIFI -> "Wi-Fi"
                                    ConnectionMode.AUTO -> {
                                        val matchHotspot = endpoints.any {
                                            it.isLikelyHotspot && reportedIp.startsWith("${it.prefix}.")
                                        }
                                        if (matchHotspot) "Hotspot" else "Wi-Fi"
                                    }
                                }
                                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                                addAndMaybeFinish(DiscoveredTv(name, reportedIp, viaLabel, elapsed))
                                if (stopOnFirst) break
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        if (foundMap.isNotEmpty() || stopOnFirst) break
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { pool?.shutdownNow() } catch (_: Exception) {}
                try { sock?.close() } catch (_: Exception) {}
                try { nsdListener?.let { nsdMgr?.stopServiceDiscovery(it) } } catch (_: Exception) {}
                finishAll()
            }
        }, "AuraTvFinder").start()
    }

    private fun readArpNeighbors(prefixes: List<String>): List<String> {
        val result = ArrayList<String>()
        try {
            val arpFile = File("/proc/net/arp")
            if (!arpFile.canRead()) return result
            arpFile.forEachLine { line ->
                val cols = line.trim().split(Regex("\\s+"))
                val ip = cols.firstOrNull() ?: return@forEachLine
                if (ip.contains('.') && prefixes.any { ip.startsWith("$it.") }) {
                    result.add(ip)
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun getActiveEndpoints(mode: ConnectionMode): List<NetEndpoint> {
        val all = ArrayList<NetEndpoint>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val n = iface.name.lowercase()
                if (n.startsWith("tun") || n.startsWith("rmnet") || n.startsWith("ccmni") ||
                    n.startsWith("dummy") || n.startsWith("v4-")
                ) {
                    continue
                }
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val lastDot = ip.lastIndexOf('.')
                        if (lastDot <= 0) continue
                        val prefix = ip.substring(0, lastDot)
                        val isHotspot = n.startsWith("ap") || n.startsWith("swlan") ||
                            n.startsWith("softap") || n.contains("tether") ||
                            ip.startsWith("192.168.43.") || ip.startsWith("192.168.137.")
                        all.add(NetEndpoint(n, addr, prefix, isHotspot))
                    }
                }
            }
        } catch (_: Exception) {
        }

        val filtered = when (mode) {
            ConnectionMode.HOTSPOT -> all.filter { it.isLikelyHotspot }.ifEmpty { all }
            ConnectionMode.WIFI -> all.filter { !it.isLikelyHotspot }.ifEmpty { all }
            ConnectionMode.AUTO -> all.sortedByDescending { it.isLikelyHotspot }
        }
        return filtered
    }
}
