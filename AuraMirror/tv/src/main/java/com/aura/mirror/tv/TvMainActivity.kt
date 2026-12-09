package com.aura.mirror.tv

import android.accessibilityservice.AccessibilityService
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import org.json.JSONArray
import org.json.JSONObject
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import com.aura.mirror.protocol.AuraProtocol
import java.io.File
import java.util.concurrent.Executors

@UnstableApi
class TvMainActivity : AppCompatActivity(),
    UdpVideoReceiver.Listener,
    VideoCastController.Listener,
    TvControlServer.Callback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()

    private lateinit var tvRootFrame: FrameLayout
    private lateinit var layoutStandby: FrameLayout
    private lateinit var viewAmbientGlow: View
    private lateinit var layoutLiveStream: FrameLayout
    private lateinit var surfaceMirror: SurfaceView
    private lateinit var hudOverlay: LinearLayout
    private lateinit var tvLiveStats: TextView
    private lateinit var btnHudAspect: Button
    private lateinit var btnHudStop: Button

    private lateinit var layoutCastPlayer: FrameLayout
    private lateinit var surfaceCast: SurfaceView
    private lateinit var castBufferingBadge: LinearLayout
    private lateinit var tvCastBufferMsg: TextView
    private lateinit var castHudOverlay: LinearLayout
    private lateinit var tvCastTitle: TextView
    private lateinit var tvCastAudioBadge: TextView
    private lateinit var tvCastPos: TextView
    private lateinit var pbCastTimeline: ProgressBar
    private lateinit var tvCastDur: TextView
    private lateinit var btnCastBack10: Button
    private lateinit var btnCastPlayPause: Button
    private lateinit var btnCastFwd10: Button
    private lateinit var btnCastAspect: Button
    private lateinit var btnCastStop: Button

    private lateinit var tvStandbyStatus: TextView
    private lateinit var tvTvIp: TextView
    private lateinit var tvStandbyAudioRoute: TextView
    private lateinit var tvConnectedDeviceBadge: TextView
    private lateinit var ivQr: ImageView
    private lateinit var btnAspectMode: Button
    private lateinit var btnTvAbout: Button
    private lateinit var btnOldMiracast: Button
    private lateinit var btnTvVault: Button
    private lateinit var btnTvRamBoost: Button
    private lateinit var btnTvPhoneDrive: Button
    private lateinit var btnToggleMiniHud: Button
    private lateinit var tvMiniStatsHud: TextView

    private var miniHudEnabled = true
    private var lowLatencyMode = false
    private var connectedPhoneName = ""
    private var connectedPhoneIp = ""
    private var lastPhoneDriveUrl = ""

    private lateinit var layoutTvPrivacyCurtain: FrameLayout
    private lateinit var layoutTvSyncFlash: FrameLayout
    private lateinit var layoutTvAboutModal: FrameLayout
    private lateinit var ivIgQr: ImageView
    private lateinit var btnCloseTvAbout: Button
    private lateinit var layoutTvPhotoViewer: FrameLayout
    private lateinit var ivTvPhoto: ImageView
    private lateinit var tvPhotoCaption: TextView
    private lateinit var btnCloseTvPhoto: Button
    private lateinit var tvConnectToast: TextView
    private lateinit var ivTvPointer: ImageView

    private var pendingReversePhoneIp: String? = null

    companion object {
        private const val REQ_STORAGE_PERM = 4202
        @Volatile
        var activeInstance: TvMainActivity? = null
            private set
    }

    private lateinit var discoveryServer: MirrorDiscoveryServer
    private val syncClock = SyncClock()
    private lateinit var videoReceiver: UdpVideoReceiver
    private lateinit var audioReceiver: UdpAudioReceiver
    private lateinit var videoCastController: VideoCastController
    private lateinit var controlServer: TvControlServer
    private lateinit var httpCompanionServer: TvHttpCompanionServer

    @Volatile
    private var mirrorSurfaceReady = false
    private var fillMode = false
    private var videoWidth = 1280
    private var videoHeight = 720
    private var castWidth = 1280
    private var castHeight = 720
    private var currentAudioRoute = AuraProtocol.AUDIO_ROUTE_BOTH
    private var ambientAnimator: ObjectAnimator? = null

    private var pointerX = 640f
    private var pointerY = 360f
    private var lastShownKey = ""

    private val hideMirrorHudRunnable = Runnable { hudOverlay.visibility = View.GONE }
    private val hideCastHudRunnable = Runnable { castHudOverlay.visibility = View.GONE }
    private val hideToastRunnable = Runnable { tvConnectToast.visibility = View.GONE }
    private val hidePointerRunnable = Runnable { ivTvPointer.visibility = View.GONE }
    private val hideSyncFlashRunnable = Runnable { layoutTvSyncFlash.visibility = View.GONE }

    private val ipRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed) {
                if (layoutStandby.visibility == View.VISIBLE) {
                    refreshConnectionCard()
                }
                mainHandler.postDelayed(this, 4000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = this
        applyImmersiveMode()
        setContentView(R.layout.activity_tv_mirror)

        tvRootFrame = findViewById(R.id.tvRootFrame)
        layoutStandby = findViewById(R.id.layoutStandby)
        viewAmbientGlow = findViewById(R.id.viewAmbientGlow)
        layoutLiveStream = findViewById(R.id.layoutLiveStream)
        surfaceMirror = findViewById(R.id.surfaceMirror)
        hudOverlay = findViewById(R.id.hudOverlay)
        tvLiveStats = findViewById(R.id.tvLiveStats)
        btnHudAspect = findViewById(R.id.btnHudAspect)
        btnHudStop = findViewById(R.id.btnHudStop)

        layoutCastPlayer = findViewById(R.id.layoutCastPlayer)
        surfaceCast = findViewById(R.id.surfaceCast)
        castBufferingBadge = findViewById(R.id.castBufferingBadge)
        tvCastBufferMsg = findViewById(R.id.tvCastBufferMsg)
        castHudOverlay = findViewById(R.id.castHudOverlay)
        tvCastTitle = findViewById(R.id.tvCastTitle)
        tvCastAudioBadge = findViewById(R.id.tvCastAudioBadge)
        tvCastPos = findViewById(R.id.tvCastPos)
        pbCastTimeline = findViewById(R.id.pbCastTimeline)
        tvCastDur = findViewById(R.id.tvCastDur)
        btnCastBack10 = findViewById(R.id.btnCastBack10)
        btnCastPlayPause = findViewById(R.id.btnCastPlayPause)
        btnCastFwd10 = findViewById(R.id.btnCastFwd10)
        btnCastAspect = findViewById(R.id.btnCastAspect)
        btnCastStop = findViewById(R.id.btnCastStop)

        tvStandbyStatus = findViewById(R.id.tvStandbyStatus)
        tvTvIp = findViewById(R.id.tvTvIp)
        tvStandbyAudioRoute = findViewById(R.id.tvStandbyAudioRoute)
        tvConnectedDeviceBadge = findViewById(R.id.tvConnectedDeviceBadge)
        ivQr = findViewById(R.id.ivQr)
        btnAspectMode = findViewById(R.id.btnAspectMode)
        btnTvAbout = findViewById(R.id.btnTvAbout)
        btnOldMiracast = findViewById(R.id.btnOldMiracast)
        btnTvVault = findViewById(R.id.btnTvVault)
        btnTvRamBoost = findViewById(R.id.btnTvRamBoost)
        btnTvPhoneDrive = findViewById(R.id.btnTvPhoneDrive)
        btnToggleMiniHud = findViewById(R.id.btnToggleMiniHud)
        tvMiniStatsHud = findViewById(R.id.tvMiniStatsHud)

        layoutTvPrivacyCurtain = findViewById(R.id.layoutTvPrivacyCurtain)
        layoutTvSyncFlash = findViewById(R.id.layoutTvSyncFlash)
        layoutTvAboutModal = findViewById(R.id.layoutTvAboutModal)
        ivIgQr = findViewById(R.id.ivIgQr)
        btnCloseTvAbout = findViewById(R.id.btnCloseTvAbout)
        layoutTvPhotoViewer = findViewById(R.id.layoutTvPhotoViewer)
        ivTvPhoto = findViewById(R.id.ivTvPhoto)
        tvPhotoCaption = findViewById(R.id.tvPhotoCaption)
        btnCloseTvPhoto = findViewById(R.id.btnCloseTvPhoto)
        tvConnectToast = findViewById(R.id.tvConnectToast)
        ivTvPointer = findViewById(R.id.ivTvPointer)

        surfaceMirror.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { mirrorSurfaceReady = true }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { mirrorSurfaceReady = true }
            override fun surfaceDestroyed(holder: SurfaceHolder) { mirrorSurfaceReady = false }
        })

        discoveryServer = MirrorDiscoveryServer(this)
        videoReceiver = UdpVideoReceiver(
            syncClock = syncClock,
            surfaceProvider = { provideMirrorSurface() },
            listener = this
        )
        audioReceiver = UdpAudioReceiver(syncClock)
        videoCastController = VideoCastController(
            context = this,
            surfaceProvider = { surfaceCast },
            listener = this
        )
        controlServer = TvControlServer(this)
        httpCompanionServer = TvHttpCompanionServer(
            context = this,
            callback = this,
            statusProvider = { buildWebStatusJson() },
            onFileUploaded = { kind, file -> handleUploadedFile(kind, file) }
        )

        setupControls()
        startAmbientStandbyAnim()
        discoveryServer.start()
        videoReceiver.start()
        audioReceiver.start()
        controlServer.start()
        httpCompanionServer.start()

        bgExecutor.execute {
            val igQr = QrGenerator.generate(AuraProtocol.INSTAGRAM_URL, 260)
            if (igQr != null) {
                mainHandler.post { if (!isFinishing && !isDestroyed) ivIgQr.setImageBitmap(igQr) }
            }
        }
    }

    private fun startAmbientStandbyAnim() {
        ambientAnimator?.cancel()
        ambientAnimator = ObjectAnimator.ofFloat(viewAmbientGlow, View.ALPHA, 0.08f, 0.24f).apply {
            duration = 4200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun setAmbientRunning(run: Boolean) {
        if (run) {
            if (ambientAnimator?.isPaused == true) ambientAnimator?.resume()
        } else {
            if (ambientAnimator?.isRunning == true) ambientAnimator?.pause()
        }
    }

    private fun showTopToast(msg: String) {
        tvConnectToast.text = msg
        animatePanelVisible(tvConnectToast, true)
        mainHandler.removeCallbacks(hideToastRunnable)
        mainHandler.postDelayed({ animatePanelVisible(tvConnectToast, false) }, 2400L)
    }

    private fun animatePanelVisible(panel: View, show: Boolean) {
        panel.animate().cancel()
        if (show) {
            if (panel.visibility != View.VISIBLE) {
                panel.alpha = 0f
                panel.translationY = 12f
                panel.visibility = View.VISIBLE
            }
            panel.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
        } else if (panel.visibility == View.VISIBLE) {
            panel.animate()
                .alpha(0f)
                .setDuration(150L)
                .withEndAction {
                    panel.visibility = View.GONE
                    panel.alpha = 1f
                    panel.translationY = 0f
                }
                .start()
        }
    }

    private fun buildWebStatusJson(): JSONObject {
        val snap = videoCastController.getSnapshotSync()
        val stats = TvDeviceStats.readStats(this)
        val canInstall = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
        return JSONObject().apply {
            put("ok", true)
            put("app", AuraProtocol.BRAND_NAME)
            put("tvName", discoveryServer.getFriendlyTvName())
            put("ip", discoveryServer.getLocalIpAddress() ?: "")
            put("network", discoveryServer.getNetworkName())
            put("httpPort", AuraProtocol.TV_HTTP_PORT)
            put("audioRoute", currentAudioRoute)
            put("audioLabel", AuraProtocol.routeLabel(currentAudioRoute))
            put("fillMode", fillMode)
            put("mirrorActive", layoutLiveStream.visibility == View.VISIBLE)
            put("privacyActive", layoutTvPrivacyCurtain.visibility == View.VISIBLE)
            put("storageFreeMb", stats.freeMb)
            put("storageTotalMb", stats.totalMb)
            put("ramFreeMb", stats.freeRamMb)
            put("ramTotalMb", stats.totalRamMb)
            put("accessibilityEnabled", TvTouchAccessibilityService.instance != null)
            put("lowLatencyMode", lowLatencyMode)
            put("canInstallApks", canInstall)
            put("connectedPhoneName", connectedPhoneName)
            put("connectedPhoneIp", connectedPhoneIp)
            put("browsers", JSONArray(TvDeviceStats.getInstalledBrowsers(this@TvMainActivity)))
            put("cast", JSONObject(snap.toJsonString()))
        }
    }

    private fun provideMirrorSurface(): Surface? {
        if (videoCastController.isActive) {
            videoCastController.stopQuietly()
            runOnUiThread {
                layoutCastPlayer.visibility = View.GONE
                castBufferingBadge.visibility = View.GONE
            }
        }
        if (!mirrorSurfaceReady) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    setAmbientRunning(false)
                    layoutTvAboutModal.visibility = View.GONE
                    layoutStandby.visibility = View.GONE
                    layoutCastPlayer.visibility = View.GONE
                    layoutLiveStream.visibility = View.VISIBLE
                    showTopToast("Screen Mirror Connected")
                }
            }
            for (i in 1..40) {
                if (mirrorSurfaceReady && surfaceMirror.holder.surface?.isValid == true) break
                try {
                    Thread.sleep(25)
                } catch (_: InterruptedException) {
                    return null
                }
            }
        }
        return surfaceMirror.holder.surface?.takeIf { it.isValid }
    }

    private fun styleFocusAwareButton(btn: Button, normalHex: String) {
        val focusSpring = OvershootInterpolator(1.3f)
        btn.setTextColor(Color.parseColor(normalHex))
        btn.setOnFocusChangeListener { v, hasFocus ->
            (v as Button).setTextColor(
                if (hasFocus) Color.parseColor("#0A0A0D") else Color.parseColor(normalHex)
            )
            v.animate().cancel()
            v.animate()
                .scaleX(if (hasFocus) 1.06f else 1.0f)
                .scaleY(if (hasFocus) 1.06f else 1.0f)
                .setDuration(140L)
                .setInterpolator(focusSpring)
                .start()
        }
    }

    private fun setupControls() {
        styleFocusAwareButton(btnAspectMode, "#F5F2EB")
        styleFocusAwareButton(btnTvAbout, "#DFBA62")
        styleFocusAwareButton(btnOldMiracast, "#ADA89E")
        styleFocusAwareButton(btnHudAspect, "#F5F2EB")
        styleFocusAwareButton(btnHudStop, "#E05260")
        styleFocusAwareButton(btnCastBack10, "#F5F2EB")
        styleFocusAwareButton(btnCastPlayPause, "#DFBA62")
        styleFocusAwareButton(btnCastFwd10, "#F5F2EB")
        styleFocusAwareButton(btnCastAspect, "#F5F2EB")
        styleFocusAwareButton(btnCastStop, "#E05260")
        styleFocusAwareButton(btnCloseTvAbout, "#F5F2EB")
        styleFocusAwareButton(btnCloseTvPhoto, "#E05260")
        styleFocusAwareButton(btnTvVault, "#E5B95C")
        styleFocusAwareButton(btnTvRamBoost, "#2ECC8F")
        styleFocusAwareButton(btnTvPhoneDrive, "#FF4D2E")
        styleFocusAwareButton(btnToggleMiniHud, "#ACA69E")

        btnTvVault.setOnClickListener {
            startActivity(Intent(this, TvVaultActivity::class.java))
        }
        btnTvRamBoost.setOnClickListener { onTvSpeedup() }
        btnTvPhoneDrive.setOnClickListener {
            val url = lastPhoneDriveUrl.ifBlank {
                if (connectedPhoneIp.isNotBlank()) "http://$connectedPhoneIp:${AuraProtocol.CAST_HTTP_PORT}" else ""
            }
            startActivity(
                Intent(this, TvPhoneDriveActivity::class.java)
                    .putExtra(TvPhoneDriveActivity.EXTRA_DRIVE_URL, url)
            )
        }
        btnToggleMiniHud.setOnClickListener {
            miniHudEnabled = !miniHudEnabled
            btnToggleMiniHud.text = if (miniHudEnabled) "HUD: On" else "HUD: Off"
            tvMiniStatsHud.visibility = if (miniHudEnabled) View.VISIBLE else View.GONE
            if (miniHudEnabled) updateMiniHud()
        }

        btnCloseTvPhoto.setOnClickListener { closePhotoViewer() }

        btnAspectMode.setOnClickListener { toggleAspectMode() }
        btnHudAspect.setOnClickListener {
            toggleAspectMode()
            scheduleMirrorHudHide()
        }
        btnHudStop.setOnClickListener { returnToStandby() }
        btnOldMiracast.setOnClickListener { launchOriginalMiracast() }

        btnTvAbout.setOnClickListener {
            layoutTvAboutModal.visibility = View.VISIBLE
            btnCloseTvAbout.post { btnCloseTvAbout.requestFocus() }
        }
        btnCloseTvAbout.setOnClickListener {
            layoutTvAboutModal.visibility = View.GONE
            btnTvAbout.post { btnTvAbout.requestFocus() }
        }

        btnCastBack10.setOnClickListener {
            videoCastController.seekRelative(-10_000L)
            scheduleCastHudHide()
        }
        btnCastFwd10.setOnClickListener {
            videoCastController.seekRelative(10_000L)
            scheduleCastHudHide()
        }
        btnCastPlayPause.setOnClickListener {
            videoCastController.togglePlayPause()
            scheduleCastHudHide()
        }
        btnCastAspect.setOnClickListener {
            toggleAspectMode()
            scheduleCastHudHide()
        }
        btnCastStop.setOnClickListener {
            videoCastController.stop()
        }
    }

    private fun toggleAspectMode() = applyAspect(!fillMode)

    private fun applyAspect(fill: Boolean) {
        fillMode = fill
        val label = if (fillMode) "Fill" else "Fit"
        btnAspectMode.text = "Screen: $label"
        btnCastAspect.text = "Screen: $label"
        btnHudAspect.text = label
        if (layoutLiveStream.visibility == View.VISIBLE) {
            applySurfaceSize(surfaceMirror, layoutLiveStream, videoWidth, videoHeight)
        }
        if (layoutCastPlayer.visibility == View.VISIBLE) {
            applySurfaceSize(surfaceCast, layoutCastPlayer, castWidth, castHeight)
        }
    }

    private fun launchOriginalMiracast() {
        val intents = listOf(
            Intent().setComponent(
                ComponentName("com.hisilicon.miracast", "com.hisilicon.miracast.activity.WelcomeActivity")
            ),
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
        Toast.makeText(this, "TV Miracast not available", Toast.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        mainHandler.removeCallbacks(ipRefreshRunnable)
        mainHandler.post(ipRefreshRunnable)
    }

    override fun onStop() {
        super.onStop()
        mainHandler.removeCallbacks(ipRefreshRunnable)
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
        ambientAnimator?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        videoCastController.release()
        httpCompanionServer.stop()
        controlServer.stop()
        videoReceiver.stop()
        audioReceiver.stop()
        discoveryServer.stop()
        bgExecutor.shutdownNow()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    private fun refreshConnectionCard() {
        bgExecutor.execute {
            val ip = discoveryServer.getLocalIpAddress()
            val net = discoveryServer.getNetworkName()
            val tvName = discoveryServer.getFriendlyTvName()
            val stats = TvDeviceStats.readStats(this)
            mainHandler.post {
                if (!isFinishing && !isDestroyed && miniHudEnabled) {
                    tvMiniStatsHud.text = "RAM: ${stats.freeRamMb} MB Free  •  Storage: ${stats.freeMb} MB Free"
                }
            }
            val key = "${ip ?: "none"}|$net|$tvName|$connectedPhoneName"
            if (key == lastShownKey) return@execute
            lastShownKey = key
            val qrBmp = ip?.let { QrGenerator.generate("auramirror://$it:${AuraProtocol.DISCOVERY_PORT}", 300) }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                tvTvIp.text = tvName
                tvStandbyStatus.text = when {
                    connectedPhoneName.isNotBlank() -> "Connected to $connectedPhoneName"
                    ip != null -> "Ready on $net"
                    else -> "Connect Wi-Fi or Hotspot"
                }
                if (qrBmp != null) ivQr.setImageBitmap(qrBmp)
            }
        }
    }

    // --- UDP Screen Mirror callbacks ---

    override fun onVideoConfigured(width: Int, height: Int) {
        videoWidth = width
        videoHeight = height
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            setAmbientRunning(false)
            bringToFrontIfNeeded()
            layoutTvAboutModal.visibility = View.GONE
            layoutStandby.visibility = View.GONE
            layoutCastPlayer.visibility = View.GONE
            layoutLiveStream.visibility = View.VISIBLE
            applySurfaceSize(surfaceMirror, layoutLiveStream, width, height)
            hudOverlay.visibility = View.VISIBLE
            scheduleMirrorHudHide()
        }
    }

    override fun onVideoStats(fps: Int, kbps: Int, drops: Int, lagMs: Long) {
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            tvLiveStats.text = "Live Mirror • Sound: ${AuraProtocol.routeLabel(currentAudioRoute)}"
        }
    }

    override fun onStreamStopped() {
        mainHandler.post {
            if (!isFinishing && !isDestroyed && !videoCastController.isActive) {
                layoutTvPrivacyCurtain.visibility = View.GONE
                returnToStandby()
            }
        }
    }

    // --- Video Cast Controller callbacks ---

    override fun onCastStateChanged(snapshot: VideoCastController.CastSnapshot) {
        bgExecutor.execute { controlServer.sendCastSnapshot(snapshot) }
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            if (layoutCastPlayer.visibility != View.VISIBLE && videoCastController.isActive) {
                setAmbientRunning(false)
                layoutTvPrivacyCurtain.visibility = View.GONE
                layoutTvAboutModal.visibility = View.GONE
                layoutStandby.visibility = View.GONE
                layoutLiveStream.visibility = View.GONE
                layoutCastPlayer.visibility = View.VISIBLE
            }
            tvCastTitle.text = snapshot.title
            tvCastAudioBadge.text = "Sound: ${AuraProtocol.routeLabel(snapshot.audioRoute)}"
            tvCastPos.text = formatTime(snapshot.posMs)
            tvCastDur.text = if (snapshot.durMs > 0L) {
                val rem = (snapshot.durMs - snapshot.posMs).coerceAtLeast(0L)
                "${formatTime(snapshot.durMs)} (-${formatTime(rem)})"
            } else "00:00"
            pbCastTimeline.progress = if (snapshot.durMs > 0L) {
                ((snapshot.posMs * 1000L) / snapshot.durMs).toInt().coerceIn(0, 1000)
            } else 0

            btnCastPlayPause.text = if (snapshot.state == "playing") "Pause" else "Play"

            when (snapshot.state) {
                "buffering" -> {
                    tvCastBufferMsg.text = "Loading..."
                    castBufferingBadge.visibility = View.VISIBLE
                }
                "error" -> {
                    tvCastBufferMsg.text = "Unable to play video"
                    castBufferingBadge.visibility = View.VISIBLE
                    castHudOverlay.visibility = View.VISIBLE
                }
                else -> {
                    castBufferingBadge.visibility = View.GONE
                }
            }
        }
    }

    override fun onCastVideoSizeChanged(width: Int, height: Int) {
        castWidth = width
        castHeight = height
        mainHandler.post {
            if (!isFinishing && !isDestroyed && layoutCastPlayer.visibility == View.VISIBLE) {
                applySurfaceSize(surfaceCast, layoutCastPlayer, width, height)
            }
        }
    }

    override fun onCastEndedOrStopped() {
        mainHandler.post {
            if (!isFinishing && !isDestroyed) {
                mainHandler.removeCallbacks(hideCastHudRunnable)
                castHudOverlay.visibility = View.GONE
                castBufferingBadge.visibility = View.GONE
                layoutCastPlayer.visibility = View.GONE
                if (layoutLiveStream.visibility != View.VISIBLE) {
                    layoutStandby.visibility = View.VISIBLE
                    setAmbientRunning(true)
                    btnAspectMode.post { btnAspectMode.requestFocus() }
                }
            }
        }
    }

    // --- TvControlServer callbacks ---

    override fun onCastPlay(url: String, title: String, audioRoute: Int, posMs: Long, headers: Map<String, String>) {
        currentAudioRoute = audioRoute
        bgExecutor.execute {
            if (TvDeviceStats.readStats(this).freeRamMb < 140L) {
                TvMemoryGuard.boostMemory(this)
            }
        }
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            setAmbientRunning(false)
            bringToFrontIfNeeded()
            layoutTvPrivacyCurtain.visibility = View.GONE
            tvStandbyAudioRoute.text = "Sound: ${AuraProtocol.routeLabel(audioRoute)}"
            videoReceiver.disconnectAndReset()
            layoutTvAboutModal.visibility = View.GONE
            layoutStandby.visibility = View.GONE
            layoutLiveStream.visibility = View.GONE
            layoutCastPlayer.visibility = View.VISIBLE
            castHudOverlay.visibility = View.VISIBLE
            showTopToast("Playing on TV: $title")
            scheduleCastHudHide()
            videoCastController.play(url, title, audioRoute, posMs, headers)
        }
    }

    override fun onCastPause() = videoCastController.pause()
    override fun onCastResume() = videoCastController.resume()
    override fun onCastSeek(posMs: Long) = videoCastController.seekTo(posMs)
    override fun onCastStop() = videoCastController.stop()

    override fun onAudioRouteChanged(route: Int) {
        currentAudioRoute = route
        audioReceiver.setAudioRoute(route)
        videoCastController.setAudioRoute(route)
        mainHandler.post {
            tvStandbyAudioRoute.text = "Sound: ${AuraProtocol.routeLabel(route)}"
            tvCastAudioBadge.text = "Sound: ${AuraProtocol.routeLabel(route)}"
            showTopToast("Sound Output: ${AuraProtocol.routeLabel(route)}")
        }
    }

    override fun onAspectChanged(fill: Boolean) {
        mainHandler.post { applyAspect(fill) }
    }

    override fun onPrivacyChanged(enabled: Boolean) {
        mainHandler.post {
            animatePanelVisible(layoutTvPrivacyCurtain, enabled)
            if (enabled) showTopToast("Mirror Paused")
        }
    }

    override fun onSyncBeep() {
        SyncToneHelper.playBeepAsync()
        mainHandler.post {
            layoutTvSyncFlash.visibility = View.VISIBLE
            mainHandler.removeCallbacks(hideSyncFlashRunnable)
            mainHandler.postDelayed(hideSyncFlashRunnable, 350L)
        }
    }

    override fun onMouseMove(dxNorm: Float, dyNorm: Float) {
        mainHandler.post {
            val w = tvRootFrame.width.takeIf { it > 0 }?.toFloat() ?: 1280f
            val h = tvRootFrame.height.takeIf { it > 0 }?.toFloat() ?: 720f
            pointerX = (pointerX + dxNorm * w).coerceIn(0f, w - 28f)
            pointerY = (pointerY + dyNorm * h).coerceIn(0f, h - 28f)
            ivTvPointer.x = pointerX
            ivTvPointer.y = pointerY
            ivTvPointer.visibility = View.VISIBLE
            mainHandler.removeCallbacks(hidePointerRunnable)
            mainHandler.postDelayed(hidePointerRunnable, 5000L)
        }
    }

    override fun onMouseClick() {
        mainHandler.post {
            ivTvPointer.visibility = View.VISIBLE
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, pointerX + 4f, pointerY + 4f, 0)
            val up = MotionEvent.obtain(now, now + 30L, MotionEvent.ACTION_UP, pointerX + 4f, pointerY + 4f, 0)
            window.decorView.dispatchTouchEvent(down)
            window.decorView.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
            mainHandler.removeCallbacks(hidePointerRunnable)
            mainHandler.postDelayed(hidePointerRunnable, 5000L)
        }
    }

    override fun onVolumePct(pct: Int) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((pct.coerceIn(0, 100) / 100f) * max).toInt()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        } catch (_: Exception) {
        }
    }

    override fun onRemoteNav(key: String) {
        mainHandler.post {
            when (key) {
                "vol_up" -> { adjustTvVolume(AudioManager.ADJUST_RAISE); return@post }
                "vol_down" -> { adjustTvVolume(AudioManager.ADJUST_LOWER); return@post }
                "aspect" -> { toggleAspectMode(); return@post }
            }

            val svc = TvTouchAccessibilityService.instance
            if (svc != null) {
                svc.performNavDirection(key)
            }
        }
    }

    private fun dispatchLocalDpad(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        window.decorView.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        window.decorView.dispatchKeyEvent(KeyEvent(now, now + 25L, KeyEvent.ACTION_UP, keyCode, 0))
    }

    override fun onPollCastSnapshot(): VideoCastController.CastSnapshot =
        videoCastController.getSnapshotSync()

    override fun onTouchTap(xNorm: Float, yNorm: Float) {
        if (hasWindowFocus()) {
            mainHandler.post {
                val w = window.decorView.width.takeIf { it > 0 }?.toFloat() ?: 1280f
                val h = window.decorView.height.takeIf { it > 0 }?.toFloat() ?: 720f
                val x = (xNorm.coerceIn(0f, 1f) * w).coerceIn(1f, w - 2f)
                val y = (yNorm.coerceIn(0f, 1f) * h).coerceIn(1f, h - 2f)
                val now = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
                val up = MotionEvent.obtain(now, now + 45L, MotionEvent.ACTION_UP, x, y, 0)
                window.decorView.dispatchTouchEvent(down)
                window.decorView.dispatchTouchEvent(up)
                down.recycle()
                up.recycle()
            }
            return
        }
        TvTouchAccessibilityService.instance?.performTapNorm(xNorm, yNorm)
    }

    override fun onTouchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        TvTouchAccessibilityService.instance?.performSwipeNorm(x1, y1, x2, y2, durationMs)
    }

    override fun onTypeText(text: String) {
        if (text.isEmpty()) return
        TvClipboardVault.saveEntry(this, text)
        val svc = TvTouchAccessibilityService.instance
        if (svc != null && svc.typeIntoFocusedField(text)) {
            return
        }
        runOnUiThread { showTopToast("Saved to Clipboard Vault: $text") }
    }

    override fun onGlobalNav(key: String) {
        val svc = TvTouchAccessibilityService.instance ?: return
        when (key) {
            "back" -> svc.triggerGlobal(AccessibilityService.GLOBAL_ACTION_BACK)
            "home" -> svc.triggerGlobal(AccessibilityService.GLOBAL_ACTION_HOME)
            "recents" -> svc.triggerGlobal(AccessibilityService.GLOBAL_ACTION_RECENTS)
        }
    }

    override fun onLaunchApp(pkg: String) {
        runOnUiThread {
            try {
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                    showTopToast("Launching App")
                } else {
                    showTopToast("App Not Found")
                }
            } catch (_: Exception) {
                showTopToast("Unable to Launch App")
            }
        }
    }

    override fun onRequestPermission(perm: String) {
        runOnUiThread {
            when (perm) {
                "accessibility" -> {
                    try {
                        startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        showTopToast("Enable Mirror BY RAHUL Touch Control")
                    } catch (_: Exception) {
                        showTopToast("Open TV Accessibility Settings")
                    }
                }
                "install" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        try {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:$packageName")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            showTopToast("Allow App Installs")
                        } catch (_: Exception) {
                        }
                    }
                }
                "storage" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        requestPermissions(
                            arrayOf(
                                android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                android.Manifest.permission.READ_EXTERNAL_STORAGE
                            ),
                            REQ_STORAGE_PERM
                        )
                    }
                }
            }
        }
    }

    override fun onClosePhotoViewer() {
        runOnUiThread { closePhotoViewer() }
    }

    override fun onPhoneConnected(phoneName: String, phoneIp: String, via: String) {
        connectedPhoneName = phoneName.ifBlank { "Phone" }
        connectedPhoneIp = phoneIp
        if (lastPhoneDriveUrl.isBlank()) {
            lastPhoneDriveUrl = "http://$phoneIp:${AuraProtocol.CAST_HTTP_PORT}"
        }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            tvConnectedDeviceBadge.text = "Connected: $connectedPhoneName ($via)"
            tvConnectedDeviceBadge.visibility = View.VISIBLE
            tvStandbyStatus.text = "Connected to $connectedPhoneName"
            showTopToast("Connected: $connectedPhoneName")
        }
    }

    override fun onLowLatencyMode(enabled: Boolean) {
        lowLatencyMode = enabled
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (enabled) {
                ambientAnimator?.cancel()
                viewAmbientGlow.visibility = View.GONE
                showTopToast("Game Ultra-Low Latency Active")
            } else {
                viewAmbientGlow.visibility = View.VISIBLE
                startAmbientStandbyAnim()
                showTopToast("Standard Cinema Mode")
            }
        }
    }

    override fun onTvSpeedup() {
        bgExecutor.execute {
            val res = TvMemoryGuard.boostMemory(this)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                updateMiniHud()
                showTopToast("1-Tap Speedup: ${res.afterFreeMb} MB Free (+${res.reclaimedMb} MB)")
            }
        }
    }

    override fun onOpenPhoneDrive(driveUrl: String) {
        lastPhoneDriveUrl = driveUrl
        runOnUiThread {
            startActivity(
                Intent(this, TvPhoneDriveActivity::class.java)
                    .putExtra(TvPhoneDriveActivity.EXTRA_DRIVE_URL, driveUrl)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    override fun onDownloadUrlOnTv(url: String, filename: String, mimeType: String, userAgent: String) {
        runOnUiThread {
            val stats = TvDeviceStats.readStats(this)
            if (stats.freeMb < 120L) {
                showTopToast("TV Storage Low (${stats.freeMb} MB Free)")
                return@runOnUiThread
            }
            try {
                val req = android.app.DownloadManager.Request(Uri.parse(url)).apply {
                    setTitle(filename)
                    setDescription("Mirror BY RAHUL TV Download")
                    setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, filename)
                    if (userAgent.isNotBlank()) addRequestHeader("User-Agent", userAgent)
                    if (mimeType.isNotBlank()) setMimeType(mimeType)
                }
                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                dm.enqueue(req)
                showTopToast("Downloading on TV: $filename")
            } catch (_: Exception) {
                showTopToast("Storage permission needed on TV")
            }
        }
    }

    private fun updateMiniHud() {
        bgExecutor.execute {
            val stats = TvDeviceStats.readStats(this)
            mainHandler.post {
                if (!isFinishing && !isDestroyed && miniHudEnabled) {
                    tvMiniStatsHud.text = "RAM: ${stats.freeRamMb} MB Free  •  Storage: ${stats.freeMb} MB Free"
                }
            }
        }
    }

    private fun closePhotoViewer() {
        layoutTvPhotoViewer.visibility = View.GONE
        ivTvPhoto.setImageDrawable(null)
    }

    private fun handleUploadedFile(kind: String, file: File) {
        when (kind) {
            "apk" -> {
                runOnUiThread {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                        onRequestPermission("install")
                        return@runOnUiThread
                    }
                    try {
                        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(intent)
                        showTopToast("Installing ${file.name}")
                    } catch (_: Exception) {
                        showTopToast("Saved APK: ${file.name}")
                    }
                }
            }
            "image" -> {
                bgExecutor.execute {
                    val bmp = decodeSampledBitmap(file, 1920, 1080)
                    mainHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        if (bmp != null) {
                            bringToFrontIfNeeded()
                            ivTvPhoto.setImageBitmap(bmp)
                            tvPhotoCaption.text = file.name
                            layoutTvPhotoViewer.visibility = View.VISIBLE
                            btnCloseTvPhoto.post { btnCloseTvPhoto.requestFocus() }
                        } else {
                            showTopToast("Unable to open image")
                        }
                    }
                }
            }
            else -> runOnUiThread { showTopToast("Saved to Downloads: ${file.name}") }
        }
    }

    private fun decodeSampledBitmap(file: File, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var inSampleSize = 1
            if (opts.outHeight > reqH || opts.outWidth > reqW) {
                val halfH = opts.outHeight / 2
                val halfW = opts.outWidth / 2
                while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                    inSampleSize *= 2
                }
            }
            BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }.let { BitmapFactory.decodeFile(file.absolutePath, it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun adjustTvVolume(dir: Int) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        } catch (_: Exception) {
        }
    }

    private fun bringToFrontIfNeeded() {
        if (!hasWindowFocus()) {
            try {
                startActivity(
                    Intent(this, TvMainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun returnToStandby() {
        mainHandler.removeCallbacks(hideMirrorHudRunnable)
        mainHandler.removeCallbacks(hideCastHudRunnable)
        layoutTvPrivacyCurtain.visibility = View.GONE
        hudOverlay.visibility = View.GONE
        layoutLiveStream.visibility = View.GONE
        castHudOverlay.visibility = View.GONE
        layoutCastPlayer.visibility = View.GONE
        layoutStandby.visibility = View.VISIBLE
        setAmbientRunning(true)
        videoReceiver.disconnectAndReset()
        videoCastController.stopQuietly()
        tvStandbyStatus.text = "Ready to Connect"
        btnAspectMode.post { btnAspectMode.requestFocus() }
    }

    private fun applySurfaceSize(sv: SurfaceView, container: FrameLayout, vw: Int, vh: Int) {
        val cw = container.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val ch = container.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val scale = if (fillMode) {
            maxOf(cw.toFloat() / vw, ch.toFloat() / vh)
        } else {
            minOf(cw.toFloat() / vw, ch.toFloat() / vh)
        }
        val tw = (vw * scale).toInt().coerceAtLeast(100)
        val th = (vh * scale).toInt().coerceAtLeast(100)
        sv.layoutParams = FrameLayout.LayoutParams(tw, th, Gravity.CENTER)
    }

    private fun scheduleMirrorHudHide() {
        mainHandler.removeCallbacks(hideMirrorHudRunnable)
        mainHandler.postDelayed(hideMirrorHudRunnable, 4000L)
    }

    private fun scheduleCastHudHide() {
        mainHandler.removeCallbacks(hideCastHudRunnable)
        mainHandler.postDelayed(hideCastHudRunnable, 5000L)
    }

    private fun formatTime(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (layoutCastPlayer.visibility == View.VISIBLE) {
                if (castHudOverlay.visibility != View.VISIBLE &&
                    (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_INFO ||
                        code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
                        code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)
                ) {
                    castHudOverlay.visibility = View.VISIBLE
                    btnCastPlayPause.post { btnCastPlayPause.requestFocus() }
                    scheduleCastHudHide()
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT) videoCastController.seekRelative(-10_000L)
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT) videoCastController.seekRelative(10_000L)
                    if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) videoCastController.togglePlayPause()
                    return true
                } else {
                    scheduleCastHudHide()
                }
            } else if (layoutLiveStream.visibility == View.VISIBLE &&
                hudOverlay.visibility != View.VISIBLE &&
                (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_INFO ||
                    code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
            ) {
                hudOverlay.visibility = View.VISIBLE
                btnHudAspect.post { btnHudAspect.requestFocus() }
                scheduleMirrorHudHide()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            layoutTvPhotoViewer.visibility == View.VISIBLE -> closePhotoViewer()
            layoutTvPrivacyCurtain.visibility == View.VISIBLE -> layoutTvPrivacyCurtain.visibility = View.GONE
            layoutTvAboutModal.visibility == View.VISIBLE -> layoutTvAboutModal.visibility = View.GONE
            layoutCastPlayer.visibility == View.VISIBLE -> {
                if (castHudOverlay.visibility == View.VISIBLE) {
                    castHudOverlay.visibility = View.GONE
                } else {
                    videoCastController.stop()
                }
            }
            layoutLiveStream.visibility == View.VISIBLE -> {
                if (hudOverlay.visibility == View.VISIBLE) {
                    hudOverlay.visibility = View.GONE
                } else {
                    returnToStandby()
                }
            }
            else -> super.onBackPressed()
        }
    }

    private fun applyImmersiveMode() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }
}
