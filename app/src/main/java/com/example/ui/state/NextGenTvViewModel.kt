package com.example.ui.state

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AspectRatioMode
import com.example.data.IptvRepository
import com.example.data.StreamQuality
import com.example.data.TopNavTab
import com.example.data.TvChannel
import com.example.data.TvPreferencesStore
import com.example.data.db.ChannelEntity
import com.example.data.db.EpgProgramEntity
import com.example.data.xtream.XtreamAccountInfo
import com.example.data.xtream.XtreamCredentialsStore
import com.example.data.xtream.XtreamProfile
import com.example.data.xtream.XtreamShortEpgItem
import android.os.SystemClock
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.BuildConfig
import com.example.data.update.ApkUpdateDownloadWorker
import com.example.data.update.ApkUpdateManager
import com.example.data.update.ApkUpdateManifest
import com.example.data.update.ApkUpdateState
import com.example.data.update.BackgroundUpdateScheduler
import com.example.data.update.InstallLaunchResult
import com.example.media.BackdropCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ActiveOverlay {
    data object None : ActiveOverlay
    data object Search : ActiveOverlay
    data object ClassicTv : ActiveOverlay
    data object Settings : ActiveOverlay
}

@Immutable
data class NextGenTvUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val regions: List<String> = listOf("INDIA TV", "GLOBAL", "SOUTH ASIA"),
    val selectedRegion: String = "INDIA TV",
    val activeTab: TopNavTab = TopNavTab.HOME,
    val heroChannel: TvChannel? = null,
    val railTitle: String = "Business",
    val railChannels: List<TvChannel> = emptyList(),
    val allChannels: List<TvChannel> = emptyList(),
    val favouriteIds: Set<String> = emptySet(),
    val streamQuality: StreamQuality = StreamQuality.AUTO,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val lowRamRgb565: Boolean = false,
    val preferTsLiveStream: Boolean = false,
    val m3uPlaylistUrl: String = "",
    val epgXmlUrl: String = "",
    val isSyncingPlaylist: Boolean = false,
    val syncStatusMessage: String? = null,
    val xtreamProfiles: List<XtreamProfile> = emptyList(),
    val activeXtreamProfile: XtreamProfile? = null,
    val xtreamAccountInfo: XtreamAccountInfo? = null,
    val isValidatingXtream: Boolean = false,
    val xtreamErrorMessage: String? = null,
    val searchQuery: String = "",
    val searchResults: List<TvChannel> = emptyList(),
    val classicKeypadInput: String = "",
    val activeOverlay: ActiveOverlay = ActiveOverlay.None,
    val playingChannel: TvChannel? = null,
    val isMiniPreview: Boolean = false,
    val showUpdatedBadge: Boolean = false,
    val contentVersionHash: String = "",
    val lastContentSyncMs: Long = 0L,
    val updateManifestUrl: String = "",
    val lastUpdateCheckMs: Long = 0L,
    val apkUpdateState: ApkUpdateState = ApkUpdateState.Idle,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE
)

class NextGenTvViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = IptvRepository(application)
    private val prefsStore = TvPreferencesStore(application)
    private val xtreamStore = XtreamCredentialsStore(application)
    private val updateManager = ApkUpdateManager(application, prefsStore)

    private val nowTickerMs = MutableStateFlow(System.currentTimeMillis())
    private var selectedHeroId: String? = null
    private var focusDebounceJob: Job? = null
    private var tickerJob: Job? = null
    private var badgeHideJob: Job? = null
    private var downloadObserveJob: Job? = null
    private var lastSeenUpdatedBadgeMs: Long = -1L
    private var cachedMappedChannels: List<TvChannel> = emptyList()
    private var deferredStarted = false
    private var lastFocusedRailIndex: Int = 0
    private var lastLaunchedChannelId: String? = null
    private var lastLaunchElapsedMs: Long = 0L
    private var lastOpenedOverlay: ActiveOverlay? = null
    private var lastOverlayElapsedMs: Long = 0L

    private val _uiState = MutableStateFlow(createInstantColdStartState())
    val uiState: StateFlow<NextGenTvUiState> = _uiState.asStateFlow()

    /**
     * Triggered AFTER the first frame draws so cold start stays instant on ~1GB RAM Fire TV boxes.
     * Seeds/observes cached Room channels on Dispatchers.IO and schedules low-overhead WorkManager
     * periodic background sync (initialDelay 15 min) and daily update check (initialDelay 30 min).
     * NEVER performs remote Xtream/EPG/manifest network calls at launch or during scrolling.
     */
    fun startDeferredBootstrapAndSync() {
        if (deferredStarted) return
        deferredStarted = true
        seedAndObserve()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { seedBuildConfigXtreamProfileIfConfigured() }
            runCatching {
                BackgroundUpdateScheduler.ensurePeriodicWorkersScheduled(getApplication())
            }
        }
    }

    /**
     * Imports Xtream Codes credentials from AI Studio Secrets (BuildConfig) into the
     * hardware-backed AES/GCM encrypted vault when configured and no profile exists yet.
     * Ignores empty or placeholder values and performs zero network calls at launch.
     */
    private suspend fun seedBuildConfigXtreamProfileIfConfigured() {
        val existingVault = xtreamStore.vaultState.first()
        if (existingVault.profiles.isNotEmpty()) return

        val rawUrl = BuildConfig.XTREAM_SERVER_URL.trim()
        val rawUser = BuildConfig.XTREAM_USERNAME.trim()
        val rawPass = BuildConfig.XTREAM_PASSWORD.trim()
        val isPlaceholder = rawUser.isEmpty() ||
            rawPass.isEmpty() ||
            rawUser.equals("YOUR_XTREAM_USERNAME", ignoreCase = true) ||
            rawPass.equals("YOUR_XTREAM_PASSWORD", ignoreCase = true)
        if (isPlaceholder) return

        val normalized = runCatching { repository.normalizeXtreamServerUrl(rawUrl) }
            .getOrElse { return }
        val profileId = "${normalized}_${rawUser}".hashCode().toUInt().toString(16)
        val label = normalized.substringAfter("://").substringBefore("/").uppercase(Locale.ROOT)
        xtreamStore.upsertAndActivate(
            XtreamProfile(
                id = profileId,
                label = label,
                serverUrl = normalized,
                username = rawUser,
                password = rawPass,
                status = "Pending Sync",
                expiryEpochSec = 0L,
                maxConnections = "1",
                activeConnections = "0"
            )
        )
    }

    /**
     * Zero-heating lifecycle hook:
     * EPG progress updates run strictly once per 60 seconds ONLY while RESUMED.
     * Pauses cleanly on pause/stop. Remote sync is owned solely by WorkManager constraints.
     */
    fun setAppResumed(resumed: Boolean) {
        if (resumed) {
            if (tickerJob?.isActive != true) {
                nowTickerMs.value = System.currentTimeMillis()
                tickerJob = viewModelScope.launch {
                    while (isActive) {
                        delay(EPG_TICK_INTERVAL_MS)
                        nowTickerMs.value = System.currentTimeMillis()
                    }
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun triggerUpdatedBadgeBriefly() {
        badgeHideJob?.cancel()
        _uiState.update { it.copy(showUpdatedBadge = true) }
        badgeHideJob = viewModelScope.launch {
            delay(UPDATED_BADGE_DURATION_MS)
            _uiState.update { it.copy(showUpdatedBadge = false) }
        }
    }

    private fun seedAndObserve() {
        viewModelScope.launch(Dispatchers.IO) {
            // Preserve instant cached cold-start UI silently if local seeding fails
            runCatching { repository.ensureSeeded() }
        }

        viewModelScope.launch {
            combine(
                repository.channelsFlow,
                repository.upcomingEpgFlow,
                repository.favouriteIdsFlow,
                nowTickerMs,
                prefsStore.preferences,
                xtreamStore.vaultState
            ) { arr ->
                @Suppress("UNCHECKED_CAST")
                Bundle(
                    channels = arr[0] as List<ChannelEntity>,
                    epg = arr[1] as List<EpgProgramEntity>,
                    favourites = arr[2] as Set<String>,
                    nowMs = arr[3] as Long,
                    prefs = arr[4] as com.example.data.TvUserPreferences,
                    vault = arr[5] as com.example.data.xtream.XtreamVaultState
                )
            }.map { bundle ->
                if (bundle.channels.isEmpty()) return@map null
                val epgByChannel = bundle.epg.groupBy { it.channelId }
                val mapped = bundle.channels.map { entity ->
                    repository.toUiModel(
                        entity = entity,
                        programsForChannel = epgByChannel[entity.tvgId].orEmpty(),
                        nowMs = bundle.nowMs
                    )
                }
                bundle to mapped
            }.flowOn(Dispatchers.Default).collect { pair ->
                val (bundle, mapped) = pair ?: return@collect
                cachedMappedChannels = mapped

                val firstBackdrop = mapped.firstOrNull()?.backdropRes
                if (firstBackdrop != null && BackdropCache.getCached(firstBackdrop) == null) {
                    launch(Dispatchers.IO) {
                        mapped.map { it.backdropRes }.distinct().take(3).forEach { resId ->
                            BackdropCache.getOrPrepare(getApplication(), resId)
                        }
                    }
                }

                val badgeTs = bundle.prefs.lastContentUpdatedBadgeMs
                if (lastSeenUpdatedBadgeMs == -1L) {
                    lastSeenUpdatedBadgeMs = badgeTs
                } else if (badgeTs > lastSeenUpdatedBadgeMs && badgeTs > 0L) {
                    lastSeenUpdatedBadgeMs = badgeTs
                    triggerUpdatedBadgeBriefly()
                }

                val persistedManifest = ApkUpdateManifest.fromJsonString(bundle.prefs.availableUpdateJson)
                    ?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }

                _uiState.update { current ->
                    val (railTitle, railChannels) = resolveSection(mapped, current.activeTab, bundle.favourites)
                    val hero = mapped.firstOrNull { it.id == selectedHeroId }
                        ?: mapped.firstOrNull { it.tvgId.equals("starplus.in", ignoreCase = true) }
                        ?: railChannels.firstOrNull()
                        ?: mapped.first()

                    val playingUpdated = current.playingChannel?.let { playing ->
                        mapped.firstOrNull { it.id == playing.id } ?: playing
                    }

                    val trimmedQuery = current.searchQuery.trim()
                    val filteredSearch = if (trimmedQuery.isEmpty()) mapped else filterChannels(mapped, trimmedQuery)

                    val regionLabel = bundle.vault.activeProfile?.label ?: bundle.prefs.selectedRegion
                    val hydratedUpdateState = if (current.apkUpdateState is ApkUpdateState.Idle && persistedManifest != null) {
                        val existingFile = updateManager.getVerifiedApkIfPresent(persistedManifest.versionCode)
                        if (existingFile != null) {
                            ApkUpdateState.ReadyToInstall(persistedManifest, existingFile.absolutePath)
                        } else {
                            ApkUpdateState.UpdateAvailable(persistedManifest)
                        }
                    } else {
                        current.apkUpdateState
                    }
                    current.copy(
                        isLoading = false,
                        errorMessage = null,
                        selectedRegion = regionLabel,
                        streamQuality = bundle.prefs.streamQuality,
                        aspectRatioMode = bundle.prefs.aspectRatioMode,
                        lowRamRgb565 = bundle.prefs.lowRamRgb565,
                        preferTsLiveStream = bundle.prefs.preferTsLiveStream,
                        m3uPlaylistUrl = bundle.prefs.m3uPlaylistUrl,
                        epgXmlUrl = bundle.prefs.epgXmlUrl,
                        contentVersionHash = bundle.prefs.contentVersionHash,
                        lastContentSyncMs = bundle.prefs.lastContentSyncMs,
                        updateManifestUrl = bundle.prefs.updateManifestUrl,
                        lastUpdateCheckMs = bundle.prefs.lastUpdateCheckMs,
                        apkUpdateState = hydratedUpdateState,
                        xtreamProfiles = bundle.vault.profiles,
                        activeXtreamProfile = bundle.vault.activeProfile,
                        favouriteIds = bundle.favourites,
                        railTitle = railTitle,
                        railChannels = railChannels,
                        allChannels = mapped,
                        heroChannel = hero,
                        playingChannel = playingUpdated,
                        searchResults = filteredSearch
                    )
                }
            }
        }
    }

    fun selectTab(tab: TopNavTab) {
        focusDebounceJob?.cancel()
        val mapped = cachedMappedChannels
        val (title, channels) = resolveSection(mapped, tab, _uiState.value.favouriteIds)
        val featured = mapped.firstOrNull { it.tvgId.equals("starplus.in", ignoreCase = true) }
            ?: mapped.firstOrNull()
        val nextHero = when {
            tab == TopNavTab.HOME -> featured
            channels.isNotEmpty() -> channels.first()
            else -> featured
        }
        selectedHeroId = nextHero?.id

        _uiState.update {
            lastFocusedRailIndex = 0
            if (it.activeTab == tab && it.railTitle == title && it.heroChannel?.id == nextHero?.id) {
                it
            } else {
                it.copy(
                    activeTab = tab,
                    railTitle = title,
                    railChannels = channels,
                    heroChannel = nextHero
                )
            }
        }
    }

    /**
     * Debounces local hero UI swaps by 150ms with zero network requests on focus changes
     * so scrolling on Fire TV Stick Lite stays 60fps and never heats up or spams servers.
     * Tracks [lastFocusedRailIndex] off-state so moving D-pad focus never recomposes the screen.
     */
    fun onChannelFocused(channel: TvChannel, index: Int) {
        lastFocusedRailIndex = index
        focusDebounceJob?.cancel()
        focusDebounceJob = viewModelScope.launch {
            delay(FOCUS_DEBOUNCE_MS)
            selectedHeroId = channel.id
            _uiState.update { current ->
                if (current.heroChannel?.id == channel.id) current
                else current.copy(heroChannel = channel)
            }
        }
    }

    private fun applyShortEpgToHero(channelId: String, listings: List<XtreamShortEpgItem>) {
        val now = System.currentTimeMillis()
        val currentProg = listings.firstOrNull { now in it.startEpochMs..it.stopEpochMs }
            ?: listings.firstOrNull()
            ?: return
        val nextProg = listings.firstOrNull { it.startEpochMs >= currentProg.stopEpochMs }
        val duration = (currentProg.stopEpochMs - currentProg.startEpochMs).coerceAtLeast(1L)
        val progress = ((now - currentProg.startEpochMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())

        _uiState.update { state ->
            val hero = state.heroChannel ?: return@update state
            if (hero.id != channelId) return@update state
            state.copy(
                heroChannel = hero.copy(
                    showTitle = currentProg.title,
                    synopsis = currentProg.description.ifBlank { hero.synopsis },
                    epgStart = fmt.format(Date(currentProg.startEpochMs)),
                    epgEnd = fmt.format(Date(currentProg.stopEpochMs)),
                    epgProgress = progress,
                    epgStartMs = currentProg.startEpochMs,
                    epgStopMs = currentProg.stopEpochMs,
                    nextShowTitle = nextProg?.title,
                    nextShowStart = nextProg?.let { fmt.format(Date(it.startEpochMs)) }
                )
            )
        }
    }

    fun loginAndSyncXtream(
        serverUrl: String,
        username: String,
        password: String,
        profileLabel: String
    ) {
        if (_uiState.value.isValidatingXtream || _uiState.value.isSyncingPlaylist) return
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        if (serverUrl.isBlank() || cleanUser.isBlank() || cleanPass.isBlank()) {
            _uiState.update { it.copy(xtreamErrorMessage = "Enter Server URL, username, and password.") }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(isValidatingXtream = true, xtreamErrorMessage = null, syncStatusMessage = null)
            }
            runCatching {
                val normalized = repository.normalizeXtreamServerUrl(serverUrl)
                val info = repository.validateXtreamLogin(normalized, cleanUser, cleanPass)
                val profileId = "${normalized}_${cleanUser}".hashCode().toUInt().toString(16)
                val label = profileLabel.trim().ifEmpty {
                    normalized.substringAfter("://").substringBefore("/").uppercase(Locale.ROOT)
                }
                val profile = XtreamProfile(
                    id = profileId,
                    label = label,
                    serverUrl = normalized,
                    username = cleanUser,
                    password = cleanPass,
                    status = info.status,
                    expiryEpochSec = info.expiryEpochSec,
                    maxConnections = info.maxConnections,
                    activeConnections = info.activeConnections
                )
                xtreamStore.upsertAndActivate(profile)
                _uiState.update {
                    it.copy(
                        isValidatingXtream = false,
                        isSyncingPlaylist = true,
                        xtreamAccountInfo = info,
                        activeXtreamProfile = profile
                    )
                }
                val summary = repository.syncXtreamProfile(profile, _uiState.value.preferTsLiveStream)
                repository.computeAndSaveXtreamHash(profile, _uiState.value.preferTsLiveStream, summary)
                Triple(profile, info, summary)
            }.onSuccess { (_, _, summary) ->
                selectedHeroId = null
                nowTickerMs.value = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        isValidatingXtream = false,
                        isSyncingPlaylist = false,
                        activeTab = TopNavTab.HOME,
                        syncStatusMessage = "Xtream synced: ${summary.channelCount} streams loaded"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isValidatingXtream = false,
                        isSyncingPlaylist = false,
                        xtreamErrorMessage = err.localizedMessage ?: "Xtream login failed"
                    )
                }
            }
        }
    }

    fun switchXtreamProfile(profile: XtreamProfile) {
        if (_uiState.value.isSyncingPlaylist) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSyncingPlaylist = true, xtreamErrorMessage = null) }
            runCatching {
                xtreamStore.selectActiveProfile(profile.id)
                val info = repository.validateXtreamLogin(profile.serverUrl, profile.username, profile.password)
                val summary = repository.syncXtreamProfile(profile, _uiState.value.preferTsLiveStream)
                repository.computeAndSaveXtreamHash(profile, _uiState.value.preferTsLiveStream, summary)
                info to summary
            }.onSuccess { (info, summary) ->
                selectedHeroId = null
                _uiState.update {
                    it.copy(
                        isSyncingPlaylist = false,
                        xtreamAccountInfo = info,
                        syncStatusMessage = "Switched to ${profile.label} (${summary.channelCount} streams)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingPlaylist = false,
                        xtreamErrorMessage = err.localizedMessage ?: "Could not switch profile"
                    )
                }
            }
        }
    }

    fun logoutXtreamProfile(profileId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val wasActive = _uiState.value.activeXtreamProfile?.id == profileId
            xtreamStore.removeProfile(profileId)
            if (wasActive) {
                _uiState.update { it.copy(xtreamAccountInfo = null, activeXtreamProfile = null) }
                repository.seedFromBundledAssets()
                selectedHeroId = null
                nowTickerMs.value = System.currentTimeMillis()
                _uiState.update {
                    it.copy(syncStatusMessage = "Logged out. Restored sample playlist.")
                }
            }
        }
    }

    fun toggleFavourite(channel: TvChannel) {
        viewModelScope.launch(Dispatchers.IO) { repository.toggleFavourite(channel.id) }
    }

    fun selectRegion(region: String) {
        viewModelScope.launch(Dispatchers.IO) { prefsStore.setRegion(region) }
    }

    fun setStreamQuality(quality: StreamQuality) {
        viewModelScope.launch(Dispatchers.IO) { prefsStore.setStreamQuality(quality) }
    }

    fun cycleAspectRatio() {
        val modes = AspectRatioMode.entries
        val next = modes[(_uiState.value.aspectRatioMode.ordinal + 1) % modes.size]
        viewModelScope.launch(Dispatchers.IO) { prefsStore.setAspectRatioMode(next) }
    }

    fun setLowRamRgb565(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { prefsStore.setLowRamRgb565(enabled) }
    }

    fun setPreferTsLiveStream(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsStore.setPreferTsLiveStream(enabled)
            val active = _uiState.value.activeXtreamProfile
            if (active != null && !_uiState.value.isSyncingPlaylist) {
                runCatching { repository.syncXtreamProfile(active, enabled) }
            }
        }
    }

    fun syncRemotePlaylist(m3uUrl: String, epgUrl: String) {
        if (_uiState.value.isSyncingPlaylist) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSyncingPlaylist = true, syncStatusMessage = null, xtreamErrorMessage = null) }
            runCatching {
                xtreamStore.logoutActive()
                val summary = repository.syncRemotePlaylist(m3uUrl, epgUrl)
                prefsStore.setPlaylistUrls(m3uUrl, epgUrl)
                repository.computeAndSaveM3uHash(m3uUrl, epgUrl, summary)
                summary
            }.onSuccess { summary ->
                selectedHeroId = null
                nowTickerMs.value = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        isSyncingPlaylist = false,
                        xtreamAccountInfo = null,
                        activeTab = TopNavTab.HOME,
                        syncStatusMessage = "Loaded ${summary.channelCount} channels & ${summary.epgProgramCount} EPG slots"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingPlaylist = false,
                        syncStatusMessage = err.localizedMessage ?: "Failed to load playlist"
                    )
                }
            }
        }
    }

    fun resetToSamplePlaylist() {
        if (_uiState.value.isSyncingPlaylist) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSyncingPlaylist = true, syncStatusMessage = null, xtreamErrorMessage = null) }
            runCatching {
                xtreamStore.logoutActive()
                val summary = repository.seedFromBundledAssets()
                prefsStore.setPlaylistUrls("", "")
                prefsStore.clearContentHash()
                summary
            }.onSuccess { summary ->
                selectedHeroId = null
                nowTickerMs.value = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        isSyncingPlaylist = false,
                        xtreamAccountInfo = null,
                        activeTab = TopNavTab.HOME,
                        syncStatusMessage = "Restored ${summary.channelCount} sample channels & ${summary.epgProgramCount} EPG slots"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSyncingPlaylist = false, syncStatusMessage = err.localizedMessage ?: "Reset failed")
                }
            }
        }
    }

    fun watchLive(channel: TvChannel) {
        val now = SystemClock.elapsedRealtime()
        if (channel.id == lastLaunchedChannelId &&
            (now - lastLaunchElapsedMs) < DUPLICATE_LAUNCH_GUARD_MS &&
            _uiState.value.playingChannel?.id == channel.id
        ) {
            return
        }
        lastLaunchedChannelId = channel.id
        lastLaunchElapsedMs = now
        _uiState.update {
            it.copy(
                playingChannel = channel,
                isMiniPreview = false,
                activeOverlay = ActiveOverlay.None
            )
        }
    }

    fun toggleMiniPreview() {
        _uiState.update { it.copy(isMiniPreview = !it.isMiniPreview) }
    }

    fun closePlayer() {
        lastLaunchedChannelId = null
        _uiState.update { it.copy(playingChannel = null, isMiniPreview = false) }
    }

    fun zapChannel(offset: Int) {
        val current = _uiState.value.playingChannel ?: return
        val all = _uiState.value.allChannels
        if (all.isEmpty()) return
        val idx = all.indexOfFirst { it.id == current.id }.takeIf { it >= 0 } ?: 0
        val next = all[(idx + offset + all.size) % all.size]
        selectedHeroId = next.id
        lastLaunchedChannelId = next.id
        lastLaunchElapsedMs = SystemClock.elapsedRealtime()
        _uiState.update { it.copy(playingChannel = next, heroChannel = next) }
    }

    fun openOverlay(overlay: ActiveOverlay) {
        val now = SystemClock.elapsedRealtime()
        if (overlay == lastOpenedOverlay &&
            (now - lastOverlayElapsedMs) < DUPLICATE_LAUNCH_GUARD_MS &&
            _uiState.value.activeOverlay == overlay
        ) {
            return
        }
        lastOpenedOverlay = overlay
        lastOverlayElapsedMs = now
        _uiState.update {
            it.copy(
                activeOverlay = overlay,
                syncStatusMessage = if (overlay == ActiveOverlay.Settings) null else it.syncStatusMessage,
                xtreamErrorMessage = if (overlay == ActiveOverlay.Settings) null else it.xtreamErrorMessage,
                searchQuery = if (overlay == ActiveOverlay.Search) "" else it.searchQuery,
                searchResults = if (overlay == ActiveOverlay.Search) it.allChannels else it.searchResults,
                classicKeypadInput = if (overlay == ActiveOverlay.ClassicTv) "" else it.classicKeypadInput
            )
        }
    }

    fun closeOverlay() {
        lastOpenedOverlay = null
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.None) }
    }

    fun updateSearchQuery(query: String) {
        val matches = filterChannels(_uiState.value.allChannels, query.trim())
        _uiState.update { it.copy(searchQuery = query, searchResults = matches) }
    }

    fun appendKeypadDigit(digit: String) {
        _uiState.update { it.copy(classicKeypadInput = (it.classicKeypadInput + digit).take(3)) }
    }

    fun clearKeypad() {
        _uiState.update { it.copy(classicKeypadInput = "") }
    }

    fun tuneKeypadChannel() {
        val num = _uiState.value.classicKeypadInput.toIntOrNull() ?: return
        val match = _uiState.value.allChannels.firstOrNull { it.number == num }
        if (match != null) watchLive(match) else clearKeypad()
    }

    fun saveUpdateManifestUrl(url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsStore.setUpdateManifestUrl(url)
        }
    }

    fun checkForAppUpdateManual(manifestUrl: String) {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.isEmpty()) {
            _uiState.update { it.copy(apkUpdateState = ApkUpdateState.Error("Enter a JSON update manifest URL first.")) }
            return
        }
        if (_uiState.value.apkUpdateState is ApkUpdateState.Checking ||
            _uiState.value.apkUpdateState is ApkUpdateState.Downloading
        ) {
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsStore.setUpdateManifestUrl(cleanUrl)
            _uiState.update { it.copy(apkUpdateState = ApkUpdateState.Checking) }
            runCatching {
                updateManager.checkManifest(cleanUrl, BuildConfig.VERSION_CODE)
            }.onSuccess { manifest ->
                if (manifest == null) {
                    _uiState.update {
                        it.copy(apkUpdateState = ApkUpdateState.UpToDate(System.currentTimeMillis()))
                    }
                } else {
                    val existing = updateManager.getVerifiedApkIfPresent(manifest.versionCode)
                    _uiState.update {
                        it.copy(
                            apkUpdateState = if (existing != null) {
                                ApkUpdateState.ReadyToInstall(manifest, existing.absolutePath)
                            } else {
                                ApkUpdateState.UpdateAvailable(manifest)
                            }
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        apkUpdateState = ApkUpdateState.Error(
                            err.localizedMessage ?: "Could not check update manifest."
                        )
                    )
                }
            }
        }
    }

    fun confirmDownloadAppUpdate() {
        val manifest = when (val state = _uiState.value.apkUpdateState) {
            is ApkUpdateState.UpdateAvailable -> state.manifest
            is ApkUpdateState.ReadyToInstall -> state.manifest
            else -> return
        }
        _uiState.update { it.copy(apkUpdateState = ApkUpdateState.Downloading(manifest, 0)) }
        val workId = BackgroundUpdateScheduler.enqueueUserConfirmedApkDownload(getApplication(), manifest)
        downloadObserveJob?.cancel()
        downloadObserveJob = viewModelScope.launch {
            WorkManager.getInstance(getApplication())
                .getWorkInfoByIdFlow(workId)
                .collect { info ->
                    if (info == null) return@collect
                    when (info.state) {
                        WorkInfo.State.RUNNING -> {
                            val stage = info.progress.getString(ApkUpdateDownloadWorker.KEY_STAGE)
                            val pct = info.progress.getInt(ApkUpdateDownloadWorker.KEY_PROGRESS, 0)
                            _uiState.update {
                                it.copy(
                                    apkUpdateState = if (stage == ApkUpdateDownloadWorker.STAGE_VERIFYING) {
                                        ApkUpdateState.Verifying(manifest)
                                    } else {
                                        ApkUpdateState.Downloading(manifest, pct)
                                    }
                                )
                            }
                        }

                        WorkInfo.State.SUCCEEDED -> {
                            val path = info.outputData.getString(ApkUpdateDownloadWorker.KEY_APK_PATH).orEmpty()
                            _uiState.update {
                                it.copy(
                                    apkUpdateState = if (path.isNotBlank()) {
                                        ApkUpdateState.ReadyToInstall(manifest, path)
                                    } else {
                                        ApkUpdateState.Error("Verified APK path missing.")
                                    }
                                )
                            }
                        }

                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                            val err = info.outputData.getString(ApkUpdateDownloadWorker.KEY_ERROR)
                                ?: "Update download or SHA-256 verification failed."
                            _uiState.update { it.copy(apkUpdateState = ApkUpdateState.Error(err)) }
                        }

                        else -> Unit
                    }
                }
        }
    }

    fun installVerifiedApk() {
        // Never interrupt active live playback to launch PackageInstaller
        if (_uiState.value.playingChannel != null) {
            _uiState.update {
                it.copy(apkUpdateState = ApkUpdateState.Error("Close video playback before installing update."))
            }
            return
        }
        val state = _uiState.value.apkUpdateState as? ApkUpdateState.ReadyToInstall ?: return
        val result = updateManager.launchInstaller(File(state.apkFilePath))
        when (result) {
            InstallLaunchResult.Launched -> Unit
            InstallLaunchResult.NeedsInstallPermission -> {
                _uiState.update {
                    it.copy(
                        apkUpdateState = ApkUpdateState.Error(
                            "Enable Install Unknown Apps for NextGenTV, then tap Install Update again."
                        )
                    )
                }
            }
            is InstallLaunchResult.Failed -> {
                _uiState.update { it.copy(apkUpdateState = ApkUpdateState.Error(result.message)) }
            }
        }
    }

    private fun filterChannels(all: List<TvChannel>, trimmed: String): List<TvChannel> {
        if (trimmed.isEmpty()) return all
        return all.filter {
            it.name.contains(trimmed, ignoreCase = true) ||
                it.showTitle.contains(trimmed, ignoreCase = true) ||
                it.number.toString().startsWith(trimmed)
        }
    }

    private fun resolveSection(
        all: List<TvChannel>,
        tab: TopNavTab,
        favouriteIds: Set<String>
    ): Pair<String, List<TvChannel>> {
        return when (tab) {
            TopNavTab.HOME -> {
                val business = all.filter { it.categoryId.equals("Business", ignoreCase = true) }
                if (business.isNotEmpty()) {
                    "Business" to business
                } else {
                    val liveFirst = all.firstOrNull { it.streamType == "live" && !it.categoryId.equals("Featured", true) }?.categoryId
                        ?: all.firstOrNull()?.categoryId
                        ?: "Channels"
                    liveFirst to all.filter { it.categoryId == liveFirst }
                }
            }
            TopNavTab.FAVOURITES -> "Favourites" to all.filter { it.id in favouriteIds }
            TopNavTab.INDIA_TV -> {
                val india = all.filter { it.categoryId.equals("INDIA TV", ignoreCase = true) }
                if (india.isNotEmpty()) "Entertainment & News" to india
                else "Live TV" to all.filter { it.streamType == "live" }
            }
            TopNavTab.MOVIES -> {
                val movies = all.filter { it.streamType == "movie" || it.categoryId.equals("Movies", true) }
                "Movies" to movies
            }
            TopNavTab.SERIALS -> {
                val series = all.filter { it.streamType == "series" || it.categoryId.equals("Serials", true) }
                "Serials" to series
            }
            else -> tab.label to all.filter { it.categoryId.equals(tab.label, ignoreCase = true) }
        }
    }

    private data class Bundle(
        val channels: List<ChannelEntity>,
        val epg: List<EpgProgramEntity>,
        val favourites: Set<String>,
        val nowMs: Long,
        val prefs: com.example.data.TvUserPreferences,
        val vault: com.example.data.xtream.XtreamVaultState
    )

    private companion object {
        const val FOCUS_DEBOUNCE_MS = 150L
        const val DUPLICATE_LAUNCH_GUARD_MS = 250L
        const val UPDATED_BADGE_DURATION_MS = 5_000L
        const val EPG_TICK_INTERVAL_MS = 60_000L

        fun createInstantColdStartState(): NextGenTvUiState {
            val now = System.currentTimeMillis()
            val featured = TvChannel(
                id = "starplus_in_101",
                tvgId = "starplus.in",
                number = 101,
                name = "StarPlus HD",
                categoryId = "Featured",
                logoRes = R.drawable.logo_starplus,
                logoUrl = null,
                backdropRes = R.drawable.img_hero_mountains,
                isCircularLogo = true,
                showTitle = "Yeh Rishta Kya Kehlata Hai",
                synopsis = "Different generations discover love in unique ways, shaping a story that evolves with time, reflecting tradition, change and the constant pull of family.",
                epgStart = "10:00 AM",
                epgEnd = "10:30 AM",
                epgProgress = 0.72f,
                epgStartMs = now - 1_200_000L,
                epgStopMs = now + 600_000L,
                nextShowTitle = "Anupamaa",
                nextShowStart = "10:30 AM",
                streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                isHls = true,
                region = "INDIA TV",
                qualityTag = "1080p HD"
            )
            val business = listOf(
                TvChannel(
                    id = "zeebusiness_in_29", tvgId = "zeebusiness.in", number = 29, name = "Zee Business",
                    categoryId = "Business", logoRes = R.drawable.logo_zee_business, logoUrl = null,
                    backdropRes = R.drawable.img_hero_cinema, isCircularLogo = false,
                    showTitle = "Market Closing Bell",
                    synopsis = "Live Sensex and Nifty analysis with veteran market strategists breaking down earnings, sectoral trends, and retail investor takeaways.",
                    epgStart = "10:00 AM", epgEnd = "10:30 AM", epgProgress = 0.64f,
                    epgStartMs = now - 1_100_000L, epgStopMs = now + 700_000L,
                    nextShowTitle = "Bazaar Pulse Live", nextShowStart = "10:30 AM",
                    streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", isHls = true,
                    region = "INDIA TV", qualityTag = "1080p HD"
                ),
                TvChannel(
                    id = "cnbctv18_in_30", tvgId = "cnbctv18.in", number = 30, name = "CNBC TV18",
                    categoryId = "Business", logoRes = R.drawable.logo_cnbc_tv18, logoUrl = null,
                    backdropRes = R.drawable.img_hero_cinema, isCircularLogo = false,
                    showTitle = "Bazaar Morning Call",
                    synopsis = "Real-time equity desk updates, global cues, and institutional interviews covering banking, tech, and infrastructure markets.",
                    epgStart = "10:00 AM", epgEnd = "11:00 AM", epgProgress = 0.42f,
                    epgStartMs = now - 1_500_000L, epgStopMs = now + 2_100_000L,
                    nextShowTitle = "Midcap Radar", nextShowStart = "11:00 AM",
                    streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", isHls = true,
                    region = "INDIA TV", qualityTag = "1080p HD"
                ),
                TvChannel(
                    id = "etnow_in_54", tvgId = "etnow.in", number = 54, name = "ET Now",
                    categoryId = "Business", logoRes = R.drawable.logo_et_now, logoUrl = null,
                    backdropRes = R.drawable.img_hero_mountains, isCircularLogo = false,
                    showTitle = "Rise With India",
                    synopsis = "Macro policy briefings, startup founders, and live commodity movements tracking India's fastest-growing sectors.",
                    epgStart = "09:30 AM", epgEnd = "10:30 AM", epgProgress = 0.85f,
                    epgStartMs = now - 3_000_000L, epgStopMs = now + 600_000L,
                    nextShowTitle = "Startup Central", nextShowStart = "10:30 AM",
                    streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", isHls = true,
                    region = "INDIA TV", qualityTag = "1080p HD"
                ),
                TvChannel(
                    id = "cnbcawaaz_in_55", tvgId = "cnbcawaaz.in", number = 55, name = "CNBC Awaaz",
                    categoryId = "Business", logoRes = R.drawable.logo_cnbc_awaaz, logoUrl = null,
                    backdropRes = R.drawable.img_hero_cinema, isCircularLogo = false,
                    showTitle = "Pehla Sauda Live",
                    synopsis = "Practical personal finance, mutual fund picks, and intraday trading strategies explained in crisp, clear market language.",
                    epgStart = "10:00 AM", epgEnd = "10:30 AM", epgProgress = 0.55f,
                    epgStartMs = now - 1_000_000L, epgStopMs = now + 800_000L,
                    nextShowTitle = "Awaaz Samachar", nextShowStart = "10:30 AM",
                    streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", isHls = true,
                    region = "INDIA TV", qualityTag = "1080p HD"
                )
            )
            val all = listOf(featured) + business
            return NextGenTvUiState(
                isLoading = false,
                heroChannel = featured,
                railTitle = "Business",
                railChannels = business,
                allChannels = all,
                searchResults = all
            )
        }
    }
}
