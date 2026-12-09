package com.aura.mirror.tv

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates a crisp 150ms 880Hz chime on TV so the user can align phone Bluetooth earbuds latency.
 */
object SyncToneHelper {
    fun playBeepAsync() {
        Thread({
            var track: AudioTrack? = null
            try {
                val sr = 44100
                val count = (sr * 0.14).toInt()
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val env = if (i < 400) i / 400.0 else if (i > count - 800) (count - i) / 800.0 else 1.0
                    pcm[i] = (sin(2.0 * PI * 880.0 * i / sr) * env * 18000).toInt().toShort()
                }
                val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    .coerceAtLeast(count * 2)

                track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(sr)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build()
                        )
                        .setBufferSizeInBytes(minBuf)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                } else {
                    @Suppress("DEPRECATION")
                    AudioTrack(
                        android.media.AudioManager.STREAM_MUSIC,
                        sr,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        count * 2,
                        AudioTrack.MODE_STATIC
                    )
                }
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(220L)
            } catch (_: Exception) {
            } finally {
                try { track?.stop(); track?.release() } catch (_: Exception) {}
            }
        }, "MirrorSyncTone").start()
    }
}
