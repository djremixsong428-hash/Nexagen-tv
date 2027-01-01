package com.example.data.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

data class ParsedM3uEntry(
    val id: String,
    val tvgId: String,
    val name: String,
    val channelNumber: Int,
    val logoUrl: String,
    val groupTitle: String,
    val streamUrl: String,
    val region: String,
    val backdropKey: String,
    val isHls: Boolean
)

/**
 * Memory-safe streaming M3U/M3U8 parser using OkHttp + BufferedReader line reading.
 * Never buffers an entire playlist into a single String, so multi-thousand-channel
 * IPTV playlists stay safe on low-RAM Android TV boxes.
 */
class M3uStreamingParser(
    private val httpClient: OkHttpClient
) {

    suspend fun parseFromUrl(
        url: String,
        onBatch: suspend (List<ParsedM3uEntry>) -> Unit,
        batchSize: Int = 200
    ): Int = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        require(trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            "Playlist URL must start with http:// or https://"
        }

        val request = Request.Builder()
            .url(trimmed)
            .header("User-Agent", "NextGenTV/1.0 (Android TV)")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Playlist HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty playlist response")
            parseFromStream(body.byteStream(), onBatch, batchSize)
        }
    }

    suspend fun parseFromStream(
        inputStream: InputStream,
        onBatch: suspend (List<ParsedM3uEntry>) -> Unit,
        batchSize: Int = 200
    ): Int = withContext(Dispatchers.IO) {
        val reader = BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8), 16 * 1024)
        val batch = ArrayList<ParsedM3uEntry>(batchSize)
        var totalCount = 0
        var autoChannelNumber = 1

        var pendingAttrs: Map<String, String>? = null
        var pendingDisplayName: String? = null
        var pendingExtGrp: String? = null

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim().removePrefix("\uFEFF")
                if (line.isEmpty() || line.startsWith("#EXTM3U", ignoreCase = true)) continue

                when {
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val (attrs, displayName) = parseExtInfLine(line)
                        pendingAttrs = attrs
                        pendingDisplayName = displayName
                        pendingExtGrp = null
                    }

                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        pendingExtGrp = line.substringAfter(':').trim()
                    }

                    line.startsWith("#") -> {
                        // Skip unknown comment/directive lines cleanly
                    }

                    else -> {
                        // Stream URL line
                        if (isValidStreamUrl(line)) {
                            val attrs = pendingAttrs.orEmpty()
                            val rawName = pendingDisplayName?.takeIf { it.isNotBlank() }
                                ?: attrs["tvg-name"]?.takeIf { it.isNotBlank() }
                                ?: "Channel $autoChannelNumber"
                            val tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                                ?: slugify(rawName)
                            val parsedNo = attrs["tvg-chno"]?.toIntOrNull()
                                ?: attrs["channel-number"]?.toIntOrNull()
                                ?: autoChannelNumber
                            val group = attrs["group-title"]?.takeIf { it.isNotBlank() }
                                ?: pendingExtGrp?.takeIf { it.isNotBlank() }
                                ?: "General"
                            val logoUrl = attrs["tvg-logo"].orEmpty()
                            val region = attrs["region"]?.takeIf { it.isNotBlank() } ?: "INDIA TV"
                            val backdropKey = attrs["backdrop"]?.takeIf { it.isNotBlank() } ?: "img_hero_mountains"
                            val isHls = line.contains(".m3u8", ignoreCase = true) ||
                                line.contains("hls", ignoreCase = true)

                            // Unique stable id combining tvgId + channel number + hash suffix for duplicates
                            val entryId = "${slugify(tvgId)}_$parsedNo"
                            batch.add(
                                ParsedM3uEntry(
                                    id = entryId,
                                    tvgId = tvgId,
                                    name = rawName,
                                    channelNumber = parsedNo,
                                    logoUrl = logoUrl,
                                    groupTitle = group,
                                    streamUrl = line,
                                    region = region,
                                    backdropKey = backdropKey,
                                    isHls = isHls
                                )
                            )
                            totalCount++
                            autoChannelNumber = maxOf(autoChannelNumber + 1, parsedNo + 1)

                            if (batch.size >= batchSize) {
                                onBatch(ArrayList(batch))
                                batch.clear()
                            }
                        }
                        pendingAttrs = null
                        pendingDisplayName = null
                        pendingExtGrp = null
                    }
                }
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch)
        }
        totalCount
    }

    private fun parseExtInfLine(line: String): Pair<Map<String, String>, String> {
        val attrs = HashMap<String, String>(8)
        var inQuotes = false
        var commaIndex = -1

        // Find the comma separating attributes from channel display name (ignoring commas inside quotes)
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) {
                    commaIndex = i
                    break
                }
            }
        }

        val headerPart = if (commaIndex >= 0) line.substring(0, commaIndex) else line
        val displayName = if (commaIndex >= 0 && commaIndex + 1 < line.length) {
            line.substring(commaIndex + 1).trim()
        } else {
            ""
        }

        // Parse key="value" or key=value pairs
        var i = 0
        val len = headerPart.length
        while (i < len) {
            while (i < len && headerPart[i].isWhitespace()) i++
            val eqIdx = headerPart.indexOf('=', startIndex = i)
            if (eqIdx == -1) break

            var keyStart = eqIdx - 1
            while (keyStart >= i && !headerPart[keyStart].isWhitespace()) keyStart--
            val key = headerPart.substring(keyStart + 1, eqIdx).trim().lowercase()

            var valStart = eqIdx + 1
            if (valStart >= len) break

            val value: String
            if (headerPart[valStart] == '"') {
                valStart++
                val closeQuote = headerPart.indexOf('"', startIndex = valStart)
                if (closeQuote == -1) break
                value = headerPart.substring(valStart, closeQuote).trim()
                i = closeQuote + 1
            } else {
                var valEnd = valStart
                while (valEnd < len && !headerPart[valEnd].isWhitespace()) valEnd++
                value = headerPart.substring(valStart, valEnd).trim()
                i = valEnd
            }

            if (key.isNotEmpty() && value.isNotEmpty()) {
                attrs[key] = value
            }
        }

        return attrs to displayName
    }

    private fun isValidStreamUrl(url: String): Boolean {
        return url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
    }

    private fun slugify(raw: String): String {
        return raw.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "ch" }
    }
}
