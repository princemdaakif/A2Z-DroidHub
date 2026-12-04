package com.example.feature.store

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.PreferencesRepository
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class UpdateCheckWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val storeRepository: StoreRepository,
    private val preferencesRepository: PreferencesRepository,
    private val updateNotificationManager: AppUpdateNotificationManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val forceManual = inputData.getBoolean(KEY_FORCE_NOTIFY, false)
        val settings = preferencesRepository.getSnapshot()
        if (!forceManual && !settings.updateNotificationsEnabled) {
            return Result.success()
        }

        runCatching { storeRepository.syncLatestReleases(forceAll = true) }
        preferencesRepository.setLastUpdateCheckMs(System.currentTimeMillis())

        updateNotificationManager.reconcilePendingUpdates(
            forceNotify = forceManual,
            onlyIfAlreadyActive = false
        )

        runCatching { WidgetRefreshWorker.triggerImmediate(applicationContext) }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "a2z_droidhub_store_update_check"
        const val WORK_IMMEDIATE_NAME = "a2z_droidhub_store_update_check_now"
        private const val KEY_FORCE_NOTIFY = "force_notify"

        fun schedule(
            workManager: WorkManager,
            intervalHours: Int,
            wifiOnly: Boolean = true,
            chargingOnly: Boolean = false
        ) {
            if (intervalHours <= 0) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .setRequiresCharging(chargingOnly)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
                intervalHours.toLong().coerceAtLeast(1L),
                TimeUnit.HOURS
            ).setConstraints(constraints).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun triggerImmediate(
            workManager: WorkManager,
            wifiOnly: Boolean = false,
            forceNotify: Boolean = false
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .build()
            val req = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_FORCE_NOTIFY to forceNotify))
                .build()
            workManager.enqueueUniqueWork(
                WORK_IMMEDIATE_NAME,
                if (forceNotify) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                req
            )
        }
    }
}
