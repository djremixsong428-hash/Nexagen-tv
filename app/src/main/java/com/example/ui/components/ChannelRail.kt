package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import kotlinx.coroutines.flow.distinctUntilChanged
import com.example.data.TvChannel
import com.example.ui.theme.BadgeNumberBg
import com.example.ui.theme.CardBorderSubtle
import com.example.ui.theme.CardSlate
import com.example.ui.theme.CardSlateFocused
import com.example.ui.theme.FavouriteGold
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

/**
 * Bottom category rail using Compose Foundation LazyRow + BringIntoViewSpec
 * (the official Android TV replacement for deprecated androidx.tv.foundation.TvLazyRow),
 * with stable keys, contentType, true 16:9 landscape tiles, exact Coil RGB_565/hardware sizing,
 * error monogram fallback, and graphicsLayer 1.04f focus scale + crisp white border highlight.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelRailSection(
    title: String,
    channels: List<TvChannel>,
    favouriteIds: Set<String>,
    lowRamRgb565: Boolean,
    compactMode: Boolean,
    firstCardFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onChannelFocused: (TvChannel, Int) -> Unit,
    onChannelClicked: (TvChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val horizontalPad = if (compactMode) 24.dp else 44.dp
    val spacing = if (compactMode) 12.dp else 16.dp
    val countLabel = if (channels.size == 1) "1 channel" else "${channels.size} channels"

    // TV pivot positioning: keeps the focused channel nicely anchored near the left edge
    val tvPivotSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val targetLeadingEdge = (containerSize * 0.08f).coerceAtMost(containerSize - size)
                return offset - targetLeadingEdge
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidth = (maxWidth - horizontalPad * 2).coerceAtLeast(320.dp)
        val divisor = if (channels.size > 4) 4.18f else 4f
        val idealWidth = ((availableWidth - spacing * 3) / divisor).coerceIn(176.dp, 268.dp)
        val maxTileHeight = if (compactMode) 114.dp else 154.dp
        val cardWidth = if (idealWidth * (9f / 16f) > maxTileHeight) {
            maxTileHeight * (16f / 9f)
        } else {
            idealWidth
        }
        val cardHeight = cardWidth * (9f / 16f)
        val context = LocalContext.current
        val density = LocalDensity.current
        val prefetchW = with(density) { (cardWidth * 0.56f).roundToPx().coerceAtLeast(32) }
        val prefetchH = with(density) { (cardWidth * 0.56f * (9f / 16f)).roundToPx().coerceAtLeast(24) }

        // Prefetch only 4 items ahead from local/Coil cache (zero API/EPG calls during scroll)
        LaunchedEffect(listState, channels, prefetchW, prefetchH, lowRamRgb565) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                .distinctUntilChanged()
                .collect { lastVisible ->
                    val start = lastVisible + 1
                    val end = (lastVisible + 4).coerceAtMost(channels.lastIndex)
                    if (start <= end) {
                        val loader = context.imageLoader
                        for (idx in start..end) {
                            val ch = channels[idx]
                            val req = ImageRequest.Builder(context)
                                .data(ch.logoUrl ?: ch.logoRes)
                                .size(prefetchW, prefetchH)
                                .precision(Precision.EXACT)
                                .allowHardware(true)
                                .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                                .crossfade(false)
                                .build()
                            loader.enqueue(req)
                        }
                    }
                }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 10.dp)
        ) {
            // Section Header: "Business · 4 channels"
            Text(
                text = "$title · $countLabel",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (compactMode) 14.5.sp else 17.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = horizontalPad)
                    .testTag("rail_header")
            )

            if (channels.isEmpty()) {
                EmptyRailBanner(
                    modifier = Modifier
                        .padding(horizontal = horizontalPad)
                        .height(cardHeight)
                )
            } else {
                CompositionLocalProvider(LocalBringIntoViewSpec provides tvPivotSpec) {
                    LazyRow(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = horizontalPad,
                            end = horizontalPad,
                            top = 4.dp,
                            bottom = 4.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("channel_rail_list")
                    ) {
                        itemsIndexed(
                            items = channels,
                            key = { _, channel -> channel.id },
                            contentType = { _, _ -> "tv_channel_card" }
                        ) { index, channel ->
                            val cardFocusCb = remember(channel, index, onChannelFocused) {
                                { onChannelFocused(channel, index) }
                            }
                            val cardClickCb = remember(channel, onChannelClicked) {
                                { onChannelClicked(channel) }
                            }
                            TvChannelCard(
                                channel = channel,
                                isFavourite = channel.id in favouriteIds,
                                lowRamRgb565 = lowRamRgb565,
                                cardWidth = cardWidth,
                                onFocused = cardFocusCb,
                                onClick = cardClickCb,
                                modifier = (if (index == 0) {
                                    Modifier.focusRequester(firstCardFocusRequester)
                                } else {
                                    Modifier
                                }).focusProperties {
                                    up = upFocusRequester
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvChannelCard(
    channel: TvChannel,
    isFavourite: Boolean,
    lowRamRgb565: Boolean,
    cardWidth: androidx.compose.ui.unit.Dp,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var lastFocused by remember { mutableStateOf(false) }
    var logoLoadFailed by remember(channel.logoUrl, channel.logoRes) { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "channel_card_focus_scale"
    )

    val logoWidthDp = cardWidth * 0.56f
    val logoHeightDp = logoWidthDp * (9f / 16f)
    val logoWidthPx = with(density) { logoWidthDp.roundToPx().coerceAtLeast(32) }
    val logoHeightPx = with(density) { logoHeightDp.roundToPx().coerceAtLeast(24) }

    // Strict exact-size Coil request with hardware bitmaps + RGB_565 low-RAM config & solid @color placeholder
    val imageRequest = remember(channel.logoUrl, channel.logoRes, logoWidthPx, logoHeightPx, lowRamRgb565) {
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

    val accessibilityLabel = stringResource(
        R.string.channel_card_content_desc,
        channel.name,
        channel.number
    )
    val shape = RoundedCornerShape(10.dp)

    // True 16:9 landscape tile
    Box(
        modifier = modifier
            .width(cardWidth)
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (focused) CardSlateFocused else CardSlate)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = shape
            )
            .semantics { contentDescription = accessibilityLabel }
            .onFocusChanged { state ->
                if (state.isFocused && !lastFocused) {
                    onFocused()
                }
                lastFocused = state.isFocused
            }
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .testTag("channel_card_${channel.number}")
    ) {
        // Centered channel logo with proper aspect ratio, shifted slightly above bottom title
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 18.dp, top = 8.dp)
                .width(logoWidthDp)
                .height(logoHeightDp),
            contentAlignment = Alignment.Center
        ) {
            if (logoLoadFailed) {
                // Crisp fallback badge when logo image fails to load
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF232B3A))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = channelInitials(channel.name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        ),
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
            } else {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = channel.name,
                    placeholder = solidPlaceholder,
                    error = solidPlaceholder,
                    contentScale = ContentScale.Fit,
                    onError = { logoLoadFailed = true },
                    onSuccess = { logoLoadFailed = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(4.dp))
                )
            }
        }

        // Top-right channel number badge ("29", "30", "54", "55")
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(BadgeNumberBg)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = channel.number.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = TextPrimary
            )
        }

        // Top-left small star indicator when pinned to favourites
        if (isFavourite) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = FavouriteGold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(9.dp)
                    .size(14.dp)
            )
        }

        // Bottom-left crisp channel name inside the card
        Text(
            text = channel.name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun EmptyRailBanner(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardSlate)
            .border(1.dp, CardBorderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.StarOutline,
            contentDescription = null,
            tint = FavouriteGold,
            modifier = Modifier.size(28.dp)
        )
        Column {
            Text(
                text = stringResource(R.string.empty_favourites_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.empty_favourites_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
    }
}
