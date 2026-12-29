package com.example.feature.store

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Immutable
import com.example.data.local.AppUpdateStateDao
import com.example.data.local.AppUpdateStateEntity
import com.example.data.local.CatalogAppEntity
import com.example.data.local.CatalogDao
import com.example.data.local.InstalledBuildRecordDao
import com.example.data.local.InstalledBuildRecordEntity
import com.example.data.local.MicroGPreferenceDao
import com.example.data.local.MicroGPreferenceEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SavedUserAppDao
import com.example.data.local.SavedUserAppEntity
import com.example.data.local.UpdateCheckLogDao
import com.example.data.local.UpdateCheckLogEntity
import com.example.data.remote.CatalogEntryDto
import com.example.data.remote.GitHubApiService
import com.example.data.remote.GitHubAssetDto
import com.example.data.remote.GitHubReleaseDto
import com.example.feature.home.widget.WidgetRefreshWorker
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class AppInstallStatus {
    NOT_INSTALLED,
    INSTALLED,
    UPDATE_AVAILABLE,
    VERSION_UNKNOWN,
    SYSTEM_CONFLICT
}

@Immutable
data class StoreAppItem(
    val entity: CatalogAppEntity,
    val installedVersion: String?,
    val installedVersionCode: Long = 0L,
    val installedBuildTag: String? = null,
    val installedBuildDate: String? = null,
    val status: AppInstallStatus,
    val systemConflictTitle: String? = null,
    val systemConflictReason: String? = null,
    val versionParseReason: String? = null,
    val isMuted: Boolean = false,
    val ignoredVersion: String? = null,
    val isVersionIgnored: Boolean = false,
    val installedPackageName: String? = null
) {
    val hasActiveUpdate: Boolean
        get() = status == AppInstallStatus.UPDATE_AVAILABLE && !isMuted && !isVersionIgnored

    val effectiveInstalledPackageName: String
        get() = installedPackageName?.takeIf { it.isNotBlank() } ?: entity.packageName
}

@Immutable
data class SavedUserAppItem(
    val entity: SavedUserAppEntity,
    val installedVersion: String?,
    val status: AppInstallStatus,
    val systemConflictTitle: String? = null,
    val systemConflictReason: String? = null,
    val isMuted: Boolean = false,
    val ignoredVersion: String? = null,
    val isVersionIgnored: Boolean = false
) {
    val hasActiveUpdate: Boolean
        get() = status == AppInstallStatus.UPDATE_AVAILABLE && !isMuted && !isVersionIgnored
}

data class UnifiedUpdateCheckResult(
    val totalUpdatesCount: Int,
    val notifiedCount: Int,
    val hadSyncError: Boolean = false
)

@Immutable
data class DynamicAppDetailBundle(
    val item: StoreAppItem,
    val sourceLabel: String,
    val iconUrl: String? = null,
    val license: String = "",
    val sourceUrl: String = "",
    val screenshots: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val onlineResult: OnlineSearchAppResult? = null
)

@Singleton
class StoreRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDao: CatalogDao,
    private val savedUserAppDao: SavedUserAppDao,
    private val appUpdateStateDao: AppUpdateStateDao,
    private val installedBuildRecordDao: InstalledBuildRecordDao,
    private val updateCheckLogDao: UpdateCheckLogDao,
    private val microGPreferenceDao: MicroGPreferenceDao,
    private val gitHubApiService: GitHubApiService,
    private val onlineAppSearchRepository: OnlineAppSearchRepository,
    private val preferencesRepository: PreferencesRepository,
    private val updateNotificationManager: AppUpdateNotificationManager,
    private val moshi: Moshi
) {
    private val dynamicOnlineApps = ConcurrentHashMap<String, OnlineSearchAppResult>()

    fun registerOnlineApps(apps: List<OnlineSearchAppResult>) {
        apps.forEach { dynamicOnlineApps[it.id] = it }
    }

    fun registerOnlineApp(app: OnlineSearchAppResult) {
        dynamicOnlineApps[app.id] = app
    }

    fun mapOnlineResultToStoreItem(result: OnlineSearchAppResult): StoreAppItem {
        val syntheticEntity = CatalogAppEntity(
            id = result.id,
            name = result.name,
            packageName = result.packageName,
            githubRepo = result.repoOrPkg,
            repo = result.repoOrPkg,
            channel = "stable",
            category = result.categories.firstOrNull().orEmpty().ifBlank { "Open Source" },
            group = result.source.name,
            description = result.description,
            iconCode = result.name.take(2).uppercase(),
            latestVersion = result.latestVersion,
            remoteVersionCode = result.versionCode.takeIf { it > 0L },
            releaseNotes = result.releaseNotes.takeIf { it.isNotBlank() },
            apkDownloadUrl = result.apkDownloadUrl,
            apkFileName = result.apkFileName,
            apkSizeBytes = result.apkSizeBytes,
            expectedSha256 = result.expectedSha256,
            releaseHtmlUrl = result.sourceUrl.takeIf { it.isNotBlank() }
                ?: if (result.source == AppSource.GITHUB) "https://github.com/${result.repoOrPkg}/releases" else null
        )
        return if (result.packageName.startsWith("github.")) {
            StoreAppItem(
                entity = syntheticEntity,
                installedVersion = null,
                status = AppInstallStatus.NOT_INSTALLED
            )
        } else {
            mapToStoreApp(syntheticEntity, null, null)
        }
    }

    suspend fun resolveDynamicAppDetail(appId: String): DynamicAppDetailBundle? = withContext(Dispatchers.IO) {
        val cached = dynamicOnlineApps[appId]
            ?: onlineAppSearchRepository.findIndexedAppById(appId)?.also { dynamicOnlineApps[appId] = it }
            ?: savedUserAppDao.getById(appId)?.let { saved ->
                val src = when (saved.source) {
                    AppSource.FDROID.name -> AppSource.FDROID
                    AppSource.IZZYONDROID.name -> AppSource.IZZYONDROID
                    else -> AppSource.GITHUB
                }
                OnlineSearchAppResult(
                    id = saved.id,
                    source = src,
                    name = saved.name,
                    packageName = saved.packageName,
                    repoOrPkg = saved.repoOrPkg,
                    description = saved.description,
                    iconUrl = saved.iconUrl,
                    latestVersion = saved.latestVersion ?: "Latest",
                    apkDownloadUrl = saved.apkDownloadUrl.orEmpty(),
                    apkFileName = saved.apkFileName ?: "${saved.id}.apk",
                    apkSizeBytes = saved.apkSizeBytes,
                    expectedSha256 = saved.expectedSha256
                ).also { dynamicOnlineApps[appId] = it }
            }
            ?: return@withContext null

        val mergedScreenshots = if (cached.screenshots.isNotEmpty()) {
            cached.screenshots
        } else {
            val ghSlug = OnlineAppSearchRepository.parseGitHubRepoSlug(cached.repoOrPkg)
                ?: OnlineAppSearchRepository.parseGitHubRepoSlug(cached.sourceUrl)
            if (ghSlug != null) {
                onlineAppSearchRepository.fetchReadmeScreenshots(ghSlug.first, ghSlug.second)
            } else {
                emptyList()
            }
        }

        val updatedResult = if (mergedScreenshots != cached.screenshots) {
            cached.copy(screenshots = mergedScreenshots).also { dynamicOnlineApps[appId] = it }
        } else {
            cached
        }

        DynamicAppDetailBundle(
            item = mapOnlineResultToStoreItem(updatedResult),
            sourceLabel = updatedResult.source.label,
            iconUrl = updatedResult.iconUrl,
            license = updatedResult.license,
            sourceUrl = updatedResult.sourceUrl,
            screenshots = updatedResult.screenshots,
            categories = updatedResult.categories,
            onlineResult = updatedResult
        )
    }

    suspend fun fetchCatalogScreenshots(app: CatalogAppEntity): List<String> = withContext(Dispatchers.IO) {
        val indexed = runCatching {
            onlineAppSearchRepository.findIndexedAppsByPackages(listOf(app.packageName)).firstOrNull()
        }.getOrNull()
        if (indexed != null && indexed.screenshots.isNotEmpty()) {
            return@withContext indexed.screenshots
        }
        val slug = OnlineAppSearchRepository.parseGitHubRepoSlug(app.effectiveRepo)
        if (slug != null) {
            val shots = runCatching {
                onlineAppSearchRepository.fetchReadmeScreenshots(slug.first, slug.second)
            }.getOrDefault(emptyList())
            if (shots.isNotEmpty()) return@withContext shots
        }
        emptyList()
    }

    suspend fun scanInstalledOpenSourceApps(
        includeBetaDevGlobal: Boolean? = null,
        betaOptInPackages: Set<String>? = null
    ): List<StoreAppItem> = withContext(Dispatchers.IO) {
        val settings = if (includeBetaDevGlobal == null || betaOptInPackages == null) {
            preferencesRepository.getSnapshot()
        } else null
        val globalBeta = includeBetaDevGlobal ?: settings?.storeIncludeBetaDev ?: false
        val optInPkgs = betaOptInPackages ?: settings?.storeBetaOptInPackages ?: emptySet()

        val catalogPkgs = catalogDao.getAll().map { it.packageName }.toSet()
        val savedPkgs = savedUserAppDao.getAll().map { it.packageName }.toSet()
        val alreadyTracked = catalogPkgs + savedPkgs

        val installedUserPackages = runCatching {
            context.packageManager.getInstalledPackages(0)
                .filter { pkgInfo ->
                    val flags = pkgInfo.applicationInfo?.flags ?: 0
                    val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    !isSystem && pkgInfo.packageName !in alreadyTracked && pkgInfo.packageName != context.packageName
                }
                .map { it.packageName }
        }.getOrDefault(emptyList())

        if (installedUserPackages.isEmpty()) return@withContext emptyList()

        val matches = onlineAppSearchRepository.findIndexedAppsByPackages(installedUserPackages)
        if (matches.isEmpty()) return@withContext emptyList()

        val statesByPkg = appUpdateStateDao.getAll().associateBy { it.packageName }
        matches.map { match ->
            dynamicOnlineApps[match.id] = match
            val allowBeta = globalBeta || match.packageName in optInPkgs
            val synthetic = CatalogAppEntity(
                id = match.id,
                name = match.name,
                packageName = match.packageName,
                githubRepo = match.repoOrPkg,
                repo = match.repoOrPkg,
                channel = "stable",
                category = match.categories.firstOrNull().orEmpty().ifBlank { "Open Source" },
                group = match.source.name,
                description = match.description,
                iconCode = match.name.take(2).uppercase(),
                latestVersion = match.latestVersion,
                remoteVersionCode = match.versionCode.takeIf { it > 0L },
                releaseNotes = match.releaseNotes.takeIf { it.isNotBlank() },
                apkDownloadUrl = match.apkDownloadUrl,
                apkFileName = match.apkFileName,
                apkSizeBytes = match.apkSizeBytes,
                expectedSha256 = match.expectedSha256,
                releaseHtmlUrl = match.sourceUrl.takeIf { it.isNotBlank() }
            )
            mapToStoreApp(
                entity = synthetic,
                state = statesByPkg[match.packageName],
                buildRecord = null,
                allowBetaDev = allowBeta
            )
        }.sortedWith(
            compareByDescending<StoreAppItem> { it.hasActiveUpdate }
                .thenBy { it.entity.name.lowercase() }
        )
    }
    fun observeCatalog(): Flow<List<StoreAppItem>> =
        combine(
            catalogDao.observeAll(),
            appUpdateStateDao.observeAll(),
            installedBuildRecordDao.observeAll(),
            preferencesRepository.settingsFlow
        ) { entities, states, buildRecords, settings ->
            val byPkgState = states.associateBy { it.packageName }
            val byPkgBuild = buildRecords.associateBy { it.packageName }
            entities.map { entity ->
                val allowBeta = settings.storeIncludeBetaDev || entity.packageName in settings.storeBetaOptInPackages
                mapToStoreApp(entity, byPkgState[entity.packageName], byPkgBuild[entity.packageName], allowBeta)
            }
        }.flowOn(Dispatchers.IO)

    fun observeSavedApps(): Flow<List<SavedUserAppItem>> =
        combine(
            savedUserAppDao.observeAll(),
            appUpdateStateDao.observeAll(),
            preferencesRepository.settingsFlow
        ) { list, states, settings ->
            val byPkg = states.associateBy { it.packageName }
            list.map { entity ->
                val allowBeta = settings.storeIncludeBetaDev || entity.packageName in settings.storeBetaOptInPackages
                mapToSavedApp(entity, byPkg[entity.packageName], allowBeta)
            }
        }.flowOn(Dispatchers.IO)

    fun observeUpdateCheckLogs(): Flow<List<UpdateCheckLogEntity>> =
        updateCheckLogDao.observeAll()

    fun observeMicroGPreference(): Flow<MicroGPreferenceEntity> =
        microGPreferenceDao.observePreference().map { pref ->
            pref ?: MicroGPreferenceEntity()
        }

    suspend fun setMicroGPreference(selectionMode: String, selectedMicroGId: String) =
        withContext(Dispatchers.IO) {
            val normalizedMode = if (selectionMode.equals("MANUAL", ignoreCase = true)) "MANUAL" else "AUTO"
            val normalizedId = when (selectedMicroGId) {
                MicroGSelector.REVANCED_GMSCORE_ID -> MicroGSelector.REVANCED_GMSCORE_ID
                MicroGSelector.VANCEDTO_MICROG_ID -> MicroGSelector.VANCEDTO_MICROG_ID
                else -> MicroGSelector.VANCEDTO_MICROG_ID
            }
            microGPreferenceDao.upsert(
                MicroGPreferenceEntity(
                    id = "default",
                    selectionMode = normalizedMode,
                    selectedMicroGId = normalizedId,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }

    fun isGooglePlayServicesPresent(): Boolean =
        PackageSignatureHelper.isGooglePlayServicesPresent(context)

    suspend fun ignoreCurrentVersion(
        packageName: String,
        appId: String,
        appName: String,
        latestVersion: String?
    ) = withContext(Dispatchers.IO) {
        val norm = latestVersion?.takeIf { it.isNotBlank() }?.let { VersionComparator.normalize(it) }
        val prev = appUpdateStateDao.getByPackage(packageName)
        val nextIgnored = if (prev?.ignoredVersion != null && prev.ignoredVersion == norm) null else norm
        appUpdateStateDao.upsert(
            AppUpdateStateEntity(
                packageName = packageName,
                appId = appId,
                appName = appName,
                lastNotifiedVersion = prev?.lastNotifiedVersion,
                lastNotifiedBuildTag = prev?.lastNotifiedBuildTag,
                ignoredVersion = nextIgnored,
                muted = prev?.muted ?: false,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        recordUpdateCheckLogs()
    }

    suspend fun toggleMuteUpdates(
        packageName: String,
        appId: String,
        appName: String
    ): Boolean = withContext(Dispatchers.IO) {
        val prev = appUpdateStateDao.getByPackage(packageName)
        val nextMuted = !(prev?.muted ?: false)
        appUpdateStateDao.upsert(
            AppUpdateStateEntity(
                packageName = packageName,
                appId = appId,
                appName = appName,
                lastNotifiedVersion = prev?.lastNotifiedVersion,
                lastNotifiedBuildTag = prev?.lastNotifiedBuildTag,
                ignoredVersion = prev?.ignoredVersion,
                muted = nextMuted,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        recordUpdateCheckLogs()
        nextMuted
    }

    fun isMicroGInstalled(): Boolean = PackageSignatureHelper.isAuthenticMicroGInstalled(context)

    fun isMicroGInstalledFor(entity: CatalogAppEntity): Boolean {
        val requiredPkg = when {
            entity.microGId == MicroGSelector.VANCEDTO_MICROG_ID ||
                entity.packageName.startsWith("app.morphe.") -> ReleaseChannelFilter.MORPHE_GMS_PACKAGE
            entity.microGId == MicroGSelector.REVANCED_GMSCORE_ID -> ReleaseChannelFilter.REVANCED_GMS_PACKAGE
            else -> return isMicroGInstalled()
        }
        return PackageSignatureHelper.isMicroGInstalledForPackage(context, requiredPkg)
    }

    fun getInstalledVersion(packageName: String): String? {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull()
    }

    fun inspectPackage(packageName: String): InstalledPackageInspection =
        PackageSignatureHelper.inspect(context, packageName)

    suspend fun getById(id: String): CatalogAppEntity? = withContext(Dispatchers.IO) {
        catalogDao.getById(id)
    }

    private fun mapToStoreApp(
        entity: CatalogAppEntity,
        state: AppUpdateStateEntity? = null,
        buildRecord: InstalledBuildRecordEntity? = null,
        allowBetaDev: Boolean = false
    ): StoreAppItem {
        val primaryInspection = PackageSignatureHelper.inspect(context, entity.packageName)
        val aliasInspection = if (!primaryInspection.isInstalled) {
            PackageAliasHelper.findInstalledAlias(context, entity.packageName)
        } else {
            null
        }
        val inspection = aliasInspection ?: primaryInspection
        val isAliasMatch = aliasInspection != null
        val installed = inspection.versionName

        val latestNorm = entity.latestVersion?.let { VersionComparator.normalize(it) }
        val ignoredNorm = state?.ignoredVersion?.let { VersionComparator.normalize(it) }
        val isIgnored = latestNorm != null && ignoredNorm != null && latestNorm == ignoredNorm

        if (inspection.hasSystemConflict) {
            return StoreAppItem(
                entity = entity,
                installedVersion = installed,
                installedVersionCode = inspection.versionCode,
                installedBuildTag = buildRecord?.buildTag,
                installedBuildDate = buildRecord?.buildDate,
                status = AppInstallStatus.SYSTEM_CONFLICT,
                systemConflictTitle = inspection.systemConflictTitle,
                systemConflictReason = inspection.systemConflictReason,
                isMuted = state?.muted ?: false,
                ignoredVersion = state?.ignoredVersion,
                isVersionIgnored = isIgnored,
                installedPackageName = inspection.packageName
            )
        }

        if (!inspection.isInstalled || installed == null) {
            val legacyMicroGHint = if (entity.id == MicroGSelector.VANCEDTO_MICROG_ID) {
                val legacy = PackageSignatureHelper.inspect(context, ReleaseChannelFilter.REVANCED_GMS_PACKAGE)
                if (legacy.isInstalled && !legacy.hasSystemConflict) {
                    val oldVer = legacy.versionName?.let { "v${VersionComparator.normalize(it)}" } ?: "old version"
                    "Old MicroG ($oldVer) detected — install MicroG-RE side-by-side without uninstalling old MicroG so accounts migrate"
                } else {
                    null
                }
            } else {
                null
            }
            return StoreAppItem(
                entity = entity,
                installedVersion = null,
                installedVersionCode = 0L,
                installedBuildTag = null,
                installedBuildDate = null,
                status = AppInstallStatus.NOT_INSTALLED,
                versionParseReason = legacyMicroGHint,
                isMuted = state?.muted ?: false,
                ignoredVersion = state?.ignoredVersion,
                isVersionIgnored = isIgnored
            )
        }

        if (isAliasMatch) {
            return StoreAppItem(
                entity = entity,
                installedVersion = installed,
                installedVersionCode = inspection.versionCode,
                installedBuildTag = null,
                installedBuildDate = null,
                status = AppInstallStatus.INSTALLED,
                versionParseReason = "Installed as ${inspection.packageName}",
                isMuted = state?.muted ?: false,
                ignoredVersion = state?.ignoredVersion,
                isVersionIgnored = isIgnored,
                installedPackageName = inspection.packageName
            )
        }

        val matchingBuildRecord = buildRecord?.takeIf { rec ->
            val sameAppIfSharedPkg = entity.group != "MICROG" || rec.appId == entity.id
            val recVer = VersionComparator.normalize(rec.installedAppVersion)
            val instVer = VersionComparator.normalize(installed)
            sameAppIfSharedPkg && (
                recVer.isBlank() || recVer.equals(instVer, ignoreCase = true) ||
                    (rec.installedVersionCode > 0L && rec.installedVersionCode == inspection.versionCode)
                )
        }

        // Strict stable-only gate: reject any prerelease/nightly/beta/dev/Brave-Nightly candidate before evaluating
        val safeCandidate = ReleaseChannelFilter.isSafeUpdateCandidate(
            packageName = entity.packageName,
            installedVersion = installed,
            remoteVersion = entity.latestVersion,
            remoteBuildTag = entity.remoteBuildTag,
            assetName = entity.apkFileName,
            isPrerelease = entity.isPrerelease,
            allowBetaDev = allowBetaDev
        )

        val eval = VersionComparator.evaluate(
            installedRaw = installed,
            remoteRaw = entity.latestVersion,
            installedVersionCode = inspection.versionCode,
            remoteVersionCode = entity.remoteVersionCode,
            versionSourceUsed = entity.versionSourceUsed ?: entity.versionSource,
            installedBuildTag = matchingBuildRecord?.buildTag,
            remoteBuildTag = entity.remoteBuildTag,
            packageName = entity.packageName,
            assetName = entity.apkFileName,
            allowBetaDev = allowBetaDev
        )

        val status = when {
            eval.decision == VersionDecision.UPDATE_AVAILABLE && !safeCandidate -> AppInstallStatus.INSTALLED
            eval.decision == VersionDecision.UPDATE_AVAILABLE && entity.apkDownloadUrl.isNullOrBlank() -> AppInstallStatus.INSTALLED
            eval.decision == VersionDecision.UPDATE_AVAILABLE -> AppInstallStatus.UPDATE_AVAILABLE
            eval.decision == VersionDecision.UP_TO_DATE -> AppInstallStatus.INSTALLED
            else -> AppInstallStatus.VERSION_UNKNOWN
        }

        return StoreAppItem(
            entity = entity,
            installedVersion = installed,
            installedVersionCode = inspection.versionCode,
            installedBuildTag = matchingBuildRecord?.buildTag,
            installedBuildDate = matchingBuildRecord?.buildDate?.takeIf { it.isNotBlank() },
            status = status,
            versionParseReason = if (!safeCandidate && eval.decision == VersionDecision.UPDATE_AVAILABLE) {
                "Filtered out unstable/mismatched release (${entity.latestVersion ?: entity.apkFileName})"
            } else {
                eval.reason
            },
            isMuted = state?.muted ?: false,
            ignoredVersion = state?.ignoredVersion,
            isVersionIgnored = isIgnored
        )
    }

    private fun mapToSavedApp(
        entity: SavedUserAppEntity,
        state: AppUpdateStateEntity? = null,
        allowBetaDev: Boolean = false
    ): SavedUserAppItem {
        if (entity.packageName.startsWith("github.")) {
            val latestNorm = entity.latestVersion?.let { VersionComparator.normalize(it) }
            val ignoredNorm = state?.ignoredVersion?.let { VersionComparator.normalize(it) }
            val isIgnored = latestNorm != null && ignoredNorm != null && latestNorm == ignoredNorm
            return SavedUserAppItem(
                entity = entity,
                installedVersion = null,
                status = AppInstallStatus.NOT_INSTALLED,
                isMuted = state?.muted ?: false,
                ignoredVersion = state?.ignoredVersion,
                isVersionIgnored = isIgnored
            )
        }

        val inspection = PackageSignatureHelper.inspect(context, entity.packageName)
        val installed = inspection.versionName
        val safeCandidate = ReleaseChannelFilter.isSafeUpdateCandidate(
            packageName = entity.packageName,
            installedVersion = installed,
            remoteVersion = entity.latestVersion,
            remoteBuildTag = null,
            assetName = entity.apkFileName,
            isPrerelease = false,
            allowBetaDev = allowBetaDev
        )
        val status = when {
            inspection.hasSystemConflict -> AppInstallStatus.SYSTEM_CONFLICT
            !inspection.isInstalled || installed == null -> AppInstallStatus.NOT_INSTALLED
            else -> when (
                VersionComparator.evaluate(
                    installedRaw = installed,
                    remoteRaw = entity.latestVersion,
                    installedVersionCode = inspection.versionCode,
                    packageName = entity.packageName,
                    assetName = entity.apkFileName,
                    allowBetaDev = allowBetaDev
                ).decision
            ) {
                VersionDecision.UPDATE_AVAILABLE -> if (safeCandidate) AppInstallStatus.UPDATE_AVAILABLE else AppInstallStatus.INSTALLED
                VersionDecision.UP_TO_DATE -> AppInstallStatus.INSTALLED
                VersionDecision.UNKNOWN -> AppInstallStatus.VERSION_UNKNOWN
            }
        }
        val latestNorm = entity.latestVersion?.let { VersionComparator.normalize(it) }
        val ignoredNorm = state?.ignoredVersion?.let { VersionComparator.normalize(it) }
        val isIgnored = latestNorm != null && ignoredNorm != null && latestNorm == ignoredNorm
        return SavedUserAppItem(
            entity = entity,
            installedVersion = installed,
            status = status,
            systemConflictTitle = inspection.systemConflictTitle,
            systemConflictReason = inspection.systemConflictReason,
            isMuted = state?.muted ?: false,
            ignoredVersion = state?.ignoredVersion,
            isVersionIgnored = isIgnored
        )
    }

    suspend fun toggleSaveOnlineApp(result: OnlineSearchAppResult): Boolean = withContext(Dispatchers.IO) {
        val existing = savedUserAppDao.getById(result.id)
        if (existing != null) {
            savedUserAppDao.delete(result.id)
            false
        } else {
            savedUserAppDao.upsert(
                SavedUserAppEntity(
                    id = result.id,
                    source = result.source.name,
                    name = result.name,
                    packageName = result.packageName,
                    description = result.description,
                    repoOrPkg = result.repoOrPkg,
                    iconUrl = result.iconUrl,
                    latestVersion = result.latestVersion,
                    apkDownloadUrl = result.apkDownloadUrl,
                    apkFileName = result.apkFileName,
                    apkSizeBytes = result.apkSizeBytes,
                    expectedSha256 = result.expectedSha256,
                    savedAtMs = System.currentTimeMillis(),
                    lastCheckedMs = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun removeSavedApp(id: String) = withContext(Dispatchers.IO) {
        savedUserAppDao.delete(id)
    }

    suspend fun ensureCatalogSeeded(forceRemote: Boolean = false) = withContext(Dispatchers.IO) {
        val existing = catalogDao.getAll().associateBy { it.id }
        val remoteUrl = preferencesRepository.getSnapshot().remoteCatalogUrl

        val entries: List<CatalogEntryDto> = if (forceRemote && remoteUrl.isNotBlank()) {
            runCatching { gitHubApiService.getRemoteCatalog(remoteUrl) }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: loadBundledCatalog()
        } else {
            loadBundledCatalog()
        }

        val validIds = entries.map { it.id }.toSet()
        if (existing.keys.any { it !in validIds }) {
            catalogDao.clearAll()
        }

        val merged = entries.map { dto ->
            val prev = existing[dto.id]
            val resolvedRepo = dto.resolvedRepo
            val resolvedRegex = dto.resolvedAppVersionRegex
            val configChanged = prev == null ||
                prev.effectiveRepo != resolvedRepo ||
                prev.packageName != dto.packageName ||
                prev.assetNameRegex != dto.assetNameRegex ||
                prev.effectiveAppVersionRegex != resolvedRegex
            CatalogAppEntity(
                id = dto.id,
                name = dto.name,
                packageName = dto.packageName,
                githubRepo = resolvedRepo,
                repo = resolvedRepo,
                channel = dto.channel.ifBlank { "stable" },
                versionSource = dto.versionSource.ifBlank { "asset_name" },
                assetNameRegex = dto.assetNameRegex,
                appVersionRegex = resolvedRegex,
                versionRegex = resolvedRegex,
                category = dto.category,
                group = dto.group,
                description = dto.description,
                iconCode = dto.iconCode,
                requiresMicroG = dto.requiresMicroG,
                isMicroG = dto.isMicroG,
                microGId = dto.microGId,
                apkFilterKeyword = dto.apkFilterKeyword,
                hiddenFromMainList = dto.hiddenFromMainList,
                featured = dto.featured,
                isFavorite = prev?.isFavorite ?: false,
                latestVersion = if (configChanged) null else prev?.latestVersion,
                remoteBuildTag = if (configChanged) null else prev?.remoteBuildTag,
                remoteVersionCode = if (configChanged) null else prev?.remoteVersionCode,
                isPrerelease = if (configChanged) false else (prev?.isPrerelease ?: false),
                versionSourceUsed = if (configChanged) null else prev?.versionSourceUsed,
                releaseNotes = if (configChanged) null else prev?.releaseNotes,
                apkDownloadUrl = if (configChanged) null else prev?.apkDownloadUrl,
                apkFileName = if (configChanged) null else prev?.apkFileName,
                apkSizeBytes = if (configChanged) 0L else (prev?.apkSizeBytes ?: 0L),
                expectedSha256 = if (configChanged) null else prev?.expectedSha256,
                releasePublishedAt = if (configChanged) null else prev?.releasePublishedAt,
                releaseHtmlUrl = if (configChanged) null else prev?.releaseHtmlUrl,
                lastSyncedEpochMs = if (configChanged) 0L else (prev?.lastSyncedEpochMs ?: 0L),
                sourceUnavailable = if (configChanged) false else (prev?.sourceUnavailable ?: false),
                latestFiveDiagnostics = if (configChanged) "" else prev?.latestFiveDiagnostics.orEmpty()
            )
        }
        catalogDao.upsertAll(merged)
    }

    /**
     * Single shared update-check entry point used by manual checks ("Check now"), app-start checks,
     * and the 6-hour WorkManager background worker so every path computes identical results,
     * logs the same details, reconciles grouped notifications, and refreshes Glance widgets.
     */
    suspend fun checkForUpdatesUnified(
        forceAll: Boolean = true,
        notifyIfUpdates: Boolean = true,
        forceNotify: Boolean = false
    ): UnifiedUpdateCheckResult = withContext(Dispatchers.IO) {
        var hadError = false
        val total = runCatching {
            syncLatestReleases(forceAll = forceAll)
        }.getOrElse {
            hadError = true
            runCatching { recordUpdateCheckLogs() }
            0
        }

        if (!hadError) {
            preferencesRepository.setLastUpdateCheckMs(System.currentTimeMillis())
        }

        val pendingCount = runCatching {
            updateNotificationManager.reconcilePendingUpdates(
                forceNotify = forceNotify,
                onlyIfAlreadyActive = !notifyIfUpdates
            )
        }.getOrDefault(total)

        runCatching { WidgetRefreshWorker.triggerImmediate(context) }

        UnifiedUpdateCheckResult(
            totalUpdatesCount = pendingCount,
            notifiedCount = pendingCount,
            hadSyncError = hadError
        )
    }

    suspend fun syncLatestReleases(forceAll: Boolean = false): Int = withContext(Dispatchers.IO) {
        ensureCatalogSeeded(forceRemote = forceAll)
        val apps = catalogDao.getAll()
        val now = System.currentTimeMillis()
        val cacheTtlMs = 20 * 60_000L
        val repoFetchCache = ConcurrentHashMap<String, Deferred<List<GitHubReleaseDto>>>()

        val settings = preferencesRepository.getSnapshot()
        coroutineScope {
            apps.map { app ->
                async {
                    val allowBeta = settings.storeIncludeBetaDev || app.packageName in settings.storeBetaOptInPackages
                    val cachedIsUnstable = !allowBeta && (
                        app.isPrerelease ||
                            ReleaseChannelFilter.isUnstableVersionString(app.latestVersion) ||
                            ReleaseChannelFilter.isUnstableText(app.apkFileName) ||
                            ReleaseChannelFilter.isUnstableText(app.remoteBuildTag)
                        )
                    if (!forceAll && !cachedIsUnstable && app.latestVersion != null && !app.sourceUnavailable && (now - app.lastSyncedEpochMs) < cacheTtlMs) {
                        return@async app
                    }
                    syncSingleApp(app, repoFetchCache, allowBetaDev = allowBeta)
                }
            }.awaitAll()
        }

        recordUpdateCheckLogs()

        val gmsPresent = isGooglePlayServicesPresent()
        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val builds = installedBuildRecordDao.getAll().associateBy { it.packageName }
        val allMapped = catalogDao.getAll()
            .filterNot { it.hiddenFromMainList }
            .map { entity ->
                val allowBeta = settings.storeIncludeBetaDev || entity.packageName in settings.storeBetaOptInPackages
                mapToStoreApp(entity, states[entity.packageName], builds[entity.packageName], allowBeta)
            }
        val catalogUpdates = allMapped
            .distinctBy { it.entity.packageName }
            .count { it.hasActiveUpdate }

        val savedUpdates = syncSavedAppsUpdates()
        catalogUpdates + savedUpdates
    }

    suspend fun recordUpdateCheckLogs() = withContext(Dispatchers.IO) {
        val settings = preferencesRepository.getSnapshot()
        val apps = catalogDao.getAll().filterNot { it.hiddenFromMainList }
        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val builds = installedBuildRecordDao.getAll().associateBy { it.packageName }
        val gmsPresent = isGooglePlayServicesPresent()
        val allMapped = apps
            .filterNot { it.id == "microg-gmscore" && gmsPresent }
            .map { entity ->
                val allowBeta = settings.storeIncludeBetaDev || entity.packageName in settings.storeBetaOptInPackages
                mapToStoreApp(entity, states[entity.packageName], builds[entity.packageName], allowBeta)
            }
        val now = System.currentTimeMillis()

        val logs = apps.mapIndexed { idx, app ->
            val primaryInspection = PackageSignatureHelper.inspect(context, app.packageName)
            val inspection = if (!primaryInspection.isInstalled) {
                PackageAliasHelper.findInstalledAlias(context, app.packageName) ?: primaryInspection
            } else {
                primaryInspection
            }
            val state = states[app.packageName]
            val buildRecord = builds[app.packageName]?.takeIf { rec ->
                if (app.group == "MICROG" && rec.appId != app.id) return@takeIf false
                val instVer = VersionComparator.normalize(inspection.versionName)
                val recVer = VersionComparator.normalize(rec.installedAppVersion)
                recVer.isBlank() || recVer.equals(instVer, ignoreCase = true) ||
                    (rec.installedVersionCode > 0L && rec.installedVersionCode == inspection.versionCode)
            }
            val remoteDisplay = buildString {
                append(app.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
                app.remoteBuildTag?.takeIf {
                    it.isNotBlank() && VersionComparator.normalize(it) != VersionComparator.normalize(app.latestVersion)
                }?.let { append(" (build ${VersionComparator.normalize(it)})") }
            }
            val installedDisplay = if (!inspection.isInstalled) {
                "Not installed"
            } else {
                buildString {
                    append(inspection.versionName ?: "vc:${inspection.versionCode}")
                    buildRecord?.buildTag?.takeIf { it.isNotBlank() }?.let {
                        append(" (build ${VersionComparator.normalize(it)})")
                    }
                }
            }
            val assetDisplay = app.apkFileName?.takeIf { it.isNotBlank() } ?: "No matched asset"
            val regexDisplay = "asset=${app.assetNameRegex.ifBlank { "*.apk" }} | ver=${app.effectiveAppVersionRegex.ifBlank { "default" }}"

            if (app.id == "vancedto-microg-re" && gmsPresent.not() && !inspection.isInstalled) {
                // Keep visible and check updates normally
            }

            if (inspection.hasSystemConflict) {
                return@mapIndexed UpdateCheckLogEntity(
                    appId = app.id,
                    appName = app.name,
                    packageName = app.packageName,
                    installedVersion = installedDisplay,
                    remoteVersion = remoteDisplay,
                    assetName = assetDisplay,
                    regexUsed = regexDisplay,
                    parsedValues = "installed=${inspection.versionName ?: "?"} (system=${inspection.isSystemApp}, google=${inspection.isGoogleSigned})",
                    sourceUsed = app.versionSourceUsed ?: app.versionSource,
                    channel = app.channel,
                    decision = "Skipped",
                    reason = inspection.systemConflictTitle ?: inspection.systemConflictReason ?: "System app conflict",
                    latestFiveDiagnostics = app.latestFiveDiagnostics,
                    checkedAtMs = now,
                    sortOrder = idx
                )
            }

            if (!inspection.isInstalled || inspection.versionName == null) {
                return@mapIndexed UpdateCheckLogEntity(
                    appId = app.id,
                    appName = app.name,
                    packageName = app.packageName,
                    installedVersion = "Not installed",
                    remoteVersion = remoteDisplay,
                    assetName = assetDisplay,
                    regexUsed = regexDisplay,
                    parsedValues = "remote=${app.latestVersion?.let { VersionComparator.parseVersion(it)?.summary() } ?: "none"}",
                    sourceUsed = app.versionSourceUsed ?: app.versionSource,
                    channel = app.channel,
                    decision = "Skipped",
                    reason = "Not installed on device",
                    latestFiveDiagnostics = app.latestFiveDiagnostics,
                    checkedAtMs = now,
                    sortOrder = idx
                )
            }

            val allowBeta = settings.storeIncludeBetaDev || app.packageName in settings.storeBetaOptInPackages
            val eval = VersionComparator.evaluate(
                installedRaw = inspection.versionName,
                remoteRaw = app.latestVersion,
                installedVersionCode = inspection.versionCode,
                remoteVersionCode = app.remoteVersionCode,
                versionSourceUsed = app.versionSourceUsed ?: app.versionSource,
                installedBuildTag = buildRecord?.buildTag,
                remoteBuildTag = app.remoteBuildTag,
                packageName = app.packageName,
                assetName = app.apkFileName,
                allowBetaDev = allowBeta
            )

            val latestNorm = app.latestVersion?.let { VersionComparator.normalize(it) }
            val ignoredNorm = state?.ignoredVersion?.let { VersionComparator.normalize(it) }
            val isIgnored = latestNorm != null && ignoredNorm != null && latestNorm == ignoredNorm
            val isMuted = state?.muted == true

            val (decision, reason) = when (eval.decision) {
                VersionDecision.UPDATE_AVAILABLE -> when {
                    isMuted -> "Skipped" to "Muted by user (${eval.reason})"
                    isIgnored -> "Skipped" to "Version $latestNorm ignored (${eval.reason})"
                    else -> "Update" to eval.reason
                }
                VersionDecision.UP_TO_DATE -> "Up to date" to eval.reason
                VersionDecision.UNKNOWN -> "Unknown" to eval.reason
            }

            UpdateCheckLogEntity(
                appId = app.id,
                appName = app.name,
                packageName = app.packageName,
                installedVersion = installedDisplay,
                remoteVersion = remoteDisplay,
                assetName = assetDisplay,
                regexUsed = regexDisplay,
                parsedValues = "installed=${eval.parsedInstalled} vs remote=${eval.parsedRemote}",
                sourceUsed = eval.sourceUsed,
                channel = app.channel + if (app.isPrerelease) " (prerelease)" else "",
                decision = decision,
                reason = reason,
                latestFiveDiagnostics = app.latestFiveDiagnostics,
                checkedAtMs = now,
                sortOrder = idx
            )
        }
        updateCheckLogDao.clearAll()
        updateCheckLogDao.upsertAll(logs)
    }

    suspend fun syncSavedAppsUpdates(): Int = withContext(Dispatchers.IO) {
        val saved = savedUserAppDao.getAll()
        if (saved.isEmpty()) return@withContext 0
        val settings = preferencesRepository.getSnapshot()
        coroutineScope {
            saved.map { item ->
                async {
                    val allowBeta = settings.storeIncludeBetaDev || item.packageName in settings.storeBetaOptInPackages
                    val refreshed = onlineAppSearchRepository.refreshSavedApp(item, allowBetaDev = allowBeta)
                    if (refreshed != item) {
                        savedUserAppDao.upsert(refreshed)
                    }
                    mapToSavedApp(refreshed, allowBetaDev = allowBeta)
                }
            }.awaitAll().count { it.status == AppInstallStatus.UPDATE_AVAILABLE }
        }
    }

    private data class InspectedReleaseSelection(
        val selectedRelease: GitHubReleaseDto,
        val bestAsset: com.example.data.remote.GitHubAssetDto?,
        val extracted: ExtractedRemoteVersion,
        val diagnosticsText: String
    )

    suspend fun syncSingleApp(
        app: CatalogAppEntity,
        repoFetchCache: ConcurrentHashMap<String, Deferred<List<GitHubReleaseDto>>>? = null,
        allowBetaDev: Boolean? = null
    ): CatalogAppEntity = withContext(Dispatchers.IO) {
        val repoSlug = app.effectiveRepo
        val parts = repoSlug.split("/")
        if (parts.size != 2) return@withContext app.copy(sourceUnavailable = true)
        val (owner, repo) = parts
        val effectiveAllowBeta = allowBetaDev ?: run {
            val s = preferencesRepository.getSnapshot()
            s.storeIncludeBetaDev || app.packageName in s.storeBetaOptInPackages
        }

        val updated = runCatching {
            val selection = inspectLatestReleasesForApp(owner, repo, app, repoFetchCache, effectiveAllowBeta)
                ?: throw IllegalStateException("No matching stable release found for $repoSlug")
            val release = selection.selectedRelease
            val bestApk = selection.bestAsset
            val extracted = selection.extracted
            val expectedSha = VersionComparator.extractSha256(release.body, bestApk?.name)
            val cleanedNotes = ReleaseChannelFilter.cleanChangelogText(release.body).ifBlank { release.body }

            app.copy(
                latestVersion = extracted.version ?: app.latestVersion,
                remoteBuildTag = extracted.buildTag.ifBlank { app.remoteBuildTag },
                remoteVersionCode = extracted.versionCode ?: app.remoteVersionCode,
                isPrerelease = release.prerelease,
                versionSourceUsed = extracted.sourceUsed,
                releaseNotes = cleanedNotes ?: app.releaseNotes,
                apkDownloadUrl = bestApk?.browserDownloadUrl ?: app.apkDownloadUrl,
                apkFileName = bestApk?.name ?: app.apkFileName,
                apkSizeBytes = bestApk?.size ?: app.apkSizeBytes,
                expectedSha256 = expectedSha ?: app.expectedSha256,
                releasePublishedAt = release.publishedAt ?: app.releasePublishedAt,
                releaseHtmlUrl = release.htmlUrl ?: "https://github.com/$repoSlug/releases",
                lastSyncedEpochMs = System.currentTimeMillis(),
                sourceUnavailable = bestApk == null && app.apkDownloadUrl.isNullOrBlank(),
                latestFiveDiagnostics = selection.diagnosticsText
            )
        }.getOrElse { err ->
            val fallbackEntity = if (app.group != "YOUTUBE" && app.group != "MICROG" &&
                app.packageName != ReleaseChannelFilter.BRAVE_PACKAGE
            ) {
                runCatching { fetchFDroidFallbackForCatalogApp(app, effectiveAllowBeta) }.getOrNull()
            } else {
                null
            }
            if (fallbackEntity != null) {
                fallbackEntity
            } else {
                val purgeStaleUnstable = !effectiveAllowBeta && (
                    app.isPrerelease ||
                        ReleaseChannelFilter.isUnstableVersionString(app.latestVersion) ||
                        ReleaseChannelFilter.isUnstableText(app.apkFileName) ||
                        ReleaseChannelFilter.isUnstableText(app.remoteBuildTag)
                    )
                app.copy(
                    latestVersion = if (purgeStaleUnstable) null else app.latestVersion,
                    remoteBuildTag = if (purgeStaleUnstable) null else app.remoteBuildTag,
                    isPrerelease = if (purgeStaleUnstable) false else app.isPrerelease,
                    apkDownloadUrl = if (purgeStaleUnstable) null else app.apkDownloadUrl,
                    apkFileName = if (purgeStaleUnstable) null else app.apkFileName,
                    lastSyncedEpochMs = System.currentTimeMillis(),
                    sourceUnavailable = app.apkDownloadUrl.isNullOrBlank() || purgeStaleUnstable,
                    latestFiveDiagnostics = "Sync note for $repoSlug: ${err.localizedMessage ?: "no stable release found"}"
                )
            }
        }

        catalogDao.upsert(updated)
        updated
    }

    private suspend fun fetchFDroidFallbackForCatalogApp(
        app: CatalogAppEntity,
        allowBetaDev: Boolean
    ): CatalogAppEntity? {
        val indexed = onlineAppSearchRepository.findIndexedAppsByPackages(listOf(app.packageName))
            .firstOrNull { it.apkDownloadUrl.isNotBlank() }
        if (indexed != null &&
            (allowBetaDev || !ReleaseChannelFilter.isUnstableVersionString(indexed.latestVersion))
        ) {
            return app.copy(
                latestVersion = indexed.latestVersion.ifBlank { app.latestVersion },
                remoteVersionCode = indexed.versionCode.takeIf { it > 0L } ?: app.remoteVersionCode,
                isPrerelease = false,
                versionSourceUsed = indexed.source.name.lowercase(),
                apkDownloadUrl = indexed.apkDownloadUrl,
                apkFileName = indexed.apkFileName,
                apkSizeBytes = indexed.apkSizeBytes.takeIf { it > 0L } ?: app.apkSizeBytes,
                expectedSha256 = indexed.expectedSha256 ?: app.expectedSha256,
                releaseHtmlUrl = indexed.sourceUrl.ifBlank { app.releaseHtmlUrl },
                lastSyncedEpochMs = System.currentTimeMillis(),
                sourceUnavailable = false,
                latestFiveDiagnostics = "Resolved via ${indexed.source.label} fallback for ${app.packageName}"
            )
        }
        return null
    }

    /**
     * Fetches releases via GitHub REST API with shared per-sync deduplication, automatically falling
     * back to unlimited GitHub Atom + expanded_assets HTML parsing if the REST API is rate-limited (403/429).
     */
    private suspend fun fetchReleasesWithFallback(
        owner: String,
        repo: String,
        perPage: Int = 15,
        repoFetchCache: ConcurrentHashMap<String, Deferred<List<GitHubReleaseDto>>>? = null
    ): List<GitHubReleaseDto> = coroutineScope {
        val key = "$owner/$repo".lowercase()
        if (repoFetchCache != null) {
            val existing = repoFetchCache[key]
            if (existing != null) return@coroutineScope existing.await()
            val deferred = async { fetchReleasesUncached(owner, repo, perPage) }
            val raced = repoFetchCache.putIfAbsent(key, deferred)
            return@coroutineScope (raced ?: deferred).await()
        }
        fetchReleasesUncached(owner, repo, perPage)
    }

    private suspend fun fetchReleasesUncached(
        owner: String,
        repo: String,
        perPage: Int
    ): List<GitHubReleaseDto> {
        val apiReleases = runCatching {
            gitHubApiService.getRecentReleases(owner, repo, perPage = perPage)
                .filterNot { it.draft }
        }.getOrNull()
        if (!apiReleases.isNullOrEmpty()) return apiReleases

        val webReleases = runCatching { fetchReleasesViaWebFallback(owner, repo) }.getOrNull()
        if (!webReleases.isNullOrEmpty()) return webReleases

        val latestSingle = runCatching { gitHubApiService.getLatestRelease(owner, repo) }
            .getOrNull()
            ?.takeIf { !it.draft }
        return listOfNotNull(latestSingle)
    }

    private suspend fun fetchReleasesViaWebFallback(
        owner: String,
        repo: String
    ): List<GitHubReleaseDto> = coroutineScope {
        val atomUrl = "https://github.com/$owner/$repo/releases.atom"
        val atomXml = gitHubApiService.getRawText(atomUrl).use { it.string() }
        if (atomXml.isBlank()) return@coroutineScope emptyList()

        val entryRegex = Regex("<entry>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL))
        val linkRegex = Regex("""<link[^>]+href="([^"]+/releases/tag/([^"]+))"""")
        val titleRegex = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
        val updatedRegex = Regex("<updated>(.*?)</updated>")
        val contentRegex = Regex("<content[^>]*>(.*?)</content>", setOf(RegexOption.DOT_MATCHES_ALL))

        val parsedEntries = entryRegex.findAll(atomXml).take(10).mapNotNull { match ->
            val block = match.groupValues[1]
            val linkMatch = linkRegex.find(block) ?: return@mapNotNull null
            val htmlUrl = linkMatch.groupValues[1]
            val rawEncodedTag = linkMatch.groupValues[2]
            val decodedTag = runCatching { URLDecoder.decode(rawEncodedTag, "UTF-8") }.getOrDefault(rawEncodedTag)
            val titleRaw = titleRegex.find(block)?.groupValues?.getOrNull(1)?.let(::unescapeHtml).orEmpty()
            val updated = updatedRegex.find(block)?.groupValues?.getOrNull(1)?.trim()
            val bodyRaw = contentRegex.find(block)?.groupValues?.getOrNull(1)
                ?.let(::unescapeHtml)
                ?.replace(Regex("<[^>]+>"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
            val tagLower = decodedTag.lowercase()
            val titleLower = titleRaw.lowercase()
            val isPre = tagLower.contains("-dev") || tagLower.contains("-alpha") ||
                tagLower.contains("-beta") || tagLower.contains("-rc") ||
                titleLower.contains("dev") || titleLower.contains("pre-release")

            Triple(decodedTag to rawEncodedTag, Triple(titleRaw.ifBlank { decodedTag }, updated, bodyRaw), htmlUrl to isPre)
        }.toList()

        parsedEntries.map { (tagPair, metaTriple, urlPrePair) ->
            async {
                val (tag, rawEncodedTag) = tagPair
                val (title, updated, body) = metaTriple
                val (htmlUrl, isPre) = urlPrePair
                val assets = runCatching {
                    val encoded = URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
                    val assetsUrl = "https://github.com/$owner/$repo/releases/expanded_assets/$encoded"
                    val html = gitHubApiService.getRawText(assetsUrl).use { it.string() }
                    parseExpandedAssetsHtml(html, rawEncodedTag)
                }.getOrDefault(emptyList())
                GitHubReleaseDto(
                    tagName = tag,
                    name = title,
                    body = body,
                    htmlUrl = htmlUrl,
                    publishedAt = updated,
                    prerelease = isPre,
                    draft = false,
                    assets = assets
                )
            }
        }.awaitAll()
    }

    private fun parseExpandedAssetsHtml(html: String, fallbackTag: String): List<GitHubAssetDto> {
        if (html.isBlank()) return emptyList()
        val anchorRegex = Regex("""<a[^>]+href=["']([^"']*/releases/download/[^"']+)["'][^>]*>""")
        val sizeAfterRegex = Regex("""(\d+(?:\.\d+)?)\s*(Bytes|KB|MB|GB)""", RegexOption.IGNORE_CASE)
        val seenUrls = mutableSetOf<String>()
        val results = mutableListOf<GitHubAssetDto>()

        for (match in anchorRegex.findAll(html)) {
            val href = match.groupValues[1]
            val fullUrl = if (href.startsWith("http")) href else "https://github.com$href"
            if (!seenUrls.add(fullUrl)) continue
            val rawFile = href.substringAfterLast("/").substringBefore("?")
            val fileName = runCatching { URLDecoder.decode(rawFile, "UTF-8") }.getOrDefault(rawFile)
            if (fileName.isBlank()) continue

            val lookAhead = html.substring(
                match.range.last + 1,
                minOf(html.length, match.range.last + 500)
            )
            val sizeBytes = sizeAfterRegex.find(lookAhead)?.let { sm ->
                val value = sm.groupValues[1].toDoubleOrNull() ?: 0.0
                when (sm.groupValues[2].uppercase()) {
                    "GB" -> (value * 1024 * 1024 * 1024).toLong()
                    "MB" -> (value * 1024 * 1024).toLong()
                    "KB" -> (value * 1024).toLong()
                    else -> value.toLong()
                }
            } ?: 0L

            results += GitHubAssetDto(
                name = fileName,
                size = sizeBytes,
                browserDownloadUrl = fullUrl
            )
        }
        return results
    }

    private fun unescapeHtml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")

    /**
     * Fetches the latest releases for a repository, filters assets by [CatalogAppEntity.assetNameRegex],
     * extracts versions with [CatalogAppEntity.effectiveAppVersionRegex] (never falling back to release.tagName),
     * and logs inspected releases in [InspectedReleaseSelection.diagnosticsText].
     */
    private suspend fun inspectLatestReleasesForApp(
        owner: String,
        repo: String,
        app: CatalogAppEntity,
        repoFetchCache: ConcurrentHashMap<String, Deferred<List<GitHubReleaseDto>>>? = null,
        allowBetaDev: Boolean = false
    ): InspectedReleaseSelection? {
        val isVancedTo = owner.equals("vancedto", ignoreCase = true) && repo.equals("vanced.to", ignoreCase = true)
        val perPage = if (isVancedTo || app.packageName == ReleaseChannelFilter.BRAVE_PACKAGE) 30 else 20
        val recentRaw = fetchReleasesWithFallback(
            owner = owner,
            repo = repo,
            perPage = perPage,
            repoFetchCache = repoFetchCache
        )
        val orderedRaw = sortReleasesNewestFirst(owner, repo, recentRaw)

        val candidates = if (orderedRaw.isNotEmpty()) {
            val needStable = !allowBetaDev && orderedRaw.none { !it.prerelease && !it.draft }
            if (needStable) {
                val latestStable = runCatching { gitHubApiService.getLatestRelease(owner, repo) }
                    .getOrNull()
                    ?.takeIf { !it.draft && !it.prerelease }
                if (latestStable != null && orderedRaw.none { it.tagName == latestStable.tagName }) {
                    (listOf(latestStable) + orderedRaw).take(perPage)
                } else {
                    orderedRaw
                }
            } else {
                orderedRaw
            }
        } else {
            emptyList()
        }

        if (candidates.isEmpty()) return null

        var selectedRelease: GitHubReleaseDto? = null
        var selectedAsset: GitHubAssetDto? = null
        var selectedExtract: ExtractedRemoteVersion? = null

        val diagnosticLines = mutableListOf<String>()
        candidates.forEachIndexed { idx, rel ->
            val asset = VersionComparator.selectBestApkAsset(
                assets = rel.assets,
                keyword = app.apkFilterKeyword,
                assetNameRegex = app.assetNameRegex,
                preferStable = !allowBetaDev
            )
            val ext = VersionComparator.extractVersionFromSource(
                release = rel,
                bestAsset = asset,
                versionSource = app.versionSource,
                versionRegexPattern = app.effectiveAppVersionRegex,
                allAssets = rel.assets,
                assetNameRegexPattern = app.assetNameRegex
            )
            val isChannelEligible = ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = app.packageName,
                tagName = rel.tagName,
                releaseName = rel.name,
                assetName = asset?.name,
                extractedVersion = ext.version,
                prerelease = rel.prerelease,
                draft = rel.draft,
                allowBetaDev = allowBetaDev
            )
            val isSelected = selectedRelease == null && isChannelEligible && asset != null
            if (isSelected) {
                selectedRelease = rel
                selectedAsset = asset
                selectedExtract = ext
            }

            if (diagnosticLines.size < 8 || isSelected) {
                val tagLabel = rel.tagName.ifBlank { "untagged" }
                val titleLabel = rel.name?.trim()?.ifBlank { null } ?: "no title"
                val channelTag = if (rel.prerelease || ReleaseChannelFilter.isUnstableText(rel.tagName)) "pre/unstable" else "stable"
                val outcome = when {
                    isSelected -> "SELECTED (${ext.sourceUsed} -> ${ext.version ?: "none"})"
                    !isChannelEligible -> "SKIPPED (filtered channel=$channelTag, allowBeta=$allowBetaDev)"
                    asset == null -> "SKIPPED (no asset matching assetNameRegex)"
                    else -> "CHECKED (parsed=${ext.version ?: "none"} via ${ext.sourceUsed})"
                }
                diagnosticLines += "${idx + 1}. [$tagLabel | $channelTag] \"$titleLabel\" · asset=${asset?.name ?: "none"} · $outcome"
            }
        }

        // Strict guarantee: never fall back to a Nightly/Beta/Dev release when allowBetaDev is false
        val finalRelease = selectedRelease ?: return null
        val finalAsset = selectedAsset ?: return null
        val finalExtract = selectedExtract ?: return null

        return InspectedReleaseSelection(
            selectedRelease = finalRelease,
            bestAsset = finalAsset,
            extracted = finalExtract,
            diagnosticsText = diagnosticLines.joinToString("\n")
        )
    }

    private suspend fun selectReleaseForChannel(
        owner: String,
        repo: String,
        packageName: String,
        channel: String,
        apkKeyword: String?,
        assetNameRegex: String = "",
        allowBetaDev: Boolean = false
    ): GitHubReleaseDto? {
        val isVancedTo = owner.equals("vancedto", ignoreCase = true) && repo.equals("vanced.to", ignoreCase = true)
        val perPage = if (isVancedTo || packageName == ReleaseChannelFilter.BRAVE_PACKAGE) 30 else 20
        val recent = sortReleasesNewestFirst(owner, repo, fetchReleasesWithFallback(owner, repo, perPage = perPage))
        if (recent.isEmpty()) return null
        val preferStable = !allowBetaDev && !channel.equals("prerelease", ignoreCase = true)
        return recent.firstOrNull { rel ->
            val asset = VersionComparator.selectBestApkAsset(
                assets = rel.assets,
                keyword = apkKeyword,
                assetNameRegex = assetNameRegex,
                preferStable = preferStable
            ) ?: return@firstOrNull false
            val extracted = VersionComparator.extractVersionFromSource(
                release = rel,
                bestAsset = asset,
                versionSource = "asset_name",
                versionRegexPattern = "",
                allAssets = rel.assets,
                assetNameRegexPattern = assetNameRegex
            )
            ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = packageName,
                tagName = rel.tagName,
                releaseName = rel.name,
                assetName = asset.name,
                extractedVersion = extracted.version,
                prerelease = rel.prerelease,
                draft = rel.draft,
                allowBetaDev = allowBetaDev || channel.equals("prerelease", ignoreCase = true)
            )
        }
    }

    suspend fun toggleFavorite(id: String, current: Boolean) = withContext(Dispatchers.IO) {
        catalogDao.setFavorite(id, !current)
    }

    suspend fun fetchOlderReleases(app: CatalogAppEntity): Result<List<RollbackReleaseOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val settings = preferencesRepository.getSnapshot()
                val allowBeta = settings.storeIncludeBetaDev || app.packageName in settings.storeBetaOptInPackages
                val parts = app.effectiveRepo.split("/")
                require(parts.size == 2) { "Invalid GitHub repo" }
                val isVancedTo = parts[0].equals("vancedto", ignoreCase = true) && parts[1].equals("vanced.to", ignoreCase = true)
                val perPage = if (isVancedTo || app.packageName == ReleaseChannelFilter.BRAVE_PACKAGE) 30 else 20
                val releases = sortReleasesNewestFirst(
                    parts[0],
                    parts[1],
                    fetchReleasesWithFallback(parts[0], parts[1], perPage = perPage)
                )
                releases.mapNotNull { rel ->
                    val asset = VersionComparator.selectBestApkAsset(
                        assets = rel.assets,
                        keyword = app.apkFilterKeyword,
                        assetNameRegex = app.assetNameRegex,
                        preferStable = !allowBeta
                    ) ?: return@mapNotNull null
                    val extracted = VersionComparator.extractVersionFromSource(
                        release = rel,
                        bestAsset = asset,
                        versionSource = app.versionSource,
                        versionRegexPattern = app.effectiveAppVersionRegex,
                        allAssets = rel.assets,
                        assetNameRegexPattern = app.assetNameRegex
                    )
                    if (!ReleaseChannelFilter.isReleaseAllowedForPackage(
                            packageName = app.packageName,
                            tagName = rel.tagName,
                            releaseName = rel.name,
                            assetName = asset.name,
                            extractedVersion = extracted.version,
                            prerelease = rel.prerelease,
                            draft = rel.draft,
                            allowBetaDev = allowBeta
                        )
                    ) {
                        return@mapNotNull null
                    }
                    RollbackReleaseOption(
                        tag = extracted.version ?: rel.name?.takeIf { it.isNotBlank() } ?: asset.name,
                        buildTag = rel.tagName.ifBlank { rel.name },
                        isPrerelease = rel.prerelease,
                        publishedAt = VersionComparator.formatBuildDate(rel.publishedAt),
                        downloadUrl = asset.browserDownloadUrl,
                        fileName = asset.name,
                        sizeBytes = asset.size,
                        sha256 = VersionComparator.extractSha256(rel.body, asset.name)
                    )
                }
            }
        }

    suspend fun fetchRankedApkAssets(app: CatalogAppEntity): List<CandidateApkAsset> =
        withContext(Dispatchers.IO) {
            val settings = preferencesRepository.getSnapshot()
            val allowBeta = settings.storeIncludeBetaDev || app.packageName in settings.storeBetaOptInPackages
            val parts = app.effectiveRepo.split("/")
            if (parts.size != 2) return@withContext emptyList()
            runCatching {
                val release = selectReleaseForChannel(
                    owner = parts[0],
                    repo = parts[1],
                    packageName = app.packageName,
                    channel = app.channel,
                    apkKeyword = app.apkFilterKeyword,
                    assetNameRegex = app.assetNameRegex,
                    allowBetaDev = allowBeta
                ) ?: return@runCatching emptyList()
                VersionComparator.rankApkAssets(
                    assets = release.assets,
                    keyword = app.apkFilterKeyword,
                    assetNameRegex = app.assetNameRegex
                ).map { asset ->
                    CandidateApkAsset(
                        downloadUrl = asset.browserDownloadUrl,
                        fileName = asset.name,
                        sizeBytes = asset.size,
                        sha256 = VersionComparator.extractSha256(release.body, asset.name)
                    )
                }
            }.getOrDefault(emptyList())
        }

    private fun loadBundledCatalog(): List<CatalogEntryDto> {
        val fromAsset = runCatching {
            val json = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
            val listType = Types.newParameterizedType(List::class.java, CatalogEntryDto::class.java)
            val adapter = moshi.adapter<List<CatalogEntryDto>>(listType)
            adapter.fromJson(json).orEmpty()
        }.getOrDefault(emptyList())
        return fromAsset.ifEmpty { BUNDLED_CATALOG_FALLBACK }
    }

    companion object {
        private const val SEMVER_REGEX = "v?(\\d+\\.\\d+(?:\\.\\d+)*(?:-(?:dev|devel|alpha|beta|rc|pre)[A-Za-z0-9.]*)?)"
        private const val PATCHED_APP_REGEX = "_v(\\d+\\.\\d+(?:\\.\\d+)+)"
        private const val FLEX_PATCHED_APP_REGEX = "_v(\\d+\\.\\d+(?:\\.\\d+)*)"

        val BUNDLED_CATALOG_FALLBACK: List<CatalogEntryDto> = listOf(
            CatalogEntryDto(
                id = "vancedto-manager-plus",
                name = "ReVanced Manager Plus",
                packageName = "com.revanced.net.revancedmanager",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_revanced_manager_plus_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "Official vanced.to manager for installing and updating ReVanced, Morphe, Social, and MicroG builds.",
                iconCode = "RM",
                requiresMicroG = false,
                apkFilterKeyword = "revanced_manager_plus",
                featured = true
            ),
            CatalogEntryDto(
                id = "vancedto-microg-re",
                name = "MicroG-RE (v8+ Morphe)",
                packageName = "app.morphe.android.gms",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_vanced_microgre_.*\\.apk$",
                appVersionRegex = "_v(\\d+\\.\\d+(?:\\.\\d+)*(?:-(?:dev|devel|alpha|beta|rc|pre)[A-Za-z0-9.]*)?)",
                versionRegex = "_v(\\d+\\.\\d+(?:\\.\\d+)*(?:-(?:dev|devel|alpha|beta|rc|pre)[A-Za-z0-9.]*)?)",
                category = "System & Core",
                group = "MICROG",
                description = "New MicroG-RE v8+ companion required for Morphe YouTube & YouTube Music. Installs alongside old MicroG to copy accounts.",
                iconCode = "MR",
                isMicroG = true,
                apkFilterKeyword = "microgre",
                featured = true
            ),
            CatalogEntryDto(
                id = "revanced-gmscore",
                name = "MicroG (ReVanced GmsCore)",
                packageName = "app.revanced.android.gms",
                githubRepo = "ReVanced/GmsCore",
                repo = "ReVanced/GmsCore",
                channel = "stable",
                versionSource = "tag_name",
                assetNameRegex = "(?i)^app\\.revanced\\.android\\.gms-\\d+-signed\\.apk$",
                appVersionRegex = "v?(\\d+\\.\\d+(?:\\.\\d+)+)",
                versionRegex = "v?(\\d+\\.\\d+(?:\\.\\d+)+)",
                category = "System & Core",
                group = "MICROG",
                description = "Official stable ReVanced GmsCore (MicroG) for ReVanced, RVX Anddea, ReSeam, and Google Photos non-root apps.",
                iconCode = "MG",
                isMicroG = true,
                apkFilterKeyword = "signed",
                featured = true
            ),
            CatalogEntryDto(
                id = "morphe-youtube",
                name = "YouTube (Morphe)",
                packageName = "app.morphe.android.youtube",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_morphe_com\\.google\\.android\\.youtube_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "YouTube (Morphe build) from vanced.to with ad-free playback, SponsorBlock, and background play. Requires MicroG-RE v8+.",
                iconCode = "YT",
                requiresMicroG = true,
                microGId = "vancedto-microg-re",
                apkFilterKeyword = "com.google.android.youtube_",
                featured = true
            ),
            CatalogEntryDto(
                id = "morphe-youtube-music",
                name = "YouTube Music (Morphe)",
                packageName = "app.morphe.android.apps.youtube.music",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_morphe_com\\.google\\.android\\.apps\\.youtube\\.music_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Music & Audio",
                group = "YOUTUBE",
                description = "YouTube Music (Morphe build) from vanced.to with ad-free listening and background playback. Requires MicroG-RE v8+.",
                iconCode = "YM",
                requiresMicroG = true,
                microGId = "vancedto-microg-re",
                apkFilterKeyword = "com.google.android.apps.youtube.music_",
                featured = true
            ),
            CatalogEntryDto(
                id = "revanced-youtube",
                name = "YouTube (ReVanced)",
                packageName = "app.revanced.android.youtube",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_(?:revanced-r|revanced)_com\\.google\\.android\\.youtube_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "YouTube ReVanced build from vanced.to with SponsorBlock, Return YouTube Dislike, and GmsCore sign-in.",
                iconCode = "YR",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "com.google.android.youtube_",
                featured = true
            ),
            CatalogEntryDto(
                id = "revanced-youtube-music",
                name = "YouTube Music (ReVanced)",
                packageName = "app.revanced.android.apps.youtube.music",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_(?:revanced-r|revanced)_com\\.google\\.android\\.apps\\.youtube\\.music_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Music & Audio",
                group = "YOUTUBE",
                description = "YouTube Music ReVanced build from vanced.to for ad-free streaming and background audio with GmsCore.",
                iconCode = "MR",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "com.google.android.apps.youtube.music_",
                featured = false
            ),
            CatalogEntryDto(
                id = "anddea-youtube",
                name = "YouTube (RVX Anddea)",
                packageName = "anddea.youtube",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_anddea_com\\.google\\.android\\.youtube_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "YouTube RVX (Anddea patches) with granular UI, player, and Shorts customization. Installs side-by-side.",
                iconCode = "YA",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "anddea",
                featured = false
            ),
            CatalogEntryDto(
                id = "anddea-youtube-music",
                name = "YouTube Music (RVX Anddea)",
                packageName = "anddea.youtube.music",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_anddea_com\\.google\\.android\\.apps\\.youtube\\.music_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Music & Audio",
                group = "YOUTUBE",
                description = "YouTube Music RVX (Anddea patches) with custom audio, lyrics, and theme options.",
                iconCode = "MA",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "anddea",
                featured = false
            ),
            CatalogEntryDto(
                id = "reseam-youtube",
                name = "YouTube (ReSeam)",
                packageName = "app.reseam.android.youtube",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_reseam_com\\.google\\.android\\.youtube_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "YouTube (ReSeam patches) from vanced.to with modern patchset and separate package name.",
                iconCode = "YS",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "reseam",
                featured = false
            ),
            CatalogEntryDto(
                id = "reseam-youtube-music",
                name = "YouTube Music (ReSeam)",
                packageName = "app.reseam.android.apps.youtube.music",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_reseam_com\\.google\\.android\\.apps\\.youtube\\.music_.*\\.apk$",
                appVersionRegex = PATCHED_APP_REGEX,
                versionRegex = PATCHED_APP_REGEX,
                category = "Music & Audio",
                group = "YOUTUBE",
                description = "YouTube Music (ReSeam patches) from vanced.to with ad-free audio streaming.",
                iconCode = "MS",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "reseam",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-smarttube",
                name = "SmartTube (Android TV)",
                packageName = "org.smarttube.stable",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_smarttube_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "Ad-free open-source YouTube player tailored for Android TV and Google TV boxes.",
                iconCode = "ST",
                requiresMicroG = false,
                apkFilterKeyword = "smarttube",
                featured = false
            ),
            CatalogEntryDto(
                id = "morphe-reddit",
                name = "Reddit (Morphe)",
                packageName = "com.reddit.frontpage",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_morphe_com\\.reddit\\.frontpage_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Social & Media",
                group = "YOUTUBE",
                description = "Patched Reddit client (Morphe) with promoted posts and feed ads removed.",
                iconCode = "RD",
                requiresMicroG = false,
                apkFilterKeyword = "reddit",
                featured = false
            ),
            CatalogEntryDto(
                id = "reseam-instagram-clone",
                name = "Instagram Clone (ReSeam)",
                packageName = "com.instagram.android.clone",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_reseam_com\\.instagram\\.android_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Social & Media",
                group = "YOUTUBE",
                description = "Patched Instagram clone (ReSeam) with ad removal and privacy controls. Installs alongside official Instagram.",
                iconCode = "IC",
                requiresMicroG = false,
                apkFilterKeyword = "instagram.android",
                featured = false
            ),
            CatalogEntryDto(
                id = "piko-instagram",
                name = "Instagram (Piko)",
                packageName = "com.instagram.android",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_piko_com\\.instagram\\.android_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Social & Media",
                group = "YOUTUBE",
                description = "Patched Instagram (Piko) from vanced.to with sponsored post blocking and distraction-free options.",
                iconCode = "IG",
                requiresMicroG = false,
                apkFilterKeyword = "piko_com.instagram",
                featured = false
            ),
            CatalogEntryDto(
                id = "reseam-threads",
                name = "Threads (ReSeam)",
                packageName = "com.instagram.barcelona",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_reseam_com\\.instagram\\.barcelona_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Social & Media",
                group = "YOUTUBE",
                description = "Patched Threads app (ReSeam) from vanced.to without sponsored feed posts.",
                iconCode = "TH",
                requiresMicroG = false,
                apkFilterKeyword = "barcelona",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-twitter",
                name = "X / Twitter (ReSeam)",
                packageName = "com.twitter.android",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_(?:reseam|piko)_com\\.twitter\\.android_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Social & Media",
                group = "YOUTUBE",
                description = "Patched X / Twitter client from vanced.to with promoted tweets and tracking removed.",
                iconCode = "XT",
                requiresMicroG = false,
                apkFilterKeyword = "twitter.android",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-tiktok",
                name = "TikTok (vanced.to)",
                packageName = "com.zhiliaoapp.musically",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_(?:icysymmetra|reseam)_com\\.zhiliaoapp\\.musically_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Social & Media",
                group = "YOUTUBE",
                description = "Patched TikTok from vanced.to with ad blocking, watermark-free downloads, and playback controls.",
                iconCode = "TT",
                requiresMicroG = false,
                apkFilterKeyword = "musically",
                featured = false
            ),
            CatalogEntryDto(
                id = "reseam-twitch",
                name = "Twitch (ReSeam)",
                packageName = "tv.twitch.android.app",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_reseam_tv\\.twitch\\.android\\.app_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "Patched Twitch client (ReSeam) with pre-roll and mid-roll stream ads blocked.",
                iconCode = "TW",
                requiresMicroG = false,
                apkFilterKeyword = "twitch",
                featured = false
            ),
            CatalogEntryDto(
                id = "reseam-messenger",
                name = "Messenger (ReSeam)",
                packageName = "com.facebook.orca",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_reseam_com\\.facebook\\.orca_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Messaging",
                group = "YOUTUBE",
                description = "Patched Messenger (ReSeam) from vanced.to with sponsored inbox items and ad sections removed.",
                iconCode = "FM",
                requiresMicroG = false,
                apkFilterKeyword = "facebook.orca",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-google-photos",
                name = "Google Photos (ReVanced)",
                packageName = "app.revanced.android.photos",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_vanced_google_photos_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Media & Video",
                group = "YOUTUBE",
                description = "Patched Google Photos build from vanced.to with GmsCore backup support.",
                iconCode = "GP",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "google_photos",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-discord",
                name = "Discord (vanced.to)",
                packageName = "com.discord",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_venusisjaded_com\\.discord_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Messaging",
                group = "YOUTUBE",
                description = "Patched Discord stable build from vanced.to with Nitro customization tweaks and privacy patches.",
                iconCode = "DC",
                requiresMicroG = false,
                apkFilterKeyword = "discord",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-maps",
                name = "Maps (Ungoogled)",
                packageName = "org.ungoogled.android.apps.maps",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_bearinmindcat_com\\.google\\.android\\.apps\\.maps_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Tools & Utilities",
                group = "YOUTUBE",
                description = "Ungoogled patched Maps client that installs separately without conflicting with stock Maps.",
                iconCode = "MP",
                requiresMicroG = false,
                apkFilterKeyword = "maps",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-solid-explorer",
                name = "Solid Explorer (vanced.to)",
                packageName = "pl.solidexplorer2",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_bholeykabhakt_pl\\.solidexplorer2_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Tools & Utilities",
                group = "YOUTUBE",
                description = "Patched Solid Explorer dual-pane file manager build from vanced.to.",
                iconCode = "SE",
                requiresMicroG = false,
                apkFilterKeyword = "solidexplorer2",
                featured = false
            ),
            CatalogEntryDto(
                id = "vancedto-firefox",
                name = "Firefox (vanced.to)",
                packageName = "org.mozilla.firefox",
                githubRepo = "vancedto/vanced.to",
                repo = "vancedto/vanced.to",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i)^vanced\\.to_heval99_org\\.mozilla\\.firefox_.*\\.apk$",
                appVersionRegex = FLEX_PATCHED_APP_REGEX,
                versionRegex = FLEX_PATCHED_APP_REGEX,
                category = "Browsers",
                group = "YOUTUBE",
                description = "Patched Firefox stable build from vanced.to with telemetry and privacy enhancements.",
                iconCode = "FF",
                requiresMicroG = false,
                apkFilterKeyword = "firefox",
                featured = false
            ),
            CatalogEntryDto(
                id = "newpipe",
                name = "NewPipe",
                packageName = "org.schabi.newpipe",
                githubRepo = "TeamNewPipe/NewPipe",
                repo = "TeamNewPipe/NewPipe",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*newpipe.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Media & Video",
                group = "ESSENTIALS",
                description = "Lightweight privacy-friendly streaming client for YouTube, SoundCloud and PeerTube.",
                iconCode = "NP",
                featured = true
            ),
            CatalogEntryDto(
                id = "fdroid",
                name = "F-Droid",
                packageName = "org.fdroid.fdroid",
                githubRepo = "f-droid/fdroidclient",
                repo = "f-droid/fdroidclient",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*f-?droid.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Tools & Utilities",
                group = "ESSENTIALS",
                description = "Classic installable catalogue of Free and Open Source Android applications.",
                iconCode = "FD",
                featured = false
            ),
            CatalogEntryDto(
                id = "droidify",
                name = "Droid-ify",
                packageName = "com.looker.droidify",
                githubRepo = "Droid-ify/client",
                repo = "Droid-ify/client",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*droid-?ify.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Tools & Utilities",
                group = "ESSENTIALS",
                description = "Fast, clean Material 3 F-Droid client with multi-repository support.",
                iconCode = "DF",
                featured = true
            ),
            CatalogEntryDto(
                id = "obtainium",
                name = "Obtainium",
                packageName = "dev.imranr.obtainium",
                githubRepo = "ImranR98/Obtainium",
                repo = "ImranR98/Obtainium",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*obtainium.*\\.apk$|(?i).*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Tools & Utilities",
                group = "ESSENTIALS",
                description = "Track and install Android app updates directly from GitHub, GitLab and Codeberg.",
                iconCode = "OB",
                featured = false
            ),
            CatalogEntryDto(
                id = "aegis",
                name = "Aegis Authenticator",
                packageName = "com.beemdevelopment.aegis",
                githubRepo = "beemdevelopment/Aegis",
                repo = "beemdevelopment/Aegis",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*aegis.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Privacy & Security",
                group = "ESSENTIALS",
                description = "Free, secure and open-source 2FA vault with encrypted backups.",
                iconCode = "AE",
                featured = false
            ),
            CatalogEntryDto(
                id = "bitwarden",
                name = "Bitwarden",
                packageName = "com.x8bit.bitwarden",
                githubRepo = "bitwarden/android",
                repo = "bitwarden/android",
                channel = "stable",
                versionSource = "release_name",
                assetNameRegex = "(?i).*bitwarden.*\\.apk$",
                appVersionRegex = "v?(\\d{4}\\.\\d+\\.\\d+|\\d+\\.\\d+(?:\\.\\d+)*)",
                versionRegex = "v?(\\d{4}\\.\\d+\\.\\d+|\\d+\\.\\d+(?:\\.\\d+)*)",
                category = "Privacy & Security",
                group = "ESSENTIALS",
                description = "Open-source end-to-end encrypted password and passkey manager.",
                iconCode = "BW",
                featured = true
            ),
            CatalogEntryDto(
                id = "brave",
                name = "Brave",
                packageName = "com.brave.browser",
                githubRepo = "brave/brave-browser",
                repo = "brave/brave-browser",
                channel = "stable",
                versionSource = "release_name",
                assetNameRegex = "(?i)^brave(?:mono)?(?:arm64|arm|x86|x64|universal)[^/]*\\.apk$",
                appVersionRegex = "(?i)(?<!\\d\\.)(?:release\\s+|brave\\s+)?v?(1\\.\\d+\\.\\d+)(?!\\.\\d)",
                versionRegex = "(?i)(?<!\\d\\.)(?:release\\s+|brave\\s+)?v?(1\\.\\d+\\.\\d+)(?!\\.\\d)",
                category = "Browsers",
                group = "ESSENTIALS",
                description = "Fast private browser with built-in ad, tracker and script blocking.",
                iconCode = "BR",
                featured = false
            ),
            CatalogEntryDto(
                id = "termux",
                name = "Termux",
                packageName = "com.termux",
                githubRepo = "termux/termux-app",
                repo = "termux/termux-app",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*termux-app.*github.*\\.apk$|(?i).*termux.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Tools & Utilities",
                group = "ESSENTIALS",
                description = "Terminal emulator and Linux package environment for Android.",
                iconCode = "TX",
                featured = false
            ),
            CatalogEntryDto(
                id = "vlc",
                name = "VLC",
                packageName = "org.videolan.vlc",
                githubRepo = "videolan/vlc-android",
                repo = "videolan/vlc-android",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*vlc.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Media & Video",
                group = "ESSENTIALS",
                description = "Open-source media player supporting nearly every audio and video format.",
                iconCode = "VL",
                featured = false
            ),
            CatalogEntryDto(
                id = "libretube",
                name = "LibreTube",
                packageName = "com.github.libretube",
                githubRepo = "libre-tube/LibreTube",
                repo = "libre-tube/LibreTube",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*libretube.*\\.apk$|(?i).*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Media & Video",
                group = "ESSENTIALS",
                description = "Privacy-focused YouTube frontend powered by Piped instances.",
                iconCode = "LT",
                featured = false
            ),
            CatalogEntryDto(
                id = "seal",
                name = "Seal",
                packageName = "com.junkfood.seal",
                githubRepo = "JunkFood02/Seal",
                repo = "JunkFood02/Seal",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*seal.*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Media & Video",
                group = "ESSENTIALS",
                description = "Open-source video and audio downloader powered by yt-dlp.",
                iconCode = "SL",
                featured = true
            ),
            CatalogEntryDto(
                id = "telegram-foss",
                name = "Telegram FOSS",
                packageName = "org.telegram.messenger",
                githubRepo = "Telegram-FOSS-Team/Telegram-FOSS",
                repo = "Telegram-FOSS-Team/Telegram-FOSS",
                channel = "stable",
                versionSource = "asset_name",
                assetNameRegex = "(?i).*telegram.*\\.apk$|(?i).*\\.apk$",
                appVersionRegex = SEMVER_REGEX,
                versionRegex = SEMVER_REGEX,
                category = "Privacy & Security",
                group = "ESSENTIALS",
                description = "Reproducible FOSS Telegram client free from proprietary blobs and trackers.",
                iconCode = "TG",
                featured = false
            )
        )
    }
}

@Immutable
data class RollbackReleaseOption(
    val tag: String,
    val buildTag: String? = null,
    val isPrerelease: Boolean = false,
    val publishedAt: String?,
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String?
)

@Immutable
data class CandidateApkAsset(
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String?
)

internal object MicroGSelector {
    const val VANCEDTO_MICROG_ID = "vancedto-microg-re"
    const val REVANCED_GMSCORE_ID = "revanced-gmscore"
    private val yearWeekRegex = Regex("""^(\d{4})-(\d{1,2})$""")

    fun sortReleasesNewestFirst(
        owner: String,
        repo: String,
        releases: List<GitHubReleaseDto>
    ): List<GitHubReleaseDto> {
        val isVancedTo = owner.equals("vancedto", ignoreCase = true) && repo.equals("vanced.to", ignoreCase = true)
        if (!isVancedTo || releases.size <= 1) return releases
        return releases.sortedWith { a, b ->
            val pubCmp = (b.publishedAt ?: "").compareTo(a.publishedAt ?: "")
            if (pubCmp != 0) return@sortedWith pubCmp
            val ma = yearWeekRegex.matchEntire(a.tagName.trim())
            val mb = yearWeekRegex.matchEntire(b.tagName.trim())
            if (ma != null && mb != null) {
                val ya = ma.groupValues[1].toIntOrNull() ?: 0
                val yb = mb.groupValues[1].toIntOrNull() ?: 0
                if (ya != yb) return@sortedWith yb.compareTo(ya)
                val wa = ma.groupValues[2].toIntOrNull() ?: 0
                val wb = mb.groupValues[2].toIntOrNull() ?: 0
                if (wa != wb) return@sortedWith wb.compareTo(wa)
            }
            0
        }
    }

    fun resolveActiveId(
        allCatalog: List<StoreAppItem>,
        pref: MicroGPreferenceEntity
    ): Pair<String, String> {
        val microGReItem = allCatalog.firstOrNull { it.entity.id == VANCEDTO_MICROG_ID }
        val gmsCoreItem = allCatalog.firstOrNull { it.entity.id == REVANCED_GMSCORE_ID }

        if (pref.selectionMode.equals("MANUAL", ignoreCase = true)) {
            if (pref.selectedMicroGId == REVANCED_GMSCORE_ID && gmsCoreItem != null) {
                val ver = gmsCoreItem.installedVersion?.let { VersionComparator.normalize(it) }
                val msg = if (!ver.isNullOrBlank()) {
                    "MicroG (GmsCore v$ver) selected manually"
                } else {
                    "MicroG (ReVanced GmsCore) selected manually"
                }
                return REVANCED_GMSCORE_ID to msg
            }
            if (microGReItem != null) {
                val ver = microGReItem.installedVersion?.let { VersionComparator.normalize(it) }
                val msg = if (!ver.isNullOrBlank()) {
                    "MicroG-RE (v$ver) selected manually"
                } else {
                    "MicroG-RE (v8+ Morphe) selected manually"
                }
                return VANCEDTO_MICROG_ID to msg
            }
        }

        val reInstalled = microGReItem?.installedVersion
        val gmsInstalled = gmsCoreItem?.installedVersion
        return when {
            !reInstalled.isNullOrBlank() && !gmsInstalled.isNullOrBlank() ->
                VANCEDTO_MICROG_ID to "Both MicroG-RE (v${VersionComparator.normalize(reInstalled)}) & GmsCore (v${VersionComparator.normalize(gmsInstalled)}) installed"
            !reInstalled.isNullOrBlank() ->
                VANCEDTO_MICROG_ID to "MicroG-RE (v${VersionComparator.normalize(reInstalled)}) installed for Morphe"
            !gmsInstalled.isNullOrBlank() ->
                VANCEDTO_MICROG_ID to "Old MicroG (v${VersionComparator.normalize(gmsInstalled)}) installed — Morphe needs MicroG-RE side-by-side"
            microGReItem?.hasActiveUpdate == true ->
                VANCEDTO_MICROG_ID to "Update available for MicroG-RE (vanced.to)"
            else ->
                VANCEDTO_MICROG_ID to "Auto-selects MicroG-RE for Morphe & GmsCore for ReVanced/RVX"
        }
    }
}

private fun sortReleasesNewestFirst(
    owner: String,
    repo: String,
    releases: List<GitHubReleaseDto>
): List<GitHubReleaseDto> = MicroGSelector.sortReleasesNewestFirst(owner, repo, releases)

internal object PackageAliasHelper {
    // Do NOT cross-alias app.morphe.android.gms and app.revanced.android.gms:
    // MicroG-RE v8+ installs side-by-side with old MicroG so Google accounts can migrate.
    private val aliasesByPackage: Map<String, List<String>> = mapOf(
        "dev.imranr.obtainium" to listOf("dev.imranr.obtainium.fdroid"),
        "org.telegram.messenger" to listOf("org.telegram.messenger.web")
    )

    fun aliasesFor(packageName: String): List<String> = aliasesByPackage[packageName].orEmpty()

    fun findInstalledAlias(context: Context, packageName: String): InstalledPackageInspection? {
        for (alias in aliasesFor(packageName)) {
            val info = PackageSignatureHelper.inspect(context, alias)
            if (info.isInstalled && !info.hasSystemConflict) {
                return info
            }
        }
        return null
    }
}
