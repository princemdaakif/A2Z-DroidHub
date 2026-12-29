package com.example.feature.home

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Immutable
import com.example.core.display.DisplayRefreshInfo
import com.example.core.display.RefreshRateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

const val NOT_SUPPORTED = "Not Supported"

enum class MetricProvenance(val label: String) {
    MEASURED("Measured"),
    CALCULATED("Calculated"),
    ESTIMATED("Estimated")
}

object DiagnosticTemperatureHelper {
    fun celsiusToFahrenheit(c: Float): Float = (c * 9f / 5f) + 32f

    fun formatTempDual(c: Float): String {
        val f = celsiusToFahrenheit(c)
        return String.format(Locale.US, "%.1f °C / %.1f °F", c, f)
    }

    fun thermalSeverity(c: Float): String = when {
        c < 25f -> "Cool"
        c < 37f -> "Normal"
        c < 43f -> "Warm"
        c < 50f -> "Hot"
        else -> "Critical"
    }
}

@Immutable
data class BatteryStats(
    val percentage: Int = 0,
    val statusText: String = "Unknown",
    val isCharging: Boolean = false,
    val plugTypeText: String = "Unplugged",
    val temperatureC: Float = 0f,
    val voltageMv: Int = 0,
    val healthText: String = "Unknown",
    val technology: String = "Unknown",
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val designCapacityMah: Int? = null,
    val estimatedFullCapacityMah: Int? = null,
    val healthPercentEstimate: Int? = null,
    val cycleCount: Int? = null,
    val chargeTimeRemainingMs: Long? = null,
    val dischargeTimeRemainingMs: Long? = null,
    val chargeCounterUah: Int = 0
)

@Immutable
data class RamStats(
    val usedBytes: Long = 0L,
    val totalBytes: Long = 1L,
    val availableBytes: Long = 0L
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class StorageStats(
    val internalUsedBytes: Long = 0L,
    val internalTotalBytes: Long = 1L,
    val internalFreeBytes: Long = 0L,
    val hasSdCard: Boolean = false,
    val sdUsedBytes: Long = 0L,
    val sdTotalBytes: Long = 0L,
    val sdFreeBytes: Long = 0L
) {
    val internalUsedFraction: Float
        get() = if (internalTotalBytes > 0L) (internalUsedBytes.toFloat() / internalTotalBytes).coerceIn(0f, 1f) else 0f
    val sdUsedFraction: Float
        get() = if (sdTotalBytes > 0L) (sdUsedBytes.toFloat() / sdTotalBytes).coerceIn(0f, 1f) else 0f
}

@Immutable
data class CpuGpuStats(
    val cores: Int = 1,
    val architecture: String = "",
    val socName: String = "",
    val socRawModel: String = "",
    val socProcessNode: String? = null,
    val socClusterSpec: String? = null,
    val coreFrequenciesMhz: List<Int> = emptyList(),
    val coreMaxFrequenciesMhz: List<Int> = emptyList(),
    val cpuLoadPercent: Int? = null,
    val cpuLoadSourceLabel: String = "DVFS headroom",
    val thermalStatusText: String = "Nominal",
    val cpuTempC: Float? = null,
    val gpuRenderer: String = "Unavailable",
    val gpuVendor: String = "Unavailable"
)

@Immutable
data class DeviceSpecStats(
    val model: String = "",
    val marketingName: String = "",
    val brand: String = "",
    val androidVersion: String = "",
    val securityPatch: String = "",
    val apiLevel: Int = 0,
    val buildNumber: String = "",
    val kernelVersion: String = "",
    val resolution: String = "",
    val densityDpi: Int = 0,
    val refreshInfo: DisplayRefreshInfo = DisplayRefreshInfo(),
    val rootStatus: String = "Not detected"
)

@Immutable
data class NetworkStats(
    val transportType: String = "Offline",
    val isConnected: Boolean = false,
    val localIpAddress: String = "Unavailable",
    val signalStrengthText: String = "Unavailable",
    val privateDnsMode: String = "Automatic",
    val privateDnsHost: String = "System default"
)

@Immutable
data class SensorItem(
    val name: String,
    val vendor: String,
    val typeName: String,
    val powerMa: Float
)

@Immutable
data class DeviceDashboardSnapshot(
    val battery: BatteryStats = BatteryStats(),
    val ram: RamStats = RamStats(),
    val storage: StorageStats = StorageStats(),
    val cpu: CpuGpuStats = CpuGpuStats(),
    val device: DeviceSpecStats = DeviceSpecStats(),
    val network: NetworkStats = NetworkStats(),
    val sensors: List<SensorItem> = emptyList(),
    val uptimeFormatted: String = "0m",
    val uptimeMs: Long = 0L
)

@Singleton
class DeviceStatsCollector @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cachedSocRawModel: String by lazy { resolveRawSocModel() }
    private val cachedSocInfo: SocSpecInfo by lazy {
        DeviceMarketingNameResolver.resolveSocInfo(
            rawSocModel = cachedSocRawModel,
            boardPlatform = readProp("ro.board.platform"),
            cpuInfoHardware = readCpuInfoHardware()
        )
    }
    private val cachedMarketingName: String by lazy {
        DeviceMarketingNameResolver.resolveDeviceMarketingName(context, ::readProp)
    }
    private val cachedCoreMaxMhz: List<Int> by lazy {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        (0 until cores).map { idx -> readCoreMaxFreqMhz(idx) }
    }
    private val cachedCoreMinMhz: List<Int> by lazy {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        (0 until cores).map { idx -> readCoreMinFreqMhz(idx) }
    }
    private val cachedSensors: List<SensorItem> by lazy { readSensors() }
    private val cachedGpuInfo: Pair<String, String> by lazy { queryGpuInfo() }
    private val cachedKernel: String by lazy { readKernelVersion() }

    private val procStatLock = Any()
    private var prevProcTotalJiffies: Long = -1L
    private var prevProcIdleJiffies: Long = -1L
    @Volatile
    private var procStatBlocked: Boolean = false
    @Volatile
    private var smoothedCpuLoad: Float = -1f

    fun collectSnapshot(): DeviceDashboardSnapshot {
        val uptimeMs = SystemClock.elapsedRealtime()
        return DeviceDashboardSnapshot(
            battery = readBattery(),
            ram = readRam(),
            storage = readStorage(),
            cpu = readCpuGpu(),
            device = readDeviceSpecs(),
            network = readNetwork(),
            sensors = cachedSensors,
            uptimeFormatted = formatUptime(uptimeMs),
            uptimeMs = uptimeMs
        )
    }

    /**
     * Collects only live changing telemetry while reusing static cached fields
     * from an existing snapshot (SoC, GPU, sensors, static device strings).
     */
    fun collectLiveSnapshot(previous: DeviceDashboardSnapshot?): DeviceDashboardSnapshot {
        if (previous == null || previous.device.model.isBlank()) {
            return collectSnapshot()
        }
        val uptimeMsNow = SystemClock.elapsedRealtime()
        val formattedUptime = formatUptime(uptimeMsNow)
        val stableUptimeMs = if (formattedUptime == previous.uptimeFormatted) previous.uptimeMs else uptimeMsNow
        return previous.copy(
            battery = readBattery(),
            ram = readRam(),
            storage = readStorage(),
            cpu = readCpuGpu(),
            device = previous.device.copy(
                refreshInfo = RefreshRateManager.readRefreshInfo(context),
                rootStatus = detectRootInformational()
            ),
            network = readNetwork(),
            uptimeFormatted = formattedUptime,
            uptimeMs = stableUptimeMs
        )
    }

    fun readBattery(): BatteryStats {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val plugTypeText = when {
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC adapter"
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB"
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "Wireless"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (plugged and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> "Dock"
            else -> "Unplugged"
        }

        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.ifBlank { "Unknown" } ?: "Unknown"
        val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val currentMa = if (rawCurrent == Int.MIN_VALUE) 0 else if (abs(rawCurrent) > 10_000) rawCurrent / 1000 else rawCurrent
        val powerWatts = (voltageMv / 1000f) * (abs(currentMa) / 1000f)

        val chargeCounterUah = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            ?.takeIf { it > 0 && it != Int.MIN_VALUE } ?: 0

        // Real hardware-exposed cycle count (API 34+ EXTRA_CYCLE_COUNT or sysfs) — never faked
        val apiCycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else null
        val cycleCount = apiCycleCount ?: readSysfsInt("cycle_count")?.takeIf { it >= 0 }

        // Real design capacity & full charge capacity from sysfs or charge counter ratio — never faked
        val sysfsDesignMah = readSysfsCapacityMah("charge_full_design", "energy_full_design")
        val sysfsFullMah = readSysfsCapacityMah("charge_full", "energy_full")
        val derivedFullMah = sysfsFullMah ?: if (chargeCounterUah > 0 && pct >= 15) {
            ((chargeCounterUah / 1000.0) / (pct / 100.0)).toInt().takeIf { it in 500..20_000 }
        } else null

        val healthPctEstimate = if (sysfsDesignMah != null && sysfsDesignMah > 0 && derivedFullMah != null) {
            ((derivedFullMah.toFloat() / sysfsDesignMah.toFloat()) * 100f).toInt().coerceIn(1, 100)
        } else null

        // Time to full charge (API 28+ BatteryManager.computeChargeTimeRemaining)
        val chargeTimeRemainingMs = if (isCharging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bm?.computeChargeTimeRemaining()?.takeIf { it > 0L }
        } else null

        // Real discharge estimate when chargeCounter & discharge current are both genuinely reported
        val dischargeTimeRemainingMs = if (!isCharging && chargeCounterUah > 0 && abs(currentMa) > 20) {
            val remainingMah = chargeCounterUah / 1000.0
            val hoursLeft = remainingMah / abs(currentMa).toDouble()
            (hoursLeft * 3600_000.0).toLong().takeIf { it in 60_000L..(14L * 86400_000L) }
        } else null

        return BatteryStats(
            percentage = pct,
            statusText = statusText,
            isCharging = isCharging,
            plugTypeText = plugTypeText,
            temperatureC = tempC,
            voltageMv = voltageMv,
            healthText = health,
            technology = tech,
            currentMa = currentMa,
            powerWatts = powerWatts,
            designCapacityMah = sysfsDesignMah,
            estimatedFullCapacityMah = derivedFullMah,
            healthPercentEstimate = healthPctEstimate,
            cycleCount = cycleCount,
            chargeTimeRemainingMs = chargeTimeRemainingMs,
            dischargeTimeRemainingMs = dischargeTimeRemainingMs,
            chargeCounterUah = chargeCounterUah
        )
    }

    private fun readSysfsInt(fileName: String): Int? {
        val f = File("/sys/class/power_supply/battery/$fileName")
        if (!f.exists() || !f.canRead()) return null
        return runCatching { f.readText().trim().toIntOrNull() }.getOrNull()
    }

    private fun readSysfsCapacityMah(chargeFile: String, energyFile: String): Int? {
        val rawCharge = readSysfsInt(chargeFile)
        if (rawCharge != null && rawCharge > 0) {
            return if (rawCharge > 100_000) rawCharge / 1000 else rawCharge
        }
        val rawEnergy = readSysfsInt(energyFile)
        if (rawEnergy != null && rawEnergy > 0) {
            // Micro-watt-hours normalized assuming ~3.85V nominal cell
            val mwh = if (rawEnergy > 100_000) rawEnergy / 1000.0 else rawEnergy.toDouble()
            return (mwh / 3.85).toInt().takeIf { it in 500..20_000 }
        }
        return null
    }

    fun readRam(): RamStats {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val total = memInfo.totalMem.coerceAtLeast(1L)
        val avail = memInfo.availMem.coerceAtLeast(0L)
        val used = (total - avail).coerceAtLeast(0L)
        return RamStats(usedBytes = used, totalBytes = total, availableBytes = avail)
    }

    fun readStorage(): StorageStats {
        val internalStat = StatFs(Environment.getDataDirectory().path)
        val intTotal = internalStat.totalBytes.coerceAtLeast(1L)
        val intFree = internalStat.availableBytes.coerceAtLeast(0L)
        val intUsed = (intTotal - intFree).coerceAtLeast(0L)

        var hasSd = false
        var sdTotal = 0L
        var sdFree = 0L
        var sdUsed = 0L
        val externalDirs = context.getExternalFilesDirs(null)
        if (externalDirs.size > 1) {
            val sdDir = externalDirs.drop(1).firstOrNull { it != null && it.exists() }
            if (sdDir != null) {
                runCatching {
                    val sdStat = StatFs(sdDir.path)
                    if (sdStat.totalBytes > 0L) {
                        hasSd = true
                        sdTotal = sdStat.totalBytes
                        sdFree = sdStat.availableBytes
                        sdUsed = (sdTotal - sdFree).coerceAtLeast(0L)
                    }
                }
            }
        }
        return StorageStats(
            internalUsedBytes = intUsed,
            internalTotalBytes = intTotal,
            internalFreeBytes = intFree,
            hasSdCard = hasSd,
            sdUsedBytes = sdUsed,
            sdTotalBytes = sdTotal,
            sdFreeBytes = sdFree
        )
    }

    private fun readCpuGpu(): CpuGpuStats {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val arch = Build.SUPPORTED_ABIS.firstOrNull() ?: System.getProperty("os.arch").orEmpty()
        val freqs = (0 until cores).map { idx -> readCoreFreqMhz(idx) }
        val maxFreqs = cachedCoreMaxMhz
        val minFreqs = cachedCoreMinMhz
        val (loadPct, loadSource) = computeAccurateCpuLoad(cores, freqs, minFreqs, maxFreqs)
        return CpuGpuStats(
            cores = cores,
            architecture = arch,
            socName = cachedSocInfo.marketingName,
            socRawModel = cachedSocRawModel,
            socProcessNode = cachedSocInfo.processNode,
            socClusterSpec = cachedSocInfo.cpuArchitecture,
            coreFrequenciesMhz = freqs,
            coreMaxFrequenciesMhz = maxFreqs,
            cpuLoadPercent = loadPct,
            cpuLoadSourceLabel = loadSource,
            thermalStatusText = readThermalStatusText(),
            cpuTempC = readPrimaryCpuTempC(),
            gpuRenderer = cachedGpuInfo.first,
            gpuVendor = cachedGpuInfo.second
        )
    }

    private fun computeAccurateCpuLoad(
        cores: Int,
        freqs: List<Int>,
        minFreqs: List<Int>,
        maxFreqs: List<Int>
    ): Pair<Int?, String> {
        val procStatPct = readProcStatDeltaPercent()
        if (procStatPct != null) {
            val smoothed = smoothLoad(procStatPct)
            return smoothed to "Measured (/proc/stat)"
        }

        // Fallback when SELinux restricts /proc/stat: capacity-weighted frequency headroom
        // using (cur - min) / (max - min) across ALL cores (offline cores count as 0%).
        var totalCapacityWeight = 0f
        var weightedUsed = 0f
        var readableMaxCount = 0
        var activeSamples = 0
        for (i in 0 until cores) {
            val max = maxFreqs.getOrNull(i) ?: 0
            if (max <= 0) continue
            readableMaxCount++
            val weight = max.toFloat()
            totalCapacityWeight += weight

            val cur = freqs.getOrNull(i) ?: 0
            if (cur > 0) {
                activeSamples++
                val min = (minFreqs.getOrNull(i) ?: 0).coerceIn(0, max)
                val headroom = if (max > min) {
                    ((cur - min).toFloat() / (max - min).toFloat()).coerceIn(0f, 1f)
                } else {
                    (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
                }
                weightedUsed += headroom * weight
            }
        }
        if (readableMaxCount == 0 || activeSamples == 0 || totalCapacityWeight <= 0f) {
            return null to "Restricted by firmware"
        }
        val rawPct = ((weightedUsed / totalCapacityWeight) * 100f).coerceIn(0f, 100f)
        return smoothLoad(rawPct) to "DVFS clock headroom"
    }

    private fun smoothLoad(samplePct: Float): Int {
        val prev = smoothedCpuLoad
        val next = if (prev < 0f) samplePct else (0.45f * samplePct + 0.55f * prev)
        smoothedCpuLoad = next
        return kotlin.math.round(next).toInt().coerceIn(0, 100)
    }

    private fun readProcStatDeltaPercent(): Float? {
        if (procStatBlocked) return null
        val file = File("/proc/stat")
        if (!file.canRead()) {
            procStatBlocked = true
            return null
        }
        val firstLine = runCatching {
            file.bufferedReader().use { it.readLine() }
        }.getOrElse {
            procStatBlocked = true
            return null
        } ?: return null

        if (!firstLine.startsWith("cpu ")) return null
        val parts = firstLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (parts.size < 4) return null

        val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
        val total = parts.sum()
        synchronized(procStatLock) {
            val prevTotal = prevProcTotalJiffies
            val prevIdle = prevProcIdleJiffies
            prevProcTotalJiffies = total
            prevProcIdleJiffies = idle
            if (prevTotal < 0L || total <= prevTotal) {
                return null
            }
            val totalDelta = (total - prevTotal).coerceAtLeast(1L)
            val idleDelta = (idle - prevIdle).coerceIn(0L, totalDelta)
            return (((totalDelta - idleDelta).toDouble() / totalDelta.toDouble()) * 100.0).toFloat()
        }
    }

    private fun readCoreFreqMhz(coreIndex: Int): Int {
        val paths = listOf(
            "/sys/devices/system/cpu/cpu$coreIndex/cpufreq/scaling_cur_freq",
            "/sys/devices/system/cpu/cpu$coreIndex/cpufreq/cpuinfo_cur_freq"
        )
        for (p in paths) {
            val f = File(p)
            if (f.canRead()) {
                val khz = runCatching { f.readText().trim().toIntOrNull() }.getOrNull()
                if (khz != null && khz > 0) return khz / 1000
            }
        }
        return 0
    }

    private fun readCoreMaxFreqMhz(coreIndex: Int): Int {
        val paths = listOf(
            "/sys/devices/system/cpu/cpu$coreIndex/cpufreq/cpuinfo_max_freq",
            "/sys/devices/system/cpu/cpu$coreIndex/cpufreq/scaling_max_freq"
        )
        for (p in paths) {
            val f = File(p)
            if (f.canRead()) {
                val khz = runCatching { f.readText().trim().toIntOrNull() }.getOrNull()
                if (khz != null && khz > 0) return khz / 1000
            }
        }
        return 0
    }

    private fun readCoreMinFreqMhz(coreIndex: Int): Int {
        val paths = listOf(
            "/sys/devices/system/cpu/cpu$coreIndex/cpufreq/cpuinfo_min_freq",
            "/sys/devices/system/cpu/cpu$coreIndex/cpufreq/scaling_min_freq"
        )
        for (p in paths) {
            val f = File(p)
            if (f.canRead()) {
                val khz = runCatching { f.readText().trim().toIntOrNull() }.getOrNull()
                if (khz != null && khz > 0) return khz / 1000
            }
        }
        return 0
    }

    private fun readThermalStatusText(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Normal"
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return "Normal"
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Nominal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Nominal"
        }
    }

    private fun readPrimaryCpuTempC(): Float? {
        val dir = File("/sys/class/thermal")
        if (!dir.exists() || !dir.canRead()) return null
        val zones = dir.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.sortedBy { it.name } ?: return null
        var fallback: Float? = null
        for (z in zones) {
            val type = runCatching { File("${z.path}/type").takeIf { it.canRead() }?.readText()?.trim() }.getOrNull().orEmpty()
            val raw = runCatching { File("${z.path}/temp").takeIf { it.canRead() }?.readText()?.trim()?.toIntOrNull() }.getOrNull() ?: continue
            val c = if (abs(raw) > 200) raw / 1000f else raw.toFloat()
            if (c !in 10f..115f) continue
            if (type.contains("cpu", true) || type.contains("soc", true) || type.contains("tsens", true) || type.contains("ap", true)) {
                return c
            }
            if (fallback == null) fallback = c
        }
        return fallback
    }

    private fun readProp(key: String): String? = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val get = clazz.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun readCpuInfoHardware(): String? = runCatching {
        File("/proc/cpuinfo").takeIf { it.canRead() }?.readLines()
            ?.firstOrNull { it.startsWith("Hardware", ignoreCase = true) || it.startsWith("model name", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun resolveRawSocModel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = Build.SOC_MODEL
            if (!soc.isNullOrBlank() && soc != Build.UNKNOWN) return soc.trim()
        }
        return readProp("ro.board.platform")
            ?: readCpuInfoHardware()
            ?: Build.HARDWARE.uppercase(Locale.US)
    }

    private fun queryGpuInfo(): Pair<String, String> = runCatching {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            return@runCatching "Unavailable" to "Unavailable"
        }
        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
        val config = configs.firstOrNull() ?: return@runCatching "Unavailable" to "Unavailable"

        val pbufferAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        val surface = EGL14.eglCreatePbufferSurface(display, config, pbufferAttribs, 0)
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        val ctx: EGLContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        EGL14.eglMakeCurrent(display, surface, surface, ctx)

        val renderer = GLES20.glGetString(GLES20.GL_RENDERER)?.ifBlank { "Unavailable" } ?: "Unavailable"
        val vendor = GLES20.glGetString(GLES20.GL_VENDOR)?.ifBlank { "Unavailable" } ?: "Unavailable"

        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, ctx)
        EGL14.eglTerminate(display)
        renderer to vendor
    }.getOrDefault("Unavailable" to "Unavailable")

    private fun readKernelVersion(): String {
        val proc = runCatching {
            File("/proc/version").takeIf { it.canRead() }?.readText()?.trim()?.substringBefore(" (")
        }.getOrNull()
        return proc?.ifBlank { null } ?: System.getProperty("os.version") ?: "Unknown"
    }

    private fun detectRootInformational(): String {
        val env = com.example.feature.root.RootManager.envState.value
        if (env.lastCheckedMs > 0L) {
            return env.summaryLabel
        }
        val suPaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/sbin/.magisk",
            "/debug_ramdisk/.magisk",
            "/data/adb/magisk",
            "/data/adb/ksu",
            "/data/adb/ap"
        )
        val hasHint = suPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val testKeys = Build.TAGS?.contains("test-keys") == true
        return when {
            hasHint -> "Root manager / binary detected"
            testKeys -> "Test-keys build"
            else -> "Not rooted"
        }
    }

    private fun readDeviceSpecs(): DeviceSpecStats {
        val dm = context.resources.displayMetrics
        val refreshInfo = RefreshRateManager.readRefreshInfo(context)
        return DeviceSpecStats(
            model = Build.MODEL,
            marketingName = cachedMarketingName,
            brand = Build.BRAND.replaceFirstChar { it.uppercase() },
            androidVersion = "Android ${Build.VERSION.RELEASE}",
            securityPatch = Build.VERSION.SECURITY_PATCH.ifBlank { "Unknown" },
            apiLevel = Build.VERSION.SDK_INT,
            buildNumber = Build.DISPLAY,
            kernelVersion = cachedKernel,
            resolution = "${dm.widthPixels} × ${dm.heightPixels}",
            densityDpi = dm.densityDpi,
            refreshInfo = refreshInfo,
            rootStatus = detectRootInformational()
        )
    }

    private fun readNetwork(): NetworkStats {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val type = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }

        val signalStr = resolveSignalStrength(caps)
        val ip = resolveLocalIp()
        val dnsModeRaw = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull()
        val dnsSpec = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull()

        val modeLabel = when (dnsModeRaw) {
            "hostname" -> "Private DNS provider"
            "off" -> "Off"
            "opportunistic", null, "" -> "Automatic"
            else -> dnsModeRaw
        }
        val hostLabel = when (dnsModeRaw) {
            "hostname" -> dnsSpec?.ifBlank { "Custom" } ?: "Custom"
            "off" -> "Disabled"
            else -> "System automatic"
        }

        return NetworkStats(
            transportType = type,
            isConnected = connected,
            localIpAddress = ip,
            signalStrengthText = signalStr,
            privateDnsMode = modeLabel,
            privateDnsHost = hostLabel
        )
    }

    @Suppress("DEPRECATION")
    private fun resolveSignalStrength(caps: NetworkCapabilities?): String {
        if (caps == null) return "Offline"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val dbm = caps.signalStrength
            if (dbm != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && dbm < 0) {
                val quality = when {
                    dbm >= -55 -> "Excellent"
                    dbm >= -70 -> "Good"
                    dbm >= -85 -> "Fair"
                    else -> "Weak"
                }
                return "$dbm dBm ($quality)"
            }
        }
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val rssi = runCatching { wm?.connectionInfo?.rssi }.getOrNull()
            if (rssi != null && rssi in -120..-1) {
                return "$rssi dBm"
            }
        }
        return "Not reported"
    }

    private fun resolveLocalIp(): String = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: "Unavailable"
    }.getOrDefault("Unavailable")

    private fun readSensors(): List<SensorItem> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return emptyList()
        return sm.getSensorList(Sensor.TYPE_ALL).map { s ->
            SensorItem(
                name = s.name,
                vendor = s.vendor,
                typeName = s.stringType.substringAfterLast('.').replace('_', ' ').lowercase(Locale.US)
                    .replaceFirstChar { it.uppercase() },
                powerMa = s.power
            )
        }
    }
}

fun formatUptime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val days = totalSec / 86400
    val hours = (totalSec % 86400) / 3600
    val mins = (totalSec % 3600) / 60
    return buildString {
        if (days > 0) append("${days}d ")
        if (hours > 0 || days > 0) append("${hours}h ")
        append("${mins}m")
    }.trim()
}

fun formatDurationShort(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(1L)
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
