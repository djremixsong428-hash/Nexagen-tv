package com.example.data.parser

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ParsedEpgProgram(
    val channelId: String,
    val startEpochMs: Long,
    val stopEpochMs: Long,
    val title: String,
    val description: String,
    val category: String
)

/**
 * Memory-safe streaming XMLTV parser using Android XmlPullParser on Dispatchers.IO.
 * Emits parsed programme slots in small batches so large EPG guides never spike heap memory.
 */
class XmlTvStreamingParser(
    private val httpClient: OkHttpClient
) {

    suspend fun parseFromUrl(
        url: String,
        onBatch: suspend (List<ParsedEpgProgram>) -> Unit,
        batchSize: Int = 200
    ): Int = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        require(trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            "EPG URL must start with http:// or https://"
        }

        val request = Request.Builder()
            .url(trimmed)
            .header("User-Agent", "NextGenTV/1.0 (Android TV)")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("EPG HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty EPG response")
            parseFromStream(body.byteStream(), timeShiftMs = 0L, onBatch = onBatch, batchSize = batchSize)
        }
    }

    suspend fun parseFromStream(
        inputStream: InputStream,
        timeShiftMs: Long = 0L,
        onBatch: suspend (List<ParsedEpgProgram>) -> Unit,
        batchSize: Int = 200
    ): Int = withContext(Dispatchers.IO) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, null)

        val batch = ArrayList<ParsedEpgProgram>(batchSize)
        var total = 0

        var inProgramme = false
        var currentChannel = ""
        var currentStart = 0L
        var currentStop = 0L
        var currentTitle = ""
        var currentDesc = ""
        var currentCategory = ""
        var activeTag = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.orEmpty()
                    if (name.equals("programme", ignoreCase = true)) {
                        inProgramme = true
                        currentChannel = parser.getAttributeValue(null, "channel").orEmpty().trim()
                        currentStart = parseXmlTvTimestamp(parser.getAttributeValue(null, "start")) + timeShiftMs
                        currentStop = parseXmlTvTimestamp(parser.getAttributeValue(null, "stop")) + timeShiftMs
                        currentTitle = ""
                        currentDesc = ""
                        currentCategory = ""
                    } else if (inProgramme) {
                        activeTag = name.lowercase(Locale.ROOT)
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inProgramme && activeTag.isNotEmpty()) {
                        val txt = parser.text.orEmpty()
                        when (activeTag) {
                            "title" -> if (currentTitle.isEmpty()) currentTitle = txt.trim()
                            "desc" -> if (currentDesc.isEmpty()) currentDesc = txt.trim()
                            "category" -> if (currentCategory.isEmpty()) currentCategory = txt.trim()
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val name = parser.name.orEmpty()
                    if (name.equals("programme", ignoreCase = true) && inProgramme) {
                        if (currentChannel.isNotEmpty() && currentStop > currentStart && currentTitle.isNotEmpty()) {
                            batch.add(
                                ParsedEpgProgram(
                                    channelId = currentChannel,
                                    startEpochMs = currentStart,
                                    stopEpochMs = currentStop,
                                    title = currentTitle,
                                    description = currentDesc,
                                    category = currentCategory
                                )
                            )
                            total++
                            if (batch.size >= batchSize) {
                                onBatch(ArrayList(batch))
                                batch.clear()
                            }
                        }
                        inProgramme = false
                        activeTag = ""
                    } else if (inProgramme) {
                        activeTag = ""
                    }
                }
            }
            eventType = parser.next()
        }

        if (batch.isNotEmpty()) {
            onBatch(batch)
        }
        total
    }

    companion object {
        // Parses standard XMLTV timestamps like "20270101100000 +0000" or "20270101100000"
        fun parseXmlTvTimestamp(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            val normalized = raw.trim().replace(Regex("\\s+"), " ")
            return runCatching {
                if (normalized.contains(" ")) {
                    val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
                    fmt.parse(normalized)?.time ?: 0L
                } else {
                    val digits = normalized.take(14)
                    val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    fmt.parse(digits)?.time ?: 0L
                }
            }.getOrDefault(0L)
        }

        val SAMPLE_REFERENCE_ANCHOR_MS: Long = parseXmlTvTimestamp("20270101102000 +0000")
    }
}
