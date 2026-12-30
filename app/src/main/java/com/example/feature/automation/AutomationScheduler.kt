package com.example.feature.automation

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.data.local.AutomationDao
import com.example.data.local.PreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutomationEntryPoint {
    fun automationEngine(): AutomationEngine
    fun automationScheduler(): AutomationScheduler
    fun automationDao(): AutomationDao
    fun edgePanelPreferences(): com.example.feature.tools.edgepanel.EdgePanelPreferences
}

/**
 * Schedules exact alarms (AlarmManager.setExactAndAllowWhileIdle with WorkManager fallback),
 * periodic calendar/storage checks, and starts AutomationMonitorService ONLY when an enabled
 * rule requires live battery temperature or foreground app monitoring.
 */
@Singleton
class AutomationScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val automationDao: AutomationDao,
    private val preferencesRepository: PreferencesRepository
) {
    suspend fun syncAllSchedules() {
        val settings = runCatching { preferencesRepository.settingsFlow.first() }.getOrNull()
        val masterOn = settings?.automationMasterEnabled != false
        val enabledRules: List<AutomationRule> = if (masterOn) {
            automationDao.getAll().filter { it.enabled }.map { AutomationSerializer.fromEntity(it) }
        } else {
            emptyList()
        }

        // 1. Schedule exact alarms for all time_of_day and days_of_week triggers
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        enabledRules.forEach { rule ->
            rule.triggers.forEachIndexed { idx, trig ->
                when (trig.typeId) {
                    "time_of_day" -> {
                        val times = (trig.params["times"] ?: "22:00").split(",").map { it.trim() }.filter { it.isNotBlank() }
                        val days = parseDaySet(trig.params["days"] ?: "1,2,3,4,5,6,7")
                        times.forEachIndexed { tIdx, hhmm ->
                            scheduleNextAlarm(alarmManager, rule.id, idx * 10 + tIdx, hhmm, days)
                        }
                    }
                    "days_of_week" -> {
                        val hhmm = trig.params["time"] ?: "10:00"
                        val days = parseDaySet(trig.params["days"] ?: "1")
                        scheduleNextAlarm(alarmManager, rule.id, idx * 10, hhmm, days)
                    }
                }
            }
        }

        // 2. Schedule periodic worker for storage_low & calendar_event triggers if any enabled
        val needsPeriodic = enabledRules.any { r ->
            r.triggers.any { it.typeId == "storage_low" || it.typeId == "calendar_event" }
        }
        val wm = WorkManager.getInstance(context)
        if (needsPeriodic) {
            val req = PeriodicWorkRequestBuilder<AutomationPeriodicWorker>(15, TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        }

        // 3. Start lightweight foreground monitor ONLY if an enabled rule needs live temp or app_event
        val needsLiveMonitor = enabledRules.any { r ->
            r.triggers.any { AutomationRegistry.triggerById(it.typeId)?.requiresLiveMonitorService == true }
        }
        if (needsLiveMonitor) {
            AutomationMonitorService.start(context)
        } else {
            AutomationMonitorService.stop(context)
        }
        (context.applicationContext as? com.example.DroidHubApplication)
            ?.syncAutomationDynamicReceiver(enabledRules.isNotEmpty())
    }

    private fun scheduleNextAlarm(
        alarmManager: AlarmManager,
        ruleId: String,
        slot: Int,
        hhmm: String,
        allowedDays: Set<Int>
    ) {
        val triggerAtMs = computeNextTriggerMillis(hhmm, allowedDays) ?: return
        val reqCode = ((ruleId.hashCode() and 0x7FFF) * 100) + slot
        val intent = Intent(context, AutomationAlarmReceiver::class.java).apply {
            action = ACTION_FIRE_RULE
            putExtra(EXTRA_RULE_ID, ruleId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        }
    }

    private fun computeNextTriggerMillis(hhmm: String, allowedDays: Set<Int>): Long? {
        val parts = hhmm.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val now = Calendar.getInstance()
        val candidate = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.timeInMillis <= now.timeInMillis + 1000L) {
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        val days = allowedDays.ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
        for (i in 0..7) {
            if (candidate.get(Calendar.DAY_OF_WEEK) in days) {
                return candidate.timeInMillis
            }
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        return candidate.timeInMillis
    }

    private fun parseDaySet(csv: String): Set<Int> =
        csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()

    companion object {
        const val ACTION_FIRE_RULE = "com.example.automation.FIRE_RULE"
        const val EXTRA_RULE_ID = "rule_id"
        private const val PERIODIC_WORK_NAME = "a2z_automation_periodic"
    }
}

/**
 * Fires scheduled time_of_day / days_of_week alarms and immediately reschedules the next occurrence.
 */
class AutomationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ruleId = intent.getStringExtra(AutomationScheduler.EXTRA_RULE_ID).orEmpty()
        if (ruleId.isBlank()) return
        val pending = goAsync()
        val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
        CoroutineScope(Dispatchers.IO + ceHandler).launch {
            try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, AutomationEntryPoint::class.java)
                val entity = ep.automationDao().getById(ruleId)
                if (entity != null && entity.enabled) {
                    ep.automationEngine().executeRule(AutomationSerializer.fromEntity(entity))
                }
                ep.automationScheduler().syncAllSchedules()
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Manifest receiver for BOOT_COMPLETED, MY_PACKAGE_REPLACED, power connected/disconnected,
 * battery low, and airplane mode changes.
 */
class AutomationBootAndSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
        CoroutineScope(Dispatchers.IO + ceHandler).launch {
            try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, AutomationEntryPoint::class.java)
                val sysPrefs = com.example.feature.tools.system.SystemToolsPrefs(context.applicationContext)
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED -> {
                        ep.automationScheduler().syncAllSchedules()
                        com.example.feature.shizuku.FreezeScheduler.syncAll(context.applicationContext)
                        ep.automationEngine().dispatchTriggerEvent("device_boot") { true }
                        if (sysPrefs.getChargeGuardSnapshot().enabled) {
                            com.example.feature.tools.battery.ChargeGuardService.start(context.applicationContext)
                        }
                        com.example.feature.tools.system.WindDownScheduler.syncSchedule(
                            context.applicationContext,
                            sysPrefs.getToolsSnapshot()
                        )
                        val epCfg = ep.edgePanelPreferences().getSnapshot()
                        if (epCfg.startOnBoot && epCfg.enabled && !epCfg.paused &&
                            android.provider.Settings.canDrawOverlays(context.applicationContext)
                        ) {
                            com.example.feature.tools.system.EdgePanelService.start(context.applicationContext)
                        }
                    }
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        ep.automationScheduler().syncAllSchedules()
                        com.example.feature.shizuku.FreezeScheduler.syncAll(context.applicationContext)
                        if (sysPrefs.getChargeGuardSnapshot().enabled) {
                            com.example.feature.tools.battery.ChargeGuardService.start(context.applicationContext)
                        }
                        val epCfg = ep.edgePanelPreferences().getSnapshot()
                        if (epCfg.startOnBoot && epCfg.enabled && !epCfg.paused &&
                            android.provider.Settings.canDrawOverlays(context.applicationContext)
                        ) {
                            com.example.feature.tools.system.EdgePanelService.start(context.applicationContext)
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        ep.automationEngine().dispatchTriggerEvent("charging_state") { (it.params["state"] ?: "STARTED") == "STARTED" }
                        val cg = sysPrefs.getChargeGuardSnapshot()
                        if (cg.enabled || cg.liveChargingNotifEnabled || cg.lockScreenHudEnabled) {
                            com.example.feature.tools.battery.ChargeGuardService.onPowerConnected(context.applicationContext)
                        }
                        val t = sysPrefs.getToolsSnapshot()
                        if (t.chargingAnimEnabled) {
                            com.example.feature.tools.system.ChargingAnimationOverlay.showBriefly(
                                context.applicationContext,
                                t.chargingAnimStyle,
                                t.chargingAnimDurationSec
                            )
                        }
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        ep.automationEngine().dispatchTriggerEvent("charging_state") { it.params["state"] == "STOPPED" }
                    }
                    Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                        val isOn = intent.getBooleanExtra("state", false)
                        ep.automationEngine().dispatchTriggerEvent("airplane_mode") {
                            val wantOn = (it.params["state"] ?: "ON") == "ON"
                            wantOn == isOn
                        }
                    }
                    Intent.ACTION_BATTERY_LOW -> {
                        val pct = ep.automationEngine().currentBatteryPct()
                        ep.automationEngine().dispatchTriggerEvent("battery_level") {
                            val thr = it.params["level"]?.toIntOrNull() ?: 20
                            (it.params["op"] ?: "BELOW") == "BELOW" && pct <= thr
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Dynamically registered receiver in DroidHubApplication for battery level/full,
 * headphones, Bluetooth ACL, and screen on/off/unlocked events.
 */
class AutomationDynamicEventReceiver(
    private val engine: AutomationEngine
) : BroadcastReceiver() {
    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ceHandler)
    private var lastBatteryPct = -1
    private var lastFullNotifiedLevel = -1

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val pct = if (level >= 0) (level * 100) / scale else return
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

                if (pct != lastBatteryPct) {
                    val prev = lastBatteryPct
                    lastBatteryPct = pct
                    if (prev != -1) {
                        scope.launch {
                            engine.dispatchTriggerEvent("battery_level") { trig ->
                                val thr = trig.params["level"]?.toIntOrNull() ?: 20
                                val op = trig.params["op"] ?: "BELOW"
                                if (op == "ABOVE") prev <= thr && pct > thr else prev >= thr && pct < thr
                            }
                        }
                    }
                }
                if (charging && pct != lastFullNotifiedLevel) {
                    scope.launch {
                        engine.dispatchTriggerEvent("battery_full") { trig ->
                            val target = trig.params["level"]?.toIntOrNull() ?: 100
                            val hit = pct >= target
                            if (hit) lastFullNotifiedLevel = pct
                            hit
                        }
                    }
                } else if (!charging) {
                    lastFullNotifiedLevel = -1
                }
            }

            Intent.ACTION_HEADSET_PLUG -> {
                val state = intent.getIntExtra("state", -1)
                if (state == 0 || state == 1) {
                    val plugged = state == 1
                    scope.launch {
                        engine.dispatchTriggerEvent("headphones_state") {
                            val wantPlugged = (it.params["state"] ?: "PLUGGED") == "PLUGGED"
                            wantPlugged == plugged
                        }
                    }
                }
            }

            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                scope.launch {
                    engine.dispatchTriggerEvent("bluetooth_state") { (it.params["state"] ?: "CONNECTED") == "CONNECTED" }
                    engine.dispatchTriggerEvent("headphones_state") { (it.params["state"] ?: "PLUGGED") == "PLUGGED" }
                }
            }

            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                scope.launch {
                    engine.dispatchTriggerEvent("bluetooth_state") { it.params["state"] == "DISCONNECTED" }
                }
            }

            Intent.ACTION_SCREEN_ON -> {
                com.example.feature.shizuku.FreezeScreenOffWorker.onScreenOn(context.applicationContext)
                scope.launch {
                    engine.dispatchTriggerEvent("screen_state") { it.params["state"] == "ON" }
                }
            }

            Intent.ACTION_SCREEN_OFF -> {
                com.example.feature.shizuku.FreezeScreenOffWorker.onScreenOff(context.applicationContext)
                scope.launch {
                    engine.dispatchTriggerEvent("screen_state") { it.params["state"] == "OFF" }
                }
            }

            Intent.ACTION_USER_PRESENT -> scope.launch {
                engine.dispatchTriggerEvent("screen_state") { (it.params["state"] ?: "UNLOCKED") == "UNLOCKED" }
            }

            WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                @Suppress("DEPRECATION")
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val rawSsid = runCatching { wm?.connectionInfo?.ssid?.trim('"').orEmpty() }.getOrDefault("")
                if (rawSsid.isNotBlank() && rawSsid != "<unknown ssid>") {
                    scope.launch {
                        engine.dispatchTriggerEvent("wifi_state") { trig ->
                            val wantConn = (trig.params["state"] ?: "CONNECTED") == "CONNECTED"
                            val targetSsid = trig.params["ssid"].orEmpty().trim()
                            wantConn && (targetSsid.isBlank() || targetSsid.equals(rawSsid, ignoreCase = true))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Periodic worker checking storage_low and calendar_event starts/ends every 15 minutes.
 */
@HiltWorker
class AutomationPeriodicWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val engine: AutomationEngine
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // 1. Storage low trigger check
        val freePct = engine.currentFreeStoragePct()
        engine.dispatchTriggerEvent("storage_low") { trig ->
            val threshold = trig.params["freePct"]?.toIntOrNull() ?: 10
            freePct < threshold
        }

        // 2. Calendar event check (when permission granted)
        if (engine.isPermissionGranted("CALENDAR")) {
            val activeEventNow = hasOngoingCalendarEvent()
            val prefs = applicationContext.getSharedPreferences("a2z_auto_state", Context.MODE_PRIVATE)
            val wasInEvent = prefs.getBoolean("in_calendar_event", false)
            if (activeEventNow && !wasInEvent) {
                prefs.edit().putBoolean("in_calendar_event", true).apply()
                engine.dispatchTriggerEvent("calendar_event") { (it.params["event"] ?: "STARTS") == "STARTS" }
            } else if (!activeEventNow && wasInEvent) {
                prefs.edit().putBoolean("in_calendar_event", false).apply()
                engine.dispatchTriggerEvent("calendar_event") { it.params["event"] == "ENDS" }
            }
        }
        return Result.success()
    }

    private fun hasOngoingCalendarEvent(): Boolean = runCatching {
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            appendPath((now - 60_000L).toString())
            appendPath((now + 60_000L).toString())
        }.build()
        applicationContext.contentResolver.query(
            uri,
            arrayOf(CalendarContract.Instances.EVENT_ID),
            null,
            null,
            null
        )?.use { it.count > 0 } ?: false
    }.getOrDefault(false)
}

/**
 * Lightweight foreground monitor service started ONLY when an enabled rule uses
 * live battery temperature or foreground app open/close triggers.
 */
@AndroidEntryPoint
class AutomationMonitorService : Service() {

    @Inject lateinit var engine: AutomationEngine
    @Inject lateinit var automationDao: AutomationDao

    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ceHandler)
    private var monitorJob: Job? = null
    private var lastForegroundPkg: String? = null
    private var lastHotAlertMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (monitorJob?.isActive != true) {
            monitorJob = scope.launch {
                while (isActive) {
                    runCatching { pollOnce() }
                    delay(5_000L)
                }
            }
        }
        return START_STICKY
    }

    private suspend fun pollOnce() {
        val enabled = automationDao.getAll().filter { it.enabled }.map { AutomationSerializer.fromEntity(it) }
        val needsTemp = enabled.any { r -> r.triggers.any { it.typeId == "battery_temp" } }
        val needsApp = enabled.any { r -> r.triggers.any { it.typeId == "app_event" } }

        if (!needsTemp && !needsApp) {
            stopSelf()
            return
        }

        if (needsTemp) {
            val tempC = engine.currentBatteryTempC()
            val now = System.currentTimeMillis()
            if (tempC > 0f && (now - lastHotAlertMs) > 10 * 60_000L) {
                var triggered = false
                engine.dispatchTriggerEvent("battery_temp") { trig ->
                    val thr = trig.params["tempC"]?.toFloatOrNull() ?: 42f
                    val hit = tempC >= thr
                    if (hit) triggered = true
                    hit
                }
                if (triggered) lastHotAlertMs = now
            }
        }

        if (needsApp && engine.isPermissionGranted("USAGE_STATS")) {
            val fgPkg = queryForegroundPackage()
            if (!fgPkg.isNullOrBlank() && fgPkg != lastForegroundPkg) {
                val prev = lastForegroundPkg
                lastForegroundPkg = fgPkg
                if (!prev.isNullOrBlank()) {
                    engine.dispatchTriggerEvent("app_event") { trig ->
                        trig.params["event"] == "CLOSED" && trig.params["packageName"] == prev
                    }
                }
                engine.dispatchTriggerEvent("app_event") { trig ->
                    (trig.params["event"] ?: "OPENED") == "OPENED" && trig.params["packageName"] == fgPkg
                }
            }
        }
    }

    private fun queryForegroundPackage(): String? = runCatching {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - 15_000L, end)
        val ev = UsageEvents.Event()
        var latest: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                latest = ev.packageName
            }
        }
        latest
    }.getOrNull()

    private fun buildNotification(): Notification {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Automation Monitor",
            importance = NotificationManager.IMPORTANCE_MIN
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("DroidHub Automation active")
            .setContentText("Watching active temperature or app triggers")
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_auto_monitor_channel"
        private const val NOTIF_ID = 8299
        private const val ACTION_STOP = "com.example.automation.STOP_MONITOR"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, AutomationMonitorService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, AutomationMonitorService::class.java).apply { action = ACTION_STOP })
            }
        }
    }
}
