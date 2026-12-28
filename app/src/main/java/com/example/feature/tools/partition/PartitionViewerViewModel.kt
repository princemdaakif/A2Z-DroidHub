package com.example.feature.tools.partition

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tools.multiboot.UsbBotBlockDevice
import com.example.feature.tools.multiboot.UsbDisconnectedException
import com.example.feature.tools.multiboot.UsbMassStorageDetector
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PartitionViewerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val usbManager: UsbManager? = appContext.getSystemService(UsbManager::class.java)

    private val _uiState = MutableStateFlow(PartitionViewerUiState())
    val uiState: StateFlow<PartitionViewerUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var receiverRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null) {
                        scanDevice(device)
                    } else {
                        _uiState.update {
                            it.copy(
                                isScanning = false,
                                errorMessage = "USB permission was denied. Tap Allow and accept Android's popup."
                            )
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> refreshUsbDevices()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val cur = _uiState.value.detectedDrive
                    if (device == null || cur == null || device.deviceName == cur.deviceName) {
                        scanJob?.cancel()
                        _uiState.update {
                            it.copy(
                                detectedDrive = null,
                                inspection = null,
                                isScanning = false,
                                errorMessage = if (it.isScanning) {
                                    "USB drive was removed while scanning."
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }

    init {
        registerReceiver()
        refreshUsbDevices()
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(appContext, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    override fun onCleared() {
        scanJob?.cancel()
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
        super.onCleared()
    }

    fun refreshUsbDevices() {
        val manager = usbManager ?: run {
            _uiState.update { it.copy(errorMessage = "This phone does not support USB OTG host mode.") }
            return
        }
        val dev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager).firstOrNull()
        if (dev == null) {
            _uiState.update {
                it.copy(
                    detectedDrive = null,
                    inspection = null,
                    isScanning = false
                )
            }
            return
        }
        val hasPerm = manager.hasPermission(dev)
        _uiState.update {
            it.copy(
                detectedDrive = DetectedPartitionDrive(
                    deviceName = dev.deviceName,
                    displayName = UsbMassStorageDetector.friendlyDeviceName(dev),
                    hasPermission = hasPerm
                )
            )
        }
        if (hasPerm) {
            scanDevice(dev)
        }
    }

    fun requestUsbPermission() {
        val manager = usbManager ?: return
        val dev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager).firstOrNull() ?: run {
            _uiState.update { it.copy(errorMessage = "No USB drive found. Plug in a pendrive or card reader over OTG.") }
            return
        }
        if (manager.hasPermission(dev)) {
            scanDevice(dev)
            return
        }
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        val pi = PendingIntent.getBroadcast(appContext, 7610, intent, flags)
        manager.requestPermission(dev, pi)
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { it.copy(isScanning = false) }
    }

    private fun scanDevice(usbDevice: UsbDevice) {
        val manager = usbManager ?: return
        scanJob?.cancel()
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isScanning = true, errorMessage = null) }
            var bot: UsbBotBlockDevice? = null
            try {
                val endpoints = UsbMassStorageDetector.findBotEndpoints(usbDevice)
                    ?: throw UsbDisconnectedException("Unsupported USB mass storage interface.")
                bot = UsbBotBlockDevice(manager, usbDevice, endpoints)
                bot.open()
                val result = PartitionTableInspector.inspect(bot)
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        inspection = result,
                        detectedDrive = DetectedPartitionDrive(
                            deviceName = usbDevice.deviceName,
                            displayName = result.driveName,
                            hasPermission = true
                        )
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: UsbDisconnectedException) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        inspection = null,
                        errorMessage = e.message ?: "USB drive was removed."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = e.message ?: "Could not read partition table"
                    )
                }
            } finally {
                runCatching { bot?.close() }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.deviceinfo.yfrxwb.PARTITION_VIEWER_USB_PERMISSION"
    }
}
