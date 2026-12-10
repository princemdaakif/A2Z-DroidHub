package com.example.feature.root

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.example.data.local.CatalogAppEntity
import com.example.data.remote.GitHubApiService
import com.example.data.remote.GitHubAssetDto
import com.example.data.remote.GitHubReleaseDto
import com.example.feature.store.ApkDownloadInstallManager
import com.example.feature.store.DownloadTaskState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

enum class HubToolCategory(val label: String) {
    ALL("All"),
    XPOSED_LSPOSED("Xposed / LSPosed"),
    ROOT_APPS("Root Apps"),
    ROOT_MANAGERS("Root Managers")
}

enum class HubAssetKind {
    APK,
    MAGISK_MODULE_ZIP
}

data class CuratedHubEntrySpec(
    val id: String,
    val name: String,
    val owner: String,
    val repo: String,
    val packageName: String,
    val category: HubToolCategory,
    val badgeText: String,
    val requirementNote: String,
    val description: String,
    val preferredAssetKind: HubAssetKind = HubAssetKind.APK,
    val noticeBanner: String? = null,
    val prefersPrereleaseFallback: Boolean = false
)

data class HubReleaseItemState(
    val spec: CuratedHubEntrySpec,
    val isInstalled: Boolean = false,
    val installedVersion: String? = null,
    val latestVersion: String? = null,
    val releaseNotes: String? = null,
    val releaseHtmlUrl: String = "https://github.com/${spec.owner}/${spec.repo}/releases",
    val selectedAsset: GitHubAssetDto? = null,
    val secondaryApkAsset: GitHubAssetDto? = null,
    val isSyncing: Boolean = false,
    val syncError: String? = null,
    val zipDownloadProgress: Float? = null,
    val downloadedZipPath: String? = null
)

@Singleton
class RootModuleHubRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gitHubApiService: GitHubApiService,
    private val okHttpClient: OkHttpClient,
    private val apkDownloadInstallManager: ApkDownloadInstallManager
) {
    private val curatedSpecs: List<CuratedHubEntrySpec> = listOf(
        CuratedHubEntrySpec(
            id = "waenhancer",
            name = "WaEnhancer",
            owner = "Waenhancer-Dev",
            repo = "WaEnhancer",
            packageName = "com.wmods.wppenhacer",
            category = HubToolCategory.XPOSED_LSPOSED,
            badgeText = "LSPosed Module",
            requirementNote = "Requires Root + LSPosed / Vector",
            description = "Feature-rich open-source Xposed/LSPosed module for customizing WhatsApp.",
            preferredAssetKind = HubAssetKind.APK,
            noticeBanner = "Third-party WhatsApp mod — use at your own risk. Activate inside LSPosed / Vector after installing.",
            prefersPrereleaseFallback = true
        ),
        CuratedHubEntrySpec(
            id = "lsposed_jingmatrix",
            name = "LSPosed (JingMatrix)",
            owner = "JingMatrix",
            repo = "LSPosed",
            packageName = "org.lsposed.manager",
            category = HubToolCategory.XPOSED_LSPOSED,
            badgeText = "Zygisk / LSPosed",
            requirementNote = "Requires Root + Zygisk (Magisk / Zygisk Next)",
            description = "Actively maintained ART hooking framework (Zygisk module ZIP) supporting Android 8.1 – 16.",
            preferredAssetKind = HubAssetKind.MAGISK_MODULE_ZIP,
            prefersPrereleaseFallback = true
        ),
        CuratedHubEntrySpec(
            id = "adaway",
            name = "AdAway",
            owner = "AdAway",
            repo = "AdAway",
            packageName = "org.adaway",
            category = HubToolCategory.ROOT_APPS,
            badgeText = "Root App",
            requirementNote = "Systemless hosts or local VPN mode",
            description = "Open-source system-wide ad blocker using hosts lists and root systemless integration."
        ),
        CuratedHubEntrySpec(
            id = "neo_backup",
            name = "Neo Backup",
            owner = "NeoApplications",
            repo = "Neo-Backup",
            packageName = "com.machiav3lli.backup",
            category = HubToolCategory.ROOT_APPS,
            badgeText = "Root App",
            requirementNote = "Requires Root",
            description = "Full root app, APK, OBB & private data backup manager with scheduling and encryption."
        ),
        CuratedHubEntrySpec(
            id = "app_manager",
            name = "App Manager",
            owner = "MuntashirAkon",
            repo = "AppManager",
            packageName = "io.github.muntashirakon.AppManager",
            category = HubToolCategory.ROOT_APPS,
            badgeText = "Root / Shizuku",
            requirementNote = "Works best with Root or Shizuku",
            description = "Full-featured package analyzer, component/tracker blocker, APK signer & dex viewer."
        ),
        CuratedHubEntrySpec(
            id = "magisk",
            name = "Magisk",
            owner = "topjohnwu",
            repo = "Magisk",
            packageName = "com.topjohnwu.magisk",
            category = HubToolCategory.ROOT_MANAGERS,
            badgeText = "Root Manager",
            requirementNote = "Official Magisk Manager & Boot Patcher",
            description = "Systemless root framework with Zygisk runtime, DenyList & module support."
        ),
        CuratedHubEntrySpec(
            id = "kernelsu",
            name = "KernelSU",
            owner = "tiann",
            repo = "KernelSU",
            packageName = "me.weishu.kernelsu",
            category = HubToolCategory.ROOT_MANAGERS,
            badgeText = "Root Manager",
            requirementNote = "Kernel-based SU for GKI / KSU kernels",
            description = "Kernel-space root solution with granular App Profile superuser controls."
        ),
        CuratedHubEntrySpec(
            id = "kernelsu_next",
            name = "KernelSU Next",
            owner = "KernelSU-Next",
            repo = "KernelSU-Next",
            packageName = "com.rifsxd.ksunext",
            category = HubToolCategory.ROOT_MANAGERS,
            badgeText = "Root Manager",
            requirementNote = "Next-gen KernelSU Manager",
            description = "Community KernelSU fork with expanded legacy + GKI kernel compatibility and module support."
        ),
        CuratedHubEntrySpec(
            id = "apatch",
            name = "APatch",
            owner = "bmax121",
            repo = "APatch",
            packageName = "me.bmax.apatch",
            category = HubToolCategory.ROOT_MANAGERS,
            badgeText = "Root Manager",
            requirementNote = "KernelPatch-based Root Manager",
            description = "Hybrid kernel-patching root & KPM module manager compatible with Android boot images."
        )
    )

    private val _items = MutableStateFlow(
        curatedSpecs.map { spec ->
            val (installed, ver) = queryInstalledPackage(spec.packageName)
            val existingZip = findExistingDownloadedZip(spec.id)
            HubReleaseItemState(
                spec = spec,
                isInstalled = installed,
                installedVersion = ver,
                downloadedZipPath = existingZip?.absolutePath
            )
        }
    )
    val items: StateFlow<List<HubReleaseItemState>> = _items.asStateFlow()

    val apkDownloads: Flow<Map<String, DownloadTaskState>> = apkDownloadInstallManager.downloads

    fun canRequestPackageInstalls(): Boolean = apkDownloadInstallManager.canRequestPackageInstalls()
    fun createInstallPermissionIntent() = apkDownloadInstallManager.createInstallPermissionIntent()

    fun refreshLocalInstalledStates() {
        _items.update { current ->
            current.map { item ->
                val (installed, ver) = queryInstalledPackage(item.spec.packageName)
                item.copy(isInstalled = installed, installedVersion = ver)
            }
        }
    }

    suspend fun syncAllReleases() = coroutineScope {
        refreshLocalInstalledStates()
        _items.update { list -> list.map { it.copy(isSyncing = true, syncError = null) } }
        val results = _items.value.map { item ->
            async(Dispatchers.IO) {
                syncSingleEntry(item)
            }
        }.awaitAll()
        _items.value = results
    }

    suspend fun syncSingleById(id: String) {
        val current = _items.value.firstOrNull { it.spec.id == id } ?: return
        _items.update { list -> list.map { if (it.spec.id == id) it.copy(isSyncing = true, syncError = null) else it } }
        val updated = withContext(Dispatchers.IO) { syncSingleEntry(current) }
        _items.update { list -> list.map { if (it.spec.id == id) updated else it } }
    }

    private suspend fun syncSingleEntry(item: HubReleaseItemState): HubReleaseItemState {
        val spec = item.spec
        val (installed, ver) = queryInstalledPackage(spec.packageName)
        val releases = runCatching { fetchReleasesWithFallback(spec.owner, spec.repo) }.getOrNull().orEmpty()
        if (releases.isEmpty()) {
            return item.copy(
                isInstalled = installed,
                installedVersion = ver,
                isSyncing = false,
                syncError = "Unable to reach GitHub releases (check connection)"
            )
        }

        val chosenRelease = releases.firstOrNull { !it.prerelease && hasMatchingAsset(it, spec.preferredAssetKind) }
            ?: if (spec.prefersPrereleaseFallback) {
                releases.firstOrNull { hasMatchingAsset(it, spec.preferredAssetKind) }
            } else {
                null
            }
            ?: releases.firstOrNull { it.assets.isNotEmpty() }
            ?: releases.first()

        val selectedAsset = pickPrimaryAsset(chosenRelease.assets, spec.preferredAssetKind)
        val secondaryApk = if (spec.preferredAssetKind == HubAssetKind.MAGISK_MODULE_ZIP) {
            pickBestApkAsset(chosenRelease.assets)
        } else null

        val verTag = chosenRelease.tagName.ifBlank { chosenRelease.name.orEmpty() }
        return item.copy(
            isInstalled = installed,
            installedVersion = ver,
            latestVersion = verTag,
            releaseNotes = chosenRelease.body?.take(500),
            releaseHtmlUrl = chosenRelease.htmlUrl ?: item.releaseHtmlUrl,
            selectedAsset = selectedAsset,
            secondaryApkAsset = secondaryApk,
            isSyncing = false,
            syncError = if (selectedAsset == null) "No downloadable asset found on latest release" else null
        )
    }

    fun startApkDownloadAndInstall(item: HubReleaseItemState, assetOverride: GitHubAssetDto? = null) {
        val asset = assetOverride ?: item.selectedAsset ?: return
        val spec = item.spec
        val entity = CatalogAppEntity(
            id = "roothub_${spec.id}",
            name = spec.name,
            packageName = spec.packageName,
            githubRepo = "${spec.owner}/${spec.repo}",
            repo = "${spec.owner}/${spec.repo}",
            category = "ROOT_HUB",
            description = spec.description,
            iconCode = "RT",
            latestVersion = item.latestVersion,
            apkDownloadUrl = asset.browserDownloadUrl,
            apkFileName = asset.name,
            apkSizeBytes = asset.size
        )
        apkDownloadInstallManager.startOrResumeDownload(entity)
    }

    suspend fun downloadModuleZip(item: HubReleaseItemState): Result<File> = withContext(Dispatchers.IO) {
        val asset = item.selectedAsset ?: return@withContext Result.failure(IllegalStateException("No ZIP asset available"))
        val destDir = resolveModuleDownloadDir()
        val safeName = asset.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(destDir, safeName)

        updateZipProgress(item.spec.id, 0.02f, null)
        runCatching {
            val req = Request.Builder().url(asset.browserDownloadUrl).build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("Empty response body")
                val total = body.contentLength().takeIf { it > 0L } ?: asset.size
                val tmp = File(destDir, "$safeName.part")
                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var readTotal = 0L
                        while (true) {
                            val r = input.read(buf)
                            if (r == -1) break
                            output.write(buf, 0, r)
                            readTotal += r
                            if (total > 0L) {
                                updateZipProgress(item.spec.id, (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f), null)
                            }
                        }
                    }
                }
                if (destFile.exists()) destFile.delete()
                tmp.renameTo(destFile)
            }
            updateZipProgress(item.spec.id, null, destFile.absolutePath)
            destFile
        }.onFailure {
            updateZipProgress(item.spec.id, null, item.downloadedZipPath)
        }
    }

    suspend fun installApkSilentlyViaRoot(item: HubReleaseItemState): RootCmdResult = withContext(Dispatchers.IO) {
        val asset = item.secondaryApkAsset ?: item.selectedAsset
            ?: return@withContext RootCmdResult(-1, "", "No APK asset available")
        val tmpApk = File(context.cacheDir, "${item.spec.id}_root_install.apk")
        val dl = runCatching {
            val req = Request.Builder().url(asset.browserDownloadUrl).build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body!!.byteStream().use { input ->
                    FileOutputStream(tmpApk).use { out -> input.copyTo(out) }
                }
            }
        }
        if (dl.isFailure) {
            return@withContext RootCmdResult(-1, "", dl.exceptionOrNull()?.localizedMessage ?: "Download failed")
        }
        val res = RootManager.execRoot("pm install -r '${tmpApk.absolutePath}'")
        runCatching { tmpApk.delete() }
        refreshLocalInstalledStates()
        res
    }

    suspend fun flashModuleZipViaRoot(zipPath: String): RootCmdResult = withContext(Dispatchers.IO) {
        val safePath = zipPath.replace("'", "")
        val cmd = """
            if command -v magisk >/dev/null 2>&1; then
              magisk --install-module '$safePath'
            elif command -v ksud >/dev/null 2>&1; then
              ksud module install '$safePath'
            elif [ -x /data/adb/ksu/bin/ksud ]; then
              /data/adb/ksu/bin/ksud module install '$safePath'
            elif command -v apd >/dev/null 2>&1; then
              apd module install '$safePath'
            elif [ -x /data/adb/ap/bin/apd ]; then
              /data/adb/ap/bin/apd module install '$safePath'
            else
              echo "No supported root module installer CLI (magisk / ksud / apd) found. Flash manually in your manager app." >&2
              exit 1
            fi
        """.trimIndent()
        RootManager.execRoot(cmd)
    }

    private fun updateZipProgress(id: String, progress: Float?, downloadedPath: String?) {
        _items.update { list ->
            list.map {
                if (it.spec.id == id) it.copy(zipDownloadProgress = progress, downloadedZipPath = downloadedPath)
                else it
            }
        }
    }

    private fun resolveModuleDownloadDir(): File {
        val pub = runCatching {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "A2Z-DroidHub/Modules")
        }.getOrNull()
        if (pub != null && (pub.exists() || pub.mkdirs())) return pub
        return (context.getExternalFilesDir("Modules") ?: File(context.filesDir, "Modules")).apply {
            if (!exists()) mkdirs()
        }
    }

    private fun findExistingDownloadedZip(id: String): File? {
        if (id != "lsposed_jingmatrix") return null
        val dir = resolveModuleDownloadDir()
        return dir.listFiles { f -> f.name.endsWith(".zip", true) && f.name.contains("LSPosed", true) }
            ?.maxByOrNull { it.lastModified() }
    }

    private fun hasMatchingAsset(release: GitHubReleaseDto, kind: HubAssetKind): Boolean = when (kind) {
        HubAssetKind.APK -> release.assets.any { it.name.endsWith(".apk", true) }
        HubAssetKind.MAGISK_MODULE_ZIP -> release.assets.any { it.name.endsWith(".zip", true) }
    }

    private fun pickPrimaryAsset(assets: List<GitHubAssetDto>, kind: HubAssetKind): GitHubAssetDto? = when (kind) {
        HubAssetKind.APK -> pickBestApkAsset(assets)
        HubAssetKind.MAGISK_MODULE_ZIP -> {
            assets.firstOrNull { it.name.endsWith(".zip", true) && it.name.contains("zygisk", true) && it.name.contains("release", true) }
                ?: assets.firstOrNull { it.name.endsWith(".zip", true) && it.name.contains("zygisk", true) }
                ?: assets.firstOrNull { it.name.endsWith(".zip", true) }
        }
    }

    private fun pickBestApkAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? {
        val apks = assets.filter { it.name.endsWith(".apk", true) }
        if (apks.isEmpty()) return null
        val abis = Build.SUPPORTED_ABIS.map { it.lowercase() }
        return apks.firstOrNull { a ->
            val n = a.name.lowercase()
            n.contains("universal") || n.contains("arm64-v8a") && abis.any { it.contains("arm64") }
        } ?: apks.firstOrNull { !it.name.contains("debug", true) } ?: apks.first()
    }

    private fun queryInstalledPackage(pkg: String): Pair<Boolean, String?> = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, 0)
        }
        true to (info.versionName ?: "installed")
    }.getOrDefault(false to null)

    private suspend fun fetchReleasesWithFallback(owner: String, repo: String): List<GitHubReleaseDto> {
        val api = runCatching {
            gitHubApiService.getRecentReleases(owner, repo, perPage = 10).filterNot { it.draft }
        }.getOrNull()
        if (!api.isNullOrEmpty()) return api

        val web = runCatching { fetchReleasesViaWebFallback(owner, repo) }.getOrNull()
        if (!web.isNullOrEmpty()) return web

        val single = runCatching { gitHubApiService.getLatestRelease(owner, repo) }.getOrNull()?.takeIf { !it.draft }
        return listOfNotNull(single)
    }

    private suspend fun fetchReleasesViaWebFallback(owner: String, repo: String): List<GitHubReleaseDto> = coroutineScope {
        val atomUrl = "https://github.com/$owner/$repo/releases.atom"
        val atomXml = gitHubApiService.getRawText(atomUrl).use { it.string() }
        if (atomXml.isBlank()) return@coroutineScope emptyList()

        val entryRegex = Regex("<entry>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL))
        val linkRegex = Regex("""<link[^>]+href="([^"]+/releases/tag/([^"]+))"""")
        val titleRegex = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
        val updatedRegex = Regex("<updated>(.*?)</updated>")

        val parsed = entryRegex.findAll(atomXml).take(6).mapNotNull { m ->
            val block = m.groupValues[1]
            val link = linkRegex.find(block) ?: return@mapNotNull null
            val htmlUrl = link.groupValues[1]
            val rawTag = link.groupValues[2]
            val decodedTag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
            val title = titleRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()
            val updated = updatedRegex.find(block)?.groupValues?.getOrNull(1)
            val isPre = decodedTag.contains("dev", true) || decodedTag.contains("alpha", true) ||
                decodedTag.contains("beta", true) || decodedTag.contains("canary", true)
            Triple(decodedTag, title, Triple(htmlUrl, updated, isPre))
        }.toList()

        parsed.map { (tag, title, meta) ->
            async {
                val (htmlUrl, updated, isPre) = meta
                val assets = runCatching {
                    val enc = URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
                    val html = gitHubApiService.getRawText("https://github.com/$owner/$repo/releases/expanded_assets/$enc").use { it.string() }
                    parseExpandedAssetsHtml(html)
                }.getOrDefault(emptyList())
                GitHubReleaseDto(
                    tagName = tag,
                    name = title.ifBlank { tag },
                    htmlUrl = htmlUrl,
                    publishedAt = updated,
                    prerelease = isPre,
                    assets = assets
                )
            }
        }.awaitAll()
    }

    private fun parseExpandedAssetsHtml(html: String): List<GitHubAssetDto> {
        if (html.isBlank()) return emptyList()
        val anchorRegex = Regex("""<a[^>]+href=["']([^"']*/releases/download/[^"']+)["'][^>]*>""")
        val seen = mutableSetOf<String>()
        return anchorRegex.findAll(html).mapNotNull { m ->
            val href = m.groupValues[1]
            val url = if (href.startsWith("http")) href else "https://github.com$href"
            if (!seen.add(url)) return@mapNotNull null
            val rawName = href.substringAfterLast("/").substringBefore("?")
            val name = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
            if (name.isBlank()) null else GitHubAssetDto(name = name, size = 0L, browserDownloadUrl = url)
        }.toList()
    }
}
