package com.aura.mirror.phone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.aura.mirror.protocol.AuraProtocol
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Lock-screen safe foreground service for True Video & URL Casting.
 * - Local files: serves HTTP Byte-Range stream on port 8925 directly from gallery Uri
 * - Web/HLS links: passes URL straight to TV Media3 hardware ExoPlayer
 * - Multi-device Audio Output:
 *     TV Only    -> Zero audio CPU on phone (TV plays sound, phone can lock)
 *     Phone Only -> TV stays silent; phone plays audio-only track via speaker/BT earbuds
 *     Both       -> TV plays audio AND phone plays synchronized companion audio
 *     Mute All   -> Both silent
 */
@UnstableApi
class CastSessionService : Service() {

    companion object {
        const val ACTION_CAST_URI = "com.rahulop.auramirrorphone.CAST_URI"
        const val ACTION_CAST_URL = "com.rahulop.auramirrorphone.CAST_URL"
        const val ACTION_PAUSE = "com.rahulop.auramirrorphone.CAST_PAUSE"
        const val ACTION_RESUME = "com.rahulop.auramirrorphone.CAST_RESUME"
        const val ACTION_TOGGLE_PLAY = "com.rahulop.auramirrorphone.CAST_TOGGLE"
        const val ACTION_SEEK = "com.rahulop.auramirrorphone.CAST_SEEK"
        const val ACTION_STOP = "com.rahulop.auramirrorphone.CAST_STOP"
        const val ACTION_SET_AUDIO_ROUTE = "com.rahulop.auramirrorphone.CAST_ROUTE"
        const val ACTION_SET_SYNC_OFFSET = "com.rahulop.auramirrorphone.CAST_SYNC_OFFSET"
        const val ACTION_ENQUEUE_URI = "com.rahulop.auramirrorphone.ENQUEUE_URI"
        const val ACTION_ENQUEUE_URL = "com.rahulop.auramirrorphone.ENQUEUE_URL"
        const val ACTION_NEXT_QUEUE = "com.rahulop.auramirrorphone.NEXT_QUEUE"
        const val ACTION_CLEAR_QUEUE = "com.rahulop.auramirrorphone.CLEAR_QUEUE"
        const val ACTION_SET_SLEEP = "com.rahulop.auramirrorphone.SET_SLEEP"
        const val ACTION_SET_NIGHT_BOOST = "com.rahulop.auramirrorphone.SET_NIGHT_BOOST"
        const val ACTION_CAST_STATE = "com.rahulop.auramirrorphone.CAST_STATE"

        const val EXTRA_TV_IP = "tv_ip"
        const val EXTRA_URI = "media_uri"
        const val EXTRA_URL = "media_url"
        const val EXTRA_TITLE = "media_title"
        const val EXTRA_HEADERS_JSON = "media_headers_json"
        const val EXTRA_AUDIO_ROUTE = "audio_route"
        const val EXTRA_POS_MS = "pos_ms"
        const val EXTRA_SYNC_OFFSET_MS = "sync_offset_ms"
        const val EXTRA_SLEEP_MIN = "sleep_min"
        const val EXTRA_BOOST_PCT = "boost_pct"

        private const val CHANNEL_ID = "mirror_rahul_cast"
        private const val NOTIF_ID = 4201

        @Volatile
        var isCasting = false
            private set

        @Volatile
        var lastSnapshot: Snapshot = Snapshot()
            private set
    }

    data class Snapshot(
        val active: Boolean = false,
        val state: String = "idle",
        val posMs: Long = 0L,
        val durMs: Long = 0L,
        val title: String = "",
        val audioRoute: Int = AuraProtocol.AUDIO_ROUTE_TV,
        val syncOffsetMs: Long = 0L,
        val sourceInfo: String = "",
        val error: String = "",
        val queueCount: Int = 0,
        val sleepRemainMin: Int = 0
    )

    private data class QueuedMedia(
        val isUri: Boolean,
        val uri: Uri?,
        val url: String,
        val title: String
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val polling = AtomicBoolean(false)
    private val upNextQueue = ArrayList<QueuedMedia>()

    private lateinit var httpServer: LocalMediaHttpServer
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var companionAudioPlayer: ExoPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var nightBoostPct: Int = 100

    private var tvIp = ""
    private var currentTitle = "Video Cast"
    private var tvCastUrl = ""
    private var companionAudioUri = ""
    private var currentAudioRoute = AuraProtocol.AUDIO_ROUTE_TV
    private var syncOffsetMs = 0L
    private var sourceInfo = ""
    private var sleepDeadlineElapsedMs = 0L

    private var lastTvState = "idle"
    private var lastTvPosMs = 0L
    private var lastTvDurMs = 0L
    private var lastError = ""
    private var lastSeekSyncMs = 0L
    private var advancingQueue = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling.get()) return
            pollTvOnce()
            mainHandler.postDelayed(this, 650L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        httpServer = LocalMediaHttpServer(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCasting()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                sendSimpleTvCmd("cast_pause")
                return START_STICKY
            }
            ACTION_RESUME -> {
                sendSimpleTvCmd("cast_resume")
                return START_STICKY
            }
            ACTION_TOGGLE_PLAY -> {
                val cmd = if (lastTvState == "playing" || lastTvState == "buffering") "cast_pause" else "cast_resume"
                sendSimpleTvCmd(cmd)
                return START_STICKY
            }
            ACTION_SEEK -> {
                val pos = intent.getLongExtra(EXTRA_POS_MS, 0L).coerceAtLeast(0L)
                lastTvPosMs = pos
                ioExecutor.execute {
                    val snap = PhoneControlClient.sendCommand(
                        tvIp,
                        JSONObject().put("cmd", "cast_seek").put("posMs", pos),
                        expectReply = true
                    )
                    applyTvReply(snap)
                }
                mainHandler.post {
                    companionAudioPlayer?.seekTo((pos + syncOffsetMs).coerceAtLeast(0L))
                }
                return START_STICKY
            }
            ACTION_SET_NIGHT_BOOST -> {
                nightBoostPct = intent.getIntExtra(EXTRA_BOOST_PCT, 100).coerceIn(100, 200)
                applyNightBoostGain()
                return START_STICKY
            }
            ACTION_SET_AUDIO_ROUTE -> {
                val route = intent.getIntExtra(EXTRA_AUDIO_ROUTE, AuraProtocol.AUDIO_ROUTE_TV)
                currentAudioRoute = route
                if (tvIp.isNotEmpty()) {
                    PhoneControlClient.sendAudioRouteAsync(tvIp, route)
                }
                if (isCasting) {
                    syncCompanionAudioRequirement()
                    updateNotification()
                    emitSnapshot()
                }
                return START_STICKY
            }
            ACTION_SET_SYNC_OFFSET -> {
                syncOffsetMs = intent.getLongExtra(EXTRA_SYNC_OFFSET_MS, 0L).coerceIn(-800L, 800L)
                emitSnapshot()
                return START_STICKY
            }
            ACTION_SET_SLEEP -> {
                val mins = intent.getIntExtra(EXTRA_SLEEP_MIN, 0).coerceAtLeast(0)
                sleepDeadlineElapsedMs = if (mins > 0) SystemClock.elapsedRealtime() + mins * 60_000L else 0L
                emitSnapshot()
                return START_STICKY
            }
            ACTION_ENQUEUE_URI -> {
                val ip = intent.getStringExtra(EXTRA_TV_IP)?.trim() ?: tvIp
                @Suppress("DEPRECATION")
                val uri: Uri? = intent.getParcelableExtra(EXTRA_URI)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Queued Video"
                val route = intent.getIntExtra(EXTRA_AUDIO_ROUTE, currentAudioRoute)
                if (uri != null && ip.isNotEmpty()) {
                    if (!isCasting) {
                        startLocalUriCast(ip, uri, route)
                    } else {
                        synchronized(upNextQueue) { upNextQueue.add(QueuedMedia(true, uri, "", title)) }
                        emitSnapshot()
                    }
                }
                return START_STICKY
            }
            ACTION_ENQUEUE_URL -> {
                val ip = intent.getStringExtra(EXTRA_TV_IP)?.trim() ?: tvIp
                val url = intent.getStringExtra(EXTRA_URL)?.trim() ?: ""
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Queued Link"
                val route = intent.getIntExtra(EXTRA_AUDIO_ROUTE, currentAudioRoute)
                if (url.isNotEmpty() && ip.isNotEmpty()) {
                    if (!isCasting) {
                        startWebUrlCast(ip, url, title, route)
                    } else {
                        synchronized(upNextQueue) { upNextQueue.add(QueuedMedia(false, null, url, title)) }
                        emitSnapshot()
                    }
                }
                return START_STICKY
            }
            ACTION_NEXT_QUEUE -> {
                playNextFromQueue()
                return START_STICKY
            }
            ACTION_CLEAR_QUEUE -> {
                synchronized(upNextQueue) { upNextQueue.clear() }
                emitSnapshot()
                return START_STICKY
            }
            ACTION_CAST_URI -> {
                val ip = intent.getStringExtra(EXTRA_TV_IP)?.trim() ?: ""
                @Suppress("DEPRECATION")
                val uri: Uri? = intent.getParcelableExtra(EXTRA_URI)
                val route = intent.getIntExtra(EXTRA_AUDIO_ROUTE, AuraProtocol.AUDIO_ROUTE_TV)
                syncOffsetMs = intent.getLongExtra(EXTRA_SYNC_OFFSET_MS, syncOffsetMs)
                if (ip.isEmpty() || uri == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startLocalUriCast(ip, uri, route)
                return START_STICKY
            }
            ACTION_CAST_URL -> {
                val ip = intent.getStringExtra(EXTRA_TV_IP)?.trim() ?: ""
                val url = intent.getStringExtra(EXTRA_URL)?.trim() ?: ""
                val title = intent.getStringExtra(EXTRA_TITLE)?.trim().orEmpty()
                val route = intent.getIntExtra(EXTRA_AUDIO_ROUTE, AuraProtocol.AUDIO_ROUTE_TV)
                val headersJson = intent.getStringExtra(EXTRA_HEADERS_JSON)
                syncOffsetMs = intent.getLongExtra(EXTRA_SYNC_OFFSET_MS, syncOffsetMs)
                if (ip.isEmpty() || url.isEmpty()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startWebUrlCast(ip, url, title, route, headersJson)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCast(title: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Mirror BY RAHUL Cast", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = buildNotification(title, "Preparing stream for TV...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        acquireLocks()
    }

    private fun startLocalUriCast(ip: String, uri: Uri, route: Int) {
        if (MirrorSenderService.isStreaming) {
            startService(Intent(this, MirrorSenderService::class.java).setAction(MirrorSenderService.ACTION_STOP))
        }
        tvIp = ip
        currentAudioRoute = route
        lastError = ""
        isCasting = true
        startForegroundCast("Local Video Cast")

        ioExecutor.execute {
            val hosted = httpServer.hostUri(uri)
            if (hosted == null) {
                lastError = "Unable to open selected video file"
                lastTvState = "error"
                emitSnapshot()
                stopCasting()
                return@execute
            }
            currentTitle = hosted.displayName
            val mb = hosted.sizeBytes / (1024.0 * 1024.0)
            sourceInfo = String.format("Phone Video (%.1f MB)", mb)
            val url = httpServer.getStreamUrl(ip, hosted)
            tvCastUrl = url
            companionAudioUri = uri.toString()

            lastTvState = "buffering"
            lastTvPosMs = 0L
            lastTvDurMs = 0L
            mainHandler.post {
                syncCompanionAudioRequirement()
                updateNotification()
            }
            emitSnapshot()

            val reply = PhoneControlClient.sendCommand(
                ip,
                JSONObject()
                    .put("cmd", "cast_play")
                    .put("url", url)
                    .put("title", currentTitle)
                    .put("audioRoute", route)
                    .put("posMs", 0L),
                expectReply = true
            )
            applyTvReply(reply)
            startPolling()
        }
    }

    private fun startWebUrlCast(ip: String, url: String, title: String, route: Int, headersJson: String? = null) {
        if (MirrorSenderService.isStreaming) {
            startService(Intent(this, MirrorSenderService::class.java).setAction(MirrorSenderService.ACTION_STOP))
        }
        httpServer.stop()
        tvIp = ip
        currentAudioRoute = route
        lastError = ""
        tvCastUrl = url
        companionAudioUri = url
        currentTitle = title.ifBlank {
            Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: "Web / HLS Stream"
        }
        sourceInfo = "Video link • Safe to lock phone"
        isCasting = true
        startForegroundCast(currentTitle)

        mainHandler.post { syncCompanionAudioRequirement() }
        emitSnapshot()

        ioExecutor.execute {
            val payload = JSONObject()
                .put("cmd", "cast_play")
                .put("url", url)
                .put("title", currentTitle)
                .put("audioRoute", route)
                .put("posMs", 0L)
            if (!headersJson.isNullOrBlank()) {
                runCatching { JSONObject(headersJson) }.getOrNull()?.let { payload.put("headers", it) }
            }
            val reply = PhoneControlClient.sendCommand(
                ip,
                payload,
                expectReply = true
            )
            applyTvReply(reply)
            startPolling()
        }
    }

    private fun sendSimpleTvCmd(cmd: String) {
        if (tvIp.isEmpty()) return
        ioExecutor.execute {
            val snap = PhoneControlClient.sendCommand(tvIp, JSONObject().put("cmd", cmd), expectReply = true)
            applyTvReply(snap)
        }
    }

    private fun startPolling() {
        if (polling.getAndSet(true)) return
        mainHandler.post(pollRunnable)
    }

    private fun pollTvOnce() {
        val targetIp = tvIp
        if (targetIp.isEmpty() || !isCasting) return
        ioExecutor.execute {
            val snap = PhoneControlClient.sendCommand(
                targetIp,
                JSONObject().put("cmd", "cast_poll"),
                expectReply = true
            )
            applyTvReply(snap)
        }
    }

    private fun applyTvReply(reply: PhoneControlClient.CastTelemetry?) {
        if (!isCasting || reply == null) return
        if (sleepDeadlineElapsedMs > 0L && SystemClock.elapsedRealtime() >= sleepDeadlineElapsedMs) {
            sleepDeadlineElapsedMs = 0L
            stopCasting()
            return
        }
        lastTvState = reply.state
        lastTvPosMs = reply.posMs
        lastTvDurMs = reply.durMs
        if (reply.error.isNotEmpty()) lastError = reply.error
        if (reply.state == "ended" && !advancingQueue) {
            val next = synchronized(upNextQueue) {
                if (upNextQueue.isNotEmpty()) upNextQueue.removeAt(0) else null
            }
            if (next != null) {
                advancingQueue = true
                releaseCompanionPlayerOnMain()
                if (next.isUri && next.uri != null) {
                    startLocalUriCast(tvIp, next.uri, currentAudioRoute)
                } else {
                    startWebUrlCast(tvIp, next.url, next.title, currentAudioRoute)
                }
                advancingQueue = false
                return
            }
        }
        emitSnapshot()
        mainHandler.post {
            syncCompanionPlayerClock(reply)
            updateNotification()
        }
    }

    private fun playNextFromQueue() {
        val next = synchronized(upNextQueue) {
            if (upNextQueue.isNotEmpty()) upNextQueue.removeAt(0) else null
        } ?: return
        releaseCompanionPlayerOnMain()
        if (next.isUri && next.uri != null) {
            startLocalUriCast(tvIp, next.uri, currentAudioRoute)
        } else {
            startWebUrlCast(tvIp, next.url, next.title, currentAudioRoute)
        }
    }

    private fun releaseCompanionPlayerOnMain() {
        mainHandler.post { releaseCompanionPlayer() }
    }

    private fun syncCompanionAudioRequirement() {
        val needPhoneAudio = isCasting &&
            (currentAudioRoute == AuraProtocol.AUDIO_ROUTE_PHONE || currentAudioRoute == AuraProtocol.AUDIO_ROUTE_BOTH) &&
            companionAudioUri.isNotEmpty()

        if (!needPhoneAudio) {
            releaseCompanionPlayer()
            return
        }
        ensureCompanionPlayer()
    }

    private fun ensureCompanionPlayer() {
        if (companionAudioPlayer != null) return
        try {
            val selector = DefaultTrackSelector(this).apply {
                parameters = buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(1000, 10000, 600, 1000)
                .build()

            val exo = ExoPlayer.Builder(this)
                .setTrackSelector(selector)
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
                    setMediaItem(MediaItem.fromUri(companionAudioUri))
                    if (lastTvPosMs > 0L) {
                        seekTo((lastTvPosMs + syncOffsetMs).coerceAtLeast(0L))
                    }
                    prepare()
                    playWhenReady = (lastTvState == "playing")
                }
            companionAudioPlayer = exo
            applyNightBoostGain()
        } catch (_: Exception) {
        }
    }

    private fun applyNightBoostGain() {
        val p = companionAudioPlayer ?: return
        try {
            val gainMb = ((nightBoostPct - 100).coerceIn(0, 100) * 18)
            if (loudnessEnhancer == null && p.audioSessionId != C.AUDIO_SESSION_ID_UNSET && p.audioSessionId != 0) {
                loudnessEnhancer = LoudnessEnhancer(p.audioSessionId)
            }
            loudnessEnhancer?.apply {
                setTargetGain(gainMb)
                enabled = (gainMb > 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun syncCompanionPlayerClock(reply: PhoneControlClient.CastTelemetry) {
        val p = companionAudioPlayer ?: return
        val shouldPlay = (reply.state == "playing")
        if (p.playWhenReady != shouldPlay) {
            p.playWhenReady = shouldPlay
        }
        val targetPos = (reply.posMs + syncOffsetMs).coerceAtLeast(0L)
        val drift = abs(p.currentPosition - targetPos)
        val now = SystemClock.elapsedRealtime()
        if (drift > 450L && now - lastSeekSyncMs > 2400L) {
            lastSeekSyncMs = now
            p.seekTo(targetPos)
        }
    }

    private fun releaseCompanionPlayer() {
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        }
        loudnessEnhancer = null
        try {
            companionAudioPlayer?.stop()
            companionAudioPlayer?.release()
        } catch (_: Exception) {
        }
        companionAudioPlayer = null
    }

    private fun stopCasting() {
        isCasting = false
        polling.set(false)
        sleepDeadlineElapsedMs = 0L
        synchronized(upNextQueue) { upNextQueue.clear() }
        mainHandler.removeCallbacks(pollRunnable)
        val ip = tvIp
        if (ip.isNotEmpty()) {
            ioExecutor.execute {
                repeat(2) {
                    PhoneControlClient.sendCommand(ip, JSONObject().put("cmd", "cast_stop"), expectReply = false)
                }
            }
        }
        httpServer.stop()
        mainHandler.post { releaseCompanionPlayer() }
        releaseLocks()
        lastTvState = "idle"
        lastTvPosMs = 0L
        lastTvDurMs = 0L
        lastError = ""
        emitSnapshot()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun emitSnapshot() {
        val qSize = synchronized(upNextQueue) { upNextQueue.size }
        val sleepMin = if (sleepDeadlineElapsedMs > 0L) {
            ((sleepDeadlineElapsedMs - SystemClock.elapsedRealtime() + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        } else 0
        val snap = Snapshot(
            active = isCasting,
            state = if (isCasting) lastTvState else "idle",
            posMs = lastTvPosMs,
            durMs = lastTvDurMs,
            title = currentTitle,
            audioRoute = currentAudioRoute,
            syncOffsetMs = syncOffsetMs,
            sourceInfo = sourceInfo,
            error = lastError,
            queueCount = qSize,
            sleepRemainMin = sleepMin
        )
        lastSnapshot = snap
        sendBroadcast(
            Intent(ACTION_CAST_STATE)
                .setPackage(packageName)
                .putExtra("active", snap.active)
                .putExtra("state", snap.state)
                .putExtra("posMs", snap.posMs)
                .putExtra("durMs", snap.durMs)
                .putExtra("title", snap.title)
                .putExtra("audioRoute", snap.audioRoute)
                .putExtra("syncOffsetMs", snap.syncOffsetMs)
                .putExtra("sourceInfo", snap.sourceInfo)
                .putExtra("error", snap.error)
                .putExtra("queueCount", snap.queueCount)
                .putExtra("sleepRemainMin", snap.sleepRemainMin)
        )
    }

    private fun updateNotification() {
        if (!isCasting) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sub = "${AuraProtocol.routeLabel(currentAudioRoute)} • ${formatTime(lastTvPosMs)} / ${formatTime(lastTvDurMs)}"
        nm.notify(NOTIF_ID, buildNotification(currentTitle, sub))
    }

    private fun buildNotification(title: String, subtitle: String) = run {
        val openIntent = PendingIntent.getActivity(
            this, 10,
            Intent(this, PhoneMainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = PendingIntent.getService(
            this, 11,
            Intent(this, CastSessionService::class.java).setAction(ACTION_TOGGLE_PLAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 12,
            Intent(this, CastSessionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val isPlaying = lastTvState == "playing" || lastTvState == "buffering"
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("${AuraProtocol.BRAND_NAME} • $title")
            .setContentText(subtitle)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                toggleIntent
            )
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MirrorByRahul:CastWake").apply {
                    setReferenceCounted(false)
                    acquire(4 * 60 * 60 * 1000L)
                }
            }
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "MirrorByRahul:CastWifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        wakeLock = null
        try { wifiLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        wifiLock = null
    }

    private fun formatTime(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    override fun onDestroy() {
        super.onDestroy()
        polling.set(false)
        mainHandler.removeCallbacksAndMessages(null)
        httpServer.stop()
        releaseCompanionPlayer()
        releaseLocks()
        ioExecutor.shutdownNow()
    }
}
