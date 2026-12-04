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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class AppSource(val label: String) {
    GITHUB("GitHub"),
    FDROID("F-Droid")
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
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val stars: Int = 0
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
    private data class CachedEntry(
        val response: OnlineSearchResponse,
        val timestampMs: Long
    )

    private val searchCache = ConcurrentHashMap<String, CachedEntry>()
    private val fdroidSyncMutex = Mutex()

    suspend fun searchOnline(rawQuery: String, forceRefresh: Boolean = false): OnlineSearchResponse =
        withContext(Dispatchers.IO) {
            val normalized = rawQuery.trim().lowercase()
            if (normalized.length < 2) return@withContext OnlineSearchResponse()

            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                searchCache[normalized]?.let { cached ->
                    if (now - cached.timestampMs < CACHE_TTL_MS) {
                        return@withContext cached.response.copy(fromCache = true)
                    }
                }
            }

            coroutineScope {
                val gitHubDeferred = async { searchGitHubReposWithApk(normalized) }
                val fdroidDeferred = async { searchFDroidIndex(normalized) }

                val (ghResults, ghRateLimited, ghError) = gitHubDeferred.await()
                val (fdResults, fdError) = fdroidDeferred.await()

                val merged = mergeAndRank(ghResults, fdResults, normalized)
                val combinedError = when {
                    merged.isNotEmpty() -> null
                    ghRateLimited && fdError != null ->
                        "GitHub rate limit reached and F-Droid index could not load. Add a personal GitHub token in Settings or retry."
                    ghRateLimited -> null // surface via gitHubRateLimited banner
                    ghError != null && fdError != null ->
                        "Could not reach GitHub or F-Droid. Check your internet connection and retry."
                    else -> null
                }

                val response = OnlineSearchResponse(
                    results = merged,
                    gitHubRateLimited = ghRateLimited,
                    errorMessage = combinedError,
                    fromCache = false
                )

                // Cache successful or rate-limited responses for 10 minutes
                if (combinedError == null) {
                    searchCache[normalized] = CachedEntry(response, System.currentTimeMillis())
                }
                response
            }
        }

    private data class GitHubSearchOutcome(
        val items: List<OnlineSearchAppResult>,
        val rateLimited: Boolean,
        val error: String?
    )

    private suspend fun searchGitHubReposWithApk(query: String): GitHubSearchOutcome {
        return try {
            val searchResp = gitHubApiService.searchRepositories(
                query = "$query android",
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
                        try {
                            val release = gitHubApiService.getLatestRelease(parts[0], parts[1])
                            val apkAsset = VersionComparator.selectBestApkAsset(release.assets)
                                ?: return@async null
                            val tag = release.tagName.ifBlank { release.name ?: "Latest" }
                            val sha = VersionComparator.extractSha256(release.body, apkAsset.name)
                            OnlineSearchAppResult(
                                id = "gh:${repo.fullName.lowercase()}",
                                source = AppSource.GITHUB,
                                name = repo.name.ifBlank { parts[1] },
                                packageName = "github.${parts[0].lowercase()}.${parts[1].lowercase()}",
                                repoOrPkg = repo.fullName,
                                description = repo.description?.trim()?.take(140)
                                    ?: "Open-source Android release from ${repo.fullName}",
                                iconUrl = repo.owner?.avatarUrl,
                                latestVersion = tag,
                                apkDownloadUrl = apkAsset.browserDownloadUrl,
                                apkFileName = apkAsset.name,
                                apkSizeBytes = apkAsset.size,
                                expectedSha256 = sha,
                                stars = repo.stars
                            )
                        } catch (he: HttpException) {
                            if (he.code() == 403 || he.code() == 429) {
                                hitRateLimit = true
                            }
                            null
                        } catch (_: Exception) {
                            null
                        }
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

    private suspend fun searchFDroidIndex(query: String): Pair<List<OnlineSearchAppResult>, String?> {
        var syncError: String? = null
        val syncResult = ensureFDroidIndexFresh()
        if (syncResult.isFailure) {
            syncError = syncResult.exceptionOrNull()?.localizedMessage ?: "F-Droid index sync failed"
        }

        val matches = runCatching { fdroidAppDao.search(query, limit = 20) }.getOrDefault(emptyList())
        val mapped = matches.map { app ->
            OnlineSearchAppResult(
                id = "fd:${app.packageName}",
                source = AppSource.FDROID,
                name = app.name,
                packageName = app.packageName,
                repoOrPkg = app.packageName,
                description = app.summary.ifBlank { app.packageName },
                iconUrl = app.iconUrl,
                latestVersion = app.versionName,
                apkDownloadUrl = app.apkUrl,
                apkFileName = app.apkFileName,
                apkSizeBytes = app.sizeBytes,
                expectedSha256 = app.sha256
            )
        }
        return mapped to if (mapped.isEmpty()) syncError else null
    }

    /**
     * Streams F-Droid index-v2.json into Room every 24 hours so searches stay fast & memory-safe.
     */
    suspend fun ensureFDroidIndexFresh(force: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        fdroidSyncMutex.withLock {
            val now = System.currentTimeMillis()
            val lastSync = preferencesRepository.getSnapshot().fdroidIndexLastSyncMs
            val cachedCount = fdroidAppDao.count()
            if (!force && cachedCount > 0 && (now - lastSync) < FDROID_REFRESH_INTERVAL_MS) {
                return@withLock Result.success(cachedCount)
            }

            runCatching {
                val request = Request.Builder()
                    .url(FDROID_INDEX_V2_URL)
                    .header("User-Agent", "A2Z-DroidHub-Android")
                    .build()

                val parsedApps = mutableListOf<FDroidAppEntity>()
                val deviceAbis = Build.SUPPORTED_ABIS.map { it.lowercase() }

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("F-Droid HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty F-Droid index")
                    JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                        reader.isLenient = true
                        parseFDroidIndexV2Stream(reader, deviceAbis, parsedApps)
                    }
                }

                if (parsedApps.isNotEmpty()) {
                    fdroidAppDao.clearAll()
                    parsedApps.chunked(250).forEach { batch ->
                        fdroidAppDao.upsertAll(batch)
                    }
                    preferencesRepository.setFdroidIndexLastSyncMs(System.currentTimeMillis())
                }
                parsedApps.size
            }
        }
    }

    /**
     * Refreshes latest version & APK download link for a user's saved app (GitHub or F-Droid).
     */
    suspend fun refreshSavedApp(saved: SavedUserAppEntity): SavedUserAppEntity = withContext(Dispatchers.IO) {
        if (saved.source == AppSource.GITHUB.name) {
            val parts = saved.repoOrPkg.split("/")
            if (parts.size != 2) return@withContext saved
            runCatching {
                val release = gitHubApiService.getLatestRelease(parts[0], parts[1])
                val apk = VersionComparator.selectBestApkAsset(release.assets) ?: return@withContext saved
                val tag = release.tagName.ifBlank { release.name ?: saved.latestVersion }
                val sha = VersionComparator.extractSha256(release.body, apk.name)
                saved.copy(
                    latestVersion = tag,
                    apkDownloadUrl = apk.browserDownloadUrl,
                    apkFileName = apk.name,
                    apkSizeBytes = apk.size,
                    expectedSha256 = sha ?: saved.expectedSha256,
                    lastCheckedMs = System.currentTimeMillis()
                )
            }.getOrDefault(saved)
        } else {
            ensureFDroidIndexFresh(force = false)
            val fresh = fdroidAppDao.getByPackage(saved.repoOrPkg) ?: return@withContext saved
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
        fdroid: List<OnlineSearchAppResult>,
        query: String
    ): List<OnlineSearchAppResult> {
        val seenKeys = LinkedHashSet<String>()
        val combined = mutableListOf<OnlineSearchAppResult>()
        // Interleave GitHub and F-Droid so both sources are immediately visible
        val maxLen = maxOf(gitHub.size, fdroid.size)
        for (i in 0 until maxLen) {
            if (i < fdroid.size) {
                val item = fdroid[i]
                val dedup = item.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (seenKeys.add("fd:$dedup")) combined.add(item)
            }
            if (i < gitHub.size) {
                val item = gitHub[i]
                val dedup = item.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (seenKeys.add("gh:$dedup")) combined.add(item)
            }
        }
        return combined.sortedByDescending { item ->
            val nameLower = item.name.lowercase()
            when {
                nameLower == query -> 100
                nameLower.startsWith(query) -> 70
                nameLower.contains(query) -> 40
                else -> 10
            } + if (item.source == AppSource.FDROID) 5 else 0
        }.take(25)
    }

    private fun parseFDroidIndexV2Stream(
        reader: JsonReader,
        deviceAbis: List<String>,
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
                        val parsed = parseSingleFDroidPackage(reader, pkgName, deviceAbis)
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
        deviceAbis: List<String>
    ): FDroidAppEntity? {
        var name = ""
        var summary = ""
        var iconRelPath: String? = null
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
                                "lastUpdated" -> lastUpdated = runCatching { reader.nextLong() }.getOrDefault(0L)
                                "icon" -> iconRelPath = readLocalizedIconPath(reader)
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
        val cleanApkPath = bestApkRelPath.trimStart('/')
        val fullApkUrl = "$FDROID_REPO_BASE/$cleanApkPath"
        val fullIconUrl = iconRelPath?.trimStart('/')?.takeIf { it.isNotBlank() }?.let { "$FDROID_REPO_BASE/$it" }
        val fileName = cleanApkPath.substringAfterLast('/').ifBlank { "$packageName.apk" }

        return FDroidAppEntity(
            packageName = packageName,
            name = name.ifBlank { packageName.substringAfterLast('.') },
            summary = summary.take(160),
            iconUrl = fullIconUrl,
            versionName = bestVersionName,
            versionCode = bestVersionCode,
            apkUrl = fullApkUrl,
            apkFileName = fileName,
            sha256 = bestSha256,
            sizeBytes = bestSize,
            lastUpdatedMs = lastUpdated
        )
    }

    private fun computeAbiScore(nativeCodes: List<String>, deviceAbis: List<String>): Int {
        if (nativeCodes.isEmpty()) return 50 // universal / pure Java-Kotlin APK
        deviceAbis.forEachIndexed { idx, abi ->
            if (abi in nativeCodes) return 100 - idx * 10
        }
        return -1 // incompatible ABI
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

    companion object {
        private const val FDROID_REPO_BASE = "https://f-droid.org/repo"
        private const val FDROID_INDEX_V2_URL = "https://f-droid.org/repo/index-v2.json"
        private const val CACHE_TTL_MS = 10 * 60_000L // 10 minutes GitHub/online search cache
        private const val FDROID_REFRESH_INTERVAL_MS = 24 * 60 * 60_000L // 24 hours F-Droid Room cache
    }
}
