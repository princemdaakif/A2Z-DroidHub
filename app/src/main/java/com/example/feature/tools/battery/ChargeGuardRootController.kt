package com.example.feature.tools.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class RootNodeCandidate(
    val path: String,
    val disableValue: String,
    val enableValue: String
)

data class RootVerificationResult(
    val supported: Boolean,
    val message: String,
    val nodePath: String = "",
    val disableValue: String = "",
    val enableValue: String = "",
    val originalValue: String = ""
)

/**
 * Safe, verified root charge-stop controller.
 * - Detects `su` with a strict timeout.
 * - Never writes to any power_supply node unless it passes a live 10-second verification test
 *   confirming battery status changed to Not charging or charge current dropped significantly.
 * - Restores original values immediately on verification failure, toggle-off, or service stop.
 */
@Singleton
class ChargeGuardRootController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val knownCandidates = listOf(
        RootNodeCandidate("/sys/class/power_supply/battery/charging_enabled", "0", "1"),
        RootNodeCandidate("/sys/class/power_supply/battery/input_suspend", "1", "0"),
        RootNodeCandidate("/sys/class/power_supply/battery/battery_charging_enabled", "0", "1"),
        RootNodeCandidate("/sys/class/power_supply/battery/batt_slate_mode", "1", "0"),
        RootNodeCandidate("/sys/class/power_supply/battery/store_mode", "1", "0"),
        RootNodeCandidate("/sys/class/power_supply/battery/charge_disable", "1", "0"),
        RootNodeCandidate("/sys/class/power_supply/battery/mmi_charging_enable", "0", "1"),
        RootNodeCandidate("/sys/class/power_supply/battery/charge_control_limit", "1", "0"),
        RootNodeCandidate("/sys/class/power_supply/usb/input_suspend", "1", "0"),
        RootNodeCandidate("/sys/class/power_supply/main/charging_enabled", "0", "1")
    )

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        val suPaths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/su/bin/su", "/data/local/bin/su", "/data/local/xbin/su"
        )
        val hasBinary = suPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        if (!hasBinary) return@withContext false
        runSuCommand("id", timeoutSec = 2L)?.contains("uid=0") == true
    }

    /**
     * Probes known power_supply control files and runs a strict 10-second live verification test
     * while the charger is connected.
     */
    suspend fun probeAndVerifySafeNode(
        onProgress: (String) -> Unit = {}
    ): RootVerificationResult = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) {
            return@withContext RootVerificationResult(false, "Root access was not granted.")
        }
        val (initialStatus, initialCurrentMa) = readBatteryStatusAndCurrentMa()
        val isPlugged = isChargerPlugged()
        if (!isPlugged) {
            return@withContext RootVerificationResult(
                false,
                "Plug in a charger first so Charge Guard can verify that charging actually stops."
            )
        }

        val existingNodes = knownCandidates.filter { cand ->
            val check = runSuCommand("test -f '${cand.path}' && echo OK")
            check?.trim() == "OK"
        }
        if (existingNodes.isEmpty()) {
            return@withContext RootVerificationResult(
                false,
                "This phone does not support a safe charge limit."
            )
        }

        for (candidate in existingNodes) {
            onProgress("Testing ${candidate.path.substringAfterLast('/')} (waiting 10s)…")
            val original = runSuCommand("cat '${candidate.path}'")?.trim().orEmpty()
            if (original.isEmpty()) continue

            val wrote = writeNodeValue(candidate.path, candidate.disableValue)
            if (!wrote) continue

            // Wait 10 seconds to verify real hardware effect
            delay(10_000L)

            val (afterStatus, afterCurrentMa) = readBatteryStatusAndCurrentMa()
            val statusStopped = afterStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING ||
                afterStatus == BatteryManager.BATTERY_STATUS_DISCHARGING
            val currentDropped = abs(initialCurrentMa) >= 150 &&
                abs(afterCurrentMa) <= (abs(initialCurrentMa) * 0.35).toInt()

            // Always restore original value right after verification test
            writeNodeValue(candidate.path, original)

            if (statusStopped || currentDropped) {
                return@withContext RootVerificationResult(
                    supported = true,
                    message = "Verified safe charge limit node (${candidate.path.substringAfterLast('/')}).",
                    nodePath = candidate.path,
                    disableValue = candidate.disableValue,
                    enableValue = candidate.enableValue,
                    originalValue = original
                )
            }
        }

        RootVerificationResult(
            supported = false,
            message = "This phone does not support a safe charge limit."
        )
    }

    suspend fun stopCharging(nodePath: String, disableValue: String): Boolean = withContext(Dispatchers.IO) {
        if (nodePath.isBlank() || disableValue.isBlank()) return@withContext false
        writeNodeValue(nodePath, disableValue)
    }

    suspend fun resumeCharging(nodePath: String, enableValue: String, originalValue: String): Boolean =
        withContext(Dispatchers.IO) {
            if (nodePath.isBlank()) return@withContext false
            val target = originalValue.ifBlank { enableValue }
            if (target.isBlank()) return@withContext false
            writeNodeValue(nodePath, target)
        }

    private fun writeNodeValue(path: String, value: String): Boolean {
        val safePath = path.replace("'", "")
        val safeVal = value.replace("'", "")
        val out = runSuCommand("printf '%s' '$safeVal' > '$safePath' && echo WRITTEN")
        return out?.contains("WRITTEN") == true
    }

    private fun isChargerPlugged(): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    private fun readBatteryStatusAndCurrentMa(): Pair<Int, Int> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val raw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val ma = if (raw == Int.MIN_VALUE) 0 else if (abs(raw) > 10_000) raw / 1000 else raw
        return status to ma
    }

    private fun runSuCommand(cmd: String, timeoutSec: Long = 3L): String? = runCatching {
        val process = ProcessBuilder("su", "-c", cmd)
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return null
        }
        if (process.exitValue() != 0) return null
        process.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()
}
