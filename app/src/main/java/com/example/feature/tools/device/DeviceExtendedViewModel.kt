package com.example.feature.tools.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.provider.Settings
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.home.DeviceStatsCollector
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@Immutable
data class CameraSensorInfo(
    val id: String,
    val facing: String,
    val megapixels: String,
    val focalLengths: String,
    val apertures: String,
    val hardwareLevel: String,
    val capabilities: String
)

@Immutable
data class SecurityAuditItem(
    val id: String,
    val title: String,
    val detail: String,
    val status: String // GOOD, WARNING, RISK
)

@Immutable
data class SignalReading(
    val networkType: String = "Unknown",
    val operatorName: String = "Unavailable",
    val dbm: Int? = null,
    val bandInfo: String = "Not exposed by device",
    val cellSummary: String = "Grant permission to inspect cell info",
    val historyDbm: List<Int> = emptyList()
)

@HiltViewModel
class DeviceExtendedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val deviceStatsCollector: DeviceStatsCollector
) : ViewModel() {

    private val _cameras = MutableStateFlow<List<CameraSensorInfo>>(emptyList())
    val cameras: StateFlow<List<CameraSensorInfo>> = _cameras.asStateFlow()

    private val _securityItems = MutableStateFlow<List<SecurityAuditItem>>(emptyList())
    val securityItems: StateFlow<List<SecurityAuditItem>> = _securityItems.asStateFlow()

    private val _signal = MutableStateFlow(SignalReading())
    val signal: StateFlow<SignalReading> = _signal.asStateFlow()

    val decibelState: StateFlow<DecibelSnapshot> = DecibelMeterService.snapshot

    fun loadCameras() {
        viewModelScope.launch {
            _cameras.value = withContext(Dispatchers.Default) { inspectCameras() }
        }
    }

    fun runSecurityAudit() {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.feature.root.RootManager.refreshRootStatus(context, forceNewShell = false)
            _securityItems.value = buildSecurityAudit()
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshSignal() {
        viewModelScope.launch {
            val reading = withContext(Dispatchers.Default) { readCellSignal() }
            val updatedHist = (_signal.value.historyDbm + listOfNotNull(reading.dbm)).takeLast(40)
            _signal.value = reading.copy(historyDbm = updatedHist)
        }
    }

    private fun inspectCameras(): List<CameraSensorInfo> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm.cameraIdList.map { id ->
            val chars = cm.getCameraCharacteristics(id)
            val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Rear"
                CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                else -> "Unknown"
            }
            val arraySize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val mp = if (arraySize != null) {
                String.format(Locale.US, "%.1f MP (%dx%d)", (arraySize.width.toLong() * arraySize.height.toLong()) / 1_000_000.0, arraySize.width, arraySize.height)
            } else "Not reported"
            val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.joinToString(", ") { String.format(Locale.US, "%.2f mm", it) }
                ?: "Not reported"
            val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                ?.joinToString(", ") { String.format(Locale.US, "f/%.1f", it) }
                ?: "Not reported"
            val level = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (Full + RAW/YUV)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "LEGACY"
            }
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.toList()
                ?.mapNotNull { cap ->
                    when (cap) {
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "Manual"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "Burst"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "Depth"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA -> "Multi-Cam"
                        else -> null
                    }
                }?.distinct()?.joinToString(" · ").orEmpty().ifBlank { "Standard" }

            CameraSensorInfo(id, facing, mp, focals, apertures, level, caps)
        }
    }.getOrDefault(emptyList())

    private fun buildSecurityAudit(): List<SecurityAuditItem> {
        val items = mutableListOf<SecurityAuditItem>()
        // 1. Security patch age
        val patch = Build.VERSION.SECURITY_PATCH
        val patchDays = runCatching {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)
            if (d != null) ((Date().time - d.time) / 86_400_000L).toInt() else -1
        }.getOrDefault(-1)
        items += SecurityAuditItem(
            id = "patch",
            title = "Security patch level",
            detail = if (patchDays >= 0) "$patch ($patchDays days ago)" else patch,
            status = when {
                patchDays in 0..95 -> "GOOD"
                patchDays in 96..210 -> "WARNING"
                else -> "RISK"
            }
        )
        // 2. Root / Bootloader
        val rootEnv = com.example.feature.root.RootManager.envState.value
        val rootInfo = if (rootEnv.lastCheckedMs > 0L) rootEnv.summaryLabel else deviceStatsCollector.collectSnapshot().device.rootStatus
        val verifiedBoot = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("getprop", "ro.boot.verifiedbootstate"))
            proc.inputStream.bufferedReader().readText().trim().ifBlank { "unknown" }
        }.getOrDefault("unknown")
        val rootOk = rootEnv.accessState == com.example.feature.root.RootAccessState.NOT_ROOTED && verifiedBoot != "orange"
        items += SecurityAuditItem(
            id = "boot_root",
            title = "Bootloader & root state",
            detail = "Root: $rootInfo · SELinux: ${rootEnv.selinuxMode} · Verified boot: $verifiedBoot",
            status = if (rootOk) "GOOD" else "WARNING"
        )
        // 3. Encryption status
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        @Suppress("DEPRECATION")
        val encStatus = dpm?.storageEncryptionStatus ?: DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED
        val encGood = encStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE ||
            encStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER
        items += SecurityAuditItem(
            id = "encryption",
            title = "Storage encryption",
            detail = if (encGood) "Encrypted (Active)" else "Not active / unknown",
            status = if (encGood) "GOOD" else "RISK"
        )
        // 4. Screen lock
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val secureLock = km?.isDeviceSecure == true
        items += SecurityAuditItem(
            id = "lock",
            title = "Device screen lock",
            detail = if (secureLock) "PIN / Pattern / Biometric enabled" else "No secure lock screen set",
            status = if (secureLock) "GOOD" else "RISK"
        )
        // 5. Developer options
        val devEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        items += SecurityAuditItem(
            id = "dev_opts",
            title = "Developer options",
            detail = if (devEnabled) "Enabled" else "Off",
            status = if (devEnabled) "WARNING" else "GOOD"
        )
        // 6. USB Debugging (ADB)
        val adbEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        items += SecurityAuditItem(
            id = "adb",
            title = "USB debugging (ADB)",
            detail = if (adbEnabled) "Enabled — turn off when not developing" else "Off",
            status = if (adbEnabled) "RISK" else "GOOD"
        )
        // 7. Unknown sources (this app)
        val canInstallUnknown = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        items += SecurityAuditItem(
            id = "unknown_src",
            title = "Install unknown apps (DroidHub)",
            detail = if (canInstallUnknown) "Allowed for A2Z DroidHub (used by Apps installer)" else "Not granted",
            status = if (canInstallUnknown) "WARNING" else "GOOD"
        )
        return items
    }

    @SuppressLint("MissingPermission")
    private fun readCellSignal(): SignalReading {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return SignalReading(cellSummary = "Telephony hardware not present")
        val hasPhonePerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val hasLocPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        val operator = tm.networkOperatorName.orEmpty().ifBlank { "No SIM / Offline" }
        val netType = if (hasPhonePerm) {
            when (tm.dataNetworkType) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_HSPAP,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G HSPA/UMTS"
                TelephonyManager.NETWORK_TYPE_EDGE,
                TelephonyManager.NETWORK_TYPE_GPRS -> "2G GSM/EDGE"
                else -> "Mobile / None"
            }
        } else "Grant Phone State permission"

        if (!hasLocPerm) {
            return SignalReading(
                networkType = netType,
                operatorName = operator,
                cellSummary = "Grant Location permission to read live cell towers & dBm"
            )
        }

        val cells = runCatching { tm.allCellInfo.orEmpty() }.getOrDefault(emptyList())
        val registered = cells.firstOrNull { it.isRegistered } ?: cells.firstOrNull()
        var dbm: Int? = null
        var band = "Not exposed by device"
        var summary = "${cells.size} cell(s) visible"

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && registered is CellInfoNr -> {
                val strength = registered.cellSignalStrength as? CellSignalStrengthNr
                dbm = strength?.dbm?.takeIf { it in -150..-30 }
                val id = registered.cellIdentity
                val nrInfo = id.toString()
                val arfcnMatch = Regex("mNrarfcn=(\\d+)").find(nrInfo)?.groupValues?.getOrNull(1)
                band = if (arfcnMatch != null) "5G NR · NRARFCN $arfcnMatch" else "5G NR"
                summary = "Registered 5G NR cell · ${cells.size} total visible"
            }
            registered is CellInfoLte -> {
                dbm = registered.cellSignalStrength.dbm.takeIf { it in -150..-30 }
                val earfcn = registered.cellIdentity.earfcn
                val pci = registered.cellIdentity.pci
                band = if (earfcn != Int.MAX_VALUE) "4G LTE · EARFCN $earfcn · PCI $pci" else "4G LTE"
                summary = "Registered LTE cell · ${cells.size} total visible"
            }
            registered is CellInfoWcdma -> {
                dbm = registered.cellSignalStrength.dbm.takeIf { it in -150..-30 }
                band = "3G WCDMA"
                summary = "Registered 3G cell · ${cells.size} total visible"
            }
            registered is CellInfoGsm -> {
                dbm = registered.cellSignalStrength.dbm.takeIf { it in -150..-30 }
                band = "2G GSM"
                summary = "Registered 2G cell · ${cells.size} total visible"
            }
        }

        return SignalReading(
            networkType = netType,
            operatorName = operator,
            dbm = dbm,
            bandInfo = band,
            cellSummary = summary
        )
    }

    companion object {
        fun approxAltitudeFromPressure(hPa: Float): Int {
            return (44330.0 * (1.0 - Math.pow((hPa / 1013.25).toDouble(), 0.1903))).roundToInt()
        }
    }
}
