package com.example.feature.tools.pchid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Manages Android's BluetoothHidDevice profile proxy without any PC software.
 *
 * Privacy guarantee: never logs, stores, or inspects typed keys or text.
 * Safety guarantee: always sends empty release reports on disconnect, connection loss, or shutdown.
 */
class BluetoothHidController(
    private val context: Context,
    private val onNumLockChanged: (Boolean?) -> Unit = {},
    private val onLog: (BtLogEntry) -> Unit = {},
    private val onPairingEvent: (
        step: BtPairingStep,
        message: String,
        externalWarning: Boolean,
        failureCount: Int,
        testKeyConfirmed: Boolean,
        appRegistered: Boolean,
        discoverableActive: Boolean
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    private val onNearbyChanged: (scanning: Boolean, pcs: List<PairedPcInfo>) -> Unit = { _, _ -> },
    private val onStateChanged: (
        status: HidSupportStatus,
        detail: String,
        computers: List<PairedPcInfo>,
        otherDevices: List<PairedPcInfo>,
        connectedDevice: PairedPcInfo?,
        suggestRepairHelp: Boolean
    ) -> Unit
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    @Volatile private var hidDevice: BluetoothHidDevice? = null
    @Volatile private var appRegistered = false
    @Volatile private var hidSupportedFlag = false
    @Volatile private var discoverableActive = false
    @Volatile private var inAppPairingActive = false
    @Volatile private var externalSettingsWarning = false
    @Volatile private var testKeyConfirmed = false
    @Volatile private var pairingStep = BtPairingStep.IDLE
    private var pairingStepMessage = ""
    private var bondFailureCount = 0
    private var pendingBondConnectAddress: String? = null
    private val discoveredDevicesMap = LinkedHashMap<String, PairedPcInfo>()
    @Volatile private var scanningNearby = false
    @Volatile private var usingCompatDescriptor = false
    @Volatile private var intentionalReregister = false
    private var pendingReconnectAddress: String? = null
    private var proxyRequested = false
    private var receiverRegistered = false
    @Volatile private var currentConnected: BluetoothDevice? = null
    private var connectingAddress: String? = null
    @Volatile private var activeProtocol: Byte = BluetoothHidDevice.PROTOCOL_REPORT_MODE
    private var lastStatus = HidSupportStatus.CHECKING
    private var lastDetail = ""
    private var timeoutRunnable: Runnable? = null
    private var retryTimeoutRunnable: Runnable? = null
    private var retryActionRunnable: Runnable? = null
    private var pollRunnable: Runnable? = null
    private var autoRetriedAddress: String? = null
    private var reregisterFallbackRunnable: Runnable? = null
    private var reregisterTimeoutRunnable: Runnable? = null
    private var lastAttemptedCompatForAddress: String? = null
    private var lastAttemptedKeyboardOnlyForAddress: String? = null
    @Volatile private var useKeyboardSubclass: Boolean = false
    private var testKeyRunnable: Runnable? = null

    private fun log(category: String, message: String) {
        mainHandler.post {
            onLog(BtLogEntry(category = category, message = message))
        }
    }

    private fun emitPairingState(
        step: BtPairingStep = pairingStep,
        message: String = pairingStepMessage
    ) {
        pairingStep = step
        pairingStepMessage = message
        mainHandler.post {
            onPairingEvent(
                step,
                message,
                externalSettingsWarning,
                bondFailureCount,
                testKeyConfirmed,
                appRegistered,
                discoverableActive
            )
        }
    }

    fun isAppRegistered(): Boolean = appRegistered
    fun isHidSupported(): Boolean = hidSupportedFlag

    fun buildDiagnostics(): BtDiagnosticsSnapshot = BtDiagnosticsSnapshot(
        androidRelease = Build.VERSION.RELEASE ?: "Unknown",
        sdkInt = Build.VERSION.SDK_INT,
        brand = (Build.MANUFACTURER ?: Build.BRAND ?: "Unknown").replaceFirstChar { it.uppercase() },
        model = Build.MODEL ?: "",
        hidSupported = hidSupportedFlag,
        appRegistered = appRegistered,
        discoverableActive = discoverableActive
    )

    fun clearExternalSettingsWarning() {
        externalSettingsWarning = false
        emitPairingState()
    }

    fun markDiscoverableStarted(durationSec: Int = 300) {
        discoverableActive = true
        inAppPairingActive = true
        externalSettingsWarning = false
        log("DISCOVERABLE", "Phone made visible for ${durationSec}s as \"${localPhoneName()}\"")
        emitPairingState(
            step = BtPairingStep.WAITING_PC,
            message = "On your PC: Settings > Bluetooth & devices > Add device > Bluetooth > choose \"${localPhoneName()}\""
        )
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun localPhoneName(): String {
        val btName = if (hasConnectPermission()) {
            runCatching { bluetoothAdapter?.name }.getOrNull()
        } else {
            null
        }
        return btName?.takeIf { it.isNotBlank() } ?: Build.MODEL?.takeIf { it.isNotBlank() } ?: "This phone"
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasAdvertisePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_ADVERTISE
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    when (state) {
                        BluetoothAdapter.STATE_ON -> start()
                        BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                            cancelConnectTimeout()
                            appRegistered = false
                            currentConnected = null
                            connectingAddress = null
                            onNumLockChanged(null)
                            emit(
                                HidSupportStatus.BLUETOOTH_DISABLED,
                                "Turn on Bluetooth on your phone to connect."
                            )
                        }
                    }
                }
                BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> {
                    val scanMode = intent.getIntExtra(BluetoothAdapter.EXTRA_SCAN_MODE, BluetoothAdapter.SCAN_MODE_NONE)
                    discoverableActive = scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                    log("SCAN_MODE", if (discoverableActive) "Discoverable ACTIVE" else "Discoverable OFF")
                    emitPairingState()
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val foundDev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (foundDev != null && hasConnectPermission()) {
                        val addr = foundDev.address ?: return
                        val major = runCatching { foundDev.bluetoothClass?.majorDeviceClass }
                            .getOrDefault(BluetoothClass.Device.Major.UNCATEGORIZED)
                        val labelRaw = runCatching { foundDev.name }.getOrNull().orEmpty()
                        val isPc = isLikelyPcDevice(labelRaw, major)
                        if (isPc) {
                            val label = labelRaw.takeIf { it.isNotBlank() } ?: "PC ($addr)"
                            discoveredDevicesMap[addr] = PairedPcInfo(
                                name = label,
                                address = addr,
                                isConnected = currentConnected?.address == addr,
                                isConnecting = connectingAddress == addr,
                                isComputerClass = true
                            )
                            onNearbyChanged(scanningNearby, discoveredDevicesMap.values.toList())
                            log("DISCOVERY", "Found nearby PC: $label")
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    scanningNearby = false
                    onNearbyChanged(false, discoveredDevicesMap.values.toList())
                    log("DISCOVERY", "Scan finished (${discoveredDevicesMap.size} PC(s) found)")
                }
                BluetoothDevice.ACTION_PAIRING_REQUEST -> {
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
                    val passkey = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_KEY, -1)
                    val variantLabel = BluetoothPairingFormatter.formatPairingVariant(variant)
                    val devName = if (hasConnectPermission()) runCatching { dev?.name }.getOrNull() ?: "PC" else "PC"
                    log("PAIRING_REQ", "Request from $devName: $variantLabel" + if (passkey >= 0) " (code $passkey)" else "")
                    if (!inAppPairingActive) {
                        externalSettingsWarning = true
                    }
                    emitPairingState(
                        step = BtPairingStep.PAIRING_REQUEST,
                        message = "Pairing request ($variantLabel) from $devName"
                    )
                    if (dev != null && hasConnectPermission()) {
                        when (variant) {
                            BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION,
                            3 /* PAIRING_VARIANT_CONSENT */ -> {
                                val confirmed = runCatching { dev.setPairingConfirmation(true) }
                                if (confirmed.isSuccess) {
                                    log("PAIRING_REQ", "Auto-confirmed numeric match/consent for $devName")
                                } else {
                                    log("PAIRING_REQ", "Android requires manual tap on dialog (${confirmed.exceptionOrNull()?.javaClass?.simpleName})")
                                }
                            }
                            BluetoothDevice.PAIRING_VARIANT_PIN -> {
                                val pinOk = runCatching { dev.setPin("0000".toByteArray()) }
                                log("PAIRING_REQ", if (pinOk.isSuccess) "Submitted default PIN" else "PIN requires user/system dialog (${pinOk.exceptionOrNull()?.javaClass?.simpleName})")
                            }
                        }
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val prevBondState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val bondedDev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devLabel = if (hasConnectPermission()) runCatching { bondedDev?.name }.getOrNull() ?: "device" else "device"
                    log(
                        "BOND",
                        "$devLabel: ${BluetoothPairingFormatter.formatBondState(prevBondState)} -> ${BluetoothPairingFormatter.formatBondState(bondState)}"
                    )
                    if (BluetoothPairingFormatter.isExternalSettingsPairing(inAppPairingActive, bondState)) {
                        externalSettingsWarning = true
                        log("WARNING", "Pairing started outside this screen (Windows may bind calls/contacts instead of HID).")
                    }
                    if (hasConnectPermission()) {
                        when (bondState) {
                            BluetoothDevice.BOND_BONDING -> {
                                emitPairingState(
                                    step = BtPairingStep.PAIRING_REQUEST,
                                    message = "Bonding with $devLabel..."
                                )
                            }
                            BluetoothDevice.BOND_BONDED -> {
                                bondFailureCount = 0
                                bondedDev?.let { dev -> runCatching { dev.fetchUuidsWithSdp() } }
                                val hid = hidDevice
                                if (hid != null && !appRegistered) {
                                    registerHidApp(hid, compatMode = usingCompatDescriptor)
                                }
                                if (bondedDev != null && (inAppPairingActive || pendingBondConnectAddress == bondedDev.address)) {
                                    pendingBondConnectAddress = null
                                    emitPairingState(
                                        step = BtPairingStep.CONNECTING_HID,
                                        message = "Bonded! Connecting keyboard & mouse..."
                                    )
                                    mainHandler.postDelayed({ connect(bondedDev.address) }, 450L)
                                }
                            }
                            BluetoothDevice.BOND_NONE -> {
                                if (prevBondState == BluetoothDevice.BOND_BONDING) {
                                    bondFailureCount++
                                    pendingBondConnectAddress = null
                                    val suggestWifi = BluetoothPairingFormatter.shouldSuggestWifiUltra(bondFailureCount, hidSupportedFlag)
                                    val errText = if (suggestWifi) {
                                        "Bonding failed ($bondFailureCount times). Remove phone from Windows & try Wi-Fi Ultra."
                                    } else {
                                        "Incorrect PIN/passkey or bonding refused. Tap Fix & re-pair to remove old bond & retry."
                                    }
                                    log("ERROR", errText)
                                    emitPairingState(step = BtPairingStep.FAILED, message = errText)
                                    emit(HidSupportStatus.SUPPORTED, errText, suggestRepairHelp = true)
                                    return
                                }
                            }
                        }
                        syncAlreadyConnectedFromProxy(hidDevice)
                    }
                    emit(lastStatus, lastDetail)
                }
                BluetoothHidDevice.ACTION_CONNECTION_STATE_CHANGED -> {
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val profileState = intent.getIntExtra(
                        BluetoothProfile.EXTRA_STATE,
                        BluetoothProfile.STATE_DISCONNECTED
                    )
                    if (dev != null) {
                        handleHidConnectionTransition(dev, profileState)
                    }
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            proxyRequested = false
            val hid = proxy as? BluetoothHidDevice
            if (hid == null) {
                hidSupportedFlag = false
                log("HID_PROXY", "Phone returned null HID Device proxy")
                emitPairingState(step = BtPairingStep.FAILED, message = "This phone does not support Bluetooth keyboard mode")
                emit(HidSupportStatus.UNSUPPORTED, "This phone does not support Bluetooth keyboard mode")
                return
            }
            hidSupportedFlag = true
            hidDevice = hid
            log("HID_PROXY", "BluetoothHidDevice profile proxy acquired")
            if (!hasConnectPermission()) {
                emit(HidSupportStatus.PERMISSION_REQUIRED, "Allow Bluetooth permission to connect to your computer.")
                return
            }
            registerHidApp(hid)
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            cancelConnectTimeout()
            hidDevice = null
            appRegistered = false
            proxyRequested = false
            currentConnected = null
            connectingAddress = null
            onNumLockChanged(null)
            emit(HidSupportStatus.UNSUPPORTED, "Bluetooth keyboard & mouse service disconnected.")
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        @SuppressLint("MissingPermission")
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            appRegistered = registered
            log("REGISTER", "onAppStatusChanged registered=$registered (compat=$usingCompatDescriptor)")
            emitPairingState()
            if (registered) {
                intentionalReregister = false
                val hid = hidDevice
                if (pluggedDevice != null && hid != null && hasConnectPermission()) {
                    val st = runCatching { hid.getConnectionState(pluggedDevice) }
                        .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                    if (st == BluetoothProfile.STATE_CONNECTED) {
                        cancelConnectTimeout()
                        pendingReconnectAddress = null
                        currentConnected = pluggedDevice
                        connectingAddress = null
                        emit(HidSupportStatus.SUPPORTED, "Connected")
                        return
                    }
                }
                val retryAddr = pendingReconnectAddress
                if (!retryAddr.isNullOrBlank() && hid != null && hasConnectPermission()) {
                    pendingReconnectAddress = null
                    reregisterTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    reregisterTimeoutRunnable = null
                    retryActionRunnable?.let { mainHandler.removeCallbacks(it) }
                    val delayedConnect = Runnable {
                        retryActionRunnable = null
                        if (connectingAddress == retryAddr && currentConnected == null && appRegistered) {
                            val target = runCatching {
                                bluetoothAdapter?.bondedDevices?.firstOrNull { it.address == retryAddr }
                            }.getOrNull()
                            if (target != null) {
                                runCatching { bluetoothAdapter?.cancelDiscovery() }
                                val stateNow = runCatching { hid.getConnectionState(target) }
                                    .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                                if (stateNow == BluetoothProfile.STATE_CONNECTED) {
                                    cancelConnectTimeout()
                                    currentConnected = target
                                    connectingAddress = null
                                    emit(HidSupportStatus.SUPPORTED, "Connected")
                                    return@Runnable
                                }
                                connectingAddress = target.address
                                scheduleConnectTimeout(target)
                                val modeLabel = when {
                                    useKeyboardSubclass -> "legacy keyboard"
                                    usingCompatDescriptor -> "Windows compat"
                                    else -> "standard"
                                }
                                log("CONNECT", "Retry ($modeLabel) calling hid.connect(${target.address})")
                                emit(HidSupportStatus.SUPPORTED, "Retrying ($modeLabel mode)...")
                                val ok = runCatching { hid.connect(target) }.getOrDefault(false)
                                log("CONNECT", "Retry ($modeLabel) hid.connect -> $ok")
                                if (!ok) {
                                    if (!useKeyboardSubclass && lastAttemptedKeyboardOnlyForAddress != target.address) {
                                        lastAttemptedKeyboardOnlyForAddress = target.address
                                        autoRetriedAddress = target.address
                                        triggerCompatDescriptorReconnect(hid, target, compatMode = true, keyboardSubclass = true)
                                        return@Runnable
                                    }
                                    cancelConnectTimeout()
                                    connectingAddress = null
                                    lastAttemptedCompatForAddress = null
                                    lastAttemptedKeyboardOnlyForAddress = null
                                    val pcName = target.name?.takeIf { it.isNotBlank() } ?: "PC"
                                    emit(
                                        HidSupportStatus.SUPPORTED,
                                        "$pcName rejected Bluetooth input. Tap Fix & re-pair to remove the old bond, or switch to Wi-Fi Ultra.",
                                        suggestRepairHelp = true
                                    )
                                }
                            } else {
                                cancelConnectTimeout()
                                connectingAddress = null
                                lastAttemptedCompatForAddress = null
                                lastAttemptedKeyboardOnlyForAddress = null
                                log("CONNECT", "Retry target $retryAddr no longer bonded")
                                emit(
                                    HidSupportStatus.SUPPORTED,
                                    "PC is no longer paired. Tap Pair new PC.",
                                    suggestRepairHelp = true
                                )
                            }
                        }
                    }
                    retryActionRunnable = delayedConnect
                    mainHandler.postDelayed(delayedConnect, postRegisterConnectDelayMs())
                    return
                }
                syncAlreadyConnectedFromProxy(hid)
                emit(
                    HidSupportStatus.SUPPORTED,
                    if (currentConnected != null) "Connected" else "Ready to connect"
                )
            } else {
                if (intentionalReregister) {
                    // Expected transient unregister during compatibility descriptor switch
                    return
                }
                cancelConnectTimeout()
                pendingReconnectAddress = null
                currentConnected = null
                connectingAddress = null
                onNumLockChanged(null)
                emit(
                    HidSupportStatus.REGISTER_FAILED,
                    "This phone did not allow registering as a Bluetooth keyboard and mouse."
                )
            }
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            handleHidConnectionTransition(device, state)
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val hid = hidDevice ?: return
            if (!hasConnectPermission()) return
            val report = when (id.toInt()) {
                HidReportDescriptor.REPORT_ID_MOUSE -> HidReportDescriptor.emptyMouseReport()
                HidReportDescriptor.REPORT_ID_CONSUMER -> HidReportDescriptor.emptyConsumerReport()
                else -> HidReportDescriptor.emptyKeyboardReport()
            }
            val safe = if (bufferSize in 1 until report.size) report.copyOf(bufferSize) else report
            runCatching { hid.replyReport(device, type, id, safe) }
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            activeProtocol = protocol
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray?) {
            if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && data != null && data.isNotEmpty()) {
                val ledMask = data[0].toInt() and 0xFF
                val numLockOn = (ledMask and HidReportDescriptor.LED_NUM_LOCK) != 0
                onNumLockChanged(numLockOn)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            handleHidConnectionTransition(device, BluetoothProfile.STATE_DISCONNECTED)
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleHidConnectionTransition(device: BluetoothDevice, state: Int) {
        log("HID_STATE", "${BluetoothPairingFormatter.formatHidConnectionState(state)} (${device.address})")
        when (state) {
            BluetoothProfile.STATE_CONNECTED -> {
                cancelConnectTimeout()
                intentionalReregister = false
                activeProtocol = BluetoothHidDevice.PROTOCOL_REPORT_MODE
                lastAttemptedCompatForAddress = null
                lastAttemptedKeyboardOnlyForAddress = null
                currentConnected = device
                connectingAddress = null
                inAppPairingActive = false
                bondFailureCount = 0
                emitPairingState(step = BtPairingStep.TESTING_KEY, message = "Sending test key to confirm...")
                emit(HidSupportStatus.SUPPORTED, "Connected")
                // Delay 150ms so older MediaTek/MIUI chips finish opening L2CAP Interrupt channel (PSM 0x13)
                testKeyRunnable?.let { mainHandler.removeCallbacks(it) }
                val tk = Runnable {
                    testKeyRunnable = null
                    if (currentConnected?.address == device.address && hasConnectPermission()) {
                        val testOk = sendHarmlessTestKey(device)
                        testKeyConfirmed = testOk
                        log("TEST_KEY", if (testOk) "Test key sent (HID verified)" else "Test key send returned false")
                        emitPairingState(
                            step = BtPairingStep.CONNECTED,
                            message = if (testOk) "Connected & test key verified" else "Connected"
                        )
                    }
                }
                testKeyRunnable = tk
                mainHandler.postDelayed(tk, 150L)
            }
            BluetoothProfile.STATE_CONNECTING -> {
                if (currentConnected?.address != device.address) {
                    connectingAddress = device.address
                    scheduleConnectTimeout(device)
                    emit(HidSupportStatus.SUPPORTED, "Connecting...")
                }
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                if (intentionalReregister) {
                    // Ignore expected teardown DISCONNECTED events triggered by our own disconnect/unregisterApp()
                    // during compat or legacy-keyboard fallback so the retry completes on MIUI/MediaTek/older Android.
                    log("HID_STATE", "Ignoring expected DISCONNECTED during HID mode switch (${device.address})")
                    return
                }
                val wasConnectingThis = connectingAddress == device.address
                val wasConnectedThis = currentConnected?.address == device.address
                if (wasConnectingThis || wasConnectedThis) {
                    cancelConnectTimeout()
                }
                if (wasConnectedThis) {
                    releaseAllInputs(device)
                    currentConnected = null
                    onNumLockChanged(null)
                }
                if (wasConnectingThis) {
                    val hid = hidDevice
                    // Stage 2: Windows-safe Keyboard+Mouse-only descriptor
                    if (hid != null && hasConnectPermission() && !usingCompatDescriptor && lastAttemptedCompatForAddress != device.address) {
                        lastAttemptedCompatForAddress = device.address
                        autoRetriedAddress = device.address
                        triggerCompatDescriptorReconnect(hid, device, compatMode = true, keyboardSubclass = false)
                        return
                    }
                    // Stage 3: Legacy SUBCLASS1_KEYBOARD fallback for older MIUI/MediaTek/Android 9-12 phones
                    if (hid != null && hasConnectPermission() && !useKeyboardSubclass && lastAttemptedKeyboardOnlyForAddress != device.address) {
                        lastAttemptedKeyboardOnlyForAddress = device.address
                        autoRetriedAddress = device.address
                        triggerCompatDescriptorReconnect(hid, device, compatMode = true, keyboardSubclass = true)
                        return
                    }
                    bondFailureCount++
                    connectingAddress = null
                    autoRetriedAddress = null
                    pendingReconnectAddress = null
                    lastAttemptedCompatForAddress = null
                    lastAttemptedKeyboardOnlyForAddress = null
                    val suggestWifi = BluetoothPairingFormatter.shouldSuggestWifiUltra(bondFailureCount, hidSupportedFlag)
                    val msg = if (suggestWifi) {
                        "PC refused Bluetooth input ($bondFailureCount times). Switch to Wi-Fi Ultra."
                    } else {
                        "PC refused Bluetooth input. Add this phone FROM Windows Bluetooth settings while visible, or use Wi-Fi Ultra."
                    }
                    log("ERROR", msg)
                    emitPairingState(step = BtPairingStep.FAILED, message = msg)
                    emit(
                        HidSupportStatus.SUPPORTED,
                        msg,
                        suggestRepairHelp = true
                    )
                    return
                }
                emit(HidSupportStatus.SUPPORTED, "Disconnected")
            }
            BluetoothProfile.STATE_DISCONNECTING -> {
                if (currentConnected?.address == device.address) {
                    releaseAllInputs(device)
                }
                emit(HidSupportStatus.SUPPORTED, "Disconnecting...")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun scheduleConnectTimeout(device: BluetoothDevice) {
        cancelConnectTimeout()
        val addr = device.address

        // Poll connection state every 750ms: some OEM ROMs (Vivo/Samsung/Xiaomi) reach CONNECTED
        // silently without reliably delivering the broadcast immediately.
        val poller = object : Runnable {
            override fun run() {
                if (connectingAddress != addr || currentConnected?.address == addr) return
                val hid = hidDevice
                if (hid != null && hasConnectPermission()) {
                    val actual = runCatching { hid.getConnectionState(device) }
                        .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                    if (actual == BluetoothProfile.STATE_CONNECTED) {
                        cancelConnectTimeout()
                        currentConnected = device
                        connectingAddress = null
                        autoRetriedAddress = null
                        emit(HidSupportStatus.SUPPORTED, "Connected")
                        return
                    }
                }
                mainHandler.postDelayed(this, CONNECT_POLL_INTERVAL_MS)
            }
        }
        pollRunnable = poller
        mainHandler.postDelayed(poller, CONNECT_POLL_INTERVAL_MS)

        val r = Runnable {
            if (connectingAddress == addr && currentConnected?.address != addr) {
                val hid = hidDevice
                if (hid != null && hasConnectPermission()) {
                    val actual = runCatching { hid.getConnectionState(device) }
                        .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                    if (actual == BluetoothProfile.STATE_CONNECTED) {
                        cancelConnectTimeout()
                        currentConnected = device
                        connectingAddress = null
                        autoRetriedAddress = null
                        emit(HidSupportStatus.SUPPORTED, "Connected")
                        return@Runnable
                    }
                    // Try one fast reconnect automatically before giving up
                    if (autoRetriedAddress != addr && appRegistered) {
                        autoRetriedAddress = addr
                        runCatching { bluetoothAdapter?.cancelDiscovery() }
                        runCatching { hid.disconnect(device) }
                        val retryAction = Runnable {
                            if (connectingAddress == addr && currentConnected?.address != addr) {
                                runCatching { bluetoothAdapter?.cancelDiscovery() }
                                runCatching { hid.connect(device) }
                            }
                        }
                        retryActionRunnable = retryAction
                        mainHandler.postDelayed(retryAction, 350L)

                        val retryTimeout = Runnable {
                            if (connectingAddress == addr && currentConnected?.address != addr) {
                                val retryHid = hidDevice
                                if (retryHid != null && hasConnectPermission()) {
                                    val retryState = runCatching { retryHid.getConnectionState(device) }
                                        .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                                    if (retryState == BluetoothProfile.STATE_CONNECTED) {
                                        cancelConnectTimeout()
                                        currentConnected = device
                                        connectingAddress = null
                                        autoRetriedAddress = null
                                        emit(HidSupportStatus.SUPPORTED, "Connected")
                                        return@Runnable
                                    }
                                    runCatching { retryHid.disconnect(device) }
                                }
                                cancelConnectTimeout()
                                connectingAddress = null
                                autoRetriedAddress = null
                                val pcName = if (hasConnectPermission()) device.name?.takeIf { it.isNotBlank() } ?: "PC" else "PC"
                                emit(
                                    HidSupportStatus.SUPPORTED,
                                    "$pcName didn't accept Bluetooth input. Try Wi-Fi Ultra.",
                                    suggestRepairHelp = true
                                )
                            }
                        }
                        retryTimeoutRunnable = retryTimeout
                        mainHandler.postDelayed(retryTimeout, retryTimeoutMs())
                        emit(HidSupportStatus.SUPPORTED, "Retrying...")
                        return@Runnable
                    }
                    runCatching { hid.disconnect(device) }
                }
                cancelConnectTimeout()
                connectingAddress = null
                autoRetriedAddress = null
                val pcName = if (hasConnectPermission()) device.name?.takeIf { it.isNotBlank() } ?: "PC" else "PC"
                emit(
                    HidSupportStatus.SUPPORTED,
                    "$pcName didn't accept Bluetooth input. Try Wi-Fi Ultra.",
                    suggestRepairHelp = true
                )
            }
        }
        timeoutRunnable = r
        mainHandler.postDelayed(r, connectTimeoutMs())
    }

    private fun cancelConnectTimeout() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        retryTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        retryTimeoutRunnable = null
        retryActionRunnable?.let { mainHandler.removeCallbacks(it) }
        retryActionRunnable = null
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        pollRunnable = null
        reregisterFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        reregisterFallbackRunnable = null
        reregisterTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        reregisterTimeoutRunnable = null
        testKeyRunnable?.let { mainHandler.removeCallbacks(it) }
        testKeyRunnable = null
    }

    @SuppressLint("MissingPermission")
    private fun triggerCompatDescriptorReconnect(
        hid: BluetoothHidDevice,
        device: BluetoothDevice,
        compatMode: Boolean = true,
        keyboardSubclass: Boolean = false
    ) {
        cancelConnectTimeout()
        usingCompatDescriptor = compatMode
        useKeyboardSubclass = keyboardSubclass
        intentionalReregister = true
        pendingReconnectAddress = device.address
        connectingAddress = device.address
        val modeLabel = when {
            keyboardSubclass -> "legacy keyboard"
            compatMode -> "Windows compat"
            else -> "standard"
        }
        log("CONNECT", "Re-registering HID app ($modeLabel mode) for ${device.address}")
        emit(HidSupportStatus.SUPPORTED, "Retrying ($modeLabel mode)...")
        runCatching { bluetoothAdapter?.cancelDiscovery() }
        runCatching { hid.disconnect(device) }
        runCatching { hid.unregisterApp() }
        val r = Runnable {
            if (pendingReconnectAddress == device.address && currentConnected == null) {
                registerHidApp(hid, compatMode = compatMode, keyboardSubclass = keyboardSubclass)
            }
        }
        reregisterFallbackRunnable = r
        mainHandler.postDelayed(r, unregisterTeardownDelayMs())

        // Safety watchdog so re-registration can never leave the UI stuck on Retrying.
        val watchdog = Runnable {
            if (pendingReconnectAddress == device.address && currentConnected == null) {
                pendingReconnectAddress = null
                connectingAddress = null
                intentionalReregister = false
                usingCompatDescriptor = false
                useKeyboardSubclass = false
                lastAttemptedCompatForAddress = null
                lastAttemptedKeyboardOnlyForAddress = null
                log("ERROR", "HID re-register timed out for ${device.address}")
                emit(
                    HidSupportStatus.SUPPORTED,
                    "Bluetooth reset timed out. Toggle Bluetooth off/on or use Wi-Fi Ultra.",
                    suggestRepairHelp = true
                )
            }
        }
        reregisterTimeoutRunnable = watchdog
        mainHandler.postDelayed(watchdog, reregisterWatchdogMs())
    }

    private fun ensureReceiverRegistered() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothHidDevice.ACTION_CONNECTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(context, btReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
    }

    @SuppressLint("MissingPermission")
    fun startNearbyScan(): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!hasScanPermission() || !hasConnectPermission() || !adapter.isEnabled) {
            log("DISCOVERY", "Cannot scan: missing scan/connect permission or BT off")
            return false
        }
        ensureReceiverRegistered()
        discoveredDevicesMap.clear()
        runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
        val started = runCatching { adapter.startDiscovery() }.getOrDefault(false)
        scanningNearby = started
        onNearbyChanged(started, emptyList())
        log("DISCOVERY", if (started) "Started nearby PC scan" else "Failed to start discovery")
        return started
    }

    @SuppressLint("MissingPermission")
    fun stopNearbyScan() {
        scanningNearby = false
        runCatching {
            if (hasScanPermission() && bluetoothAdapter?.isDiscovering == true) {
                bluetoothAdapter.cancelDiscovery()
            }
        }
        onNearbyChanged(false, discoveredDevicesMap.values.toList())
    }

    @SuppressLint("MissingPermission")
    fun pairAndConnect(address: String): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!hasConnectPermission()) return false
        stopNearbyScan()
        inAppPairingActive = true
        externalSettingsWarning = false
        val alreadyBonded = adapter.bondedDevices?.firstOrNull { it.address == address }
        if (alreadyBonded != null) {
            log("PAIRING", "Already bonded to ${alreadyBonded.name ?: address}, connecting HID...")
            return connect(address)
        }
        val dev = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return false
        pendingBondConnectAddress = address
        emitPairingState(step = BtPairingStep.PAIRING_REQUEST, message = "Starting pairing with ${dev.name ?: address}...")
        val ok = runCatching { dev.createBond() }.getOrDefault(false)
        log("PAIRING", "createBond(${dev.name ?: address}) -> $ok")
        if (!ok) {
            pendingBondConnectAddress = null
            bondFailureCount++
            emitPairingState(step = BtPairingStep.FAILED, message = "Could not start pairing from phone.")
        }
        return ok
    }

    /**
     * Attempts safe bond removal via hidden BluetoothDevice.removeBond() API.
     * Returns false when OEM/Android blocks it so caller falls back to opening Bluetooth settings.
     */
    @SuppressLint("MissingPermission")
    fun removeBond(address: String): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!hasConnectPermission()) return false
        val dev = adapter.bondedDevices?.firstOrNull { it.address == address } ?: return false
        return runCatching {
            val method = dev.javaClass.getMethod("removeBond")
            val result = method.invoke(dev) as? Boolean ?: false
            log("REPAIR", "removeBond(${dev.name ?: address}) -> $result")
            result
        }.onFailure { err ->
            log("REPAIR", "removeBond blocked (${err.javaClass.simpleName}); fallback to BT settings")
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun sendHarmlessTestKey(device: BluetoothDevice): Boolean {
        val hid = hidDevice ?: return false
        if (!hasConnectPermission()) return false
        val id = if (activeProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE) 0 else HidReportDescriptor.REPORT_ID_KEYBOARD
        return runCatching {
            // Brief Left-Shift press + release verifies L2CAP interrupt channel without typing any character
            val down = hid.sendReport(device, id, HidReportDescriptor.buildKeyboardReport(HidReportDescriptor.MOD_LEFT_SHIFT, emptyList()))
            val up = hid.sendReport(device, id, HidReportDescriptor.emptyKeyboardReport())
            down || up
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun start() {
        ensureReceiverRegistered()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            hidSupportedFlag = false
            emit(HidSupportStatus.UNSUPPORTED, "Bluetooth keyboard mode requires Android 9 or newer. Use Wi-Fi Ultra on this phone.")
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null) {
            emit(HidSupportStatus.UNSUPPORTED, "This device does not have Bluetooth.")
            return
        }
        if (!hasConnectPermission()) {
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Allow Bluetooth permission to see paired computers and connect.")
            return
        }
        if (!adapter.isEnabled) {
            emit(HidSupportStatus.BLUETOOTH_DISABLED, "Turn on Bluetooth on your phone to connect.")
            return
        }

        val existing = hidDevice
        if (existing != null) {
            if (!appRegistered) {
                registerHidApp(existing)
            } else {
                syncAlreadyConnectedFromProxy(existing)
                emit(HidSupportStatus.SUPPORTED, if (currentConnected != null) "Connected" else "Ready to connect")
            }
            return
        }

        if (proxyRequested) return
        proxyRequested = true
        val ok = runCatching {
            adapter.getProfileProxy(context, profileListener, BluetoothProfile.HID_DEVICE)
        }.getOrDefault(false)
        if (!ok) {
            proxyRequested = false
            hidSupportedFlag = false
            log("HID_PROXY", "getProfileProxy(HID_DEVICE) returned false")
            emitPairingState(step = BtPairingStep.FAILED, message = "This phone does not support Bluetooth keyboard mode")
            emit(
                HidSupportStatus.UNSUPPORTED,
                "This phone does not support Bluetooth keyboard mode"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun syncAlreadyConnectedFromProxy(hid: BluetoothHidDevice?) {
        if (hid == null || !hasConnectPermission()) return
        val connected = runCatching {
            hid.getDevicesMatchingConnectionStates(intArrayOf(BluetoothProfile.STATE_CONNECTED))
        }.getOrDefault(emptyList())
        if (connected.isNotEmpty()) {
            currentConnected = connected.first()
            connectingAddress = null
            cancelConnectTimeout()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerHidApp(
        hid: BluetoothHidDevice,
        compatMode: Boolean = usingCompatDescriptor,
        keyboardSubclass: Boolean = useKeyboardSubclass
    ) {
        try {
            val sdpName = buildUniqueSdpName(localPhoneName())
            val descriptor = if (compatMode) {
                HidReportDescriptor.COMPAT_COMBO_DESCRIPTOR
            } else {
                HidReportDescriptor.DESCRIPTOR
            }
            val subclass = if (keyboardSubclass) {
                BluetoothHidDevice.SUBCLASS1_KEYBOARD
            } else {
                BluetoothHidDevice.SUBCLASS1_COMBO
            }
            val sdp = BluetoothHidDeviceAppSdpSettings(
                sdpName,
                "Wireless keyboard & mouse",
                "A2Z DroidHub",
                subclass,
                descriptor
            )
            // Pass null QoS settings so phone Bluetooth HAL & Windows negotiate default L2CAP MTU reliably.
            val registered = hid.registerApp(sdp, null, null, mainExecutor, hidCallback)
            if (!registered) {
                // Async BT stack teardown: unregister prior HID app (e.g. Gamepad/TV Remote) and retry
                intentionalReregister = true
                runCatching { hid.unregisterApp() }
                mainHandler.postDelayed({
                    if (hidDevice === hid && !appRegistered && hasConnectPermission()) {
                        val retryOk = runCatching {
                            hid.registerApp(sdp, null, null, mainExecutor, hidCallback)
                        }.getOrDefault(false)
                        if (!retryOk) {
                            intentionalReregister = false
                            pendingReconnectAddress = null
                            emit(
                                HidSupportStatus.REGISTER_FAILED,
                                "This phone could not start Bluetooth keyboard and mouse mode."
                            )
                        }
                    }
                }, unregisterTeardownDelayMs())
            }
        } catch (_: SecurityException) {
            intentionalReregister = false
            pendingReconnectAddress = null
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Allow Bluetooth permission to start controlling.")
        } catch (_: Throwable) {
            intentionalReregister = false
            pendingReconnectAddress = null
            emit(
                HidSupportStatus.UNSUPPORTED,
                "This phone does not support Bluetooth keyboard and mouse mode (HID Device)."
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedComputers() {
        syncAlreadyConnectedFromProxy(hidDevice)
        emit(lastStatus, lastDetail)
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String): Boolean {
        val hid = hidDevice ?: run {
            log("CONNECT", "hidDevice proxy is null for $address")
            emit(HidSupportStatus.SUPPORTED, "Bluetooth keyboard service not ready. Tap refresh or toggle Bluetooth.")
            return false
        }
        val adapter = bluetoothAdapter ?: run {
            log("CONNECT", "bluetoothAdapter is null for $address")
            return false
        }
        if (!hasConnectPermission()) {
            log("CONNECT", "Missing BLUETOOTH_CONNECT permission")
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Allow Bluetooth permission to connect.")
            return false
        }
        if (!appRegistered) {
            log("CONNECT", "HID app not registered yet; attempting register for $address")
            pendingReconnectAddress = address
            connectingAddress = address
            emit(HidSupportStatus.SUPPORTED, "Starting keyboard service...")
            registerHidApp(hid, compatMode = usingCompatDescriptor)
            return true
        }
        return try {
            val device = adapter.bondedDevices?.firstOrNull { it.address == address } ?: run {
                log("CONNECT", "Device $address not found in bondedDevices")
                emit(HidSupportStatus.SUPPORTED, "PC is not paired on this phone. Tap Pair new PC.")
                return false
            }

            // Tapping an already-connecting device cancels the stuck handshake cleanly
            if (connectingAddress == address) {
                cancelConnectTimeout()
                connectingAddress = null
                pendingReconnectAddress = null
                autoRetriedAddress = null
                runCatching { hid.disconnect(device) }
                log("CONNECT", "User stopped connecting to ${device.address}")
                emit(HidSupportStatus.SUPPORTED, "Stopped connecting.")
                return true
            }

            val proxyState = runCatching { hid.getConnectionState(device) }
                .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
            val isDiscovering = runCatching { adapter.isDiscovering }.getOrDefault(false)
            val pcName = device.name?.takeIf { it.isNotBlank() } ?: "PC"
            log("CONNECT", "connect($pcName, $address) proxyState=$proxyState compat=$usingCompatDescriptor discovering=$isDiscovering")

            // If Android already holds an active HID link to this PC, open controls immediately
            if (proxyState == BluetoothProfile.STATE_CONNECTED) {
                cancelConnectTimeout()
                currentConnected = device
                connectingAddress = null
                pendingReconnectAddress = null
                emit(HidSupportStatus.SUPPORTED, "Connected")
                return true
            }

            // If Android is already in the middle of connecting, attach our timeout/poller instead of failing.
            if (proxyState == BluetoothProfile.STATE_CONNECTING) {
                connectingAddress = address
                scheduleConnectTimeout(device)
                emit(HidSupportStatus.SUPPORTED, "Connecting...")
                return true
            }

            // If link is still tearing down from a recent Disconnect, wait briefly then reconnect.
            if (proxyState == BluetoothProfile.STATE_DISCONNECTING) {
                connectingAddress = address
                emit(HidSupportStatus.SUPPORTED, "Resetting link...")
                val delayedRetry = Runnable {
                    if (connectingAddress == address && currentConnected == null) {
                        connectingAddress = null
                        connect(address)
                    }
                }
                retryActionRunnable = delayedRetry
                mainHandler.postDelayed(delayedRetry, 650L)
                return true
            }

            // Disconnect any other active HID target first
            currentConnected?.let { prev ->
                if (prev.address != address) {
                    releaseAllInputs(prev)
                    runCatching { hid.disconnect(prev) }
                    currentConnected = null
                }
            }

            // Always stop active BT inquiry scan before opening L2CAP HID channels (fixes Vivo/MediaTek drops).
            runCatching {
                if (isDiscovering) adapter.cancelDiscovery()
            }
            autoRetriedAddress = null
            connectingAddress = address
            scheduleConnectTimeout(device)
            emit(HidSupportStatus.SUPPORTED, "Connecting...")
            val started = hid.connect(device)
            log("CONNECT", "hid.connect($address) -> $started")
            if (!started) {
                // Retry once cleanly with the same registered descriptor before touching SDP/compat mode,
                // so healthy paired PCs keep full keyboard, mouse, and media controls.
                val sameDescRetry = Runnable {
                    retryActionRunnable = null
                    if (connectingAddress != address || currentConnected != null) return@Runnable
                    runCatching {
                        if (adapter.isDiscovering) adapter.cancelDiscovery()
                    }
                    val stateNow = runCatching { hid.getConnectionState(device) }
                        .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                    if (stateNow == BluetoothProfile.STATE_CONNECTED) {
                        cancelConnectTimeout()
                        currentConnected = device
                        connectingAddress = null
                        lastAttemptedCompatForAddress = null
                        emit(HidSupportStatus.SUPPORTED, "Connected")
                        return@Runnable
                    }
                    if (stateNow == BluetoothProfile.STATE_CONNECTING) {
                        return@Runnable
                    }
                    val retryOk = runCatching { hid.connect(device) }.getOrDefault(false)
                    log("CONNECT", "Same-descriptor retry hid.connect($address) -> $retryOk")
                    if (!retryOk) {
                        if (!usingCompatDescriptor && lastAttemptedCompatForAddress != address) {
                            lastAttemptedCompatForAddress = address
                            autoRetriedAddress = address
                            triggerCompatDescriptorReconnect(hid, device, compatMode = true)
                        } else {
                            lastAttemptedCompatForAddress = null
                            cancelConnectTimeout()
                            connectingAddress = null
                            emit(
                                HidSupportStatus.SUPPORTED,
                                "$pcName rejected Bluetooth input. Tap Fix & re-pair to remove the old bond, or switch to Wi-Fi Ultra.",
                                suggestRepairHelp = true
                            )
                        }
                    } else {
                        lastAttemptedCompatForAddress = null
                    }
                }
                retryActionRunnable = sameDescRetry
                mainHandler.postDelayed(sameDescRetry, 350L)
                return true
            }
            lastAttemptedCompatForAddress = null
            started
        } catch (_: SecurityException) {
            cancelConnectTimeout()
            connectingAddress = null
            log("ERROR", "SecurityException in connect($address)")
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Bluetooth permission is required to connect.")
            false
        } catch (err: Throwable) {
            cancelConnectTimeout()
            connectingAddress = null
            log("ERROR", "connect($address) threw ${err.javaClass.simpleName}: ${err.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        cancelConnectTimeout()
        val hid = hidDevice ?: return
        val device = currentConnected
        if (device != null) {
            releaseAllInputs(device)
            if (hasConnectPermission()) {
                runCatching { hid.disconnect(device) }
            }
        }
        currentConnected = null
        connectingAddress = null
        pendingReconnectAddress = null
        autoRetriedAddress = null
        intentionalReregister = false
        lastAttemptedCompatForAddress = null
        lastAttemptedKeyboardOnlyForAddress = null
        onNumLockChanged(null)
        emit(HidSupportStatus.SUPPORTED, "Disconnected")
    }

    @SuppressLint("MissingPermission")
    fun sendKeyboardReport(modifiers: Int, keyUsages: Collection<Int>): Boolean {
        val hid = hidDevice ?: return false
        val device = currentConnected ?: return false
        if (!hasConnectPermission()) return false
        val id = if (activeProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE) 0 else HidReportDescriptor.REPORT_ID_KEYBOARD
        return runCatching {
            hid.sendReport(
                device,
                id,
                HidReportDescriptor.buildKeyboardReport(modifiers, keyUsages)
            )
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun sendMouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): Boolean {
        val hid = hidDevice ?: return false
        val device = currentConnected ?: return false
        if (!hasConnectPermission()) return false
        val id = if (activeProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE) 0 else HidReportDescriptor.REPORT_ID_MOUSE
        return runCatching {
            hid.sendReport(
                device,
                id,
                HidReportDescriptor.buildMouseReport(buttons, dx, dy, wheel)
            )
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun sendConsumerReport(usageCode: Int): Boolean {
        if (usingCompatDescriptor) return false
        val hid = hidDevice ?: return false
        val device = currentConnected ?: return false
        if (!hasConnectPermission()) return false
        return runCatching {
            hid.sendReport(
                device,
                HidReportDescriptor.REPORT_ID_CONSUMER,
                HidReportDescriptor.buildConsumerReport(usageCode)
            )
        }.getOrDefault(false)
    }

    /** Sends all-zero release reports for keyboard, mouse, and media controls. */
    @SuppressLint("MissingPermission")
    fun releaseAllInputs(targetDevice: BluetoothDevice? = currentConnected) {
        val hid = hidDevice ?: return
        val device = targetDevice ?: return
        if (!hasConnectPermission()) return
        val kbId = if (activeProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE) 0 else HidReportDescriptor.REPORT_ID_KEYBOARD
        val mouseId = if (activeProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE) 0 else HidReportDescriptor.REPORT_ID_MOUSE
        runCatching {
            hid.sendReport(device, kbId, HidReportDescriptor.emptyKeyboardReport())
        }
        runCatching {
            hid.sendReport(device, mouseId, HidReportDescriptor.emptyMouseReport())
        }
        if (!usingCompatDescriptor) {
            runCatching {
                hid.sendReport(device, HidReportDescriptor.REPORT_ID_CONSUMER, HidReportDescriptor.emptyConsumerReport())
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun shutdown() {
        cancelConnectTimeout()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(btReceiver) }
            receiverRegistered = false
        }
        releaseAllInputs()
        val hid = hidDevice
        if (hid != null && hasConnectPermission()) {
            currentConnected?.let { dev -> runCatching { hid.disconnect(dev) } }
            if (appRegistered) {
                runCatching { hid.unregisterApp() }
            }
            runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) }
        }
        hidDevice = null
        appRegistered = false
        proxyRequested = false
        currentConnected = null
        connectingAddress = null
        pendingReconnectAddress = null
        autoRetriedAddress = null
        lastAttemptedCompatForAddress = null
    }

    @SuppressLint("MissingPermission")
    private fun emit(status: HidSupportStatus, detail: String, suggestRepairHelp: Boolean = false) {
        lastStatus = status
        lastDetail = detail
        val allPaired = if (hasConnectPermission()) {
            runCatching {
                bluetoothAdapter?.bondedDevices
                    ?.map { dev ->
                        val addr = dev.address
                        val label = dev.name?.takeIf { it.isNotBlank() } ?: "Bluetooth device"
                        val major = runCatching { dev.bluetoothClass?.majorDeviceClass }
                            .getOrDefault(BluetoothClass.Device.Major.UNCATEGORIZED)
                        val isLikelyComputer = isLikelyPcDevice(label, major)
                        PairedPcInfo(
                            name = label,
                            address = addr,
                            isConnected = currentConnected?.address == addr,
                            isConnecting = connectingAddress == addr,
                            isComputerClass = isLikelyComputer
                        )
                    }
                    ?.sortedWith(
                        compareByDescending<PairedPcInfo> { it.isConnected }
                            .thenByDescending { it.isConnecting }
                            .thenBy { it.name.lowercase() }
                    )
                    ?: emptyList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val computers = allPaired.filter { it.isComputerClass || it.isConnected || it.isConnecting }
        val others = allPaired.filterNot { it.isComputerClass || it.isConnected || it.isConnecting }
        val connectedInfo = currentConnected?.let { dev ->
            allPaired.firstOrNull { it.address == dev.address } ?: PairedPcInfo(
                name = if (hasConnectPermission()) dev.name?.takeIf { it.isNotBlank() } ?: "Computer" else "Computer",
                address = dev.address,
                isConnected = true
            )
        }
        onStateChanged(status, detail, computers, others, connectedInfo, suggestRepairHelp)
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 5_500L
        private const val LEGACY_CONNECT_TIMEOUT_MS = 8_000L
        private const val RETRY_TIMEOUT_MS = 4_500L
        private const val LEGACY_RETRY_TIMEOUT_MS = 6_500L
        private const val CONNECT_POLL_INTERVAL_MS = 750L

        /** Detects older Android / MIUI / MediaTek stacks that need longer SDP & L2CAP teardown settle windows. */
        fun isLegacyBtStack(): Boolean {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S) return true
            val m = Build.MANUFACTURER.orEmpty().lowercase()
            val b = Build.BRAND.orEmpty().lowercase()
            val hw = Build.HARDWARE.orEmpty().lowercase()
            return m.contains("xiaomi") || b.contains("redmi") || b.contains("poco") ||
                hw.contains("mt") || hw.contains("mediatek")
        }

        private fun connectTimeoutMs(): Long = if (isLegacyBtStack()) LEGACY_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
        private fun retryTimeoutMs(): Long = if (isLegacyBtStack()) LEGACY_RETRY_TIMEOUT_MS else RETRY_TIMEOUT_MS
        private fun unregisterTeardownDelayMs(): Long = if (isLegacyBtStack()) 850L else 480L
        private fun postRegisterConnectDelayMs(): Long = if (isLegacyBtStack()) 650L else 420L
        private fun reregisterWatchdogMs(): Long = if (isLegacyBtStack()) 6_500L else 4_800L

        /**
         * Builds a unique, pure-ASCII short SDP HID name per phone (<= 32 chars) so older
         * SDP parsers and 5-phone multi-device setups never choke or collide.
         */
        fun buildUniqueSdpName(deviceLabel: String?): String {
            val clean = deviceLabel
                ?.replace(Regex("""[^A-Za-z0-9 _-]"""), " ")
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: return "DroidHub Input"
            val candidate = "DroidHub - $clean"
            return if (candidate.length <= 32) candidate else candidate.take(32).trimEnd()
        }

        fun isLikelyPcDevice(name: String?, majorClass: Int?): Boolean {
            val lower = name.orEmpty().trim().lowercase()
            val isAccessoryOrTv = lower.contains("airpod") ||
                lower.contains("tws") ||
                lower.contains("buds") ||
                lower.contains("earbud") ||
                lower.contains("headphone") ||
                lower.contains("headset") ||
                lower.contains("earphone") ||
                lower.contains("watch") ||
                lower.contains("band") ||
                lower.contains("speaker") ||
                lower.contains("soundbar") ||
                lower.contains("media center") ||
                lower.contains("tv") ||
                lower.contains("roku") ||
                lower.contains("fire") ||
                lower.contains("shield") ||
                lower.contains("chromecast")
            if (isAccessoryOrTv) return false
            if (lower.startsWith("desktop-") || lower.startsWith("laptop-") || lower.startsWith("win-") ||
                lower.contains("macbook") || lower.contains("thinkpad") || lower.contains("windows") ||
                lower.contains("ubuntu") || lower.contains("linux")
            ) {
                return true
            }
            if (majorClass == BluetoothClass.Device.Major.COMPUTER) return true
            if (lower.isBlank() || lower.matches(Regex("^[0-9a-f]{2}(:[0-9a-f]{2}){5}$"))) return false
            return majorClass == BluetoothClass.Device.Major.MISC
        }
    }
}
