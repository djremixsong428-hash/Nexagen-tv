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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.MovieGenres
import com.example.data.MovieItem
import com.example.data.TvChannel
import com.example.data.hexColor
import com.example.data.toPlayableChannel
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private val HeroBlueButtonColor = Color(0xFF1E88F5)
private val HeroCardBorderColor = Color(0xFF4F9BE0)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MoviesScreenContent(
    movies: List<MovieItem>,
    lowRamRgb565: Boolean,
    compactMode: Boolean,
    watchNowFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onPlayMedia: (TvChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val featuredMovies = remember(movies) {
        movies.filter { it.isFeatured }.ifEmpty { movies.take(4) }.take(4)
    }

    var selectedGenre by remember { mutableStateOf("All Movies") }
    var activeHeroIndex by remember { mutableIntStateOf(0) }
    var debouncedHeroIndex by remember { mutableIntStateOf(0) }
    var infoMovie by remember { mutableStateOf<MovieItem?>(null) }

    // 150ms debounce strictly for hero banner artwork/metadata swap during rapid D-pad input
    LaunchedEffect(activeHeroIndex, featuredMovies.size) {
        delay(150L)
        debouncedHeroIndex = activeHeroIndex.coerceIn(0, (featuredMovies.size - 1).coerceAtLeast(0))
    }

    val currentHero by remember(featuredMovies, movies) {
        derivedStateOf {
            featuredMovies.getOrElse(debouncedHeroIndex) { movies.first() }
        }
    }
    val filteredMovies by remember(movies, selectedGenre) {
        derivedStateOf {
            if (selectedGenre == "All Movies") movies
            else movies.filter { it.genre.equals(selectedGenre, ignoreCase = true) }.ifEmpty { movies }
        }
    }

    val horizontalPad = if (compactMode) 24.dp else 44.dp
    val posterWidth = if (compactMode) 118.dp else 142.dp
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
            .testTag("movies_screen"),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactMode) 10.dp else 14.dp)
    ) {
        // 1. Featured Movie Hero Banner Card (rounded border + dark left-to-right scrim)
        item(key = "movie_hero_banner", contentType = "movie_hero") {
            // Instant click dispatch reads activeHeroIndex directly (never blocked by visual debounce)
            val onWatchNowImmediate = remember(featuredMovies, movies, onPlayMedia) {
                {
                    val idx = activeHeroIndex.coerceIn(0, (featuredMovies.size - 1).coerceAtLeast(0))
                    val target = featuredMovies.getOrElse(idx) { movies.first() }
                    onPlayMedia(target.toPlayableChannel(501 + idx))
                }
            }
            val onMoreInfoImmediate = remember(featuredMovies, movies) {
                {
                    val idx = activeHeroIndex.coerceIn(0, (featuredMovies.size - 1).coerceAtLeast(0))
                    infoMovie = featuredMovies.getOrElse(idx) { movies.first() }
                }
            }
            val onSelectDotStable = remember { { idx: Int -> activeHeroIndex = idx } }
            FeaturedMovieHeroCard(
                movie = currentHero,
                dotCount = featuredMovies.size,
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

        // 2. Genre Filter Chips Row
        item(key = "movie_genre_chips", contentType = "movie_genres") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = horizontalPad),
                horizontalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = MovieGenres,
                    key = { "genre_$it" },
                    contentType = { "genre_chip" }
                ) { genre ->
                    val chipIcon = remember(genre) { genreIcon(genre) }
                    val chipClick = remember(genre) { { selectedGenre = genre } }
                    GenreFilterChip(
                        label = genre,
                        icon = chipIcon,
                        selected = selectedGenre == genre,
                        compactMode = compactMode,
                        onClick = chipClick
                    )
                }
            }
        }

        // 3. Popular Movies Header + 2:3 Portrait Poster Rail
        item(key = "popular_movies_section", contentType = "movie_rail") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 10.dp)
            ) {
                Text(
                    text = if (selectedGenre == "All Movies") "Popular Movies" else "$selectedGenre Movies",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (compactMode) 15.sp else 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = horizontalPad)
                )

                val posterRailState = rememberLazyListState()
                val prefetchContext = LocalContext.current
                val prefetchDensity = LocalDensity.current
                val prefetchW = with(prefetchDensity) { posterWidth.roundToPx().coerceAtLeast(64) }
                val prefetchH = with(prefetchDensity) { (posterWidth * 1.48f).roundToPx().coerceAtLeast(96) }

                // Prefetch only 4 posters ahead from Coil cache (zero API calls during scroll)
                LaunchedEffect(posterRailState, filteredMovies, prefetchW, prefetchH, lowRamRgb565) {
                    snapshotFlow { posterRailState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                        .distinctUntilChanged()
                        .collect { lastVisible ->
                            val start = lastVisible + 1
                            val end = (lastVisible + 4).coerceAtMost(filteredMovies.lastIndex)
                            if (start <= end) {
                                val loader = prefetchContext.imageLoader
                                for (idx in start..end) {
                                    val url = filteredMovies[idx].posterUrl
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
                        state = posterRailState,
                        contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (compactMode) 10.dp else 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("popular_movies_rail")
                    ) {
                        itemsIndexed(
                            items = filteredMovies,
                            key = { _, movie -> movie.id },
                            contentType = { _, _ -> "movie_poster_card" }
                        ) { index, movie ->
                            val posterFocusCb = remember(movie.id, featuredMovies) {
                                {
                                    val featIdx = featuredMovies.indexOfFirst { it.id == movie.id }
                                    if (featIdx >= 0) activeHeroIndex = featIdx
                                }
                            }
                            val posterClickCb = remember(movie, index, onPlayMedia) {
                                { onPlayMedia(movie.toPlayableChannel(501 + index)) }
                            }
                            MoviePosterCard(
                                movie = movie,
                                posterWidth = posterWidth,
                                lowRamRgb565 = lowRamRgb565,
                                onFocused = posterFocusCb,
                                onClick = posterClickCb
                            )
                        }
                    }
                }
            }
        }
    }

    infoMovie?.let { movie ->
        MediaInfoDialog(
            title = movie.title,
            metadata = "${movie.languages} · ${movie.rating} · ${movie.genre} · ${movie.year} · ${movie.duration}",
            synopsis = movie.synopsis,
            onWatchNow = {
                infoMovie = null
                onPlayMedia(movie.toPlayableChannel(501))
            },
            onDismiss = { infoMovie = null }
        )
    }
}

@Composable
private fun FeaturedMovieHeroCard(
    movie: MovieItem,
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
    val heroHeight = if (compactMode) 202.dp else 258.dp
    val shape = RoundedCornerShape(20.dp)
    val backdropReq = remember(movie.backdropRes, lowRamRgb565) {
        val targetW = with(density) { (if (compactMode) 820.dp else 960.dp).roundToPx().coerceAtMost(1280) }
        val targetH = with(density) { heroHeight.roundToPx().coerceAtMost(540) }
        ImageRequest.Builder(context)
            .data(movie.backdropRes)
            .size(targetW, targetH)
            .precision(Precision.EXACT)
            .allowHardware(true)
            .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .placeholder(R.color.backdrop_placeholder)
            .error(R.color.backdrop_placeholder)
            .crossfade(false)
            .build()
    }
    val placeholder = remember { ColorPainter(Color(0xFF06090F)) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
            .clip(shape)
            .background(Color(0xFF05080D))
            .border(1.5.dp, HeroCardBorderColor, shape)
            .testTag("movie_hero_card")
    ) {
        // Right-weighted 16:9 cinema art
        AsyncImage(
            model = backdropReq,
            contentDescription = movie.title,
            placeholder = placeholder,
            error = placeholder,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Smooth left-to-right dark gradient scrim so text stays razor sharp & hides any left edge
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xFF030508),
                        0.40f to Color(0xFA04070C),
                        0.62f to Color(0x9904070C),
                        1f to Color(0x1804070C)
                    )
                )
        )

        // Left-aligned movie title, badge, metadata, synopsis, and buttons
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = if (compactMode) 22.dp else 30.dp, end = 24.dp, bottom = 14.dp)
                .widthIn(max = if (compactMode) 370.dp else 460.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 9.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column {
                    Text(
                        text = movie.title,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = if (compactMode) 24.sp else 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = movie.languages,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (compactMode) 9.5.sp else 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        ),
                        color = Color(0xFFE5EAF2)
                    )
                }

                if (!movie.badgeLabel.isNullOrBlank()) {
                    EarlyAccessGoldBadge(label = movie.badgeLabel, compact = compactMode)
                }
            }

            Text(
                text = movie.rating,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compactMode) 11.sp else 12.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color(0xFFE8ECF2)
            )

            Text(
                text = movie.synopsis,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (compactMode) 11.5.sp else 13.5.sp,
                    lineHeight = if (compactMode) 16.sp else 19.sp
                ),
                color = TextPrimary.copy(alpha = 0.92f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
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
                        .testTag("movie_watch_now_button")
                )
                HeroSecondaryOutlineButton(
                    label = "More Info",
                    compact = compactMode,
                    onClick = onMoreInfo,
                    modifier = Modifier
                        .focusProperties { up = upFocusRequester }
                        .testTag("movie_more_info_button")
                )
            }
        }

        // Bottom centered carousel indicator dots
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
private fun EarlyAccessGoldBadge(label: String, compact: Boolean) {
    val sizeDp = if (compact) 42.dp else 52.dp
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFF6D365), Color(0xFFD99B26), Color(0xFFF9DF8B))
                )
            )
            .border(1.5.dp, Color(0xFF8C6214), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.replace(" ", "\n"),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = if (compact) 6.5.sp else 8.sp,
                lineHeight = if (compact) 7.5.sp else 9.sp,
                fontWeight = FontWeight.ExtraBold
            ),
            color = Color(0xFF231802),
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
private fun GenreFilterChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    compactMode: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "genre_chip_scale"
    )
    val bgColor = when {
        selected -> Color(0xFF233247)
        focused -> Color(0xFF1F2733)
        else -> Color(0xE011161E)
    }
    val borderColor = when {
        focused -> FocusBorderWhite
        selected -> EpgProgressBlue
        else -> Color(0x2EFFFFFF)
    }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .testTag("genre_chip_${label.lowercase().replace(" ", "_")}"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(50))
                .background(bgColor)
                .border(if (focused || selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(50))
                .padding(horizontal = if (compactMode) 14.dp else 18.dp, vertical = if (compactMode) 7.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected || focused) TextPrimary else Color(0xFFD5DCE6),
                modifier = Modifier.size(if (compactMode) 14.dp else 16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compactMode) 11.sp else 12.5.sp,
                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = TextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun MoviePosterCard(
    movie: MovieItem,
    posterWidth: androidx.compose.ui.unit.Dp,
    lowRamRgb565: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var lastFocused by remember { mutableStateOf(false) }
    var imageFailed by remember(movie.posterUrl) { mutableStateOf(movie.posterUrl.isNullOrBlank()) }

    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "movie_poster_scale"
    )
    val posterHeight = posterWidth * 1.48f
    val shape = RoundedCornerShape(10.dp)

    val imageRequest = remember(movie.posterUrl, posterWidth, lowRamRgb565) {
        val wPx = with(density) { posterWidth.roundToPx().coerceAtLeast(64) }
        val hPx = with(density) { posterHeight.roundToPx().coerceAtLeast(96) }
        ImageRequest.Builder(context)
            .data(movie.posterUrl)
            .size(wPx, hPx)
            .precision(Precision.EXACT)
            .allowHardware(true)
            .bitmapConfig(if (lowRamRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .placeholder(R.color.card_placeholder)
            .error(R.color.card_placeholder)
            .crossfade(false)
            .build()
    }
    val placeholder = remember { ColorPainter(Color(0xFF141A24)) }

    Box(
        modifier = Modifier
            .width(posterWidth)
            .aspectRatio(2f / 3f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(hexColor(movie.posterStartColor), hexColor(movie.posterEndColor))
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
            .testTag("movie_poster_${movie.id}")
    ) {
        if (!imageFailed && !movie.posterUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageRequest,
                contentDescription = movie.title,
                placeholder = placeholder,
                error = placeholder,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Subtle stylized decorative glow when no remote poster URL is present
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.65f)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(hexColor(movie.accentColor).copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
            )
            Text(
                text = movie.genre.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                ),
                color = hexColor(movie.accentColor),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )
        }

        // Bottom dark scrim + crisp poster title
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.45f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xEA05080D)))
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = movie.title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    lineHeight = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun HeroPrimaryBlueButton(
    label: String,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "hero_blue_btn_scale"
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
                .height(if (compact) 36.dp else 42.dp)
                .clip(RoundedCornerShape(50))
                .background(if (focused) Color(0xFF399BFF) else HeroBlueButtonColor)
                .border(
                    width = if (focused) 2.dp else 0.dp,
                    color = if (focused) FocusBorderWhite else Color.Transparent,
                    shape = RoundedCornerShape(50)
                )
                .padding(horizontal = if (compact) 18.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 12.sp else 13.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun HeroSecondaryOutlineButton(
    label: String,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "hero_outline_btn_scale"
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
                .height(if (compact) 36.dp else 42.dp)
                .clip(RoundedCornerShape(50))
                .background(if (focused) Color(0x66FFFFFF) else Color(0x52121822))
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) FocusBorderWhite else Color(0x66FFFFFF),
                    shape = RoundedCornerShape(50)
                )
                .padding(horizontal = if (compact) 16.dp else 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(if (compact) 16.dp else 18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 12.sp else 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun CarouselIndicatorDots(
    count: Int,
    activeIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count.coerceAtLeast(1)) {
            val isActive = i == activeIndex
            val dotClick = remember(i, onSelect) { { onSelect(i) } }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvClickable(onClick = dotClick),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(if (isActive) 22.dp else 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isActive) EpgProgressBlue else Color(0x99FFFFFF))
                )
            }
        }
    }
}

@Composable
internal fun MediaInfoDialog(
    title: String,
    metadata: String,
    synopsis: String,
    onWatchNow: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 500.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF50B1526))
                .border(1.5.dp, Color(0x4D7AB8FF), RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
            Text(text = metadata, style = MaterialTheme.typography.labelLarge, color = EpgProgressBlue)
            Text(text = synopsis, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeroPrimaryBlueButton(label = "Watch Now", compact = false, onClick = onWatchNow)
                HeroSecondaryOutlineButton(label = "Close", compact = false, onClick = onDismiss)
            }
        }
    }
}

private fun genreIcon(genre: String): ImageVector = when (genre) {
    "All Movies" -> Icons.Rounded.GridView
    "Action" -> Icons.Rounded.LocalMovies
    "Comedy" -> Icons.Rounded.SentimentSatisfied
    "Drama" -> Icons.Rounded.TheaterComedy
    "Thriller" -> Icons.Rounded.GpsFixed
    "Horror" -> Icons.Rounded.Psychology
    "Sci-Fi" -> Icons.Rounded.RocketLaunch
    "Animation" -> Icons.Rounded.AutoAwesome
    else -> Icons.Rounded.GridView
}
