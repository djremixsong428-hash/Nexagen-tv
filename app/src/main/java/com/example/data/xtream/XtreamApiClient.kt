package com.example.data.xtream

import android.util.Base64
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.source
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Memory-safe streaming Xtream Codes API client using OkHttp + Moshi JsonReader.
 * Streams large get_live_streams / get_vod_streams / get_series responses directly into
 * 200-item Room batches so ~1GB RAM Fire TV Stick Lite hardware never OOMs.
 */
class XtreamApiClient(
    private val httpClient: OkHttpClient
) {

    fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        require(trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            "Server URL must start with http:// or https://"
        }
        require(trimmed.toHttpUrlOrNull() != null) {
            "Invalid Server URL format"
        }
        return trimmed
    }

    fun buildLiveStreamUrl(
        serverUrl: String,
        username: String,
        password: String,
        streamId: Int,
        preferTs: Boolean
    ): String {
        val ext = if (preferTs) "ts" else "m3u8"
        return "${normalizeServerUrl(serverUrl)}/live/$username/$password/$streamId.$ext"
    }

    fun buildMovieStreamUrl(
        serverUrl: String,
        username: String,
        password: String,
        streamId: Int,
        extension: String
    ): String {
        val safeExt = extension.trim().trimStart('.').ifEmpty { "mp4" }
        return "${normalizeServerUrl(serverUrl)}/movie/$username/$password/$streamId.$safeExt"
    }

    fun buildSeriesInfoFallbackUrl(
        serverUrl: String,
        username: String,
        password: String,
        seriesId: Int
    ): String {
        return "${normalizeServerUrl(serverUrl)}/player_api.php?username=$username&password=$password&action=get_series_info&series_id=$seriesId"
    }

    suspend fun validateLogin(
        rawServerUrl: String,
        username: String,
        password: String
    ): XtreamAccountInfo = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(rawServerUrl)
        val url = buildApiUrl(base, username, password)
        val request = buildRequest(url)

        executeSafely(request) { reader ->
            var authFlag = -1
            var status = "Unknown"
            var expDateSec = 0L
            var maxConnections = "1"
            var activeConnections = "0"
            var protocol = if (base.startsWith("https")) "https" else "http"

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "user_info" -> {
                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "auth" -> authFlag = reader.nextIntSafe()
                                    "status" -> status = reader.nextStringSafe("Unknown")
                                    "exp_date" -> expDateSec = reader.nextStringSafe("0").toLongOrNull() ?: 0L
                                    "max_connections" -> maxConnections = reader.nextStringSafe("1")
                                    "active_cons" -> activeConnections = reader.nextStringSafe("0")
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        } else {
                            reader.skipValue()
                        }
                    }

                    "server_info" -> {
                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "server_protocol" -> protocol = reader.nextStringSafe(protocol)
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        } else {
                            reader.skipValue()
                        }
                    }

                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (authFlag == 0) {
                throw XtreamException.InvalidCredentials()
            }

            val nowSec = System.currentTimeMillis() / 1000L
            val isExpired = status.equals("Expired", ignoreCase = true) ||
                (expDateSec > 0L && expDateSec < nowSec)
            val isActive = status.equals("Active", ignoreCase = true) && !isExpired

            if (isExpired) {
                throw XtreamException.ExpiredAccount(
                    "Account expired on ${formatExpiryDate(expDateSec)}."
                )
            }

            XtreamAccountInfo(
                status = if (isActive) "Active" else status,
                isActive = isActive,
                isExpired = isExpired,
                expiryFormatted = formatExpiryDate(expDateSec),
                expiryEpochSec = expDateSec,
                maxConnections = maxConnections,
                activeConnections = activeConnections,
                serverProtocol = protocol
            )
        }
    }

    suspend fun fetchCategories(
        profile: XtreamProfile,
        action: String // get_live_categories, get_vod_categories, get_series_categories
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(profile.serverUrl)
        val url = buildApiUrl(base, profile.username, profile.password, action = action)
        val request = buildRequest(url)

        executeSafely(request) { reader ->
            val map = LinkedHashMap<String, String>()
            if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
                reader.skipValue()
                return@executeSafely map
            }
            reader.beginArray()
            while (reader.hasNext()) {
                var id = ""
                var name = ""
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "category_id" -> id = reader.nextStringSafe("")
                        "category_name" -> name = reader.nextStringSafe("")
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    map[id] = name
                }
            }
            reader.endArray()
            map
        }
    }

    /**
     * Lightweight change-detection probe combining HEAD headers (ETag, Last-Modified, Content-Length)
     * with compact category lists hashed via SHA-256. Allows background WorkManager sync to skip
     * streaming/rewriting large channel tables when nothing has changed on the Xtream server.
     */
    suspend fun probeCatalogFingerprint(profile: XtreamProfile, preferTs: Boolean): String =
        withContext(Dispatchers.IO) {
            val base = normalizeServerUrl(profile.serverUrl)
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update("xtream|$base|${profile.username}|$preferTs|".toByteArray(StandardCharsets.UTF_8))

            val liveHead = probeHeaders(buildApiUrl(base, profile.username, profile.password, "get_live_streams"))
            val vodHead = probeHeaders(buildApiUrl(base, profile.username, profile.password, "get_vod_streams"))
            val seriesHead = probeHeaders(buildApiUrl(base, profile.username, profile.password, "get_series"))
            digest.update("L:$liveHead|V:$vodHead|S:$seriesHead|".toByteArray(StandardCharsets.UTF_8))

            val liveCats = runCatching { fetchCategories(profile, "get_live_categories") }.getOrDefault(emptyMap())
            val vodCats = runCatching { fetchCategories(profile, "get_vod_categories") }.getOrDefault(emptyMap())
            val seriesCats = runCatching { fetchCategories(profile, "get_series_categories") }.getOrDefault(emptyMap())
            digest.update("LC:${liveCats.size}:${liveCats.keys.sorted().joinToString(",")}|".toByteArray(StandardCharsets.UTF_8))
            digest.update("VC:${vodCats.size}:${vodCats.keys.sorted().joinToString(",")}|".toByteArray(StandardCharsets.UTF_8))
            digest.update("SC:${seriesCats.size}:${seriesCats.keys.sorted().joinToString(",")}".toByteArray(StandardCharsets.UTF_8))

            digest.digest().joinToString("") { "%02x".format(it) }.take(32)
        }

    private fun probeHeaders(url: String): String {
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
                "$etag;$lastMod;$len"
            }
        }.getOrDefault("")
    }

    suspend fun streamCatalogItems(
        profile: XtreamProfile,
        action: String, // get_live_streams, get_vod_streams, get_series
        streamType: String, // "live", "movie", "series"
        batchSize: Int = 200,
        onBatch: suspend (List<XtreamStreamItem>) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(profile.serverUrl)
        val url = buildApiUrl(base, profile.username, profile.password, action = action)
        val request = buildRequest(url)
        val batch = ArrayList<XtreamStreamItem>(batchSize)
        var total = 0

        executeSafely(request) { reader ->
            if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
                reader.skipValue()
                return@executeSafely 0
            }
            reader.beginArray()
            while (reader.hasNext()) {
                var streamId = 0
                var num = 0
                var name = ""
                var icon = ""
                var epgId = ""
                var categoryId = ""
                var ext = if (streamType == "live") "m3u8" else "mp4"

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "stream_id", "series_id" -> streamId = reader.nextIntSafe()
                        "num" -> num = reader.nextIntSafe()
                        "name" -> name = reader.nextStringSafe("")
                        "stream_icon", "cover" -> icon = reader.nextStringSafe("")
                        "epg_channel_id" -> epgId = reader.nextStringSafe("")
                        "category_id" -> categoryId = reader.nextStringSafe("")
                        "container_extension" -> ext = reader.nextStringSafe(ext)
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()

                if (streamId > 0 && name.isNotBlank()) {
                    batch.add(
                        XtreamStreamItem(
                            streamId = streamId,
                            num = if (num > 0) num else (total + 1),
                            name = name,
                            streamIcon = icon,
                            epgChannelId = epgId.ifBlank { "xtream_$streamId" },
                            categoryId = categoryId,
                            containerExtension = ext,
                            streamType = streamType
                        )
                    )
                    total++
                    if (batch.size >= batchSize) {
                        onBatch(ArrayList(batch))
                        batch.clear()
                    }
                }
            }
            reader.endArray()
            total
        }

        if (batch.isNotEmpty()) {
            onBatch(batch)
        }
        total
    }

    suspend fun fetchShortEpg(
        profile: XtreamProfile,
        streamId: Int,
        limit: Int = 4
    ): List<XtreamShortEpgItem> = withContext(Dispatchers.IO) {
        if (streamId <= 0) return@withContext emptyList()
        val base = normalizeServerUrl(profile.serverUrl)
        val url = buildApiUrl(
            base = base,
            user = profile.username,
            pass = profile.password,
            action = "get_short_epg",
            extras = mapOf("stream_id" to streamId.toString(), "limit" to limit.toString())
        )
        val request = buildRequest(url)

        executeSafely(request) { reader ->
            val items = ArrayList<XtreamShortEpgItem>(limit)
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                return@executeSafely items
            }
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() == "epg_listings" && reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        var rawTitle = ""
                        var rawDesc = ""
                        var startTsSec = 0L
                        var stopTsSec = 0L

                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "title" -> rawTitle = reader.nextStringSafe("")
                                "description" -> rawDesc = reader.nextStringSafe("")
                                "start_timestamp" -> startTsSec = reader.nextStringSafe("0").toLongOrNull() ?: 0L
                                "stop_timestamp" -> stopTsSec = reader.nextStringSafe("0").toLongOrNull() ?: 0L
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()

                        val title = safeDecodeBase64(rawTitle)
                        val desc = safeDecodeBase64(rawDesc)
                        if (title.isNotBlank() && stopTsSec > startTsSec) {
                            items.add(
                                XtreamShortEpgItem(
                                    title = title,
                                    description = desc,
                                    startEpochMs = startTsSec * 1000L,
                                    stopEpochMs = stopTsSec * 1000L
                                )
                            )
                        }
                    }
                    reader.endArray()
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            items
        }
    }

    private fun buildApiUrl(
        base: String,
        user: String,
        pass: String,
        action: String? = null,
        extras: Map<String, String> = emptyMap()
    ): String {
        val builder = "$base/player_api.php".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("username", user)
            ?.addQueryParameter("password", pass)
            ?: throw XtreamException.ServerError("Invalid server URL")

        if (!action.isNullOrBlank()) {
            builder.addQueryParameter("action", action)
        }
        extras.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    private fun buildRequest(url: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", "NextGenTV/1.0 (Android TV)")
        .build()

    private suspend fun <T> executeSafely(
        request: Request,
        parser: suspend (JsonReader) -> T
    ): T {
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    throw XtreamException.Unauthorized(response.code)
                }
                if (!response.isSuccessful) {
                    throw XtreamException.ServerError("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: throw XtreamException.ServerError("Empty response from server")
                val reader = JsonReader.of(body.source())
                reader.isLenient = true
                parser(reader)
            }
        } catch (e: XtreamException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw XtreamException.NetworkTimeout()
        } catch (e: InterruptedIOException) {
            throw XtreamException.NetworkTimeout()
        } catch (e: UnknownHostException) {
            throw XtreamException.NetworkTimeout("Server host not found. Check URL and TV network.")
        } catch (e: Exception) {
            throw XtreamException.ServerError(e.localizedMessage ?: "Failed to read Xtream response")
        }
    }

    private fun safeDecodeBase64(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            val bytes = Base64.decode(raw.trim(), Base64.DEFAULT)
            val decoded = String(bytes, StandardCharsets.UTF_8).trim()
            if (decoded.any { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' }) {
                raw.trim()
            } else {
                decoded
            }
        }.getOrDefault(raw.trim())
    }

    private fun formatExpiryDate(epochSec: Long): String {
        if (epochSec <= 0L) return "Unlimited"
        return SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(epochSec * 1000L))
    }

    private fun JsonReader.nextStringSafe(fallback: String): String {
        return when (peek()) {
            JsonReader.Token.STRING -> nextString()
            JsonReader.Token.NUMBER -> nextString()
            JsonReader.Token.BOOLEAN -> nextBoolean().toString()
            JsonReader.Token.NULL -> {
                nextNull<Unit>()
                fallback
            }
            else -> {
                skipValue()
                fallback
            }
        }
    }

    private fun JsonReader.nextIntSafe(): Int {
        return when (peek()) {
            JsonReader.Token.NUMBER -> runCatching { nextInt() }.getOrDefault(0)
            JsonReader.Token.STRING -> nextString().toIntOrNull() ?: 0
            JsonReader.Token.NULL -> {
                nextNull<Unit>()
                0
            }
            else -> {
                skipValue()
                0
            }
        }
    }
}
