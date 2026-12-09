package com.aura.mirror.phone

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.aura.mirror.protocol.AuraProtocol
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.net.SocketTimeoutException

/**
 * UDP JSON client targeting TV_CONTROL_PORT (8924) for:
 * - True Video/HLS Cast playback control & telemetry polling
 * - Live Audio Output switching (Both / TV Only / Phone Only / Mute All)
 * - TV Remote D-Pad, Volume, Back & Aspect commands
 */
object PhoneControlClient {

    data class CastTelemetry(
        val state: String,
        val posMs: Long,
        val durMs: Long,
        val title: String,
        val audioRoute: Int,
        val error: String
    )

    fun pingTvByIpAsync(tvIp: String, viaLabel: String = "Direct", onResult: (DiscoveredTv?) -> Unit) {
        val cleanIp = tvIp.trim()
        if (cleanIp.isEmpty()) {
            onResult(null)
            return
        }
        Thread {
            val probeBytes = AuraProtocol.DISCOVER_QUERY.toByteArray(Charsets.UTF_8)
            val startMs = System.currentTimeMillis()
            var result: DiscoveredTv? = null
            try {
                DatagramSocket().use { ds ->
                    ds.soTimeout = 1000
                    val addr = InetAddress.getByName(cleanIp)
                    ds.send(DatagramPacket(probeBytes, probeBytes.size, addr, AuraProtocol.DISCOVERY_PORT))
                    val buf = ByteArray(256)
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (text.startsWith(AuraProtocol.DISCOVER_PREFIX)) {
                        val parts = text.removePrefix(AuraProtocol.DISCOVER_PREFIX).split("|")
                        val name = parts.getOrNull(0)?.ifBlank { "Smart TV" } ?: "Smart TV"
                        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        result = DiscoveredTv(name, cleanIp, viaLabel, elapsed)
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: Exception) {
            }
            onResult(result)
        }.start()
    }

    fun sendCommand(tvIp: String, json: JSONObject, expectReply: Boolean = false): CastTelemetry? {
        if (tvIp.isBlank()) return null
        return try {
            val addr = InetAddress.getByName(tvIp.trim())
            val data = json.toString().toByteArray(Charsets.UTF_8)
            DatagramSocket().use { ds ->
                ds.soTimeout = if (expectReply) 900 else 300
                ds.send(DatagramPacket(data, data.size, addr, AuraProtocol.TV_CONTROL_PORT))
                if (!expectReply) return null
                val buf = ByteArray(4096)
                val reply = DatagramPacket(buf, buf.size)
                ds.receive(reply)
                val raw = String(reply.data, 0, reply.length, Charsets.UTF_8).trim()
                if (!raw.startsWith("{")) return null
                val obj = JSONObject(raw)
                if (obj.optString("evt") != "cast_state") return null
                CastTelemetry(
                    state = obj.optString("state", "idle"),
                    posMs = obj.optLong("posMs", 0L),
                    durMs = obj.optLong("durMs", 0L),
                    title = obj.optString("title", ""),
                    audioRoute = obj.optInt("audioRoute", AuraProtocol.AUDIO_ROUTE_TV),
                    error = obj.optString("err", "")
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun sendAudioRouteAsync(tvIp: String, route: Int) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "audio_route").put("route", route),
                expectReply = false
            )
        }.start()
    }

    fun sendRemoteNavAsync(tvIp: String, key: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "nav").put("key", key),
                expectReply = false
            )
        }.start()
    }

    fun sendAspectAsync(tvIp: String, fill: Boolean) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "aspect").put("fill", fill),
                expectReply = false
            )
        }.start()
    }

    fun sendPrivacyAsync(tvIp: String, enabled: Boolean) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "privacy").put("enabled", enabled),
                expectReply = false
            )
        }.start()
    }

    fun sendSyncBeepAsync(tvIp: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "sync_beep"),
                expectReply = false
            )
        }.start()
    }

    fun sendMouseMoveAsync(tvIp: String, dxNorm: Float, dyNorm: Float) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "mouse_move").put("dx", dxNorm.toDouble()).put("dy", dyNorm.toDouble()),
                expectReply = false
            )
        }.start()
    }

    fun sendMouseClickAsync(tvIp: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "mouse_click"),
                expectReply = false
            )
        }.start()
    }

    fun sendVolumePctAsync(tvIp: String, pct: Int) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "vol_set").put("pct", pct.coerceIn(0, 100)),
                expectReply = false
            )
        }.start()
    }

    fun sendLowLatencyAsync(tvIp: String, enabled: Boolean) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "low_latency").put("enabled", enabled),
                expectReply = false
            )
        }.start()
    }

    fun sendTvSpeedupAsync(tvIp: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "tv_speedup"),
                expectReply = false
            )
        }.start()
    }

    fun sendOpenPhoneDriveAsync(tvIp: String, driveBaseUrl: String) {
        if (tvIp.isBlank() || driveBaseUrl.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "open_phone_drive").put("url", driveBaseUrl),
                expectReply = false
            )
        }.start()
    }

    fun sendOpenVaultAsync(tvIp: String, tab: Int = 0) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "open_vault").put("tab", tab),
                expectReply = false
            )
        }.start()
    }

    fun sendToggleHudAsync(tvIp: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "toggle_hud"),
                expectReply = false
            )
        }.start()
    }

    fun sendTouchTapAsync(tvIp: String, xNorm: Float, yNorm: Float) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "touch_tap").put("x", xNorm.toDouble()).put("y", yNorm.toDouble()),
                expectReply = false
            )
        }.start()
    }

    fun sendTouchSwipeAsync(tvIp: String, x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 220L) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject()
                    .put("cmd", "touch_swipe")
                    .put("x1", x1.toDouble())
                    .put("y1", y1.toDouble())
                    .put("x2", x2.toDouble())
                    .put("y2", y2.toDouble())
                    .put("durationMs", durationMs),
                expectReply = false
            )
        }.start()
    }

    fun sendTypeTextAsync(tvIp: String, text: String) {
        if (tvIp.isBlank() || text.isEmpty()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "type_text").put("text", text),
                expectReply = false
            )
        }.start()
    }

    fun sendGlobalNavAsync(tvIp: String, key: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "global_nav").put("key", key),
                expectReply = false
            )
        }.start()
    }

    fun sendOpenBrowserAsync(tvIp: String, url: String, browserMode: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject()
                    .put("cmd", "open_browser")
                    .put("url", url)
                    .put("browser", browserMode),
                expectReply = false
            )
        }.start()
    }

    fun sendLaunchAppAsync(tvIp: String, pkg: String) {
        if (tvIp.isBlank() || pkg.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "launch_app").put("pkg", pkg),
                expectReply = false
            )
        }.start()
    }

    fun sendRequestPermissionAsync(tvIp: String, perm: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "request_permission").put("perm", perm),
                expectReply = false
            )
        }.start()
    }

    fun sendClosePhotoAsync(tvIp: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "close_photo"),
                expectReply = false
            )
        }.start()
    }

    fun sendHelloAsync(tvIp: String, phoneName: String, via: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject()
                    .put("cmd", "hello")
                    .put("phoneName", phoneName)
                    .put("via", via),
                expectReply = false
            )
        }.start()
    }

    fun sendBrowserActionAsync(tvIp: String, action: String) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "browser_action").put("action", action),
                expectReply = false
            )
        }.start()
    }

    fun sendBrowserScrollAsync(tvIp: String, yPct: Float) {
        if (tvIp.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject().put("cmd", "browser_scroll").put("yPct", yPct.coerceIn(0f, 1f).toDouble()),
                expectReply = false
            )
        }.start()
    }

    fun sendDownloadUrlToTvAsync(
        tvIp: String,
        url: String,
        filename: String,
        mimeType: String,
        userAgent: String
    ) {
        if (tvIp.isBlank() || url.isBlank()) return
        Thread {
            sendCommand(
                tvIp,
                JSONObject()
                    .put("cmd", "download_url")
                    .put("url", url)
                    .put("filename", filename)
                    .put("mimeType", mimeType)
                    .put("userAgent", userAgent),
                expectReply = false
            )
        }.start()
    }

    data class TvRemoteApp(
        val name: String,
        val pkg: String
    )

    data class TvStatusSnapshot(
        val storageFreeMb: Long = 0L,
        val storageTotalMb: Long = 0L,
        val ramFreeMb: Long = 0L,
        val ramTotalMb: Long = 0L,
        val accessibilityEnabled: Boolean = false,
        val reverseMirrorActive: Boolean = false,
        val canInstallApks: Boolean = true,
        val browsers: List<String> = emptyList()
    )

    fun fetchTvStatusAndAppsAsync(
        tvIp: String,
        onResult: (TvStatusSnapshot?, List<TvRemoteApp>?) -> Unit
    ) {
        if (tvIp.isBlank()) {
            onResult(null, null)
            return
        }
        Thread {
            var snap: TvStatusSnapshot? = null
            var apps: List<TvRemoteApp>? = null
            try {
                val statusJson = httpGetString("http://$tvIp:${AuraProtocol.TV_HTTP_PORT}/status")
                if (statusJson != null) {
                    val j = JSONObject(statusJson)
                    val brArr = j.optJSONArray("browsers")
                    val brList = mutableListOf<String>()
                    if (brArr != null) {
                        for (i in 0 until brArr.length()) {
                            val item = brArr.optJSONObject(i)
                            val mode = item?.optString("mode")?.ifBlank { item.optString("id") } ?: brArr.optString(i)
                            if (mode.isNotBlank()) brList.add(mode)
                        }
                    }
                    snap = TvStatusSnapshot(
                        storageFreeMb = j.optLong("storageFreeMb", 0L),
                        storageTotalMb = j.optLong("storageTotalMb", 0L),
                        ramFreeMb = j.optLong("ramFreeMb", 0L),
                        ramTotalMb = j.optLong("ramTotalMb", 0L),
                        accessibilityEnabled = j.optBoolean("accessibilityEnabled", false),
                        reverseMirrorActive = j.optBoolean("reverseMirrorActive", false),
                        canInstallApks = j.optBoolean("canInstallApks", true),
                        browsers = brList
                    )
                }
            } catch (_: Exception) {
            }
            try {
                val appsJson = httpGetString("http://$tvIp:${AuraProtocol.TV_HTTP_PORT}/apps")
                if (appsJson != null) {
                    val arr = JSONObject(appsJson).optJSONArray("apps") ?: JSONArray()
                    val list = mutableListOf<TvRemoteApp>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name")
                        val pkg = obj.optString("package")
                        if (name.isNotBlank() && pkg.isNotBlank()) {
                            list.add(TvRemoteApp(name, pkg))
                        }
                    }
                    apps = list
                }
            } catch (_: Exception) {
            }
            onResult(snap, apps)
        }.start()
    }

    fun uploadFileToTvAsync(
        tvIp: String,
        context: Context,
        uri: Uri,
        kind: String,
        onProgress: (Int) -> Unit,
        onDone: (Boolean, String) -> Unit
    ) {
        if (tvIp.isBlank()) {
            onDone(false, "Connect TV first")
            return
        }
        Thread {
            var conn: HttpURLConnection? = null
            try {
                val cr = context.contentResolver
                var displayName = "upload.bin"
                var fileSize = -1L
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = c.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0) fileSize = c.getLong(sizeIdx)
                    }
                }
                val encodedName = URLEncoder.encode(displayName, "UTF-8")
                val url = URL("http://$tvIp:${AuraProtocol.TV_HTTP_PORT}/upload?kind=$kind&name=$encodedName")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 4000
                    readTimeout = 30000
                    setRequestProperty("Content-Type", "application/octet-stream")
                    if (fileSize > 0) {
                        setFixedLengthStreamingMode(fileSize)
                    } else {
                        setChunkedStreamingMode(16384)
                    }
                }
                cr.openInputStream(uri)?.use { input ->
                    conn.outputStream.use { out ->
                        val buf = ByteArray(16384)
                        var total = 0L
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                            total += r
                            if (fileSize > 0) {
                                onProgress(((total * 100L) / fileSize).toInt().coerceIn(0, 100))
                            }
                        }
                        out.flush()
                    }
                } ?: run {
                    onDone(false, "Cannot read selected file")
                    return@Thread
                }
                val code = conn.responseCode
                val body = try {
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    stream?.bufferedReader()?.readText() ?: ""
                } catch (_: Exception) {
                    ""
                }
                if (code in 200..299) {
                    onDone(true, "Sent $displayName to TV")
                } else {
                    val msg = try {
                        JSONObject(body).optString("error").ifBlank { "TV rejected upload ($code)" }
                    } catch (_: Exception) {
                        "TV rejected upload ($code)"
                    }
                    onDone(false, msg)
                }
            } catch (e: Exception) {
                onDone(false, e.message ?: "Upload failed")
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    private fun httpGetString(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2500
            }
            if (conn.responseCode in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
