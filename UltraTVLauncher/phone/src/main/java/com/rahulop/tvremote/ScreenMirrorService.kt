package com.rahulop.tvremote

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware-accelerated H.264 screen mirror + low-latency internal audio streamer.
 */
class ScreenMirrorService : Service() {

    companion object {
        private const val TAG = "ScreenMirrorService"
        private const val MAGIC_H264 = 0x48323634
        const val AUDIO_PORT = 8902
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
        const val EXTRA_TV_IP = "tv_ip"
        const val ACTION_STOP = "com.rahulop.tvremote.STOP_MIRROR"
        const val ACTION_STATUS = "com.rahulop.tvremote.MIRROR_STATUS"
        private const val CHANNEL_ID = "tv_remote_mirror"
        private const val NOTIF_ID = 3001

        @Volatile
        var isRunning = false
            private set
    }

    private val streaming = AtomicBoolean(false)
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var videoSocket: Socket? = null
    private var audioSocket: Socket? = null
    private var audioRecord: AudioRecord? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentTitle("TV Mirror Active (H.264 + Audio)")
            .setContentText("Streaming screen & audio to TV Launcher")
            .setOngoing(true)
            .build()
        startForeground(NOTIF_ID, notification)

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA)
        val tvIp = intent?.getStringExtra(EXTRA_TV_IP) ?: ""

        if (resultCode != Activity.RESULT_OK || data == null || tvIp.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startHardwareMirror(resultCode, data, tvIp)
        return START_NOT_STICKY
    }

    private fun startHardwareMirror(resultCode: Int, data: Intent, tvIp: String) {
        isRunning = true
        streaming.set(true)
        sendBroadcast(Intent(ACTION_STATUS).putExtra("active", true))

        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mgr.getMediaProjection(resultCode, data) ?: run {
            stopSelf()
            return
        }
        projection = proj

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)

        // Fit inside 1280x720 keeping aspect ratio, aligned to 16px for H.264 hardware encoders
        val maxDim = 960f
        val scale = minOf(1f, maxDim / maxOf(dm.widthPixels, dm.heightPixels))
        val encW = ((dm.widthPixels * scale).toInt() / 16) * 16
        val encH = ((dm.heightPixels * scale).toInt() / 16) * 16

        Thread({
            try {
                val sock = connectWithRetry(tvIp, TvDiscovery.MIRROR_PORT) ?: run {
                    stopSelf()
                    return@Thread
                }
                videoSocket = sock
                val dos = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 32768))
                dos.writeInt(MAGIC_H264)
                dos.writeInt(encW)
                dos.writeInt(encH)
                dos.flush()

                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    try {
                        setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                    } catch (_: Exception) {
                    }
                }

                val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surf = codec.createInputSurface()
                codec.start()
                encoder = codec
                inputSurface = surf

                virtualDisplay = proj.createVirtualDisplay(
                    "TVMirrorH264",
                    encW,
                    encH,
                    dm.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surf,
                    null,
                    null
                )

                val info = MediaCodec.BufferInfo()
                while (streaming.get()) {
                    val outIdx = codec.dequeueOutputBuffer(info, 15_000)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val bytes = ByteArray(info.size)
                            outBuf.get(bytes)

                            dos.writeInt(info.flags)
                            dos.writeLong(info.presentationTimeUs)
                            dos.writeInt(bytes.size)
                            dos.write(bytes)
                            dos.flush()
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Video mirror stopped: ${e.message}")
            } finally {
                stopSelf()
            }
        }, "PhoneH264Stream").start()

        // Start internal audio playback capture on Android 10+ (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            startAudioStream(proj, tvIp)
        }
    }

    private fun startAudioStream(proj: MediaProjection, tvIp: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        Thread({
            try {
                val sock = connectWithRetry(tvIp, AUDIO_PORT) ?: return@Thread
                audioSocket = sock
                val dos = DataOutputStream(sock.getOutputStream())
                val sampleRate = 44100
                dos.writeInt(sampleRate)
                dos.writeInt(1) // mono for half bandwidth and lower latency
                dos.flush()

                val capCfg = AudioPlaybackCaptureConfiguration.Builder(proj)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                val audioFmt = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()

                val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val rec = AudioRecord.Builder()
                    .setAudioFormat(audioFmt)
                    .setBufferSizeInBytes(maxOf(minBuf, 4096))
                    .setAudioPlaybackCaptureConfig(capCfg)
                    .build()
                audioRecord = rec
                rec.startRecording()

                // 20ms chunks (1764 bytes @ 44.1kHz 16-bit mono)
                val buf = ByteArray(1764)
                while (streaming.get() && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) {
                        dos.writeInt(n)
                        dos.write(buf, 0, n)
                        dos.flush()
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Audio stream stopped: ${e.message}")
            }
        }, "PhoneAudioStream").start()
    }

    private fun connectWithRetry(ip: String, port: Int): Socket? {
        for (i in 1..15) {
            if (!streaming.get()) return null
            try {
                return Socket(ip, port).apply {
                    tcpNoDelay = true
                    sendBufferSize = 65536
                }
            } catch (_: Exception) {
                Thread.sleep(200)
            }
        }
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        streaming.set(false)
        sendBroadcast(Intent(ACTION_STATUS).putExtra("active", false))
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { encoder?.stop() } catch (_: Exception) {}
        try { encoder?.release() } catch (_: Exception) {}
        try { inputSurface?.release() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        try { videoSocket?.close() } catch (_: Exception) {}
        try { audioSocket?.close() } catch (_: Exception) {}
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "TV Screen Mirror", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
    }
}
