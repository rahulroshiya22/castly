package com.aura.mirror.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aura.mirror.protocol.AuraProtocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.LockSupport

/**
 * Low-latency UDP H.264 + AAC-LC screen & internal audio streamer.
 * Automatically resizes VirtualDisplay & H.264 encoder when phone rotates between
 * portrait and landscape fullscreen without interrupting MediaProjection.
 */
class MirrorSenderService : Service() {

    companion object {
        const val EXTRA_TV_IP = "tv_ip"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_QUALITY_HD = "quality_hd"
        const val EXTRA_FPS = "fps"
        const val EXTRA_BITRATE_MBPS = "bitrate_mbps"
        const val EXTRA_AUDIO = "audio_enabled"
        const val EXTRA_AUDIO_ROUTE = "audio_route"

        const val ACTION_STOP = "com.rahulop.auramirrorphone.STOP"
        const val ACTION_SET_AUDIO_ROUTE = "com.rahulop.auramirrorphone.SET_AUDIO_ROUTE"
        const val ACTION_STATE = "com.rahulop.auramirrorphone.STATE"

        private const val CHANNEL_ID = "aura_mirror_sender"
        private const val NOTIF_ID = 4101

        @Volatile
        var isStreaming = false
            private set

        @Volatile
        var activeAudioRoute = AuraProtocol.AUDIO_ROUTE_BOTH
            private set
    }

    private val running = AtomicBoolean(false)
    private val videoTxActive = AtomicBoolean(false)
    private val videoFrameCounter = AtomicInteger(0)
    private val audioFrameCounter = AtomicInteger(0)
    private val videoReconfigLock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var videoEncoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var videoTxThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var audioEncoder: MediaCodec? = null
    private var controlSocket: DatagramSocket? = null
    private var displayManager: DisplayManager? = null

    private var tvAddr: InetAddress? = null
    private var streamStartNs = 0L
    private var qualityHd = false
    private var streamFps = 30
    private var streamBitrateMbps = 4
    private var activeWidth = 0
    private var activeHeight = 0

    @Volatile
    private var sendAudioToTv = true

    @Volatile
    private var lastVideoConfigPacket: ByteArray? = null
    @Volatile
    private var lastAudioConfigPacket: ByteArray? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && running.get()) {
                checkAndHandleRotation()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAndNotify()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_SET_AUDIO_ROUTE) {
            val route = intent.getIntExtra(EXTRA_AUDIO_ROUTE, AuraProtocol.AUDIO_ROUTE_BOTH)
            activeAudioRoute = route
            sendAudioToTv = (route == AuraProtocol.AUDIO_ROUTE_BOTH || route == AuraProtocol.AUDIO_ROUTE_TV)
            tvAddr?.hostAddress?.let { ip -> PhoneControlClient.sendAudioRouteAsync(ip, route) }
            return START_NOT_STICKY
        }

        if (CastSessionService.isCasting) {
            startService(Intent(this, CastSessionService::class.java).setAction(CastSessionService.ACTION_STOP))
        }

        val tvIp = intent?.getStringExtra(EXTRA_TV_IP)?.trim() ?: ""
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        qualityHd = intent?.getBooleanExtra(EXTRA_QUALITY_HD, false) ?: false
        streamFps = intent?.getIntExtra(EXTRA_FPS, 30) ?: 30
        streamBitrateMbps = intent?.getIntExtra(EXTRA_BITRATE_MBPS, 4) ?: 4
        val audioRoute = intent?.getIntExtra(EXTRA_AUDIO_ROUTE, AuraProtocol.AUDIO_ROUTE_BOTH)
            ?: AuraProtocol.AUDIO_ROUTE_BOTH
        activeAudioRoute = audioRoute
        sendAudioToTv = (audioRoute == AuraProtocol.AUDIO_ROUTE_BOTH || audioRoute == AuraProtocol.AUDIO_ROUTE_TV)
        val audioRequested = intent?.getBooleanExtra(EXTRA_AUDIO, true) ?: true

        if (tvIp.isEmpty() || resultCode != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val canCaptureAudio = audioRequested &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        startForegroundCompat(canCaptureAudio, tvIp)
        startStreaming(tvIp, resultCode, data, canCaptureAudio)
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(withMicType: Boolean, tvIp: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "AuraMirror Stream", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openPi = PendingIntent.getActivity(
            this, 1,
            Intent(this, PhoneMainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 2,
            Intent(this, MirrorSenderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentTitle("${AuraProtocol.BRAND_NAME}")
            .setContentText("Mirroring screen • Sound: ${AuraProtocol.routeLabel(activeAudioRoute)}")
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (withMicType && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            startForeground(NOTIF_ID, notif, type)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun startStreaming(
        tvIp: String,
        resultCode: Int,
        data: Intent,
        captureAudio: Boolean
    ) {
        if (running.getAndSet(true)) return
        isStreaming = true
        streamStartNs = SystemClock.elapsedRealtimeNanos()
        broadcastState(true, "Connecting to $tvIp...")

        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager = dm
        dm.registerDisplayListener(displayListener, mainHandler)

        Thread({
            try {
                val addr = InetAddress.getByName(tvIp)
                tvAddr = addr

                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val proj = mpm.getMediaProjection(resultCode, data) ?: run {
                    stopAndNotify()
                    return@Thread
                }
                projection = proj
                proj.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        stopAndNotify()
                    }
                }, mainHandler)

                val (encW, encH, density) = computeTargetSize()
                activeWidth = encW
                activeHeight = encH
                startControlListener()
                PhoneControlClient.sendAudioRouteAsync(tvIp, activeAudioRoute)
                startOrReconfigureVideo(proj, addr, encW, encH, density)
                var audioNote = ""
                if (captureAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        startAudioPipeline(proj, addr)
                    } catch (ae: Exception) {
                        audioNote = " (Video only)"
                    }
                }
                broadcastState(true, "Mirroring ${encW}x${encH} @ ${streamFps}fps -> $tvIp$audioNote")
            } catch (e: Exception) {
                broadcastState(false, "Stream error: ${e.javaClass.simpleName}: ${e.message}")
                stopAndNotify()
            }
        }, "AuraMirrorBoot").start()
    }

    private fun checkAndHandleRotation() {
        val proj = projection ?: return
        val addr = tvAddr ?: return
        val (newW, newH, density) = computeTargetSize()
        if (newW == activeWidth && newH == activeHeight) return

        Thread({
            if (!running.get()) return@Thread
            try {
                startOrReconfigureVideo(proj, addr, newW, newH, density)
                broadcastState(true, "Rotated ${newW}x${newH} @ ${streamFps}fps")
            } catch (_: Exception) {
            }
        }, "AuraRotateVideo").start()
    }

    @Suppress("DEPRECATION")
    private fun computeTargetSize(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        val rawW = dm.widthPixels.coerceAtLeast(480)
        val rawH = dm.heightPixels.coerceAtLeast(480)
        val isLandscape = rawW >= rawH

        val scale = if (isLandscape) {
            // Landscape: match full 1280x720 (or 1920x1080 in HD) so fullscreen video fills the TV
            val maxW = if (qualityHd) 1920f else 1280f
            val maxH = if (qualityHd) 1072f else 720f
            minOf(1.0f, maxW / rawW, maxH / rawH)
        } else {
            // Portrait: keep <= 1072px (within TV's OMX.hisi 1920x1088 hardware decoder limit)
            val maxH = if (qualityHd) 1072f else 960f
            minOf(1.0f, maxH / rawH)
        }

        val w = ((rawW * scale).toInt() / 16 * 16).coerceAtLeast(256)
        val h = ((rawH * scale).toInt() / 16 * 16).coerceAtLeast(256)
        return Triple(w, h, dm.densityDpi)
    }

    private fun startControlListener() {
        Thread({
            try {
                val cs = DatagramSocket(AuraProtocol.CONTROL_PORT).apply {
                    reuseAddress = true
                    soTimeout = 1000
                }
                controlSocket = cs
                val buf = ByteArray(128)
                while (running.get()) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        cs.receive(pkt)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val hdr = AuraProtocol.readHeader(buf, pkt.length) ?: continue
                    if (hdr.type == AuraProtocol.PKT_IDR_REQUEST) {
                        try {
                            val b = Bundle().apply {
                                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                            }
                            videoEncoder?.setParameters(b)
                        } catch (_: Exception) {
                        }
                    } else if (hdr.type == AuraProtocol.PKT_STOP) {
                        stopAndNotify()
                        break
                    }
                }
            } catch (_: Exception) {
            }
        }, "AuraControlRx").start()
    }

    private fun startOrReconfigureVideo(
        proj: MediaProjection,
        addr: InetAddress,
        width: Int,
        height: Int,
        density: Int
    ) {
        synchronized(videoReconfigLock) {
            if (!running.get()) return

            // Stop previous encoder/tx loop before swapping surface
            videoTxActive.set(false)
            try { videoTxThread?.join(350) } catch (_: Exception) {}
            videoTxThread = null

            try { virtualDisplay?.setSurface(null) } catch (_: Exception) {}
            try { videoEncoder?.stop() } catch (_: Exception) {}
            try { videoEncoder?.release() } catch (_: Exception) {}
            videoEncoder = null
            try { inputSurface?.release() } catch (_: Exception) {}
            inputSurface = null
            lastVideoConfigPacket = null

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            var configured = false
            val lowLatencyFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, streamBitrateMbps * 1_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, streamFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    setInteger(MediaFormat.KEY_PRIORITY, 0)
                    setInteger(MediaFormat.KEY_OPERATING_RATE, streamFps)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInteger(MediaFormat.KEY_LATENCY, 0)
                }
            }
            try {
                codec.configure(lowLatencyFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                configured = true
            } catch (_: Exception) {
            }
            if (!configured) {
                val safeFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, streamBitrateMbps * 1_000_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, streamFps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                codec.configure(safeFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val surface = codec.createInputSurface()
            codec.start()

            videoEncoder = codec
            inputSurface = surface
            activeWidth = width
            activeHeight = height

            val vd = virtualDisplay
            if (vd == null) {
                virtualDisplay = proj.createVirtualDisplay(
                    "AuraMirrorDisplay",
                    width,
                    height,
                    density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surface,
                    null,
                    null
                )
            } else {
                vd.resize(width, height, density)
                vd.setSurface(surface)
            }

            videoTxActive.set(true)
            val tx = Thread({
                var sock: DatagramSocket? = null
                try {
                    sock = DatagramSocket().apply { sendBufferSize = 512 * 1024 }
                    val info = MediaCodec.BufferInfo()
                    var sentFrames = 0L
                    while (running.get() && videoTxActive.get()) {
                        val outIdx = codec.dequeueOutputBuffer(info, 15_000)
                        if (outIdx >= 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val raw = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.get(raw)
                                val ptsUs = (SystemClock.elapsedRealtimeNanos() - streamStartNs) / 1000L

                                if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    val cfgPayload = ByteBuffer.allocate(8 + raw.size)
                                        .order(ByteOrder.BIG_ENDIAN)
                                        .putInt(width)
                                        .putInt(height)
                                        .put(raw)
                                        .array()
                                    lastVideoConfigPacket = cfgPayload
                                    sendFragmented(
                                        sock, addr, AuraProtocol.VIDEO_PORT,
                                        AuraProtocol.PKT_VIDEO_CONFIG, 0,
                                        videoFrameCounter.incrementAndGet(), ptsUs, cfgPayload
                                    )
                                } else {
                                    val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                    if (isKey) {
                                        lastVideoConfigPacket?.let { cfg ->
                                            sendFragmented(
                                                sock, addr, AuraProtocol.VIDEO_PORT,
                                                AuraProtocol.PKT_VIDEO_CONFIG, 0,
                                                videoFrameCounter.incrementAndGet(), ptsUs, cfg
                                            )
                                        }
                                    }
                                    sendFragmented(
                                        sock, addr, AuraProtocol.VIDEO_PORT,
                                        AuraProtocol.PKT_VIDEO_FRAME, info.flags,
                                        videoFrameCounter.incrementAndGet(), ptsUs, raw
                                    )
                                    sentFrames++
                                    if (sentFrames == 5L || sentFrames % 60L == 0L) {
                                        broadcastState(
                                            true,
                                            "Live ${width}x${height} @ ${streamFps}fps • $sentFrames frames sent"
                                        )
                                    }
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    try { sock?.close() } catch (_: Exception) {}
                }
            }, "AuraVideoTx")
            videoTxThread = tx
            tx.start()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioPipeline(proj: MediaProjection, addr: InetAddress) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val sampleRate = 48000
        val channels = 2
        val chMask = AudioFormat.CHANNEL_IN_STEREO

        val capCfg = AudioPlaybackCaptureConfiguration.Builder(proj)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(sampleRate, chMask, AudioFormat.ENCODING_PCM_16BIT)
            .coerceAtLeast(4096)

        val rec = AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(capCfg)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(chMask)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .build()

        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
        }
        val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        aCodec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        aCodec.start()
        rec.startRecording()

        audioRecord = rec
        audioEncoder = aCodec

        Thread({
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket()
                val pcmChunk = ByteArray(4096)
                val info = MediaCodec.BufferInfo()
                var cfgCounter = 0

                while (running.get()) {
                    val read = rec.read(pcmChunk, 0, pcmChunk.size)
                    if (read > 0) {
                        val inIdx = aCodec.dequeueInputBuffer(5000)
                        if (inIdx >= 0) {
                            val inBuf = aCodec.getInputBuffer(inIdx)
                            inBuf?.clear()
                            inBuf?.put(pcmChunk, 0, read)
                            val ptsUs = (SystemClock.elapsedRealtimeNanos() - streamStartNs) / 1000L
                            aCodec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                        }
                    }

                    while (true) {
                        val outIdx = aCodec.dequeueOutputBuffer(info, 0)
                        if (outIdx >= 0) {
                            val outBuf = aCodec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val raw = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.get(raw)
                                val ptsUs = (SystemClock.elapsedRealtimeNanos() - streamStartNs) / 1000L

                                if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    val cfg = ByteBuffer.allocate(8 + raw.size)
                                        .order(ByteOrder.BIG_ENDIAN)
                                        .putInt(sampleRate)
                                        .putInt(channels)
                                        .put(raw)
                                        .array()
                                    lastAudioConfigPacket = cfg
                                    sendFragmented(
                                        sock, addr, AuraProtocol.AUDIO_PORT,
                                        AuraProtocol.PKT_AUDIO_CONFIG, 0,
                                        audioFrameCounter.incrementAndGet(), ptsUs, cfg
                                    )
                                } else if (sendAudioToTv) {
                                    cfgCounter++
                                    if (cfgCounter % 50 == 0) {
                                        lastAudioConfigPacket?.let { cfg ->
                                            sendFragmented(
                                                sock, addr, AuraProtocol.AUDIO_PORT,
                                                AuraProtocol.PKT_AUDIO_CONFIG, 0,
                                                audioFrameCounter.incrementAndGet(), ptsUs, cfg
                                            )
                                        }
                                    }
                                    sendFragmented(
                                        sock, addr, AuraProtocol.AUDIO_PORT,
                                        AuraProtocol.PKT_AUDIO_FRAME, 0,
                                        audioFrameCounter.incrementAndGet(), ptsUs, raw
                                    )
                                }
                            }
                            aCodec.releaseOutputBuffer(outIdx, false)
                        } else {
                            break
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { sock?.close() } catch (_: Exception) {}
            }
        }, "AuraAudioTx").start()
    }

    private fun sendFragmented(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        type: Byte,
        flags: Int,
        frameId: Int,
        ptsUs: Long,
        payload: ByteArray
    ) {
        val maxChunk = AuraProtocol.MAX_CHUNK_BYTES
        val totalFrags = ((payload.size + maxChunk - 1) / maxChunk).coerceAtLeast(1)
        if (totalFrags > 255) return

        var offset = 0
        for (fragIdx in 0 until totalFrags) {
            val len = minOf(maxChunk, payload.size - offset)
            val pktBuf = ByteArray(AuraProtocol.HEADER_SIZE + len)
            AuraProtocol.writeHeader(pktBuf, type, flags, frameId, fragIdx, totalFrags, ptsUs)
            System.arraycopy(payload, offset, pktBuf, AuraProtocol.HEADER_SIZE, len)
            sock.send(DatagramPacket(pktBuf, pktBuf.size, addr, port))
            offset += len
            if (totalFrags > 3 && fragIdx + 1 < totalFrags) {
                LockSupport.parkNanos(100_000L)
            }
        }
    }

    private fun stopAndNotify() {
        if (!running.getAndSet(false)) {
            isStreaming = false
            stopSelf()
            return
        }
        videoTxActive.set(false)
        isStreaming = false
        try { displayManager?.unregisterDisplayListener(displayListener) } catch (_: Exception) {}
        val addr = tvAddr
        if (addr != null) {
            Thread {
                try {
                    val buf = ByteArray(AuraProtocol.HEADER_SIZE)
                    AuraProtocol.writeHeader(buf, AuraProtocol.PKT_STOP, 0, 0, 0, 1, 0L)
                    DatagramSocket().use { ds ->
                        repeat(3) {
                            ds.send(DatagramPacket(buf, buf.size, addr, AuraProtocol.VIDEO_PORT))
                            ds.send(DatagramPacket(buf, buf.size, addr, AuraProtocol.AUDIO_PORT))
                        }
                    }
                } catch (_: Exception) {
                }
            }.start()
        }
        cleanupMedia()
        broadcastState(false, "Stopped")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun cleanupMedia() {
        try { controlSocket?.close() } catch (_: Exception) {}
        controlSocket = null
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { videoEncoder?.stop() } catch (_: Exception) {}
        try { videoEncoder?.release() } catch (_: Exception) {}
        videoEncoder = null
        try { inputSurface?.release() } catch (_: Exception) {}
        inputSurface = null
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        try { audioEncoder?.stop() } catch (_: Exception) {}
        try { audioEncoder?.release() } catch (_: Exception) {}
        audioEncoder = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
    }

    private fun broadcastState(streaming: Boolean, status: String) {
        sendBroadcast(
            Intent(ACTION_STATE)
                .setPackage(packageName)
                .putExtra("streaming", streaming)
                .putExtra("status", status)
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        running.set(false)
        videoTxActive.set(false)
        isStreaming = false
        try { displayManager?.unregisterDisplayListener(displayListener) } catch (_: Exception) {}
        cleanupMedia()
    }
}
