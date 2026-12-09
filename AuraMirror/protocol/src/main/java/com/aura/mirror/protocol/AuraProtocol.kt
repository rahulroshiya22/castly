package com.aura.mirror.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Zero-overhead binary UDP + JSON Control protocol shared by
 * Mirror BY RAHUL (Phone sender) and Mirror BY RAHUL (TV receiver).
 */
object AuraProtocol {
    const val MAGIC: Short = 0x414D
    const val HEADER_SIZE = 16
    const val MAX_CHUNK_BYTES = 1160

    const val DISCOVERY_PORT = 8920
    const val VIDEO_PORT = 8921
    const val AUDIO_PORT = 8922
    const val CONTROL_PORT = 8923       // Phone backchannel (PKT_IDR_REQUEST / PKT_STOP)
    const val TV_CONTROL_PORT = 8924    // TV JSON command & telemetry port
    const val CAST_HTTP_PORT = 8925     // Phone local HTTP Range server port
    const val TV_HTTP_PORT = 8926       // TV Browser Companion & Transfer HTTP port
    const val REVERSE_VIDEO_PORT = 8927 // TV -> Phone H.264 reverse mirror UDP port
    const val REVERSE_CONTROL_PORT = 8928

    const val BROWSER_BUILTIN = "builtin"
    const val BROWSER_BRAVE = "brave"
    const val BROWSER_CHROME = "chrome"

    const val PKT_VIDEO_CONFIG: Byte = 1
    const val PKT_VIDEO_FRAME: Byte = 2
    const val PKT_AUDIO_CONFIG: Byte = 3
    const val PKT_AUDIO_FRAME: Byte = 4
    const val PKT_IDR_REQUEST: Byte = 5
    const val PKT_STOP: Byte = 6

    const val AUDIO_ROUTE_BOTH = 0
    const val AUDIO_ROUTE_TV = 1
    const val AUDIO_ROUTE_PHONE = 2
    const val AUDIO_ROUTE_MUTE = 3

    const val BRAND_NAME = "Castly"
    const val CREATOR_NAME = "Rahul Roshiya"
    const val INSTAGRAM_HANDLE = "@r0shiya.rahul"
    const val INSTAGRAM_URL = "https://www.instagram.com/r0shiya.rahul/"

    const val DISCOVER_QUERY = "AURAMIRROR_PING"
    const val DISCOVER_PREFIX = "AURAMIRROR_TV|"

    data class PacketHeader(
        val type: Byte,
        val flags: Int,
        val frameId: Int,
        val fragIndex: Int,
        val fragCount: Int,
        val ptsUs: Long
    )

    fun routeLabel(route: Int): String = when (route) {
        AUDIO_ROUTE_TV -> "TV Only"
        AUDIO_ROUTE_PHONE -> "Phone Only"
        AUDIO_ROUTE_MUTE -> "Mute All"
        else -> "Both Devices"
    }

    fun writeHeader(
        buf: ByteArray,
        type: Byte,
        flags: Int,
        frameId: Int,
        fragIndex: Int,
        fragCount: Int,
        ptsUs: Long
    ) {
        val bb = ByteBuffer.wrap(buf, 0, HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        bb.putShort(MAGIC)
        bb.put(type)
        bb.put((flags and 0xFF).toByte())
        bb.putShort((frameId and 0xFFFF).toShort())
        bb.put((fragIndex and 0xFF).toByte())
        bb.put((fragCount and 0xFF).toByte())
        bb.putLong(ptsUs)
    }

    fun readHeader(buf: ByteArray, length: Int): PacketHeader? {
        if (length < HEADER_SIZE) return null
        val bb = ByteBuffer.wrap(buf, 0, HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        if (bb.short != MAGIC) return null
        val type = bb.get()
        val flags = bb.get().toInt() and 0xFF
        val frameId = bb.short.toInt() and 0xFFFF
        val fragIndex = bb.get().toInt() and 0xFF
        val fragCount = bb.get().toInt() and 0xFF
        val ptsUs = bb.long
        if (fragCount <= 0 || fragIndex >= fragCount) return null
        return PacketHeader(type, flags, frameId, fragIndex, fragCount, ptsUs)
    }

    fun isNewerFrame(candidate: Int, current: Int): Boolean {
        if (current < 0) return true
        val diff = (candidate - current) and 0xFFFF
        return diff in 1..32767
    }
}
