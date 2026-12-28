package com.example.feature.tools.serial

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@HiltViewModel
class SerialTerminalViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val usbManager: UsbManager? =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val _uiState = MutableStateFlow(SerialTerminalUiState())
    val uiState: StateFlow<SerialTerminalUiState> = _uiState.asStateFlow()

    private val nextLineId = AtomicLong(1L)
    private var activeSession: UsbSerialPortSession? = null
    private var readJob: Job? = null
    private var saveJob: Job? = null
    private var receiversRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device = UsbSerialConnectionCompat.extractUsbDevice(intent)
                    val granted = UsbSerialConnectionCompat.extractPermissionGranted(intent)
                    refreshDevices()
                    if (granted && device != null) {
                        connectUsbDevice(device)
                    } else {
                        _uiState.update {
                            it.copy(
                                connectionState = SerialConnectionState.DISCONNECTED,
                                statusSubtitle = "USB permission denied",
                                errorMessage = "USB permission was denied. Tap Connect and allow access to open the serial port."
                            )
                        }
                        appendStatusLine("USB permission denied.")
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    refreshDevices()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val detached = UsbSerialConnectionCompat.extractUsbDevice(intent)
                    val selected = _uiState.value.selectedDevice
                    if (detached == null || selected == null || detached.deviceId == selected.deviceId) {
                        handleDeviceDetached()
                    } else {
                        refreshDevices()
                    }
                }
            }
        }
    }

    init {
        registerUsbReceivers()
        refreshDevices()
    }

    fun refreshDevices() {
        if (!UsbSerialPortSession.supportsUsbHost(context) || usbManager == null) {
            _uiState.update {
                it.copy(
                    connectionState = SerialConnectionState.NO_USB_HOST,
                    devices = emptyList(),
                    selectedDevice = null,
                    statusSubtitle = "This phone does not support USB Host (OTG)"
                )
            }
            return
        }

        val found = UsbSerialPortSession.discoverSerialDevices(usbManager)
        _uiState.update { prev ->
            val currentSelected = prev.selectedDevice?.let { sel ->
                found.firstOrNull { it.deviceId == sel.deviceId }
            } ?: found.firstOrNull()

            val nextSubtitle = when {
                prev.connectionState == SerialConnectionState.CONNECTED && currentSelected != null ->
                    buildConnectedSubtitle(currentSelected, prev.activeChip ?: currentSelected.detectedChip)
                currentSelected != null ->
                    "${currentSelected.productTitle} (${currentSelected.detectedChip.label}) ready over OTG"
                else -> "No USB serial device connected"
            }

            prev.copy(
                connectionState = if (prev.connectionState == SerialConnectionState.NO_USB_HOST) {
                    SerialConnectionState.DISCONNECTED
                } else {
                    prev.connectionState
                },
                devices = found,
                selectedDevice = currentSelected,
                statusSubtitle = nextSubtitle
            )
        }
    }

    fun selectDevice(device: SerialDeviceSummary) {
        if (_uiState.value.isConnected) {
            disconnect(reason = null)
        }
        _uiState.update {
            it.copy(
                selectedDevice = device,
                driverOverride = null,
                statusSubtitle = "${device.productTitle} (${device.detectedChip.label}) selected"
            )
        }
    }

    fun setDriverOverride(chip: SerialChipFamily?) {
        _uiState.update { prev ->
            val effective = chip ?: prev.selectedDevice?.detectedChip
            val sub = if (prev.isConnected && prev.selectedDevice != null && effective != null) {
                buildConnectedSubtitle(prev.selectedDevice, effective)
            } else {
                prev.statusSubtitle
            }
            prev.copy(driverOverride = chip, statusSubtitle = sub)
        }
        if (_uiState.value.isConnected) {
            // Re-open with updated driver
            val sel = _uiState.value.selectedDevice ?: return
            val mgr = usbManager ?: return
            val usbDev = UsbSerialPortSession.resolveUsbDevice(mgr, sel) ?: return
            disconnect(reason = null)
            connectUsbDevice(usbDev)
        }
    }

    fun connectOrRequestPermission() {
        val mgr = usbManager
        if (!UsbSerialPortSession.supportsUsbHost(context) || mgr == null) {
            _uiState.update {
                it.copy(
                    connectionState = SerialConnectionState.NO_USB_HOST,
                    errorMessage = "This phone does not support USB OTG host mode."
                )
            }
            return
        }

        val devices = UsbSerialPortSession.discoverSerialDevices(mgr)
        val target = _uiState.value.selectedDevice?.let { sel ->
            devices.firstOrNull { it.deviceId == sel.deviceId }
        } ?: devices.firstOrNull()

        if (target == null) {
            refreshDevices()
            _uiState.update {
                it.copy(errorMessage = "Plug in a CH340, CP210x, FTDI, or USB CDC serial device via OTG first.")
            }
            return
        }

        val usbDevice = UsbSerialPortSession.resolveUsbDevice(mgr, target) ?: run {
            refreshDevices()
            _uiState.update { it.copy(errorMessage = "Selected USB device is no longer attached.") }
            return
        }

        if (mgr.hasPermission(usbDevice)) {
            connectUsbDevice(usbDevice)
        } else {
            _uiState.update {
                it.copy(
                    selectedDevice = target,
                    connectionState = SerialConnectionState.AWAITING_PERMISSION,
                    statusSubtitle = "Waiting for USB OTG permission..."
                )
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val permIntent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
            val pi = PendingIntent.getBroadcast(context, 0, permIntent, flags)
            mgr.requestPermission(usbDevice, pi)
        }
    }

    private fun connectUsbDevice(device: UsbDevice) {
        val mgr = usbManager ?: return
        readJob?.cancel()
        activeSession?.close()
        activeSession = null

        val summaries = UsbSerialPortSession.discoverSerialDevices(mgr)
        val summary = summaries.firstOrNull { it.deviceId == device.deviceId }
        val chip = _uiState.value.driverOverride ?: summary?.detectedChip ?: SerialChipFamily.CDC_ACM
        val baud = _uiState.value.baudRate

        _uiState.update {
            it.copy(
                connectionState = SerialConnectionState.CONNECTING,
                selectedDevice = summary ?: it.selectedDevice,
                statusSubtitle = "Connecting at $baud baud..."
            )
        }

        readJob = viewModelScope.launch(Dispatchers.IO) {
            var session: UsbSerialPortSession? = null
            try {
                session = UsbSerialPortSession.open(
                    usbManager = mgr,
                    device = device,
                    chip = chip,
                    baudRate = baud
                )
                activeSession = session
                val title = summary?.productTitle ?: (device.productName ?: "USB Serial")
                val connectedSub = "${title} connected by OTG (${chip.label})"
                _uiState.update {
                    it.copy(
                        connectionState = SerialConnectionState.CONNECTED,
                        statusSubtitle = connectedSub,
                        errorMessage = null
                    )
                }
                appendStatusLine("Connected to $title (${chip.label}) at $baud baud")

                val readBuffer = ByteArray(4096)
                val partialLine = StringBuilder()

                while (isActive) {
                    val count = session.read(readBuffer, READ_TIMEOUT_MS)
                    if (count < 0) {
                        throw IOException("USB serial device disconnected")
                    }
                    if (count > 0) {
                        val chunk = String(readBuffer, 0, count, StandardCharsets.UTF_8)
                        val completed = UsbSerialCodec.splitIncomingText(chunk, partialLine)
                        if (completed.isNotEmpty()) {
                            appendIncomingLines(completed, count.toLong())
                        } else {
                            _uiState.update { it.copy(bytesRx = it.bytesRx + count.toLong()) }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Normal cancel / disconnect
            } catch (sec: SecurityException) {
                _uiState.update {
                    it.copy(
                        connectionState = SerialConnectionState.DISCONNECTED,
                        statusSubtitle = "USB permission missing",
                        errorMessage = "USB OTG permission was lost. Tap Connect to grant it again."
                    )
                }
                appendStatusLine("USB permission required.")
            } catch (io: IOException) {
                _uiState.update {
                    it.copy(
                        connectionState = SerialConnectionState.DISCONNECTED,
                        statusSubtitle = "Connection lost",
                        errorMessage = io.message ?: "USB serial connection lost."
                    )
                }
                appendStatusLine("Connection lost: ${io.message ?: "USB error"}")
            } finally {
                runCatching { session?.close() }
                if (activeSession === session) {
                    activeSession = null
                }
            }
        }
    }

    fun disconnect(reason: String? = "Disconnected") {
        readJob?.cancel()
        readJob = null
        activeSession?.close()
        activeSession = null
        _uiState.update {
            it.copy(
                connectionState = if (it.connectionState == SerialConnectionState.NO_USB_HOST) {
                    SerialConnectionState.NO_USB_HOST
                } else {
                    SerialConnectionState.DISCONNECTED
                },
                statusSubtitle = reason ?: "Disconnected"
            )
        }
        if (!reason.isNullOrBlank()) {
            appendStatusLine(reason)
        }
        refreshDevices()
    }

    fun setBaudRate(baud: Int) {
        val currentSession = activeSession
        _uiState.update { it.copy(baudRate = baud) }
        if (currentSession != null) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    currentSession.configure(baud)
                    appendStatusLine("Baud rate changed to $baud")
                } catch (e: IOException) {
                    _uiState.update {
                        it.copy(errorMessage = "Could not switch baud rate to $baud: ${e.message}")
                    }
                }
            }
        }
    }

    fun toggleAutoScroll() {
        _uiState.update { it.copy(autoScroll = !it.autoScroll) }
    }

    fun setLineEnding(ending: SerialLineEnding) {
        _uiState.update { it.copy(lineEnding = ending) }
    }

    fun updateInputText(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun clearTerminal() {
        _uiState.update {
            it.copy(
                lines = emptyList(),
                bytesRx = 0L,
                bytesTx = 0L
            )
        }
    }

    fun sendCommand() {
        val current = _uiState.value
        val session = activeSession
        if (!current.isConnected || session == null) {
            connectOrRequestPermission()
            return
        }
        val payloadText = current.inputText
        val fullText = payloadText + current.lineEnding.suffix
        if (fullText.isEmpty()) return

        _uiState.update { it.copy(inputText = "") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bytes = fullText.toByteArray(StandardCharsets.UTF_8)
                val written = session.write(bytes)
                val displayText = payloadText.ifEmpty { "(enter)" }
                appendLine(
                    TerminalLine(
                        id = nextLineId.getAndIncrement(),
                        timestampMs = System.currentTimeMillis(),
                        text = displayText,
                        isOutgoing = true
                    ),
                    txDelta = written.toLong()
                )
            } catch (e: IOException) {
                handleDeviceDetached(e.message ?: "Failed to send — USB disconnected.")
            }
        }
    }

    fun saveLogToUri(uri: Uri) {
        val exportText = _uiState.value.buildExportLogText()
        if (_uiState.value.lines.isEmpty()) {
            _uiState.update { it.copy(infoMessage = "Terminal log is empty — nothing to save.") }
            return
        }
        saveJob?.cancel()
        _uiState.update { it.copy(isSavingLog = true, saveProgress = 0.1f) }
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val data = exportText.toByteArray(StandardCharsets.UTF_8)
                val out = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Could not open destination file for writing.")
                out.use { stream ->
                    var offset = 0
                    val chunkSize = 16 * 1024
                    while (offset < data.size && isActive) {
                        val len = (data.size - offset).coerceAtMost(chunkSize)
                        stream.write(data, offset, len)
                        offset += len
                        _uiState.update {
                            it.copy(saveProgress = (offset.toFloat() / data.size.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    stream.flush()
                }
                _uiState.update {
                    it.copy(
                        isSavingLog = false,
                        saveProgress = 0f,
                        infoMessage = "Serial log saved."
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(isSavingLog = false, saveProgress = 0f, infoMessage = "Saving log cancelled.")
                }
            } catch (e: IOException) {
                val msg = e.message.orEmpty()
                val friendly = if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                    "Not enough free space to save the log."
                } else {
                    "Could not save serial log: ${msg.ifBlank { "write failed" }}"
                }
                _uiState.update {
                    it.copy(isSavingLog = false, saveProgress = 0f, errorMessage = friendly)
                }
            }
        }
    }

    fun cancelSaveLog() {
        saveJob?.cancel()
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    private fun handleDeviceDetached(message: String = "USB device removed") {
        readJob?.cancel()
        readJob = null
        activeSession?.close()
        activeSession = null
        _uiState.update {
            it.copy(
                connectionState = SerialConnectionState.DISCONNECTED,
                statusSubtitle = message,
                errorMessage = message
            )
        }
        appendStatusLine(message)
        refreshDevices()
    }

    private fun appendIncomingLines(newTexts: List<String>, bytesCount: Long) {
        val now = System.currentTimeMillis()
        _uiState.update { prev ->
            val updated = ArrayList<TerminalLine>(prev.lines.size + newTexts.size)
            updated.addAll(prev.lines)
            for (lineText in newTexts) {
                updated.add(
                    TerminalLine(
                        id = nextLineId.getAndIncrement(),
                        timestampMs = now,
                        text = lineText
                    )
                )
            }
            val trimmed = if (updated.size > MAX_TERMINAL_LINES) {
                updated.subList(updated.size - MAX_TERMINAL_LINES, updated.size)
            } else {
                updated
            }
            prev.copy(
                lines = trimmed,
                bytesRx = prev.bytesRx + bytesCount
            )
        }
    }

    private fun appendStatusLine(message: String) {
        appendLine(
            TerminalLine(
                id = nextLineId.getAndIncrement(),
                timestampMs = System.currentTimeMillis(),
                text = message,
                isStatus = true
            )
        )
    }

    private fun appendLine(entry: TerminalLine, txDelta: Long = 0L) {
        _uiState.update { prev ->
            val updated = (prev.lines + entry).let { list ->
                if (list.size > MAX_TERMINAL_LINES) list.takeLast(MAX_TERMINAL_LINES) else list
            }
            prev.copy(
                lines = updated,
                bytesTx = prev.bytesTx + txDelta
            )
        }
    }

    private fun buildConnectedSubtitle(dev: SerialDeviceSummary, chip: SerialChipFamily): String {
        return "${dev.productTitle} connected by OTG (${chip.label})"
    }

    private fun registerUsbReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            context,
            usbReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiversRegistered = true
    }

    override fun onCleared() {
        readJob?.cancel()
        saveJob?.cancel()
        activeSession?.close()
        activeSession = null
        if (receiversRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiversRegistered = false
        }
        super.onCleared()
    }

    private object UsbSerialConnectionCompat {
        fun extractPermissionGranted(intent: Intent) =
            UsbSerialPortSession.extractPermissionGranted(intent)

        fun extractUsbDevice(intent: Intent) =
            UsbSerialPortSession.extractUsbDevice(intent)
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.deviceinfo.yfrxwb.USB_SERIAL_PERMISSION"
        private const val READ_TIMEOUT_MS = 120
        private const val MAX_TERMINAL_LINES = 5000
    }
}
