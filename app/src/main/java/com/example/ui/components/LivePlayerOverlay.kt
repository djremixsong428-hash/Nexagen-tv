package com.example.ui.components

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.AspectRatioMode
import com.example.data.StreamQuality
import com.example.data.TvChannel
import com.example.media.PlaybackUiState
import com.example.media.TrackOption
import com.example.media.TvPlayerController
import com.example.ui.theme.BrandCoralRed
import com.example.ui.theme.CardBorderSubtle
import com.example.ui.theme.CardSlate
import com.example.ui.theme.CardSlateFocused
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.LiveIndicatorRed
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PillSecondaryBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun LivePlayerOverlay(
    channel: TvChannel,
    channels: List<TvChannel>,
    streamQuality: StreamQuality,
    aspectRatioMode: AspectRatioMode,
    lowRamRgb565: Boolean,
    isFavourite: Boolean,
    isMiniPreview: Boolean,
    onToggleMiniPreview: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onClose: () -> Unit,
    onZapChannel: (Int) -> Unit,
    onSelectChannel: (TvChannel) -> Unit,
    onOpenSources: () -> Unit,
    onToggleFavourite: (TvChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val playerController = remember { TvPlayerController(context) }

    val playbackState by playerController.playbackState.collectAsState()
    val audioTracks by playerController.audioTracks.collectAsState()
    val subtitleTracks by playerController.subtitleTracks.collectAsState()
    val subtitlesDisabled by playerController.subtitlesDisabled.collectAsState()

    val rootFocusRequester = remember { FocusRequester() }
    var osdVisible by remember { mutableStateOf(true) }
    var osdActionActive by remember { mutableStateOf(false) }
    var osdInteractionNonce by remember { mutableIntStateOf(0) }
    var focusedQuickAction by remember { mutableStateOf(OsdQuickAction.PLAY_PAUSE) }
    var tracksDrawerOpen by remember { mutableStateOf(false) }
    var quickMenuDrawerOpen by remember { mutableStateOf(false) }

    fun showOsdAndResetTimer() {
        osdVisible = true
        osdInteractionNonce++
    }

    fun handleQuickAction(action: OsdQuickAction) {
        showOsdAndResetTimer()
        when (action) {
            OsdQuickAction.PLAY_PAUSE -> playerController.togglePlayPause()
            OsdQuickAction.TRACKS -> {
                quickMenuDrawerOpen = false
                tracksDrawerOpen = !tracksDrawerOpen
            }
            OsdQuickAction.ASPECT -> onCycleAspectRatio()
            OsdQuickAction.MINI -> onToggleMiniPreview()
            OsdQuickAction.FAVOURITE -> onToggleFavourite(channel)
            OsdQuickAction.GUIDE -> {
                tracksDrawerOpen = false
                quickMenuDrawerOpen = !quickMenuDrawerOpen
            }
        }
    }

    fun handlePlayerBack() {
        when {
            quickMenuDrawerOpen -> {
                quickMenuDrawerOpen = false
                showOsdAndResetTimer()
                runCatching { rootFocusRequester.requestFocus() }
            }
            tracksDrawerOpen -> {
                tracksDrawerOpen = false
                showOsdAndResetTimer()
                runCatching { rootFocusRequester.requestFocus() }
            }
            osdVisible && !isMiniPreview -> {
                osdVisible = false
                osdActionActive = false
            }
            isMiniPreview -> onToggleMiniPreview()
            else -> onClose()
        }
    }

    BackHandler { handlePlayerBack() }

    var activeExoPlayer by remember { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
    LaunchedEffect(channel.id, streamQuality) {
        activeExoPlayer = playerController.prepareAndPlay(channel, streamQuality)
    }

    // Auto-hide OSD after 4.5s of no D-pad input (kept visible when paused, error, or drawers open)
    LaunchedEffect(osdVisible, osdInteractionNonce, tracksDrawerOpen, quickMenuDrawerOpen, playbackState) {
        val shouldAutoHide = osdVisible &&
            !isMiniPreview &&
            !tracksDrawerOpen &&
            !quickMenuDrawerOpen &&
            playbackState !is PlaybackUiState.Error &&
            playbackState !is PlaybackUiState.Paused
        if (shouldAutoHide) {
            delay(4_500L)
            osdVisible = false
            osdActionActive = false
        }
    }

    // Strict thermal/CPU rule: immediately stop & release ExoPlayer on ON_PAUSE/ON_STOP/exit
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    playerController.stopAndReleaseForBackground()
                    activeExoPlayer = null
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (activeExoPlayer == null) {
                        activeExoPlayer = playerController.resumeFromBackgroundIfNeeded()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            activeExoPlayer = null
            playerController.release()
        }
    }

    LaunchedEffect(isMiniPreview, tracksDrawerOpen, quickMenuDrawerOpen) {
        if (!isMiniPreview && !tracksDrawerOpen && !quickMenuDrawerOpen) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    val resizeMode = when (aspectRatioMode) {
        AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }

    val containerModifier = if (isMiniPreview) {
        modifier
            .padding(24.dp)
            .size(width = 320.dp, height = 180.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, FocusBorderWhite, RoundedCornerShape(12.dp))
            .background(Color.Black)
            .tvClickable(onClick = onToggleMiniPreview)
            .testTag("mini_player_preview")
    } else {
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                val isFirstDown = keyEvent.nativeKeyEvent.repeatCount == 0

                // Always allow MENU to toggle Quick Source/EPG drawer immediately
                if (keyEvent.key == Key.Menu && isFirstDown) {
                    tracksDrawerOpen = false
                    quickMenuDrawerOpen = !quickMenuDrawerOpen
                    if (quickMenuDrawerOpen) {
                        osdVisible = true
                        osdActionActive = false
                    } else {
                        showOsdAndResetTimer()
                    }
                    return@onPreviewKeyEvent true
                }

                // Always allow hardware media play/pause keys to control playback
                when (keyEvent.key) {
                    Key.MediaPlayPause -> {
                        if (isFirstDown) handleQuickAction(OsdQuickAction.PLAY_PAUSE)
                        return@onPreviewKeyEvent true
                    }
                    Key.MediaPlay -> {
                        if (playbackState is PlaybackUiState.Paused) {
                            playerController.togglePlayPause()
                        }
                        showOsdAndResetTimer()
                        return@onPreviewKeyEvent true
                    }
                    Key.MediaPause -> {
                        if (playbackState !is PlaybackUiState.Paused) {
                            playerController.togglePlayPause()
                        }
                        showOsdAndResetTimer()
                        return@onPreviewKeyEvent true
                    }
                    Key.Escape -> {
                        handlePlayerBack()
                        return@onPreviewKeyEvent true
                    }
                    else -> Unit
                }

                // Let D-pad navigate freely inside open Track / Quick EPG drawers
                if (tracksDrawerOpen || quickMenuDrawerOpen) {
                    return@onPreviewKeyEvent false
                }

                when (keyEvent.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!isFirstDown) return@onPreviewKeyEvent true
                        if (osdVisible) {
                            if (osdActionActive) {
                                handleQuickAction(focusedQuickAction)
                            } else {
                                osdVisible = false
                                osdActionActive = false
                            }
                        } else {
                            osdActionActive = false
                            showOsdAndResetTimer()
                        }
                        true
                    }
                    Key.DirectionUp, Key.ChannelUp -> {
                        onZapChannel(1)
                        osdActionActive = false
                        showOsdAndResetTimer()
                        true
                    }
                    Key.DirectionDown, Key.ChannelDown -> {
                        onZapChannel(-1)
                        osdActionActive = false
                        showOsdAndResetTimer()
                        true
                    }
                    Key.DirectionLeft -> {
                        if (osdVisible) {
                            val entries = OsdQuickAction.entries
                            if (osdActionActive) {
                                val prev = (focusedQuickAction.ordinal - 1 + entries.size) % entries.size
                                focusedQuickAction = entries[prev]
                            } else {
                                osdActionActive = true
                            }
                            osdInteractionNonce++
                        } else {
                            osdActionActive = true
                            showOsdAndResetTimer()
                        }
                        true
                    }
                    Key.DirectionRight -> {
                        if (osdVisible) {
                            val entries = OsdQuickAction.entries
                            if (osdActionActive) {
                                val next = (focusedQuickAction.ordinal + 1) % entries.size
                                focusedQuickAction = entries[next]
                            } else {
                                osdActionActive = true
                            }
                            osdInteractionNonce++
                        } else {
                            osdActionActive = true
                            showOsdAndResetTimer()
                        }
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    if (!tracksDrawerOpen && !quickMenuDrawerOpen) {
                        if (osdVisible) {
                            osdVisible = false
                            osdActionActive = false
                        } else {
                            osdActionActive = false
                            showOsdAndResetTimer()
                        }
                    }
                }
            }
            .testTag("live_player_overlay")
    }

    Box(modifier = containerModifier) {
        // Dedicated ExoPlayer surface — non-focusable so PlayerView never swallows D-pad events
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    this.resizeMode = resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    player = activeExoPlayer
                }
            },
            update = { view ->
                if (view.player !== activeExoPlayer) view.player = activeExoPlayer
                if (view.resizeMode != resizeMode) view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isMiniPreview) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(ObsidianBg.copy(alpha = 0.85f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(LiveIndicatorRed))
                Text(
                    text = "${channel.number} · ${channel.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
            }
            return@Box
        }

        // Buffering / Retrying / Error overlays
        when (val state = playbackState) {
            is PlaybackUiState.Buffering -> {
                StatusIndicatorCard(
                    modifier = Modifier.align(Alignment.Center),
                    text = stringResource(R.string.player_buffering),
                    showSpinner = true
                )
            }

            is PlaybackUiState.Retrying -> {
                StatusIndicatorCard(
                    modifier = Modifier.align(Alignment.Center),
                    text = stringResource(R.string.player_retrying, state.attempt),
                    showSpinner = true
                )
            }

            is PlaybackUiState.Error -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBg.copy(alpha = 0.92f))
                        .border(1.dp, CardBorderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 28.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.player_error_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    PlayerHudBackChip(
                        label = stringResource(R.string.player_retry),
                        icon = Icons.Rounded.Refresh,
                        onClick = { playerController.prepareAndPlay(channel, streamQuality) }
                    )
                }
            }

            else -> Unit
        }

        // Top compact Back chip when OSD is visible
        AnimatedVisibility(
            visible = osdVisible || playbackState is PlaybackUiState.Error,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            PlayerHudBackChip(
                label = stringResource(R.string.player_back),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                allowFocus = playbackState is PlaybackUiState.Error,
                onClick = onClose,
                modifier = Modifier.testTag("player_back_button")
            )
        }

        // Bottom Translucent EPG Mini-Guide OSD (~18-22% height, zero blur, isolated ticker)
        AnimatedVisibility(
            visible = osdVisible || playbackState is PlaybackUiState.Paused,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            PlayerOsdMiniGuide(
                channel = channel,
                isPaused = playbackState is PlaybackUiState.Paused,
                isFavourite = isFavourite,
                lowRamRgb565 = lowRamRgb565,
                aspectRatioMode = aspectRatioMode,
                focusedQuickAction = focusedQuickAction,
                osdActionActive = osdActionActive,
                onQuickActionClick = ::handleQuickAction
            )
        }

        // Audio / Subtitle Track Selector Panel
        if (tracksDrawerOpen) {
            TrackSelectorModal(
                audioTracks = audioTracks,
                subtitleTracks = subtitleTracks,
                subtitlesDisabled = subtitlesDisabled,
                onSelectTrack = { opt ->
                    playerController.selectTrack(opt)
                    osdInteractionNonce++
                },
                onDisableSubtitles = {
                    playerController.disableSubtitles()
                    osdInteractionNonce++
                },
                onDismiss = {
                    tracksDrawerOpen = false
                    showOsdAndResetTimer()
                    runCatching { rootFocusRequester.requestFocus() }
                },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }

        // Quick Source / EPG Drawer (toggled by Fire TV KEYCODE_MENU or EPG action pill)
        if (quickMenuDrawerOpen) {
            QuickSourceEpgDrawer(
                currentChannel = channel,
                channels = channels,
                streamQuality = streamQuality,
                aspectRatioMode = aspectRatioMode,
                onSelectChannel = { selected ->
                    quickMenuDrawerOpen = false
                    onSelectChannel(selected)
                    showOsdAndResetTimer()
                },
                onOpenAudioTracks = {
                    quickMenuDrawerOpen = false
                    tracksDrawerOpen = true
                },
                onCycleAspectRatio = {
                    onCycleAspectRatio()
                    osdInteractionNonce++
                },
                onOpenSources = {
                    quickMenuDrawerOpen = false
                    onOpenSources()
                },
                onDismiss = {
                    quickMenuDrawerOpen = false
                    showOsdAndResetTimer()
                    runCatching { rootFocusRequester.requestFocus() }
                },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

@Composable
private fun StatusIndicatorCard(
    text: String,
    showSpinner: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianBg.copy(alpha = 0.82f))
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showSpinner) {
            CircularProgressIndicator(
                color = EpgProgressBlue,
                strokeWidth = 3.dp,
                modifier = Modifier.size(34.dp)
            )
        }
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
private fun TrackSelectorModal(
    audioTracks: List<TrackOption>,
    subtitleTracks: List<TrackOption>,
    subtitlesDisabled: Boolean,
    onSelectTrack: (TrackOption) -> Unit,
    onDisableSubtitles: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(28.dp)
            .widthIn(min = 260.dp, max = 320.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xEE0B1526))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.player_tracks), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
            }
        }

        Text(stringResource(R.string.player_audio_tracks), style = MaterialTheme.typography.labelLarge, color = TextSecondary)
        if (audioTracks.isEmpty()) {
            Text("Default stream audio", style = MaterialTheme.typography.labelMedium, color = TextMuted)
        } else {
            audioTracks.forEach { track ->
                TrackOptionRow(
                    label = track.label,
                    selected = track.isSelected,
                    onClick = { onSelectTrack(track) }
                )
            }
        }

        Text(stringResource(R.string.player_subtitle_tracks), style = MaterialTheme.typography.labelLarge, color = TextSecondary)
        TrackOptionRow(
            label = stringResource(R.string.player_subtitles_off),
            selected = subtitlesDisabled || subtitleTracks.none { it.isSelected },
            onClick = onDisableSubtitles
        )
        subtitleTracks.forEach { track ->
            TrackOptionRow(
                label = track.label,
                selected = track.isSelected,
                onClick = { onSelectTrack(track) }
            )
        }
    }
}

@Composable
private fun TrackOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) BrandCoralRed else if (focused) CardSlateFocused else PillSecondaryBg)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(8.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
    }
}

@Composable
private fun PlayerHudBackChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    allowFocus: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "hud_back_scale"
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(Color(0xCC0B1526))
            .border(
                width = if (focused) 1.6.dp else 1.dp,
                color = if (focused) FocusBorderWhite else Color(0x33FFFFFF),
                shape = RoundedCornerShape(50)
            )
            .focusProperties { canFocus = allowFocus }
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary
        )
    }
}

@Composable
private fun QuickSourceEpgDrawer(
    currentChannel: TvChannel,
    channels: List<TvChannel>,
    streamQuality: StreamQuality,
    aspectRatioMode: AspectRatioMode,
    onSelectChannel: (TvChannel) -> Unit,
    onOpenAudioTracks: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onOpenSources: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .padding(24.dp)
            .widthIn(min = 290.dp, max = 350.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xEE0B1526))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
            .padding(16.dp)
            .testTag("quick_source_epg_drawer"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Quick EPG & Source",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )
                Text(
                    text = "${streamQuality.label} · HW Decode",
                    style = MaterialTheme.typography.labelMedium,
                    color = EpgProgressBlue
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
            }
        }

        // Quick playback / source controls row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DrawerActionChip(
                icon = Icons.Rounded.ClosedCaption,
                label = "Audio",
                onClick = onOpenAudioTracks,
                modifier = Modifier.weight(1f).focusRequester(firstFocus)
            )
            DrawerActionChip(
                icon = Icons.Rounded.AspectRatio,
                label = aspectRatioMode.label,
                onClick = onCycleAspectRatio,
                modifier = Modifier.weight(1f)
            )
            DrawerActionChip(
                icon = Icons.Rounded.Settings,
                label = "Sources",
                onClick = onOpenSources,
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = "Channels · ${channels.size}",
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .widthIn(max = 350.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(
                items = channels,
                key = { it.id },
                contentType = { "quick_epg_channel" }
            ) { item ->
                val isCurrent = item.id == currentChannel.id
                TrackOptionRow(
                    label = "${item.number} · ${item.name} — ${item.showTitle}",
                    selected = isCurrent,
                    onClick = { onSelectChannel(item) }
                )
            }
        }
    }
}

@Composable
private fun DrawerActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) CardSlateFocused else PillSecondaryBg)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(8.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(14.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextPrimary, maxLines = 1)
    }
}
