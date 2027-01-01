package com.example.data.update

import androidx.compose.runtime.Immutable
import org.json.JSONObject

/**
 * Lightweight APK update manifest fetched from a user-configured JSON endpoint:
 * {
 *   "versionCode": 2,
 *   "versionName": "1.1",
 *   "apkUrl": "https://example.com/nextgentv-1.1.apk",
 *   "sha256": "64-hex-chars",
 *   "mandatory": false,
 *   "releaseNotes": "Performance improvements"
 * }
 */
@Immutable
data class ApkUpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val mandatory: Boolean,
    val releaseNotes: String = ""
) {
    fun toJsonString(): String = JSONObject().apply {
        put("versionCode", versionCode)
        put("versionName", versionName)
        put("apkUrl", apkUrl)
        put("sha256", sha256)
        put("mandatory", mandatory)
        put("releaseNotes", releaseNotes)
    }.toString()

    companion object {
        fun fromJsonString(raw: String): ApkUpdateManifest? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val versionCode = obj.optInt("versionCode", 0)
                val apkUrl = obj.optString("apkUrl", "").trim()
                val sha256 = obj.optString("sha256", "").trim().lowercase()
                if (versionCode <= 0 || !isValidHttpUrl(apkUrl) || !isValidSha256(sha256)) {
                    return null
                }
                val versionName = obj.optString("versionName", versionCode.toString()).trim()
                    .ifBlank { versionCode.toString() }
                ApkUpdateManifest(
                    versionCode = versionCode,
                    versionName = versionName,
                    apkUrl = apkUrl,
                    sha256 = sha256,
                    mandatory = obj.optBoolean("mandatory", false),
                    releaseNotes = obj.optString("releaseNotes", "").trim()
                )
            }.getOrNull()
        }

        fun isValidHttpUrl(url: String): Boolean {
            val trimmed = url.trim()
            return trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true)
        }

        fun isValidSha256(hex: String): Boolean {
            return hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        }
    }
}

sealed interface ApkUpdateState {
    data object Idle : ApkUpdateState
    data object Checking : ApkUpdateState
    data class UpToDate(val checkedAtMs: Long) : ApkUpdateState
    data class UpdateAvailable(val manifest: ApkUpdateManifest) : ApkUpdateState
    data class Downloading(val manifest: ApkUpdateManifest, val progressPercent: Int) : ApkUpdateState
    data class Verifying(val manifest: ApkUpdateManifest) : ApkUpdateState
    data class ReadyToInstall(val manifest: ApkUpdateManifest, val apkFilePath: String) : ApkUpdateState
    data class Error(val message: String) : ApkUpdateState
}
