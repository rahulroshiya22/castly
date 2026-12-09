package com.aura.mirror.tv

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.aura.mirror.protocol.AuraProtocol
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dual-thread zero-buffer UDP H.264 receiver:
 * - Thread 1 (Net): tight ds.receive() loop with 4-slot out-of-order frame reassembly
 * - Thread 2 (Decode): MediaCodec decode + drain-to-newest surface render
 * Separating network read from MediaCodec prevents UDP socket buffer overflow on 2.4GHz hotspots.
 */
class UdpVideoReceiver(
    private val syncClock: SyncClock,
    private val surfaceProvider: () -> Surface?,
    private val listener: Listener
) {

    interface Listener {
        fun onVideoConfigured(width: Int, height: Int)
        fun onVideoStats(fps: Int, kbps: Int, drops: Int, lagMs: Long)
        fun onStreamStopped()
    }

    private class FrameSlot {
        var frameId = -1
        var flags = 0
        var ptsUs = 0L
        var fragCount = 0
        var receivedCount = 0
        var createdMs = 0L
        var chunks: Array<ByteArray?> = emptyArray()

        fun reset(id: Int, fl: Int, pts: Long, total: Int, nowMs: Long) {
            frameId = id
            flags = fl
            ptsUs = pts
            fragCount = total
            receivedCount = 0
            createdMs = nowMs
            chunks = arrayOfNulls(total)
        }

        fun clear() {
            frameId = -1
            receivedCount = 0
            fragCount = 0
            chunks = emptyArray()
        }

        fun addChunk(idx: Int, data: ByteArray, offset: Int, len: Int): Boolean {
            if (idx !in 0 until fragCount) return false
            if (chunks[idx] == null) {
                chunks[idx] = data.copyOfRange(offset, offset + len)
                receivedCount++
            }
            return receivedCount == fragCount
        }

        fun assemble(): ByteArray {
            val out = ByteArrayOutputStream()
            for (c in chunks) {
                if (c != null) out.write(c)
            }
            return out.toByteArray()
        }
    }

    private data class EncodedFrame(
        val nalBytes: ByteArray,
        val ptsUs: Long,
        val flags: Int
    )

    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    private var controlSocket: DatagramSocket? = null

    private val decodeQueue = ArrayBlockingQueue<EncodedFrame>(6)
    @Volatile
    private var decoder: MediaCodec? = null
    private var configuredWidth = 0
    private var configuredHeight = 0
    @Volatile
    private var lastConfigPayload: ByteArray? = null
    @Volatile
    private var pendingConfigPayload: ByteArray? = null
    @Volatile
    private var waitingForKeyframe = true

    @Volatile
    private var lastSenderAddr: InetAddress? = null
    private var lastIdrReqMs = 0L
    private var lastPacketMs = 0L
    @Volatile
    private var streamActive = false

    @Volatile
    private var framesRenderedThisSec = 0
    @Volatile
    private var droppedCountTotal = 0
    @Volatile
    private var lastLagMs = 0L

    fun start() {
        if (running.getAndSet(true)) return
        decodeQueue.clear()
        Thread({ runNetworkLoop() }, "AuraUdpNetRx").start()
        Thread({ runDecodeLoop() }, "AuraVideoDec").start()
    }

    fun stop() {
        running.set(false)
        try { socket?.close() } catch (_: Exception) {}
        try { controlSocket?.close() } catch (_: Exception) {}
        socket = null
        controlSocket = null
        decodeQueue.clear()
        releaseDecoder()
    }

    fun disconnectAndReset() {
        streamActive = false
        lastConfigPayload = null
        pendingConfigPayload = null
        waitingForKeyframe = true
        decodeQueue.clear()
        sendControlPacket(AuraProtocol.PKT_STOP)
        releaseDecoder()
        syncClock.reset()
    }

    private fun sendControlPacket(pktType: Byte) {
        val addr = lastSenderAddr ?: return
        Thread {
            try {
                val buf = ByteArray(AuraProtocol.HEADER_SIZE)
                AuraProtocol.writeHeader(buf, pktType, 0, 0, 0, 1, 0L)
                DatagramSocket().use { ds ->
                    ds.send(DatagramPacket(buf, buf.size, addr, AuraProtocol.CONTROL_PORT))
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun runNetworkLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (_: Exception) {
        }

        val packetBuf = ByteArray(1500)
        val slots = Array(4) { FrameSlot() }
        var highestCompleteId = -1
        var lastCfgW = 0
        var lastCfgH = 0
        var bytesThisSec = 0L
        var statTickMs = SystemClock.elapsedRealtime()

        try {
            val ds = DatagramSocket(AuraProtocol.VIDEO_PORT).apply {
                reuseAddress = true
                receiveBufferSize = 1024 * 1024
                soTimeout = 1000
            }
            socket = ds
            controlSocket = DatagramSocket()

            while (running.get()) {
                val pkt = DatagramPacket(packetBuf, packetBuf.size)
                try {
                    ds.receive(pkt)
                } catch (_: SocketTimeoutException) {
                    if (streamActive && SystemClock.elapsedRealtime() - lastPacketMs > 4500L) {
                        streamActive = false
                        for (s in slots) s.clear()
                        highestCompleteId = -1
                        decodeQueue.clear()
                        syncClock.reset()
                        listener.onStreamStopped()
                    }
                    continue
                }

                val nowMs = SystemClock.elapsedRealtime()
                lastPacketMs = nowMs
                lastSenderAddr = pkt.address
                bytesThisSec += pkt.length

                val hdr = AuraProtocol.readHeader(packetBuf, pkt.length) ?: continue
                when (hdr.type) {
                    AuraProtocol.PKT_STOP -> {
                        streamActive = false
                        for (s in slots) s.clear()
                        highestCompleteId = -1
                        decodeQueue.clear()
                        syncClock.reset()
                        listener.onStreamStopped()
                    }
                    AuraProtocol.PKT_VIDEO_CONFIG -> {
                        if (hdr.fragCount == 1) {
                            val cfg = packetBuf.copyOfRange(AuraProtocol.HEADER_SIZE, pkt.length)
                            if (cfg.size > 8) {
                                val bb = ByteBuffer.wrap(cfg, 0, 8).order(ByteOrder.BIG_ENDIAN)
                                val cw = bb.int
                                val ch = bb.int
                                if (cw != lastCfgW || ch != lastCfgH) {
                                    lastCfgW = cw
                                    lastCfgH = ch
                                    decodeQueue.clear()
                                    for (s in slots) s.clear()
                                    waitingForKeyframe = true
                                }
                            }
                            pendingConfigPayload = cfg
                        }
                    }
                    AuraProtocol.PKT_VIDEO_FRAME -> {
                        if (!streamActive) {
                            streamActive = true
                            syncClock.reset()
                            waitingForKeyframe = true
                            highestCompleteId = -1
                            for (s in slots) s.clear()
                        }

                        if (highestCompleteId >= 0 && !AuraProtocol.isNewerFrame(hdr.frameId, highestCompleteId)) {
                            continue
                        }

                        val slot = slots[hdr.frameId and 3]
                        if (slot.frameId != hdr.frameId) {
                            // Evict previous slot occupant if it expired or is older
                            if (slot.frameId >= 0 && AuraProtocol.isNewerFrame(hdr.frameId, slot.frameId)) {
                                if (slot.receivedCount in 1 until slot.fragCount) {
                                    droppedCountTotal++
                                }
                                slot.reset(hdr.frameId, hdr.flags, hdr.ptsUs, hdr.fragCount, nowMs)
                            } else if (slot.frameId < 0) {
                                slot.reset(hdr.frameId, hdr.flags, hdr.ptsUs, hdr.fragCount, nowMs)
                            } else {
                                continue
                            }
                        }

                        val complete = slot.addChunk(
                            hdr.fragIndex,
                            packetBuf,
                            AuraProtocol.HEADER_SIZE,
                            pkt.length - AuraProtocol.HEADER_SIZE
                        )
                        if (complete) {
                            val frameId = slot.frameId
                            val isKey = (slot.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                            val lagMs = syncClock.observeAndGetLagMs(slot.ptsUs)
                            lastLagMs = lagMs
                            val nalBytes = slot.assemble()
                            val ptsUs = slot.ptsUs
                            val flags = slot.flags
                            slot.clear()

                            // Detect skipped frames between highestCompleteId and frameId
                            if (highestCompleteId >= 0) {
                                val gap = (frameId - highestCompleteId) and 0xFFFF
                                if (gap in 2..300) {
                                    droppedCountTotal += (gap - 1)
                                    if (!isKey) {
                                        waitingForKeyframe = true
                                        requestIdrKeyframe()
                                    }
                                }
                            }
                            highestCompleteId = frameId

                            // Clean out older stale incomplete slots
                            for (other in slots) {
                                if (other.frameId >= 0 && !AuraProtocol.isNewerFrame(other.frameId, frameId)) {
                                    other.clear()
                                }
                            }

                            if (waitingForKeyframe && !isKey) {
                                droppedCountTotal++
                                requestIdrKeyframe()
                                continue
                            }

                            if (!isKey && lagMs > 140L) {
                                droppedCountTotal++
                                waitingForKeyframe = true
                                requestIdrKeyframe()
                                continue
                            }

                            if (isKey) waitingForKeyframe = false

                            // Keep queue shallow so decoder never builds lag
                            while (!decodeQueue.offer(EncodedFrame(nalBytes, ptsUs, flags))) {
                                val dropped = decodeQueue.poll()
                                if (dropped != null) {
                                    droppedCountTotal++
                                    if ((dropped.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
                                        waitingForKeyframe = true
                                    }
                                }
                            }
                        }
                    }
                }

                if (streamActive && nowMs - statTickMs >= 1000L) {
                    val elapsed = (nowMs - statTickMs).coerceAtLeast(1L)
                    val fps = (framesRenderedThisSec * 1000L / elapsed).toInt()
                    val kbps = (bytesThisSec * 8L / elapsed).toInt()
                    framesRenderedThisSec = 0
                    bytesThisSec = 0L
                    statTickMs = nowMs
                    listener.onVideoStats(fps, kbps, droppedCountTotal, lastLagMs)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun runDecodeLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
        } catch (_: Exception) {
        }

        val bufInfo = MediaCodec.BufferInfo()
        while (running.get()) {
            try {
                val cfg = pendingConfigPayload
                if (cfg != null) {
                    pendingConfigPayload = null
                    applyVideoConfig(cfg)
                }

                val frame = decodeQueue.poll(50, TimeUnit.MILLISECONDS) ?: continue
                val postCfg = pendingConfigPayload
                if (postCfg != null) {
                    pendingConfigPayload = null
                    applyVideoConfig(postCfg)
                }
                val rendered = decodeAndDrain(frame.nalBytes, frame.ptsUs, frame.flags, bufInfo)
                framesRenderedThisSec += rendered
            } catch (_: Exception) {
            }
        }
        releaseDecoder()
    }

    private fun applyVideoConfig(payload: ByteArray) {
        if (payload.size <= 8) return
        val bb = ByteBuffer.wrap(payload, 0, 8).order(ByteOrder.BIG_ENDIAN)
        val w = bb.int.coerceIn(128, 3840)
        val h = bb.int.coerceIn(128, 2160)
        val csd = payload.copyOfRange(8, payload.size)

        lastConfigPayload = payload
        val surface = surfaceProvider() ?: return
        if (!surface.isValid) return

        val needsReconfigure = decoder == null || w != configuredWidth || h != configuredHeight
        if (!needsReconfigure) return

        releaseDecoder()
        try {
            val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            var configured = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    val fastFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                        setByteBuffer("csd-0", ByteBuffer.wrap(csd))
                        setInteger(MediaFormat.KEY_PRIORITY, 0)
                    }
                    codec.configure(fastFmt, surface, null, 0)
                    configured = true
                } catch (e: Exception) {
                    Log.w("AuraVideoRx", "Fast decoder config fallback: ${e.message}")
                }
            }
            if (!configured) {
                val safeFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setByteBuffer("csd-0", ByteBuffer.wrap(csd))
                }
                codec.configure(safeFmt, surface, null, 0)
            }
            codec.start()
            decoder = codec
            configuredWidth = w
            configuredHeight = h
            Log.i("AuraVideoRx", "Decoder started ${w}x${h}")
            listener.onVideoConfigured(w, h)
        } catch (e: Exception) {
            Log.e("AuraVideoRx", "Decoder configure failed for ${w}x${h}", e)
            releaseDecoder()
        }
    }

    private fun decodeAndDrain(
        nalBytes: ByteArray,
        ptsUs: Long,
        flags: Int,
        bufInfo: MediaCodec.BufferInfo
    ): Int {
        var codec = decoder
        if (codec == null) {
            lastConfigPayload?.let { applyVideoConfig(it) }
            codec = decoder ?: return 0
        }
        return try {
            val inIdx = codec.dequeueInputBuffer(8000)
            if (inIdx >= 0) {
                val inBuf = codec.getInputBuffer(inIdx)
                inBuf?.clear()
                inBuf?.put(nalBytes)
                codec.queueInputBuffer(inIdx, 0, nalBytes.size, ptsUs, flags)
            }
            val readyIndices = ArrayList<Int>(4)
            while (true) {
                val outIdx = codec.dequeueOutputBuffer(bufInfo, 0)
                if (outIdx >= 0) {
                    readyIndices.add(outIdx)
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val fmt = codec.outputFormat
                    val nw = if (fmt.containsKey("crop-right") && fmt.containsKey("crop-left")) {
                        fmt.getInteger("crop-right") - fmt.getInteger("crop-left") + 1
                    } else {
                        fmt.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    val nh = if (fmt.containsKey("crop-bottom") && fmt.containsKey("crop-top")) {
                        fmt.getInteger("crop-bottom") - fmt.getInteger("crop-top") + 1
                    } else {
                        fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (nw > 0 && nh > 0) listener.onVideoConfigured(nw, nh)
                } else {
                    break
                }
            }
            var rendered = 0
            for (i in readyIndices.indices) {
                val isNewest = (i == readyIndices.lastIndex)
                codec.releaseOutputBuffer(readyIndices[i], isNewest)
                if (isNewest) rendered++
            }
            rendered
        } catch (_: Exception) {
            releaseDecoder()
            waitingForKeyframe = true
            0
        }
    }

    private fun requestIdrKeyframe() {
        val addr = lastSenderAddr ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastIdrReqMs < 1400L) return
        lastIdrReqMs = now
        try {
            val buf = ByteArray(AuraProtocol.HEADER_SIZE)
            AuraProtocol.writeHeader(buf, AuraProtocol.PKT_IDR_REQUEST, 0, 0, 0, 1, 0L)
            controlSocket?.send(DatagramPacket(buf, buf.size, addr, AuraProtocol.CONTROL_PORT))
        } catch (_: Exception) {
        }
    }

    private fun releaseDecoder() {
        try { decoder?.stop() } catch (_: Exception) {}
        try { decoder?.release() } catch (_: Exception) {}
        decoder = null
        configuredWidth = 0
        configuredHeight = 0
    }
}
