package com.example.data.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Schedules low-overhead periodic background WorkManager tasks tailored for Fire TV Stick Lite:
 * - ContentSyncWorker: every 6 hours, initialDelay 15 min (NEVER at launch or during scrolling)
 * - ApkUpdateCheckWorker: every 24 hours, initialDelay 30 min (daily manifest check only)
 * Both enforce CONNECTED + battery-not-low constraints.
 */
object BackgroundUpdateScheduler {

    private const val WORK_CONTENT_SYNC = "nextgentv_periodic_content_sync"
    private const val WORK_APK_CHECK = "nextgentv_daily_apk_update_check"
    private const val WORK_APK_DOWNLOAD = "nextgentv_user_apk_download"

    fun ensurePeriodicWorkersScheduled(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val contentSyncRequest = PeriodicWorkRequestBuilder<ContentSyncWorker>(
            repeatInterval = 6L,
            repeatIntervalTimeUnit = TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setInitialDelay(15L, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10L, TimeUnit.MINUTES)
            .build()

        val apkCheckRequest = PeriodicWorkRequestBuilder<ApkUpdateCheckWorker>(
            repeatInterval = 24L,
            repeatIntervalTimeUnit = TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setInitialDelay(30L, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.MINUTES)
            .build()

        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.enqueueUniquePeriodicWork(
            WORK_CONTENT_SYNC,
            ExistingPeriodicWorkPolicy.KEEP,
            contentSyncRequest
        )
        workManager.enqueueUniquePeriodicWork(
            WORK_APK_CHECK,
            ExistingPeriodicWorkPolicy.KEEP,
            apkCheckRequest
        )
    }

    fun enqueueUserConfirmedApkDownload(context: Context, manifest: ApkUpdateManifest): UUID {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<ApkUpdateDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(ApkUpdateDownloadWorker.KEY_MANIFEST_JSON to manifest.toJsonString())
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_APK_DOWNLOAD,
            ExistingWorkPolicy.REPLACE,
            request
        )
        return request.id
    }
}
