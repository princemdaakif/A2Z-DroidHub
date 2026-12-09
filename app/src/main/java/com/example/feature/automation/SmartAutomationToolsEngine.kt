package com.example.feature.automation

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
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.feature.shizuku.ProtectedAppsGuard
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.tools.battery.ChargeGuardService
import com.example.feature.tools.system.FlipToSilenceService
import com.example.feature.tools.system.SystemToolsPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

@Immutable
data class PerAppProfile(
    val packageName: String,
    val appName: String,
    val autoRotate: Boolean = false,
    val keepAwake: Boolean = false,
    val brightnessPct: Int = 70,
    val mediaVolumePct: Int = 60
)

@Immutable
data class SmartAutomationState(
    // 1. Battery & Charge Guard
    val batteryGuardEnabled: Boolean = false,
    val chargeLimitPct: Int = 85,
    val lowBatteryPct: Int = 20,
    val chargeAlertSound: Boolean = true,
    // 2. Sleep & Night Routine
    val sleepEnabled: Boolean = false,
    val sleepStartHour: Int = 22,
    val sleepStartMin: Int = 30,
    val sleepEndHour: Int = 7,
    val sleepEndMin: Int = 0,
    val sleepDnd: Boolean = true,
    val sleepBrightnessPct: Int = 12,
    val sleepMuteRingtone: Boolean = true,
    val sleepGrayscalePro: Boolean = false,
    // 3. Bluetooth & Earbuds Auto-Play
    val btAutoPlayEnabled: Boolean = false,
    val btMusicPackage: String = "",
    val btMusicAppName: String = "Select music app",
    val btVolumePct: Int = 65,
    // 4. Per-App Display & Audio Profiles
    val perAppEnabled: Boolean = false,
    val perAppProfiles: List<PerAppProfile> = emptyList(),
    // 5. Notification Auto-Filter
    val notifFilterEnabled: Boolean = false,
    val spamKeywordsCsv: String = "sale,offer,promo,win cash,flat 50%",
    val workMuteEnabled: Boolean = false,
    val workStartHour: Int = 9,
    val workEndHour: Int = 18,
    val workMutedPackages: Set<String> = emptySet(),
    val highlightKeywordsCsv: String = "OTP,verification code,UPI,debited,credited,bank",
    // 6. Gesture Triggers (Flip & Shake)
    val gestureEnabled: Boolean = false,
    val flipToSilenceEnabled: Boolean = false,
    val shakeAction: String = "FLASHLIGHT", // FLASHLIGHT | LAUNCH_APP | NONE
    val shakeTargetPackage: String = "",
    val shakeTargetAppName: String = "Camera",
    val shakeSensitivity: String = "MEDIUM", // LOW | MEDIUM | HIGH
    // 7. Focus & Doom-Scroll Blocker
    val focusBlockerEnabled: Boolean = false,
    val focusAppLimitsMin: Map<String, Int> = emptyMap(),
    val focusScheduleEnabled: Boolean = false,
    val focusStartHour: Int = 9,
    val focusEndHour: Int = 12,
    val focusGrayscalePro: Boolean = false,
    // 8. Lock-Screen Privacy Flip (Pro/Shizuku)
    val privacyFlipEnabled: Boolean = false,
    val privacyDisableLocation: Boolean = true,
    val privacyDisableBluetooth: Boolean = true,
    val privacyDisableNfc: Boolean = false,
    val privacyRestoreOnUnlock: Boolean = true,
    // 9. Smart Wi-Fi & 4G/5G Switcher (Pro/Shizuku)
    val smartNetEnabled: Boolean = false,
    val trustedSsidsCsv: String = "",
    val untrustedDnsHost: String = "dns.adguard-dns.com",
    val autoMobileDataOffOnWifi: Boolean = false,
    // 10. Auto-Hibernate Background Apps (Pro/Shizuku)
    val hibernateEnabled: Boolean = false,
    val hibernatePackages: Set<String> = emptySet(),
    val hibernateDelayMin: Int = 2,
    val hibernateUseSuspend: Boolean = false,
    // 11. Scheduled Junk & Cache Alert
    val scheduledCleanerEnabled: Boolean = false,
    val cleanerTrimCachePro: Boolean = true,
    val cleanerScanLargeApks: Boolean = true,
    val cleanerLastSummary: String = "Not run yet",
    val cleanerLastRunMs: Long = 0L,
    // 12. Quick Settings Automation Tile
    val qsTileActionId: String = "SLEEP_ROUTINE",
    val qsTileLabel: String = "Night Routine",
    // Runtime status
    val lastEventLog: String = "Ready"
)

object SmartAutomationPrefs {
    private const val PREF_NAME = "a2z_smart_automation_v1"
    private const val KEY_JSON = "state_json"

    private val _state = MutableStateFlow(SmartAutomationState())
    val state: StateFlow<SmartAutomationState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context): SmartAutomationState {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val raw = context.applicationContext
                        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                        .getString(KEY_JSON, null)
                    if (!raw.isNullOrBlank()) {
                        _state.value = decode(raw)
                    }
                    loaded = true
                }
            }
        }
        return _state.value
    }

    fun update(context: Context, transform: (SmartAutomationState) -> SmartAutomationState): SmartAutomationState {
        ensureLoaded(context)
        val next = transform(_state.value)
        _state.value = next
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, encode(next))
            .apply()
        syncBackgroundServices(context.applicationContext, next)
        return next
    }

    fun syncBackgroundServices(context: Context, s: SmartAutomationState = ensureLoaded(context)) {
        // Charge Guard integration
        runCatching {
            val sysPrefs = SystemToolsPrefs(context)
            sysPrefs.updateChargeGuard {
                it.copy(enabled = s.batteryGuardEnabled, targetPct = s.chargeLimitPct)
            }
            if (s.batteryGuardEnabled) ChargeGuardService.start(context)
            else ChargeGuardService.stop(context)
        }

        // Flip-to-silence integration
        runCatching {
            if (s.gestureEnabled && s.flipToSilenceEnabled) {
                ContextCompat.startForegroundService(context, Intent(context, FlipToSilenceService::class.java))
            } else {
                context.stopService(Intent(context, FlipToSilenceService::class.java))
            }
        }

        // Scheduled Cleaner WorkManager
        runCatching {
            val wm = WorkManager.getInstance(context)
            if (s.scheduledCleanerEnabled) {
                val constraints = Constraints.Builder()
                    .setRequiresCharging(true)
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .build()
                val req = PeriodicWorkRequestBuilder<ScheduledCleanerWorker>(24, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                wm.enqueueUniquePeriodicWork("a2z_scheduled_cleaner", ExistingPeriodicWorkPolicy.UPDATE, req)
            } else {
                wm.cancelUniqueWork("a2z_scheduled_cleaner")
            }
        }

        // Core SmartAutomationService only runs when any live watcher is enabled
        val needsService = s.batteryGuardEnabled ||
            s.sleepEnabled ||
            s.btAutoPlayEnabled ||
            (s.perAppEnabled && s.perAppProfiles.isNotEmpty()) ||
            (s.gestureEnabled && s.shakeAction != "NONE") ||
            s.focusBlockerEnabled ||
            s.privacyFlipEnabled ||
            s.smartNetEnabled ||
            (s.hibernateEnabled && s.hibernatePackages.isNotEmpty())

        runCatching {
            if (needsService) {
                SmartAutomationService.start(context)
            } else {
                SmartAutomationService.stop(context)
            }
        }
    }

    private fun encode(s: SmartAutomationState): String {
        val o = JSONObject()
        o.put("batteryGuardEnabled", s.batteryGuardEnabled)
        o.put("chargeLimitPct", s.chargeLimitPct)
        o.put("lowBatteryPct", s.lowBatteryPct)
        o.put("chargeAlertSound", s.chargeAlertSound)
        o.put("sleepEnabled", s.sleepEnabled)
        o.put("sleepStartHour", s.sleepStartHour)
        o.put("sleepStartMin", s.sleepStartMin)
        o.put("sleepEndHour", s.sleepEndHour)
        o.put("sleepEndMin", s.sleepEndMin)
        o.put("sleepDnd", s.sleepDnd)
        o.put("sleepBrightnessPct", s.sleepBrightnessPct)
        o.put("sleepMuteRingtone", s.sleepMuteRingtone)
        o.put("sleepGrayscalePro", s.sleepGrayscalePro)
        o.put("btAutoPlayEnabled", s.btAutoPlayEnabled)
        o.put("btMusicPackage", s.btMusicPackage)
        o.put("btMusicAppName", s.btMusicAppName)
        o.put("btVolumePct", s.btVolumePct)
        o.put("perAppEnabled", s.perAppEnabled)
        o.put("perAppProfiles", JSONArray().apply {
            s.perAppProfiles.forEach { p ->
                put(JSONObject().apply {
                    put("pkg", p.packageName)
                    put("name", p.appName)
                    put("rot", p.autoRotate)
                    put("awake", p.keepAwake)
                    put("bri", p.brightnessPct)
                    put("vol", p.mediaVolumePct)
                })
            }
        })
        o.put("notifFilterEnabled", s.notifFilterEnabled)
        o.put("spamKeywordsCsv", s.spamKeywordsCsv)
        o.put("workMuteEnabled", s.workMuteEnabled)
        o.put("workStartHour", s.workStartHour)
        o.put("workEndHour", s.workEndHour)
        o.put("workMutedPackages", JSONArray(s.workMutedPackages.toList()))
        o.put("highlightKeywordsCsv", s.highlightKeywordsCsv)
        o.put("gestureEnabled", s.gestureEnabled)
        o.put("flipToSilenceEnabled", s.flipToSilenceEnabled)
        o.put("shakeAction", s.shakeAction)
        o.put("shakeTargetPackage", s.shakeTargetPackage)
        o.put("shakeTargetAppName", s.shakeTargetAppName)
        o.put("shakeSensitivity", s.shakeSensitivity)
        o.put("focusBlockerEnabled", s.focusBlockerEnabled)
        o.put("focusAppLimitsMin", JSONObject().apply {
            s.focusAppLimitsMin.forEach { (k, v) -> put(k, v) }
        })
        o.put("focusScheduleEnabled", s.focusScheduleEnabled)
        o.put("focusStartHour", s.focusStartHour)
        o.put("focusEndHour", s.focusEndHour)
        o.put("focusGrayscalePro", s.focusGrayscalePro)
        o.put("privacyFlipEnabled", s.privacyFlipEnabled)
        o.put("privacyDisableLocation", s.privacyDisableLocation)
        o.put("privacyDisableBluetooth", s.privacyDisableBluetooth)
        o.put("privacyDisableNfc", s.privacyDisableNfc)
        o.put("privacyRestoreOnUnlock", s.privacyRestoreOnUnlock)
        o.put("smartNetEnabled", s.smartNetEnabled)
        o.put("trustedSsidsCsv", s.trustedSsidsCsv)
        o.put("untrustedDnsHost", s.untrustedDnsHost)
        o.put("autoMobileDataOffOnWifi", s.autoMobileDataOffOnWifi)
        o.put("hibernateEnabled", s.hibernateEnabled)
        o.put("hibernatePackages", JSONArray(s.hibernatePackages.toList()))
        o.put("hibernateDelayMin", s.hibernateDelayMin)
        o.put("hibernateUseSuspend", s.hibernateUseSuspend)
        o.put("scheduledCleanerEnabled", s.scheduledCleanerEnabled)
        o.put("cleanerTrimCachePro", s.cleanerTrimCachePro)
        o.put("cleanerScanLargeApks", s.cleanerScanLargeApks)
        o.put("cleanerLastSummary", s.cleanerLastSummary)
        o.put("cleanerLastRunMs", s.cleanerLastRunMs)
        o.put("qsTileActionId", s.qsTileActionId)
        o.put("qsTileLabel", s.qsTileLabel)
        o.put("lastEventLog", s.lastEventLog)
        return o.toString()
    }

    private fun decode(raw: String): SmartAutomationState = runCatching {
        val o = JSONObject(raw)
        val profiles = buildList {
            val arr = o.optJSONArray("perAppProfiles")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        PerAppProfile(
                            packageName = item.optString("pkg"),
                            appName = item.optString("name"),
                            autoRotate = item.optBoolean("rot"),
                            keepAwake = item.optBoolean("awake"),
                            brightnessPct = item.optInt("bri", 70),
                            mediaVolumePct = item.optInt("vol", 60)
                        )
                    )
                }
            }
        }
        val workMuted = buildSet {
            val arr = o.optJSONArray("workMutedPackages")
            if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
        }
        val hibPkgs = buildSet {
            val arr = o.optJSONArray("hibernatePackages")
            if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
        }
        val limits = buildMap {
            val obj = o.optJSONObject("focusAppLimitsMin")
            if (obj != null) {
                obj.keys().forEach { k -> put(k, obj.optInt(k, 30)) }
            }
        }
        SmartAutomationState(
            batteryGuardEnabled = o.optBoolean("batteryGuardEnabled", false),
            chargeLimitPct = o.optInt("chargeLimitPct", 85),
            lowBatteryPct = o.optInt("lowBatteryPct", 20),
            chargeAlertSound = o.optBoolean("chargeAlertSound", true),
            sleepEnabled = o.optBoolean("sleepEnabled", false),
            sleepStartHour = o.optInt("sleepStartHour", 22),
            sleepStartMin = o.optInt("sleepStartMin", 30),
            sleepEndHour = o.optInt("sleepEndHour", 7),
            sleepEndMin = o.optInt("sleepEndMin", 0),
            sleepDnd = o.optBoolean("sleepDnd", true),
            sleepBrightnessPct = o.optInt("sleepBrightnessPct", 12),
            sleepMuteRingtone = o.optBoolean("sleepMuteRingtone", true),
            sleepGrayscalePro = o.optBoolean("sleepGrayscalePro", false),
            btAutoPlayEnabled = o.optBoolean("btAutoPlayEnabled", false),
            btMusicPackage = o.optString("btMusicPackage", ""),
            btMusicAppName = o.optString("btMusicAppName", "Select music app"),
            btVolumePct = o.optInt("btVolumePct", 65),
            perAppEnabled = o.optBoolean("perAppEnabled", false),
            perAppProfiles = profiles,
            notifFilterEnabled = o.optBoolean("notifFilterEnabled", false),
            spamKeywordsCsv = o.optString("spamKeywordsCsv", "sale,offer,promo,win cash,flat 50%"),
            workMuteEnabled = o.optBoolean("workMuteEnabled", false),
            workStartHour = o.optInt("workStartHour", 9),
            workEndHour = o.optInt("workEndHour", 18),
            workMutedPackages = workMuted,
            highlightKeywordsCsv = o.optString("highlightKeywordsCsv", "OTP,verification code,UPI,debited,credited,bank"),
            gestureEnabled = o.optBoolean("gestureEnabled", false),
            flipToSilenceEnabled = o.optBoolean("flipToSilenceEnabled", false),
            shakeAction = o.optString("shakeAction", "FLASHLIGHT"),
            shakeTargetPackage = o.optString("shakeTargetPackage", ""),
            shakeTargetAppName = o.optString("shakeTargetAppName", "Camera"),
            shakeSensitivity = o.optString("shakeSensitivity", "MEDIUM"),
            focusBlockerEnabled = o.optBoolean("focusBlockerEnabled", false),
            focusAppLimitsMin = limits,
            focusScheduleEnabled = o.optBoolean("focusScheduleEnabled", false),
            focusStartHour = o.optInt("focusStartHour", 9),
            focusEndHour = o.optInt("focusEndHour", 12),
            focusGrayscalePro = o.optBoolean("focusGrayscalePro", false),
            privacyFlipEnabled = o.optBoolean("privacyFlipEnabled", false),
            privacyDisableLocation = o.optBoolean("privacyDisableLocation", true),
            privacyDisableBluetooth = o.optBoolean("privacyDisableBluetooth", true),
            privacyDisableNfc = o.optBoolean("privacyDisableNfc", false),
            privacyRestoreOnUnlock = o.optBoolean("privacyRestoreOnUnlock", true),
            smartNetEnabled = o.optBoolean("smartNetEnabled", false),
            trustedSsidsCsv = o.optString("trustedSsidsCsv", ""),
            untrustedDnsHost = o.optString("untrustedDnsHost", "dns.adguard-dns.com"),
            autoMobileDataOffOnWifi = o.optBoolean("autoMobileDataOffOnWifi", false),
            hibernateEnabled = o.optBoolean("hibernateEnabled", false),
            hibernatePackages = hibPkgs,
            hibernateDelayMin = o.optInt("hibernateDelayMin", 2),
            hibernateUseSuspend = o.optBoolean("hibernateUseSuspend", false),
            scheduledCleanerEnabled = o.optBoolean("scheduledCleanerEnabled", false),
            cleanerTrimCachePro = o.optBoolean("cleanerTrimCachePro", true),
            cleanerScanLargeApks = o.optBoolean("cleanerScanLargeApks", true),
            cleanerLastSummary = o.optString("cleanerLastSummary", "Not run yet"),
            cleanerLastRunMs = o.optLong("cleanerLastRunMs", 0L),
            qsTileActionId = o.optString("qsTileActionId", "SLEEP_ROUTINE"),
            qsTileLabel = o.optString("qsTileLabel", "Night Routine"),
            lastEventLog = o.optString("lastEventLog", "Ready")
        )
    }.getOrDefault(SmartAutomationState())
}

/**
 * Direct executors shared by SmartAutomationService, UI "Test / Apply Now" actions,
 * Quick Settings Tile, and Ready-Made 1-Tap Templates.
 */
object SmartAutomationExecutor {

    private const val ALERT_CHANNEL_ID = "a2z_smart_auto_alerts"

    suspend fun applySleepRoutine(context: Context, enable: Boolean): String = withContext(Dispatchers.IO) {
        val cfg = SmartAutomationPrefs.ensureLoaded(context)
        val notes = mutableListOf<String>()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        if (cfg.sleepDnd && nm != null && nm.isNotificationPolicyAccessGranted) {
            runCatching {
                nm.setInterruptionFilter(
                    if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    else NotificationManager.INTERRUPTION_FILTER_ALL
                )
                notes += if (enable) "DND on" else "DND off"
            }
        }
        if (cfg.sleepMuteRingtone && am != null) {
            runCatching {
                if (enable) {
                    if (nm?.isNotificationPolicyAccessGranted == true) {
                        am.ringerMode = AudioManager.RINGER_MODE_SILENT
                    } else {
                        am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    }
                    notes += "Ringtone muted"
                } else {
                    am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    notes += "Ringtone normal"
                }
            }
        }
        if (Settings.System.canWrite(context)) {
            runCatching {
                if (enable) {
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    val bri = ((cfg.sleepBrightnessPct.coerceIn(5, 100) / 100f) * 255f).toInt().coerceIn(8, 255)
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, bri)
                    notes += "Brightness ${cfg.sleepBrightnessPct}%"
                } else {
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                    notes += "Auto-brightness restored"
                }
            }
        }
        if (cfg.sleepGrayscalePro) {
            val res = setGrayscalePro(context, enable)
            notes += res
        }
        val summary = if (notes.isEmpty()) "Grant DND or Write Settings to apply Sleep Routine" else notes.joinToString(" • ")
        SmartAutomationPrefs.update(context) { it.copy(lastEventLog = "Sleep routine: $summary") }
        summary
    }

    suspend fun setGrayscalePro(context: Context, enabled: Boolean): String = withContext(Dispatchers.IO) {
        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext "Grayscale requires Shizuku"
        }
        val cmd = if (enabled) {
            "settings put secure accessibility_display_daltonizer_enabled 1 && settings put secure accessibility_display_daltonizer 0"
        } else {
            "settings put secure accessibility_display_daltonizer_enabled 0"
        }
        val res = ShizukuManager.runLoggedShellCommand(context, "Sleep / Focus Grayscale", cmd)
        if (res.isSuccess) if (enabled) "Grayscale ON" else "Grayscale OFF"
        else "Grayscale unavailable"
    }

    suspend fun applyPrivacyFlip(context: Context, lockDown: Boolean): String = withContext(Dispatchers.IO) {
        val cfg = SmartAutomationPrefs.ensureLoaded(context)
        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext "Shizuku inactive — activate Shizuku in Pro Hub for automatic lock privacy flip."
        }
        val actions = mutableListOf<String>()
        if (cfg.privacyDisableLocation) {
            val cmd = if (lockDown) "settings put secure location_mode 0" else "settings put secure location_mode 3"
            if (ShizukuManager.runLoggedShellCommand(context, "Lock-Screen Privacy Flip", cmd).isSuccess) {
                actions += if (lockDown) "Location OFF" else "Location ON"
            }
        }
        if (cfg.privacyDisableBluetooth) {
            val cmd = if (lockDown) "cmd bluetooth_manager disable" else "cmd bluetooth_manager enable"
            if (ShizukuManager.runLoggedShellCommand(context, "Lock-Screen Privacy Flip", cmd).isSuccess) {
                actions += if (lockDown) "Bluetooth OFF" else "Bluetooth ON"
            }
        }
        if (cfg.privacyDisableNfc) {
            val cmd = if (lockDown) "svc nfc disable" else "svc nfc enable"
            if (ShizukuManager.runLoggedShellCommand(context, "Lock-Screen Privacy Flip", cmd).isSuccess) {
                actions += if (lockDown) "NFC OFF" else "NFC ON"
            }
        }
        val msg = if (actions.isEmpty()) "No radio toggles applied" else actions.joinToString(" • ")
        SmartAutomationPrefs.update(context) { it.copy(lastEventLog = "Privacy flip: $msg") }
        msg
    }

    suspend fun evaluateSmartNetwork(context: Context): String = withContext(Dispatchers.IO) {
        val cfg = SmartAutomationPrefs.ensureLoaded(context)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val ssid = readCurrentWifiSsid(context)
        val trusted = cfg.trustedSsidsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val isTrusted = onWifi && ssid.isNotBlank() && trusted.any { it.equals(ssid, ignoreCase = true) }

        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext if (onWifi) "On Wi-Fi ($ssid) — Shizuku required for Private DNS / Data switching"
            else "On Mobile Data — Shizuku required for automatic switching"
        }

        val results = mutableListOf<String>()
        if (!isTrusted && cfg.untrustedDnsHost.isNotBlank()) {
            val safeHost = cfg.untrustedDnsHost.replace(Regex("[^a-zA-Z0-9.-]"), "")
            val r = ShizukuManager.runLoggedShellCommand(
                context,
                "Smart Network Switcher",
                "settings put global private_dns_mode hostname && settings put global private_dns_specifier $safeHost"
            )
            if (r.isSuccess) results += "Private DNS → $safeHost"
        } else if (isTrusted) {
            val r = ShizukuManager.runLoggedShellCommand(
                context,
                "Smart Network Switcher",
                "settings put global private_dns_mode opportunistic"
            )
            if (r.isSuccess) results += "Trusted Wi-Fi ($ssid): DNS auto"
        }
        if (cfg.autoMobileDataOffOnWifi) {
            val cmd = if (onWifi) "svc data disable" else "svc data enable"
            if (ShizukuManager.runLoggedShellCommand(context, "Smart Network Switcher", cmd).isSuccess) {
                results += if (onWifi) "Mobile data OFF" else "Mobile data ON"
            }
        }
        val msg = results.ifEmpty { listOf("Network checked (${if (onWifi) "Wi-Fi" else "Cellular"})") }.joinToString(" • ")
        SmartAutomationPrefs.update(context) { it.copy(lastEventLog = msg) }
        msg
    }

    suspend fun hibernateSelectedApps(context: Context): String = withContext(Dispatchers.IO) {
        val cfg = SmartAutomationPrefs.ensureLoaded(context)
        if (cfg.hibernatePackages.isEmpty()) return@withContext "No apps selected for hibernation"
        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext "Shizuku inactive — activate Shizuku to auto-hibernate ${cfg.hibernatePackages.size} apps"
        }
        var okCount = 0
        cfg.hibernatePackages.forEach { pkg ->
            if (ProtectedAppsGuard.protectionReason(context, pkg) != null) return@forEach
            val safePkg = pkg.replace(Regex("[^a-zA-Z0-9._]"), "")
            val cmd = if (cfg.hibernateUseSuspend) "pm suspend --user 0 $safePkg" else "am force-stop $safePkg"
            if (ShizukuManager.runLoggedShellCommand(context, "Auto-Hibernate", cmd).isSuccess) okCount++
        }
        val msg = "Hibernated $okCount / ${cfg.hibernatePackages.size} apps"
        SmartAutomationPrefs.update(context) { it.copy(lastEventLog = msg) }
        msg
    }

    suspend fun runScheduledCleanerNow(context: Context): String = withContext(Dispatchers.IO) {
        val cfg = SmartAutomationPrefs.ensureLoaded(context)
        val notes = mutableListOf<String>()

        if (cfg.cleanerTrimCachePro && ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
            val res = ShizukuManager.runLoggedShellCommand(context, "Scheduled Cleaner", "pm trim-caches 512G")
            if (res.isSuccess) notes += "System caches trimmed"
        }

        var largeApkCount = 0
        var largeApkBytes = 0L
        if (cfg.cleanerScanLargeApks) {
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (dlDir?.exists() == true && dlDir.canRead()) {
                dlDir.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.endsWith(".apk", ignoreCase = true) && f.length() > 5L * 1024L * 1024L) {
                        largeApkCount++
                        largeApkBytes += f.length()
                    }
                }
            }
            if (largeApkCount > 0) {
                notes += "$largeApkCount large APKs (${largeApkBytes / (1024 * 1024)} MB)"
            } else {
                notes += "No leftover APKs found"
            }
        }

        // Clean DroidHub's own temp cache safely
        val tempCleared = runCatching {
            val cache = context.cacheDir
            var freed = 0L
            cache.listFiles()?.forEach { f ->
                if (f.name != "updates" && f.isFile && System.currentTimeMillis() - f.lastModified() > 3600_000L) {
                    freed += f.length()
                    f.delete()
                }
            }
            freed
        }.getOrDefault(0L)
        if (tempCleared > 100_000L) notes += "App temp freed ${tempCleared / 1024} KB"

        val summary = notes.ifEmpty { listOf("Storage looks clean") }.joinToString(" • ")
        SmartAutomationPrefs.update(context) {
            it.copy(
                cleanerLastSummary = summary,
                cleanerLastRunMs = System.currentTimeMillis(),
                lastEventLog = "Cleaner: $summary"
            )
        }
        postAlertNotification(context, 8421, "Scheduled Junk & Cache Alert", summary)
        summary
    }

    fun toggleFlashlight(context: Context): Boolean {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        return runCatching {
            val id = cm.cameraIdList.firstOrNull { cid ->
                cm.getCameraCharacteristics(cid).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            torchOn
        }.getOrDefault(false)
    }

    @Volatile
    private var torchOn = false

    fun triggerBluetoothAutoPlay(context: Context): String {
        val cfg = SmartAutomationPrefs.ensureLoaded(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = ((cfg.btVolumePct.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        }
        if (cfg.btMusicPackage.isNotBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage(cfg.btMusicPackage)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(launch) }
                return "Set volume ${cfg.btVolumePct}% & launched ${cfg.btMusicAppName}"
            }
        }
        return "Set media volume to ${cfg.btVolumePct}%"
    }

    fun queryTodayUsageMinutes(context: Context, packageName: String): Int {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return 0
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis())
        }.getOrNull().orEmpty()
        val totalMs = stats.filter { it.packageName == packageName }.sumOf { it.totalTimeInForeground }
        return (totalMs / 60_000L).toInt()
    }

    fun readCurrentWifiSsid(context: Context): String {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return ""
        @Suppress("DEPRECATION")
        val raw = runCatching { wm.connectionInfo?.ssid }.getOrNull().orEmpty().trim('"')
        return if (raw == "<unknown ssid>") "" else raw
    }

    fun postAlertNotification(context: Context, id: Int, title: String, body: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(ALERT_CHANNEL_ID, "Smart Automation Alerts", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val pi = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(id, notif) }
    }
}

class ScheduledCleanerWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (!SmartAutomationPrefs.ensureLoaded(applicationContext).scheduledCleanerEnabled) {
            return Result.success()
        }
        SmartAutomationExecutor.runScheduledCleanerNow(applicationContext)
        return Result.success()
    }
}

/**
 * Unified lightweight Foreground Service for active Smart Automation live triggers:
 * - Bluetooth/Earbuds connect auto-play
 * - Double-shake flashlight / app launch
 * - Lock-screen privacy flip & screen-off auto-hibernate
 * - Foreground app profile & focus limit monitor
 * - Low battery & sleep schedule watcher
 */
class SmartAutomationService : Service(), SensorEventListener {

    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + ceHandler)
    private var monitorJob: Job? = null
    private var hibernateJob: Job? = null
    private var sensorManager: SensorManager? = null
    private var lastShakeTs = 0L
    private var shakeHits = 0
    private var lastForegroundPkg: String? = null
    private var savedBrightness: Int? = null
    private var savedRotation: Int? = null
    private var lastLowBatAlertDay = -1
    private var sleepActiveNow = false

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val cfg = SmartAutomationPrefs.ensureLoaded(context)
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED, AudioManager.ACTION_HEADSET_PLUG -> {
                    val plugged = intent.action == BluetoothDevice.ACTION_ACL_CONNECTED ||
                        intent.getIntExtra("state", 0) == 1
                    if (cfg.btAutoPlayEnabled && plugged) {
                        val msg = SmartAutomationExecutor.triggerBluetoothAutoPlay(context)
                        SmartAutomationPrefs.update(context) { it.copy(lastEventLog = "Earbuds: $msg") }
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    if (cfg.privacyFlipEnabled) {
                        scope.launch { SmartAutomationExecutor.applyPrivacyFlip(context, lockDown = true) }
                    }
                    if (cfg.hibernateEnabled && cfg.hibernatePackages.isNotEmpty()) {
                        hibernateJob?.cancel()
                        hibernateJob = scope.launch {
                            delay(cfg.hibernateDelayMin.coerceIn(1, 30) * 60_000L)
                            SmartAutomationExecutor.hibernateSelectedApps(context)
                        }
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    hibernateJob?.cancel()
                    if (cfg.privacyFlipEnabled && cfg.privacyRestoreOnUnlock) {
                        scope.launch { SmartAutomationExecutor.applyPrivacyFlip(context, lockDown = false) }
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    if (cfg.batteryGuardEnabled) {
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                        val pct = if (level >= 0) (level * 100) / scale else 100
                        val today = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
                        if (plugged == 0 && pct <= cfg.lowBatteryPct && lastLowBatAlertDay != today) {
                            lastLowBatAlertDay = today
                            SmartAutomationExecutor.postAlertNotification(
                                context,
                                8425,
                                "Low Battery Power Reminder ($pct%)",
                                "Battery dropped to $pct%. Plug in or turn on Battery Saver."
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundSafe()
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(this, systemReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        updateShakeListener()
        startPeriodicLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateShakeListener()
        return START_STICKY
    }

    private fun updateShakeListener() {
        val sm = sensorManager ?: return
        sm.unregisterListener(this)
        val cfg = SmartAutomationPrefs.ensureLoaded(this)
        if (cfg.gestureEnabled && cfg.shakeAction != "NONE") {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { acc ->
                sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val cfg = SmartAutomationPrefs.ensureLoaded(this)
        if (!cfg.gestureEnabled || cfg.shakeAction == "NONE") return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val gForce = sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH
        val threshold = when (cfg.shakeSensitivity) {
            "LOW" -> 2.8
            "HIGH" -> 1.85
            else -> 2.25
        }
        val now = System.currentTimeMillis()
        if (gForce > threshold) {
            if (now - lastShakeTs in 120L..900L) {
                shakeHits++
            } else if (now - lastShakeTs > 900L) {
                shakeHits = 1
            }
            lastShakeTs = now
            if (shakeHits >= 2) {
                shakeHits = 0
                lastShakeTs = now + 900L
                when (cfg.shakeAction) {
                    "FLASHLIGHT" -> SmartAutomationExecutor.toggleFlashlight(this)
                    "LAUNCH_APP" -> {
                        if (cfg.shakeTargetPackage.isNotBlank()) {
                            packageManager.getLaunchIntentForPackage(cfg.shakeTargetPackage)?.let { launch ->
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { startActivity(launch) }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun startPeriodicLoop() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var tick = 0
            while (isActive) {
                val cfg = SmartAutomationPrefs.ensureLoaded(this@SmartAutomationService)
                val fg = queryTopPackage()
                if (cfg.perAppEnabled && cfg.perAppProfiles.isNotEmpty() && fg != null && fg != lastForegroundPkg) {
                    handlePerAppProfileSwitch(cfg, fg)
                }
                if (cfg.focusBlockerEnabled && fg != null && cfg.focusAppLimitsMin.containsKey(fg) && tick % 6 == 0) {
                    val limit = cfg.focusAppLimitsMin[fg] ?: 30
                    val used = SmartAutomationExecutor.queryTodayUsageMinutes(this@SmartAutomationService, fg)
                    if (used >= limit) {
                        if (cfg.focusGrayscalePro) {
                            SmartAutomationExecutor.setGrayscalePro(this@SmartAutomationService, true)
                        }
                        SmartAutomationExecutor.postAlertNotification(
                            this@SmartAutomationService,
                            8430,
                            "Focus Limit Reached ($used / ${limit}m)",
                            "Daily limit reached for $fg. Take a break!"
                        )
                    }
                }
                if (cfg.sleepEnabled && tick % 15 == 0) {
                    checkSleepSchedule(cfg)
                }
                if (cfg.smartNetEnabled && tick % 12 == 0) {
                    SmartAutomationExecutor.evaluateSmartNetwork(this@SmartAutomationService)
                }
                lastForegroundPkg = fg
                tick++
                delay(3_000L)
            }
        }
    }

    private fun handlePerAppProfileSwitch(cfg: SmartAutomationState, fg: String) {
        val profile = cfg.perAppProfiles.firstOrNull { it.packageName == fg }
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (profile != null) {
            if (Settings.System.canWrite(this)) {
                runCatching {
                    if (savedBrightness == null) {
                        savedBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                    }
                    if (savedRotation == null) {
                        savedRotation = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                    }
                    Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (profile.autoRotate) 1 else 0)
                    val bri = ((profile.brightnessPct.coerceIn(5, 100) / 100f) * 255f).toInt().coerceIn(10, 255)
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, bri)
                }
            }
            if (am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val vol = ((profile.mediaVolumePct.coerceIn(0, 100) / 100f) * max).toInt()
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0) }
            }
        } else if (savedBrightness != null || savedRotation != null) {
            if (Settings.System.canWrite(this)) {
                runCatching {
                    savedRotation?.let { Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, it) }
                    savedBrightness?.let { Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, it) }
                }
            }
            savedBrightness = null
            savedRotation = null
        }
    }

    private suspend fun checkSleepSchedule(cfg: SmartAutomationState) {
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val startMin = cfg.sleepStartHour * 60 + cfg.sleepStartMin
        val endMin = cfg.sleepEndHour * 60 + cfg.sleepEndMin
        val inWindow = if (startMin <= endMin) {
            nowMin in startMin until endMin
        } else {
            nowMin >= startMin || nowMin < endMin
        }
        if (inWindow && !sleepActiveNow) {
            sleepActiveNow = true
            SmartAutomationExecutor.applySleepRoutine(this, enable = true)
        } else if (!inWindow && sleepActiveNow) {
            sleepActiveNow = false
            SmartAutomationExecutor.applySleepRoutine(this, enable = false)
        }
    }

    private fun queryTopPackage(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val end = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(end - 12_000L, end) }.getOrNull() ?: return null
        val ev = UsageEvents.Event()
        var top: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            ) {
                top = ev.packageName
            }
        }
        return top
    }

    private fun startForegroundSafe() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Smart Automation Engine", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val pi = PendingIntent.getActivity(
            this, 8401, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("A2Z Smart Automation active")
            .setContentText("Watching enabled routines & smart triggers")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(systemReceiver) }
        runCatching { sensorManager?.unregisterListener(this) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_smart_automation_fgs"
        private const val NOTIF_ID = 8401
        private const val ACTION_STOP = "com.example.smartauto.STOP"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, SmartAutomationService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, SmartAutomationService::class.java)) }
        }
    }
}
