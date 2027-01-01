package com.example.feature.home

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.local.BatteryHistoryDao
import com.example.data.local.BatteryHistoryEntity
import com.example.data.local.ChargeSessionDao
import com.example.data.local.ChargeSessionEntity
import com.example.data.local.PreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Foreground-safe WorkManager worker that samples battery metrics, tracks charging sessions in
 * Room, and fires user-configured charge level (80%/100%) and high-temperature alerts.
 */
@HiltWorker
class BatteryTrackingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val collector: DeviceStatsCollector,
    private val batteryHistoryDao: BatteryHistoryDao,
    private val chargeSessionDao: ChargeSessionDao,
    private val preferencesRepository: PreferencesRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val now = System.currentTimeMillis()
        val battery = collector.readBattery()
        val settings = preferencesRepository.getSnapshot()

        batteryHistoryDao.insert(
            BatteryHistoryEntity(
                timestampMs = now,
                percentage = battery.percentage,
                temperatureC = battery.temperatureC,
                voltageMv = battery.voltageMv,
                currentMa = battery.currentMa,
                isCharging = battery.isCharging
            )
        )
        batteryHistoryDao.pruneOlderThan(now - 7L * 86400_000L)

        // Check user-configured battery & temperature alerts
        if (battery.isCharging && settings.batteryAlertLevelEnabled && battery.percentage >= settings.batteryAlertLevelPct && battery.percentage < 100) {
            postAlert(
                id = NOTIF_LEVEL,
                title = "Battery reached ${battery.percentage}%",
                body = "Your target charge level (${settings.batteryAlertLevelPct}%) has been reached."
            )
        }
        if (battery.isCharging && settings.batteryAlertFullEnabled && battery.percentage >= 100) {
            postAlert(
                id = NOTIF_FULL,
                title = "Battery fully charged (100%)",
                body = "Unplug the charger to reduce long-term battery wear."
            )
        }
        if (settings.batteryHighTempAlertEnabled && battery.temperatureC >= settings.batteryHighTempThresholdC) {
            postAlert(
                id = NOTIF_TEMP,
                title = "High battery temperature",
                body = String.format(
                    Locale.US,
                    "Battery is %.1f°C (threshold %.0f°C). Pause heavy usage or charging.",
                    battery.temperatureC,
                    settings.batteryHighTempThresholdC
                )
            )
        }

        val active = chargeSessionDao.getActiveSession()
        if (battery.isCharging) {
            if (battery.percentage >= 100) {
                preferencesRepository.recordFullCharge(now)
            }
            val absMa = abs(battery.currentMa)
            if (active == null) {
                chargeSessionDao.insert(
                    ChargeSessionEntity(
                        startTimeMs = now,
                        endTimeMs = null,
                        startLevelPct = battery.percentage,
                        endLevelPct = battery.percentage,
                        plugType = battery.plugTypeText,
                        avgCurrentMa = absMa,
                        peakCurrentMa = absMa,
                        minTempC = battery.temperatureC,
                        maxTempC = battery.temperatureC
                    )
                )
            } else {
                val newAvg = if (active.avgCurrentMa > 0 && absMa > 0) (active.avgCurrentMa + absMa) / 2 else maxOf(active.avgCurrentMa, absMa)
                chargeSessionDao.update(
                    active.copy(
                        endLevelPct = maxOf(active.endLevelPct, battery.percentage),
                        avgCurrentMa = newAvg,
                        peakCurrentMa = maxOf(active.peakCurrentMa, absMa),
                        minTempC = if (active.minTempC > 0f) minOf(active.minTempC, battery.temperatureC) else battery.temperatureC,
                        maxTempC = maxOf(active.maxTempC, battery.temperatureC)
                    )
                )
            }
        } else if (active != null) {
            chargeSessionDao.update(
                active.copy(
                    endTimeMs = now,
                    endLevelPct = battery.percentage
                )
            )
        }

        return Result.success()
    }

    private fun postAlert(id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ok = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!ok) return
        }
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Battery Alerts", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        nm.notify(id, notif)
    }

    companion object {
        const val WORK_NAME = "a2z_droidhub_battery_tracker"
        private const val CHANNEL_ID = "a2z_battery_alerts"
        private const val NOTIF_LEVEL = 6101
        private const val NOTIF_FULL = 6102
        private const val NOTIF_TEMP = 6103

        fun schedulePeriodic(workManager: WorkManager) {
            val req = PeriodicWorkRequestBuilder<BatteryTrackingWorker>(15, TimeUnit.MINUTES).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun cancelPeriodic(workManager: WorkManager) {
            workManager.cancelUniqueWork(WORK_NAME)
        }

        fun triggerImmediate(context: Context) {
            runCatching {
                val req = OneTimeWorkRequestBuilder<BatteryTrackingWorker>().build()
                WorkManager.getInstance(context).enqueue(req)
            }
        }
    }
}

class BatterySessionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appCtx = context.applicationContext
        when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> {
                BatteryTrackingWorker.triggerImmediate(appCtx)
                com.example.feature.home.widget.WidgetRefreshWorker.triggerImmediate(appCtx)
                val cg = com.example.feature.tools.system.SystemToolsPrefs(appCtx).getChargeGuardSnapshot()
                if (cg.enabled || cg.liveChargingNotifEnabled || cg.lockScreenHudEnabled) {
                    com.example.feature.tools.battery.ChargeGuardService.onPowerConnected(appCtx)
                }
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                BatteryTrackingWorker.triggerImmediate(appCtx)
                com.example.feature.home.widget.WidgetRefreshWorker.triggerImmediate(appCtx)
                com.example.feature.tools.battery.ChargeGuardService.onPowerDisconnected(appCtx)
            }
        }
    }
}
