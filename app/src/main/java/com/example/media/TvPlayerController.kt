package com.example.media

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import com.example.data.StreamQuality
import com.example.data.TvChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TrackOption(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
    val isAudio: Boolean
)

sealed interface PlaybackUiState {
    data object Idle : PlaybackUiState
    data object Buffering : PlaybackUiState
    data object Playing : PlaybackUiState
    data object Paused : PlaybackUiState
    data class Retrying(val attempt: Int) : PlaybackUiState
    data class Error(val message: String) : PlaybackUiState
}

/**
 * Low-CPU, thermal-safe Media3/ExoPlayer controller for Fire TV Stick Lite:
 * - Strictly prefers hardware MediaCodec decoders (EXTENSION_RENDERER_MODE_OFF, no FFmpeg CPU decode)
 * - Caps adaptive video resolution & bitrate (max 1080p / 6 Mbps even in Auto)
 * - Uses SeekParameters.CLOSEST_SYNC to avoid frame-accurate decode spikes
 * - Releases decoder, AudioTrack, and MediaSession immediately on background/stop/exit
 * - Automatic audio focus handling & becoming-noisy protection
 * - Up to 3 transient network retries with backoff
 */
@OptIn(UnstableApi::class)
class TvPlayerController(private val context: Context) {

    private val _playbackState = MutableStateFlow<PlaybackUiState>(PlaybackUiState.Idle)
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<TrackOption>>(emptyList())
    val audioTracks: StateFlow<List<TrackOption>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<TrackOption>>(emptyList())
    val subtitleTracks: StateFlow<List<TrackOption>> = _subtitleTracks.asStateFlow()

    private val _subtitlesDisabled = MutableStateFlow(false)
    val subtitlesDisabled: StateFlow<Boolean> = _subtitlesDisabled.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var retryRunnable: Runnable? = null
    private var retryAttempt = 0
    private var lastChannel: TvChannel? = null
    private var lastQuality: StreamQuality = StreamQuality.AUTO
    private var currentTracks: Tracks = Tracks.EMPTY
    private var userPaused: Boolean = false
    private var triedFormatFallback: Boolean = false

    private var _exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    /**
     * Hardware-only MediaCodecSelector: excludes FFmpeg/software decoders so video decoding
     * runs strictly on dedicated TV silicon instead of overheating the CPU.
     */
    private val hardwareOnlyCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val candidates = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        val nonFfmpeg = candidates.filterNot { info ->
            val lower = info.name.lowercase(Locale.ROOT)
            lower.contains("ffmpeg") || lower.contains("avcodec")
        }
        val hardwareOnly = nonFfmpeg.filter { info ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.hardwareAccelerated
            } else {
                val lower = info.name.lowercase(Locale.ROOT)
                !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.")
            }
        }
        // Always enforce hardware decoders whenever present; never use FFmpeg
        if (hardwareOnly.isNotEmpty()) hardwareOnly else nonFfmpeg
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            updatePlaybackUiState(state, _exoPlayer?.playWhenReady == true)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val state = _exoPlayer?.playbackState ?: Player.STATE_IDLE
            updatePlaybackUiState(state, playWhenReady)
        }

        override fun onTracksChanged(tracks: Tracks) {
            currentTracks = tracks
            refreshTrackLists(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            val activeChannel = lastChannel
            val canFlipLiveFormat = activeChannel != null &&
                !triedFormatFallback &&
                activeChannel.streamType == "live" &&
                (activeChannel.streamUrl.contains(".m3u8", ignoreCase = true) ||
                    activeChannel.streamUrl.contains(".ts", ignoreCase = true)) &&
                (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE)

            if (canFlipLiveFormat && activeChannel != null) {
                triedFormatFallback = true
                val fallbackChannel = flipStreamFormat(activeChannel)
                _playbackState.value = PlaybackUiState.Retrying(1)
                cancelPendingRetry()
                val runnable = Runnable {
                    prepareAndPlayInternal(fallbackChannel, lastQuality, resetRetries = false)
                }
                retryRunnable = runnable
                mainHandler.postDelayed(runnable, 500L)
                return
            }

            val shouldAutoRetry = retryAttempt < MAX_AUTO_RETRIES &&
                (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED)

            if (shouldAutoRetry && activeChannel != null) {
                retryAttempt++
                _playbackState.value = PlaybackUiState.Retrying(retryAttempt)
                val delayMs = 1_500L * retryAttempt
                cancelPendingRetry()
                val runnable = Runnable {
                    lastChannel?.let { ch ->
                        prepareAndPlayInternal(ch, lastQuality, resetRetries = false)
                    }
                }
                retryRunnable = runnable
                mainHandler.postDelayed(runnable, delayMs)
            } else {
                _playbackState.value = PlaybackUiState.Error(mapFriendlyError(error))
            }
        }
    }

    private fun flipStreamFormat(channel: TvChannel): TvChannel {
        val url = channel.streamUrl
        return if (url.contains(".m3u8", ignoreCase = true)) {
            val nextUrl = url.replace(Regex("\\.m3u8", RegexOption.IGNORE_CASE), ".ts")
            channel.copy(streamUrl = nextUrl, isHls = false, containerExtension = "ts")
        } else {
            val nextUrl = url.replace(Regex("\\.ts", RegexOption.IGNORE_CASE), ".m3u8")
            channel.copy(streamUrl = nextUrl, isHls = true, containerExtension = "m3u8")
        }
    }

    private fun updatePlaybackUiState(state: Int, playWhenReady: Boolean) {
        when (state) {
            Player.STATE_BUFFERING -> _playbackState.value = PlaybackUiState.Buffering
            Player.STATE_READY -> {
                retryAttempt = 0
                _playbackState.value = if (playWhenReady) {
                    PlaybackUiState.Playing
                } else {
                    PlaybackUiState.Paused
                }
            }
            Player.STATE_ENDED -> _playbackState.value = PlaybackUiState.Idle
            else -> Unit
        }
    }

    fun prepareAndPlay(channel: TvChannel, quality: StreamQuality): ExoPlayer {
        userPaused = false
        triedFormatFallback = false
        return prepareAndPlayInternal(channel, quality, resetRetries = true)
    }

    private fun prepareAndPlayInternal(
        channel: TvChannel,
        quality: StreamQuality,
        resetRetries: Boolean
    ): ExoPlayer {
        cancelPendingRetry()
        if (resetRetries) retryAttempt = 0
        lastChannel = channel
        lastQuality = quality

        val player = _exoPlayer ?: buildPlayer(quality).also { created ->
            _exoPlayer = created
            mediaSession = MediaSession.Builder(context, created)
                .setId("nextgen_tv_session")
                .build()
        }

        applyQualityCap(player, quality)
        if (resetRetries) {
            _playbackState.value = PlaybackUiState.Buffering
        }

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("NextGenTV/1.0 (Android TV)")
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
            .setAllowCrossProtocolRedirects(true)

        val mediaItem = MediaItem.Builder()
            .setMediaId(channel.id)
            .setUri(Uri.parse(channel.streamUrl))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(channel.showTitle)
                    .setArtist(channel.name)
                    .setSubtitle("Ch ${channel.number}")
                    .build()
            )
            .apply {
                if (channel.isHls) setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(4_000L)
                    .setMaxPlaybackSpeed(1.02f)
                    .build()
            )
            .build()

        val source = if (channel.isHls) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }

        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = !userPaused
        return player
    }

    fun togglePlayPause() {
        val player = _exoPlayer ?: return
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
            userPaused = true
            player.pause()
        } else {
            userPaused = false
            player.play()
        }
    }

    /**
     * Immediately stops and releases ExoPlayer + hardware codecs when app is paused/backgrounded
     * so audio/video decoding never consumes CPU or heats the Fire TV Stick Lite off-screen.
     */
    fun stopAndReleaseForBackground() {
        cancelPendingRetry()
        mediaSession?.release()
        mediaSession = null
        _exoPlayer?.let { p ->
            p.playWhenReady = false
            p.stop()
            p.removeListener(listener)
            p.release()
        }
        _exoPlayer = null
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        if (!userPaused) {
            _playbackState.value = PlaybackUiState.Idle
        }
    }

    /**
     * Re-creates player when returning to foreground if user did not explicitly pause.
     */
    fun resumeFromBackgroundIfNeeded(): ExoPlayer? {
        if (userPaused) return _exoPlayer
        val ch = lastChannel ?: return _exoPlayer
        return _exoPlayer ?: prepareAndPlayInternal(ch, lastQuality, resetRetries = true)
    }

    fun selectTrack(option: TrackOption) {
        val player = _exoPlayer ?: return
        val group = currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (!option.isAudio) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            _subtitlesDisabled.value = false
        }
        builder.setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
        )
        player.trackSelectionParameters = builder.build()
    }

    fun disableSubtitles() {
        val player = _exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        _subtitlesDisabled.value = true
    }

    fun release() {
        userPaused = false
        lastChannel = null
        stopAndReleaseForBackground()
        _playbackState.value = PlaybackUiState.Idle
    }

    private fun buildPlayer(quality: StreamQuality): ExoPlayer {
        // Strict hardware-only decoders with FFmpeg/extension renderers completely disabled
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setMediaCodecSelector(hardwareOnlyCodecSelector)
            .setEnableDecoderFallback(false)

        // Tight low-RAM live buffer profile tailored for Fire TV Stick Lite
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 6_000,
                /* maxBufferMs = */ 15_000,
                /* bufferForPlaybackMs = */ 1_200,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val trackSelector = DefaultTrackSelector(context)
        val player = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC) // Disable frame-accurate seek CPU spikes
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        applyQualityCap(player, quality)
        player.addListener(listener)
        return player
    }

    private fun applyQualityCap(player: ExoPlayer, quality: StreamQuality) {
        val (maxWidth, maxHeight, maxBitrate) = when (quality) {
            StreamQuality.AUTO -> Triple(1920, 1080, 6_000_000)       // Cap AUTO at 1080p / 6 Mbps
            StreamQuality.HD_1080 -> Triple(1920, 1080, 6_000_000)
            StreamQuality.HD_720 -> Triple(1280, 720, 3_000_000)
            StreamQuality.DATA_SAVER -> Triple(854, 480, 1_200_000)
        }
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setMaxVideoSize(maxWidth, maxHeight)
            .setMaxVideoBitrate(maxBitrate)
            .build()
    }

    private fun refreshTrackLists(tracks: Tracks) {
        val audio = ArrayList<TrackOption>()
        val subs = ArrayList<TrackOption>()

        tracks.groups.forEachIndexed { groupIdx, group ->
            if (!group.isSupported) return@forEachIndexed
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val label = buildTrackLabel(
                            rawLabel = fmt.label,
                            lang = fmt.language,
                            extra = if (fmt.channelCount > 0) "${fmt.channelCount}ch" else null,
                            fallback = "Audio ${audio.size + 1}"
                        )
                        audio.add(
                            TrackOption(
                                id = "a_${groupIdx}_$i",
                                label = label,
                                groupIndex = groupIdx,
                                trackIndex = i,
                                isSelected = group.isTrackSelected(i),
                                isAudio = true
                            )
                        )
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val label = buildTrackLabel(
                            rawLabel = fmt.label,
                            lang = fmt.language,
                            extra = null,
                            fallback = "Subtitle ${subs.size + 1}"
                        )
                        subs.add(
                            TrackOption(
                                id = "t_${groupIdx}_$i",
                                label = label,
                                groupIndex = groupIdx,
                                trackIndex = i,
                                isSelected = group.isTrackSelected(i) && !_subtitlesDisabled.value,
                                isAudio = false
                            )
                        )
                    }
                }
            }
        }

        _audioTracks.value = audio
        _subtitleTracks.value = subs
    }

    private fun buildTrackLabel(
        rawLabel: String?,
        lang: String?,
        extra: String?,
        fallback: String
    ): String {
        val base = when {
            !rawLabel.isNullOrBlank() -> rawLabel
            !lang.isNullOrBlank() && lang != "und" -> lang.uppercase()
            else -> fallback
        }
        return if (!extra.isNullOrBlank()) "$base · $extra" else base
    }

    private fun mapFriendlyError(error: PlaybackException): String {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Network connection dropped. Check your TV internet and retry."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Broadcast source is temporarily offline."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "This TV decoder could not play the stream format."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                "Invalid stream manifest. Verify the playlist URL."
            else -> error.localizedMessage ?: "Unable to connect to live stream."
        }
    }

    private fun cancelPendingRetry() {
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
    }

    private companion object {
        const val MAX_AUTO_RETRIES = 3
    }
}
