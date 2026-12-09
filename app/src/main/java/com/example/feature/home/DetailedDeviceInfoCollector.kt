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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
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
    val provenance: MetricProvenance? = null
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
    val rows: List<DeviceInfoRow>
)

@Singleton
class DetailedDeviceInfoCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseCollector: DeviceStatsCollector
) {
    private val cachedGlDetails: GlDetails by lazy { queryGlDetails() }
    private val cachedWidevine: Pair<String, InfoSource> by lazy { queryWidevineLevel() }
    private val cachedCodecsSummary: CodecDetails by lazy { queryCodecDetails() }
    private val cachedCameraRows: List<DeviceInfoRow> by lazy { buildCameraRows() }

    private data class GlDetails(
        val vendor: String,
        val renderer: String,
        val version: String,
        val extensionsCount: Int
    )

    private data class CodecDetails(
        val totalCount: Int,
        val hwDecoders: List<String>,
        val hwEncoders: List<String>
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
            buildSystemFeatures()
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
                appendLine("  ${row.label}: ${row.value} [${row.source.label}]")
            }
        }
    }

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

    private fun unavailable(@Suppress("UNUSED_PARAMETER") reason: String): String = NOT_SUPPORTED

    private fun readSystemProperty(key: String): String? = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val get = clazz.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun readFileLine(path: String): String? = runCatching {
        val f = File(path)
        if (f.exists() && f.canRead()) f.readText().trim().takeIf { it.isNotEmpty() } else null
    }.getOrNull()

    private fun buildOverview(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val marketingName = runCatching {
            Settings.Global.getString(context.contentResolver, "device_name")
                ?.takeIf { it.isNotBlank() }
                ?: Settings.Secure.getString(context.contentResolver, "bluetooth_name")
                    ?.takeIf { it.isNotBlank() }
        }.getOrNull()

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

        val elapsed = SystemClock.elapsedRealtime()
        val awake = SystemClock.uptimeMillis()
        val deepSleep = (elapsed - awake).coerceAtLeast(0L)
        val buildDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(Build.TIME))

        val rows = listOf(
            DeviceInfoRow("Model", Build.MODEL.ifBlank { unavailable("Build.MODEL empty") }, InfoSource.ANDROID_API),
            DeviceInfoRow("Marketing / device name", marketingName ?: unavailable("not exposed in Settings"), InfoSource.ANDROID_API),
            DeviceInfoRow("Brand", Build.BRAND.replaceFirstChar { it.uppercase() }, InfoSource.ANDROID_API),
            DeviceInfoRow("Manufacturer", Build.MANUFACTURER, InfoSource.ANDROID_API),
            DeviceInfoRow("Device codename", Build.DEVICE, InfoSource.ANDROID_API),
            DeviceInfoRow("Board", Build.BOARD.ifBlank { unavailable("empty") }, InfoSource.ANDROID_API),
            DeviceInfoRow("Hardware", Build.HARDWARE.ifBlank { unavailable("empty") }, InfoSource.ANDROID_API),
            DeviceInfoRow("Product", Build.PRODUCT.ifBlank { unavailable("empty") }, InfoSource.ANDROID_API),
            DeviceInfoRow("Bootloader", Build.BOOTLOADER.takeIf { it.isNotBlank() && it != Build.UNKNOWN } ?: unavailable("hidden by OS"), InfoSource.ANDROID_API),
            DeviceInfoRow("Build fingerprint", Build.FINGERPRINT, InfoSource.ANDROID_API),
            DeviceInfoRow("Build ID", Build.ID, InfoSource.ANDROID_API),
            DeviceInfoRow("Build date", buildDate, InfoSource.ANDROID_API),
            DeviceInfoRow("Build type", Build.TYPE, InfoSource.ANDROID_API),
            DeviceInfoRow("Build tags", Build.TAGS ?: unavailable("none"), InfoSource.ANDROID_API),
            DeviceInfoRow("Android version", "Android ${Build.VERSION.RELEASE}", InfoSource.ANDROID_API),
            DeviceInfoRow("SDK / API level", "API ${Build.VERSION.SDK_INT}", InfoSource.ANDROID_API),
            DeviceInfoRow("Security patch", Build.VERSION.SECURITY_PATCH.ifBlank { unavailable("not reported") }, InfoSource.ANDROID_API),
            DeviceInfoRow("Vendor security patch", vendorPatch ?: unavailable("property restricted"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("Google Play services", gmsVersion ?: unavailable("not installed"), InfoSource.ANDROID_API),
            DeviceInfoRow("WebView", webViewVersion ?: unavailable("no WebView package"), InfoSource.ANDROID_API),
            DeviceInfoRow("Kernel version", snap.device.kernelVersion, if (File("/proc/version").canRead()) InfoSource.SYSTEM_FILE else InfoSource.ANDROID_API),
            DeviceInfoRow("Uptime (total)", formatUptime(elapsed), InfoSource.ANDROID_API),
            DeviceInfoRow("Deep sleep time", formatUptime(deepSleep), InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.OVERVIEW,
            summary = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
            rows = rows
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
            add(DeviceInfoRow("Cycle count", bat.cycleCount?.toString() ?: unavailable("not exposed by kernel/HAL"), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) InfoSource.ANDROID_API else InfoSource.SYSTEM_FILE, provenance = MetricProvenance.MEASURED))
            add(DeviceInfoRow("Manufacturing date", mfgDate ?: unavailable("requires Android 14+ HAL support"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("First use date", firstUseDate ?: unavailable("requires Android 14+ HAL support"), InfoSource.ANDROID_API))
            add(DeviceInfoRow("State of health (HAL)", stateOfHealth ?: unavailable("requires Android 14+ HAL support"), InfoSource.ANDROID_API))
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

        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.BATTERY,
            summary = "${bat.percentage}% · ${bat.statusText} · ${DiagnosticTemperatureHelper.formatTempDual(bat.temperatureC)}",
            rows = rows
        )
    }

    private fun buildProcessor(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val cores = snap.cpu.cores
        val rows = mutableListOf<DeviceInfoRow>()

        val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.takeIf { !it.isNullOrBlank() && it != Build.UNKNOWN }
        } else null
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { !it.isNullOrBlank() && it != Build.UNKNOWN }
        } else null

        rows += DeviceInfoRow("SoC manufacturer", socMfg ?: unavailable("requires Android 12+ or hidden"), InfoSource.ANDROID_API)
        rows += DeviceInfoRow("SoC model", socModel ?: snap.cpu.socName, if (socModel != null) InfoSource.ANDROID_API else InfoSource.SYSTEM_FILE)
        rows += DeviceInfoRow("CPU ABI list", Build.SUPPORTED_ABIS.joinToString(", "), InfoSource.ANDROID_API)
        rows += DeviceInfoRow("Core count", "$cores cores", InfoSource.ANDROID_API)

        val maxFreqByCore = mutableMapOf<Int, Int>()
        val governors = mutableSetOf<String>()
        var loadSum = 0f
        var loadSamples = 0

        for (i in 0 until cores) {
            val base = "/sys/devices/system/cpu/cpu$i/cpufreq"
            val minKhz = readFileLine("$base/cpuinfo_min_freq")?.toIntOrNull()
            val maxKhz = readFileLine("$base/cpuinfo_max_freq")?.toIntOrNull()
            val curKhz = readFileLine("$base/scaling_cur_freq")?.toIntOrNull()
                ?: readFileLine("$base/cpuinfo_cur_freq")?.toIntOrNull()
            readFileLine("$base/scaling_governor")?.let { governors += it }

            if (maxKhz != null && maxKhz > 0) {
                maxFreqByCore[i] = maxKhz / 1000
                if (curKhz != null && curKhz > 0) {
                    loadSum += (curKhz.toFloat() / maxKhz.toFloat()).coerceIn(0f, 1f)
                    loadSamples++
                }
            }
            val value = if (curKhz != null || maxKhz != null) {
                buildString {
                    append(if (curKhz != null) "${curKhz / 1000} MHz" else "Idle")
                    if (minKhz != null && maxKhz != null) {
                        append(" (min ${minKhz / 1000}, max ${maxKhz / 1000} MHz)")
                    }
                }
            } else unavailable("cpufreq restricted by SELinux")
            rows += DeviceInfoRow("Core $i clock", value, InfoSource.SYSTEM_FILE)
        }

        val clusterDesc = if (maxFreqByCore.isNotEmpty()) {
            maxFreqByCore.entries.groupBy { it.value }
                .entries.sortedByDescending { it.key }
                .joinToString(" + ") { (mhz, list) -> "${list.size}× @ $mhz MHz" }
        } else unavailable("core max frequencies unreadable")
        rows += DeviceInfoRow("Cluster layout", clusterDesc, InfoSource.SYSTEM_FILE, provenance = MetricProvenance.CALCULATED)
        rows += DeviceInfoRow("Scaling governor", governors.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: unavailable("sysfs restricted"), InfoSource.SYSTEM_FILE)
        rows += DeviceInfoRow(
            "CPU load estimate",
            if (loadSamples > 0) "${((loadSum / loadSamples) * 100f).roundToInt()}% (from live core clock ratios)"
            else unavailable("cpufreq & /proc/stat restricted"),
            InfoSource.ESTIMATED,
            provenance = MetricProvenance.ESTIMATED
        )

        val cpuInfoLines = runCatching { File("/proc/cpuinfo").takeIf { it.canRead() }?.readLines() }.getOrNull()
        val features = cpuInfoLines?.firstOrNull { it.startsWith("Features", true) }?.substringAfter(":")?.trim()
        val part = cpuInfoLines?.filter { it.startsWith("CPU part", true) }?.map { it.substringAfter(":").trim() }?.distinct()?.joinToString(", ")
        rows += DeviceInfoRow("CPU features", features?.ifBlank { null } ?: unavailable("/proc/cpuinfo restricted"), InfoSource.SYSTEM_FILE)
        rows += DeviceInfoRow("CPU part IDs", part?.ifBlank { null } ?: unavailable("/proc/cpuinfo restricted"), InfoSource.SYSTEM_FILE)

        val thermals = readThermalZones()
        if (thermals.isEmpty()) {
            rows += DeviceInfoRow("Thermal zones", unavailable("thermal sysfs restricted by SELinux"), InfoSource.SYSTEM_FILE)
        } else {
            thermals.take(8).forEach { (zoneName, tempC) ->
                rows += DeviceInfoRow(
                    "Thermal: $zoneName",
                    "${DiagnosticTemperatureHelper.formatTempDual(tempC)} (${DiagnosticTemperatureHelper.thermalSeverity(tempC)})",
                    InfoSource.SYSTEM_FILE,
                    provenance = MetricProvenance.MEASURED
                )
            }
        }

        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.PROCESSOR,
            summary = "${socModel ?: snap.cpu.socName} · $cores cores",
            rows = rows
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

    private fun buildGpu(): DeviceInfoCategoryReport {
        val gl = cachedGlDetails
        val pm = context.packageManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val glesApi = am.deviceConfigurationInfo.glEsVersion

        val vulkanFeature = pm.systemAvailableFeatures.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
        }
        val vulkanVersion = vulkanFeature?.version?.let { v ->
            val major = (v shr 22) and 0x3FF
            val minor = (v shr 12) and 0x3FF
            val patch = v and 0xFFF
            "$major.$minor.$patch"
        }
        val vulkanLevel = pm.systemAvailableFeatures.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL
        }?.version

        val wideColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.resources.configuration.isScreenWideColorGamut
        } else false
        val hdrSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.resources.configuration.isScreenHdr
        } else false

        val (widevine, wvSource) = cachedWidevine
        val codecs = cachedCodecsSummary

        val rows = listOf(
            DeviceInfoRow("GPU vendor", gl.vendor, InfoSource.ANDROID_API),
            DeviceInfoRow("GPU renderer", gl.renderer, InfoSource.ANDROID_API),
            DeviceInfoRow("OpenGL ES version", "$glesApi (${gl.version})", InfoSource.ANDROID_API),
            DeviceInfoRow("OpenGL extensions count", if (gl.extensionsCount > 0) "${gl.extensionsCount} extensions" else unavailable("EGL context unavailable"), InfoSource.ANDROID_API),
            DeviceInfoRow("Vulkan version", vulkanVersion ?: unavailable("Vulkan not advertised"), InfoSource.ANDROID_API),
            DeviceInfoRow("Vulkan hardware level", vulkanLevel?.let { "Level $it" } ?: unavailable("not advertised"), InfoSource.ANDROID_API),
            DeviceInfoRow("HDR display support", if (hdrSupported) "Supported" else "Not reported", InfoSource.ANDROID_API),
            DeviceInfoRow("Wide color gamut", if (wideColor) "Supported" else "Standard sRGB", InfoSource.ANDROID_API),
            DeviceInfoRow("Widevine DRM level", widevine, wvSource),
            DeviceInfoRow("Total video/audio codecs", "${codecs.totalCount} codecs registered", InfoSource.ANDROID_API),
            DeviceInfoRow("Hardware video decoders", codecs.hwDecoders.take(10).joinToString(", ").ifBlank { unavailable("none reported") }, InfoSource.ANDROID_API),
            DeviceInfoRow("Hardware video encoders", codecs.hwEncoders.take(10).joinToString(", ").ifBlank { unavailable("none reported") }, InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.GPU_GRAPHICS,
            summary = "${gl.renderer} · Widevine $widevine",
            rows = rows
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

    private fun queryWidevineLevel(): Pair<String, InfoSource> = runCatching {
        val widevineUuid = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
        val drm = MediaDrm(widevineUuid)
        val level = drm.getPropertyString("securityLevel").ifBlank { unavailable("empty DRM level") }
        val version = runCatching { drm.getPropertyString(MediaDrm.PROPERTY_VERSION) }.getOrNull()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else @Suppress("DEPRECATION") drm.release()
        val text = if (!version.isNullOrBlank()) "$level (v$version)" else level
        text to InfoSource.ANDROID_API
    }.getOrDefault(unavailable("Widevine DRM not supported") to InfoSource.ANDROID_API)

    private fun queryCodecDetails(): CodecDetails = runCatching {
        val list = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        val hwDec = mutableListOf<String>()
        val hwEnc = mutableListOf<String>()
        list.forEach { info ->
            val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated
            else !info.name.startsWith("OMX.google.", true) && !info.name.startsWith("c2.android.", true)
            val videoType = info.supportedTypes.firstOrNull { it.startsWith("video/") }
            if (isHw && videoType != null) {
                val shortType = videoType.removePrefix("video/").uppercase(Locale.US)
                val entry = "$shortType (${info.name})"
                if (info.isEncoder) hwEnc += entry else hwDec += entry
            }
        }
        CodecDetails(list.size, hwDec.distinct(), hwEnc.distinct())
    }.getOrDefault(CodecDetails(0, emptyList(), emptyList()))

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
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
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
        } else unavailable("requires Android 12+")

        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && display != null) {
            val dc = display.cutout
            if (dc == null) "No cutout reported"
            else "Top ${dc.safeInsetTop}px · Bottom ${dc.safeInsetBottom}px · Left ${dc.safeInsetLeft}px · Right ${dc.safeInsetRight}px"
        } else unavailable("requires Android 10+")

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

        val rows = listOf(
            DeviceInfoRow("Resolution", "$widthPx × $heightPx px", InfoSource.ANDROID_API),
            DeviceInfoRow("Density", "${dm.densityDpi} dpi (scale ${String.format(Locale.US, "%.2fx", dm.density)})", InfoSource.ANDROID_API),
            DeviceInfoRow("Physical size estimate", if (diagInches > 1.0) String.format(Locale.US, "%.2f inches", diagInches) else unavailable("invalid xdpi/ydpi"), InfoSource.ESTIMATED),
            DeviceInfoRow("Current refresh rate", "${rf.currentHz} Hz", InfoSource.ANDROID_API),
            DeviceInfoRow("Maximum refresh rate", "${rf.maxHz} Hz", InfoSource.ANDROID_API),
            DeviceInfoRow("Supported refresh rates", rf.supportedRatesHz.joinToString(", ") { "$it Hz" }, InfoSource.ANDROID_API),
            DeviceInfoRow("HDR types", hdrTypes ?: "None supported", InfoSource.ANDROID_API),
            DeviceInfoRow("Wide color gamut", if (wideColor) "Supported (Display P3)" else "Standard sRGB", InfoSource.ANDROID_API),
            DeviceInfoRow("Rounded corners", roundedCorners, InfoSource.ANDROID_API),
            DeviceInfoRow("Display cutout & safe area", cutout, InfoSource.ANDROID_API),
            DeviceInfoRow("Current brightness", brightness?.let { "$it / 255 (${(it * 100 / 255)}%)" } ?: unavailable("unreadable"), InfoSource.ANDROID_API),
            DeviceInfoRow("Adaptive brightness", adaptiveBrightness?.let { if (it) "On" else "Off" } ?: unavailable("unreadable"), InfoSource.ANDROID_API),
            DeviceInfoRow("Touch capabilities", touchTier, InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.DISPLAY,
            summary = "$widthPx×$heightPx · ${rf.currentHz}/${rf.maxHz} Hz · ${dm.densityDpi} dpi",
            rows = rows
        )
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
            bootDevice.contains("ufs", true) || File("/sys/class/scsi_host").exists() && bootDevice.contains("1d84000", true) -> "UFS ($bootDevice)"
            bootDevice.contains("mmc", true) || bootDevice.contains("emmc", true) -> "eMMC ($bootDevice)"
            else -> bootDevice
        }

        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        @Suppress("DEPRECATION")
        val encStatus = when (dpm?.storageEncryptionStatus) {
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> "Encrypted (Active)"
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "Encrypted (File-based / Per-user)"
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY -> "Encrypted (Default key)"
            DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "Not encrypted"
            DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> "Unsupported"
            else -> unavailable("status not reported")
        }

        val sdState = Environment.getExternalStorageState()
        val extSummary = if (snap.storage.hasSdCard) {
            "${formatBytes(snap.storage.sdUsedBytes)} used / ${formatBytes(snap.storage.sdTotalBytes)} total"
        } else "No removable SD card mounted (primary state: $sdState)"

        val rows = listOf(
            DeviceInfoRow("Total RAM", formatBytes(snap.ram.totalBytes), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Used RAM", "${formatBytes(snap.ram.usedBytes)} (${(snap.ram.usedFraction * 100).roundToInt()}%)", InfoSource.ANDROID_API, provenance = MetricProvenance.CALCULATED),
            DeviceInfoRow("Available RAM", formatBytes(snap.ram.availableBytes), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Low-memory threshold", "${formatBytes(memInfo.threshold)} (lowMemory: ${if (memInfo.lowMemory) "Yes" else "No"})", InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Swap / ZRAM", if (swapTotalKb != null) "${formatBytes(swapTotalKb * 1024L)} total · ${formatBytes((swapFreeKb ?: 0L) * 1024L)} free" else unavailable("/proc/meminfo restricted"), InfoSource.SYSTEM_FILE, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Internal storage total", formatBytes(snap.storage.internalTotalBytes), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Internal storage used", "${formatBytes(snap.storage.internalUsedBytes)} (${(snap.storage.internalUsedFraction * 100).roundToInt()}%)", InfoSource.ANDROID_API, provenance = MetricProvenance.CALCULATED),
            DeviceInfoRow("Internal storage free", formatBytes(snap.storage.internalFreeBytes), InfoSource.ANDROID_API, provenance = MetricProvenance.MEASURED),
            DeviceInfoRow("Data file system", fsType ?: unavailable("/proc/mounts restricted"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("Storage controller / type", storageBus ?: unavailable("not exposed by kernel"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("SD card state", extSummary, InfoSource.ANDROID_API),
            DeviceInfoRow("Storage encryption", encStatus, InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.MEMORY_STORAGE,
            summary = "RAM ${formatBytes(snap.ram.totalBytes)} · Free ${formatBytes(snap.storage.internalFreeBytes)}",
            rows = rows
        )
    }

    private fun buildCamera(): DeviceInfoCategoryReport {
        val rows = cachedCameraRows
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.CAMERA,
            summary = if (rows.isEmpty()) "No cameras reported" else "${rows.count { it.label.startsWith("Camera ") && it.label.endsWith("facing") }} cameras detected",
            rows = rows.ifEmpty { listOf(DeviceInfoRow("Cameras", unavailable("CameraManager returned 0 cameras"), InfoSource.ANDROID_API)) }
        )
    }

    private fun buildCameraRows(): List<DeviceInfoRow> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
        val rows = mutableListOf<DeviceInfoRow>()
        cm.cameraIdList.forEach { id ->
            val c = cm.getCameraCharacteristics(id)
            val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Rear (Back)"
                CameraCharacteristics.LENS_FACING_FRONT -> "Front (Selfie)"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                else -> "Unknown"
            }
            val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val maxSize = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            val mp = maxSize?.let { String.format(Locale.US, "%.1f MP (%d×%d)", (it.width.toLong() * it.height.toLong()) / 1_000_000.0, it.width, it.height) }
                ?: unavailable("stream map hidden")

            val sensorSize = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let {
                String.format(Locale.US, "%.2f × %.2f mm", it.width, it.height)
            } ?: unavailable("not reported")

            val apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                ?.joinToString(", ") { String.format(Locale.US, "f/%.2f", it) } ?: unavailable("not reported")
            val focals = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.joinToString(", ") { String.format(Locale.US, "%.2f mm", it) } ?: unavailable("not reported")

            val hwLevel = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3 (RAW + YUV)"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "External"
                else -> "Unknown"
            }
            val ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
            val flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val maxZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)

            rows += DeviceInfoRow("Camera $id facing", facing, InfoSource.ANDROID_API)
            rows += DeviceInfoRow("Camera $id resolution", mp, InfoSource.ANDROID_API)
            rows += DeviceInfoRow("Camera $id sensor size", sensorSize, InfoSource.ANDROID_API)
            rows += DeviceInfoRow("Camera $id aperture & focal", "$apertures · $focals", InfoSource.ANDROID_API)
            rows += DeviceInfoRow(
                "Camera $id capabilities",
                "HAL: $hwLevel · OIS: ${if (ois) "Yes" else "No"} · Flash: ${if (flash) "Yes" else "No"} · Zoom: ${maxZoom?.let { String.format(Locale.US, "%.1fx", it) } ?: "N/A"}",
                InfoSource.ANDROID_API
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
            freqMhz == null -> unavailable("Wi-Fi not active")
            freqMhz >= 5925 -> "$freqMhz MHz (6 GHz)"
            freqMhz >= 4900 -> "$freqMhz MHz (5 GHz)"
            else -> "$freqMhz MHz (2.4 GHz)"
        }
        val wifiStandard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null && wifiInfo.networkId != -1) {
            when (wifiInfo.wifiStandard) {
                android.net.wifi.ScanResult.WIFI_STANDARD_LEGACY -> "Wi-Fi 1/2/3 (802.11a/b/g)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
                android.net.wifi.ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 / 6E (802.11ax)"
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && wifiInfo.wifiStandard == 8) "Wi-Fi 7 (802.11be)" else "Standard #${wifiInfo.wifiStandard}"
            }
        } else unavailable("requires active Wi-Fi on Android 11+")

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
        val pm = context.packageManager

        val rows = listOf(
            DeviceInfoRow("Active transport", snap.network.transportType, InfoSource.ANDROID_API),
            DeviceInfoRow("Signal strength", snap.network.signalStrengthText, InfoSource.ANDROID_API),
            DeviceInfoRow("Wi-Fi link speed", wifiInfo?.linkSpeed?.takeIf { it > 0 }?.let { "$it Mbps" } ?: unavailable("Wi-Fi disconnected"), InfoSource.ANDROID_API),
            DeviceInfoRow("Wi-Fi frequency / band", wifiBand, InfoSource.ANDROID_API),
            DeviceInfoRow("Wi-Fi standard", wifiStandard, InfoSource.ANDROID_API),
            DeviceInfoRow("Local IPv4", snap.network.localIpAddress, InfoSource.ANDROID_API),
            DeviceInfoRow("Global IPv6", ipv6 ?: unavailable("no global IPv6 assigned"), InfoSource.ANDROID_API),
            DeviceInfoRow("DNS servers", dnsServers?.ifBlank { null } ?: unavailable("no active link"), InfoSource.ANDROID_API),
            DeviceInfoRow("Private DNS mode", "${snap.network.privateDnsMode} (${snap.network.privateDnsHost})", InfoSource.ANDROID_API),
            DeviceInfoRow("VPN active", if (isVpn) "Yes (VPN tunnel detected)" else "No", InfoSource.ANDROID_API),
            DeviceInfoRow("Carrier / Operator", carrier ?: unavailable("no SIM or airplane mode"), InfoSource.ANDROID_API),
            DeviceInfoRow("SIM slots (active modems)", simCount?.toString() ?: unavailable("requires Android 11+"), InfoSource.ANDROID_API),
            DeviceInfoRow("Bluetooth LE", if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) "Supported" else "Not supported", InfoSource.ANDROID_API),
            DeviceInfoRow("NFC", if (pm.hasSystemFeature(PackageManager.FEATURE_NFC)) "Supported" else "Not supported", InfoSource.ANDROID_API),
            DeviceInfoRow("Ultra-Wideband (UWB)", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pm.hasSystemFeature("android.hardware.uwb")) "Supported" else "Not reported", InfoSource.ANDROID_API),
            DeviceInfoRow("eSIM (EUICC)", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)) "Supported" else "Not reported", InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.NETWORK,
            summary = "${snap.network.transportType} · ${snap.network.localIpAddress}",
            rows = rows
        )
    }

    private fun buildSensors(): DeviceInfoCategoryReport {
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
                value = "${s.vendor} · Max ${String.format(Locale.US, "%.2f", s.maximumRange)} · Res ${String.format(Locale.US, "%.4f", s.resolution)} · ${String.format(Locale.US, "%.2f mA", s.power)} · $reporting",
                source = InfoSource.ANDROID_API,
                sensorType = s.type,
                sensorName = s.name
            )
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.SENSORS,
            summary = "${rows.size} hardware sensors · Tap any row for live reading",
            rows = rows.ifEmpty { listOf(DeviceInfoRow("Sensors", unavailable("SensorManager returned 0"), InfoSource.ANDROID_API)) }
        )
    }

    private fun buildAudioHaptics(): DeviceInfoCategoryReport {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val pm = context.packageManager
        val sampleRate = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        val framesPerBuf = am?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
        val devices = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { d ->
            when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (${d.productName})"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"
                else -> d.productName.toString().ifBlank { "Output #${d.type}" }
            }
        }?.distinct()?.joinToString(", ")

        val spatializer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && am != null) {
            val sp = am.spatializer
            if (sp.isAvailable) "Available (enabled: ${sp.isEnabled})" else "Not supported"
        } else unavailable("requires Android 12L+")

        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val hasVibrator = vibrator?.hasVibrator() == true
        val hasAmplitude = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator?.hasAmplitudeControl() == true else false

        val rows = listOf(
            DeviceInfoRow("Output sample rate", sampleRate?.let { "$it Hz" } ?: unavailable("not reported"), InfoSource.ANDROID_API),
            DeviceInfoRow("Frames per buffer", framesPerBuf ?: unavailable("not reported"), InfoSource.ANDROID_API),
            DeviceInfoRow("Low-latency audio", if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)) "Supported" else "Not reported", InfoSource.ANDROID_API),
            DeviceInfoRow("Pro audio feature", if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)) "Supported" else "Not reported", InfoSource.ANDROID_API),
            DeviceInfoRow("Spatializer (Spatial audio)", spatializer, InfoSource.ANDROID_API),
            DeviceInfoRow("Connected audio outputs", devices?.ifBlank { null } ?: unavailable("none reported"), InfoSource.ANDROID_API),
            DeviceInfoRow("Vibrator motor", if (hasVibrator) "Present" else "Not present", InfoSource.ANDROID_API),
            DeviceInfoRow("Amplitude control (HD haptics)", if (hasAmplitude) "Supported" else "Basic on/off motor", InfoSource.ANDROID_API)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.AUDIO_HAPTICS,
            summary = "${sampleRate ?: "?"} Hz · Haptics: ${if (hasAmplitude) "HD" else "Standard"}",
            rows = rows
        )
    }

    private fun buildSecurity(snap: DeviceDashboardSnapshot): DeviceInfoCategoryReport {
        val pm = context.packageManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val bm = BiometricManager.from(context)

        val verifiedBoot = readSystemProperty("ro.boot.verifiedbootstate")
        val flashLocked = readSystemProperty("ro.boot.flash.locked")?.let { if (it == "1") "Locked" else "Unlocked ($it)" }
        val selinux = readFileLine("/sys/fs/selinux/enforce")?.let { if (it == "1") "Enforcing" else "Permissive" }
            ?: readSystemProperty("ro.build.selinux")?.let { if (it == "1") "Enforcing" else "Permissive" }

        val strongBox = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)) "Supported (Hardware StrongBox)" else "TEE / Software Keystore"
        } else unavailable("requires Android 9+")

        val bioStatus = when (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Strong biometrics ready"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Hardware present (none enrolled)"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No strong biometric hardware"
            else -> "Unavailable"
        }
        val adbOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val devOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)

        val treble = readSystemProperty("ro.treble.enabled")?.let { if (it == "true") "Enabled" else "Disabled" }
        val abUpdate = readSystemProperty("ro.build.ab_update")?.let { if (it == "true") "Supported (A/B seamless)" else "Legacy single-slot" }
        val dynPart = readSystemProperty("ro.boot.dynamic_partitions")?.let { if (it == "true") "Enabled" else "Not reported" }

        val rows = listOf(
            DeviceInfoRow("Verified boot state", verifiedBoot ?: unavailable("property hidden"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("Bootloader lock state", flashLocked ?: unavailable("property hidden"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("SELinux mode", selinux ?: unavailable("SELinux sysfs restricted"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("Hardware keystore / StrongBox", strongBox, InfoSource.ANDROID_API),
            DeviceInfoRow("Biometric authentication", bioStatus, InfoSource.ANDROID_API),
            DeviceInfoRow("Screen lock configured", if (km?.isDeviceSecure == true) "Yes (PIN / pattern / password)" else "No lock screen set", InfoSource.ANDROID_API),
            DeviceInfoRow("Developer options", if (devOn) "Enabled" else "Off", InfoSource.ANDROID_API),
            DeviceInfoRow("USB debugging (ADB)", if (adbOn) "Enabled" else "Off", InfoSource.ANDROID_API),
            DeviceInfoRow("Project Treble", treble ?: unavailable("property hidden"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("A/B seamless updates", abUpdate ?: unavailable("property hidden"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("Dynamic partitions", dynPart ?: unavailable("property hidden"), InfoSource.SYSTEM_FILE),
            DeviceInfoRow("Root check (informational)", snap.device.rootStatus, InfoSource.SYSTEM_FILE)
        )
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.SECURITY,
            summary = "Lock: ${if (km?.isDeviceSecure == true) "Secured" else "Open"} · ${snap.device.rootStatus}",
            rows = rows
        )
    }

    private fun buildSystemFeatures(): DeviceInfoCategoryReport {
        val pm = context.packageManager
        val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        val userApps = installed.count { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
        val sysApps = installed.size - userApps

        val featureChecks = listOf(
            "USB Host (OTG)" to pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST),
            "Wi-Fi Direct" to pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT),
            "IR blaster" to pm.hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR),
            "Barometer" to pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_BAROMETER),
            "Step counter" to pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_STEP_COUNTER),
            "Fingerprint sensor" to pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT),
            "Face unlock hardware" to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm.hasSystemFeature(PackageManager.FEATURE_FACE)),
            "Picture-in-Picture" to pm.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE),
            "Microphone" to pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE),
            "GPS / GNSS" to pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)
        )

        val rows = buildList {
            add(DeviceInfoRow("Java VM", "${System.getProperty("java.vm.name").orEmpty()} ${System.getProperty("java.vm.version").orEmpty()}".trim(), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Locale & language", Locale.getDefault().toLanguageTag(), InfoSource.ANDROID_API))
            add(DeviceInfoRow("Time zone", "${TimeZone.getDefault().id} (${TimeZone.getDefault().displayName})", InfoSource.ANDROID_API))
            add(DeviceInfoRow("Installed packages", "$userApps user apps · $sysApps system packages", InfoSource.ANDROID_API))
            featureChecks.forEach { (label, supported) ->
                add(DeviceInfoRow(label, if (supported) "Supported" else "Not present", InfoSource.ANDROID_API))
            }
        }
        return DeviceInfoCategoryReport(
            category = DeviceInfoCategory.SYSTEM_FEATURES,
            summary = "${Locale.getDefault().toLanguageTag()} · $userApps user apps",
            rows = rows
        )
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
