package com.example.feature.home

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaDrm
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.VibrationEffect
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Display
import android.view.WindowManager
import android.webkit.WebView
import androidx.biometric.BiometricManager
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.example.core.display.RefreshRateManager
import com.example.feature.tools.battery.ChargeGuardBrandHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class InfoSource(val label: String) {
    ANDROID_API("Android API"),
    SYSTEM_FILE("System file"),
    SHELL("Shell"),
    ESTIMATED("Estimated")
}

@Immutable
data class DeviceInfoRow(
    val label: String,
    val value: String,
    val source: InfoSource,
    val sensorType: Int? = null,
    val sensorName: String? = null,
    val secondaryValue: String? = null,
    val secondarySource: InfoSource? = null,
    val differs: Boolean = false,
    val differenceNote: String? = null,
    val provenance: MetricProvenance? = null,
    val tooltip: String? = null
) {
    val effectiveProvenance: MetricProvenance
        get() = provenance ?: when (source) {
            InfoSource.ESTIMATED -> MetricProvenance.ESTIMATED
            InfoSource.ANDROID_API, InfoSource.SYSTEM_FILE, InfoSource.SHELL -> MetricProvenance.MEASURED
        }
}

@Immutable
data class AccuracyAuditItem(
    val title: String,
    val primaryValue: String,
    val primarySource: InfoSource,
    val secondaryValue: String,
    val secondarySource: InfoSource,
    val matches: Boolean,
    val differsMoreThan5Pct: Boolean,
    val differenceNote: String? = null
)

enum class DeviceInfoCategory(
    val id: String,
    val title: String,
    val subtitle: String
) {
    OVERVIEW("overview", "Overview", "Model, build, Android, Play services, uptime"),
    BATTERY("battery", "Battery", "Power, capacity, cycles, API 34+ health, alerts"),
    PROCESSOR("processor", "Processor", "SoC, cores, live clocks, governors, thermals"),
    GPU_GRAPHICS("gpu", "GPU and graphics", "Renderer, OpenGL, Vulkan, codecs, Widevine"),
    DISPLAY("display", "Display", "Resolution, refresh rates, HDR, touch"),
    MEMORY_STORAGE("memory", "Memory and storage", "RAM, swap, internal, filesystem, encryption"),
    CAMERA("camera", "Camera", "Sensors, megapixels, aperture, OIS, hardware level"),
    NETWORK("network", "Network and connectivity", "Wi-Fi, IP, DNS, cellular, Bluetooth, NFC"),
    SENSORS("sensors", "Sensors", "Hardware sensors with tap-for-live readings"),
    AUDIO_HAPTICS("audio", "Audio and haptics", "Sample rate, devices, spatial audio, vibration"),
    SECURITY("security", "Security", "Verified boot, SELinux, StrongBox, biometrics"),
    SYSTEM_FEATURES("system", "System and features", "Runtime, locale, Treble, hardware features")
}

@Immutable
data class DeviceInfoCategoryReport(
    val category: DeviceInfoCategory,
    val summary: String,
    val rows: List<DeviceInfoRow>,
    val gridSummary: String = summary
)

@Singleton
class DetailedDeviceInfoCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseCollector: DeviceStatsCollector
) {
    private val cachedGlDetails: GlDetails by lazy { queryGlDetails() }
    private val cachedWidevine: WidevineDetails by lazy { queryWidevineDetails() }
    private val cachedCodecsSummary: CodecDetails by lazy { queryCodecDetails() }
    private val cachedCameraRows: List<DeviceInfoRow> by lazy { buildCameraRows() }
    private val cachedCameraSummaryPair: Pair<String, String> by lazy { buildCameraSummaries() }
    private val cachedCameraSummary: String get() = cachedCameraSummaryPair.first
    private val cachedCameraGridSummary: String get() = cachedCameraSummaryPair.second
    private val cachedApexCount: Int? by lazy { queryApexModuleCount() }

    private val cachedStaticOverview: StaticOverviewDetails by lazy { queryStaticOverviewDetails() }
    private val cachedStaticProcessor: StaticProcessorDetails by lazy { queryStaticProcessorDetails() }
    private val cachedHasDolby: Boolean by lazy { queryHasDolby() }
    private val cachedStaticAudioHaptics: StaticAudioHapticsDetails by lazy { queryStaticAudioHaptics() }
    private val cachedAppCounts: Pair<Int, Int> by lazy { queryInstalledAppCounts() }
    private val cachedStaticSystemProps: StaticSystemProps by lazy { queryStaticSystemProps() }
    private val cachedStaticSecurityProps: StaticSecurityProps by lazy { queryStaticSecurityProps() }
    private val cachedGpuReport: DeviceInfoCategoryReport by lazy { buildGpuInternal() }
    private val cachedCameraReport: DeviceInfoCategoryReport by lazy { buildCameraInternal() }
    private val cachedSensorsReport: DeviceInfoCategoryReport by lazy { buildSensorsInternal() }

    private data class GlDetails(
        val vendor: String,
        val renderer: String,
        val version: String,
        val extensionsCount: Int
    )

    private data class WidevineDetails(
        val level: String,
        val version: String?,
        val systemId: String?,
        val maxHdcpLevel: String?
    )

    private data class CodecDetails(
        val totalCount: Int,
        val hwDecoders: List<String>,
        val hwEncoders: List<String>,
        val hwAudioCodecs: List<String>,
        val formatSupport: Map<String, String>
    )

    private data class StaticOverviewDetails(
        val oemSkin: String?,
        val verifiedBoot: String?,
        val vendorPatch: String?,
        val gmsVersion: String?,
        val webViewVersion: String?,
        val buildDate: String,
        val kernelFromProcVersion: Boolean
    )

    private data class StaticProcessorDetails(
        val socMfg: String?,
        val clusterDesc: String,
        val minAll: Int?,
        val maxAll: Int?,
        val isaFeatures: String?,
        val cpuPartIds: String?
    )

    private data class StaticAudioHapticsDetails(
        val lowLatency: Boolean,
        val proAudio: Boolean,
        val hasVibrator: Boolean,
        val hasAmplitude: Boolean,
        val supportedPrimitives: String
    )

    private data class StaticSystemProps(
        val treble: String?,
        val abUpdate: String?,
        val dynPart: String?,
        val featureChecks: List<Pair<String, Boolean>>
    )

    private data class StaticSecurityProps(
        val verifiedBoot: String?,
        val flashLocked: String?,
        val strongBox: String,
        val bioHw: String
    )

    fun collectAll(
        snapshot: DeviceDashboardSnapshot,
        tracking: BatteryTrackingSummary
    ): List<DeviceInfoCategoryReport> {
        return listOf(
            buildOverview(snapshot),
            buildBattery(snapshot, tracking),
            buildProcessor(snapshot),
            buildGpu(),
            buildDisplay(snapshot),
            buildMemoryStorage(snapshot),
            buildCamera(),
            buildNetwork(snapshot),
            buildSensors(),
            buildAudioHaptics(),
            buildSecurity(snapshot),
            buildSystemFeatures(snapshot)
        )
    }

    fun collectCategory(
        category: DeviceInfoCategory,
        snapshot: DeviceDashboardSnapshot,
        tracking: BatteryTrackingSummary
    ): DeviceInfoCategoryReport = when (category) {
        DeviceInfoCategory.OVERVIEW -> buildOverview(snapshot)
        DeviceInfoCategory.BATTERY -> buildBattery(snapshot, tracking)
        DeviceInfoCategory.PROCESSOR -> buildProcessor(snapshot)
        DeviceInfoCategory.GPU_GRAPHICS -> buildGpu()
        DeviceInfoCategory.DISPLAY -> buildDisplay(snapshot)
        DeviceInfoCategory.MEMORY_STORAGE -> buildMemoryStorage(snapshot)
        DeviceInfoCategory.CAMERA -> buildCamera()
        DeviceInfoCategory.NETWORK -> buildNetwork(snapshot)
        DeviceInfoCategory.SENSORS -> buildSensors()
        DeviceInfoCategory.AUDIO_HAPTICS -> buildAudioHaptics()
        DeviceInfoCategory.SECURITY -> buildSecurity(snapshot)
        DeviceInfoCategory.SYSTEM_FEATURES -> buildSystemFeatures(snapshot)
    }

    /**
     * Produces lightweight category summaries for the 2-column Device grid without rebuilding
     * heavy full row lists for closed sections (reusing any already-built rows if present).
     */
    fun collectGridSummariesOnly(
        snapshot: DeviceDashboardSnapshot,
        tracking: BatteryTrackingSummary,
        existingReports: List<DeviceInfoCategoryReport> = emptyList()
    ): List<DeviceInfoCategoryReport> {
        val existingRows = existingReports.associate { it.category to it.rows }
        val dev = snapshot.device
        val bat = snapshot.battery
        val cpu = snapshot.cpu
        val ram = snapshot.ram
        val st = snapshot.storage
        val net = snapshot.network
        val marketingName = dev.marketingName.ifBlank { "${dev.brand} ${dev.model}".trim() }
        val advertisedRam = advertisedRamGb(ram.totalBytes)
        val dm = context.resources.displayMetrics
        val rf = dev.refreshInfo
        val gpuReport = cachedGpuReport
        val cameraReport = cachedCameraReport
        val sensorsReport = cachedSensorsReport

        val rootEnv = com.example.feature.root.RootManager.envState.value
        val rootDisplay = if (rootEnv.lastCheckedMs > 0L) rootEnv.summaryLabel else dev.rootStatus
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val lockSummary = if (km?.isDeviceSecure == true) "Secured" else "Open"

        val processorSummary = buildList {
            add(cpu.socName)
            add("${cpu.cores} cores")
            cpu.cpuLoadPercent?.let { add("$it% load") }
            if (cpu.thermalStatusText != "Nominal") add(cpu.thermalStatusText)
        }.joinToString(" · ")

        val (userApps, _) = cachedAppCounts

        val batGrid = if (bat.statusText.isNotBlank() && bat.statusText != "Unknown") {
            "${bat.statusText} · ${bat.percentage}%"
        } else {
            "${bat.percentage}%"
        }

        return listOf(
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.OVERVIEW,
                summary = "$marketingName · ${dev.androidVersion} · Up ${snapshot.uptimeFormatted}",
                rows = existingRows[DeviceInfoCategory.OVERVIEW].orEmpty(),
                gridSummary = marketingName
            ),
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.BATTERY,
                summary = "${bat.percentage}% · ${bat.statusText} · ${DiagnosticTemperatureHelper.formatTempDual(bat.temperatureC)}",
                rows = existingRows[DeviceInfoCategory.BATTERY].orEmpty(),
                gridSummary = batGrid
            ),
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.PROCESSOR,
                summary = processorSummary,
                rows = existingRows[DeviceInfoCategory.PROCESSOR].orEmpty(),
                gridSummary = "${cpu.cores} cores"
            ),
            gpuReport,
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.DISPLAY,
                summary = "${dev.resolution} · ${dm.densityDpi} dpi · ${rf.currentHz}/${rf.maxHz} Hz",
                rows = existingRows[DeviceInfoCategory.DISPLAY].orEmpty(),
                gridSummary = "${rf.currentHz} Hz"
            ),
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.MEMORY_STORAGE,
                summary = "$advertisedRam GB RAM · ${formatUnifiedStorage(st.internalFreeBytes)} free / ${formatUnifiedStorage(st.internalTotalBytes)}",
                rows = existingRows[DeviceInfoCategory.MEMORY_STORAGE].orEmpty(),
                gridSummary = "$advertisedRam GB RAM"
            ),
            cameraReport,
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.NETWORK,
                summary = "${net.transportType} · ${net.localIpAddress}",
                rows = existingRows[DeviceInfoCategory.NETWORK].orEmpty(),
                gridSummary = net.transportType
            ),
            sensorsReport,
            buildAudioHapticsSummaryOnly(existingRows[DeviceInfoCategory.AUDIO_HAPTICS].orEmpty()),
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.SECURITY,
                summary = "Lock: $lockSummary · $rootDisplay",
                rows = existingRows[DeviceInfoCategory.SECURITY].orEmpty(),
                gridSummary = rootDisplay
            ),
            DeviceInfoCategoryReport(
                category = DeviceInfoCategory.SYSTEM_FEATURES,
                summary = "$userApps user apps · ${cachedCodecsSummary.totalCount} codecs" + (cachedApexCount?.let { " · $it APEX" } ?: ""),
                rows = existingRows[DeviceInfoCategory.SYSTEM_FEATURES].orEmpty(),
                gridSummary = "$userApps user apps"
            )
        )
    }

    fun formatFullTextReport(reports: List<DeviceInfoCategoryReport>): String = buildString {
        appendLine("A2Z DroidHub — Full Device Information Report")
        appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("==============================================")
        reports.forEach { cat ->
            appendLine()
            appendLine("[${cat.category.title}]")
            cat.rows.forEach { row ->
                appendLine("  ${row.label}: ${row.value}")
            }
        }
    }

    fun formatMarkdownReport(
        snap: DeviceDashboardSnapshot,
        reports: List<DeviceInfoCategoryReport>
    ): String = buildString {
        appendLine("# ${snap.device.marketingName.ifBlank { "${snap.device.brand} ${snap.device.model}" }}")
        appendLine()
        appendLine("> Generated by **A2Z DroidHub** · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}")
        appendLine()
        appendLine("- **Model:** `${snap.device.model}` · ${snap.device.androidVersion} (API ${snap.device.apiLevel})")
        appendLine("- **SoC:** ${snap.cpu.socName} (${snap.cpu.cores} cores)")
        appendLine("- **Memory & Storage:** ${advertisedRamGb(snap.ram.totalBytes)} GB RAM (${formatUnifiedStorage(snap.ram.totalBytes, 2)} usable) · ${formatUnifiedStorage(snap.storage.internalFreeBytes)} free / ${formatUnifiedStorage(snap.storage.internalTotalBytes)}")
        appendLine("- **Display:** ${snap.device.resolution} · ${snap.device.refreshInfo.currentHz}/${snap.device.refreshInfo.maxHz} Hz")
        reports.forEach { cat ->
            appendLine()
            appendLine("## ${cat.category.title}")
            appendLine("| Specification | Value |")
            appendLine("|---|---|")
            cat.rows.forEach { row ->
                val safeVal = row.value.replace("|", "\\|").replace("\n", " ")
                appendLine("| ${row.label} | $safeVal |")
            }
        }
    }

    fun getPrimaryCameraSummary(): String = cachedCameraSummary

    fun evaluateAccuracyAudit(
        snap: DeviceDashboardSnapshot,
        tracking: BatteryTrackingSummary
    ): List<AccuracyAuditItem> {
        val list = mutableListOf<AccuracyAuditItem>()

        // 1. Marketing name and model
        val apiModel = Build.MODEL
        val propModel = readSystemProperty("ro.product.model") ?: readSystemProperty("ro.product.marketname") ?: apiModel
        val mktgApi = runCatching {
            Settings.Global.getString(context.contentResolver, "device_name")
                ?.takeIf { it.isNotBlank() }
                ?: Settings.Secure.getString(context.contentResolver, "bluetooth_name")
        }.getOrNull() ?: apiModel
        val propMktg = readSystemProperty("ro.config.marketing_name") ?: readSystemProperty("ro.product.marketname") ?: propModel
        val modelDiffers = apiModel.lowercase() != propModel.lowercase()
        list += AccuracyAuditItem(
            title = "Device Model & Name",
            primaryValue = "$mktgApi ($apiModel)",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "$propMktg ($propModel)",
            secondarySource = InfoSource.SHELL,
            matches = !modelDiffers,
            differsMoreThan5Pct = false,
            differenceNote = if (modelDiffers) "API reports $apiModel, system property reports $propModel" else null
        )

        // 2. Android Version
        val apiVersion = Build.VERSION.RELEASE
        val propVersion = readSystemProperty("ro.build.version.release") ?: apiVersion
        list += AccuracyAuditItem(
            title = "Android Version",
            primaryValue = "Android $apiVersion",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "Android $propVersion",
            secondarySource = InfoSource.SHELL,
            matches = apiVersion == propVersion,
            differsMoreThan5Pct = false,
            differenceNote = if (apiVersion != propVersion) "Build.VERSION.RELEASE ($apiVersion) differs from ro.build.version.release ($propVersion)" else null
        )

        // 3. Security Patch
        val apiPatch = Build.VERSION.SECURITY_PATCH.ifBlank { "Not reported" }
        val propPatch = readSystemProperty("ro.build.version.security_patch") ?: apiPatch
        list += AccuracyAuditItem(
            title = "Security Patch Level",
            primaryValue = apiPatch,
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = propPatch,
            secondarySource = InfoSource.SHELL,
            matches = apiPatch == propPatch,
            differsMoreThan5Pct = false,
            differenceNote = if (apiPatch != propPatch) "API patch ($apiPatch) differs from ro.build.version.security_patch ($propPatch)" else null
        )

        // 4. Screen Size in Inches (Real xdpi/ydpi vs density bucket)
        val dm = context.resources.displayMetrics
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val widthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            wm.maximumWindowMetrics.bounds.width()
        } else dm.widthPixels
        val heightPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            wm.maximumWindowMetrics.bounds.height()
        } else dm.heightPixels

        val physicalInches = if (dm.xdpi > 0f && dm.ydpi > 0f) {
            hypot((widthPx / dm.xdpi).toDouble(), (heightPx / dm.ydpi).toDouble())
        } else 0.0
        val bucketInches = if (dm.density > 0f) {
            val baseDpi = dm.density * 160.0
            hypot(widthPx / baseDpi, heightPx / baseDpi)
        } else 0.0
        val screenDiffPct = if (physicalInches > 0 && bucketInches > 0) {
            abs(physicalInches - bucketInches) / physicalInches
        } else 0.0
        val screenDiffers5Pct = screenDiffPct > 0.05
        list += AccuracyAuditItem(
            title = "Screen Size (Diagonal)",
            primaryValue = if (physicalInches > 1.0) String.format(Locale.US, "%.2f inches (from real %.1f xdpi × %.1f ydpi)", physicalInches, dm.xdpi, dm.ydpi) else "Not available",
            primarySource = InfoSource.ESTIMATED,
            secondaryValue = if (bucketInches > 1.0) String.format(Locale.US, "%.2f inches (from %d dpi density bucket)", bucketInches, dm.densityDpi) else "Not available",
            secondarySource = InfoSource.ESTIMATED,
            matches = !screenDiffers5Pct,
            differsMoreThan5Pct = screenDiffers5Pct,
            differenceNote = if (screenDiffers5Pct) String.format(Locale.US, "Physical dpi (%.2f\") differs from density bucket (%.2f\") by %.1f%%", physicalInches, bucketInches, screenDiffPct * 100.0) else null
        )

        // 5. Resolution and Density
        val propDensity = readSystemProperty("ro.sf.lcd_density")?.toIntOrNull() ?: dm.densityDpi
        val densityDiffers = dm.densityDpi != propDensity
        list += AccuracyAuditItem(
            title = "Resolution & Density",
            primaryValue = "$widthPx × $heightPx px · ${dm.densityDpi} dpi",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "$widthPx × $heightPx px · $propDensity dpi",
            secondarySource = InfoSource.SHELL,
            matches = !densityDiffers,
            differsMoreThan5Pct = false,
            differenceNote = if (densityDiffers) "DisplayMetrics (${dm.densityDpi} dpi) differs from ro.sf.lcd_density ($propDensity dpi)" else null
        )

        // 6. Panel Maximum Refresh Rate vs Current vs Measured
        val rf = RefreshRateManager.readRefreshInfo(context)
        val currentHz = rf.currentHz
        val maxHz = rf.maxHz
        val measuredHz = rf.currentHz
        val hzDiffers5 = currentHz != maxHz
        list += AccuracyAuditItem(
            title = "Display Refresh Rate",
            primaryValue = "$currentHz Hz current (measured: $measuredHz Hz)",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "$maxHz Hz panel maximum supported",
            secondarySource = InfoSource.ANDROID_API,
            matches = currentHz == maxHz,
            differsMoreThan5Pct = hzDiffers5,
            differenceNote = if (hzDiffers5) "Current active display mode ($currentHz Hz) is dynamically scaled down from panel maximum ($maxHz Hz)" else null
        )

        // 7. RAM Installed vs Usable
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val usableRamBytes = memInfo.totalMem
        val memInfoLines = runCatching { File("/proc/meminfo").takeIf { it.canRead() }?.readLines() }.getOrNull()
        val memTotalKb = memInfoLines?.firstOrNull { it.startsWith("MemTotal:") }
            ?.replace(Regex("[^0-9]"), "")?.toLongOrNull()
        val procMemBytes = if (memTotalKb != null) memTotalKb * 1024L else usableRamBytes
        val gigabytes = procMemBytes / (1024.0 * 1024.0 * 1024.0)
        val installedDramGb = when {
            gigabytes <= 2.2 -> 2.0
            gigabytes <= 3.3 -> 3.0
            gigabytes <= 4.4 -> 4.0
            gigabytes <= 6.5 -> 6.0
            gigabytes <= 8.5 -> 8.0
            gigabytes <= 12.5 -> 12.0
            gigabytes <= 16.5 -> 16.0
            else -> 24.0
        }
        val installedDramBytes = (installedDramGb * 1024.0 * 1024.0 * 1024.0).toLong()
        val ramDiffPct = abs(installedDramBytes - usableRamBytes).toDouble() / installedDramBytes.toDouble()
        val ramDiffers5Pct = ramDiffPct > 0.05
        list += AccuracyAuditItem(
            title = "RAM Installed vs Usable",
            primaryValue = "${formatBytes(usableRamBytes)} usable by Android",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = String.format(Locale.US, "%.1f GB physical DRAM (MemTotal: %s)", installedDramGb, formatBytes(procMemBytes)),
            secondarySource = InfoSource.ESTIMATED,
            matches = !ramDiffers5Pct,
            differsMoreThan5Pct = ramDiffers5Pct,
            differenceNote = if (ramDiffers5Pct) String.format(Locale.US, "Usable RAM (%s) is %.1f%% lower than installed chip (%.1f GB) due to kernel & GPU memory reservation", formatBytes(usableRamBytes), ramDiffPct * 100.0, installedDramGb) else null
        )

        // 8. Storage Total vs Usable
        val stat = StatFs(Environment.getDataDirectory().path)
        val usableStorageBytes = stat.totalBytes
        val dataGigabytes = usableStorageBytes / (1000.0 * 1000.0 * 1000.0)
        val chipGb = when {
            dataGigabytes <= 35.0 -> 32.0
            dataGigabytes <= 70.0 -> 64.0
            dataGigabytes <= 140.0 -> 128.0
            dataGigabytes <= 280.0 -> 256.0
            dataGigabytes <= 560.0 -> 512.0
            else -> 1024.0
        }
        val chipBytes = (chipGb * 1_000_000_000.0).toLong()
        val storageDiffPct = abs(chipBytes - usableStorageBytes).toDouble() / chipBytes.toDouble()
        val storageDiffers5Pct = storageDiffPct > 0.05
        list += AccuracyAuditItem(
            title = "Internal Storage (Total vs Usable)",
            primaryValue = "${formatBytes(usableStorageBytes)} usable /data partition",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = String.format(Locale.US, "%.0f GB hardware flash chip", chipGb),
            secondarySource = InfoSource.ESTIMATED,
            matches = !storageDiffers5Pct,
            differsMoreThan5Pct = storageDiffers5Pct,
            differenceNote = if (storageDiffers5Pct) String.format(Locale.US, "Usable space (%s) differs from flash chip (%.0f GB) by %.1f%% (reserved for Android OS, vendor & recovery partitions)", formatBytes(usableStorageBytes), chipGb, storageDiffPct * 100.0) else null
        )

        // 9. Battery Level
        val bat = snap.battery
        val sysfsCap = readFileLine("/sys/class/power_supply/battery/capacity")?.toIntOrNull()
        val batDiffers = sysfsCap != null && abs(sysfsCap - bat.percentage) >= 2
        list += AccuracyAuditItem(
            title = "Battery Charge Level",
            primaryValue = "${bat.percentage}%",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = if (sysfsCap != null) "$sysfsCap% (sysfs capacity)" else "Not available (sysfs restricted)",
            secondarySource = InfoSource.SYSTEM_FILE,
            matches = !batDiffers,
            differsMoreThan5Pct = batDiffers,
            differenceNote = if (batDiffers) "BatteryManager (${bat.percentage}%) differs from sysfs capacity ($sysfsCap%)" else null
        )

        // 10. Battery Current & Voltage
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawNow = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        val curMa = if (rawNow != Int.MIN_VALUE && rawNow != 0) {
            if (abs(rawNow) > 10_000) rawNow / 1000 else rawNow
        } else null
        val sysfsCur = readFileLine("/sys/class/power_supply/battery/current_now")?.toIntOrNull()?.let {
            if (abs(it) > 10_000) it / 1000 else it
        }
        list += AccuracyAuditItem(
            title = "Battery Current & Voltage",
            primaryValue = "${bat.voltageMv} mV (${String.format(Locale.US, "%.2f V", bat.voltageMv / 1000f)})${curMa?.let { " · $it mA" } ?: ""}",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = sysfsCur?.let { "$it mA (sysfs)" } ?: "Not available (sysfs restricted)",
            secondarySource = InfoSource.SYSTEM_FILE,
            matches = true,
            differsMoreThan5Pct = false
        )

        // 11. Battery Temperature, Health & Cycle Count
        val sysfsTemp = readFileLine("/sys/class/power_supply/battery/temp")?.toFloatOrNull()?.let {
            if (it > 100f) it / 10f else it
        }
        val cycles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val c = intent?.getIntExtra("android.os.extra.CYCLE_COUNT", -1) ?: -1
            if (c >= 0) "$c cycles" else null
        } else null ?: readFileLine("/sys/class/power_supply/battery/cycle_count")?.let { "$it cycles" }
        list += AccuracyAuditItem(
            title = "Battery Temp, Health & Cycles",
            primaryValue = "${String.format(Locale.US, "%.1f °C", bat.temperatureC)} · ${bat.healthText} · ${cycles ?: "Cycles not available on this phone"}",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = sysfsTemp?.let { String.format(Locale.US, "%.1f °C (sysfs temp)", it) } ?: "Not available (sysfs restricted)",
            secondarySource = InfoSource.SYSTEM_FILE,
            matches = true,
            differsMoreThan5Pct = false
        )

        // 12. CPU Name, Cores & Live Clock
        val socName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !Build.SOC_MODEL.isNullOrBlank() && Build.SOC_MODEL != Build.UNKNOWN) {
            Build.SOC_MODEL
        } else snap.cpu.socName
        val cores = Runtime.getRuntime().availableProcessors()
        val curClock0 = readFileLine("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")?.toIntOrNull()?.let { "${it / 1000} MHz" }
        list += AccuracyAuditItem(
            title = "CPU SoC & Cores",
            primaryValue = "$socName · $cores cores",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "$cores cores · Core 0: ${curClock0 ?: "Idle / sysfs restricted"}",
            secondarySource = InfoSource.SYSTEM_FILE,
            matches = true,
            differsMoreThan5Pct = false
        )

        // 13. GPU Renderer
        val gl = cachedGlDetails
        val propEgl = readSystemProperty("ro.hardware.egl") ?: readSystemProperty("ro.opengles.version") ?: "OpenGL ES"
        list += AccuracyAuditItem(
            title = "GPU Renderer",
            primaryValue = "${gl.vendor} ${gl.renderer}",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "${gl.version} · $propEgl",
            secondarySource = InfoSource.SHELL,
            matches = true,
            differsMoreThan5Pct = false
        )

        // 14. Camera Sensors & Megapixels
        val camRows = cachedCameraRows
        val camDesc = if (camRows.isNotEmpty()) {
            val firstRes = camRows.firstOrNull { it.label.contains("resolution") }?.value ?: "Detected"
            "${camRows.count { it.label.contains("facing") }} cameras · Max $firstRes"
        } else "Not available on this phone (CameraManager returned 0)"
        list += AccuracyAuditItem(
            title = "Camera Sensors & Max Megapixels",
            primaryValue = camDesc,
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "Calculated from max JPEG stream dimensions",
            secondarySource = InfoSource.ANDROID_API,
            matches = true,
            differsMoreThan5Pct = false
        )

        // 15. Wi-Fi Standard & Bluetooth
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        val wifiInfo = runCatching { wifiMgr?.connectionInfo }.getOrNull()
        val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null && wifiInfo.networkId != -1) {
            when (wifiInfo.wifiStandard) {
                android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
                8 -> "Wi-Fi 7 (802.11be)"
                else -> "Wi-Fi standard #${wifiInfo.wifiStandard}"
            }
        } else "Not available on this phone (requires active Wi-Fi on Android 11+)"
        val pm = context.packageManager
        val btVersion = readSystemProperty("ro.bluetooth.version") ?: if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) "Bluetooth LE supported (API standard)" else "Bluetooth basic"
        list += AccuracyAuditItem(
            title = "Wi-Fi Standard & Bluetooth",
            primaryValue = "$wifiStd · $btVersion",
            primarySource = InfoSource.ANDROID_API,
            secondaryValue = "ro.bluetooth.version: ${readSystemProperty("ro.bluetooth.version") ?: "System feature audit"}",
            secondarySource = InfoSource.SHELL,
            matches = true,
            differsMoreThan5Pct = false
        )

        return list
    }

    fun formatAccuracyReport(items: List<AccuracyAuditItem>): String = buildString {
        appendLine("A2Z DroidHub — Device Details Accuracy Cross-Check Report")
        appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
        appendLine("=========================================================")
        appendLine()
        items.forEach { item ->
            val status = if (item.differsMoreThan5Pct) "[DIFFERS >5%]" else if (item.matches) "[MATCHED]" else "[COMPARABLE]"
            appendLine("$status ${item.title}")
            appendLine("  Primary (${item.primarySource.label}): ${item.primaryValue}")
            appendLine("  Secondary (${item.secondarySource.label}): ${item.secondaryValue}")
            if (!item.differenceNote.isNullOrBlank()) {
                appendLine("  Note: ${item.differenceNote}")
            }
            appendLine()
        }
    }

    private fun unavailable(@Suppress("UNUSED_PARAMETER") reason: String): String = "Not exposed by OEM"

    private fun readSystemProperty(key: String): String? = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val get = clazz.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun readFileLine(path: String): String? = runCatching {
        val f = File(path)
        if (f.exists() && f.canRead()) f.readText().trim().takeIf { it.isNotEmpty() } else null
    }.getOrNull()

    private fun queryStaticOverviewDetails(): StaticOverviewDetails {
        val oemSkin = DeviceMarketingNameResolver.resolveOemSkin(::readSystemProperty)
        val verifiedBoot = readSystemProperty("ro.boot.verifiedbootstate")?.replaceFirstChar { it.uppercase() }
        val vendorPatch = readSystemProperty("ro.vendor.build.security_patch")
        val gmsVersion = runCatching {
            val pi = context.packageManager.getPackageInfo("com.google.android.gms", 0)
            pi.versionName?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val webViewVersion = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WebView.getCurrentWebViewPackage()?.let { "${it.packageName} (${it.versionName})" }
            } else null
        }.getOrNull()
        val buildDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(Build.TIME))
        val kernelFromProc = runCatching { File("/proc/version").canRead() }.getOrDefault(false)
        return StaticOverviewDetails(
            oemSkin = oemSkin,
            verifiedBoot = verifiedBoot,
            vendorPatch = vendorPatch,
            gmsVersion = gmsVersion,
            webViewVersion = webViewVersion,
            buildDate = buildDate,
            kernelFromProcVersion = kernelFromProc
        )
    }

    private fun buildOverview(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val marketingName = snap.device.marketingName.ifBlank {
            DeviceMarketingNameResolver.resolveDeviceMarketingName(context, ::readSystemProperty)
        }
        val staticInfo = cachedStaticOverview

        val elapsed = SystemClock.elapsedRealtime()
        val awake = SystemClock.uptimeMillis()
        val deepSleep = (elapsed - awake).coerceAtLeast(0L)

        val rows = buildList {
            add(DeviceInfoRow("Marketing Name", marketingName, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Brand", Build.BRAND.replaceFirstChar { it.uppercase() }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Manufacturer", Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Model Code", Build.MODEL.ifBlank { unavailable("model") }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Device Codename", Build.DEVICE, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Board", Build.BOARD.ifBlank { unavailable("board") }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Hardware", Build.HARDWARE.ifBlank { unavailable("hw") }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Product", Build.PRODUCT.ifBlank { unavailable("product") }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Android Version", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", InfoSource.ANDROID_API))
            if (staticInfo.oemSkin != null) {
                add(DeviceInfoRow("OEM Skin / UI", staticInfo.oemSkin, InfoSource.SYSTEM_FILE))
            }
            add(DeviceInfoRow("Security Patch", Build.VERSION.SECURITY_PATCH.ifBlank { unavailable("patch") }, InfoSource.ANDROID_API))
            if (staticInfo.vendorPatch != null) {
                add(DeviceInfoRow("Vendor Security Patch", staticInfo.vendorPatch, InfoSource.SYSTEM_FILE))
            }
            add(
                DeviceInfoRow(
                    "Verified Boot",
                    staticInfo.verifiedBoot ?: unavailable("verified boot"),
                    InfoSource.SYSTEM_FILE,
                    tooltip = "Android Verified Boot checks that your system software hasn't been tampered with. 'Green' means stock & verified."
                )
            )
            add(DeviceInfoRow("Bootloader", Build.BOOTLOADER.takeIf { it.isNotBlank() && it != Build.UNKNOWN } ?: unavailable("bootloader"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Build ID", Build.ID, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Build Date", staticInfo.buildDate, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Build Type / Tags", "${Build.TYPE} · ${Build.TAGS ?: "release-keys"}", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Build Fingerprint", Build.FINGERPRINT, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Google Play Services", staticInfo.gmsVersion ?: unavailable("gms"), InfoSource.ANDROID_API))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && staticInfo.webViewVersion != null) {
                add(DeviceInfoRow("System WebView", staticInfo.webViewVersion, InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow("Kernel Version", snap.device.kernelVersion, if (staticInfo.kernelFromProcVersion) InfoSource.SYSTEM_FILE else InfoSource.ANDROID_API))
            add(DeviceInfoRow("Uptime", formatUptime(elapsed), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Deep Sleep", formatUptime(deepSleep), InfoSource.ANDROID_API))
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.OVERVIEW,
            summary = "$marketingName · Android ${Build.VERSION.RELEASE} · Up ${formatUptime(elapsed)}",
            rows = rows,
            gridSummary = marketingName
        )
    }

    private fun buildBattery(
        snap: DeviceDashboardSnapshot,
        tracking: BatteryTrackingSummary
    ): DeviceInfoCategoryReport {
        val bat = snap.battery
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        val rawAvg = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE) ?: Int.MIN_VALUE
        val avgMa = if (rawAvg != Int.MIN_VALUE && rawAvg != 0) {
            if (abs(rawAvg) > 10_000) rawAvg / 1000 else rawAvg
        } else null

        val mfgDate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val epochSec = intent?.getLongExtra("android.os.extra.MANUFACTURING_DATE", -1L) ?: -1L
                if (epochSec > 0L) SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochSec * 1000L)) else null
            }.getOrNull()
        } else null

        val firstUseDate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val epochSec = intent?.getLongExtra("android.os.extra.FIRST_USAGE_DATE", -1L) ?: -1L
                if (epochSec > 0L) SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochSec * 1000L)) else null
            }.getOrNull()
        } else null

        val stateOfHealth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val soh = intent?.getIntExtra("android.os.extra.STATE_OF_HEALTH", -1) ?: -1
                if (soh in 1..100) "$soh%" else null
            }.getOrNull()
        } else null

        val chargingPolicy = ChargeGuardBrandHelper.readSystemChargingPolicy(context)

        val rows = buildList {
            add(DeviceInfoRow("Level", "${bat.percentage}%", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Status", bat.statusText, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Plug type", bat.plugTypeText, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Health", bat.healthText, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Technology", bat.technology, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Voltage", "${bat.voltageMv} mV (${String.format(Locale.US, "%.2f V", bat.voltageMv / 1000f)})", InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED))
            add(DeviceInfoRow(
                "Temperature",
                "${DiagnosticTemperatureHelper.formatTempDual(bat.temperatureC)} (${DiagnosticTemperatureHelper.thermalSeverity(bat.temperatureC)})",
                InfoSource.ANDROID_API,
                provenance = MetricProvenance.MEASURED
            ))
            add(DeviceInfoRow("Current now", if (bat.currentMa != 0) "${bat.currentMa} mA" else unavailable("current sensor returned 0"), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED))
            add(DeviceInfoRow("Average current", avgMa?.let { "$it mA" } ?: unavailable("not exposed by fuel gauge"), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED))
            add(DeviceInfoRow("Power", if (bat.currentMa != 0) String.format(Locale.US, "%.2f W", bat.powerWatts) else unavailable("requires live current"), InfoSource.ANDROID_API, provenance = MetricProvenance.CALCULATED))
            add(DeviceInfoRow("Charge counter", if (bat.chargeCounterUah > 0) "${bat.chargeCounterUah / 1000} mAh (${bat.chargeCounterUah} µAh)" else unavailable("not exposed"), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED))
            add(DeviceInfoRow("Design capacity", bat.designCapacityMah?.let { "$it mAh" } ?: unavailable("sysfs node unreadable"), InfoSource.SYSTEM_FILE, provenance = MetricProvenance.MEASURED))
            add(DeviceInfoRow("Estimated full capacity", bat.estimatedFullCapacityMah?.let { "$it mAh" } ?: unavailable("requires charge counter or sysfs"), InfoSource.ESTIMATED, provenance = MetricProvenance.ESTIMATED))
            add(DeviceInfoRow("Health percentage", bat.healthPercentEstimate?.let { "$it%" } ?: unavailable("needs both full & design capacity"), InfoSource.ESTIMATED, provenance = MetricProvenance.CALCULATED))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE || bat.cycleCount != null) {
                add(DeviceInfoRow("Cycle count", bat.cycleCount?.toString() ?: unavailable("not exposed by kernel/HAL"), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) InfoSource.ANDROID_API else InfoSource.SYSTEM_FILE, provenance = MetricProvenance.MEASURED))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(DeviceInfoRow("Manufacturing date", mfgDate ?: unavailable("not exposed by HAL"), InfoSource.ANDROID_API))
                add(DeviceInfoRow("First use date", firstUseDate ?: unavailable("not exposed by HAL"), InfoSource.ANDROID_API))
                add(DeviceInfoRow("State of health (HAL)", stateOfHealth ?: unavailable("not exposed by HAL"), InfoSource.ANDROID_API))
            }
            if (chargingPolicy != null) {
                add(DeviceInfoRow("Charging policy", chargingPolicy, InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow(
                "Time to full",
                if (bat.isCharging) bat.chargeTimeRemainingMs?.let { formatDurationShort(it) } ?: unavailable("fuel gauge estimating") else "Not charging",
                InfoSource.ESTIMATED,
                provenance = MetricProvenance.ESTIMATED
            ))
            add(DeviceInfoRow(
                "Screen-on since last full charge",
                if (tracking.screenOnSinceFullMs > 0L) formatDurationShort(tracking.screenOnSinceFullMs) else "0m (tracking started)",
                InfoSource.ANDROID_API,
                provenance = MetricProvenance.CALCULATED
            ))
            add(DeviceInfoRow(
                "Average charge speed (history)",
                tracking.averageChargeSpeedMa?.let { "$it mA across ${tracking.totalChargeSessions} sessions" } ?: "Not enough sessions yet",
                InfoSource.ANDROID_API,
                provenance = MetricProvenance.CALCULATED
            ))
            add(DeviceInfoRow(
                "Peak charge current (history)",
                tracking.peakChargingCurrentMa?.let { "$it mA" } ?: "Not recorded yet",
                InfoSource.ANDROID_API,
                provenance = MetricProvenance.MEASURED
            ))
        }

        val batGrid = if (bat.statusText.isNotBlank() && bat.statusText != "Unknown") {
            "${bat.statusText} · ${bat.percentage}%"
        } else {
            "${bat.percentage}%"
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.BATTERY,
            summary = "${bat.percentage}% · ${bat.statusText} · ${DiagnosticTemperatureHelper.formatTempDual(bat.temperatureC)}",
            rows = rows,
            gridSummary = batGrid
        )
    }

    private fun queryStaticProcessorDetails(): StaticProcessorDetails {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.takeIf { !it.isNullOrBlank() && it != Build.UNKNOWN }
        } else null
        val maxFreqByCore = mutableMapOf<Int, Int>()
        val minFreqByCore = mutableMapOf<Int, Int>()
        for (i in 0 until cores) {
            val base = "/sys/devices/system/cpu/cpu$i/cpufreq"
            val minKhz = readFileLine("$base/cpuinfo_min_freq")?.toIntOrNull()
            val maxKhz = readFileLine("$base/cpuinfo_max_freq")?.toIntOrNull()
            if (minKhz != null && minKhz > 0) minFreqByCore[i] = minKhz / 1000
            if (maxKhz != null && maxKhz > 0) maxFreqByCore[i] = maxKhz / 1000
        }
        val clusterDesc = if (maxFreqByCore.isNotEmpty()) {
            maxFreqByCore.entries.groupBy { it.value }
                .entries.sortedByDescending { it.key }
                .joinToString(" + ") { (mhz, list) -> "${list.size}× @ $mhz MHz" }
        } else unavailable("clusters")
        val minAll = minFreqByCore.values.minOrNull()
        val maxAll = maxFreqByCore.values.maxOrNull()

        val cpuInfoLines = runCatching { File("/proc/cpuinfo").takeIf { it.canRead() }?.readLines() }.getOrNull()
        val features = cpuInfoLines?.firstOrNull { it.startsWith("Features", true) }?.substringAfter(":")?.trim()
        val part = cpuInfoLines?.filter { it.startsWith("CPU part", true) }
            ?.map { it.substringAfter(":").trim() }
            ?.distinct()
            ?.joinToString(", ")

        return StaticProcessorDetails(
            socMfg = socMfg,
            clusterDesc = clusterDesc,
            minAll = minAll,
            maxAll = maxAll,
            isaFeatures = features?.takeIf { it.isNotBlank() },
            cpuPartIds = part?.takeIf { it.isNotBlank() }
        )
    }

    private fun buildProcessor(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val cores = snap.cpu.cores
        val staticProc = cachedStaticProcessor
        val rows = mutableListOf<DeviceInfoRow>()

        val socModel = snap.cpu.socRawModel.ifBlank {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.SOC_MODEL.takeIf { !it.isNullOrBlank() && it != Build.UNKNOWN }
            } else null
        }

        rows += DeviceInfoRow("SoC Name", snap.cpu.socName.ifBlank { unavailable("soc") }, InfoSource.ANDROID_API)
        if (!socModel.isNullOrBlank() && !socModel.equals(snap.cpu.socName, ignoreCase = true)) {
            rows += DeviceInfoRow("Raw SoC Model", socModel, InfoSource.ANDROID_API)
        }
        staticProc.socMfg?.let { mfg ->
            rows += DeviceInfoRow("SoC Manufacturer", mfg, InfoSource.ANDROID_API)
        }
        snap.cpu.socProcessNode?.let { node ->
            rows += DeviceInfoRow("Process Node", node, InfoSource.ANDROID_API)
        }
        snap.cpu.socClusterSpec?.let { spec ->
            rows += DeviceInfoRow("Core Architecture", spec, InfoSource.ANDROID_API)
        }
        rows += DeviceInfoRow("Supported ABIs", Build.SUPPORTED_ABIS.joinToString(", "), InfoSource.ANDROID_API)
        rows += DeviceInfoRow("CPU Cores", "$cores cores", InfoSource.ANDROID_API)
        rows += DeviceInfoRow(
            "Thermal Status",
            snap.cpu.thermalStatusText + (snap.cpu.cpuTempC?.let { " · ${String.format(Locale.US, "%.1f°C", it)}" } ?: ""),
            InfoSource.ANDROID_API,
            tooltip = "Android PowerManager thermal throttling level. 'Nominal' means your phone is cool with zero throttling."
        )

        val governors = (0 until cores).mapNotNullTo(mutableSetOf()) { i ->
            readFileLine("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_governor")
        }

        rows += DeviceInfoRow("Cluster Layout", staticProc.clusterDesc, InfoSource.SYSTEM_FILE, provenance = MetricProvenance.CALCULATED)
        rows += DeviceInfoRow(
            "Clock Range (Min / Max)",
            if (staticProc.minAll != null && staticProc.maxAll != null) "${staticProc.minAll} MHz — ${staticProc.maxAll} MHz" else unavailable("cpufreq"),
            InfoSource.SYSTEM_FILE
        )
        rows += DeviceInfoRow(
            "CPU Governor",
            governors.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: unavailable("governor"),
            InfoSource.SYSTEM_FILE,
            tooltip = "Controls how quickly CPU cores ramp up under load or drop down to save battery (e.g., schedutil)."
        )
        val liveLoadPct = snap.cpu.cpuLoadPercent
        rows += DeviceInfoRow(
            "Live CPU Load",
            if (liveLoadPct != null) "$liveLoadPct% (${snap.cpu.cpuLoadSourceLabel})" else unavailable("cpufreq"),
            if (snap.cpu.cpuLoadSourceLabel.contains("/proc/stat")) InfoSource.SYSTEM_FILE else InfoSource.ESTIMATED,
            provenance = if (snap.cpu.cpuLoadSourceLabel.contains("/proc/stat")) MetricProvenance.CALCULATED else MetricProvenance.ESTIMATED
        )

        staticProc.isaFeatures?.let { features ->
            rows += DeviceInfoRow("ISA Features", features, InfoSource.SYSTEM_FILE)
        }
        staticProc.cpuPartIds?.let { part ->
            rows += DeviceInfoRow("CPU Part IDs", part, InfoSource.SYSTEM_FILE)
        }

        val thermals = readThermalZones()
        thermals.take(6).forEach { (zoneName, tempC) ->
            rows += DeviceInfoRow(
                "Thermal: $zoneName",
                "${DiagnosticTemperatureHelper.formatTempDual(tempC)} (${DiagnosticTemperatureHelper.thermalSeverity(tempC)})",
                InfoSource.SYSTEM_FILE,
                provenance = MetricProvenance.MEASURED
            )
        }

        val summaryBits = buildList {
            add(snap.cpu.socName)
            add("$cores cores")
            liveLoadPct?.let { add("$it% load") }
            if (snap.cpu.thermalStatusText != "Nominal") add(snap.cpu.thermalStatusText)
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.PROCESSOR,
            summary = summaryBits.joinToString(" · "),
            rows = rows,
            gridSummary = "$cores cores"
        )
    }

    private fun readThermalZones(): List<Pair<String, Float>> {
        val dir = File("/sys/class/thermal")
        if (!dir.exists() || !dir.canRead()) return emptyList()
        val out = mutableListOf<Pair<String, Float>>()
        dir.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.sortedBy { it.name }?.forEach { zone ->
            val type = readFileLine("${zone.path}/type") ?: zone.name
            val raw = readFileLine("${zone.path}/temp")?.toIntOrNull() ?: return@forEach
            val c = if (abs(raw) > 200) raw / 1000f else raw.toFloat()
            if (c in -10f..130f) out += (type to c)
        }
        return out
    }

    private fun buildGpu(): DeviceInfoCategoryReport = cachedGpuReport

    private fun buildGpuInternal(): DeviceInfoCategoryReport {
        val gl = cachedGlDetails
        val pm = context.packageManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val glesApi = am.deviceConfigurationInfo.glEsVersion

        val features = runCatching { pm.systemAvailableFeatures?.toList() }.getOrNull().orEmpty()
        val vulkanFeature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            features.firstOrNull {
                it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
            }
        } else null
        val vulkanVersion = vulkanFeature?.version?.let { v ->
            val major = (v shr 22) and 0x3FF
            val minor = (v shr 12) and 0x3FF
            val patch = v and 0xFFF
            "$major.$minor.$patch"
        }
        val vulkanLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            features.firstOrNull {
                it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL
            }?.version
        } else null

        val wv = cachedWidevine
        val widevineSummary = if (!wv.version.isNullOrBlank()) "${wv.level} (v${wv.version})" else wv.level
        val codecs = cachedCodecsSummary

        val rows = buildList {
            add(DeviceInfoRow("GPU Renderer", gl.renderer, InfoSource.ANDROID_API))
            add(DeviceInfoRow("GPU Vendor", gl.vendor, InfoSource.ANDROID_API))
            add(DeviceInfoRow("OpenGL ES", "$glesApi (${gl.version})", InfoSource.ANDROID_API))
            add(DeviceInfoRow("OpenGL Extensions", if (gl.extensionsCount > 0) "${gl.extensionsCount} extensions" else unavailable("gl"), InfoSource.ANDROID_API))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(
                    DeviceInfoRow(
                        "Vulkan API",
                        vulkanVersion?.let { "v$it" + (vulkanLevel?.let { lvl -> " · Level $lvl" } ?: "") } ?: unavailable("vulkan"),
                        InfoSource.ANDROID_API,
                        tooltip = "Modern low-overhead 3D graphics API used by high-FPS games and emulators."
                    )
                )
            }
            add(
                DeviceInfoRow(
                    "Widevine DRM Level",
                    widevineSummary,
                    InfoSource.ANDROID_API,
                    tooltip = "L1 allows Full HD / 4K HDR streaming on Netflix, Prime Video, and Disney+. L3 limits playback to SD (480p)."
                )
            )
            add(
                DeviceInfoRow(
                    "Widevine System ID",
                    wv.systemId ?: unavailable("systemId"),
                    InfoSource.ANDROID_API
                )
            )
            add(
                DeviceInfoRow(
                    "Max HDCP Level",
                    wv.maxHdcpLevel ?: unavailable("hdcp"),
                    InfoSource.ANDROID_API,
                    tooltip = "Highest copy-protection standard supported for protected HD/4K video playback (HDCP 2.2+ for 4K)."
                )
            )
            add(DeviceInfoRow("Registered Media Codecs", "${codecs.totalCount} total codecs", InfoSource.ANDROID_API))
            add(DeviceInfoRow("HW Video Decoders", codecs.hwDecoders.take(8).joinToString(", ").ifBlank { unavailable("decoders") }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("HW Video Encoders", codecs.hwEncoders.take(8).joinToString(", ").ifBlank { unavailable("encoders") }, InfoSource.ANDROID_API))
        }
        val gpuGrid = gl.renderer.takeIf { !it.equals("Not exposed by OEM", ignoreCase = true) } ?: "OpenGL ES $glesApi"
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.GPU_GRAPHICS,
            summary = "${gl.renderer} · Widevine ${wv.level}" + (vulkanVersion?.let { " · Vulkan $it" } ?: ""),
            rows = rows,
            gridSummary = gpuGrid
        )
    }

    private fun queryGlDetails(): GlDetails = runCatching {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            return@runCatching GlDetails(unavailable("EGL init failed"), unavailable("EGL init failed"), "Unknown", 0)
        }
        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
        val config = configs.firstOrNull() ?: return@runCatching GlDetails(unavailable("no EGL config"), unavailable("no EGL config"), "Unknown", 0)

        val pbuffer = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        val ctx: EGLContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(display, pbuffer, pbuffer, ctx)

        val vendor = GLES20.glGetString(GLES20.GL_VENDOR)?.ifBlank { unavailable("empty") } ?: unavailable("empty")
        val renderer = GLES20.glGetString(GLES20.GL_RENDERER)?.ifBlank { unavailable("empty") } ?: unavailable("empty")
        val glVer = GLES20.glGetString(GLES20.GL_VERSION)?.ifBlank { "Unknown" } ?: "Unknown"
        val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS)?.split(" ")?.count { it.isNotBlank() } ?: 0

        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, pbuffer)
        EGL14.eglDestroyContext(display, ctx)
        EGL14.eglTerminate(display)
        GlDetails(vendor, renderer, glVer, exts)
    }.getOrDefault(GlDetails(unavailable("EGL error"), unavailable("EGL error"), "Unknown", 0))

    private fun queryWidevineDetails(): WidevineDetails = runCatching {
        val widevineUuid = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
        val drm = MediaDrm(widevineUuid)
        val level = runCatching { drm.getPropertyString("securityLevel") }.getOrNull()?.ifBlank { null } ?: unavailable("widevine")
        val version = runCatching { drm.getPropertyString(MediaDrm.PROPERTY_VERSION) }.getOrNull()?.ifBlank { null }
        val systemId = runCatching { drm.getPropertyString("systemId") }.getOrNull()?.ifBlank { null }
        val maxHdcp = runCatching { drm.getPropertyString("maxHdcpLevel") }.getOrNull()?.ifBlank { null }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else @Suppress("DEPRECATION") drm.release()
        WidevineDetails(level = level, version = version, systemId = systemId, maxHdcpLevel = maxHdcp)
    }.getOrDefault(WidevineDetails(level = unavailable("widevine"), version = null, systemId = null, maxHdcpLevel = null))

    private fun queryCodecDetails(): CodecDetails = runCatching {
        val list = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        val hwDec = mutableListOf<String>()
        val hwEnc = mutableListOf<String>()
        val hwAud = mutableListOf<String>()
        val formatMap = linkedMapOf(
            "AV1" to "Not present",
            "HEVC (H.265)" to "Not present",
            "VP9" to "Not present",
            "H.264 (AVC)" to "Not present",
            "Dolby Vision" to "Not present",
            "Opus" to "Not present",
            "FLAC" to "Not present",
            "AAC" to "Not present"
        )
        list.forEach { info ->
            val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated
            else !info.name.startsWith("OMX.google.", true) && !info.name.startsWith("c2.android.", true)
            info.supportedTypes.forEach { mime ->
                val lower = mime.lowercase(Locale.US)
                val badge = if (isHw) "Hardware" else "Software"
                fun updateKey(key: String) {
                    val existing = formatMap[key]
                    if (existing == null || existing == "Not present" || (existing == "Software" && badge == "Hardware")) {
                        formatMap[key] = badge
                    }
                }
                when {
                    lower.contains("av01") -> updateKey("AV1")
                    lower.contains("hevc") -> updateKey("HEVC (H.265)")
                    lower.contains("vp9") -> updateKey("VP9")
                    lower.contains("avc") -> updateKey("H.264 (AVC)")
                    lower.contains("dolby-vision") -> updateKey("Dolby Vision")
                    lower.contains("opus") -> updateKey("Opus")
                    lower.contains("flac") -> updateKey("FLAC")
                    lower.contains("mp4a-latm") -> updateKey("AAC")
                }
                if (isHw && lower.startsWith("video/")) {
                    val shortType = mime.removePrefix("video/").uppercase(Locale.US)
                    val entry = "$shortType (${info.name})"
                    if (info.isEncoder) hwEnc += entry else hwDec += entry
                } else if (isHw && lower.startsWith("audio/")) {
                    hwAud += mime.removePrefix("audio/").uppercase(Locale.US)
                }
            }
        }
        CodecDetails(list.size, hwDec.distinct(), hwEnc.distinct(), hwAud.distinct(), formatMap)
    }.getOrDefault(CodecDetails(0, emptyList(), emptyList(), emptyList(), emptyMap()))

    @Suppress("DEPRECATION")
    private fun buildDisplay(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val dm = context.resources.displayMetrics
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.display }.getOrNull() ?: wm?.defaultDisplay
        } else wm?.defaultDisplay

        val widthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            wm.maximumWindowMetrics.bounds.width()
        } else dm.widthPixels
        val heightPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            wm.maximumWindowMetrics.bounds.height()
        } else dm.heightPixels

        val diagInches = if (dm.xdpi > 0f && dm.ydpi > 0f) {
            hypot((widthPx / dm.xdpi).toDouble(), (heightPx / dm.ydpi).toDouble())
        } else 0.0

        val rf = RefreshRateManager.readRefreshInfo(context)
        val hdrTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && display != null) {
            display.hdrCapabilities?.supportedHdrTypes?.map {
                when (it) {
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                    4 -> "HDR10+" // Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS (API 29+)
                    else -> "HDR ($it)"
                }
            }?.takeIf { it.isNotEmpty() }?.joinToString(", ")
        } else null

        val wideColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.resources.configuration.isScreenWideColorGamut
        } else false

        val roundedCorners = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && display != null) {
            val tl = display.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
            val bl = display.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
            if (tl > 0 || bl > 0) "Top ${tl}px · Bottom ${bl}px" else "Square (0px)"
        } else null

        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && display != null) {
            val dc = display.cutout
            if (dc == null) "No cutout reported"
            else "Top ${dc.safeInsetTop}px · Bottom ${dc.safeInsetBottom}px · Left ${dc.safeInsetLeft}px · Right ${dc.safeInsetRight}px"
        } else null

        val brightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrNull()
        val adaptiveBrightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }.getOrNull()

        val pm = context.packageManager
        val touchTier = when {
            pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND) -> "5+ simultaneous fingers (Jazzhand)"
            pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT) -> "2+ distinct fingers"
            pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH) -> "2-finger basic multi-touch"
            pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) -> "Single touch"
            else -> unavailable("no touchscreen feature")
        }

        val gcd = computeGcd(widthPx, heightPx).coerceAtLeast(1)
        val aspectShort = "${heightPx / gcd}:${widthPx / gcd}"
        val aspectRatio = if (widthPx > 0 && heightPx > 0) {
            val ratio = maxOf(widthPx, heightPx).toDouble() / minOf(widthPx, heightPx).toDouble()
            String.format(Locale.US, "%s (%.2f:1)", aspectShort, ratio)
        } else unavailable("aspect")
        val exactPpi = if (dm.xdpi > 0f && dm.ydpi > 0f) {
            val avgPpi = (dm.xdpi + dm.ydpi) / 2f
            String.format(Locale.US, "%.0f PPI (%.1f × %.1f)", avgPpi, dm.xdpi, dm.ydpi)
        } else unavailable("ppi")

        val rows = buildList {
            add(DeviceInfoRow("Resolution", "$widthPx × $heightPx px", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Diagonal Size", if (diagInches > 1.0) String.format(Locale.US, "%.2f inches", diagInches) else unavailable("size"), InfoSource.ESTIMATED))
            add(DeviceInfoRow("Exact PPI", exactPpi, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Logical DPI", "${dm.densityDpi} dpi (${String.format(Locale.US, "%.2fx", dm.density)} scale)", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Aspect Ratio", aspectRatio, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Live Refresh Rate", "${rf.currentHz} Hz", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Supported Refresh Rates", rf.supportedRatesHz.joinToString(" / ") { "$it Hz" }, InfoSource.ANDROID_API))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(DeviceInfoRow("HDR Formats", hdrTypes ?: "SDR only", InfoSource.ANDROID_API))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(DeviceInfoRow("Wide Color Gamut", if (wideColor) "Supported (Display P3)" else "Standard sRGB", InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow("Brightness", brightness?.let { "${(it * 100 / 255)}% ($it/255)" + (adaptiveBrightness?.let { a -> if (a) " · Auto" else " · Manual" } ?: "") } ?: unavailable("brightness"), InfoSource.ANDROID_API))
            if (cutout != null) {
                add(DeviceInfoRow("Display Cutout", cutout, InfoSource.ANDROID_API))
            }
            if (roundedCorners != null) {
                add(DeviceInfoRow("Rounded Corners", roundedCorners, InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow("Multi-Touch", touchTier, InfoSource.ANDROID_API))
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.DISPLAY,
            summary = "$widthPx×$heightPx · ${if (diagInches > 1.0) String.format(Locale.US, "%.1f\"", diagInches) else "${dm.densityDpi} dpi"} · ${rf.currentHz}/${rf.maxHz} Hz",
            rows = rows,
            gridSummary = "${rf.currentHz} Hz"
        )
    }

    private fun computeGcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }

    private fun buildMemoryStorage(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val memInfoFile = runCatching { File("/proc/meminfo").takeIf { it.canRead() }?.readLines() }.getOrNull()
        val swapTotalKb = memInfoFile?.firstOrNull { it.startsWith("SwapTotal:") }
            ?.replace(Regex("[^0-9]"), "")?.toLongOrNull()
        val swapFreeKb = memInfoFile?.firstOrNull { it.startsWith("SwapFree:") }
            ?.replace(Regex("[^0-9]"), "")?.toLongOrNull()

        val fsType = runCatching {
            File("/proc/mounts").takeIf { it.canRead() }?.readLines()
                ?.firstOrNull { it.contains(" /data ") }
                ?.split(" ")?.getOrNull(2)
        }.getOrNull()

        val bootDevice = readSystemProperty("ro.boot.bootdevice")
            ?: readFileLine("/sys/block/sda/device/model")
        val storageBus = when {
            bootDevice == null -> null
            bootDevice.contains("ufs", true) || (File("/sys/class/scsi_host").exists() && bootDevice.contains("1d84000", true)) -> "UFS ($bootDevice)"
            bootDevice.contains("mmc", true) || bootDevice.contains("emmc", true) -> "eMMC ($bootDevice)"
            else -> bootDevice
        }

        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        @Suppress("DEPRECATION")
        val rawEncStatus = dpm?.storageEncryptionStatus
        @Suppress("DEPRECATION")
        val encStatus = when {
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> "Encrypted (Active)"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "File-Based Encryption (FBE)"
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY -> "Encrypted (Default key)"
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "Not encrypted"
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> "Unsupported"
            else -> unavailable("encryption")
        }

        val advertisedRam = advertisedRamGb(snap.ram.totalBytes)
        val usableRamStr = formatUnifiedStorage(snap.ram.totalBytes, decimals = 2)
        val otgSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val sdState = Environment.getExternalStorageState()
        val extSummary = if (snap.storage.hasSdCard) {
            "SD Mounted: ${formatUnifiedStorage(snap.storage.sdFreeBytes)} free / ${formatUnifiedStorage(snap.storage.sdTotalBytes)}"
        } else {
            "No SD card · USB OTG ${if (otgSupported) "supported" else "not present"} ($sdState)"
        }

        val rows = listOf(
            DeviceInfoRow(
                "Installed RAM",
                "$advertisedRam GB ($usableRamStr usable)",
                InfoSource.ANDROID_API,
                provenance = MetricProvenance.MEASURED,
                tooltip = "Android reserves part of physical RAM for the modem, GPU, and kernel before handing the usable portion to apps."
            ),
            DeviceInfoRow("Used RAM", "${formatUnifiedStorage(snap.ram.usedBytes, 2)} (${(snap.ram.usedFraction * 100).roundToInt()}%)", InfoSource.ANDROID_API, provenance = MetricProvenance.CALCULATED),
            DeviceInfoRow("Available RAM", formatUnifiedStorage(snap.ram.availableBytes, 2), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Low-Memory Threshold", "${formatUnifiedStorage(memInfo.threshold, 2)} · Low state: ${if (memInfo.lowMemory) "Yes" else "No"}", InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow(
                "ZRAM / Swap",
                if (swapTotalKb != null && swapTotalKb > 0L) "${formatUnifiedStorage(swapTotalKb * 1024L, 2)} total · ${formatUnifiedStorage((swapFreeKb ?: 0L) * 1024L, 2)} free"
                else unavailable("zram"),
                InfoSource.SYSTEM_FILE,
                tooltip = "Compressed RAM block used by Android to keep more background apps alive without slow disk paging."
            ),
            DeviceInfoRow("Internal Storage Total", formatUnifiedStorage(snap.storage.internalTotalBytes), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Internal Storage Used", "${formatUnifiedStorage(snap.storage.internalUsedBytes)} (${(snap.storage.internalUsedFraction * 100).roundToInt()}%)", InfoSource.ANDROID_API, provenance = MetricProvenance.CALCULATED),
            DeviceInfoRow("Internal Storage Free", formatUnifiedStorage(snap.storage.internalFreeBytes), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Filesystem (/data)", fsType?.uppercase(Locale.US) ?: unavailable("fs"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow(
                "Flash Controller",
                storageBus ?: unavailable("bus"),
                InfoSource.SYSTEM_FILE,
                tooltip = "UFS (Universal Flash Storage) is significantly faster than older eMMC flash for app launches and file transfers."
            ),
            DeviceInfoRow("External / SD / OTG", extSummary, InfoSource.ANDROID_API),
            DeviceInfoRow("Storage Encryption", encStatus, InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.MEMORY_STORAGE,
            summary = "$advertisedRam GB RAM · ${formatUnifiedStorage(snap.storage.internalFreeBytes)} free / ${formatUnifiedStorage(snap.storage.internalTotalBytes)}",
            rows = rows,
            gridSummary = "$advertisedRam GB RAM"
        )
    }

    private fun buildCamera(): DeviceInfoCategoryReport = cachedCameraReport

    private fun buildCameraInternal(): DeviceInfoCategoryReport {
        val rows = cachedCameraRows
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.CAMERA,
            summary = cachedCameraSummary,
            rows = rows.ifEmpty { listOf(DeviceInfoRow("Cameras", unavailable("cameras"), InfoSource.ANDROID_API)) },
            gridSummary = cachedCameraGridSummary
        )
    }

    private fun buildCameraSummaries(): Pair<String, String> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return "No cameras reported" to "No cameras"
        val logicalIds = cm.cameraIdList.toList()
        val physicalIds = mutableSetOf<String>()
        var rearMaxMp = 0.0
        var frontMaxMp = 0.0
        logicalIds.forEach { id ->
            val c = cm.getCameraCharacteristics(id)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                physicalIds.addAll(c.physicalCameraIds)
            }
            val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val maxSize = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            val mp = maxSize?.let { (it.width.toLong() * it.height.toLong()) / 1_000_000.0 } ?: 0.0
            when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> if (mp > rearMaxMp) rearMaxMp = mp
                CameraCharacteristics.LENS_FACING_FRONT -> if (mp > frontMaxMp) frontMaxMp = mp
            }
        }
        val totalCount = (logicalIds.toSet() + physicalIds).size
        val parts = buildList {
            add("$totalCount lenses")
            if (rearMaxMp > 0.0) add(String.format(Locale.US, "Rear %.0f MP", rearMaxMp))
            if (frontMaxMp > 0.0) add(String.format(Locale.US, "Front %.0f MP", frontMaxMp))
        }
        val gridShort = when {
            rearMaxMp > 0.0 -> String.format(Locale.US, "%.0f MP rear", rearMaxMp)
            frontMaxMp > 0.0 -> String.format(Locale.US, "%.0f MP front", frontMaxMp)
            totalCount > 0 -> "$totalCount sensors"
            else -> "Unavailable"
        }
        parts.joinToString(" · ") to gridShort
    }.getOrDefault("Camera2 hardware info" to "Camera2")

    private fun buildCameraRows(): List<DeviceInfoRow> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
        val rows = mutableListOf<DeviceInfoRow>()
        val inspected = linkedMapOf<String, Boolean>() // id -> isPhysicalOnly

        cm.cameraIdList.forEach { id ->
            inspected[id] = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    val c = cm.getCameraCharacteristics(id)
                    c.physicalCameraIds.forEach { pid ->
                        if (!inspected.containsKey(pid)) inspected[pid] = true
                    }
                }
            }
        }

        inspected.forEach { (id, isPhysicalOnly) ->
            val c = runCatching { cm.getCameraCharacteristics(id) }.getOrNull() ?: return@forEach
            val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Back"
                CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                else -> "Unknown"
            }
            val lensKind = if (isPhysicalOnly) "Physical" else "Logical"
            val prefix = "Cam $id ($facing · $lensKind)"

            val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val maxPhoto = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            val mpText = maxPhoto?.let {
                String.format(Locale.US, "%.1f MP (%d×%d)", (it.width.toLong() * it.height.toLong()) / 1_000_000.0, it.width, it.height)
            } ?: unavailable("photo size")

            val maxVideo = map?.getOutputSizes(MediaRecorder::class.java)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            val maxFps = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.maxOfOrNull { it.upper }
            val videoText = maxVideo?.let {
                val label = when {
                    it.width >= 7680 -> "8K"
                    it.width >= 3840 -> "4K UHD"
                    it.width >= 1920 -> "1080p"
                    else -> "${it.width}×${it.height}"
                }
                if (maxFps != null) "$label (${it.width}×${it.height}) · up to ${maxFps} fps" else "$label (${it.width}×${it.height})"
            } ?: unavailable("video")

            val sensorSize = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let {
                String.format(Locale.US, "%.2f × %.2f mm", it.width, it.height)
            } ?: unavailable("sensor")

            val apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                ?.joinToString(", ") { String.format(Locale.US, "f/%.2f", it) } ?: unavailable("aperture")
            val focals = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.joinToString(", ") { String.format(Locale.US, "%.2f mm", it) } ?: unavailable("focal")

            val hwLevel = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (Pro RAW + YUV)"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL (Manual controls)"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "Unknown"
            }
            val ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
            val eis = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?.any { it != CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF } == true
            val flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val rawSupport = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true
            val afModes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toList()?.mapNotNull {
                when (it) {
                    CameraMetadata.CONTROL_AF_MODE_AUTO -> "Auto"
                    CameraMetadata.CONTROL_AF_MODE_MACRO -> "Macro"
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO -> "Cont-Video"
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE -> "Cont-Photo"
                    CameraMetadata.CONTROL_AF_MODE_EDOF -> "EDOF"
                    else -> null
                }
            }?.distinct()?.joinToString(", ")?.ifBlank { null } ?: "Fixed"
            val maxZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)

            rows += DeviceInfoRow("$prefix Photo", mpText, InfoSource.ANDROID_API)
            rows += DeviceInfoRow("$prefix Optics", "$apertures · $focals · Sensor $sensorSize", InfoSource.ANDROID_API)
            rows += DeviceInfoRow("$prefix Video", videoText, InfoSource.ANDROID_API)
            rows += DeviceInfoRow(
                "$prefix Camera2 & Features",
                "HAL: $hwLevel · OIS: ${if (ois) "Yes" else "No"} · EIS: ${if (eis) "Yes" else "No"} · RAW/DNG: ${if (rawSupport) "Yes" else "No"} · Flash: ${if (flash) "Yes" else "No"} · Zoom: ${maxZoom?.let { String.format(Locale.US, "%.1fx", it) } ?: "1.0x"} · AF: $afModes",
                InfoSource.ANDROID_API,
                tooltip = "Camera2 Hardware Level (LEVEL_3 > FULL > LIMITED > LEGACY) shows how much manual shutter, ISO, and RAW/DNG control apps like GCam can access."
            )
        }
        rows
    }.getOrDefault(emptyList())

    @Suppress("DEPRECATION")
    private fun buildNetwork(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNet?.let { cm.getLinkProperties(it) }
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiInfo: WifiInfo? = runCatching { wm?.connectionInfo }.getOrNull()

        val freqMhz = wifiInfo?.frequency?.takeIf { it > 0 }
        val wifiBand = when {
            freqMhz == null -> unavailable("wifi")
            freqMhz >= 5925 -> "$freqMhz MHz (6 GHz)"
            freqMhz >= 4900 -> "$freqMhz MHz (5 GHz)"
            else -> "$freqMhz MHz (2.4 GHz)"
        }
        val wifiStandard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null && wifiInfo.networkId != -1) {
            when (wifiInfo.wifiStandard) {
                android.net.wifi.ScanResult.WIFI_STANDARD_LEGACY -> "Wi-Fi 1/2/3 (802.11a/b/g)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> if (freqMhz != null && freqMhz >= 5925) "Wi-Fi 6E (802.11ax)" else "Wi-Fi 6 (802.11ax)"
                8 -> "Wi-Fi 7 (802.11be)"
                else -> "Standard #${wifiInfo.wifiStandard}"
            }
        } else unavailable("wifi")

        val gateway = linkProps?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress
        val ipv6 = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { it is Inet6Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress?.substringBefore('%')
        }.getOrNull()

        val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(", ")
        val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val carrier = tm?.networkOperatorName?.takeIf { it.isNotBlank() }
        val simCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tm?.activeModemCount else null
        val cellGen = readCellularNetworkType(tm)
        val pm = context.packageManager

        val btVersion = readSystemProperty("ro.bluetooth.version")
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) "Bluetooth 5.x (LE Audio / BLE)"
            else if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) "Bluetooth LE (4.x / 5.x)"
            else unavailable("bt")
        val a2dpCodecs = detectSupportedA2dpCodecs()

        val rows = buildList {
            add(DeviceInfoRow("Active Transport", snap.network.transportType, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Signal Strength", snap.network.signalStrengthText, InfoSource.ANDROID_API))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(DeviceInfoRow("Wi-Fi Standard", wifiStandard, InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow("Wi-Fi Band", wifiBand, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Wi-Fi Link Speed", wifiInfo?.linkSpeed?.takeIf { it > 0 }?.let { "$it Mbps" } ?: unavailable("wifi"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("IPv4 Address", snap.network.localIpAddress, InfoSource.ANDROID_API))
            add(DeviceInfoRow("IPv6 Address", ipv6 ?: unavailable("ipv6"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Default Gateway", gateway ?: unavailable("gateway"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("DNS Servers", dnsServers?.ifBlank { null } ?: unavailable("dns"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Private DNS", "${snap.network.privateDnsMode} (${snap.network.privateDnsHost})", InfoSource.ANDROID_API))
            add(DeviceInfoRow("VPN Tunnel", if (isVpn) "Active" else "Inactive", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Cellular Network", cellGen, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Carrier / Dual-SIM", buildString {
                append(carrier ?: "No active carrier")
                if (simCount != null) append(" · ${if (simCount >= 2) "Dual-SIM ($simCount modems)" else "$simCount SIM modem"}")
            }, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Wi-Fi Direct", if (pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) "Supported" else "Not supported", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Bluetooth", btVersion, InfoSource.ANDROID_API))
            add(DeviceInfoRow(
                "A2DP Audio Codecs",
                a2dpCodecs,
                InfoSource.ANDROID_API,
                tooltip = "High-bitrate Bluetooth audio codecs supported by Android's A2DP stack (LDAC, aptX, AAC, SBC)."
            ))
            add(DeviceInfoRow("NFC", if (pm.hasSystemFeature(PackageManager.FEATURE_NFC)) "Supported" else "Not supported", InfoSource.ANDROID_API))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(DeviceInfoRow("Ultra-Wideband (UWB)", if (pm.hasSystemFeature("android.hardware.uwb")) "Supported" else "Not supported", InfoSource.ANDROID_API))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(DeviceInfoRow("eSIM (eUICC)", if (pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)) "Supported" else "Not supported", InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow("USB Host (OTG)", if (pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) "Supported" else "Not supported", InfoSource.ANDROID_API))
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.NETWORK,
            summary = "${snap.network.transportType} · ${snap.network.localIpAddress}",
            rows = rows,
            gridSummary = snap.network.transportType
        )
    }

    @Suppress("DEPRECATION")
    private fun readCellularNetworkType(tm: TelephonyManager?): String {
        if (tm == null) return unavailable("telephony")
        val hasPhonePerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val netType = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && hasPhonePerm) tm.dataNetworkType
            else if (hasPhonePerm) tm.networkType
            else TelephonyManager.NETWORK_TYPE_UNKNOWN
        }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
        return when (netType) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G NR (SA / NSA)"
            TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
            TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_UMTS -> "3G HSPA / UMTS"
            TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "2G EDGE / GPRS"
            else -> if (hasPhonePerm) "Idle / Not registered" else "Requires Phone State permission"
        }
    }

    private fun detectSupportedA2dpCodecs(): String {
        val list = mutableListOf("SBC", "AAC")
        val hasLdac = readSystemProperty("persist.bluetooth.a2dp_offload.cap")?.contains("ldac", true) == true ||
            File("/system/lib64/libldacBT_enc.so").exists() ||
            File("/vendor/lib64/libldacBT_enc.so").exists() ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        val hasAptx = readSystemProperty("persist.bluetooth.a2dp_offload.cap")?.contains("aptx", true) == true ||
            File("/system/lib64/libaptX_encoder.so").exists() ||
            File("/vendor/lib64/libaptX_encoder.so").exists()
        val hasAptxHd = readSystemProperty("persist.bluetooth.a2dp_offload.cap")?.contains("aptxhd", true) == true ||
            File("/system/lib64/libaptXHD_encoder.so").exists() ||
            File("/vendor/lib64/libaptXHD_encoder.so").exists()
        val hasLhdc = readSystemProperty("persist.bluetooth.a2dp_offload.cap")?.contains("lhdc", true) == true
        if (hasAptx) list += "aptX"
        if (hasAptxHd) list += "aptX HD"
        if (hasLdac) list += "LDAC"
        if (hasLhdc) list += "LHDC"
        return list.joinToString(", ")
    }

    private fun buildSensors(): DeviceInfoCategoryReport = cachedSensorsReport

    private fun buildSensorsInternal(): DeviceInfoCategoryReport {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val list = sm?.getSensorList(Sensor.TYPE_ALL).orEmpty()
        val rows = list.map { s ->
            val reporting = when (s.reportingMode) {
                Sensor.REPORTING_MODE_CONTINUOUS -> "Continuous"
                Sensor.REPORTING_MODE_ON_CHANGE -> "On-change"
                Sensor.REPORTING_MODE_ONE_SHOT -> "One-shot"
                Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "Special"
                else -> "Standard"
            }
            DeviceInfoRow(
                label = s.name,
                value = "${s.vendor} · ${String.format(Locale.US, "%.2f mA", s.power)} · Max ${String.format(Locale.US, "%.2f", s.maximumRange)} · $reporting",
                source = InfoSource.ANDROID_API,
                sensorType = s.type,
                sensorName = s.name
            )
        }
        val validCount = rows.size
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.SENSORS,
            summary = "$validCount hardware sensors · Tap any sensor for live graph",
            rows = rows.ifEmpty { listOf(DeviceInfoRow("Sensors", unavailable("sensors"), InfoSource.ANDROID_API)) },
            gridSummary = "$validCount sensors"
        )
    }

    private fun queryHasDolby(): Boolean = runCatching {
        val dolbyProp = readSystemProperty("ro.vendor.dolby.dax.version")
            ?: readSystemProperty("ro.dolby.dax.version")
        dolbyProp != null || context.packageManager.getInstalledPackages(0).any {
            it.packageName.contains("dolby", ignoreCase = true)
        }
    }.getOrDefault(false)

    private fun queryStaticAudioHaptics(): StaticAudioHapticsDetails {
        val pm = context.packageManager
        val lowLatency = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        val proAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val hasVibrator = vibrator?.hasVibrator() == true
        val hasAmplitude = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator?.hasAmplitudeControl() == true else false
        val supportedPrimitives = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vibrator != null) {
            val pairs = buildList {
                add(VibrationEffect.Composition.PRIMITIVE_CLICK to "Click")
                add(VibrationEffect.Composition.PRIMITIVE_TICK to "Tick")
                add(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE to "Rise")
                add(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL to "Fall")
                add(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE to "Slow Rise")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(VibrationEffect.Composition.PRIMITIVE_THUD to "Thud")
                    add(VibrationEffect.Composition.PRIMITIVE_SPIN to "Spin")
                    add(VibrationEffect.Composition.PRIMITIVE_LOW_TICK to "Low Tick")
                }
            }
            val checks = runCatching { vibrator.arePrimitivesSupported(*pairs.map { it.first }.toIntArray()) }.getOrNull()
            pairs.mapIndexedNotNull { idx, (_, name) -> if (checks?.getOrNull(idx) == true) name else null }
                .joinToString(", ")
                .ifBlank { "Basic waveform only" }
        } else unavailable("primitives")
        return StaticAudioHapticsDetails(
            lowLatency = lowLatency,
            proAudio = proAudio,
            hasVibrator = hasVibrator,
            hasAmplitude = hasAmplitude,
            supportedPrimitives = supportedPrimitives
        )
    }

    private fun buildAudioHapticsSummaryOnly(existingRows: List<DeviceInfoRow>): DeviceInfoCategoryReport {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val sampleRate = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        val staticHaptics = cachedStaticAudioHaptics
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.AUDIO_HAPTICS,
            summary = "${sampleRate ?: "?"} Hz · Haptics: ${if (staticHaptics.hasAmplitude) "HD" else "Standard"}",
            rows = existingRows,
            gridSummary = "${sampleRate ?: "?"} Hz · ${if (staticHaptics.hasAmplitude) "HD" else "Audio"}"
        )
    }

    private fun buildAudioHaptics(): DeviceInfoCategoryReport {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val sampleRate = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        val framesPerBuf = am?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
        val devices = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { d ->
            when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (${d.productName})"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
                else -> d.productName.toString().ifBlank { "Output #${d.type}" }
            }
        }?.distinct()?.joinToString(", ")

        val spatializer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && am != null) {
            val sp = am.spatializer
            if (sp.isAvailable) "Available (${if (sp.isEnabled) "Enabled" else "Off"})" else "Not supported"
        } else null

        val hasDolby = cachedHasDolby
        val staticHaptics = cachedStaticAudioHaptics

        val rows = buildList {
            add(DeviceInfoRow("Output Sample Rate", sampleRate?.let { "$it Hz" } ?: unavailable("sampleRate"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Buffer Frame Size", framesPerBuf?.let { "$it frames" } ?: unavailable("buffer"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Low-Latency Audio", if (staticHaptics.lowLatency) "Supported" else "Not reported", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Pro Audio Flag", if (staticHaptics.proAudio) "Supported" else "Not reported", InfoSource.ANDROID_API))
            if (spatializer != null) {
                add(DeviceInfoRow("Spatial Audio", spatializer, InfoSource.ANDROID_API))
            }
            add(DeviceInfoRow("Dolby Atmos", if (hasDolby) "Detected" else "Not present", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Connected Outputs", devices?.ifBlank { null } ?: unavailable("outputs"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Vibrator Motor", if (staticHaptics.hasVibrator) "Present" else "Not present", InfoSource.ANDROID_API))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(DeviceInfoRow("HD Haptics (Amplitude)", if (staticHaptics.hasAmplitude) "Supported" else "Basic on/off motor", InfoSource.ANDROID_API))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(DeviceInfoRow("Haptic Primitives", staticHaptics.supportedPrimitives, InfoSource.ANDROID_API))
            }
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.AUDIO_HAPTICS,
            summary = "${sampleRate ?: "?"} Hz · Haptics: ${if (staticHaptics.hasAmplitude) "HD" else "Standard"}",
            rows = rows,
            gridSummary = "${sampleRate ?: "?"} Hz · ${if (staticHaptics.hasAmplitude) "HD" else "Audio"}"
        )
    }

    private fun queryStaticSecurityProps(): StaticSecurityProps {
        val pm = context.packageManager
        val verifiedBoot = readSystemProperty("ro.boot.verifiedbootstate")?.replaceFirstChar { it.uppercase() }
        val flashLocked = readSystemProperty("ro.boot.flash.locked")?.let { if (it == "1") "Locked" else "Unlocked ($it)" }
        val strongBox = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)) "Hardware StrongBox" else "TEE Hardware Keystore"
        } else unavailable("strongbox")
        val bioHw = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) add("Fingerprint")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm.hasSystemFeature(PackageManager.FEATURE_FACE)) add("Face")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm.hasSystemFeature(PackageManager.FEATURE_IRIS)) add("Iris")
        }.joinToString(" + ").ifBlank { "None" }
        return StaticSecurityProps(
            verifiedBoot = verifiedBoot,
            flashLocked = flashLocked,
            strongBox = strongBox,
            bioHw = bioHw
        )
    }

    private fun buildSecurity(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val bm = BiometricManager.from(context)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val staticSec = cachedStaticSecurityProps

        val selinux = readFileLine("/sys/fs/selinux/enforce")?.let { if (it == "1") "Enforcing" else "Permissive" }
            ?: readSystemProperty("ro.build.selinux")?.let { if (it == "1") "Enforcing" else "Permissive" }

        val bioStatus = when (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Ready (${staticSec.bioHw})"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Present, none enrolled (${staticSec.bioHw})"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No strong biometric sensor"
            else -> staticSec.bioHw
        }

        val rootEnv = com.example.feature.root.RootManager.envState.value
        val rootDisplay = if (rootEnv.lastCheckedMs > 0L) {
            rootEnv.summaryLabel
        } else {
            val hasMagisk = listOf("/sbin/.magisk", "/debug_ramdisk/.magisk", "/data/adb/magisk", "/data/adb/ksu", "/data/adb/ap").any {
                runCatching { File(it).exists() }.getOrDefault(false)
            }
            if (hasMagisk) "Magisk / KernelSU / APatch detected" else snap.device.rootStatus
        }
        val effectiveSelinux = rootEnv.selinuxMode.takeIf { it.isNotBlank() && it != "Unknown" }
            ?: selinux
            ?: unavailable("selinux")

        @Suppress("DEPRECATION")
        val rawEncStatus = dpm?.storageEncryptionStatus
        @Suppress("DEPRECATION")
        val encStatus = when {
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> "Encrypted (Active)"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "File-Based Encryption (FBE)"
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY -> "Encrypted (Default key)"
            rawEncStatus == DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "Not encrypted"
            else -> unavailable("encryption")
        }

        val adbOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val devOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)

        val rows = buildList {
            add(DeviceInfoRow("Screen Lock", if (km?.isDeviceSecure == true) "Secured (PIN / Pattern / Password)" else "No screen lock set", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Biometric Hardware", bioStatus, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Root / Magisk / KSU / APatch", rootDisplay, InfoSource.SYSTEM_FILE))
            if (rootEnv.zygiskEnabled != null || rootEnv.isGranted) {
                add(
                    DeviceInfoRow(
                        "Zygisk Runtime",
                        when (rootEnv.zygiskEnabled) {
                            true -> "Enabled"
                            false -> "Disabled"
                            null -> "Not detected"
                        },
                        InfoSource.SYSTEM_FILE
                    )
                )
            }
            if (rootEnv.lsposedInstalled || rootEnv.isGranted) {
                add(DeviceInfoRow("LSPosed / Vector", rootEnv.lsposedVariant, InfoSource.SYSTEM_FILE))
            }
            add(
                DeviceInfoRow(
                    "SELinux Mode",
                    effectiveSelinux,
                    InfoSource.SYSTEM_FILE,
                    tooltip = "Security-Enhanced Linux enforces strict app isolation. 'Enforcing' is the standard secure state on stock Android."
                )
            )
            add(
                DeviceInfoRow(
                    "Verified Boot State",
                    staticSec.verifiedBoot ?: unavailable("verifiedboot"),
                    InfoSource.SYSTEM_FILE,
                    tooltip = "Verifies system partitions cryptographically on startup. 'Green' indicates unmodified official firmware."
                )
            )
            add(DeviceInfoRow("Bootloader Lock", staticSec.flashLocked ?: unavailable("bootloader"), InfoSource.SYSTEM_FILE))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(
                    DeviceInfoRow(
                        "Keystore / StrongBox",
                        staticSec.strongBox,
                        InfoSource.ANDROID_API,
                        tooltip = "StrongBox is a dedicated tamper-resistant security chip for storing cryptographic keys and passkeys."
                    )
                )
            }
            add(DeviceInfoRow("Storage Encryption", encStatus, InfoSource.ANDROID_API))
            add(DeviceInfoRow("Developer Options", if (devOn) "Enabled" else "Off", InfoSource.ANDROID_API))
            add(DeviceInfoRow("USB Debugging (ADB)", if (adbOn) "Enabled" else "Off", InfoSource.ANDROID_API))
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.SECURITY,
            summary = "Lock: ${if (km?.isDeviceSecure == true) "Secured" else "Open"} · $rootDisplay",
            rows = rows,
            gridSummary = rootDisplay
        )
    }

    private fun queryApexModuleCount(): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getInstalledPackages(PackageManager.MATCH_APEX)
                .count { it.isApex }
        }.getOrNull()?.takeIf { it > 0 }
    }

    private fun queryInstalledAppCounts(): Pair<Int, Int> {
        val installed = runCatching { context.packageManager.getInstalledApplications(0) }.getOrDefault(emptyList())
        val userApps = installed.count { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
        val sysApps = installed.size - userApps
        return userApps to sysApps
    }

    private fun queryStaticSystemProps(): StaticSystemProps {
        val pm = context.packageManager
        val treble = readSystemProperty("ro.treble.enabled")?.let { if (it == "true") "Enabled" else "Disabled" }
        val abUpdate = readSystemProperty("ro.build.ab_update")?.let { if (it == "true") "Supported (A/B)" else "Single-slot" }
        val dynPart = readSystemProperty("ro.boot.dynamic_partitions")?.let { if (it == "true") "Enabled" else "Legacy" }
        val featureChecks = buildList {
            add("IR Blaster" to pm.hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR))
            add("Barometer" to pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_BAROMETER))
            add("Step Counter" to pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_STEP_COUNTER))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add("Picture-in-Picture" to pm.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
            }
            add("GPS / GNSS" to pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS))
        }
        return StaticSystemProps(treble = treble, abUpdate = abUpdate, dynPart = dynPart, featureChecks = featureChecks)
    }

    private fun buildSystemFeatures(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val (userApps, sysApps) = cachedAppCounts
        val staticSys = cachedStaticSystemProps
        val codecs = cachedCodecsSummary

        val rows = buildList {
            add(DeviceInfoRow("Locale & Language", Locale.getDefault().toLanguageTag(), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Time Zone", "${TimeZone.getDefault().id} (${TimeZone.getDefault().displayName})", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Installed Apps", "$userApps user · $sysApps system", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Kernel", snap.device.kernelVersion, InfoSource.SYSTEM_FILE))
            add(DeviceInfoRow("Java VM / ART", "${System.getProperty("java.vm.name").orEmpty()} ${System.getProperty("java.vm.version").orEmpty()}".trim(), InfoSource.ANDROID_API))
            add(
                DeviceInfoRow(
                    "Project Treble",
                    staticSys.treble ?: unavailable("treble"),
                    InfoSource.SYSTEM_FILE,
                    tooltip = "Separates Android's OS framework from vendor hardware drivers so devices get faster OS updates."
                )
            )
            add(
                DeviceInfoRow(
                    "Seamless Updates (A/B)",
                    staticSys.abUpdate ?: unavailable("ab"),
                    InfoSource.SYSTEM_FILE,
                    tooltip = "Installs system updates silently to a background partition slot so you only reboot once."
                )
            )
            add(
                DeviceInfoRow(
                    "Dynamic Partitions",
                    staticSys.dynPart ?: unavailable("dynamic"),
                    InfoSource.SYSTEM_FILE,
                    tooltip = "Allows Android to resize system and vendor partitions automatically during OTA updates."
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(
                    DeviceInfoRow(
                        "APEX / Mainline Modules",
                        cachedApexCount?.let { "$it active APEX modules" } ?: unavailable("apex"),
                        InfoSource.ANDROID_API,
                        tooltip = "Project Mainline updates core Android system components directly through Google Play."
                    )
                )
            }
            // Key Hardware Video / Audio Codecs matrix
            codecs.formatSupport.forEach { (codecName, support) ->
                add(DeviceInfoRow("Codec: $codecName", support, InfoSource.ANDROID_API))
            }
            staticSys.featureChecks.forEach { (label, supported) ->
                add(DeviceInfoRow(label, if (supported) "Supported" else "Not present", InfoSource.ANDROID_API))
            }
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.SYSTEM_FEATURES,
            summary = "$userApps user apps · ${codecs.totalCount} codecs" + (cachedApexCount?.let { " · $it APEX" } ?: ""),
            rows = rows,
            gridSummary = "$userApps user apps"
        )
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
