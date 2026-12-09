package com.aura.mirror.phone.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.mirror.phone.R
import com.aura.mirror.protocol.AuraProtocol

@Composable
fun LivingStatusIsland(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    val haptic = LocalHapticFeedback.current
    val pulseTransition = rememberInfiniteTransition(label = "islandPulse")
    val dotScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.32f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotScale"
    )
    val radarSpin by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarSpin"
    )

    val statusDotColor by animateColorAsState(
        targetValue = when {
            state.isMirroring -> MirrorColors.Emerald
            state.castSnapshot.active -> MirrorColors.GoldChampagne
            state.isTvConnected -> MirrorColors.Emerald
            else -> MirrorColors.GoldChampagne
        },
        label = "dotColor"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(26.dp),
        color = MirrorColors.GlassSurface.copy(alpha = 0.94f),
        border = BorderStroke(
            1.dp,
            if (state.isTvConnected)
                MirrorColors.GoldChampagne.copy(alpha = 0.55f)
            else MirrorColors.GoldHairline
        ),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.brand_logo_rahul),
                contentDescription = AuraProtocol.BRAND_NAME,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(1.dp, MirrorColors.GoldHairline, CircleShape)
            )

            Spacer(Modifier.width(10.dp))

            if (!state.isTvConnected) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = AuraProtocol.BRAND_NAME,
                        color = MirrorColors.InkPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .scale(if (state.scanning) dotScale else 1f)
                                .clip(CircleShape)
                                .background(MirrorColors.GoldChampagne)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.scanning) "Scanning nearby TVs…" else "Pair & Connect TV to start",
                            color = MirrorColors.GoldChampagne,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .height(36.dp)
                        .springPressScale {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onScanQr()
                        },
                    shape = CircleShape,
                    color = MirrorColors.GoldChampagne.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MirrorColors.GoldChampagne.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_qr_scan),
                            contentDescription = "Scan TV QR",
                            modifier = Modifier.size(16.dp),
                            colorFilter = ColorFilter.tint(MirrorColors.GoldBright)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "QR Pair",
                            color = MirrorColors.GoldBright,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onOpenPicker()
                        }
                        .padding(vertical = 2.dp, horizontal = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .scale(dotScale)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Spacer(Modifier.width(7.dp))
                        AnimatedContent(
                            targetState = state.selectedTvName.ifBlank { "Smart TV" },
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInVertically { it / 3 })
                                    .togetherWith(fadeOut(tween(140)))
                            },
                            label = "tvNameAnim"
                        ) { label ->
                            Text(
                                text = label,
                                color = MirrorColors.InkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = when {
                            state.isMirroring -> "Mirroring Live • ${AuraProtocol.routeLabel(state.audioRoute)}"
                            state.castSnapshot.active -> "Lock-Safe Cast • ${AuraProtocol.routeLabel(state.audioRoute)}"
                            else -> "Connected via ${state.selectedVia}"
                        },
                        color = MirrorColors.Emerald,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Quick TV Switcher Icon
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .springPressScale {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onOpenPicker()
                        },
                    shape = CircleShape,
                    color = MirrorColors.ElevatedSurface,
                    border = BorderStroke(1.dp, MirrorColors.GoldHairline)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(R.drawable.ic_search_radar),
                            contentDescription = "Switch TV",
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(if (state.scanning) radarSpin else 0f),
                            colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne)
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Disconnect / Change TV pill
                Surface(
                    modifier = Modifier
                        .height(36.dp)
                        .springPressScale {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onDisconnectTv()
                        },
                    shape = CircleShape,
                    color = MirrorColors.Crimson.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MirrorColors.Crimson.copy(alpha = 0.5f))
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Change",
                            color = MirrorColors.Crimson,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GoldPrimaryButton(
    text: String,
    @DrawableRes iconRes: Int? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .height(50.dp)
            .springPressScale(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = RoundedCornerShape(999.dp),
        color = Color.Transparent,
        shadowElevation = 10.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        if (enabled) {
                            listOf(
                                Color(0xFFF6E299),
                                MirrorColors.GoldChampagne,
                                Color(0xFFC59534)
                            )
                        } else {
                            listOf(
                                Color(0xFF474233),
                                Color(0xFF332F25)
                            )
                        }
                    )
                )
                .border(1.dp, Color(0x88FFF3CE), RoundedCornerShape(999.dp)),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 18.dp)
            ) {
                if (iconRes != null) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        colorFilter = ColorFilter.tint(Color(0xFF050507))
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    color = Color(0xFF050507),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun SlidingSegmentedPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp
) {
    val haptic = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))

    Surface(
        modifier = modifier.height(height),
        shape = RoundedCornerShape(999.dp),
        color = MirrorColors.Obsidian,
        border = BorderStroke(1.dp, MirrorColors.GoldHairline)
    ) {
        BoxWithConstraints(modifier = Modifier.padding(3.dp)) {
            val count = options.size.coerceAtLeast(1)
            val segWidth = maxWidth / count
            val offsetX by animateDpAsState(
                targetValue = segWidth * safeIndex,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "pillSlide"
            )

            Box(
                modifier = Modifier
                    .offset(x = offsetX)
                    .width(segWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MirrorColors.GoldChampagne.copy(alpha = 0.28f),
                                MirrorColors.GoldBright.copy(alpha = 0.18f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        MirrorColors.GoldChampagne.copy(alpha = 0.65f),
                        RoundedCornerShape(999.dp)
                    )
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { idx, label ->
                    val active = idx == safeIndex
                    val color by animateColorAsState(
                        targetValue = if (active) MirrorColors.GoldBright else MirrorColors.InkSecondary,
                        label = "segTxt"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = color,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AudioOutputSelector(
    selectedRoute: Int,
    subtitle: String,
    onSelect: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val items = listOf(
        Triple(AuraProtocol.AUDIO_ROUTE_BOTH, "Both", R.drawable.ic_audio_both),
        Triple(AuraProtocol.AUDIO_ROUTE_TV, "TV Only", R.drawable.ic_audio_tv),
        Triple(AuraProtocol.AUDIO_ROUTE_PHONE, "Phone", R.drawable.ic_audio_phone),
        Triple(AuraProtocol.AUDIO_ROUTE_MUTE, "Mute", R.drawable.ic_audio_mute)
    )

    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Audio Output",
                color = MirrorColors.InkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = AuraProtocol.routeLabel(selectedRoute),
                color = MirrorColors.GoldChampagne,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { (route, label, iconRes) ->
                val active = route == selectedRoute
                val borderColor by animateColorAsState(
                    targetValue = if (active) MirrorColors.GoldChampagne else MirrorColors.GoldHairline,
                    label = "audioBorder"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (active) MirrorColors.GoldChampagne.copy(alpha = 0.16f) else MirrorColors.Obsidian,
                    label = "audioBg"
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .springPressScale {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(route)
                        },
                    shape = RoundedCornerShape(16.dp),
                    color = bgColor,
                    border = BorderStroke(if (active) 1.3.dp else 1.dp, borderColor)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = label,
                            modifier = Modifier.size(20.dp),
                            colorFilter = ColorFilter.tint(
                                if (active) MirrorColors.GoldBright else MirrorColors.InkSecondary
                            )
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = label,
                            color = if (active) MirrorColors.GoldBright else MirrorColors.InkSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            color = MirrorColors.InkMuted,
            fontSize = 11.5.sp
        )
    }
}

@Composable
fun FloatingLuxuryDock(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    val haptic = LocalHapticFeedback.current
    val navItems = listOf(
        Pair(if (state.isTvConnected) "Mirror" else "Connect", R.drawable.ic_mirror_phone),
        Pair("Cast", R.drawable.ic_cast_tv),
        Pair("Drive", R.drawable.ic_folder_video),
        Pair("Remote", R.drawable.ic_remote_pad)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(
            visible = state.castSnapshot.active && state.activeTab != 1,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clickable { callbacks.onSelectTab(1) },
                shape = RoundedCornerShape(20.dp),
                color = MirrorColors.ElevatedSurface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MirrorColors.GoldChampagne.copy(alpha = 0.5f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_film_play),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        colorFilter = ColorFilter.tint(MirrorColors.GoldChampagne)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.castSnapshot.title.ifBlank { "Playing on TV" },
                            color = MirrorColors.InkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Lock-safe video cast active",
                            color = MirrorColors.Emerald,
                            fontSize = 10.5.sp
                        )
                    }
                    Surface(
                        modifier = Modifier.springPressScale { callbacks.onCastTogglePlay() },
                        shape = CircleShape,
                        color = MirrorColors.GoldChampagne.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, MirrorColors.GoldChampagne)
                    ) {
                        Text(
                            text = if (state.castSnapshot.state == "playing") "Pause" else "Play",
                            color = MirrorColors.GoldBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        modifier = Modifier.springPressScale { callbacks.onCastStop() },
                        shape = CircleShape,
                        color = MirrorColors.Crimson.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MirrorColors.Crimson.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "Stop",
                            color = MirrorColors.Crimson,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MirrorColors.GlassSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MirrorColors.GoldHairline),
            shadowElevation = 14.dp
        ) {
            BoxWithConstraints(modifier = Modifier.padding(5.dp)) {
                val itemW = maxWidth / navItems.size
                val indicatorOffset by animateDpAsState(
                    targetValue = itemW * state.activeTab.coerceIn(0, navItems.lastIndex),
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "dockSlide"
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(itemW)
                        .height(52.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MirrorColors.GoldChampagne.copy(alpha = 0.22f),
                                    MirrorColors.GoldChampagne.copy(alpha = 0.08f)
                                )
                            )
                        )
                        .border(
                            1.dp,
                            MirrorColors.GoldChampagne.copy(alpha = 0.5f),
                            RoundedCornerShape(22.dp)
                        )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    navItems.forEachIndexed { idx, (label, iconRes) ->
                        val active = idx == state.activeTab
                        val tint by animateColorAsState(
                            targetValue = if (active) MirrorColors.GoldBright else MirrorColors.InkSecondary,
                            label = "dockTint"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    callbacks.onSelectTab(idx)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(iconRes),
                                contentDescription = label,
                                modifier = Modifier.size(19.dp),
                                colorFilter = ColorFilter.tint(tint)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = label,
                                color = tint,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvPickerBottomSheet(
    state: PhoneUiState,
    callbacks: PhoneUiCallbacks
) {
    if (!state.showPickerSheet) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAdvancedIp by remember { mutableStateOf(false) }
    var renamingTv by remember { mutableStateOf<Pair<String, String>?>(null) }

    ModalBottomSheet(
        onDismissRequest = callbacks::onClosePicker,
        sheetState = sheetState,
        containerColor = MirrorColors.GlassSurface,
        contentColor = MirrorColors.InkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Switch Smart TV",
                        color = MirrorColors.InkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "TVs running Mirror BY RAHUL nearby",
                        color = MirrorColors.InkSecondary,
                        fontSize = 12.sp
                    )
                }
                ObsidianChipButton(
                    text = if (state.scanning) "Scanning…" else "Rescan",
                    accent = true,
                    onClick = callbacks::onRescanPicker
                )
            }

            Spacer(Modifier.height(14.dp))

            if (state.discoveredTvs.isEmpty()) {
                ObsidianCard {
                    Text(
                        text = if (state.scanning) "Looking for TVs nearby…" else "No TVs found on current Wi-Fi or Hotspot.",
                        color = MirrorColors.GoldChampagne,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Make sure Mirror BY RAHUL is open on your TV, or connect with QR Pair.",
                        color = MirrorColors.InkSecondary,
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.discoveredTvs) { tv ->
                        val active = tv.ip == state.selectedTvIp && state.isTvConnected
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .springPressScale { callbacks.onSelectDiscoveredTv(tv) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (active) MirrorColors.GoldChampagne.copy(alpha = 0.14f) else MirrorColors.Obsidian,
                            border = BorderStroke(
                                if (active) 1.4.dp else 1.dp,
                                if (active) MirrorColors.GoldChampagne else MirrorColors.GoldHairline
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tv.name,
                                        color = MirrorColors.InkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${tv.via} • ${tv.latencyMs}ms",
                                        color = MirrorColors.InkSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                                ObsidianChipButton(
                                    text = "Rename",
                                    onClick = { renamingTv = tv.ip to tv.name }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAdvancedIp = !showAdvancedIp }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showAdvancedIp) "Hide manual IP fallback" else "Advanced: Enter TV IP manually",
                    color = MirrorColors.InkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            AnimatedVisibility(visible = showAdvancedIp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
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
                        shape = RoundedCornerShape(16.dp)
                    )
                    ObsidianChipButton(text = "Connect", accent = true, onClick = {
                        callbacks.onClosePicker()
                        callbacks.onConnectManualIp()
                    })
                }
            }
        }
    }

    renamingTv?.let { (ip, oldName) ->
        var draft by remember(ip) { mutableStateOf(oldName) }
        AlertDialog(
            onDismissRequest = { renamingTv = null },
            containerColor = MirrorColors.GlassSurface,
            title = { Text("Rename TV", color = MirrorColors.InkPrimary) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MirrorColors.GoldChampagne,
                        unfocusedBorderColor = MirrorColors.GoldHairline,
                        focusedTextColor = MirrorColors.InkPrimary,
                        unfocusedTextColor = MirrorColors.InkPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = draft.trim()
                    if (clean.isNotEmpty()) callbacks.onRenameTv(ip, clean)
                    renamingTv = null
                }) {
                    Text("Save", color = MirrorColors.GoldBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTv = null }) {
                    Text("Cancel", color = MirrorColors.InkSecondary)
                }
            }
        )
    }
}

@Composable
fun ObsidianChipButton(
    text: String,
    accent: Boolean = false,
    danger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderColor = when {
        danger -> MirrorColors.Crimson.copy(alpha = 0.65f)
        accent -> MirrorColors.GoldChampagne.copy(alpha = 0.7f)
        else -> MirrorColors.GoldHairline
    }
    val bgColor = when {
        danger -> MirrorColors.Crimson.copy(alpha = 0.14f)
        accent -> MirrorColors.GoldChampagne.copy(alpha = 0.16f)
        else -> MirrorColors.Obsidian
    }
    val textColor = when {
        danger -> MirrorColors.Crimson
        accent -> MirrorColors.GoldBright
        else -> MirrorColors.InkPrimary
    }

    Surface(
        modifier = modifier.springPressScale(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}
