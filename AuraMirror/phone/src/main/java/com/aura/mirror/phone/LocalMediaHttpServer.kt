package com.aura.mirror.phone

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.aura.mirror.protocol.AuraProtocol
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight HTTP/1.1 Byte-Range server bound on port 8925 so the TV can stream
 * arbitrarily large local phone videos directly (206 Partial Content seeking), allowing
 * the user to lock the phone screen cleanly once started.
 */
class LocalMediaHttpServer(private val context: Context) {

    data class HostedMedia(
        val token: String,
        val uri: Uri,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    private val running = AtomicBoolean(false)
    private val clientPool = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var currentMedia: HostedMedia? = null

    fun addDriveUri(uri: Uri): HostedMedia? {
        val item = buildHostedMedia(uri) ?: return null
        sharedDriveItems[item.token] = item
        ensureStarted()
        return item
    }

    fun hostUri(uri: Uri): HostedMedia? {
        val hosted = buildHostedMedia(uri) ?: return null
        currentMedia = hosted
        ensureStarted()
        return hosted
    }

    private fun buildHostedMedia(uri: Uri): HostedMedia? {
        val resolver = context.contentResolver
        var name = "Local File"
        var size = -1L

        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
        } catch (_: Exception) {
        }

        if (size <= 0L) {
            try {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0) size = afd.length
                }
            } catch (_: Exception) {
            }
        }

        if (size <= 0L) return null

        val rawMime = resolver.getType(uri)?.lowercase() ?: ""
        val mime = when {
            rawMime.startsWith("video/") || rawMime.startsWith("image/") -> rawMime
            name.endsWith(".apk", ignoreCase = true) -> "application/vnd.android.package-archive"
            name.endsWith(".mkv", ignoreCase = true) -> "video/x-matroska"
            name.endsWith(".webm", ignoreCase = true) -> "video/webm"
            name.endsWith(".ts", ignoreCase = true) -> "video/mp2t"
            name.endsWith(".m3u8", ignoreCase = true) -> "application/vnd.apple.mpegurl"
            name.endsWith(".mp4", ignoreCase = true) -> "video/mp4"
            else -> rawMime.ifBlank { "application/octet-stream" }
        }

        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        return HostedMedia(token, uri, name, mime, size)
    }

    fun getDriveBaseUrl(tvIp: String): String {
        val localIp = resolveRoutableLocalIp(tvIp) ?: "127.0.0.1"
        ensureStarted()
        return "http://$localIp:${AuraProtocol.CAST_HTTP_PORT}"
    }

    fun getStreamUrl(tvIp: String, media: HostedMedia): String {
        val localIp = resolveRoutableLocalIp(tvIp) ?: "127.0.0.1"
        return "http://$localIp:${AuraProtocol.CAST_HTTP_PORT}/media/${media.token}"
    }

    fun ensureStarted() {
        if (running.getAndSet(true)) return
        Thread({
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(AuraProtocol.CAST_HTTP_PORT))
                }
                serverSocket = ss
                while (running.get()) {
                    val sock = try {
                        ss.accept()
                    } catch (_: Exception) {
                        if (!running.get()) break
                        continue
                    }
                    clientPool.execute { handleClient(sock) }
                }
            } catch (_: Exception) {
            }
        }, "MirrorHttpServer").start()
    }

    fun stop() {
        running.set(false)
        currentMedia = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private fun handleClient(sock: Socket) {
        try {
            sock.soTimeout = 15000
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val reqLine = reader.readLine() ?: return
            val parts = reqLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore("?")
            val query = rawTarget.substringAfter("?", "")

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(":").trim()
                }
            }

            if (path == "/drive/list") {
                val arr = JSONArray()
                sharedDriveItems.values.forEach { item ->
                    arr.put(
                        JSONObject()
                            .put("id", item.token)
                            .put("name", item.displayName)
                            .put("mime", item.mimeType)
                            .put("size", item.sizeBytes)
                    )
                }
                val bytes = JSONObject().put("ok", true).put("files", arr).toString().toByteArray(Charsets.UTF_8)
                val out = sock.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
                return
            }

            val media: HostedMedia? = when {
                path == "/drive/file" -> {
                    val id = query.split("&").firstOrNull { it.startsWith("id=") }?.substringAfter("id=") ?: ""
                    sharedDriveItems[id]
                }
                currentMedia != null && path.endsWith("/media/${currentMedia?.token}") -> currentMedia
                else -> null
            }

            if (media == null) {
                val out = sock.getOutputStream()
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                out.flush()
                return
            }

            val total = media.sizeBytes
            var start = 0L
            var end = total - 1L
            var isPartial = false

            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
                val dash = spec.indexOf('-')
                if (dash >= 0) {
                    val left = spec.substring(0, dash).trim()
                    val right = spec.substring(dash + 1).trim()
                    if (left.isEmpty() && right.isNotEmpty()) {
                        val suffix = right.toLongOrNull() ?: 0L
                        start = (total - suffix).coerceAtLeast(0L)
                        end = total - 1L
                        isPartial = true
                    } else {
                        start = left.toLongOrNull() ?: 0L
                        end = right.toLongOrNull()?.coerceAtMost(total - 1L) ?: (total - 1L)
                        isPartial = true
                    }
                }
            }

            if (start >= total || start > end) {
                val out = sock.getOutputStream()
                out.write(
                    ("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nConnection: close\r\n\r\n")
                        .toByteArray()
                )
                out.flush()
                return
            }

            val contentLen = end - start + 1L
            val headers = buildString {
                append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${media.mimeType}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $contentLen\r\n")
                if (isPartial) {
                    append("Content-Range: bytes $start-$end/$total\r\n")
                }
                append("Access-Control-Allow-Origin: *\r\n")
                append("Connection: close\r\n\r\n")
            }

            val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
            out.write(headers.toByteArray(Charsets.US_ASCII))
            out.flush()

            if (method == "HEAD") return

            streamRange(media.uri, start, contentLen, out)
            out.flush()
        } catch (_: Exception) {
        } finally {
            try {
                sock.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun streamRange(uri: Uri, startOffset: Long, bytesToSend: Long, out: BufferedOutputStream) {
        val resolver = context.contentResolver
        val buffer = ByteArray(64 * 1024)

        // Fast path: random-access O(1) seek via ParcelFileDescriptor FileChannel
        try {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    if (startOffset > 0L) {
                        fis.channel.position(startOffset)
                    }
                    var remaining = bytesToSend
                    while (remaining > 0L && running.get()) {
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = fis.read(buffer, 0, toRead)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                    return
                }
            }
        } catch (_: Exception) {
        }

        // Fallback stream path
        resolver.openInputStream(uri)?.use { raw ->
            val bis = BufferedInputStream(raw, 64 * 1024)
            var toSkip = startOffset
            while (toSkip > 0L) {
                val skipped = bis.skip(toSkip)
                if (skipped > 0L) {
                    toSkip -= skipped
                } else {
                    if (bis.read() < 0) return
                    toSkip--
                }
            }
            var remaining = bytesToSend
            while (remaining > 0L && running.get()) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = bis.read(buffer, 0, toRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                remaining -= read
            }
        }
    }

    companion object {
        val sharedDriveItems = ConcurrentHashMap<String, HostedMedia>()

        fun resolveRoutableLocalIp(tvIp: String): String? {
            try {
                DatagramSocket().use { ds ->
                    ds.connect(InetAddress.getByName(tvIp), AuraProtocol.TV_CONTROL_PORT)
                    val addr = ds.localAddress
                    val host = addr?.hostAddress
                    if (!host.isNullOrBlank() && !addr.isLoopbackAddress && !host.contains(":")) {
                        return host
                    }
                }
            } catch (_: Exception) {
            }
            return null
        }
    }
}
