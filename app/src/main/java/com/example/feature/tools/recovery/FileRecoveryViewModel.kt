package com.example.feature.tools.recovery

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tools.multiboot.LowSpaceException
import com.example.feature.tools.multiboot.OperationCancelledException
import com.example.feature.tools.multiboot.UsbBotBlockDevice
import com.example.feature.tools.multiboot.UsbDisconnectedException
import com.example.feature.tools.multiboot.UsbMassStorageDetector
import com.example.feature.tools.multiboot.UsbPermissionDeniedException
import com.example.feature.tools.multiboot.formatBinarySize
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
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class FileRecoveryViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val usbManager: UsbManager? = appContext.getSystemService(UsbManager::class.java)

    private val _uiState = MutableStateFlow(FileRecoveryUiState())
    val uiState: StateFlow<FileRecoveryUiState> = _uiState.asStateFlow()

    private var activeBlockDevice: UsbBotBlockDevice? = null
    private var activeJob: Job? = null
    private val cancelFlag = AtomicBoolean(false)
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
                        inspectUsbDrive(device)
                    } else {
                        _uiState.update {
                            it.copy(errorMessage = "USB permission was denied. Tap Allow and accept Android's popup.")
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> refreshUsbDevices()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val current = _uiState.value.drive
                    if (device == null || current == null || device.deviceName == current.deviceName) {
                        val wasBusy = _uiState.value.isBusy
                        cancelOperation(silent = true)
                        closeActiveDevice()
                        _uiState.update {
                            it.copy(
                                drive = null,
                                foundFiles = emptyList(),
                                phase = RecoveryPhase.IDLE,
                                errorMessage = if (wasBusy) {
                                    "USB drive was removed while active. Stopped safely without touching phone files."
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
        FileRecoveryForegroundService.onCancelRequested = { cancelOperation() }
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
        FileRecoveryForegroundService.onCancelRequested = null
        cancelOperation(silent = true)
        closeActiveDevice()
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
        val list = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
        if (list.isEmpty()) {
            closeActiveDevice()
            _uiState.update { it.copy(drive = null, foundFiles = emptyList()) }
            return
        }
        val dev = list.first()
        if (manager.hasPermission(dev)) {
            inspectUsbDrive(dev)
        } else {
            _uiState.update {
                it.copy(
                    drive = RecoveryUsbDriveInfo(
                        deviceName = dev.deviceName,
                        displayName = UsbMassStorageDetector.friendlyDeviceName(dev),
                        vendorId = dev.vendorId,
                        productId = dev.productId,
                        sectorSize = 512,
                        sectorCount = 0L,
                        totalBytes = 0L,
                        hasPermission = false
                    )
                )
            }
        }
    }

    fun requestUsbPermission() {
        val manager = usbManager ?: return
        val dev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager).firstOrNull() ?: run {
            _uiState.update { it.copy(errorMessage = "No USB drive found. Plug in a pendrive or card reader over OTG.") }
            return
        }
        if (manager.hasPermission(dev)) {
            inspectUsbDrive(dev)
            return
        }
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        val pi = PendingIntent.getBroadcast(appContext, 7720, intent, flags)
        manager.requestPermission(dev, pi)
    }

    private fun inspectUsbDrive(device: UsbDevice) {
        if (activeJob?.isActive == true) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bot = openOrReuseDevice(device)
                val total = bot.sectorCount * bot.sectorSize.toLong()
                val volIds = runCatching { FileRecoveryEngine.extractVolumeSerialIds(bot) }.getOrDefault(emptySet())
                _uiState.update {
                    it.copy(
                        drive = RecoveryUsbDriveInfo(
                            deviceName = device.deviceName,
                            displayName = bot.displayName,
                            vendorId = device.vendorId,
                            productId = device.productId,
                            sectorSize = bot.sectorSize,
                            sectorCount = bot.sectorCount,
                            totalBytes = total,
                            volumeSerialIds = volIds,
                            hasPermission = true
                        ),
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                closeActiveDevice()
                _uiState.update {
                    it.copy(
                        drive = null,
                        errorMessage = e.message ?: "Could not inspect USB drive"
                    )
                }
            }
        }
    }

    private fun openOrReuseDevice(usbDevice: UsbDevice): UsbBotBlockDevice {
        val existing = activeBlockDevice
        if (existing != null && existing.usbDevice.deviceName == usbDevice.deviceName && existing.isConnected) {
            return existing
        }
        closeActiveDevice()
        val manager = usbManager ?: throw UsbDisconnectedException("USB Host unsupported")
        val endpoints = UsbMassStorageDetector.findBotEndpoints(usbDevice)
            ?: throw UsbDisconnectedException("Unsupported USB drive interface (requires USB Mass Storage BOT).")
        val bot = UsbBotBlockDevice(manager, usbDevice, endpoints)
        bot.open()
        activeBlockDevice = bot
        return bot
    }

    private fun closeActiveDevice() {
        runCatching { activeBlockDevice?.close() }
        activeBlockDevice = null
    }

    fun selectCategory(category: RecoveryCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun toggleItemSelected(itemId: String) {
        if (_uiState.value.isBusy) return
        _uiState.update { st ->
            st.copy(
                foundFiles = st.foundFiles.map { item ->
                    if (item.id == itemId) item.copy(selected = !item.selected) else item
                }
            )
        }
    }

    fun setAllFilteredSelected(selected: Boolean) {
        if (_uiState.value.isBusy) return
        _uiState.update { st ->
            val targetCat = st.selectedCategory
            st.copy(
                foundFiles = st.foundFiles.map { item ->
                    if (targetCat == RecoveryCategory.ALL || item.category == targetCat) {
                        item.copy(selected = selected)
                    } else item
                }
            )
        }
    }

    fun startScan() {
        if (activeJob?.isActive == true) return
        val drive = _uiState.value.drive ?: run {
            _uiState.update { it.copy(errorMessage = "Connect a USB drive or card reader over OTG first.") }
            return
        }
        if (!drive.hasPermission || drive.totalBytes <= 0L) {
            requestUsbPermission()
            return
        }

        cancelFlag.set(false)
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            var lastNotifyMs = 0L
            try {
                _uiState.update {
                    it.copy(
                        phase = RecoveryPhase.SCANNING,
                        foundFiles = emptyList(),
                        scannedBytes = 0L,
                        totalScanBytes = drive.totalBytes,
                        lastSaveSummary = null,
                        errorMessage = null,
                        infoMessage = null
                    )
                }

                val manager = usbManager ?: throw UsbDisconnectedException()
                val usbDev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
                    .firstOrNull { it.deviceName == drive.deviceName }
                    ?: throw UsbDisconnectedException()
                val bot = openOrReuseDevice(usbDev)

                val allItems = FileRecoveryEngine.scanDrive(
                    rawDevice = bot,
                    cancelFlag = cancelFlag,
                    onFileFound = { newItem ->
                        _uiState.update { st ->
                            st.copy(foundFiles = st.foundFiles + newItem)
                        }
                    },
                    onProgress = { progress ->
                        _uiState.update { st ->
                            st.copy(
                                scannedBytes = progress.scannedBytes,
                                totalScanBytes = progress.totalBytes
                            )
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= 450L) {
                            lastNotifyMs = now
                            val frac = if (progress.totalBytes > 0L) {
                                progress.scannedBytes.toFloat() / progress.totalBytes.toFloat()
                            } else 0f
                            FileRecoveryForegroundService.updateProgress(
                                context = appContext,
                                title = "Scanning USB (read-only)",
                                detail = "${formatBinarySize(progress.scannedBytes)} / ${formatBinarySize(progress.totalBytes)} • ${progress.foundCount} found",
                                progressFraction = frac
                            )
                        }
                    }
                )

                FileRecoveryForegroundService.finish(
                    appContext,
                    title = "USB scan complete",
                    body = if (allItems.isEmpty()) {
                        "No recoverable photos, videos, or documents were found."
                    } else {
                        "Found ${allItems.size} recoverable file(s). Pick a different folder to save them."
                    }
                )
                _uiState.update {
                    it.copy(
                        phase = RecoveryPhase.DONE,
                        foundFiles = allItems,
                        scannedBytes = it.totalScanBytes,
                        infoMessage = if (allItems.isEmpty()) {
                            "Scan finished: no recoverable photos, videos, or documents found."
                        } else {
                            "Found ${allItems.size} recoverable file(s). Choose a destination folder on another drive."
                        }
                    )
                }
            } catch (e: Throwable) {
                handleError("Scan failed", e)
            }
        }
    }

    fun onDestinationFolderPicked(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val check = DestinationSafetyChecker.inspectDestination(appContext, treeUri, _uiState.value.drive)
            if (check.isSameAsSourceDrive) {
                _uiState.update {
                    it.copy(
                        destination = null,
                        errorMessage = check.blockReason ?: "Cannot save onto the source USB drive."
                    )
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    destination = RecoveryDestinationInfo(
                        treeUri = treeUri,
                        displayName = check.displayName,
                        availableBytes = check.availableBytes
                    ),
                    errorMessage = null,
                    infoMessage = "Save folder: ${check.displayName}" +
                        if (check.availableBytes != null) " (${formatBinarySize(check.availableBytes)} free)" else ""
                )
            }
        }
    }

    fun saveSelectedToDestination() {
        if (activeJob?.isActive == true) return
        val st = _uiState.value
        val drive = st.drive ?: run {
            _uiState.update { it.copy(errorMessage = "Source USB drive is not connected.") }
            return
        }
        val dest = st.destination ?: run {
            _uiState.update { it.copy(errorMessage = "Choose a destination folder on another drive first.") }
            return
        }
        val selected = st.selectedFiles
        if (selected.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least one file to recover.") }
            return
        }

        cancelFlag.set(false)
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            var lastNotifyMs = 0L
            try {
                // Re-verify destination is not source drive & check live free space
                val safety = DestinationSafetyChecker.inspectDestination(appContext, dest.treeUri, drive)
                if (safety.isSameAsSourceDrive) {
                    throw SameDriveForbiddenException(safety.blockReason ?: "Destination cannot be the source drive.")
                }

                val totalNeeded = selected.sumOf { it.sizeBytes }
                if (safety.availableBytes != null && totalNeeded > safety.availableBytes) {
                    throw LowSpaceException(totalNeeded, safety.availableBytes)
                }

                val rootDoc = DocumentFile.fromTreeUri(appContext, dest.treeUri)
                    ?: throw IOException("Cannot access selected destination folder.")
                val recoveryFolder = rootDoc.findFile("DroidHub_Recovered")
                    ?.takeIf { it.isDirectory }
                    ?: rootDoc.createDirectory("DroidHub_Recovered")
                    ?: rootDoc

                _uiState.update {
                    it.copy(
                        phase = RecoveryPhase.SAVING,
                        savedFilesDone = 0,
                        totalFilesToSave = selected.size,
                        savedBytesDone = 0L,
                        totalBytesToSave = totalNeeded,
                        errorMessage = null,
                        infoMessage = null
                    )
                }

                val manager = usbManager ?: throw UsbDisconnectedException()
                val usbDev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
                    .firstOrNull { it.deviceName == drive.deviceName }
                    ?: throw UsbDisconnectedException()
                val bot = openOrReuseDevice(usbDev)

                val summary = FileRecoveryEngine.recoverSelectedFiles(
                    rawDevice = bot,
                    items = selected,
                    availableDestBytes = safety.availableBytes,
                    isDestinationSameAsSource = {
                        DestinationSafetyChecker.inspectDestination(appContext, dest.treeUri, drive).isSameAsSourceDrive
                    },
                    cancelFlag = cancelFlag,
                    outputOpener = { item ->
                        val doc = createUniqueFile(recoveryFolder, item.fileType.mimeType, item.name)
                        appContext.contentResolver.openOutputStream(doc.uri)
                            ?: throw IOException("Could not create ${item.name} in destination folder.")
                    },
                    onProgress = { progress ->
                        _uiState.update { cur ->
                            cur.copy(
                                savedFilesDone = progress.filesDone,
                                totalFilesToSave = progress.totalFiles,
                                savedBytesDone = progress.bytesDone,
                                totalBytesToSave = progress.totalBytes
                            )
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= 400L) {
                            lastNotifyMs = now
                            val frac = if (progress.totalBytes > 0L) {
                                progress.bytesDone.toFloat() / progress.totalBytes.toFloat()
                            } else 0f
                            FileRecoveryForegroundService.updateProgress(
                                context = appContext,
                                title = "Saving recovered files (${progress.filesDone}/${progress.totalFiles})",
                                detail = "${progress.currentFileName} • ${formatBinarySize(progress.bytesDone)} / ${formatBinarySize(progress.totalBytes)}",
                                progressFraction = frac
                            )
                        }
                    }
                ).copy(destinationName = safety.displayName)

                FileRecoveryForegroundService.finish(
                    appContext,
                    title = "Recovery saved",
                    body = "Saved ${summary.savedCount} file(s) (${formatBinarySize(summary.bytesWritten)}) to ${summary.destinationName}."
                )
                _uiState.update {
                    it.copy(
                        phase = RecoveryPhase.DONE,
                        savedFilesDone = summary.savedCount,
                        lastSaveSummary = summary,
                        destination = dest.copy(
                            displayName = safety.displayName,
                            availableBytes = DestinationSafetyChecker.queryTreeFreeBytes(appContext, dest.treeUri)
                        ),
                        infoMessage = "Saved ${summary.savedCount} file(s) to ${summary.destinationName}."
                    )
                }
            } catch (e: Throwable) {
                handleError("Save failed", e)
            }
        }
    }

    private fun createUniqueFile(parent: DocumentFile, mimeType: String, desiredName: String): DocumentFile {
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        var candidate = desiredName
        var attempt = 1
        while (parent.findFile(candidate) != null && attempt < 500) {
            candidate = if (ext.isNotEmpty()) "${base}_$attempt.$ext" else "${base}_$attempt"
            attempt++
        }
        return parent.createFile(mimeType, candidate)
            ?: throw IOException("Could not create $candidate in destination folder.")
    }

    private fun handleError(prefix: String, e: Throwable) {
        if (e is CancellationException || e is OperationCancelledException) {
            FileRecoveryForegroundService.finish(appContext)
            _uiState.update {
                it.copy(phase = RecoveryPhase.IDLE, infoMessage = "Cancelled.")
            }
            return
        }
        val msg = when (e) {
            is SameDriveForbiddenException -> e.message ?: "Save destination cannot be the source USB drive."
            is LowSpaceException -> e.message ?: "Not enough free space on the destination drive."
            is UsbDisconnectedException -> e.message ?: "USB drive was removed."
            is UsbPermissionDeniedException -> e.message ?: "USB permission was denied."
            is IOException -> {
                val raw = e.message.orEmpty()
                if (raw.contains("EFBIG", ignoreCase = true) || raw.contains("too large", ignoreCase = true)) {
                    "A recovered video exceeded FAT32's 4 GB file limit. Save to phone storage or an exFAT drive."
                } else {
                    "$prefix: $raw"
                }
            }
            else -> e.message ?: prefix
        }
        FileRecoveryForegroundService.finish(appContext, prefix, msg, isError = true)
        _uiState.update {
            it.copy(phase = RecoveryPhase.IDLE, errorMessage = msg)
        }
    }

    fun cancelOperation(silent: Boolean = false) {
        cancelFlag.set(true)
        activeJob?.cancel()
        activeJob = null
        FileRecoveryForegroundService.finish(appContext)
        _uiState.update {
            it.copy(
                phase = RecoveryPhase.IDLE,
                infoMessage = if (silent) it.infoMessage else "Cancelled."
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.deviceinfo.yfrxwb.FILE_RECOVERY_USB_PERMISSION"
    }
}
