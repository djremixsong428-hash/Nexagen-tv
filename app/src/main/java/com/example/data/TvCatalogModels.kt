package com.example.data

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable

@Immutable
data class TvChannel(
    val id: String,
    val tvgId: String,
    val number: Int,
    val name: String,
    val categoryId: String,
    @DrawableRes val logoRes: Int,
    val logoUrl: String?,
    @DrawableRes val backdropRes: Int,
    val isCircularLogo: Boolean,
    val showTitle: String,
    val synopsis: String,
    val epgStart: String,
    val epgEnd: String,
    val epgProgress: Float,
    val epgStartMs: Long,
    val epgStopMs: Long,
    val nextShowTitle: String?,
    val nextShowStart: String?,
    val streamUrl: String,
    val isHls: Boolean,
    val region: String,
    val qualityTag: String,
    val xtreamStreamId: Int = 0,
    val streamType: String = "live",
    val containerExtension: String = "m3u8"
)

@Immutable
data class EpgSlot(
    val channelId: String,
    val title: String,
    val description: String,
    val startEpochMs: Long,
    val stopEpochMs: Long,
    val startLabel: String,
    val endLabel: String
)

@Immutable
data class TvCategorySection(
    val id: String,
    val tabName: String,
    val title: String,
    val channels: List<TvChannel>
)

enum class TopNavTab(val label: String) {
    HOME("Home"),
    INDIA_TV("INDIA TV"),
    MUSIC("Music"),
    MOVIES("Movies"),
    SERIALS("Serials"),
    ANIME("Anime"),
    FAVOURITES("Favourites")
}

enum class StreamQuality(val label: String, val maxBitrateLabel: String) {
    AUTO("Auto", "Adaptive HLS"),
    HD_1080("1080p HD", "6 Mbps"),
    HD_720("720p HD", "3 Mbps"),
    DATA_SAVER("480p Saver", "1.2 Mbps")
}

enum class AspectRatioMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom")
}
