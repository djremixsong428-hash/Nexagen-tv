package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.SerialItem
import com.example.data.TvChannel
import com.example.data.hexColor
import com.example.data.toPlayableChannel
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private val SerialHeroBorderColor = Color(0xFF4F9BE0)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SerialsScreenContent(
    serials: List<SerialItem>,
    lowRamRgb565: Boolean,
    compactMode: Boolean,
    watchNowFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onPlayMedia: (TvChannel) -> Unit,
    onOpenChannels: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val featuredSerials = remember(serials) {
        serials.filter { it.isFeatured }.ifEmpty { serials.take(4) }.take(4)
    }

    var activeTypeFilter by remember { mutableStateOf("All") }
    var activeHeroIndex by remember { mutableIntStateOf(0) }
    var debouncedHeroIndex by remember { mutableIntStateOf(0) }
    var infoSerial by remember { mutableStateOf<SerialItem?>(null) }

    // 150ms debounce strictly for hero banner metadata/art swap during rapid D-pad navigation
    LaunchedEffect(activeHeroIndex, featuredSerials.size) {
        delay(150L)
        debouncedHeroIndex = activeHeroIndex.coerceIn(0, (featuredSerials.size - 1).coerceAtLeast(0))
    }

    val currentHero by remember(featuredSerials, serials) {
        derivedStateOf {
            featuredSerials.getOrElse(debouncedHeroIndex) { serials.first() }
        }
    }
    val filteredSerials by remember(serials, activeTypeFilter) {
        derivedStateOf {
            when (activeTypeFilter) {
                "TV Shows" -> serials.filter { it.showType.equals("TV Show", true) }.ifEmpty { serials }
                "Reality Shows" -> serials.filter { it.showType.equals("Reality Show", true) }.ifEmpty { serials }
                else -> serials
            }
        }
    }
    val languageGroups by remember(filteredSerials) {
        derivedStateOf {
            filteredSerials.groupBy { it.language }.entries.toList()
        }
    }

    val horizontalPad = if (compactMode) 24.dp else 44.dp
    val cardWidth = if (compactMode) 176.dp else 214.dp
    val tvPivotSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val targetLeadingEdge = (containerSize * 0.06f).coerceAtMost(containerSize - size)
                return offset - targetLeadingEdge
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("serials_screen"),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactMode) 10.dp else 14.dp)
    ) {
        // 1. Featured Serial Hero Banner Card
        item(key = "serial_hero_banner", contentType = "serial_hero") {
            val onWatchNowImmediate = remember(featuredSerials, serials, onPlayMedia) {
                {
                    val idx = activeHeroIndex.coerceIn(0, (featuredSerials.size - 1).coerceAtLeast(0))
                    val target = featuredSerials.getOrElse(idx) { serials.first() }
                    onPlayMedia(target.toPlayableChannel(601 + idx))
                }
            }
            val onMoreInfoImmediate = remember(featuredSerials, serials) {
                {
                    val idx = activeHeroIndex.coerceIn(0, (featuredSerials.size - 1).coerceAtLeast(0))
                    infoSerial = featuredSerials.getOrElse(idx) { serials.first() }
                }
            }
            val onSelectDotStable = remember { { idx: Int -> activeHeroIndex = idx } }
            FeaturedSerialHeroCard(
                serial = currentHero,
                dotCount = featuredSerials.size,
                activeDotIndex = activeHeroIndex,
                lowRamRgb565 = lowRamRgb565,
                compactMode = compactMode,
                watchNowFocusRequester = watchNowFocusRequester,
                upFocusRequester = upFocusRequester,
                onSelectDot = onSelectDotStable,
                onWatchNow = onWatchNowImmediate,
                onMoreInfo = onMoreInfoImmediate,
                modifier = Modifier.padding(horizontal = horizontalPad)
            )
        }

        // 2. Quick Action Row: 4 wide dark rounded pills ("TV Shows", "Reality Shows", "Channels", "Search")
        item(key = "serial_quick_actions", contentType = "serial_quick_actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad),
                horizontalArrangement = Arrangement.spacedBy(if (compactMode) 10.dp else 14.dp)
            ) {
                SerialQuickActionPill(
                    label = "TV Shows",
                    selected = activeTypeFilter == "TV Shows",
                    compactMode = compactMode,
                    onClick = {
                        activeTypeFilter = if (activeTypeFilter == "TV Shows") "All" else "TV Shows"
                    },
                    modifier = Modifier.weight(1f)
                )
                SerialQuickActionPill(
                    label = "Reality Shows",
                    selected = activeTypeFilter == "Reality Shows",
                    compactMode = compactMode,
                    onClick = {
                        activeTypeFilter = if (activeTypeFilter == "Reality Shows") "All" else "Reality Shows"
                    },
                    modifier = Modifier.weight(1f)
                )
                SerialQuickActionPill(
                    label = "Channels",
                    selected = false,
                    compactMode = compactMode,
                    onClick = onOpenChannels,
                    modifier = Modifier.weight(1f)
                )
                SerialQuickActionPill(
                    label = "Search",
                    selected = false,
                    compactMode = compactMode,
                    onClick = onOpenSearch,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 3. Language / Category Rails ("Tamil", "Telugu", etc.) with 16:9 landscape cards
        items(
            items = languageGroups,
            key = { (lang, _) -> "lang_rail_$lang" },
            contentType = { "serial_language_rail" }
        ) { (language, itemsForLang) ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (compactMode) 7.dp else 10.dp)
            ) {
                Text(
                    text = language,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (compactMode) 15.sp else 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = horizontalPad)
                )

                val rowState = rememberLazyListState()
                val prefetchContext = LocalContext.current
                val prefetchDensity = LocalDensity.current
                val prefetchW = with(prefetchDensity) { cardWidth.roundToPx().coerceAtLeast(96) }
                val prefetchH = with(prefetchDensity) { (cardWidth * (9f / 16f)).roundToPx().coerceAtLeast(54) }

                // Prefetch only 4 thumbnails ahead from Coil cache (zero API calls during scroll)
                LaunchedEffect(rowState, itemsForLang, prefetchW, prefetchH, lowRamRgb565) {
                    snapshotFlow { rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                        .distinctUntilChanged()
                        .collect { lastVisible ->
                            val start = lastVisible + 1
                            val end = (lastVisible + 4).coerceAtMost(itemsForLang.lastIndex)
                            if (start <= end) {
                                val loader = prefetchContext.imageLoader
                                for (idx in start..end) {
                                    val url = itemsForLang[idx].thumbnailUrl
                                    if (!url.isNullOrBlank()) {
                                        val req = ImageRequest.Builder(prefetchContext)
                                            .data(url)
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
                }

                CompositionLocalProvider(LocalBringIntoViewSpec provides tvPivotSpec) {
                    LazyRow(
                        state = rowState,
                        contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (compactMode) 10.dp else 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("serials_rail_${language.lowercase()}")
                    ) {
                        itemsIndexed(
                            items = itemsForLang,
                            key = { _, show -> show.id },
                            contentType = { _, _ -> "serial_landscape_card" }
                        ) { index, show ->
                            val cardFocusCb = remember(show.id, featuredSerials) {
                                {
                                    val featIdx = featuredSerials.indexOfFirst { it.id == show.id }
                                    if (featIdx >= 0) activeHeroIndex = featIdx
                                }
                            }
                            val cardClickCb = remember(show, index, onPlayMedia) {
                                { onPlayMedia(show.toPlayableChannel(601 + index)) }
                            }
                            SerialLandscapeCard(
                                serial = show,
                                cardWidth = cardWidth,
                                lowRamRgb565 = lowRamRgb565,
                                onFocused = cardFocusCb,
                                onClick = cardClickCb
                            )
                        }
                    }
                }
            }
        }
    }

    infoSerial?.let { show ->
        MediaInfoDialog(
            title = show.title,
            metadata = "${show.language} · ${show.channelName} · ${show.showType} · ${show.episodeCode}",
            synopsis = show.synopsis,
            onWatchNow = {
                infoSerial = null
                onPlayMedia(show.toPlayableChannel(601))
            },
            onDismiss = { infoSerial = null }
        )
    }
}

@Composable
private fun FeaturedSerialHeroCard(
    serial: SerialItem,
    dotCount: Int,
    activeDotIndex: Int,
    lowRamRgb565: Boolean,
    compactMode: Boolean,
    watchNowFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onSelectDot: (Int) -> Unit,
    onWatchNow: () -> Unit,
    onMoreInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val heroHeight = if (compactMode) 196.dp else 252.dp
    val shape = RoundedCornerShape(20.dp)
    val backdropReq = remember(serial.backdropRes, lowRamRgb565) {
        val targetW = with(density) { (if (compactMode) 820.dp else 960.dp).roundToPx().coerceAtMost(1280) }
        val targetH = with(density) { heroHeight.roundToPx().coerceAtMost(540) }
        ImageRequest.Builder(context)
            .data(serial.backdropRes)
            .size(targetW, targetH)
            .precision(Precision.EXACT)
            .allowHardware(true)
            .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .placeholder(R.color.backdrop_placeholder)
            .error(R.color.backdrop_placeholder)
            .crossfade(false)
            .build()
    }
    val placeholder = remember { ColorPainter(Color(0xFF0A0F18)) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
            .clip(shape)
            .background(Color(0xFF0A0F18))
            .border(1.5.dp, SerialHeroBorderColor, shape)
            .testTag("serial_hero_card")
    ) {
        AsyncImage(
            model = backdropReq,
            contentDescription = serial.title,
            placeholder = placeholder,
            error = placeholder,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle dark gradient scrim keeping mountains/show art visible on the right
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xD8050A12),
                        0.45f to Color(0x8808101C),
                        1f to Color(0x1E08101C)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = if (compactMode) 22.dp else 30.dp, end = 24.dp, bottom = 14.dp)
                .widthIn(max = if (compactMode) 370.dp else 460.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 10.dp)
        ) {
            Text(
                text = serial.title,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = if (compactMode) 24.sp else 32.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${serial.language} · ${serial.channelName} · ${serial.showType}",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (compactMode) 12.sp else 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color(0xFFE5EAF2),
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(if (compactMode) 2.dp else 4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HeroPrimaryBlueButton(
                    label = "Watch Now",
                    compact = compactMode,
                    onClick = onWatchNow,
                    modifier = Modifier
                        .focusRequester(watchNowFocusRequester)
                        .focusProperties { up = upFocusRequester }
                        .testTag("serial_watch_now_button")
                )
                HeroSecondaryOutlineButton(
                    label = "More Info",
                    compact = compactMode,
                    onClick = onMoreInfo,
                    modifier = Modifier
                        .focusProperties { up = upFocusRequester }
                        .testTag("serial_more_info_button")
                )
            }
        }

        CarouselIndicatorDots(
            count = dotCount,
            activeIndex = activeDotIndex,
            onSelect = onSelectDot,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun SerialQuickActionPill(
    label: String,
    selected: Boolean,
    compactMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(110),
        label = "serial_quick_pill_scale"
    )
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .testTag("serial_action_${label.lowercase().replace(" ", "_")}"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .height(if (compactMode) 36.dp else 42.dp)
                .clip(RoundedCornerShape(50))
                .background(if (selected) Color(0xFF1D3350) else Color(0xE60B0F16))
                .border(
                    width = if (focused || selected) 1.5.dp else 1.dp,
                    color = when {
                        focused -> FocusBorderWhite
                        selected -> EpgProgressBlue
                        else -> Color(0x36FFFFFF)
                    },
                    shape = RoundedCornerShape(50)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compactMode) 12.sp else 13.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SerialLandscapeCard(
    serial: SerialItem,
    cardWidth: androidx.compose.ui.unit.Dp,
    lowRamRgb565: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var lastFocused by remember { mutableStateOf(false) }
    var imageFailed by remember(serial.thumbnailUrl) { mutableStateOf(serial.thumbnailUrl.isNullOrBlank()) }

    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "serial_card_scale"
    )
    val cardHeight = cardWidth * (9f / 16f)
    val shape = RoundedCornerShape(10.dp)

    val imageRequest = remember(serial.thumbnailUrl, cardWidth, lowRamRgb565) {
        val wPx = with(density) { cardWidth.roundToPx().coerceAtLeast(96) }
        val hPx = with(density) { cardHeight.roundToPx().coerceAtLeast(54) }
        ImageRequest.Builder(context)
            .data(serial.thumbnailUrl)
            .size(wPx, hPx)
            .precision(Precision.EXACT)
            .allowHardware(true)
            .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .placeholder(R.color.card_placeholder)
            .error(R.color.card_placeholder)
            .crossfade(false)
            .build()
    }
    val placeholder = remember { ColorPainter(Color(0xFF141821)) }

    Box(
        modifier = Modifier
            .width(cardWidth)
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(hexColor(serial.cardStartColor), hexColor(serial.cardEndColor))
                )
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) FocusBorderWhite else Color(0x22FFFFFF),
                shape = shape
            )
            .onFocusChanged { state ->
                if (state.isFocused && !lastFocused) onFocused()
                lastFocused = state.isFocused
            }
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .testTag("serial_card_${serial.id}")
    ) {
        if (!imageFailed && !serial.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageRequest,
                contentDescription = serial.title,
                placeholder = placeholder,
                error = placeholder,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Subtle warm/themed stage glow for crisp broadcast feel
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0x36FFFFFF), Color.Transparent)
                        )
                    )
            )
        }

        // Bottom dark gradient for crisp show title & channel/episode subtitle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.62f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xE807090E)))
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = serial.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${serial.channelName} · ${serial.episodeCode}",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
