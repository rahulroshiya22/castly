package com.aura.mirror.phone.ui

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.mirror.phone.ConnectionMode
import com.aura.mirror.phone.DiscoveredTv
import com.aura.mirror.phone.R
import com.aura.mirror.phone.VideoGalleryHelper
import com.aura.mirror.protocol.AuraProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MirrorPhoneApp(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0A0A0F),
                        MirrorColors.VoidBlack,
                        Color(0xFF090807)
                    )
                )
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                LivingStatusIsland(state = state, callbacks = callbacks)
            },
            bottomBar = {
                FloatingLuxuryDock(state = state, callbacks = callbacks)
            }
        ) { innerPadding ->
            AnimatedContent(
                targetState = state.activeTab,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                transitionSpec = {
                    fadeIn(tween(200)).togetherWith(fadeOut(tween(140)))
                },
                label = "tabSwitch"
            ) { tab ->
                when (tab) {
                    0 -> MirrorHomeTab(state = state, callbacks = callbacks)
                    1 -> VideoCastTab(state = state, callbacks = callbacks)
                    2 -> DriveAndSendTab(state = state, callbacks = callbacks)
                    else -> RemoteControlTab(state = state, callbacks = callbacks)
                }
            }
        }

        TvPickerBottomSheet(state = state, callbacks = callbacks)

        AnimatedVisibility(
            visible = state.welcomeStep != null,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(180))
        ) {
            state.welcomeStep?.let { step ->
                WelcomeOnboardingOverlay(
                    step = step,
                    onNext = callbacks::onNextWelcome,
                    onSkip = callbacks::onSkipWelcome
                )
            }
        }

        AnimatedVisibility(
            visible = state.phoneBlackout,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200))
        ) {
            PhoneBlackoutOverlay(onWake = { callbacks.onSetPhoneBlackout(false) })
        }

        CastlyIntroOverlay()
    }
}

@Composable
private fun CastlyIntroOverlay() {
    var visible by remember { mutableStateOf(true) }
    var animateIn by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        animateIn = true
        kotlinx.coroutines.delay(1450L)
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(340))
    ) {
        val scale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (animateIn) 1f else 0.78f,
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = 0.65f,
                stiffness = 280f
            ),
            label = "introScale"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MirrorColors.VoidBlack),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_logo_rahul),
                    contentDescription = AuraProtocol.BRAND_NAME,
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .border(1.5.dp, MirrorColors.GoldChampagne, RoundedCornerShape(30.dp))
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = AuraProtocol.BRAND_NAME,
                    color = MirrorColors.InkPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "BY RAHUL ROSHIYA",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.5.sp
                )
            }
        }
    }
}

@Composable
private fun MirrorHomeTab(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    AnimatedContent(
        targetState = state.isTvConnected,
        transitionSpec = {
            (fadeIn(tween(260)) + slideInVertically { it / 16 })
                .togetherWith(fadeOut(tween(160)))
        },
        label = "connectStageSwap"
    ) { connected ->
        if (!connected) {
            DeviceSearchStage(state = state, callbacks = callbacks)
        } else {
            ConnectedControlDeck(state = state, callbacks = callbacks)
        }
    }
}

@Composable
private fun DeviceSearchStage(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    var showManualIp by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Network Mode Selector
        ObsidianCard(padding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Step 1 · Wireless Link",
                    color = MirrorColors.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when (state.connectionMode) {
                        ConnectionMode.AUTO -> "Wi-Fi + Hotspot"
                        ConnectionMode.HOTSPOT -> "1-Phone Hotspot"
                        ConnectionMode.WIFI -> "Home Wi-Fi"
                    },
                    color = MirrorColors.GoldChampagne,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(10.dp))
            val modeIdx = when (state.connectionMode) {
                ConnectionMode.AUTO -> 0
                ConnectionMode.HOTSPOT -> 1
                ConnectionMode.WIFI -> 2
            }
            SlidingSegmentedPill(
                options = listOf("Auto", "Hotspot Direct", "Home Wi-Fi"),
                selectedIndex = modeIdx,
                onSelect = { idx ->
                    val target = when (idx) {
                        1 -> ConnectionMode.HOTSPOT
                        2 -> ConnectionMode.WIFI
                        else -> ConnectionMode.AUTO
                    }
                    callbacks.onConnectionMode(target)
                },
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(visible = state.connectionMode == ConnectionMode.HOTSPOT) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MirrorColors.GoldChampagne.copy(alpha = 0.09f),
                    border = BorderStroke(1.dp, MirrorColors.GoldHairline)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_hotspot_signal),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Switch on Phone Hotspot, join it on your Smart TV, then search below.",
                            color = MirrorColors.InkSecondary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        ObsidianChipButton(
                            text = "Hotspot",
                            accent = true,
                            onClick = callbacks::onOpenHotspotSettings
                        )
                    }
                }
            }
        }

        // 2. Hero Animated Gold Radar Finder Card
        ObsidianCard(highlighted = state.discoveredTvs.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                RadarSearchVisual(scanning = state.scanning, foundCount = state.discoveredTvs.size)

                Spacer(Modifier.height(12.dp))
                Text(
                    text = when {
                        state.scanning -> "Searching for Smart TVs…"
                        state.discoveredTvs.isNotEmpty() -> "${state.discoveredTvs.size} Smart TV Ready to Connect"
                        state.hasSearchedOnce -> "No Smart TV Found Yet"
                        else -> "Find & Connect Your Smart TV"
                    },
                    color = MirrorColors.InkPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.discoveredTvs.isNotEmpty())
                        "Tap Connect on your TV below to unlock Screen Share, Video Cast & Remote."
                    else state.discoveryStatus,
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GoldPrimaryButton(
                        text = if (state.scanning) "Searching…" else if (state.discoveredTvs.isNotEmpty()) "Search Again" else "Search Devices",
                        iconRes = R.drawable.ic_search_radar,
                        enabled = !state.scanning,
                        modifier = Modifier.weight(1f),
                        onClick = callbacks::onFindTv
                    )
                    Surface(
                        modifier = Modifier
                            .height(50.dp)
                            .springPressScale(onClick = callbacks::onScanQr),
                        shape = RoundedCornerShape(999.dp),
                        color = MirrorColors.Obsidian,
                        border = BorderStroke(1.dp, MirrorColors.GoldChampagne.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_qr_scan),
                                contentDescription = "QR Pair",
                                modifier = Modifier.size(18.dp),
                                colorFilter = ColorFilter.tint(MirrorColors.GoldBright)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "QR",
                                color = MirrorColors.GoldBright,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 3. Discovered TVs Inline Device List (No Tiny Modal!)
        AnimatedVisibility(visible = state.discoveredTvs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "AVAILABLE TVS NEARBY",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                state.discoveredTvs.forEach { tv ->
                    DiscoveredTvCard(
                        tv = tv,
                        connecting = state.connectingTvIp == tv.ip,
                        onConnect = { callbacks.onConnectTv(tv) }
                    )
                }
            }
        }

        // 4. Empty Guide when scan finishes with 0 TVs
        AnimatedVisibility(visible = !state.scanning && state.hasSearchedOnce && state.discoveredTvs.isEmpty()) {
            ObsidianCard {
                Text(
                    text = "Quick Connection Checklist",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "• Open Mirror BY RAHUL on your Smart TV first.\n• Connect both TV and Phone to the same Wi-Fi or your Phone Hotspot.\n• Or tap the QR button above and scan the TV screen QR.",
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // 5. Previously Connected Quick Reconnect Card
        val savedNotListed = state.savedTvIp.isNotEmpty() &&
            state.discoveredTvs.none { it.ip == state.savedTvIp }
        AnimatedVisibility(visible = savedNotListed) {
            ObsidianCard(padding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Previously Paired TV",
                            color = MirrorColors.InkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = state.savedTvName.ifBlank { "Saved Smart TV" },
                            color = MirrorColors.InkPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ObsidianChipButton(
                        text = if (state.connectingTvIp == state.savedTvIp) "Checking…" else "Reconnect",
                        accent = true,
                        onClick = callbacks::onReconnectSavedTv
                    )
                }
            }
        }

        // 6. Collapsible Manual IP Fallback
        ObsidianCard(modifier = Modifier.animateContentSize(), padding = 14.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showManualIp = !showManualIp },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Trouble finding automatically? Connect by TV IP",
                    color = MirrorColors.InkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (showManualIp) "Hide" else "Enter IP",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            AnimatedVisibility(visible = showManualIp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.manualIpText,
                        onValueChange = callbacks::onManualIpChanged,
                        singleLine = true,
                        placeholder = { Text("e.g. 192.168.43.100", color = MirrorColors.InkMuted) },
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MirrorColors.GoldChampagne,
                            unfocusedBorderColor = MirrorColors.GoldHairline,
                            focusedTextColor = MirrorColors.InkPrimary,
                            unfocusedTextColor = MirrorColors.InkPrimary
                        ),
                        shape = RoundedCornerShape(14.dp)
                    )
                    ObsidianChipButton(
                        text = "Connect",
                        accent = true,
                        onClick = callbacks::onConnectManualIp
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun RadarSearchVisual(
    scanning: Boolean,
    foundCount: Int
) {
    val inf = rememberInfiniteTransition(label = "radarAnim")
    val ring1 by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (scanning) 1400 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "r1"
    )
    val ring2 by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (scanning) 1400 else 2800, delayMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "r2"
    )
    val ringColor = if (foundCount > 0 && !scanning) MirrorColors.Emerald else MirrorColors.GoldChampagne

    Box(
        modifier = Modifier.size(116.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = size.minDimension / 2f
            listOf(ring1, ring2).forEach { p ->
                drawCircle(
                    color = ringColor.copy(alpha = (1f - p) * if (scanning) 0.5f else 0.25f),
                    radius = maxR * (0.38f + p * 0.62f),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
            drawCircle(
                color = ringColor.copy(alpha = 0.22f),
                radius = maxR * 0.42f
            )
        }
        Surface(
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
            color = MirrorColors.Obsidian,
            border = BorderStroke(1.5.dp, ringColor)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.ic_cast_tv),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    colorFilter = ColorFilter.tint(ringColor)
                )
            }
        }
    }
}

@Composable
private fun DiscoveredTvCard(
    tv: DiscoveredTv,
    connecting: Boolean,
    onConnect: () -> Unit
) {
    ObsidianCard(highlighted = true, padding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(14.dp),
                color = MirrorColors.GoldChampagne.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MirrorColors.GoldChampagne.copy(alpha = 0.45f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.ic_cast_tv),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        colorFilter = ColorFilter.tint(MirrorColors.GoldBright)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tv.name,
                    color = MirrorColors.InkPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${tv.via} • Fast ${tv.latencyMs}ms reply",
                    color = MirrorColors.Emerald,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.width(8.dp))
            ObsidianChipButton(
                text = if (connecting) "Connecting…" else "Connect",
                accent = true,
                onClick = onConnect
            )
        }
    }
}

@Composable
private fun ConnectedControlDeck(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    var showFineTuning by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Unlocked Hero Action Deck (Start Screen Share + Quick Cast + TV Remote)
        ObsidianCard(highlighted = true) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MagneticCastDial(
                    isMirroring = state.isMirroring,
                    onClick = callbacks::onToggleMirror
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = state.mirrorStatus,
                    color = if (state.isMirroring) MirrorColors.Emerald else MirrorColors.InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))

                // Clear Primary Screen Share CTA
                GoldPrimaryButton(
                    text = if (state.isMirroring) "Stop Screen Share" else "Start Screen Share",
                    iconRes = R.drawable.ic_mirror_phone,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = callbacks::onToggleMirror
                )

                Spacer(Modifier.height(10.dp))

                // Quick Launch Deck for Cast Video & Remote Mouse
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .springPressScale { callbacks.onSelectTab(1) },
                        shape = RoundedCornerShape(16.dp),
                        color = MirrorColors.Obsidian,
                        border = BorderStroke(1.dp, MirrorColors.GoldHairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_film_play),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Cast Video",
                                color = MirrorColors.InkPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .springPressScale { callbacks.onSelectTab(2) },
                        shape = RoundedCornerShape(16.dp),
                        color = MirrorColors.Obsidian,
                        border = BorderStroke(1.dp, MirrorColors.GoldHairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_remote_pad),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "TV Remote",
                                color = MirrorColors.InkPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = state.isMirroring) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .springPressScale(onClick = callbacks::onTogglePrivacyFreeze),
                        shape = RoundedCornerShape(14.dp),
                        color = if (state.privacyPaused) MirrorColors.GoldChampagne.copy(alpha = 0.18f) else MirrorColors.Obsidian,
                        border = BorderStroke(
                            1.dp,
                            if (state.privacyPaused) MirrorColors.GoldChampagne else MirrorColors.GoldHairline
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_eye_privacy),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(MirrorColors.GoldBright)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.privacyPaused) "Resume TV" else "Privacy Pause",
                                color = MirrorColors.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .springPressScale { callbacks.onSetPhoneBlackout(true) },
                        shape = RoundedCornerShape(14.dp),
                        color = MirrorColors.Obsidian,
                        border = BorderStroke(1.dp, MirrorColors.GoldHairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_moon_sleep),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(MirrorColors.InkSecondary)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Dim Screen",
                                color = MirrorColors.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 2. 4-Way Audio Routing Selector
        AudioOutputSelector(
            selectedRoute = state.audioRoute,
            subtitle = when (state.audioRoute) {
                AuraProtocol.AUDIO_ROUTE_BOTH -> "Sound plays on both TV and Phone together."
                AuraProtocol.AUDIO_ROUTE_TV -> "Sound plays directly from your Smart TV speakers."
                AuraProtocol.AUDIO_ROUTE_PHONE -> "Private listening on Phone or Bluetooth earbuds."
                else -> "TV and Phone audio muted."
            },
            onSelect = callbacks::onAudioRoute
        )

        // 3. Mirror Presets & Optional Fine Tuning
        ObsidianCard(modifier = Modifier.animateContentSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Picture & Speed",
                    color = MirrorColors.InkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (showFineTuning) "Hide tuning" else "Customize",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showFineTuning = !showFineTuning }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            SlidingSegmentedPill(
                options = listOf("Cinema HD", "Smooth Motion", "Data Saver"),
                selectedIndex = state.presetIdx,
                onSelect = callbacks::onSelectPreset,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Game / Cinema Ultra-Low Latency",
                        color = MirrorColors.InkPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.lowLatencyMode) "TV animations off • Fast IDR sync active" else "Standard smooth streaming",
                        color = if (state.lowLatencyMode) MirrorColors.Emerald else MirrorColors.InkMuted,
                        fontSize = 11.5.sp
                    )
                }
                ObsidianChipButton(
                    text = if (state.lowLatencyMode) "Ultra-Low: ON" else "Enable",
                    accent = state.lowLatencyMode
                ) { callbacks.onToggleLowLatencyPreset(!state.lowLatencyMode) }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TV Display Scaling",
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianChipButton(
                        text = "Fit",
                        accent = !state.remoteFillAspect
                    ) { if (state.remoteFillAspect) callbacks.onToggleRemoteAspect() }
                    ObsidianChipButton(
                        text = "Fill Screen",
                        accent = state.remoteFillAspect
                    ) { if (!state.remoteFillAspect) callbacks.onToggleRemoteAspect() }
                }
            }
            AnimatedVisibility(visible = showFineTuning) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ObsidianChipButton(
                            text = if (state.qualityHd) "Quality: Full HD" else "Quality: Fast HD",
                            modifier = Modifier.weight(1f),
                            onClick = callbacks::onCycleQuality
                        )
                        ObsidianChipButton(
                            text = if (state.fps == 60) "Motion: 60fps" else "Motion: Standard",
                            modifier = Modifier.weight(1f),
                            onClick = callbacks::onCycleFps
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val spd = when (state.bitrateMbps) {
                            3 -> "Saver"; 4 -> "Balanced"; 6 -> "High"; else -> "Ultra"
                        }
                        ObsidianChipButton(
                            text = "Speed: $spd",
                            modifier = Modifier.weight(1f),
                            onClick = callbacks::onCycleBitrate
                        )
                        ObsidianChipButton(
                            text = if (state.audioEnabled) "Capture Sound: ON" else "Capture Sound: OFF",
                            accent = state.audioEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = callbacks::onToggleMirrorAudio
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun MagneticCastDial(
    isMirroring: Boolean,
    onClick: () -> Unit
) {
    val inf = rememberInfiniteTransition(label = "dialOrbit")
    val ringPulse by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isMirroring) 1200 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ringPulse"
    )
    val accent by animateColorAsState(
        targetValue = if (isMirroring) MirrorColors.Emerald else MirrorColors.GoldChampagne,
        label = "dialAccent"
    )

    Box(
        modifier = Modifier
            .size(144.dp)
            .springPressScale(targetScale = 0.93f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                    radius = r * ringPulse
                ),
                radius = r * ringPulse
            )
            drawCircle(
                color = accent.copy(alpha = 0.25f),
                radius = r * 0.88f,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = accent.copy(alpha = 0.65f),
                radius = r * 0.74f,
                style = Stroke(width = 2.5.dp.toPx())
            )
        }
        Surface(
            modifier = Modifier.size(98.dp),
            shape = CircleShape,
            color = if (isMirroring) Color(0xFF102119) else Color(0xFF17140D),
            border = BorderStroke(1.5.dp, accent)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_mirror_phone),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    colorFilter = ColorFilter.tint(accent)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isMirroring) "LIVE" else "READY",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ConnectPromptBanner(
    title: String,
    onGoFind: () -> Unit
) {
    ObsidianCard(highlighted = true) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Connect a TV First",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = title,
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            ObsidianChipButton(text = "Find TV", accent = true, onClick = onGoFind)
        }
    }
}

@Composable
private fun VideoCastTab(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    val snap = state.castSnapshot
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val liveFraction = if (snap.durMs > 0L) (snap.posMs.toFloat() / snap.durMs).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!state.isTvConnected) {
            ConnectPromptBanner(
                title = "Find & connect your TV to cast gallery videos or web links.",
                onGoFind = {
                    callbacks.onSelectTab(0)
                    callbacks.onFindTv()
                }
            )
        }

        // Now Playing Lock-Safe Cinema Banner
        ObsidianCard(highlighted = snap.active) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Image(
                        painter = painterResource(R.drawable.ic_lock_safe),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        colorFilter = ColorFilter.tint(
                            if (snap.active) MirrorColors.Emerald else MirrorColors.GoldChampagne
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (snap.active) snap.title.ifBlank { "Playing on TV" } else "Lock-Safe Video Cast",
                            color = MirrorColors.InkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (snap.active)
                                "Safe to lock phone screen • ${snap.error.ifBlank { snap.sourceInfo }}"
                            else "Pick any local video or paste link — TV plays natively",
                            color = if (snap.active) MirrorColors.Emerald else MirrorColors.InkSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedVisibility(visible = snap.active) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Slider(
                        value = if (scrubbing) scrubFraction else liveFraction,
                        onValueChange = {
                            scrubbing = true
                            scrubFraction = it
                        },
                        onValueChangeFinished = {
                            scrubbing = false
                            if (snap.durMs > 0L) {
                                callbacks.onCastSeekTo((snap.durMs * scrubFraction).toLong())
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MirrorColors.GoldBright,
                            activeTrackColor = MirrorColors.GoldChampagne,
                            inactiveTrackColor = MirrorColors.ElevatedSurface
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatClock(
                                if (scrubbing && snap.durMs > 0L) (snap.durMs * scrubFraction).toLong() else snap.posMs
                            ),
                            color = MirrorColors.InkSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = formatClock(snap.durMs),
                            color = MirrorColors.InkSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ObsidianChipButton("-10s", modifier = Modifier.weight(1f)) {
                            callbacks.onCastSeekRelative(-10_000L)
                        }
                        ObsidianChipButton(
                            if (snap.state == "playing") "Pause" else "Play",
                            accent = true,
                            modifier = Modifier.weight(1.3f),
                            onClick = callbacks::onCastTogglePlay
                        )
                        ObsidianChipButton("+10s", modifier = Modifier.weight(1f)) {
                            callbacks.onCastSeekRelative(10_000L)
                        }
                        ObsidianChipButton("Stop", danger = true) {
                            callbacks.onCastStop()
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ObsidianChipButton(
                            text = if (state.remoteFillAspect) "Screen: Fill" else "Screen: Fit",
                            onClick = callbacks::onToggleRemoteAspect
                        )
                        ObsidianChipButton(
                            text = "Next (${snap.queueCount})",
                            onClick = callbacks::onCastNextQueue
                        )
                        val sleepLabel = if (state.sleepMinutesPreset == 0) "Sleep: Off" else "Sleep: ${state.sleepMinutesPreset}m"
                        ObsidianChipButton(
                            text = sleepLabel,
                            accent = state.sleepMinutesPreset > 0,
                            onClick = callbacks::onCycleSleepTimer
                        )
                    }
                }
            }
        }

        // Private Night Mode (Phone / Earbuds Only + Audio Boost)
        ObsidianCard(highlighted = state.audioRoute == AuraProtocol.AUDIO_ROUTE_PHONE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Private Night Mode",
                        color = MirrorColors.InkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Mute TV completely • Play audio on Phone / Earbuds",
                        color = MirrorColors.InkSecondary,
                        fontSize = 11.5.sp
                    )
                }
                ObsidianChipButton(
                    text = if (state.audioRoute == AuraProtocol.AUDIO_ROUTE_PHONE) "Night: ON" else "Enable",
                    accent = state.audioRoute == AuraProtocol.AUDIO_ROUTE_PHONE,
                    onClick = callbacks::onEnablePrivateNightMode
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Night Audio Boost", color = MirrorColors.InkSecondary, fontSize = 12.5.sp)
                Text("${state.nightAudioBoostPct}%", color = MirrorColors.GoldChampagne, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = state.nightAudioBoostPct.toFloat(),
                onValueChange = { callbacks.onNightAudioBoostChange(it.toInt()) },
                valueRange = 100f..200f,
                colors = SliderDefaults.colors(
                    thumbColor = MirrorColors.GoldBright,
                    activeTrackColor = MirrorColors.GoldChampagne,
                    inactiveTrackColor = MirrorColors.ElevatedSurface
                )
            )
        }

        // Gallery Video Picker Strip
        ObsidianCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Phone Videos",
                    color = MirrorColors.InkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianChipButton("Browse Files", accent = true, onClick = callbacks::onPickVideoFile)
                    if (state.galleryGranted) {
                        ObsidianChipButton("Refresh", onClick = callbacks::onRefreshGallery)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (!state.galleryGranted) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MirrorColors.Obsidian,
                    border = BorderStroke(1.dp, MirrorColors.GoldHairline)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_folder_video),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Allow video preview strip or tap Browse Files anytime.",
                            color = MirrorColors.InkSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        ObsidianChipButton("Allow", accent = true, onClick = callbacks::onRequestGalleryPermission)
                    }
                }
            } else if (state.galleryVideos.isEmpty()) {
                Text(
                    text = "No recent gallery videos found. Tap Browse Files above.",
                    color = MirrorColors.InkMuted,
                    fontSize = 12.sp
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(state.galleryVideos, key = { it.id }) { item ->
                        GalleryVideoCard(item = item, onClick = { callbacks.onCastLocalItem(item) })
                    }
                }
            }
        }

        // Web / HLS Video Link Caster
        ObsidianCard {
            Text(
                text = "Cast Web Video / Stream Link",
                color = MirrorColors.InkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.castUrlInput,
                onValueChange = callbacks::onCastUrlChanged,
                singleLine = true,
                placeholder = { Text("Paste MP4 or M3U8 link…", color = MirrorColors.InkMuted) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MirrorColors.GoldChampagne,
                    unfocusedBorderColor = MirrorColors.GoldHairline,
                    focusedTextColor = MirrorColors.InkPrimary,
                    unfocusedTextColor = MirrorColors.InkPrimary
                ),
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianChipButton("Paste", onClick = callbacks::onPasteUrl)
                ObsidianChipButton("Play on TV", accent = true, modifier = Modifier.weight(1f), onClick = callbacks::onCastWebUrl)
                ObsidianChipButton("+ Up Next", onClick = callbacks::onEnqueueUrl)
            }

            if (state.recentLinks.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.recentLinks) { link ->
                        ObsidianChipButton(text = link.title, onClick = { callbacks.onSelectRecentLink(link) })
                    }
                }
            }
        }

        AudioOutputSelector(
            selectedRoute = state.audioRoute,
            subtitle = when (state.audioRoute) {
                AuraProtocol.AUDIO_ROUTE_TV -> "TV plays sound even with your phone screen locked."
                AuraProtocol.AUDIO_ROUTE_PHONE -> "TV stays quiet — listen on Phone or Bluetooth earbuds."
                AuraProtocol.AUDIO_ROUTE_BOTH -> "Synchronized sound on TV and Phone."
                else -> "Video plays muted."
            },
            onSelect = callbacks::onAudioRoute
        )

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun GalleryVideoCard(
    item: VideoGalleryHelper.LocalVideoItem,
    onClick: () -> Unit
) {
    val ctx = LocalContext.current
    var thumb by remember(item.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.id) {
        thumb = withContext(Dispatchers.IO) {
            VideoGalleryHelper.loadThumbnail(ctx, item)
        }
    }

    Surface(
        modifier = Modifier
            .width(136.dp)
            .springPressScale(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MirrorColors.Obsidian,
        border = BorderStroke(1.dp, MirrorColors.GoldHairline)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF070709)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_film_play),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne.copy(alpha = 0.7f))
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = item.title,
                color = MirrorColors.InkPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.durationMs > 0L) formatClock(item.durationMs) else "Video",
                color = MirrorColors.GoldChampagne,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun RemoteControlTab(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!state.isTvConnected) {
            ConnectPromptBanner(
                title = "Connect your Smart TV first to use D-Pad or Trackpad control.",
                onGoFind = {
                    callbacks.onSelectTab(0)
                    callbacks.onFindTv()
                }
            )
        }

        ObsidianCard(modifier = Modifier.animateContentSize()) {
            SlidingSegmentedPill(
                options = listOf("D-Pad", "Air Mouse"),
                selectedIndex = if (state.trackpadMode) 1 else 0,
                onSelect = { callbacks.onToggleTrackpadMode(it == 1) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))

            if (!state.trackpadMode) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ObsidianChipButton("  UP  ", onClick = { callbacks.onRemoteNav("up") })
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ObsidianChipButton(" LEFT ", onClick = { callbacks.onRemoteNav("left") })
                        Surface(
                            modifier = Modifier
                                .size(74.dp)
                                .springPressScale { callbacks.onRemoteNav("ok") },
                            shape = CircleShape,
                            color = MirrorColors.GoldChampagne.copy(alpha = 0.2f),
                            border = BorderStroke(1.5.dp, MirrorColors.GoldChampagne)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("OK", color = MirrorColors.GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                        }
                        ObsidianChipButton("RIGHT", onClick = { callbacks.onRemoteNav("right") })
                    }
                    ObsidianChipButton("DOWN", onClick = { callbacks.onRemoteNav("down") })
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ObsidianChipButton("Back", modifier = Modifier.weight(1f)) { callbacks.onRemoteNav("back") }
                        ObsidianChipButton("Home", modifier = Modifier.weight(1f)) { callbacks.onGlobalNav("home") }
                        ObsidianChipButton("Vol -", modifier = Modifier.weight(1f)) { callbacks.onRemoteNav("vol_down") }
                        ObsidianChipButton("Vol +", modifier = Modifier.weight(1f)) { callbacks.onRemoteNav("vol_up") }
                    }
                    Spacer(Modifier.height(6.dp))
                    ObsidianChipButton(
                        text = if (state.remoteFillAspect) "TV Screen: Fill" else "TV Screen: Fit",
                        accent = state.remoteFillAspect,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = callbacks::onToggleRemoteAspect
                    )
                }
            } else {
                LuxuryTrackpadSurface(
                    onMove = callbacks::onPointerMove,
                    onClick = callbacks::onPointerClick,
                    onTwoFingerBack = callbacks::onTwoFingerBack
                )
            }
        }

        // Voice-to-TV Mic & Keyboard Bar
        ObsidianCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Voice & Keyboard to TV", color = MirrorColors.InkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                ObsidianChipButton("🎙 Voice Type", accent = true, onClick = callbacks::onVoiceTypeToTv)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.tvKeyboardInput,
                    onValueChange = callbacks::onTvKeyboardChanged,
                    placeholder = { Text("Type text or link to TV…", color = MirrorColors.InkMuted, fontSize = 12.5.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MirrorColors.GoldChampagne,
                        unfocusedBorderColor = MirrorColors.GoldHairline,
                        focusedTextColor = MirrorColors.InkPrimary,
                        unfocusedTextColor = MirrorColors.InkPrimary
                    )
                )
                ObsidianChipButton("Send", accent = true, onClick = callbacks::onSendTvKeyboardText)
            }
        }

        ObsidianCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("TV Volume", color = MirrorColors.InkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Text("${state.tvVolumePct}%", color = MirrorColors.GoldChampagne, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = state.tvVolumePct.toFloat(),
                onValueChange = { callbacks.onVolumeChange(it.toInt()) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = MirrorColors.GoldBright,
                    activeTrackColor = MirrorColors.GoldChampagne,
                    inactiveTrackColor = MirrorColors.ElevatedSurface
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Audio Sync Fine-Tune: ${state.syncOffsetMs} ms",
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.5.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianChipButton("Sync Beep", accent = true, onClick = callbacks::onSyncBeep)
                    if (state.syncOffsetMs != 0L) {
                        ObsidianChipButton("Reset") { callbacks.onSyncOffsetChange(0L) }
                    }
                }
            }
            Slider(
                value = (state.syncOffsetMs + 500L).coerceIn(0L, 1000L).toFloat(),
                onValueChange = { callbacks.onSyncOffsetChange(it.toLong() - 500L) },
                valueRange = 0f..1000f,
                colors = SliderDefaults.colors(
                    thumbColor = MirrorColors.GoldBright,
                    activeTrackColor = MirrorColors.GoldChampagne,
                    inactiveTrackColor = MirrorColors.ElevatedSurface
                )
            )
        }

        ObsidianCard {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Image(
                    painter = painterResource(R.drawable.brand_logo_rahul),
                    contentDescription = AuraProtocol.BRAND_NAME,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, MirrorColors.GoldChampagne, RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${AuraProtocol.BRAND_NAME} BY ${AuraProtocol.CREATOR_NAME.uppercase()}",
                        color = MirrorColors.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Instagram: ${AuraProtocol.INSTAGRAM_HANDLE}",
                        color = MirrorColors.GoldChampagne,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianChipButton("Instagram", accent = true, modifier = Modifier.weight(1f), onClick = callbacks::onOpenInstagram)
                ObsidianChipButton("Share App", modifier = Modifier.weight(1f), onClick = callbacks::onShareApp)
            }
        }
    }
}

@Composable
private fun LuxuryTrackpadSurface(
    onMove: (Float, Float) -> Unit,
    onClick: () -> Unit,
    onTwoFingerBack: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var touchPos by remember { mutableStateOf<Offset?>(null) }

    val shaderBrush = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val src = """
                    uniform float2 center;
                    uniform float active;
                    half4 main(float2 coord) {
                        float d = distance(coord, center);
                        float glow = smoothstep(260.0, 0.0, d) * 0.28 * active;
                        return half4(0.90 * glow, 0.76 * glow, 0.35 * glow, glow);
                    }
                """.trimIndent()
                RuntimeShader(src)
            }.getOrNull()
        } else null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MirrorColors.Obsidian)
            .border(1.dp, MirrorColors.GoldChampagne.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastPos = down.position
                    var movedDist = 0f
                    var maxPointers = 1
                    val downTime = System.currentTimeMillis()
                    touchPos = down.position

                    while (true) {
                        val event = awaitPointerEvent()
                        maxPointers = maxOf(maxPointers, event.changes.size)
                        val active = event.changes.firstOrNull { it.pressed }
                        if (active != null) {
                            touchPos = active.position
                            val dx = active.position.x - lastPos.x
                            val dy = active.position.y - lastPos.y
                            lastPos = active.position
                            movedDist += kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            if (maxPointers == 1 && (kotlin.math.abs(dx) > 0.5f || kotlin.math.abs(dy) > 0.5f)) {
                                onMove((dx / size.width.toFloat()) * 1.45f, (dy / size.height.toFloat()) * 1.45f)
                            }
                            active.consume()
                        } else {
                            break
                        }
                    }
                    touchPos = null
                    val elapsed = System.currentTimeMillis() - downTime
                    if (maxPointers >= 2 && movedDist < 28f && elapsed < 360L) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTwoFingerBack()
                    } else if (maxPointers == 1 && movedDist < 16f && elapsed < 280L) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pt = touchPos
            if (pt != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderBrush != null) {
                    shaderBrush.setFloatUniform("center", pt.x, pt.y)
                    shaderBrush.setFloatUniform("active", 1f)
                    drawRect(brush = ShaderBrush(shaderBrush))
                } else {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(MirrorColors.GoldChampagne.copy(alpha = 0.25f), Color.Transparent),
                            center = pt,
                            radius = 180f
                        ),
                        center = pt,
                        radius = 180f
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_trackpad),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                colorFilter = ColorFilter.tint(MirrorColors.InkMuted)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Slide to move cursor • Tap click • 2-finger Back",
                color = MirrorColors.InkMuted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun DriveAndSendTab(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!state.isTvConnected) {
            ConnectPromptBanner(
                title = "Connect your Smart TV first to use Phone Drive, Quick Send, or Speedup.",
                onGoFind = {
                    callbacks.onSelectTab(0)
                    callbacks.onFindTv()
                }
            )
        }

        // 1. Phone-as-TV-Drive (Stream without copying to TV)
        ObsidianCard(highlighted = state.phoneDriveFiles.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Phone-as-TV-Drive", color = MirrorColors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Stream videos/APKs from Phone using 0 MB TV space", color = MirrorColors.InkSecondary, fontSize = 11.5.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianChipButton("Add File", accent = true, modifier = Modifier.weight(1f), onClick = callbacks::onAddPhoneDriveFile)
                ObsidianChipButton("Open Drive on TV", modifier = Modifier.weight(1.2f), onClick = callbacks::onOpenPhoneDriveOnTv)
            }
            if (state.phoneDriveFiles.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.phoneDriveFiles, key = { it.token }) { item ->
                        ObsidianChipButton(item.displayName.take(18)) {
                            callbacks.onCastDriveFile(item.token)
                        }
                    }
                }
            }
        }

        // 2. TV Storage, 1-Tap Speedup & Quick Send
        TvStorageAndQuickSendCard(state = state, callbacks = callbacks)
    }
}

@Composable
private fun TvStorageAndQuickSendCard(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    val stats = state.tvStatus
    val freeMb = stats?.storageFreeMb ?: 0L
    val totalMb = stats?.storageTotalMb?.coerceAtLeast(1L) ?: 1L
    val usedPct = if (stats != null) ((totalMb - freeMb).toFloat() / totalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val lowSpace = stats != null && freeMb < 400L

    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("TV Storage & Speedup", color = MirrorColors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianChipButton("1-Tap Speedup", accent = true, onClick = callbacks::onTriggerTvSpeedup)
                ObsidianChipButton("Refresh", onClick = callbacks::onRefreshTvStats)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ObsidianChipButton("Open TV Vault", modifier = Modifier.weight(1f)) { callbacks.onOpenTvVault(0) }
            ObsidianChipButton("TV HUD On/Off", modifier = Modifier.weight(1f)) { callbacks.onToggleTvHud() }
        }
        Spacer(Modifier.height(8.dp))
        if (stats != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Free: ${freeMb} MB / ${totalMb} MB",
                    color = if (lowSpace) MirrorColors.Crimson else MirrorColors.GoldBright,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "RAM: ${stats.ramFreeMb} / ${stats.ramTotalMb} MB",
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { usedPct },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = if (lowSpace) MirrorColors.Crimson else MirrorColors.GoldChampagne,
                trackColor = MirrorColors.ElevatedSurface
            )
            if (lowSpace) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Low TV space: download APKs & small tools only (videos blocked).",
                    color = MirrorColors.Crimson,
                    fontSize = 11.5.sp
                )
            }
        } else {
            Text(
                text = "Tap Refresh after connecting to read live TV storage & RAM.",
                color = MirrorColors.InkMuted,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ObsidianChipButton("Send APK", accent = true, modifier = Modifier.weight(1f)) {
                callbacks.onQuickSendFile("apk")
            }
            ObsidianChipButton("Send Photo", modifier = Modifier.weight(1f)) {
                callbacks.onQuickSendFile("image")
            }
            ObsidianChipButton("Send File", modifier = Modifier.weight(1f)) {
                callbacks.onQuickSendFile("file")
            }
        }

        if (state.uploadProgress != null || state.uploadStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            state.uploadProgress?.let { pct ->
                LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp)),
                    color = MirrorColors.GoldBright,
                    trackColor = MirrorColors.ElevatedSurface
                )
                Spacer(Modifier.height(4.dp))
            }
            if (state.uploadStatus.isNotBlank()) {
                Text(state.uploadStatus, color = MirrorColors.InkSecondary, fontSize = 12.sp)
            }
        }

        if (state.tvApps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Launch TV App", color = MirrorColors.InkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.tvApps, key = { it.pkg }) { app ->
                    ObsidianChipButton(app.name) { callbacks.onLaunchTvApp(app.pkg) }
                }
            }
        }
    }
}

@Composable
private fun AboutCreatorTab(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    var showDetails by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ObsidianCard(highlighted = true) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_logo_rahul),
                    contentDescription = AuraProtocol.BRAND_NAME,
                    modifier = Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.5.dp, MirrorColors.GoldChampagne, RoundedCornerShape(24.dp))
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = AuraProtocol.BRAND_NAME,
                    color = MirrorColors.InkPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Crafted by ${AuraProtocol.CREATOR_NAME} • ${AuraProtocol.INSTAGRAM_HANDLE}",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ObsidianChipButton(
                        text = "Follow Instagram",
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = callbacks::onOpenInstagram
                    )
                    ObsidianChipButton(
                        text = "Copy Handle",
                        onClick = callbacks::onCopyInstagram
                    )
                    ObsidianChipButton(
                        text = "Share",
                        onClick = callbacks::onShareApp
                    )
                }
            }
        }

        ObsidianCard(modifier = Modifier.animateContentSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDetails = !showDetails },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TV Connection Details",
                    color = MirrorColors.InkPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (showDetails) "Hide" else "View",
                    color = MirrorColors.GoldChampagne,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            AnimatedVisibility(visible = showDetails) {
                Text(
                    text = if (state.isTvConnected && state.selectedTvIp.isNotEmpty())
                        "TV: ${state.selectedTvName}\nVia: ${state.selectedVia}\nAddress: ${state.selectedTvIp}"
                    else if (state.savedTvIp.isNotEmpty())
                        "Last Paired TV: ${state.savedTvName} (Not currently connected)"
                    else "No TV paired yet.",
                    color = MirrorColors.InkSecondary,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        ObsidianCard {
            Text(
                text = "Also Works on Web Browser",
                color = MirrorColors.InkPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Anyone on the same Wi-Fi or Hotspot can also open the Mirror BY RAHUL Web Companion in their browser to cast links or control TV playback.",
                color = MirrorColors.InkSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun WelcomeOnboardingOverlay(
    step: Int,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    val titles = listOf(
        "Find & Connect Effortlessly",
        "1-Phone Hotspot Ready",
        "Lock Screen Video Cast"
    )
    val descs = listOf(
        "Tap Search Devices or scan the TV Quick Pair QR to unlock Screen Share, Video Cast & TV Remote.",
        "No home router needed — turn on Phone Hotspot, connect TV, and pair directly.",
        "Pick any gallery video or web stream and lock your phone while the TV keeps playing seamlessly."
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE6050507))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        ObsidianCard(highlighted = true, padding = 24.dp) {
            Text(
                text = "STEP ${step + 1} OF 3",
                color = MirrorColors.GoldChampagne,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = titles[step.coerceIn(0, 2)],
                color = MirrorColors.InkPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = descs[step.coerceIn(0, 2)],
                color = MirrorColors.InkSecondary,
                fontSize = 13.5.sp
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ObsidianChipButton("Skip", onClick = onSkip)
                ObsidianChipButton(if (step < 2) "Next" else "Get Started", accent = true, onClick = onNext)
            }
        }
    }
}

@Composable
private fun PhoneBlackoutOverlay(onWake: () -> Unit) {
    var lastTapMs by remember { mutableLongStateOf(0L) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures {
                    val now = System.currentTimeMillis()
                    if (now - lastTapMs < 420L) onWake() else lastTapMs = now
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "OLED Saver Active\nDouble-tap anywhere to wake phone screen",
            color = Color(0xFF45433D),
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

private fun formatClock(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}
