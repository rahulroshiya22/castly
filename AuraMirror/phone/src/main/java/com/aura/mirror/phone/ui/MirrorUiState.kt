package com.aura.mirror.phone.ui

import com.aura.mirror.phone.CastSessionService
import com.aura.mirror.phone.ConnectionMode
import com.aura.mirror.phone.DiscoveredTv
import com.aura.mirror.phone.LocalMediaHttpServer
import com.aura.mirror.phone.PhoneControlClient
import com.aura.mirror.phone.VideoGalleryHelper
import com.aura.mirror.protocol.AuraProtocol

data class PhoneUiState(
    val activeTab: Int = 0,
    val welcomeStep: Int? = null,
    val isTvConnected: Boolean = false,
    val selectedTvIp: String = "",
    val selectedTvName: String = "",
    val selectedVia: String = "Network",
    val savedTvIp: String = "",
    val savedTvName: String = "",
    val manualIpText: String = "",
    val discoveryStatus: String = "Tap Search Devices to find your TV",
    val scanning: Boolean = false,
    val hasSearchedOnce: Boolean = false,
    val connectingTvIp: String? = null,
    val discoveredTvs: List<DiscoveredTv> = emptyList(),
    val connectionMode: ConnectionMode = ConnectionMode.AUTO,
    val showPickerSheet: Boolean = false,
    val isMirroring: Boolean = false,
    val mirrorStatus: String = "Ready to share screen",
    val privacyPaused: Boolean = false,
    val phoneBlackout: Boolean = false,
    val presetIdx: Int = 0,
    val qualityHd: Boolean = true,
    val fps: Int = 30,
    val bitrateMbps: Int = 4,
    val audioEnabled: Boolean = true,
    val audioRoute: Int = AuraProtocol.AUDIO_ROUTE_BOTH,
    val castUrlInput: String = "",
    val castSnapshot: CastSessionService.Snapshot = CastSessionService.Snapshot(),
    val recentLinks: List<VideoGalleryHelper.RecentLink> = emptyList(),
    val galleryVideos: List<VideoGalleryHelper.LocalVideoItem> = emptyList(),
    val galleryGranted: Boolean = false,
    val sleepMinutesPreset: Int = 0,
    val remoteFillAspect: Boolean = false,
    val tvVolumePct: Int = 60,
    val syncOffsetMs: Long = 0L,
    val trackpadMode: Boolean = false,
    val remoteMode: Int = 0,
    val lowLatencyMode: Boolean = false,
    val nightAudioBoostPct: Int = 100,
    val tvStatus: PhoneControlClient.TvStatusSnapshot? = null,
    val tvApps: List<PhoneControlClient.TvRemoteApp> = emptyList(),
    val phoneDriveFiles: List<LocalMediaHttpServer.HostedMedia> = emptyList(),
    val tvKeyboardInput: String = "",
    val uploadStatus: String = "",
    val uploadProgress: Int? = null
)

interface PhoneUiCallbacks {
    fun onSelectTab(index: Int)
    fun onNextWelcome()
    fun onSkipWelcome()
    fun onFindTv()
    fun onConnectTv(tv: DiscoveredTv)
    fun onReconnectSavedTv()
    fun onConnectManualIp()
    fun onDisconnectTv()
    fun onOpenPicker()
    fun onClosePicker()
    fun onRescanPicker()
    fun onSelectDiscoveredTv(tv: DiscoveredTv)
    fun onRenameTv(ip: String, newName: String)
    fun onManualIpChanged(ip: String)
    fun onScanQr()
    fun onConnectionMode(mode: ConnectionMode)
    fun onOpenHotspotSettings()
    fun onToggleMirror()
    fun onTogglePrivacyFreeze()
    fun onSetPhoneBlackout(enabled: Boolean)
    fun onAudioRoute(route: Int)
    fun onSelectPreset(preset: Int)
    fun onCycleQuality()
    fun onCycleFps()
    fun onCycleBitrate()
    fun onToggleMirrorAudio()
    fun onRequestGalleryPermission()
    fun onRefreshGallery()
    fun onPickVideoFile()
    fun onCastLocalItem(item: VideoGalleryHelper.LocalVideoItem)
    fun onCastUrlChanged(url: String)
    fun onPasteUrl()
    fun onCastWebUrl()
    fun onEnqueueUrl()
    fun onSelectRecentLink(link: VideoGalleryHelper.RecentLink)
    fun onCastSeekRelative(deltaMs: Long)
    fun onCastSeekTo(posMs: Long)
    fun onCastTogglePlay()
    fun onCastStop()
    fun onCastNextQueue()
    fun onToggleRemoteAspect()
    fun onCycleSleepTimer()
    fun onVolumeChange(pct: Int)
    fun onSyncBeep()
    fun onSyncOffsetChange(offsetMs: Long)
    fun onToggleTrackpadMode(trackpad: Boolean)
    fun onPointerMove(dxNorm: Float, dyNorm: Float)
    fun onPointerClick()
    fun onTwoFingerBack()
    fun onRemoteNav(key: String)
    fun onToggleLowLatencyPreset(enabled: Boolean)
    fun onEnablePrivateNightMode()
    fun onNightAudioBoostChange(pct: Int)
    fun onTriggerTvSpeedup()
    fun onOpenTvVault(tab: Int = 0)
    fun onToggleTvHud()
    fun onAddPhoneDriveFile()
    fun onOpenPhoneDriveOnTv()
    fun onCastDriveFile(token: String)
    fun onVoiceTypeToTv()
    fun onTvKeyboardChanged(text: String)
    fun onSendTvKeyboardText()
    fun onGlobalNav(key: String)
    fun onLaunchTvApp(pkg: String)
    fun onRefreshTvStats()
    fun onRequestTvPermission(perm: String)
    fun onQuickSendFile(kind: String)
    fun onOpenInstagram()
    fun onCopyInstagram()
    fun onShareApp()
    fun onLaunchLegacyMiracast()
}
