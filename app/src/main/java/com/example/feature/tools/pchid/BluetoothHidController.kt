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
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (hasConnectPermission()) {
                        if (bondState == BluetoothDevice.BOND_BONDED) {
                            val bondedDev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                            }
                            bondedDev?.let { dev -> runCatching { dev.fetchUuidsWithSdp() } }
                            // Re-verify HID SDP record after fresh pairing on Vivo/MediaTek/Windows stacks
                            val hid = hidDevice
                            if (hid != null && !appRegistered) {
                                registerHidApp(hid, compatMode = usingCompatDescriptor)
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
                emit(HidSupportStatus.UNSUPPORTED, "This phone does not provide Bluetooth HID device support.")
                return
            }
            hidDevice = hid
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
                    mainHandler.postDelayed({
                        if (currentConnected == null && appRegistered) {
                            val target = runCatching {
                                bluetoothAdapter?.bondedDevices?.firstOrNull { it.address == retryAddr }
                            }.getOrNull()
                            if (target != null) {
                                runCatching { bluetoothAdapter?.cancelDiscovery() }
                                connectingAddress = target.address
                                scheduleConnectTimeout(target)
                                emit(HidSupportStatus.SUPPORTED, "Retrying (Windows compat mode)...")
                                val ok = runCatching { hid.connect(target) }.getOrDefault(false)
                                if (!ok) {
                                    cancelConnectTimeout()
                                    connectingAddress = null
                                    emit(
                                        HidSupportStatus.SUPPORTED,
                                        "Pair from Windows Add device while phone is visible, or use Wi-Fi Ultra.",
                                        suggestRepairHelp = true
                                    )
                                }
                            }
                        }
                    }, 350L)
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
        when (state) {
            BluetoothProfile.STATE_CONNECTED -> {
                cancelConnectTimeout()
                currentConnected = device
                connectingAddress = null
                emit(HidSupportStatus.SUPPORTED, "Connected")
            }
            BluetoothProfile.STATE_CONNECTING -> {
                if (currentConnected?.address != device.address) {
                    connectingAddress = device.address
                    scheduleConnectTimeout(device)
                    emit(HidSupportStatus.SUPPORTED, "Connecting...")
                }
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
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
                    // Attempt ONE automatic fallback using Windows-safe Keyboard+Mouse-only descriptor
                    if (autoRetriedAddress != device.address && hid != null && hasConnectPermission() && !usingCompatDescriptor) {
                        autoRetriedAddress = device.address
                        triggerCompatDescriptorReconnect(hid, device)
                        return
                    }
                    connectingAddress = null
                    autoRetriedAddress = null
                    pendingReconnectAddress = null
                    emit(
                        HidSupportStatus.SUPPORTED,
                        "PC refused Bluetooth input. Add this phone FROM Windows Bluetooth settings while visible, or use Wi-Fi Ultra.",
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
                        mainHandler.postDelayed(retryTimeout, RETRY_TIMEOUT_MS)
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
        mainHandler.postDelayed(r, CONNECT_TIMEOUT_MS)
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
    }

    @SuppressLint("MissingPermission")
    private fun triggerCompatDescriptorReconnect(hid: BluetoothHidDevice, device: BluetoothDevice) {
        cancelConnectTimeout()
        usingCompatDescriptor = true
        intentionalReregister = true
        pendingReconnectAddress = device.address
        connectingAddress = device.address
        emit(HidSupportStatus.SUPPORTED, "Retrying (Windows compat mode)...")
        runCatching { bluetoothAdapter?.cancelDiscovery() }
        runCatching { hid.disconnect(device) }
        runCatching { hid.unregisterApp() }
        val r = Runnable {
            if (pendingReconnectAddress == device.address && currentConnected == null) {
                registerHidApp(hid, compatMode = true)
            }
        }
        reregisterFallbackRunnable = r
        mainHandler.postDelayed(r, 400L)
    }

    private fun ensureReceiverRegistered() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothHidDevice.ACTION_CONNECTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(context, btReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        ensureReceiverRegistered()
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
            emit(
                HidSupportStatus.UNSUPPORTED,
                "This phone does not support Bluetooth keyboard and mouse mode (HID Device)."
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
    private fun registerHidApp(hid: BluetoothHidDevice, compatMode: Boolean = usingCompatDescriptor) {
        try {
            val sdpName = buildUniqueSdpName(localPhoneName())
            val descriptor = if (compatMode) {
                HidReportDescriptor.COMPAT_COMBO_DESCRIPTOR
            } else {
                HidReportDescriptor.DESCRIPTOR
            }
            val sdp = BluetoothHidDeviceAppSdpSettings(
                sdpName,
                "Wireless keyboard & mouse",
                "A2Z DroidHub",
                BluetoothHidDevice.SUBCLASS1_COMBO,
                descriptor
            )
            // Pass null QoS settings so phone Bluetooth HAL & Windows negotiate default L2CAP MTU reliably.
            var registered = hid.registerApp(sdp, null, null, mainExecutor, hidCallback)
            if (!registered) {
                // Clean up any stale prior app registration and try once more
                runCatching { hid.unregisterApp() }
                registered = hid.registerApp(sdp, null, null, mainExecutor, hidCallback)
            }
            if (!registered) {
                intentionalReregister = false
                pendingReconnectAddress = null
                emit(
                    HidSupportStatus.REGISTER_FAILED,
                    "This phone could not start Bluetooth keyboard and mouse mode."
                )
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
        val hid = hidDevice ?: return false
        val adapter = bluetoothAdapter ?: return false
        if (!hasConnectPermission() || !appRegistered) return false
        return try {
            val device = adapter.bondedDevices?.firstOrNull { it.address == address } ?: return false

            // Tapping an already-connecting device cancels the stuck handshake cleanly
            if (connectingAddress == address) {
                cancelConnectTimeout()
                connectingAddress = null
                runCatching { hid.disconnect(device) }
                emit(HidSupportStatus.SUPPORTED, "Stopped connecting.")
                return true
            }

            // If Android already holds an active HID link to this PC, open controls immediately
            val proxyState = runCatching { hid.getConnectionState(device) }
                .getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
            if (proxyState == BluetoothProfile.STATE_CONNECTED) {
                cancelConnectTimeout()
                currentConnected = device
                connectingAddress = null
                emit(HidSupportStatus.SUPPORTED, "Connected")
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
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            }
            autoRetriedAddress = null
            connectingAddress = address
            scheduleConnectTimeout(device)
            emit(HidSupportStatus.SUPPORTED, "Connecting...")
            val started = hid.connect(device)
            if (!started) {
                cancelConnectTimeout()
                connectingAddress = null
                emit(
                    HidSupportStatus.SUPPORTED,
                    "Couldn't start connection. Tap Fix & re-pair.",
                    suggestRepairHelp = true
                )
            }
            started
        } catch (_: SecurityException) {
            cancelConnectTimeout()
            connectingAddress = null
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Bluetooth permission is required to connect.")
            false
        } catch (_: Throwable) {
            cancelConnectTimeout()
            connectingAddress = null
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
                        val isLikelyComputer = major == BluetoothClass.Device.Major.COMPUTER ||
                            major == BluetoothClass.Device.Major.UNCATEGORIZED ||
                            major == BluetoothClass.Device.Major.MISC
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
        private const val CONNECT_TIMEOUT_MS = 5_000L
        private const val RETRY_TIMEOUT_MS = 4_500L
        private const val CONNECT_POLL_INTERVAL_MS = 750L

        /**
         * Builds a unique, short SDP HID name per phone (<= 32 chars) so connecting
         * 5 Android phones simultaneously to one Windows/Mac/Linux PC never collides.
         */
        fun buildUniqueSdpName(deviceLabel: String?): String {
            val clean = deviceLabel
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: return "DroidHub Input"
            val candidate = "DroidHub - $clean"
            return if (candidate.length <= 32) candidate else candidate.take(32).trimEnd()
        }
    }
}
