package com.aura.mirror.phone

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.aura.mirror.phone.ui.MirrorPhoneApp
import com.aura.mirror.phone.ui.MirrorPhoneTheme
import com.aura.mirror.phone.ui.PhoneUiCallbacks
import com.aura.mirror.phone.ui.PhoneUiState
import com.aura.mirror.protocol.AuraProtocol
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

@UnstableApi
class PhoneMainActivity : AppCompatActivity(), PhoneUiCallbacks {

    companion object {
        private const val REQ_MEDIA_PROJECTION = 5001
        private const val REQ_AUDIO_PERM = 5002
        private const val REQ_PICK_VIDEO = 5003
        private const val REQ_GALLERY_PERM = 5004
        private const val PREF_NAME = "aura_mirror_phone_prefs"
        private const val KEY_LAST_IP = "last_tv_ip"
        private const val KEY_LAST_NAME = "last_tv_name"
        private const val KEY_AUDIO_ROUTE = "audio_route"
        private const val KEY_CAST_URL = "last_cast_url"
        private const val KEY_WELCOME_DONE = "welcome_done"
        private const val KEY_FILL_ASPECT = "remote_fill_aspect"
    }

    private val bgExec = Executors.newSingleThreadExecutor()
    private lateinit var tvFinder: TvFinder
    private var uiState by mutableStateOf(PhoneUiState())
    private val phoneDriveServer by lazy { LocalMediaHttpServer(this) }
    private var pendingQuickSendKind = "file"

    private val driveFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        bgExec.execute {
            val hosted = phoneDriveServer.addDriveUri(uri)
            runOnUiThread {
                if (hosted != null) {
                    uiState = uiState.copy(phoneDriveFiles = LocalMediaHttpServer.sharedDriveItems.values.toList())
                    Toast.makeText(this, "Added to Phone Drive: ${hosted.displayName}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Unable to read selected file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val voiceMicLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                val ip = resolveTargetIp()
                if (ip.isNotEmpty()) {
                    PhoneControlClient.sendTypeTextAsync(ip, spoken)
                    Toast.makeText(this, "Sent to TV: $spoken", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val quickSendPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ip = requireTvIp() ?: return@registerForActivityResult
        val kind = pendingQuickSendKind
        uiState = uiState.copy(uploadProgress = 0, uploadStatus = "Sending to TV…")
        PhoneControlClient.uploadFileToTvAsync(
            tvIp = ip,
            context = this,
            uri = uri,
            kind = kind,
            onProgress = { pct ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) uiState = uiState.copy(uploadProgress = pct)
                }
            },
            onDone = { ok, msg ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        uiState = uiState.copy(uploadProgress = null, uploadStatus = msg)
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        if (ok) onRefreshTvStats()
                    }
                }
            }
        )
    }

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents?.trim() ?: return@registerForActivityResult
        if (raw.startsWith("auramirror://", ignoreCase = true)) {
            val ip = raw.removePrefix("auramirror://").substringBefore(":").trim()
            if (ip.isNotEmpty()) {
                val label = VideoGalleryHelper.getTvNickname(this, ip, "Paired TV")
                connectConfirmedTv(ip, label, "QR Pair")
                Toast.makeText(this, "Connected to $label", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Not a Mirror BY RAHUL QR code", Toast.LENGTH_SHORT).show()
        }
    }

    private val mirrorReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val active = intent?.getBooleanExtra("streaming", false) ?: false
            val friendly = if (active) {
                "Sharing screen to ${uiState.selectedTvName.ifBlank { "TV" }}"
            } else {
                val raw = intent?.getStringExtra("status") ?: ""
                if (raw.contains("error", ignoreCase = true)) raw else "Ready to share screen"
            }
            uiState = uiState.copy(
                isMirroring = active,
                mirrorStatus = friendly,
                phoneBlackout = if (active) uiState.phoneBlackout else false
            )
            if (!active) applyScreenBrightness(false)
        }
    }

    private val castReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val snap = CastSessionService.Snapshot(
                active = intent.getBooleanExtra("active", false),
                state = intent.getStringExtra("state") ?: "idle",
                posMs = intent.getLongExtra("posMs", 0L),
                durMs = intent.getLongExtra("durMs", 0L),
                title = intent.getStringExtra("title") ?: "",
                audioRoute = intent.getIntExtra("audioRoute", uiState.audioRoute),
                syncOffsetMs = intent.getLongExtra("syncOffsetMs", uiState.syncOffsetMs),
                sourceInfo = intent.getStringExtra("sourceInfo") ?: "",
                error = intent.getStringExtra("error") ?: "",
                queueCount = intent.getIntExtra("queueCount", 0),
                sleepRemainMin = intent.getIntExtra("sleepRemainMin", 0)
            )
            uiState = uiState.copy(
                castSnapshot = snap,
                sleepMinutesPreset = if (snap.sleepRemainMin > 0) snap.sleepRemainMin else uiState.sleepMinutesPreset
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#060506")
        window.navigationBarColor = Color.parseColor("#060506")

        tvFinder = TvFinder(this)
        val prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE)
        val savedIp = prefs.getString(KEY_LAST_IP, "") ?: ""
        val savedRawName = prefs.getString(KEY_LAST_NAME, "") ?: ""
        val savedNick = if (savedIp.isNotEmpty()) {
            VideoGalleryHelper.getTvNickname(this, savedIp, savedRawName.ifBlank { "Saved TV" })
        } else ""
        val savedRoute = prefs.getInt(KEY_AUDIO_ROUTE, AuraProtocol.AUDIO_ROUTE_BOTH)
        val savedUrl = prefs.getString(KEY_CAST_URL, "") ?: ""
        val savedFill = prefs.getBoolean(KEY_FILL_ASPECT, false)
        val welcomeStep = if (!prefs.getBoolean(KEY_WELCOME_DONE, false)) 0 else null
        val alreadyActive = MirrorSenderService.isStreaming || CastSessionService.isCasting

        uiState = PhoneUiState(
            isTvConnected = alreadyActive && savedIp.isNotEmpty(),
            selectedTvIp = if (alreadyActive) savedIp else "",
            selectedTvName = if (alreadyActive) savedNick else "",
            savedTvIp = savedIp,
            savedTvName = savedNick,
            manualIpText = savedIp,
            discoveryStatus = "Tap Search Devices to scan Wi-Fi & Hotspot",
            audioRoute = savedRoute,
            castUrlInput = savedUrl,
            isMirroring = MirrorSenderService.isStreaming,
            mirrorStatus = if (MirrorSenderService.isStreaming) {
                "Sharing screen to ${savedNick.ifBlank { "TV" }}"
            } else "Ready to share screen",
            castSnapshot = CastSessionService.lastSnapshot,
            recentLinks = VideoGalleryHelper.getRecentLinks(this),
            remoteFillAspect = savedFill,
            welcomeStep = welcomeStep
        )

        registerReceivers()
        loadGalleryIfPermitted()
        handleShareIntent(intent)

        setContent {
            MirrorPhoneTheme {
                MirrorPhoneApp(state = uiState, callbacks = this)
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!uiState.isTvConnected && !uiState.scanning) {
            triggerDeviceSearch(silent = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        phoneDriveServer.stop()
        bgExec.shutdownNow()
        try { unregisterReceiver(mirrorReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(castReceiver) } catch (_: Exception) {}
    }

    private fun registerReceivers() {
        val f1 = IntentFilter(MirrorSenderService.ACTION_STATE)
        val f2 = IntentFilter(CastSessionService.ACTION_CAST_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mirrorReceiver, f1, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(castReceiver, f2, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(mirrorReceiver, f1)
            @Suppress("DEPRECATION")
            registerReceiver(castReceiver, f2)
        }
    }

    private fun handleShareIntent(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val ip = resolveTargetIp()
        val type = i.type ?: ""
        if (type.startsWith("video/")) {
            @Suppress("DEPRECATION")
            val uri: Uri? = i.getParcelableExtra(Intent.EXTRA_STREAM)
            if (uri != null) {
                uiState = uiState.copy(activeTab = 1)
                if (ip.isNotEmpty() && uiState.isTvConnected) {
                    castLocalUri(ip, uri)
                } else {
                    Toast.makeText(this, "Connect to your TV first, then pick the video", Toast.LENGTH_SHORT).show()
                }
            }
        } else if (type == "text/plain") {
            val shared = i.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: ""
            val url = Regex("https?://\\S+").find(shared)?.value ?: shared
            if (url.startsWith("http://") || url.startsWith("https://")) {
                uiState = uiState.copy(activeTab = 1, castUrlInput = url)
                if (ip.isNotEmpty() && uiState.isTvConnected) castWebUrl(ip, url)
            }
        }
    }

    // --- PhoneUiCallbacks ---

    override fun onSelectTab(index: Int) {
        uiState = uiState.copy(activeTab = index)
    }

    override fun onNextWelcome() {
        val cur = uiState.welcomeStep ?: return
        if (cur < 2) {
            uiState = uiState.copy(welcomeStep = cur + 1)
        } else {
            onSkipWelcome()
        }
    }

    override fun onSkipWelcome() {
        getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putBoolean(KEY_WELCOME_DONE, true).apply()
        uiState = uiState.copy(welcomeStep = null)
    }

    override fun onFindTv() = triggerDeviceSearch(silent = false)

    override fun onConnectTv(tv: DiscoveredTv) {
        val friendly = VideoGalleryHelper.getTvNickname(this, tv.ip, tv.name)
        connectConfirmedTv(tv.ip, friendly, tv.via)
    }

    override fun onReconnectSavedTv() {
        val savedIp = uiState.savedTvIp
        if (savedIp.isBlank()) return
        uiState = uiState.copy(connectingTvIp = savedIp)
        PhoneControlClient.pingTvByIpAsync(savedIp, "Saved") { hit ->
            runOnUiThread {
                uiState = uiState.copy(connectingTvIp = null)
                if (hit != null) {
                    val friendly = VideoGalleryHelper.getTvNickname(this, hit.ip, hit.name)
                    connectConfirmedTv(hit.ip, friendly, hit.via)
                } else {
                    Toast.makeText(
                        this,
                        "${uiState.savedTvName.ifBlank { "Saved TV" }} did not answer — searching nearby TVs",
                        Toast.LENGTH_SHORT
                    ).show()
                    triggerDeviceSearch(silent = false)
                }
            }
        }
    }

    override fun onConnectManualIp() {
        val manual = uiState.manualIpText.trim()
        if (manual.isEmpty()) {
            Toast.makeText(this, "Enter the TV IP address first", Toast.LENGTH_SHORT).show()
            return
        }
        uiState = uiState.copy(connectingTvIp = manual)
        PhoneControlClient.pingTvByIpAsync(manual, "Manual") { hit ->
            runOnUiThread {
                uiState = uiState.copy(connectingTvIp = null)
                if (hit != null) {
                    val friendly = VideoGalleryHelper.getTvNickname(this, hit.ip, hit.name)
                    connectConfirmedTv(hit.ip, friendly, hit.via)
                } else {
                    // Connect optimistically if ping packet filtered, while letting user know
                    val label = VideoGalleryHelper.getTvNickname(this, manual, "Smart TV")
                    connectConfirmedTv(manual, label, "Manual IP")
                    Toast.makeText(this, "Connected by IP ($label)", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDisconnectTv() {
        if (MirrorSenderService.isStreaming) {
            startService(Intent(this, MirrorSenderService::class.java).setAction(MirrorSenderService.ACTION_STOP))
        }
        if (CastSessionService.isCasting) {
            sendCastAction(CastSessionService.ACTION_STOP)
        }
        applyScreenBrightness(false)
        uiState = uiState.copy(
            isTvConnected = false,
            selectedTvIp = "",
            selectedTvName = "",
            isMirroring = false,
            phoneBlackout = false,
            privacyPaused = false,
            mirrorStatus = "Ready to share screen",
            discoveryStatus = "Disconnected • Tap Search Devices to pair another TV"
        )
        triggerDeviceSearch(silent = true)
    }

    override fun onOpenPicker() {
        uiState = uiState.copy(showPickerSheet = true)
        if (uiState.discoveredTvs.isEmpty()) triggerMultiTvScanForPicker()
    }

    override fun onClosePicker() {
        uiState = uiState.copy(showPickerSheet = false)
    }

    override fun onRescanPicker() = triggerMultiTvScanForPicker()

    override fun onSelectDiscoveredTv(tv: DiscoveredTv) {
        val friendly = VideoGalleryHelper.getTvNickname(this, tv.ip, tv.name)
        connectConfirmedTv(tv.ip, friendly, tv.via)
        uiState = uiState.copy(showPickerSheet = false)
    }

    override fun onRenameTv(ip: String, newName: String) {
        VideoGalleryHelper.setTvNickname(this, ip, newName)
        val updated = uiState.discoveredTvs.map {
            if (it.ip == ip) it.copy(name = newName) else it
        }
        uiState = uiState.copy(
            discoveredTvs = updated,
            selectedTvName = if (uiState.selectedTvIp == ip) newName else uiState.selectedTvName,
            savedTvName = if (uiState.savedTvIp == ip) newName else uiState.savedTvName
        )
        if (uiState.selectedTvIp == ip) saveLastTv(ip, newName)
    }

    override fun onManualIpChanged(ip: String) {
        uiState = uiState.copy(manualIpText = ip)
    }

    override fun onScanQr() {
        val opts = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Point camera at Quick Pair QR on TV")
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        qrLauncher.launch(opts)
    }

    override fun onConnectionMode(mode: ConnectionMode) {
        uiState = uiState.copy(connectionMode = mode)
        triggerDeviceSearch(silent = false)
    }

    override fun onOpenHotspotSettings() {
        val candidates = listOf(
            Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_WIFI_SETTINGS)
        )
        for (i in candidates) {
            try {
                if (i.resolveActivity(packageManager) != null) {
                    startActivity(i)
                    return
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onToggleMirror() {
        if (MirrorSenderService.isStreaming) {
            startService(Intent(this, MirrorSenderService::class.java).setAction(MirrorSenderService.ACTION_STOP))
            uiState = uiState.copy(isMirroring = false, mirrorStatus = "Ready to share screen", phoneBlackout = false)
            applyScreenBrightness(false)
        } else {
            beginMirrorFlow()
        }
    }

    override fun onTogglePrivacyFreeze() {
        val ip = resolveTargetIp()
        if (ip.isEmpty()) return
        val next = !uiState.privacyPaused
        PhoneControlClient.sendPrivacyAsync(ip, next)
        uiState = uiState.copy(privacyPaused = next)
    }

    override fun onSetPhoneBlackout(enabled: Boolean) {
        uiState = uiState.copy(phoneBlackout = enabled)
        applyScreenBrightness(enabled)
    }

    private fun applyScreenBrightness(blackout: Boolean) {
        val lp = window.attributes
        lp.screenBrightness = if (blackout) 0.01f else -1f
        window.attributes = lp
    }

    override fun onAudioRoute(route: Int) {
        uiState = uiState.copy(audioRoute = route)
        getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putInt(KEY_AUDIO_ROUTE, route).apply()
        val ip = resolveTargetIp()
        if (ip.isNotEmpty() && uiState.isTvConnected) PhoneControlClient.sendAudioRouteAsync(ip, route)
        if (MirrorSenderService.isStreaming) {
            startService(
                Intent(this, MirrorSenderService::class.java)
                    .setAction(MirrorSenderService.ACTION_SET_AUDIO_ROUTE)
                    .putExtra(MirrorSenderService.EXTRA_AUDIO_ROUTE, route)
            )
        }
        if (CastSessionService.isCasting) {
            sendCastAction(CastSessionService.ACTION_SET_AUDIO_ROUTE) {
                putExtra(CastSessionService.EXTRA_AUDIO_ROUTE, route)
            }
        }
    }

    override fun onSelectPreset(preset: Int) {
        uiState = when (preset) {
            0 -> uiState.copy(presetIdx = 0, qualityHd = true, fps = 30, bitrateMbps = 4)
            1 -> uiState.copy(presetIdx = 1, qualityHd = false, fps = 60, bitrateMbps = 6)
            else -> uiState.copy(presetIdx = 2, qualityHd = false, fps = 30, bitrateMbps = 3)
        }
    }

    override fun onCycleQuality() {
        uiState = uiState.copy(qualityHd = !uiState.qualityHd)
    }

    override fun onCycleFps() {
        uiState = uiState.copy(fps = if (uiState.fps == 30) 60 else 30)
    }

    override fun onCycleBitrate() {
        val next = when (uiState.bitrateMbps) {
            3 -> 4; 4 -> 6; 6 -> 8; else -> 3
        }
        uiState = uiState.copy(bitrateMbps = next)
    }

    override fun onToggleMirrorAudio() {
        uiState = uiState.copy(audioEnabled = !uiState.audioEnabled)
    }

    override fun onRequestGalleryPermission() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        ActivityCompat.requestPermissions(this, arrayOf(perm), REQ_GALLERY_PERM)
    }

    override fun onRefreshGallery() = loadGalleryIfPermitted()

    override fun onPickVideoFile() {
        val ip = requireTvIp() ?: return
        saveLastTv(ip, uiState.selectedTvName)
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
            },
            REQ_PICK_VIDEO
        )
    }

    override fun onCastLocalItem(item: VideoGalleryHelper.LocalVideoItem) {
        val ip = requireTvIp() ?: return
        castLocalUri(ip, item.uri)
    }

    override fun onCastUrlChanged(url: String) {
        uiState = uiState.copy(castUrlInput = url)
    }

    override fun onPasteUrl() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: ""
        if (clip.isNotEmpty()) {
            uiState = uiState.copy(castUrlInput = clip)
        } else {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCastWebUrl() {
        val ip = requireTvIp() ?: return
        val url = uiState.castUrlInput.trim()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(this, "Please enter a valid video link", Toast.LENGTH_SHORT).show()
            return
        }
        castWebUrl(ip, url)
    }

    override fun onEnqueueUrl() {
        val ip = requireTvIp() ?: return
        val url = uiState.castUrlInput.trim()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(this, "Enter a video link first", Toast.LENGTH_SHORT).show()
            return
        }
        VideoGalleryHelper.saveRecentLink(this, url)
        uiState = uiState.copy(recentLinks = VideoGalleryHelper.getRecentLinks(this))
        startForegroundCompat(
            Intent(this, CastSessionService::class.java).apply {
                action = CastSessionService.ACTION_ENQUEUE_URL
                putExtra(CastSessionService.EXTRA_TV_IP, ip)
                putExtra(CastSessionService.EXTRA_URL, url)
                putExtra(CastSessionService.EXTRA_AUDIO_ROUTE, uiState.audioRoute)
            }
        )
        Toast.makeText(this, "Added to Up Next", Toast.LENGTH_SHORT).show()
    }

    override fun onSelectRecentLink(link: VideoGalleryHelper.RecentLink) {
        uiState = uiState.copy(castUrlInput = link.url)
        val ip = requireTvIp() ?: return
        castWebUrl(ip, link.url)
    }

    override fun onCastSeekRelative(deltaMs: Long) {
        if (!CastSessionService.isCasting) return
        val target = (uiState.castSnapshot.posMs + deltaMs).coerceAtLeast(0L)
        sendCastAction(CastSessionService.ACTION_SEEK) { putExtra(CastSessionService.EXTRA_POS_MS, target) }
    }

    override fun onCastSeekTo(posMs: Long) {
        if (!CastSessionService.isCasting) return
        sendCastAction(CastSessionService.ACTION_SEEK) { putExtra(CastSessionService.EXTRA_POS_MS, posMs) }
    }

    override fun onCastTogglePlay() {
        if (CastSessionService.isCasting) sendCastAction(CastSessionService.ACTION_TOGGLE_PLAY)
    }

    override fun onCastStop() {
        if (CastSessionService.isCasting) sendCastAction(CastSessionService.ACTION_STOP)
    }

    override fun onCastNextQueue() {
        if (CastSessionService.isCasting) sendCastAction(CastSessionService.ACTION_NEXT_QUEUE)
    }

    override fun onToggleRemoteAspect() {
        val fill = !uiState.remoteFillAspect
        uiState = uiState.copy(remoteFillAspect = fill)
        getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putBoolean(KEY_FILL_ASPECT, fill).apply()
        val ip = resolveTargetIp()
        if (ip.isNotEmpty()) {
            PhoneControlClient.sendAspectAsync(ip, fill)
            Toast.makeText(this, if (fill) "TV Screen: Fill" else "TV Screen: Fit", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Connect TV first to apply ${if (fill) "Fill" else "Fit"}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCycleSleepTimer() {
        val next = when (uiState.sleepMinutesPreset) {
            0 -> 15; 15 -> 30; 30 -> 60; else -> 0
        }
        uiState = uiState.copy(sleepMinutesPreset = next)
        sendCastAction(CastSessionService.ACTION_SET_SLEEP) {
            putExtra(CastSessionService.EXTRA_SLEEP_MIN, next)
        }
    }

    override fun onVolumeChange(pct: Int) {
        uiState = uiState.copy(tvVolumePct = pct)
        val ip = resolveTargetIp()
        if (ip.isNotEmpty() && uiState.isTvConnected) PhoneControlClient.sendVolumePctAsync(ip, pct)
    }

    override fun onSyncBeep() {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendSyncBeepAsync(ip)
    }

    override fun onSyncOffsetChange(offsetMs: Long) {
        uiState = uiState.copy(syncOffsetMs = offsetMs)
        if (CastSessionService.isCasting) {
            sendCastAction(CastSessionService.ACTION_SET_SYNC_OFFSET) {
                putExtra(CastSessionService.EXTRA_SYNC_OFFSET_MS, offsetMs)
            }
        }
    }

    override fun onToggleTrackpadMode(trackpad: Boolean) {
        uiState = uiState.copy(trackpadMode = trackpad)
    }

    override fun onPointerMove(dxNorm: Float, dyNorm: Float) {
        val ip = resolveTargetIp()
        if (ip.isNotEmpty() && uiState.isTvConnected) PhoneControlClient.sendMouseMoveAsync(ip, dxNorm, dyNorm)
    }

    override fun onPointerClick() {
        val ip = resolveTargetIp()
        if (ip.isNotEmpty() && uiState.isTvConnected) PhoneControlClient.sendMouseClickAsync(ip)
    }

    override fun onTwoFingerBack() = onRemoteNav("back")

    override fun onRemoteNav(key: String) {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendRemoteNavAsync(ip, key)
    }

    override fun onToggleLowLatencyPreset(enabled: Boolean) {
        val ip = resolveTargetIp()
        uiState = uiState.copy(
            lowLatencyMode = enabled,
            fps = if (enabled) 60 else 30,
            bitrateMbps = if (enabled) 3 else 4
        )
        if (ip.isNotEmpty()) PhoneControlClient.sendLowLatencyAsync(ip, enabled)
        Toast.makeText(
            this,
            if (enabled) "Game Ultra-Low Latency Enabled" else "Standard Mode Restored",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onEnablePrivateNightMode() {
        onAudioRoute(AuraProtocol.AUDIO_ROUTE_PHONE)
        Toast.makeText(this, "Private Night Mode: TV Muted, Phone Audio Active", Toast.LENGTH_SHORT).show()
    }

    override fun onNightAudioBoostChange(pct: Int) {
        val clamped = pct.coerceIn(100, 200)
        uiState = uiState.copy(nightAudioBoostPct = clamped)
        if (CastSessionService.isCasting) {
            sendCastAction(CastSessionService.ACTION_SET_NIGHT_BOOST) {
                putExtra(CastSessionService.EXTRA_BOOST_PCT, clamped)
            }
        }
    }

    override fun onTriggerTvSpeedup() {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendTvSpeedupAsync(ip)
        Toast.makeText(this, "1-Tap TV Speedup sent!", Toast.LENGTH_SHORT).show()
        onRefreshTvStats()
    }

    override fun onOpenTvVault(tab: Int) {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendOpenVaultAsync(ip, tab)
        Toast.makeText(this, "Opening TV Cleaner & Vault…", Toast.LENGTH_SHORT).show()
    }

    override fun onToggleTvHud() {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendToggleHudAsync(ip)
    }

    override fun onAddPhoneDriveFile() {
        driveFilePicker.launch(arrayOf("*/*"))
    }

    override fun onOpenPhoneDriveOnTv() {
        val ip = requireTvIp() ?: return
        val baseUrl = phoneDriveServer.getDriveBaseUrl(ip)
        PhoneControlClient.sendOpenPhoneDriveAsync(ip, baseUrl)
        Toast.makeText(this, "Opening Phone Drive on TV…", Toast.LENGTH_SHORT).show()
    }

    override fun onCastDriveFile(token: String) {
        val ip = requireTvIp() ?: return
        val item = LocalMediaHttpServer.sharedDriveItems[token] ?: return
        val baseUrl = phoneDriveServer.getDriveBaseUrl(ip)
        val url = "$baseUrl/drive/file?id=${item.token}"
        if (item.mimeType.startsWith("video/", true) || item.displayName.endsWith(".mp4", true) || item.displayName.endsWith(".mkv", true)) {
            launchCastUrlService(ip, url, item.displayName, null)
            Toast.makeText(this, "Streaming ${item.displayName} from Phone Drive", Toast.LENGTH_SHORT).show()
        } else {
            PhoneControlClient.sendOpenPhoneDriveAsync(ip, baseUrl)
        }
    }

    override fun onVoiceTypeToTv() {
        if (requireTvIp() == null) return
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to type on TV…")
            }
            voiceMicLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Voice typing not supported on this phone", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onTvKeyboardChanged(text: String) {
        uiState = uiState.copy(tvKeyboardInput = text)
    }

    override fun onSendTvKeyboardText() {
        val ip = requireTvIp() ?: return
        val txt = uiState.tvKeyboardInput
        if (txt.isBlank()) return
        PhoneControlClient.sendTypeTextAsync(ip, txt)
        uiState = uiState.copy(tvKeyboardInput = "")
    }

    override fun onGlobalNav(key: String) {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendGlobalNavAsync(ip, key)
    }

    override fun onLaunchTvApp(pkg: String) {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendLaunchAppAsync(ip, pkg)
    }

    override fun onRefreshTvStats() {
        val ip = resolveTargetIp()
        if (ip.isBlank()) return
        PhoneControlClient.fetchTvStatusAndAppsAsync(ip) { snap, apps ->
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    uiState = uiState.copy(
                        tvStatus = snap ?: uiState.tvStatus,
                        tvApps = apps ?: uiState.tvApps
                    )
                }
            }
        }
    }

    override fun onRequestTvPermission(perm: String) {
        val ip = requireTvIp() ?: return
        PhoneControlClient.sendRequestPermissionAsync(ip, perm)
        Toast.makeText(this, "Check TV screen to grant permission", Toast.LENGTH_SHORT).show()
    }

    override fun onQuickSendFile(kind: String) {
        if (requireTvIp() == null) return
        pendingQuickSendKind = kind
        val mime = when (kind) {
            "apk" -> arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")
            "image" -> arrayOf("image/*")
            else -> arrayOf("*/*")
        }
        quickSendPicker.launch(mime)
    }

    override fun onOpenInstagram() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AuraProtocol.INSTAGRAM_URL)))
        } catch (_: Exception) {
            Toast.makeText(this, "Instagram: ${AuraProtocol.INSTAGRAM_HANDLE}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCopyInstagram() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Instagram", AuraProtocol.INSTAGRAM_HANDLE))
        Toast.makeText(this, "Copied ${AuraProtocol.INSTAGRAM_HANDLE}", Toast.LENGTH_SHORT).show()
    }

    override fun onShareApp() {
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Mirror BY RAHUL — Fast wireless screen mirror & background video cast for Android TV. Creator IG: ${AuraProtocol.INSTAGRAM_HANDLE}"
                    )
                },
                "Share Mirror BY RAHUL"
            )
        )
    }

    override fun onLaunchLegacyMiracast() {}

    // --- Internal Discovery & Connect Helpers ---

    private fun triggerDeviceSearch(silent: Boolean) {
        if (uiState.scanning) return
        uiState = uiState.copy(
            scanning = true,
            discoveryStatus = if (!silent) "Scanning Wi-Fi & Phone Hotspot…" else uiState.discoveryStatus
        )
        tvFinder.findAllTvs(uiState.connectionMode, stopOnFirst = false) { list ->
            val friendlyList = list.map { tv ->
                val baseName = if (tv.name.contains("TV", ignoreCase = true)) tv.name else "${tv.name} TV"
                tv.copy(name = VideoGalleryHelper.getTvNickname(this, tv.ip, baseName))
            }
            uiState = uiState.copy(
                scanning = false,
                hasSearchedOnce = true,
                discoveredTvs = friendlyList,
                discoveryStatus = if (friendlyList.isNotEmpty()) {
                    "Tap Connect on your Smart TV"
                } else {
                    "Open Mirror BY RAHUL on your TV, then tap Search Devices"
                }
            )
        }
    }

    private fun triggerMultiTvScanForPicker() {
        uiState = uiState.copy(scanning = true)
        tvFinder.findAllTvs(uiState.connectionMode, stopOnFirst = false) { list ->
            val aliased = list.map { tv ->
                val baseName = if (tv.name.contains("TV", ignoreCase = true)) tv.name else "${tv.name} TV"
                tv.copy(name = VideoGalleryHelper.getTvNickname(this, tv.ip, baseName))
            }
            uiState = uiState.copy(scanning = false, discoveredTvs = aliased)
        }
    }

    private fun connectConfirmedTv(ip: String, name: String, via: String) {
        val nick = VideoGalleryHelper.getTvNickname(this, ip, name)
        saveLastTv(ip, nick)
        uiState = uiState.copy(
            isTvConnected = true,
            selectedTvIp = ip,
            selectedTvName = nick,
            selectedVia = via,
            savedTvIp = ip,
            savedTvName = nick,
            manualIpText = ip,
            discoveryStatus = "Connected via $via",
            mirrorStatus = "Connected to $nick — Ready to share screen"
        )
        val phoneLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Phone" }
        PhoneControlClient.sendHelloAsync(ip, phoneLabel, via)
        PhoneControlClient.sendAudioRouteAsync(ip, uiState.audioRoute)
        PhoneControlClient.sendAspectAsync(ip, uiState.remoteFillAspect)
        onRefreshTvStats()
    }

    private fun loadGalleryIfPermitted() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val granted = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            uiState = uiState.copy(galleryGranted = false, galleryVideos = emptyList())
            return
        }
        uiState = uiState.copy(galleryGranted = true)
        bgExec.execute {
            val items = VideoGalleryHelper.queryRecentVideos(this, 14)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    uiState = uiState.copy(galleryGranted = true, galleryVideos = items)
                }
            }
        }
    }

    private fun beginMirrorFlow() {
        val ip = requireTvIp() ?: return
        saveLastTv(ip, uiState.selectedTvName)
        PhoneControlClient.sendAspectAsync(ip, uiState.remoteFillAspect)
        if (uiState.audioEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO_PERM)
                return
            }
        }
        requestProjection()
    }

    private fun requestProjection() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_AUDIO_PERM -> {
                if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
                    uiState = uiState.copy(audioEnabled = false)
                    Toast.makeText(this, "Sound skipped — sharing screen only", Toast.LENGTH_SHORT).show()
                }
                requestProjection()
            }
            REQ_GALLERY_PERM -> loadGalleryIfPermitted()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MEDIA_PROJECTION) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                val tvIp = resolveTargetIp()
                uiState = uiState.copy(
                    privacyPaused = false,
                    isMirroring = true,
                    mirrorStatus = "Starting screen share on ${uiState.selectedTvName.ifBlank { "TV" }}…"
                )
                val svc = Intent(this, MirrorSenderService::class.java).apply {
                    putExtra(MirrorSenderService.EXTRA_TV_IP, tvIp)
                    putExtra(MirrorSenderService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(MirrorSenderService.EXTRA_RESULT_DATA, data)
                    putExtra(MirrorSenderService.EXTRA_QUALITY_HD, uiState.qualityHd)
                    putExtra(MirrorSenderService.EXTRA_FPS, uiState.fps)
                    putExtra(MirrorSenderService.EXTRA_BITRATE_MBPS, uiState.bitrateMbps)
                    putExtra(MirrorSenderService.EXTRA_AUDIO, uiState.audioEnabled)
                    putExtra(MirrorSenderService.EXTRA_AUDIO_ROUTE, uiState.audioRoute)
                }
                startForegroundCompat(svc)
            } else {
                Toast.makeText(this, "Screen share cancelled", Toast.LENGTH_SHORT).show()
            }
        } else if (requestCode == REQ_PICK_VIDEO) {
            val uri = data?.data
            if (resultCode == Activity.RESULT_OK && uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {
                }
                val ip = requireTvIp() ?: return
                castLocalUri(ip, uri)
            }
        }
    }

    private fun castLocalUri(ip: String, uri: Uri) {
        saveLastTv(ip, uiState.selectedTvName)
        startForegroundCompat(
            Intent(this, CastSessionService::class.java).apply {
                action = CastSessionService.ACTION_CAST_URI
                putExtra(CastSessionService.EXTRA_TV_IP, ip)
                putExtra(CastSessionService.EXTRA_URI, uri)
                putExtra(CastSessionService.EXTRA_AUDIO_ROUTE, uiState.audioRoute)
                putExtra(CastSessionService.EXTRA_SYNC_OFFSET_MS, uiState.syncOffsetMs)
            }
        )
        Toast.makeText(this, "Playing on ${uiState.selectedTvName.ifBlank { "TV" }} — phone can lock", Toast.LENGTH_SHORT).show()
    }

    private fun castWebUrl(ip: String, rawUrl: String) {
        val url = VideoStreamSniffer.normalizeSocialOrShareUrl(rawUrl)
        saveLastTv(ip, uiState.selectedTvName)
        getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putString(KEY_CAST_URL, url).apply()
        VideoGalleryHelper.saveRecentLink(this, url)
        uiState = uiState.copy(recentLinks = VideoGalleryHelper.getRecentLinks(this))

        if (VideoStreamSniffer.isDirectMediaUrl(url)) {
            launchCastUrlService(ip, url, "Web Video", null)
            return
        }

        Toast.makeText(this, "Extracting stream link…", Toast.LENGTH_SHORT).show()
        VideoStreamSniffer.sniffVideoFromPage(
            context = this,
            pageUrl = url,
            onStatus = { },
            onResult = { found ->
                if (found != null) {
                    Toast.makeText(this, "Casting detected stream: ${found.title}", Toast.LENGTH_SHORT).show()
                    launchCastUrlService(ip, found.url, found.title, found.headersJson())
                } else {
                    Toast.makeText(this, "Trying direct cast", Toast.LENGTH_SHORT).show()
                    launchCastUrlService(ip, url, "Web Stream", null)
                }
            }
        )
    }

    private fun launchCastUrlService(ip: String, streamUrl: String, title: String, headersJson: String?) {
        startForegroundCompat(
            Intent(this, CastSessionService::class.java).apply {
                action = CastSessionService.ACTION_CAST_URL
                putExtra(CastSessionService.EXTRA_TV_IP, ip)
                putExtra(CastSessionService.EXTRA_URL, streamUrl)
                putExtra(CastSessionService.EXTRA_TITLE, title)
                putExtra(CastSessionService.EXTRA_AUDIO_ROUTE, uiState.audioRoute)
                putExtra(CastSessionService.EXTRA_SYNC_OFFSET_MS, uiState.syncOffsetMs)
                if (!headersJson.isNullOrBlank()) {
                    putExtra(CastSessionService.EXTRA_HEADERS_JSON, headersJson)
                }
            }
        )
    }

    private fun resolveTargetIp(): String {
        if (!uiState.isTvConnected) return ""
        return uiState.selectedTvIp.ifEmpty { uiState.manualIpText.trim() }
    }

    private fun requireTvIp(): String? {
        if (!uiState.isTvConnected) {
            Toast.makeText(this, "Connect to your Smart TV first", Toast.LENGTH_SHORT).show()
            uiState = uiState.copy(activeTab = 0)
            return null
        }
        val ip = resolveTargetIp()
        if (ip.isEmpty()) {
            Toast.makeText(this, "Search & connect your TV first", Toast.LENGTH_SHORT).show()
            uiState = uiState.copy(activeTab = 0)
            return null
        }
        return ip
    }

    private fun sendCastAction(action: String, extras: (Intent.() -> Unit)? = null) {
        val intent = Intent(this, CastSessionService::class.java).setAction(action)
        extras?.invoke(intent)
        startService(intent)
    }

    private fun startForegroundCompat(svc: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
    }

    private fun saveLastTv(ip: String, name: String) {
        val cleanName = if (name.isNotBlank()) name else uiState.selectedTvName
        getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit()
            .putString(KEY_LAST_IP, ip)
            .putString(KEY_LAST_NAME, cleanName)
            .apply()
    }
}
