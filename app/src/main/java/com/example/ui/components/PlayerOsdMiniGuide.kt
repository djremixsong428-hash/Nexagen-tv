package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.AspectRatioMode
import com.example.data.TvChannel
import com.example.ui.theme.CardSlate
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.FavouriteGold
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.LiveIndicatorRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

enum class OsdQuickAction {
    PLAY_PAUSE,
    TRACKS,
    ASPECT,
    MINI,
    FAVOURITE,
    GUIDE
}

private val OsdSurfaceColor = Color(0xCC0B1526)
private val OsdBorderColor = Color(0x33FFFFFF)
private val OsdBadgeBg = Color(0xFF1A2A44)
private val OsdTrackBg = Color(0x5571839E)

/**
 * Isolated @Stable state holder for the OSD's 60-second clock and EPG progress tick.
 * Only leaf composables reading [nowMs] recompose once per minute while RESUMED;
 * video playback, logos, action pills, and home rails never recompose.
 */
@Stable
class PlayerOsdClockState(initialMs: Long) {
    var nowMs by mutableLongStateOf(initialMs)
        private set

    fun tick(epochMs: Long) {
        nowMs = epochMs
    }
}

@Composable
private fun rememberPlayerOsdClockState(channelId: String): PlayerOsdClockState {
    val lifecycleOwner = LocalLifecycleOwner.current
    val clockState = remember(channelId) { PlayerOsdClockState(System.currentTimeMillis()) }
    LaunchedEffect(channelId, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val now = System.currentTimeMillis()
                clockState.tick(now)
                val msToNextMinute = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
                delay(msToNextMinute)
            }
        }
    }
    return clockState
}

/**
 * Isolated translucent bottom EPG mini-guide OSD for full-screen Media3 TV playback.
 * Uses a single semi-transparent dark surface with thin border (NO RenderEffect/blur)
 * and keeps its own lightweight 60s ticker state holder so ExoPlayerView and rails never recompose.
 */
@Composable
fun PlayerOsdMiniGuide(
    channel: TvChannel,
    isPaused: Boolean,
    isFavourite: Boolean,
    lowRamRgb565: Boolean,
    aspectRatioMode: AspectRatioMode,
    focusedQuickAction: OsdQuickAction,
    osdActionActive: Boolean = false,
    onQuickActionClick: (OsdQuickAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val osdClockState = rememberPlayerOsdClockState(channel.id)
    val dateFormatter = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val clockFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    val typeLabel = when (channel.streamType.lowercase(Locale.ROOT)) {
        "movie" -> "Movie"
        "series" -> "Series"
        else -> "Live"
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val logoWidthDp = 76.dp
    val logoHeightDp = 44.dp
    val logoWidthPx = with(density) { logoWidthDp.roundToPx() }
    val logoHeightPx = with(density) { logoHeightDp.roundToPx() }
    val logoRequest = remember(channel.logoUrl, channel.logoRes, logoWidthPx, logoHeightPx, lowRamRgb565) {
        ImageRequest.Builder(context)
            .data(channel.logoUrl ?: channel.logoRes)
            .size(logoWidthPx, logoHeightPx)
            .precision(Precision.EXACT)
            .allowHardware(true)
            .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .placeholder(R.color.card_placeholder)
            .error(R.color.card_placeholder)
            .crossfade(false)
            .build()
    }
    val solidPlaceholder = remember { ColorPainter(CardSlate) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 18.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(OsdSurfaceColor)
            .border(1.dp, OsdBorderColor, RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("player_osd_mini_guide"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // LEFT BLOCK: Channel Number + Logo Card + Channel Name
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = channel.number.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFeatureSettings = "tnum",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextPrimary
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(logoWidthDp)
                            .height(logoHeightDp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardSlate)
                            .border(1.dp, OsdBorderColor, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = logoRequest,
                            contentDescription = channel.name,
                            placeholder = solidPlaceholder,
                            error = solidPlaceholder,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                        )
                    }
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Subtle vertical divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(62.dp)
                    .background(OsdBorderColor)
            )

            // CENTER BLOCK: Current Show, Progress + Remaining + Type Pill, Next Row
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Top row: play indicator + current show title
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = EpgProgressBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = channel.showTitle,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Middle row isolated in leaf composable so 60s tick only updates bar + remaining label
                OsdEpgProgressRow(
                    channel = channel,
                    typeLabel = typeLabel,
                    clockState = osdClockState
                )

                // Bottom row: "Next" pill + next time slot + next programme title
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(EpgProgressBlue.copy(alpha = 0.22f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "Next",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = EpgProgressBlue
                        )
                    }
                    val nextLine = if (!channel.nextShowTitle.isNullOrBlank()) {
                        val slot = channel.nextShowStart?.let { "$it | " }.orEmpty()
                        "$slot${channel.nextShowTitle}"
                    } else {
                        "More live programming follows"
                    }
                    Text(
                        text = nextLine,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontSize = 11.5.sp
                        ),
                        color = TextSecondary.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Subtle vertical divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(62.dp)
                    .background(OsdBorderColor)
            )

            // RIGHT BLOCK: Live badge + Date + Live Clock
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(LiveIndicatorRed)
                    )
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = TextPrimary
                    )
                }
                OsdClockReadout(
                    clockState = osdClockState,
                    dateFormatter = dateFormatter,
                    clockFormatter = clockFormatter
                )
            }
        }

        // Compact D-pad quick actions bar (navigated with DPAD_LEFT / DPAD_RIGHT)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "▲▼ Zap · ◀▶ Actions · Menu EPG · Back Hide",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                color = TextMuted.copy(alpha = 0.82f),
                maxLines = 1
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OsdActionPill(
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    label = if (isPaused) "Play" else "Pause",
                    focused = osdActionActive && focusedQuickAction == OsdQuickAction.PLAY_PAUSE,
                    onClick = { onQuickActionClick(OsdQuickAction.PLAY_PAUSE) }
                )
                OsdActionPill(
                    icon = Icons.Rounded.ClosedCaption,
                    label = "Audio / Subs",
                    focused = osdActionActive && focusedQuickAction == OsdQuickAction.TRACKS,
                    onClick = { onQuickActionClick(OsdQuickAction.TRACKS) }
                )
                OsdActionPill(
                    icon = Icons.Rounded.AspectRatio,
                    label = aspectRatioMode.label,
                    focused = osdActionActive && focusedQuickAction == OsdQuickAction.ASPECT,
                    onClick = { onQuickActionClick(OsdQuickAction.ASPECT) }
                )
                OsdActionPill(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    label = "Mini",
                    focused = osdActionActive && focusedQuickAction == OsdQuickAction.MINI,
                    onClick = { onQuickActionClick(OsdQuickAction.MINI) }
                )
                OsdActionPill(
                    icon = if (isFavourite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    label = if (isFavourite) "Saved" else "Fav",
                    iconTint = if (isFavourite) FavouriteGold else TextPrimary,
                    focused = osdActionActive && focusedQuickAction == OsdQuickAction.FAVOURITE,
                    onClick = { onQuickActionClick(OsdQuickAction.FAVOURITE) }
                )
                OsdActionPill(
                    icon = Icons.Rounded.Menu,
                    label = "EPG",
                    focused = osdActionActive && focusedQuickAction == OsdQuickAction.GUIDE,
                    onClick = { onQuickActionClick(OsdQuickAction.GUIDE) }
                )
            }
        }
    }
}

@Composable
private fun OsdActionPill(
    icon: ImageVector,
    label: String,
    focused: Boolean,
    iconTint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color(0xFF284266) else Color(0x66162338))
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) FocusBorderWhite else Color(0x22FFFFFF),
                shape = RoundedCornerShape(50)
            )
            .focusProperties { canFocus = false }
            .tvClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 10.5.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium
            ),
            color = TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun OsdEpgProgressRow(
    channel: TvChannel,
    typeLabel: String,
    clockState: PlayerOsdClockState
) {
    val nowMs = clockState.nowMs
    val durationMs = (channel.epgStopMs - channel.epgStartMs).coerceAtLeast(1L)
    val liveProgress = if (channel.epgStopMs > channel.epgStartMs) {
        ((nowMs - channel.epgStartMs).toFloat() / durationMs.toFloat()).coerceIn(0.03f, 1f)
    } else {
        channel.epgProgress.coerceIn(0.03f, 1f)
    }
    val remainingMin = if (channel.epgStopMs > nowMs) {
        ceil((channel.epgStopMs - nowMs) / 60_000.0).toInt().coerceAtLeast(1)
    } else {
        0
    }
    val remainingText = if (remainingMin > 0) "$remainingMin min left" else "Ending now"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "${channel.epgStart} - ${channel.epgEnd}",
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = "tnum",
                fontSize = 11.5.sp
            ),
            color = TextSecondary,
            maxLines = 1,
            softWrap = false
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(3.5.dp)
                .clip(RoundedCornerShape(50))
                .background(OsdTrackBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(liveProgress)
                    .clip(RoundedCornerShape(50))
                    .background(EpgProgressBlue)
            )
        }

        Text(
            text = remainingText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = "tnum",
                fontSize = 11.sp
            ),
            color = TextMuted,
            maxLines = 1,
            softWrap = false
        )

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(OsdBadgeBg)
                .border(1.dp, OsdBorderColor, RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = typeLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun OsdClockReadout(
    clockState: PlayerOsdClockState,
    dateFormatter: SimpleDateFormat,
    clockFormatter: SimpleDateFormat
) {
    val minuteBucket = clockState.nowMs / 60_000L
    val currentDateText = remember(minuteBucket) { dateFormatter.format(Date(clockState.nowMs)) }
    val currentClockText = remember(minuteBucket) { clockFormatter.format(Date(clockState.nowMs)) }

    Text(
        text = currentDateText,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
        color = TextMuted,
        maxLines = 1,
        softWrap = false
    )
    Text(
        text = currentClockText,
        style = MaterialTheme.typography.titleMedium.copy(
            fontFeatureSettings = "tnum",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        ),
        color = TextPrimary,
        maxLines = 1,
        softWrap = false
    )
}
