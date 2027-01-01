package com.example.data.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.IptvRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic WorkManager job that refreshes Xtream (e.g. http://livebox.pro:80) or M3U/EPG
 * only when network is CONNECTED and battery is not low.
 * Skips full Room rewrites whenever the lightweight version hash is unchanged.
 * Never scheduled to run at app launch or during scrolling.
 */
class ContentSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val repository = IptvRepository(applicationContext)
            repository.syncSavedSourceIfChanged(force = false)
        }.fold(
            onSuccess = { Result.success() },
            onFailure = {
                if (runAttemptCount < 2) Result.retry() else Result.success()
            }
        )
    }
}
