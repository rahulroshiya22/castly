package com.ultratv.launcher.utils

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.widget.Toast
import com.ultratv.launcher.services.RemoteAccessibilityService

/**
 * TV Sleep Timer with countdown, gentle audio fade in final 10 seconds, and power/screen off.
 */
object SleepTimerManager {

    private val handler = Handler(Looper.getMainLooper())
    private var endTimeMs: Long = 0L
    private var tickRunnable: Runnable? = null
    private var onTickListener: ((remainingSeconds: Long) -> Unit)? = null

    fun setListener(listener: ((Long) -> Unit)?) {
        onTickListener = listener
        listener?.invoke(getRemainingSeconds())
    }

    fun startTimer(context: Context, minutes: Int) {
        cancelTimer(silent = true, context = context)
        if (minutes <= 0) return

        endTimeMs = System.currentTimeMillis() + minutes * 60_000L
        val appCtx = context.applicationContext

        Toast.makeText(appCtx, "Sleep timer set for $minutes min", Toast.LENGTH_SHORT).show()

        val runnable = object : Runnable {
            override fun run() {
                val remMs = endTimeMs - System.currentTimeMillis()
                if (remMs <= 0L) {
                    endTimeMs = 0L
                    onTickListener?.invoke(0L)
                    triggerSleep(appCtx)
                    return
                }
                val remSec = remMs / 1000L
                if (remSec in 1L..5L) {
                    // Gently lower media volume before sleeping
                    try {
                        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                    } catch (_: Exception) {
                    }
                }
                onTickListener?.invoke(remSec)
                handler.postDelayed(this, 1000L)
            }
        }
        tickRunnable = runnable
        handler.post(runnable)
    }

    fun cancelTimer(silent: Boolean = false, context: Context? = null) {
        tickRunnable?.let { handler.removeCallbacks(it) }
        tickRunnable = null
        endTimeMs = 0L
        onTickListener?.invoke(0L)
        if (!silent && context != null) {
            Toast.makeText(context, "Sleep timer cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    fun getRemainingSeconds(): Long {
        if (endTimeMs <= 0L) return 0L
        return ((endTimeMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
    }

    fun formatRemaining(): String {
        val sec = getRemainingSeconds()
        if (sec <= 0L) return ""
        val mins = sec / 60L
        val rem = sec % 60L
        return String.format("💤 %02d:%02d", mins, rem)
    }

    private fun triggerSleep(context: Context) {
        Toast.makeText(context, "TV Launcher: Sleep timer finished", Toast.LENGTH_LONG).show()
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        } catch (_: Exception) {
        }
        try {
            RemoteAccessibilityService.instance?.performKey(KeyEvent.KEYCODE_POWER)
            Runtime.getRuntime().exec(arrayOf("input", "keyevent", KeyEvent.KEYCODE_SLEEP.toString()))
        } catch (_: Exception) {
        }
    }
}
