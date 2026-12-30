package com.example.feature.settings.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.feature.selfupdate.MigrationBackupManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Battery-friendly periodic WorkManager worker that writes a local JSON snapshot
 * using [MigrationBackupManager] and enforces the user's retention limit.
 */
@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val autoBackupManager: AutoBackupManager,
    private val migrationBackupManager: MigrationBackupManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val config = autoBackupManager.getConfig()
        if (!config.enabled) return Result.success()

        return runCatching {
            val json = migrationBackupManager.buildBackupJsonSuspend()
            autoBackupManager.saveBackupJson(json, config.retentionCount).getOrThrow()
            Result.success()
        }.getOrElse { err ->
            autoBackupManager.saveConfig {
                it.copy(lastError = err.localizedMessage ?: "Scheduled backup failed")
            }
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "a2z_droidhub_auto_backup"

        fun schedule(workManager: WorkManager, config: AutoBackupConfig) {
            if (!config.enabled || config.frequency.intervalHours <= 0L) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresCharging(config.onlyWhileCharging)
                .build()
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
                config.frequency.intervalHours,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
