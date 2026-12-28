package com.example.feature.tools.pchid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * Manages Android's BluetoothHidDevice profile proxy without any PC software.
 *
 * Privacy guarantee: never logs, stores, or inspects typed keys or text.
 * Safety guarantee: always sends empty release reports on disconnect, connection loss, or shutdown.
 */
class BluetoothHidController(
    private val context: Context,
    private val onStateChanged: (
        status: HidSupportStatus,
        detail: String,
        paired: List<PairedPcInfo>,
        connectedDevice: PairedPcInfo?
    ) -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private var hidDevice: BluetoothHidDevice? = null
    private var appRegistered = false
    private var proxyRequested = false
    private var currentConnected: BluetoothDevice? = null
    private var connectingAddress: String? = null
    private var lastStatus = HidSupportStatus.CHECKING
    private var lastDetail = ""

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

    private val profileListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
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
            hidDevice = null
            appRegistered = false
            currentConnected = null
            connectingAddress = null
            emit(HidSupportStatus.UNSUPPORTED, "Bluetooth keyboard & mouse service disconnected.")
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        @SuppressLint("MissingPermission")
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            appRegistered = registered
            if (registered) {
                emit(HidSupportStatus.SUPPORTED, "Ready to connect")
            } else {
                currentConnected = null
                connectingAddress = null
                emit(
                    HidSupportStatus.REGISTER_FAILED,
                    "This phone did not allow registering as a Bluetooth keyboard and mouse."
                )
            }
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    currentConnected = device
                    connectingAddress = null
                    emit(HidSupportStatus.SUPPORTED, "Connected")
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    connectingAddress = device.address
                    emit(HidSupportStatus.SUPPORTED, "Connecting...")
                }
                BluetoothProfile.STATE_DISCONNECTED,
                BluetoothProfile.STATE_DISCONNECTING -> {
                    if (currentConnected?.address == device.address) {
                        releaseAllInputs(device)
                        currentConnected = null
                    }
                    if (connectingAddress == device.address) {
                        connectingAddress = null
                    }
                    emit(HidSupportStatus.SUPPORTED, "Disconnected")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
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
    private fun registerHidApp(hid: BluetoothHidDevice) {
        try {
            val sdp = BluetoothHidDeviceAppSdpSettings(
                "A2Z DroidHub",
                "Wireless keyboard and mouse",
                "A2Z DroidHub",
                BluetoothHidDevice.SUBCLASS1_COMBO,
                HidReportDescriptor.DESCRIPTOR
            )
            val qosOut = BluetoothHidDeviceAppQosSettings(
                BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                800,
                9,
                0,
                11250,
                BluetoothHidDeviceAppQosSettings.MAX
            )
            val registered = hid.registerApp(sdp, null, qosOut, executor, hidCallback)
            if (!registered) {
                emit(
                    HidSupportStatus.REGISTER_FAILED,
                    "This phone could not start Bluetooth keyboard and mouse mode."
                )
            }
        } catch (_: SecurityException) {
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Allow Bluetooth permission to start controlling.")
        } catch (_: Throwable) {
            emit(
                HidSupportStatus.UNSUPPORTED,
                "This phone does not support Bluetooth keyboard and mouse mode (HID Device)."
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedComputers() {
        emit(lastStatus, lastDetail)
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String): Boolean {
        val hid = hidDevice ?: return false
        val adapter = bluetoothAdapter ?: return false
        if (!hasConnectPermission() || !appRegistered) return false
        return try {
            val device = adapter.bondedDevices.firstOrNull { it.address == address } ?: return false
            connectingAddress = address
            emit(HidSupportStatus.SUPPORTED, "Connecting...")
            val started = hid.connect(device)
            if (!started) {
                connectingAddress = null
                emit(HidSupportStatus.SUPPORTED, "Could not start connection.")
            }
            started
        } catch (_: SecurityException) {
            connectingAddress = null
            emit(HidSupportStatus.PERMISSION_REQUIRED, "Bluetooth permission is required to connect.")
            false
        } catch (_: Throwable) {
            connectingAddress = null
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val hid = hidDevice ?: return
        val device = currentConnected ?: return
        releaseAllInputs(device)
        if (!hasConnectPermission()) return
        runCatching { hid.disconnect(device) }
        currentConnected = null
        connectingAddress = null
        emit(HidSupportStatus.SUPPORTED, "Disconnected")
    }

    @SuppressLint("MissingPermission")
    fun sendKeyboardReport(modifiers: Int, keyUsages: Collection<Int>): Boolean {
        val hid = hidDevice ?: return false
        val device = currentConnected ?: return false
        if (!hasConnectPermission()) return false
        return runCatching {
            hid.sendReport(
                device,
                HidReportDescriptor.REPORT_ID_KEYBOARD,
                HidReportDescriptor.buildKeyboardReport(modifiers, keyUsages)
            )
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun sendMouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): Boolean {
        val hid = hidDevice ?: return false
        val device = currentConnected ?: return false
        if (!hasConnectPermission()) return false
        return runCatching {
            hid.sendReport(
                device,
                HidReportDescriptor.REPORT_ID_MOUSE,
                HidReportDescriptor.buildMouseReport(buttons, dx, dy, wheel)
            )
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun sendConsumerReport(usageCode: Int): Boolean {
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
        runCatching {
            hid.sendReport(device, HidReportDescriptor.REPORT_ID_KEYBOARD, HidReportDescriptor.emptyKeyboardReport())
        }
        runCatching {
            hid.sendReport(device, HidReportDescriptor.REPORT_ID_MOUSE, HidReportDescriptor.emptyMouseReport())
        }
        runCatching {
            hid.sendReport(device, HidReportDescriptor.REPORT_ID_CONSUMER, HidReportDescriptor.emptyConsumerReport())
        }
    }

    @SuppressLint("MissingPermission")
    fun shutdown() {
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
        executor.shutdown()
    }

    @SuppressLint("MissingPermission")
    private fun emit(status: HidSupportStatus, detail: String) {
        lastStatus = status
        lastDetail = detail
        val paired = if (hasConnectPermission()) {
            runCatching {
                bluetoothAdapter?.bondedDevices
                    ?.map { dev ->
                        val addr = dev.address
                        val label = dev.name?.takeIf { it.isNotBlank() } ?: "Bluetooth computer"
                        PairedPcInfo(
                            name = label,
                            address = addr,
                            isConnected = currentConnected?.address == addr,
                            isConnecting = connectingAddress == addr
                        )
                    }
                    ?.sortedWith(compareByDescending<PairedPcInfo> { it.isConnected }.thenBy { it.name.lowercase() })
                    ?: emptyList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val connectedInfo = currentConnected?.let { dev ->
            paired.firstOrNull { it.address == dev.address } ?: PairedPcInfo(
                name = if (hasConnectPermission()) dev.name?.takeIf { it.isNotBlank() } ?: "Computer" else "Computer",
                address = dev.address,
                isConnected = true
            )
        }
        onStateChanged(status, detail, paired, connectedInfo)
    }
}
