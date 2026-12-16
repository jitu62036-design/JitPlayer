package com.example.updater

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.AuraPlayApplication
import com.example.data.prefs.UserPreferencesRepository
import com.example.util.CrashDiagnostics
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val app = applicationContext as? AuraPlayApplication
            val prefs = app?.preferences ?: UserPreferencesRepository(applicationContext)
            val settings = prefs.settingsFlow.first()

            val updater = app?.releaseUpdater ?: GitHubReleaseUpdater(applicationContext)
            val fetchResult = updater.fetchLatestReleaseForConfiguredAccount(settings.githubRepo)
            prefs.setLastUpdateCheckMs(System.currentTimeMillis())

            val resolved = fetchResult.getOrNull() ?: return@runCatching Result.success()
            if (resolved.repositorySlug.isNotBlank() && resolved.repositorySlug != settings.githubRepo) {
                prefs.setGithubRepo(resolved.repositorySlug)
            }

            val release = resolved.release ?: return@runCatching Result.success()
            if (!updater.isReleaseNewer(release)) return@runCatching Result.success()

            if (release.tagName != settings.dismissedUpdateTag &&
                release.tagName != settings.lastNotifiedUpdateTag
            ) {
                UpdateNotificationManager.showUpdateAvailableNotification(applicationContext, release)
                prefs.setLastNotifiedUpdateTag(release.tagName)
            }
            Result.success()
        }.getOrElse { err ->
            CrashDiagnostics.recordNonFatal(applicationContext, "UpdateCheckWorker", err)
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "auraplay_periodic_update_check"

        fun scheduleEverySixHours(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
        }
    }
}
