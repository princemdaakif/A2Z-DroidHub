package com.example.feature.selfupdate

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.work.WorkManager
import com.example.core.flavor.FlavorFeatures
import com.example.core.version.ReleaseVersioning
import com.example.data.local.PreferencesRepository
import com.example.data.remote.GitHubReleaseDto
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.store.ShizukuInstallerHelper
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SelfUpdateEntryPoint {
    fun selfUpdateManager(): SelfUpdateManager
    fun selfUpdatePreferences(): SelfUpdatePreferences
    fun preferencesRepository(): PreferencesRepository
    fun edgePanelPreferences(): com.example.feature.tools.edgepanel.EdgePanelPreferences
    fun automationScheduler(): com.example.feature.automation.AutomationScheduler
}

sealed interface BackgroundUpdateOutcome {
    data object Skipped : BackgroundUpdateOutcome
    data object UpToDate : BackgroundUpdateOutcome
    data class NotifyOnlyAvailable(val candidate: SelfUpdateCandidate) : BackgroundUpdateOutcome
    data class ReadyToInstall(val candidate: SelfUpdateCandidate) : BackgroundUpdateOutcome
    data class AutoInstallStarted(val candidate: SelfUpdateCandidate) : BackgroundUpdateOutcome
    data class Failed(val detail: String) : BackgroundUpdateOutcome
}

class SelfUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
            CoroutineScope(Dispatchers.IO + ceHandler).launch {
                try {
                    val mgr = EntryPointAccessors.fromApplication(
                        appContext,
                        SelfUpdateEntryPoint::class.java
                    ).selfUpdateManager()
                    mgr.handlePendingUserAction(confirmIntent)
                } catch (_: Throwable) {
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
        CoroutineScope(Dispatchers.IO + ceHandler).launch {
            try {
                val mgr = EntryPointAccessors.fromApplication(
                    appContext,
                    SelfUpdateEntryPoint::class.java
                ).selfUpdateManager()
                mgr.handleInstallCallback(status, statusMessage)
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

@Singleton
class SelfUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val preferencesRepository: PreferencesRepository,
    private val selfUpdatePreferences: SelfUpdatePreferences,
    private val migrationBackupManager: MigrationBackupManager
) {
    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ceHandler)

    private val _uiState = MutableStateFlow(SelfUpdateUiState())
    val uiState: StateFlow<SelfUpdateUiState> = _uiState.asStateFlow()

    private val _pendingConfirmEvents = MutableSharedFlow<Intent>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val pendingConfirmEvents: SharedFlow<Intent> = _pendingConfirmEvents.asSharedFlow()

    @Volatile
    private var pendingConfirmIntent: Intent? = null

    @Volatile
    private var confirmIntentLaunchedOnce: Boolean = false

    @Volatile
    private var isForegroundActivityResumed: Boolean = false

    @Volatile
    private var installWatchdogJob: Job? = null

    @Volatile
    private var activeProInstallJob: Job? = null

    @Volatile
    private var installStartedElapsedMs: Long = 0L

    @Volatile
    private var activeDownloadJob: Job? = null

    @Volatile
    private var activeDownloadCall: Call? = null

    @Volatile
    private var lastAppOpenCheckElapsedMs: Long = 0L

    @Volatile
    private var dismissedSessionVersionCode: Int = 0

    private val releaseListType = Types.newParameterizedType(List::class.java, GitHubReleaseDto::class.java)

    init {
        scope.launch {
            val (installedName, installedCode) = getInstalledVersionInfo()
            purgeOutdatedCachedApks(installedCode, installedName)
            var whatsNewEvaluated = false
            selfUpdatePreferences.snapshotFlow.collectLatest { snap ->
                val history = buildReleaseHistory(snap.cachedReleasesJson, installedName, installedCode)
                if (!whatsNewEvaluated) {
                    whatsNewEvaluated = true
                    if (snap.lastSeenWhatsNewVersionCode == 0 && snap.pendingUpdatedVersionName.isBlank()) {
                        selfUpdatePreferences.markWhatsNewSeen(installedCode)
                    } else if (snap.pendingUpdatedVersionName.isNotBlank() ||
                        (snap.lastSeenWhatsNewVersionCode in 1 until installedCode)
                    ) {
                        val rawNotes = snap.pendingUpdatedReleaseNotes.ifBlank {
                            history.firstOrNull {
                                SelfUpdateVerifier.normalizeVersionName(it.versionName)
                                    .equals(SelfUpdateVerifier.normalizeVersionName(installedName), ignoreCase = true)
                            }?.let {
                                SelfUpdateVerifier.formatCleanReleaseNotes(
                                    GroupedReleaseNotes(
                                        whatsNew = it.whatsNew,
                                        whatsImproved = it.whatsImproved,
                                        whatsFixed = it.whatsFixed,
                                        otherChanges = it.otherChanges
                                    )
                                )
                            }.orEmpty()
                        }
                        val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(rawNotes)
                        _uiState.update { cur ->
                            cur.copy(
                                showWhatsNewSheet = true,
                                postUpdateVersionName = snap.pendingUpdatedVersionName.ifBlank { installedName },
                                postUpdateReleaseNotes = grouped.toMarkdown(),
                                postUpdateWhatsNew = grouped.whatsNew,
                                postUpdateWhatsImproved = grouped.whatsImproved,
                                postUpdateWhatsFixed = grouped.whatsFixed,
                                postUpdateOtherChanges = grouped.otherChanges
                            )
                        }
                    }
                }
                val nowMs = System.currentTimeMillis()
                val snoozedNow = snap.snoozedVersionCode > 0 && nowMs < snap.snoozedUntilMs
                _uiState.update { cur ->
                    cur.copy(
                        mode = snap.mode,
                        autoCheckEnabled = snap.autoCheckEnabled,
                        checkIntervalHours = snap.checkIntervalHours,
                        wifiOnly = snap.wifiOnly,
                        chargingOnly = snap.chargingOnly,
                        includeBeta = snap.includeBeta,
                        autoInstallViaShizuku = snap.autoInstallViaShizuku,
                        installedVersionName = installedName,
                        installedVersionCode = installedCode,
                        lastCheckedMs = snap.lastCheckMs,
                        skippedVersionCode = snap.skippedVersionCode,
                        isSnoozed = snoozedNow && cur.candidate?.versionCode == snap.snoozedVersionCode,
                        installLog = snap.installLog,
                        releaseHistory = history
                    )
                }
            }
        }
    }

    private fun buildReleaseHistory(
        cachedJson: String,
        installedName: String,
        installedCode: Int
    ): List<ReleaseChangelogEntry> {
        val fromJson = SelfUpdateVerifier.parseReleaseHistoryFromJson(cachedJson)
        val cleanInstalled = SelfUpdateVerifier.normalizeVersionName(installedName).ifBlank { "2.1.0" }
        val currentEntry = ReleaseChangelogEntry(
            versionName = cleanInstalled,
            versionCode = installedCode,
            publishedAt = "Installed"
        )
        return if (fromJson.isEmpty()) {
            listOf(currentEntry)
        } else if (fromJson.none { SelfUpdateVerifier.normalizeVersionName(it.versionName).equals(cleanInstalled, ignoreCase = true) }) {
            (fromJson + currentEntry).take(6)
        } else {
            fromJson
        }
    }

    fun getInstalledVersionInfo(): Pair<String, Int> {
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull()
        val rawName = pkgInfo?.versionName ?: com.example.BuildConfig.VERSION_NAME
        val versionName = SelfUpdateVerifier.normalizeVersionName(rawName).ifBlank {
            SelfUpdateVerifier.normalizeVersionName(com.example.BuildConfig.VERSION_NAME).ifBlank { "1.0.0" }
        }
        val versionCode = if (pkgInfo != null) {
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pkgInfo).toInt()
        } else {
            com.example.BuildConfig.VERSION_CODE
        }
        return versionName to versionCode
    }

    /**
     * Deletes any cached APK in `cacheDir/updates/` whose versionCode <= installedVersionCode
     * and clears stale ready-APK preferences so outdated APKs never trigger a false update dialog.
     */
    private suspend fun purgeOutdatedCachedApks(installedVersionCode: Int, installedVersionName: String) {
        runCatching {
            val snap = selfUpdatePreferences.getSnapshot()
            val readyNotNewer = (snap.readyVersionCode in 1..installedVersionCode) ||
                (snap.readyVersionName.isNotBlank() &&
                    SelfUpdateVerifier.compareSemVer(snap.readyVersionName, installedVersionName) <= 0)
            if (readyNotNewer) {
                selfUpdatePreferences.clearReadyDownloadedApk()
            }
            val dir = getUpdatesCacheDir()
            val downloadInFlight = activeDownloadCall != null
            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                when {
                    file.name.endsWith(".apk", ignoreCase = true) -> {
                        val archiveCode = SelfUpdateVerifier.getApkArchiveVersionCode(context, file)
                        if (archiveCode <= 0 || archiveCode <= installedVersionCode) {
                            runCatching { file.delete() }
                        }
                    }
                    file.name.endsWith(".part", ignoreCase = true) -> {
                        if (downloadInFlight) return@forEach
                        val partVersion = SelfUpdateVerifier.parsePartFileVersionCode(file.name)
                        val metaFile = File(dir, "${file.name}.meta")
                        if (partVersion == null || partVersion <= installedVersionCode || !metaFile.isFile) {
                            runCatching { file.delete() }
                            runCatching { metaFile.delete() }
                        }
                    }
                    file.name.endsWith(".part.meta", ignoreCase = true) -> {
                        if (downloadInFlight) return@forEach
                        val partFile = File(dir, file.name.removeSuffix(".meta"))
                        if (!partFile.isFile) {
                            runCatching { file.delete() }
                        }
                    }
                }
            }
        }
    }

    fun consumeManualFeedbackMessage() {
        _uiState.update { it.copy(manualFeedbackMessage = null) }
    }

    /**
     * Auto-checks for updates on foreground resume using rate-limit-free `update.json` (zero API limit),
     * debounced to at most once every 1 hour, respecting user toggle, 24h snooze, and active transfers/calls.
     */
    suspend fun checkOnAppOpen(force: Boolean = false): SelfUpdateCandidate? = withContext(Dispatchers.IO) {
        val appPrefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        if (appPrefs?.offlineModeEnabled == true) return@withContext null
        if (!isOnline()) return@withContext null

        val snap = selfUpdatePreferences.getSnapshot()
        if (!force && (!snap.autoCheckEnabled || snap.mode == SelfUpdateMode.OFF)) {
            return@withContext null
        }
        if (!force && SelfUpdateVerifier.shouldDeferAutomaticUpdate(context)) {
            return@withContext null
        }

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force &&
            ((snap.lastResumeCheckMs > 0L && (nowWall - snap.lastResumeCheckMs) < APP_RESUME_DEBOUNCE_MS) ||
                (lastAppOpenCheckElapsedMs > 0L && (nowElapsed - lastAppOpenCheckElapsedMs) < APP_RESUME_DEBOUNCE_MS))
        ) {
            return@withContext _uiState.value.candidate
        }
        lastAppOpenCheckElapsedMs = nowElapsed
        selfUpdatePreferences.saveResumeCheckMs(nowWall)

        // Restore any already-downloaded verified APK first
        restoreCachedCandidateSilently(snap)

        val candidate = checkNowInternal(
            manual = false,
            targetFullFlavor = FlavorFeatures.isFullVersion,
            allowSameVersion = false
        ) ?: return@withContext null

        if (candidate.versionCode == snap.skippedVersionCode) {
            _uiState.update { it.copy(candidate = null, stage = SelfUpdateStage.IDLE, showUpdateDialog = false) }
            return@withContext null
        }

        val isSnoozedForCandidate = candidate.versionCode == snap.snoozedVersionCode &&
            System.currentTimeMillis() < snap.snoozedUntilMs

        val shouldAutoShowDialog = !isSnoozedForCandidate &&
            !SelfUpdateVerifier.shouldDeferAutomaticUpdate(context) &&
            candidate.versionCode != dismissedSessionVersionCode &&
            _uiState.value.stage != SelfUpdateStage.DOWNLOADING &&
            _uiState.value.stage != SelfUpdateStage.INSTALLING

        if (shouldAutoShowDialog || isSnoozedForCandidate) {
            _uiState.update {
                it.copy(
                    isSnoozed = isSnoozedForCandidate,
                    showUpdateDialog = if (shouldAutoShowDialog) true else it.showUpdateDialog
                )
            }
        }

        // If user already downloaded & verified this exact version in cache, mark READY_TO_INSTALL
        val existingReady = snap.readyApkPath.takeIf { it.isNotBlank() }?.let(::File)
        if (snap.readyVersionCode == candidate.versionCode &&
            existingReady != null && existingReady.isFile && existingReady.canRead() && existingReady.length() > 1024L
        ) {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    candidate = candidate,
                    isSnoozed = isSnoozedForCandidate,
                    cachedApkPath = existingReady.absolutePath,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = "Update v${candidate.versionName} verified and ready to install.",
                    showUpdateDialog = shouldAutoShowDialog || it.showUpdateDialog
                )
            }
        }
        candidate
    }

    /**
     * Kept for callers such as Application startup — delegates to rate-limit-free `checkOnAppOpen()`.
     */
    suspend fun checkIfDueOnAppStart(): SelfUpdateCandidate? = checkOnAppOpen(force = false)

    private suspend fun restoreCachedCandidateSilently(snap: SelfUpdatePrefsSnapshot) {
        val (installedName, installedCode) = getInstalledVersionInfo()
        purgeOutdatedCachedApks(installedCode, installedName)
        val readyFile = snap.readyApkPath.takeIf { it.isNotBlank() }?.let(::File)
        val readyNormName = SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName)
        if (snap.readyVersionCode > installedCode &&
            readyNormName.isNotBlank() &&
            SelfUpdateVerifier.compareSemVer(readyNormName, installedName) > 0 &&
            readyFile != null && readyFile.isFile && readyFile.canRead() && readyFile.length() > 1024L
        ) {
            val report = SelfUpdateVerifier.inspectAndVerifyApk(
                context = context,
                apkFile = readyFile,
                expectedSha256 = null,
                allowSameVersion = false
            )
            if (!report.allPassed) {
                runCatching { readyFile.delete() }
                selfUpdatePreferences.clearReadyDownloadedApk()
                return
            }
            val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(snap.readyReleaseNotes)
            val candidate = SelfUpdateCandidate(
                tagName = "v$readyNormName",
                releaseName = "A2Z DroidHub v$readyNormName",
                versionName = readyNormName,
                versionCode = snap.readyVersionCode,
                isPrerelease = false,
                releaseNotes = grouped.toMarkdown(),
                whatsNew = grouped.whatsNew,
                whatsImproved = grouped.whatsImproved,
                whatsFixed = grouped.whatsFixed,
                otherChanges = grouped.otherChanges,
                releaseUrl = snap.readyReleaseUrl.ifBlank { SelfUpdateVerifier.RELEASES_WEB_URL },
                publishedAt = "",
                assetName = snap.readyAssetName.ifBlank { readyFile.name },
                assetDownloadUrl = "",
                assetSizeBytes = readyFile.length(),
                checksumsUrl = null,
                flavorLabel = "Release"
            )
            val isSnoozed = candidate.versionCode == snap.snoozedVersionCode &&
                System.currentTimeMillis() < snap.snoozedUntilMs
            _uiState.update {
                if (it.candidate == null || it.candidate.isPreview) {
                    it.copy(
                        stage = SelfUpdateStage.READY_TO_INSTALL,
                        candidate = candidate,
                        isSnoozed = isSnoozed,
                        cachedApkPath = readyFile.absolutePath,
                        verification = report,
                        failureType = SelfUpdateFailureType.NONE,
                        statusMessage = "Update v${candidate.versionName} verified and ready to install."
                    )
                } else it
            }
        }
    }

    suspend fun checkNow(manual: Boolean = true): SelfUpdateCandidate? {
        return checkNowInternal(
            manual = manual,
            targetFullFlavor = FlavorFeatures.isFullVersion,
            allowSameVersion = false
        )
    }

    suspend fun runBackgroundUpdateCycle(isAppStart: Boolean = false): BackgroundUpdateOutcome =
        withContext(Dispatchers.IO) {
            val appPrefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
            if (appPrefs?.offlineModeEnabled == true) return@withContext BackgroundUpdateOutcome.Skipped
            if (!isOnline()) return@withContext BackgroundUpdateOutcome.Skipped
            if (SelfUpdateVerifier.shouldDeferAutomaticUpdate(context)) {
                return@withContext BackgroundUpdateOutcome.Skipped
            }

            val snap = selfUpdatePreferences.getSnapshot()
            if (!snap.autoCheckEnabled || snap.mode == SelfUpdateMode.OFF) {
                return@withContext BackgroundUpdateOutcome.Skipped
            }
            if (!meetsNetworkAndPowerConstraints(snap.wifiOnly, snap.chargingOnly)) {
                return@withContext BackgroundUpdateOutcome.Skipped
            }

            val candidate = checkNowInternal(
                manual = false,
                targetFullFlavor = FlavorFeatures.isFullVersion,
                allowSameVersion = false
            ) ?: return@withContext BackgroundUpdateOutcome.UpToDate

            if (candidate.versionCode == snap.skippedVersionCode) {
                return@withContext BackgroundUpdateOutcome.Skipped
            }

            if (snap.mode == SelfUpdateMode.NOTIFY_ONLY) {
                return@withContext BackgroundUpdateOutcome.NotifyOnlyAvailable(candidate)
            }

            if (SelfUpdateVerifier.shouldDeferAutomaticUpdate(context)) {
                return@withContext BackgroundUpdateOutcome.NotifyOnlyAvailable(candidate)
            }

            val existingFile = snap.readyApkPath.takeIf { it.isNotBlank() }?.let(::File)
            val alreadyVerified = snap.readyVersionCode == candidate.versionCode &&
                existingFile != null && existingFile.isFile && existingFile.canRead() && existingFile.length() > 1024L

            val apkFile: File
            val report: SelfUpdateVerificationReport
            if (alreadyVerified && existingFile != null) {
                val cachedReport = SelfUpdateVerifier.inspectAndVerifyApk(
                    context = context,
                    apkFile = existingFile,
                    expectedSha256 = null,
                    allowSameVersion = false,
                    expectedSizeBytes = candidate.assetSizeBytes
                )
                if (cachedReport.allPassed) {
                    apkFile = existingFile
                    report = cachedReport
                } else {
                    runCatching { existingFile.delete() }
                    val dl = downloadAndVerifySync(candidate, allowSameVersion = false)
                    if (dl == null) {
                        return@withContext BackgroundUpdateOutcome.Failed(_uiState.value.statusMessage)
                    }
                    apkFile = dl.first
                    report = dl.second
                }
            } else {
                val dl = downloadAndVerifySync(candidate, allowSameVersion = false)
                if (dl == null) {
                    return@withContext BackgroundUpdateOutcome.Failed(_uiState.value.statusMessage)
                }
                apkFile = dl.first
                report = dl.second
            }

            if (!report.allPassed) {
                return@withContext BackgroundUpdateOutcome.Failed(report.errorReason ?: report.failureType.title)
            }

            selfUpdatePreferences.saveReadyDownloadedApk(candidate, apkFile.absolutePath)
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    candidate = candidate,
                    cachedApkPath = apkFile.absolutePath,
                    verification = report,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = "Update v${candidate.versionName} verified and ready to install."
                )
            }

            if (snap.mode == SelfUpdateMode.INSTALL_AUTO) {
                val shizukuReady = isShizukuReady()
                if (shizukuReady) {
                    val ok = installViaProSync(candidate, apkFile, fromUserScreen = false)
                    if (ok) return@withContext BackgroundUpdateOutcome.AutoInstallStarted(candidate)
                    // Background Shizuku failure should fall back cleanly to READY_TO_INSTALL notification.
                    _uiState.update {
                        it.copy(
                            stage = SelfUpdateStage.READY_TO_INSTALL,
                            failureType = SelfUpdateFailureType.NONE,
                            statusMessage = "Update v${candidate.versionName} verified and ready to install."
                        )
                    }
                } else if (SelfUpdateVerifier.canAttemptUnattendedSelfUpdate(context)) {
                    val committed = commitPackageInstallerSession(
                        candidate = candidate,
                        apkFile = apkFile,
                        fromUserScreen = false
                    )
                    if (committed) {
                        return@withContext BackgroundUpdateOutcome.AutoInstallStarted(candidate)
                    }
                }
            }

            BackgroundUpdateOutcome.ReadyToInstall(candidate)
        }

    suspend fun openPromptFromNotification() = withContext(Dispatchers.IO) {
        val snap = selfUpdatePreferences.getSnapshot()
        val (_, installedCode) = getInstalledVersionInfo()
        val readyFile = snap.readyApkPath.takeIf { it.isNotBlank() }?.let(::File)
        if (snap.readyVersionCode > installedCode &&
            readyFile != null && readyFile.isFile && readyFile.canRead() && readyFile.length() > 1024L
        ) {
            val report = SelfUpdateVerifier.inspectAndVerifyApk(
                context = context,
                apkFile = readyFile,
                expectedSha256 = null,
                allowSameVersion = false
            )
            if (!report.allPassed) {
                runCatching { readyFile.delete() }
            }
            if (report.allPassed) {
                val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(snap.readyReleaseNotes)
                val readyCandidate = SelfUpdateCandidate(
                    tagName = "v${SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName)}",
                    releaseName = "A2Z DroidHub v${SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName)}",
                    versionName = SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName),
                    versionCode = snap.readyVersionCode,
                    isPrerelease = false,
                    releaseNotes = grouped.toMarkdown(),
                    whatsNew = grouped.whatsNew,
                    whatsImproved = grouped.whatsImproved,
                    whatsFixed = grouped.whatsFixed,
                    otherChanges = grouped.otherChanges,
                    releaseUrl = snap.readyReleaseUrl.ifBlank { SelfUpdateVerifier.RELEASES_WEB_URL },
                    publishedAt = "",
                    assetName = snap.readyAssetName.ifBlank { readyFile.name },
                    assetDownloadUrl = "",
                    assetSizeBytes = readyFile.length(),
                    checksumsUrl = null,
                    flavorLabel = "Release"
                )
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.READY_TO_INSTALL,
                        candidate = readyCandidate,
                        isSnoozed = false,
                        cachedApkPath = readyFile.absolutePath,
                        verification = report,
                        failureType = SelfUpdateFailureType.NONE,
                        statusMessage = "Update v${readyCandidate.versionName} is downloaded, verified, and ready to install.",
                        showUpdateDialog = true
                    )
                }
                return@withContext
            }
        }
        val currentCandidate = _uiState.value.candidate
        val (installedName, currentInstalledCode) = getInstalledVersionInfo()
        if (currentCandidate != null &&
            SelfUpdateVerifier.isCandidateNewer(currentCandidate, currentInstalledCode, installedName)
        ) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        } else {
            checkNow(manual = true)
        }
    }

    /**
     * Rate-limit-free release lookup:
     * 1) Primary: Direct `releases/latest/download/update.json` (GitHub release asset CDN — ZERO 60/hr API limit).
     * 2) Fallback: Follow `releases/latest` web redirect + release HTML/expanded_assets (ZERO API limit).
     * 3) Optional last resort: GitHub API only when user has a personal token or explicitly enabled beta releases.
     */
    private suspend fun fetchLatestCandidateRateLimitFree(
        includeBeta: Boolean,
        targetFullFlavor: Boolean
    ): Triple<SelfUpdateCandidate?, String, String?> = withContext(Dispatchers.IO) {
        val appPrefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        if (appPrefs?.offlineModeEnabled == true) {
            return@withContext Triple(
                null,
                "Offline mode",
                "Offline mode is enabled. Turn off Offline mode in Settings to check for updates."
            )
        }
        if (!isOnline()) {
            return@withContext Triple(
                null,
                "No network",
                "No internet connection. Connect to Wi-Fi or mobile data to check for updates."
            )
        }

        // Tier 1: Unlimited CDN `update.json` attached to latest release
        if (!includeBeta) {
            val manifestResult = fetchUpdateJsonManifest()
            if (manifestResult != null) {
                val enriched = enrichCandidateNotesFromGitHubIfEmpty(manifestResult)
                return@withContext Triple(enriched, "update.json (rate-limit-free CDN)", null)
            }
        }

        // Tier 2: Unlimited GitHub web redirect `/releases/latest` -> `/releases/tag/vX.Y.Z` + HTML assets
        if (!includeBeta) {
            val webResult = fetchLatestFromWebRedirect()
            if (webResult != null) {
                val enriched = enrichCandidateNotesFromGitHubIfEmpty(webResult)
                return@withContext Triple(enriched, "GitHub Releases web (rate-limit-free)", null)
            }
        }

        // Tier 3: Optional API fallback only if user configured a token or opted into beta releases
        val token = runCatching { preferencesRepository.getDecryptedGitHubToken() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (includeBeta || token != null) {
            val (releases, apiErr) = fetchReleasesFromGitHub(includeBeta = includeBeta)
            if (apiErr == null && releases.isNotEmpty()) {
                val latestAny = SelfUpdateVerifier.selectBestUpdate(
                    releases = releases,
                    installedVersionCode = 0,
                    includeBeta = includeBeta,
                    isFullFlavor = targetFullFlavor,
                    allowSameVersion = true,
                    installedVersionName = "0.0.0"
                )
                if (latestAny != null) {
                    return@withContext Triple(latestAny, "GitHub API", null)
                }
            }
        }

        // Try web redirect once more even if includeBeta was set, so we never fail with rate limit
        val finalWebFallback = fetchLatestFromWebRedirect()
        if (finalWebFallback != null) {
            return@withContext Triple(finalWebFallback, "GitHub Releases web", null)
        }

        Triple(
            null,
            "Unavailable",
            "Could not reach GitHub Releases right now. Check your internet connection and try again."
        )
    }

    private suspend fun fetchUpdateJsonManifest(): SelfUpdateCandidate? {
        return runCatching {
            val req = Request.Builder()
                .url(SelfUpdateVerifier.UPDATE_MANIFEST_URL)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val parsed = SelfUpdateVerifier.parseUpdateManifestJson(body) ?: return@runCatching null
                selfUpdatePreferences.saveFetchCache(
                    checkMs = System.currentTimeMillis(),
                    etag = resp.header("ETag").orEmpty(),
                    cachedJson = body
                )
                parsed
            }
        }.getOrNull()
    }

    /**
     * When `update.json` or the HTML redirect returns empty release notes, read the real body
     * from the GitHub Releases API (or release page HTML) without inventing placeholder text.
     */
    private suspend fun enrichCandidateNotesFromGitHubIfEmpty(candidate: SelfUpdateCandidate): SelfUpdateCandidate {
        if (!candidate.groupedNotes.isEmpty) return candidate

        val token = runCatching { preferencesRepository.getDecryptedGitHubToken() }.getOrNull()
            ?.takeIf { it.isNotBlank() }

        // 1. Try GitHub API for this exact release tag
        val apiBodyAndDate = runCatching {
            val apiUrl = "https://api.github.com/repos/${SelfUpdateVerifier.GITHUB_OWNER}/${SelfUpdateVerifier.GITHUB_REPO}/releases/tags/${candidate.tagName}"
            val reqBuilder = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
            if (token != null) {
                reqBuilder.header("Authorization", "Bearer $token")
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = resp.body?.string().orEmpty()
                val adapter = moshi.adapter(GitHubReleaseDto::class.java)
                val dto = runCatching { adapter.fromJson(json) }.getOrNull() ?: return@runCatching null
                Triple(
                    dto.body.orEmpty(),
                    dto.publishedAt.orEmpty(),
                    dto.htmlUrl.orEmpty()
                )
            }
        }.getOrNull()

        if (apiBodyAndDate != null) {
            val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(apiBodyAndDate.first)
            if (!grouped.isEmpty || apiBodyAndDate.second.isNotBlank()) {
                return candidate.copy(
                    releaseNotes = grouped.toMarkdown(),
                    whatsNew = grouped.whatsNew,
                    whatsImproved = grouped.whatsImproved,
                    whatsFixed = grouped.whatsFixed,
                    otherChanges = grouped.otherChanges,
                    publishedAt = candidate.publishedAt.ifBlank { apiBodyAndDate.second },
                    releaseUrl = candidate.releaseUrl.ifBlank { apiBodyAndDate.third }
                )
            }
        }

        // 2. Fallback: scrape the full balanced markdown-body div from the GitHub release page HTML
        val htmlUrl = candidate.releaseUrl.takeIf { it.startsWith("https://github.com/") }
            ?: "${SelfUpdateVerifier.RELEASES_WEB_URL}/tag/${candidate.tagName}"
        val htmlNotes = runCatching {
            val req = Request.Builder()
                .url(htmlUrl)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching ""
                SelfUpdateVerifier.extractChangelogFromReleaseHtml(resp.body?.string().orEmpty())
            }
        }.getOrDefault("")

        if (htmlNotes.isNotBlank()) {
            val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(htmlNotes)
            if (!grouped.isEmpty) {
                return candidate.copy(
                    releaseNotes = grouped.toMarkdown(),
                    whatsNew = grouped.whatsNew,
                    whatsImproved = grouped.whatsImproved,
                    whatsFixed = grouped.whatsFixed,
                    otherChanges = grouped.otherChanges,
                    releaseUrl = htmlUrl
                )
            }
        }

        return candidate
    }

    private suspend fun fetchLatestFromWebRedirect(): SelfUpdateCandidate? {
        return runCatching {
            val req = Request.Builder()
                .url(SelfUpdateVerifier.LATEST_RELEASE_WEB_URL)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val finalUrl = resp.request.url.toString()
                val tag = SelfUpdateVerifier.parseReleaseTagFromRedirectUrl(finalUrl) ?: return@runCatching null
                val html = resp.body?.string().orEmpty()
                val parsedVer = ReleaseVersioning.parseTagOrNull(tag) ?: return@runCatching null
                val changelog = SelfUpdateVerifier.extractChangelogFromReleaseHtml(html)

                // Try expanded_assets fragment to discover exact signed APK filename (still zero API rate limit)
                val assetsHtml = runCatching {
                    val assetReq = Request.Builder()
                        .url(SelfUpdateVerifier.expandedAssetsUrl(tag))
                        .header("Accept", "text/html")
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                        .build()
                    okHttpClient.newCall(assetReq).execute().use { aResp ->
                        if (aResp.isSuccessful) aResp.body?.string().orEmpty() else ""
                    }
                }.getOrDefault("")

                val (assetName, assetUrl) = SelfUpdateVerifier.extractApkAssetFromHtml(
                    html = assetsHtml.ifBlank { html },
                    tag = tag
                )

                selfUpdatePreferences.saveFetchCache(
                    checkMs = System.currentTimeMillis(),
                    etag = "",
                    cachedJson = null
                )

                val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(changelog)
                val cleanChangelog = grouped.toMarkdown()
                val ciCompatibleCode = SelfUpdateVerifier.inferCiCompatibleVersionCode(parsedVer.versionName)

                SelfUpdateCandidate(
                    tagName = tag,
                    releaseName = "A2Z DroidHub v${parsedVer.versionName}",
                    versionName = parsedVer.versionName,
                    versionCode = ciCompatibleCode,
                    isPrerelease = tag.contains("-", ignoreCase = true),
                    releaseNotes = cleanChangelog,
                    whatsNew = grouped.whatsNew,
                    whatsImproved = grouped.whatsImproved,
                    whatsFixed = grouped.whatsFixed,
                    otherChanges = grouped.otherChanges,
                    releaseUrl = finalUrl,
                    publishedAt = "",
                    assetName = assetName,
                    assetDownloadUrl = assetUrl,
                    assetSizeBytes = 0L,
                    checksumsUrl = SelfUpdateVerifier.defaultChecksumsUrl(tag),
                    flavorLabel = if (assetName.lowercase().contains("lite")) "Lite" else "Release"
                )
            }
        }.getOrNull()
    }

    /**
     * Queries GitHub `/releases/latest` (used only as optional fallback when token or beta is enabled).
     */
    private suspend fun fetchReleasesFromGitHub(includeBeta: Boolean): Pair<List<GitHubReleaseDto>, String?> =
        withContext(Dispatchers.IO) {
            val snap = selfUpdatePreferences.getSnapshot()
            val token = runCatching { preferencesRepository.getDecryptedGitHubToken() }.getOrNull()
                ?.takeIf { it.isNotBlank() }

            val targetUrl = if (includeBeta) {
                SelfUpdateVerifier.RELEASES_API_URL
            } else {
                SelfUpdateVerifier.LATEST_RELEASE_API_URL
            }

            val reqBuilder = Request.Builder()
                .url(targetUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
            if (snap.etag.isNotBlank() && snap.cachedReleasesJson.isNotBlank() && !includeBeta) {
                reqBuilder.header("If-None-Match", snap.etag)
            }
            if (token != null) {
                reqBuilder.header("Authorization", "Bearer $token")
            }

            val rawJson: String = runCatching {
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val code = resp.code
                    val remaining = resp.header("X-RateLimit-Remaining")
                    val resetEpoch = resp.header("X-RateLimit-Reset")
                    val newEtag = resp.header("ETag")
                    when (code) {
                        304 -> {
                            selfUpdatePreferences.saveFetchCache(
                                checkMs = System.currentTimeMillis(),
                                etag = newEtag ?: snap.etag,
                                cachedJson = null
                            )
                            snap.cachedReleasesJson
                        }
                        200 -> {
                            val body = resp.body?.string().orEmpty()
                            selfUpdatePreferences.saveFetchCache(
                                checkMs = System.currentTimeMillis(),
                                etag = newEtag.orEmpty(),
                                cachedJson = body
                            )
                            body
                        }
                        404 -> {
                            if (!includeBeta) {
                                return@withContext fetchReleasesListFallback(token)
                            }
                            return@withContext emptyList<GitHubReleaseDto>() to "No published releases found on GitHub yet."
                        }
                        403, 429 -> {
                            return@withContext emptyList<GitHubReleaseDto>() to
                                SelfUpdateVerifier.formatRateLimitError(remaining, resetEpoch)
                        }
                        else -> {
                            return@withContext emptyList<GitHubReleaseDto>() to
                                "GitHub returned HTTP $code while checking releases."
                        }
                    }
                }
            }.getOrElse { err ->
                return@withContext emptyList<GitHubReleaseDto>() to
                    "Network error while checking updates: ${err.message ?: "Unable to connect"}"
            }

            parseReleasesJson(rawJson) to null
        }

    private suspend fun fetchReleasesListFallback(token: String?): Pair<List<GitHubReleaseDto>, String?> {
        val reqBuilder = Request.Builder()
            .url(SelfUpdateVerifier.RELEASES_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
        if (token != null) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        return runCatching {
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching emptyList<GitHubReleaseDto>() to "GitHub returned HTTP ${resp.code}."
                }
                val body = resp.body?.string().orEmpty()
                selfUpdatePreferences.saveFetchCache(
                    checkMs = System.currentTimeMillis(),
                    etag = resp.header("ETag").orEmpty(),
                    cachedJson = body
                )
                parseReleasesJson(body) to null
            }
        }.getOrElse { err ->
            emptyList<GitHubReleaseDto>() to "Network error: ${err.message ?: "Unable to connect"}"
        }
    }

    private fun parseReleasesJson(rawJson: String): List<GitHubReleaseDto> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            val adapter = moshi.adapter<List<GitHubReleaseDto>>(releaseListType)
            runCatching { adapter.fromJson(trimmed) }.getOrNull().orEmpty()
        } else {
            val adapter = moshi.adapter(GitHubReleaseDto::class.java)
            runCatching { adapter.fromJson(trimmed) }.getOrNull()?.let(::listOf).orEmpty()
        }
    }

    private suspend fun checkNowInternal(
        manual: Boolean,
        targetFullFlavor: Boolean,
        allowSameVersion: Boolean
    ): SelfUpdateCandidate? = withContext(Dispatchers.IO) {
        val snap = selfUpdatePreferences.getSnapshot()
        if (manual) {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.CHECKING,
                    failureType = SelfUpdateFailureType.NONE,
                    isSwitchingToLite = !targetFullFlavor && FlavorFeatures.isFullVersion,
                    statusMessage = "Checking for latest A2Z DroidHub release..."
                )
            }
        }

        try {
            val fetchedTriple = withTimeoutOrNull(30_000L) {
                fetchLatestCandidateRateLimitFree(
                    includeBeta = snap.includeBeta,
                    targetFullFlavor = targetFullFlavor
                )
            } ?: Triple(
                null,
                "Timed out",
                "Timed out checking for updates. Please verify your internet connection and try again."
            )
            val (remoteLatest, _, fetchError) = fetchedTriple

            if (fetchError != null || remoteLatest == null) {
                if (manual) {
                    _uiState.update {
                        it.copy(
                            stage = SelfUpdateStage.FAILED,
                            failureType = SelfUpdateFailureType.NETWORK_OR_RATE_LIMIT,
                            statusMessage = fetchError ?: "Could not check for updates right now."
                        )
                    }
                }
                return@withContext null
            }

        val (installedName, installedCode) = getInstalledVersionInfo()
        val isNewer = SelfUpdateVerifier.isCandidateNewer(
            candidate = remoteLatest,
            installedVersionCode = installedCode,
            installedVersionName = installedName,
            allowSameVersion = allowSameVersion
        )

        if (!isNewer) {
            purgeOutdatedCachedApks(installedCode, installedName)
            val cleanInstalled = SelfUpdateVerifier.normalizeVersionName(installedName)
            val upToDateMsg = "You're already on the latest version (v$cleanInstalled)"
            _uiState.update {
                it.copy(
                    stage = if (manual) SelfUpdateStage.UP_TO_DATE else SelfUpdateStage.IDLE,
                    candidate = null,
                    cachedApkPath = null,
                    verification = null,
                    failureType = SelfUpdateFailureType.NONE,
                    isSwitchingToLite = false,
                    showUpdateDialog = false,
                    statusMessage = if (manual) upToDateMsg else "",
                    manualFeedbackMessage = if (manual) upToDateMsg else null
                )
            }
            return@withContext null
        }

            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.UPDATE_AVAILABLE,
                    candidate = remoteLatest,
                    verification = null,
                    cachedApkPath = null,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = "A2Z DroidHub v${remoteLatest.versionName} is available.",
                    manualFeedbackMessage = null,
                    showUpdateDialog = if (manual) true else it.showUpdateDialog
                )
            }
            remoteLatest
        } finally {
            if (_uiState.value.stage == SelfUpdateStage.CHECKING) {
                _uiState.update { st ->
                    st.copy(
                        stage = if (st.candidate != null) SelfUpdateStage.UPDATE_AVAILABLE else SelfUpdateStage.IDLE
                    )
                }
            }
        }
    }

    fun switchToLiteBuild() {
        if (!FlavorFeatures.isFullVersion) return
        scope.launch {
            val candidate = checkNowInternal(
                manual = true,
                targetFullFlavor = false,
                allowSameVersion = true
            ) ?: return@launch
            downloadAndVerifySelected(allowSameVersion = true)
        }
    }

    fun cancelDownload() {
        runCatching { activeDownloadCall?.cancel() }
        activeDownloadCall = null
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        cleanUpdatesCache(keepLatestApk = false, keepMatchingPartName = null)
        _uiState.update {
            it.copy(
                stage = if (it.candidate != null) SelfUpdateStage.UPDATE_AVAILABLE else SelfUpdateStage.IDLE,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                downloadSpeedBytesPerSec = 0L,
                etaSeconds = -1L,
                statusMessage = "Download cancelled."
            )
        }
    }

    fun downloadAndVerifySelected(allowSameVersion: Boolean = _uiState.value.isSwitchingToLite) {
        val candidate = _uiState.value.candidate ?: return
        activeDownloadJob?.cancel()
        if (candidate.isPreview) {
            runPreviewUpdateAnimation(candidate)
            return
        }
        activeDownloadJob = scope.launch {
            val existingPath = _uiState.value.cachedApkPath
            if (existingPath != null && File(existingPath).exists() && _uiState.value.verification?.allPassed == true) {
                triggerPreferredInstall(fromUserScreen = true)
                return@launch
            }
            val result = downloadAndVerifySync(candidate, allowSameVersion = allowSameVersion) ?: return@launch
            val (apkFile, report) = result
            if (!report.allPassed) return@launch

            selfUpdatePreferences.saveReadyDownloadedApk(candidate, apkFile.absolutePath)
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    cachedApkPath = apkFile.absolutePath,
                    verification = report,
                    failureType = SelfUpdateFailureType.NONE,
                    downloadProgress = 1f,
                    downloadSpeedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    statusMessage = "Verified and ready to install."
                )
            }
            triggerPreferredInstall(fromUserScreen = true)
        }
    }

    private fun runPreviewUpdateAnimation(previewCandidate: SelfUpdateCandidate) {
        activeDownloadJob = scope.launch {
            val total = previewCandidate.assetSizeBytes.coerceAtLeast(18_400_000L)
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.DOWNLOADING,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = total,
                    downloadSpeedBytesPerSec = 6_400_000L,
                    etaSeconds = 3L,
                    statusMessage = "Preview: downloading ${previewCandidate.assetName}..."
                )
            }
            val steps = 12
            for (step in 1..steps) {
                kotlinx.coroutines.delay(90L)
                val frac = step / steps.toFloat()
                val dl = (total * frac).toLong()
                val eta = SelfUpdateVerifier.computeDownloadEtaSeconds(dl, total, 6_400_000L)
                _uiState.update {
                    it.copy(
                        downloadProgress = frac,
                        downloadedBytes = dl,
                        downloadSpeedBytesPerSec = 6_400_000L,
                        etaSeconds = eta
                    )
                }
            }
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.VERIFYING,
                    downloadProgress = 1f,
                    etaSeconds = 0L,
                    statusMessage = "Preview: verifying SHA-256 & signing certificate..."
                )
            }
            kotlinx.coroutines.delay(450L)
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.INSTALLING,
                    statusMessage = "Preview: launching Android Package Installer..."
                )
            }
            kotlinx.coroutines.delay(450L)
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.SUCCEEDED,
                    statusMessage = "Preview complete! No actual package was downloaded or modified."
                )
            }
        }
    }

    private fun triggerPreferredInstall(fromUserScreen: Boolean) {
        val state = _uiState.value
        val useShizuku = (state.autoInstallViaShizuku || state.mode == SelfUpdateMode.INSTALL_AUTO) && isShizukuReady()
        if (useShizuku) {
            launchProInstall(fallbackToStandardOnTransportFailure = fromUserScreen)
        } else {
            launchStandardInstall(fromUserScreen = fromUserScreen)
        }
    }

    private fun getUpdatesCacheDir(): File {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun cleanUpdatesCache(
        keepLatestApk: Boolean,
        keepMatchingPartName: String? = null
    ) {
        runCatching {
            val cacheUpdates = getUpdatesCacheDir()
            cacheUpdates.listFiles()?.forEach { file ->
                val keepApk = keepLatestApk && file.name == LATEST_APK_FILE_NAME
                val keepPart = !keepMatchingPartName.isNullOrBlank() &&
                    (file.name == keepMatchingPartName || file.name == "$keepMatchingPartName.meta")
                if (!keepApk && !keepPart) {
                    runCatching { file.delete() }
                }
            }
            // Clean legacy external self_updates directory
            context.getExternalFilesDir("self_updates")?.listFiles()?.forEach { old ->
                runCatching { old.delete() }
            }
        }
    }

    private suspend fun downloadAndVerifySync(
        candidate: SelfUpdateCandidate,
        allowSameVersion: Boolean
    ): Pair<File, SelfUpdateVerificationReport>? = withContext(Dispatchers.IO) {
        val updatesDir = getUpdatesCacheDir()
        val apkFile = File(updatesDir, LATEST_APK_FILE_NAME)
        val partFileName = "update-v${candidate.versionCode}.apk.part"
        val tmpFile = File(updatesDir, partFileName)
        val metaFile = File(updatesDir, "$partFileName.meta")
        val expectedMeta = "${candidate.versionCode}|${candidate.assetDownloadUrl}"

        val canResume = tmpFile.isFile &&
            tmpFile.length() > 0L &&
            metaFile.isFile &&
            runCatching { metaFile.readText().trim() == expectedMeta }.getOrDefault(false)

        if (!canResume) {
            runCatching { tmpFile.delete() }
            runCatching { metaFile.delete() }
            cleanUpdatesCache(keepLatestApk = false, keepMatchingPartName = null)
        } else {
            cleanUpdatesCache(keepLatestApk = false, keepMatchingPartName = partFileName)
        }

        val existingOffset = if (canResume) tmpFile.length() else 0L
        val initProgress = if (existingOffset > 0L && candidate.assetSizeBytes > 0L) {
            (existingOffset.toFloat() / candidate.assetSizeBytes.toFloat()).coerceIn(0f, 0.99f)
        } else {
            0f
        }

        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.DOWNLOADING,
                downloadProgress = initProgress,
                downloadedBytes = existingOffset,
                totalBytes = candidate.assetSizeBytes,
                downloadSpeedBytesPerSec = 0L,
                etaSeconds = -1L,
                verification = null,
                failureType = SelfUpdateFailureType.NONE,
                statusMessage = if (existingOffset > 0L) {
                    "Resuming ${candidate.assetName}..."
                } else {
                    "Downloading ${candidate.assetName}..."
                }
            )
        }

        val expectedSha = candidate.expectedSha256?.takeIf { it.isNotBlank() }
            ?: candidate.checksumsUrl?.let { url ->
                runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            SelfUpdateVerifier.parseSha256Sums(resp.body?.string(), candidate.assetName)
                        } else null
                    }
                }.getOrNull()
            }

        val downloadResult = runCatching {
            // If exact expected size is already present in .apk.part, proceed straight to verification.
            if (candidate.assetSizeBytes > 0L && existingOffset == candidate.assetSizeBytes) {
                runCatching { metaFile.delete() }
                if (apkFile.exists()) apkFile.delete()
                if (!tmpFile.renameTo(apkFile)) {
                    tmpFile.copyTo(apkFile, overwrite = true)
                    tmpFile.delete()
                }
                return@runCatching
            }

            fun executeDownloadRequest(resumeFromByte: Long) {
                val reqBuilder = Request.Builder()
                    .url(candidate.assetDownloadUrl)
                    .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                if (resumeFromByte > 0L) {
                    reqBuilder.header("Range", "bytes=$resumeFromByte-")
                }
                val call = okHttpClient.newCall(reqBuilder.build())
                activeDownloadCall = call
                call.execute().use { resp ->
                    if (resp.code == 416 && resumeFromByte > 0L) {
                        // Server range out of bounds -> clear .part and retry full GET once
                        runCatching { tmpFile.delete() }
                        runCatching { metaFile.delete() }
                        executeDownloadRequest(resumeFromByte = 0L)
                        return@use
                    }
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code} downloading ${candidate.assetName}")
                    }
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("text/html") || contentType.contains("application/json")) {
                        error("Unexpected response content type ($contentType) instead of APK binary")
                    }
                    val body = resp.body ?: error("Empty APK response body")
                    val isPartial = resp.code == 206 && resumeFromByte > 0L
                    val contentRange = if (isPartial) {
                        SelfUpdateVerifier.parseContentRangeHeader(resp.header("Content-Range"))
                    } else null
                    val appendMode = isPartial && (contentRange == null || contentRange.startByte == resumeFromByte)

                    var downloaded = if (appendMode) resumeFromByte else 0L
                    val bodyLen = body.contentLength().takeIf { it > 0L } ?: 0L
                    val total = when {
                        contentRange != null && contentRange.totalBytes > 0L -> contentRange.totalBytes
                        appendMode && bodyLen > 0L -> resumeFromByte + bodyLen
                        bodyLen > 0L -> bodyLen
                        else -> candidate.assetSizeBytes
                    }
                    if (!appendMode && tmpFile.exists()) {
                        runCatching { tmpFile.delete() }
                    }
                    runCatching { metaFile.writeText(expectedMeta) }

                    var lastEmitTime = SystemClock.elapsedRealtime()
                    var lastEmitBytes = downloaded
                    var smoothSpeed = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile, appendMode).use { output ->
                            val buf = ByteArray(32 * 1024)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (!coroutineContext.isActive) {
                                    throw CancellationException("Download cancelled")
                                }
                                output.write(buf, 0, read)
                                downloaded += read

                                val now = SystemClock.elapsedRealtime()
                                val elapsedMs = now - lastEmitTime
                                if (elapsedMs >= 120L || (total > 0L && downloaded == total)) {
                                    val deltaBytes = (downloaded - lastEmitBytes).coerceAtLeast(0L)
                                    val instSpeed = if (elapsedMs > 0L) (deltaBytes * 1000L) / elapsedMs else 0L
                                    smoothSpeed = if (smoothSpeed == 0L) instSpeed else (smoothSpeed * 6 + instSpeed * 4) / 10
                                    val pct = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                    val etaSec = SelfUpdateVerifier.computeDownloadEtaSeconds(downloaded, total, smoothSpeed)
                                    _uiState.update { st ->
                                        st.copy(
                                            downloadProgress = maxOf(st.downloadProgress, pct),
                                            downloadedBytes = downloaded,
                                            totalBytes = total,
                                            downloadSpeedBytesPerSec = smoothSpeed,
                                            etaSeconds = etaSec
                                        )
                                    }
                                    lastEmitTime = now
                                    lastEmitBytes = downloaded
                                }
                            }
                            output.flush()
                            runCatching { output.fd.sync() }
                        }
                    }
                    if (downloaded <= 1024L || (total > 0L && downloaded != total)) {
                        error("Incomplete APK download ($downloaded of $total bytes)")
                    }
                }
            }

            executeDownloadRequest(resumeFromByte = existingOffset)
            activeDownloadCall = null

            // Atomic rename from .apk.part to final APK
            runCatching { metaFile.delete() }
            if (apkFile.exists()) apkFile.delete()
            if (!tmpFile.renameTo(apkFile)) {
                tmpFile.copyTo(apkFile, overwrite = true)
                tmpFile.delete()
            }
            if (!apkFile.isFile || !apkFile.canRead() || apkFile.length() <= 1024L) {
                error("Saved APK file could not be read back from cache")
            }
        }

        activeDownloadCall = null

        if (downloadResult.isFailure) {
            val err = downloadResult.exceptionOrNull()
            if (err is CancellationException || !coroutineContext.isActive) {
                return@withContext null
            }
            val msg = "Download paused/failed: ${err?.message ?: "Connection error"}. Tap Retry to resume."
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = candidate.versionName,
                    versionCode = candidate.versionCode,
                    status = "DOWNLOAD_FAILED",
                    failureType = SelfUpdateFailureType.NETWORK_OR_RATE_LIMIT,
                    detail = msg
                )
            )
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.FAILED,
                    downloadSpeedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    failureType = SelfUpdateFailureType.NETWORK_OR_RATE_LIMIT,
                    statusMessage = msg
                )
            }
            return@withContext null
        }

        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.VERIFYING,
                downloadProgress = 1f,
                downloadSpeedBytesPerSec = 0L,
                etaSeconds = 0L,
                cachedApkPath = apkFile.absolutePath,
                statusMessage = "Verifying APK size, archive package ID, SHA-256 & signature..."
            )
        }

        val report = SelfUpdateVerifier.inspectAndVerifyApk(
            context = context,
            apkFile = apkFile,
            expectedSha256 = expectedSha,
            allowSameVersion = allowSameVersion,
            expectedSizeBytes = candidate.assetSizeBytes
        )

        if (!report.allPassed) {
            runCatching { apkFile.delete() }
            runCatching { tmpFile.delete() }
            runCatching { metaFile.delete() }
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = candidate.versionName,
                    versionCode = candidate.versionCode,
                    status = "VERIFICATION_FAILED",
                    failureType = report.failureType,
                    detail = report.errorReason ?: report.failureType.title
                )
            )
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.FAILED,
                    verification = report,
                    failureType = report.failureType,
                    statusMessage = report.errorReason ?: report.failureType.title,
                    showMigrationAssistant = report.failureType == SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
                )
            }
            return@withContext apkFile to report
        }

        apkFile to report
    }

    fun launchStandardInstall(fromUserScreen: Boolean = true) {
        val candidate = _uiState.value.candidate ?: return
        val apkPath = _uiState.value.cachedApkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.FAILED,
                    failureType = SelfUpdateFailureType.CORRUPTED_FILE,
                    statusMessage = "Downloaded APK file is no longer cached. Tap Retry to download again."
                )
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    showUnknownSourcesDialog = true,
                    statusMessage = "Allow 'Install unknown apps' for A2Z DroidHub, then tap Install Now."
                )
            }
            return
        }

        scope.launch {
            val preCheck = SelfUpdateVerifier.inspectAndVerifyApk(
                context = context,
                apkFile = apkFile,
                expectedSha256 = null,
                allowSameVersion = _uiState.value.isSwitchingToLite
            )
            if (!preCheck.sameSigningKey) {
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.FAILED,
                        verification = preCheck,
                        failureType = SelfUpdateFailureType.DIFFERENT_SIGNING_KEY,
                        statusMessage = "Signing key changed — uninstall current version once, then install the new APK from Downloads.",
                        showMigrationAssistant = true
                    )
                }
                return@launch
            }
            archiveCurrentApkForRollback(context)
            val committed = commitPackageInstallerSession(candidate, apkFile, fromUserScreen)
            if (!committed) {
                launchFileProviderInstallFallback(candidate, apkFile)
            }
        }
    }

    fun openUnknownSourcesSettings() {
        _uiState.update { it.copy(showUnknownSourcesDialog = false) }
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun dismissUnknownSourcesDialog() {
        _uiState.update { it.copy(showUnknownSourcesDialog = false) }
    }

    fun setForegroundActivityResumed(resumed: Boolean) {
        isForegroundActivityResumed = resumed
    }

    fun launchPendingConfirmIntentFromActivity(activity: Activity, intent: Intent): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val launchIntent = Intent(intent).apply {
            flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
        }
        confirmIntentLaunchedOnce = true
        pendingConfirmIntent = null
        startInstallWatchdog(_uiState.value.candidate)
        return runCatching {
            activity.startActivity(launchIntent)
        }.onFailure {
            pendingConfirmIntent = intent
            confirmIntentLaunchedOnce = false
            cancelInstallWatchdog()
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    hasPendingUserAction = true,
                    statusMessage = "Tap Continue to confirm updating A2Z DroidHub in place."
                )
            }
        }.isSuccess
    }

    fun consumePendingConfirmForResumedActivity(activity: Activity) {
        if (!isForegroundActivityResumed) return
        if (!_uiState.value.showUpdateDialog) return
        if (confirmIntentLaunchedOnce) return
        val intent = pendingConfirmIntent ?: return
        launchPendingConfirmIntentFromActivity(activity, intent)
    }

    suspend fun reconcileStateOnResume() {
        val state = _uiState.value
        val candidate = state.candidate
        val (_, installedNow) = getInstalledVersionInfo()
        if (candidate != null && !candidate.isPreview && installedNow >= candidate.versionCode) {
            cancelInstallWatchdog()
            pendingConfirmIntent = null
            confirmIntentLaunchedOnce = false
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.SUCCEEDED,
                    hasPendingUserAction = false,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = "Updated to v${candidate.versionName} successfully."
                )
            }
            return
        }

        if (state.stage == SelfUpdateStage.INSTALLING && activeProInstallJob?.isActive != true) {
            // Brief grace window so genuine PackageInstaller callbacks arriving right after user action settle first.
            delay(1_200L)
            val latest = _uiState.value
            val (_, installedAfterGrace) = getInstalledVersionInfo()
            if (latest.candidate != null && !latest.candidate.isPreview && installedAfterGrace >= latest.candidate.versionCode) {
                cancelInstallWatchdog()
                pendingConfirmIntent = null
                confirmIntentLaunchedOnce = false
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.SUCCEEDED,
                        hasPendingUserAction = false,
                        failureType = SelfUpdateFailureType.NONE,
                        statusMessage = "Updated to v${latest.candidate.versionName} successfully."
                    )
                }
                return
            }
            if (latest.stage == SelfUpdateStage.INSTALLING &&
                activeProInstallJob?.isActive != true &&
                pendingConfirmIntent == null
            ) {
                cancelInstallWatchdog()
                confirmIntentLaunchedOnce = false
                val apkExists = latest.cachedApkPath?.let { File(it).exists() } == true
                _uiState.update {
                    it.copy(
                        stage = if (apkExists) SelfUpdateStage.READY_TO_INSTALL else SelfUpdateStage.FAILED,
                        hasPendingUserAction = false,
                        failureType = if (apkExists) SelfUpdateFailureType.NONE else SelfUpdateFailureType.CORRUPTED_FILE,
                        statusMessage = if (apkExists) {
                            "Installation did not complete. Tap Install now to try again."
                        } else {
                            "Downloaded APK file is no longer cached. Tap Try again to download."
                        }
                    )
                }
            }
        } else if (state.stage == SelfUpdateStage.DOWNLOADING && activeDownloadJob?.isActive != true && candidate?.isPreview != true) {
            val apkExists = state.cachedApkPath?.let { File(it).exists() } == true
            _uiState.update {
                it.copy(
                    stage = if (apkExists) SelfUpdateStage.READY_TO_INSTALL else SelfUpdateStage.UPDATE_AVAILABLE,
                    downloadSpeedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    statusMessage = "Download paused. Tap Update now to resume."
                )
            }
        }
    }

    fun cancelOngoingInstall() {
        cancelInstallWatchdog()
        activeProInstallJob?.cancel()
        activeProInstallJob = null
        pendingConfirmIntent = null
        confirmIntentLaunchedOnce = false
        val current = _uiState.value
        val apkExists = current.cachedApkPath?.let { File(it).exists() } == true
        _uiState.update {
            it.copy(
                stage = if (apkExists) SelfUpdateStage.READY_TO_INSTALL else SelfUpdateStage.UPDATE_AVAILABLE,
                hasPendingUserAction = false,
                failureType = SelfUpdateFailureType.NONE,
                statusMessage = "Installation paused. Tap Install now whenever you're ready."
            )
        }
    }

    private fun startInstallWatchdog(
        expectedCandidate: SelfUpdateCandidate?,
        timeoutMs: Long = INSTALL_WATCHDOG_TIMEOUT_MS
    ) {
        installStartedElapsedMs = SystemClock.elapsedRealtime()
        installWatchdogJob?.cancel()
        installWatchdogJob = scope.launch {
            delay(timeoutMs)
            val current = _uiState.value
            if (current.stage != SelfUpdateStage.INSTALLING) return@launch

            val targetCode = expectedCandidate?.versionCode ?: current.candidate?.versionCode ?: Int.MAX_VALUE
            val (_, installedCode) = getInstalledVersionInfo()
            if (targetCode in 1..installedCode) {
                pendingConfirmIntent = null
                confirmIntentLaunchedOnce = false
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.SUCCEEDED,
                        hasPendingUserAction = false,
                        failureType = SelfUpdateFailureType.NONE,
                        statusMessage = "Updated to v${expectedCandidate?.versionName ?: current.installedVersionName} successfully."
                    )
                }
                return@launch
            }

            if (activeProInstallJob?.isActive == true) {
                activeProInstallJob?.cancel()
                activeProInstallJob = null
            }

            val apkExists = current.cachedApkPath?.let { File(it).exists() } == true
            val hasPending = pendingConfirmIntent != null
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = expectedCandidate?.versionName ?: current.candidate?.versionName ?: "update",
                    versionCode = expectedCandidate?.versionCode ?: current.candidate?.versionCode ?: 0,
                    status = "INSTALL_WATCHDOG_RECOVERY",
                    failureType = SelfUpdateFailureType.NONE,
                    detail = "Install step timed out without a final system callback; recovered to ready state."
                )
            )
            _uiState.update {
                it.copy(
                    stage = if (apkExists) SelfUpdateStage.READY_TO_INSTALL else SelfUpdateStage.FAILED,
                    hasPendingUserAction = hasPending && apkExists,
                    failureType = if (apkExists) SelfUpdateFailureType.NONE else SelfUpdateFailureType.CORRUPTED_FILE,
                    statusMessage = when {
                        !apkExists -> "Downloaded APK file is no longer cached. Tap Try again to download."
                        hasPending -> "Tap Continue to confirm updating A2Z DroidHub in place."
                        else -> "Installer timed out waiting for confirmation. Tap Install now to try again."
                    }
                )
            }
        }
    }

    private fun cancelInstallWatchdog() {
        installWatchdogJob?.cancel()
        installWatchdogJob = null
    }

    private suspend fun launchFileProviderInstallFallback(
        candidate: SelfUpdateCandidate,
        apkFile: File
    ) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = candidate.versionName,
                    versionCode = candidate.versionCode,
                    status = "FILEPROVIDER_FALLBACK",
                    failureType = SelfUpdateFailureType.NONE,
                    detail = "Opened Android Package Installer via FileProvider."
                )
            )
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.INSTALLING,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = "Opened Android Package Installer..."
                )
            }
            startInstallWatchdog(candidate)
        }.onFailure { err ->
            cancelInstallWatchdog()
            val msg = "Could not launch Package Installer: ${err.message ?: "Unknown error"}"
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.FAILED,
                    failureType = SelfUpdateFailureType.UNKNOWN,
                    statusMessage = msg
                )
            }
        }
    }

    private suspend fun commitPackageInstallerSession(
        candidate: SelfUpdateCandidate,
        apkFile: File,
        fromUserScreen: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        selfUpdatePreferences.markPendingInstallMetadata(
            wasInUpdateScreen = fromUserScreen,
            versionName = candidate.versionName,
            releaseNotes = candidate.releaseNotes
        )

        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.INSTALLING,
                failureType = SelfUpdateFailureType.NONE,
                hasPendingUserAction = false,
                statusMessage = "Installing update in place..."
            )
        }

        val commitResult = runCatching {
            val installer = context.packageManager.packageInstaller
            runCatching {
                installer.mySessions
                    .filter { it.appPackageName == context.packageName }
                    .forEach { stale -> runCatching { installer.abandonSession(stale.sessionId) } }
            }
            val allowUnattended = !fromUserScreen && SelfUpdateVerifier.canAttemptUnattendedSelfUpdate(context)
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(
                        if (allowUnattended) PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                        else PackageInstaller.SessionParams.USER_ACTION_REQUIRED
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    runCatching { setRequestUpdateOwnership(true) }
                }
            }
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                session.openWrite("base.apk", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }
                val callbackIntent = Intent(context, SelfUpdateInstallReceiver::class.java).apply {
                    action = ACTION_SELF_UPDATE_INSTALL_STATUS
                    setPackage(context.packageName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pending = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pending.intentSender)
            } catch (t: Throwable) {
                runCatching { session.abandon() }
                throw t
            } finally {
                session.close()
            }
        }

        if (commitResult.isFailure) {
            cancelInstallWatchdog()
            val msg = commitResult.exceptionOrNull()?.message ?: "Unable to start PackageInstaller session"
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = candidate.versionName,
                    versionCode = candidate.versionCode,
                    status = "SESSION_FALLBACK",
                    failureType = SelfUpdateFailureType.NONE,
                    detail = msg
                )
            )
            return@withContext false
        }

        startInstallWatchdog(candidate)
        true
    }

    suspend fun handlePendingUserAction(confirmIntent: Intent?) {
        if (confirmIntent == null) return
        pendingConfirmIntent = confirmIntent
        confirmIntentLaunchedOnce = false
        cancelInstallWatchdog()
        val candidate = _uiState.value.candidate
        selfUpdatePreferences.appendLog(
            SelfUpdateInstallLogEntry(
                timestampMs = System.currentTimeMillis(),
                versionName = candidate?.versionName ?: "update",
                versionCode = candidate?.versionCode ?: 0,
                status = "PENDING_USER_ACTION",
                failureType = SelfUpdateFailureType.NONE,
                detail = "Android requested 1-tap confirmation to finish updating in place."
            )
        )
        // Android 14-17 BAL silently blocks applicationContext.startActivity(...) from a BroadcastReceiver.
        // Only emit directly when MainActivity is resumed & collecting with the update dialog open.
        val canLaunchInForeground = _uiState.value.showUpdateDialog &&
            isForegroundActivityResumed &&
            _pendingConfirmEvents.subscriptionCount.value > 0

        if (canLaunchInForeground) {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.INSTALLING,
                    hasPendingUserAction = false,
                    statusMessage = "Waiting for Android installer confirmation..."
                )
            }
            startInstallWatchdog(candidate)
            _pendingConfirmEvents.tryEmit(confirmIntent)
        } else {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    hasPendingUserAction = true,
                    statusMessage = "Tap Continue to confirm updating A2Z DroidHub in place."
                )
            }
            if (candidate != null) {
                val appPrefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
                if (appPrefs?.updateNotificationsEnabled != false) {
                    SelfUpdateWorker.postUpdateReadyNotification(context, candidate)
                }
            }
        }
    }

    fun proceedWithPendingUserAction(activity: Activity? = null) {
        val intent = pendingConfirmIntent
        if (intent == null) {
            retryInstall()
            return
        }
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            _uiState.update {
                it.copy(
                    hasPendingUserAction = false,
                    stage = SelfUpdateStage.INSTALLING,
                    statusMessage = "Waiting for Android installer confirmation..."
                )
            }
            if (!launchPendingConfirmIntentFromActivity(activity, intent)) {
                val apkPath = _uiState.value.cachedApkPath
                val candidate = _uiState.value.candidate
                if (apkPath != null && candidate != null && File(apkPath).exists()) {
                    scope.launch { launchFileProviderInstallFallback(candidate, File(apkPath)) }
                }
            }
            return
        }

        if (isForegroundActivityResumed && _pendingConfirmEvents.subscriptionCount.value > 0) {
            _uiState.update {
                it.copy(
                    hasPendingUserAction = false,
                    stage = SelfUpdateStage.INSTALLING,
                    statusMessage = "Waiting for Android installer confirmation..."
                )
            }
            startInstallWatchdog(_uiState.value.candidate)
            _pendingConfirmEvents.tryEmit(intent)
            return
        }

        pendingConfirmIntent = null
        confirmIntentLaunchedOnce = true
        _uiState.update {
            it.copy(
                hasPendingUserAction = false,
                stage = SelfUpdateStage.INSTALLING,
                statusMessage = "Waiting for Android installer confirmation..."
            )
        }
        startInstallWatchdog(_uiState.value.candidate)
        val launchIntent = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launchIntent) }.onFailure { err ->
            cancelInstallWatchdog()
            val apkPath = _uiState.value.cachedApkPath
            val candidate = _uiState.value.candidate
            if (apkPath != null && candidate != null && File(apkPath).exists()) {
                scope.launch { launchFileProviderInstallFallback(candidate, File(apkPath)) }
            } else {
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.FAILED,
                        failureType = SelfUpdateFailureType.UNKNOWN,
                        statusMessage = "Could not open Android confirmation dialog: ${err.message}"
                    )
                }
            }
        }
    }

    fun dismissPendingUserAction() {
        cancelInstallWatchdog()
        pendingConfirmIntent = null
        confirmIntentLaunchedOnce = false
        val apkExists = _uiState.value.cachedApkPath?.let { File(it).exists() } == true
        _uiState.update {
            it.copy(
                hasPendingUserAction = false,
                stage = if (apkExists) SelfUpdateStage.READY_TO_INSTALL else SelfUpdateStage.UPDATE_AVAILABLE,
                statusMessage = "Update is verified and ready whenever you want to install."
            )
        }
    }

    fun launchProInstall(fallbackToStandardOnTransportFailure: Boolean = false) {
        val candidate = _uiState.value.candidate ?: return
        val apkPath = _uiState.value.cachedApkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) return
        activeProInstallJob?.cancel()
        activeProInstallJob = scope.launch {
            val preCheck = SelfUpdateVerifier.inspectAndVerifyApk(
                context = context,
                apkFile = apkFile,
                expectedSha256 = null,
                allowSameVersion = _uiState.value.isSwitchingToLite
            )
            if (!preCheck.sameSigningKey) {
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.FAILED,
                        verification = preCheck,
                        failureType = SelfUpdateFailureType.DIFFERENT_SIGNING_KEY,
                        statusMessage = "Signing key changed — uninstall current version once, then install the new APK from Downloads.",
                        showMigrationAssistant = true
                    )
                }
                return@launch
            }
            archiveCurrentApkForRollback(context)
            val ok = installViaProSync(candidate, apkFile, fromUserScreen = true)
            if (!ok && fallbackToStandardOnTransportFailure && isActive) {
                val failure = _uiState.value.failureType
                val nonRecoverable = failure == SelfUpdateFailureType.DIFFERENT_SIGNING_KEY ||
                    failure == SelfUpdateFailureType.VERSION_NOT_NEWER ||
                    failure == SelfUpdateFailureType.ABI_INCOMPATIBLE ||
                    failure == SelfUpdateFailureType.MIN_SDK_TOO_HIGH ||
                    failure == SelfUpdateFailureType.PLAY_PROTECT_BLOCKED
                if (!nonRecoverable) {
                    launchStandardInstall(fromUserScreen = true)
                }
            }
        }
    }

    private suspend fun installViaProSync(
        candidate: SelfUpdateCandidate,
        apkFile: File,
        fromUserScreen: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        selfUpdatePreferences.markPendingInstallMetadata(
            wasInUpdateScreen = fromUserScreen,
            versionName = candidate.versionName,
            releaseNotes = candidate.releaseNotes
        )
        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.INSTALLING,
                failureType = SelfUpdateFailureType.NONE,
                hasPendingUserAction = false,
                statusMessage = "Installing automatically via Shizuku..."
            )
        }
        startInstallWatchdog(candidate, timeoutMs = 100_000L)
        try {
            val result = withTimeoutOrNull(95_000L) {
                ShizukuInstallerHelper.installWithShizuku(
                    context = context,
                    apkFiles = listOf(apkFile),
                    skipInstallScanPro = false
                )
            }
            val (_, installedAfter) = getInstalledVersionInfo()
            if (result?.success == true || installedAfter >= candidate.versionCode) {
                val okMsg = result?.message ?: "Updated to v${candidate.versionName} via Shizuku."
                selfUpdatePreferences.appendLog(
                    SelfUpdateInstallLogEntry(
                        timestampMs = System.currentTimeMillis(),
                        versionName = candidate.versionName,
                        versionCode = candidate.versionCode,
                        status = "SHIZUKU_INSTALL_SUCCESS",
                        failureType = SelfUpdateFailureType.NONE,
                        detail = okMsg
                    )
                )
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.SUCCEEDED,
                        failureType = SelfUpdateFailureType.NONE,
                        statusMessage = okMsg
                    )
                }
                true
            } else {
                val errMsg = result?.message
                    ?: "Shizuku install timed out on Android ${Build.VERSION.RELEASE}. Trying standard installer..."
                val failure = SelfUpdateVerifier.classifyInstallResult(
                    PackageInstaller.STATUS_FAILURE,
                    errMsg
                )
                selfUpdatePreferences.appendLog(
                    SelfUpdateInstallLogEntry(
                        timestampMs = System.currentTimeMillis(),
                        versionName = candidate.versionName,
                        versionCode = candidate.versionCode,
                        status = "SHIZUKU_INSTALL_FAILED",
                        failureType = failure,
                        detail = errMsg
                    )
                )
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.FAILED,
                        failureType = failure,
                        statusMessage = errMsg,
                        showPlayProtectSheet = false
                    )
                }
                false
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            cancelInstallWatchdog()
        }
    }

    suspend fun handleInstallCallback(status: Int, statusMessage: String?) {
        cancelInstallWatchdog()
        pendingConfirmIntent = null
        confirmIntentLaunchedOnce = false
        val candidate = _uiState.value.candidate
        val versionName = candidate?.versionName ?: "update"
        val versionCode = candidate?.versionCode ?: 0
        if (status == PackageInstaller.STATUS_SUCCESS) {
            cleanUpdatesCache(keepLatestApk = false)
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = versionName,
                    versionCode = versionCode,
                    status = "SUCCESS",
                    failureType = SelfUpdateFailureType.NONE,
                    detail = "Update installed cleanly over previous version."
                )
            )
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.SUCCEEDED,
                    hasPendingUserAction = false,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = "Updated to v$versionName successfully."
                )
            }
            return
        }

        val failureType = SelfUpdateVerifier.classifyInstallResult(status, statusMessage)
        val detail = statusMessage?.takeIf { it.isNotBlank() } ?: failureType.title
        selfUpdatePreferences.appendLog(
            SelfUpdateInstallLogEntry(
                timestampMs = System.currentTimeMillis(),
                versionName = versionName,
                versionCode = versionCode,
                status = "FAILED_$status",
                failureType = failureType,
                detail = detail
            )
        )
        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.FAILED,
                hasPendingUserAction = false,
                failureType = failureType,
                statusMessage = detail,
                showPlayProtectSheet = failureType == SelfUpdateFailureType.PLAY_PROTECT_BLOCKED,
                showMigrationAssistant = failureType == SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
            )
        }
    }

    suspend fun buildSelfTestSnapshot(refreshRemote: Boolean = true): UpdateSelfTestSnapshot =
        withContext(Dispatchers.IO) {
            val (installedName, installedCode) = getInstalledVersionInfo()
            val certSha = SelfUpdateVerifier.getInstalledCertSha256(context)
            val (installerPkg, installerDisplay) = SelfUpdateVerifier.getInstallerInfo(context)
            val lastUpdateMs = SelfUpdateVerifier.getLastUpdateTimeMs(context)
            val canInstall = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            } else true
            val hasNoActionPerm = SelfUpdateVerifier.hasUpdateWithoutUserActionPermission(context)
            val shizukuReady = isShizukuReady()
            val (silentAllowed, silentReason) = SelfUpdateVerifier.evaluateSilentUpdateSupport(context, shizukuReady)

            val snap = selfUpdatePreferences.getSnapshot()
            var remoteNote = "Using cached update manifest"
            val latestAny: SelfUpdateCandidate? = if (refreshRemote) {
                val (fetched, source, err) = fetchLatestCandidateRateLimitFree(
                    includeBeta = snap.includeBeta,
                    targetFullFlavor = FlavorFeatures.isFullVersion
                )
                if (err != null || fetched == null) {
                    remoteNote = err ?: "Could not reach GitHub Releases"
                    SelfUpdateVerifier.parseUpdateManifestJson(snap.cachedReleasesJson)
                } else {
                    remoteNote = "Fetched ${fetched.tagName} via $source"
                    fetched
                }
            } else {
                SelfUpdateVerifier.parseUpdateManifestJson(snap.cachedReleasesJson)
            }

            val report = _uiState.value.verification
            val sigMatchStatus = when {
                report != null && report.sameSigningKey ->
                    "MATCH (${report.installedKeyShort} == ${report.apkKeyShort})"
                report != null && !report.sameSigningKey ->
                    "MISMATCH (installed ${report.installedKeyShort} vs APK ${report.apkKeyShort})"
                else -> "Ready to verify on APK download (installed key ${certSha.replace(":", "").take(8)})"
            }

            val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            val last10Logs = snap.installLog.take(10).map { e ->
                val ts = if (e.timestampMs > 0L) fmt.format(Date(e.timestampMs)) else "-"
                "[$ts] ${e.versionName} (${e.versionCode}) · ${e.status} · ${e.detail}"
            }

            UpdateSelfTestSnapshot(
                installedVersionName = installedName,
                installedVersionCode = installedCode,
                installedFlavor = "Release",
                installedCertSha256 = certSha,
                installerPackage = installerPkg,
                installerDisplayName = installerDisplay,
                lastUpdateTimeMs = lastUpdateMs,
                canRequestPackageInstalls = canInstall,
                updateWithoutUserActionPermission = hasNoActionPerm,
                shizukuReady = shizukuReady,
                silentUpdateAllowed = silentAllowed,
                silentUpdateReason = silentReason,
                latestTagFound = latestAny?.tagName,
                latestVersionName = latestAny?.versionName,
                latestVersionCode = latestAny?.versionCode,
                assetChosen = latestAny?.assetName,
                signatureMatchStatus = sigMatchStatus,
                installLogLines = last10Logs,
                checkedAtMs = System.currentTimeMillis(),
                remoteCheckNote = remoteNote
            )
        }

    fun formatSelfTestReport(s: UpdateSelfTestSnapshot): String = buildString {
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        appendLine("A2Z DroidHub — Update Diagnostics")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
        appendLine("Installed: v${s.installedVersionName} (versionCode ${s.installedVersionCode})")
        appendLine("Signing cert SHA-256: ${s.installedCertSha256}")
        appendLine("Installer of record: ${s.installerDisplayName} [${s.installerPackage ?: "none"}]")
        appendLine("Last updated: ${if (s.lastUpdateTimeMs > 0L) fmt.format(Date(s.lastUpdateTimeMs)) else "Unknown"}")
        appendLine("Install unknown apps permission: ${if (s.canRequestPackageInstalls) "Granted" else "Not granted"}")
        appendLine("Pro mode (Shizuku): ${if (s.shizukuReady) "Ready" else "Not active"}")
        appendLine("Latest GitHub release: ${s.latestTagFound ?: "None found"}")
        appendLine("Asset chosen: ${s.assetChosen ?: "None"}")
        appendLine("Signature match: ${s.signatureMatchStatus}")
        appendLine("Remote check: ${s.remoteCheckNote}")
        appendLine()
        appendLine("Last ${s.installLogLines.size} install log lines:")
        if (s.installLogLines.isEmpty()) {
            appendLine("(none recorded yet)")
        } else {
            s.installLogLines.forEach { appendLine(it) }
        }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val net = cm?.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun meetsNetworkAndPowerConstraints(wifiOnly: Boolean, chargingOnly: Boolean): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val net = cm?.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (wifiOnly && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        ) {
            return false
        }
        if (chargingOnly) {
            val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (!charging) return false
        }
        return true
    }

    fun isShizukuReady(): Boolean = ShizukuManager.refreshStatus(context) == ShizukuStatus.READY

    fun retryInstall() {
        val path = _uiState.value.cachedApkPath
        if (path != null && File(path).exists() && _uiState.value.verification?.allPassed == true) {
            triggerPreferredInstall(fromUserScreen = true)
        } else {
            downloadAndVerifySelected()
        }
    }

    fun setMode(mode: SelfUpdateMode) {
        scope.launch {
            selfUpdatePreferences.setMode(mode)
            resyncWorkerSchedule()
        }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        scope.launch {
            selfUpdatePreferences.setAutoCheckEnabled(enabled)
            resyncWorkerSchedule()
        }
    }

    fun setCheckIntervalHours(hours: Int) {
        scope.launch {
            selfUpdatePreferences.setCheckIntervalHours(hours)
            resyncWorkerSchedule()
        }
    }

    fun setWifiOnly(enabled: Boolean) {
        scope.launch {
            selfUpdatePreferences.setWifiOnly(enabled)
            resyncWorkerSchedule()
        }
    }

    fun setChargingOnly(enabled: Boolean) {
        scope.launch {
            selfUpdatePreferences.setChargingOnly(enabled)
            resyncWorkerSchedule()
        }
    }

    fun setIncludeBeta(enabled: Boolean) {
        scope.launch {
            selfUpdatePreferences.setIncludeBeta(enabled)
        }
    }

    fun setAutoInstallViaShizuku(enabled: Boolean) {
        scope.launch {
            selfUpdatePreferences.setAutoInstallViaShizuku(enabled)
        }
    }

    private suspend fun resyncWorkerSchedule() {
        val snap = selfUpdatePreferences.getSnapshot()
        runCatching {
            SelfUpdateWorker.syncSchedule(WorkManager.getInstance(context), snap)
        }
    }

    fun openDialog() {
        val currentCandidate = _uiState.value.candidate
        val (installedName, installedCode) = getInstalledVersionInfo()
        if (currentCandidate != null &&
            (currentCandidate.isPreview || SelfUpdateVerifier.isCandidateNewer(currentCandidate, installedCode, installedName))
        ) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        } else {
            scope.launch { checkNow(manual = true) }
        }
    }

    fun previewUpdateMessage() {
        val (installedName, installedCode) = getInstalledVersionInfo()
        val parsed = ReleaseVersioning.parseInstalledVersionName(installedName)
        val nextVer = "${parsed.major}.${parsed.minor}.${parsed.patch}-build.${parsed.buildNumber + 1}"
        val previewCandidate = SelfUpdateCandidate(
            tagName = "v$nextVer",
            releaseName = "A2Z DroidHub v$nextVer",
            versionName = nextVer,
            versionCode = installedCode + 1,
            isPrerelease = false,
            releaseNotes = """
                ### New
                - Animated Material 3 update bottom sheet with staggered release notes
                - One-time "What's new" highlight sheet shown automatically after updating
                - 3/6/12 hour background update schedule toggle in Settings
                ### Improved
                - Unified LAN IP discovery with Connection Doctor and QR code chooser
                - Keyless Wallpaper Studio with instant local scoring and clean layout
                - Resumable APK download via HTTP Range with speed and ETA indicator
                ### Fixed
                - Eliminated duplicate update prompts during phone calls or active transfers
                - Preserved release signing across push builds for seamless updates
            """.trimIndent(),
            whatsNew = listOf(
                "Animated Material 3 update bottom sheet with staggered release notes",
                "One-time \"What's new\" highlight sheet shown automatically after updating",
                "3/6/12 hour background update schedule toggle in Settings"
            ),
            whatsImproved = listOf(
                "Unified LAN IP discovery with Connection Doctor and QR code chooser",
                "Keyless Wallpaper Studio with instant local scoring and clean layout",
                "Resumable APK download via HTTP Range with speed and ETA indicator"
            ),
            whatsFixed = listOf(
                "Eliminated duplicate update prompts during phone calls or active transfers",
                "Preserved release signing across push builds for seamless updates"
            ),
            releaseUrl = SelfUpdateVerifier.RELEASES_WEB_URL,
            publishedAt = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()),
            assetName = "A2Z-DroidHub-v$nextVer.apk",
            assetDownloadUrl = SelfUpdateVerifier.LATEST_APK_DIRECT_URL,
            assetSizeBytes = 24_800_000L,
            flavorLabel = "Preview",
            isPreview = true
        )
        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.UPDATE_AVAILABLE,
                candidate = previewCandidate,
                isSnoozed = false,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = previewCandidate.assetSizeBytes,
                downloadSpeedBytesPerSec = 0L,
                etaSeconds = -1L,
                failureType = SelfUpdateFailureType.NONE,
                showUpdateDialog = true
            )
        }
    }

    fun dismissDialog() {
        val current = _uiState.value.candidate
        if (current?.isPreview == true) {
            _uiState.update {
                it.copy(
                    showUpdateDialog = false,
                    candidate = null,
                    stage = SelfUpdateStage.IDLE,
                    downloadProgress = 0f,
                    etaSeconds = -1L
                )
            }
            return
        }
        current?.versionCode?.let { vc ->
            if (vc > 0) dismissedSessionVersionCode = vc
        }
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun remindLater() {
        val current = _uiState.value.candidate
        if (current?.isPreview == true) {
            dismissDialog()
            return
        }
        val vc = current?.versionCode ?: 0
        if (vc > 0) {
            dismissedSessionVersionCode = vc
            val untilMs = System.currentTimeMillis() + SNOOZE_24_HOURS_MS
            scope.launch {
                selfUpdatePreferences.setSnooze(vc, untilMs)
            }
        }
        _uiState.update {
            it.copy(
                showUpdateDialog = false,
                isSnoozed = vc > 0
            )
        }
    }

    fun skipCurrentVersion() {
        val current = _uiState.value.candidate
        if (current?.isPreview == true) {
            dismissDialog()
            return
        }
        val vc = current?.versionCode ?: return
        dismissedSessionVersionCode = vc
        scope.launch {
            selfUpdatePreferences.setSkippedVersionCode(vc)
            selfUpdatePreferences.clearSnooze()
            _uiState.update {
                it.copy(
                    showUpdateDialog = false,
                    candidate = null,
                    isSnoozed = false,
                    stage = SelfUpdateStage.IDLE
                )
            }
        }
    }

    fun dismissWhatsNewSheet() {
        val (_, installedCode) = getInstalledVersionInfo()
        _uiState.update { it.copy(showWhatsNewSheet = false) }
        scope.launch {
            selfUpdatePreferences.markWhatsNewSeen(installedCode)
        }
    }

    fun openReleaseOnGitHub() {
        val url = _uiState.value.candidate?.releaseUrl ?: SelfUpdateVerifier.RELEASES_WEB_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openPlayProtectSheet() {
        // Play Protect-compatible flow: never prompt to disable Play Protect
        openReleaseOnGitHub()
    }

    fun dismissPlayProtectSheet() {
        _uiState.update { it.copy(showPlayProtectSheet = false) }
    }

    fun openMigrationAssistant() {
        _uiState.update { it.copy(showMigrationAssistant = true) }
    }

    fun dismissMigrationAssistant() {
        _uiState.update { it.copy(showMigrationAssistant = false) }
    }

    fun clearInstallLog() {
        scope.launch { selfUpdatePreferences.clearLog() }
    }

    fun suggestedMigrationFileName(): String {
        val (name, _) = getInstalledVersionInfo()
        return "a2z-droidhub-backup-${ReleaseVersioning.parseInstalledVersionName(name).versionName}.json"
    }

    suspend fun exportMigrationBackup(uri: Uri): Result<String> = migrationBackupManager.exportToUri(uri)

    fun openSystemUninstall(): Boolean = migrationBackupManager.openSystemUninstallScreen()

    companion object {
        private const val APP_RESUME_DEBOUNCE_MS = 60L * 60L * 1000L
        private const val SNOOZE_24_HOURS_MS = 24L * 60L * 60L * 1000L
        private const val INSTALL_WATCHDOG_TIMEOUT_MS = 45_000L
        private const val LATEST_APK_FILE_NAME = "A2Z-DroidHub-latest.apk"
        const val ACTION_SELF_UPDATE_INSTALL_STATUS = "com.deviceinfo.aakif.SELF_UPDATE_INSTALL_STATUS"
        private const val ROLLBACK_DIR = "rollback"
        private const val ROLLBACK_APK_NAME = "previous-release.apk"
        private const val ROLLBACK_META_NAME = "previous-meta.json"

        fun archiveCurrentApkForRollback(context: Context): Boolean = runCatching {
            val sourcePath = context.applicationInfo.sourceDir ?: return false
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || sourceFile.length() < 1024L) return false
            val rollbackDir = File(context.filesDir, ROLLBACK_DIR).apply { mkdirs() }
            val destApk = File(rollbackDir, ROLLBACK_APK_NAME)
            val tmpApk = File(rollbackDir, "$ROLLBACK_APK_NAME.tmp")
            sourceFile.inputStream().use { input ->
                tmpApk.outputStream().use { output -> input.copyTo(output) }
            }
            if (destApk.exists()) destApk.delete()
            tmpApk.renameTo(destApk)
            val meta = org.json.JSONObject().apply {
                put("versionName", com.example.BuildConfig.VERSION_NAME)
                put("versionCode", com.example.BuildConfig.VERSION_CODE)
                put("archivedAtMs", System.currentTimeMillis())
            }
            File(rollbackDir, ROLLBACK_META_NAME).writeText(meta.toString(), Charsets.UTF_8)
            true
        }.getOrDefault(false)

        fun getRollbackApkFile(context: Context): File? {
            val f = File(File(context.filesDir, ROLLBACK_DIR), ROLLBACK_APK_NAME)
            return if (f.exists() && f.length() > 1024L) f else null
        }

        fun readRollbackVersionLabel(context: Context): String? = runCatching {
            val metaFile = File(File(context.filesDir, ROLLBACK_DIR), ROLLBACK_META_NAME)
            if (!metaFile.exists()) return null
            val obj = org.json.JSONObject(metaFile.readText(Charsets.UTF_8))
            val name = obj.optString("versionName").trim()
            if (name.isNotBlank()) "v${name.removePrefix("v")}" else null
        }.getOrNull()
    }
}
