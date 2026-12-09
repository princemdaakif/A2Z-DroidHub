package com.example.feature.tools.storage

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.StorageScanSnapshotEntity
import com.example.feature.home.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class CleanerItemCategory(val label: String) {
    APP_CACHE("App cache & temp"),
    LARGE_FILE("Large files (>50 MB)"),
    DUPLICATE("Duplicate files"),
    OLD_APK("Old APKs (Downloads)"),
    JUNK_TEMP("Logs, .tmp & thumbnails"),
    EMPTY_FOLDER("Empty folders"),
    OLD_SCREENSHOT("Old screenshots"),
    WHATSAPP_IMAGES("WhatsApp Images"),
    WHATSAPP_VIDEO("WhatsApp Video"),
    WHATSAPP_DOCS("WhatsApp Documents"),
    WHATSAPP_VOICE("WhatsApp Voice Notes"),
    WHATSAPP_STATUS("WhatsApp Status")
}

@Immutable
data class CleanerCandidateItem(
    val id: String,
    val name: String,
    val pathOrLabel: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val category: CleanerItemCategory,
    val contentUri: Uri? = null,
    val filePath: String? = null,
    val docUri: Uri? = null,
    val duplicateGroupHash: String? = null,
    val isKeepOneProtected: Boolean = false
) {
    val canBatchTrashViaMediaStore: Boolean
        get() = contentUri != null
}

@Immutable
data class AppStorageEntry(
    val packageName: String,
    val appName: String,
    val totalBytes: Long,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val lastUsedMs: Long,
    val isSystemApp: Boolean
)

@Immutable
data class StorageBreakdown(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val imagesBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val documentsBytes: Long = 0L,
    val downloadsBytes: Long = 0L,
    val apksBytes: Long = 0L,
    val appsBytes: Long = 0L
)

@Immutable
data class StorageCleanerScanResult(
    val breakdown: StorageBreakdown = StorageBreakdown(),
    val items: List<CleanerCandidateItem> = emptyList(),
    val reclaimableBytes: Long = 0L,
    val duplicateGroupCount: Int = 0,
    val hasMediaPermissions: Boolean = false,
    val hasUsageAccess: Boolean = false,
    val scannedAtMs: Long = System.currentTimeMillis()
)

object StorageCleanerRules {
    const val LARGE_FILE_THRESHOLD_BYTES: Long = 50L * 1024L * 1024L
    const val MS_PER_DAY: Long = 24L * 60L * 60L * 1000L

    private val PROTECTED_SEGMENTS = setOf(
        "android", "data", "obb", "dcim", "pictures", "movies", "music",
        "documents", "download", "downloads", "alarms", "notifications",
        "ringtones", "podcasts", "audiobooks", "recordings", "lost+found"
    )

    fun isProtectedSystemPath(path: String): Boolean {
        val normalized = path.trim().replace('\\', '/').trimEnd('/').lowercase(Locale.US)
        if (normalized.isEmpty() || normalized == "/") return true
        if (normalized.startsWith("/system") ||
            normalized.startsWith("/vendor") ||
            normalized.startsWith("/product") ||
            normalized.startsWith("/apex") ||
            normalized.startsWith("/data/system")
        ) return true
        val extRoot = Environment.getExternalStorageDirectory()?.absolutePath
            ?.replace('\\', '/')?.trimEnd('/')?.lowercase(Locale.US)
        if (extRoot != null && normalized == extRoot) return true
        val rel = if (extRoot != null && normalized.startsWith("$extRoot/")) {
            normalized.removePrefix("$extRoot/")
        } else normalized.trimStart('/')
        if (rel.isEmpty() || rel in PROTECTED_SEGMENTS) return true
        if (rel == "android/data" || rel == "android/obb" || rel == "android/media") return true
        return false
    }

    fun isOlderThanDays(modifiedMs: Long, thresholdDays: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (modifiedMs <= 0L || thresholdDays <= 0) return false
        val normalizedMs = if (modifiedMs < 10_000_000_000L) modifiedMs * 1000L else modifiedMs
        return (nowMs - normalizedMs) >= thresholdDays.toLong() * MS_PER_DAY
    }

    fun classifyWhatsAppSubfolder(pathLower: String): CleanerItemCategory? {
        if (!pathLower.contains("whatsapp")) return null
        return when {
            pathLower.contains(".statuses") || pathLower.contains("/status/") -> CleanerItemCategory.WHATSAPP_STATUS
            pathLower.contains("whatsapp voice notes") -> CleanerItemCategory.WHATSAPP_VOICE
            pathLower.contains("whatsapp video") -> CleanerItemCategory.WHATSAPP_VIDEO
            pathLower.contains("whatsapp documents") -> CleanerItemCategory.WHATSAPP_DOCS
            pathLower.contains("whatsapp images") -> CleanerItemCategory.WHATSAPP_IMAGES
            else -> null
        }
    }

    fun isScreenshotPath(pathLower: String, nameLower: String): Boolean {
        return pathLower.contains("/screenshots") ||
            pathLower.contains("screenshot") ||
            nameLower.startsWith("screenshot")
    }

    fun buildDuplicateGroups(
        candidates: List<CleanerCandidateItem>,
        hashLookup: (CleanerCandidateItem) -> String?
    ): List<CleanerCandidateItem> {
        val bySize = candidates
            .filter { it.sizeBytes > 1024L }
            .groupBy { it.sizeBytes }
            .filterValues { it.size > 1 }
        if (bySize.isEmpty()) return emptyList()

        val result = mutableListOf<CleanerCandidateItem>()
        bySize.values.forEach { sameSizeList ->
            val byHash = sameSizeList
                .mapNotNull { item -> hashLookup(item)?.let { h -> h to item } }
                .groupBy({ it.first }, { it.second })
                .filterValues { it.size > 1 }

            byHash.forEach { (hash, group) ->
                val sorted = group.sortedWith(
                    compareByDescending<CleanerCandidateItem> { it.modifiedMs }
                        .thenBy { it.name }
                )
                sorted.forEachIndexed { idx, entry ->
                    result += entry.copy(
                        category = CleanerItemCategory.DUPLICATE,
                        duplicateGroupHash = hash,
                        isKeepOneProtected = idx == 0
                    )
                }
            }
        }
        return result
    }

    fun formatCompactBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        return formatBytes(bytes)
    }
}

@Singleton
class StorageCleanerEngine @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context
) {
    fun hasMediaPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_AUDIO
            ).any {
                context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
            }
        } else {
            context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasUsageAccess(): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    suspend fun collectBreakdown(hasMediaPerm: Boolean = hasMediaPermissions()): StorageBreakdown =
        withContext(Dispatchers.IO) {
            var totalBytes = 0L
            var freeBytes = 0L
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                    if (ssm != null) {
                        totalBytes = ssm.getTotalBytes(StorageManager.UUID_DEFAULT)
                        freeBytes = ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
                    }
                }
            }
            if (totalBytes <= 0L) {
                runCatching {
                    val stat = StatFs(Environment.getDataDirectory().path)
                    totalBytes = stat.totalBytes
                    freeBytes = stat.availableBytes
                }
            }
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

            val imagesBytes = if (hasMediaPerm) sumMediaStoreBucket(MediaStore.Images.Media.EXTERNAL_CONTENT_URI) else 0L
            val videosBytes = if (hasMediaPerm) sumMediaStoreBucket(MediaStore.Video.Media.EXTERNAL_CONTENT_URI) else 0L
            val audioBytes = if (hasMediaPerm) sumMediaStoreBucket(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) else 0L
            val apksBytes = sumFilesExtensionSize(".apk")
            val docsBytes = sumDocumentsSize()
            val downloadsBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                sumMediaStoreDownloads()
            } else {
                sumDirectorySize(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
            }
            val appsBytes = computeInstalledAppsTotalBytes().coerceAtLeast(
                (usedBytes - imagesBytes - videosBytes - audioBytes - docsBytes - downloadsBytes - apksBytes).coerceAtLeast(0L)
            )

            StorageBreakdown(
                totalBytes = totalBytes,
                usedBytes = usedBytes,
                freeBytes = freeBytes,
                imagesBytes = imagesBytes,
                videosBytes = videosBytes,
                audioBytes = audioBytes,
                documentsBytes = docsBytes,
                downloadsBytes = downloadsBytes,
                apksBytes = apksBytes,
                appsBytes = appsBytes
            )
        }

    suspend fun scanAll(
        ageThresholdDays: Int = 90,
        extraTreeUris: List<Uri> = emptyList(),
        quickOnly: Boolean = false
    ): StorageCleanerScanResult = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val hasMedia = hasMediaPermissions()
        val hasUsage = hasUsageAccess()
        val breakdown = collectBreakdown(hasMedia)
        val collected = mutableListOf<CleanerCandidateItem>()

        // 1. This app's cache and temp files
        collected += scanAppCacheAndTempFiles()

        // 2. Old APKs in Downloads & temp/log/thumbnail/empty folders accessible cleanly
        val apkAndJunk = scanDownloadsApksAndJunk(nowMs)
        collected += apkAndJunk

        // Duplicate APKs detection (size pass -> SHA-256 pass with "keep one")
        if (!quickOnly) {
            val apkCandidates = apkAndJunk.filter { it.category == CleanerItemCategory.OLD_APK && it.sizeBytes > 0L }
            if (apkCandidates.size >= 2) {
                collected += StorageCleanerRules.buildDuplicateGroups(apkCandidates) { item ->
                    item.contentUri?.let { sha256Uri(it) } ?: item.filePath?.let { p -> runCatching { sha256Uri(Uri.fromFile(File(p))) }.getOrNull() }
                }
            }
        }

        if (hasMedia) {
            val allMedia = queryAllSharedMedia(nowMs)

            // 3. Large files > 50 MB from MediaStore
            collected += allMedia.filter { it.sizeBytes >= StorageCleanerRules.LARGE_FILE_THRESHOLD_BYTES }
                .map { it.copy(id = "large_${it.id}", category = CleanerItemCategory.LARGE_FILE) }

            // 4. Old screenshots & WhatsApp media older than 30/90/180 days
            allMedia.forEach { entry ->
                val pathLower = entry.pathOrLabel.lowercase(Locale.US)
                val nameLower = entry.name.lowercase(Locale.US)
                val waCategory = StorageCleanerRules.classifyWhatsAppSubfolder(pathLower)
                if (waCategory != null && StorageCleanerRules.isOlderThanDays(entry.modifiedMs, ageThresholdDays, nowMs)) {
                    collected += entry.copy(id = "wa_${entry.id}", category = waCategory)
                } else if (StorageCleanerRules.isScreenshotPath(pathLower, nameLower) &&
                    StorageCleanerRules.isOlderThanDays(entry.modifiedMs, ageThresholdDays, nowMs)
                ) {
                    collected += entry.copy(id = "shot_${entry.id}", category = CleanerItemCategory.OLD_SCREENSHOT)
                }
            }

            // 5. Duplicates (size pass -> SHA-256 pass with "keep one")
            if (!quickOnly) {
                val dupSource = allMedia.filter { it.sizeBytes in 4096L..(512L * 1024L * 1024L) }
                collected += StorageCleanerRules.buildDuplicateGroups(dupSource) { item ->
                    item.contentUri?.let { sha256Uri(it) }
                }
            }
        }

        // 6. Optional SAF-granted WhatsApp / Download directories
        extraTreeUris.forEach { treeUri ->
            collected += scanSafTreeForOldMediaAndJunk(treeUri, ageThresholdDays, nowMs)
        }

        val deduped = collected.distinctBy { it.id }
        val reclaimable = deduped
            .filter { !it.isKeepOneProtected }
            .distinctBy { it.contentUri?.toString() ?: it.filePath ?: it.docUri?.toString() ?: it.id }
            .sumOf { it.sizeBytes }
        val dupGroups = deduped.mapNotNull { it.duplicateGroupHash }.distinct().size

        StorageCleanerScanResult(
            breakdown = breakdown,
            items = deduped,
            reclaimableBytes = reclaimable,
            duplicateGroupCount = dupGroups,
            hasMediaPermissions = hasMedia,
            hasUsageAccess = hasUsage,
            scannedAtMs = nowMs
        )
    }

    suspend fun loadInstalledApps(hasUsage: Boolean = hasUsageAccess()): List<AppStorageEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val usageMap: Map<String, Long> = if (hasUsage) {
                runCatching {
                    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                    val now = System.currentTimeMillis()
                    usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 90L * StorageCleanerRules.MS_PER_DAY, now)
                        .orEmpty()
                        .groupBy { it.packageName }
                        .mapValues { (_, list) -> list.maxOfOrNull { it.lastTimeUsed } ?: 0L }
                }.getOrDefault(emptyMap())
            } else emptyMap()

            val ssm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            } else null

            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            apps.mapNotNull { appInfo ->
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                var appBytes = 0L
                var dataBytes = 0L
                var cacheBytes = 0L
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ssm != null && hasUsage) {
                    runCatching {
                        val stats = ssm.queryStatsForPackage(
                            appInfo.storageUuid,
                            appInfo.packageName,
                            Process.myUserHandle()
                        )
                        appBytes = stats.appBytes
                        dataBytes = stats.dataBytes
                        cacheBytes = stats.cacheBytes
                    }
                }
                if (appBytes == 0L) {
                    appBytes = runCatching { File(appInfo.sourceDir).length() }.getOrDefault(0L)
                }
                val total = appBytes + dataBytes
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(appInfo.packageName)
                AppStorageEntry(
                    packageName = appInfo.packageName,
                    appName = label,
                    totalBytes = total,
                    appBytes = appBytes,
                    dataBytes = dataBytes,
                    cacheBytes = cacheBytes,
                    lastUsedMs = usageMap[appInfo.packageName] ?: 0L,
                    isSystemApp = isSystem
                )
            }.sortedByDescending { it.totalBytes }
        }

    fun toSnapshotEntity(result: StorageCleanerScanResult): StorageScanSnapshotEntity {
        val b = result.breakdown
        return StorageScanSnapshotEntity(
            id = "latest",
            totalBytes = b.totalBytes,
            usedBytes = b.usedBytes,
            freeBytes = b.freeBytes,
            reclaimableBytes = result.reclaimableBytes,
            imagesBytes = b.imagesBytes,
            videosBytes = b.videosBytes,
            audioBytes = b.audioBytes,
            documentsBytes = b.documentsBytes,
            downloadsBytes = b.downloadsBytes,
            apksBytes = b.apksBytes,
            appsBytes = b.appsBytes,
            updatedAtMs = result.scannedAtMs
        )
    }

    private fun scanAppCacheAndTempFiles(): List<CleanerCandidateItem> {
        val results = mutableListOf<CleanerCandidateItem>()
        val cacheDirs = listOfNotNull(context.cacheDir, context.externalCacheDir)
        cacheDirs.forEach { dir ->
            dir.walkTopDown()
                .filter { it.isFile && it.length() > 0L }
                .take(400)
                .forEach { file ->
                    results += CleanerCandidateItem(
                        id = "appcache_${file.absolutePath.hashCode()}",
                        name = file.name,
                        pathOrLabel = "App cache / ${file.parentFile?.name.orEmpty()}",
                        sizeBytes = file.length(),
                        modifiedMs = file.lastModified(),
                        category = CleanerItemCategory.APP_CACHE,
                        filePath = file.absolutePath
                    )
                }
        }
        context.filesDir?.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".tmp", true) || f.name.endsWith(".log", true))) {
                results += CleanerCandidateItem(
                    id = "apptmp_${f.absolutePath.hashCode()}",
                    name = f.name,
                    pathOrLabel = "App temp file",
                    sizeBytes = f.length(),
                    modifiedMs = f.lastModified(),
                    category = CleanerItemCategory.APP_CACHE,
                    filePath = f.absolutePath
                )
            }
        }
        return results
    }

    private fun scanDownloadsApksAndJunk(nowMs: Long): List<CleanerCandidateItem> {
        val results = mutableListOf<CleanerCandidateItem>()
        val filesUri = MediaStore.Files.getContentUri("external")
        val projection = mutableListOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.Files.FileColumns.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            projection += MediaStore.Files.FileColumns.DATA
        }
        val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.apk' OR " +
            "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.tmp' OR " +
            "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.log'"
        runCatching {
            context.contentResolver.query(filesUri, projection.toTypedArray(), selection, null, null)?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIdx = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val modIdx = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val pathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    c.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                }
                while (c.moveToNext()) {
                    val id = c.getLong(idIdx)
                    val name = c.getString(nameIdx) ?: continue
                    val size = c.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = c.getLong(modIdx) * 1000L
                    val relPath = if (pathIdx >= 0) c.getString(pathIdx).orEmpty() else ""
                    val lower = name.lowercase(Locale.US)
                    val pathLower = relPath.lowercase(Locale.US)
                    val uri = ContentUris.withAppendedId(filesUri, id)

                    when {
                        lower.endsWith(".apk") && (pathLower.contains("download") || pathLower.isEmpty()) -> {
                            results += CleanerCandidateItem(
                                id = "apk_$id",
                                name = name,
                                pathOrLabel = relPath.ifBlank { "Downloads/" },
                                sizeBytes = size,
                                modifiedMs = modMs,
                                category = CleanerItemCategory.OLD_APK,
                                contentUri = uri
                            )
                        }
                        (lower.endsWith(".tmp") || lower.endsWith(".log")) && !StorageCleanerRules.isProtectedSystemPath(relPath) -> {
                            results += CleanerCandidateItem(
                                id = "junk_$id",
                                name = name,
                                pathOrLabel = relPath.ifBlank { "Shared storage" },
                                sizeBytes = size,
                                modifiedMs = modMs,
                                category = CleanerItemCategory.JUNK_TEMP,
                                contentUri = uri
                            )
                        }
                    }
                }
            }
        }

        // Also inspect accessible app/public directories for empty folders & .thumbnails
        val accessibleRoots = buildList {
            context.getExternalFilesDir(null)?.let { add(it) }
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.takeIf { it.canRead() }?.let { add(it) }
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)?.takeIf { it.canRead() }?.let { add(File(it, ".thumbnails")) }
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)?.takeIf { it.canRead() }?.let { add(File(it, ".thumbnails")) }
        }.filter { it.exists() && it.canRead() }

        accessibleRoots.forEach { root ->
            runCatching {
                root.walkTopDown().maxDepth(4).forEach { f ->
                    val abs = f.absolutePath
                    if (StorageCleanerRules.isProtectedSystemPath(abs)) return@forEach
                    if (f.isDirectory) {
                        val children = f.listFiles()
                        if (children != null && children.isEmpty()) {
                            results += CleanerCandidateItem(
                                id = "empty_${abs.hashCode()}",
                                name = f.name,
                                pathOrLabel = abs,
                                sizeBytes = 4096L,
                                modifiedMs = f.lastModified().takeIf { it > 0L } ?: nowMs,
                                category = CleanerItemCategory.EMPTY_FOLDER,
                                filePath = abs
                            )
                        }
                    } else if (f.isFile && (abs.contains(".thumbnails") || f.name.endsWith(".tmp", true) || f.name.endsWith(".log", true))) {
                        results += CleanerCandidateItem(
                            id = "ftmp_${abs.hashCode()}",
                            name = f.name,
                            pathOrLabel = f.parentFile?.name.orEmpty(),
                            sizeBytes = f.length(),
                            modifiedMs = f.lastModified(),
                            category = CleanerItemCategory.JUNK_TEMP,
                            filePath = abs
                        )
                    }
                }
            }
        }
        return results
    }

    private fun queryAllSharedMedia(nowMs: Long): List<CleanerCandidateItem> {
        val list = mutableListOf<CleanerCandidateItem>()
        val queries = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "img",
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "vid",
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "aud"
        )
        queries.forEach { (uri, prefix) ->
            val proj = mutableListOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                proj += MediaStore.MediaColumns.RELATIVE_PATH
            } else {
                @Suppress("DEPRECATION")
                proj += MediaStore.MediaColumns.DATA
            }
            runCatching {
                context.contentResolver.query(uri, proj.toTypedArray(), "${MediaStore.MediaColumns.SIZE} > 0", null, null)?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val modIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val pathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else {
                        @Suppress("DEPRECATION")
                        c.getColumnIndex(MediaStore.MediaColumns.DATA)
                    }
                    while (c.moveToNext()) {
                        val id = c.getLong(idIdx)
                        val name = c.getString(nameIdx) ?: continue
                        val size = c.getLong(sizeIdx)
                        val modMs = c.getLong(modIdx) * 1000L
                        val path = if (pathIdx >= 0) c.getString(pathIdx).orEmpty() else ""
                        if (StorageCleanerRules.isProtectedSystemPath(path)) continue
                        list += CleanerCandidateItem(
                            id = "${prefix}_$id",
                            name = name,
                            pathOrLabel = "$path$name",
                            sizeBytes = size,
                            modifiedMs = if (modMs > 0L) modMs else nowMs,
                            category = CleanerItemCategory.LARGE_FILE,
                            contentUri = ContentUris.withAppendedId(uri, id)
                        )
                    }
                }
            }
        }
        return list
    }

    private fun scanSafTreeForOldMediaAndJunk(
        treeUri: Uri,
        ageThresholdDays: Int,
        nowMs: Long
    ): List<CleanerCandidateItem> {
        val results = mutableListOf<CleanerCandidateItem>()
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return results
        fun walk(dir: DocumentFile, rel: String, depth: Int) {
            if (depth > 4) return
            val children = dir.listFiles()
            if (children.isEmpty() && depth > 0 && !StorageCleanerRules.isProtectedSystemPath(rel)) {
                results += CleanerCandidateItem(
                    id = "saf_empty_${dir.uri}",
                    name = dir.name ?: "Empty folder",
                    pathOrLabel = rel,
                    sizeBytes = 4096L,
                    modifiedMs = dir.lastModified(),
                    category = CleanerItemCategory.EMPTY_FOLDER,
                    docUri = dir.uri
                )
                return
            }
            children.forEach { child ->
                val name = child.name ?: return@forEach
                val childRel = "$rel/$name"
                if (child.isDirectory) {
                    walk(child, childRel, depth + 1)
                } else if (child.isFile) {
                    val lower = name.lowercase(Locale.US)
                    val waCat = StorageCleanerRules.classifyWhatsAppSubfolder(childRel.lowercase(Locale.US))
                    when {
                        waCat != null && StorageCleanerRules.isOlderThanDays(child.lastModified(), ageThresholdDays, nowMs) -> {
                            results += CleanerCandidateItem(
                                id = "saf_${child.uri}",
                                name = name,
                                pathOrLabel = childRel,
                                sizeBytes = child.length(),
                                modifiedMs = child.lastModified(),
                                category = waCat,
                                docUri = child.uri
                            )
                        }
                        lower.endsWith(".tmp") || lower.endsWith(".log") -> {
                            results += CleanerCandidateItem(
                                id = "saf_tmp_${child.uri}",
                                name = name,
                                pathOrLabel = childRel,
                                sizeBytes = child.length(),
                                modifiedMs = child.lastModified(),
                                category = CleanerItemCategory.JUNK_TEMP,
                                docUri = child.uri
                            )
                        }
                    }
                }
            }
        }
        walk(root, root.name ?: "Folder", 0)
        return results
    }

    private fun sumMediaStoreBucket(uri: Uri): Long {
        var total = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                if (idx >= 0) {
                    while (c.moveToNext()) total += c.getLong(idx).coerceAtLeast(0L)
                }
            }
        }
        return total
    }

    private fun sumMediaStoreDownloads(): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0L
        var total = 0L
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns.SIZE),
                null,
                null,
                null
            )?.use { c ->
                val idx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                if (idx >= 0) while (c.moveToNext()) total += c.getLong(idx).coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun sumFilesExtensionSize(ext: String): Long {
        var total = 0L
        runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.Files.FileColumns.SIZE),
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?",
                arrayOf("%$ext"),
                null
            )?.use { c ->
                val idx = c.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                if (idx >= 0) while (c.moveToNext()) total += c.getLong(idx).coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun sumDocumentsSize(): Long {
        var total = 0L
        val docExts = listOf("%.pdf", "%.doc", "%.docx", "%.xls", "%.xlsx", "%.ppt", "%.pptx", "%.txt", "%.csv")
        val sel = docExts.joinToString(" OR ") { "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?" }
        runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.Files.FileColumns.SIZE),
                sel,
                docExts.toTypedArray(),
                null
            )?.use { c ->
                val idx = c.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                if (idx >= 0) while (c.moveToNext()) total += c.getLong(idx).coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun sumDirectorySize(dir: File?): Long {
        if (dir == null || !dir.exists() || !dir.canRead()) return 0L
        return runCatching {
            dir.walkTopDown().maxDepth(3).filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    private fun computeInstalledAppsTotalBytes(): Long {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasUsageAccess()) {
            val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            if (ssm != null) {
                var sum = 0L
                context.packageManager.getInstalledApplications(0).forEach { app ->
                    runCatching {
                        val st = ssm.queryStatsForPackage(app.storageUuid, app.packageName, Process.myUserHandle())
                        sum += st.appBytes + st.dataBytes
                    }
                }
                if (sum > 0L) return sum
            }
        }
        return context.packageManager.getInstalledApplications(0).sumOf { app ->
            runCatching { File(app.sourceDir).length() }.getOrDefault(0L)
        }
    }

    private fun sha256Uri(uri: Uri): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16_384)
        context.contentResolver.openInputStream(uri)?.use { stream ->
            var read = stream.read(buf)
            while (read > 0) {
                digest.update(buf, 0, read)
                read = stream.read(buf)
            }
        } ?: return null
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}
