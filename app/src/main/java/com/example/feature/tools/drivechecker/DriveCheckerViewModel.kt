package com.example.feature.tools.drivechecker

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.Os
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject

@HiltViewModel
class DriveCheckerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cleanupStore: DriveCheckCleanupStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(DriveCheckUiState())
    val uiState: StateFlow<DriveCheckUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    @Volatile
    private var cancelRequested = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            cleanupPendingRunIfPossible()
        }
    }

    fun selectMode(mode: CheckMode) {
        if (_uiState.value.isRunning) return
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun resetToStart() {
        if (_uiState.value.isRunning) return
        val currentTarget = _uiState.value.target
        _uiState.update {
            it.copy(
                phase = CheckPhase.IDLE,
                progress = 0f,
                processedBytes = 0L,
                plannedTotalBytes = 0L,
                verifiedBytes = 0L,
                writeSpeedMBps = 0.0,
                readSpeedMBps = 0.0,
                etaMillis = null,
                statusText = "",
                report = null
            )
        }
        if (currentTarget != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val refreshed = resolveDriveInfo(Uri.parse(currentTarget.treeUriString))
                if (refreshed != null) {
                    _uiState.update { it.copy(target = refreshed) }
                }
            }
        }
    }

    fun onDrivePicked(uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
        viewModelScope.launch(Dispatchers.IO) {
            cleanupPendingRunIfPossible(overrideUri = uri)
            val info = resolveDriveInfo(uri)
            if (info == null) {
                _uiState.update {
                    it.copy(errorMessage = "Could not access that folder. Please select the SD card or USB drive root.")
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    target = info,
                    phase = CheckPhase.IDLE,
                    report = null,
                    errorMessage = null
                )
            }
        }
    }

    fun cancelCheck() {
        if (!_uiState.value.isRunning) return
        cancelRequested = true
        _uiState.update {
            it.copy(
                phase = CheckPhase.CLEANING,
                statusText = "Cancelling and removing test files..."
            )
        }
        activeJob?.cancel()
    }

    fun startCheck() {
        val current = _uiState.value
        val target = current.target ?: run {
            _uiState.update { it.copy(errorMessage = "Choose an SD card or USB drive first.") }
            return
        }
        if (current.isRunning) return

        cancelRequested = false
        val mode = current.selectedMode
        val treeUri = Uri.parse(target.treeUriString)

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val startWallMs = System.currentTimeMillis()
            var testFolder: DocumentFile? = null
            var testFolderName: String? = null
            val createdFiles = mutableListOf<Pair<DrivePatternCodec.ChunkPlan, DocumentFile>>()
            var totalWrittenBytes = 0L
            var totalVerifiedBytes = 0L
            var writeSpeedMBps = 0.0
            var readSpeedMBps = 0.0
            var mismatchFound = false
            var estimatedRealBytes: Long? = null
            var hadError = false
            var errorDetail = ""
            var fadviseAllSucceeded = true
            var fadviseAttempted = false
            var completedAllChunks = false
            var chunkPlans: List<DrivePatternCodec.ChunkPlan> = emptyList()
            var cleanupOk = true

            try {
                // Step 1: Clean up any leftover test folder from an earlier interrupted run.
                _uiState.update {
                    it.copy(
                        phase = CheckPhase.CLEANING_PREVIOUS,
                        progress = 0f,
                        processedBytes = 0L,
                        plannedTotalBytes = 0L,
                        verifiedBytes = 0L,
                        writeSpeedMBps = 0.0,
                        readSpeedMBps = 0.0,
                        etaMillis = null,
                        report = null,
                        errorMessage = null,
                        statusText = "Preparing drive..."
                    )
                }
                cleanupPendingRunIfPossible(overrideUri = treeUri)

                val rootDir = DocumentFile.fromTreeUri(context, treeUri)
                if (rootDir == null || !rootDir.exists() || !rootDir.canWrite()) {
                    throw IOException("Drive is unavailable or read-only. Reconnect it and allow access.")
                }

                // Refresh available space right before planning.
                val freshInfo = resolveDriveInfo(treeUri) ?: target
                _uiState.update { it.copy(target = freshInfo) }

                chunkPlans = DrivePatternCodec.planChunks(
                    availableBytes = freshInfo.availableBytes,
                    mode = mode
                )
                if (chunkPlans.isEmpty()) {
                    // Fallback when SAF hides free space: probe with a single 32 MiB test only in quick mode
                    if (freshInfo.availableBytes <= 0L) {
                        errorDetail = "Could not read free space on this drive. Check the drive connection and pick its main folder."
                        hadError = true
                    } else {
                        errorDetail = "Not enough free space to run the check (at least 1 MB free is required)."
                        hadError = true
                    }
                    return@launch
                }

                val plannedTotal = chunkPlans.sumOf { it.sizeBytes }
                val runId = "${System.currentTimeMillis()}_${SecureRandom().nextInt(10000)}"
                val folderName = "${DriveCheckCleanupStore.FOLDER_PREFIX}$runId"
                testFolderName = folderName

                // Record cleanup entry BEFORE creating anything on the drive.
                cleanupStore.recordFolder(target.treeUriString, folderName)
                testFolder = rootDir.createDirectory(folderName)
                    ?: throw IOException("Could not create temporary test folder on the drive.")

                val runSeed = SecureRandom().nextLong()
                val ioBuffer = ByteArray(DrivePatternCodec.IO_BUFFER_BYTES)

                // Step 2: WRITE phase (each chunk strictly <= 128 MiB, well under FAT32's 4 GiB limit)
                _uiState.update {
                    it.copy(
                        phase = CheckPhase.WRITING,
                        plannedTotalBytes = plannedTotal,
                        statusText = "Writing test data (${chunkPlans.size} files, FAT32 safe)..."
                    )
                }

                val writeStartMs = System.currentTimeMillis()
                var lastUiUpdateMs = 0L

                for (plan in chunkPlans) {
                    if (cancelRequested) throw CancellationException()
                    if (!rootDir.exists() || !testFolder.exists()) {
                        throw IOException("Drive was removed while writing.")
                    }

                    cleanupStore.recordFile(plan.fileName)
                    val fileDoc = testFolder.createFile("application/octet-stream", plan.fileName)
                        ?: throw IOException("Could not create test file ${plan.fileName}. The drive may be full or disconnected.")
                    createdFiles.add(plan to fileDoc)

                    val pfd = context.contentResolver.openFileDescriptor(fileDoc.uri, "rw")
                        ?: throw IOException("Could not open test file for writing.")

                    pfd.use { descriptor ->
                        FileOutputStream(descriptor.fileDescriptor).use { out ->
                            var chunkWritten = 0L
                            while (chunkWritten < plan.sizeBytes) {
                                if (cancelRequested) throw CancellationException()
                                val toWrite = (plan.sizeBytes - chunkWritten)
                                    .coerceAtMost(ioBuffer.size.toLong())
                                    .toInt()
                                DrivePatternCodec.fillBlock(
                                    buffer = ioBuffer,
                                    length = toWrite,
                                    runSeed = runSeed,
                                    chunkIndex = plan.index,
                                    blockOffsetBytes = chunkWritten
                                )
                                out.write(ioBuffer, 0, toWrite)
                                chunkWritten += toWrite
                                totalWrittenBytes += toWrite

                                val now = System.currentTimeMillis()
                                if (now - lastUiUpdateMs >= UI_UPDATE_INTERVAL_MS) {
                                    lastUiUpdateMs = now
                                    val elapsedSec = ((now - writeStartMs) / 1000.0).coerceAtLeast(0.05)
                                    val mbps = (totalWrittenBytes / (1024.0 * 1024.0)) / elapsedSec
                                    writeSpeedMBps = mbps
                                    val remainingWriteBytes = (plannedTotal - totalWrittenBytes).coerceAtLeast(0L)
                                    // Estimate remaining write + roughly equal read time
                                    val etaMs = if (mbps > 0.05) {
                                        val estWriteLeftSec = (remainingWriteBytes / (1024.0 * 1024.0)) / mbps
                                        val estReadSec = (plannedTotal / (1024.0 * 1024.0)) / (mbps * 1.4).coerceAtLeast(1.0)
                                        ((estWriteLeftSec + estReadSec) * 1000.0).toLong()
                                    } else {
                                        null
                                    }
                                    val progress = ((totalWrittenBytes.toDouble() / plannedTotal.toDouble()) * 0.5)
                                        .toFloat()
                                        .coerceIn(0f, 0.5f)
                                    _uiState.update {
                                        it.copy(
                                            progress = progress,
                                            processedBytes = totalWrittenBytes,
                                            writeSpeedMBps = mbps,
                                            etaMillis = etaMs,
                                            statusText = "Writing file ${plan.index + 1} of ${chunkPlans.size}..."
                                        )
                                    }
                                }
                            }
                            out.flush()
                            runCatching { descriptor.fileDescriptor.sync() }
                            fadviseAttempted = true
                            if (!tryAdviseDontNeed(descriptor.fileDescriptor, plan.sizeBytes)) {
                                fadviseAllSucceeded = false
                            }
                        }
                    }
                }

                val writeElapsedSec = ((System.currentTimeMillis() - writeStartMs) / 1000.0).coerceAtLeast(0.05)
                writeSpeedMBps = (totalWrittenBytes / (1024.0 * 1024.0)) / writeElapsedSec

                // Step 3: VERIFY phase — reopen every chunk fresh and check every single byte.
                _uiState.update {
                    it.copy(
                        phase = CheckPhase.VERIFYING,
                        progress = 0.5f,
                        writeSpeedMBps = writeSpeedMBps,
                        statusText = "Reading back to verify..."
                    )
                }

                val readStartMs = System.currentTimeMillis()
                lastUiUpdateMs = 0L

                for ((plan, fileDoc) in createdFiles) {
                    if (cancelRequested) throw CancellationException()
                    if (!rootDir.exists() || !fileDoc.exists()) {
                        throw IOException("Drive was removed while verifying.")
                    }

                    val pfd = context.contentResolver.openFileDescriptor(fileDoc.uri, "r")
                        ?: throw IOException("Could not open test file for reading.")

                    pfd.use { descriptor ->
                        // Best-effort hint before reading so kernel avoids returning stale cache.
                        fadviseAttempted = true
                        if (!tryAdviseDontNeed(descriptor.fileDescriptor, plan.sizeBytes)) {
                            fadviseAllSucceeded = false
                        }
                        FileInputStream(descriptor.fileDescriptor).use { input ->
                            var chunkRead = 0L
                            while (chunkRead < plan.sizeBytes) {
                                if (cancelRequested) throw CancellationException()
                                val expectedLen = (plan.sizeBytes - chunkRead)
                                    .coerceAtMost(ioBuffer.size.toLong())
                                    .toInt()
                                val readBytes = readFully(input, ioBuffer, expectedLen)
                                if (readBytes < expectedLen) {
                                    // Truncated file indicates lost data / fake capacity or drive fault.
                                    mismatchFound = true
                                    estimatedRealBytes = totalVerifiedBytes + readBytes.coerceAtLeast(0)
                                    errorDetail = "Test file ended early while reading back."
                                    break
                                }

                                val mismatchIdx = DrivePatternCodec.verifyBlock(
                                    actual = ioBuffer,
                                    length = readBytes,
                                    runSeed = runSeed,
                                    chunkIndex = plan.index,
                                    blockOffsetBytes = chunkRead
                                )
                                if (mismatchIdx >= 0) {
                                    mismatchFound = true
                                    estimatedRealBytes = totalVerifiedBytes + mismatchIdx
                                    errorDetail = "Data changed after writing — drive may overwrite older blocks."
                                    break
                                }

                                chunkRead += readBytes
                                totalVerifiedBytes += readBytes

                                val now = System.currentTimeMillis()
                                if (now - lastUiUpdateMs >= UI_UPDATE_INTERVAL_MS) {
                                    lastUiUpdateMs = now
                                    val elapsedSec = ((now - readStartMs) / 1000.0).coerceAtLeast(0.05)
                                    val mbps = (totalVerifiedBytes / (1024.0 * 1024.0)) / elapsedSec
                                    readSpeedMBps = mbps
                                    val remainingBytes = (plannedTotal - totalVerifiedBytes).coerceAtLeast(0L)
                                    val etaMs = if (mbps > 0.05) {
                                        ((remainingBytes / (1024.0 * 1024.0)) / mbps * 1000.0).toLong()
                                    } else {
                                        null
                                    }
                                    val progress = (0.5 + (totalVerifiedBytes.toDouble() / plannedTotal.toDouble()) * 0.5)
                                        .toFloat()
                                        .coerceIn(0.5f, 1f)
                                    _uiState.update {
                                        it.copy(
                                            progress = progress,
                                            verifiedBytes = totalVerifiedBytes,
                                            readSpeedMBps = mbps,
                                            etaMillis = etaMs,
                                            statusText = "Verifying file ${plan.index + 1} of ${createdFiles.size}..."
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (mismatchFound) break
                }

                val readElapsedSec = ((System.currentTimeMillis() - readStartMs) / 1000.0).coerceAtLeast(0.05)
                if (totalVerifiedBytes > 0L) {
                    readSpeedMBps = (totalVerifiedBytes / (1024.0 * 1024.0)) / readElapsedSec
                }
                completedAllChunks = !mismatchFound && totalVerifiedBytes >= plannedTotal
            } catch (_: CancellationException) {
                cancelRequested = true
                errorDetail = "Check cancelled. Test files removed."
            } catch (e: FileNotFoundException) {
                hadError = true
                errorDetail = "Drive was disconnected or access was lost."
            } catch (e: SecurityException) {
                hadError = true
                errorDetail = "Storage permission was revoked. Pick the drive again."
            } catch (e: IOException) {
                hadError = true
                val msg = e.message.orEmpty()
                errorDetail = when {
                    msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ->
                        "Drive ran out of space before finishing."
                    msg.contains("removed", ignoreCase = true) || msg.contains("ENODEV", ignoreCase = true) ->
                        "Drive was removed during the check."
                    msg.isNotBlank() -> msg
                    else -> "Could not read or write test data on this drive."
                }
            } finally {
                // Step 4: Guaranteed cleanup of ONLY our test files inside our dedicated subfolder.
                withContext(NonCancellable) {
                    _uiState.update {
                        it.copy(
                            phase = CheckPhase.CLEANING,
                            statusText = "Removing temporary test files..."
                        )
                    }
                    cleanupOk = cleanupCreatedFiles(
                        treeUri = treeUri,
                        folder = testFolder,
                        folderName = testFolderName,
                        createdFiles = createdFiles.map { it.second }
                    )
                    if (cleanupOk) {
                        cleanupStore.clear()
                    }

                    val deviceRam = readDeviceRamBytes()
                    val (cacheUncertain, cacheNote) = DrivePatternCodec.isReadCacheUncertain(
                        mode = mode,
                        testedBytes = totalWrittenBytes,
                        deviceRamBytes = deviceRam,
                        fadviseSucceeded = fadviseAttempted && fadviseAllSucceeded
                    )

                    val outcome = DrivePatternCodec.resolveOutcome(
                        mode = mode,
                        mismatchFound = mismatchFound,
                        completedAllChunks = completedAllChunks,
                        cancelled = cancelRequested,
                        hadError = hadError
                    )

                    val finalDetail = when {
                        outcome == DriveCheckOutcome.INCOMPLETE && errorDetail.isNotBlank() -> errorDetail
                        outcome == DriveCheckOutcome.INCOMPLETE && cancelRequested -> "Check was cancelled before finishing."
                        outcome == DriveCheckOutcome.FAKE_OR_FAULTY && errorDetail.isNotBlank() -> errorDetail
                        else -> ""
                    }

                    val claimedBytes = _uiState.value.target?.claimedTotalBytes ?: target.claimedTotalBytes
                    val report = DriveCheckReport(
                        mode = mode,
                        outcome = outcome,
                        driveName = _uiState.value.target?.displayName ?: target.displayName,
                        claimedBytes = claimedBytes,
                        testedBytes = totalWrittenBytes,
                        verifiedBytes = totalVerifiedBytes,
                        estimatedRealBytes = estimatedRealBytes,
                        writeSpeedMBps = writeSpeedMBps,
                        readSpeedMBps = readSpeedMBps,
                        elapsedMillis = (System.currentTimeMillis() - startWallMs).coerceAtLeast(1L),
                        isCacheUncertain = cacheUncertain,
                        cacheNote = cacheNote,
                        detailMessage = finalDetail.ifBlank { "Stopped before completing." },
                        cleanupComplete = cleanupOk,
                        chunkCount = chunkPlans.size,
                        maxChunkBytes = chunkPlans.maxOfOrNull { it.sizeBytes } ?: 0L
                    )

                    _uiState.update {
                        it.copy(
                            phase = CheckPhase.DONE,
                            progress = if (outcome == DriveCheckOutcome.INCOMPLETE) it.progress else 1f,
                            processedBytes = totalWrittenBytes,
                            verifiedBytes = totalVerifiedBytes,
                            writeSpeedMBps = writeSpeedMBps,
                            readSpeedMBps = readSpeedMBps,
                            etaMillis = null,
                            report = report,
                            hasPendingCleanup = !cleanupOk,
                            statusText = ""
                        )
                    }
                }
            }
        }
    }

    private fun readFully(input: FileInputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = input.read(buffer, total, length - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    /**
     * Best-effort POSIX_FADV_DONTNEED via android.system.Os reflection so the kernel drops
     * clean page-cache entries for this descriptor when the filesystem supports it.
     * Returns true ONLY if the call succeeded with return code 0.
     */
    private fun tryAdviseDontNeed(fd: FileDescriptor, length: Long): Boolean {
        return try {
            val method = Os::class.java.getMethod(
                "posix_fadvise",
                FileDescriptor::class.java,
                Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            // POSIX_FADV_DONTNEED == 4 on Linux/Android
            val rc = method.invoke(null, fd, 0L, length, POSIX_FADV_DONTNEED) as? Int
            rc == 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun cleanupCreatedFiles(
        treeUri: Uri,
        folder: DocumentFile?,
        folderName: String?,
        createdFiles: List<DocumentFile>
    ): Boolean {
        var allRemoved = true
        for (doc in createdFiles) {
            try {
                if (doc.exists() && !doc.delete()) allRemoved = false
            } catch (_: Throwable) {
                allRemoved = false
            }
        }
        if (folderName != null && folderName.startsWith(DriveCheckCleanupStore.FOLDER_PREFIX)) {
            val targetFolder = folder ?: runCatching {
                DocumentFile.fromTreeUri(context, treeUri)?.findFile(folderName)
            }.getOrNull()
            if (targetFolder != null) {
                try {
                    if (targetFolder.exists()) {
                        // Only delete check_*.bin files inside our tracked folder.
                        targetFolder.listFiles().forEach { child ->
                            val n = child.name.orEmpty()
                            if (n.startsWith("check_") && n.endsWith(".bin")) {
                                if (!child.delete()) allRemoved = false
                            }
                        }
                        if (!targetFolder.delete()) allRemoved = false
                    }
                } catch (_: Throwable) {
                    allRemoved = false
                }
            }
        }
        return allRemoved
    }

    private fun cleanupPendingRunIfPossible(overrideUri: Uri? = null) {
        val pending = cleanupStore.loadPendingRun() ?: run {
            _uiState.update { it.copy(hasPendingCleanup = false) }
            return
        }
        val uri = overrideUri?.takeIf { it.toString() == pending.treeUriString }
            ?: Uri.parse(pending.treeUriString)
        val removed = try {
            val root = DocumentFile.fromTreeUri(context, uri) ?: return
            if (!root.exists()) {
                _uiState.update { it.copy(hasPendingCleanup = true) }
                return
            }
            val folder = root.findFile(pending.folderName)
            if (folder == null || !folder.exists()) {
                true
            } else {
                var ok = true
                folder.listFiles().forEach { child ->
                    val name = child.name.orEmpty()
                    if (name in pending.fileNames || (name.startsWith("check_") && name.endsWith(".bin"))) {
                        if (!child.delete()) ok = false
                    }
                }
                if (!folder.delete()) ok = false
                ok
            }
        } catch (_: Throwable) {
            false
        }
        if (removed) {
            cleanupStore.clear()
            _uiState.update {
                it.copy(
                    hasPendingCleanup = false,
                    infoMessage = if (overrideUri == null) "Removed leftover test files from an earlier check." else it.infoMessage
                )
            }
        } else {
            _uiState.update { it.copy(hasPendingCleanup = true) }
        }
    }

    private fun resolveDriveInfo(treeUri: Uri): DriveTargetInfo? {
        return try {
            val docFile = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            if (!docFile.exists()) return null

            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            var displayName = docFile.name?.takeIf { it.isNotBlank() } ?: "Selected drive"
            var totalBytes = 0L
            var freeBytes = 0L
            var isRemovableHint = false

            // 1) Query SAF roots provider for accurate capacity/free space and friendly volume label.
            val rootUri = runCatching { DocumentsContract.buildRootsUri(treeUri.authority) }.getOrNull()
            if (rootUri != null) {
                runCatching {
                    context.contentResolver.query(
                        rootUri,
                        arrayOf(
                            DocumentsContract.Root.COLUMN_ROOT_ID,
                            DocumentsContract.Root.COLUMN_TITLE,
                            DocumentsContract.Root.COLUMN_CAPACITY_BYTES,
                            DocumentsContract.Root.COLUMN_AVAILABLE_BYTES,
                            DocumentsContract.Root.COLUMN_FLAGS
                        ),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_ROOT_ID)
                        val titleIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_TITLE)
                        val capIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_CAPACITY_BYTES)
                        val availIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES)
                        val flagsIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_FLAGS)
                        val targetRootId = treeDocId.substringBefore(':')
                        while (cursor.moveToNext()) {
                            val rId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                            if (rId.equals(targetRootId, ignoreCase = true) ||
                                (targetRootId == "primary" && rId == "primary")
                            ) {
                                if (titleIdx >= 0) {
                                    cursor.getString(titleIdx)?.takeIf { it.isNotBlank() }?.let {
                                        if (displayName == "Selected drive" || displayName == targetRootId) {
                                            displayName = it
                                        }
                                    }
                                }
                                if (capIdx >= 0 && !cursor.isNull(capIdx)) {
                                    totalBytes = cursor.getLong(capIdx).coerceAtLeast(0L)
                                }
                                if (availIdx >= 0 && !cursor.isNull(availIdx)) {
                                    freeBytes = cursor.getLong(availIdx).coerceAtLeast(0L)
                                }
                                if (flagsIdx >= 0 && !cursor.isNull(flagsIdx)) {
                                    val flags = cursor.getInt(flagsIdx)
                                    isRemovableHint = (flags and DocumentsContract.Root.FLAG_SUPPORTS_EJECT) != 0 ||
                                        !targetRootId.equals("primary", ignoreCase = true)
                                }
                                break
                            }
                        }
                    }
                }
            }

            // 2) Fallback via StatFs for ExternalStorageProvider UUID paths.
            if (totalBytes <= 0L || freeBytes <= 0L) {
                val volId = treeDocId.substringBefore(':')
                val subPath = treeDocId.substringAfter(':', "").trim('/')
                val baseDir = if (volId.equals("primary", ignoreCase = true)) {
                    Environment.getExternalStorageDirectory()
                } else {
                    File("/storage/$volId")
                }
                val resolvedPath = if (subPath.isNotEmpty()) File(baseDir, subPath) else baseDir
                if (resolvedPath.exists()) {
                    runCatching {
                        val stat = StatFs(resolvedPath.absolutePath)
                        if (totalBytes <= 0L) totalBytes = stat.totalBytes
                        if (freeBytes <= 0L) freeBytes = stat.availableBytes
                        if (volId != "primary") isRemovableHint = true
                    }
                }
            }

            DriveTargetInfo(
                treeUriString = treeUri.toString(),
                displayName = displayName,
                claimedTotalBytes = totalBytes,
                availableBytes = freeBytes,
                isRemovableHint = isRemovableHint
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun readDeviceRamBytes(): Long {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return 0L
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.totalMem
        }.getOrDefault(0L)
    }

    override fun onCleared() {
        cancelRequested = true
        activeJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val POSIX_FADV_DONTNEED = 4
        private const val UI_UPDATE_INTERVAL_MS = 120L
    }
}
