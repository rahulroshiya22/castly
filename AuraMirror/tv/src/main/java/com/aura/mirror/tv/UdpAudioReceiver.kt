package com.aura.mirror.tv

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import com.aura.mirror.protocol.AuraProtocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Low-latency UDP AAC-LC audio receiver synced to SyncClock.
 * Drops late packets and flushes AudioTrack if drift exceeds 90ms so audio stays locked to video.
 */
class UdpAudioReceiver(
    private val syncClock: SyncClock
) {

    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    private var decoder: MediaCodec? = null
    private var audioTrack: AudioTrack? = null
    private var lastSampleRate = 0
    private var lastChannels = 0
    private var lastFlushMs = 0L

    @Volatile
    private var mutedByRoute = false

    fun setAudioRoute(route: Int) {
        val muted = (route == AuraProtocol.AUDIO_ROUTE_PHONE || route == AuraProtocol.AUDIO_ROUTE_MUTE)
        mutedByRoute = muted
        try {
            audioTrack?.setVolume(if (muted) 0f else 1f)
        } catch (_: Exception) {
        }
    }

    fun start() {
        if (running.getAndSet(true)) return
        Thread({ runLoop() }, "AuraUdpAudio").start()
    }

    fun stop() {
        running.set(false)
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        releasePipeline()
    }

    private fun runLoop() {
        val packetBuf = ByteArray(1500)
        val bufInfo = MediaCodec.BufferInfo()
        try {
            val ds = DatagramSocket(AuraProtocol.AUDIO_PORT).apply {
                reuseAddress = true
                receiveBufferSize = 128 * 1024
                soTimeout = 1000
            }
            socket = ds

            while (running.get()) {
                val pkt = DatagramPacket(packetBuf, packetBuf.size)
                try {
                    ds.receive(pkt)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val hdr = AuraProtocol.readHeader(packetBuf, pkt.length) ?: continue
                when (hdr.type) {
                    AuraProtocol.PKT_STOP -> {
                        releasePipeline()
                    }
                    AuraProtocol.PKT_AUDIO_CONFIG -> {
                        val cfg = packetBuf.copyOfRange(AuraProtocol.HEADER_SIZE, pkt.length)
                        configureAudio(cfg)
                    }
                    AuraProtocol.PKT_AUDIO_FRAME -> {
                        val lagMs = syncClock.observeAndGetLagMs(hdr.ptsUs)
                        if (lagMs > 95L) {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastFlushMs > 400L) {
                                lastFlushMs = now
                                try {
                                    audioTrack?.pause()
                                    audioTrack?.flush()
                                    audioTrack?.play()
                                } catch (_: Exception) {
                                }
                            }
                            continue
                        }
                        decodeAndPlay(
                            packetBuf,
                            AuraProtocol.HEADER_SIZE,
                            pkt.length - AuraProtocol.HEADER_SIZE,
                            hdr.ptsUs,
                            bufInfo
                        )
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            releasePipeline()
        }
    }

    private fun configureAudio(payload: ByteArray) {
        if (payload.size <= 8) return
        val bb = ByteBuffer.wrap(payload, 0, 8).order(ByteOrder.BIG_ENDIAN)
        val sampleRate = bb.int.coerceIn(8000, 48000)
        val channels = bb.int.coerceIn(1, 2)
        val asc = payload.copyOfRange(8, payload.size)

        if (decoder != null && sampleRate == lastSampleRate && channels == lastChannels) return

        releasePipeline()
        try {
            val chMask = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
            val minBuf = AudioTrack.getMinBufferSize(sampleRate, chMask, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(2048)

            val trackBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(chMask)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    chMask,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                    AudioTrack.MODE_STREAM
                )
            }
            trackBuilder.setVolume(if (mutedByRoute) 0f else 1f)
            trackBuilder.play()
            audioTrack = trackBuilder

            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setByteBuffer("csd-0", ByteBuffer.wrap(asc))
                setInteger(MediaFormat.KEY_IS_ADTS, 0)
            }
            val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(fmt, null, null, 0)
            codec.start()
            decoder = codec
            lastSampleRate = sampleRate
            lastChannels = channels
        } catch (_: Exception) {
            releasePipeline()
        }
    }

    private fun decodeAndPlay(
        data: ByteArray,
        offset: Int,
        len: Int,
        ptsUs: Long,
        bufInfo: MediaCodec.BufferInfo
    ) {
        val codec = decoder ?: return
        val track = audioTrack ?: return
        if (len <= 0) return

        try {
            val inIdx = codec.dequeueInputBuffer(4000)
            if (inIdx >= 0) {
                val inBuf = codec.getInputBuffer(inIdx)
                inBuf?.clear()
                inBuf?.put(data, offset, len)
                codec.queueInputBuffer(inIdx, 0, len, ptsUs, 0)
            }
            while (true) {
                val outIdx = codec.dequeueOutputBuffer(bufInfo, 0)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufInfo.size > 0) {
                        val pcm = ByteArray(bufInfo.size)
                        outBuf.position(bufInfo.offset)
                        outBuf.get(pcm)
                        track.write(pcm, 0, pcm.size)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                } else {
                    break
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releasePipeline() {
        try {
            decoder?.stop()
        } catch (_: Exception) {
        }
        try {
            decoder?.release()
        } catch (_: Exception) {
        }
        decoder = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
        lastSampleRate = 0
        lastChannels = 0
    }
}
