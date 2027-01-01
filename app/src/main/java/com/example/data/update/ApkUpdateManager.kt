package com.example.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.data.TvPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface InstallLaunchResult {
    data object Launched : InstallLaunchResult
    data object NeedsInstallPermission : InstallLaunchResult
    data class Failed(val message: String) : InstallLaunchResult
}

/**
 * Low-overhead Fire TV Stick Lite safe APK updater.
 * - Manifest JSON check is capped at 64 KB with a 3s connect timeout.
 * - Downloads stream straight to cacheDir/updates/ with inline SHA-256 verification.
 * - Never auto-installs silently; launches FileProvider PackageInstaller intent only on user action.
 */
class ApkUpdateManager(
    private val context: Context,
    private val prefsStore: TvPreferencesStore = TvPreferencesStore(context)
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    suspend fun checkManifest(
        manifestUrl: String,
        currentVersionCode: Int
    ): ApkUpdateManifest? = withContext(Dispatchers.IO) {
        val cleanUrl = manifestUrl.trim()
        require(ApkUpdateManifest.isValidHttpUrl(cleanUrl)) {
            "Enter a valid http:// or https:// manifest URL"
        }

        val request = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", "NextGenTV/1.0 (Android TV)")
            .build()

        val rawJson = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Update server returned HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty update manifest")
            val contentLength = body.contentLength()
            if (contentLength > MAX_MANIFEST_BYTES) {
                throw IllegalStateException("Update manifest exceeds 64 KB safety limit")
            }
            val bytes = body.byteStream().use { input ->
                val buffer = ByteArray(4096)
                var total = 0
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_MANIFEST_BYTES) {
                        throw IllegalStateException("Update manifest exceeds 64 KB safety limit")
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            String(bytes, Charsets.UTF_8)
        }

        val manifest = ApkUpdateManifest.fromJsonString(rawJson)
            ?: throw IllegalStateException("Invalid manifest JSON (requires versionCode, apkUrl, sha256)")

        val nowMs = System.currentTimeMillis()
        if (manifest.versionCode > currentVersionCode) {
            prefsStore.recordUpdateCheck(nowMs, manifest.toJsonString())
            manifest
        } else {
            prefsStore.recordUpdateCheck(nowMs, "")
            null
        }
    }

    suspend fun downloadAndVerifyApk(
        manifest: ApkUpdateManifest,
        onProgress: suspend (Int) -> Unit,
        onVerifying: suspend () -> Unit
    ): File = withContext(Dispatchers.IO) {
        require(ApkUpdateManifest.isValidHttpUrl(manifest.apkUrl)) { "Invalid APK download URL" }
        require(ApkUpdateManifest.isValidSha256(manifest.sha256)) { "Invalid SHA-256 checksum in manifest" }

        // Keep flash storage lean on Fire TV Stick Lite by removing older cached APKs first
        updatesDir.listFiles()?.forEach { file ->
            runCatching { file.delete() }
        }

        val partFile = File(updatesDir, "nextgentv_update_${manifest.versionCode}.apk.part")
        val finalFile = File(updatesDir, "nextgentv_update_${manifest.versionCode}.apk")

        val request = Request.Builder()
            .url(manifest.apkUrl)
            .header("User-Agent", "NextGenTV/1.0 (Android TV)")
            .build()

        val digest = MessageDigest.getInstance("SHA-256")
        var lastReportedPct = -1

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("APK download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw IllegalStateException("Empty APK download response")
                val totalBytes = body.contentLength()
                var downloaded = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct >= lastReportedPct + 5 || pct == 100) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            onVerifying()
            val computedHex = digest.digest().joinToString("") { "%02x".format(it) }
            if (!computedHex.equals(manifest.sha256.trim(), ignoreCase = true)) {
                partFile.delete()
                throw SecurityException("SHA-256 mismatch. Downloaded APK was discarded for safety.")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            finalFile
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            throw e
        }
    }

    fun getVerifiedApkIfPresent(versionCode: Int): File? {
        val candidate = File(updatesDir, "nextgentv_update_${versionCode}.apk")
        return candidate.takeIf { it.exists() && it.length() > 0L }
    }

    fun launchInstaller(apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return InstallLaunchResult.Failed("Update file not found. Download again.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                InstallLaunchResult.NeedsInstallPermission
            }.getOrElse {
                InstallLaunchResult.Failed("Allow Install Unknown Apps for NextGenTV in Settings.")
            }
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.Launched
        }.getOrElse { err ->
            InstallLaunchResult.Failed(err.localizedMessage ?: "Unable to launch package installer")
        }
    }

    companion object {
        private const val MAX_MANIFEST_BYTES = 64 * 1024
    }
}
