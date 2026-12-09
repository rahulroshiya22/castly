package com.ultratv.launcher.activities

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.ultratv.launcher.R
import com.ultratv.launcher.services.DiscoveryHelper
import com.ultratv.launcher.services.KeyboardBridgeService
import com.ultratv.launcher.services.WebServerService
import com.ultratv.launcher.utils.Constants
import com.ultratv.launcher.utils.QrCodeGenerator
import com.ultratv.launcher.utils.SystemUtils
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class MirrorActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MirrorActivity"
        private const val MAGIC_H264 = 0x48323634 // "H264"
        const val AUDIO_PORT = 8902
    }

    private lateinit var layoutMirrorHub: LinearLayout
    private lateinit var layoutLiveMirror: FrameLayout
    private lateinit var surfaceMirror: SurfaceView
    private lateinit var tvMirrorBadge: TextView

    private lateinit var tvConnectionStatus: TextView
    private lateinit var ivQrCode: ImageView
    private lateinit var tvServerUrl: TextView
    private lateinit var tvInstructions: TextView
    private lateinit var layoutConnectedDevice: LinearLayout
    private lateinit var tvConnectedDevice: TextView
    private lateinit var cardRemoteKeyboard: LinearLayout
    private lateinit var cardFileTransfer: LinearLayout
    private lateinit var cardTouchpad: LinearLayout
    private lateinit var btnSystemMiracast: Button

    private val running = AtomicBoolean(false)
    private var videoServerSocket: ServerSocket? = null
    private var audioServerSocket: ServerSocket? = null
    @Volatile
    private var surfaceReady = false

    private val wsStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val connected = intent?.getBooleanExtra("connected", false) ?: false
            val clientCount = intent?.getIntExtra("clientCount", 0) ?: 0
            val clientIp = intent?.getStringExtra("clientIp") ?: "Phone"
            updateConnectionUi(connected, clientCount, clientIp)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_mirror)
        title = "TV Launcher — Mirror & Phone Hub"

        layoutMirrorHub = findViewById(R.id.layoutMirrorHub)
        layoutLiveMirror = findViewById(R.id.layoutLiveMirror)
        surfaceMirror = findViewById(R.id.surfaceMirror)
        tvMirrorBadge = findViewById(R.id.tvMirrorBadge)

        tvConnectionStatus = findViewById(R.id.tvConnectionStatus)
        ivQrCode = findViewById(R.id.ivQrCode)
        tvServerUrl = findViewById(R.id.tvServerUrl)
        tvInstructions = findViewById(R.id.tvInstructions)
        layoutConnectedDevice = findViewById(R.id.layoutConnectedDevice)
        tvConnectedDevice = findViewById(R.id.tvConnectedDevice)
        cardRemoteKeyboard = findViewById(R.id.cardRemoteKeyboard)
        cardFileTransfer = findViewById(R.id.cardFileTransfer)
        cardTouchpad = findViewById(R.id.cardTouchpad)
        btnSystemMiracast = findViewById(R.id.btnSystemMiracast)

        surfaceMirror.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { surfaceReady = true }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { surfaceReady = true }
            override fun surfaceDestroyed(holder: SurfaceHolder) { surfaceReady = false }
        })

        startCompanionServices()
        renderUrlsAndQr()
        setupFeatureCards()
        startMirrorServers()

        registerReceiver(wsStatusReceiver, IntentFilter(KeyboardBridgeService.ACTION_WS_STATUS))
    }

    override fun onResume() {
        super.onResume()
        renderUrlsAndQr()
        updateConnectionUi(
            KeyboardBridgeService.isClientConnected(),
            KeyboardBridgeService.getClientCount(),
            KeyboardBridgeService.getLastClientIp()
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        running.set(false)
        try { videoServerSocket?.close() } catch (_: Exception) {}
        try { audioServerSocket?.close() } catch (_: Exception) {}
        videoServerSocket = null
        audioServerSocket = null
        try { unregisterReceiver(wsStatusReceiver) } catch (_: Exception) {}
    }

    override fun onBackPressed() {
        if (layoutLiveMirror.visibility == View.VISIBLE) {
            layoutLiveMirror.visibility = View.GONE
            layoutMirrorHub.visibility = View.VISIBLE
            return
        }
        super.onBackPressed()
    }

    private fun startCompanionServices() {
        try {
            val webIntent = Intent(this, WebServerService::class.java)
            val wsIntent = Intent(this, KeyboardBridgeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(webIntent)
                startForegroundService(wsIntent)
            } else {
                startService(webIntent)
                startService(wsIntent)
            }
        } catch (_: Exception) {
        }
    }

    private fun renderUrlsAndQr() {
        val ip = SystemUtils.getDeviceIpAddress(this)
        val httpUrl = "http://$ip:${Constants.WEB_SERVER_PORT}"
        tvServerUrl.text = httpUrl
        tvInstructions.text = "Tap Mirror in TV Remote app on your phone (auto-connects)"
        ivQrCode.setImageBitmap(QrCodeGenerator.generate(httpUrl, 400))
    }

    private fun setupFeatureCards() {
        btnSystemMiracast.setOnClickListener { launchSystemMiracast() }
        cardRemoteKeyboard.setOnClickListener {
            Toast.makeText(this, "Use the Keyboard tab in TV Remote to type into TV", Toast.LENGTH_SHORT).show()
        }
        cardFileTransfer.setOnClickListener {
            startActivity(Intent(this, FileManagerActivity::class.java))
        }
        cardTouchpad.setOnClickListener {
            Toast.makeText(this, "Tap Mirror in TV Remote app to cast 60fps H.264 + Audio!", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchSystemMiracast() {
        val intents = listOf(
            Intent().setComponent(ComponentName("com.hisilicon.miracast", "com.hisilicon.miracast.activity.WelcomeActivity")),
            Intent(Settings.ACTION_CAST_SETTINGS)
        )
        for (i in intents) {
            try {
                if (i.resolveActivity(packageManager) != null) {
                    startActivity(i)
                    return
                }
            } catch (_: Exception) {
            }
        }
        Toast.makeText(this, "Miracast app unavailable on this TV", Toast.LENGTH_SHORT).show()
    }

    private fun startMirrorServers() {
        if (running.getAndSet(true)) return

        // Hardware H.264 video server on port 8901
        Thread({
            try {
                val server = ServerSocket(DiscoveryHelper.MIRROR_PORT).apply { reuseAddress = true }
                videoServerSocket = server
                while (running.get()) {
                    val client = server.accept()
                    Thread({ handleVideoStream(client) }, "TVVideoDecode").start()
                }
            } catch (e: Exception) {
                if (running.get()) Log.w(TAG, "Video server error: ${e.message}")
            }
        }, "TVMirrorVideoServer").start()

        // Low-latency PCM audio server on port 8902
        Thread({
            try {
                val server = ServerSocket(AUDIO_PORT).apply { reuseAddress = true }
                audioServerSocket = server
                while (running.get()) {
                    val client = server.accept()
                    Thread({ handleAudioStream(client) }, "TVAudioPlay").start()
                }
            } catch (e: Exception) {
                if (running.get()) Log.w(TAG, "Audio server error: ${e.message}")
            }
        }, "TVMirrorAudioServer").start()
    }

    private fun adjustSurfaceAspect(videoW: Int, videoH: Int) {
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            layoutMirrorHub.visibility = View.GONE
            layoutLiveMirror.visibility = View.VISIBLE

            val containerW = layoutLiveMirror.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val containerH = layoutLiveMirror.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
            val scale = minOf(containerW.toFloat() / videoW, containerH.toFloat() / videoH)
            val targetW = (videoW * scale).toInt().coerceAtLeast(100)
            val targetH = (videoH * scale).toInt().coerceAtLeast(100)
            surfaceMirror.layoutParams = FrameLayout.LayoutParams(targetW, targetH, Gravity.CENTER)
        }
    }

    private fun handleVideoStream(socket: Socket) {
        var decoder: MediaCodec? = null
        try {
            socket.tcpNoDelay = true
            socket.receiveBufferSize = 131072
            val dis = DataInputStream(BufferedInputStream(socket.getInputStream(), 32768))
            val magic = dis.readInt()
            if (magic != MAGIC_H264) {
                Log.w(TAG, "Unknown mirror stream header: $magic")
                return
            }
            val width = dis.readInt().coerceIn(128, 1920)
            val height = dis.readInt().coerceIn(128, 1920)

            adjustSurfaceAspect(width, height)

            // Wait up to 2 seconds for SurfaceHolder to become valid
            for (i in 1..40) {
                if (surfaceReady && surfaceMirror.holder.surface.isValid) break
                Thread.sleep(50)
            }
            if (!surfaceMirror.holder.surface.isValid) return

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
            decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            decoder.configure(format, surfaceMirror.holder.surface, null, 0)
            decoder.start()

            val bufInfo = MediaCodec.BufferInfo()
            var frames = 0
            var fpsTick = System.currentTimeMillis()

            while (running.get() && !socket.isClosed) {
                val flags = dis.readInt()
                val ptsUs = dis.readLong()
                val size = dis.readInt()
                if (size <= 0 || size > 4_000_000) break
                val data = ByteArray(size)
                dis.readFully(data)

                val inIdx = decoder.dequeueInputBuffer(15_000)
                if (inIdx >= 0) {
                    val inBuf = decoder.getInputBuffer(inIdx)
                    inBuf?.clear()
                    inBuf?.put(data)
                    decoder.queueInputBuffer(inIdx, 0, size, ptsUs, flags)
                }

                // Drain immediately with zero sleep to eliminate display lag
                while (true) {
                    val outIdx = decoder.dequeueOutputBuffer(bufInfo, 0)
                    if (outIdx >= 0) {
                        decoder.releaseOutputBuffer(outIdx, true)
                        frames++
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val fmt = decoder.outputFormat
                        val vw = fmt.getInteger(MediaFormat.KEY_WIDTH)
                        val vh = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                        if (vw > 0 && vh > 0) adjustSurfaceAspect(vw, vh)
                    } else {
                        break
                    }
                }

                val now = System.currentTimeMillis()
                if (now - fpsTick >= 1000L) {
                    val fps = (frames * 1000L / (now - fpsTick)).toInt()
                    frames = 0
                    fpsTick = now
                    runOnUiThread {
                        if (!isFinishing) {
                            tvMirrorBadge.text = "🪞 H.264 Hardware • ${width}x${height} • ${fps} FPS • BACK to exit"
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Mirror video stream ended: ${e.message}")
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            try { socket.close() } catch (_: Exception) {}
            runOnUiThread {
                if (!isFinishing) {
                    layoutLiveMirror.visibility = View.GONE
                    layoutMirrorHub.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun handleAudioStream(socket: Socket) {
        var track: AudioTrack? = null
        try {
            socket.tcpNoDelay = true
            val dis = DataInputStream(BufferedInputStream(socket.getInputStream(), 16384))
            val sampleRate = dis.readInt().coerceIn(8000, 48000)
            val channels = dis.readInt()
            val chConfig = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
            val minBuf = AudioTrack.getMinBufferSize(sampleRate, chConfig, AudioFormat.ENCODING_PCM_16BIT)

            track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                AudioTrack(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(chConfig)
                        .build(),
                    minBuf * 2,
                    AudioTrack.MODE_STREAM,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
                )
            } else {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    chConfig,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                    AudioTrack.MODE_STREAM
                )
            }
            track.play()

            while (running.get() && !socket.isClosed) {
                val len = dis.readInt()
                if (len <= 0 || len > 131072) break
                val pcm = ByteArray(len)
                dis.readFully(pcm)
                // Drop stale backlog frames if network jitter queued >8KB behind live edge
                if (dis.available() < 8192) {
                    track.write(pcm, 0, len)
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Mirror audio stream ended: ${e.message}")
        } finally {
            try { track?.stop() } catch (_: Exception) {}
            try { track?.release() } catch (_: Exception) {}
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun updateConnectionUi(connected: Boolean, clientCount: Int, clientIp: String) {
        if (connected && clientCount > 0) {
            tvConnectionStatus.text = "Connected"
            tvConnectionStatus.setTextColor(Color.parseColor("#34D399"))
            layoutConnectedDevice.visibility = View.VISIBLE
            tvConnectedDevice.text = "Connected ($clientCount device${if (clientCount > 1) "s" else ""} • $clientIp)"
        } else {
            tvConnectionStatus.text = "Waiting for phone..."
            tvConnectionStatus.setTextColor(Color.WHITE)
            layoutConnectedDevice.visibility = View.GONE
        }
    }
}
