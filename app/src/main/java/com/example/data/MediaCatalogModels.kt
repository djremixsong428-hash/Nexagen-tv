package com.example.data

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.R

@Immutable
data class MovieItem(
    val id: String,
    val title: String,
    val badgeLabel: String? = null,
    val languages: String,
    val rating: String,
    val genre: String,
    val synopsis: String,
    val posterUrl: String? = null,
    @DrawableRes val backdropRes: Int = R.drawable.img_movie_hero_obsession,
    val posterStartColor: Long = 0xFF1F2A44,
    val posterEndColor: Long = 0xFF0A0D14,
    val accentColor: Long = 0xFF2FA8FF,
    val streamUrl: String,
    val isHls: Boolean = true,
    val year: String = "2025",
    val duration: String = "2h 08m",
    val isFeatured: Boolean = false,
    val xtreamStreamId: Int = 0,
    val containerExtension: String = "m3u8"
)

@Immutable
data class SerialItem(
    val id: String,
    val title: String,
    val language: String,
    val channelName: String,
    val episodeCode: String,
    val showType: String,
    val synopsis: String,
    val thumbnailUrl: String? = null,
    @DrawableRes val backdropRes: Int = R.drawable.img_hero_mountains,
    val cardStartColor: Long = 0xFF1C2331,
    val cardEndColor: Long = 0xFF090C12,
    val streamUrl: String,
    val isHls: Boolean = true,
    val isFeatured: Boolean = false,
    val xtreamStreamId: Int = 0
)

fun MovieItem.toPlayableChannel(number: Int = 501): TvChannel {
    val now = System.currentTimeMillis()
    return TvChannel(
        id = id,
        tvgId = id,
        number = number,
        name = title,
        categoryId = "Movies",
        logoRes = R.drawable.logo_star_gold,
        logoUrl = posterUrl,
        backdropRes = backdropRes,
        isCircularLogo = false,
        showTitle = title,
        synopsis = synopsis,
        epgStart = rating,
        epgEnd = duration,
        epgProgress = 0.08f,
        epgStartMs = now,
        epgStopMs = now + 7_200_000L,
        nextShowTitle = "$genre · $languages",
        nextShowStart = year,
        streamUrl = streamUrl,
        isHls = isHls,
        region = languages,
        qualityTag = "HD",
        xtreamStreamId = xtreamStreamId,
        streamType = "movie",
        containerExtension = containerExtension
    )
}

fun SerialItem.toPlayableChannel(number: Int = 601): TvChannel {
    val now = System.currentTimeMillis()
    return TvChannel(
        id = id,
        tvgId = id,
        number = number,
        name = channelName,
        categoryId = "Serials",
        logoRes = R.drawable.logo_starplus,
        logoUrl = thumbnailUrl,
        backdropRes = backdropRes,
        isCircularLogo = false,
        showTitle = "$title · $episodeCode",
        synopsis = synopsis,
        epgStart = language,
        epgEnd = showType,
        epgProgress = 0.35f,
        epgStartMs = now,
        epgStopMs = now + 3_600_000L,
        nextShowTitle = "Next Episode · $channelName",
        nextShowStart = episodeCode,
        streamUrl = streamUrl,
        isHls = isHls,
        region = language,
        qualityTag = "HD",
        xtreamStreamId = xtreamStreamId,
        streamType = "series",
        containerExtension = if (isHls) "m3u8" else "mp4"
    )
}

/**
 * Merges synced Xtream/M3U VOD movies with curated fallback showcase tiles matching Reference 1.
 */
fun buildMoviesCatalog(syncedChannels: List<TvChannel>): List<MovieItem> {
    val syncedMovies = syncedChannels
        .filter { it.streamType == "movie" || it.categoryId.equals("Movies", ignoreCase = true) }
        .mapIndexed { idx, ch ->
            val palette = MoviePosterPalettes[idx % MoviePosterPalettes.size]
            MovieItem(
                id = ch.id,
                title = ch.name,
                badgeLabel = if (idx == 0) "EARLY ACCESS" else null,
                languages = if (ch.region.isNotBlank()) ch.region.uppercase() else "ENGLISH | HINDI",
                rating = "UA 16+",
                genre = MovieGenres[(idx % (MovieGenres.size - 1)) + 1],
                synopsis = ch.synopsis.ifBlank { "Stream in crisp hardware-decoded HD on NextGenTV." },
                posterUrl = ch.logoUrl,
                backdropRes = if (idx == 0) R.drawable.img_movie_hero_obsession else R.drawable.img_hero_cinema,
                posterStartColor = palette.first,
                posterEndColor = palette.second,
                accentColor = palette.third,
                streamUrl = ch.streamUrl,
                isHls = ch.isHls,
                year = "2025",
                duration = "2h 10m",
                isFeatured = idx < 4,
                xtreamStreamId = ch.xtreamStreamId,
                containerExtension = ch.containerExtension
            )
        }

    // Use real Xtream VOD movies first whenever available; otherwise provide the curated showcase
    return if (syncedMovies.size >= 4) syncedMovies else DefaultMoviesShowcase
}

/**
 * Merges synced Xtream/M3U series with curated fallback Tamil & Telugu rails matching Reference 2.
 */
fun buildSerialsCatalog(syncedChannels: List<TvChannel>): List<SerialItem> {
    val syncedSerials = syncedChannels
        .filter { it.streamType == "series" || it.categoryId.equals("Serials", ignoreCase = true) }
        .mapIndexed { idx, ch ->
            val lang = when {
                ch.name.contains("Tamil", true) || ch.region.contains("Tamil", true) -> "Tamil"
                ch.name.contains("Telugu", true) || ch.region.contains("Telugu", true) -> "Telugu"
                ch.name.contains("Hindi", true) || ch.region.contains("Hindi", true) -> "Hindi"
                else -> if (idx % 2 == 0) "Tamil" else "Telugu"
            }
            val palette = SerialCardPalettes[idx % SerialCardPalettes.size]
            SerialItem(
                id = ch.id,
                title = ch.showTitle.ifBlank { ch.name },
                language = lang,
                channelName = ch.name,
                episodeCode = "E${200 + idx * 17}",
                showType = if (idx % 3 == 0) "Reality Show" else "TV Show",
                synopsis = ch.synopsis.ifBlank { "Catch the latest episode on $lang TV." },
                thumbnailUrl = ch.logoUrl,
                backdropRes = if (idx % 2 == 0) R.drawable.img_hero_mountains else R.drawable.img_serial_card_warm,
                cardStartColor = palette.first,
                cardEndColor = palette.second,
                streamUrl = ch.streamUrl,
                isHls = ch.isHls,
                isFeatured = idx < 4,
                xtreamStreamId = ch.xtreamStreamId
            )
        }

    return if (syncedSerials.size >= 4) syncedSerials else DefaultSerialsShowcase
}

val MovieGenres = listOf(
    "All Movies",
    "Action",
    "Comedy",
    "Drama",
    "Thriller",
    "Horror",
    "Sci-Fi",
    "Animation"
)

private val MoviePosterPalettes = listOf(
    Triple(0xFF2D3E5E, 0xFF0A0F1A, 0xFF60A5FA),
    Triple(0xFF423E3B, 0xFF121010, 0xFFD6D3D1),
    Triple(0xFF8C2D19, 0xFF1D102A, 0xFFFB923C),
    Triple(0xFF40341A, 0xFF0E0D09, 0xFFFACC15),
    Triple(0xFF14532D, 0xFF071A10, 0xFF4ADE80),
    Triple(0xFF7F1D1D, 0xFF1A0909, 0xFFF87171),
    Triple(0xFF86198F, 0xFF240B29, 0xFFE879F9),
    Triple(0xFF78350F, 0xFF1A0F07, 0xFFFBBF24)
)

private val SerialCardPalettes = listOf(
    Pair(0xFF7C1F12, 0xFF170B08),
    Pair(0xFFEA580C, 0xFF7C2D12),
    Pair(0xFFCA8A04, 0xFF422006),
    Pair(0xFF1E293B, 0xFF0B0F17),
    Pair(0xFFDC2626, 0xFF7F1D1D),
    Pair(0xFF4C1D95, 0xFF1E1B4B)
)

private const val FALLBACK_HLS_URL = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

val DefaultMoviesShowcase = listOf(
    MovieItem(
        id = "mv_obsession",
        title = "OBSESSION",
        badgeLabel = "EARLY ACCESS",
        languages = "ENGLISH | HINDI",
        rating = "A 18+",
        genre = "Thriller",
        synopsis = "A hopeless romantic finds himself getting exactly what he wished for but soon discovers that some desires come at a dark, sinister price.",
        backdropRes = R.drawable.img_movie_hero_obsession,
        posterStartColor = 0xFF1C2938,
        posterEndColor = 0xFF070A0F,
        accentColor = 0xFF2FA8FF,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true,
        year = "2026",
        duration = "2h 04m"
    ),
    MovieItem(
        id = "mv_aakasam",
        title = "AAKASAM LO OKA TARA",
        languages = "TELUGU | HINDI",
        rating = "UA 13+",
        genre = "Drama",
        synopsis = "An ambitious young dreamer charts a path beyond the clouds while balancing family hopes and unexpected love.",
        backdropRes = R.drawable.img_hero_mountains,
        posterStartColor = 0xFF334155,
        posterEndColor = 0xFF0F172A,
        accentColor = 0xFF93C5FD,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true,
        year = "2025",
        duration = "2h 18m"
    ),
    MovieItem(
        id = "mv_hail_mary",
        title = "HAIL MARY",
        languages = "ENGLISH | TAMIL",
        rating = "UA 16+",
        genre = "Horror",
        synopsis = "Late at night in a quiet coastal town, one final prayer uncovers a secret buried beneath the lighthouse.",
        backdropRes = R.drawable.img_hero_cinema,
        posterStartColor = 0xFF47433D,
        posterEndColor = 0xFF141311,
        accentColor = 0xFFE5E7EB,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true,
        year = "2025",
        duration = "1h 54m"
    ),
    MovieItem(
        id = "mv_cosmic_samson",
        title = "COSMIC SAMSON",
        languages = "HINDI | ENGLISH",
        rating = "U/A 13+",
        genre = "Sci-Fi",
        synopsis = "A quirky radio technician intercepts a strange signal from orbit that turns his neighborhood upside down.",
        backdropRes = R.drawable.img_hero_stage,
        posterStartColor = 0xFF9A3412,
        posterEndColor = 0xFF2E1065,
        accentColor = 0xFFFB923C,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true,
        year = "2025",
        duration = "2h 12m"
    ),
    MovieItem(
        id = "mv_udta_teer",
        title = "UDTA TEER",
        languages = "HINDI",
        rating = "UA 16+",
        genre = "Action",
        synopsis = "A fearless undercover officer walks straight into a high-stakes syndicate rivalry with only one shot to stop it.",
        backdropRes = R.drawable.img_hero_cinema,
        posterStartColor = 0xFF42361B,
        posterEndColor = 0xFF100E08,
        accentColor = 0xFFFACC15,
        streamUrl = FALLBACK_HLS_URL,
        year = "2025",
        duration = "2h 21m"
    ),
    MovieItem(
        id = "mv_adhure_hum",
        title = "ADHURE HUM ADHURE TUM",
        languages = "HINDI",
        rating = "U/A 7+",
        genre = "Comedy",
        synopsis = "Two fiercely competitive coaches are forced to share a stadium and end up discovering unexpected friendship.",
        backdropRes = R.drawable.img_hero_stage,
        posterStartColor = 0xFF15803D,
        posterEndColor = 0xFF052E16,
        accentColor = 0xFF86EFAC,
        streamUrl = FALLBACK_HLS_URL,
        year = "2025",
        duration = "2h 06m"
    ),
    MovieItem(
        id = "mv_operation_mole",
        title = "OPERATION MOLE",
        languages = "HINDI | TELUGU",
        rating = "A 18+",
        genre = "Action",
        synopsis = "When intelligence leaks jeopardize a border mission, two estranged agents race the clock to expose the insider.",
        backdropRes = R.drawable.img_movie_hero_obsession,
        posterStartColor = 0xFF991B1B,
        posterEndColor = 0xFF1F0A0A,
        accentColor = 0xFFFCA5A5,
        streamUrl = FALLBACK_HLS_URL,
        year = "2026",
        duration = "2h 28m"
    ),
    MovieItem(
        id = "mv_nakhrewaali",
        title = "NAKHREWAALI",
        languages = "HINDI",
        rating = "U/A 13+",
        genre = "Comedy",
        synopsis = "Sparkling banter, chaotic weddings, and heartfelt family drama unfold when opposites collide under one roof.",
        backdropRes = R.drawable.img_serial_card_warm,
        posterStartColor = 0xFFA21CAF,
        posterEndColor = 0xFF3B0764,
        accentColor = 0xFFF0ABFC,
        streamUrl = FALLBACK_HLS_URL,
        year = "2025",
        duration = "2h 02m"
    ),
    MovieItem(
        id = "mv_chor_nikal_2",
        title = "CHOR NIKAL KE BHAGA 2",
        languages = "HINDI | ENGLISH",
        rating = "UA 16+",
        genre = "Thriller",
        synopsis = "A mid-air heist spirals into a global game of double-crosses where nobody holds the real diamond.",
        backdropRes = R.drawable.img_hero_cinema,
        posterStartColor = 0xFF78350F,
        posterEndColor = 0xFF1C1007,
        accentColor = 0xFFFBBF24,
        streamUrl = FALLBACK_HLS_URL,
        year = "2026",
        duration = "1h 58m"
    ),
    MovieItem(
        id = "mv_starlight_quest",
        title = "STARLIGHT QUEST",
        languages = "ENGLISH | HINDI",
        rating = "U",
        genre = "Animation",
        synopsis = "A young inventor and her robot fox soar past floating islands to restore the light of the night sky.",
        backdropRes = R.drawable.img_hero_mountains,
        posterStartColor = 0xFF0369A1,
        posterEndColor = 0xFF082F49,
        accentColor = 0xFF7DD3FC,
        streamUrl = FALLBACK_HLS_URL,
        year = "2025",
        duration = "1h 42m"
    )
)

val DefaultSerialsShowcase = listOf(
    SerialItem(
        id = "sr_kelvi_kalam",
        title = "Kelvi Kalam",
        language = "Tamil",
        channelName = "Sun TV",
        episodeCode = "E2105",
        showType = "Reality Show",
        synopsis = "Fast-paced family quiz and debate show bringing contestants across Tamil Nadu together for lively rounds.",
        backdropRes = R.drawable.img_hero_mountains,
        cardStartColor = 0xFF7A1C12,
        cardEndColor = 0xFF1A0907,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true
    ),
    SerialItem(
        id = "sr_vaagai",
        title = "Vaagai Sooda Vaa",
        language = "Tamil",
        channelName = "Zee Tamil",
        episodeCode = "E298",
        showType = "TV Show",
        synopsis = "Two resilient siblings stand by their family traditions as unexpected rivals challenge their future.",
        backdropRes = R.drawable.img_serial_card_warm,
        cardStartColor = 0xFFEA580C,
        cardEndColor = 0xFF7C2D12,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true
    ),
    SerialItem(
        id = "sr_moondru",
        title = "Moondru Mudichu",
        language = "Tamil",
        channelName = "Sun TV",
        episodeCode = "E731",
        showType = "TV Show",
        synopsis = "An emotional saga of duty, unspoken promises, and the quiet strength that binds a modern household.",
        backdropRes = R.drawable.img_hero_stage,
        cardStartColor = 0xFFCA8A04,
        cardEndColor = 0xFF422006,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true
    ),
    SerialItem(
        id = "sr_masterchef",
        title = "Celebrity Master Chef - Tamil",
        language = "Tamil",
        channelName = "Sony Tamil",
        episodeCode = "E54",
        showType = "Reality Show",
        synopsis = "Beloved stars step into the fiery kitchen to reinvent classic South Indian flavors under intense pressure.",
        backdropRes = R.drawable.img_hero_cinema,
        cardStartColor = 0xFF161B24,
        cardEndColor = 0xFF0A0D12,
        streamUrl = FALLBACK_HLS_URL,
        isFeatured = true
    ),
    SerialItem(
        id = "sr_karthigai",
        title = "Karthigai Deepam",
        language = "Tamil",
        channelName = "Zee Tamil",
        episodeCode = "E1495",
        showType = "TV Show",
        synopsis = "A heartwarming musical romance following Deepa and Karthik through trials that test their devotion.",
        backdropRes = R.drawable.img_serial_card_warm,
        cardStartColor = 0xFFDC2626,
        cardEndColor = 0xFF7C2D12,
        streamUrl = FALLBACK_HLS_URL
    ),
    SerialItem(
        id = "sr_bhairavi_te",
        title = "Bhairavi",
        language = "Telugu",
        channelName = "Sun Gemini Telugu",
        episodeCode = "E58",
        showType = "TV Show",
        synopsis = "A gripping supernatural drama where ancient faith meets courage inside a bustling riverside village.",
        backdropRes = R.drawable.img_hero_stage,
        cardStartColor = 0xFF6B21A8,
        cardEndColor = 0xFF1E1030,
        streamUrl = FALLBACK_HLS_URL
    ),
    SerialItem(
        id = "sr_brahmamudi",
        title = "Brahmamudi",
        language = "Telugu",
        channelName = "Star Maa",
        episodeCode = "E642",
        showType = "TV Show",
        synopsis = "An artist's quiet dreams collide with a prominent family's legacy in this vibrant everyday drama.",
        backdropRes = R.drawable.img_serial_card_warm,
        cardStartColor = 0xFFB45309,
        cardEndColor = 0xFF291404,
        streamUrl = FALLBACK_HLS_URL
    ),
    SerialItem(
        id = "sr_jabardasth",
        title = "Super Comedy Nights",
        language = "Telugu",
        channelName = "ETV Telugu",
        episodeCode = "E412",
        showType = "Reality Show",
        synopsis = "Weekly skits, rapid-fire punchlines, and celebrity judges light up the Telugu weekend stage.",
        backdropRes = R.drawable.img_hero_stage,
        cardStartColor = 0xFF0E7490,
        cardEndColor = 0xFF082F49,
        streamUrl = FALLBACK_HLS_URL
    ),
    SerialItem(
        id = "sr_prema_en",
        title = "Prema Entha Madhuram",
        language = "Telugu",
        channelName = "Zee Telugu",
        episodeCode = "E1120",
        showType = "TV Show",
        synopsis = "Across generations and expectations, two kindred spirits prove that trust outshines every barrier.",
        backdropRes = R.drawable.img_hero_mountains,
        cardStartColor = 0xFF9F1239,
        cardEndColor = 0xFF280915,
        streamUrl = FALLBACK_HLS_URL
    )
)

fun hexColor(argb: Long): Color = Color(argb)
