package com.example.feature.selfupdate

import android.Manifest
import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.core.version.ReleaseVersioning
import com.example.data.remote.GitHubReleaseDto
import com.example.feature.store.PackageSignatureHelper
import com.example.feature.store.PlayProtectHelper
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Pure JVM rules + Android archive verifier and diagnostics for A2Z DroidHub self-updates.
 */
object SelfUpdateVerifier {

    const val GITHUB_OWNER = "princemdaakif"
    const val GITHUB_REPO = "A2Z-DroidHub"
    const val UPDATE_MANIFEST_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest/download/update.json"
    const val LATEST_RELEASE_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=20"
    const val RELEASES_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    fun expandedAssetsUrl(tag: String): String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/expanded_assets/$tag"

    fun defaultReleaseApkUrl(tag: String): String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tag/A2Z-DroidHub-$tag.apk"

    fun defaultChecksumsUrl(tag: String): String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tag/SHA256SUMS.txt"

    /**
     * Parses the rate-limit-free `update.json` manifest published on GitHub Releases.
     */
    fun parseUpdateManifestJson(rawJson: String): SelfUpdateCandidate? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = org.json.JSONObject(trimmed)
            val tagRaw = obj.optString("tag").trim()
            val versionNameRaw = obj.optString("versionName").trim()
                .ifBlank { tagRaw.removePrefix("v").removePrefix("V") }
            val tag = tagRaw.ifBlank { if (versionNameRaw.isNotBlank()) "v$versionNameRaw" else "" }
            if (tag.isBlank() || versionNameRaw.isBlank()) return@runCatching null

            val parsedFromTag = ReleaseVersioning.parseTagOrNull(tag)
            val versionCode = obj.optInt("versionCode", 0).takeIf { it > 0 }
                ?: parsedFromTag?.versionCode
                ?: 0
            if (versionCode <= 0) return@runCatching null

            val apkName = obj.optString("apkName").trim()
                .ifBlank { "A2Z-DroidHub-$tag.apk" }
            val apkUrl = obj.optString("apkUrl").trim()
                .ifBlank { "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tag/$apkName" }
            val apkSize = obj.optLong("apkSize", 0L).coerceAtLeast(0L)
            val sha256 = obj.optString("sha256").trim().lowercase()
                .takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }
            val title = obj.optString("title").trim().ifBlank { "A2Z DroidHub $tag" }
            val changelog = obj.optString("changelog").trim()
                .ifBlank { "- Bug fixes, UI polish, and performance improvements" }
            val publishedAt = obj.optString("publishedAt").trim()

            SelfUpdateCandidate(
                tagName = tag,
                releaseName = title,
                versionName = versionNameRaw,
                versionCode = versionCode,
                isPrerelease = tag.contains("-", ignoreCase = true),
                releaseNotes = changelog,
                releaseUrl = "$RELEASES_WEB_URL/tag/$tag",
                publishedAt = publishedAt,
                assetName = apkName,
                assetDownloadUrl = apkUrl,
                assetSizeBytes = apkSize,
                checksumsUrl = defaultChecksumsUrl(tag),
                flavorLabel = if (apkName.lowercase().contains("lite")) "Lite" else "Release",
                expectedSha256 = sha256
            )
        }.getOrNull()
    }

    /**
     * Checks whether a remote candidate is newer than the currently installed build.
     * Supports both monotonically increasing CI versionCode (1000 + run_number) and semantic versionName.
     */
    fun isCandidateNewer(
        candidate: SelfUpdateCandidate,
        installedVersionCode: Int,
        installedVersionName: String?,
        allowSameVersion: Boolean = false
    ): Boolean {
        if (allowSameVersion) {
            if (candidate.versionCode >= installedVersionCode && candidate.versionCode > 0) return true
        } else {
            if (candidate.versionCode > installedVersionCode && installedVersionCode > 0) return true
        }
        val installedParsed = installedVersionName?.takeIf { it.isNotBlank() }?.let {
            ReleaseVersioning.parseInstalledVersionName(it)
        }
        val remoteParsed = ReleaseVersioning.parseTagOrNull(candidate.tagName)
            ?: ReleaseVersioning.parseTagOrNull("v${candidate.versionName}")
        if (installedParsed != null && remoteParsed != null) {
            return if (allowSameVersion) remoteParsed >= installedParsed else remoteParsed > installedParsed
        }
        return if (allowSameVersion) {
            candidate.versionCode >= installedVersionCode
        } else {
            candidate.versionCode > installedVersionCode
        }
    }

    /**
     * Extracts tag name (e.g. `v1.0.6`) from GitHub's `/releases/latest` HTTP redirect URL.
     */
    fun parseReleaseTagFromRedirectUrl(finalUrl: String): String? {
        val marker = "/releases/tag/"
        val idx = finalUrl.indexOf(marker, ignoreCase = true)
        if (idx < 0) return null
        val tail = finalUrl.substring(idx + marker.length)
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore('/')
            .trim()
        return tail.takeIf { it.isNotBlank() }
    }

    /**
     * Extracts signed `.apk` filename & download URL from GitHub release/expanded_assets HTML.
     */
    fun extractApkAssetFromHtml(html: String, tag: String): Pair<String, String> {
        val hrefRegex = Regex("""href="(/$GITHUB_OWNER/$GITHUB_REPO/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
        val matches = hrefRegex.findAll(html).map { it.groupValues[1] }.toList()
        val chosenPath = matches.firstOrNull { path ->
            val lower = path.lowercase()
            !lower.contains("unsigned") && lower.contains("a2z-droidhub")
        } ?: matches.firstOrNull { !it.lowercase().contains("unsigned") }
        if (chosenPath != null) {
            val fileName = chosenPath.substringAfterLast('/')
            return fileName to "https://github.com$chosenPath"
        }
        val fallbackName = "A2Z-DroidHub-$tag.apk"
        return fallbackName to defaultReleaseApkUrl(tag)
    }

    /**
     * Extracts clean plain-text bullet changelog from GitHub's release HTML body (no API needed).
     */
    fun extractChangelogFromReleaseHtml(html: String): String {
        val bodyMatch = Regex(
            """<div[^>]*class="[^"]*markdown-body[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        ).find(html) ?: return "- Bug fixes, UI polish, and performance improvements"
        val raw = bodyMatch.groupValues[1]
            .replace(Regex("""<li[^>]*>""", RegexOption.IGNORE_CASE), "\n- ")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("Full Changelog", ignoreCase = true) }
            .take(20)
            .toList()
        return if (lines.isEmpty()) {
            "- Bug fixes, UI polish, and performance improvements"
        } else {
            lines.joinToString("\n")
        }
    }

    /**
     * Pure release selector supporting both unified CI APKs (`A2Z-DroidHub-v1.0.N.apk`)
     * and flavor-specific APKs (`A2Z-DroidHub-full.apk` / `A2Z-DroidHub-lite.apk`).
     */
    fun selectBestUpdate(
        releases: List<GitHubReleaseDto>,
        installedVersionCode: Int,
        includeBeta: Boolean,
        isFullFlavor: Boolean,
        allowSameVersion: Boolean = false,
        installedVersionName: String? = null
    ): SelfUpdateCandidate? {
        val preferredAssetName = if (isFullFlavor) "A2Z-DroidHub-full.apk" else "A2Z-DroidHub-lite.apk"
        val flavorToken = if (isFullFlavor) "full" else "lite"
        val otherToken = if (isFullFlavor) "lite" else "full"
        val installedParsed = installedVersionName?.takeIf { it.isNotBlank() }?.let {
            ReleaseVersioning.parseInstalledVersionName(it)
        }

        val candidates = releases.mapNotNull { release ->
            if (release.draft) return@mapNotNull null
            if (release.prerelease && !includeBeta) return@mapNotNull null
            val parsed = ReleaseVersioning.parseTagOrNull(release.tagName) ?: return@mapNotNull null

            val passesVersion = if (installedParsed != null) {
                if (allowSameVersion) parsed >= installedParsed else parsed > installedParsed
            } else {
                if (allowSameVersion) parsed.versionCode >= installedVersionCode else parsed.versionCode > installedVersionCode
            }
            if (!passesVersion) return@mapNotNull null

            val apkAssets = release.assets.filter { asset ->
                val lower = asset.name.lowercase()
                lower.endsWith(".apk") && !lower.contains("unsigned")
            }
            val apkAsset = apkAssets.firstOrNull { it.name.equals(preferredAssetName, ignoreCase = true) }
                ?: apkAssets.firstOrNull { asset ->
                    val lower = asset.name.lowercase()
                    lower.contains("a2z-droidhub-v")
                }
                ?: apkAssets.firstOrNull { asset ->
                    val lower = asset.name.lowercase()
                    lower.contains(flavorToken) && !lower.contains(otherToken)
                }
                ?: apkAssets.firstOrNull { asset ->
                    val lower = asset.name.lowercase()
                    !lower.contains(otherToken)
                }
                ?: apkAssets.firstOrNull()
                ?: return@mapNotNull null

            val checksumsAsset = release.assets.firstOrNull {
                it.name.equals("SHA256SUMS.txt", ignoreCase = true)
            }

            SelfUpdateCandidate(
                tagName = release.tagName,
                releaseName = release.name?.takeIf { it.isNotBlank() } ?: "A2Z DroidHub ${release.tagName}",
                versionName = parsed.versionName,
                versionCode = parsed.versionCode,
                isPrerelease = release.prerelease,
                releaseNotes = release.body?.trim().orEmpty().ifBlank { "Bug fixes, stability and performance improvements." },
                releaseUrl = release.htmlUrl?.takeIf { it.isNotBlank() }
                    ?: "$RELEASES_WEB_URL/tag/${release.tagName}",
                publishedAt = release.publishedAt.orEmpty(),
                assetName = apkAsset.name,
                assetDownloadUrl = apkAsset.browserDownloadUrl,
                assetSizeBytes = apkAsset.size,
                checksumsUrl = checksumsAsset?.browserDownloadUrl,
                flavorLabel = if (apkAsset.name.lowercase().contains("lite")) "Lite" else "Release"
            )
        }

        return candidates.maxWithOrNull(
            compareBy<SelfUpdateCandidate> { ReleaseVersioning.parseTag(it.tagName) }
                .thenBy { it.versionCode }
        )
    }

    /**
     * Parses `sha256sum` formatted output: `<hex64>  <filename>` or `<hex64> *<filename>`.
     */
    fun parseSha256Sums(content: String?, targetAssetName: String): String? {
        if (content.isNullOrBlank()) return null
        val targetBase = targetAssetName.substringAfterLast('/').trim()
        content.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val match = Regex("""^([a-fA-F0-9]{64})\s+\*?(.+)$""").matchEntire(trimmed) ?: return@forEach
            val hash = match.groupValues[1].lowercase()
            val file = match.groupValues[2].trim().substringAfterLast('/')
            if (file.equals(targetBase, ignoreCase = true)) {
                return hash
            }
        }
        return null
    }

    fun formatRateLimitError(remainingHeader: String?, resetEpochSecondsHeader: String?): String {
        val resetSec = resetEpochSecondsHeader?.toLongOrNull() ?: 0L
        val resetNote = if (resetSec > 0L) {
            val mins = ((resetSec * 1000L - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
            " Try again in ~$mins min."
        } else {
            " Wait a few minutes and try again."
        }
        return "GitHub API rate limit reached (remaining=${remainingHeader ?: "0"}).$resetNote"
    }

    fun classifyInstallResult(
        status: Int,
        statusMessage: String?,
        otherPackageName: String? = null
    ): SelfUpdateFailureType {
        val msg = statusMessage.orEmpty()
        if (PlayProtectHelper.isPlayProtectBlocked(status, msg, null)) {
            return SelfUpdateFailureType.PLAY_PROTECT_BLOCKED
        }
        val lower = msg.lowercase()
        return when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> SelfUpdateFailureType.USER_CANCELLED
            PackageInstaller.STATUS_FAILURE_BLOCKED -> SelfUpdateFailureType.PLAY_PROTECT_BLOCKED
            PackageInstaller.STATUS_FAILURE_STORAGE -> SelfUpdateFailureType.STORAGE_LOW
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> SelfUpdateFailureType.INCOMPATIBLE_PHONE
            PackageInstaller.STATUS_FAILURE_INVALID -> SelfUpdateFailureType.CORRUPTED_FILE
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                if (lower.contains("downgrade") || lower.contains("version_downgrade") || lower.contains("older")) {
                    SelfUpdateFailureType.VERSION_NOT_NEWER
                } else {
                    SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
                }
            }
            else -> when {
                lower.contains("signature") || lower.contains("update_incompatible") || lower.contains("certificate") ->
                    SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
                lower.contains("downgrade") || lower.contains("older") ->
                    SelfUpdateFailureType.VERSION_NOT_NEWER
                lower.contains("storage") || lower.contains("no space") ->
                    SelfUpdateFailureType.STORAGE_LOW
                lower.contains("corrupt") || lower.contains("parse") || lower.contains("invalid") ->
                    SelfUpdateFailureType.CORRUPTED_FILE
                lower.contains("abi") || lower.contains("sdk") || lower.contains("incompatible") ->
                    SelfUpdateFailureType.INCOMPATIBLE_PHONE
                lower.contains("cancel") || lower.contains("abort") ->
                    SelfUpdateFailureType.USER_CANCELLED
                else -> SelfUpdateFailureType.UNKNOWN
            }
        }
    }

    fun getInstallerInfo(context: Context): Pair<String?, String> {
        val pm = context.packageManager
        val installerPkg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(context.packageName)
                info.installingPackageName ?: info.initiatingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val displayName = when (installerPkg) {
            null -> "Manual sideload / unknown"
            context.packageName -> "A2Z DroidHub (self-installer)"
            "com.android.vending" -> "Google Play Store"
            "com.google.android.packageinstaller",
            "com.android.packageinstaller" -> "Android Package Installer"
            "com.android.shell" -> "ADB / Shell"
            else -> runCatching {
                val appInfo = pm.getApplicationInfo(installerPkg, 0)
                val label = pm.getApplicationLabel(appInfo).toString()
                "$label ($installerPkg)"
            }.getOrDefault(installerPkg)
        }
        return installerPkg to displayName
    }

    fun getLastUpdateTimeMs(context: Context): Long {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.lastUpdateTime
        }.getOrDefault(0L)
    }

    fun getInstalledCertSha256(context: Context): String {
        val inspection = PackageSignatureHelper.inspect(context, context.packageName)
        val raw = inspection.signerSha256Set.firstOrNull().orEmpty().uppercase()
        if (raw.length != 64) return raw.ifBlank { "Unavailable" }
        return raw.chunked(2).joinToString(":")
    }

    fun hasUpdateWithoutUserActionPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun evaluateSilentUpdateSupport(
        context: Context,
        shizukuReady: Boolean
    ): Pair<Boolean, String> {
        if (shizukuReady) {
            return true to "Allowed via Pro mode (Shizuku shell installer)"
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) shows a 1-tap system confirmation prompt"
        }
        val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        if (!canInstall) {
            return false to "Allow 'Install unknown apps' for A2Z DroidHub in system settings first"
        }
        val (installerPkg, installerLabel) = getInstallerInfo(context)
        if (installerPkg != context.packageName) {
            return false to "Installer of record is $installerLabel. Once DroidHub installs one update itself, future updates can run silently."
        }
        if (!hasUpdateWithoutUserActionPermission(context)) {
            return false to "UPDATE_PACKAGES_WITHOUT_USER_ACTION permission is not granted on this ROM"
        }
        return true to "Allowed on this phone (Android 12+, DroidHub is installer of record)"
    }

    @Suppress("DEPRECATION")
    fun inspectAndVerifyApk(
        context: Context,
        apkFile: File,
        expectedSha256: String?,
        allowSameVersion: Boolean = false,
        expectedSizeBytes: Long = 0L
    ): SelfUpdateVerificationReport {
        val fileExistsAndReadable = apkFile.exists() && apkFile.isFile && apkFile.canRead()
        val actualSize = if (fileExistsAndReadable) apkFile.length() else 0L
        val sizeMatches = actualSize > 0L && (expectedSizeBytes <= 0L || actualSize == expectedSizeBytes)

        fun buildCorruptedReport(
            shaStatus: Sha256CheckStatus,
            computedSha: String,
            reason: String
        ) = SelfUpdateVerificationReport(
            sha256Status = shaStatus,
            computedSha256 = computedSha,
            expectedSha256 = expectedSha256,
            sizeMatches = sizeMatches,
            packageNameMatches = false,
            parsedPackageName = null,
            versionNewer = false,
            installedVersionCode = 0L,
            archiveVersionCode = 0L,
            archiveVersionName = null,
            fitsPhone = false,
            minSdkRequired = 0,
            abiCompatible = false,
            supportedAbisInApk = emptyList(),
            sameSigningKey = false,
            installedKeyShort = "",
            apkKeyShort = "",
            failureType = SelfUpdateFailureType.CORRUPTED_FILE,
            errorReason = reason,
            plainFix = SelfUpdateFailureType.CORRUPTED_FILE.plainFix
        )

        if (!fileExistsAndReadable || actualSize <= 0L) {
            return buildCorruptedReport(
                shaStatus = if (expectedSha256.isNullOrBlank()) Sha256CheckStatus.MISSING_CHECKSUMS else Sha256CheckStatus.MISMATCH,
                computedSha = "",
                reason = "Downloaded APK file is missing or empty."
            )
        }

        val computedSha256 = runCatching { computeFileSha256(apkFile) }.getOrDefault("")
        val shaStatus = when {
            expectedSha256.isNullOrBlank() -> Sha256CheckStatus.MISSING_CHECKSUMS
            computedSha256.equals(expectedSha256.trim(), ignoreCase = true) -> Sha256CheckStatus.VERIFIED
            else -> Sha256CheckStatus.MISMATCH
        }

        if (!sizeMatches) {
            return buildCorruptedReport(
                shaStatus = shaStatus,
                computedSha = computedSha256,
                reason = "Downloaded APK size ($actualSize bytes) does not match GitHub release asset ($expectedSizeBytes bytes)."
            )
        }

        if (shaStatus == Sha256CheckStatus.MISMATCH) {
            return buildCorruptedReport(
                shaStatus = shaStatus,
                computedSha = computedSha256,
                reason = "SHA-256 mismatch vs SHA256SUMS.txt."
            )
        }

        // Verify valid ZIP header & AndroidManifest.xml before passing path to PackageManager/AssetManager
        if (!isValidApkZipArchive(apkFile)) {
            return buildCorruptedReport(
                shaStatus = shaStatus,
                computedSha = computedSha256,
                reason = "Downloaded file is not a valid APK archive (corrupted or incomplete download)."
            )
        }

        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA
        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }?.also { info ->
                info.applicationInfo?.sourceDir = apkFile.absolutePath
                info.applicationInfo?.publicSourceDir = apkFile.absolutePath
            }
        }.getOrNull()

        if (archiveInfo == null) {
            return buildCorruptedReport(
                shaStatus = shaStatus,
                computedSha = computedSha256,
                reason = "Could not parse APK archive. The file may be corrupted or incomplete."
            )
        }

        val installedInspection = PackageSignatureHelper.inspect(context, context.packageName)
        val installedVersionCode = installedInspection.versionCode
        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            archiveInfo.versionCode.toLong()
        }

        val pkgMatches = archiveInfo.packageName == context.packageName
        val versionNewer = if (allowSameVersion) {
            archiveVersionCode >= installedVersionCode
        } else {
            archiveVersionCode > installedVersionCode
        }

        val minSdkReq = archiveInfo.applicationInfo?.minSdkVersion ?: 28
        val sdkFits = minSdkReq <= Build.VERSION.SDK_INT
        val apkAbis = inspectApkAbis(apkFile)
        val phoneAbis = Build.SUPPORTED_ABIS.toList()
        val abiFits = apkAbis.isEmpty() || apkAbis.any { it in phoneAbis }
        val fitsPhone = sdkFits && abiFits

        val apkSignersSha = extractArchiveSignersSha256(archiveInfo)
        val installedSignersSha = installedInspection.signerSha256Set
        val sameKey = installedSignersSha.isNotEmpty() &&
            apkSignersSha.isNotEmpty() &&
            installedSignersSha.any { it in apkSignersSha }

        val installedKeyShort = installedSignersSha.firstOrNull()?.take(8)?.uppercase().orEmpty().ifBlank { "UNKNOWN" }
        val apkKeyShort = apkSignersSha.firstOrNull()?.take(8)?.uppercase().orEmpty().ifBlank { "UNKNOWN" }

        val failure: SelfUpdateFailureType
        val reason: String?
        val fix: String?
        when {
            !sizeMatches -> {
                failure = SelfUpdateFailureType.CORRUPTED_FILE
                reason = "Downloaded APK size ($actualSize bytes) does not match GitHub release asset ($expectedSizeBytes bytes)."
                fix = failure.plainFix
            }
            shaStatus == Sha256CheckStatus.MISMATCH -> {
                failure = SelfUpdateFailureType.CORRUPTED_FILE
                reason = "SHA-256 mismatch vs SHA256SUMS.txt."
                fix = failure.plainFix
            }
            !pkgMatches -> {
                failure = SelfUpdateFailureType.CORRUPTED_FILE
                reason = "Package ID mismatch: expected ${context.packageName}, got ${archiveInfo.packageName ?: "unknown"}."
                fix = failure.plainFix
            }
            !versionNewer -> {
                failure = SelfUpdateFailureType.VERSION_NOT_NEWER
                reason = "Archive versionCode ($archiveVersionCode) is not higher than installed ($installedVersionCode)."
                fix = failure.plainFix
            }
            !fitsPhone -> {
                failure = SelfUpdateFailureType.INCOMPATIBLE_PHONE
                reason = if (!sdkFits) {
                    "Requires Android SDK $minSdkReq (this device runs API ${Build.VERSION.SDK_INT})."
                } else {
                    "APK native libraries (${apkAbis.joinToString()}) do not match device ABIs (${phoneAbis.joinToString()})."
                }
                fix = failure.plainFix
            }
            !sameKey -> {
                failure = SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
                reason = "Signing key mismatch: installed key $installedKeyShort vs update APK key $apkKeyShort."
                fix = failure.plainFix
            }
            else -> {
                failure = SelfUpdateFailureType.NONE
                reason = null
                fix = null
            }
        }

        return SelfUpdateVerificationReport(
            sha256Status = shaStatus,
            computedSha256 = computedSha256,
            expectedSha256 = expectedSha256,
            sizeMatches = sizeMatches,
            packageNameMatches = pkgMatches,
            parsedPackageName = archiveInfo.packageName,
            versionNewer = versionNewer,
            installedVersionCode = installedVersionCode,
            archiveVersionCode = archiveVersionCode,
            archiveVersionName = archiveInfo.versionName,
            fitsPhone = fitsPhone,
            minSdkRequired = minSdkReq,
            abiCompatible = abiFits,
            supportedAbisInApk = apkAbis,
            sameSigningKey = sameKey,
            installedKeyShort = installedKeyShort,
            apkKeyShort = apkKeyShort,
            failureType = failure,
            errorReason = reason,
            plainFix = fix
        )
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            var read: Int
            while (fis.read(buf).also { read = it } > 0) {
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.lowercase()
    }

    private fun isValidApkZipArchive(apkFile: File): Boolean {
        return runCatching {
            if (!apkFile.isFile || !apkFile.canRead() || apkFile.length() < 64L) return false
            val magic = ByteArray(4)
            FileInputStream(apkFile).use { fis ->
                if (fis.read(magic) != 4) return false
            }
            if (magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte() ||
                magic[2] != 0x03.toByte() || magic[3] != 0x04.toByte()
            ) {
                return false
            }
            ZipFile(apkFile).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null
            }
        }.getOrDefault(false)
    }

    private fun inspectApkAbis(apkFile: File): List<String> {
        return runCatching {
            val abis = linkedSetOf<String>()
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.startsWith("lib/") && name.endsWith(".so")) {
                        val parts = name.split("/")
                        if (parts.size >= 3 && parts[1].isNotBlank()) {
                            abis += parts[1]
                        }
                    }
                }
            }
            abis.toList()
        }.getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION")
    private fun extractArchiveSignersSha256(pkgInfo: android.content.pm.PackageInfo): Set<String> {
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.let { info ->
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            }?.toList() ?: pkgInfo.signatures?.toList().orEmpty()
        } else {
            pkgInfo.signatures?.toList().orEmpty()
        }
        val digest = runCatching { MessageDigest.getInstance("SHA-256") }.getOrNull() ?: return emptySet()
        val result = linkedSetOf<String>()
        for (sig in signers) {
            val bytes = sig.toByteArray()
            result += digest.digest(bytes).joinToString("") { "%02x".format(it) }.lowercase()
            digest.reset()
        }
        return result
    }
}
