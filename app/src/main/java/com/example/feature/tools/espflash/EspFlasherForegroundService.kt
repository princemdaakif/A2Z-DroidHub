package com.example.feature.tools.espflash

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
import com.example.core.compat.AndroidCompatHelpers

/**
 * Keeps ESP32 OTG flashing alive in the background with a progress notification and Cancel action.
 */
class EspFlasherForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancelRequested?.invoke()
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "ESP32 Flasher"
                val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: "Flashing firmware..."
                val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
                val openIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val openPi = PendingIntent.getActivity(
                    this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val cancelPi = PendingIntent.getService(
                    this,
                    1,
                    Intent(this, EspFlasherForegroundService::class.java).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val notif = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_droidhub)
                    .setContentTitle(title)
                    .setContentText(detail)
                    .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openPi)
                    .addAction(0, "Cancel", cancelPi)
                    .build()
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                        startForeground(NOTIFICATION_ID, notif, type)
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                } catch (_: Throwable) {
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notif)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "esp32_flasher_channel"
        private const val NOTIFICATION_ID = 4208
        private const val ACTION_STOP = "com.deviceinfo.yfrxwb.ESP_FLASH_STOP"
        private const val ACTION_CANCEL = "com.deviceinfo.yfrxwb.ESP_FLASH_CANCEL"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_DETAIL = "detail"
        private const val EXTRA_PROGRESS = "progress"

        @Volatile
        var onCancelRequested: (() -> Unit)? = null

        fun updateProgress(context: Context, title: String, detail: String, percent: Int) {
            runCatching {
                val intent = Intent(context, EspFlasherForegroundService::class.java).apply {
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_DETAIL, detail)
                    putExtra(EXTRA_PROGRESS, percent)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, EspFlasherForegroundService::class.java).setAction(ACTION_STOP)
                context.startService(intent)
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "ESP32 Flasher",
                            NotificationManager.IMPORTANCE_LOW
                        )
                    )
                }
            }
        }
    }
}
