package com.auraweb.tv.sync

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * Lightweight zero-dependency local HTTP server for sending URLs, category keywords,
 * and remote D-Pad commands from a phone browser on the same Wi-Fi/hotspot.
 */
class PhoneSyncServer(
    private val context: Context,
    private val listener: Listener
) {

    interface Listener {
        fun onOpenUrlFromPhone(url: String, setAsStartup: Boolean, saveBookmark: Boolean, category: String)
        fun onRemoteKeyFromPhone(action: String)
    }

    companion object {
        const val PORT = 8787
        private const val MAX_HEADER_BYTES = 16384
        private const val MAX_BODY_BYTES = 16384
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val acceptExecutor = Executors.newSingleThreadExecutor()
    private val clientPool = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var running = false

    fun start(): String? {
        if (running) return getAccessUrl()
        return try {
            val ss = ServerSocket(PORT)
            serverSocket = ss
            running = true
            acceptExecutor.execute {
                while (running) {
                    try {
                        val client = ss.accept()
                        clientPool.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (!running) break
                    }
                }
            }
            getAccessUrl()
        } catch (_: Exception) {
            null
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    fun getAccessUrl(): String {
        val ip = getLocalIpAddress() ?: "127.0.0.1"
        return "http://$ip:$PORT"
    }

    @Suppress("DEPRECATION")
    private fun getLocalIpAddress(): String? {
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
                val name = iface.name.lowercase()
                if (name.startsWith("tun") || name.startsWith("rmnet") || name.startsWith("dummy")) continue
                val priority = when {
                    name.startsWith("wlan") || name.startsWith("ap") -> 0
                    name.startsWith("eth") -> 1
                    else -> 2
                }
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        addr.hostAddress?.let { candidates.add(priority to it) }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            try {
                sock.soTimeout = 5000
                val input = sock.getInputStream()
                val headerBytes = readUntilHeaderEnd(input) ?: return
                val headerText = String(headerBytes, Charsets.ISO_8859_1)
                val lines = headerText.split("\r\n")
                val requestLine = lines.firstOrNull() ?: return
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0) ?: "GET"
                val rawPath = parts.getOrNull(1) ?: "/"

                var contentLength = 0
                for (i in 1 until lines.size) {
                    val line = lines[i]
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        break
                    }
                }

                val body = if (contentLength in 1..MAX_BODY_BYTES) {
                    readExactBytes(input, contentLength)?.toString(Charsets.UTF_8) ?: ""
                } else ""

                val out = sock.getOutputStream()
                when {
                    method == "POST" && rawPath.startsWith("/api/open") -> {
                        val params = parseFormOrJson(body)
                        val url = params["url"]?.trim() ?: ""
                        val startup = params["startup"] == "true" || params["startup"] == "1"
                        val bookmark = params["bookmark"] == "true" || params["bookmark"] == "1"
                        val category = params["category"]?.trim() ?: ""
                        if (url.isNotEmpty()) {
                            mainHandler.post {
                                listener.onOpenUrlFromPhone(url, startup, bookmark, category)
                            }
                            writeResponse(out, 200, "application/json", """{"ok":true}""")
                        } else {
                            writeResponse(out, 400, "application/json", """{"ok":false,"error":"empty url"}""")
                        }
                    }
                    method == "POST" && rawPath.startsWith("/api/key") -> {
                        val params = parseFormOrJson(body)
                        val action = params["action"]?.trim() ?: ""
                        if (action.isNotEmpty()) {
                            mainHandler.post { listener.onRemoteKeyFromPhone(action) }
                        }
                        writeResponse(out, 200, "application/json", """{"ok":true}""")
                    }
                    else -> {
                        writeResponse(out, 200, "text/html; charset=utf-8", buildPhoneHtml())
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun readUntilHeaderEnd(input: InputStream): ByteArray? {
        val baos = ByteArrayOutputStream()
        var matched = 0
        while (baos.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            matched = when {
                matched == 0 && b == '\r'.code -> 1
                matched == 1 && b == '\n'.code -> 2
                matched == 2 && b == '\r'.code -> 3
                matched == 3 && b == '\n'.code -> return baos.toByteArray()
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return null
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray? {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(buf, offset, count - offset)
            if (n <= 0) break
            offset += n
        }
        return if (offset == count) buf else buf.copyOf(offset)
    }

    private fun parseFormOrJson(raw: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            return try {
                val obj = JSONObject(trimmed)
                obj.keys().forEach { k -> map[k] = obj.optString(k, "") }
                map
            } catch (_: Exception) {
                map
            }
        }
        trimmed.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun writeResponse(out: OutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = if (status == 200) "OK" else "Bad Request"
        val headers = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun buildPhoneHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
        <meta charset="utf-8"/>
        <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"/>
        <title>AuraWebTV Remote</title>
        <style>
          *{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif}
          body{margin:0;padding:18px;background:#070B13;color:#F8FAFC}
          .card{background:#0F172A;border:1px solid rgba(255,255,255,.1);border-radius:18px;padding:16px;margin-bottom:14px}
          h1{font-size:20px;margin:0 0 4px;color:#22D3EE}
          p{font-size:13px;color:#94A3B8;margin:0 0 12px}
          input{width:100%;padding:12px;border-radius:12px;border:1px solid #334155;background:#020617;color:#fff;font-size:15px;margin-bottom:10px}
          label{display:flex;align-items:center;gap:8px;font-size:14px;color:#CBD5E1;margin-bottom:8px}
          label input{width:auto;margin:0}
          .btn{width:100%;padding:13px;border:0;border-radius:12px;font-size:15px;font-weight:700;background:#22D3EE;color:#041018;cursor:pointer}
          .grid{display:grid;grid-template-columns:repeat(3,1fr);gap:8px}
          .rbtn{padding:14px 8px;border:1px solid rgba(255,255,255,.12);border-radius:12px;background:#1E293B;color:#F8FAFC;font-weight:600;font-size:14px}
          .rbtn.ok{background:#F59E0B;color:#041018;border:0}
          #msg{font-size:13px;color:#10B981;margin-top:8px;min-height:18px}
        </style>
        </head>
        <body>
          <div class="card">
            <h1>AuraWebTV</h1>
            <p>Send any web URL &amp; auto-category directly to your TV</p>
            <input id="url" type="url" placeholder="https://..." autocomplete="off"/>
            <input id="cat" type="text" placeholder="Auto-select category (optional, e.g. India)"/>
            <label><input id="startup" type="checkbox" checked/> Set as Auto-Launch Startup URL</label>
            <label><input id="bm" type="checkbox" checked/> Save to Home Bookmarks</label>
            <button class="btn" onclick="sendUrl()">Open on TV</button>
            <div id="msg"></div>
          </div>
          <div class="card">
            <p style="margin-bottom:10px">TV Remote Pad</p>
            <div class="grid">
              <button class="rbtn" onclick="k('home')">Home</button>
              <button class="rbtn" onclick="k('up')">Up</button>
              <button class="rbtn" onclick="k('menu')">Menu</button>
              <button class="rbtn" onclick="k('left')">Left</button>
              <button class="rbtn ok" onclick="k('ok')">OK</button>
              <button class="rbtn" onclick="k('right')">Right</button>
              <button class="rbtn" onclick="k('back')">Back</button>
              <button class="rbtn" onclick="k('down')">Down</button>
              <button class="rbtn" onclick="k('cursor')">Cursor</button>
            </div>
          </div>
          <script>
            async function sendUrl(){
              const url=document.getElementById('url').value.trim();
              if(!url)return;
              const r=await fetch('/api/open',{method:'POST',headers:{'Content-Type':'application/json'},
                body:JSON.stringify({url,category:document.getElementById('cat').value.trim(),
                  startup:document.getElementById('startup').checked,bookmark:document.getElementById('bm').checked})});
              document.getElementById('msg').textContent=r.ok?'Sent to TV!':'Error sending URL';
            }
            function k(action){
              fetch('/api/key',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({action})});
            }
          </script>
        </body>
        </html>
    """.trimIndent()
}
