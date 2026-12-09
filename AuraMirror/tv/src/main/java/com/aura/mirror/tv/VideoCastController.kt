package com.aura.mirror.tv

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import android.view.SurfaceView
import com.aura.mirror.protocol.AuraProtocol
import org.json.JSONObject

/**
 * Hardware-accelerated Media3 ExoPlayer controller for True Video & HLS URL Casting.
 * Keeps memory tuned for low-RAM TV hardware (~487 MB) and reports live position telemetry
 * back to the phone so Audio Output ("TV Only" / "Phone Only" / "Both") stays synced.
 */
@UnstableApi
class VideoCastController(
    private val context: Context,
    private val surfaceProvider: () -> SurfaceView?,
    private val listener: Listener
) {

    data class CastSnapshot(
        val state: String,
        val posMs: Long,
        val durMs: Long,
        val title: String,
        val audioRoute: Int,
        val videoWidth: Int,
        val videoHeight: Int,
        val error: String = ""
    ) {
        fun toJsonString(): String = JSONObject().apply {
            put("evt", "cast_state")
            put("state", state)
            put("posMs", posMs)
            put("durMs", durMs)
            put("title", title)
            put("audioRoute", audioRoute)
            put("vw", videoWidth)
            put("vh", videoHeight)
            if (error.isNotEmpty()) put("err", error)
        }.toString()
    }

    interface Listener {
        fun onCastStateChanged(snapshot: CastSnapshot)
        fun onCastVideoSizeChanged(width: Int, height: Int)
        fun onCastEndedOrStopped()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var httpFactory: DefaultHttpDataSource.Factory? = null
    @Volatile
    private var currentTitle = ""
    @Volatile
    private var currentUrl = ""
    @Volatile
    private var currentRoute = AuraProtocol.AUDIO_ROUTE_BOTH
    @Volatile
    private var videoW = 1280
    @Volatile
    private var videoH = 720
    @Volatile
    private var lastError = ""
    @Volatile
    var isActive = false
        private set

    @Volatile
    private var cachedSnapshot = CastSnapshot("idle", 0L, 0L, "", currentRoute, 1280, 720)

    private val posTickRunnable = object : Runnable {
        override fun run() {
            if (!isActive || player == null) return
            refreshCachedSnapshot(notifyListener = true)
            mainHandler.postDelayed(this, 450L)
        }
    }

    fun play(
        url: String,
        title: String,
        audioRoute: Int,
        startPosMs: Long = 0L,
        headers: Map<String, String> = emptyMap()
    ) {
        lastError = ""
        currentUrl = url
        currentTitle = title.ifBlank { "Stream Cast" }
        currentRoute = audioRoute
        isActive = true
        cachedSnapshot = CastSnapshot("buffering", startPosMs, 0L, currentTitle, currentRoute, videoW, videoH)

        mainHandler.post {
            val sv = surfaceProvider()
            val p = ensurePlayer()
            httpFactory?.let { hf ->
                val props = HashMap<String, String>()
                headers.forEach { (k, v) -> if (v.isNotBlank()) props[k] = v }
                hf.setDefaultRequestProperties(props)
                val ua = headers["User-Agent"] ?: headers["user-agent"]
                    ?: "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                hf.setUserAgent(ua)
            }
            if (sv != null) {
                p.setVideoSurfaceView(sv)
            }
            applyRouteVolume(p, audioRoute)

            val item = MediaItem.fromUri(url)
            p.setMediaItem(item)
            if (startPosMs > 0L) {
                p.seekTo(startPosMs)
            }
            p.prepare()
            p.playWhenReady = true
            mainHandler.removeCallbacks(posTickRunnable)
            mainHandler.post(posTickRunnable)
            emitSnapshot()
        }
    }

    fun pause() {
        mainHandler.post {
            player?.playWhenReady = false
            emitSnapshot()
        }
    }

    fun resume() {
        mainHandler.post {
            player?.let {
                if (it.playbackState == Player.STATE_ENDED) {
                    it.seekTo(0)
                }
                it.playWhenReady = true
            }
            emitSnapshot()
        }
    }

    fun togglePlayPause() {
        mainHandler.post {
            player?.let {
                if (it.isPlaying || it.playWhenReady) {
                    it.playWhenReady = false
                } else {
                    if (it.playbackState == Player.STATE_ENDED) it.seekTo(0)
                    it.playWhenReady = true
                }
            }
            emitSnapshot()
        }
    }

    fun seekTo(posMs: Long) {
        mainHandler.post {
            player?.let {
                val target = if (it.duration > 0L) posMs.coerceIn(0L, it.duration) else posMs.coerceAtLeast(0L)
                it.seekTo(target)
            }
            emitSnapshot()
        }
    }

    fun seekRelative(deltaMs: Long) {
        mainHandler.post {
            player?.let {
                val next = (it.currentPosition + deltaMs).coerceAtLeast(0L)
                val target = if (it.duration > 0L) next.coerceAtMost(it.duration) else next
                it.seekTo(target)
            }
            emitSnapshot()
        }
    }

    fun setAudioRoute(route: Int) {
        currentRoute = route
        cachedSnapshot = cachedSnapshot.copy(audioRoute = route)
        mainHandler.post {
            player?.let { applyRouteVolume(it, route) }
            emitSnapshot()
        }
    }

    fun stop() {
        mainHandler.post {
            stopImmediateInternal(notifyListener = true)
        }
    }

    fun stopQuietly() {
        mainHandler.post {
            stopImmediateInternal(notifyListener = false)
        }
    }

    private fun stopImmediateInternal(notifyListener: Boolean) {
        val wasActive = isActive || player != null
        isActive = false
        mainHandler.removeCallbacks(posTickRunnable)
        currentUrl = ""
        lastError = ""
        try {
            player?.stop()
            player?.clearMediaItems()
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        cachedSnapshot = CastSnapshot("idle", 0L, 0L, "", currentRoute, videoW, videoH)
        if (wasActive && notifyListener) {
            listener.onCastEndedOrStopped()
        }
    }

    fun getSnapshotSync(): CastSnapshot = cachedSnapshot

    private fun buildSnapshotFromPlayer(p: Player): CastSnapshot {
        val st = when {
            lastError.isNotEmpty() -> "error"
            p.playbackState == Player.STATE_BUFFERING -> "buffering"
            p.playbackState == Player.STATE_ENDED -> "ended"
            p.playbackState == Player.STATE_IDLE -> "idle"
            p.isPlaying || p.playWhenReady -> "playing"
            else -> "paused"
        }
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val pos = p.currentPosition.coerceAtLeast(0L)
        return CastSnapshot(st, pos, dur, currentTitle, currentRoute, videoW, videoH, lastError)
    }

    private fun applyRouteVolume(p: ExoPlayer, route: Int) {
        val vol = when (route) {
            AuraProtocol.AUDIO_ROUTE_PHONE, AuraProtocol.AUDIO_ROUTE_MUTE -> 0f
            else -> 1f
        }
        p.volume = vol
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }

        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(15000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
        httpFactory = factory

        val dataFactory = DefaultDataSource.Factory(context, factory)

        val isLowRam = TvDeviceStats.readStats(context).totalRamMb <= 700L
        val trackSelector = DefaultTrackSelector(context).apply {
            if (isLowRam) {
                parameters = buildUponParameters()
                    .setMaxVideoSize(1280, 720)
                    .setForceLowestBitrate(false)
                    .build()
            }
        }

        // Smooth buffering tuned for low-RAM Android TV hardware
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2500, 20000, 1200, 2500)
            .build()

        val exo = ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataFactory))
            .setLoadControl(loadControl)
            .build().apply {
                setWakeMode(C.WAKE_MODE_NETWORK)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true
                )
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            emitSnapshot()
                        } else {
                            emitSnapshot()
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        emitSnapshot()
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            videoW = videoSize.width
                            videoH = videoSize.height
                            listener.onCastVideoSizeChanged(videoSize.width, videoSize.height)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        lastError = error.errorCodeName + ": " + (error.localizedMessage ?: "Stream error")
                        emitSnapshot()
                    }
                })
            }
        player = exo
        return exo
    }

    private fun refreshCachedSnapshot(notifyListener: Boolean): CastSnapshot {
        val p = player
        val snap = if (p != null && isActive) {
            buildSnapshotFromPlayer(p)
        } else {
            CastSnapshot(
                state = if (lastError.isNotEmpty()) "error" else "idle",
                posMs = 0L,
                durMs = 0L,
                title = currentTitle,
                audioRoute = currentRoute,
                videoWidth = videoW,
                videoHeight = videoH,
                error = lastError
            )
        }
        cachedSnapshot = snap
        if (notifyListener) listener.onCastStateChanged(snap)
        return snap
    }

    private fun emitSnapshot() {
        refreshCachedSnapshot(notifyListener = true)
    }

    fun release() {
        mainHandler.post {
            stopImmediateInternal(notifyListener = false)
        }
    }
}
