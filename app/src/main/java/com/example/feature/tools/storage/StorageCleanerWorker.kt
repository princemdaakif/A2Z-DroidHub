package com.example.feature.tools.storage

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.PreferencesRepository
import com.example.data.local.StorageScanSnapshotDao
import com.example.feature.home.formatBytes
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class StorageCleanerWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val engine: StorageCleanerEngine,
    private val preferencesRepository: PreferencesRepository,
    private val snapshotDao: StorageScanSnapshotDao
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = preferencesRepository.getSnapshot()
        val result = runCatching {
            engine.scanAll(
                ageThresholdDays = settings.cleanerAgeThresholdDays,
                quickOnly = true
            )
        }.getOrNull() ?: return Result.retry()

        snapshotDao.upsert(engine.toSnapshotEntity(result))
        WidgetRefreshWorker.updateAllWidgets(applicationContext)

        if (settings.cleanerWeeklyNotifEnabled && result.reclaimableBytes >= 25L * 1024L * 1024L) {
            postCleanSuggestionNotification(applicationContext, result.reclaimableBytes)
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "droidhub_weekly_storage_scan"
        const val CHANNEL_ID = "storage_cleaner_weekly"
        private const val NOTIF_ID = 4102

        fun scheduleWeekly(workManager: WorkManager) {
            val req = PeriodicWorkRequestBuilder<StorageCleanerWorker>(7, TimeUnit.DAYS)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun cancelWeekly(workManager: WorkManager) {
            workManager.cancelUniqueWork(WORK_NAME)
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Storage Cleaner Suggestions",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Weekly storage scan alerts showing how much space you can free"
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun postCleanSuggestionNotification(context: Context, reclaimableBytes: Long) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) return
            ensureChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/junk_cleaner")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val readable = formatBytes(reclaimableBytes)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("You can free up $readable")
                .setContentText("Tap to review cache, old APKs, and aged media before cleaning.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, notification)
        }
    }
}
