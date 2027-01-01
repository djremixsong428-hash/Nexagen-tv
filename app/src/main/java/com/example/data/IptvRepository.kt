package com.example.data

import android.content.Context
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.room.withTransaction
import com.example.R
import com.example.data.db.ChannelEntity
import com.example.data.db.ChannelGroupEntity
import com.example.data.db.EpgProgramEntity
import com.example.data.db.FavouriteEntity
import com.example.data.db.TvDatabase
import com.example.data.parser.M3uStreamingParser
import com.example.data.parser.XmlTvStreamingParser
import com.example.data.xtream.XtreamAccountInfo
import com.example.data.xtream.XtreamApiClient
import com.example.data.xtream.XtreamCredentialsStore
import com.example.data.xtream.XtreamProfile
import com.example.data.xtream.XtreamShortEpgItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SyncSummary(
    val channelCount: Int,
    val epgProgramCount: Int,
    val sourceLabel: String
)

sealed interface ContentSyncResult {
    data object NoSource : ContentSyncResult
    data object SkippedUpToDate : ContentSyncResult
    data class Updated(
        val channelCount: Int,
        val epgProgramCount: Int,
        val versionHash: String,
        val sourceLabel: String
    ) : ContentSyncResult
}

/**
 * Coordinates streaming M3U/M3U8 & XMLTV parsers, bundled asset fallback seeding,
 * and Room reactive persistence. Never blocks the main thread.
 */
class IptvRepository(
    private val context: Context,
    private val database: TvDatabase = TvDatabase.getInstance(context)
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val m3uParser = M3uStreamingParser(httpClient)
    private val xmlTvParser = XmlTvStreamingParser(httpClient)
    private val xtreamClient = XtreamApiClient(httpClient)
    private val prefsStore = TvPreferencesStore(context)
    private val xtreamStore = XtreamCredentialsStore(context)

    private val channelDao = database.channelDao()
    private val favouriteDao = database.favouriteDao()
    private val epgDao = database.epgDao()

    private data class CachedShortEpg(
        val fetchedAtMs: Long,
        val items: List<XtreamShortEpgItem>
    )

    private val shortEpgCache = LruCache<Int, CachedShortEpg>(MAX_SHORT_EPG_CACHE_ENTRIES)

    val channelsFlow: Flow<List<ChannelEntity>> = channelDao.observeAllChannels()
    val groupsFlow: Flow<List<ChannelGroupEntity>> = channelDao.observeGroups()
    val favouriteIdsFlow: Flow<Set<String>> = favouriteDao.observeFavouriteIds().map { it.toSet() }
    val upcomingEpgFlow: Flow<List<EpgProgramEntity>> =
        epgDao.observeUpcomingPrograms(minStopMs = System.currentTimeMillis() - 3_600_000L)

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        if (channelDao.countChannels() == 0) {
            seedFromBundledAssets()
        } else if (epgDao.countPrograms() == 0) {
            seedSampleEpgOnly()
        }
    }

    suspend fun seedFromBundledAssets(): SyncSummary = withContext(Dispatchers.IO) {
        val discoveredGroups = LinkedHashSet<String>()
        var channelTotal = 0

        database.withTransaction {
            channelDao.clearChannels()
            channelDao.clearGroups()
        }

        context.assets.open("sample_playlist.m3u8").use { stream ->
            channelTotal = m3uParser.parseFromStream(
                inputStream = stream,
                onBatch = { batch ->
                    val entities = batch.map { entry ->
                        discoveredGroups.add(entry.groupTitle)
                        ChannelEntity(
                            id = entry.id,
                            tvgId = entry.tvgId,
                            name = entry.name,
                            channelNumber = entry.channelNumber,
                            logoUrl = entry.logoUrl,
                            groupTitle = entry.groupTitle,
                            streamUrl = entry.streamUrl,
                            region = entry.region,
                            backdropKey = entry.backdropKey,
                            isHls = entry.isHls,
                            isCircularLogo = entry.tvgId.equals("starplus.in", ignoreCase = true)
                        )
                    }
                    entities.chunked(DB_BATCH_SIZE).forEach { chunk ->
                        database.withTransaction {
                            channelDao.upsertChannels(chunk)
                        }
                    }
                },
                batchSize = DB_BATCH_SIZE
            )
        }

        val groupEntities = discoveredGroups.mapIndexed { idx, name ->
            ChannelGroupEntity(groupTitle = name, sortOrder = idx)
        }
        groupEntities.chunked(DB_BATCH_SIZE).forEach { chunk ->
            database.withTransaction {
                channelDao.upsertGroups(chunk)
            }
        }

        val epgTotal = seedSampleEpgOnly()
        SyncSummary(channelTotal, epgTotal, "Bundled Sample Playlist")
    }

    private suspend fun seedSampleEpgOnly(): Int = withContext(Dispatchers.IO) {
        // Shift sample XMLTV guide dynamically so current time sits mid-show at launch
        val nowMs = System.currentTimeMillis()
        val timeShiftMs = nowMs - XmlTvStreamingParser.SAMPLE_REFERENCE_ANCHOR_MS
        var epgTotal = 0

        epgDao.clearPrograms()
        context.assets.open("sample_epg.xml").use { stream ->
            epgTotal = xmlTvParser.parseFromStream(
                inputStream = stream,
                timeShiftMs = timeShiftMs,
                onBatch = { batch ->
                    val entities = batch.map { p ->
                        EpgProgramEntity(
                            channelId = p.channelId,
                            startEpochMs = p.startEpochMs,
                            stopEpochMs = p.stopEpochMs,
                            title = p.title,
                            description = p.description,
                            category = p.category
                        )
                    }
                    entities.chunked(DB_BATCH_SIZE).forEach { chunk ->
                        database.withTransaction {
                            epgDao.insertPrograms(chunk)
                        }
                    }
                },
                batchSize = DB_BATCH_SIZE
            )
        }
        epgTotal
    }

    suspend fun syncRemotePlaylist(m3uUrl: String, epgUrl: String): SyncSummary =
        withContext(Dispatchers.IO) {
            val cleanM3u = m3uUrl.trim()
            val cleanEpg = epgUrl.trim()
            require(cleanM3u.startsWith("http://", true) || cleanM3u.startsWith("https://", true)) {
                "Enter a valid http:// or https:// M3U playlist URL"
            }

            val discoveredGroups = LinkedHashSet<String>()
            val pendingChannels = ArrayList<ChannelEntity>()

            val channelTotal = m3uParser.parseFromUrl(
                url = cleanM3u,
                onBatch = { batch ->
                    batch.forEach { entry ->
                        discoveredGroups.add(entry.groupTitle)
                        pendingChannels.add(
                            ChannelEntity(
                                id = entry.id,
                                tvgId = entry.tvgId,
                                name = entry.name,
                                channelNumber = entry.channelNumber,
                                logoUrl = entry.logoUrl,
                                groupTitle = entry.groupTitle,
                                streamUrl = entry.streamUrl,
                                region = entry.region,
                                backdropKey = entry.backdropKey,
                                isHls = entry.isHls,
                                isCircularLogo = false
                            )
                        )
                    }
                }
            )

            require(channelTotal > 0) {
                "No valid stream entries found in playlist"
            }

            database.withTransaction {
                channelDao.clearChannels()
                channelDao.clearGroups()
            }
            pendingChannels.chunked(DB_BATCH_SIZE).forEach { chunk ->
                database.withTransaction {
                    channelDao.upsertChannels(chunk)
                }
            }
            val groupEntities = discoveredGroups.mapIndexed { idx, name ->
                ChannelGroupEntity(groupTitle = name, sortOrder = idx)
            }
            groupEntities.chunked(DB_BATCH_SIZE).forEach { chunk ->
                database.withTransaction {
                    channelDao.upsertGroups(chunk)
                }
            }

            var epgTotal = 0
            if (cleanEpg.isNotEmpty()) {
                require(cleanEpg.startsWith("http://", true) || cleanEpg.startsWith("https://", true)) {
                    "EPG URL must start with http:// or https://"
                }
                database.withTransaction {
                    epgDao.clearPrograms()
                }
                epgTotal = xmlTvParser.parseFromUrl(
                    url = cleanEpg,
                    batchSize = DB_BATCH_SIZE,
                    onBatch = { batch ->
                        val entities = batch.map { p ->
                            EpgProgramEntity(
                                channelId = p.channelId,
                                startEpochMs = p.startEpochMs,
                                stopEpochMs = p.stopEpochMs,
                                title = p.title,
                                description = p.description,
                                category = p.category
                            )
                        }
                        entities.chunked(DB_BATCH_SIZE).forEach { chunk ->
                            database.withTransaction {
                                epgDao.insertPrograms(chunk)
                            }
                        }
                    }
                )
            }

            SyncSummary(channelTotal, epgTotal, cleanM3u)
        }

    suspend fun validateXtreamLogin(
        serverUrl: String,
        username: String,
        password: String
    ): XtreamAccountInfo = withContext(Dispatchers.IO) {
        xtreamClient.validateLogin(serverUrl, username, password)
    }

    suspend fun syncXtreamProfile(
        profile: XtreamProfile,
        preferTs: Boolean
    ): SyncSummary = withContext(Dispatchers.IO) {
        val liveCategories = xtreamClient.fetchCategories(profile, "get_live_categories")
        val vodCategories = runCatching {
            xtreamClient.fetchCategories(profile, "get_vod_categories")
        }.getOrDefault(emptyMap())
        val seriesCategories = runCatching {
            xtreamClient.fetchCategories(profile, "get_series_categories")
        }.getOrDefault(emptyMap())

        val discoveredGroups = LinkedHashSet<String>()
        database.withTransaction {
            channelDao.clearChannels()
            channelDao.clearGroups()
            epgDao.clearPrograms()
        }

        // Stream live channels into Room in 200-item batches (keeps ~1GB RAM Fire TV safe)
        val liveTotal = xtreamClient.streamCatalogItems(
            profile = profile,
            action = "get_live_streams",
            streamType = "live",
            batchSize = 200
        ) { batch ->
            val entities = batch.map { item ->
                val group = liveCategories[item.categoryId]?.takeIf { it.isNotBlank() } ?: "Live TV"
                discoveredGroups.add(group)
                val streamUrl = xtreamClient.buildLiveStreamUrl(
                    serverUrl = profile.serverUrl,
                    username = profile.username,
                    password = profile.password,
                    streamId = item.streamId,
                    preferTs = preferTs
                )
                ChannelEntity(
                    id = "xlive_${item.streamId}",
                    tvgId = item.epgChannelId,
                    name = item.name,
                    channelNumber = item.num,
                    logoUrl = item.streamIcon,
                    groupTitle = group,
                    streamUrl = streamUrl,
                    region = profile.label,
                    backdropKey = "img_hero_mountains",
                    isHls = !preferTs,
                    isCircularLogo = false,
                    xtreamStreamId = item.streamId,
                    streamType = "live",
                    containerExtension = if (preferTs) "ts" else "m3u8"
                )
            }
            database.withTransaction {
                channelDao.upsertChannels(entities)
            }
        }

        // Stream VOD/Movies (capped reasonably to avoid bloating small TV storage)
        val vodTotal = runCatching {
            var count = 0
            xtreamClient.streamCatalogItems(
                profile = profile,
                action = "get_vod_streams",
                streamType = "movie",
                batchSize = 200
            ) { batch ->
                if (count >= 400) return@streamCatalogItems
                val entities = batch.take(400 - count).map { item ->
                    val group = "Movies"
                    discoveredGroups.add(group)
                    val streamUrl = xtreamClient.buildMovieStreamUrl(
                        serverUrl = profile.serverUrl,
                        username = profile.username,
                        password = profile.password,
                        streamId = item.streamId,
                        extension = item.containerExtension
                    )
                    val subLabel = vodCategories[item.categoryId].orEmpty()
                    ChannelEntity(
                        id = "xvod_${item.streamId}",
                        tvgId = item.epgChannelId,
                        name = if (subLabel.isNotBlank()) "${item.name}" else item.name,
                        channelNumber = item.num + 1000,
                        logoUrl = item.streamIcon,
                        groupTitle = group,
                        streamUrl = streamUrl,
                        region = profile.label,
                        backdropKey = "img_hero_cinema",
                        isHls = item.containerExtension.equals("m3u8", ignoreCase = true),
                        isCircularLogo = false,
                        xtreamStreamId = item.streamId,
                        streamType = "movie",
                        containerExtension = item.containerExtension
                    )
                }
                count += entities.size
                database.withTransaction {
                    channelDao.upsertChannels(entities)
                }
            }
            count
        }.getOrDefault(0)

        // Stream Series metadata (capped to keep low-RAM TV snappy)
        val seriesTotal = runCatching {
            var count = 0
            xtreamClient.streamCatalogItems(
                profile = profile,
                action = "get_series",
                streamType = "series",
                batchSize = 200
            ) { batch ->
                if (count >= 200) return@streamCatalogItems
                val entities = batch.take(200 - count).map { item ->
                    val group = "Serials"
                    discoveredGroups.add(group)
                    val catName = seriesCategories[item.categoryId].orEmpty()
                    ChannelEntity(
                        id = "xser_${item.streamId}",
                        tvgId = item.epgChannelId,
                        name = item.name,
                        channelNumber = item.num + 2000,
                        logoUrl = item.streamIcon,
                        groupTitle = group,
                        streamUrl = xtreamClient.buildSeriesInfoFallbackUrl(
                            serverUrl = profile.serverUrl,
                            username = profile.username,
                            password = profile.password,
                            seriesId = item.streamId
                        ),
                        region = catName.ifBlank { profile.label },
                        backdropKey = "img_hero_stage",
                        isHls = false,
                        isCircularLogo = false,
                        xtreamStreamId = item.streamId,
                        streamType = "series",
                        containerExtension = item.containerExtension
                    )
                }
                count += entities.size
                database.withTransaction {
                    channelDao.upsertChannels(entities)
                }
            }
            count
        }.getOrDefault(0)

        database.withTransaction {
            channelDao.upsertGroups(
                discoveredGroups.mapIndexed { idx, name ->
                    ChannelGroupEntity(groupTitle = name, sortOrder = idx)
                }
            )
        }

        SyncSummary(liveTotal + vodTotal + seriesTotal, 0, profile.label)
    }

    suspend fun fetchShortEpgAndCache(
        profile: XtreamProfile,
        channel: TvChannel
    ): List<XtreamShortEpgItem> = withContext(Dispatchers.IO) {
        if (channel.xtreamStreamId <= 0 || channel.streamType != "live") {
            return@withContext emptyList()
        }
        val nowMs = System.currentTimeMillis()
        synchronized(shortEpgCache) {
            val cached = shortEpgCache.get(channel.xtreamStreamId)
            if (cached != null && (nowMs - cached.fetchedAtMs) < SHORT_EPG_TTL_MS) {
                return@withContext cached.items
            }
        }
        val items = xtreamClient.fetchShortEpg(profile, channel.xtreamStreamId, limit = 4)
        if (items.isNotEmpty()) {
            synchronized(shortEpgCache) {
                shortEpgCache.put(channel.xtreamStreamId, CachedShortEpg(nowMs, items))
            }
            epgDao.insertPrograms(
                items.map { epg ->
                    EpgProgramEntity(
                        channelId = channel.tvgId,
                        startEpochMs = epg.startEpochMs,
                        stopEpochMs = epg.stopEpochMs,
                        title = epg.title,
                        description = epg.description,
                        category = channel.categoryId
                    )
                }
            )
        }
        items
    }

    /**
     * Checks a lightweight remote version hash (ETag / Last-Modified / Content-Length / category IDs)
     * before rewriting Room tables. Skips full DB writes when nothing changed.
     * Strictly runs on Dispatchers.IO with <=200-item Room transactions.
     */
    suspend fun syncSavedSourceIfChanged(force: Boolean = false): ContentSyncResult =
        withContext(Dispatchers.IO) {
            val vault = xtreamStore.vaultState.first()
            val prefs = prefsStore.preferences.first()
            val active = vault.activeProfile

            when {
                active != null -> {
                    val catalogProbe = runCatching {
                        xtreamClient.probeCatalogFingerprint(active, prefs.preferTsLiveStream)
                    }.getOrDefault("")
                    val epgHead = if (prefs.epgXmlUrl.isNotBlank()) headHeaderSignature(prefs.epgXmlUrl.trim()) else ""
                    val probeHash = if (catalogProbe.isNotBlank() || epgHead.isNotBlank()) {
                        sha256Short("x|$catalogProbe|epg:$epgHead")
                    } else {
                        ""
                    }
                    val existingCount = channelDao.countChannels()
                    if (!force && probeHash.isNotBlank() && probeHash == prefs.contentVersionHash && existingCount > 0) {
                        prefsStore.recordContentSync(probeHash, System.currentTimeMillis(), markBadgeUpdated = false)
                        return@withContext ContentSyncResult.SkippedUpToDate
                    }
                    val summary = syncXtreamProfile(active, prefs.preferTsLiveStream)
                    var epgTotal = summary.epgProgramCount
                    if (prefs.epgXmlUrl.isNotBlank()) {
                        epgTotal = runCatching {
                            database.withTransaction { epgDao.clearPrograms() }
                            xmlTvParser.parseFromUrl(
                                url = prefs.epgXmlUrl.trim(),
                                batchSize = DB_BATCH_SIZE,
                                onBatch = { batch ->
                                    val entities = batch.map { p ->
                                        EpgProgramEntity(
                                            channelId = p.channelId,
                                            startEpochMs = p.startEpochMs,
                                            stopEpochMs = p.stopEpochMs,
                                            title = p.title,
                                            description = p.description,
                                            category = p.category
                                        )
                                    }
                                    entities.chunked(DB_BATCH_SIZE).forEach { chunk ->
                                        database.withTransaction { epgDao.insertPrograms(chunk) }
                                    }
                                }
                            )
                        }.getOrDefault(epgTotal)
                    }
                    val finalHash = probeHash.ifBlank {
                        sha256Short("xtream|${active.id}|${summary.channelCount}|$epgTotal")
                    }
                    prefsStore.recordContentSync(finalHash, System.currentTimeMillis(), markBadgeUpdated = true)
                    ContentSyncResult.Updated(
                        channelCount = summary.channelCount,
                        epgProgramCount = epgTotal,
                        versionHash = finalHash,
                        sourceLabel = active.label
                    )
                }

                prefs.m3uPlaylistUrl.isNotBlank() -> {
                    val probeHash = probeM3uFingerprint(prefs.m3uPlaylistUrl, prefs.epgXmlUrl)
                    val existingCount = channelDao.countChannels()
                    if (!force && probeHash.isNotBlank() && probeHash == prefs.contentVersionHash && existingCount > 0) {
                        prefsStore.recordContentSync(probeHash, System.currentTimeMillis(), markBadgeUpdated = false)
                        return@withContext ContentSyncResult.SkippedUpToDate
                    }
                    val summary = syncRemotePlaylist(prefs.m3uPlaylistUrl, prefs.epgXmlUrl)
                    val finalHash = probeHash.ifBlank {
                        sha256Short("m3u|${prefs.m3uPlaylistUrl}|${summary.channelCount}|${summary.epgProgramCount}")
                    }
                    prefsStore.recordContentSync(finalHash, System.currentTimeMillis(), markBadgeUpdated = true)
                    ContentSyncResult.Updated(
                        channelCount = summary.channelCount,
                        epgProgramCount = summary.epgProgramCount,
                        versionHash = finalHash,
                        sourceLabel = summary.sourceLabel
                    )
                }

                else -> ContentSyncResult.NoSource
            }
        }

    suspend fun computeAndSaveXtreamHash(profile: XtreamProfile, preferTs: Boolean, summary: SyncSummary) =
        withContext(Dispatchers.IO) {
            val hash = runCatching {
                xtreamClient.probeCatalogFingerprint(profile, preferTs)
            }.getOrDefault("").ifBlank {
                sha256Short("xtream|${profile.id}|${summary.channelCount}|${summary.epgProgramCount}")
            }
            prefsStore.recordContentSync(hash, System.currentTimeMillis(), markBadgeUpdated = true)
        }

    suspend fun computeAndSaveM3uHash(m3uUrl: String, epgUrl: String, summary: SyncSummary) =
        withContext(Dispatchers.IO) {
            val hash = probeM3uFingerprint(m3uUrl, epgUrl).ifBlank {
                sha256Short("m3u|$m3uUrl|${summary.channelCount}|${summary.epgProgramCount}")
            }
            prefsStore.recordContentSync(hash, System.currentTimeMillis(), markBadgeUpdated = true)
        }

    private fun probeM3uFingerprint(m3uUrl: String, epgUrl: String): String {
        val m3uHead = headHeaderSignature(m3uUrl.trim())
        val epgHead = if (epgUrl.isNotBlank()) headHeaderSignature(epgUrl.trim()) else ""
        if (m3uHead.isEmpty() && epgHead.isEmpty()) return ""
        return sha256Short("m3u|${m3uUrl.trim()}|$m3uHead|${epgUrl.trim()}|$epgHead")
    }

    private fun headHeaderSignature(url: String): String {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return ""
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "NextGenTV/1.0 (Android TV)")
                .build()
            httpClient.newCall(req).execute().use { res ->
                val etag = res.header("ETag").orEmpty()
                val lastMod = res.header("Last-Modified").orEmpty()
                val len = res.header("Content-Length").orEmpty()
                if (etag.isEmpty() && lastMod.isEmpty() && len.isEmpty()) "" else "$etag;$lastMod;$len"
            }
        }.getOrDefault("")
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private companion object {
        const val DB_BATCH_SIZE = 200
        const val MAX_SHORT_EPG_CACHE_ENTRIES = 64
        const val SHORT_EPG_TTL_MS = 10 * 60 * 1_000L
    }

    fun normalizeXtreamServerUrl(raw: String): String = xtreamClient.normalizeServerUrl(raw)

    suspend fun toggleFavourite(channelId: String) = withContext(Dispatchers.IO) {
        if (favouriteDao.isFavourite(channelId)) {
            favouriteDao.removeFavourite(channelId)
        } else {
            favouriteDao.addFavourite(FavouriteEntity(channelId = channelId))
        }
    }

    /**
     * Maps a Room ChannelEntity + its EPG programme timeline into the UI TvChannel model
     * at [nowMs], computing live progress and next programme title.
     */
    fun toUiModel(
        entity: ChannelEntity,
        programsForChannel: List<EpgProgramEntity>,
        nowMs: Long
    ): TvChannel {
        val current = programsForChannel.firstOrNull { nowMs in it.startEpochMs..it.stopEpochMs }
            ?: programsForChannel.firstOrNull { it.stopEpochMs > nowMs }
        val next = if (current != null) {
            programsForChannel.firstOrNull { it.startEpochMs >= current.stopEpochMs }
        } else {
            null
        }

        val duration = if (current != null) (current.stopEpochMs - current.startEpochMs).coerceAtLeast(1L) else 1L
        val rawProgress = if (current != null) {
            ((nowMs - current.startEpochMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0.5f
        }

        val remoteLogo = entity.logoUrl.takeIf {
            it.startsWith("http://", true) || it.startsWith("https://", true)
        }
        val localLogoRes = resolveDrawable(
            entity.logoUrl.removePrefix("drawable://")
        )

        return TvChannel(
            id = entity.id,
            tvgId = entity.tvgId,
            number = entity.channelNumber,
            name = entity.name,
            categoryId = entity.groupTitle,
            logoRes = localLogoRes,
            logoUrl = remoteLogo,
            backdropRes = resolveBackdrop(entity.backdropKey),
            isCircularLogo = entity.isCircularLogo,
            showTitle = current?.title ?: "Live Broadcast",
            synopsis = current?.description?.takeIf { it.isNotBlank() }
                ?: "Live high-definition television broadcast on ${entity.name}.",
            epgStart = current?.let { formatTime(it.startEpochMs) } ?: "LIVE",
            epgEnd = current?.let { formatTime(it.stopEpochMs) } ?: "NOW",
            epgProgress = rawProgress,
            epgStartMs = current?.startEpochMs ?: nowMs,
            epgStopMs = current?.stopEpochMs ?: (nowMs + 1_800_000L),
            nextShowTitle = next?.title,
            nextShowStart = next?.let { formatTime(it.startEpochMs) },
            streamUrl = entity.streamUrl,
            isHls = entity.isHls,
            region = entity.region,
            qualityTag = when (entity.streamType) {
                "movie" -> "VOD"
                "series" -> "Series"
                else -> if (entity.isHls) "1080p HD" else "MPEG-TS"
            },
            xtreamStreamId = entity.xtreamStreamId,
            streamType = entity.streamType,
            containerExtension = entity.containerExtension
        )
    }

    @DrawableRes
    private fun resolveDrawable(name: String): Int = when (name) {
        "logo_starplus" -> R.drawable.logo_starplus
        "logo_zee_business" -> R.drawable.logo_zee_business
        "logo_cnbc_tv18" -> R.drawable.logo_cnbc_tv18
        "logo_et_now" -> R.drawable.logo_et_now
        "logo_cnbc_awaaz" -> R.drawable.logo_cnbc_awaaz
        "logo_aaj_tak" -> R.drawable.logo_aaj_tak
        "logo_ndtv" -> R.drawable.logo_ndtv
        "logo_colors" -> R.drawable.logo_colors
        "logo_9xm" -> R.drawable.logo_9xm
        "logo_mtv_beats" -> R.drawable.logo_mtv_beats
        "logo_sony_max" -> R.drawable.logo_sony_max
        "logo_star_gold" -> R.drawable.logo_star_gold
        "logo_zee_tv" -> R.drawable.logo_zee_tv
        "logo_anime_one" -> R.drawable.logo_anime_one
        "logo_animax" -> R.drawable.logo_animax
        else -> R.drawable.logo_starplus
    }

    @DrawableRes
    private fun resolveBackdrop(name: String): Int = when (name) {
        "img_hero_cinema" -> R.drawable.img_hero_cinema
        "img_hero_stage" -> R.drawable.img_hero_stage
        else -> R.drawable.img_hero_mountains
    }

    private fun formatTime(epochMs: Long): String {
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(epochMs))
    }
}
