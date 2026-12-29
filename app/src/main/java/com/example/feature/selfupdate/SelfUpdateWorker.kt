package com.example.feature.selfupdate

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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.PreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class SelfUpdateWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val selfUpdateManager: SelfUpdateManager,
    private val preferencesRepository: PreferencesRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        if (prefs?.offlineModeEnabled == true) {
            return Result.success()
        }

        val outcome = try {
            selfUpdateManager.runBackgroundUpdateCycle(isAppStart = false)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            BackgroundUpdateOutcome.Skipped
        }

        if (prefs?.updateNotificationsEnabled == false) {
            return Result.success()
        }

        when (outcome) {
            is BackgroundUpdateOutcome.NotifyOnlyAvailable -> {
                postAvailableNotification(applicationContext, outcome.candidate)
            }
            is BackgroundUpdateOutcome.ReadyToInstall -> {
                postUpdateReadyNotification(applicationContext, outcome.candidate)
            }
            is BackgroundUpdateOutcome.AutoInstallStarted,
            BackgroundUpdateOutcome.UpToDate,
            BackgroundUpdateOutcome.Skipped,
            is BackgroundUpdateOutcome.Failed -> Unit
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "a2z_self_update_twice_daily"
        private const val LEGACY_UNIQUE_WORK_NAME = "a2z_self_update_daily"
        const val CHANNEL_ID = "a2z_self_update"
        private const val NOTIFICATION_ID = 8920
        private const val UPDATED_NOTIFICATION_ID = 8921

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "A2Z DroidHub App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Automatic update checks, ready-to-install alerts, and post-update summaries"
            }
            nm.createNotificationChannel(channel)
        }

        /**
         * Schedules periodic background update checks (3h, 6h, or 12h) matching user toggle, mode, and constraints.
         * Cancels scheduled checks completely when auto-check is off or mode is OFF.
         */
        fun syncSchedule(workManager: WorkManager, prefs: SelfUpdatePrefsSnapshot) {
            runCatching { workManager.cancelUniqueWork(LEGACY_UNIQUE_WORK_NAME) }
            if (!prefs.autoCheckEnabled || prefs.mode == SelfUpdateMode.OFF) {
                workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val intervalHours = if (prefs.checkIntervalHours in setOf(3, 6, 12)) prefs.checkIntervalHours.toLong() else 6L
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(prefs.chargingOnly)
                .build()
            val req = PeriodicWorkRequestBuilder<SelfUpdateWorker>(intervalHours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun postUpdateReadyNotification(context: Context, candidate: SelfUpdateCandidate) {
            if (!canPostNotifications(context)) return
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_START_ROUTE, "self_update_prompt")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("Update ready: tap to install")
                .setContentText("A2Z DroidHub ${candidate.versionName} (${candidate.flavorLabel}) is downloaded and verified.")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        }

        fun postAvailableNotification(context: Context, candidate: SelfUpdateCandidate) {
            if (!canPostNotifications(context)) return
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_START_ROUTE, "self_update_prompt")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("A2Z DroidHub ${candidate.versionName} available")
                .setContentText("Tap to review release notes and install (${candidate.flavorLabel}).")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        }

        fun postUpdatedNotification(context: Context, versionName: String, releaseNotes: String) {
            if (!canPostNotifications(context)) return
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            // Dismiss any prior "Update ready" notification
            nm.cancel(NOTIFICATION_ID)

            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_START_ROUTE, "whats_new_v2")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                UPDATED_NOTIFICATION_ID,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val summary = releaseNotes
                .lineSequence()
                .map { it.trim().trimStart('#', '-', '*', '•').trim() }
                .filter { it.isNotBlank() }
                .take(3)
                .joinToString(" · ")
                .ifBlank { "Tap to see what's new in A2Z DroidHub." }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("Updated to v$versionName")
                .setContentText(summary)
                .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            nm.notify(UPDATED_NOTIFICATION_ID, notification)
        }

        private fun canPostNotifications(context: Context): Boolean {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
