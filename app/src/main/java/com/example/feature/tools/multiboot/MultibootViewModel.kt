package com.example.feature.tools.multiboot

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class MultibootViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val usbManager: UsbManager? = appContext.getSystemService(UsbManager::class.java)
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val ventoyClient = VentoyReleaseClient(
        httpClient = httpClient,
        cacheDir = File(appContext.cacheDir, "multiboot_ventoy")
    )
    private val isoCatalog = OfficialIsoCatalog(httpClient)
    private val isoDownloadManager = IsoDownloadManager(
        httpClient = httpClient,
        downloadDir = File(appContext.cacheDir, "multiboot_isos")
    )

    private val _uiState = MutableStateFlow(
        MultibootUiState(catalog = isoCatalog.baseCatalog())
    )
    val uiState: StateFlow<MultibootUiState> = _uiState.asStateFlow()

    private var activeBlockDevice: UsbBotBlockDevice? = null
    private var activeJob: Job? = null
    private val cancelFlag = AtomicBoolean(false)
    private val downloadCancelFlags = mutableMapOf<String, AtomicBoolean>()
    private val downloadJobs = mutableMapOf<String, Job>()
    private var pendingAutoProceedToSplit = false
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
                        log("INFO", "USB permission granted for ${UsbMassStorageDetector.friendlyDeviceName(device)}.")
                        inspectConnectedDevice(device, autoAdvanceToSplit = pendingAutoProceedToSplit)
                    } else {
                        pendingAutoProceedToSplit = false
                        log("WARN", "USB permission denied by user.")
                        _uiState.update {
                            it.copy(errorMessage = "USB permission was denied. Tap Set up USB and tap OK on Android's popup.")
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    log("INFO", "USB device attached.")
                    _uiState.update { it.copy(isEjected = false) }
                    refreshUsbDevices()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val current = _uiState.value.drive
                    if (device == null || current == null || device.deviceName == current.deviceName) {
                        log("WARN", "USB drive removed.")
                        cancelActiveOperation(silent = true)
                        closeActiveDevice()
                        _uiState.update {
                            it.copy(
                                drive = null,
                                isoFiles = emptyList(),
                                isEjected = false,
                                step = if (it.step == MultibootStep.GET_ISO) MultibootStep.GET_ISO else MultibootStep.SETUP,
                                errorMessage = if (it.activeOperation != null) {
                                    "USB drive was removed while busy. Plug it back in and try again."
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    init {
        registerUsbReceiver()
        MultibootForegroundService.onCancelRequested = { cancelActiveOperation() }
        refreshUsbDevices()
    }

    private fun registerUsbReceiver() {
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
        super.onCleared()
        MultibootForegroundService.onCancelRequested = null
        cancelActiveOperation(silent = true)
        downloadJobs.values.forEach { it.cancel() }
        closeActiveDevice()
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
    }

    fun navigateTo(step: MultibootStep) {
        _uiState.update { it.copy(step = step) }
        if (step == MultibootStep.GET_ISO) {
            refreshCatalogReleasesIfNeeded()
        }
    }

    fun handleBack(): Boolean {
        return when (_uiState.value.step) {
            MultibootStep.SPLIT -> {
                _uiState.update { it.copy(step = MultibootStep.SETUP) }
                true
            }
            MultibootStep.GET_ISO -> {
                val target = if (_uiState.value.drive?.isVentoyInstalled == true) MultibootStep.MY_ISOS else MultibootStep.SETUP
                _uiState.update { it.copy(step = target) }
                true
            }
            MultibootStep.MY_ISOS -> false
            MultibootStep.SETUP -> false
        }
    }

    fun setCategory(category: IsoCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun updateOptions(transform: (MultibootOptions) -> MultibootOptions) {
        _uiState.update { it.copy(options = transform(it.options)) }
    }

    fun setShowAdvancedSheet(show: Boolean) = _uiState.update { it.copy(showAdvancedSheet = show) }
    fun setShowEraseDialog(show: Boolean) = _uiState.update { it.copy(showEraseConfirmDialog = show) }
    fun setShowLogsDialog(show: Boolean) = _uiState.update { it.copy(showLogsDialog = show) }
    fun setShowCreditDialog(show: Boolean) = _uiState.update { it.copy(showCreditDialog = show) }
    fun clearMessages() = _uiState.update { it.copy(errorMessage = null, infoMessage = null) }

    fun refreshUsbDevices() {
        val manager = usbManager ?: run {
            _uiState.update { it.copy(errorMessage = "This device does not support USB Host (OTG).") }
            return
        }
        val devices = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
        if (devices.isEmpty()) {
            closeActiveDevice()
            _uiState.update {
                it.copy(drive = null, isoFiles = emptyList(), isDetecting = false)
            }
            return
        }
        val first = devices.first()
        val hasPerm = manager.hasPermission(first)
        if (!hasPerm) {
            _uiState.update {
                it.copy(
                    drive = UsbDriveInfo(
                        deviceId = first.deviceId,
                        deviceName = first.deviceName,
                        vendorId = first.vendorId,
                        productId = first.productId,
                        displayName = UsbMassStorageDetector.friendlyDeviceName(first),
                        manufacturer = first.manufacturerName.orEmpty(),
                        product = first.productName.orEmpty(),
                        hasPermission = false
                    ),
                    isDetecting = false
                )
            }
            return
        }
        inspectConnectedDevice(first, autoAdvanceToSplit = false)
    }

    fun onSetupUsbClicked() {
        val manager = usbManager ?: return
        val devices = UsbMassStorageDetector.findConnectedMassStorageDevices(manager)
        if (devices.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Connect a USB flash drive with an OTG adapter first.") }
            return
        }
        val target = devices.first()
        if (!manager.hasPermission(target)) {
            pendingAutoProceedToSplit = true
            requestUsbPermission(manager, target)
            return
        }
        val current = _uiState.value.drive
        if (current != null && current.totalBytes > 0L) {
            val defaultSplit = clampIsoSplitGb((current.totalGbRounded * 2) / 3, current.totalGbRounded)
            _uiState.update {
                it.copy(
                    options = it.options.copy(isoPartitionGb = defaultSplit),
                    step = MultibootStep.SPLIT
                )
            }
        } else {
            inspectConnectedDevice(target, autoAdvanceToSplit = true)
        }
    }

    fun requestPermissionForCurrentDrive() {
        val manager = usbManager ?: return
        val target = UsbMassStorageDetector.findConnectedMassStorageDevices(manager).firstOrNull() ?: return
        requestUsbPermission(manager, target)
    }

    private fun requestUsbPermission(manager: UsbManager, device: UsbDevice) {
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pi = PendingIntent.getBroadcast(appContext, 4201, intent, flags)
        log("INFO", "Requesting USB permission for ${UsbMassStorageDetector.friendlyDeviceName(device)}.")
        manager.requestPermission(device, pi)
    }

    private fun inspectConnectedDevice(device: UsbDevice, autoAdvanceToSplit: Boolean) {
        val manager = usbManager ?: return
        val endpoints = UsbMassStorageDetector.findBotEndpoints(device) ?: return
        _uiState.update { it.copy(isDetecting = true, errorMessage = null, isEjected = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val dev = openOrReuseDevice(manager, device, endpoints)
                val existing = VentoyInstaller.detectExistingVentoy(dev)
                var isoEntries = emptyList<IsoEntry>()
                var freeIsoBytes = 0L
                var totalIsoBytes = 0L
                if (existing != null) {
                    when (existing.isoFileSystem) {
                        IsoFileSystem.EXFAT -> {
                            ExFatVolume.mount(dev, existing.isoPartStartLba, existing.isoPartSectorCount)?.let { vol ->
                                isoEntries = vol.listIsoFiles()
                                freeIsoBytes = vol.freeBytes()
                                totalIsoBytes = vol.totalBytes
                            }
                        }
                        IsoFileSystem.FAT32 -> {
                            Fat32Volume.mount(dev, existing.isoPartStartLba)?.let { vol ->
                                isoEntries = vol.listIsoFiles()
                                freeIsoBytes = vol.freeBytes()
                                totalIsoBytes = vol.totalBytes
                            }
                        }
                    }
                }
                val info = UsbDriveInfo(
                    deviceId = device.deviceId,
                    deviceName = device.deviceName,
                    vendorId = device.vendorId,
                    productId = device.productId,
                    displayName = dev.displayName,
                    manufacturer = device.manufacturerName.orEmpty(),
                    product = device.productName.orEmpty(),
                    hasPermission = true,
                    sectorCount = dev.sectorCount,
                    sectorSize = dev.sectorSize,
                    isVentoyInstalled = existing != null,
                    ventoyPartitionStyle = existing?.partitionStyle,
                    isoFileSystem = existing?.isoFileSystem,
                    isoPartStartLba = existing?.isoPartStartLba ?: 0L,
                    isoPartSectorCount = existing?.isoPartSectorCount ?: 0L,
                    myFilesPartStartLba = existing?.myFilesPartStartLba ?: 0L,
                    myFilesPartSectorCount = existing?.myFilesPartSectorCount ?: 0L,
                    totalIsoBytes = totalIsoBytes,
                    freeIsoBytes = freeIsoBytes,
                    myFilesTotalBytes = (existing?.myFilesPartSectorCount ?: 0L) * dev.sectorSize
                )
                log(
                    "INFO",
                    "Detected ${info.displayName} (${formatStorageSize(info.totalBytes)}, ventoy=${info.isVentoyInstalled})."
                )
                _uiState.update { state ->
                    val defaultSplit = clampIsoSplitGb((info.totalGbRounded * 2) / 3, info.totalGbRounded)
                    val nextStep = when {
                        autoAdvanceToSplit -> MultibootStep.SPLIT
                        existing != null && state.step == MultibootStep.SETUP -> MultibootStep.MY_ISOS
                        else -> state.step
                    }
                    state.copy(
                        drive = info,
                        isoFiles = isoEntries,
                        isDetecting = false,
                        options = state.options.copy(isoPartitionGb = defaultSplit),
                        step = nextStep
                    )
                }
            } catch (t: Throwable) {
                log("ERROR", "USB inspection failed: ${t.message}")
                _uiState.update {
                    it.copy(
                        isDetecting = false,
                        errorMessage = friendlyErrorMessage(t)
                    )
                }
            } finally {
                pendingAutoProceedToSplit = false
            }
        }
    }

    fun startConfirmedVentoySetup() {
        val drive = _uiState.value.drive ?: return
        val options = _uiState.value.options
        if (!hasInternet()) {
            _uiState.update {
                it.copy(
                    showEraseConfirmDialog = false,
                    errorMessage = "No internet connection. Internet is needed once to download official Ventoy boot files."
                )
            }
            return
        }
        _uiState.update { it.copy(showEraseConfirmDialog = false, errorMessage = null, infoMessage = null) }
        cancelFlag.set(false)
        activeJob?.cancel()
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            var bundle: VentoyBootBundle? = null
            try {
                updateOp("Setting up USB", "Checking latest official Ventoy release…", 0.02f, true)
                val release = ventoyClient.fetchLatestReleaseInfo()
                log("INFO", "Latest official Ventoy release: ${release.version}")
                _uiState.update { it.copy(ventoyVersion = release.version) }

                bundle = ventoyClient.downloadAndExtractBundle(
                    release = release,
                    onProgress = { stage, frac ->
                        updateOp("Setting up USB", stage, frac * 0.35f, false)
                    },
                    isCancelled = { cancelFlag.get() }
                )

                val dev = ensureOpenDevice()
                val result = VentoyInstaller.install(
                    device = dev,
                    bundle = bundle,
                    options = options,
                    onProgress = { stage, frac ->
                        updateOp("Setting up ${drive.displayName}", stage, 0.35f + frac * 0.65f, false)
                    },
                    onLog = { line -> log("INFO", line) },
                    isCancelled = { cancelFlag.get() }
                )

                val refreshed = readVentoyStateFromDevice(dev)
                _uiState.update {
                    it.copy(
                        drive = refreshed.first,
                        isoFiles = refreshed.second,
                        step = MultibootStep.MY_ISOS,
                        activeOperation = null,
                        infoMessage = "USB drive is ready to boot. ${result.secureBootNote}"
                    )
                }
                MultibootForegroundService.finish(
                    appContext,
                    "Multiboot USB ready",
                    "${drive.displayName} is set up with Ventoy ${release.version}. You can add ISOs now."
                )
            } catch (_: OperationCancelledException) {
                log("WARN", "Setup cancelled.")
                _uiState.update { it.copy(activeOperation = null, infoMessage = "Setup cancelled.") }
                MultibootForegroundService.finish(appContext)
            } catch (_: CancellationException) {
                _uiState.update { it.copy(activeOperation = null) }
                MultibootForegroundService.finish(appContext)
            } catch (t: Throwable) {
                val msg = friendlyErrorMessage(t)
                log("ERROR", "Setup failed: $msg")
                _uiState.update { it.copy(activeOperation = null, errorMessage = msg) }
                MultibootForegroundService.finish(appContext, "Setup failed", msg, isError = true)
            } finally {
                bundle?.cleanupTempFiles()
            }
        }
    }

    fun copyPickedIsoToUsb(uri: Uri) {
        val drive = _uiState.value.drive ?: run {
            _uiState.update { it.copy(errorMessage = "Connect your USB drive first.") }
            return
        }
        if (!drive.isVentoyInstalled) {
            _uiState.update { it.copy(errorMessage = "Set up the USB drive first before adding ISOs.") }
            return
        }
        val (name, size) = queryUriNameAndSize(uri)
        if (name.isBlank() || size <= 0L) {
            _uiState.update { it.copy(errorMessage = "Could not read the selected ISO file.") }
            return
        }
        if (drive.isoFileSystem == IsoFileSystem.FAT32 && size > FAT32_MAX_FILE_BYTES) {
            _uiState.update {
                it.copy(errorMessage = FileTooLargeForFileSystemException(size, IsoFileSystem.FAT32).message)
            }
            return
        }
        if (size > drive.freeIsoBytes) {
            _uiState.update {
                it.copy(errorMessage = LowSpaceException(size, drive.freeIsoBytes).message)
            }
            return
        }
        cancelFlag.set(false)
        activeJob?.cancel()
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                updateOp("Copying ISO", "Preparing $name…", 0f, false)
                val dev = ensureOpenDevice()
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open the selected file.")
                input.use { stream ->
                    writeStreamToDrive(dev, name, size, stream)
                }
                val refreshed = readVentoyStateFromDevice(dev)
                _uiState.update {
                    it.copy(
                        drive = refreshed.first,
                        isoFiles = refreshed.second,
                        step = MultibootStep.MY_ISOS,
                        activeOperation = null,
                        infoMessage = "Added $name (${formatBinarySize(size)})."
                    )
                }
                MultibootForegroundService.finish(appContext, "ISO copied", "$name is ready to boot on your USB drive.")
            } catch (_: OperationCancelledException) {
                log("WARN", "ISO copy cancelled.")
                _uiState.update { it.copy(activeOperation = null, infoMessage = "Copy cancelled.") }
                MultibootForegroundService.finish(appContext)
            } catch (_: CancellationException) {
                _uiState.update { it.copy(activeOperation = null) }
                MultibootForegroundService.finish(appContext)
            } catch (t: Throwable) {
                val msg = friendlyErrorMessage(t)
                log("ERROR", "Copy failed: $msg")
                _uiState.update { it.copy(activeOperation = null, errorMessage = msg) }
                MultibootForegroundService.finish(appContext, "Copy failed", msg, isError = true)
            }
        }
    }

    fun deleteIso(entry: IsoEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val dev = ensureOpenDevice()
                val existing = VentoyInstaller.detectExistingVentoy(dev)
                    ?: throw MultibootException("Ventoy layout not found on this USB drive.")
                val ok = when (existing.isoFileSystem) {
                    IsoFileSystem.EXFAT -> ExFatVolume.mount(dev, existing.isoPartStartLba, existing.isoPartSectorCount)
                        ?.deleteFile(entry.fileName) == true
                    IsoFileSystem.FAT32 -> Fat32Volume.mount(dev, existing.isoPartStartLba)
                        ?.deleteFile(entry.fileName) == true
                }
                if (!ok) throw MultibootException("Could not find ${entry.fileName} on the drive.")
                log("INFO", "Deleted ${entry.fileName}.")
                val refreshed = readVentoyStateFromDevice(dev)
                _uiState.update {
                    it.copy(
                        drive = refreshed.first,
                        isoFiles = refreshed.second,
                        infoMessage = "Deleted ${entry.fileName}."
                    )
                }
            } catch (t: Throwable) {
                val msg = friendlyErrorMessage(t)
                log("ERROR", "Delete failed: $msg")
                _uiState.update { it.copy(errorMessage = msg) }
            }
        }
    }

    fun ejectSafely() {
        cancelActiveOperation(silent = true)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                activeBlockDevice?.eject()
            }.onFailure {
                closeActiveDevice()
            }
            activeBlockDevice = null
            log("INFO", "USB drive safely flushed and ejected.")
            _uiState.update {
                it.copy(
                    isEjected = true,
                    drive = it.drive?.copy(hasPermission = false),
                    infoMessage = "Safe to remove your USB drive now."
                )
            }
        }
    }

    fun refreshCatalogReleasesIfNeeded(force: Boolean = false) {
        val current = _uiState.value.catalog
        if (!force && current.any { it.actionKind == IsoActionKind.DIRECT_OFFICIAL && it.release != null }) return
        if (!hasInternet()) {
            _uiState.update { it.copy(errorMessage = "No internet connection. Connect to check the latest official ISO versions.") }
            return
        }
        _uiState.update { it.copy(isRefreshingCatalog = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val directIds = current.filter { it.actionKind == IsoActionKind.DIRECT_OFFICIAL }.map { it.id }
            directIds.forEach { id ->
                launch {
                    updateCatalogItem(id) { it.copy(isLoadingRelease = true, statusMessage = null) }
                    try {
                        val rel = isoCatalog.resolveLatestRelease(id)
                        log("INFO", "Resolved $id -> ${rel.version} (${rel.fileName})")
                        updateCatalogItem(id) {
                            it.copy(
                                release = rel,
                                isLoadingRelease = false,
                                subtitle = "${rel.version} official" + if (rel.sizeBytes > 0) " • ${formatBinarySize(rel.sizeBytes)}" else "",
                                totalBytes = rel.sizeBytes
                            )
                        }
                    } catch (t: Throwable) {
                        updateCatalogItem(id) {
                            it.copy(isLoadingRelease = false, statusMessage = "Could not load version info")
                        }
                    }
                }
            }
            _uiState.update { it.copy(isRefreshingCatalog = false) }
        }
    }

    fun onGetLinuxIsoClicked(item: IsoCatalogItem) {
        when (item.downloadPhase) {
            DownloadPhase.DOWNLOADING -> pauseIsoDownload(item.id)
            DownloadPhase.READY_TO_COPY, DownloadPhase.COMPLETED -> copyDownloadedIsoToUsb(item)
            else -> startOrResumeIsoDownload(item.id)
        }
    }

    fun pauseIsoDownload(distroId: String) {
        downloadCancelFlags[distroId]?.set(true)
        updateCatalogItem(distroId) {
            it.copy(downloadPhase = DownloadPhase.PAUSED, statusMessage = "Paused")
        }
        MultibootForegroundService.finish(appContext)
    }

    private fun startOrResumeIsoDownload(distroId: String) {
        if (!hasInternet()) {
            _uiState.update { it.copy(errorMessage = "No internet connection. Connect and try again.") }
            return
        }
        val flag = AtomicBoolean(false)
        downloadCancelFlags[distroId] = flag
        downloadJobs[distroId]?.cancel()
        downloadJobs[distroId] = viewModelScope.launch(Dispatchers.IO) {
            try {
                var item = _uiState.value.catalog.firstOrNull { it.id == distroId } ?: return@launch
                val release = item.release ?: run {
                    updateCatalogItem(distroId) { it.copy(downloadPhase = DownloadPhase.FETCHING_INFO, statusMessage = "Finding latest official ISO…") }
                    isoCatalog.resolveLatestRelease(distroId).also { resolved ->
                        updateCatalogItem(distroId) {
                            it.copy(
                                release = resolved,
                                subtitle = "${resolved.version} official" + if (resolved.sizeBytes > 0) " • ${formatBinarySize(resolved.sizeBytes)}" else "",
                                totalBytes = resolved.sizeBytes
                            )
                        }
                    }
                }

                updateCatalogItem(distroId) {
                    it.copy(downloadPhase = DownloadPhase.DOWNLOADING, statusMessage = "Downloading…")
                }
                val file = isoDownloadManager.downloadWithResume(
                    release = release,
                    onProgress = { done, total ->
                        val frac = if (total > 0L) (done.toDouble() / total).toFloat() else 0f
                        updateCatalogItem(distroId) {
                            it.copy(downloadedBytes = done, totalBytes = total, downloadPhase = DownloadPhase.DOWNLOADING)
                        }
                        MultibootForegroundService.updateProgress(
                            appContext,
                            "Downloading ${item.title}",
                            "${formatBinarySize(done)} / ${if (total > 0) formatBinarySize(total) else "…"}",
                            frac
                        )
                    },
                    isCancelled = { flag.get() }
                )

                updateCatalogItem(distroId) {
                    it.copy(downloadPhase = DownloadPhase.VERIFYING, statusMessage = "Verifying SHA-256…")
                }
                MultibootForegroundService.updateProgress(
                    appContext,
                    "Verifying ${item.title}",
                    "Checking official SHA-256 checksum…",
                    0f,
                    indeterminate = true
                )
                val ok = isoDownloadManager.verifySha256(file, release.sha256)
                if (!ok) {
                    isoDownloadManager.deleteCachedIso(release.fileName)
                    throw VerificationFailedException("SHA-256 check failed for ${release.fileName}. File removed for safety.")
                }
                log("INFO", "Verified SHA-256 for ${release.fileName}.")
                updateCatalogItem(distroId) {
                    it.copy(
                        downloadPhase = DownloadPhase.READY_TO_COPY,
                        localFilePath = file.absolutePath,
                        downloadedBytes = file.length(),
                        totalBytes = file.length(),
                        statusMessage = "Verified. Tap to copy to USB."
                    )
                }
                if (_uiState.value.drive?.isVentoyInstalled == true) {
                    val refreshedItem = _uiState.value.catalog.firstOrNull { it.id == distroId } ?: return@launch
                    copyDownloadedIsoToUsb(refreshedItem)
                } else {
                    MultibootForegroundService.finish(appContext, "${item.title} ready", "Verified SHA-256. Connect your Multiboot USB to copy it.")
                }
            } catch (_: OperationCancelledException) {
                updateCatalogItem(distroId) {
                    it.copy(downloadPhase = DownloadPhase.PAUSED, statusMessage = "Paused")
                }
                MultibootForegroundService.finish(appContext)
            } catch (_: CancellationException) {
                MultibootForegroundService.finish(appContext)
            } catch (t: Throwable) {
                val msg = friendlyErrorMessage(t)
                log("ERROR", "Download failed ($distroId): $msg")
                updateCatalogItem(distroId) {
                    it.copy(downloadPhase = DownloadPhase.FAILED, statusMessage = msg)
                }
                _uiState.update { it.copy(errorMessage = msg) }
                MultibootForegroundService.finish(appContext, "Download failed", msg, isError = true)
            }
        }
    }

    private fun copyDownloadedIsoToUsb(item: IsoCatalogItem) {
        val localPath = item.localFilePath ?: return
        val file = File(localPath)
        if (!file.exists()) {
            updateCatalogItem(item.id) { it.copy(downloadPhase = DownloadPhase.IDLE, localFilePath = null) }
            return
        }
        val drive = _uiState.value.drive
        if (drive == null || !drive.isVentoyInstalled) {
            _uiState.update { it.copy(errorMessage = "Connect a Multiboot USB drive to copy ${file.name}.") }
            return
        }
        if (drive.isoFileSystem == IsoFileSystem.FAT32 && file.length() > FAT32_MAX_FILE_BYTES) {
            _uiState.update {
                it.copy(errorMessage = FileTooLargeForFileSystemException(file.length(), IsoFileSystem.FAT32).message)
            }
            return
        }
        if (file.length() > drive.freeIsoBytes) {
            _uiState.update {
                it.copy(errorMessage = LowSpaceException(file.length(), drive.freeIsoBytes).message)
            }
            return
        }

        cancelFlag.set(false)
        activeJob?.cancel()
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                updateCatalogItem(item.id) {
                    it.copy(downloadPhase = DownloadPhase.COPYING_TO_USB, statusMessage = "Copying to USB…")
                }
                val dev = ensureOpenDevice()
                FileInputStream(file).use { fis ->
                    writeStreamToDrive(dev, file.name, file.length(), fis)
                }
                val refreshed = readVentoyStateFromDevice(dev)
                updateCatalogItem(item.id) {
                    it.copy(downloadPhase = DownloadPhase.COMPLETED, statusMessage = "Copied to USB")
                }
                _uiState.update {
                    it.copy(
                        drive = refreshed.first,
                        isoFiles = refreshed.second,
                        activeOperation = null,
                        infoMessage = "${file.name} copied to USB."
                    )
                }
                MultibootForegroundService.finish(appContext, "ISO copied to USB", "${file.name} is ready to boot.")
            } catch (t: Throwable) {
                val msg = friendlyErrorMessage(t)
                log("ERROR", "USB copy failed: $msg")
                updateCatalogItem(item.id) {
                    it.copy(downloadPhase = DownloadPhase.READY_TO_COPY, statusMessage = msg)
                }
                _uiState.update { it.copy(activeOperation = null, errorMessage = msg) }
                MultibootForegroundService.finish(appContext, "Copy failed", msg, isError = true)
            }
        }
    }

    fun cancelActiveOperation(silent: Boolean = false) {
        cancelFlag.set(true)
        activeJob?.cancel()
        activeJob = null
        MultibootForegroundService.finish(appContext)
        if (!silent) {
            _uiState.update { it.copy(activeOperation = null) }
        }
    }

    fun exportLogsText(): String = _uiState.value.logs.joinToString("\n") { it.formatLine() }

    private fun writeStreamToDrive(
        dev: UsbBotBlockDevice,
        fileName: String,
        size: Long,
        stream: java.io.InputStream
    ) {
        val existing = VentoyInstaller.detectExistingVentoy(dev)
            ?: throw MultibootException("Ventoy layout not found on this USB drive.")
        val onProgress: (Long, Long) -> Unit = { done, total ->
            val frac = if (total > 0L) (done.toDouble() / total).toFloat() else 0f
            updateOp(
                "Copying $fileName",
                "${formatBinarySize(done)} of ${formatBinarySize(total)}",
                frac,
                false
            )
        }
        when (existing.isoFileSystem) {
            IsoFileSystem.EXFAT -> {
                val vol = ExFatVolume.mount(dev, existing.isoPartStartLba, existing.isoPartSectorCount)
                    ?: throw MultibootException("Could not open exFAT ISO partition.")
                vol.writeFile(fileName, size, stream, onProgress, isCancelled = { cancelFlag.get() })
            }
            IsoFileSystem.FAT32 -> {
                val vol = Fat32Volume.mount(dev, existing.isoPartStartLba)
                    ?: throw MultibootException("Could not open FAT32 ISO partition.")
                vol.writeFile(fileName, size, stream, onProgress, isCancelled = { cancelFlag.get() })
            }
        }
        log("INFO", "Copied $fileName (${formatBinarySize(size)}) to USB.")
    }

    private fun readVentoyStateFromDevice(dev: UsbBotBlockDevice): Pair<UsbDriveInfo, List<IsoEntry>> {
        val existing = VentoyInstaller.detectExistingVentoy(dev)
        var entries = emptyList<IsoEntry>()
        var freeBytes = 0L
        var totalIsoBytes = 0L
        if (existing != null) {
            when (existing.isoFileSystem) {
                IsoFileSystem.EXFAT -> ExFatVolume.mount(dev, existing.isoPartStartLba, existing.isoPartSectorCount)?.let {
                    entries = it.listIsoFiles()
                    freeBytes = it.freeBytes()
                    totalIsoBytes = it.totalBytes
                }
                IsoFileSystem.FAT32 -> Fat32Volume.mount(dev, existing.isoPartStartLba)?.let {
                    entries = it.listIsoFiles()
                    freeBytes = it.freeBytes()
                    totalIsoBytes = it.totalBytes
                }
            }
        }
        val info = UsbDriveInfo(
            deviceId = dev.usbDevice.deviceId,
            deviceName = dev.usbDevice.deviceName,
            vendorId = dev.usbDevice.vendorId,
            productId = dev.usbDevice.productId,
            displayName = dev.displayName,
            manufacturer = dev.usbDevice.manufacturerName.orEmpty(),
            product = dev.usbDevice.productName.orEmpty(),
            hasPermission = true,
            sectorCount = dev.sectorCount,
            sectorSize = dev.sectorSize,
            isVentoyInstalled = existing != null,
            ventoyPartitionStyle = existing?.partitionStyle,
            isoFileSystem = existing?.isoFileSystem,
            isoPartStartLba = existing?.isoPartStartLba ?: 0L,
            isoPartSectorCount = existing?.isoPartSectorCount ?: 0L,
            myFilesPartStartLba = existing?.myFilesPartStartLba ?: 0L,
            myFilesPartSectorCount = existing?.myFilesPartSectorCount ?: 0L,
            totalIsoBytes = totalIsoBytes,
            freeIsoBytes = freeBytes,
            myFilesTotalBytes = (existing?.myFilesPartSectorCount ?: 0L) * dev.sectorSize
        )
        return info to entries
    }

    private fun openOrReuseDevice(
        manager: UsbManager,
        device: UsbDevice,
        endpoints: UsbMassStorageDetector.MassStorageEndpoints
    ): UsbBotBlockDevice {
        val current = activeBlockDevice
        if (current != null && current.isConnected && current.devicePath == device.deviceName) {
            return current
        }
        closeActiveDevice()
        return UsbBotBlockDevice(manager, device, endpoints).also {
            it.open()
            activeBlockDevice = it
        }
    }

    private fun ensureOpenDevice(): UsbBotBlockDevice {
        val existing = activeBlockDevice
        if (existing != null && existing.isConnected) return existing
        val manager = usbManager ?: throw UsbDisconnectedException()
        val dev = UsbMassStorageDetector.findConnectedMassStorageDevices(manager).firstOrNull()
            ?: throw UsbDisconnectedException()
        val ep = UsbMassStorageDetector.findBotEndpoints(dev) ?: throw UsbDisconnectedException()
        return openOrReuseDevice(manager, dev, ep)
    }

    private fun closeActiveDevice() {
        runCatching { activeBlockDevice?.close() }
        activeBlockDevice = null
    }

    private fun updateOp(title: String, detail: String, progress: Float, indeterminate: Boolean) {
        _uiState.update {
            it.copy(
                activeOperation = ActiveOperation(
                    title = title,
                    detail = detail,
                    progress = progress.coerceIn(0f, 1f),
                    isIndeterminate = indeterminate,
                    canCancel = true
                )
            )
        }
        MultibootForegroundService.updateProgress(appContext, title, detail, progress, indeterminate)
    }

    private fun updateCatalogItem(id: String, transform: (IsoCatalogItem) -> IsoCatalogItem) {
        _uiState.update { state ->
            state.copy(catalog = state.catalog.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun log(level: String, message: String) {
        val entry = MultibootLogEntry(System.currentTimeMillis(), level, message)
        _uiState.update { state ->
            state.copy(logs = (state.logs + entry).takeLast(400))
        }
    }

    private fun hasInternet(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun queryUriNameAndSize(uri: Uri): Pair<String, Long> = with(appContext.contentResolver) {
        var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        var size = -1L
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
        name to size
    }

    private fun friendlyErrorMessage(t: Throwable): String = when (t) {
        is MultibootException -> t.message ?: "USB operation failed."
        is UnknownHostException -> "No internet connection. Check Wi-Fi or mobile data and try again."
        is IOException -> t.message ?: "Connection or storage error."
        else -> t.message ?: "Something went wrong."
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.deviceinfo.yfrxwb.USB_PERMISSION"
    }
}
