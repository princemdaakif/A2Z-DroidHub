package com.example.feature.transfer

import android.Manifest
import android.app.PendingIntent
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.example.core.flavor.FlavorFeatures
import com.example.core.flavor.PlatformBridge
import com.example.feature.store.InstallResultReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

enum class CloneCategory(val label: String, val order: Int) {
    CONTACTS("Contacts", 1),
    CALL_LOGS("Call history", 2),
    SMS_MMS("Messages", 3),
    CALENDAR("Calendar", 4),
    APPS("Apps", 5),
    FILES("Documents", 6),
    MUSIC("Music", 7),
    PHOTOS("Photos", 8),
    VIDEOS("Videos", 9)
}

enum class SendPickerTab(val title: String) {
    APPS("Apps"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    MUSIC("Audio"),
    FILES("Files")
}

enum class StorageDestination(val shortLabel: String) {
    INTERNAL("Internal Storage"),
    SD_CARD("SD Card")
}

@Immutable
data class StorageRootInfo(
    val destination: StorageDestination,
    val label: String,
    val displayPath: String,
    val rootDir: File,
    val saveDir: File,
    val availableBytes: Long
)

@Immutable
data class PickableDeviceItem(
    val id: String,
    val tab: SendPickerTab,
    val name: String,
    val subtitle: String,
    val sizeBytes: Long,
    val file: File,
    val thumbnailUri: Uri? = null,
    val packageName: String? = null
)

@Immutable
data class CloneCategoryCount(
    val category: CloneCategory,
    val count: Int = 0,
    val estimatedBytes: Long = 0L,
    val selected: Boolean = true
)

@Immutable
data class CategoryRestoreResult(
    val category: CloneCategory,
    val restored: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0
)

@Immutable
data class ReceivedAppBundle(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val apkFiles: List<File>,
    val selected: Boolean = true
)

/**
 * Handles Phone Clone scanning, packaging, duplicate-safe restoration,
 * and device media/apps/files browsing for the 5-tab Send picker.
 */
@Singleton
class PhoneCloneEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun hasPermission(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    fun isDefaultSmsApp(): Boolean = PlatformBridge.isDefaultSmsApp(context)

    fun createRequestDefaultSmsIntent(): Intent? = PlatformBridge.createRequestDefaultSmsIntent(context)

    /**
     * Detects Internal Storage and (when mounted) removable SD Card storage roots.
     */
    fun getAvailableStorageDestinations(): List<StorageRootInfo> {
        val list = mutableListOf<StorageRootInfo>()
        val internalSave = getDefaultReceiveDir(StorageDestination.INTERNAL)
        val internalRoot = Environment.getExternalStorageDirectory()?.takeIf { it.exists() } ?: internalSave
        val internalAvail = runCatching { android.os.StatFs(internalSave.absolutePath).availableBytes }.getOrDefault(0L)
        list += StorageRootInfo(
            destination = StorageDestination.INTERNAL,
            label = "Internal Storage",
            displayPath = "Internal Storage/Download/A2Z-DroidHub",
            rootDir = internalRoot,
            saveDir = internalSave,
            availableBytes = internalAvail
        )

        val sdRoot = detectMountedSdCardRoot()
        if (sdRoot != null) {
            val sdSave = resolveSdCardSaveDir(sdRoot)
            val sdAvail = runCatching { android.os.StatFs(sdSave.absolutePath).availableBytes }.getOrDefault(0L)
            list += StorageRootInfo(
                destination = StorageDestination.SD_CARD,
                label = "SD Card",
                displayPath = "SD Card/A2Z-DroidHub",
                rootDir = sdRoot,
                saveDir = sdSave,
                availableBytes = sdAvail
            )
        }
        return list
    }

    private fun detectMountedSdCardRoot(): File? {
        val extDirs = context.getExternalFilesDirs(null).filterNotNull()
        for (dir in extDirs.drop(1)) {
            val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(false)
            val mounted = runCatching { Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED }.getOrDefault(false)
            if (removable && mounted) {
                val path = dir.absolutePath
                val androidIdx = path.indexOf("/Android/")
                if (androidIdx > 0) {
                    val volumeRoot = File(path.substring(0, androidIdx))
                    if (volumeRoot.exists() && volumeRoot.canRead()) return volumeRoot
                }
                return dir
            }
        }
        return null
    }

    private fun resolveSdCardSaveDir(sdRoot: File): File {
        val publicCandidate = File(sdRoot, "A2Z-DroidHub")
        if (runCatching { publicCandidate.mkdirs(); publicCandidate.canWrite() }.getOrDefault(false)) {
            return publicCandidate
        }
        val appExt = context.getExternalFilesDirs(Environment.DIRECTORY_DOWNLOADS)
            .drop(1)
            .firstOrNull { it != null && runCatching { Environment.isExternalStorageRemovable(it) }.getOrDefault(false) }
        return File(appExt ?: sdRoot, "A2Z-DroidHub").apply { mkdirs() }
    }

    /**
     * Loads Apps, Photos, Videos, Audio, and Files (Internal or SD Card) for the 5-tab Send picker.
     */
    suspend fun loadDeviceItemsForSendPicker(
        filesStorage: StorageDestination = StorageDestination.INTERNAL
    ): Map<SendPickerTab, List<PickableDeviceItem>> =
        withContext(Dispatchers.IO) {
            val apps = loadPickableUserApps()
            val photos = queryPickableMedia(
                uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                tab = SendPickerTab.PHOTOS,
                limit = 160
            )
            val videos = queryPickableMedia(
                uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                tab = SendPickerTab.VIDEOS,
                limit = 120
            )
            val music = queryPickableMedia(
                uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                tab = SendPickerTab.MUSIC,
                limit = 160
            )
            val files = loadPickableDownloadFiles(filesStorage)
            mapOf(
                SendPickerTab.APPS to apps,
                SendPickerTab.PHOTOS to photos,
                SendPickerTab.VIDEOS to videos,
                SendPickerTab.MUSIC to music,
                SendPickerTab.FILES to files
            )
        }

    suspend fun loadFilesOnlyForStorage(filesStorage: StorageDestination): List<PickableDeviceItem> =
        withContext(Dispatchers.IO) { loadPickableDownloadFiles(filesStorage) }

    @Suppress("DEPRECATION")
    private fun queryPickableMedia(
        uri: Uri,
        tab: SendPickerTab,
        limit: Int
    ): List<PickableDeviceItem> {
        val list = mutableListOf<PickableDeviceItem>()
        runCatching {
            val cols = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATA
            )
            context.contentResolver.query(
                uri,
                cols,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext() && list.size < limit) {
                    val id = c.getLong(0)
                    val name = c.getString(1).orEmpty()
                    val size = c.getLong(2).coerceAtLeast(0L)
                    val path = c.getString(3) ?: continue
                    val file = File(path)
                    if (!file.exists() || !file.canRead() || file.length() <= 0L) continue
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    list += PickableDeviceItem(
                        id = "${tab.name}:$id",
                        tab = tab,
                        name = name.ifBlank { file.name },
                        subtitle = file.parentFile?.name.orEmpty(),
                        sizeBytes = size.coerceAtLeast(file.length()),
                        file = file,
                        thumbnailUri = contentUri
                    )
                }
            }
        }
        return list
    }

    private fun loadPickableUserApps(): List<PickableDeviceItem> {
        val pm = context.packageManager
        return getUserInstalledApps().mapNotNull { info ->
            val apk = File(info.sourceDir)
            if (!apk.exists() || !apk.canRead()) return@mapNotNull null
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
            val version = runCatching { pm.getPackageInfo(info.packageName, 0).versionName.orEmpty() }.getOrDefault("")
            PickableDeviceItem(
                id = "APPS:${info.packageName}",
                tab = SendPickerTab.APPS,
                name = label,
                subtitle = if (version.isNotBlank()) "v$version" else info.packageName,
                sizeBytes = apk.length(),
                file = apk,
                packageName = info.packageName
            )
        }.sortedBy { it.name.lowercase(Locale.US) }
    }

    private fun loadPickableDownloadFiles(
        storage: StorageDestination = StorageDestination.INTERNAL
    ): List<PickableDeviceItem> {
        val list = mutableListOf<PickableDeviceItem>()
        val roots = if (storage == StorageDestination.SD_CARD) {
            val sd = detectMountedSdCardRoot()
            if (sd != null) {
                listOfNotNull(
                    File(sd, "Download").takeIf { it.exists() },
                    File(sd, "Documents").takeIf { it.exists() },
                    sd
                )
            } else emptyList()
        } else {
            listOfNotNull(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            )
        }
        roots.forEach { dir ->
            runCatching {
                dir.listFiles()
                    ?.filter { it.isFile && it.canRead() && it.length() > 0L }
                    ?.sortedByDescending { it.lastModified() }
                    ?.take(80)
                    ?.forEach { f ->
                        list += PickableDeviceItem(
                            id = "FILES:${f.absolutePath}",
                            tab = SendPickerTab.FILES,
                            name = f.name,
                            subtitle = if (storage == StorageDestination.SD_CARD) "SD · ${dir.name}" else dir.name,
                            sizeBytes = f.length(),
                            file = f
                        )
                    }
            }
        }
        return list.distinctBy { it.id }
    }

    suspend fun scanAvailableCloneData(): List<CloneCategoryCount> = withContext(Dispatchers.IO) {
        val contactsCount = if (hasPermission(Manifest.permission.READ_CONTACTS)) {
            queryCount(ContactsContract.Contacts.CONTENT_URI)
        } else 0

        val callCount = if (hasPermission(Manifest.permission.READ_CALL_LOG)) {
            queryCount(CallLog.Calls.CONTENT_URI)
        } else 0

        val smsCount = if (FlavorFeatures.isFullVersion) {
            PlatformBridge.querySmsCount(context)
        } else 0

        val calCount = if (hasPermission(Manifest.permission.READ_CALENDAR)) {
            queryCount(CalendarContract.Events.CONTENT_URI)
        } else 0

        val photosInfo = queryUriCountAndSize(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        val videosInfo = queryUriCountAndSize(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        val musicInfo = queryUriCountAndSize(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        val filesList = loadPickableDownloadFiles()
        val filesBytes = filesList.sumOf { it.sizeBytes }

        val userApps = getUserInstalledApps()
        val appsBytes = userApps.sumOf { info ->
            val base = File(info.sourceDir).length()
            val splits = info.splitPublicSourceDirs?.sumOf { File(it).length() } ?: 0L
            base + splits
        }

        listOf(
            CloneCategoryCount(CloneCategory.CONTACTS, contactsCount, contactsCount * 512L),
            CloneCategoryCount(CloneCategory.CALL_LOGS, callCount, callCount * 256L),
            CloneCategoryCount(
                category = CloneCategory.SMS_MMS,
                count = smsCount,
                estimatedBytes = smsCount * 512L,
                selected = FlavorFeatures.isFullVersion
            ),
            CloneCategoryCount(CloneCategory.CALENDAR, calCount, calCount * 512L),
            CloneCategoryCount(CloneCategory.APPS, userApps.size, appsBytes),
            CloneCategoryCount(CloneCategory.FILES, filesList.size, filesBytes),
            CloneCategoryCount(CloneCategory.MUSIC, musicInfo.first, musicInfo.second),
            CloneCategoryCount(CloneCategory.PHOTOS, photosInfo.first, photosInfo.second),
            CloneCategoryCount(CloneCategory.VIDEOS, videosInfo.first, videosInfo.second)
        )
    }

    /**
     * Packages selected categories in optimal order (small metadata first, large media last).
     */
    suspend fun buildClonePayload(
        selectedCategories: Set<CloneCategory>
    ): List<TransferItemDescriptor> = withContext(Dispatchers.IO) {
        val stageDir = File(context.cacheDir, "clone_stage").apply {
            deleteRecursively()
            mkdirs()
        }
        val items = mutableListOf<TransferItemDescriptor>()

        if (CloneCategory.CONTACTS in selectedCategories && hasPermission(Manifest.permission.READ_CONTACTS)) {
            val contactsArr = exportContactsJson()
            val f = File(stageDir, "contacts.json")
            f.writeText(contactsArr.toString())
            items += TransferItemDescriptor("clone_meta/contacts.json", CloneCategory.CONTACTS.label, f)

            val vcfFile = File(stageDir, "contacts.vcf")
            vcfFile.writeText(buildContactsVcf(contactsArr))
            items += TransferItemDescriptor("clone_meta/contacts.vcf", CloneCategory.CONTACTS.label, vcfFile)
        }
        if (CloneCategory.CALL_LOGS in selectedCategories && hasPermission(Manifest.permission.READ_CALL_LOG)) {
            val f = File(stageDir, "call_logs.json")
            f.writeText(exportCallLogsJson().toString())
            items += TransferItemDescriptor("clone_meta/call_logs.json", CloneCategory.CALL_LOGS.label, f)
        }
        if (FlavorFeatures.isFullVersion && CloneCategory.SMS_MMS in selectedCategories && PlatformBridge.hasReadSmsPermission(context)) {
            val f = File(stageDir, "sms_messages.json")
            f.writeText(PlatformBridge.exportSmsJson(context).toString())
            items += TransferItemDescriptor("clone_meta/sms_messages.json", CloneCategory.SMS_MMS.label, f)
        }
        if (CloneCategory.CALENDAR in selectedCategories && hasPermission(Manifest.permission.READ_CALENDAR)) {
            val f = File(stageDir, "calendar_events.json")
            f.writeText(exportCalendarJson().toString())
            items += TransferItemDescriptor("clone_meta/calendar_events.json", CloneCategory.CALENDAR.label, f)
        }
        // Always include lightweight settings checklist summary
        runCatching {
            val f = File(stageDir, "device_settings_checklist.txt")
            f.writeText(buildDeviceSettingsChecklist())
            items += TransferItemDescriptor("clone_meta/device_settings_checklist.txt", "Checklist", f)
        }

        if (CloneCategory.APPS in selectedCategories) {
            val pm = context.packageManager
            getUserInstalledApps().forEach { info ->
                val pkg = info.packageName
                val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
                val ver = runCatching { pm.getPackageInfo(pkg, 0).versionName ?: "1.0" }.getOrDefault("1.0")
                val metaFile = File(stageDir, "app_${pkg}.json")
                metaFile.writeText(
                    JSONObject().apply {
                        put("packageName", pkg)
                        put("appName", label)
                        put("versionName", ver)
                    }.toString()
                )
                items += TransferItemDescriptor("clone_apps/$pkg/meta.json", CloneCategory.APPS.label, metaFile)

                val base = File(info.sourceDir)
                if (base.canRead()) {
                    items += TransferItemDescriptor("clone_apps/$pkg/base.apk", CloneCategory.APPS.label, base)
                }
                info.splitPublicSourceDirs?.forEachIndexed { idx, splitPath ->
                    val split = File(splitPath)
                    if (split.canRead()) {
                        items += TransferItemDescriptor("clone_apps/$pkg/split_$idx.apk", CloneCategory.APPS.label, split)
                    }
                }
            }
        }
        // Exact requested Clone order: Contacts -> Calls -> SMS -> Calendar -> Apps -> Documents -> Music -> Photos -> Videos (smallest first)
        if (CloneCategory.FILES in selectedCategories) {
            loadPickableDownloadFiles()
                .sortedBy { it.sizeBytes }
                .forEach { item ->
                    items += TransferItemDescriptor("Files/${item.file.name}", CloneCategory.FILES.label, item.file)
                }
        }
        if (CloneCategory.MUSIC in selectedCategories) {
            val music = mutableListOf<TransferItemDescriptor>()
            collectMediaFiles(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Music", CloneCategory.MUSIC.label, music)
            items += music.sortedBy { it.sizeBytes }
        }
        if (CloneCategory.PHOTOS in selectedCategories) {
            val photos = mutableListOf<TransferItemDescriptor>()
            collectMediaFiles(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Photos", CloneCategory.PHOTOS.label, photos)
            items += photos.sortedBy { it.sizeBytes }
        }
        if (CloneCategory.VIDEOS in selectedCategories) {
            val videos = mutableListOf<TransferItemDescriptor>()
            collectMediaFiles(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Videos", CloneCategory.VIDEOS.label, videos)
            items += videos.sortedBy { it.sizeBytes }
        }

        items
    }

    /**
     * Restores received clone directory on the new phone with duplicate skipping per category.
     */
    suspend fun restoreCloneDirectory(
        rootDir: File
    ): Pair<List<CategoryRestoreResult>, List<ReceivedAppBundle>> = withContext(Dispatchers.IO) {
        val results = mutableListOf<CategoryRestoreResult>()
        val metaDir = File(rootDir, "clone_meta")

        File(metaDir, "contacts.json").takeIf { it.exists() }?.let { f ->
            results += restoreContacts(f)
        }
        File(metaDir, "call_logs.json").takeIf { it.exists() }?.let { f ->
            results += restoreCallLogs(f)
        }
        File(metaDir, "sms_messages.json").takeIf { it.exists() }?.let { f ->
            if (FlavorFeatures.isFullVersion) {
                results += PlatformBridge.restoreSmsMessages(context, f)
            }
        }
        File(metaDir, "calendar_events.json").takeIf { it.exists() }?.let { f ->
            results += restoreCalendarEvents(f)
        }

        val mediaFiles = rootDir.walkTopDown()
            .filter { it.isFile && !it.absolutePath.contains("clone_meta") && !it.absolutePath.contains("clone_apps") && !it.name.endsWith(".part") }
            .toList()
        if (mediaFiles.isNotEmpty()) {
            MediaScannerConnection.scanFile(
                context,
                mediaFiles.map { it.absolutePath }.toTypedArray(),
                null,
                null
            )
            val docsCount = mediaFiles.count { it.parentFile?.name.equals("Files", true) }
            val musicCount = mediaFiles.count { it.parentFile?.name.equals("Music", true) }
            val photosCount = mediaFiles.count { it.parentFile?.name.equals("Photos", true) }
            val videosCount = mediaFiles.count { it.parentFile?.name.equals("Videos", true) }
            val otherCount = (mediaFiles.size - docsCount - musicCount - photosCount - videosCount).coerceAtLeast(0)
            if (docsCount + otherCount > 0) results += CategoryRestoreResult(CloneCategory.FILES, restored = docsCount + otherCount)
            if (musicCount > 0) results += CategoryRestoreResult(CloneCategory.MUSIC, restored = musicCount)
            if (photosCount > 0) results += CategoryRestoreResult(CloneCategory.PHOTOS, restored = photosCount)
            if (videosCount > 0) results += CategoryRestoreResult(CloneCategory.VIDEOS, restored = videosCount)
        }

        val appBundles = mutableListOf<ReceivedAppBundle>()
        val appsDir = File(rootDir, "clone_apps")
        appsDir.listFiles()?.filter { it.isDirectory }?.forEach { pkgDir ->
            val apks = pkgDir.listFiles()?.filter { it.extension.equals("apk", ignoreCase = true) }.orEmpty()
            if (apks.isNotEmpty()) {
                val meta = File(pkgDir, "meta.json").takeIf { it.exists() }
                    ?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
                appBundles += ReceivedAppBundle(
                    appName = meta?.optString("appName")?.ifBlank { pkgDir.name } ?: pkgDir.name,
                    packageName = meta?.optString("packageName")?.ifBlank { pkgDir.name } ?: pkgDir.name,
                    versionName = meta?.optString("versionName") ?: "",
                    apkFiles = apks.sortedBy { if (it.name == "base.apk") 0 else 1 }
                )
            }
        }

        results to appBundles
    }

    fun installSingleApkFile(apkFile: File): Result<Unit> = runCatching {
        val pkgName = runCatching {
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)?.packageName
        }.getOrNull() ?: apkFile.nameWithoutExtension
        installSplitApkBundle(
            ReceivedAppBundle(
                appName = apkFile.nameWithoutExtension,
                packageName = pkgName,
                versionName = "",
                apkFiles = listOf(apkFile)
            )
        ).getOrThrow()
    }

    fun installSplitApkBundle(bundle: ReceivedAppBundle): Result<Unit> = runCatching {
        val installer = context.packageManager.packageInstaller
        val totalBytes = bundle.apkFiles.sumOf { it.length() }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(totalBytes)
            if (bundle.packageName.contains(".")) {
                setAppPackageName(bundle.packageName)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            bundle.apkFiles.forEach { apk ->
                session.openWrite(apk.name, 0, apk.length()).use { out ->
                    FileInputStream(apk).use { it.copyTo(out) }
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java).apply {
                putExtra("app_name", bundle.appName)
                putExtra("package_name", bundle.packageName)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pi.intentSender)
        }
    }

    private fun exportContactsJson(): JSONArray {
        val arr = JSONArray()
        val cr = context.contentResolver
        runCatching {
            cr.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1).orEmpty()
                    val phones = JSONArray()
                    cr.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(id),
                        null
                    )?.use { pc ->
                        while (pc.moveToNext()) {
                            pc.getString(0)?.takeIf { it.isNotBlank() }?.let { phones.put(it) }
                        }
                    }
                    val emails = JSONArray()
                    cr.query(
                        ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                        "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                        arrayOf(id),
                        null
                    )?.use { ec ->
                        while (ec.moveToNext()) {
                            ec.getString(0)?.takeIf { it.isNotBlank() }?.let { emails.put(it) }
                        }
                    }
                    arr.put(JSONObject().apply {
                        put("name", name)
                        put("phones", phones)
                        put("emails", emails)
                    })
                }
            }
        }
        return arr
    }

    private fun buildContactsVcf(contactsArr: JSONArray): String = buildString {
        for (i in 0 until contactsArr.length()) {
            val obj = contactsArr.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val phones = obj.optJSONArray("phones") ?: JSONArray()
            val emails = obj.optJSONArray("emails") ?: JSONArray()
            if (name.isBlank() && phones.length() == 0 && emails.length() == 0) continue
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:3.0")
            appendLine("FN:${name.ifBlank { "Contact ${i + 1}" }}")
            for (p in 0 until phones.length()) {
                val num = phones.optString(p).trim()
                if (num.isNotBlank()) appendLine("TEL;TYPE=CELL:$num")
            }
            for (e in 0 until emails.length()) {
                val addr = emails.optString(e).trim()
                if (addr.isNotBlank()) appendLine("EMAIL:$addr")
            }
            appendLine("END:VCARD")
        }
    }

    private fun restoreContacts(file: File): CategoryRestoreResult {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) {
            return CategoryRestoreResult(CloneCategory.CONTACTS, failed = 1)
        }
        val existingNumbers = mutableSetOf<String>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    c.getString(0)?.filter { it.isDigit() }?.takeIf { it.length >= 6 }?.let { existingNumbers += it }
                }
            }
        }

        var restored = 0
        var skipped = 0
        var failed = 0
        val arr = runCatching { JSONArray(file.readText()) }.getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("name")
            val phones = obj.optJSONArray("phones") ?: JSONArray()
            val emails = obj.optJSONArray("emails") ?: JSONArray()

            val firstPhoneDigits = if (phones.length() > 0) phones.optString(0).filter { it.isDigit() } else ""
            if (firstPhoneDigits.length >= 6 && firstPhoneDigits in existingNumbers) {
                skipped++
                continue
            }

            val ops = ArrayList<ContentProviderOperation>()
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .build()
            if (name.isNotBlank()) {
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                    .build()
            }
            for (p in 0 until phones.length()) {
                val num = phones.optString(p)
                if (num.isNotBlank()) {
                    ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, num)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                        .build()
                }
            }
            for (e in 0 until emails.length()) {
                val addr = emails.optString(e)
                if (addr.isNotBlank()) {
                    ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, addr)
                        .build()
                }
            }

            runCatching {
                context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                restored++
                if (firstPhoneDigits.length >= 6) existingNumbers += firstPhoneDigits
            }.onFailure { failed++ }
        }
        return CategoryRestoreResult(CloneCategory.CONTACTS, restored, skipped, failed)
    }

    private fun exportCallLogsJson(): JSONArray {
        val arr = JSONArray()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                var cap = 0
                while (c.moveToNext() && cap++ < 1500) {
                    arr.put(JSONObject().apply {
                        put("number", c.getString(0).orEmpty())
                        put("type", c.getInt(1))
                        put("date", c.getLong(2))
                        put("duration", c.getLong(3))
                    })
                }
            }
        }
        return arr
    }

    private fun restoreCallLogs(file: File): CategoryRestoreResult {
        if (!hasPermission(Manifest.permission.WRITE_CALL_LOG)) {
            return CategoryRestoreResult(CloneCategory.CALL_LOGS, failed = 1)
        }
        val existingKeys = mutableSetOf<String>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    existingKeys += "${c.getString(0)}:${c.getLong(1)}"
                }
            }
        }
        var restored = 0
        var skipped = 0
        var failed = 0
        val arr = runCatching { JSONArray(file.readText()) }.getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val key = "${obj.optString("number")}:${obj.optLong("date")}"
            if (key in existingKeys) {
                skipped++
                continue
            }
            val cv = ContentValues().apply {
                put(CallLog.Calls.NUMBER, obj.optString("number"))
                put(CallLog.Calls.TYPE, obj.optInt("type", CallLog.Calls.INCOMING_TYPE))
                put(CallLog.Calls.DATE, obj.optLong("date"))
                put(CallLog.Calls.DURATION, obj.optLong("duration"))
            }
            runCatching {
                context.contentResolver.insert(CallLog.Calls.CONTENT_URI, cv)
                restored++
                existingKeys += key
            }.onFailure { failed++ }
        }
        return CategoryRestoreResult(CloneCategory.CALL_LOGS, restored, skipped, failed)
    }

    private fun exportCalendarJson(): JSONArray {
        val arr = JSONArray()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DESCRIPTION,
                    CalendarContract.Events.EVENT_LOCATION,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND,
                    CalendarContract.Events.EVENT_TIMEZONE
                ),
                null,
                null,
                null
            )?.use { c ->
                var cap = 0
                while (c.moveToNext() && cap++ < 1000) {
                    arr.put(JSONObject().apply {
                        put("title", c.getString(0).orEmpty())
                        put("description", c.getString(1).orEmpty())
                        put("location", c.getString(2).orEmpty())
                        put("dtstart", c.getLong(3))
                        put("dtend", c.getLong(4))
                        put("tz", c.getString(5) ?: TimeZone.getDefault().id)
                    })
                }
            }
        }
        return arr
    }

    private fun restoreCalendarEvents(file: File): CategoryRestoreResult {
        if (!hasPermission(Manifest.permission.WRITE_CALENDAR)) {
            return CategoryRestoreResult(CloneCategory.CALENDAR, failed = 1)
        }
        val calId = resolvePrimaryCalendarId() ?: return CategoryRestoreResult(CloneCategory.CALENDAR, failed = 1)
        val existingKeys = mutableSetOf<String>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    existingKeys += "${c.getString(0).orEmpty().trim()}:${c.getLong(1)}"
                }
            }
        }
        var restored = 0
        var skipped = 0
        var failed = 0
        val arr = runCatching { JSONArray(file.readText()) }.getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val title = obj.optString("title").trim()
            val dtstart = obj.optLong("dtstart")
            val key = "$title:$dtstart"
            if (key in existingKeys) {
                skipped++
                continue
            }
            val cv = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, obj.optString("description"))
                put(CalendarContract.Events.EVENT_LOCATION, obj.optString("location"))
                put(CalendarContract.Events.DTSTART, dtstart)
                put(CalendarContract.Events.DTEND, obj.optLong("dtend").coerceAtLeast(dtstart + 3600_000L))
                put(CalendarContract.Events.EVENT_TIMEZONE, obj.optString("tz", TimeZone.getDefault().id))
            }
            runCatching {
                context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, cv)
                restored++
                existingKeys += key
            }.onFailure { failed++ }
        }
        return CategoryRestoreResult(CloneCategory.CALENDAR, restored, skipped, failed)
    }

    private fun resolvePrimaryCalendarId(): Long? = runCatching {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            null
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    }.getOrNull()

    private fun buildDeviceSettingsChecklist(): String = buildString {
        val ringtone = runCatching {
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)?.toString()
        }.getOrNull() ?: "System default"
        appendLine("A2Z DroidHub — Old Phone Setup Checklist")
        appendLine("Device: ${Build.BRAND} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
        appendLine("Language: ${Locale.getDefault().displayName}")
        appendLine("Default Ringtone URI: $ringtone")
        appendLine("Installed User Apps:")
        val pm = context.packageManager
        getUserInstalledApps().forEach { info ->
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
            appendLine("- $label (${info.packageName})")
        }
    }

    private fun getUserInstalledApps(): List<ApplicationInfo> = runCatching {
        context.packageManager.getInstalledApplications(0)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != context.packageName }
    }.getOrDefault(emptyList())

    private fun queryCount(uri: Uri): Int = runCatching {
        context.contentResolver.query(uri, arrayOf("_id"), null, null, null)?.use { it.count } ?: 0
    }.getOrDefault(0)

    private fun queryUriCountAndSize(uri: Uri): Pair<Int, Long> = runCatching {
        var count = 0
        var total = 0L
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.SIZE),
            null,
            null,
            null
        )?.use { c ->
            while (c.moveToNext()) {
                count++
                total += c.getLong(0).coerceAtLeast(0L)
            }
        }
        count to total
    }.getOrDefault(0 to 0L)

    @Suppress("DEPRECATION")
    private fun collectMediaFiles(
        uri: Uri,
        defaultFolder: String,
        category: String,
        out: MutableList<TransferItemDescriptor>
    ) {
        runCatching {
            val cols = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DISPLAY_NAME)
            context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                var cap = 0
                while (c.moveToNext() && cap++ < 250) {
                    val path = c.getString(0) ?: continue
                    val name = c.getString(1) ?: File(path).name
                    val f = File(path)
                    if (f.exists() && f.canRead() && f.length() > 0L) {
                        out += TransferItemDescriptor("$defaultFolder/$name", category, f)
                    }
                }
            }
        }
    }

    fun getDefaultReceiveDir(destination: StorageDestination = StorageDestination.INTERNAL): File {
        if (destination == StorageDestination.SD_CARD) {
            val sdRoot = detectMountedSdCardRoot()
            if (sdRoot != null) return resolveSdCardSaveDir(sdRoot)
        }
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val candidate = File(downloads, "A2Z-DroidHub")
        return if (runCatching { candidate.mkdirs(); candidate.canWrite() }.getOrDefault(false)) {
            candidate
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "A2Z-DroidHub").apply {
                mkdirs()
            }
        }
    }

    fun scanReceivedFilesToMediaStore(files: List<File>) {
        if (files.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                files.map { it.absolutePath }.toTypedArray(),
                null,
                null
            )
        }
    }
}
