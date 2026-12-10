package com.example.feature.selfupdate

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    @Volatile
    private var pendingConfirmIntent: Intent? = null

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
            selfUpdatePreferences.snapshotFlow.collectLatest { snap ->
                val history = buildReleaseHistory(snap.cachedReleasesJson, installedName, installedCode)
                _uiState.update { cur ->
                    cur.copy(
                        mode = snap.mode,
                        wifiOnly = snap.wifiOnly,
                        chargingOnly = snap.chargingOnly,
                        includeBeta = snap.includeBeta,
                        autoInstallViaShizuku = snap.autoInstallViaShizuku,
                        installedVersionName = installedName,
                        installedVersionCode = installedCode,
                        lastCheckedMs = snap.lastCheckMs,
                        skippedVersionCode = snap.skippedVersionCode,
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
        val cleanInstalled = SelfUpdateVerifier.normalizeVersionName(installedName).ifBlank { "1.0.12" }
        val (defaultNew, defaultFixed) = SelfUpdateVerifier.extractWhatsNewAndFixed(null)
        val currentEntry = ReleaseChangelogEntry(
            versionName = cleanInstalled,
            versionCode = installedCode,
            publishedAt = "Installed",
            whatsNew = defaultNew,
            whatsFixed = defaultFixed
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
            dir.listFiles()?.forEach { file ->
                if (file.isFile && (file.name.endsWith(".apk", ignoreCase = true) || file.name.endsWith(".part", ignoreCase = true))) {
                    val archiveCode = SelfUpdateVerifier.getApkArchiveVersionCode(context, file)
                    if (archiveCode <= 0 || archiveCode <= installedVersionCode) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    fun consumeManualFeedbackMessage() {
        _uiState.update { it.copy(manualFeedbackMessage = null) }
    }

    /**
     * Auto-checks for updates on every app open using rate-limit-free `update.json` (zero API limit),
     * and automatically displays the Changelog + Update dialog when a newer release is available.
     */
    suspend fun checkOnAppOpen(force: Boolean = false): SelfUpdateCandidate? = withContext(Dispatchers.IO) {
        val appPrefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        if (appPrefs?.offlineModeEnabled == true) return@withContext null
        if (!isOnline()) return@withContext null

        val snap = selfUpdatePreferences.getSnapshot()
        if (snap.mode == SelfUpdateMode.OFF) return@withContext null

        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force && lastAppOpenCheckElapsedMs > 0L && (nowElapsed - lastAppOpenCheckElapsedMs) < APP_OPEN_DEBOUNCE_MS) {
            return@withContext _uiState.value.candidate
        }
        lastAppOpenCheckElapsedMs = nowElapsed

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

        val shouldAutoShowDialog = candidate.versionCode != dismissedSessionVersionCode &&
            _uiState.value.stage != SelfUpdateStage.DOWNLOADING &&
            _uiState.value.stage != SelfUpdateStage.INSTALLING

        if (shouldAutoShowDialog) {
            _uiState.update { it.copy(showUpdateDialog = true) }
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
            val (whatsNew, whatsFixed) = SelfUpdateVerifier.extractWhatsNewAndFixed(snap.readyReleaseNotes)
            val candidate = SelfUpdateCandidate(
                tagName = "v$readyNormName",
                releaseName = "A2Z DroidHub v$readyNormName",
                versionName = readyNormName,
                versionCode = snap.readyVersionCode,
                isPrerelease = false,
                releaseNotes = SelfUpdateVerifier.formatCleanReleaseNotes(whatsNew, whatsFixed),
                whatsNew = whatsNew,
                whatsFixed = whatsFixed,
                releaseUrl = snap.readyReleaseUrl.ifBlank { SelfUpdateVerifier.RELEASES_WEB_URL },
                publishedAt = "",
                assetName = snap.readyAssetName.ifBlank { readyFile.name },
                assetDownloadUrl = "",
                assetSizeBytes = readyFile.length(),
                checksumsUrl = null,
                flavorLabel = "Release"
            )
            _uiState.update {
                if (it.candidate == null) {
                    it.copy(
                        stage = SelfUpdateStage.READY_TO_INSTALL,
                        candidate = candidate,
                        cachedApkPath = readyFile.absolutePath,
                        verification = report,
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

            val snap = selfUpdatePreferences.getSnapshot()
            if (snap.mode == SelfUpdateMode.OFF) return@withContext BackgroundUpdateOutcome.Skipped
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
                val (silentAllowed, _) = SelfUpdateVerifier.evaluateSilentUpdateSupport(context, shizukuReady)
                if (shizukuReady && snap.autoInstallViaShizuku) {
                    val ok = installViaProSync(candidate, apkFile, fromUserScreen = false)
                    if (ok) return@withContext BackgroundUpdateOutcome.AutoInstallStarted(candidate)
                } else if (silentAllowed) {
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
                val (whatsNew, whatsFixed) = SelfUpdateVerifier.extractWhatsNewAndFixed(snap.readyReleaseNotes)
                val readyCandidate = SelfUpdateCandidate(
                    tagName = "v${SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName)}",
                    releaseName = "A2Z DroidHub v${SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName)}",
                    versionName = SelfUpdateVerifier.normalizeVersionName(snap.readyVersionName),
                    versionCode = snap.readyVersionCode,
                    isPrerelease = false,
                    releaseNotes = SelfUpdateVerifier.formatCleanReleaseNotes(whatsNew, whatsFixed),
                    whatsNew = whatsNew,
                    whatsFixed = whatsFixed,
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
                return@withContext Triple(manifestResult, "update.json (rate-limit-free CDN)", null)
            }
        }

        // Tier 2: Unlimited GitHub web redirect `/releases/latest` -> `/releases/tag/vX.Y.Z` + HTML assets
        if (!includeBeta) {
            val webResult = fetchLatestFromWebRedirect()
            if (webResult != null) {
                return@withContext Triple(webResult, "GitHub Releases web (rate-limit-free)", null)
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

                val (whatsNew, whatsFixed) = SelfUpdateVerifier.extractWhatsNewAndFixed(changelog)
                val cleanChangelog = SelfUpdateVerifier.formatCleanReleaseNotes(whatsNew, whatsFixed)
                val ciCompatibleCode = SelfUpdateVerifier.inferCiCompatibleVersionCode(parsedVer.versionName)

                SelfUpdateCandidate(
                    tagName = tag,
                    releaseName = "A2Z DroidHub v${parsedVer.versionName}",
                    versionName = parsedVer.versionName,
                    versionCode = ciCompatibleCode,
                    isPrerelease = tag.contains("-", ignoreCase = true),
                    releaseNotes = cleanChangelog,
                    whatsNew = whatsNew,
                    whatsFixed = whatsFixed,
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

        val (remoteLatest, _, fetchError) = fetchLatestCandidateRateLimitFree(
            includeBeta = snap.includeBeta,
            targetFullFlavor = targetFullFlavor
        )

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
        cleanUpdatesCache(keepLatestApk = false)
        _uiState.update {
            it.copy(
                stage = if (it.candidate != null) SelfUpdateStage.UPDATE_AVAILABLE else SelfUpdateStage.IDLE,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                downloadSpeedBytesPerSec = 0L,
                statusMessage = "Download cancelled."
            )
        }
    }

    fun downloadAndVerifySelected(allowSameVersion: Boolean = _uiState.value.isSwitchingToLite) {
        val candidate = _uiState.value.candidate ?: return
        activeDownloadJob?.cancel()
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
                    statusMessage = "Verified and ready to install."
                )
            }
            triggerPreferredInstall(fromUserScreen = true)
        }
    }

    private fun triggerPreferredInstall(fromUserScreen: Boolean) {
        val state = _uiState.value
        if (state.autoInstallViaShizuku && isShizukuReady()) {
            launchProInstall()
        } else {
            launchStandardInstall(fromUserScreen = fromUserScreen)
        }
    }

    private fun getUpdatesCacheDir(): File {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun cleanUpdatesCache(keepLatestApk: Boolean) {
        runCatching {
            val cacheUpdates = getUpdatesCacheDir()
            cacheUpdates.listFiles()?.forEach { file ->
                if (!keepLatestApk || file.name != LATEST_APK_FILE_NAME) {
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
        cleanUpdatesCache(keepLatestApk = false)
        val updatesDir = getUpdatesCacheDir()
        val apkFile = File(updatesDir, LATEST_APK_FILE_NAME)
        val tmpFile = File(updatesDir, "$LATEST_APK_FILE_NAME.part")

        _uiState.update {
            it.copy(
                stage = SelfUpdateStage.DOWNLOADING,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = candidate.assetSizeBytes,
                downloadSpeedBytesPerSec = 0L,
                verification = null,
                failureType = SelfUpdateFailureType.NONE,
                statusMessage = "Downloading ${candidate.assetName}..."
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
            val req = Request.Builder()
                .url(candidate.assetDownloadUrl)
                .header("User-Agent", "A2Z-DroidHub/${com.example.BuildConfig.VERSION_NAME}")
                .build()
            val call = okHttpClient.newCall(req)
            activeDownloadCall = call
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code} downloading ${candidate.assetName}")
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html") || contentType.contains("application/json")) {
                    error("Unexpected response content type ($contentType) instead of APK binary")
                }
                val body = resp.body ?: error("Empty APK response body")
                val total = body.contentLength().takeIf { it > 0L } ?: candidate.assetSizeBytes
                var downloaded = 0L
                var lastEmitTime = SystemClock.elapsedRealtime()
                var lastEmitBytes = 0L
                var smoothSpeed = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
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
                            if (elapsedMs >= 120L || downloaded == total) {
                                val deltaBytes = (downloaded - lastEmitBytes).coerceAtLeast(0L)
                                val instSpeed = if (elapsedMs > 0L) (deltaBytes * 1000L) / elapsedMs else 0L
                                smoothSpeed = if (smoothSpeed == 0L) instSpeed else (smoothSpeed * 6 + instSpeed * 4) / 10
                                val pct = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                _uiState.update { st ->
                                    st.copy(
                                        downloadProgress = maxOf(st.downloadProgress, pct),
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        downloadSpeedBytesPerSec = smoothSpeed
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
            activeDownloadCall = null

            // Atomic rename from .part to final APK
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
            runCatching { tmpFile.delete() }
            val err = downloadResult.exceptionOrNull()
            if (err is CancellationException || !coroutineContext.isActive) {
                return@withContext null
            }
            val msg = "Download failed: ${err?.message ?: "Connection error"}"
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
        }.onFailure { err ->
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
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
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

        true
    }

    suspend fun handlePendingUserAction(confirmIntent: Intent?) {
        if (confirmIntent == null) return
        pendingConfirmIntent = confirmIntent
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
        if (_uiState.value.showUpdateDialog) {
            // Directly launch system confirmation dialog for smooth standard Android update UX
            pendingConfirmIntent = null
            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching { context.startActivity(confirmIntent) }.isSuccess
            if (!launched) {
                pendingConfirmIntent = confirmIntent
                _uiState.update {
                    it.copy(
                        stage = SelfUpdateStage.READY_TO_INSTALL,
                        hasPendingUserAction = true,
                        statusMessage = "Tap Continue to confirm updating A2Z DroidHub in place."
                    )
                }
            }
        } else if (candidate != null) {
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.READY_TO_INSTALL,
                    hasPendingUserAction = true
                )
            }
            val appPrefs = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
            if (appPrefs?.updateNotificationsEnabled != false) {
                SelfUpdateWorker.postUpdateReadyNotification(context, candidate)
            }
        }
    }

    fun proceedWithPendingUserAction() {
        val intent = pendingConfirmIntent ?: return
        pendingConfirmIntent = null
        _uiState.update {
            it.copy(
                hasPendingUserAction = false,
                stage = SelfUpdateStage.INSTALLING,
                statusMessage = "Waiting for Android installer confirmation..."
            )
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { err ->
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
        pendingConfirmIntent = null
        _uiState.update {
            it.copy(
                hasPendingUserAction = false,
                stage = SelfUpdateStage.READY_TO_INSTALL,
                statusMessage = "Update is verified and ready whenever you want to install."
            )
        }
    }

    fun launchProInstall() {
        val candidate = _uiState.value.candidate ?: return
        val apkPath = _uiState.value.cachedApkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) return
        scope.launch {
            installViaProSync(candidate, apkFile, fromUserScreen = true)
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
                statusMessage = "Installing automatically via Shizuku..."
            )
        }
        val result = ShizukuInstallerHelper.installWithShizuku(
            context = context,
            apkFiles = listOf(apkFile),
            skipInstallScanPro = false
        )
        if (result.success) {
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = candidate.versionName,
                    versionCode = candidate.versionCode,
                    status = "SHIZUKU_INSTALL_SUCCESS",
                    failureType = SelfUpdateFailureType.NONE,
                    detail = result.message
                )
            )
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.SUCCEEDED,
                    failureType = SelfUpdateFailureType.NONE,
                    statusMessage = result.message
                )
            }
            true
        } else {
            val failure = SelfUpdateVerifier.classifyInstallResult(
                PackageInstaller.STATUS_FAILURE,
                result.message
            )
            selfUpdatePreferences.appendLog(
                SelfUpdateInstallLogEntry(
                    timestampMs = System.currentTimeMillis(),
                    versionName = candidate.versionName,
                    versionCode = candidate.versionCode,
                    status = "SHIZUKU_INSTALL_FAILED",
                    failureType = failure,
                    detail = result.message
                )
            )
            _uiState.update {
                it.copy(
                    stage = SelfUpdateStage.FAILED,
                    failureType = failure,
                    statusMessage = result.message,
                    showPlayProtectSheet = false
                )
            }
            false
        }
    }

    suspend fun handleInstallCallback(status: Int, statusMessage: String?) {
        pendingConfirmIntent = null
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
                showPlayProtectSheet = false,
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
            SelfUpdateVerifier.isCandidateNewer(currentCandidate, installedCode, installedName)
        ) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        } else {
            scope.launch { checkNow(manual = true) }
        }
    }

    fun dismissDialog() {
        _uiState.value.candidate?.versionCode?.let { vc ->
            if (vc > 0) dismissedSessionVersionCode = vc
        }
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun remindLater() {
        _uiState.value.candidate?.versionCode?.let { vc ->
            if (vc > 0) dismissedSessionVersionCode = vc
        }
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun skipCurrentVersion() {
        val vc = _uiState.value.candidate?.versionCode ?: return
        dismissedSessionVersionCode = vc
        scope.launch {
            selfUpdatePreferences.setSkippedVersionCode(vc)
            _uiState.update { it.copy(showUpdateDialog = false, candidate = null, stage = SelfUpdateStage.IDLE) }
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
        private const val APP_OPEN_DEBOUNCE_MS = 15_000L
        private const val LATEST_APK_FILE_NAME = "A2Z-DroidHub-latest.apk"
        const val ACTION_SELF_UPDATE_INSTALL_STATUS = "com.deviceinfo.aakif.SELF_UPDATE_INSTALL_STATUS"
    }
}
