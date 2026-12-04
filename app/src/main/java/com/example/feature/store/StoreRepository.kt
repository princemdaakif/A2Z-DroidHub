package com.example.feature.store

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.data.local.AppUpdateStateDao
import com.example.data.local.AppUpdateStateEntity
import com.example.data.local.CatalogAppEntity
import com.example.data.local.CatalogDao
import com.example.data.local.InstalledBuildRecordDao
import com.example.data.local.InstalledBuildRecordEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SavedUserAppDao
import com.example.data.local.SavedUserAppEntity
import com.example.data.local.UpdateCheckLogDao
import com.example.data.local.UpdateCheckLogEntity
import com.example.data.remote.CatalogEntryDto
import com.example.data.remote.GitHubApiService
import com.example.data.remote.GitHubReleaseDto
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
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
    val isVersionIgnored: Boolean = false
) {
    val hasActiveUpdate: Boolean
        get() = status == AppInstallStatus.UPDATE_AVAILABLE && !isMuted && !isVersionIgnored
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

@Singleton
class StoreRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDao: CatalogDao,
    private val savedUserAppDao: SavedUserAppDao,
    private val appUpdateStateDao: AppUpdateStateDao,
    private val installedBuildRecordDao: InstalledBuildRecordDao,
    private val updateCheckLogDao: UpdateCheckLogDao,
    private val gitHubApiService: GitHubApiService,
    private val onlineAppSearchRepository: OnlineAppSearchRepository,
    private val preferencesRepository: PreferencesRepository,
    private val moshi: Moshi
) {
    fun observeCatalog(): Flow<List<StoreAppItem>> =
        combine(
            catalogDao.observeAll(),
            appUpdateStateDao.observeAll(),
            installedBuildRecordDao.observeAll()
        ) { entities, states, buildRecords ->
            val byPkgState = states.associateBy { it.packageName }
            val byPkgBuild = buildRecords.associateBy { it.packageName }
            entities.map { entity ->
                mapToStoreApp(entity, byPkgState[entity.packageName], byPkgBuild[entity.packageName])
            }
        }

    fun observeSavedApps(): Flow<List<SavedUserAppItem>> =
        combine(savedUserAppDao.observeAll(), appUpdateStateDao.observeAll()) { list, states ->
            val byPkg = states.associateBy { it.packageName }
            list.map { entity -> mapToSavedApp(entity, byPkg[entity.packageName]) }
        }

    fun observeUpdateCheckLogs(): Flow<List<UpdateCheckLogEntity>> =
        updateCheckLogDao.observeAll()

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
        buildRecord: InstalledBuildRecordEntity? = null
    ): StoreAppItem {
        val inspection = PackageSignatureHelper.inspect(context, entity.packageName)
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
                isVersionIgnored = isIgnored
            )
        }

        if (!inspection.isInstalled || installed == null) {
            return StoreAppItem(
                entity = entity,
                installedVersion = null,
                installedVersionCode = 0L,
                installedBuildTag = null,
                installedBuildDate = null,
                status = AppInstallStatus.NOT_INSTALLED,
                isMuted = state?.muted ?: false,
                ignoredVersion = state?.ignoredVersion,
                isVersionIgnored = isIgnored
            )
        }

        val matchingBuildRecord = buildRecord?.takeIf { rec ->
            val recVer = VersionComparator.normalize(rec.installedAppVersion)
            val instVer = VersionComparator.normalize(installed)
            recVer.isBlank() || recVer.equals(instVer, ignoreCase = true) ||
                (rec.installedVersionCode > 0L && rec.installedVersionCode == inspection.versionCode)
        }

        val eval = VersionComparator.evaluate(
            installedRaw = installed,
            remoteRaw = entity.latestVersion,
            installedVersionCode = inspection.versionCode,
            remoteVersionCode = entity.remoteVersionCode,
            versionSourceUsed = entity.versionSourceUsed ?: entity.versionSource,
            installedBuildTag = matchingBuildRecord?.buildTag,
            remoteBuildTag = entity.remoteBuildTag
        )

        val status = when (eval.decision) {
            VersionDecision.UPDATE_AVAILABLE -> AppInstallStatus.UPDATE_AVAILABLE
            VersionDecision.UP_TO_DATE -> AppInstallStatus.INSTALLED
            VersionDecision.UNKNOWN -> AppInstallStatus.VERSION_UNKNOWN
        }

        return StoreAppItem(
            entity = entity,
            installedVersion = installed,
            installedVersionCode = inspection.versionCode,
            installedBuildTag = matchingBuildRecord?.buildTag,
            installedBuildDate = matchingBuildRecord?.buildDate?.takeIf { it.isNotBlank() },
            status = status,
            versionParseReason = eval.reason,
            isMuted = state?.muted ?: false,
            ignoredVersion = state?.ignoredVersion,
            isVersionIgnored = isIgnored
        )
    }

    private fun mapToSavedApp(entity: SavedUserAppEntity, state: AppUpdateStateEntity? = null): SavedUserAppItem {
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
        val status = when {
            inspection.hasSystemConflict -> AppInstallStatus.SYSTEM_CONFLICT
            !inspection.isInstalled || installed == null -> AppInstallStatus.NOT_INSTALLED
            else -> when (
                VersionComparator.evaluate(
                    installedRaw = installed,
                    remoteRaw = entity.latestVersion,
                    installedVersionCode = inspection.versionCode
                ).decision
            ) {
                VersionDecision.UPDATE_AVAILABLE -> AppInstallStatus.UPDATE_AVAILABLE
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
            CatalogAppEntity(
                id = dto.id,
                name = dto.name,
                packageName = dto.packageName,
                githubRepo = resolvedRepo,
                repo = resolvedRepo,
                channel = dto.channel.ifBlank { "stable" },
                versionSource = dto.versionSource.ifBlank { "release_tag" },
                versionRegex = dto.versionRegex,
                category = dto.category,
                group = dto.group,
                description = dto.description,
                iconCode = dto.iconCode,
                requiresMicroG = dto.requiresMicroG,
                isMicroG = dto.isMicroG,
                microGId = dto.microGId,
                apkFilterKeyword = dto.apkFilterKeyword,
                hiddenFromMainList = dto.hiddenFromMainList,
                isFavorite = prev?.isFavorite ?: false,
                latestVersion = prev?.latestVersion,
                remoteBuildTag = prev?.remoteBuildTag,
                remoteVersionCode = prev?.remoteVersionCode,
                isPrerelease = prev?.isPrerelease ?: false,
                versionSourceUsed = prev?.versionSourceUsed,
                releaseNotes = prev?.releaseNotes,
                apkDownloadUrl = prev?.apkDownloadUrl,
                apkFileName = prev?.apkFileName,
                apkSizeBytes = prev?.apkSizeBytes ?: 0L,
                expectedSha256 = prev?.expectedSha256,
                releasePublishedAt = prev?.releasePublishedAt,
                releaseHtmlUrl = prev?.releaseHtmlUrl,
                lastSyncedEpochMs = prev?.lastSyncedEpochMs ?: 0L,
                sourceUnavailable = prev?.sourceUnavailable ?: false
            )
        }
        catalogDao.upsertAll(merged)
    }

    suspend fun syncLatestReleases(forceAll: Boolean = false): Int = withContext(Dispatchers.IO) {
        ensureCatalogSeeded(forceRemote = forceAll)
        val apps = catalogDao.getAll()
        val now = System.currentTimeMillis()
        val cacheTtlMs = 20 * 60_000L

        coroutineScope {
            apps.map { app ->
                async {
                    if (!forceAll && app.latestVersion != null && !app.sourceUnavailable && (now - app.lastSyncedEpochMs) < cacheTtlMs) {
                        return@async app
                    }
                    syncSingleApp(app)
                }
            }.awaitAll()
        }

        recordUpdateCheckLogs()

        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val builds = installedBuildRecordDao.getAll().associateBy { it.packageName }
        val catalogUpdates = catalogDao.getAll()
            .filterNot { it.hiddenFromMainList }
            .map { mapToStoreApp(it, states[it.packageName], builds[it.packageName]) }
            .count { it.status == AppInstallStatus.UPDATE_AVAILABLE }

        val savedUpdates = syncSavedAppsUpdates()
        catalogUpdates + savedUpdates
    }

    suspend fun recordUpdateCheckLogs() = withContext(Dispatchers.IO) {
        val apps = catalogDao.getAll().filterNot { it.hiddenFromMainList }
        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val builds = installedBuildRecordDao.getAll().associateBy { it.packageName }
        val now = System.currentTimeMillis()

        val logs = apps.mapIndexed { idx, app ->
            val inspection = PackageSignatureHelper.inspect(context, app.packageName)
            val state = states[app.packageName]
            val buildRecord = builds[app.packageName]?.takeIf { rec ->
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

            if (inspection.hasSystemConflict) {
                return@mapIndexed UpdateCheckLogEntity(
                    appId = app.id,
                    appName = app.name,
                    packageName = app.packageName,
                    installedVersion = installedDisplay,
                    remoteVersion = remoteDisplay,
                    parsedValues = "installed=${inspection.versionName ?: "?"} (system=${inspection.isSystemApp}, google=${inspection.isGoogleSigned})",
                    sourceUsed = app.versionSourceUsed ?: app.versionSource,
                    channel = app.channel,
                    decision = "Skipped",
                    reason = inspection.systemConflictTitle ?: inspection.systemConflictReason ?: "System app conflict",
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
                    parsedValues = "remote=${app.latestVersion?.let { VersionComparator.parseVersion(it)?.summary() } ?: "none"}",
                    sourceUsed = app.versionSourceUsed ?: app.versionSource,
                    channel = app.channel,
                    decision = "Skipped",
                    reason = "Not installed on device",
                    checkedAtMs = now,
                    sortOrder = idx
                )
            }

            val eval = VersionComparator.evaluate(
                installedRaw = inspection.versionName,
                remoteRaw = app.latestVersion,
                installedVersionCode = inspection.versionCode,
                remoteVersionCode = app.remoteVersionCode,
                versionSourceUsed = app.versionSourceUsed ?: app.versionSource,
                installedBuildTag = buildRecord?.buildTag,
                remoteBuildTag = app.remoteBuildTag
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
                parsedValues = "installed=${eval.parsedInstalled} vs remote=${eval.parsedRemote}",
                sourceUsed = eval.sourceUsed,
                channel = app.channel + if (app.isPrerelease) " (prerelease)" else "",
                decision = decision,
                reason = reason,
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
        coroutineScope {
            saved.map { item ->
                async {
                    val refreshed = onlineAppSearchRepository.refreshSavedApp(item)
                    if (refreshed != item) {
                        savedUserAppDao.upsert(refreshed)
                    }
                    mapToSavedApp(refreshed)
                }
            }.awaitAll().count { it.status == AppInstallStatus.UPDATE_AVAILABLE }
        }
    }

    suspend fun syncSingleApp(app: CatalogAppEntity): CatalogAppEntity = withContext(Dispatchers.IO) {
        val repoSlug = app.effectiveRepo
        val parts = repoSlug.split("/")
        if (parts.size != 2) return@withContext app.copy(sourceUnavailable = true)
        val (owner, repo) = parts

        val updated = runCatching {
            val release = selectReleaseForChannel(owner, repo, app.channel, app.apkFilterKeyword)
                ?: throw IllegalStateException("No matching release found for $repoSlug")
            val bestApk = VersionComparator.selectBestApkAsset(
                assets = release.assets,
                keyword = app.apkFilterKeyword
            )
            val extracted = VersionComparator.extractVersionFromSource(
                release = release,
                bestAsset = bestApk,
                versionSource = app.versionSource,
                versionRegexPattern = app.versionRegex
            )
            val expectedSha = VersionComparator.extractSha256(release.body, bestApk?.name)

            app.copy(
                latestVersion = extracted.version ?: app.latestVersion,
                remoteBuildTag = extracted.buildTag.ifBlank { app.remoteBuildTag },
                remoteVersionCode = extracted.versionCode ?: app.remoteVersionCode,
                isPrerelease = release.prerelease,
                versionSourceUsed = extracted.sourceUsed,
                releaseNotes = release.body ?: app.releaseNotes,
                apkDownloadUrl = bestApk?.browserDownloadUrl ?: app.apkDownloadUrl,
                apkFileName = bestApk?.name ?: app.apkFileName,
                apkSizeBytes = bestApk?.size ?: app.apkSizeBytes,
                expectedSha256 = expectedSha ?: app.expectedSha256,
                releasePublishedAt = release.publishedAt ?: app.releasePublishedAt,
                releaseHtmlUrl = release.htmlUrl ?: "https://github.com/$repoSlug/releases",
                lastSyncedEpochMs = System.currentTimeMillis(),
                sourceUnavailable = bestApk == null && app.apkDownloadUrl.isNullOrBlank()
            )
        }.getOrElse {
            app.copy(
                lastSyncedEpochMs = System.currentTimeMillis(),
                sourceUnavailable = app.apkDownloadUrl.isNullOrBlank()
            )
        }

        catalogDao.upsert(updated)
        updated
    }

    private suspend fun selectReleaseForChannel(
        owner: String,
        repo: String,
        channel: String,
        apkKeyword: String?
    ): GitHubReleaseDto? {
        return when (channel.lowercase()) {
            "prerelease" -> {
                val recent = gitHubApiService.getRecentReleases(owner, repo, perPage = 10)
                    .filterNot { it.draft }
                val preOnly = recent.filter { it.prerelease }
                val pool = preOnly.ifEmpty { recent }
                pool.firstOrNull {
                    VersionComparator.selectBestApkAsset(it.assets, apkKeyword) != null
                } ?: pool.firstOrNull()
            }
            "both" -> {
                val recent = gitHubApiService.getRecentReleases(owner, repo, perPage = 10)
                    .filterNot { it.draft }
                recent.firstOrNull {
                    VersionComparator.selectBestApkAsset(it.assets, apkKeyword) != null
                } ?: recent.firstOrNull()
            }
            else -> {
                val latest = runCatching { gitHubApiService.getLatestRelease(owner, repo) }.getOrNull()
                if (latest != null && !latest.draft && !latest.prerelease &&
                    VersionComparator.selectBestApkAsset(latest.assets, apkKeyword) != null
                ) {
                    latest
                } else {
                    val recent = gitHubApiService.getRecentReleases(owner, repo, perPage = 10)
                        .filter { !it.draft && !it.prerelease }
                    recent.firstOrNull {
                        VersionComparator.selectBestApkAsset(it.assets, apkKeyword) != null
                    } ?: latest ?: recent.firstOrNull()
                }
            }
        }
    }

    suspend fun toggleFavorite(id: String, current: Boolean) = withContext(Dispatchers.IO) {
        catalogDao.setFavorite(id, !current)
    }

    suspend fun fetchOlderReleases(app: CatalogAppEntity): Result<List<RollbackReleaseOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parts = app.effectiveRepo.split("/")
                require(parts.size == 2) { "Invalid GitHub repo" }
                val releases = gitHubApiService.getRecentReleases(parts[0], parts[1], perPage = 10)
                    .filterNot { it.draft }
                    .let { list ->
                        when (app.channel.lowercase()) {
                            "stable" -> list.filterNot { it.prerelease }
                            "prerelease" -> list.filter { it.prerelease }.ifEmpty { list }
                            else -> list
                        }
                    }
                releases.mapNotNull { rel ->
                    val asset = VersionComparator.selectBestApkAsset(rel.assets, app.apkFilterKeyword)
                        ?: return@mapNotNull null
                    val extracted = VersionComparator.extractVersionFromSource(
                        release = rel,
                        bestAsset = asset,
                        versionSource = app.versionSource,
                        versionRegexPattern = app.versionRegex
                    )
                    RollbackReleaseOption(
                        tag = extracted.version ?: rel.tagName.ifBlank { rel.name ?: "Release" },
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
            val parts = app.effectiveRepo.split("/")
            if (parts.size != 2) return@withContext emptyList()
            runCatching {
                val release = selectReleaseForChannel(parts[0], parts[1], app.channel, app.apkFilterKeyword)
                    ?: return@runCatching emptyList()
                VersionComparator.rankApkAssets(release.assets, app.apkFilterKeyword).map { asset ->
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
        private const val SEMVER_REGEX = "v?(\\d+(?:\\.\\d+)+(?:-[A-Za-z0-9.]+)?)"
        private const val PATCHED_APP_REGEX = "v?(\\d+\\.\\d+(?:\\.\\d+)+)"

        val BUNDLED_CATALOG_FALLBACK: List<CatalogEntryDto> = listOf(
            CatalogEntryDto(
                id = "revanced-youtube",
                name = "ReVanced YouTube",
                packageName = "app.revanced.android.youtube",
                githubRepo = "j-hc/revanced-magisk-module",
                repo = "j-hc/revanced-magisk-module",
                channel = "stable",
                versionSource = "asset_name",
                versionRegex = PATCHED_APP_REGEX,
                category = "YOUTUBE",
                group = "YOUTUBE",
                description = "Community-built patched YouTube with ad-free playback, SponsorBlock and background play.",
                iconCode = "RY",
                requiresMicroG = true,
                microGId = "revanced-gmscore",
                apkFilterKeyword = "youtube-revanced"
            ),
            CatalogEntryDto(
                id = "morphe-youtube",
                name = "Morphe YouTube",
                packageName = "app.morphe.android.youtube",
                githubRepo = "MorpheApp/morphe-patches",
                repo = "MorpheApp/morphe-patches",
                channel = "stable",
                versionSource = "asset_name",
                versionRegex = PATCHED_APP_REGEX,
                category = "YOUTUBE",
                group = "YOUTUBE",
                description = "Community-built Morphe patched YouTube with background play and ad blocking.",
                iconCode = "MY",
                requiresMicroG = true,
                microGId = "morphe-microg-re",
                apkFilterKeyword = "youtube"
            ),
            CatalogEntryDto(
                id = "morphe-youtube-music",
                name = "Morphe YouTube Music",
                packageName = "app.morphe.android.apps.youtube.music",
                githubRepo = "MorpheApp/morphe-patches",
                repo = "MorpheApp/morphe-patches",
                channel = "stable",
                versionSource = "asset_name",
                versionRegex = PATCHED_APP_REGEX,
                category = "YOUTUBE",
                group = "YOUTUBE",
                description = "Community-built Morphe patched YouTube Music with background playback and ad blocking.",
                iconCode = "MM",
                requiresMicroG = true,
                microGId = "morphe-microg-re",
                apkFilterKeyword = "music"
            ),
            CatalogEntryDto(
                id = "microg-gmscore",
                name = "microG Services (GmsCore)",
                packageName = "com.google.android.gms",
                githubRepo = "microg/GmsCore",
                repo = "microg/GmsCore",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "MICROG",
                description = "Free re-implementation of Google Play Services for privacy-focused devices.",
                iconCode = "GS",
                isMicroG = true
            ),
            CatalogEntryDto(
                id = "revanced-gmscore",
                name = "ReVanced GmsCore (MicroG)",
                packageName = "app.revanced.android.gms",
                githubRepo = "ReVanced/GmsCore",
                repo = "ReVanced/GmsCore",
                channel = "both",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "MICROG",
                description = "Open-source MicroG compatibility layer required by non-root ReVanced YouTube.",
                iconCode = "MG",
                isMicroG = true
            ),
            CatalogEntryDto(
                id = "morphe-microg-re",
                name = "Morphe MicroG-RE",
                packageName = "app.morphe.android.gms",
                githubRepo = "MorpheApp/MicroG-RE",
                repo = "MorpheApp/MicroG-RE",
                channel = "both",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "MICROG",
                description = "Open-source MicroG-RE compatibility layer required by non-root Morphe YouTube.",
                iconCode = "MR",
                isMicroG = true
            ),
            CatalogEntryDto(
                id = "newpipe",
                name = "NewPipe",
                packageName = "org.schabi.newpipe",
                githubRepo = "TeamNewPipe/NewPipe",
                repo = "TeamNewPipe/NewPipe",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "MEDIA",
                group = "ESSENTIALS",
                description = "Lightweight privacy-friendly streaming client for YouTube, SoundCloud and PeerTube.",
                iconCode = "NP"
            ),
            CatalogEntryDto(
                id = "fdroid",
                name = "F-Droid",
                packageName = "org.fdroid.fdroid",
                githubRepo = "f-droid/fdroidclient",
                repo = "f-droid/fdroidclient",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "ESSENTIALS",
                description = "Classic installable catalogue of Free and Open Source Android applications.",
                iconCode = "FD"
            ),
            CatalogEntryDto(
                id = "droidify",
                name = "Droid-ify",
                packageName = "com.looker.droidify",
                githubRepo = "Droid-ify/client",
                repo = "Droid-ify/client",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "ESSENTIALS",
                description = "Fast, clean Material 3 F-Droid client with multi-repository support.",
                iconCode = "DF"
            ),
            CatalogEntryDto(
                id = "obtainium",
                name = "Obtainium",
                packageName = "dev.imranr.obtainium",
                githubRepo = "ImranR98/Obtainium",
                repo = "ImranR98/Obtainium",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "ESSENTIALS",
                description = "Track and install Android app updates directly from GitHub, GitLab and Codeberg.",
                iconCode = "OB"
            ),
            CatalogEntryDto(
                id = "aegis",
                name = "Aegis Authenticator",
                packageName = "com.beemdevelopment.aegis",
                githubRepo = "beemdevelopment/Aegis",
                repo = "beemdevelopment/Aegis",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "PRIVACY",
                group = "ESSENTIALS",
                description = "Free, secure and open-source 2FA vault with encrypted backups.",
                iconCode = "AE"
            ),
            CatalogEntryDto(
                id = "bitwarden",
                name = "Bitwarden",
                packageName = "com.x8bit.bitwarden",
                githubRepo = "bitwarden/android",
                repo = "bitwarden/android",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "PRIVACY",
                group = "ESSENTIALS",
                description = "Open-source end-to-end encrypted password and passkey manager.",
                iconCode = "BW"
            ),
            CatalogEntryDto(
                id = "brave",
                name = "Brave",
                packageName = "com.brave.browser",
                githubRepo = "brave/brave-browser",
                repo = "brave/brave-browser",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "PRIVACY",
                group = "ESSENTIALS",
                description = "Fast private browser with built-in ad, tracker and script blocking.",
                iconCode = "BR"
            ),
            CatalogEntryDto(
                id = "termux",
                name = "Termux",
                packageName = "com.termux",
                githubRepo = "termux/termux-app",
                repo = "termux/termux-app",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "TOOLS",
                group = "ESSENTIALS",
                description = "Terminal emulator and Linux package environment for Android.",
                iconCode = "TX"
            ),
            CatalogEntryDto(
                id = "vlc",
                name = "VLC",
                packageName = "org.videolan.vlc",
                githubRepo = "videolan/vlc-android",
                repo = "videolan/vlc-android",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "MEDIA",
                group = "ESSENTIALS",
                description = "Open-source media player supporting nearly every audio and video format.",
                iconCode = "VL"
            ),
            CatalogEntryDto(
                id = "libretube",
                name = "LibreTube",
                packageName = "com.github.libretube",
                githubRepo = "libre-tube/LibreTube",
                repo = "libre-tube/LibreTube",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "MEDIA",
                group = "ESSENTIALS",
                description = "Privacy-focused YouTube frontend powered by Piped instances.",
                iconCode = "LT"
            ),
            CatalogEntryDto(
                id = "seal",
                name = "Seal",
                packageName = "com.junkfood.seal",
                githubRepo = "JunkFood02/Seal",
                repo = "JunkFood02/Seal",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "MEDIA",
                group = "ESSENTIALS",
                description = "Open-source video and audio downloader powered by yt-dlp.",
                iconCode = "SL"
            ),
            CatalogEntryDto(
                id = "telegram-foss",
                name = "Telegram FOSS",
                packageName = "org.telegram.messenger",
                githubRepo = "Telegram-FOSS-Team/Telegram-FOSS",
                repo = "Telegram-FOSS-Team/Telegram-FOSS",
                channel = "stable",
                versionSource = "release_tag",
                versionRegex = SEMVER_REGEX,
                category = "PRIVACY",
                group = "ESSENTIALS",
                description = "Reproducible FOSS Telegram client free from proprietary blobs and trackers.",
                iconCode = "TG"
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
