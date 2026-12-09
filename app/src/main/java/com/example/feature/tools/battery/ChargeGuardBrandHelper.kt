package com.example.feature.tools.battery

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings

data class BuiltInChargeLimitGuide(
    val title: String,
    val steps: String,
    val note: String,
    val autoStartSteps: String,
    val candidateIntents: List<Intent>
)

/**
 * Helper for detecting the phone manufacturer and opening the phone's built-in
 * battery protection / charge limit screen safely with strict fallback order.
 * Brand names are ONLY used inside user help text explaining where a system menu lives.
 */
object ChargeGuardBrandHelper {

    fun buildGuide(): BuiltInChargeLimitGuide {
        val mfg = Build.MANUFACTURER.orEmpty().lowercase()
        val note = "Menu names can differ by phone model and Android version."

        return when {
            mfg.contains("samsung") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On Samsung phones: Settings → Battery → Battery protection → choose Basic, Adaptive, or Maximum (80%).",
                note = note,
                autoStartSteps = "On Samsung phones: Settings → Battery → Background usage limits → add A2Z DroidHub to Never auto sleeping apps.",
                candidateIntents = listOf(
                    componentIntent("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                    componentIntent("com.samsung.android.sm_cn", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                    Intent("android.intent.action.POWER_USAGE_SUMMARY")
                )
            )
            mfg.contains("google") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On Pixel phones: Settings → Battery → Charging optimization → turn on Limit to 80%.",
                note = note,
                autoStartSteps = "On Pixel phones: Settings → Apps → A2Z DroidHub → App battery usage → choose Unrestricted.",
                candidateIntents = listOf(
                    Intent("android.intent.action.POWER_USAGE_SUMMARY")
                )
            )
            mfg.contains("oneplus") || mfg.contains("oppo") || mfg.contains("realme") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On OnePlus, Oppo, and Realme phones: Settings → Battery → Battery health → turn on Charging limit (80%).",
                note = note,
                autoStartSteps = "On OnePlus, Oppo, and Realme phones: Settings → Apps → Auto launch / App management → allow A2Z DroidHub to auto-launch and run in background.",
                candidateIntents = listOf(
                    componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerConsumptionActivity"),
                    componentIntent("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerConsumptionActivity"),
                    Intent("android.intent.action.POWER_USAGE_SUMMARY")
                )
            )
            mfg.contains("xiaomi") || mfg.contains("redmi") || mfg.contains("poco") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On Xiaomi phones: Settings → Battery → Battery protection → enable 80% charging limit or Nighttime charging protection.",
                note = note,
                autoStartSteps = "On Xiaomi phones: Settings → Apps → Manage apps → A2Z DroidHub → turn on Autostart and set Battery saver to No restrictions.",
                candidateIntents = listOf(
                    componentIntent("com.miui.securitycenter", "com.miui.powercenter.PowerMainActivity"),
                    Intent("android.intent.action.POWER_USAGE_SUMMARY")
                )
            )
            mfg.contains("vivo") || mfg.contains("iqoo") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On Vivo phones: Settings → Battery → Battery health & charging → enable Optimized battery charging.",
                note = note,
                autoStartSteps = "On Vivo phones: Settings → Battery → Background power consumption management → allow High background power usage for A2Z DroidHub.",
                candidateIntents = listOf(
                    componentIntent("com.iqoo.powersaving", "com.iqoo.powersaving.PowerSavingManagerActivity"),
                    Intent("android.intent.action.POWER_USAGE_SUMMARY")
                )
            )
            mfg.contains("sony") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On Sony phones: Settings → Battery → Battery Care → choose Custom and set the limit to 80% or 90%.",
                note = note,
                autoStartSteps = "On Sony phones: Settings → Apps → A2Z DroidHub → App battery usage → Unrestricted.",
                candidateIntents = listOf(Intent("android.intent.action.POWER_USAGE_SUMMARY"))
            )
            mfg.contains("asus") -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "On Asus phones: Settings → Battery → Battery care → Charging limit → choose 80% or 90%.",
                note = note,
                autoStartSteps = "On Asus phones: Settings → Battery → PowerMaster → Auto-start manager → allow A2Z DroidHub.",
                candidateIntents = listOf(Intent("android.intent.action.POWER_USAGE_SUMMARY"))
            )
            else -> BuiltInChargeLimitGuide(
                title = "Your phone has a built-in charge limit",
                steps = "Open Settings → Battery → look for Battery protection, Charging optimization, or Battery care and choose 80%.",
                note = note,
                autoStartSteps = "Open Settings → Apps → A2Z DroidHub → Battery → choose Unrestricted, and enable Auto-start if your phone has it.",
                candidateIntents = listOf(Intent("android.intent.action.POWER_USAGE_SUMMARY"))
            )
        }
    }

    /**
     * Exact fallback order:
     * 1) Brand's battery protection/settings activity
     * 2) Settings.ACTION_BATTERY_SAVER_SETTINGS
     * 3) Settings.ACTION_SETTINGS
     */
    fun openBuiltInChargeLimitSettings(context: Context): String {
        val guide = buildGuide()
        for (intent in guide.candidateIntents) {
            val ok = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return "Opened system battery settings"
        }
        val saverOk = runCatching {
            context.startActivity(
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
        if (saverOk) return "Opened Battery Saver settings"

        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return "Opened system Settings"
    }

    fun openAutoStartSettings(context: Context) {
        val mfg = Build.MANUFACTURER.orEmpty().lowercase()
        val candidates = when {
            mfg.contains("xiaomi") || mfg.contains("redmi") || mfg.contains("poco") -> listOf(
                componentIntent("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            )
            mfg.contains("oneplus") || mfg.contains("oppo") || mfg.contains("realme") -> listOf(
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                componentIntent("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")
            )
            mfg.contains("vivo") || mfg.contains("iqoo") -> listOf(
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
            )
            mfg.contains("samsung") -> listOf(
                componentIntent("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
            )
            else -> emptyList()
        }
        for (intent in candidates) {
            if (runCatching {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
            ) return
        }
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    /**
     * Reads Android 14+ (API 34+) BatteryManager charging policy ONLY when the system exposes it.
     * Returns null if not available so callers hide the row instead of guessing.
     */
    fun readSystemChargingPolicy(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val rawPolicy = intent?.getIntExtra("android.os.extra.CHARGING_POLICY", Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }
            ?: runCatching {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null
                // Hidden/API34 property constant BATTERY_PROPERTY_CHARGING_POLICY = 10
                val field = BatteryManager::class.java.fields.firstOrNull { it.name == "BATTERY_PROPERTY_CHARGING_POLICY" }
                val propId = field?.getInt(null) ?: return null
                bm.getIntProperty(propId).takeIf { it != Int.MIN_VALUE && it > 0 }
            }.getOrNull()
            ?: return null

        return when (rawPolicy) {
            1 -> "Default charging"
            2 -> "Adaptive charging"
            3 -> "Long-life charge limit (80%)"
            4 -> "Long-life adaptive limit"
            else -> "Policy #$rawPolicy"
        }
    }

    private fun componentIntent(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls))
}
