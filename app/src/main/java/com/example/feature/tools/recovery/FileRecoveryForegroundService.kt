package com.example.feature.tools.recovery

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class FileRecoveryForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancelRequested?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                val finalTitle = intent.getStringExtra(EXTRA_TITLE)
                val finalBody = intent.getStringExtra(EXTRA_DETAIL)
                val isError = intent.getBooleanExtra(EXTRA_IS_ERROR, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                if (!finalTitle.isNullOrBlank() && !finalBody.isNullOrBlank()) {
                    postCompletionNotification(finalTitle, finalBody, isError)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "File recovery"
                val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: "Working…"
                val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
                val indeterminate = intent?.getBooleanExtra(EXTRA_INDETERMINATE, false) ?: false
                val notification = buildProgressNotification(title, detail, progress, indeterminate)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                        startForeground(NOTIFICATION_ID, notification, type)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (_: Throwable) {
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildProgressNotification(
        title: String,
        detail: String,
        progressPercent: Int,
        indeterminate: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            7701,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, FileRecoveryForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(
            this,
            7702,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
            .addAction(0, "Cancel", cancelPi)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun postCompletionNotification(title: String, body: String, isError: Boolean) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(if (isError) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(COMPLETE_NOTIFICATION_ID, notif)
    }

    companion object {
        const val CHANNEL_ID = "file_recovery_channel"
        private const val NOTIFICATION_ID = 7711
        private const val COMPLETE_NOTIFICATION_ID = 7712
        const val ACTION_UPDATE = "com.deviceinfo.yfrxwb.FILE_RECOVERY_UPDATE"
        const val ACTION_CANCEL = "com.deviceinfo.yfrxwb.FILE_RECOVERY_CANCEL"
        const val ACTION_STOP = "com.deviceinfo.yfrxwb.FILE_RECOVERY_STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DETAIL = "extra_detail"
        const val EXTRA_PROGRESS = "extra_progress"
        const val EXTRA_INDETERMINATE = "extra_indeterminate"
        const val EXTRA_IS_ERROR = "extra_is_error"

        @Volatile
        var onCancelRequested: (() -> Unit)? = null

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "File Recovery",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Progress for read-only USB file scan and recovery"
                    }
                )
            }
        }

        fun updateProgress(
            context: Context,
            title: String,
            detail: String,
            progressFraction: Float,
            indeterminate: Boolean = false
        ) {
            runCatching {
                val intent = Intent(context, FileRecoveryForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_DETAIL, detail)
                    putExtra(EXTRA_PROGRESS, (progressFraction * 100f).toInt().coerceIn(0, 100))
                    putExtra(EXTRA_INDETERMINATE, indeterminate)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun finish(context: Context, title: String? = null, body: String? = null, isError: Boolean = false) {
            runCatching {
                val intent = Intent(context, FileRecoveryForegroundService::class.java).apply {
                    action = ACTION_STOP
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_DETAIL, body)
                    putExtra(EXTRA_IS_ERROR, isError)
                }
                context.startService(intent)
            }
        }
    }
}
