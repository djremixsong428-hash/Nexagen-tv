package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.TvChannel
import com.example.media.BackdropCache
import com.example.ui.theme.CardBorderSubtle
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.EpgTrackGray
import com.example.ui.theme.FavouriteGold
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WatchLiveBg
import com.example.ui.theme.WatchLiveFocusedBg

/**
 * Full-bleed pre-scrimmed hero backdrop with lightweight 200ms alpha crossfade.
 * Uses BackdropCache off-screen bitmaps (zero real-time RenderEffect blur).
 */
@Composable
fun HeroBackdropLayer(
    backdropRes: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var preparedBitmap by remember(backdropRes) {
        mutableStateOf(BackdropCache.getCached(backdropRes))
    }

    LaunchedEffect(backdropRes) {
        if (preparedBitmap == null) {
            preparedBitmap = BackdropCache.getOrPrepare(context, backdropRes)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
        Crossfade(
            targetState = backdropRes,
            animationSpec = tween(durationMillis = 200),
            label = "hero_backdrop_crossfade"
        ) { targetRes ->
            val bitmap: ImageBitmap? = BackdropCache.getCached(targetRes) ?: preparedBitmap
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Solid color placeholder avoids decoding full-size drawable synchronously on frame 1
                val backdropColorPlaceholder = remember { ColorPainter(ObsidianBg) }
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(targetRes)
                        .placeholder(R.color.backdrop_placeholder)
                        .error(R.color.backdrop_placeholder)
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    placeholder = backdropColorPlaceholder,
                    error = backdropColorPlaceholder,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun HeroContentSection(
    channel: TvChannel,
    isFavourite: Boolean,
    lowRamRgb565: Boolean,
    compactMode: Boolean,
    watchLiveFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onWatchLive: (TvChannel) -> Unit,
    onToggleFavourite: (TvChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val badgeSize = if (compactMode) 76.dp else 98.dp
    val badgeInnerPad = if (compactMode) 9.dp else 12.dp
    val badgePx = with(density) { (badgeSize - badgeInnerPad * 2).roundToPx().coerceAtLeast(32) }

    var logoLoadFailed by remember(channel.logoUrl, channel.logoRes) { mutableStateOf(false) }

    val logoRequest = remember(channel.logoUrl, channel.logoRes, badgePx, lowRamRgb565) {
        ImageRequest.Builder(context)
            .data(channel.logoUrl ?: channel.logoRes)
            .size(badgePx, badgePx)
            .precision(Precision.EXACT)
            .allowHardware(true)
            .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .placeholder(if (channel.isCircularLogo) android.R.color.white else R.color.card_placeholder)
            .error(if (channel.isCircularLogo) android.R.color.white else R.color.card_placeholder)
            .crossfade(false)
            .build()
    }

    val favFocusRequester = remember { FocusRequester() }
    val avatarPlaceholder = remember(channel.isCircularLogo) {
        ColorPainter(if (channel.isCircularLogo) Color.White else Color(0xFF10151F))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 24.dp else 44.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 12.dp)
    ) {
        // Larger, crisp circular Channel Avatar with proper interior padding so logo never clips
        Box(
            modifier = Modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(if (channel.isCircularLogo) Color.White else Color(0xFF10151F))
                .border(
                    width = 1.5.dp,
                    color = if (channel.isCircularLogo) Color(0x40FFFFFF) else Color(0x33FFFFFF),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (logoLoadFailed) {
                Text(
                    text = channelInitials(channel.name),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (compactMode) 20.sp else 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = if (channel.isCircularLogo) Color(0xFFC81E1E) else TextPrimary,
                    maxLines = 1
                )
            } else {
                AsyncImage(
                    model = logoRequest,
                    contentDescription = channel.name,
                    placeholder = avatarPlaceholder,
                    error = avatarPlaceholder,
                    contentScale = ContentScale.Fit,
                    onError = { logoLoadFailed = true },
                    onSuccess = { logoLoadFailed = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(badgeInnerPad)
                )
            }
        }

        // 3-line show synopsis
        Text(
            text = channel.synopsis,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = if (compactMode) 12.5.sp else 15.sp,
                lineHeight = if (compactMode) 17.5.sp else 21.5.sp,
                fontWeight = FontWeight.Normal
            ),
            color = TextPrimary.copy(alpha = 0.96f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = if (compactMode) 370.dp else 468.dp)
                .testTag("hero_synopsis")
        )

        // Thin EPG progress bar ("10:00 AM" – "10:30 AM")
        Row(
            modifier = Modifier
                .widthIn(max = if (compactMode) 310.dp else 390.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = channel.epgStart,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = if (compactMode) 10.sp else 11.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color(0xFFD5DCE6),
                maxLines = 1,
                softWrap = false
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(EpgTrackGray)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(channel.epgProgress.coerceIn(0.05f, 1f))
                        .clip(RoundedCornerShape(50))
                        .background(EpgProgressBlue)
                )
            }

            Text(
                text = channel.epgEnd,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = if (compactMode) 10.sp else 11.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color(0xFFD5DCE6),
                maxLines = 1,
                softWrap = false
            )
        }

        // Action Buttons Row: Watch Live + Favorite (star)
        val watchLiveClick = remember(channel, onWatchLive) { { onWatchLive(channel) } }
        val toggleFavClick = remember(channel, onToggleFavourite) { { onToggleFavourite(channel) } }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WatchLiveButton(
                compact = compactMode,
                onClick = watchLiveClick,
                modifier = Modifier
                    .focusRequester(watchLiveFocusRequester)
                    .focusProperties {
                        up = upFocusRequester
                        down = downFocusRequester
                        right = favFocusRequester
                    }
                    .testTag("watch_live_button")
            )

            FavoriteCircleButton(
                isFavourite = isFavourite,
                compact = compactMode,
                onClick = toggleFavClick,
                modifier = Modifier
                    .focusRequester(favFocusRequester)
                    .focusProperties {
                        up = upFocusRequester
                        down = downFocusRequester
                        left = watchLiveFocusRequester
                    }
                    .testTag("hero_favourite_button")
            )
        }
    }
}

@Composable
private fun WatchLiveButton(
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "watch_live_scale"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvClickable(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .height(if (compact) 38.dp else 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (focused) WatchLiveFocusedBg else WatchLiveBg)
                .border(
                    width = if (focused) 1.8.dp else 1.dp,
                    color = if (focused) FocusBorderWhite else CardBorderSubtle,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = if (compact) 16.dp else 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp)
            )
            Text(
                text = stringResource(R.string.action_watch_live),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 12.5.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = TextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun FavoriteCircleButton(
    isFavourite: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "fav_btn_scale"
    )
    val sizeDp = if (compact) 38.dp else 44.dp

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvClickable(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(sizeDp)
                .clip(CircleShape)
                .background(if (focused) WatchLiveFocusedBg else WatchLiveBg.copy(alpha = 0.72f))
                .border(
                    width = if (focused) 1.8.dp else 1.dp,
                    color = if (focused) FocusBorderWhite else CardBorderSubtle,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFavourite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                contentDescription = stringResource(
                    if (isFavourite) R.string.action_favourite_remove else R.string.action_favourite_add
                ),
                tint = if (isFavourite) FavouriteGold else TextSecondary,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp)
            )
        }
    }
}

internal fun channelInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "TV"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}
