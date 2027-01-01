package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.TopNavTab
import com.example.data.buildMoviesCatalog
import com.example.data.buildSerialsCatalog
import com.example.ui.components.ChannelRailSection
import com.example.ui.components.ClassicTvOverlay
import com.example.ui.components.HeroBackdropLayer
import com.example.ui.components.HeroContentSection
import com.example.ui.components.LivePlayerOverlay
import com.example.ui.components.MoviesScreenContent
import com.example.ui.components.NextGenTopBar
import com.example.ui.components.SearchOverlay
import com.example.ui.components.SerialsScreenContent
import com.example.ui.components.SettingsAndSourceOverlay
import com.example.ui.state.ActiveOverlay
import com.example.ui.state.NextGenTvViewModel
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextPrimary

@Composable
fun NextGenTvApp(
    viewModel: NextGenTvViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    val rootScreenFocusRequester = remember { FocusRequester() }
    val activeTabFocusRequester = remember { FocusRequester() }
    val watchLiveFocusRequester = remember { FocusRequester() }
    val firstCardFocusRequester = remember { FocusRequester() }
    var topBarHasFocus by remember { mutableStateOf(false) }
    var rootHasFocus by remember { mutableStateOf(false) }

    // Trigger Room seeding and optional cooldown-gated source sync AFTER first frame draws
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        viewModel.startDeferredBootstrapAndSync()
    }

    // Freeze EPG ticker completely when Activity is paused/stopped (zero background CPU)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setAppResumed(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> viewModel.setAppResumed(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setAppResumed(false)
        }
    }

    val isPlaying = uiState.playingChannel != null
    // Guarantee initial Fire TV D-pad focus lands on Watch Live or first channel card (never stuck off-screen)
    LaunchedEffect(isPlaying, uiState.activeOverlay, uiState.isLoading) {
        if (!uiState.isLoading && !isPlaying && uiState.activeOverlay == ActiveOverlay.None) {
            androidx.compose.runtime.withFrameNanos { }
            val focusedWatch = runCatching { watchLiveFocusRequester.requestFocus() }.isSuccess
            if (!focusedWatch) {
                val focusedCard = runCatching { firstCardFocusRequester.requestFocus() }.isSuccess
                if (!focusedCard) {
                    runCatching { rootScreenFocusRequester.requestFocus() }
                }
            }
        }
    }

    // Do not trap users in top bar tabs on Fire TV Back button press
    BackHandler(
        enabled = !isPlaying &&
            uiState.activeOverlay == ActiveOverlay.None &&
            topBarHasFocus
    ) {
        runCatching { watchLiveFocusRequester.requestFocus() }
    }

    val onOpenSearch = remember(viewModel) { { viewModel.openOverlay(ActiveOverlay.Search) } }
    val onOpenClassicTv = remember(viewModel) { { viewModel.openOverlay(ActiveOverlay.ClassicTv) } }
    val onOpenSettings = remember(viewModel) { { viewModel.openOverlay(ActiveOverlay.Settings) } }
    val onOpenChannels = remember(viewModel) { { viewModel.selectTab(TopNavTab.INDIA_TV) } }
    val onOpenSourcesFromPlayer = remember(viewModel) {
        {
            viewModel.closePlayer()
            viewModel.openOverlay(ActiveOverlay.Settings)
        }
    }
    val onSelectTabStable = remember(viewModel) { viewModel::selectTab }
    val onSelectRegionStable = remember(viewModel) { viewModel::selectRegion }
    val onWatchLiveStable = remember(viewModel) { viewModel::watchLive }
    val onToggleFavouriteStable = remember(viewModel) { viewModel::toggleFavourite }
    val onChannelFocusedStable = remember(viewModel) { viewModel::onChannelFocused }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .focusRequester(rootScreenFocusRequester)
            .onFocusChanged { rootHasFocus = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (keyEvent.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent false
                if (isPlaying || uiState.activeOverlay != ActiveOverlay.None) {
                    return@onPreviewKeyEvent false
                }
                when (keyEvent.key) {
                    Key.MediaPlayPause, Key.MediaPlay -> {
                        uiState.heroChannel?.let(onWatchLiveStable)
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (rootHasFocus) {
                            uiState.heroChannel?.let(onWatchLiveStable)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
    ) {
        val compactMode = maxHeight < 480.dp || maxWidth < 860.dp

        when {
            uiState.errorMessage != null && uiState.heroChannel == null -> {
                Text(
                    text = uiState.errorMessage ?: "Unable to load NextGenTV",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            else -> {
                val hero = uiState.heroChannel
                if (hero != null) {
                    // 1. Pre-scrimmed, off-screen cached hero backdrop with 200ms alpha crossfade
                    HeroBackdropLayer(backdropRes = hero.backdropRes)

                    // 2. Shared Top Bar + Tab Content (Home / Movies / Serials / INDIA TV / Favourites)
                    val moviesCatalog = remember(uiState.allChannels) {
                        buildMoviesCatalog(uiState.allChannels)
                    }
                    val serialsCatalog = remember(uiState.allChannels) {
                        buildSerialsCatalog(uiState.allChannels)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                bottom = if (uiState.activeTab == TopNavTab.MOVIES || uiState.activeTab == TopNavTab.SERIALS) {
                                    0.dp
                                } else if (compactMode) {
                                    12.dp
                                } else {
                                    22.dp
                                }
                            ),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        NextGenTopBar(
                            activeTab = uiState.activeTab,
                            selectedRegion = uiState.selectedRegion,
                            regions = uiState.regions,
                            activeTabFocusRequester = activeTabFocusRequester,
                            downFocusRequester = watchLiveFocusRequester,
                            compactMode = compactMode,
                            onSelectTab = onSelectTabStable,
                            onSearchClick = onOpenSearch,
                            onClassicTvClick = onOpenClassicTv,
                            onRegionSelected = onSelectRegionStable,
                            onSettingsClick = onOpenSettings,
                            modifier = Modifier.onFocusChanged { topBarHasFocus = it.hasFocus }
                        )

                        when (uiState.activeTab) {
                            TopNavTab.MOVIES -> {
                                MoviesScreenContent(
                                    movies = moviesCatalog,
                                    lowRamRgb565 = uiState.lowRamRgb565,
                                    compactMode = compactMode,
                                    watchNowFocusRequester = watchLiveFocusRequester,
                                    upFocusRequester = activeTabFocusRequester,
                                    onPlayMedia = onWatchLiveStable,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            TopNavTab.SERIALS -> {
                                SerialsScreenContent(
                                    serials = serialsCatalog,
                                    lowRamRgb565 = uiState.lowRamRgb565,
                                    compactMode = compactMode,
                                    watchNowFocusRequester = watchLiveFocusRequester,
                                    upFocusRequester = activeTabFocusRequester,
                                    onPlayMedia = onWatchLiveStable,
                                    onOpenChannels = onOpenChannels,
                                    onOpenSearch = onOpenSearch,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            else -> {
                                Spacer(modifier = Modifier.weight(1f))

                                HeroContentSection(
                                    channel = hero,
                                    isFavourite = hero.id in uiState.favouriteIds,
                                    lowRamRgb565 = uiState.lowRamRgb565,
                                    compactMode = compactMode,
                                    watchLiveFocusRequester = watchLiveFocusRequester,
                                    upFocusRequester = activeTabFocusRequester,
                                    downFocusRequester = if (uiState.railChannels.isNotEmpty()) {
                                        firstCardFocusRequester
                                    } else {
                                        activeTabFocusRequester
                                    },
                                    onWatchLive = onWatchLiveStable,
                                    onToggleFavourite = onToggleFavouriteStable
                                )

                                Spacer(modifier = Modifier.height(if (compactMode) 12.dp else 22.dp))

                                ChannelRailSection(
                                    title = uiState.railTitle,
                                    channels = uiState.railChannels,
                                    favouriteIds = uiState.favouriteIds,
                                    lowRamRgb565 = uiState.lowRamRgb565,
                                    compactMode = compactMode,
                                    firstCardFocusRequester = firstCardFocusRequester,
                                    upFocusRequester = watchLiveFocusRequester,
                                    onChannelFocused = onChannelFocusedStable,
                                    onChannelClicked = onWatchLiveStable
                                )
                            }
                        }
                    }
                }

                // 3. Overlays (Search / Classic TV Keypad / Settings)
                when (uiState.activeOverlay) {
                    ActiveOverlay.Search -> SearchOverlay(
                        query = uiState.searchQuery,
                        results = uiState.searchResults,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSelectChannel = viewModel::watchLive,
                        onClose = viewModel::closeOverlay
                    )

                    ActiveOverlay.ClassicTv -> ClassicTvOverlay(
                        keypadInput = uiState.classicKeypadInput,
                        channels = uiState.allChannels,
                        onDigit = viewModel::appendKeypadDigit,
                        onClear = viewModel::clearKeypad,
                        onTune = viewModel::tuneKeypadChannel,
                        onSelectChannel = viewModel::watchLive,
                        onClose = viewModel::closeOverlay
                    )

                    ActiveOverlay.Settings -> SettingsAndSourceOverlay(
                        currentQuality = uiState.streamQuality,
                        lowRamRgb565 = uiState.lowRamRgb565,
                        preferTsLiveStream = uiState.preferTsLiveStream,
                        savedM3uUrl = uiState.m3uPlaylistUrl,
                        savedEpgUrl = uiState.epgXmlUrl,
                        isSyncing = uiState.isSyncingPlaylist,
                        syncStatusMessage = uiState.syncStatusMessage,
                        xtreamProfiles = uiState.xtreamProfiles,
                        activeXtreamProfile = uiState.activeXtreamProfile,
                        xtreamAccountInfo = uiState.xtreamAccountInfo,
                        isValidatingXtream = uiState.isValidatingXtream,
                        xtreamErrorMessage = uiState.xtreamErrorMessage,
                        onSelectQuality = viewModel::setStreamQuality,
                        onToggleLowRam = viewModel::setLowRamRgb565,
                        onTogglePreferTs = viewModel::setPreferTsLiveStream,
                        onLoginXtream = viewModel::loginAndSyncXtream,
                        onSwitchProfile = viewModel::switchXtreamProfile,
                        onLogoutProfile = viewModel::logoutXtreamProfile,
                        onSyncM3u = viewModel::syncRemotePlaylist,
                        onResetToSample = viewModel::resetToSamplePlaylist,
                        currentVersionName = uiState.currentVersionName,
                        currentVersionCode = uiState.currentVersionCode,
                        contentVersionHash = uiState.contentVersionHash,
                        lastContentSyncMs = uiState.lastContentSyncMs,
                        updateManifestUrl = uiState.updateManifestUrl,
                        lastUpdateCheckMs = uiState.lastUpdateCheckMs,
                        apkUpdateState = uiState.apkUpdateState,
                        onSaveManifestUrl = viewModel::saveUpdateManifestUrl,
                        onCheckUpdate = viewModel::checkForAppUpdateManual,
                        onDownloadUpdate = viewModel::confirmDownloadAppUpdate,
                        onInstallUpdate = viewModel::installVerifiedApk,
                        onClose = viewModel::closeOverlay
                    )

                    ActiveOverlay.None -> Unit
                }

                // Subtle non-blocking "Updated" badge (shown strictly for 5s after a real background sync completes)
                AnimatedVisibility(
                    visible = uiState.showUpdatedBadge && !isPlaying && uiState.activeOverlay == ActiveOverlay.None,
                    enter = fadeIn(animationSpec = tween(120)),
                    exit = fadeOut(animationSpec = tween(120)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            top = if (compactMode) 48.dp else 64.dp,
                            end = if (compactMode) 24.dp else 44.dp
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xE0102A20))
                            .border(1.dp, Color(0xFF2EA043), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("sync_updated_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF56D364),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(com.example.R.string.badge_updated),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }
                }

                // 4. Full-screen or Mini-preview Media3/ExoPlayer Live Stream Player
                val playing = uiState.playingChannel
                if (playing != null) {
                    LivePlayerOverlay(
                        channel = playing,
                        channels = uiState.allChannels,
                        streamQuality = uiState.streamQuality,
                        aspectRatioMode = uiState.aspectRatioMode,
                        lowRamRgb565 = uiState.lowRamRgb565,
                        isFavourite = playing.id in uiState.favouriteIds,
                        isMiniPreview = uiState.isMiniPreview,
                        onToggleMiniPreview = viewModel::toggleMiniPreview,
                        onCycleAspectRatio = viewModel::cycleAspectRatio,
                        onClose = viewModel::closePlayer,
                        onZapChannel = viewModel::zapChannel,
                        onSelectChannel = onWatchLiveStable,
                        onOpenSources = onOpenSourcesFromPlayer,
                        onToggleFavourite = onToggleFavouriteStable,
                        modifier = if (uiState.isMiniPreview) {
                            Modifier.align(Alignment.BottomEnd)
                        } else {
                            Modifier
                        }
                    )
                }
            }
        }
    }
}
