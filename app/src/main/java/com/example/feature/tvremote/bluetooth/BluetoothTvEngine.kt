package com.example.feature.tvremote.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.feature.tvremote.SavedTvProfile
import com.example.feature.tvremote.TvBrand
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvCommandResult
import com.example.feature.tvremote.TvConnectionState
import com.example.feature.tvremote.TvDeviceCandidate
import com.example.feature.tvremote.TvProtocol
import com.example.feature.tvremote.TvTransport
import com.example.feature.tvremote.wifi.TvDiscoveryEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Priority 3 Bluetooth HID TV Remote engine.
 * Registers a standard composite HID descriptor (Keyboard + Consumer Control + Mouse)
 * via Android BluetoothHidDevice (API 28+), allowing direct control of Android TV,
 * Google TV, Fire TV, Samsung, LG, and other Bluetooth-enabled TVs without PC software.
 */
@Singleton
class BluetoothTvEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val btManager: BluetoothManager? by lazy {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }

    private val btAdapter: BluetoothAdapter?
        get() = btManager?.adapter

    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var connectedDevice: BluetoothDevice? = null

    @Volatile
    private var appRegistered: Boolean = false

    private var stateListener: ((TvConnectionState, String) -> Unit)? = null
    @Volatile
    private var pendingConnectDeferred: CompletableDeferred<TvCommandResult>? = null
    @Volatile
    private var pendingConnectAddress: String? = null
    @Volatile
    private var activeProtocol: Byte = BluetoothHidDevice.PROTOCOL_REPORT_MODE

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothEnabled(): Boolean = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun listPairedTvCandidates(): List<TvDeviceCandidate> {
        if (!hasBluetoothPermission() || !isBluetoothEnabled()) return emptyList()
        return runCatching {
            btAdapter?.bondedDevices.orEmpty().mapNotNull { device ->
                val name = device.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val lower = name.lowercase()
                val majorClass = device.bluetoothClass?.majorDeviceClass
                val isAccessory = lower.contains("airpod") ||
                    lower.contains("tws") ||
                    lower.contains("buds") ||
                    lower.contains("earbud") ||
                    lower.contains("headphone") ||
                    lower.contains("headset") ||
                    lower.contains("watch") ||
                    lower.contains("band") ||
                    lower.contains("speaker")
                if (isAccessory) return@mapNotNull null
                val looksLikeTv = majorClass == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                    lower.contains("tv") ||
                    lower.contains("media center") ||
                    lower.contains("bravia") ||
                    lower.contains("roku") ||
                    lower.contains("fire") ||
                    lower.contains("shield") ||
                    lower.contains("mi box") ||
                    lower.contains("chromecast") ||
                    lower.contains("webos") ||
                    lower.contains("tizen") ||
                    lower.contains("samsung") ||
                    lower.contains("lg") ||
                    lower.contains("sony") ||
                    lower.contains("tcl") ||
                    lower.contains("hisense") ||
                    lower.contains("oneplus") ||
                    lower.contains("realme") ||
                    lower.contains("android")
                if (!looksLikeTv && majorClass != BluetoothClass.Device.Major.UNCATEGORIZED) {
                    return@mapNotNull null
                }
                TvDeviceCandidate(
                    id = "bt_${device.address}",
                    name = name,
                    brand = TvDiscoveryEngine.inferBrand(lower),
                    transport = TvTransport.BLUETOOTH,
                    protocol = TvProtocol.BT_HID,
                    btAddress = device.address,
                    modelHint = "Paired Bluetooth Device",
                    isVerifiedInteractive = true,
                    note = "Bluetooth HID remote (Consumer Control, Keyboard & Touchpad)."
                )
            }.sortedBy { it.name }
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(
        profile: SavedTvProfile,
        onStateChanged: (TvConnectionState, String) -> Unit
    ): TvCommandResult = withContext(Dispatchers.Main) {
        if (!hasBluetoothPermission()) {
            onStateChanged(TvConnectionState.ERROR, "Bluetooth permission required.")
            return@withContext TvCommandResult(false, "Grant Nearby Devices / Bluetooth permission first.")
        }
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) {
            onStateChanged(TvConnectionState.ERROR, "Turn on Bluetooth first.")
            return@withContext TvCommandResult(false, "Bluetooth is turned off.")
        }
        val device = runCatching { adapter.getRemoteDevice(profile.btAddress) }.getOrNull()
            ?: run {
                onStateChanged(TvConnectionState.ERROR, "Invalid Bluetooth TV address.")
                return@withContext TvCommandResult(false, "Bluetooth device not found.")
            }

        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            onStateChanged(TvConnectionState.ERROR, "Pair ${profile.name} in Bluetooth settings first.")
            return@withContext TvCommandResult(
                false,
                "${profile.name} is not paired yet. Pair it in Android Bluetooth settings, then tap Connect.",
                requiresPairing = true
            )
        }

        stateListener = onStateChanged
        onStateChanged(TvConnectionState.CONNECTING, "Connecting Bluetooth HID to ${profile.name}...")

        val proxy = ensureHidProxy(adapter)
            ?: run {
                onStateChanged(TvConnectionState.UNSUPPORTED, "Bluetooth HID profile unavailable on this phone.")
                return@withContext TvCommandResult(
                    false,
                    "This Android device does not expose Bluetooth HID remote support. Use IR or Wi-Fi remote.",
                    isUnsupported = true
                )
            }

        val registered = ensureAppRegistered(proxy)
        if (!registered) {
            onStateChanged(TvConnectionState.ERROR, "Failed to register Bluetooth remote profile.")
            return@withContext TvCommandResult(false, "Could not register Bluetooth HID app. Try turning Bluetooth off and back on.")
        }

        // Immediately succeed if already connected
        if (runCatching { proxy.getConnectionState(device) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED) == BluetoothProfile.STATE_CONNECTED) {
            connectedDevice = device
            onStateChanged(TvConnectionState.CONNECTED, "Connected via Bluetooth HID")
            return@withContext TvCommandResult(true, "Connected to ${profile.name} via Bluetooth", latencyMs = 1L)
        }

        // Disconnect any other active HID target first
        connectedDevice?.let { prev ->
            if (prev.address != device.address) {
                runCatching { proxy.disconnect(prev) }
                connectedDevice = null
            }
        }

        val start = System.currentTimeMillis()
        for (attempt in 0..1) {
            val connectDeferred = CompletableDeferred<TvCommandResult>()
            pendingConnectDeferred = connectDeferred
            pendingConnectAddress = device.address

            runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
            val initiated = runCatching { proxy.connect(device) }.getOrDefault(false)
            if (!initiated) {
                pendingConnectDeferred = null
                pendingConnectAddress = null
                if (attempt == 0) {
                    delay(350L)
                    continue
                }
                onStateChanged(TvConnectionState.ERROR, "Bluetooth connect request rejected.")
                return@withContext TvCommandResult(false, "Could not connect to ${profile.name}. Ensure the TV is on and paired.")
            }

            val result = withTimeoutOrNull(if (attempt == 0) 4800L else 5000L) {
                while (!connectDeferred.isCompleted && connectedDevice?.address != device.address) {
                    delay(200L)
                    if (runCatching { proxy.getConnectionState(device) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED) == BluetoothProfile.STATE_CONNECTED) {
                        connectedDevice = device
                        val okRes = TvCommandResult(true, "Connected to ${profile.name} via Bluetooth", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
                        if (!connectDeferred.isCompleted) connectDeferred.complete(okRes)
                        break
                    }
                }
                if (connectedDevice?.address == device.address) {
                    onStateChanged(TvConnectionState.CONNECTED, "Connected via Bluetooth HID")
                    TvCommandResult(true, "Connected to ${profile.name} via Bluetooth", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
                } else {
                    connectDeferred.await()
                }
            }
            pendingConnectDeferred = null
            pendingConnectAddress = null

            if (result?.success == true) {
                return@withContext result
            }
            if (attempt == 0) {
                onStateChanged(TvConnectionState.CONNECTING, "Retrying Bluetooth HID link...")
                runCatching { proxy.disconnect(device) }
                delay(350L)
            } else {
                result?.let {
                    onStateChanged(TvConnectionState.ERROR, it.message)
                    return@withContext it
                }
            }
        }
        onStateChanged(TvConnectionState.ERROR, "Bluetooth connection timed out.")
        TvCommandResult(false, "TV did not accept the Bluetooth HID connection. Re-pair the TV in Bluetooth settings and retry.")
    }

    @SuppressLint("MissingPermission")
    suspend fun sendCommand(command: TvCommand): TvCommandResult = withContext(Dispatchers.Default) {
        val hid = hidDevice
        val target = connectedDevice
        if (hid == null || target == null) {
            return@withContext TvCommandResult(false, "Bluetooth TV is not connected.", requiresPairing = true)
        }
        val start = System.currentTimeMillis()
        val consumerUsage = consumerUsageFor(command)
        val ok = if (consumerUsage != null) {
            val press = byteArrayOf((consumerUsage and 0xFF).toByte(), ((consumerUsage shr 8) and 0xFF).toByte())
            val release = byteArrayOf(0, 0)
            val sentDown = runCatching { hid.sendReport(target, REPORT_ID_CONSUMER, press) }.getOrDefault(false)
            delay(45)
            val sentUp = runCatching { hid.sendReport(target, REPORT_ID_CONSUMER, release) }.getOrDefault(false)
            sentDown && sentUp
        } else {
            val keyCode = keyboardKeyForCommand(command)
                ?: return@withContext TvCommandResult(false, "${command.label} is not mapped for Bluetooth HID.", isUnsupported = true)
            sendKeyboardKey(hid, target, 0, keyCode)
        }
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        if (ok) {
            TvCommandResult(true, "Sent ${command.label} via Bluetooth", latencyMs = elapsed)
        } else {
            TvCommandResult(false, "Bluetooth send failed for ${command.label}", latencyMs = elapsed)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendText(text: String): TvCommandResult = withContext(Dispatchers.Default) {
        val hid = hidDevice
        val target = connectedDevice
        if (hid == null || target == null) return@withContext TvCommandResult(false, "Bluetooth TV is not connected.")
        val start = System.currentTimeMillis()
        for (ch in text.take(120)) {
            val mapping = hidKeyForChar(ch) ?: continue
            sendKeyboardKey(hid, target, mapping.first, mapping.second)
            delay(18)
        }
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        TvCommandResult(true, "Typed ${text.length} chars via Bluetooth", latencyMs = elapsed)
    }

    @SuppressLint("MissingPermission")
    suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult = withContext(Dispatchers.Default) {
        val hid = hidDevice
        val target = connectedDevice
        if (hid == null || target == null) return@withContext TvCommandResult(false, "Bluetooth TV is not connected.")
        val mx = dx.toInt().coerceIn(-127, 127).toByte()
        val my = dy.toInt().coerceIn(-127, 127).toByte()
        val ok = runCatching { hid.sendReport(target, REPORT_ID_MOUSE, byteArrayOf(0, mx, my)) }.getOrDefault(false)
        TvCommandResult(ok, if (ok) "Pointer moved" else "Pointer send failed")
    }

    @SuppressLint("MissingPermission")
    suspend fun sendPointerClick(): TvCommandResult = withContext(Dispatchers.Default) {
        val hid = hidDevice
        val target = connectedDevice
        if (hid == null || target == null) return@withContext TvCommandResult(false, "Bluetooth TV is not connected.")
        val down = runCatching { hid.sendReport(target, REPORT_ID_MOUSE, byteArrayOf(1, 0, 0)) }.getOrDefault(false)
        delay(35)
        val up = runCatching { hid.sendReport(target, REPORT_ID_MOUSE, byteArrayOf(0, 0, 0)) }.getOrDefault(false)
        TvCommandResult(down && up, if (down && up) "Clicked" else "Click failed")
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val hid = hidDevice
        val dev = connectedDevice
        if (hid != null && dev != null && hasBluetoothPermission()) {
            runCatching { hid.disconnect(dev) }
        }
        connectedDevice = null
    }

    private suspend fun ensureHidProxy(adapter: BluetoothAdapter): BluetoothHidDevice? {
        hidDevice?.let { return it }
        val deferred = CompletableDeferred<BluetoothHidDevice?>()
        val ok = runCatching {
            adapter.getProfileProxy(
                context,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        if (profile == BluetoothProfile.HID_DEVICE && proxy is BluetoothHidDevice) {
                            hidDevice = proxy
                            if (!deferred.isCompleted) deferred.complete(proxy)
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        if (profile == BluetoothProfile.HID_DEVICE) {
                            hidDevice = null
                            appRegistered = false
                            connectedDevice = null
                        }
                    }
                },
                BluetoothProfile.HID_DEVICE
            )
        }.getOrDefault(false)
        if (!ok) return null
        return withTimeoutOrNull(4000L) { deferred.await() }
    }

    @SuppressLint("MissingPermission")
    private suspend fun ensureAppRegistered(proxy: BluetoothHidDevice): Boolean {
        if (appRegistered) return true
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "A2Z TV Remote",
            "Universal TV Remote HID",
            "A2Z DroidHub",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HID_REPORT_DESCRIPTOR
        )
        var started = runCatching {
            proxy.registerApp(sdp, null, null, executor, hidCallback)
        }.getOrDefault(false)
        if (!started) {
            // Unregister any prior HID app (PC Remote / Game Controller) and wait for async teardown
            runCatching { proxy.unregisterApp() }
            delay(300L)
            started = runCatching {
                proxy.registerApp(sdp, null, null, executor, hidCallback)
            }.getOrDefault(false)
        }
        if (!started) return false
        return withTimeoutOrNull(3200L) {
            while (!appRegistered) delay(100)
            true
        } ?: false
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            appRegistered = registered
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    if (device?.address == pendingConnectAddress) {
                        pendingConnectDeferred?.complete(TvCommandResult(true, "Connected via Bluetooth HID"))
                    }
                    stateListener?.invoke(TvConnectionState.CONNECTED, "Connected via Bluetooth HID")
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    stateListener?.invoke(TvConnectionState.CONNECTING, "Connecting Bluetooth HID...")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice?.address == device?.address) connectedDevice = null
                    if (device?.address == pendingConnectAddress) {
                        pendingConnectDeferred?.complete(
                            TvCommandResult(false, "TV rejected Bluetooth HID link. Re-pair TV in Bluetooth settings and retry.")
                        )
                    }
                    stateListener?.invoke(TvConnectionState.DISCONNECTED, "Bluetooth TV disconnected")
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            val hid = hidDevice ?: return
            if (device == null || !hasBluetoothPermission()) return
            val report = when (id.toInt()) {
                REPORT_ID_CONSUMER -> ByteArray(2)
                REPORT_ID_MOUSE -> ByteArray(3)
                else -> ByteArray(8)
            }
            val safe = if (bufferSize in 1 until report.size) report.copyOf(bufferSize) else report
            runCatching { hid.replyReport(device, type, id, safe) }
        }

        override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
            activeProtocol = protocol
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice?) {
            if (connectedDevice?.address == device?.address) connectedDevice = null
            stateListener?.invoke(TvConnectionState.DISCONNECTED, "Bluetooth TV unplugged")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendKeyboardKey(
        hid: BluetoothHidDevice,
        target: BluetoothDevice,
        modifier: Int,
        keyCode: Int
    ): Boolean {
        val press = byteArrayOf(modifier.toByte(), 0, keyCode.toByte(), 0, 0, 0, 0, 0)
        val release = ByteArray(8)
        val down = runCatching { hid.sendReport(target, REPORT_ID_KEYBOARD, press) }.getOrDefault(false)
        delay(24)
        val up = runCatching { hid.sendReport(target, REPORT_ID_KEYBOARD, release) }.getOrDefault(false)
        return down && up
    }

    companion object {
        const val REPORT_ID_KEYBOARD = 1
        const val REPORT_ID_CONSUMER = 2
        const val REPORT_ID_MOUSE = 3

        val HID_REPORT_DESCRIPTOR = byteArrayOf(
            // Keyboard (Report ID 1)
            0x05, 0x01, 0x09, 0x06, 0xA1.toByte(), 0x01, 0x85.toByte(), 0x01,
            0x05, 0x07, 0x19, 0xE0.toByte(), 0x29, 0xE7.toByte(), 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95.toByte(), 0x08, 0x81.toByte(), 0x02,
            0x95.toByte(), 0x01, 0x75, 0x08, 0x81.toByte(), 0x01,
            0x95.toByte(), 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81.toByte(), 0x00,
            0xC0.toByte(),
            // Consumer Control (Report ID 2)
            0x05, 0x0C, 0x09, 0x01, 0xA1.toByte(), 0x01, 0x85.toByte(), 0x02,
            0x19, 0x00, 0x2A, 0xFF.toByte(), 0x03, 0x15, 0x00, 0x26, 0xFF.toByte(), 0x03, 0x75, 0x10, 0x95.toByte(), 0x01, 0x81.toByte(), 0x00,
            0xC0.toByte(),
            // Mouse (Report ID 3)
            0x05, 0x01, 0x09, 0x02, 0xA1.toByte(), 0x01, 0x85.toByte(), 0x03,
            0x09, 0x01, 0xA1.toByte(), 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95.toByte(), 0x03, 0x75, 0x01, 0x81.toByte(), 0x02,
            0x95.toByte(), 0x01, 0x75, 0x05, 0x81.toByte(), 0x01,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x15, 0x81.toByte(), 0x25, 0x7F, 0x75, 0x08, 0x95.toByte(), 0x02, 0x81.toByte(), 0x06,
            0xC0.toByte(), 0xC0.toByte()
        )

        fun consumerUsageFor(command: TvCommand): Int? = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> 0x0030
            TvCommand.VOLUME_UP -> 0x00E9
            TvCommand.VOLUME_DOWN -> 0x00EA
            TvCommand.MUTE -> 0x00E2
            TvCommand.CHANNEL_UP -> 0x009C
            TvCommand.CHANNEL_DOWN -> 0x009D
            TvCommand.UP -> 0x0042
            TvCommand.DOWN -> 0x0043
            TvCommand.LEFT -> 0x0044
            TvCommand.RIGHT -> 0x0045
            TvCommand.OK -> 0x0041
            TvCommand.BACK -> 0x0224
            TvCommand.HOME -> 0x0223
            TvCommand.MENU -> 0x0040
            TvCommand.PLAY_PAUSE -> 0x00CD
            TvCommand.PLAY -> 0x00B0
            TvCommand.PAUSE -> 0x00B1
            TvCommand.REWIND -> 0x00B4
            TvCommand.FAST_FORWARD -> 0x00B3
            else -> null
        }

        fun keyboardKeyForCommand(command: TvCommand): Int? = when (command) {
            TvCommand.NUM_1 -> 0x1E
            TvCommand.NUM_2 -> 0x1F
            TvCommand.NUM_3 -> 0x20
            TvCommand.NUM_4 -> 0x21
            TvCommand.NUM_5 -> 0x22
            TvCommand.NUM_6 -> 0x23
            TvCommand.NUM_7 -> 0x24
            TvCommand.NUM_8 -> 0x25
            TvCommand.NUM_9 -> 0x26
            TvCommand.NUM_0 -> 0x27
            TvCommand.INFO -> 0x3F // F6
            TvCommand.SOURCE -> 0x3A // F1
            else -> null
        }

        fun hidKeyForChar(ch: Char): Pair<Int, Int>? = when (ch) {
            in 'a'..'z' -> 0 to (0x04 + (ch - 'a'))
            in 'A'..'Z' -> 0x02 to (0x04 + (ch - 'A'))
            in '1'..'9' -> 0 to (0x1E + (ch - '1'))
            '0' -> 0 to 0x27
            ' ' -> 0 to 0x2C
            '\n' -> 0 to 0x28
            '-' -> 0 to 0x2D
            '.' -> 0 to 0x37
            ',' -> 0 to 0x36
            '/' -> 0 to 0x38
            else -> null
        }
    }
}
