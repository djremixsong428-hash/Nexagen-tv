package com.example.data.xtream

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

@Immutable
@JsonClass(generateAdapter = true)
data class XtreamProfile(
    val id: String,
    val label: String,
    val serverUrl: String,
    val username: String,
    val password: String,
    val status: String = "Unknown",
    val expiryEpochSec: Long = 0L,
    val maxConnections: String = "1",
    val activeConnections: String = "0"
)

@Immutable
data class XtreamAccountInfo(
    val status: String,
    val isActive: Boolean,
    val isExpired: Boolean,
    val expiryFormatted: String,
    val expiryEpochSec: Long,
    val maxConnections: String,
    val activeConnections: String,
    val serverProtocol: String
)

data class XtreamCategory(
    val categoryId: String,
    val categoryName: String
)

data class XtreamStreamItem(
    val streamId: Int,
    val num: Int,
    val name: String,
    val streamIcon: String,
    val epgChannelId: String,
    val categoryId: String,
    val containerExtension: String,
    val streamType: String // "live", "movie", or "series"
)

@Immutable
data class XtreamShortEpgItem(
    val title: String,
    val description: String,
    val startEpochMs: Long,
    val stopEpochMs: Long
)

sealed class XtreamException(message: String) : Exception(message) {
    class InvalidCredentials(message: String = "Invalid username or password.") : XtreamException(message)
    class ExpiredAccount(message: String = "This Xtream account has expired.") : XtreamException(message)
    class Unauthorized(code: Int) : XtreamException("Server rejected login (HTTP $code). Check credentials.")
    class NetworkTimeout(message: String = "Connection timed out. Check server URL and TV network.") : XtreamException(message)
    class ServerError(message: String) : XtreamException(message)
}
