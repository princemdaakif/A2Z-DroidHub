package com.example.feature.tools.system

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ChargeGuardDao
import com.example.data.local.ChargeSessionDao
import com.example.data.local.HapticPatternDao
import com.example.data.local.HapticPatternEntity
import com.example.data.local.NotificationLogDao
import com.example.data.local.PerformanceSessionDao
import com.example.data.local.SoundProfileDao
import com.example.data.local.SoundProfileEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class InstalledAppBrief(
    val packageName: String,
    val label: String,
    val categoryName: String,
    val lastUpdatedMs: Long
)

@HiltViewModel
class SystemToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: SystemToolsPrefs,
    private val notifDao: NotificationLogDao,
    private val perfDao: PerformanceSessionDao,
    private val hapticDao: HapticPatternDao,
    private val soundProfileDao: SoundProfileDao,
    private val chargeSessionDao: ChargeSessionDao,
    private val chargeGuardDao: ChargeGuardDao
) : ViewModel() {

    val config: StateFlow<SystemToolsConfig> = prefs.tools
    val chargeGuardConfig: StateFlow<ChargeGuardConfig> = prefs.chargeGuard

    val notificationLogs = notifDao.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val blockedNotifCount = notifDao.observeBlockedCount()
        .catch { emit(0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val perfSessions = perfDao.observeRecent()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hapticPatterns = hapticDao.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val soundProfiles = soundProfileDao.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chargeSessions = chargeSessionDao.observeSessions()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chargeGuardEvents = chargeGuardDao.observeHistory()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _installedApps = MutableStateFlow<List<InstalledAppBrief>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppBrief>> = _installedApps.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        seedDefaultSoundProfiles()
        loadInstalledApps()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun updateConfig(transform: (SystemToolsConfig) -> SystemToolsConfig) {
        prefs.updateTools(transform)
    }

    private fun seedDefaultSoundProfiles() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (soundProfileDao.findByIdOrName("home") == null) {
                    soundProfileDao.upsertAll(
                        listOf(
                            SoundProfileEntity("home", "Home", "NORMAL", 70, 75, 85, 65),
                            SoundProfileEntity("work", "Work", "VIBRATE", 0, 35, 80, 0),
                            SoundProfileEntity("night", "Night", "SILENT", 0, 20, 90, 0)
                        )
                    )
                }
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val items = runCatching {
                val pm = context.packageManager
                val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = pm.queryIntentActivities(launchIntent, 0)
                resolved.mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg).ifBlank { pkg }
                    val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                    val pi = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
                    val cat = classifyApp(pkg, label, ai)
                    InstalledAppBrief(pkg, label, cat, pi?.lastUpdateTime ?: 0L)
                }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
            }.getOrDefault(emptyList())
            _installedApps.value = items
        }
    }

    private fun classifyApp(pkg: String, label: String, ai: ApplicationInfo?): String {
        val text = "$pkg $label".lowercase()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ai != null) {
            when (ai.category) {
                ApplicationInfo.CATEGORY_GAME -> return "Games"
                ApplicationInfo.CATEGORY_SOCIAL -> return "Social"
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return "Media"
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "Work"
                ApplicationInfo.CATEGORY_NEWS -> return "Media"
            }
        }
        return when {
            listOf("whatsapp", "telegram", "instagram", "facebook", "snapchat", "discord", "reddit", "signal", "twitter", "messenger").any { text.contains(it) } -> "Social"
            listOf("game", "pubg", "minecraft", "roblox", "chess", "clash", "genshin", "candy", "unity").any { text.contains(it) } -> "Games"
            listOf("bank", "pay", "wallet", "upi", "finance", "credit", "paypal", "gpay", "phonepe", "paytm").any { text.contains(it) } -> "Finance"
            listOf("youtube", "spotify", "music", "video", "camera", "gallery", "photo", "netflix", "vlc", "player").any { text.contains(it) } -> "Media"
            listOf("mail", "gmail", "docs", "sheet", "office", "slack", "teams", "zoom", "calendar", "drive", "meet", "notes").any { text.contains(it) } -> "Work"
            listOf("calc", "clock", "file", "settings", "browser", "chrome", "firefox", "tool", "droidhub", "vpn", "dns").any { text.contains(it) } -> "Tools"
            else -> "Other"
        }
    }

    fun deliverSummaryNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = com.example.core.flavor.PlatformBridge.deliverSummaryDigest(context, notifDao)
            _statusBanner.value = if (count > 0) "Delivered summary with $count notification(s)" else "No pending summary notifications right now"
        }
    }

    fun clearNotificationHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            notifDao.clearAll()
            _statusBanner.value = "Notification history cleared"
        }
    }

    fun clearPerformanceSessions() {
        viewModelScope.launch(Dispatchers.IO) {
            perfDao.clearAll()
            _statusBanner.value = "Performance session history cleared"
        }
    }

    fun saveHapticPattern(name: String, timingsCsv: String, amplitudesCsv: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            hapticDao.upsert(HapticPatternEntity(name = name.trim(), timingsCsv = timingsCsv, amplitudesCsv = amplitudesCsv))
            _statusBanner.value = "Saved haptic pattern \"$name\""
        }
    }

    fun deleteHapticPattern(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { hapticDao.deleteById(id) }
    }

    fun playHapticPattern(timingsCsv: String, amplitudesCsv: String) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() != true) {
            _statusBanner.value = "No vibration motor reported on this phone"
            return
        }
        val timings = timingsCsv.split(",").mapNotNull { it.trim().toLongOrNull()?.coerceIn(10L, 1500L) }.toLongArray()
        if (timings.isEmpty()) return
        val amps = amplitudesCsv.split(",").mapNotNull { it.trim().toIntOrNull()?.coerceIn(0, 255) }.toIntArray()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = if (amps.size == timings.size && vibrator.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(timings, amps, -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        }
    }

    fun saveSoundProfile(profile: SoundProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            soundProfileDao.upsert(profile)
            _statusBanner.value = "Saved sound profile \"${profile.name}\""
        }
    }

    fun applySoundProfile(profile: SoundProfileEntity) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            val ringer = when (profile.ringerMode) {
                "SILENT" -> AudioManager.RINGER_MODE_SILENT
                "VIBRATE" -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            am.ringerMode = ringer
            fun setPct(stream: Int, pct: Int) {
                val max = am.getStreamMaxVolume(stream)
                am.setStreamVolume(stream, ((pct.coerceIn(0, 100) / 100f) * max).toInt(), 0)
            }
            setPct(AudioManager.STREAM_MUSIC, profile.mediaPct)
            setPct(AudioManager.STREAM_ALARM, profile.alarmPct)
            if (ringer == AudioManager.RINGER_MODE_NORMAL) {
                setPct(AudioManager.STREAM_RING, profile.ringPct)
                setPct(AudioManager.STREAM_NOTIFICATION, profile.notificationPct)
            }
            _statusBanner.value = "Applied \"${profile.name}\" sound profile"
        }.onFailure {
            _statusBanner.value = "Do Not Disturb access is needed to switch ringer to Silent"
        }
    }
}
