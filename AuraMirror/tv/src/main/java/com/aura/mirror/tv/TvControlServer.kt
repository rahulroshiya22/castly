package com.aura.mirror.tv

import com.aura.mirror.protocol.AuraProtocol
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Listens on UDP TV_CONTROL_PORT (8924) for JSON commands from Mirror BY RAHUL phone:
 * - Video / HLS URL casting, Audio output routing, Aspect & TV navigation
 * - TV->Phone Reverse Mirroring & Accessibility Touch/Type control
 * - Built-in Ad-Free Browser / Brave / Chrome switching & TV App Launching
 */
class TvControlServer(
    private val callback: Callback
) {

    interface Callback {
        fun onCastPlay(url: String, title: String, audioRoute: Int, posMs: Long, headers: Map<String, String> = emptyMap())
        fun onCastPause()
        fun onCastResume()
        fun onCastSeek(posMs: Long)
        fun onCastStop()
        fun onAudioRouteChanged(route: Int)
        fun onAspectChanged(fill: Boolean)
        fun onPrivacyChanged(enabled: Boolean)
        fun onSyncBeep()
        fun onMouseMove(dxNorm: Float, dyNorm: Float)
        fun onMouseClick()
        fun onVolumePct(pct: Int)
        fun onRemoteNav(key: String)
        fun onPollCastSnapshot(): VideoCastController.CastSnapshot?

        fun onTouchTap(xNorm: Float, yNorm: Float)
        fun onTouchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long)
        fun onTypeText(text: String)
        fun onGlobalNav(key: String)
        fun onLaunchApp(pkg: String)
        fun onRequestPermission(perm: String)
        fun onClosePhotoViewer()
        fun onPhoneConnected(phoneName: String, phoneIp: String, via: String)
        fun onDownloadUrlOnTv(url: String, filename: String, mimeType: String, userAgent: String)
        fun onLowLatencyMode(enabled: Boolean)
        fun onTvSpeedup()
        fun onOpenPhoneDrive(driveUrl: String)
        fun onOpenVault(tabIndex: Int = 0)
        fun onToggleMiniHud()
    }

    companion object {
        fun dispatchCommand(
            json: JSONObject,
            callback: Callback,
            senderIpFallback: String = ""
        ): Boolean {
            return when (json.optString("cmd")) {
                "cast_play" -> {
                    val url = json.optString("url")
                    val title = json.optString("title", "Video Cast")
                    val route = json.optInt("audioRoute", AuraProtocol.AUDIO_ROUTE_TV)
                    val pos = json.optLong("posMs", 0L)
                    val hdrs = mutableMapOf<String, String>()
                    val hObj = json.optJSONObject("headers")
                    if (hObj != null) {
                        val keys = hObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = hObj.optString(k)
                            if (v.isNotBlank()) hdrs[k] = v
                        }
                    }
                    if (url.isNotBlank()) callback.onCastPlay(url, title, route, pos, hdrs)
                    true
                }
                "cast_pause" -> { callback.onCastPause(); true }
                "cast_resume" -> { callback.onCastResume(); true }
                "cast_seek" -> { callback.onCastSeek(json.optLong("posMs", 0L)); true }
                "cast_stop" -> { callback.onCastStop(); true }
                "cast_poll" -> true
                "audio_route" -> {
                    callback.onAudioRouteChanged(json.optInt("route", AuraProtocol.AUDIO_ROUTE_BOTH))
                    true
                }
                "aspect" -> { callback.onAspectChanged(json.optBoolean("fill", false)); false }
                "privacy" -> { callback.onPrivacyChanged(json.optBoolean("enabled", false)); false }
                "sync_beep" -> { callback.onSyncBeep(); false }
                "mouse_move" -> {
                    callback.onMouseMove(
                        json.optDouble("dx", 0.0).toFloat(),
                        json.optDouble("dy", 0.0).toFloat()
                    )
                    false
                }
                "mouse_click" -> { callback.onMouseClick(); false }
                "vol_set" -> { callback.onVolumePct(json.optInt("pct", 50)); false }
                "nav" -> {
                    val key = json.optString("key")
                    if (key.isNotEmpty()) callback.onRemoteNav(key)
                    false
                }
                "touch_tap" -> {
                    callback.onTouchTap(
                        json.optDouble("x", 0.5).toFloat(),
                        json.optDouble("y", 0.5).toFloat()
                    )
                    false
                }
                "touch_swipe" -> {
                    callback.onTouchSwipe(
                        json.optDouble("x1", 0.5).toFloat(),
                        json.optDouble("y1", 0.7).toFloat(),
                        json.optDouble("x2", 0.5).toFloat(),
                        json.optDouble("y2", 0.3).toFloat(),
                        json.optLong("ms", 220L)
                    )
                    false
                }
                "type_text" -> {
                    callback.onTypeText(json.optString("text"))
                    false
                }
                "global_nav" -> {
                    callback.onGlobalNav(json.optString("key", "back"))
                    false
                }
                "launch_app" -> {
                    val pkg = json.optString("pkg")
                    if (pkg.isNotBlank()) callback.onLaunchApp(pkg)
                    false
                }
                "request_permission" -> {
                    val perm = json.optString("perm")
                    if (perm.isNotBlank()) callback.onRequestPermission(perm)
                    false
                }
                "close_photo" -> {
                    callback.onClosePhotoViewer()
                    false
                }
                "hello" -> {
                    val name = json.optString("phoneName", "Phone")
                    val via = json.optString("via", "Wi-Fi")
                    if (senderIpFallback.isNotBlank()) {
                        callback.onPhoneConnected(name, senderIpFallback, via)
                    }
                    true
                }
                "low_latency" -> {
                    callback.onLowLatencyMode(json.optBoolean("enabled", true))
                    false
                }
                "tv_speedup" -> {
                    callback.onTvSpeedup()
                    false
                }
                "open_phone_drive" -> {
                    val url = json.optString("url")
                    if (url.isNotBlank()) callback.onOpenPhoneDrive(url)
                    false
                }
                "open_vault" -> {
                    callback.onOpenVault(json.optInt("tab", 0))
                    false
                }
                "toggle_hud" -> {
                    callback.onToggleMiniHud()
                    false
                }
                "download_url" -> {
                    val url = json.optString("url")
                    val filename = json.optString("filename", "download.bin")
                    val mimeType = json.optString("mimeType", "")
                    val userAgent = json.optString("userAgent", "")
                    if (url.isNotBlank()) callback.onDownloadUrlOnTv(url, filename, mimeType, userAgent)
                    false
                }
                else -> false
            }
        }
    }

    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    @Volatile
    private var lastClientAddr: InetAddress? = null
    @Volatile
    private var lastClientPort: Int = 0

    fun start() {
        if (running.getAndSet(true)) return
        Thread({ runLoop() }, "MirrorTvControl").start()
    }

    fun stop() {
        running.set(false)
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    fun sendCastSnapshot(snapshot: VideoCastController.CastSnapshot) {
        val addr = lastClientAddr ?: return
        val port = lastClientPort
        if (port <= 0) return
        val bytes = snapshot.toJsonString().toByteArray(Charsets.UTF_8)
        try {
            socket?.send(DatagramPacket(bytes, bytes.size, addr, port))
        } catch (_: Exception) {
        }
    }

    private fun runLoop() {
        val buf = ByteArray(8192)
        try {
            val ds = DatagramSocket(AuraProtocol.TV_CONTROL_PORT).apply {
                reuseAddress = true
                soTimeout = 1000
            }
            socket = ds
            while (running.get()) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    ds.receive(pkt)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                lastClientAddr = pkt.address
                lastClientPort = pkt.port

                val raw = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                if (!raw.startsWith("{")) continue

                try {
                    val json = JSONObject(raw)
                    val senderIp = pkt.address.hostAddress.orEmpty()
                    if (dispatchCommand(json, callback, senderIp)) {
                        replySnapshot(ds, pkt.address, pkt.port)
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun replySnapshot(ds: DatagramSocket, addr: InetAddress, port: Int) {
        val snap = callback.onPollCastSnapshot() ?: return
        val bytes = snap.toJsonString().toByteArray(Charsets.UTF_8)
        try {
            ds.send(DatagramPacket(bytes, bytes.size, addr, port))
        } catch (_: Exception) {
        }
    }
}
