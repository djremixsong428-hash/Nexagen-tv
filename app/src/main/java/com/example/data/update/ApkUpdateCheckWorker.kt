package com.example.data.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.data.TvPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Daily background APK update manifest checker.
 * Strictly reads the small JSON manifest and persists availability in DataStore.
 * Never downloads or installs APKs silently.
 */
class ApkUpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefsStore = TvPreferencesStore(applicationContext)
        val prefs = runCatching { prefsStore.preferences.first() }.getOrNull()
            ?: return@withContext Result.success()

        val manifestUrl = prefs.updateManifestUrl.trim()
        if (manifestUrl.isEmpty()) {
            return@withContext Result.success()
        }

        val nowMs = System.currentTimeMillis()
        if (prefs.lastUpdateCheckMs > 0L && (nowMs - prefs.lastUpdateCheckMs) < MIN_CHECK_INTERVAL_MS) {
            return@withContext Result.success()
        }

        runCatching {
            ApkUpdateManager(applicationContext, prefsStore)
                .checkManifest(manifestUrl, BuildConfig.VERSION_CODE)
        }.fold(
            onSuccess = { Result.success() },
            onFailure = {
                if (runAttemptCount < 1) Result.retry() else Result.success()
            }
        )
    }

    private companion object {
        const val MIN_CHECK_INTERVAL_MS = 20 * 60 * 60 * 1_000L
    }
}
