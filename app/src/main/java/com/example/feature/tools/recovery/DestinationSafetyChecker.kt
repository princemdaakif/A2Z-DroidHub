package com.example.feature.tools.recovery

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.system.Os
import androidx.documentfile.provider.DocumentFile
import com.example.feature.tools.multiboot.formatBinarySize
import java.io.File

data class DestinationCheckResult(
    val isSameAsSourceDrive: Boolean,
    val displayName: String,
    val availableBytes: Long?,
    val blockReason: String? = null
)

object DestinationSafetyChecker {

    /**
     * Checks whether the picked SAF tree folder lives on a different drive from [sourceDrive]
     * and estimates free space on the destination volume.
     */
    fun inspectDestination(
        context: Context,
        treeUri: Uri,
        sourceDrive: RecoveryUsbDriveInfo?
    ): DestinationCheckResult {
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val volumeIdPart = treeId.substringBefore(':', missingDelimiterValue = "").trim()
        val folderPathPart = treeId.substringAfter(':', missingDelimiterValue = "").trim()
        val docFile = DocumentFile.fromTreeUri(context, treeUri)
        val folderLabel = buildString {
            when {
                volumeIdPart.equals("primary", ignoreCase = true) -> append("Phone storage")
                volumeIdPart.isNotBlank() -> append(volumeIdPart)
                else -> append(docFile?.name ?: "Selected folder")
            }
            if (folderPathPart.isNotBlank()) {
                append(" / ")
                append(folderPathPart)
            }
        }

        // Primary emulated internal phone storage is always distinct from a USB OTG drive
        if (volumeIdPart.equals("primary", ignoreCase = true) || volumeIdPart.equals("home", ignoreCase = true)) {
            val freeBytes = queryTreeFreeBytes(context, treeUri)
            return DestinationCheckResult(
                isSameAsSourceDrive = false,
                displayName = folderLabel,
                availableBytes = freeBytes
            )
        }

        val storageManager = context.getSystemService(StorageManager::class.java)
        val matchedVolume = if (storageManager != null) {
            storageManager.storageVolumes.firstOrNull { vol ->
                val uuid = vol.uuid.orEmpty()
                uuid.isNotBlank() && uuid.equals(volumeIdPart, ignoreCase = true)
            }
        } else null

        if (matchedVolume != null && matchedVolume.isPrimary) {
            val freeBytes = queryTreeFreeBytes(context, treeUri)
            return DestinationCheckResult(
                isSameAsSourceDrive = false,
                displayName = "${matchedVolume.getDescription(context)} / $folderPathPart".trimEnd(' ', '/'),
                availableBytes = freeBytes
            )
        }

        // 1. Direct FAT/exFAT/NTFS volume serial number comparison against source USB boot sector(s)
        if (sourceDrive != null && volumeIdPart.isNotBlank() &&
            sourceDrive.volumeSerialIds.any { it.equals(volumeIdPart, ignoreCase = true) }
        ) {
            return DestinationCheckResult(
                isSameAsSourceDrive = true,
                displayName = folderLabel,
                availableBytes = null,
                blockReason = "This folder is on the same USB drive (${sourceDrive.displayName}). Choose phone storage or another drive so recovered files never overwrite deleted data."
            )
        }

        // 2. Fallback heuristic: if SAF volume is removable external storage and its description or total size matches source USB
        if (matchedVolume != null && matchedVolume.isRemovable && sourceDrive != null) {
            val desc = matchedVolume.getDescription(context)
            val srcName = sourceDrive.displayName
            val nameMatch = desc.isNotBlank() &&
                (srcName.contains(desc, ignoreCase = true) || desc.contains(srcName, ignoreCase = true))
            val dirSize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                matchedVolume.directory?.let { runCatching { StatFs(it.absolutePath).totalBytes }.getOrNull() }
            } else null
            val sizeClose = dirSize != null && sourceDrive.totalBytes > 0L &&
                kotlin.math.abs(dirSize - sourceDrive.totalBytes) <= (sourceDrive.totalBytes / 10L)

            if (nameMatch || (sourceDrive.volumeSerialIds.isEmpty() && sizeClose)) {
                return DestinationCheckResult(
                    isSameAsSourceDrive = true,
                    displayName = desc,
                    availableBytes = null,
                    blockReason = "Blocked: $desc matches the scanned source USB drive (${formatBinarySize(sourceDrive.totalBytes)}). Pick phone storage or a different drive."
                )
            }
        }

        // 3. Reject non-external-storage raw USB provider URIs that might point directly at USB host documents
        val authority = treeUri.authority.orEmpty()
        if (authority.contains("mtp", ignoreCase = true) && sourceDrive != null) {
            return DestinationCheckResult(
                isSameAsSourceDrive = true,
                displayName = folderLabel,
                availableBytes = null,
                blockReason = "Choose phone storage or a different storage drive instead of the source USB connection."
            )
        }

        val freeBytes = queryTreeFreeBytes(context, treeUri)
        val prettyLabel = if (matchedVolume != null) {
            val d = matchedVolume.getDescription(context)
            if (folderPathPart.isNotBlank()) "$d / $folderPathPart" else d
        } else {
            folderLabel
        }
        return DestinationCheckResult(
            isSameAsSourceDrive = false,
            displayName = prettyLabel,
            availableBytes = freeBytes
        )
    }

    fun queryTreeFreeBytes(context: Context, treeUri: Uri): Long? {
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        if (treeId.startsWith("primary:", ignoreCase = true)) {
            val rel = treeId.substringAfter(':', "")
            val extDir = android.os.Environment.getExternalStorageDirectory()
            val candidate = if (rel.isBlank()) extDir else File(extDir, rel)
            val statTarget = if (candidate.exists()) candidate else extDir
            return runCatching { StatFs(statTarget.absolutePath).availableBytes }.getOrNull()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val volId = treeId.substringBefore(':', "")
            val sm = context.getSystemService(StorageManager::class.java)
            val volDir = sm?.storageVolumes
                ?.firstOrNull { it.uuid.equals(volId, ignoreCase = true) }
                ?.directory
            if (volDir != null && volDir.exists()) {
                return runCatching { StatFs(volDir.absolutePath).availableBytes }.getOrNull()
            }
        }
        return runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            val probe = rootDoc.createFile("application/octet-stream", ".droidhub_space_probe") ?: return null
            try {
                context.contentResolver.openFileDescriptor(probe.uri, "rwt")?.use { pfd ->
                    val stat = Os.fstatvfs(pfd.fileDescriptor)
                    stat.f_bavail * stat.f_frsize
                }
            } finally {
                runCatching { probe.delete() }
            }
        }.getOrNull()
    }
}
