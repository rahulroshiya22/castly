package com.aura.mirror.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.aura.mirror.protocol.AuraProtocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Responds to AuraMirrorPhone UDP probes on port 8920 and advertises via NSD (_auramirror._tcp.).
 */
class MirrorDiscoveryServer(private val context: Context) {

    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    private var nsdManager: NsdManager? = null
    private var regListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start() {
        if (running.getAndSet(true)) return
        acquireMulticastLock()
        startUdpResponder()
        registerNsd()
    }

    fun stop() {
        running.set(false)
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        unregisterNsd()
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val lock = wm.createMulticastLock("AuraMirrorDiscovery").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {
        }
        multicastLock = null
    }

    fun getFriendlyTvName(): String {
        val model = Build.MODEL.trim().ifBlank { "Smart TV" }
        return if (model.contains("TV", ignoreCase = true)) model else "$model TV"
    }

    private fun startUdpResponder() {
        Thread({
            try {
                val ds = DatagramSocket(AuraProtocol.DISCOVERY_PORT).apply {
                    reuseAddress = true
                    broadcast = true
                }
                socket = ds
                val buf = ByteArray(256)
                while (running.get()) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (msg == AuraProtocol.DISCOVER_QUERY) {
                        val ip = getLocalIpAddress() ?: ""
                        val payload = "${AuraProtocol.DISCOVER_PREFIX}${getFriendlyTvName()}|$ip".toByteArray(Charsets.UTF_8)
                        val reply = DatagramPacket(payload, payload.size, pkt.address, pkt.port)
                        ds.send(reply)
                    }
                }
            } catch (_: Exception) {
            }
        }, "AuraDiscoveryUDP").start()
    }

    private fun registerNsd() {
        try {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val info = NsdServiceInfo().apply {
                serviceName = "MirrorByRahulTV-${Build.MODEL}"
                serviceType = "_auramirror._tcp."
                port = AuraProtocol.DISCOVERY_PORT
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
            }
            regListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun unregisterNsd() {
        try {
            regListener?.let { nsdManager?.unregisterService(it) }
        } catch (_: Exception) {
        }
        regListener = null
    }

    @Suppress("DEPRECATION")
    fun getNetworkName(): String {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val raw = wm?.connectionInfo?.ssid?.trim()?.trim('"') ?: ""
            if (raw.isNotBlank() && !raw.equals("<unknown ssid>", ignoreCase = true)) {
                raw
            } else {
                "Wi-Fi / Hotspot"
            }
        } catch (_: Exception) {
            "Wi-Fi / Hotspot"
        }
    }

    @Suppress("DEPRECATION")
    fun getLocalIpAddress(): String? {
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ipInt = wm?.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                return "${ipInt and 0xff}.${ipInt shr 8 and 0xff}.${ipInt shr 16 and 0xff}.${ipInt shr 24 and 0xff}"
            }
        } catch (_: Exception) {
        }
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val n = iface.name.lowercase()
                if (n.startsWith("tun") || n.startsWith("rmnet") || n.startsWith("dummy")) continue
                val prio = when {
                    n.startsWith("wlan") || n.startsWith("ap") -> 0
                    n.startsWith("eth") -> 1
                    else -> 2
                }
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        addr.hostAddress?.let { candidates.add(prio to it) }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }
}
