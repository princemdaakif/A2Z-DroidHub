package com.example.feature.tools.usbcloner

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
import android.system.Os
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tools.multiboot.LowSpaceException
import com.example.feature.tools.multiboot.OperationCancelledException
import com.example.feature.tools.multiboot.ReadOnlyDriveException
import com.example.feature.tools.multiboot.UsbBotBlockDevice
import com.example.feature.tools.multiboot.UsbDisconnectedException
import com.example.feature.tools.multiboot.UsbMassStorageDetector
import com.example.feature.tools.multiboot.UsbPermissionDeniedException
import com.example.feature.tools.multiboot.VerificationFailedException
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
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class UsbClonerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val usbManager: UsbManager? = appContext.getSystemService(UsbManager::class.java)

    private val _uiState = MutableStateFlow(UsbClonerUiState())
    val uiState: StateFlow<UsbClonerUiState> = _uiState.asStateFlow()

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
                            it.copy(errorMessage = "USB permission was denied. Tap Allow USB access and accept Android's prompt.")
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
                                pendingRestoreConfirmation = false,
                                phase = UsbClonerPhase.IDLE,
                                errorMessage = if (wasBusy) {
                                    "USB drive was removed during operation. Operation stopped safely."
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
        UsbClonerForegroundService.onCancelRequested = { cancelOperation() }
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
        UsbClonerForegroundService.onCancelRequested = null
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
            _uiState.update { it.copy(errorMessage = "This device does not support USB OTG host mode.") }
            return
        }
        val list = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
        if (list.isEmpty()) {
            closeActiveDevice()
            _uiState.update {
                it.copy(
                    drive = null,
                    pendingRestoreConfirmation = false
                )
            }
            return
        }
        val dev = list.first()
        if (manager.hasPermission(dev)) {
            inspectUsbDrive(dev)
        } else {
            _uiState.update {
                it.copy(
                    drive = ClonerUsbDriveInfo(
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
        val pi = PendingIntent.getBroadcast(appContext, 7520, intent, flags)
        manager.requestPermission(dev, pi)
    }

    private fun inspectUsbDrive(device: UsbDevice) {
        if (activeJob?.isActive == true) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bot = openOrReuseDevice(device)
                val total = bot.sectorCount * bot.sectorSize.toLong()
                _uiState.update {
                    it.copy(
                        drive = ClonerUsbDriveInfo(
                            deviceName = device.deviceName,
                            displayName = bot.displayName,
                            vendorId = device.vendorId,
                            productId = device.productId,
                            sectorSize = bot.sectorSize,
                            sectorCount = bot.sectorCount,
                            totalBytes = total,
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

    fun selectMode(mode: UsbClonerMode) {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                mode = mode,
                pendingRestoreConfirmation = false,
                errorMessage = null
            )
        }
    }

    fun setVerifyAfterTransfer(verify: Boolean) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(verifyAfterTransfer = verify) }
    }

    fun onRestoreImagePicked(uri: Uri) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(Dispatchers.IO) {
            val (name, size) = queryUriNameAndSize(uri)
            if (size <= 0L) {
                _uiState.update {
                    it.copy(
                        selectedRestoreImage = null,
                        errorMessage = "Selected image file has 0 bytes or unreadable size."
                    )
                }
                return@launch
            }
            val drive = _uiState.value.drive
            if (drive != null && drive.totalBytes > 0L && size > drive.totalBytes) {
                _uiState.update {
                    it.copy(
                        selectedRestoreImage = SelectedImageFile(uri, name, size),
                        errorMessage = "Image (${formatBinarySize(size)}) does not fit on ${drive.displayName} (${drive.sizeText})."
                    )
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    selectedRestoreImage = SelectedImageFile(uri, name, size),
                    errorMessage = null
                )
            }
        }
    }

    fun requestRestoreConfirmation() {
        val st = _uiState.value
        val drive = st.drive
        val img = st.selectedRestoreImage
        if (drive == null || !drive.hasPermission || drive.totalBytes <= 0L) {
            _uiState.update { it.copy(errorMessage = "Connect and allow a USB drive first.") }
            return
        }
        if (img == null) {
            _uiState.update { it.copy(errorMessage = "Choose a .img backup file first.") }
            return
        }
        if (img.sizeBytes > drive.totalBytes) {
            _uiState.update {
                it.copy(
                    errorMessage = "Image (${img.sizeText}) is larger than target drive ${drive.displayName} (${drive.sizeText})."
                )
            }
            return
        }
        _uiState.update { it.copy(pendingRestoreConfirmation = true, errorMessage = null) }
    }

    fun dismissRestoreConfirmation() {
        _uiState.update { it.copy(pendingRestoreConfirmation = false) }
    }

    fun startBackupToUri(destUri: Uri) {
        if (activeJob?.isActive == true) return
        val drive = _uiState.value.drive ?: run {
            _uiState.update { it.copy(errorMessage = "Connect a USB drive first.") }
            return
        }
        if (!drive.hasPermission || drive.totalBytes <= 0L) {
            requestUsbPermission()
            return
        }
        val verify = _uiState.value.verifyAfterTransfer
        cancelFlag.set(false)

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            var lastNotifyMs = 0L
            try {
                _uiState.update {
                    it.copy(
                        phase = UsbClonerPhase.CHECKING,
                        bytesDone = 0L,
                        totalBytes = drive.totalBytes,
                        speedMBps = 0.0,
                        etaSeconds = 0L,
                        lastResult = null,
                        errorMessage = null,
                        infoMessage = null
                    )
                }
                val manager = usbManager ?: throw UsbDisconnectedException()
                val usbDev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
                    .firstOrNull { it.deviceName == drive.deviceName }
                    ?: throw UsbDisconnectedException()
                val bot = openOrReuseDevice(usbDev)

                val pfd = appContext.contentResolver.openFileDescriptor(destUri, "rwt")
                    ?: appContext.contentResolver.openFileDescriptor(destUri, "rw")
                    ?: throw IOException("Could not open destination file for writing.")

                val availBytes = runCatching {
                    val stat = Os.fstatvfs(pfd.fileDescriptor)
                    stat.f_bavail * stat.f_frsize
                }.getOrNull()

                val result = pfd.use { descriptor ->
                    FileOutputStream(descriptor.fileDescriptor).use { outStream ->
                        UsbClonerEngine.backupDriveToImage(
                            device = bot,
                            output = outStream,
                            availableDestBytes = availBytes,
                            verifyAfterBackup = verify,
                            verifyInputOpener = {
                                appContext.contentResolver.openInputStream(destUri)
                                    ?: throw IOException("Cannot reopen backup image for verification")
                            },
                            cancelFlag = cancelFlag
                        ) { progress ->
                            _uiState.update {
                                it.copy(
                                    phase = progress.phase,
                                    bytesDone = progress.bytesDone,
                                    totalBytes = progress.totalBytes,
                                    speedMBps = progress.speedMBps,
                                    etaSeconds = progress.etaSeconds
                                )
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyMs >= 450L) {
                                lastNotifyMs = now
                                val pct = if (progress.totalBytes > 0L) {
                                    progress.bytesDone.toFloat() / progress.totalBytes.toFloat()
                                } else 0f
                                UsbClonerForegroundService.updateProgress(
                                    context = appContext,
                                    title = progress.phase.label,
                                    detail = "${formatBinarySize(progress.bytesDone)} / ${formatBinarySize(progress.totalBytes)}",
                                    progressFraction = pct
                                )
                            }
                        }
                    }
                }

                UsbClonerForegroundService.finish(
                    appContext,
                    title = "USB backup finished",
                    body = "${result.driveName} (${formatBinarySize(result.bytesProcessed)})" +
                        if (result.verified) " verified cleanly." else " saved."
                )
                _uiState.update {
                    it.copy(
                        phase = UsbClonerPhase.DONE,
                        lastResult = result,
                        infoMessage = if (result.verified) "Drive backed up and SHA-256 verified." else "Drive backup saved."
                    )
                }
            } catch (e: Throwable) {
                handleCloneError("Backup failed", e)
            }
        }
    }

    fun confirmAndStartRestore() {
        val st = _uiState.value
        val drive = st.drive ?: return
        val image = st.selectedRestoreImage ?: return
        _uiState.update { it.copy(pendingRestoreConfirmation = false) }
        if (activeJob?.isActive == true) return

        val verify = st.verifyAfterTransfer
        cancelFlag.set(false)

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            var lastNotifyMs = 0L
            try {
                _uiState.update {
                    it.copy(
                        phase = UsbClonerPhase.CHECKING,
                        bytesDone = 0L,
                        totalBytes = image.sizeBytes,
                        speedMBps = 0.0,
                        etaSeconds = 0L,
                        lastResult = null,
                        errorMessage = null,
                        infoMessage = null
                    )
                }
                val manager = usbManager ?: throw UsbDisconnectedException()
                val usbDev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
                    .firstOrNull { it.deviceName == drive.deviceName }
                    ?: throw UsbDisconnectedException()
                val bot = openOrReuseDevice(usbDev)

                val input = appContext.contentResolver.openInputStream(image.uri)
                    ?: throw IOException("Could not open selected image file.")

                val result = input.use { inStream ->
                    UsbClonerEngine.restoreImageToDrive(
                        device = bot,
                        imageInput = inStream,
                        imageSizeBytes = image.sizeBytes,
                        verifyAfterRestore = verify,
                        cancelFlag = cancelFlag
                    ) { progress ->
                        _uiState.update {
                            it.copy(
                                phase = progress.phase,
                                bytesDone = progress.bytesDone,
                                totalBytes = progress.totalBytes,
                                speedMBps = progress.speedMBps,
                                etaSeconds = progress.etaSeconds
                            )
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= 450L) {
                            lastNotifyMs = now
                            val pct = if (progress.totalBytes > 0L) {
                                progress.bytesDone.toFloat() / progress.totalBytes.toFloat()
                            } else 0f
                            UsbClonerForegroundService.updateProgress(
                                context = appContext,
                                title = progress.phase.label,
                                detail = "${formatBinarySize(progress.bytesDone)} / ${formatBinarySize(progress.totalBytes)}",
                                progressFraction = pct
                            )
                        }
                    }
                }

                UsbClonerForegroundService.finish(
                    appContext,
                    title = "USB restore finished",
                    body = "Restored ${formatBinarySize(result.bytesProcessed)} to ${result.driveName}" +
                        if (result.verified) " and verified SHA-256." else "."
                )
                _uiState.update {
                    it.copy(
                        phase = UsbClonerPhase.DONE,
                        lastResult = result,
                        infoMessage = if (result.verified) "Image restored and SHA-256 verified." else "Image restored to USB drive."
                    )
                }
            } catch (e: Throwable) {
                handleCloneError("Restore failed", e)
            }
        }
    }

    private fun handleCloneError(prefix: String, e: Throwable) {
        if (e is CancellationException || e is OperationCancelledException) {
            UsbClonerForegroundService.finish(appContext)
            _uiState.update {
                it.copy(
                    phase = UsbClonerPhase.IDLE,
                    infoMessage = "Cancelled."
                )
            }
            return
        }
        val msg = when (e) {
            is LowSpaceException -> e.message ?: "Not enough free storage space."
            is UsbDisconnectedException -> e.message ?: "USB drive was removed."
            is UsbPermissionDeniedException -> e.message ?: "USB permission denied."
            is ReadOnlyDriveException -> e.message ?: "USB drive is write-protected."
            is VerificationFailedException -> e.message ?: "SHA-256 verification failed."
            is IOException -> {
                val raw = e.message.orEmpty()
                if (raw.contains("EFBIG", ignoreCase = true) || raw.contains("too large", ignoreCase = true)) {
                    "Destination reached FAT32's 4 GB single-file limit. Save to phone storage or an exFAT drive."
                } else {
                    "$prefix: $raw"
                }
            }
            else -> e.message ?: prefix
        }
        UsbClonerForegroundService.finish(appContext, prefix, msg, isError = true)
        _uiState.update {
            it.copy(
                phase = UsbClonerPhase.IDLE,
                errorMessage = msg
            )
        }
    }

    fun cancelOperation(silent: Boolean = false) {
        cancelFlag.set(true)
        activeJob?.cancel()
        activeJob = null
        UsbClonerForegroundService.finish(appContext)
        _uiState.update {
            it.copy(
                phase = UsbClonerPhase.IDLE,
                infoMessage = if (silent) it.infoMessage else "Cancelled."
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    private suspend fun queryUriNameAndSize(uri: Uri): Pair<String, Long> = withContext(Dispatchers.IO) {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "usb_backup.img"
        var size = -1L
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) cursor.getString(nIdx)?.let { name = it }
                    if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
                }
            }
        }
        if (size <= 0L) {
            runCatching {
                appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    if (pfd.statSize > 0L) size = pfd.statSize
                }
            }
        }
        name to size
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.deviceinfo.yfrxwb.USB_CLONER_PERMISSION"
    }
}
