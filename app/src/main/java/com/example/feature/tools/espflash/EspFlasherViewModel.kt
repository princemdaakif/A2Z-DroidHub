package com.example.feature.tools.espflash

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tools.serial.SerialDeviceSummary
import com.example.feature.tools.serial.UsbSerialPortSession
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
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class EspFlasherViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val usbManager: UsbManager? =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val _uiState = MutableStateFlow(EspFlasherUiState())
    val uiState: StateFlow<EspFlasherUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    @Volatile
    private var cancelRequested = false
    private var receiversRegistered = false

    private enum class PendingPermissionAction {
        DETECT, FLASH
    }

    private var pendingAction: PendingPermissionAction? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device = UsbSerialPortSession.extractUsbDevice(intent)
                    val granted = UsbSerialPortSession.extractPermissionGranted(intent)
                    refreshUsbDevices()
                    if (granted && device != null) {
                        when (pendingAction) {
                            PendingPermissionAction.FLASH -> startFlashing()
                            else -> detectBoard()
                        }
                    } else {
                        pendingAction = null
                        _uiState.update {
                            it.copy(
                                phase = FlashPhase.ERROR,
                                errorMessage = "USB OTG permission was denied. Tap Detect board and allow access."
                            )
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    refreshUsbDevices()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val detached = UsbSerialPortSession.extractUsbDevice(intent)
                    val activeId = _uiState.value.selectedDevice?.deviceId
                    if (detached == null || activeId == null || detached.deviceId == activeId) {
                        if (_uiState.value.isBusy) {
                            cancelRequested = true
                            activeJob?.cancel()
                            EspFlasherForegroundService.stop(context)
                        }
                        _uiState.update {
                            it.copy(
                                detectedBoard = null,
                                phase = FlashPhase.ERROR,
                                statusHeading = "USB disconnected",
                                statusDetail = "Keep the cable connected",
                                errorMessage = "USB board was unplugged. Reconnect and detect again."
                            )
                        }
                    }
                    refreshUsbDevices()
                }
            }
        }
    }

    init {
        registerUsbReceivers()
        EspFlasherForegroundService.onCancelRequested = { cancelOperation() }
        refreshUsbDevices()
    }

    fun refreshUsbDevices() {
        val supported = UsbSerialPortSession.supportsUsbHost(context) && usbManager != null
        if (!supported || usbManager == null) {
            _uiState.update {
                it.copy(
                    usbHostSupported = false,
                    availableDevices = emptyList(),
                    selectedDevice = null,
                    detectedBoard = null,
                    statusHeading = "USB OTG unsupported",
                    statusDetail = "This phone does not support USB Host (OTG)."
                )
            }
            return
        }
        val found = UsbSerialPortSession.discoverSerialDevices(usbManager)
        _uiState.update { prev ->
            val selected = prev.selectedDevice?.let { sel ->
                found.firstOrNull { it.deviceId == sel.deviceId }
            } ?: found.firstOrNull()
            val boardStillPresent = prev.detectedBoard?.takeIf { board ->
                selected != null && board.usbDevice.deviceId == selected.deviceId
            }
            prev.copy(
                usbHostSupported = true,
                availableDevices = found,
                selectedDevice = selected,
                detectedBoard = boardStillPresent
            )
        }
    }

    fun selectUsbDevice(summary: SerialDeviceSummary) {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                selectedDevice = summary,
                detectedBoard = null,
                phase = FlashPhase.IDLE,
                errorMessage = null
            )
        }
    }

    fun setBaudRate(baud: Int) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(baudRate = baud) }
    }

    fun detectBoard() {
        if (_uiState.value.isBusy) return
        val mgr = usbManager
        if (!UsbSerialPortSession.supportsUsbHost(context) || mgr == null) {
            _uiState.update { it.copy(errorMessage = "This phone does not support USB Host (OTG).") }
            return
        }
        val devices = UsbSerialPortSession.discoverSerialDevices(mgr)
        val target = _uiState.value.selectedDevice?.let { sel ->
            devices.firstOrNull { it.deviceId == sel.deviceId }
        } ?: devices.firstOrNull()

        if (target == null) {
            refreshUsbDevices()
            _uiState.update {
                it.copy(errorMessage = "No USB OTG serial board found. Connect your ESP32 with an OTG cable.")
            }
            return
        }
        val usbDevice = UsbSerialPortSession.resolveUsbDevice(mgr, target) ?: run {
            refreshUsbDevices()
            _uiState.update { it.copy(errorMessage = "USB device could not be opened.") }
            return
        }

        if (!mgr.hasPermission(usbDevice)) {
            pendingAction = PendingPermissionAction.DETECT
            requestUsbPermission(mgr, usbDevice)
            return
        }

        cancelRequested = false
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    selectedDevice = target,
                    phase = FlashPhase.DETECTING,
                    progress = 0.25f,
                    statusHeading = "Detecting chip...",
                    statusDetail = "Syncing with ROM bootloader over OTG",
                    errorMessage = null,
                    verifySummary = null
                )
            }
            var session: UsbSerialPortSession? = null
            try {
                session = UsbSerialPortSession.open(mgr, usbDevice, target.detectedChip, 115200)
                val detected = Esp32FlasherEngine.detectBoard(session, target) { cancelRequested }
                _uiState.update { prev ->
                    val validation = Esp32ProtocolCodec.validateFirmwareImages(prev.images, detected.flashSizeBytes)
                    prev.copy(
                        detectedBoard = detected,
                        phase = FlashPhase.IDLE,
                        progress = 0f,
                        statusHeading = "Ready",
                        statusDetail = "Keep the cable connected",
                        validationError = validation.errorMessage,
                        validationWarning = validation.warnings.firstOrNull(),
                        infoMessage = "${detected.headline} (${detected.flashLabel})"
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(phase = FlashPhase.CANCELLED, progress = 0f, statusHeading = "Cancelled", statusDetail = "Keep the cable connected")
                }
            } catch (_: InterruptedException) {
                _uiState.update {
                    it.copy(phase = FlashPhase.CANCELLED, progress = 0f, statusHeading = "Cancelled", statusDetail = "Keep the cable connected")
                }
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        detectedBoard = null,
                        phase = FlashPhase.ERROR,
                        progress = 0f,
                        statusHeading = "Detection failed",
                        statusDetail = e.message ?: "Board did not respond",
                        errorMessage = e.message ?: "Could not detect ESP32 chip. Hold BOOT and retry."
                    )
                }
            } finally {
                runCatching { session?.close() }
            }
        }
    }

    fun addOrReplacePrimaryBin(uri: Uri, replaceIndex: Int? = null) {
        if (_uiState.value.isBusy) return
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val info = readFileMeta(uri) ?: run {
                _uiState.update { it.copy(errorMessage = "Could not read selected .bin file.") }
                return@launch
            }
            if (!info.first.lowercase().endsWith(".bin")) {
                _uiState.update { it.copy(infoMessage = "Selected ${info.first} — verify it is a valid ESP32 firmware .bin.") }
            }
            val currentChip = _uiState.value.detectedBoard?.chip
            val suggestedAddr = Esp32ProtocolCodec.suggestDefaultAddressForFile(info.first, currentChip)
            val newEntry = FirmwareImageEntry(
                id = UUID.randomUUID().toString(),
                uriString = uri.toString(),
                fileName = info.first,
                sizeBytes = info.second,
                addressLong = suggestedAddr
            )
            _uiState.update { prev ->
                val list = prev.images.toMutableList()
                if (replaceIndex != null && replaceIndex in list.indices) {
                    val keptAddress = list[replaceIndex].addressLong
                    list[replaceIndex] = newEntry.copy(addressLong = keptAddress)
                } else {
                    list.add(newEntry)
                }
                val validation = Esp32ProtocolCodec.validateFirmwareImages(list, prev.detectedBoard?.flashSizeBytes)
                prev.copy(
                    images = list,
                    validationError = validation.errorMessage,
                    validationWarning = validation.warnings.firstOrNull(),
                    errorMessage = validation.errorMessage ?: prev.errorMessage
                )
            }
        }
    }

    fun updateImageAddress(imageId: String, rawAddress: String): Boolean {
        if (_uiState.value.isBusy) return false
        val parsed = Esp32ProtocolCodec.parseHexAddress(rawAddress) ?: return false
        _uiState.update { prev ->
            val list = prev.images.map { img ->
                if (img.id == imageId) img.copy(addressLong = parsed) else img
            }
            val validation = Esp32ProtocolCodec.validateFirmwareImages(list, prev.detectedBoard?.flashSizeBytes)
            prev.copy(
                images = list,
                validationError = validation.errorMessage,
                validationWarning = validation.warnings.firstOrNull()
            )
        }
        return true
    }

    fun removeImage(imageId: String) {
        if (_uiState.value.isBusy) return
        _uiState.update { prev ->
            val list = prev.images.filterNot { it.id == imageId }
            val validation = Esp32ProtocolCodec.validateFirmwareImages(list, prev.detectedBoard?.flashSizeBytes)
            prev.copy(
                images = list,
                validationError = if (list.isEmpty()) null else validation.errorMessage,
                validationWarning = validation.warnings.firstOrNull()
            )
        }
    }

    fun startFlashing() {
        val current = _uiState.value
        if (current.isBusy) return

        val board = current.detectedBoard ?: run {
            detectBoard()
            return
        }
        val validation = Esp32ProtocolCodec.validateFirmwareImages(current.images, board.flashSizeBytes)
        if (!validation.isValid) {
            _uiState.update {
                it.copy(
                    validationError = validation.errorMessage,
                    errorMessage = validation.errorMessage
                )
            }
            return
        }

        val mgr = usbManager ?: return
        val usbDevice = UsbSerialPortSession.resolveUsbDevice(mgr, board.usbDevice) ?: run {
            refreshUsbDevices()
            _uiState.update { it.copy(errorMessage = "ESP32 board is disconnected.") }
            return
        }
        if (!mgr.hasPermission(usbDevice)) {
            pendingAction = PendingPermissionAction.FLASH
            requestUsbPermission(mgr, usbDevice)
            return
        }

        cancelRequested = false
        val baud = current.baudRate
        val imageList = current.images.sortedBy { it.addressLong }

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            var session: UsbSerialPortSession? = null
            try {
                _uiState.update {
                    it.copy(
                        phase = FlashPhase.FLASHING,
                        progress = 0.01f,
                        statusHeading = "Reading firmware files...",
                        statusDetail = "Keep the cable connected",
                        errorMessage = null,
                        verifySummary = null
                    )
                }

                // Load firmware payloads from SAF URIs off main thread & re-check total fit
                val payloads = imageList.map { img ->
                    if (cancelRequested) throw CancellationException()
                    val data = context.contentResolver.openInputStream(Uri.parse(img.uriString))?.use { it.readBytes() }
                        ?: throw IOException("Could not open ${img.fileName}. Pick the file again.")
                    if (data.isEmpty()) {
                        throw IOException("${img.fileName} is empty.")
                    }
                    if (board.flashSizeBytes != null && img.addressLong + data.size.toLong() > board.flashSizeBytes) {
                        throw IOException("${img.fileName} exceeds detected ${board.flashLabel}.")
                    }
                    Esp32FlasherEngine.FlashImagePayload(
                        fileName = img.fileName,
                        address = img.addressLong,
                        data = data,
                        md5Hex = Esp32FlasherEngine.md5Hex(data)
                    )
                }

                EspFlasherForegroundService.updateProgress(
                    context,
                    "Flashing ${board.chip.displayName}",
                    "Preparing USB OTG connection...",
                    2
                )

                session = UsbSerialPortSession.open(mgr, usbDevice, board.usbDevice.detectedChip, 115200)
                val outcome = Esp32FlasherEngine.flashImages(
                    session = session,
                    board = board,
                    images = payloads,
                    targetBaudRate = baud,
                    onProgress = { phase, frac, heading, detail ->
                        val pct = (frac * 100f).toInt().coerceIn(0, 100)
                        _uiState.update {
                            it.copy(
                                phase = phase,
                                progress = frac,
                                statusHeading = heading,
                                statusDetail = detail
                            )
                        }
                        EspFlasherForegroundService.updateProgress(
                            context,
                            heading,
                            detail,
                            pct
                        )
                    },
                    isCancelled = { cancelRequested }
                )

                _uiState.update {
                    it.copy(
                        phase = FlashPhase.DONE,
                        progress = 1f,
                        statusHeading = "Flashing complete",
                        statusDetail = outcome.summary,
                        verifySummary = outcome.summary,
                        infoMessage = outcome.summary
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        phase = FlashPhase.CANCELLED,
                        progress = 0f,
                        statusHeading = "Flashing cancelled",
                        statusDetail = "Reconnect or retry flashing when ready."
                    )
                }
            } catch (_: InterruptedException) {
                _uiState.update {
                    it.copy(
                        phase = FlashPhase.CANCELLED,
                        progress = 0f,
                        statusHeading = "Flashing cancelled",
                        statusDetail = "Reconnect or retry flashing when ready."
                    )
                }
            } catch (e: SecurityException) {
                _uiState.update {
                    it.copy(
                        phase = FlashPhase.ERROR,
                        progress = 0f,
                        statusHeading = "Permission denied",
                        statusDetail = "Grant USB OTG permission and try again.",
                        errorMessage = "USB OTG permission was denied."
                    )
                }
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        phase = FlashPhase.ERROR,
                        progress = 0f,
                        statusHeading = "Flashing failed",
                        statusDetail = e.message ?: "Unexpected error",
                        errorMessage = e.message ?: "Flashing failed."
                    )
                }
            } finally {
                runCatching { session?.close() }
                EspFlasherForegroundService.stop(context)
            }
        }
    }

    fun cancelOperation() {
        if (!_uiState.value.isBusy) return
        cancelRequested = true
        activeJob?.cancel()
        EspFlasherForegroundService.stop(context)
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    private fun readFileMeta(uri: Uri): Pair<String, Long>? {
        return try {
            var name = "firmware.bin"
            var size = 0L
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
            if (size <= 0L) {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0L) size = afd.length
                }
            }
            name to size.coerceAtLeast(0L)
        } catch (_: Throwable) {
            null
        }
    }

    private fun requestUsbPermission(mgr: UsbManager, device: UsbDevice) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(
            context,
            1,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            flags
        )
        mgr.requestPermission(device, pi)
    }

    private fun registerUsbReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, usbReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiversRegistered = true
    }

    override fun onCleared() {
        cancelRequested = true
        activeJob?.cancel()
        EspFlasherForegroundService.onCancelRequested = null
        EspFlasherForegroundService.stop(context)
        if (receiversRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiversRegistered = false
        }
        super.onCleared()
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.deviceinfo.yfrxwb.ESP32_USB_PERMISSION"
    }
}
