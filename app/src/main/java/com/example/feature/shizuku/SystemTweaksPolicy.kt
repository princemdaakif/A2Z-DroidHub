package com.example.feature.shizuku

import com.example.feature.root.RootAccessState
import com.example.feature.root.RootEnvironmentInfo
import java.util.Locale

enum class TweakCategory(val label: String) {
    BATTERY("Battery"),
    PERFORMANCE("Performance"),
    PRIVACY("Privacy"),
    RESTORE("Restore")
}

enum class CommandRiskLevel(val label: String) {
    SAFE("Safe"),
    MODERATE("Snapshot + Confirm"),
    ELEVATED("High Risk")
}

data class SettingTarget(
    val namespace: String, // "global", "system", "secure"
    val key: String
)

enum class TweakPresetSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: TweakCategory,
    val riskLevel: CommandRiskLevel,
    val commands: List<String>,
    val snapshotTargets: List<SettingTarget>
) {
    BATTERY_SAVER_PRO(
        id = "tweak_battery_pro",
        title = "Battery Saver Pro",
        subtitle = "Activates deep Doze idle tuning, trims animations to 0.5x, and lowers power overhead.",
        category = TweakCategory.BATTERY,
        riskLevel = CommandRiskLevel.MODERATE,
        commands = listOf(
            "settings put global low_power 1",
            "settings put global window_animation_scale 0.5",
            "settings put global transition_animation_scale 0.5",
            "settings put global animator_duration_scale 0.5",
            "dumpsys deviceidle force-idle"
        ),
        snapshotTargets = listOf(
            SettingTarget("global", "low_power"),
            SettingTarget("global", "window_animation_scale"),
            SettingTarget("global", "transition_animation_scale"),
            SettingTarget("global", "animator_duration_scale")
        )
    ),
    SMOOTH_PERFORMANCE(
        id = "tweak_smooth_perf",
        title = "Smooth Performance",
        subtitle = "Snappier 0.5x UI transitions and clears low-power throttling while keeping adaptive battery intact.",
        category = TweakCategory.PERFORMANCE,
        riskLevel = CommandRiskLevel.MODERATE,
        commands = listOf(
            "settings put global low_power 0",
            "settings put global window_animation_scale 0.5",
            "settings put global transition_animation_scale 0.5",
            "settings put global animator_duration_scale 0.5"
        ),
        snapshotTargets = listOf(
            SettingTarget("global", "low_power"),
            SettingTarget("global", "window_animation_scale"),
            SettingTarget("global", "transition_animation_scale"),
            SettingTarget("global", "animator_duration_scale")
        )
    ),
    PRIVACY_LOCKDOWN(
        id = "tweak_privacy_lockdown",
        title = "Privacy Lockdown",
        subtitle = "Disables personalized ad ID/diagnostics upload flags and tightens background location scanning.",
        category = TweakCategory.PRIVACY,
        riskLevel = CommandRiskLevel.MODERATE,
        commands = listOf(
            "settings put global ble_scan_always_enabled 0",
            "settings put global wifi_scan_always_enabled 0",
            "settings put secure send_action_app_error 0",
            "settings put global upload_apk_enable 0"
        ),
        snapshotTargets = listOf(
            SettingTarget("global", "ble_scan_always_enabled"),
            SettingTarget("global", "wifi_scan_always_enabled"),
            SettingTarget("secure", "send_action_app_error"),
            SettingTarget("global", "upload_apk_enable")
        )
    ),
    STOCK_RESTORE(
        id = "tweak_stock_restore",
        title = "Balanced Stock Defaults",
        subtitle = "Restores standard 1.0x animations, clears forced low-power, and re-enables stock idle behavior.",
        category = TweakCategory.RESTORE,
        riskLevel = CommandRiskLevel.SAFE,
        commands = listOf(
            "settings put global low_power 0",
            "settings put global window_animation_scale 1.0",
            "settings put global transition_animation_scale 1.0",
            "settings put global animator_duration_scale 1.0",
            "dumpsys deviceidle unforce"
        ),
        snapshotTargets = listOf(
            SettingTarget("global", "low_power"),
            SettingTarget("global", "window_animation_scale"),
            SettingTarget("global", "transition_animation_scale"),
            SettingTarget("global", "animator_duration_scale")
        )
    )
}

data class ReadinessStep(
    val title: String,
    val detail: String,
    val completed: Boolean
)

object SystemTweaksPolicy {
    const val MIN_CHARGE_LIMIT = 60
    const val MAX_CHARGE_LIMIT = 95
    const val CHARGE_RESUME_HYSTERESIS = 5

    private val criticalPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.shell",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "moe.shizuku.privileged.api",
        "com.topjohnwu.magisk",
        "io.github.vvb2060.magisk",
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "me.bmax.apatch",
        "com.deviceinfo.yfrxwb"
    )

    private val elevatedTokens = listOf(
        "rm ",
        "pm uninstall",
        "resetprop",
        "setprop",
        "dd ",
        "mkfs",
        "reboot",
        "magisk --remove-modules",
        "/system/",
        "/vendor/"
    )

    private val moderateTokens = listOf(
        "settings put",
        "settings delete",
        "pm disable",
        "pm hide",
        "pm suspend",
        "cmd appops",
        "cmd netpolicy",
        "dumpsys deviceidle",
        "am force-stop"
    )

    fun isCriticalSystemPackage(packageName: String): Boolean {
        val clean = packageName.trim().lowercase(Locale.US)
        return clean in criticalPackages
    }

    fun clampChargeLimitPercent(percent: Int): Int =
        percent.coerceIn(MIN_CHARGE_LIMIT, MAX_CHARGE_LIMIT)

    fun shouldStopCharging(batteryPercent: Int, limitPercent: Int, isPluggedOrCharging: Boolean): Boolean {
        if (!isPluggedOrCharging) return false
        val clamped = clampChargeLimitPercent(limitPercent)
        return batteryPercent >= clamped
    }

    fun shouldResumeCharging(batteryPercent: Int, limitPercent: Int): Boolean {
        val clamped = clampChargeLimitPercent(limitPercent)
        return batteryPercent <= (clamped - CHARGE_RESUME_HYSTERESIS)
    }

    fun assessCommandRisk(command: String): CommandRiskLevel {
        val lower = command.trim().lowercase(Locale.US)
        if (lower.isEmpty()) return CommandRiskLevel.SAFE
        if (elevatedTokens.any { lower.contains(it) }) return CommandRiskLevel.ELEVATED
        if (moderateTokens.any { lower.contains(it) }) return CommandRiskLevel.MODERATE
        return CommandRiskLevel.SAFE
    }

    fun requiresConfirmation(riskLevel: CommandRiskLevel): Boolean =
        riskLevel != CommandRiskLevel.SAFE

    /**
     * Generates deterministic shell restore commands from an [UndoSnapshot].
     * Supports keys formatted as:
     * - `"global:key"`, `"system:key"`, `"secure:key"` -> `settings put` / `settings delete` (when value was `null` or blank)
     * - `"pkg:com.example"` -> `pm enable` (when value is `"enabled"`) or `pm disable-user --user 0` (when `"disabled"`)
     */
    fun buildUndoCommandsFromSnapshot(snapshot: UndoSnapshot): List<String> {
        val commands = mutableListOf<String>()
        snapshot.items.forEach { (rawKey, rawVal) ->
            val key = rawKey.trim()
            val value = rawVal.trim()
            when {
                key.startsWith("global:") || key.startsWith("system:") || key.startsWith("secure:") -> {
                    val ns = key.substringBefore(':')
                    val settingKey = key.substringAfter(':').replace(Regex("[^a-zA-Z0-9_.]"), "")
                    if (settingKey.isNotEmpty()) {
                        if (value.isEmpty() || value.equals("null", ignoreCase = true)) {
                            commands += "settings delete $ns $settingKey"
                        } else {
                            val safeVal = value.replace(Regex("[^a-zA-Z0-9._-]"), "")
                            if (safeVal.isNotEmpty()) {
                                commands += "settings put $ns $settingKey $safeVal"
                            }
                        }
                    }
                }
                key.startsWith("pkg:") -> {
                    val pkg = key.substringAfter("pkg:").replace(Regex("[^a-zA-Z0-9._]"), "")
                    if (pkg.isNotEmpty() && !isCriticalSystemPackage(pkg)) {
                        when (value.lowercase(Locale.US)) {
                            "enabled" -> commands += "pm enable $pkg"
                            "disabled" -> commands += "pm disable-user --user 0 $pkg"
                        }
                    }
                }
            }
        }
        return commands
    }

    fun evaluateShizukuReadiness(status: ShizukuStatus): List<ReadinessStep> {
        val installed = status != ShizukuStatus.NOT_INSTALLED
        val running = status == ShizukuStatus.PERMISSION_REQUIRED || status == ShizukuStatus.READY
        val authorized = status == ShizukuStatus.READY
        return listOf(
            ReadinessStep(
                title = "1. Install Shizuku App",
                detail = if (installed) "Shizuku package detected on device." else "Install Shizuku from official GitHub or Play Store.",
                completed = installed
            ),
            ReadinessStep(
                title = "2. Start via Wireless Debugging",
                detail = if (running) "Shizuku binder daemon is running." else "Enable Wireless Debugging in Developer Options and pair Shizuku.",
                completed = running
            ),
            ReadinessStep(
                title = "3. Authorize A2Z DroidHub",
                detail = if (authorized) "Privileged shell permission granted." else "Tap Grant Shizuku to approve shell access.",
                completed = authorized
            )
        )
    }

    fun evaluateRootReadiness(env: RootEnvironmentInfo): List<ReadinessStep> {
        val detected = env.isDetectedOrGranted
        val granted = env.accessState == RootAccessState.ROOT_GRANTED && env.uidZeroConfirmed
        val addonsReady = granted && (env.zygiskEnabled == true || env.lsposedInstalled)
        return listOf(
            ReadinessStep(
                title = "1. Root Manager / Binary",
                detail = if (detected) env.summaryLabel else "No Magisk, KernelSU, or APatch installation found.",
                completed = detected
            ),
            ReadinessStep(
                title = "2. Superuser Grant (uid=0)",
                detail = if (granted) "Interactive root shell verified (${env.selinuxMode})." else "Approve superuser prompt in your Root Manager app.",
                completed = granted
            ),
            ReadinessStep(
                title = "3. Zygisk & Module Stack",
                detail = if (addonsReady) "Zygisk/LSPosed environment active." else "Optional: enable Zygisk or LSPosed for system modules.",
                completed = addonsReady
            )
        )
    }
}
