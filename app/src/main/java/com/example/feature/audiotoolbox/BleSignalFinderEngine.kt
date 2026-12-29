package com.example.feature.audiotoolbox

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BleSignalFinderEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private var activeScanner: BluetoothLeScanner? = null
    private var activeCallback: ScanCallback? = null

    private val smoothedMap = ConcurrentHashMap<String, Float>()
    private val historyMap = ConcurrentHashMap<String, MutableList<Int>>()
    private val deviceMap = ConcurrentHashMap<String, BleSignalDevice>()

    private var targetAddress: String = ""
    private var targetName: String = ""

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _statusMessage = MutableStateFlow("Tap Scan Signal to check if your Bluetooth audio device broadcasts a BLE beacon.")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _devices = MutableStateFlow<List<BleSignalDevice>>(emptyList())
    val devices: StateFlow<List<BleSignalDevice>> = _devices.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startScan(connectedAddress: String, connectedName: String) {
        stopScan()
        targetAddress = connectedAddress.trim().uppercase()
        targetName = connectedName.trim().lowercase()

        val adapter = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _statusMessage.value = "Bluetooth is off. Turn on Bluetooth to check BLE signals."
            _isScanning.value = false
            return
        }
        val scanner = runCatching { adapter.bluetoothLeScanner }.getOrNull()
        if (scanner == null) {
            _statusMessage.value = "BLE signal scanning is not supported on this device."
            _isScanning.value = false
            return
        }

        smoothedMap.clear()
        historyMap.clear()
        deviceMap.clear()
        _devices.value = emptyList()

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleResult(it) }
            }

            override fun onScanFailed(errorCode: Int) {
                _isScanning.value = false
                _statusMessage.value = "BLE scan failed (code $errorCode). Ensure Bluetooth is enabled."
            }
        }

        activeScanner = scanner
        activeCallback = cb

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        runCatching {
            scanner.startScan(null, settings, cb)
            _isScanning.value = true
            _statusMessage.value = "Listening for live BLE packets… (Signal strength only, no GPS location)"
        }.onFailure { err ->
            _isScanning.value = false
            _statusMessage.value = err.message ?: "Unable to start BLE scan."
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleResult(result: ScanResult) {
        val dev = result.device ?: return
        val addr = dev.address ?: return
        val rssi = result.rssi
        val advName = result.scanRecord?.deviceName
            ?: runCatching { dev.name }.getOrNull()
            ?: "Unknown BLE Device"

        val prevSmoothed = smoothedMap[addr] ?: rssi.toFloat()
        val smoothed = prevSmoothed * 0.65f + rssi * 0.35f
        smoothedMap[addr] = smoothed

        val history = historyMap.getOrPut(addr) { mutableListOf() }
        synchronized(history) {
            history.add(rssi)
            if (history.size > 28) history.removeAt(0)
        }

        val addrMatch = targetAddress.isNotBlank() && addr.equals(targetAddress, ignoreCase = true)
        val nameMatch = targetName.isNotBlank() &&
            !targetName.startsWith("no bluetooth") &&
            advName.lowercase().contains(targetName.take(8))
        val isMatch = addrMatch || nameMatch

        val strength = ((smoothed + 98f) / 58f).coerceIn(0.05f, 1f)
        val proximity = when {
            smoothed >= -55f -> "Very close (< 1 m approx.)"
            smoothed >= -70f -> "Near (~1–3 m approx.)"
            smoothed >= -84f -> "Mid-range (~3–8 m approx.)"
            else -> "Weak / Far"
        }

        val snapshotHistory = synchronized(history) { history.toList() }
        deviceMap[addr] = BleSignalDevice(
            address = addr,
            name = advName,
            rssiDbm = rssi,
            smoothedRssiDbm = smoothed,
            proximityLabel = proximity,
            strengthFraction = strength,
            isLikelyConnectedDevice = isMatch,
            rssiHistory = snapshotHistory,
            lastSeenMs = System.currentTimeMillis()
        )

        _devices.value = deviceMap.values
            .sortedWith(
                compareByDescending<BleSignalDevice> { it.isLikelyConnectedDevice }
                    .thenByDescending { it.name != "Unknown BLE Device" }
                    .thenByDescending { it.smoothedRssiDbm }
            )
            .take(25)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        val scanner = activeScanner
        val cb = activeCallback
        activeScanner = null
        activeCallback = null
        _isScanning.value = false
        if (scanner != null && cb != null) {
            runCatching { scanner.stopScan(cb) }
        }
    }
}
