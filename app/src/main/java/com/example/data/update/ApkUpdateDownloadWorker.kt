package com.example.data.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background APK download + SHA-256 verification worker.
 * Enqueued ONLY after explicit user confirmation from Settings.
 */
class ApkUpdateDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val rawManifest = inputData.getString(KEY_MANIFEST_JSON).orEmpty()
        val manifest = ApkUpdateManifest.fromJsonString(rawManifest)
            ?: return@withContext Result.failure(
                workDataOf(KEY_ERROR to "Invalid update manifest data.")
            )

        runCatching {
            val manager = ApkUpdateManager(applicationContext)
            val file = manager.downloadAndVerifyApk(
                manifest = manifest,
                onProgress = { pct ->
                    setProgress(
                        workDataOf(
                            KEY_STAGE to STAGE_DOWNLOADING,
                            KEY_PROGRESS to pct
                        )
                    )
                },
                onVerifying = {
                    setProgress(
                        workDataOf(
                            KEY_STAGE to STAGE_VERIFYING,
                            KEY_PROGRESS to 100
                        )
                    )
                }
            )
            file.absolutePath
        }.fold(
            onSuccess = { path ->
                Result.success(
                    workDataOf(
                        KEY_APK_PATH to path,
                        KEY_MANIFEST_JSON to rawManifest
                    )
                )
            },
            onFailure = { err ->
                Result.failure(
                    workDataOf(
                        KEY_ERROR to (err.localizedMessage ?: "APK download or SHA-256 verification failed.")
                    )
                )
            }
        )
    }

    companion object {
        const val KEY_MANIFEST_JSON = "manifest_json"
        const val KEY_PROGRESS = "progress_pct"
        const val KEY_STAGE = "stage"
        const val KEY_APK_PATH = "apk_path"
        const val KEY_ERROR = "error_message"
        const val STAGE_DOWNLOADING = "downloading"
        const val STAGE_VERIFYING = "verifying"
    }
}
