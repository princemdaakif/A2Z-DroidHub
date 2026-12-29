package com.example.feature.automation

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AutomationDao
import com.example.data.local.AutomationHistoryDao
import com.example.data.local.AutomationHistoryEntity
import com.example.data.local.PreferencesRepository
import com.example.feature.home.formatBytes
import com.example.feature.tools.device.LiveOverlayService
import com.example.feature.tools.network.LocalAdBlockVpnService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Executes Automation rules honestly within Android's real permission boundaries,
 * checks conditions + quiet hours, audits permissions, and logs every run in Room.
 */
@Singleton
class AutomationEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val automationDao: AutomationDao,
    private val historyDao: AutomationHistoryDao,
    private val preferencesRepository: PreferencesRepository
) {
    @Volatile
    private var torchEnabledState = false
    private var tts: TextToSpeech? = null

    suspend fun dispatchTriggerEvent(
        triggerTypeId: String,
        eventMatcher: (TriggerInstance) -> Boolean
    ) {
        val settings = runCatching { preferencesRepository.settingsFlow.first() }.getOrNull()
        if (settings?.automationMasterEnabled == false) return

        val enabledEntities = automationDao.getAll().filter { it.enabled }
        for (entity in enabledEntities) {
            val rule = AutomationSerializer.fromEntity(entity)
            val matched = rule.triggers.any { it.typeId == triggerTypeId && eventMatcher(it) }
            if (matched) {
                executeRule(rule, isManualTest = false, depth = 0)
            }
        }
    }

    suspend fun executeRule(
        rule: AutomationRule,
        isManualTest: Boolean = false,
        depth: Int = 0
    ): AutomationRunResult = withContext(Dispatchers.IO) {
        if (depth > 3) {
            return@withContext AutomationRunResult(AutomationRunStatus.FAILED, "Stopped nested loop.")
        }

        if (!isManualTest) {
            val settings = runCatching { preferencesRepository.settingsFlow.first() }.getOrNull()
            if (settings?.automationMasterEnabled == false) {
                return@withContext AutomationRunResult(AutomationRunStatus.FAILED, "Automation master switch is off.")
            }
            if (!allConditionsSatisfied(rule.conditions)) {
                return@withContext AutomationRunResult(AutomationRunStatus.DONE, "Skipped — condition not met.")
            }
        }

        var overallStatus = AutomationRunStatus.DONE
        val notes = mutableListOf<String>()

        for (action in rule.actions) {
            val res = runSingleAction(action, depth)
            notes += res.message
            overallStatus = mergeStatus(overallStatus, res.status)
        }

        val combinedMsg = notes.filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Completed" }
        val now = System.currentTimeMillis()
        if (rule.id.isNotBlank()) {
            runCatching { automationDao.updateLastRun(rule.id, now, overallStatus.name, combinedMsg) }
        }
        runCatching {
            historyDao.insert(
                AutomationHistoryEntity(
                    automationId = rule.id,
                    automationName = if (isManualTest) "${rule.name} (Test)" else rule.name,
                    timestampMs = now,
                    result = overallStatus.name,
                    reason = combinedMsg
                )
            )
        }

        AutomationRunResult(overallStatus, combinedMsg)
    }

    private suspend fun runSingleAction(action: ActionInstance, depth: Int): AutomationRunResult {
        val spec = AutomationRegistry.actionById(action.typeId)
        val params = (spec?.defaultParams ?: emptyMap()) + action.params
        return when (action.typeId) {
            "sound_mode" -> executeSoundMode(params["mode"] ?: "VIBRATE")
            "dnd_mode" -> executeDndMode(params["enabled"] != "false")
            "set_volume" -> executeSetVolume(params["stream"] ?: "MEDIA", params["percent"]?.toIntOrNull() ?: 50)
            "brightness" -> executeBrightness(params["auto"] == "true", params["percent"]?.toIntOrNull() ?: 25)
            "battery_saver" -> executeBatterySaver(params["enabled"] != "false")
            "junk_cleaner" -> executeJunkCleaner(params["notify"] != "false")
            "clear_droidhub_cache" -> executeClearDroidHubCache()
            "send_notification" -> executeNotification(
                title = params["title"].orEmpty().ifBlank { "DroidHub Automation" },
                text = params["text"].orEmpty().ifBlank { "Automation triggered" },
                withSound = params["sound"] != "false",
                ongoing = false
            )
            "show_reminder" -> executeNotification(
                title = "Reminder",
                text = params["text"].orEmpty().ifBlank { "Scheduled reminder" },
                withSound = true,
                ongoing = false
            )
            "flashlight" -> executeFlashlight(params["state"] ?: "ON")
            "open_app" -> executeOpenApp(params["packageName"].orEmpty())
            "live_overlay" -> executeLiveOverlay(params["enabled"] != "false")
            "local_ad_blocker" -> executeLocalAdBlocker(params["enabled"] != "false")
            "play_or_speak" -> executePlayOrSpeak(params["mode"] ?: "SOUND", params["text"].orEmpty())
            "open_settings_panel" -> executeOpenSettingsPanel(params["panel"] ?: "WIFI")
            "run_automation" -> executeChainedAutomation(params["targetName"].orEmpty(), depth + 1)
            "standby_doze" -> executeStandbyDoze(params["preset"] ?: "AGGRESSIVE")
            "app_freezer" -> executeAppFreezer(
                freeze = params["operation"] != "UNFREEZE",
                modeId = params["mode"] ?: "FREEZE",
                targetPkg = params["packageName"].orEmpty().trim()
            )
            else -> AutomationRunResult(AutomationRunStatus.FAILED, "Unknown action: ${action.typeId}")
        }
    }

    private suspend fun executeAppFreezer(
        freeze: Boolean,
        modeId: String,
        targetPkg: String
    ): AutomationRunResult {
        if (com.example.feature.shizuku.ShizukuManager.refreshStatus(context) != com.example.feature.shizuku.ShizukuStatus.READY) {
            return AutomationRunResult(AutomationRunStatus.NEEDS_PERMISSION, "Open App Freezer and authorize Shizuku first.")
        }
        return if (targetPkg.isNotBlank()) {
            val mode = com.example.feature.shizuku.FreezeMode.fromId(modeId)
            val (ok, msg) = com.example.feature.shizuku.AppFreezerEngine.applyStateVerified(
                context = context,
                packageName = targetPkg,
                label = targetPkg,
                restrict = freeze,
                mode = mode
            )
            AutomationRunResult(if (ok) AutomationRunStatus.DONE else AutomationRunStatus.FAILED, msg)
        } else {
            val (count, msg) = com.example.feature.shizuku.AppFreezerEngine.freezeOrUnfreezeGroup(
                context = context,
                groupId = null,
                freeze = freeze
            )
            AutomationRunResult(if (count > 0) AutomationRunStatus.DONE else AutomationRunStatus.FAILED, msg)
        }
    }

    private suspend fun executeStandbyDoze(presetKey: String): AutomationRunResult {
        if (com.example.feature.shizuku.ShizukuManager.refreshStatus(context) != com.example.feature.shizuku.ShizukuStatus.READY) {
            return AutomationRunResult(AutomationRunStatus.NEEDS_PERMISSION, "Open Shizuku Pro Tools and grant Shizuku permission first.")
        }
        val preset = com.example.feature.shizuku.DozePreset.entries.firstOrNull { it.id == presetKey }
            ?: com.example.feature.shizuku.DozePreset.AGGRESSIVE
        val (ok, msg) = com.example.feature.shizuku.DozeStandbyEngine.applyPreset(context, preset)
        return AutomationRunResult(if (ok) AutomationRunStatus.DONE else AutomationRunStatus.FAILED, msg)
    }

    private fun executeSoundMode(mode: String): AutomationRunResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (mode == "SILENT" && !nm.isNotificationPolicyAccessGranted) {
            return AutomationRunResult(
                AutomationRunStatus.NEEDS_PERMISSION,
                "Grant Do Not Disturb access to switch to Silent mode."
            )
        }
        return runCatching {
            am.ringerMode = when (mode) {
                "SILENT" -> AudioManager.RINGER_MODE_SILENT
                "NORMAL" -> AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_VIBRATE
            }
            AutomationRunResult(AutomationRunStatus.DONE, "Sound set to ${mode.lowercase()}")
        }.getOrElse {
            AutomationRunResult(AutomationRunStatus.NEEDS_PERMISSION, "Couldn't change sound mode: ${it.localizedMessage}")
        }
    }

    private fun executeDndMode(enable: Boolean): AutomationRunResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            return AutomationRunResult(
                AutomationRunStatus.NEEDS_PERMISSION,
                "Grant Do Not Disturb access to toggle DND."
            )
        }
        return runCatching {
            nm.setInterruptionFilter(
                if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            AutomationRunResult(AutomationRunStatus.DONE, if (enable) "Do Not Disturb turned on" else "Do Not Disturb turned off")
        }.getOrElse {
            AutomationRunResult(AutomationRunStatus.FAILED, "DND error: ${it.localizedMessage}")
        }
    }

    private fun executeSetVolume(streamKey: String, percent: Int): AutomationRunResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = when (streamKey) {
            "RING" -> AudioManager.STREAM_RING
            "ALARM" -> AudioManager.STREAM_ALARM
            "NOTIFICATION" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        return runCatching {
            val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
            val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
            am.setStreamVolume(stream, target, 0)
            AutomationRunResult(AutomationRunStatus.DONE, "${streamKey.lowercase()} volume set to $percent%")
        }.getOrElse {
            AutomationRunResult(AutomationRunStatus.FAILED, "Volume change blocked: ${it.localizedMessage}")
        }
    }

    private fun executeBrightness(auto: Boolean, percent: Int): AutomationRunResult {
        if (!Settings.System.canWrite(context)) {
            return AutomationRunResult(
                AutomationRunStatus.NEEDS_PERMISSION,
                "Allow 'Modify system settings' to change screen brightness."
            )
        }
        return runCatching {
            val cr = context.contentResolver
            if (auto) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                AutomationRunResult(AutomationRunStatus.DONE, "Auto-brightness enabled")
            } else {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                val value = ((percent.coerceIn(5, 100) / 100f) * 255f).toInt().coerceIn(10, 255)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, value)
                AutomationRunResult(AutomationRunStatus.DONE, "Brightness set to $percent%")
            }
        }.getOrElse {
            AutomationRunResult(AutomationRunStatus.FAILED, "Brightness error: ${it.localizedMessage}")
        }
    }

    /**
     * Honest Android Battery Saver handling:
     * 1) If WRITE_SECURE_SETTINGS was granted via ADB (Advanced Mode), toggle directly via Settings.Global("low_power").
     * 2) Otherwise, post a high-priority notification opening Battery Saver settings in one tap.
     */
    private fun executeBatterySaver(turnOn: Boolean): AutomationRunResult {
        val hasSecureWrite = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasSecureWrite) {
            val ok = runCatching {
                Settings.Global.putInt(context.contentResolver, "low_power", if (turnOn) 1 else 0)
            }.getOrDefault(false)
            if (ok) {
                return AutomationRunResult(
                    AutomationRunStatus.DONE,
                    if (turnOn) "Battery saver turned on automatically" else "Battery saver turned off automatically"
                )
            }
        }

        val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(
            context,
            8201,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = if (turnOn) "Battery is low" else "Battery level recovered"
        val body = if (turnOn) "Battery is low. Tap to turn on Battery saver"
        else "Tap to turn off Battery saver"

        postNotificationInternal(
            channelId = CHANNEL_HIGH,
            channelName = "Automation Alerts",
            importance = NotificationManager.IMPORTANCE_HIGH,
            notifId = 8201,
            title = title,
            text = body,
            pendingIntent = pi,
            actionLabel = if (turnOn) "Turn on Battery saver" else "Open Battery saver"
        )
        return AutomationRunResult(
            AutomationRunStatus.NEEDS_USER_TAP,
            "Posted 1-tap Battery saver notification (grant ADB permission in Advanced mode for automatic toggle)."
        )
    }

    /**
     * Automatically cleans DroidHub cache, temp files, leftover downloaded APKs,
     * cache thumbnails, and empty folders; shows honest note for other apps' cache.
     */
    private suspend fun executeJunkCleaner(notify: Boolean): AutomationRunResult {
        var freedBytes = 0L
        var removedEmptyDirs = 0

        fun deleteDirContents(dir: File?, keepRoot: Boolean = true) {
            if (dir == null || !dir.exists()) return
            dir.listFiles()?.forEach { child ->
                if (child.isDirectory) {
                    deleteDirContents(child, keepRoot = false)
                    if (child.listFiles().isNullOrEmpty() && child.delete()) {
                        removedEmptyDirs++
                    }
                } else {
                    val len = child.length()
                    if (child.delete()) freedBytes += len
                }
            }
            if (!keepRoot && dir.listFiles().isNullOrEmpty()) {
                if (dir.delete()) removedEmptyDirs++
            }
        }

        deleteDirContents(context.cacheDir, keepRoot = true)
        deleteDirContents(context.externalCacheDir, keepRoot = true)
        deleteDirContents(context.getExternalFilesDir("apks"), keepRoot = true)
        deleteDirContents(File(context.cacheDir, "clone_stage"), keepRoot = false)
        deleteDirContents(File(context.cacheDir, "transfer_send_cache"), keepRoot = false)

        // Clean empty folders inside Downloads/DroidHub if present
        runCatching {
            val dhDownloads = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DroidHub")
            dhDownloads.listFiles()?.filter { it.isDirectory && it.listFiles().isNullOrEmpty() }?.forEach {
                if (it.delete()) removedEmptyDirs++
            }
        }

        val summary = "Freed ${formatBytes(freedBytes)} and removed $removedEmptyDirs empty folder${if (removedEmptyDirs == 1) "" else "s"}."
        if (notify) {
            val storageIntent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(
                context,
                8205,
                storageIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            postNotificationInternal(
                channelId = CHANNEL_DEFAULT,
                channelName = "Automation Updates",
                importance = NotificationManager.IMPORTANCE_DEFAULT,
                notifId = 8205,
                title = "Junk cleaner finished",
                text = "$summary Open storage settings to clear other apps' cache.",
                pendingIntent = pi,
                actionLabel = "Storage settings"
            )
        }
        return AutomationRunResult(AutomationRunStatus.DONE, summary)
    }

    private fun executeClearDroidHubCache(): AutomationRunResult {
        var freed = 0L
        context.cacheDir?.walkBottomUp()?.forEach { f ->
            if (f != context.cacheDir && f.isFile) {
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        return AutomationRunResult(AutomationRunStatus.DONE, "Cleared ${formatBytes(freed)} from DroidHub cache")
    }

    private suspend fun executeNotification(
        title: String,
        text: String,
        withSound: Boolean,
        ongoing: Boolean
    ): AutomationRunResult {
        if (isInsideQuietHours()) {
            return AutomationRunResult(AutomationRunStatus.DONE, "Suppressed during quiet hours")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return AutomationRunResult(AutomationRunStatus.NEEDS_PERMISSION, "Allow notifications to post alerts.")
        }
        val pi = PendingIntent.getActivity(
            context,
            8210,
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "automation")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        postNotificationInternal(
            channelId = if (withSound) CHANNEL_HIGH else CHANNEL_SILENT,
            channelName = if (withSound) "Automation Alerts" else "Automation Silent",
            importance = if (withSound) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW,
            notifId = (System.currentTimeMillis() % 100_000).toInt() + 8300,
            title = title,
            text = text,
            pendingIntent = pi,
            ongoing = ongoing
        )
        return AutomationRunResult(AutomationRunStatus.DONE, "Notification posted")
    }

    private fun executeFlashlight(state: String): AutomationRunResult = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camId = cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return AutomationRunResult(AutomationRunStatus.FAILED, "No flashlight available")
        val target = when (state) {
            "OFF" -> false
            "TOGGLE" -> !torchEnabledState
            else -> true
        }
        cm.setTorchMode(camId, target)
        torchEnabledState = target
        AutomationRunResult(AutomationRunStatus.DONE, if (target) "Flashlight turned on" else "Flashlight turned off")
    }.getOrElse {
        AutomationRunResult(AutomationRunStatus.FAILED, "Flashlight unavailable: ${it.localizedMessage}")
    }

    private fun executeOpenApp(packageName: String): AutomationRunResult {
        if (packageName.isBlank()) {
            return AutomationRunResult(AutomationRunStatus.FAILED, "No app selected to open")
        }
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return AutomationRunResult(AutomationRunStatus.FAILED, "App not installed")
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            AutomationRunResult(AutomationRunStatus.DONE, "Opened $packageName")
        }.getOrElse {
            AutomationRunResult(AutomationRunStatus.FAILED, "Couldn't open app: ${it.localizedMessage}")
        }
    }

    private fun executeLiveOverlay(enable: Boolean): AutomationRunResult {
        if (enable && !Settings.canDrawOverlays(context)) {
            return AutomationRunResult(AutomationRunStatus.NEEDS_PERMISSION, "Allow 'Display over other apps' for Live overlay.")
        }
        if (enable) LiveOverlayService.start(context) else LiveOverlayService.stop(context)
        return AutomationRunResult(AutomationRunStatus.DONE, if (enable) "Live overlay started" else "Live overlay stopped")
    }

    private fun executeLocalAdBlocker(enable: Boolean): AutomationRunResult {
        if (enable && VpnService.prepare(context) != null) {
            return AutomationRunResult(AutomationRunStatus.NEEDS_PERMISSION, "Approve local VPN in Ad & tracker blocker first.")
        }
        if (enable) LocalAdBlockVpnService.start(context) else LocalAdBlockVpnService.stop(context)
        return AutomationRunResult(AutomationRunStatus.DONE, if (enable) "Local ad blocker started" else "Local ad blocker stopped")
    }

    private fun executePlayOrSpeak(mode: String, text: String): AutomationRunResult {
        return if (mode == "SPEAK" && text.isNotBlank()) {
            runCatching {
                if (tts == null) {
                    tts = TextToSpeech(context) { status ->
                        if (status == TextToSpeech.SUCCESS) {
                            tts?.language = Locale.getDefault()
                            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "auto_${System.currentTimeMillis()}")
                        }
                    }
                } else {
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "auto_${System.currentTimeMillis()}")
                }
                AutomationRunResult(AutomationRunStatus.DONE, "Spoke \"$text\"")
            }.getOrElse { AutomationRunResult(AutomationRunStatus.FAILED, "TTS unavailable") }
        } else {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                RingtoneManager.getRingtone(context, uri)?.play()
                AutomationRunResult(AutomationRunStatus.DONE, "Played alert sound")
            }.getOrElse { AutomationRunResult(AutomationRunStatus.FAILED, "Couldn't play sound") }
        }
    }

    private fun executeOpenSettingsPanel(panel: String): AutomationRunResult {
        val (intent, label) = when (panel) {
            "BLUETOOTH" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth"
            "LOCATION" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "Location"
            "AIRPLANE" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS) to "Airplane mode"
            else -> (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)) to "Wi-Fi"
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        val pi = PendingIntent.getActivity(
            context,
            8220 + panel.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        postNotificationInternal(
            channelId = CHANNEL_HIGH,
            channelName = "Automation Alerts",
            importance = NotificationManager.IMPORTANCE_HIGH,
            notifId = 8220,
            title = "Tap to change $label",
            text = "Needs one tap from you — open $label settings.",
            pendingIntent = pi,
            actionLabel = "Open $label"
        )
        return AutomationRunResult(
            AutomationRunStatus.NEEDS_USER_TAP,
            if (opened) "Opened $label panel (Needs one tap from you)" else "Posted 1-tap notification to open $label"
        )
    }

    private suspend fun executeChainedAutomation(targetName: String, nextDepth: Int): AutomationRunResult {
        val target = automationDao.getAll()
            .filter { it.enabled }
            .map { AutomationSerializer.fromEntity(it) }
            .firstOrNull { it.name.equals(targetName.trim(), ignoreCase = true) }
            ?: return AutomationRunResult(AutomationRunStatus.FAILED, "Target automation \"$targetName\" not found")
        return executeRule(target, isManualTest = false, depth = nextDepth)
    }

    // =========================================================================
    // CONDITION EVALUATION
    // =========================================================================
    private fun allConditionsSatisfied(conditions: List<ConditionInstance>): Boolean {
        return conditions.all { cond ->
            val p = (AutomationRegistry.conditionById(cond.typeId)?.defaultParams ?: emptyMap()) + cond.params
            when (cond.typeId) {
                "cond_time_window" -> isWithinTimeWindow(p["start"] ?: "22:00", p["end"] ?: "07:00")
                "cond_days" -> {
                    val today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
                    val allowed = p["days"].orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                    allowed.isEmpty() || today in allowed
                }
                "cond_charging" -> {
                    val isChg = isCurrentlyCharging()
                    if (p["charging"] == "true") isChg else !isChg
                }
                "cond_battery" -> {
                    val pct = currentBatteryPct()
                    val thr = p["level"]?.toIntOrNull() ?: 50
                    if (p["op"] == "ABOVE") pct > thr else pct < thr
                }
                "cond_wifi" -> {
                    val onWifi = isWifiConnected()
                    if (p["connected"] == "false") !onWifi else onWifi
                }
                "cond_headphones" -> {
                    val plugged = areHeadphonesConnected()
                    if (p["connected"] == "false") !plugged else plugged
                }
                else -> true
            }
        }
    }

    private suspend fun isInsideQuietHours(): Boolean {
        val s = runCatching { preferencesRepository.settingsFlow.first() }.getOrNull() ?: return false
        if (!s.automationQuietHoursEnabled) return false
        return isWithinTimeWindow("${s.automationQuietStartHour}:00", "${s.automationQuietEndHour}:00")
    }

    private fun isWithinTimeWindow(startHHmm: String, endHHmm: String): Boolean {
        val now = Calendar.getInstance()
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val sMin = parseMinutes(startHHmm)
        val eMin = parseMinutes(endHHmm)
        return if (sMin <= eMin) nowMin in sMin..eMin else (nowMin >= sMin || nowMin <= eMin)
    }

    private fun parseMinutes(hhmm: String): Int {
        val parts = hhmm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return h * 60 + m
    }

    fun currentBatteryPct(): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val prop = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (prop in 0..100) return prop
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) (level * 100) / scale else 50
    }

    fun isCurrentlyCharging(): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    fun currentBatteryTempC(): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return tenths / 10f
    }

    fun currentFreeStoragePct(): Int = runCatching {
        val sf = StatFs(Environment.getDataDirectory().path)
        val total = sf.totalBytes.coerceAtLeast(1L)
        val avail = sf.availableBytes.coerceAtLeast(0L)
        ((avail * 100L) / total).toInt()
    }.getOrDefault(50)

    private fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun areHeadphonesConnected(): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    // =========================================================================
    // PERMISSION AUDIT
    // =========================================================================
    fun getMissingPermissionKeysForRule(rule: AutomationRule): List<String> {
        val needed = linkedSetOf<String>()
        rule.triggers.forEach { t ->
            AutomationRegistry.triggerById(t.typeId)?.requiredPermissions?.let { needed.addAll(it) }
        }
        rule.actions.forEach { a ->
            val spec = AutomationRegistry.actionById(a.typeId)
            if (a.typeId == "sound_mode" && a.params["mode"] != "SILENT") {
                // Vibrate/Normal doesn't strictly require DND access on most devices
            } else {
                spec?.requiredPermissions?.let { needed.addAll(it) }
            }
        }
        return needed.filter { !isPermissionGranted(it) }
    }

    fun auditAllPermissions(): List<AutomationPermissionItem> = listOf(
        AutomationPermissionItem(
            key = "NOTIFICATIONS",
            title = "Notifications",
            subtitle = "Show alerts, reminders, and 1-tap panels",
            granted = isPermissionGranted("NOTIFICATIONS")
        ),
        AutomationPermissionItem(
            key = "DND_ACCESS",
            title = "Do Not Disturb access",
            subtitle = "Needed for Silent mode and Do Not Disturb",
            granted = isPermissionGranted("DND_ACCESS")
        ),
        AutomationPermissionItem(
            key = "WRITE_SETTINGS",
            title = "Modify system settings",
            subtitle = "Needed to change screen brightness",
            granted = isPermissionGranted("WRITE_SETTINGS")
        ),
        AutomationPermissionItem(
            key = "EXACT_ALARM",
            title = "Alarms & reminders",
            subtitle = "Needed so time-based rules fire right on time",
            granted = isPermissionGranted("EXACT_ALARM")
        ),
        AutomationPermissionItem(
            key = "USAGE_STATS",
            title = "Usage access",
            subtitle = "Needed for 'App opened' automations",
            granted = isPermissionGranted("USAGE_STATS")
        ),
        AutomationPermissionItem(
            key = "OVERLAY",
            title = "Display over other apps",
            subtitle = "Needed for 'Auto-start live overlay'",
            granted = isPermissionGranted("OVERLAY")
        ),
        AutomationPermissionItem(
            key = "CALENDAR",
            title = "Calendar access",
            subtitle = "Needed for 'Meeting mode' calendar triggers",
            granted = isPermissionGranted("CALENDAR")
        ),
        AutomationPermissionItem(
            key = "BATTERY_OPT",
            title = "Unrestricted background battery",
            subtitle = "Helps rules run reliably when screen is off",
            granted = isPermissionGranted("BATTERY_OPT")
        )
    )

    fun isPermissionGranted(key: String): Boolean = when (key) {
        "NOTIFICATIONS" -> Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        "DND_ACCESS" -> (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
        "WRITE_SETTINGS" -> Settings.System.canWrite(context)
        "EXACT_ALARM" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else true
        "USAGE_STATS" -> runCatching {
            val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        "OVERLAY" -> Settings.canDrawOverlays(context)
        "CALENDAR" -> ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        "BATTERY_OPT" -> (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
        "WRITE_SECURE_SETTINGS" -> ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        else -> true
    }

    private fun postNotificationInternal(
        channelId: String,
        channelName: String,
        importance: Int,
        notifId: Int,
        title: String,
        text: String,
        pendingIntent: PendingIntent,
        actionLabel: String? = null,
        ongoing: Boolean = false
    ) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(NotificationChannel(channelId, channelName, importance))
            }
            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(!ongoing)
                .setOngoing(ongoing)
                .setContentIntent(pendingIntent)
            if (!actionLabel.isNullOrBlank()) {
                builder.addAction(0, actionLabel, pendingIntent)
            }
            nm.notify(notifId, builder.build())
        }
    }

    private fun mergeStatus(a: AutomationRunStatus, b: AutomationRunStatus): AutomationRunStatus {
        val rank = mapOf(
            AutomationRunStatus.DONE to 0,
            AutomationRunStatus.NEEDS_USER_TAP to 1,
            AutomationRunStatus.NEEDS_PERMISSION to 2,
            AutomationRunStatus.FAILED to 3
        )
        return if ((rank[b] ?: 0) > (rank[a] ?: 0)) b else a
    }

    companion object {
        private const val CHANNEL_HIGH = "a2z_auto_high"
        private const val CHANNEL_DEFAULT = "a2z_auto_default"
        private const val CHANNEL_SILENT = "a2z_auto_silent"
    }
}
