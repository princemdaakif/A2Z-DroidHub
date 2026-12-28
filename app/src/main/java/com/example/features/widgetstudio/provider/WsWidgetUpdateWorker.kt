package com.example.features.widgetstudio.provider

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Battery-friendly periodic WorkManager updater for all active Widget Studio home-screen widgets.
 * Respects Android's minimum 15-minute periodic interval and Doze constraints.
 */
class WsWidgetUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            WsWidgetUpdater.refreshAllInstalledWidgets(applicationContext)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "ws_periodic_widget_refresh"

        fun schedule(context: Context, intervalMinutes: Int = 30) {
            val clamped = intervalMinutes.coerceIn(15, 240).toLong()
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(false)
                .build()
            val req = PeriodicWorkRequestBuilder<WsWidgetUpdateWorker>(clamped, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    req
                )
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
            }
        }
    }
}
