package com.example.feature.store

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.data.local.CatalogAppEntity
import com.example.data.local.DownloadTaskDao
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.InstalledBuildRecordDao
import com.example.data.local.InstalledBuildRecordEntity
import com.example.data.local.PreferencesRepository
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil

enum class DownloadPhase {
    IDLE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    INSTALLING,
    COMPLETED,
    ERROR
}

enum class InstallFailureType {
    NONE,
    CONFLICT,
    VERSION_DOWNGRADE,
    INCOMPATIBLE,
    INVALID,
    STORAGE,
    CANCELLED,
    TIMEOUT,
    PERMISSION_REQUIRED,
    PLAY_PROTECT_BLOCKED,
    GENERIC
}

enum class ApkPackageType {
    PLAIN_APK,
    SPLIT_BUNDLE,
    UNKNOWN
}

data class DownloadTaskState(
    val appId: String,
    val appName: String = "",
    val packageName: String = "",
    val phase: DownloadPhase = DownloadPhase.IDLE,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val isConnecting: Boolean = false,
    val computedSha256: String? = null,
    val sha256Verified: Boolean? = null,
    val message: String? = null,
    val apkFilePath: String? = null,
    val failureType: InstallFailureType = InstallFailureType.NONE,
    val neededStorageMb: Long = 0L,
    val awaitingUninstallRetry: Boolean = false,
    val confirmIntent: Intent? = null,
    val statusDetails: String? = null,
    val sharedUserConflictPackage: String? = null
)

data class IncompatibleRetryRequest(
    val app: CatalogAppEntity,
    val triedUrls: Set<String>
)

data class SharedUserConflictRetryRequest(
    val app: CatalogAppEntity,
    val sharedUserPackage: String,
    val failedUrl: String
)

@Singleton
class ApkDownloadInstallManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val preferencesRepository: PreferencesRepository,
    private val updateNotificationManager: AppUpdateNotificationManager,
    private val installedBuildRecordDao: InstalledBuildRecordDao,
    private val downloadTaskDao: DownloadTaskDao
) {
    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ceHandler)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val timeoutJobs = ConcurrentHashMap<String, Job>()
    private val activeApps = ConcurrentHashMap<String, CatalogAppEntity>()
    private val pausedByUserIds = ConcurrentHashMap.newKeySet<String>()
    private val sessionToAppId = ConcurrentHashMap<Int, String>()
    private val installingPackageToAppId = ConcurrentHashMap<String, String>()
    private val triedUrlsByApp = ConcurrentHashMap<String, MutableSet<String>>()
    private val pendingUninstallRetry = ConcurrentHashMap<String, PendingLocalInstall>()

    @Volatile
    private var pendingPermissionInstall: PendingLocalInstall? = null

    private data class PendingLocalInstall(
        val app: CatalogAppEntity,
        val apkFile: File,
        val resolvedPackageName: String
    )

    private val _downloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadTaskState>> = _downloads.asStateFlow()

    fun observeDownload(appId: String): Flow<DownloadTaskState?> =
        _downloads.map { it[appId] }.distinctUntilChanged()

    private val _installedPackageEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val installedPackageEvents: SharedFlow<String> = _installedPackageEvents.asSharedFlow()

    private val _pendingActivityIntents = MutableSharedFlow<Intent>(extraBufferCapacity = 8)
    val pendingActivityIntents: SharedFlow<Intent> = _pendingActivityIntents.asSharedFlow()

    private val pendingConfirmIntents = ConcurrentHashMap<String, Intent>()
    private val pendingConfirmOrder = ConcurrentLinkedQueue<String>()

    private val _permissionNeededEvents = MutableSharedFlow<CatalogAppEntity>(extraBufferCapacity = 4)
    val permissionNeededEvents: SharedFlow<CatalogAppEntity> = _permissionNeededEvents.asSharedFlow()

    private val _incompatibleRetryRequests = MutableSharedFlow<IncompatibleRetryRequest>(extraBufferCapacity = 8)
    val incompatibleRetryRequests: SharedFlow<IncompatibleRetryRequest> = _incompatibleRetryRequests.asSharedFlow()

    private val _sharedUserConflictRetryRequests = MutableSharedFlow<SharedUserConflictRetryRequest>(extraBufferCapacity = 8)
    val sharedUserConflictRetryRequests: SharedFlow<SharedUserConflictRetryRequest> = _sharedUserConflictRetryRequests.asSharedFlow()

    private val _skipInstallScanPro = MutableStateFlow(false)
    val skipInstallScanPro: StateFlow<Boolean> = _skipInstallScanPro.asStateFlow()

    init {
        scope.launch {
            val savedTasks = runCatching { downloadTaskDao.getAll() }.getOrDefault(emptyList())
            savedTasks.forEach { entity ->
                val partFile = File(entity.partFilePath)
                val finalFile = File(entity.finalFilePath)
                when (entity.status) {
                    "PAUSED", "DOWNLOADING" -> {
                        val synthetic = entityToCatalogApp(entity)
                        activeApps.putIfAbsent(entity.appId, synthetic)
                        val bytesOnDisk = when {
                            partFile.exists() -> partFile.length()
                            finalFile.exists() -> finalFile.length()
                            else -> entity.downloadedBytes
                        }
                        val total = entity.totalBytes.coerceAtLeast(0L)
                        val prog = if (total > 0L) (bytesOnDisk.toFloat() / total).coerceIn(0f, 1f) else 0f
                        if (_downloads.value[entity.appId] == null) {
                            updateState(entity.appId, allowProgressReset = true) {
                                it.copy(
                                    appName = entity.appName,
                                    packageName = entity.packageName,
                                    phase = DownloadPhase.PAUSED,
                                    progress = prog,
                                    downloadedBytes = bytesOnDisk,
                                    totalBytes = total,
                                    apkFilePath = partFile.absolutePath,
                                    message = if (total > 0L) {
                                        "Paused • ${(prog * 100).toInt()}%"
                                    } else {
                                        "Paused"
                                    }
                                )
                            }
                        }
                    }
                    "ERROR" -> {
                        val synthetic = entityToCatalogApp(entity)
                        activeApps.putIfAbsent(entity.appId, synthetic)
                        if (_downloads.value[entity.appId] == null) {
                            val bytesOnDisk = if (partFile.exists()) partFile.length() else entity.downloadedBytes
                            val total = entity.totalBytes.coerceAtLeast(0L)
                            val prog = if (total > 0L) (bytesOnDisk.toFloat() / total).coerceIn(0f, 1f) else 0f
                            updateState(entity.appId, allowProgressReset = true) {
                                it.copy(
                                    appName = entity.appName,
                                    packageName = entity.packageName,
                                    phase = DownloadPhase.ERROR,
                                    progress = prog,
                                    downloadedBytes = bytesOnDisk,
                                    totalBytes = total,
                                    apkFilePath = if (partFile.exists()) partFile.absolutePath else finalFile.absolutePath,
                                    failureType = InstallFailureType.GENERIC,
                                    message = entity.errorMessage ?: "Download failed. Tap Retry."
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun setSkipInstallScanPro(enabled: Boolean) {
        _skipInstallScanPro.value = enabled
    }

    fun canRequestPackageInstalls(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    fun createInstallPermissionIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

    fun getApkCacheDir(): File {
        val base = File(context.filesDir, "store_downloads")
        if (!base.exists()) base.mkdirs()
        return base
    }

    fun markFetchingMetadata(app: CatalogAppEntity) {
        activeApps[app.id] = app
        updateState(app.id, allowProgressReset = true) {
            it.copy(
                appName = app.name,
                packageName = app.packageName,
                phase = DownloadPhase.DOWNLOADING,
                isConnecting = true,
                speedBytesPerSec = 0L,
                failureType = InstallFailureType.NONE,
                confirmIntent = null,
                message = "Finding latest release..."
            )
        }
    }

    fun markFetchError(app: CatalogAppEntity, message: String) {
        activeApps[app.id] = app
        updateState(app.id, allowProgressReset = true) {
            it.copy(
                appName = app.name,
                packageName = app.packageName,
                phase = DownloadPhase.ERROR,
                isConnecting = false,
                speedBytesPerSec = 0L,
                failureType = InstallFailureType.GENERIC,
                message = message
            )
        }
    }

    fun startOrResumeDownload(
        app: CatalogAppEntity,
        attempt: Int = 0,
        resetTriedUrls: Boolean = true,
        customStatusMessage: String? = null
    ) {
        val url = app.apkDownloadUrl
        if (url.isNullOrBlank()) {
            updateState(app.id, allowProgressReset = true) {
                it.copy(
                    appName = app.name,
                    packageName = app.packageName,
                    phase = DownloadPhase.ERROR,
                    isConnecting = false,
                    speedBytesPerSec = 0L,
                    failureType = InstallFailureType.GENERIC,
                    message = "No APK asset found on latest release."
                )
            }
            return
        }

        // Security rule: only download APKs from trusted GitHub, F-Droid, or IzzyOnDroid hosts
        if (!isTrustedDownloadHost(url)) {
            val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
            updateState(app.id, allowProgressReset = true) {
                it.copy(
                    appName = app.name,
                    packageName = app.packageName,
                    phase = DownloadPhase.ERROR,
                    isConnecting = false,
                    speedBytesPerSec = 0L,
                    failureType = InstallFailureType.GENERIC,
                    message = "Blocked untrusted download host ($host)."
                )
            }
            return
        }

        pausedByUserIds.remove(app.id)

        if (resetTriedUrls) {
            triedUrlsByApp[app.id] = ConcurrentHashMap.newKeySet<String>().apply { add(url) }
        } else {
            triedUrlsByApp.computeIfAbsent(app.id) { ConcurrentHashMap.newKeySet() }.add(url)
        }

        activeApps[app.id] = app
        timeoutJobs.remove(app.id)?.cancel()

        // Cancel any in-flight OkHttp call and previous coroutine job before starting a new one
        activeCalls.remove(app.id)?.cancel()
        val previousJob = activeJobs.remove(app.id)
        previousJob?.cancel()

        val downloadDir = getApkCacheDir()
        val finalFile = buildFinalApkFile(downloadDir, app)
        val partFile = buildPartFile(downloadDir, app)

        val newJob = scope.launch {
            // Strictly wait for the previous job and stream to close before touching files or state
            runCatching { previousJob?.cancelAndJoin() }

            var currentAttempt = attempt
            var statusMessageOverride = customStatusMessage

            while (currentAttempt <= 1 && coroutineContext.isActive) {
                try {
                    if (currentAttempt > 0) {
                        runCatching { partFile.delete() }
                        runCatching { finalFile.delete() }
                    }

                    // Migrate any legacy non-.part file from cache if needed
                    var existingBytes = if (partFile.exists()) partFile.length() else 0L
                    if (app.apkSizeBytes > 0L && existingBytes > app.apkSizeBytes) {
                        runCatching { partFile.delete() }
                        existingBytes = 0L
                    }

                    val initialTotal = app.apkSizeBytes.coerceAtLeast(0L)
                    val initialProgress = if (initialTotal > 0L && existingBytes > 0L) {
                        (existingBytes.toFloat() / initialTotal).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    updateState(app.id, allowProgressReset = existingBytes == 0L) {
                        it.copy(
                            appName = app.name,
                            packageName = app.packageName,
                            phase = DownloadPhase.DOWNLOADING,
                            isConnecting = true,
                            speedBytesPerSec = 0L,
                            failureType = InstallFailureType.NONE,
                            awaitingUninstallRetry = false,
                            confirmIntent = null,
                            downloadedBytes = existingBytes,
                            totalBytes = initialTotal,
                            progress = initialProgress,
                            apkFilePath = partFile.absolutePath,
                            message = statusMessageOverride ?: if (existingBytes > 0L) "Resuming..." else "Pending..."
                        )
                    }
                    persistTaskEntity(
                        app = app,
                        partFile = partFile,
                        finalFile = finalFile,
                        downloadedBytes = existingBytes,
                        totalBytes = initialTotal,
                        status = "DOWNLOADING",
                        errorMessage = null
                    )
                    AppStoreDownloadService.notifyDownloadStarted(context, app.id)

                    val reqBuilder = Request.Builder().url(url)
                    if (existingBytes > 0L) {
                        reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                    }

                    var expectedSizeBytes = app.apkSizeBytes
                    val call = okHttpClient.newCall(reqBuilder.build())
                    activeCalls[app.id] = call

                    var shouldRetryCleanly = false
                    var retryReasonMessage: String? = null

                    call.execute().use { response ->
                        val finalUrl = response.request.url.toString()
                        if (!isTrustedDownloadHost(finalUrl)) {
                            updateState(app.id, allowProgressReset = true) {
                                it.copy(
                                    phase = DownloadPhase.ERROR,
                                    isConnecting = false,
                                    speedBytesPerSec = 0L,
                                    failureType = InstallFailureType.INVALID,
                                    message = "Blocked insecure or untrusted redirect."
                                )
                            }
                            return@use
                        }
                        if (!response.isSuccessful && response.code != 206) {
                            if (response.code == 416 && partFile.exists() && partFile.length() > 0L) {
                                promotePartToFinal(partFile, finalFile)
                                val retryNeeded = verifyAndInstall(app, finalFile, expectedSizeBytes, currentAttempt)
                                if (retryNeeded != null) {
                                    shouldRetryCleanly = true
                                    retryReasonMessage = retryNeeded
                                }
                                return@use
                            }
                            persistTaskEntity(
                                app = app,
                                partFile = partFile,
                                finalFile = finalFile,
                                downloadedBytes = existingBytes,
                                totalBytes = expectedSizeBytes,
                                status = "ERROR",
                                errorMessage = "Download failed (HTTP ${response.code})."
                            )
                            updateState(app.id, allowProgressReset = false) {
                                it.copy(
                                    appName = app.name,
                                    packageName = app.packageName,
                                    phase = DownloadPhase.ERROR,
                                    isConnecting = false,
                                    speedBytesPerSec = 0L,
                                    failureType = InstallFailureType.GENERIC,
                                    message = "Download failed (HTTP ${response.code}). Tap Retry."
                                )
                            }
                            return@launch
                        }

                        val body = response.body ?: throw IllegalStateException("Empty download stream")
                        val append = computeResumeWriteMode(response.code, existingBytes)
                        if (!append && existingBytes > 0L) {
                            // Server ignored Range and sent full 200 OK from byte 0
                            runCatching { partFile.delete() }
                            existingBytes = 0L
                        }
                        val contentLength = body.contentLength().coerceAtLeast(0L)
                        val total = when {
                            append && contentLength > 0L -> existingBytes + contentLength
                            !append && contentLength > 0L -> contentLength
                            else -> app.apkSizeBytes
                        }
                        if (total > 0L) expectedSizeBytes = total

                        var rawDownloaded = if (append) existingBytes else 0L
                        var monotonicDownloaded = rawDownloaded
                        var monotonicProgress = if (total > 0L) {
                            (monotonicDownloaded.toFloat() / total).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        updateState(app.id, allowProgressReset = !append) {
                            it.copy(
                                appName = app.name,
                                packageName = app.packageName,
                                phase = DownloadPhase.DOWNLOADING,
                                isConnecting = false,
                                speedBytesPerSec = 0L,
                                failureType = InstallFailureType.NONE,
                                awaitingUninstallRetry = false,
                                confirmIntent = null,
                                downloadedBytes = monotonicDownloaded,
                                totalBytes = total,
                                progress = monotonicProgress,
                                apkFilePath = partFile.absolutePath,
                                message = statusMessageOverride ?: "Downloading..."
                            )
                        }

                        body.byteStream().use { input ->
                            FileOutputStream(partFile, append).use { output ->
                                val buffer = ByteArray(16 * 1024)
                                var read = 0
                                var lastEmitMs = System.currentTimeMillis()
                                var lastDbPersistMs = lastEmitMs
                                var lastSpeedSampleMs = lastEmitMs
                                var lastSpeedSampleBytes = monotonicDownloaded
                                var smoothedSpeedBps = 0L

                                while (coroutineContext.isActive &&
                                    !pausedByUserIds.contains(app.id) &&
                                    input.read(buffer).also { read = it } != -1
                                ) {
                                    output.write(buffer, 0, read)
                                    rawDownloaded += read
                                    // Strictly monotonic byte counter: never jump backward
                                    monotonicDownloaded = maxOf(monotonicDownloaded, rawDownloaded)

                                    val now = System.currentTimeMillis()
                                    val elapsedSinceEmit = now - lastEmitMs
                                    if (elapsedSinceEmit >= 100L) {
                                        val speedWindowMs = (now - lastSpeedSampleMs).coerceAtLeast(1L)
                                        val deltaBytes = (monotonicDownloaded - lastSpeedSampleBytes).coerceAtLeast(0L)
                                        val instantSpeedBps = (deltaBytes * 1000L) / speedWindowMs
                                        smoothedSpeedBps = if (smoothedSpeedBps <= 0L) {
                                            instantSpeedBps
                                        } else {
                                            ((smoothedSpeedBps * 0.75) + (instantSpeedBps * 0.25)).toLong()
                                        }
                                        lastSpeedSampleMs = now
                                        lastSpeedSampleBytes = monotonicDownloaded
                                        lastEmitMs = now

                                        val rawProg = if (total > 0L) {
                                            (monotonicDownloaded.toFloat() / total).coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                        monotonicProgress = maxOf(monotonicProgress, rawProg)

                                        updateState(app.id, allowProgressReset = false) {
                                            it.copy(
                                                phase = DownloadPhase.DOWNLOADING,
                                                isConnecting = false,
                                                downloadedBytes = maxOf(it.downloadedBytes, monotonicDownloaded),
                                                totalBytes = total,
                                                progress = maxOf(it.progress, monotonicProgress),
                                                speedBytesPerSec = smoothedSpeedBps,
                                                message = statusMessageOverride ?: "Downloading..."
                                            )
                                        }
                                    }
                                    if (now - lastDbPersistMs >= 600L) {
                                        lastDbPersistMs = now
                                        persistTaskEntity(
                                            app = app,
                                            partFile = partFile,
                                            finalFile = finalFile,
                                            downloadedBytes = monotonicDownloaded,
                                            totalBytes = total,
                                            status = "DOWNLOADING",
                                            errorMessage = null
                                        )
                                    }
                                }
                                output.flush()
                            }
                        }
                    }

                    activeCalls.remove(app.id)

                    if (pausedByUserIds.contains(app.id) || !coroutineContext.isActive) {
                        val savedBytes = if (partFile.exists()) partFile.length() else _downloads.value[app.id]?.downloadedBytes ?: 0L
                        persistTaskEntity(
                            app = app,
                            partFile = partFile,
                            finalFile = finalFile,
                            downloadedBytes = savedBytes,
                            totalBytes = expectedSizeBytes,
                            status = "PAUSED",
                            errorMessage = null
                        )
                        return@launch
                    }

                    if (!shouldRetryCleanly) {
                        if (partFile.exists()) {
                            promotePartToFinal(partFile, finalFile)
                        }
                        persistTaskEntity(
                            app = app,
                            partFile = partFile,
                            finalFile = finalFile,
                            downloadedBytes = finalFile.length(),
                            totalBytes = expectedSizeBytes.coerceAtLeast(finalFile.length()),
                            status = "VERIFYING",
                            errorMessage = null
                        )
                        val retryMsg = verifyAndInstall(app, finalFile, expectedSizeBytes, currentAttempt)
                        if (retryMsg != null) {
                            shouldRetryCleanly = true
                            retryReasonMessage = retryMsg
                        }
                    }

                    if (shouldRetryCleanly && currentAttempt == 0) {
                        currentAttempt = 1
                        statusMessageOverride = retryReasonMessage ?: "Re-downloading cleanly..."
                        continue
                    }
                    break
                } catch (ce: CancellationException) {
                    activeCalls.remove(app.id)
                    if (pausedByUserIds.contains(app.id)) {
                        val savedBytes = if (partFile.exists()) partFile.length() else _downloads.value[app.id]?.downloadedBytes ?: 0L
                        persistTaskEntity(
                            app = app,
                            partFile = partFile,
                            finalFile = finalFile,
                            downloadedBytes = savedBytes,
                            totalBytes = expectedSizeBytesFallback(app),
                            status = "PAUSED",
                            errorMessage = null
                        )
                    }
                    throw ce
                } catch (e: Exception) {
                    activeCalls.remove(app.id)
                    if (pausedByUserIds.contains(app.id)) {
                        val savedBytes = if (partFile.exists()) partFile.length() else _downloads.value[app.id]?.downloadedBytes ?: 0L
                        persistTaskEntity(
                            app = app,
                            partFile = partFile,
                            finalFile = finalFile,
                            downloadedBytes = savedBytes,
                            totalBytes = expectedSizeBytesFallback(app),
                            status = "PAUSED",
                            errorMessage = null
                        )
                        return@launch
                    }
                    if (!coroutineContext.isActive) throw CancellationException()
                    val partialBytes = if (partFile.exists()) partFile.length() else 0L
                    val msg = e.localizedMessage?.takeIf { m -> m.isNotBlank() } ?: "Download interrupted"
                    persistTaskEntity(
                        app = app,
                        partFile = partFile,
                        finalFile = finalFile,
                        downloadedBytes = partialBytes,
                        totalBytes = expectedSizeBytesFallback(app),
                        status = "ERROR",
                        errorMessage = msg
                    )
                    updateState(app.id, allowProgressReset = false) {
                        it.copy(
                            appName = app.name,
                            packageName = app.packageName,
                            phase = DownloadPhase.ERROR,
                            isConnecting = false,
                            speedBytesPerSec = 0L,
                            downloadedBytes = maxOf(it.downloadedBytes, partialBytes),
                            failureType = InstallFailureType.GENERIC,
                            message = if (partialBytes > 0L) "$msg (Tap Retry to resume)" else msg
                        )
                    }
                    break
                }
            }
        }
        activeJobs[app.id] = newJob
    }

    fun resumeDownloadById(appId: String): Boolean {
        val existingApp = activeApps[appId]
        if (existingApp != null) {
            startOrResumeDownload(existingApp, attempt = 0, resetTriedUrls = false)
            return true
        }
        scope.launch {
            val saved = runCatching { downloadTaskDao.getByAppId(appId) }.getOrNull() ?: return@launch
            val synthetic = entityToCatalogApp(saved)
            activeApps[appId] = synthetic
            startOrResumeDownload(synthetic, attempt = 0, resetTriedUrls = false)
        }
        return true
    }

    fun pauseDownload(appId: String) {
        pausedByUserIds.add(appId)
        activeCalls.remove(appId)?.cancel()
        val prevJob = activeJobs.remove(appId)
        prevJob?.cancel()

        val cur = _downloads.value[appId]
        val partBytes = cur?.apkFilePath?.let { File(it) }?.takeIf { it.exists() }?.length()
            ?: cur?.downloadedBytes
            ?: 0L
        val total = cur?.totalBytes ?: activeApps[appId]?.apkSizeBytes ?: 0L
        val prog = if (total > 0L) (partBytes.toFloat() / total).coerceIn(0f, 1f) else (cur?.progress ?: 0f)

        updateState(appId, allowProgressReset = false) {
            it.copy(
                phase = DownloadPhase.PAUSED,
                isConnecting = false,
                speedBytesPerSec = 0L,
                downloadedBytes = maxOf(it.downloadedBytes, partBytes),
                progress = maxOf(it.progress, prog),
                message = "Paused"
            )
        }

        val app = activeApps[appId]
        if (app != null) {
            val dir = getApkCacheDir()
            val partFile = buildPartFile(dir, app)
            val finalFile = buildFinalApkFile(dir, app)
            scope.launch {
                runCatching { prevJob?.cancelAndJoin() }
                persistTaskEntity(
                    app = app,
                    partFile = partFile,
                    finalFile = finalFile,
                    downloadedBytes = if (partFile.exists()) partFile.length() else partBytes,
                    totalBytes = total,
                    status = "PAUSED",
                    errorMessage = null
                )
            }
        }
    }

    fun cancelDownload(appId: String) {
        pausedByUserIds.remove(appId)
        activeCalls.remove(appId)?.cancel()
        val prevJob = activeJobs.remove(appId)
        prevJob?.cancel()
        timeoutJobs.remove(appId)?.cancel()
        val path = _downloads.value[appId]?.apkFilePath
        val app = activeApps.remove(appId)
        _downloads.update { it - appId }
        scope.launch {
            runCatching { prevJob?.cancelAndJoin() }
            if (path != null) runCatching { File(path).delete() }
            if (app != null) {
                val dir = getApkCacheDir()
                runCatching { buildPartFile(dir, app).delete() }
                runCatching { buildFinalApkFile(dir, app).delete() }
            }
            runCatching { downloadTaskDao.deleteByAppId(appId) }
        }
    }

    fun clearFinishedDownloads() {
        val finishedIds = _downloads.value.values
            .filter { it.phase == DownloadPhase.COMPLETED || it.phase == DownloadPhase.ERROR }
            .map { it.appId }
        if (finishedIds.isNotEmpty()) {
            _downloads.update { it - finishedIds.toSet() }
        }
        scope.launch {
            runCatching { downloadTaskDao.clearCompleted() }
        }
    }

    fun retryInstall(appId: String) {
        val state = _downloads.value[appId]
        val app = activeApps[appId]
        if (app == null) {
            resumeDownloadById(appId)
            return
        }
        val finalFile = buildFinalApkFile(getApkCacheDir(), app)
        val existingFile = state?.apkFilePath?.let { File(it) }?.takeIf { !it.name.endsWith(".part") }
            ?: finalFile.takeIf { it.exists() }
        val canReuseFile = existingFile != null &&
            existingFile.exists() &&
            existingFile.length() > 0L &&
            state?.failureType != InstallFailureType.INVALID &&
            state?.failureType != InstallFailureType.INCOMPATIBLE &&
            isValidZipArchive(existingFile)

        if (canReuseFile && existingFile != null) {
            scope.launch {
                val resolvedPkg = resolveRealPackageName(app, existingFile)
                proceedWithInstallPermissionCheck(app, existingFile, resolvedPkg)
            }
        } else {
            startOrResumeDownload(app, attempt = 0, resetTriedUrls = true)
        }
    }

    fun uninstallAndRetryInstall(appId: String) {
        val state = _downloads.value[appId] ?: return
        val app = activeApps[appId] ?: return
        val pkg = state.packageName.ifBlank { app.packageName }
        val file = state.apkFilePath?.let { File(it) }
        if (pkg.isBlank() || pkg.startsWith("github.")) {
            updateState(appId) {
                it.copy(
                    phase = DownloadPhase.ERROR,
                    failureType = InstallFailureType.GENERIC,
                    sharedUserConflictPackage = null,
                    message = "Could not identify installed package to uninstall."
                )
            }
            return
        }

        val targetUninstallPkg = when {
            isPackageInstalled(pkg) -> pkg
            !state.sharedUserConflictPackage.isNullOrBlank() &&
                isPackageInstalled(state.sharedUserConflictPackage) -> state.sharedUserConflictPackage
            else -> extractSharedUserPackage(state.statusDetails)
                ?.takeIf { isPackageInstalled(it) }
        }

        if (targetUninstallPkg == null) {
            retryInstall(appId)
            return
        }

        if (file != null && file.exists()) {
            pendingUninstallRetry[targetUninstallPkg] = PendingLocalInstall(app, file, pkg)
        }
        updateState(appId) {
            it.copy(
                phase = DownloadPhase.INSTALLING,
                failureType = InstallFailureType.NONE,
                sharedUserConflictPackage = null,
                awaitingUninstallRetry = true,
                confirmIntent = null,
                message = "Uninstall $targetUninstallPkg — install will retry automatically."
            )
        }
        uninstallApp(targetUninstallPkg)
    }

    fun resumePendingPermissionInstall(): Boolean {
        val pending = pendingPermissionInstall ?: return false
        if (!canRequestPackageInstalls()) return false
        pendingPermissionInstall = null
        scope.launch {
            if (pending.apkFile.exists() && pending.apkFile.length() > 0L) {
                installVerifiedFile(pending.app, pending.apkFile, pending.resolvedPackageName)
            } else {
                startOrResumeDownload(pending.app, attempt = 0, resetTriedUrls = false)
            }
        }
        return true
    }

    fun checkStatesOnResume() {
        // 1. Auto-continue if user just granted "Install unknown apps"
        resumePendingPermissionInstall()

        // 2. Auto-retry any conflict/downgrade install whose previous version was just uninstalled
        val removedPkgs = pendingUninstallRetry.keys.filter { pkg -> !isPackageInstalled(pkg) }
        removedPkgs.forEach { pkg -> onPackageRemoved(pkg) }

        // 3. Reconcile any INSTALLING/TIMEOUT entry that finished while activity was paused
        val currentMap = _downloads.value
        currentMap.values.forEach { task ->
            val pkg = task.packageName
            if (pkg.isNotBlank() && !pkg.startsWith("github.") &&
                !task.awaitingUninstallRetry &&
                (task.phase == DownloadPhase.INSTALLING ||
                    (task.phase == DownloadPhase.ERROR && task.failureType == InstallFailureType.TIMEOUT))
            ) {
                val app = activeApps[task.appId]
                val installedVer = getInstalledVersion(pkg)
                if (installedVer != null &&
                    (app?.latestVersion.isNullOrBlank() || !VersionComparator.isNewer(installedVer, app?.latestVersion))
                ) {
                    onPackageAddedOrReplaced(pkg)
                }
            }
        }
    }

    private fun enqueuePendingConfirm(appId: String, confirmIntent: Intent) {
        pendingConfirmIntents[appId] = confirmIntent
        if (!pendingConfirmOrder.contains(appId)) {
            pendingConfirmOrder.offer(appId)
        }
    }

    private fun clearPendingConfirm(appId: String) {
        pendingConfirmIntents.remove(appId)
        pendingConfirmOrder.remove(appId)
    }

    internal fun pendingConfirmQueueSize(): Int = pendingConfirmIntents.size

    fun consumeAndLaunchPendingConfirmIntent(callerContext: Context): Boolean {
        val activity = callerContext.findHostActivity()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            return false
        }
        while (true) {
            val nextAppId = pendingConfirmOrder.poll() ?: break
            val intent = pendingConfirmIntents.remove(nextAppId) ?: continue
            val launched = launchConfirmIntent(activity, intent, nextAppId)
            if (!launched) {
                enqueuePendingConfirm(nextAppId, intent)
                return false
            }
            return true
        }
        // Fallback scan in case map contains an entry whose queue token was removed concurrently.
        val fallbackEntry = pendingConfirmIntents.entries.firstOrNull() ?: return false
        val removed = pendingConfirmIntents.remove(fallbackEntry.key, fallbackEntry.value)
        if (!removed) return false
        val launched = launchConfirmIntent(activity, fallbackEntry.value, fallbackEntry.key)
        if (!launched) {
            enqueuePendingConfirm(fallbackEntry.key, fallbackEntry.value)
        }
        return launched
    }

    fun launchConfirmIntent(callerContext: Context, intent: Intent, appId: String? = null): Boolean {
        val activity = callerContext.findHostActivity()
        val hasResumedActivity = activity != null && !activity.isFinishing && !activity.isDestroyed
        // Android 14-17 BAL blocks non-Activity context.startActivity without throwing; keep pending instead of losing it.
        if (!hasResumedActivity && !appId.isNullOrBlank()) {
            enqueuePendingConfirm(appId, intent)
            updateState(appId) {
                it.copy(
                    phase = DownloadPhase.INSTALLING,
                    confirmIntent = intent,
                    message = "Tap Confirm to open the system installer."
                )
            }
            return false
        }

        val targetIntent = Intent(intent)
        return runCatching {
            if (hasResumedActivity && activity != null) {
                // Clear NEW_TASK when launching directly from the foreground Activity so Android 14-17
                // opens PackageInstaller immediately inside the task without BAL blocks or freezing.
                targetIntent.flags = targetIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
                activity.startActivity(targetIntent)
            } else {
                targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                callerContext.startActivity(targetIntent)
            }
            true
        }.getOrElse { err ->
            if (!appId.isNullOrBlank()) {
                enqueuePendingConfirm(appId, intent)
                updateState(appId) {
                    it.copy(
                        phase = DownloadPhase.INSTALLING,
                        confirmIntent = intent,
                        statusDetails = err.localizedMessage ?: err.javaClass.simpleName,
                        message = "Tap Confirm to open the system installer."
                    )
                }
            }
            false
        }
    }

    fun relaunchConfirmationPrompt(appId: String, callerContext: Context = context): Boolean {
        val intent = pendingConfirmIntents.remove(appId)
            ?: _downloads.value[appId]?.confirmIntent
            ?: return false
        pendingConfirmOrder.remove(appId)
        return launchConfirmIntent(callerContext, intent, appId)
    }

    private fun verifyAndInstall(
        app: CatalogAppEntity,
        apkFile: File,
        expectedSizeBytes: Long,
        attempt: Int
    ): String? {
        updateState(app.id, allowProgressReset = false) {
            it.copy(
                appName = app.name,
                phase = DownloadPhase.VERIFYING,
                isConnecting = false,
                speedBytesPerSec = 0L,
                failureType = InstallFailureType.NONE,
                sharedUserConflictPackage = null,
                progress = 1f,
                downloadedBytes = apkFile.length(),
                totalBytes = expectedSizeBytes.coerceAtLeast(apkFile.length()),
                apkFilePath = apkFile.absolutePath,
                message = "Verifying..."
            )
        }

        // 1. Verify file size matches expected size & archive is a valid ZIP/APK container
        val actualSize = if (apkFile.exists()) apkFile.length() else 0L
        val sizeMismatch = actualSize <= 0L || (expectedSizeBytes > 0L && actualSize != expectedSizeBytes)
        val zipValid = !sizeMismatch && isValidZipArchive(apkFile)

        if (sizeMismatch || !zipValid) {
            runCatching { apkFile.delete() }
            if (attempt == 0) {
                return "Re-downloading cleanly..."
            } else {
                updateState(app.id, allowProgressReset = true) {
                    it.copy(
                        phase = DownloadPhase.ERROR,
                        isConnecting = false,
                        speedBytesPerSec = 0L,
                        failureType = InstallFailureType.INVALID,
                        message = "Downloaded file is incomplete or corrupted. Tap Retry."
                    )
                }
                return null
            }
        }

        // 2. Verify SHA-256 when source publishes one
        val sha256 = computeSha256(apkFile)
        val expected = app.expectedSha256?.lowercase()
        val verified = if (expected != null) sha256.equals(expected, ignoreCase = true) else true

        if (!verified) {
            runCatching { apkFile.delete() }
            if (attempt == 0) {
                return "Checksum mismatch · re-downloading..."
            }
            updateState(app.id, allowProgressReset = true) {
                it.copy(
                    phase = DownloadPhase.ERROR,
                    isConnecting = false,
                    speedBytesPerSec = 0L,
                    failureType = InstallFailureType.INVALID,
                    computedSha256 = sha256,
                    sha256Verified = false,
                    message = "SHA-256 mismatch! File removed for safety."
                )
            }
            return null
        }

        val resolvedPackageName = resolveRealPackageName(app, apkFile)
        val packageType = detectPackageType(apkFile)

        // 3. Verify signing certificate before installing plain APKs
        if (packageType == ApkPackageType.PLAIN_APK) {
            val archiveSigners = PackageSignatureHelper.extractArchiveSignerSha256(context, apkFile.absolutePath)
            if (archiveSigners.isEmpty()) {
                runCatching { apkFile.delete() }
                updateState(app.id, allowProgressReset = true) {
                    it.copy(
                        packageName = resolvedPackageName,
                        phase = DownloadPhase.ERROR,
                        isConnecting = false,
                        speedBytesPerSec = 0L,
                        failureType = InstallFailureType.INVALID,
                        computedSha256 = sha256,
                        sha256Verified = expected != null,
                        message = "APK signing certificate is missing or invalid. File removed."
                    )
                }
                return null
            }
            val installedInspection = PackageSignatureHelper.inspect(context, resolvedPackageName)
            if (installedInspection.isInstalled &&
                !installedInspection.hasSystemConflict &&
                !PackageSignatureHelper.hasMatchingSigner(installedInspection.signerSha256Set, archiveSigners)
            ) {
                runCatching { apkFile.delete() }
                updateState(app.id, allowProgressReset = true) {
                    it.copy(
                        packageName = resolvedPackageName,
                        phase = DownloadPhase.ERROR,
                        isConnecting = false,
                        speedBytesPerSec = 0L,
                        failureType = InstallFailureType.CONFLICT,
                        computedSha256 = sha256,
                        sha256Verified = expected != null,
                        message = "Signing certificate mismatch with installed app. File removed for safety."
                    )
                }
                return null
            }
        }

        updateState(app.id, allowProgressReset = false) {
            it.copy(
                packageName = resolvedPackageName,
                computedSha256 = sha256,
                sha256Verified = if (expected != null) true else null
            )
        }

        proceedWithInstallPermissionCheck(app, apkFile, resolvedPackageName)
        return null
    }

    private fun proceedWithInstallPermissionCheck(
        app: CatalogAppEntity,
        apkFile: File,
        resolvedPackageName: String
    ) {
        if (!canRequestPackageInstalls()) {
            pendingPermissionInstall = PendingLocalInstall(app, apkFile, resolvedPackageName)
            updateState(app.id) {
                it.copy(
                    appName = app.name,
                    packageName = resolvedPackageName,
                    phase = DownloadPhase.ERROR,
                    failureType = InstallFailureType.PERMISSION_REQUIRED,
                    apkFilePath = apkFile.absolutePath,
                    message = "Allow 'Install unknown apps' to continue installing."
                )
            }
            _permissionNeededEvents.tryEmit(app)
            return
        }

        installVerifiedFile(app, apkFile, resolvedPackageName)
    }

    private fun installVerifiedFile(
        app: CatalogAppEntity,
        apkFile: File,
        resolvedPackageName: String
    ) {
        val packageType = detectPackageType(apkFile)
        if (packageType == ApkPackageType.UNKNOWN) {
            runCatching { apkFile.delete() }
            updateState(app.id) {
                it.copy(
                    phase = DownloadPhase.ERROR,
                    failureType = InstallFailureType.INVALID,
                    message = "Unsupported or invalid APK package format."
                )
            }
            return
        }

        updateState(app.id) {
            it.copy(
                appName = app.name,
                packageName = resolvedPackageName,
                phase = DownloadPhase.INSTALLING,
                failureType = InstallFailureType.NONE,
                sharedUserConflictPackage = null,
                awaitingUninstallRetry = false,
                confirmIntent = null,
                apkFilePath = apkFile.absolutePath,
                message = if (packageType == ApkPackageType.SPLIT_BUNDLE) {
                    "Extracting split APK bundle..."
                } else {
                    "Installing via PackageInstaller..."
                }
            )
        }

        if (resolvedPackageName.isNotBlank() && !resolvedPackageName.startsWith("github.")) {
            installingPackageToAppId[resolvedPackageName] = app.id
        }
        startInstallTimeout(app.id)

        if (_skipInstallScanPro.value) {
            scope.launch {
                val extractDir = File(context.cacheDir, "shizuku_split_${app.id}_${System.currentTimeMillis()}")
                try {
                    val parts: List<File> = when (packageType) {
                        ApkPackageType.PLAIN_APK -> listOf(apkFile)
                        ApkPackageType.SPLIT_BUNDLE -> extractSplitApks(apkFile, extractDir)
                        ApkPackageType.UNKNOWN -> emptyList()
                    }
                    val res = ShizukuInstallerHelper.installWithShizuku(
                        context = context,
                        apkFiles = parts,
                        skipInstallScanPro = true
                    )
                    timeoutJobs.remove(app.id)?.cancel()
                    if (res.success) {
                        completeInstallSuccess(app.id, resolvedPackageName, apkFile.absolutePath)
                    } else {
                        if (resolvedPackageName.isNotBlank()) installingPackageToAppId.remove(resolvedPackageName)
                        updateState(app.id) {
                            it.copy(
                                phase = DownloadPhase.ERROR,
                                failureType = if (res.stillBlockedByPlayProtect) {
                                    InstallFailureType.PLAY_PROTECT_BLOCKED
                                } else {
                                    InstallFailureType.GENERIC
                                },
                                confirmIntent = null,
                                statusDetails = res.commandLogs.lastOrNull() ?: res.message,
                                message = res.message
                            )
                        }
                    }
                } finally {
                    runCatching { extractDir.deleteRecursively() }
                }
            }
            return
        }

        val sessionResult = runCatching {
            when (packageType) {
                ApkPackageType.PLAIN_APK -> installApksInSingleSession(
                    app = app,
                    apkFiles = listOf(apkFile),
                    originalArchivePath = apkFile.absolutePath,
                    resolvedPackageName = resolvedPackageName
                )
                ApkPackageType.SPLIT_BUNDLE -> {
                    val extractDir = File(context.cacheDir, "split_extract/${app.id}_${System.currentTimeMillis()}")
                    try {
                        val splitApks = extractSplitApks(apkFile, extractDir)
                        if (splitApks.isEmpty()) {
                            throw IllegalStateException("No split .apk entries found in bundle.")
                        }
                        val splitPkg = resolvePackageNameFromSplitApks(splitApks) ?: resolvedPackageName
                        if (splitPkg.isNotBlank() && !splitPkg.startsWith("github.")) {
                            installingPackageToAppId[splitPkg] = app.id
                            updateState(app.id) { it.copy(packageName = splitPkg) }
                        }
                        installApksInSingleSession(
                            app = app,
                            apkFiles = splitApks,
                            originalArchivePath = apkFile.absolutePath,
                            resolvedPackageName = splitPkg
                        )
                    } finally {
                        runCatching { extractDir.deleteRecursively() }
                    }
                }
                ApkPackageType.UNKNOWN -> throw IllegalStateException("Unsupported package type")
            }
        }

        sessionResult.onFailure { sessionErr ->
            timeoutJobs.remove(app.id)?.cancel()
            val detail = buildString {
                append(sessionErr.javaClass.simpleName)
                val msg = sessionErr.localizedMessage ?: sessionErr.message
                if (!msg.isNullOrBlank()) append(": ").append(msg)
            }
            updateState(app.id) {
                it.copy(
                    phase = DownloadPhase.ERROR,
                    failureType = InstallFailureType.GENERIC,
                    confirmIntent = null,
                    statusDetails = detail,
                    message = if (packageType == ApkPackageType.SPLIT_BUNDLE) {
                        "Split APK PackageInstaller failed"
                    } else {
                        "PackageInstaller session failed"
                    }
                )
            }
        }
    }

    private fun installApksInSingleSession(
        app: CatalogAppEntity,
        apkFiles: List<File>,
        originalArchivePath: String,
        resolvedPackageName: String
    ) {
        val installer = context.packageManager.packageInstaller
        val totalSize = apkFiles.sumOf { it.length() }.coerceAtLeast(1L)

        if (resolvedPackageName.isNotBlank() && !resolvedPackageName.startsWith("github.")) {
            runCatching {
                installer.mySessions
                    .filter { it.appPackageName == resolvedPackageName }
                    .forEach { stale ->
                        sessionToAppId.remove(stale.sessionId)
                        runCatching { installer.abandonSession(stale.sessionId) }
                    }
            }
        }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(totalSize)
            setAppLabel(app.name)
            if (resolvedPackageName.isNotBlank() && !resolvedPackageName.startsWith("github.")) {
                setAppPackageName(resolvedPackageName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching { setRequestUpdateOwnership(true) }
            }
        }

        val sessionId = installer.createSession(params)
        sessionToAppId[sessionId] = app.id

        try {
            installer.openSession(sessionId).use { session ->
                apkFiles.forEachIndexed { index, splitFile ->
                    val entryName = "${index}_${splitFile.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                    FileInputStream(splitFile).use { input ->
                        session.openWrite(entryName, 0L, splitFile.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                }

                val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = InstallResultReceiver.actionFor(context)
                    setPackage(context.packageName)
                    putExtra(InstallResultReceiver.EXTRA_APP_ID, app.id)
                    putExtra(InstallResultReceiver.EXTRA_APP_NAME, app.name)
                    putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, resolvedPackageName)
                    putExtra(InstallResultReceiver.EXTRA_APK_PATH, originalArchivePath)
                    putExtra(InstallResultReceiver.EXTRA_APK_SIZE, totalSize)
                }

                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)

                updateState(app.id) {
                    it.copy(
                        phase = DownloadPhase.INSTALLING,
                        message = "Waiting for install confirmation..."
                    )
                }

                session.commit(statusIntent.intentSender)
            }
        } catch (t: Throwable) {
            sessionToAppId.remove(sessionId)
            runCatching { installer.abandonSession(sessionId) }
            throw t
        }
    }

    internal fun handleInstallResult(
        appIdExtra: String?,
        sessionId: Int,
        status: Int,
        statusMessage: String?,
        packageNameExtra: String?,
        apkPath: String?,
        apkSizeBytes: Long,
        confirmIntent: Intent?
    ) {
        val appId = appIdExtra?.takeIf { it.isNotBlank() }
            ?: sessionToAppId[sessionId]
            ?: packageNameExtra?.let { installingPackageToAppId[it] }

        if (appId == null) {
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && confirmIntent != null) {
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val launched = runCatching {
                    context.startActivity(confirmIntent)
                    true
                }.getOrDefault(false)
                if (!launched) {
                    _pendingActivityIntents.tryEmit(confirmIntent)
                }
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                StandaloneInstallEventBus.emit(
                    sessionId = sessionId,
                    success = false,
                    detail = formatInstallerFailureDetails(status, statusMessage),
                    status = status,
                    isPlayProtectBlocked = PlayProtectHelper.isPlayProtectBlocked(status, statusMessage)
                )
            } else {
                StandaloneInstallEventBus.emit(
                    sessionId = sessionId,
                    success = true,
                    detail = "Installed successfully.",
                    status = status,
                    isPlayProtectBlocked = false
                )
            }
            return
        }

        val current = _downloads.value[appId]
        val resolvedPkg = packageNameExtra?.takeIf { it.isNotBlank() }
            ?: current?.packageName.orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirmIntent != null) {
                    updateState(appId) {
                        it.copy(
                            phase = DownloadPhase.INSTALLING,
                            failureType = InstallFailureType.NONE,
                            confirmIntent = confirmIntent,
                            message = "Confirm installation when prompted..."
                        )
                    }
                    // Queue into FIFO confirm queue so multi-app "Update all" never overwrites or drops
                    // confirmation prompts when the foreground Activity pauses during app 1's system prompt.
                    enqueuePendingConfirm(appId, confirmIntent)
                    if (_pendingActivityIntents.subscriptionCount.value > 0) {
                        _pendingActivityIntents.tryEmit(confirmIntent)
                    }
                } else {
                    clearPendingConfirm(appId)
                    sessionToAppId.remove(sessionId)
                    timeoutJobs.remove(appId)?.cancel()
                    if (resolvedPkg.isNotBlank()) {
                        installingPackageToAppId.remove(resolvedPkg)
                    }
                    updateState(appId) {
                        it.copy(
                            phase = DownloadPhase.ERROR,
                            failureType = InstallFailureType.GENERIC,
                            confirmIntent = null,
                            statusDetails = statusMessage?.takeIf { s -> s.isNotBlank() }
                                ?: "STATUS_PENDING_USER_ACTION returned without confirmation Intent",
                            message = "System installer confirmation unavailable."
                        )
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                clearPendingConfirm(appId)
                sessionToAppId.remove(sessionId)
                completeInstallSuccess(appId, resolvedPkg, apkPath)
            }

            else -> {
                clearPendingConfirm(appId)
                sessionToAppId.remove(sessionId)
                timeoutJobs.remove(appId)?.cancel()
                if (resolvedPkg.isNotBlank()) {
                    installingPackageToAppId.remove(resolvedPkg)
                }

                val app = activeApps[appId]
                val installedVersion = if (resolvedPkg.isNotBlank() && !resolvedPkg.startsWith("github.")) {
                    getInstalledVersion(resolvedPkg)
                } else null

                val mapped = mapInstallerFailure(
                    status = status,
                    statusMessage = statusMessage,
                    apkSizeBytes = apkSizeBytes.coerceAtLeast(current?.totalBytes ?: 0L),
                    installedVersion = installedVersion,
                    targetVersion = app?.latestVersion
                )

                if (mapped.failureType == InstallFailureType.INVALID && !apkPath.isNullOrBlank()) {
                    runCatching { File(apkPath).delete() }
                }

                val exactDetails = formatInstallerFailureDetails(status, statusMessage)

                updateState(appId) {
                    it.copy(
                        phase = DownloadPhase.ERROR,
                        failureType = mapped.failureType,
                        neededStorageMb = mapped.neededStorageMb,
                        sharedUserConflictPackage = mapped.sharedUserConflictPackage,
                        confirmIntent = null,
                        awaitingUninstallRetry = false,
                        statusDetails = exactDetails,
                        message = mapped.userMessage
                    )
                }

                // For STATUS_FAILURE_INCOMPATIBLE, automatically request the next best ABI asset
                if (mapped.failureType == InstallFailureType.INCOMPATIBLE && app != null) {
                    val tried = triedUrlsByApp[appId]?.toSet() ?: setOfNotNull(app.apkDownloadUrl)
                    _incompatibleRetryRequests.tryEmit(IncompatibleRetryRequest(app = app, triedUrls = tried))
                } else if (mapped.failureType == InstallFailureType.CONFLICT &&
                    !mapped.sharedUserConflictPackage.isNullOrBlank() &&
                    app != null
                ) {
                    _sharedUserConflictRetryRequests.tryEmit(
                        SharedUserConflictRetryRequest(
                            app = app,
                            sharedUserPackage = mapped.sharedUserConflictPackage,
                            failedUrl = app.apkDownloadUrl.orEmpty()
                        )
                    )
                }
            }
        }
    }

    fun onPackageAddedOrReplaced(packageName: String) {
        if (packageName.isBlank()) return
        val matchedAppId = installingPackageToAppId.remove(packageName)
            ?: _downloads.value.values.firstOrNull {
                it.packageName == packageName &&
                    (it.phase == DownloadPhase.INSTALLING ||
                        (it.phase == DownloadPhase.ERROR && it.failureType == InstallFailureType.TIMEOUT))
            }?.appId

        if (matchedAppId != null) {
            val apkPath = _downloads.value[matchedAppId]?.apkFilePath
            completeInstallSuccess(matchedAppId, packageName, apkPath)
        } else {
            _installedPackageEvents.tryEmit(packageName)
        }
    }

    fun onPackageRemoved(packageName: String) {
        if (packageName.isBlank()) return
        val pending = pendingUninstallRetry.remove(packageName) ?: return
        scope.launch {
            if (pending.apkFile.exists() && pending.apkFile.length() > 0L) {
                proceedWithInstallPermissionCheck(pending.app, pending.apkFile, pending.resolvedPackageName)
            } else {
                startOrResumeDownload(pending.app, attempt = 0, resetTriedUrls = false)
            }
        }
    }

    private fun completeInstallSuccess(appId: String, packageName: String, apkPath: String?) {
        clearPendingConfirm(appId)
        timeoutJobs.remove(appId)?.cancel()
        if (packageName.isNotBlank()) {
            installingPackageToAppId.remove(packageName)
            pendingUninstallRetry.remove(packageName)
        }

        updateState(appId) {
            it.copy(
                phase = DownloadPhase.COMPLETED,
                failureType = InstallFailureType.NONE,
                sharedUserConflictPackage = null,
                progress = 1f,
                confirmIntent = null,
                awaitingUninstallRetry = false,
                message = "Done · installed"
            )
        }

        val installedAppEntity = activeApps[appId]
        _installedPackageEvents.tryEmit(packageName.ifBlank { appId })

        scope.launch {
            if (packageName.isNotBlank() && !packageName.startsWith("github.")) {
                val inspection = PackageSignatureHelper.inspect(context, packageName)
                val buildTag = installedAppEntity?.remoteBuildTag
                    ?.takeIf { it.isNotBlank() }
                    ?: installedAppEntity?.latestVersion
                    .orEmpty()
                val buildDate = VersionComparator.formatBuildDate(installedAppEntity?.releasePublishedAt).orEmpty()
                if (buildTag.isNotBlank() || inspection.isInstalled) {
                    runCatching {
                        installedBuildRecordDao.upsert(
                            InstalledBuildRecordEntity(
                                packageName = packageName,
                                appId = appId,
                                installedAppVersion = inspection.versionName
                                    ?: VersionComparator.normalize(installedAppEntity?.latestVersion),
                                installedVersionCode = inspection.versionCode,
                                buildTag = buildTag,
                                buildDate = buildDate,
                                installedAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
            val prefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
            if (prefs?.deleteApkAfterInstall == true && !apkPath.isNullOrBlank()) {
                runCatching { File(apkPath).delete() }
            }
            runCatching { downloadTaskDao.deleteByAppId(appId) }
            if (packageName.isNotBlank() && !packageName.startsWith("github.")) {
                runCatching { updateNotificationManager.onPackageInstalledOrReplaced(packageName) }
            } else {
                runCatching { updateNotificationManager.reconcilePendingUpdates(onlyIfAlreadyActive = true) }
            }
        }
    }

    private fun expectedSizeBytesFallback(app: CatalogAppEntity): Long =
        (_downloads.value[app.id]?.totalBytes ?: 0L).coerceAtLeast(app.apkSizeBytes)

    private fun promotePartToFinal(partFile: File, finalFile: File) {
        if (!partFile.exists()) return
        if (finalFile.exists()) runCatching { finalFile.delete() }
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            runCatching { partFile.delete() }
        }
    }

    private suspend fun persistTaskEntity(
        app: CatalogAppEntity,
        partFile: File,
        finalFile: File,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        errorMessage: String?
    ) {
        runCatching {
            downloadTaskDao.upsert(
                DownloadTaskEntity(
                    appId = app.id,
                    appName = app.name,
                    packageName = app.packageName,
                    versionName = app.latestVersion.orEmpty(),
                    versionCode = app.remoteVersionCode ?: 0L,
                    apkUrl = app.apkDownloadUrl.orEmpty(),
                    apkFileName = app.apkFileName ?: finalFile.name,
                    expectedSha256 = app.expectedSha256,
                    partFilePath = partFile.absolutePath,
                    finalFilePath = finalFile.absolutePath,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                    status = status,
                    errorMessage = errorMessage,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun entityToCatalogApp(entity: DownloadTaskEntity): CatalogAppEntity = CatalogAppEntity(
        id = entity.appId,
        name = entity.appName,
        packageName = entity.packageName,
        githubRepo = "",
        category = "Open Source",
        group = "ONLINE",
        description = "",
        iconCode = entity.appName.take(2).uppercase(),
        latestVersion = entity.versionName.takeIf { it.isNotBlank() },
        remoteVersionCode = entity.versionCode.takeIf { it > 0L },
        apkDownloadUrl = entity.apkUrl,
        apkFileName = entity.apkFileName,
        apkSizeBytes = entity.totalBytes,
        expectedSha256 = entity.expectedSha256
    )

    private fun startInstallTimeout(appId: String) {
        timeoutJobs.remove(appId)?.cancel()
        val timeoutMs = if (_skipInstallScanPro.value) {
            maxOf(INSTALL_TIMEOUT_MS, 105_000L)
        } else {
            INSTALL_TIMEOUT_MS
        }
        timeoutJobs[appId] = scope.launch {
            delay(timeoutMs)
            val current = _downloads.value[appId]
            if (current != null && current.phase == DownloadPhase.INSTALLING && !current.awaitingUninstallRetry) {
                if (current.confirmIntent != null) {
                    // Keep queued confirmation recoverable instead of failing multi-app batch updates while awaiting user tap.
                    updateState(appId) {
                        it.copy(
                            phase = DownloadPhase.INSTALLING,
                            message = "Tap Confirm to finish installing"
                        )
                    }
                } else {
                    updateState(appId) {
                        it.copy(
                            phase = DownloadPhase.ERROR,
                            failureType = InstallFailureType.TIMEOUT,
                            message = "Install did not finish"
                        )
                    }
                }
            }
        }
    }

    fun openInstalledApp(packageName: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launch); true }.getOrDefault(false)
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun inspectPackageSignature(packageName: String): InstalledPackageInspection =
        PackageSignatureHelper.inspect(context, packageName)

    private fun isPackageInstalled(packageName: String): Boolean = getInstalledVersion(packageName) != null

    private fun getInstalledVersion(packageName: String): String? =
        runCatching { context.packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()

    private fun resolveRealPackageName(app: CatalogAppEntity, apkFile: File): String {
        val fromArchive = extractPackageNameFromApk(apkFile)
        if (!fromArchive.isNullOrBlank()) return fromArchive
        return app.packageName
    }

    private fun resolvePackageNameFromSplitApks(splitApks: List<File>): String? {
        val ordered = splitApks.sortedBy { if (it.name.contains("base", ignoreCase = true)) 0 else 1 }
        for (f in ordered) {
            val pkg = extractPackageNameFromApk(f)
            if (!pkg.isNullOrBlank()) return pkg
        }
        return null
    }

    private fun extractPackageNameFromApk(apkFile: File): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0L)
            )?.packageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)?.packageName
        }
    }.getOrNull()

    private fun extractSplitApks(bundleFile: File, destDir: File): List<File> {
        if (!destDir.exists()) destDir.mkdirs()
        val canonicalDest = destDir.canonicalPath
        val extracted = mutableListOf<File>()
        ZipFile(bundleFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !entry.name.endsWith(".apk", ignoreCase = true)) continue
                val cleanName = entry.name.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val outFile = File(destDir, cleanName)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) continue
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
                if (outFile.length() > 0L) extracted.add(outFile)
            }
        }
        return extracted
    }

    private fun isValidZipArchive(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 4L) return false
        val header = ByteArray(4)
        FileInputStream(file).use { if (it.read(header) < 4) return false }
        if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) return false
        ZipFile(file).use { zip -> zip.entries().hasMoreElements() }
    }.getOrDefault(false)

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            var n: Int
            while (fis.read(buf).also { n = it } > 0) {
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun updateState(
        appId: String,
        allowProgressReset: Boolean = true,
        transform: (DownloadTaskState) -> DownloadTaskState
    ) {
        _downloads.update { map ->
            val current = map[appId] ?: DownloadTaskState(appId = appId)
            val updated = transform(current)
            val clamped = if (!allowProgressReset &&
                current.phase == DownloadPhase.DOWNLOADING &&
                updated.phase == DownloadPhase.DOWNLOADING
            ) {
                updated.copy(
                    downloadedBytes = maxOf(current.downloadedBytes, updated.downloadedBytes),
                    progress = maxOf(current.progress, updated.progress)
                )
            } else {
                updated
            }
            map + (appId to clamped)
        }
    }

    data class MappedInstallFailure(
        val failureType: InstallFailureType,
        val userMessage: String,
        val neededStorageMb: Long = 0L,
        val sharedUserConflictPackage: String? = null
    )

    companion object {
        const val INSTALL_TIMEOUT_MS = 60_000L

        private val sharedUserConflictRegex = Regex(
            """(?i)\bshared\s+user\s+([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)\b"""
        )

        fun extractSharedUserPackage(statusMessage: String?): String? {
            if (statusMessage.isNullOrBlank()) return null
            return sharedUserConflictRegex.find(statusMessage)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() }
        }

        fun isTrustedDownloadHost(url: String): Boolean {
            val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host.orEmpty().lowercase()
            if (host.isBlank()) return false
            return host == "github.com" ||
                host.endsWith(".github.com") ||
                host.endsWith(".githubusercontent.com") ||
                host == "f-droid.org" ||
                host.endsWith(".f-droid.org") ||
                host == "izzysoft.de" ||
                host.endsWith(".izzysoft.de")
        }

        fun computeResumeWriteMode(httpCode: Int, existingBytes: Long): Boolean =
            httpCode == 206 && existingBytes > 0L

        fun buildBaseFileKey(app: CatalogAppEntity): String {
            val safeId = app.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val safeBase = (app.apkFileName ?: "${app.id}.apk").replace(Regex("[^a-zA-Z0-9._-]"), "_")
            return "${safeId}_${app.remoteVersionCode ?: 0L}_$safeBase"
        }

        fun buildFinalApkFile(dir: File, app: CatalogAppEntity): File =
            File(dir, buildBaseFileKey(app))

        fun buildPartFile(dir: File, app: CatalogAppEntity): File =
            File(dir, "${buildBaseFileKey(app)}.part")

        fun detectPackageType(file: File): ApkPackageType {
            val lower = file.name.lowercase()
            if (lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm")) {
                return ApkPackageType.SPLIT_BUNDLE
            }
            return runCatching {
                ZipFile(file).use { zip ->
                    var hasManifest = false
                    var hasNestedApk = false
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (name == "AndroidManifest.xml") hasManifest = true
                        if (name.endsWith(".apk", ignoreCase = true)) hasNestedApk = true
                    }
                    when {
                        hasManifest -> ApkPackageType.PLAIN_APK
                        hasNestedApk -> ApkPackageType.SPLIT_BUNDLE
                        else -> ApkPackageType.UNKNOWN
                    }
                }
            }.getOrDefault(if (lower.endsWith(".apk")) ApkPackageType.PLAIN_APK else ApkPackageType.UNKNOWN)
        }

        fun estimateNeededStorageMb(apkSizeBytes: Long): Long {
            val requiredBytes = (apkSizeBytes.coerceAtLeast(1024L * 1024L) * 2.5).toLong()
            return ceil(requiredBytes / (1024.0 * 1024.0)).toLong().coerceAtLeast(1L)
        }

        fun formatInstallerFailureDetails(status: Int, statusMessage: String?): String {
            val codeName = when (status) {
                PackageInstaller.STATUS_FAILURE -> "STATUS_FAILURE"
                PackageInstaller.STATUS_FAILURE_BLOCKED -> "STATUS_FAILURE_BLOCKED"
                PackageInstaller.STATUS_FAILURE_ABORTED -> "STATUS_FAILURE_ABORTED"
                PackageInstaller.STATUS_FAILURE_INVALID -> "STATUS_FAILURE_INVALID"
                PackageInstaller.STATUS_FAILURE_CONFLICT -> "STATUS_FAILURE_CONFLICT"
                PackageInstaller.STATUS_FAILURE_STORAGE -> "STATUS_FAILURE_STORAGE"
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "STATUS_FAILURE_INCOMPATIBLE"
                else -> "STATUS_$status"
            }
            val cleaned = statusMessage?.trim()?.takeIf { it.isNotEmpty() }
            return if (cleaned != null) "$codeName: $cleaned" else codeName
        }

        fun mapInstallerFailure(
            status: Int,
            statusMessage: String?,
            apkSizeBytes: Long,
            installedVersion: String? = null,
            targetVersion: String? = null
        ): MappedInstallFailure {
            val msgUpper = statusMessage.orEmpty().uppercase()
            val sharedUserPkg = extractSharedUserPackage(statusMessage)
            val isSharedUserConflict = msgUpper.contains("SHARED_USER_INCOMPATIBLE") || sharedUserPkg != null
            val isDowngrade = msgUpper.contains("DOWNGRADE") ||
                (installedVersion != null && targetVersion != null && VersionComparator.isNewer(targetVersion, installedVersion))

            return when (status) {
                PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    when {
                        isDowngrade -> MappedInstallFailure(
                            failureType = InstallFailureType.VERSION_DOWNGRADE,
                            userMessage = "A newer version of this app is installed. Uninstall it to install this version."
                        )
                        isSharedUserConflict -> {
                            val conflictHint = sharedUserPkg?.let { " with $it" }.orEmpty()
                            MappedInstallFailure(
                                failureType = InstallFailureType.CONFLICT,
                                userMessage = "Signature conflict$conflictHint. Install both apps from the same source (F-Droid or GitHub).",
                                sharedUserConflictPackage = sharedUserPkg
                            )
                        }
                        else -> MappedInstallFailure(
                            failureType = InstallFailureType.CONFLICT,
                            userMessage = "A different version of this app with another signature is installed. Uninstall it first."
                        )
                    }
                }
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                    MappedInstallFailure(
                        failureType = InstallFailureType.INCOMPATIBLE,
                        userMessage = "This build does not match your device (CPU or Android version)."
                    )
                }
                PackageInstaller.STATUS_FAILURE_INVALID -> {
                    val detail = statusMessage?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    MappedInstallFailure(
                        failureType = InstallFailureType.INVALID,
                        userMessage = "The APK file is invalid or corrupted$detail."
                    )
                }
                PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    val neededMb = estimateNeededStorageMb(apkSizeBytes)
                    MappedInstallFailure(
                        failureType = InstallFailureType.STORAGE,
                        userMessage = "Not enough free space. Need about $neededMb MB free.",
                        neededStorageMb = neededMb
                    )
                }
                PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                    val detail = statusMessage?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                    MappedInstallFailure(
                        failureType = InstallFailureType.PLAY_PROTECT_BLOCKED,
                        userMessage = "Play Protect blocked this install$detail"
                    )
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    if (PlayProtectHelper.isPlayProtectBlocked(status, statusMessage)) {
                        MappedInstallFailure(
                            failureType = InstallFailureType.PLAY_PROTECT_BLOCKED,
                            userMessage = "Play Protect blocked this install"
                        )
                    } else {
                        val detail = statusMessage?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                        MappedInstallFailure(
                            failureType = InstallFailureType.CANCELLED,
                            userMessage = "Install cancelled$detail"
                        )
                    }
                }
                else -> {
                    when {
                        PlayProtectHelper.isPlayProtectBlocked(status, statusMessage) -> MappedInstallFailure(
                            failureType = InstallFailureType.PLAY_PROTECT_BLOCKED,
                            userMessage = "Play Protect blocked this install"
                        )
                        isDowngrade -> MappedInstallFailure(
                            failureType = InstallFailureType.VERSION_DOWNGRADE,
                            userMessage = "A newer version of this app is installed. Uninstall it to install this version."
                        )
                        isSharedUserConflict -> {
                            val conflictHint = sharedUserPkg?.let { " with $it" }.orEmpty()
                            MappedInstallFailure(
                                failureType = InstallFailureType.CONFLICT,
                                userMessage = "Signature conflict$conflictHint. Install both apps from the same source (F-Droid or GitHub).",
                                sharedUserConflictPackage = sharedUserPkg
                            )
                        }
                        msgUpper.contains("SIGNATURE") || msgUpper.contains("UPDATE_INCOMPATIBLE") -> MappedInstallFailure(
                            failureType = InstallFailureType.CONFLICT,
                            userMessage = "A different version of this app with another signature is installed. Uninstall it first."
                        )
                        else -> MappedInstallFailure(
                            failureType = InstallFailureType.GENERIC,
                            userMessage = statusMessage?.takeIf { it.isNotBlank() }?.let { "Install failed: $it" }
                                ?: "Install failed (status $status)."
                        )
                    }
                }
            }
        }
    }
}

data class StandaloneInstallResult(
    val sessionId: Int,
    val success: Boolean,
    val detail: String,
    val status: Int = 0,
    val isPlayProtectBlocked: Boolean = false
)

object StandaloneInstallEventBus {
    private val _events = MutableSharedFlow<StandaloneInstallResult>(extraBufferCapacity = 8)
    val events: SharedFlow<StandaloneInstallResult> = _events.asSharedFlow()

    fun emit(
        sessionId: Int,
        success: Boolean,
        detail: String,
        status: Int = 0,
        isPlayProtectBlocked: Boolean = false
    ) {
        _events.tryEmit(StandaloneInstallResult(sessionId, success, detail, status, isPlayProtectBlocked))
    }
}

/**
 * Receives session-based PackageInstaller status callbacks and forwards every status
 * (PENDING_USER_ACTION, SUCCESS, CONFLICT, INCOMPATIBLE, INVALID, STORAGE, BLOCKED, ABORTED)
 * to ApkDownloadInstallManager so the UI always updates or displays the exact failure reason.
 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val appId = intent.getStringExtra(EXTRA_APP_ID)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
        val apkPath = intent.getStringExtra(EXTRA_APK_PATH)
        val apkSize = intent.getLongExtra(EXTRA_APK_SIZE, 0L)
        val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                UpdateNotificationEntryPoint::class.java
            )
        }.getOrNull() ?: return

        entryPoint.apkDownloadInstallManager().handleInstallResult(
            appIdExtra = appId,
            sessionId = sessionId,
            status = status,
            statusMessage = statusMessage,
            packageNameExtra = pkg,
            apkPath = apkPath,
            apkSizeBytes = apkSize,
            confirmIntent = confirmIntent
        )
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.deviceinfo.yfrxwb.ACTION_PACKAGE_INSTALL_RESULT"
        const val EXTRA_APP_ID = "extra_app_id"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APK_PATH = "extra_apk_path"
        const val EXTRA_APK_SIZE = "extra_apk_size"

        fun actionFor(context: Context): String = "${context.packageName}.ACTION_PACKAGE_INSTALL_RESULT"
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
