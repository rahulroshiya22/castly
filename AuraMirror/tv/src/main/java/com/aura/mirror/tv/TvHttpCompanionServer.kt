package com.aura.mirror.tv

import android.content.Context
import android.os.Environment
import com.aura.mirror.protocol.AuraProtocol
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight zero-dependency HTTP+CORS bridge on port TV_HTTP_PORT (8926) powering:
 * - GET /status (TV name, live storage MB, free RAM, permissions, cast state)
 * - GET /apps (installed TV browsers & launchable apps list)
 * - POST /cmd (unified command dispatch)
 * - POST /upload?kind=apk|image|file&name=... (16KB-chunk streaming directly to disk; zero OOM on 487MB TV)
 */
class TvHttpCompanionServer(
    private val context: Context,
    private val callback: TvControlServer.Callback,
    private val statusProvider: () -> JSONObject,
    private val onFileUploaded: (kind: String, file: File) -> Unit
) {

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(4)

    fun start() {
        if (running.getAndSet(true)) return
        Thread({ acceptLoop() }, "MirrorHttpCompanion").start()
    }

    fun stop() {
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
    }

    private fun acceptLoop() {
        try {
            val ss = ServerSocket(AuraProtocol.TV_HTTP_PORT).apply { reuseAddress = true }
            serverSocket = ss
            while (running.get()) {
                val client = try { ss.accept() } catch (_: Exception) { break }
                pool.execute { handleClient(client) }
            }
        } catch (_: Exception) {
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream(), 16384)
            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = String(headerBytes, Charsets.UTF_8)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            val method = requestLine.getOrNull(0)?.uppercase() ?: "GET"
            val fullTarget = requestLine.getOrNull(1) ?: "/"
            val path = fullTarget.substringBefore("?")
            val query = fullTarget.substringAfter("?", "")

            var contentLength = -1L
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx > 0 && line.substring(0, idx).trim().equals("Content-Length", true)) {
                    contentLength = line.substring(idx + 1).trim().toLongOrNull() ?: -1L
                }
            }

            if (method == "OPTIONS") {
                writeResponse(socket.getOutputStream(), "204 No Content", "")
                return
            }

            if (method == "POST" && path == "/cmd") {
                val len = contentLength.coerceIn(0L, 16384L).toInt()
                val body = if (len > 0) readExact(input, len) else ByteArray(0)
                val raw = String(body, Charsets.UTF_8).trim()
                if (raw.startsWith("{")) {
                    val senderIp = socket.inetAddress.hostAddress.orEmpty()
                    TvControlServer.dispatchCommand(JSONObject(raw), callback, senderIp)
                }
                writeResponse(socket.getOutputStream(), "200 OK", statusProvider().toString())
                return
            }

            if (method == "POST" && path == "/upload") {
                handleUpload(socket, input, query, contentLength)
                return
            }

            if (method == "GET" && path == "/apps") {
                val browsers = TvDeviceStats.getInstalledBrowsers(context)
                val appsArr = TvDeviceStats.getLaunchableAppsJson(context)
                val stats = TvDeviceStats.readStats(context)
                val resp = JSONObject().apply {
                    put("ok", true)
                    put("browsers", JSONArray(browsers))
                    put("apps", appsArr)
                    put("storageFreeMb", stats.freeMb)
                    put("storageTotalMb", stats.totalMb)
                    put("ramFreeMb", stats.freeRamMb)
                }
                writeResponse(socket.getOutputStream(), "200 OK", resp.toString())
                return
            }

            if (method == "GET" && (path == "/status" || path == "/ping" || path == "/")) {
                writeResponse(socket.getOutputStream(), "200 OK", statusProvider().toString())
                return
            }

            writeResponse(
                socket.getOutputStream(),
                "404 Not Found",
                JSONObject().put("ok", false).put("error", "Not found").toString()
            )
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun handleUpload(
        socket: Socket,
        input: BufferedInputStream,
        query: String,
        contentLength: Long
    ) {
        val params = parseQuery(query)
        val kind = params["kind"] ?: "file"
        val rawName = params["name"] ?: "transfer_${System.currentTimeMillis()}"
        val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80)
            .ifBlank { "file_${System.currentTimeMillis()}" }

        if (contentLength <= 0L) {
            writeResponse(
                socket.getOutputStream(),
                "400 Bad Request",
                JSONObject().put("ok", false).put("error", "Missing Content-Length").toString()
            )
            return
        }

        val stats = TvDeviceStats.readStats(context)
        val fileMb = contentLength / (1024L * 1024L)
        if (stats.freeMb - fileMb < 100L) {
            writeResponse(
                socket.getOutputStream(),
                "507 Insufficient Storage",
                JSONObject().put("ok", false)
                    .put("error", "TV Storage Low (${stats.freeMb} MB free). Free space before sending.")
                    .toString()
            )
            return
        }

        val subDir = when (kind) {
            "apk" -> "apks"
            "image" -> "photos"
            else -> "files"
        }
        val baseDir = resolveTransferDir(subDir)
        val destFile = File(baseDir, safeName)

        val buf = ByteArray(16384)
        var remaining = contentLength
        FileOutputStream(destFile).use { fos ->
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                fos.write(buf, 0, n)
                remaining -= n
            }
            fos.flush()
        }

        if (remaining > 0L) {
            destFile.delete()
            writeResponse(
                socket.getOutputStream(),
                "400 Bad Request",
                JSONObject().put("ok", false).put("error", "Incomplete upload").toString()
            )
            return
        }

        onFileUploaded(kind, destFile)
        val newStats = TvDeviceStats.readStats(context)
        writeResponse(
            socket.getOutputStream(),
            "200 OK",
            JSONObject()
                .put("ok", true)
                .put("path", destFile.absolutePath)
                .put("name", destFile.name)
                .put("kind", kind)
                .put("storageFreeMb", newStats.freeMb)
                .toString()
        )
    }

    private fun resolveTransferDir(subDir: String): File {
        val extDl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val preferred = File(extDl, "MirrorBYRahul/$subDir")
        if (preferred.exists() || preferred.mkdirs()) {
            if (preferred.canWrite()) return preferred
        }
        val fallback = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, subDir)
        fallback.mkdirs()
        return fallback
    }

    private fun parseQuery(q: String): Map<String, String> {
        if (q.isBlank()) return emptyMap()
        val map = HashMap<String, String>()
        for (pair in q.split('&')) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArray? {
        val buf = ByteArray(8192)
        var total = 0
        while (total < buf.size) {
            val b = input.read()
            if (b == -1) return null
            buf[total++] = b.toByte()
            if (total >= 4 &&
                buf[total - 4] == '\r'.code.toByte() &&
                buf[total - 3] == '\n'.code.toByte() &&
                buf[total - 2] == '\r'.code.toByte() &&
                buf[total - 1] == '\n'.code.toByte()
            ) {
                return buf.copyOf(total)
            }
        }
        return buf
    }

    private fun readExact(input: BufferedInputStream, len: Int): ByteArray {
        val data = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(data, read, len - read)
            if (n <= 0) break
            read += n
        }
        return data
    }

    private fun writeResponse(out: OutputStream, status: String, jsonBody: String) {
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Cache-Control: no-store\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        out.write(headers)
        if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
        out.flush()
    }
}
