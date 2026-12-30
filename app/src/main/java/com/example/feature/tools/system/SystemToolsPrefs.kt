package com.example.feature.tools.system

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class ChargeGuardConfig(
    val enabled: Boolean = false,
    val targetPct: Int = 80,
    val resumePct: Int = 20,
    val lowResumeReminderEnabled: Boolean = false,
    val alarmSoundUri: String = "",
    val alarmVolumePct: Int = 90,
    val vibrateEnabled: Boolean = true,
    val acOnly: Boolean = false,
    val scheduleEnabled: Boolean = false,
    val scheduleStartHour: Int = 22,
    val scheduleEndHour: Int = 7,
    val scheduleDaysCsv: String = "1,2,3,4,5,6,7",
    val autoStartGuideShown: Boolean = false,
    val rootChargeStopEnabled: Boolean = false,
    val rootWarningAccepted: Boolean = false,
    val verifiedRootNodePath: String = "",
    val verifiedDisableValue: String = "",
    val verifiedEnableValue: String = "",
    val verifiedOriginalValue: String = "",
    val liveChargingNotifEnabled: Boolean = true,
    val lockScreenHudEnabled: Boolean = true,
    val autoOpenLockScreenHud: Boolean = true
)

@Immutable
data class SystemToolsConfig(
    // Focus & Well-being
    val focusDurationMin: Int = 25,
    val focusBlockedPackages: Set<String> = emptySet(),
    val focusAllowStarredCalls: Boolean = true,
    val flipToSilenceEnabled: Boolean = false,
    val flipToSilenceMode: String = "DND", // DND or SILENT
    val drivingModeEnabled: Boolean = false,
    val drivingBtDeviceName: String = "",
    val drivingAutoReplyEnabled: Boolean = false,
    val drivingAutoReplyMessage: String = "I'm driving, I'll reply later",
    val drivingActivityRecognitionEnabled: Boolean = false,
    val windDownEnabled: Boolean = false,
    val windDownStartHour: Int = 22,
    val windDownStartMin: Int = 30,
    val windDownEndHour: Int = 7,
    val windDownEndMin: Int = 0,
    val windDownBrightnessPct: Int = 15,
    val windDownWarmth: Float = 0.35f,
    val windDownEnableDnd: Boolean = true,
    // Gaming & Performance
    val gameBoosterEnabled: Boolean = false,
    val gamePackages: Set<String> = emptySet(),
    val gameBoosterAutoDnd: Boolean = true,
    val gameBoosterShowOverlay: Boolean = true,
    val gameBoosterShowQuickPanel: Boolean = true,
    // Side Tools & Gestures
    val edgePanelEnabled: Boolean = false,
    val edgePanelSide: String = "RIGHT",
    val edgePanelHeightDp: Int = 120,
    val edgePanelYOffsetPct: Int = 40,
    val edgePanelFavoriteApps: Set<String> = emptySet(),
    val edgePanelFavoriteTools: Set<String> = setOf("charge_guard", "focus_mode", "flashlight", "clipboard"),
    val assistiveButtonEnabled: Boolean = false,
    val assistiveButtonSizeDp: Int = 52,
    val assistiveButtonAlpha: Float = 0.85f,
    val gestureShortcutsEnabled: Boolean = false,
    val shakeForTorchEnabled: Boolean = false,
    val shakeSensitivity: Float = 0.6f,
    val backTapEnabled: Boolean = false,
    val backTapToolId: String = "flashlight",
    val backTapSensitivity: Float = 0.6f,
    // Notifications
    val notifHistoryEnabled: Boolean = false,
    val notifHistoryRetentionDays: Int = 7,
    val notifHistoryExcludedPackages: Set<String> = emptySet(),
    val notifSummaryEnabled: Boolean = false,
    val notifSummaryPackages: Set<String> = emptySet(),
    val notifSummaryHoursCsv: String = "12,19",
    val notifBlockerEnabled: Boolean = false,
    val notifBlockerMutedPackages: Set<String> = emptySet(),
    val notifBlockerKeywordsCsv: String = "",
    // Display & Comfort
    val eyeComfortMode: String = "WARM", // WARM, SEPIA, GRAYSCALE
    val eyeComfortScheduleEnabled: Boolean = false,
    val eyeComfortStartHour: Int = 21,
    val eyeComfortEndHour: Int = 7,
    val eyeComfortReadingPackages: Set<String> = emptySet(),
    val aodClockStyle: String = "DIGITAL", // DIGITAL, MINIMAL, LARGE
    val aodBrightnessPct: Int = 25,
    val aodBurnInShift: Boolean = true,
    val aodShowNotifCount: Boolean = true,
    val chargingAnimEnabled: Boolean = false,
    val chargingAnimStyle: String = "PULSE_RING", // PULSE_RING, WAVE, MINIMAL
    val chargingAnimDurationSec: Int = 5,
    // Capture & Media
    val recorderQuality: String = "1080P", // 720P, 1080P
    val recorderMicEnabled: Boolean = true,
    val recorderInternalAudioEnabled: Boolean = false,
    val recorderCountdownSec: Int = 3,
    // Safety & Personal
    val sosContactsCsv: String = "",
    val sosCallNumber: String = "",
    val sosCountdownSec: Int = 5,
    val findByRingEnabled: Boolean = false,
    val findByRingTriggerWord: String = "RINGNOW",
    val findByRingTrustedNumbersCsv: String = "",
    val vaultFakeCalculatorEnabled: Boolean = false,
    val vaultIntruderLogEnabled: Boolean = false,
    val lostPhoneOwnerName: String = "",
    val lostPhoneBackupNumber: String = "",
    val lostPhoneShowOnFilter: Boolean = false,
    // Smart Habits
    val clipboardAutoCleanMinutes: Int = 0, // 0 = off, 15, 60, 1440
    val smartOvernightReminderEnabled: Boolean = false,
    val smartOvernightHour: Int = 23,
    val smartFullOverOneHourAlert: Boolean = false
)

@Singleton
class SystemToolsPrefs @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("a2z_system_tools_prefs", Context.MODE_PRIVATE)

    private val _chargeGuard = MutableStateFlow(readChargeGuard())
    val chargeGuard: StateFlow<ChargeGuardConfig> = _chargeGuard.asStateFlow()

    private val _tools = MutableStateFlow(readTools())
    val tools: StateFlow<SystemToolsConfig> = _tools.asStateFlow()

    fun getChargeGuardSnapshot(): ChargeGuardConfig = readChargeGuard()
    fun getToolsSnapshot(): SystemToolsConfig = readTools()

    fun updateChargeGuard(transform: (ChargeGuardConfig) -> ChargeGuardConfig) {
        val next = transform(_chargeGuard.value)
        saveChargeGuard(next)
        _chargeGuard.value = next
    }

    fun updateTools(transform: (SystemToolsConfig) -> SystemToolsConfig) {
        val next = transform(_tools.value)
        saveTools(next)
        _tools.value = next
    }

    private fun readChargeGuard(): ChargeGuardConfig = ChargeGuardConfig(
        enabled = prefs.getBoolean("cg_enabled", false),
        targetPct = prefs.getInt("cg_target", 80).coerceIn(50, 100),
        resumePct = prefs.getInt("cg_resume", 20).coerceIn(10, 90),
        lowResumeReminderEnabled = prefs.getBoolean("cg_low_rem", false),
        alarmSoundUri = prefs.getString("cg_sound_uri", "").orEmpty(),
        alarmVolumePct = prefs.getInt("cg_volume", 90).coerceIn(10, 100),
        vibrateEnabled = prefs.getBoolean("cg_vibrate", true),
        acOnly = prefs.getBoolean("cg_ac_only", false),
        scheduleEnabled = prefs.getBoolean("cg_sched_on", false),
        scheduleStartHour = prefs.getInt("cg_sched_start", 22),
        scheduleEndHour = prefs.getInt("cg_sched_end", 7),
        scheduleDaysCsv = prefs.getString("cg_sched_days", "1,2,3,4,5,6,7").orEmpty(),
        autoStartGuideShown = prefs.getBoolean("cg_autostart_shown", false),
        rootChargeStopEnabled = prefs.getBoolean("cg_root_on", false),
        rootWarningAccepted = prefs.getBoolean("cg_root_warn_ok", false),
        verifiedRootNodePath = prefs.getString("cg_root_node", "").orEmpty(),
        verifiedDisableValue = prefs.getString("cg_root_dis", "").orEmpty(),
        verifiedEnableValue = prefs.getString("cg_root_en", "").orEmpty(),
        verifiedOriginalValue = prefs.getString("cg_root_orig", "").orEmpty(),
        liveChargingNotifEnabled = prefs.getBoolean("cg_live_notif_on", true),
        lockScreenHudEnabled = prefs.getBoolean("cg_lock_hud_on", true),
        autoOpenLockScreenHud = prefs.getBoolean("cg_lock_hud_auto", true)
    )

    private fun saveChargeGuard(c: ChargeGuardConfig) {
        prefs.edit()
            .putBoolean("cg_enabled", c.enabled)
            .putInt("cg_target", c.targetPct)
            .putInt("cg_resume", c.resumePct)
            .putBoolean("cg_low_rem", c.lowResumeReminderEnabled)
            .putString("cg_sound_uri", c.alarmSoundUri)
            .putInt("cg_volume", c.alarmVolumePct)
            .putBoolean("cg_vibrate", c.vibrateEnabled)
            .putBoolean("cg_ac_only", c.acOnly)
            .putBoolean("cg_sched_on", c.scheduleEnabled)
            .putInt("cg_sched_start", c.scheduleStartHour)
            .putInt("cg_sched_end", c.scheduleEndHour)
            .putString("cg_sched_days", c.scheduleDaysCsv)
            .putBoolean("cg_autostart_shown", c.autoStartGuideShown)
            .putBoolean("cg_root_on", c.rootChargeStopEnabled)
            .putBoolean("cg_root_warn_ok", c.rootWarningAccepted)
            .putString("cg_root_node", c.verifiedRootNodePath)
            .putString("cg_root_dis", c.verifiedDisableValue)
            .putString("cg_root_en", c.verifiedEnableValue)
            .putString("cg_root_orig", c.verifiedOriginalValue)
            .putBoolean("cg_live_notif_on", c.liveChargingNotifEnabled)
            .putBoolean("cg_lock_hud_on", c.lockScreenHudEnabled)
            .putBoolean("cg_lock_hud_auto", c.autoOpenLockScreenHud)
            .apply()
    }

    private fun readTools(): SystemToolsConfig = SystemToolsConfig(
        focusDurationMin = prefs.getInt("st_focus_min", 25),
        focusBlockedPackages = prefs.getStringSet("st_focus_pkgs", emptySet()).orEmpty().toSet(),
        focusAllowStarredCalls = prefs.getBoolean("st_focus_starred", true),
        flipToSilenceEnabled = prefs.getBoolean("st_flip_on", false),
        flipToSilenceMode = prefs.getString("st_flip_mode", "DND").orEmpty(),
        drivingModeEnabled = prefs.getBoolean("st_drive_on", false),
        drivingBtDeviceName = prefs.getString("st_drive_bt", "").orEmpty(),
        drivingAutoReplyEnabled = prefs.getBoolean("st_drive_sms", false),
        drivingAutoReplyMessage = prefs.getString("st_drive_msg", "I'm driving, I'll reply later").orEmpty(),
        drivingActivityRecognitionEnabled = prefs.getBoolean("st_drive_ar", false),
        windDownEnabled = prefs.getBoolean("st_wind_on", false),
        windDownStartHour = prefs.getInt("st_wind_sh", 22),
        windDownStartMin = prefs.getInt("st_wind_sm", 30),
        windDownEndHour = prefs.getInt("st_wind_eh", 7),
        windDownEndMin = prefs.getInt("st_wind_em", 0),
        windDownBrightnessPct = prefs.getInt("st_wind_br", 15),
        windDownWarmth = prefs.getFloat("st_wind_warm", 0.35f),
        windDownEnableDnd = prefs.getBoolean("st_wind_dnd", true),
        gameBoosterEnabled = prefs.getBoolean("st_game_on", false),
        gamePackages = prefs.getStringSet("st_game_pkgs", emptySet()).orEmpty().toSet(),
        gameBoosterAutoDnd = prefs.getBoolean("st_game_dnd", true),
        gameBoosterShowOverlay = prefs.getBoolean("st_game_ov", true),
        gameBoosterShowQuickPanel = prefs.getBoolean("st_game_qp", true),
        edgePanelEnabled = prefs.getBoolean("st_edge_on", false),
        edgePanelSide = prefs.getString("st_edge_side", "RIGHT").orEmpty(),
        edgePanelHeightDp = prefs.getInt("st_edge_h", 120),
        edgePanelYOffsetPct = prefs.getInt("st_edge_y", 40),
        edgePanelFavoriteApps = prefs.getStringSet("st_edge_apps", emptySet()).orEmpty().toSet(),
        edgePanelFavoriteTools = prefs.getStringSet("st_edge_tools", setOf("charge_guard", "focus_mode", "flashlight", "clipboard")).orEmpty().toSet(),
        assistiveButtonEnabled = prefs.getBoolean("st_assist_on", false),
        assistiveButtonSizeDp = prefs.getInt("st_assist_sz", 52),
        assistiveButtonAlpha = prefs.getFloat("st_assist_al", 0.85f),
        gestureShortcutsEnabled = prefs.getBoolean("st_gest_on", false),
        shakeForTorchEnabled = prefs.getBoolean("st_shake_torch", false),
        shakeSensitivity = prefs.getFloat("st_shake_sens", 0.6f),
        backTapEnabled = prefs.getBoolean("st_btap_on", false),
        backTapToolId = prefs.getString("st_btap_tool", "flashlight").orEmpty(),
        backTapSensitivity = prefs.getFloat("st_btap_sens", 0.6f),
        notifHistoryEnabled = prefs.getBoolean("st_nh_on", false),
        notifHistoryRetentionDays = prefs.getInt("st_nh_days", 7),
        notifHistoryExcludedPackages = prefs.getStringSet("st_nh_excl", emptySet()).orEmpty().toSet(),
        notifSummaryEnabled = prefs.getBoolean("st_ns_on", false),
        notifSummaryPackages = prefs.getStringSet("st_ns_pkgs", emptySet()).orEmpty().toSet(),
        notifSummaryHoursCsv = prefs.getString("st_ns_hrs", "12,19").orEmpty(),
        notifBlockerEnabled = prefs.getBoolean("st_nb_on", false),
        notifBlockerMutedPackages = prefs.getStringSet("st_nb_pkgs", emptySet()).orEmpty().toSet(),
        notifBlockerKeywordsCsv = prefs.getString("st_nb_kw", "").orEmpty(),
        eyeComfortMode = prefs.getString("st_eye_mode", "WARM").orEmpty(),
        eyeComfortScheduleEnabled = prefs.getBoolean("st_eye_sched", false),
        eyeComfortStartHour = prefs.getInt("st_eye_sh", 21),
        eyeComfortEndHour = prefs.getInt("st_eye_eh", 7),
        eyeComfortReadingPackages = prefs.getStringSet("st_eye_read", emptySet()).orEmpty().toSet(),
        aodClockStyle = prefs.getString("st_aod_style", "DIGITAL").orEmpty(),
        aodBrightnessPct = prefs.getInt("st_aod_br", 25),
        aodBurnInShift = prefs.getBoolean("st_aod_shift", true),
        aodShowNotifCount = prefs.getBoolean("st_aod_notif", true),
        chargingAnimEnabled = prefs.getBoolean("st_canim_on", false),
        chargingAnimStyle = prefs.getString("st_canim_style", "PULSE_RING").orEmpty(),
        chargingAnimDurationSec = prefs.getInt("st_canim_dur", 5),
        recorderQuality = prefs.getString("st_rec_q", "1080P").orEmpty(),
        recorderMicEnabled = prefs.getBoolean("st_rec_mic", true),
        recorderInternalAudioEnabled = prefs.getBoolean("st_rec_int", false),
        recorderCountdownSec = prefs.getInt("st_rec_cd", 3),
        sosContactsCsv = prefs.getString("st_sos_contacts", "").orEmpty(),
        sosCallNumber = prefs.getString("st_sos_call", "").orEmpty(),
        sosCountdownSec = prefs.getInt("st_sos_cd", 5),
        findByRingEnabled = prefs.getBoolean("st_fbr_on", false),
        findByRingTriggerWord = prefs.getString("st_fbr_word", "RINGNOW").orEmpty(),
        findByRingTrustedNumbersCsv = prefs.getString("st_fbr_nums", "").orEmpty(),
        vaultFakeCalculatorEnabled = prefs.getBoolean("st_vault_calc", false),
        vaultIntruderLogEnabled = prefs.getBoolean("st_vault_intruder", false),
        lostPhoneOwnerName = prefs.getString("st_lp_name", "").orEmpty(),
        lostPhoneBackupNumber = prefs.getString("st_lp_num", "").orEmpty(),
        lostPhoneShowOnFilter = prefs.getBoolean("st_lp_filter", false),
        clipboardAutoCleanMinutes = prefs.getInt("st_clip_clean", 0),
        smartOvernightReminderEnabled = prefs.getBoolean("st_scr_night", false),
        smartOvernightHour = prefs.getInt("st_scr_hr", 23),
        smartFullOverOneHourAlert = prefs.getBoolean("st_scr_full1h", false)
    )

    private fun saveTools(t: SystemToolsConfig) {
        prefs.edit()
            .putInt("st_focus_min", t.focusDurationMin)
            .putStringSet("st_focus_pkgs", t.focusBlockedPackages)
            .putBoolean("st_focus_starred", t.focusAllowStarredCalls)
            .putBoolean("st_flip_on", t.flipToSilenceEnabled)
            .putString("st_flip_mode", t.flipToSilenceMode)
            .putBoolean("st_drive_on", t.drivingModeEnabled)
            .putString("st_drive_bt", t.drivingBtDeviceName)
            .putBoolean("st_drive_sms", t.drivingAutoReplyEnabled)
            .putString("st_drive_msg", t.drivingAutoReplyMessage)
            .putBoolean("st_drive_ar", t.drivingActivityRecognitionEnabled)
            .putBoolean("st_wind_on", t.windDownEnabled)
            .putInt("st_wind_sh", t.windDownStartHour)
            .putInt("st_wind_sm", t.windDownStartMin)
            .putInt("st_wind_eh", t.windDownEndHour)
            .putInt("st_wind_em", t.windDownEndMin)
            .putInt("st_wind_br", t.windDownBrightnessPct)
            .putFloat("st_wind_warm", t.windDownWarmth)
            .putBoolean("st_wind_dnd", t.windDownEnableDnd)
            .putBoolean("st_game_on", t.gameBoosterEnabled)
            .putStringSet("st_game_pkgs", t.gamePackages)
            .putBoolean("st_game_dnd", t.gameBoosterAutoDnd)
            .putBoolean("st_game_ov", t.gameBoosterShowOverlay)
            .putBoolean("st_game_qp", t.gameBoosterShowQuickPanel)
            .putBoolean("st_edge_on", t.edgePanelEnabled)
            .putString("st_edge_side", t.edgePanelSide)
            .putInt("st_edge_h", t.edgePanelHeightDp)
            .putInt("st_edge_y", t.edgePanelYOffsetPct)
            .putStringSet("st_edge_apps", t.edgePanelFavoriteApps)
            .putStringSet("st_edge_tools", t.edgePanelFavoriteTools)
            .putBoolean("st_assist_on", t.assistiveButtonEnabled)
            .putInt("st_assist_sz", t.assistiveButtonSizeDp)
            .putFloat("st_assist_al", t.assistiveButtonAlpha)
            .putBoolean("st_gest_on", t.gestureShortcutsEnabled)
            .putBoolean("st_shake_torch", t.shakeForTorchEnabled)
            .putFloat("st_shake_sens", t.shakeSensitivity)
            .putBoolean("st_btap_on", t.backTapEnabled)
            .putString("st_btap_tool", t.backTapToolId)
            .putFloat("st_btap_sens", t.backTapSensitivity)
            .putBoolean("st_nh_on", t.notifHistoryEnabled)
            .putInt("st_nh_days", t.notifHistoryRetentionDays)
            .putStringSet("st_nh_excl", t.notifHistoryExcludedPackages)
            .putBoolean("st_ns_on", t.notifSummaryEnabled)
            .putStringSet("st_ns_pkgs", t.notifSummaryPackages)
            .putString("st_ns_hrs", t.notifSummaryHoursCsv)
            .putBoolean("st_nb_on", t.notifBlockerEnabled)
            .putStringSet("st_nb_pkgs", t.notifBlockerMutedPackages)
            .putString("st_nb_kw", t.notifBlockerKeywordsCsv)
            .putString("st_eye_mode", t.eyeComfortMode)
            .putBoolean("st_eye_sched", t.eyeComfortScheduleEnabled)
            .putInt("st_eye_sh", t.eyeComfortStartHour)
            .putInt("st_eye_eh", t.eyeComfortEndHour)
            .putStringSet("st_eye_read", t.eyeComfortReadingPackages)
            .putString("st_aod_style", t.aodClockStyle)
            .putInt("st_aod_br", t.aodBrightnessPct)
            .putBoolean("st_aod_shift", t.aodBurnInShift)
            .putBoolean("st_aod_notif", t.aodShowNotifCount)
            .putBoolean("st_canim_on", t.chargingAnimEnabled)
            .putString("st_canim_style", t.chargingAnimStyle)
            .putInt("st_canim_dur", t.chargingAnimDurationSec)
            .putString("st_rec_q", t.recorderQuality)
            .putBoolean("st_rec_mic", t.recorderMicEnabled)
            .putBoolean("st_rec_int", t.recorderInternalAudioEnabled)
            .putInt("st_rec_cd", t.recorderCountdownSec)
            .putString("st_sos_contacts", t.sosContactsCsv)
            .putString("st_sos_call", t.sosCallNumber)
            .putInt("st_sos_cd", t.sosCountdownSec)
            .putBoolean("st_fbr_on", t.findByRingEnabled)
            .putString("st_fbr_word", t.findByRingTriggerWord)
            .putString("st_fbr_nums", t.findByRingTrustedNumbersCsv)
            .putBoolean("st_vault_calc", t.vaultFakeCalculatorEnabled)
            .putBoolean("st_vault_intruder", t.vaultIntruderLogEnabled)
            .putString("st_lp_name", t.lostPhoneOwnerName)
            .putString("st_lp_num", t.lostPhoneBackupNumber)
            .putBoolean("st_lp_filter", t.lostPhoneShowOnFilter)
            .putInt("st_clip_clean", t.clipboardAutoCleanMinutes)
            .putBoolean("st_scr_night", t.smartOvernightReminderEnabled)
            .putInt("st_scr_hr", t.smartOvernightHour)
            .putBoolean("st_scr_full1h", t.smartFullOverOneHourAlert)
            .apply()
    }
}
