package com.rahulop.tvremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Multi-method TV discovery for phone hotspots where TV IP changes on every reconnect.
 */
object TvDiscovery {

    const val HTTP_PORT = 8899
    const val WS_PORT = 8900
    const val UDP_PORT = 8898
    const val MIRROR_PORT = 8901
    private const val PREFS = "tv_remote_prefs"
    private const val KEY_LAST_IP = "last_tv_ip"

    fun getLastIp(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_IP, null)

    fun saveLastIp(context: Context, ip: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_IP, ip).apply()
    }

    fun probeTvHttp(ip: String, timeoutMs: Int = 250): Boolean {
        return try {
            Socket().use { s -> s.connect(InetSocketAddress(ip, HTTP_PORT), timeoutMs) }
            val conn = (URL("http://$ip:$HTTP_PORT/api/ping").openConnection() as HttpURLConnection).apply {
                connectTimeout = 450
                readTimeout = 450
            }
            val code = conn.responseCode
            val text = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            code == 200 && text.contains("TV Launcher")
        } catch (_: Exception) {
            false
        }
    }

    fun discoverTv(context: Context, onResult: (String?) -> Unit) {
        Thread({
            val found = AtomicReference<String?>(null)

            val last = getLastIp(context)
            if (!last.isNullOrBlank() && probeTvHttp(last, 250)) {
                found.set(last)
                onResult(last)
                return@Thread
            }

            for (arpIp in readArpIps()) {
                if (probeTvHttp(arpIp, 250)) {
                    saveLastIp(context, arpIp)
                    found.set(arpIp)
                    onResult(arpIp)
                    return@Thread
                }
            }

            val latch = CountDownLatch(1)
            val pool = Executors.newFixedThreadPool(36)

            pool.execute {
                try {
                    DatagramSocket().use { sock ->
                        sock.broadcast = true
                        sock.soTimeout = 1500
                        val req = "DISCOVER_TV_LAUNCHER".toByteArray()
                        val targets = mutableSetOf("255.255.255.255")
                        for (p in getLocalPrefixes()) targets.add("$p.255")
                        for (t in targets) {
                            try {
                                sock.send(DatagramPacket(req, req.size, Inet4Address.getByName(t), UDP_PORT))
                            } catch (_: Exception) {
                            }
                        }
                        val buf = ByteArray(1024)
                        val pkt = DatagramPacket(buf, buf.size)
                        sock.receive(pkt)
                        val body = String(pkt.data, 0, pkt.length)
                        val ip = try {
                            JSONObject(body).optString("ip", pkt.address?.hostAddress ?: "")
                        } catch (_: Exception) {
                            pkt.address?.hostAddress ?: ""
                        }
                        if (ip.isNotEmpty() && found.compareAndSet(null, ip)) {
                            saveLastIp(context, ip)
                            latch.countDown()
                        }
                    }
                } catch (_: Exception) {
                }
            }

            var nsdMgr: NsdManager? = null
            var nsdListener: NsdManager.DiscoveryListener? = null
            try {
                nsdMgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
                nsdListener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) {}
                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        if (serviceInfo.serviceName.contains("TVLauncher", ignoreCase = true)) {
                            nsdMgr?.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(si: NsdServiceInfo, err: Int) {}
                                override fun onServiceResolved(si: NsdServiceInfo) {
                                    val host = si.host?.hostAddress
                                    if (!host.isNullOrEmpty() && found.compareAndSet(null, host)) {
                                        saveLastIp(context, host)
                                        latch.countDown()
                                    }
                                }
                            })
                        }
                    }
                    override fun onServiceLost(si: NsdServiceInfo) {}
                    override fun onDiscoveryStopped(st: String) {}
                    override fun onStartDiscoveryFailed(st: String, err: Int) {}
                    override fun onStopDiscoveryFailed(st: String, err: Int) {}
                }
                nsdMgr?.discoverServices("_tvlauncher._tcp.", NsdManager.PROTOCOL_DNS_SD, nsdListener)
            } catch (_: Exception) {
            }

            val candidates = mutableListOf<String>()
            for (prefix in getLocalPrefixes()) {
                for (i in 1..254) candidates.add("$prefix.$i")
            }
            val scanLatch = CountDownLatch(candidates.size)
            for (ip in candidates) {
                pool.execute {
                    try {
                        if (found.get() == null && probeTvHttp(ip, 180)) {
                            if (found.compareAndSet(null, ip)) {
                                saveLastIp(context, ip)
                                latch.countDown()
                            }
                        }
                    } finally {
                        scanLatch.countDown()
                    }
                }
            }

            Thread {
                try {
                    scanLatch.await(3200, TimeUnit.MILLISECONDS)
                } catch (_: Exception) {
                }
                latch.countDown()
            }.start()

            try {
                latch.await(3500, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }

            try {
                if (nsdListener != null) nsdMgr?.stopServiceDiscovery(nsdListener)
            } catch (_: Exception) {
            }
            pool.shutdownNow()
            onResult(found.get())
        }, "TvDiscovery").start()
    }

    private fun readArpIps(): List<String> {
        val list = mutableListOf<String>()
        try {
            for (line in File("/proc/net/arp").readLines().drop(1)) {
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 4 && cols[0].contains(".") && cols[3] != "00:00:00:00:00:00") {
                    list.add(cols[0])
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun getLocalPrefixes(): List<String> {
        val prefixes = LinkedHashSet<String>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val prefix = ip.substringBeforeLast('.', "")
                        if (prefix.isNotEmpty() && !prefix.startsWith("127.")) prefixes.add(prefix)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return prefixes.toList()
    }
}
