package com.ultratv.launcher.services

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import com.ultratv.launcher.utils.Constants
import com.ultratv.launcher.utils.SystemUtils
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Handles automatic discovery even when the phone hotspot IP changes on every reboot/reconnect:
 * 1) UDP Discovery Responder on port 8898
 * 2) Android NSD (mDNS) registration (_tvlauncher._tcp.)
 */
class DiscoveryHelper(private val context: Context) {

    companion object {
        private const val TAG = "DiscoveryHelper"
        const val UDP_DISCOVERY_PORT = 8898
        const val MIRROR_PORT = 8901
        const val SERVICE_TYPE = "_tvlauncher._tcp."
        const val SERVICE_NAME = "TVLauncher-RahulOP"
    }

    private val running = AtomicBoolean(false)
    private var udpSocket: DatagramSocket? = null
    private var nsdManager: NsdManager? = null
    private var regListener: NsdManager.RegistrationListener? = null

    fun start() {
        if (running.getAndSet(true)) return
        startUdpResponder()
        registerNsd()
    }

    fun refreshNetwork() {
        unregisterNsd()
        if (running.get()) {
            registerNsd()
        }
    }

    fun stop() {
        running.set(false)
        try {
            udpSocket?.close()
        } catch (_: Exception) {
        }
        udpSocket = null
        unregisterNsd()
    }

    private fun buildAnnouncementPayload(): ByteArray {
        val ip = SystemUtils.getDeviceIpAddress(context)
        val json = JSONObject().apply {
            put("app", Constants.APP_NAME)
            put("developer", Constants.DEVELOPER_NAME)
            put("model", Build.MODEL)
            put("ip", ip)
            put("httpPort", Constants.WEB_SERVER_PORT)
            put("wsPort", Constants.WEBSOCKET_PORT)
            put("mirrorPort", MIRROR_PORT)
        }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    private fun startUdpResponder() {
        Thread({
            try {
                val sock = DatagramSocket(UDP_DISCOVERY_PORT).apply {
                    broadcast = true
                    reuseAddress = true
                }
                udpSocket = sock
                val buf = ByteArray(512)
                Log.i(TAG, "UDP discovery listening on port $UDP_DISCOVERY_PORT")
                while (running.get()) {
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    if (msg.startsWith("DISCOVER_TV") || msg == "PING") {
                        val payload = buildAnnouncementPayload()
                        val reply = DatagramPacket(
                            payload,
                            payload.size,
                            packet.address ?: InetAddress.getByName("255.255.255.255"),
                            packet.port
                        )
                        sock.send(reply)
                    }
                }
            } catch (e: Exception) {
                if (running.get()) Log.w(TAG, "UDP discovery stopped: ${e.message}")
            }
        }, "TVDiscoveryUDP").start()
    }

    private fun registerNsd() {
        try {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val info = NsdServiceInfo().apply {
                serviceName = SERVICE_NAME
                serviceType = SERVICE_TYPE
                port = Constants.WEB_SERVER_PORT
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    Log.i(TAG, "NSD registered: ${serviceInfo.serviceName}")
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "NSD registration failed: $errorCode")
                }
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            regListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "NSD unavailable: ${e.message}")
        }
    }

    private fun unregisterNsd() {
        try {
            val l = regListener
            if (l != null) {
                nsdManager?.unregisterService(l)
            }
        } catch (_: Exception) {
        }
        regListener = null
    }
}
