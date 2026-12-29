package com.example.feature.tools.device

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.data.local.PreferencesRepository
import com.example.data.local.ThermalLogDao
import com.example.data.local.ThermalLogEntity
import com.example.feature.home.DeviceStatsCollector
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Records battery temperature, PowerManager thermal status (API 29+), and foreground app
 * every 60 seconds in Room, with high-temperature notifications.
 */
@AndroidEntryPoint
class ThermalMonitorService : Service() {

    @Inject lateinit var collector: DeviceStatsCollector
    @Inject lateinit var thermalLogDao: ThermalLogDao
    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var logJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val notif = buildNotification("Logging device temperature every minute")
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        startLogging()
        return START_STICKY
    }

    private fun startLogging() {
        logJob?.cancel()
        logJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val bat = collector.readBattery()
                val (statusCode, statusLabel) = readThermalStatus()
                val fgApp = resolveForegroundAppLabel()

                thermalLogDao.insert(
                    ThermalLogEntity(
                        timestampMs = now,
                        batteryTempC = bat.temperatureC,
                        thermalStatusCode = statusCode,
                        thermalStatusLabel = statusLabel,
                        foregroundApp = fgApp
                    )
                )
                thermalLogDao.pruneOlderThan(now - 7L * 86400_000L)

                val settings = preferencesRepository.getSnapshot()
                if (settings.batteryHighTempAlertEnabled && bat.temperatureC >= settings.batteryHighTempThresholdC) {
                    postHeatWarning(bat.temperatureC, fgApp)
                }

                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(
                    NOTIF_ID,
                    buildNotification(String.format(Locale.US, "%.1f°C · %s · %s", bat.temperatureC, statusLabel, fgApp))
                )
                delay(60_000L)
            }
        }
    }

    private fun readThermalStatus(): Pair<Int, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0 to "Not reported"
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return 0 to "Normal"
        val code = pm.currentThermalStatus
        val label = when (code) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Normal"
        }
        return code to label
    }

    private fun resolveForegroundAppLabel(): String = runCatching {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return "System"
        val end = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - 120_000L, end).orEmpty()
        val recent = stats.maxByOrNull { it.lastTimeUsed }?.packageName ?: return "System"
        val info = packageManager.getApplicationInfo(recent, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault("Unknown app")

    private fun postHeatWarning(tempC: Float, fgApp: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            ALERT_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("High thermal reading: ${String.format(Locale.US, "%.1f°C", tempC)}")
                .setContentText("Foreground app: $fgApp")
                .setAutoCancel(true)
                .build()
        )
    }

    override fun onDestroy() {
        logJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Thermal Logger",
            importance = NotificationManager.IMPORTANCE_LOW
        )
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Thermal Monitor active")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "a2z_thermal_log_channel"
        private const val NOTIF_ID = 7202
        private const val ALERT_ID = 7203
        private const val ACTION_STOP = "com.example.thermal.STOP"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ThermalMonitorService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, ThermalMonitorService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}
