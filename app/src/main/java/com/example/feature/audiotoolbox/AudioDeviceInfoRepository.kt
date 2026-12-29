package com.example.feature.audiotoolbox

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.audioadapter.api.AdapterProbeContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.roundToInt

@Singleton
class AudioDeviceInfoRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val brandAdapterManager: BrandAdapterManager
) {
    @Volatile
    var lastProbeContext: AdapterProbeContext? = null
        private set

    private data class BrandCompanionSpec(
        val brand: String,
        val keywords: List<String>,
        val packages: List<Pair<String, String>>
    )

    private val knownBrandApps = listOf(
        BrandCompanionSpec(
            brand = "Nothing / CMF",
            keywords = listOf("nothing", "ear (", "ear(", "cmf", "buds pro"),
            packages = listOf("com.nothing.smartcenter" to "Nothing X")
        ),
        BrandCompanionSpec(
            brand = "OnePlus / OPPO",
            keywords = listOf("oneplus", "nord buds", "oppo", "enco", "heymelody"),
            packages = listOf(
                "com.oplus.melody" to "HeyMelody",
                "com.heytap.headset" to "HeyMelody",
                "com.oneplus.twspods" to "OnePlus Buds"
            )
        ),
        BrandCompanionSpec(
            brand = "realme",
            keywords = listOf("realme", "buds air", "buds t", "buds q", "techlife"),
            packages = listOf("com.realme.link" to "realme Link")
        ),
        BrandCompanionSpec(
            brand = "Xiaomi / Redmi",
            keywords = listOf("xiaomi", "redmi", "poco", "mi buds", "mi true"),
            packages = listOf("com.mi.earphone" to "Xiaomi Earbuds")
        ),
        BrandCompanionSpec(
            brand = "Samsung Galaxy",
            keywords = listOf("galaxy buds", "samsung", "buds2", "buds3", "buds fe", "buds live"),
            packages = listOf(
                "com.samsung.android.app.watchmanager" to "Galaxy Wearable",
                "com.samsung.accessory.zenithmgr" to "Galaxy Buds Manager",
                "com.samsung.accessory.berrymgr" to "Galaxy Buds2 Manager",
                "com.samsung.accessory.neobeanmgr" to "Galaxy Buds Live Manager"
            )
        ),
        BrandCompanionSpec(
            brand = "Sony",
            keywords = listOf("sony", "wf-", "wh-", "linkbuds", "ult wear"),
            packages = listOf("com.sony.songpal.mdr" to "Sony Sound Connect")
        ),
        BrandCompanionSpec(
            brand = "boAt",
            keywords = listOf("boat", "airdopes", "rockerz", "nirvana", "immortal"),
            packages = listOf(
                "com.boat.hearables" to "boAt Hearables",
                "com.imagine.boat" to "boAt Nirvana"
            )
        ),
        BrandCompanionSpec(
            brand = "Noise",
            keywords = listOf("noise", "buds vs", "intellibuds", "air clips"),
            packages = listOf(
                "com.noisefit" to "NoiseFit",
                "com.noise.buds" to "Noise Audio"
            )
        ),
        BrandCompanionSpec(
            brand = "JBL",
            keywords = listOf("jbl", "tune", "wave", "live", "tour", "flip", "charge", "go "),
            packages = listOf(
                "jbl.stc.com" to "JBL Headphones",
                "com.harman.jblportable" to "JBL Portable"
            )
        ),
        BrandCompanionSpec(
            brand = "Soundcore",
            keywords = listOf("soundcore", "anker", "liberty", "space a", "life p"),
            packages = listOf("com.oceanwing.soundcore" to "soundcore")
        ),
        BrandCompanionSpec(
            brand = "Google Pixel Buds",
            keywords = listOf("pixel buds"),
            packages = listOf("com.google.android.apps.wearables.maestro.companion" to "Pixel Buds")
        ),
        BrandCompanionSpec(
            brand = "Bose",
            keywords = listOf("bose", "quietcomfort", "soundlink"),
            packages = listOf("com.bose.bosemusic" to "Bose")
        ),
        BrandCompanionSpec(
            brand = "Sennheiser",
            keywords = listOf("sennheiser", "momentum", "accentum"),
            packages = listOf("com.sennheiser.control" to "Smart Control")
        ),
        BrandCompanionSpec(
            brand = "Skullcandy",
            keywords = listOf("skullcandy", "indy", "dime", "crusher", "rail"),
            packages = listOf("com.skullcandy.skullcandyapp" to "Skullcandy")
        ),
        BrandCompanionSpec(
            brand = "Edifier / QCY",
            keywords = listOf("edifier", "qcy"),
            packages = listOf(
                "com.edifier.edifierconnect" to "Edifier Connect",
                "com.qcymall.app" to "QCY"
            )
        )
    )

    fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasBleScanPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                hasBluetoothConnectPermission()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun inspectConnectedDevice(): ConnectedAudioDeviceInfo = withContext(Dispatchers.IO) {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val hasPerm = hasBluetoothConnectPermission()
        val btEnabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

        val currentVol = audioManager?.let { am ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
            ((cur.toFloat() / max.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        } ?: 0

        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList().orEmpty()
        }.getOrDefault(emptyList())

        val btAudioOutput = outputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        val wiredOutput = outputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

        val installedApps = detectInstalledBrandApps()

        var connectedBtDevice: BluetoothDevice? = null
        var a2dpCodec = AudioCodecDetails.UNSUPPORTED
        var activeProfileLabels = mutableListOf<String>()

        if (hasPerm && adapter != null && btEnabled) {
            val a2dpProxy = queryProfileProxy<BluetoothA2dp>(adapter, BluetoothProfile.A2DP)
            if (a2dpProxy != null) {
                try {
                    val a2dpDevices = runCatching { a2dpProxy.connectedDevices }.getOrDefault(emptyList())
                    if (a2dpDevices.isNotEmpty()) {
                        activeProfileLabels += "A2DP Stereo"
                        connectedBtDevice = a2dpDevices.first()
                        a2dpCodec = readA2dpCodecDetails(a2dpProxy, connectedBtDevice)
                    }
                } finally {
                    runCatching { adapter.closeProfileProxy(BluetoothProfile.A2DP, a2dpProxy) }
                }
            }

            if (btManager != null) {
                val hfpConnected = runCatching {
                    btManager.getConnectedDevices(BluetoothProfile.HEADSET)
                }.getOrDefault(emptyList())
                if (hfpConnected.isNotEmpty()) {
                    activeProfileLabels += "Hands-Free Mic"
                    if (connectedBtDevice == null) {
                        connectedBtDevice = hfpConnected.first()
                    }
                }
            }

            if (connectedBtDevice == null) {
                val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
                connectedBtDevice = bonded.firstOrNull { isDeviceConnectedReflective(it) }
            }
        }

        val resolvedName: String
        val resolvedAddress: String
        val resolvedKind: AudioDeviceKind
        val connectionTypeLabel: String
        val isBtConnected: Boolean

        if (connectedBtDevice != null) {
            isBtConnected = true
            resolvedName = runCatching { connectedBtDevice.name }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: btAudioOutput?.productName?.toString()?.takeIf { it.isNotBlank() }
                ?: "Bluetooth Audio Device"
            resolvedAddress = runCatching { connectedBtDevice.address }.getOrDefault("")
            resolvedKind = classifyBluetoothKind(connectedBtDevice, btAudioOutput, resolvedName)
            connectionTypeLabel = "Connected by Bluetooth"
        } else if (btAudioOutput != null) {
            isBtConnected = true
            resolvedName = btAudioOutput.productName?.toString()?.takeIf { it.isNotBlank() }
                ?: "Bluetooth Audio Device"
            resolvedAddress = runCatching { btAudioOutput.address }.getOrDefault("")
            resolvedKind = classifyOutputDeviceKind(btAudioOutput, resolvedName)
            connectionTypeLabel = if (!hasPerm) {
                "Bluetooth audio active (allow permission for battery & codec)"
            } else {
                "Connected by Bluetooth"
            }
        } else if (wiredOutput != null) {
            isBtConnected = false
            resolvedName = wiredOutput.productName?.toString()?.takeIf { it.isNotBlank() }
                ?: "Wired / USB Headset"
            resolvedAddress = ""
            resolvedKind = AudioDeviceKind.WIRED_OR_USB
            connectionTypeLabel = "Connected by Cable / USB"
        } else {
            isBtConnected = false
            resolvedName = if (!btEnabled) "Bluetooth is off" else "No Bluetooth audio connected"
            resolvedAddress = ""
            resolvedKind = AudioDeviceKind.PHONE_SPEAKER
            connectionTypeLabel = if (!btEnabled) {
                "Turn on Bluetooth or connect earbuds"
            } else {
                "Using phone speaker"
            }
        }

        val batteryPct: Int? = if (hasPerm && connectedBtDevice != null) {
            readRealBluetoothBattery(connectedBtDevice)
        } else null

        val batteryText = when {
            !hasPerm && btAudioOutput != null -> "Allow Bluetooth permission to check"
            !isBtConnected -> "Not connected"
            batteryPct != null -> "$batteryPct%"
            else -> "Not supported on this device"
        }

        val sampleRatesLabel = btAudioOutput?.sampleRates
            ?.takeIf { it.isNotEmpty() }
            ?.sorted()
            ?.joinToString(" · ") { "${it / 1000f}".removeSuffix(".0") + " kHz" }
            ?: "Not supported on this device"

        val matchedBrand = matchBrandApp(resolvedName, installedApps)

        val resolvedCodec = if (!hasPerm && isBtConnected) {
            AudioCodecDetails.UNSUPPORTED.copy(summaryLabel = "Permission needed")
        } else {
            a2dpCodec
        }

        val serviceUuidStrings = if (hasPerm && connectedBtDevice != null) {
            runCatching {
                connectedBtDevice.uuids?.mapNotNull { it?.uuid?.toString() }.orEmpty()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val probeContext = AdapterProbeContext(
            deviceName = resolvedName,
            bluetoothDevice = connectedBtDevice,
            serviceUuids = serviceUuidStrings,
            vendorCompanyIds = emptyList(),
            systemBatteryPercent = batteryPct,
            codecSummary = resolvedCodec.summaryLabel,
            deviceKindLabel = resolvedKind.label,
            hasBluetoothConnectPermission = hasPerm
        )
        lastProbeContext = probeContext

        val brandTelemetry = if (isBtConnected) {
            brandAdapterManager.probeDevice(probeContext)
        } else {
            null
        }

        val finalBatteryPct = batteryPct ?: brandTelemetry?.battery?.combinedPercent
        val finalBatteryText = when {
            !hasPerm && btAudioOutput != null -> "Allow Bluetooth permission to check"
            !isBtConnected -> "Not connected"
            finalBatteryPct != null -> "$finalBatteryPct%"
            else -> "Not supported on this device"
        }

        ConnectedAudioDeviceInfo(
            hasBluetoothConnectPermission = hasPerm,
            isBluetoothEnabled = btEnabled,
            isBluetoothConnected = isBtConnected,
            deviceName = resolvedName,
            deviceAddress = resolvedAddress,
            deviceKind = resolvedKind,
            connectionTypeLabel = connectionTypeLabel,
            profileSummary = if (activeProfileLabels.isNotEmpty()) {
                activeProfileLabels.distinct().joinToString(" + ")
            } else if (btAudioOutput != null) {
                audioDeviceTypeLabel(btAudioOutput.type)
            } else {
                "Not connected"
            },
            batteryPercent = finalBatteryPct,
            batteryDisplay = finalBatteryText,
            batteryIsReported = finalBatteryPct != null,
            codec = resolvedCodec,
            outputSampleRatesLabel = sampleRatesLabel,
            supportsVolumeControl = audioManager?.isVolumeFixed != true,
            currentMediaVolumePct = currentVol,
            matchedBrandApp = matchedBrand,
            installedBrandApps = installedApps,
            serviceUuids = serviceUuidStrings,
            brandTelemetry = brandTelemetry,
            lastRefreshedAtMs = System.currentTimeMillis()
        )
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun <T : BluetoothProfile> queryProfileProxy(
        adapter: BluetoothAdapter,
        profileId: Int
    ): T? = withTimeoutOrNull(750L) {
        suspendCancellableCoroutine { cont ->
            val listener = object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                    if (cont.isActive) {
                        @Suppress("UNCHECKED_CAST")
                        cont.resume(proxy as? T)
                    } else if (proxy != null) {
                        runCatching { adapter.closeProfileProxy(profile, proxy) }
                    }
                }

                override fun onServiceDisconnected(profile: Int) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            val started = runCatching {
                adapter.getProfileProxy(context, listener, profileId)
            }.getOrDefault(false)
            if (!started && cont.isActive) {
                cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readRealBluetoothBattery(device: BluetoothDevice): Int? {
        val reflectiveLevel = runCatching {
            val method = device.javaClass.getMethod("getBatteryLevel")
            (method.invoke(device) as? Int)
        }.getOrNull()
        if (reflectiveLevel != null && reflectiveLevel in 0..100) {
            return reflectiveLevel
        }

        // Also check sticky battery level intent if system emitted one for this address
        val sticky = runCatching {
            context.registerReceiver(
                null,
                IntentFilter("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            )
        }.getOrNull()
        if (sticky != null) {
            val intentDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                sticky.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                sticky.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            val level = sticky.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
            if (intentDevice?.address == device.address && level in 0..100) {
                return level
            }
        }
        return null
    }

    private fun isDeviceConnectedReflective(device: BluetoothDevice): Boolean {
        return runCatching {
            val m = device.javaClass.getMethod("isConnected")
            (m.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun readA2dpCodecDetails(
        a2dp: BluetoothA2dp,
        device: BluetoothDevice
    ): AudioCodecDetails {
        return runCatching {
            val getStatusMethod = a2dp.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
            val status = getStatusMethod.invoke(a2dp, device) ?: return AudioCodecDetails.UNSUPPORTED
            val configMethod = status.javaClass.getMethod("getCodecConfig")
            val config = configMethod.invoke(status) as? BluetoothCodecConfig
                ?: return AudioCodecDetails.UNSUPPORTED

            val codecName = decodeCodecName(config.codecType)
            val sampleRate = decodeSampleRate(config.sampleRate)
            val bits = decodeBitsPerSample(config.bitsPerSample)
            val channelMode = decodeChannelMode(config.channelMode)
            val codecSpecific = decodeCodecQualityNote(config)
            val summary = listOf(codecName, sampleRate, bits)
                .filter { it != "Not supported on this device" && it.isNotBlank() }
                .joinToString(" · ")
                .ifBlank { codecName }

            AudioCodecDetails(
                isReported = codecName != "Not supported on this device",
                codecName = codecName,
                sampleRateLabel = sampleRate,
                bitDepthLabel = bits,
                channelModeLabel = channelMode,
                bitrateOrQualityLabel = codecSpecific,
                summaryLabel = summary
            )
        }.getOrDefault(AudioCodecDetails.UNSUPPORTED)
    }

    private fun decodeCodecName(codecType: Int): String = when (codecType) {
        0 -> "SBC"
        1 -> "AAC"
        2 -> "aptX"
        3 -> "aptX HD"
        4 -> "LDAC"
        5 -> "LC3"
        6 -> "Opus"
        else -> if (codecType >= 0) "Bluetooth Codec ($codecType)" else "Not supported on this device"
    }

    private fun decodeSampleRate(mask: Int): String = when (mask) {
        BluetoothCodecConfig.SAMPLE_RATE_44100 -> "44.1 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_48000 -> "48 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_88200 -> "88.2 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_96000 -> "96 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_176400 -> "176.4 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_192000 -> "192 kHz"
        else -> "Not supported on this device"
    }

    private fun decodeBitsPerSample(mask: Int): String = when (mask) {
        BluetoothCodecConfig.BITS_PER_SAMPLE_16 -> "16-bit"
        BluetoothCodecConfig.BITS_PER_SAMPLE_24 -> "24-bit"
        BluetoothCodecConfig.BITS_PER_SAMPLE_32 -> "32-bit"
        else -> "Not supported on this device"
    }

    private fun decodeChannelMode(mask: Int): String = when (mask) {
        BluetoothCodecConfig.CHANNEL_MODE_MONO -> "Mono"
        BluetoothCodecConfig.CHANNEL_MODE_STEREO -> "Stereo"
        else -> "Not supported on this device"
    }

    private fun decodeCodecQualityNote(config: BluetoothCodecConfig): String {
        if (config.codecType == 4) { // LDAC
            return when (config.codecSpecific1) {
                1000L -> "LDAC Quality (990 kbps)"
                1001L -> "LDAC Balanced (660 kbps)"
                1002L -> "LDAC Connection (330 kbps)"
                1003L -> "LDAC Adaptive"
                else -> "LDAC Adaptive"
            }
        }
        return "Reported by Android Bluetooth"
    }

    @SuppressLint("MissingPermission")
    private fun classifyBluetoothKind(
        btDevice: BluetoothDevice,
        audioOut: AudioDeviceInfo?,
        name: String
    ): AudioDeviceKind {
        val majorMinor = runCatching { btDevice.bluetoothClass?.deviceClass }.getOrNull()
        val lower = name.lowercase()
        return when {
            lower.contains("speaker") || lower.contains("soundbar") || lower.contains("boom") ||
                lower.contains("flip") || lower.contains("stone") ||
                majorMinor == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER ||
                majorMinor == BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO ||
                audioOut?.type == AudioDeviceInfo.TYPE_BLE_SPEAKER -> AudioDeviceKind.BLUETOOTH_SPEAKER
            lower.contains("neckband") || lower.contains("rockerz") || lower.contains("bullets") ||
                lower.contains("headphone") || lower.contains("wh-") -> AudioDeviceKind.NECKBAND_HEADPHONES
            else -> AudioDeviceKind.EARBUDS_HEADSET
        }
    }

    private fun classifyOutputDeviceKind(info: AudioDeviceInfo, name: String): AudioDeviceKind {
        val lower = name.lowercase()
        return when {
            info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                lower.contains("speaker") || lower.contains("soundbar") -> AudioDeviceKind.BLUETOOTH_SPEAKER
            lower.contains("neckband") || lower.contains("headphone") -> AudioDeviceKind.NECKBAND_HEADPHONES
            else -> AudioDeviceKind.EARBUDS_HEADSET
        }
    }

    private fun audioDeviceTypeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "A2DP Media Audio"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Call / Mic"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "LE Audio Headset"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "LE Audio Speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Audio"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
        else -> "Standard Audio Output"
    }

    private fun detectInstalledBrandApps(): List<BrandCompanionApp> {
        val pm = context.packageManager
        val list = mutableListOf<BrandCompanionApp>()
        for (spec in knownBrandApps) {
            for ((pkg, appLabel) in spec.packages) {
                val installed = runCatching {
                    pm.getLaunchIntentForPackage(pkg) != null
                }.getOrDefault(false)
                if (installed) {
                    list += BrandCompanionApp(
                        brandName = spec.brand,
                        appName = appLabel,
                        packageName = pkg,
                        isInstalled = true
                    )
                }
            }
        }
        return list.distinctBy { it.packageName }
    }

    private fun matchBrandApp(
        deviceName: String,
        installedApps: List<BrandCompanionApp>
    ): BrandCompanionApp? {
        if (installedApps.isEmpty()) return null
        val lower = deviceName.lowercase()
        for (spec in knownBrandApps) {
            if (spec.keywords.any { lower.contains(it) }) {
                val pkgSet = spec.packages.map { it.first }.toSet()
                installedApps.firstOrNull { it.packageName in pkgSet }?.let { return it }
            }
        }
        return installedApps.firstOrNull()
    }

    fun launchPackage(packageName: String): Boolean {
        return runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun loadLaunchableMusicAndAudioApps(): List<LaunchableAudioApp> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        }.getOrDefault(emptyList())

        val preferredAudioKeywords = setOf(
            "spotify", "music", "youtube", "ytmusic", "jiosaavn", "gaana", "wynk",
            "apple", "amazon", "audible", "podcast", "vlc", "poweramp", "mxtech",
            "soundcloud", "deezer", "tidal", "plex", "radio", "audiobook"
        )

        return resolved
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                LaunchableAudioApp(pkg, label)
            }
            .distinctBy { it.packageName }
            .sortedWith(
                compareByDescending<LaunchableAudioApp> { app ->
                    val hay = "${app.packageName} ${app.label}".lowercase()
                    preferredAudioKeywords.any { hay.contains(it) }
                }.thenBy { it.label.lowercase() }
            )
            .toList()
    }
}
