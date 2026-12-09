package com.aura.mirror.tv

import android.os.SystemClock

/**
 * Shared real-time monotonic clock anchor across UDP video & audio receivers.
 * Computes live network jitter/lag relative to the fastest-arriving packet edge
 * so stale frames are dropped rather than buffered.
 */
class SyncClock {
    private val lock = Any()
    private var initialized = false
    private var minOffsetMs = 0L
    private var lastDecayMs = 0L

    fun reset() {
        synchronized(lock) {
            initialized = false
            minOffsetMs = 0L
            lastDecayMs = 0L
        }
    }

    /**
     * Updates the clock estimate with an incoming packet's sender PTS (microseconds)
     * and returns how many milliseconds behind the minimum-latency live edge it arrived.
     */
    fun observeAndGetLagMs(ptsUs: Long): Long {
        val nowMs = SystemClock.elapsedRealtime()
        val ptsMs = ptsUs / 1000L
        val sampleOffset = nowMs - ptsMs

        synchronized(lock) {
            if (!initialized) {
                initialized = true
                minOffsetMs = sampleOffset
                lastDecayMs = nowMs
                return 0L
            }
            // Slowly relax upward (2ms per second) to compensate for clock crystal drift
            val elapsedSinceDecay = (nowMs - lastDecayMs).coerceAtLeast(0L)
            if (elapsedSinceDecay >= 500L) {
                minOffsetMs += (elapsedSinceDecay / 500L)
                lastDecayMs = nowMs
            }
            if (sampleOffset < minOffsetMs) {
                minOffsetMs = sampleOffset
            }
            return (sampleOffset - minOffsetMs).coerceAtLeast(0L)
        }
    }
}
