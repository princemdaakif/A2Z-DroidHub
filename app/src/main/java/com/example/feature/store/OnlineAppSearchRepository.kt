package com.example.feature.store

import android.os.Build
import android.util.JsonReader
import android.util.JsonToken
import androidx.compose.runtime.Immutable
import com.example.data.local.FDroidAppDao
import com.example.data.local.FDroidAppEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SavedUserAppEntity
import com.example.data.remote.GitHubApiService
import com.example.data.remote.GitHubAssetDto
import com.example.data.remote.GitHubReleaseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.HttpException
import com.example.core.network.InMemoryLruCache
import com.example.core.network.SourceCircuitBreaker
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

enum class AppSource(val label: String) {
    GITHUB("GitHub"),
    FDROID("F-Droid"),
    IZZYONDROID("IzzyOnDroid")
}

@Immutable
data class OnlineSearchAppResult(
    val id: String,
    val source: AppSource,
    val name: String,
    val packageName: String,
    val repoOrPkg: String,
    val description: String,
    val iconUrl: String?,
    val latestVersion: String,
    val versionCode: Long = 0L,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val stars: Int = 0,
    val categories: List<String> = emptyList(),
    val license: String = "",
    val sourceUrl: String = "",
    val screenshots: List<String> = emptyList(),
    val releaseNotes: String = ""
)

@Immutable
data class OnlineSearchResponse(
    val results: List<OnlineSearchAppResult> = emptyList(),
    val gitHubRateLimited: Boolean = false,
    val errorMessage: String? = null,
    val fromCache: Boolean = false
)

@Singleton
class OnlineAppSearchRepository @Inject constructor(
    private val gitHubApiService: GitHubApiService,
    private val okHttpClient: OkHttpClient,
    private val fdroidAppDao: FDroidAppDao,
    private val preferencesRepository: PreferencesRepository
) {
    private val searchCache = InMemoryLruCache<String, OnlineSearchResponse>(
        maxEntries = 128,
        defaultTtlMs = CACHE_TTL_MS
    )
    private val sourceBreaker = SourceCircuitBreaker(
        failureThreshold = 3,
        baseCooldownMs = 30_000L,
        maxCooldownMs = 5 * 60_000L
    )
    private val fdroidSyncMutex = Mutex()
    private val izzySyncMutex = Mutex()

    suspend fun searchOnline(rawQuery: String, forceRefresh: Boolean = false): OnlineSearchResponse =
        withContext(Dispatchers.IO) {
            val trimmedRaw = rawQuery.trim()
            val normalized = trimmedRaw.lowercase()
            if (normalized.length < 2) return@withContext OnlineSearchResponse()

            if (!forceRefresh) {
                searchCache.get(normalized)?.let { cached ->
                    return@withContext cached.copy(fromCache = true)
                }
            }

            coroutineScope {
                val gitHubDeferred = async {
                    if (sourceBreaker.isOpen("github")) {
                        val rem = sourceBreaker.remainingCooldownSec("github")
                        GitHubSearchOutcome(emptyList(), rateLimited = false, error = "GitHub source unavailable (${rem}s cooldown)")
                    } else {
                        searchGitHubReposWithApk(trimmedRaw)
                    }
                }
                val fdroidDeferred = async {
                    if (sourceBreaker.isOpen("fdroid")) {
                        val rem = sourceBreaker.remainingCooldownSec("fdroid")
                        Pair(emptyList<OnlineSearchAppResult>(), "F-Droid source unavailable (${rem}s cooldown)")
                    } else {
                        searchFDroidAndIzzy(normalized)
                    }
                }

                val (ghResults, ghRateLimited, ghError) = gitHubDeferred.await()
                val (fdResults, fdError) = fdroidDeferred.await()

                if (ghError == null && !ghRateLimited) {
                    sourceBreaker.recordSuccess("github")
                } else if (!sourceBreaker.isOpen("github")) {
                    sourceBreaker.recordFailure("github", ghError ?: "rate limited")
                }
                if (fdError == null) {
                    sourceBreaker.recordSuccess("fdroid")
                } else if (!sourceBreaker.isOpen("fdroid")) {
                    sourceBreaker.recordFailure("fdroid", fdError)
                }

                val merged = mergeAndRank(ghResults, fdResults, normalized)
                val combinedError = when {
                    merged.isNotEmpty() -> null
                    ghRateLimited && fdError != null ->
                        "GitHub rate limit reached and F-Droid index could not load. Add a personal GitHub token in Settings or retry."
                    ghRateLimited -> null
                    ghError?.contains("timed out", ignoreCase = true) == true ||
                        fdError?.contains("timed out", ignoreCase = true) == true ->
                        "Request timed out — check your network connection and tap Retry."
                    ghError != null && fdError != null ->
                        "Source unavailable (GitHub & F-Droid). Check connection or wait a moment and tap Retry."
                    else -> null
                }

                val response = OnlineSearchResponse(
                    results = merged,
                    gitHubRateLimited = ghRateLimited,
                    errorMessage = combinedError,
                    fromCache = false
                )

                if (combinedError == null) {
                    searchCache.put(normalized, response)
                }
                response
            }
        }

    suspend fun browseTopFossApps(limit: Int = 50): List<OnlineSearchAppResult> = withContext(Dispatchers.IO) {
        coroutineScope {
            async { ensureIzzyIndexFresh(force = false) }
            async { ensureFDroidIndexFresh(force = false) }
        }
        runCatching { fdroidAppDao.getTopApps(limit) }
            .getOrDefault(emptyList())
            .map { it.toOnlineSearchResult() }
    }

    suspend fun getCachedTopFossAppsPaged(limit: Int = 30, offset: Int = 0): List<OnlineSearchAppResult> =
        withContext(Dispatchers.IO) {
            runCatching { fdroidAppDao.getPaged(limit = limit, offset = offset) }
                .getOrDefault(emptyList())
                .map { it.toOnlineSearchResult() }
        }

    suspend fun browseTopFossAppsPaged(limit: Int = 30, offset: Int = 0): List<OnlineSearchAppResult> =
        withContext(Dispatchers.IO) {
            if (offset == 0) {
                coroutineScope {
                    async { ensureIzzyIndexFresh(force = false) }
                    async { ensureFDroidIndexFresh(force = false) }
                }
            }
            runCatching { fdroidAppDao.getPaged(limit = limit, offset = offset) }
                .getOrDefault(emptyList())
                .map { it.toOnlineSearchResult() }
        }

    suspend fun browseFossCategory(category: String, limit: Int = 50): List<OnlineSearchAppResult> =
        withContext(Dispatchers.IO) {
            val mappedKeywords = mapPlayCategoryToFossKeywords(category)
            val all = mutableListOf<FDroidAppEntity>()
            mappedKeywords.forEach { kw ->
                all += runCatching { fdroidAppDao.getByCategory(kw, limit) }.getOrDefault(emptyList())
            }
            all.distinctBy { it.packageName }
                .take(limit)
                .map { it.toOnlineSearchResult() }
        }

    suspend fun syncAllRepoIndexes(force: Boolean = false) = withContext(Dispatchers.IO) {
        coroutineScope {
            val fd = async { ensureFDroidIndexFresh(force = force) }
            val iz = async { ensureIzzyIndexFresh(force = force) }
            fd.await()
            iz.await()
        }
    }

    suspend fun findIndexedAppById(id: String): OnlineSearchAppResult? = withContext(Dispatchers.IO) {
        when {
            id.startsWith("fd:") -> {
                val pkg = id.removePrefix("fd:")
                fdroidAppDao.getByPackage(pkg)?.toOnlineSearchResult()
                    ?: resolveFDroidPackageViaApi(pkg, pkg.substringAfterLast('.'), pkg, null)
            }
            id.startsWith("iz:") -> {
                val pkg = id.removePrefix("iz:")
                fdroidAppDao.getByPackage(pkg)?.toOnlineSearchResult()
            }
            id.startsWith("gh:") -> {
                val slug = id.removePrefix("gh:")
                parseGitHubRepoSlug(slug)?.let { (owner, repo) ->
                    runCatching { resolveDirectGitHubRepo(owner, repo) }.getOrNull()
                }
            }
            else -> null
        }
    }

    suspend fun resolveDirectGitHubRepoPublic(
        owner: String,
        repoName: String,
        targetPackageName: String = "",
        displayName: String? = null,
        description: String? = null
    ): OnlineSearchAppResult? = withContext(Dispatchers.IO) {
        runCatching {
            resolveDirectGitHubRepo(
                owner = owner,
                repoName = repoName,
                displayName = displayName,
                description = description,
                targetPackageName = targetPackageName
            )
        }.getOrNull()
    }

    suspend fun resolveFDroidPackagePublic(
        pkg: String,
        fallbackName: String = pkg.substringAfterLast('.')
    ): OnlineSearchAppResult? = withContext(Dispatchers.IO) {
        fdroidAppDao.getByPackage(pkg)?.toOnlineSearchResult()
            ?: resolveFDroidPackageViaApi(
                pkg = pkg,
                fallbackName = fallbackName,
                fallbackSummary = pkg,
                fallbackIcon = null
            )
    }

    suspend fun findIndexedAppsByPackages(packageNames: List<String>): List<OnlineSearchAppResult> =
        withContext(Dispatchers.IO) {
            if (packageNames.isEmpty()) return@withContext emptyList()
            val results = mutableListOf<OnlineSearchAppResult>()
            packageNames.distinct().chunked(400).forEach { chunk ->
                val rows = runCatching { fdroidAppDao.getByPackages(chunk) }.getOrDefault(emptyList())
                rows.forEach { results += it.toOnlineSearchResult() }
            }
            // Prefer IzzyOnDroid or F-Droid entries with screenshots/icon and higher versionCode per package
            results.groupBy { it.packageName }.values.mapNotNull { group ->
                group.maxWithOrNull(
                    compareBy<OnlineSearchAppResult> { it.versionCode }
                        .thenBy { if (it.screenshots.isNotEmpty()) 1 else 0 }
                        .thenBy { if (!it.iconUrl.isNullOrBlank()) 1 else 0 }
                        .thenBy { if (it.source == AppSource.FDROID) 1 else 0 }
                )
            }
        }

    suspend fun fetchReadmeScreenshots(owner: String, repo: String): List<String> =
        withContext(Dispatchers.IO) {
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            if (cleanOwner.isBlank() || cleanRepo.isBlank()) return@withContext emptyList()
            val urls = listOf(
                "https://api.github.com/repos/$cleanOwner/$cleanRepo/readme" to "application/vnd.github.raw+json",
                "https://raw.githubusercontent.com/$cleanOwner/$cleanRepo/HEAD/README.md" to "text/plain"
            )
            for ((url, accept) in urls) {
                val md = runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "A2Z-DroidHub-Android")
                        .header("Accept", accept)
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
                    }
                }.getOrDefault("")
                if (md.isNotBlank()) {
                    val shots = ReleaseChannelFilter.extractReadmeScreenshots(
                        markdown = md,
                        owner = cleanOwner,
                        repo = cleanRepo,
                        maxCount = 8
                    )
                    if (shots.isNotEmpty()) return@withContext shots
                }
            }
            emptyList()
        }

    private data class GitHubSearchOutcome(
        val items: List<OnlineSearchAppResult>,
        val rateLimited: Boolean,
        val error: String?
    )

    private suspend fun searchGitHubReposWithApk(rawQuery: String): GitHubSearchOutcome {
        // 1. Direct owner/repo or https://github.com/owner/repo resolution first (bypass search rate limits)
        parseGitHubRepoSlug(rawQuery)?.let { (owner, repoName) ->
            val direct = resolveDirectGitHubRepo(owner, repoName)
            if (direct != null) {
                return GitHubSearchOutcome(listOf(direct), rateLimited = false, error = null)
            }
        }

        // 2. General GitHub repository search
        return try {
            val searchResp = gitHubApiService.searchRepositories(
                query = "$rawQuery android",
                sort = "stars",
                order = "desc",
                perPage = 10
            )
            var hitRateLimit = false
            val resolved = coroutineScope {
                searchResp.items.take(8).map { repo ->
                    async {
                        val parts = repo.fullName.split("/")
                        if (parts.size != 2) return@async null
                        resolveDirectGitHubRepo(
                            owner = parts[0],
                            repoName = parts[1],
                            displayName = repo.name,
                            description = repo.description,
                            avatarUrl = repo.owner?.avatarUrl,
                            stars = repo.stars,
                            onRateLimited = { hitRateLimit = true }
                        )
                    }
                }.awaitAll().filterNotNull()
            }
            GitHubSearchOutcome(resolved, hitRateLimit, null)
        } catch (he: HttpException) {
            if (he.code() == 403 || he.code() == 429) {
                GitHubSearchOutcome(emptyList(), rateLimited = true, error = "GitHub rate limit reached")
            } else {
                GitHubSearchOutcome(emptyList(), rateLimited = false, error = "GitHub HTTP ${he.code()}")
            }
        } catch (e: Exception) {
            GitHubSearchOutcome(emptyList(), rateLimited = false, error = e.localizedMessage ?: "GitHub unavailable")
        }
    }

    private suspend fun resolveDirectGitHubRepo(
        owner: String,
        repoName: String,
        displayName: String? = null,
        description: String? = null,
        avatarUrl: String? = null,
        stars: Int = 0,
        allowBetaDev: Boolean = false,
        targetPackageName: String = "",
        onRateLimited: (() -> Unit)? = null
    ): OnlineSearchAppResult? {
        val fullName = "$owner/$repoName"
        val effectivePkg = targetPackageName.ifBlank { "github.${owner.lowercase()}.${repoName.lowercase()}" }

        fun pickAllowedAsset(rel: GitHubReleaseDto): GitHubAssetDto? {
            if (rel.draft) return null
            val asset = VersionComparator.selectBestApkAsset(rel.assets) ?: return null
            val extracted = VersionComparator.extractVersionFromSource(
                release = rel,
                bestAsset = asset,
                versionSource = "asset_name",
                versionRegexPattern = "",
                allAssets = rel.assets,
                assetNameRegexPattern = ""
            )
            val allowed = ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = effectivePkg,
                tagName = rel.tagName,
                releaseName = rel.name,
                assetName = asset.name,
                extractedVersion = extracted.version,
                prerelease = rel.prerelease,
                draft = rel.draft,
                allowBetaDev = allowBetaDev
            )
            return if (allowed) asset else null
        }

        val releaseCandidate: Pair<GitHubReleaseDto, GitHubAssetDto>? = try {
            val latest = gitHubApiService.getLatestRelease(owner, repoName)
            val latestAsset = pickAllowedAsset(latest)
            if (latestAsset != null) {
                latest to latestAsset
            } else {
                val perPage = if (effectivePkg == ReleaseChannelFilter.BRAVE_PACKAGE) 30 else 15
                runCatching {
                    gitHubApiService.getRecentReleases(owner, repoName, perPage = perPage)
                        .firstNotNullOfOrNull { rel -> pickAllowedAsset(rel)?.let { rel to it } }
                }.getOrNull()
            }
        } catch (he: HttpException) {
            if (he.code() == 403 || he.code() == 429) {
                onRateLimited?.invoke()
                fetchLatestGitHubReleaseViaWeb(owner, repoName)?.let { rel ->
                    pickAllowedAsset(rel)?.let { rel to it }
                }
            } else {
                val perPage = if (effectivePkg == ReleaseChannelFilter.BRAVE_PACKAGE) 30 else 15
                runCatching {
                    gitHubApiService.getRecentReleases(owner, repoName, perPage = perPage)
                        .firstNotNullOfOrNull { rel -> pickAllowedAsset(rel)?.let { rel to it } }
                }.getOrNull() ?: fetchLatestGitHubReleaseViaWeb(owner, repoName)?.let { rel ->
                    pickAllowedAsset(rel)?.let { rel to it }
                }
            }
        } catch (_: Exception) {
            fetchLatestGitHubReleaseViaWeb(owner, repoName)?.let { rel ->
                pickAllowedAsset(rel)?.let { rel to it }
            }
        }

        val (resolvedRelease, apkAsset) = releaseCandidate ?: return null
        val tag = resolvedRelease.tagName.ifBlank { resolvedRelease.name ?: "Latest" }
        val sha = VersionComparator.extractSha256(resolvedRelease.body, apkAsset.name)
        return OnlineSearchAppResult(
            id = "gh:${fullName.lowercase()}",
            source = AppSource.GITHUB,
            name = displayName?.ifBlank { repoName } ?: repoName,
            packageName = effectivePkg,
            repoOrPkg = fullName,
            description = description?.trim()?.take(220)
                ?: "Open-source Android release from $fullName",
            iconUrl = avatarUrl ?: "https://github.com/$owner.png",
            latestVersion = tag,
            apkDownloadUrl = apkAsset.browserDownloadUrl,
            apkFileName = apkAsset.name,
            apkSizeBytes = apkAsset.size,
            expectedSha256 = sha,
            stars = stars,
            categories = listOf("Open Source"),
            license = "Open Source",
            sourceUrl = "https://github.com/$fullName",
            releaseNotes = ReleaseChannelFilter.cleanChangelogText(resolvedRelease.body.orEmpty())
        )
    }

    private suspend fun fetchLatestGitHubReleaseViaWeb(owner: String, repo: String): GitHubReleaseDto? {
        return runCatching {
            val atomUrl = "https://github.com/$owner/$repo/releases.atom"
            val atomXml = gitHubApiService.getRawText(atomUrl).use { it.string() }
            val linkRegex = Regex("""<link[^>]+href="([^"]+/releases/tag/([^"]+))"""")
            val match = linkRegex.find(atomXml) ?: return@runCatching null
            val htmlUrl = match.groupValues[1]
            val rawTag = match.groupValues[2]
            val decodedTag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
            val encodedTag = URLEncoder.encode(decodedTag, "UTF-8").replace("+", "%20")
            val expandedHtml = gitHubApiService.getRawText(
                "https://github.com/$owner/$repo/releases/expanded_assets/$encodedTag"
            ).use { it.string() }
            val anchorRegex = Regex("""<a[^>]+href=["']([^"']*/releases/download/[^"']+)["'][^>]*>""")
            val sizeRegex = Regex("""(\d+(?:\.\d+)?)\s*(Bytes|KB|MB|GB)""", RegexOption.IGNORE_CASE)
            val assets = anchorRegex.findAll(expandedHtml).mapNotNull { a ->
                val href = a.groupValues[1]
                val url = if (href.startsWith("http")) href else "https://github.com$href"
                val rawFile = href.substringAfterLast("/").substringBefore("?")
                val fileName = runCatching { URLDecoder.decode(rawFile, "UTF-8") }.getOrDefault(rawFile)
                if (fileName.isBlank()) return@mapNotNull null
                val lookAhead = expandedHtml.substring(a.range.last + 1, minOf(expandedHtml.length, a.range.last + 400))
                val sizeBytes = sizeRegex.find(lookAhead)?.let { sm ->
                    val v = sm.groupValues[1].toDoubleOrNull() ?: 0.0
                    when (sm.groupValues[2].uppercase()) {
                        "GB" -> (v * 1024 * 1024 * 1024).toLong()
                        "MB" -> (v * 1024 * 1024).toLong()
                        "KB" -> (v * 1024).toLong()
                        else -> v.toLong()
                    }
                } ?: 0L
                GitHubAssetDto(name = fileName, size = sizeBytes, browserDownloadUrl = url)
            }.toList()
            GitHubReleaseDto(tagName = decodedTag, htmlUrl = htmlUrl, assets = assets)
        }.getOrNull()
    }

    private suspend fun searchFDroidAndIzzy(query: String): Pair<List<OnlineSearchAppResult>, String?> = coroutineScope {
        val localDeferred = async {
            ensureFDroidIndexFresh(force = false)
            ensureIzzyIndexFresh(force = false)
            runCatching { fdroidAppDao.search(query, limit = 30) }.getOrDefault(emptyList())
                .map { it.toOnlineSearchResult() }
        }
        val liveApiDeferred = async { searchFDroidLiveApi(query) }

        val localResults = localDeferred.await()
        val liveResults = liveApiDeferred.await()

        val combined = (localResults + liveResults).distinctBy { it.packageName }
        combined to null
    }

    private suspend fun searchFDroidLiveApi(query: String): List<OnlineSearchAppResult> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://search.f-droid.org/api/search_apps?q=$encoded")
                .header("User-Agent", "A2Z-DroidHub-Android")
                .build()
            val jsonStr = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                resp.body?.string().orEmpty()
            }
            if (jsonStr.isBlank()) return emptyList()
            val appsArray = JSONObject(jsonStr).optJSONArray("apps") ?: return emptyList()

            val items = mutableListOf<Triple<String, String, Pair<String, String?>>>()
            val limit = minOf(appsArray.length(), 10)
            for (i in 0 until limit) {
                val obj = appsArray.optJSONObject(i) ?: continue
                val pageUrl = obj.optString("url")
                val pkg = pageUrl.trimEnd('/').substringAfterLast('/').trim()
                if (pkg.isBlank() || !pkg.contains(".")) continue
                val name = obj.optString("name").ifBlank { pkg }
                val summary = obj.optString("summary")
                val icon = obj.optString("icon").takeIf { it.isNotBlank() }
                items += Triple(pkg, name, summary to icon)
            }

            coroutineScope {
                items.map { (pkg, name, summaryIcon) ->
                    async {
                        // First check local Room cache (instant!)
                        fdroidAppDao.getByPackage(pkg)?.let { cached ->
                            return@async cached.toOnlineSearchResult()
                        }
                        // Fallback: F-Droid package API
                        resolveFDroidPackageViaApi(
                            pkg = pkg,
                            fallbackName = name,
                            fallbackSummary = summaryIcon.first,
                            fallbackIcon = summaryIcon.second
                        )
                    }
                }.awaitAll().filterNotNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveFDroidPackageViaApi(
        pkg: String,
        fallbackName: String,
        fallbackSummary: String,
        fallbackIcon: String?
    ): OnlineSearchAppResult? {
        return runCatching {
            val req = Request.Builder()
                .url("https://f-droid.org/api/v1/packages/$pkg")
                .header("User-Agent", "A2Z-DroidHub-Android")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val root = JSONObject(body)
                val packages = root.optJSONArray("packages") ?: return@use null
                val firstPkg = packages.optJSONObject(0) ?: return@use null
                val vName = firstPkg.optString("versionName")
                    .ifBlank { root.optString("suggestedVersionName") }
                    .ifBlank { "Latest" }
                val vCode = firstPkg.optLong("versionCode", root.optLong("suggestedVersionCode", 0L))
                if (vCode <= 0L) return@use null
                val apkFileName = "${pkg}_${vCode}.apk"
                OnlineSearchAppResult(
                    id = "fd:$pkg",
                    source = AppSource.FDROID,
                    name = fallbackName,
                    packageName = pkg,
                    repoOrPkg = pkg,
                    description = fallbackSummary.ifBlank { pkg },
                    iconUrl = fallbackIcon ?: "$FDROID_REPO_BASE/icons/$pkg.png",
                    latestVersion = vName,
                    versionCode = vCode,
                    apkDownloadUrl = "$FDROID_REPO_BASE/$apkFileName",
                    apkFileName = apkFileName,
                    apkSizeBytes = 0L,
                    expectedSha256 = null,
                    categories = listOf("F-Droid"),
                    license = "FOSS",
                    sourceUrl = "https://f-droid.org/packages/$pkg"
                )
            }
        }.getOrNull()
    }

    /**
     * Streams F-Droid index-v2.json into Room every 24 hours so searches stay fast & memory-safe.
     */
    suspend fun ensureFDroidIndexFresh(force: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        fdroidSyncMutex.withLock {
            val now = System.currentTimeMillis()
            val lastSync = preferencesRepository.getSnapshot().fdroidIndexLastSyncMs
            val cachedCount = fdroidAppDao.countBySource(SOURCE_FDROID)
            if (!force && cachedCount > 0 && (now - lastSync) < FDROID_REFRESH_INTERVAL_MS) {
                return@withLock Result.success(cachedCount)
            }

            syncRepoIndexV2(
                indexUrl = FDROID_INDEX_V2_URL,
                repoBaseUrl = FDROID_REPO_BASE,
                sourceRepo = SOURCE_FDROID
            ).onSuccess { count ->
                if (count > 0) {
                    preferencesRepository.setFdroidIndexLastSyncMs(System.currentTimeMillis())
                }
            }
        }
    }

    /**
     * Streams IzzyOnDroid index-v2.json into Room every 24 hours (Obtainium, Seal, Mihon, Spotube, etc.).
     */
    suspend fun ensureIzzyIndexFresh(force: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        izzySyncMutex.withLock {
            val now = System.currentTimeMillis()
            val lastSync = preferencesRepository.getSnapshot().izzyIndexLastSyncMs
            val cachedCount = fdroidAppDao.countBySource(SOURCE_IZZYONDROID)
            if (!force && cachedCount > 0 && (now - lastSync) < FDROID_REFRESH_INTERVAL_MS) {
                return@withLock Result.success(cachedCount)
            }

            syncRepoIndexV2(
                indexUrl = IZZY_INDEX_V2_URL,
                repoBaseUrl = IZZY_REPO_BASE,
                sourceRepo = SOURCE_IZZYONDROID
            ).onSuccess { count ->
                if (count > 0) {
                    preferencesRepository.setIzzyIndexLastSyncMs(System.currentTimeMillis())
                }
            }
        }
    }

    private suspend fun syncRepoIndexV2(
        indexUrl: String,
        repoBaseUrl: String,
        sourceRepo: String
    ): Result<Int> = runCatching {
        val request = Request.Builder()
            .url(indexUrl)
            .header("User-Agent", "A2Z-DroidHub-Android")
            .build()

        val parsedApps = mutableListOf<FDroidAppEntity>()
        val deviceAbis = Build.SUPPORTED_ABIS.map { it.lowercase() }

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("$sourceRepo HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty $sourceRepo index")
            JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                reader.isLenient = true
                parseFDroidIndexV2Stream(
                    reader = reader,
                    repoBaseUrl = repoBaseUrl,
                    sourceRepo = sourceRepo,
                    deviceAbis = deviceAbis,
                    out = parsedApps
                )
            }
        }

        if (parsedApps.isNotEmpty()) {
            fdroidAppDao.clearBySource(sourceRepo)
            parsedApps.chunked(250).forEach { batch ->
                fdroidAppDao.upsertAll(batch)
            }
        }
        parsedApps.size
    }

    /**
     * Refreshes latest version & APK download link for a user's saved app (GitHub, F-Droid, or IzzyOnDroid).
     */
    suspend fun refreshSavedApp(
        saved: SavedUserAppEntity,
        allowBetaDev: Boolean = false
    ): SavedUserAppEntity = withContext(Dispatchers.IO) {
        if (saved.source == AppSource.GITHUB.name) {
            val parts = saved.repoOrPkg.split("/")
            if (parts.size != 2) return@withContext saved
            val resolved = runCatching {
                resolveDirectGitHubRepo(
                    owner = parts[0],
                    repoName = parts[1],
                    allowBetaDev = allowBetaDev,
                    targetPackageName = saved.packageName
                )
            }.getOrNull() ?: return@withContext saved
            saved.copy(
                latestVersion = resolved.latestVersion,
                apkDownloadUrl = resolved.apkDownloadUrl,
                apkFileName = resolved.apkFileName,
                apkSizeBytes = resolved.apkSizeBytes,
                expectedSha256 = resolved.expectedSha256 ?: saved.expectedSha256,
                iconUrl = resolved.iconUrl ?: saved.iconUrl,
                lastCheckedMs = System.currentTimeMillis()
            )
        } else {
            if (saved.source == AppSource.IZZYONDROID.name) {
                ensureIzzyIndexFresh(force = false)
            } else {
                ensureFDroidIndexFresh(force = false)
            }
            val fresh = fdroidAppDao.getByPackage(saved.repoOrPkg) ?: return@withContext saved
            if (!allowBetaDev && ReleaseChannelFilter.isUnstableVersionString(fresh.versionName)) {
                return@withContext saved
            }
            saved.copy(
                latestVersion = fresh.versionName,
                apkDownloadUrl = fresh.apkUrl,
                apkFileName = fresh.apkFileName,
                apkSizeBytes = fresh.sizeBytes,
                expectedSha256 = fresh.sha256 ?: saved.expectedSha256,
                iconUrl = fresh.iconUrl ?: saved.iconUrl,
                lastCheckedMs = System.currentTimeMillis()
            )
        }
    }

    private fun mergeAndRank(
        gitHub: List<OnlineSearchAppResult>,
        fdroidAndIzzy: List<OnlineSearchAppResult>,
        query: String
    ): List<OnlineSearchAppResult> {
        val seenKeys = LinkedHashSet<String>()
        val combined = mutableListOf<OnlineSearchAppResult>()
        val maxLen = maxOf(gitHub.size, fdroidAndIzzy.size)
        for (i in 0 until maxLen) {
            if (i < fdroidAndIzzy.size) {
                val item = fdroidAndIzzy[i]
                val dedup = item.packageName.lowercase().ifBlank {
                    item.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                }
                if (seenKeys.add("pkg:$dedup")) combined.add(item)
            }
            if (i < gitHub.size) {
                val item = gitHub[i]
                val dedup = item.repoOrPkg.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (seenKeys.add("gh:$dedup")) combined.add(item)
            }
        }
        return combined.sortedByDescending { item ->
            val nameLower = item.name.lowercase()
            val pkgLower = item.packageName.lowercase()
            val repoLower = item.repoOrPkg.lowercase()
            when {
                nameLower == query || repoLower == query || pkgLower == query -> 120
                nameLower.startsWith(query) -> 80
                nameLower.contains(query) || repoLower.contains(query) -> 50
                else -> 15
            } + when (item.source) {
                AppSource.IZZYONDROID -> 6
                AppSource.FDROID -> 5
                AppSource.GITHUB -> 4
            }
        }.take(30)
    }

    private fun FDroidAppEntity.toOnlineSearchResult(): OnlineSearchAppResult {
        val src = if (sourceRepo == SOURCE_IZZYONDROID) AppSource.IZZYONDROID else AppSource.FDROID
        val idPrefix = if (src == AppSource.IZZYONDROID) "iz" else "fd"
        val parsedShots = runCatching {
            if (screenshotsJson.isBlank()) emptyList() else {
                val arr = JSONArray(screenshotsJson)
                List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())

        return OnlineSearchAppResult(
            id = "$idPrefix:$packageName",
            source = src,
            name = name,
            packageName = packageName,
            repoOrPkg = packageName,
            description = description.ifBlank { summary.ifBlank { packageName } },
            iconUrl = iconUrl,
            latestVersion = versionName,
            versionCode = versionCode,
            apkDownloadUrl = apkUrl,
            apkFileName = apkFileName,
            apkSizeBytes = sizeBytes,
            expectedSha256 = sha256,
            categories = categories.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            license = license,
            sourceUrl = sourceUrl,
            screenshots = parsedShots
        )
    }

    private fun mapPlayCategoryToFossKeywords(category: String): List<String> = when {
        category.contains("Media", ignoreCase = true) -> listOf("Multimedia")
        category.contains("Music", ignoreCase = true) -> listOf("Multimedia")
        category.contains("Privacy", ignoreCase = true) -> listOf("Security", "Internet")
        category.contains("Browser", ignoreCase = true) -> listOf("Internet")
        category.contains("System", ignoreCase = true) -> listOf("System")
        category.contains("Game", ignoreCase = true) -> listOf("Games")
        category.contains("Reading", ignoreCase = true) -> listOf("Reading")
        else -> listOf("System", "Connectivity", "Development", "Writing", "Navigation")
    }

    companion object {
        const val SOURCE_FDROID = "FDROID"
        const val SOURCE_IZZYONDROID = "IZZYONDROID"
        const val FDROID_REPO_BASE = "https://f-droid.org/repo"
        private const val FDROID_INDEX_V2_URL = "https://f-droid.org/repo/index-v2.json"
        const val IZZY_REPO_BASE = "https://apt.izzysoft.de/fdroid/repo"
        private const val IZZY_INDEX_V2_URL = "https://apt.izzysoft.de/fdroid/repo/index-v2.json"
        private const val CACHE_TTL_MS = 10 * 60_000L // 10 minutes GitHub/online search cache
        private const val FDROID_REFRESH_INTERVAL_MS = 24 * 60 * 60_000L // 24 hours Room index cache

        fun parseGitHubRepoSlug(rawInput: String): Pair<String, String>? {
            val cleaned = rawInput.trim()
                .removeSuffix("/")
                .removeSuffix(".git")
            val match = Regex(
                """^(?:https?://)?(?:www\.)?github\.com/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)(?:/.*)?$|^([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)$""",
                RegexOption.IGNORE_CASE
            ).matchEntire(cleaned) ?: return null

            val owner = match.groupValues[1].ifBlank { match.groupValues[3] }
            val repo = match.groupValues[2].ifBlank { match.groupValues[4] }
            if (owner.isBlank() || repo.isBlank()) return null
            if (owner.equals("apps", ignoreCase = true) || owner.equals("topics", ignoreCase = true)) return null
            return owner to repo
        }

        fun parseFDroidIndexV2Stream(
            reader: JsonReader,
            repoBaseUrl: String = FDROID_REPO_BASE,
            sourceRepo: String = SOURCE_FDROID,
            deviceAbis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
            out: MutableList<FDroidAppEntity>
        ) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) return
            reader.beginObject()
            while (reader.hasNext()) {
                val topKey = reader.nextName()
                if (topKey == "packages" && reader.peek() == JsonToken.BEGIN_OBJECT) {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val pkgName = reader.nextName()
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            val parsed = parseSingleFDroidPackage(
                                reader = reader,
                                packageName = pkgName,
                                repoBaseUrl = repoBaseUrl,
                                sourceRepo = sourceRepo,
                                deviceAbis = deviceAbis
                            )
                            if (parsed != null) out.add(parsed)
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endObject()
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
        }

        private fun parseSingleFDroidPackage(
            reader: JsonReader,
            packageName: String,
            repoBaseUrl: String,
            sourceRepo: String,
            deviceAbis: List<String>
        ): FDroidAppEntity? {
            var name = ""
            var summary = ""
            var description = ""
            var license = ""
            var sourceCode = ""
            var categoriesCsv = ""
            var iconRelPath: String? = null
            var screenshotRelPaths: List<String> = emptyList()
            var lastUpdated = 0L

            var bestVersionCode = -1L
            var bestVersionName = ""
            var bestApkRelPath = ""
            var bestSha256: String? = null
            var bestSize = 0L
            var bestAbiScore = -1

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "metadata" -> {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "name" -> name = readLocalizedString(reader)
                                    "summary" -> summary = readLocalizedString(reader)
                                    "description" -> description = readLocalizedString(reader)
                                    "license" -> license = runCatching { reader.nextString() }.getOrDefault("")
                                    "sourceCode" -> sourceCode = runCatching { reader.nextString() }.getOrDefault("")
                                    "categories" -> categoriesCsv = readStringArray(reader).joinToString(",")
                                    "lastUpdated" -> lastUpdated = runCatching { reader.nextLong() }.getOrDefault(0L)
                                    "icon" -> iconRelPath = readLocalizedIconPath(reader)
                                    "screenshots" -> screenshotRelPaths = readScreenshotsPaths(reader)
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        } else reader.skipValue()
                    }
                    "versions" -> {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                reader.nextName() // version hash key
                                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                    var relPath = ""
                                    var sha: String? = null
                                    var size = 0L
                                    var vName = ""
                                    var vCode = 0L
                                    val nativeCodes = mutableListOf<String>()

                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        when (reader.nextName()) {
                                            "file" -> {
                                                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                                    reader.beginObject()
                                                    while (reader.hasNext()) {
                                                        when (reader.nextName()) {
                                                            "name" -> relPath = reader.nextString()
                                                            "sha256" -> sha = reader.nextString()
                                                            "size" -> size = runCatching { reader.nextLong() }.getOrDefault(0L)
                                                            else -> reader.skipValue()
                                                        }
                                                    }
                                                    reader.endObject()
                                                } else reader.skipValue()
                                            }
                                            "manifest" -> {
                                                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                                    reader.beginObject()
                                                    while (reader.hasNext()) {
                                                        when (reader.nextName()) {
                                                            "versionName" -> vName = runCatching { reader.nextString() }.getOrDefault("")
                                                            "versionCode" -> vCode = runCatching { reader.nextLong() }.getOrDefault(0L)
                                                            "nativecode" -> {
                                                                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                                                    reader.beginArray()
                                                                    while (reader.hasNext()) {
                                                                        nativeCodes.add(reader.nextString().lowercase())
                                                                    }
                                                                    reader.endArray()
                                                                } else reader.skipValue()
                                                            }
                                                            else -> reader.skipValue()
                                                        }
                                                    }
                                                    reader.endObject()
                                                } else reader.skipValue()
                                            }
                                            else -> reader.skipValue()
                                        }
                                    }
                                    reader.endObject()

                                    if (relPath.endsWith(".apk", ignoreCase = true)) {
                                        val abiScore = computeAbiScore(nativeCodes, deviceAbis)
                                        val isBetter = vCode > bestVersionCode ||
                                            (vCode == bestVersionCode && abiScore > bestAbiScore)
                                        if (abiScore >= 0 && isBetter) {
                                            bestVersionCode = vCode
                                            bestVersionName = vName.ifBlank { vCode.toString() }
                                            bestApkRelPath = relPath
                                            bestSha256 = sha
                                            bestSize = size
                                            bestAbiScore = abiScore
                                        }
                                    }
                                } else reader.skipValue()
                            }
                            reader.endObject()
                        } else reader.skipValue()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (bestApkRelPath.isBlank()) return null
            val cleanBase = repoBaseUrl.trimEnd('/')
            val cleanApkPath = bestApkRelPath.trimStart('/')
            val fullApkUrl = "$cleanBase/$cleanApkPath"
            val fullIconUrl = iconRelPath?.trimStart('/')?.takeIf { it.isNotBlank() }?.let { "$cleanBase/$it" }
            val fileName = cleanApkPath.substringAfterLast('/').ifBlank { "$packageName.apk" }
            val fullScreenshotsJson = if (screenshotRelPaths.isEmpty()) {
                ""
            } else {
                val arr = JSONArray()
                screenshotRelPaths.take(6).forEach { rel ->
                    val cleaned = rel.trimStart('/')
                    if (cleaned.isNotBlank()) arr.put("$cleanBase/$cleaned")
                }
                arr.toString()
            }

            return FDroidAppEntity(
                packageName = packageName,
                name = name.ifBlank { packageName.substringAfterLast('.') },
                summary = summary.take(180),
                iconUrl = fullIconUrl,
                versionName = bestVersionName,
                versionCode = bestVersionCode,
                apkUrl = fullApkUrl,
                apkFileName = fileName,
                sha256 = bestSha256,
                sizeBytes = bestSize,
                lastUpdatedMs = lastUpdated,
                sourceRepo = sourceRepo,
                categories = categoriesCsv,
                license = license,
                sourceUrl = sourceCode,
                screenshotsJson = fullScreenshotsJson,
                description = description.take(1800)
            )
        }

        private fun computeAbiScore(nativeCodes: List<String>, deviceAbis: List<String>): Int {
            if (nativeCodes.isEmpty()) return 50 // universal APK
            deviceAbis.forEachIndexed { idx, abi ->
                if (abi in nativeCodes) return 100 - idx * 10
            }
            return -1 // incompatible ABI
        }

        private fun readStringArray(reader: JsonReader): List<String> {
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue()
                return emptyList()
            }
            val list = mutableListOf<String>()
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() == JsonToken.STRING) {
                    list += reader.nextString()
                } else {
                    reader.skipValue()
                }
            }
            reader.endArray()
            return list
        }

        private fun readLocalizedString(reader: JsonReader): String {
            if (reader.peek() == JsonToken.STRING) return reader.nextString()
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                return ""
            }
            var enUs: String? = null
            var first: String? = null
            reader.beginObject()
            while (reader.hasNext()) {
                val locale = reader.nextName()
                if (reader.peek() == JsonToken.STRING) {
                    val value = reader.nextString()
                    if (first == null) first = value
                    if (locale.equals("en-US", ignoreCase = true) || locale.equals("en", ignoreCase = true)) {
                        enUs = value
                    }
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            return enUs ?: first.orEmpty()
        }

        private fun readLocalizedIconPath(reader: JsonReader): String? {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                return null
            }
            var enIcon: String? = null
            var firstIcon: String? = null
            reader.beginObject()
            while (reader.hasNext()) {
                val locale = reader.nextName()
                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                    var path: String? = null
                    reader.beginObject()
                    while (reader.hasNext()) {
                        if (reader.nextName() == "name" && reader.peek() == JsonToken.STRING) {
                            path = reader.nextString()
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endObject()
                    if (path != null) {
                        if (firstIcon == null) firstIcon = path
                        if (locale.equals("en-US", ignoreCase = true) || locale.equals("en", ignoreCase = true)) {
                            enIcon = path
                        }
                    }
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            return enIcon ?: firstIcon
        }

        private fun readScreenshotsPaths(reader: JsonReader): List<String> {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                return emptyList()
            }
            var phoneShots = emptyList<String>()
            var fallbackShots = emptyList<String>()
            reader.beginObject()
            while (reader.hasNext()) {
                when (val form = reader.nextName()) {
                    "phone", "sevenInch", "tenInch" -> {
                        val shots = readLocalizedScreenshotList(reader)
                        if (form == "phone" && shots.isNotEmpty()) {
                            phoneShots = shots
                        } else if (fallbackShots.isEmpty() && shots.isNotEmpty()) {
                            fallbackShots = shots
                        }
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            return phoneShots.ifEmpty { fallbackShots }
        }

        private fun readLocalizedScreenshotList(reader: JsonReader): List<String> {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                return emptyList()
            }
            var enList: List<String>? = null
            var firstList: List<String>? = null
            reader.beginObject()
            while (reader.hasNext()) {
                val locale = reader.nextName()
                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                    val items = mutableListOf<String>()
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            var path: String? = null
                            reader.beginObject()
                            while (reader.hasNext()) {
                                if (reader.nextName() == "name" && reader.peek() == JsonToken.STRING) {
                                    path = reader.nextString()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            reader.endObject()
                            if (!path.isNullOrBlank()) items += path
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endArray()
                    if (items.isNotEmpty()) {
                        if (firstList == null) firstList = items
                        if (locale.equals("en-US", ignoreCase = true) || locale.equals("en", ignoreCase = true)) {
                            enList = items
                        }
                    }
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            return enList ?: firstList.orEmpty()
        }
    }
}
