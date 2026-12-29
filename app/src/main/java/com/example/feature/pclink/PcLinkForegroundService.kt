package com.example.feature.pclink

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
import com.example.core.compat.AndroidCompatHelpers
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PcLinkForegroundService : Service() {
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
    private var watchdogJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            watchdogJob?.cancel()
            PcLinkController.stopFromService(applicationContext)
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val summary = intent?.getStringExtra(EXTRA_SUMMARY).orEmpty()
        val startResult = startForegroundCompat(summary.ifBlank { "Starting PC Link file server..." })
        if (startResult.isFailure) {
            PcLinkController.reportError(
                "Foreground service failed to start: ${startResult.exceptionOrNull()?.message ?: "permission denied"}"
            )
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_START) {
            val prefs = PcLinkPrefs.read(applicationContext)
            val enableFtp = intent.getBooleanExtra(EXTRA_ENABLE_FTP, prefs.ftpEnabled)
            val enablePin = intent.getBooleanExtra(EXTRA_ENABLE_PIN, prefs.pinLockEnabled)
            val readOnly = intent.getBooleanExtra(EXTRA_READ_ONLY, prefs.readOnlyEnabled)
            serviceScope.launch {
                val res = PcLinkController.startServerInternal(
                    context = applicationContext,
                    enableFtp = enableFtp,
                    enablePin = enablePin,
                    readOnly = readOnly
                )
                res.onSuccess { active ->
                    updateNotification(formatStatusLine(active))
                    startIdleWatchdog()
                }.onFailure {
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        } else if (intent?.action == ACTION_REFRESH_NOTIF) {
            updateNotification(formatStatusLine(PcLinkController.state.value))
        }
        return START_NOT_STICKY
    }

    private fun startIdleWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive) {
                delay(15_000L)
                val st = PcLinkController.state.value
                if (!st.isRunning) break
                val expired = PcLinkController.tickIdleTimerAndCheckExpired()
                if (expired) {
                    PcLinkController.stopDueToIdle(applicationContext)
                    stopForegroundCompat()
                    stopSelf()
                    break
                } else {
                    updateNotification(formatStatusLine(PcLinkController.state.value))
                }
            }
        }
    }

    private fun formatStatusLine(st: PcLinkState): String {
        val parts = mutableListOf<String>()
        if (st.httpUrl.isNotBlank()) parts += st.httpUrl
        if (st.ftpEnabled && st.ftpUrl.isNotBlank()) parts += "FTP :${st.ftpPort}"
        if (st.readOnlyEnabled) parts += "Read-Only"
        if (st.idleTimeoutMinutes > 0 && st.idleRemainingSeconds > 0) {
            parts += "Auto-stop ${PcLinkLogic.formatDurationShort(st.idleRemainingSeconds)}"
        }
        return parts.joinToString(" · ").ifBlank { "Browse phone storage from any PC browser" }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        watchdogJob?.cancel()
        PcLinkController.stopFromService(applicationContext)
        stopSelf()
    }

    override fun onDestroy() {
        watchdogJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(summary: String): Notification {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "PC Link Server",
            importance = NotificationManager.IMPORTANCE_LOW,
            description = "Active local Wi-Fi file server and quick stop action"
        )
        val openPi = PendingIntent.getActivity(
            this,
            310,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "tool/pc_link"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this,
            311,
            Intent(this, PcLinkForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("PC Link File Server active")
            .setContentText(summary.ifBlank { "Browse phone storage from any PC browser" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_stat_droidhub, "Stop Server", stopPi)
            .build()
    }

    private fun updateNotification(summary: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(summary))
        }
    }

    private fun startForegroundCompat(summary: String): Result<Unit> {
        val notif = buildNotification(summary)
        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    try {
                        startForeground(
                            NOTIF_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        )
                    } catch (_: SecurityException) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    }
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                }
                else -> startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun stopForegroundCompat() {
        AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
    }

    companion object {
        private const val CHANNEL_ID = "a2z_pclink_channel"
        private const val NOTIF_ID = 7110
        private const val ACTION_START = "com.example.pclink.START"
        private const val ACTION_STOP = "com.example.pclink.STOP"
        private const val ACTION_REFRESH_NOTIF = "com.example.pclink.REFRESH_NOTIF"
        private const val EXTRA_SUMMARY = "summary"
        private const val EXTRA_ENABLE_FTP = "enable_ftp"
        private const val EXTRA_ENABLE_PIN = "enable_pin"
        private const val EXTRA_READ_ONLY = "read_only"

        fun startWithServer(
            context: Context,
            enableFtp: Boolean,
            enablePin: Boolean = true,
            readOnly: Boolean = false
        ): Result<Unit> = runCatching {
            val i = Intent(context, PcLinkForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ENABLE_FTP, enableFtp)
                putExtra(EXTRA_ENABLE_PIN, enablePin)
                putExtra(EXTRA_READ_ONLY, readOnly)
                putExtra(EXTRA_SUMMARY, "Starting PC Link on port 8080–8099...")
            }
            ContextCompat.startForegroundService(context, i)
        }

        fun refreshNotification(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, PcLinkForegroundService::class.java).setAction(ACTION_REFRESH_NOTIF)
                )
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(thisContext(context), PcLinkForegroundService::class.java).setAction(ACTION_STOP)
                )
            }
        }

        private fun thisContext(context: Context): Context = context.applicationContext
    }
}
