package com.example.feature.tools.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class LiveChargingSnapshot(
    val levelPct: Int = 0,
    val isCharging: Boolean = false,
    val isPlugged: Boolean = false,
    val plugTypeLabel: String = "Unplugged",
    val temperatureC: Float = 0f,
    val voltageMv: Int = 0,
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val speedLabel: String = "Not charging",
    val thermalLabel: String = "Normal",
    val isHot: Boolean = false,
    val etaToFullMinutes: Long? = null,
    val etaToTargetMinutes: Long? = null,
    val healthLabel: String = "Good",
    val designCapacityMah: Int = 0
)

data class ChargingNotificationCopy(
    val title: String,
    val summaryLine: String,
    val expandedText: String,
    val subText: String
)

object ChargingTelemetryFormatter {

    fun computeChargingSpeedLabel(watts: Float, currentMa: Int, plugType: String): String {
        val absW = abs(watts)
        val absMa = abs(currentMa)
        return when {
            plugType.equals("Wireless", ignoreCase = true) && absW >= 12f -> "Fast Wireless"
            plugType.equals("Wireless", ignoreCase = true) -> "Wireless"
            absW >= 40f || absMa >= 6000 -> "Hyper Fast"
            absW >= 22f || absMa >= 3500 -> "Super Fast"
            absW >= 14f || absMa >= 2200 -> "Fast Charge"
            absW >= 7.5f || absMa >= 1200 -> "Normal Charge"
            absW >= 2.0f || absMa >= 300 -> "Slow / Trickle"
            plugType.equals("USB", ignoreCase = true) -> "USB Power"
            else -> "Charging"
        }
    }

    fun computeThermalLabel(tempC: Float): Pair<String, Boolean> {
        if (tempC <= 0f) return "N/A" to false
        return when {
            tempC >= 43f -> "Overheating" to true
            tempC >= 39f -> "Hot" to true
            tempC >= 35f -> "Warm" to false
            tempC >= 20f -> "Optimal" to false
            else -> "Cool" to false
        }
    }

    fun formatWatts(watts: Float): String {
        val absW = abs(watts)
        return if (absW >= 0.3f) String.format(Locale.US, "%.1f W", absW) else "—"
    }

    fun formatVolts(voltageMv: Int): String {
        return if (voltageMv > 500) String.format(Locale.US, "%.2f V", voltageMv / 1000f) else "—"
    }

    fun formatCurrentMa(currentMa: Int): String {
        val absMa = abs(currentMa)
        return if (absMa > 0) "${absMa} mA" else "—"
    }

    fun formatTempC(tempC: Float): String {
        return if (tempC > 0f) String.format(Locale.US, "%.1f°C", tempC) else "N/A"
    }

    fun formatTempF(tempC: Float): String {
        return if (tempC > 0f) {
            val f = tempC * 9f / 5f + 32f
            String.format(Locale.US, "%.0f°F", f)
        } else "N/A"
    }

    fun formatEtaMinutes(minutes: Long?): String {
        if (minutes == null || minutes < 0L) return "Calculating…"
        if (minutes == 0L) return "Now"
        val h = minutes / 60L
        val m = minutes % 60L
        return when {
            h > 0L && m > 0L -> "${h}h ${m}m"
            h > 0L -> "${h}h"
            else -> "${m}m"
        }
    }

    fun formatElapsedDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return when {
            hrs > 0L -> String.format(Locale.US, "%dh %02dm %02ds", hrs, mins, secs)
            mins > 0L -> String.format(Locale.US, "%02dm %02ds", mins, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }

    /**
     * Estimates minutes needed to climb from [currentPct] to [targetPct] using OS ETA when available,
     * falling back to real [currentMa] & battery capacity with realistic CV taper above 80%.
     */
    fun estimateMinutesToLevel(
        currentPct: Int,
        targetPct: Int,
        currentMa: Int,
        designCapacityMah: Int,
        systemEtaToFullMs: Long?
    ): Long? {
        if (targetPct <= currentPct) return 0L
        val safeTarget = targetPct.coerceIn(1, 100)
        val safeCurrent = currentPct.coerceIn(0, 99)

        if (systemEtaToFullMs != null && systemEtaToFullMs > 0L) {
            val totalMin = (systemEtaToFullMs / 60_000L).coerceAtLeast(1L)
            if (safeTarget >= 100) return totalMin
            val remainingUnits = (100 - safeCurrent).coerceAtLeast(1).toFloat()
            val targetUnits = (safeTarget - safeCurrent).coerceAtLeast(0).toFloat()
            val scaled = (totalMin * (targetUnits / remainingUnits)).roundToInt().toLong().coerceAtLeast(1L)
            return scaled
        }

        val absMa = abs(currentMa)
        if (absMa < 80) return null
        val capMah = if (designCapacityMah in 1000..15000) designCapacityMah else 4500
        val linearDelta = (safeTarget - safeCurrent).coerceAtLeast(0)
        val above80 = (safeTarget.coerceAtLeast(80) - safeCurrent.coerceAtLeast(80)).coerceAtLeast(0)
        // Account for lithium-ion constant-voltage taper above 80%
        val effectiveMah = capMah * ((linearDelta - above80) + above80 * 1.55f) / 100f
        return ((effectiveMah / absMa) * 60f).roundToInt().toLong().coerceIn(1L, 720L)
    }

    fun readLiveSnapshot(
        context: Context,
        targetPct: Int,
        batteryIntentOverride: Intent? = null
    ): LiveChargingSnapshot {
        val intent = batteryIntentOverride ?: runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = (intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isPlugged = plugged != 0
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL || isPlugged

        val plugLabel = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Fast"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                plugged == BatteryManager.BATTERY_PLUGGED_DOCK
            ) "Dock" else if (isPlugged) "Power" else "Unplugged"
        }

        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = if (tempRaw > 0) tempRaw / 10f else 0f
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val healthCode = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over-voltage"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
            else -> "Normal"
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrentUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        // Normalize OEM units (µA vs mA)
        val currentMa = if (abs(rawCurrentUa) > 25_000) rawCurrentUa / 1000 else rawCurrentUa
        val watts = if (voltageMv > 0 && abs(currentMa) > 0) {
            (voltageMv / 1000f) * (abs(currentMa) / 1000f)
        } else {
            0f
        }

        val osEtaMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isPlugged) {
            runCatching { bm?.computeChargeTimeRemaining()?.takeIf { it > 0L } }.getOrNull()
        } else {
            null
        }

        val capacityMah = readDesignCapacityMah(context)
        val speedLabel = if (isPlugged) {
            if (pct >= 100) "Fully Charged" else computeChargingSpeedLabel(watts, currentMa, plugLabel)
        } else {
            "On Battery"
        }
        val (thermalLabel, isHot) = computeThermalLabel(tempC)

        val etaFull = if (isPlugged && pct < 100) {
            estimateMinutesToLevel(pct, 100, currentMa, capacityMah, osEtaMs)
        } else if (isPlugged) {
            0L
        } else null

        val etaTarget = if (isPlugged && pct < targetPct) {
            estimateMinutesToLevel(pct, targetPct, currentMa, capacityMah, osEtaMs)
        } else if (isPlugged) {
            0L
        } else null

        return LiveChargingSnapshot(
            levelPct = pct,
            isCharging = isCharging,
            isPlugged = isPlugged,
            plugTypeLabel = plugLabel,
            temperatureC = tempC,
            voltageMv = voltageMv,
            currentMa = currentMa,
            powerWatts = watts,
            speedLabel = speedLabel,
            thermalLabel = thermalLabel,
            isHot = isHot,
            etaToFullMinutes = etaFull,
            etaToTargetMinutes = etaTarget,
            healthLabel = healthLabel,
            designCapacityMah = capacityMah
        )
    }

    private fun readDesignCapacityMah(context: Context): Int {
        return runCatching {
            val clazz = Class.forName("com.android.internal.os.PowerProfile")
            val ctor = clazz.getConstructor(Context::class.java)
            val profile = ctor.newInstance(context)
            val method = clazz.getMethod("getBatteryCapacity")
            (method.invoke(profile) as? Double)?.roundToInt()?.takeIf { it in 1000..15000 } ?: 4500
        }.getOrDefault(4500)
    }

    fun buildNotificationCopy(
        snap: LiveChargingSnapshot,
        targetPct: Int,
        alarmEnabled: Boolean,
        alarmActive: Boolean,
        rootHoldActive: Boolean,
        elapsedChargingMs: Long = 0L
    ): ChargingNotificationCopy {
        val wattText = formatWatts(snap.powerWatts)
        val tempText = formatTempC(snap.temperatureC)
        val fullEtaText = formatEtaMinutes(snap.etaToFullMinutes)
        val targetEtaText = formatEtaMinutes(snap.etaToTargetMinutes)
        val elapsedText = if (elapsedChargingMs > 0L) formatElapsedDuration(elapsedChargingMs) else null

        val guardStatus = when {
            alarmActive -> "ALERT: ${targetPct}% reached — unplug now!"
            rootHoldActive -> "${targetPct}% hardware hold active"
            alarmEnabled && snap.levelPct >= targetPct -> "${targetPct}% Guard reached"
            alarmEnabled -> "${targetPct}% Guard armed (sound + vibrate)"
            else -> "Live charging monitor · tap Stop to hide for this charger"
        }

        val title = when {
            alarmActive -> "Battery ${snap.levelPct}% · Unplug now ($targetPct% limit)"
            rootHoldActive -> "${snap.levelPct}% · Holding at $targetPct% · $tempText"
            wattText != "—" -> "Charging ${snap.levelPct}% · $wattText · $tempText"
            else -> "Charging ${snap.levelPct}% · ${snap.speedLabel} · $tempText"
        }

        val summaryLine = buildList {
            if (elapsedText != null) add("Time $elapsedText")
            if (snap.levelPct < 100) add("Left $fullEtaText")
            add(snap.speedLabel)
            val maStr = formatCurrentMa(snap.currentMa)
            if (maStr != "—") add(maStr)
        }.joinToString(" · ").ifBlank { guardStatus }

        val expanded = buildString {
            append("${snap.speedLabel} (${snap.plugTypeLabel})")
            if (wattText != "—") append(" · $wattText")
            append("\n")
            if (elapsedText != null) {
                append("Charging: $elapsedText")
                if (snap.levelPct < 100) append(" · Left: $fullEtaText")
            } else {
                append("To Full: $fullEtaText")
            }
            if (alarmEnabled) {
                append(" · To $targetPct%: ${if (snap.levelPct >= targetPct) "Reached" else targetEtaText}")
            }
            append("\n")
            append("Temp: $tempText (${snap.thermalLabel})")
            val vStr = formatVolts(snap.voltageMv)
            if (vStr != "—") append(" · $vStr")
            val mStr = formatCurrentMa(snap.currentMa)
            if (mStr != "—") append(" · $mStr")
            append("\n")
            append(guardStatus)
        }

        val subText = when {
            alarmActive -> "Alarm"
            snap.isHot -> "Hot $tempText"
            rootHoldActive -> "Hold $targetPct%"
            alarmEnabled -> "Guard $targetPct%"
            else -> snap.plugTypeLabel
        }

        return ChargingNotificationCopy(
            title = title,
            summaryLine = summaryLine,
            expandedText = expanded,
            subText = subText
        )
    }
}
