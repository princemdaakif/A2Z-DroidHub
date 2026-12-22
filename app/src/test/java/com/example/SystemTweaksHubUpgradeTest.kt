package com.example

import com.example.feature.root.RootAccessState
import com.example.feature.root.RootEnvironmentInfo
import com.example.feature.shizuku.CommandRiskLevel
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.shizuku.SystemTweaksPolicy
import com.example.feature.shizuku.TweakPresetSpec
import com.example.feature.shizuku.UndoSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemTweaksHubUpgradeTest {

    @Test
    fun tweakPresets_haveUniqueIdsNonBlankCommandsAndSnapshotTargets() {
        val presets = TweakPresetSpec.entries
        assertEquals(4, presets.size)
        assertEquals(4, presets.map { it.id }.toSet().size)
        presets.forEach { preset ->
            assertTrue(preset.title.isNotBlank())
            assertTrue(preset.subtitle.isNotBlank())
            assertTrue(preset.commands.isNotEmpty())
            assertTrue(preset.commands.all { it.isNotBlank() })
            assertTrue(preset.snapshotTargets.isNotEmpty())
        }
    }

    @Test
    fun assessCommandRisk_classifiesSafeModerateAndElevatedCommands() {
        assertEquals(CommandRiskLevel.SAFE, SystemTweaksPolicy.assessCommandRisk("settings get global low_power"))
        assertFalse(SystemTweaksPolicy.requiresConfirmation(CommandRiskLevel.SAFE))

        assertEquals(CommandRiskLevel.MODERATE, SystemTweaksPolicy.assessCommandRisk("settings put global low_power 1"))
        assertEquals(CommandRiskLevel.MODERATE, SystemTweaksPolicy.assessCommandRisk("pm disable-user --user 0 com.example.bloat"))
        assertTrue(SystemTweaksPolicy.requiresConfirmation(CommandRiskLevel.MODERATE))

        assertEquals(CommandRiskLevel.ELEVATED, SystemTweaksPolicy.assessCommandRisk("pm uninstall --user 0 com.example.pkg"))
        assertEquals(CommandRiskLevel.ELEVATED, SystemTweaksPolicy.assessCommandRisk("resetprop ro.debuggable 1"))
        assertEquals(CommandRiskLevel.ELEVATED, SystemTweaksPolicy.assessCommandRisk("rm -rf /data/adb/tmp"))
        assertTrue(SystemTweaksPolicy.requiresConfirmation(CommandRiskLevel.ELEVATED))
    }

    @Test
    fun buildUndoCommandsFromSnapshot_generatesSafeRestoreCommandsAndSkipsCriticalPackages() {
        val snap = UndoSnapshot(
            key = "tweak_battery_pro",
            toolName = "System Tweaks",
            title = "Battery Saver Pro",
            timestampMs = 1_000L,
            items = linkedMapOf(
                "global:low_power" to "0",
                "global:animator_duration_scale" to "1.0",
                "secure:send_action_app_error" to "null",
                "pkg:com.example.bloat" to "enabled",
                "pkg:com.android.systemui" to "disabled",
                "unknown:bad" to "123"
            )
        )

        val cmds = SystemTweaksPolicy.buildUndoCommandsFromSnapshot(snap)
        assertEquals(
            listOf(
                "settings put global low_power 0",
                "settings put global animator_duration_scale 1.0",
                "settings delete secure send_action_app_error",
                "pm enable com.example.bloat"
            ),
            cmds
        )
    }

    @Test
    fun criticalSystemPackageGuard_protectsCoreOsShizukuRootAndDroidHub() {
        assertTrue(SystemTweaksPolicy.isCriticalSystemPackage("android"))
        assertTrue(SystemTweaksPolicy.isCriticalSystemPackage("com.android.systemui"))
        assertTrue(SystemTweaksPolicy.isCriticalSystemPackage("moe.shizuku.privileged.api"))
        assertTrue(SystemTweaksPolicy.isCriticalSystemPackage("com.topjohnwu.magisk"))
        assertTrue(SystemTweaksPolicy.isCriticalSystemPackage("com.deviceinfo.yfrxwb"))
        assertFalse(SystemTweaksPolicy.isCriticalSystemPackage("com.example.randomapp"))
    }

    @Test
    fun chargeGuardPolicy_clampsRangeAndAppliesHysteresis() {
        assertEquals(60, SystemTweaksPolicy.clampChargeLimitPercent(20))
        assertEquals(80, SystemTweaksPolicy.clampChargeLimitPercent(80))
        assertEquals(95, SystemTweaksPolicy.clampChargeLimitPercent(100))

        assertTrue(SystemTweaksPolicy.shouldStopCharging(batteryPercent = 80, limitPercent = 80, isPluggedOrCharging = true))
        assertFalse(SystemTweaksPolicy.shouldStopCharging(batteryPercent = 80, limitPercent = 80, isPluggedOrCharging = false))
        assertFalse(SystemTweaksPolicy.shouldStopCharging(batteryPercent = 79, limitPercent = 80, isPluggedOrCharging = true))

        assertTrue(SystemTweaksPolicy.shouldResumeCharging(batteryPercent = 75, limitPercent = 80))
        assertFalse(SystemTweaksPolicy.shouldResumeCharging(batteryPercent = 76, limitPercent = 80))
    }

    @Test
    fun evaluateReadinessChecklists_reflectAllShizukuAndRootStates() {
        assertEquals(listOf(false, false, false), SystemTweaksPolicy.evaluateShizukuReadiness(ShizukuStatus.NOT_INSTALLED).map { it.completed })
        assertEquals(listOf(true, false, false), SystemTweaksPolicy.evaluateShizukuReadiness(ShizukuStatus.NOT_RUNNING).map { it.completed })
        assertEquals(listOf(true, true, false), SystemTweaksPolicy.evaluateShizukuReadiness(ShizukuStatus.PERMISSION_REQUIRED).map { it.completed })
        assertEquals(listOf(true, true, true), SystemTweaksPolicy.evaluateShizukuReadiness(ShizukuStatus.READY).map { it.completed })

        val noRoot = RootEnvironmentInfo(accessState = RootAccessState.NOT_ROOTED)
        assertEquals(listOf(false, false, false), SystemTweaksPolicy.evaluateRootReadiness(noRoot).map { it.completed })

        val needsGrant = RootEnvironmentInfo(accessState = RootAccessState.ROOT_DETECTED_NEEDS_GRANT, managerName = "Magisk")
        assertEquals(listOf(true, false, false), SystemTweaksPolicy.evaluateRootReadiness(needsGrant).map { it.completed })

        val rootedWithZygisk = RootEnvironmentInfo(
            accessState = RootAccessState.ROOT_GRANTED,
            managerName = "KernelSU",
            uidZeroConfirmed = true,
            zygiskEnabled = true
        )
        assertEquals(listOf(true, true, true), SystemTweaksPolicy.evaluateRootReadiness(rootedWithZygisk).map { it.completed })
    }
}
