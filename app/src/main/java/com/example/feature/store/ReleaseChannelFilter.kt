package com.example.feature.store

/**
 * Pure-JVM helpers for strict stable-only release channel filtering, Brave/MicroG
 * guardrails, abnormal major-version jump rejection, README screenshot extraction,
 * and changelog cleanup.
 */
object ReleaseChannelFilter {

    private val unstableTokenRegex = Regex(
        """(?i)(?:^|[^a-z0-9])(nightly|beta|alpha|canary|dev|devel|rc\d*|pre|prerelease|snapshot|test|debug)(?:[^a-z0-9]|$)"""
    )
    private val unstableConcatRegex = Regex(
        """(?i)(mono-nightly|bravenightly|bravebeta|bravealpha|bravecanary|chromenightly|nightlybuild|prerelease)"""
    )
    private val braveStableAssetRegex = Regex(
        """(?i)^(brave(?:mono)?(?:arm64|arm|x86|x64|universal)[^/]*\.apk)$"""
    )
    private val braveUnstableAssetRegex = Regex(
        """(?i)(nightly|beta|alpha|canary|dev|debug|mono-nightly|origin)"""
    )
    private val braveStableVersionRegex = Regex(
        """^1\.\d{1,3}\.\d{1,4}$"""
    )
    private val standardSemVerPrefixRegex = Regex(
        """^v?(\d+)\.(\d+)(?:\.(\d+))?"""
    )
    private val markdownImageRegex = Regex(
        """!\[[^\]]*]\(\s*<?([^)\s>]+)>?(?:\s+"[^"]*")?\s*\)"""
    )
    private val htmlImageRegex = Regex(
        """<img[^>]+src=["']([^"']+)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val rawUrlRegex = Regex(
        """https?://\S+""",
        RegexOption.IGNORE_CASE
    )
    private val markdownLinkRegex = Regex(
        """\[([^\]]+)]\((https?://[^)]+)\)"""
    )
    private val shaLineRegex = Regex(
        """(?i)^.*\b[a-f0-9]{64}\b.*$"""
    )

    private val badgeHostOrPathHints = listOf(
        "shields.io",
        "badgen.net",
        "badge",
        "workflows/",
        "/actions/",
        "codecov.io",
        "coveralls.io",
        "travis-ci",
        "circleci",
        "f-droid.org/badge",
        "buymeacoffee",
        "ko-fi.com",
        "liberapay",
        "paypal",
        "opencollective",
        "patreon",
        "star-history",
        "trendshift",
        "repobeats",
        "crowdin",
        "hosted.weblate.org/widgets",
        "img.shields.io",
        "apt.izzysoft.de/shared/images",
        "gitlab.com/fdroid/artwork",
        "get-it-on",
        "download-on-the",
        "github-sponsors",
        "awesome.re",
        "izzyondroid.png",
        "badge.png"
    )

    const val BRAVE_PACKAGE = "com.brave.browser"
    const val TERMUX_PACKAGE = "com.termux"
    const val REVANCED_GMS_PACKAGE = "app.revanced.android.gms"
    const val MORPHE_GMS_PACKAGE = "app.morphe.android.gms"

    private val githubDebugAssetSuffixRegex = Regex("""(?i)\+github[.-]debug(?=[._-]|$)""")

    fun isTermuxFamilyPackage(packageName: String): Boolean =
        packageName == TERMUX_PACKAGE || packageName.startsWith("$TERMUX_PACKAGE.")

    fun isUnstableText(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val value = raw.trim()
        return unstableConcatRegex.containsMatchIn(value) || unstableTokenRegex.containsMatchIn(value)
    }

    /**
     * Returns true if a GitHub release (or its tag, name, or selected APK filename)
     * belongs to an unstable channel (prerelease, draft, nightly, beta, alpha, canary,
     * dev, rc, pre, snapshot, test, debug, mono-nightly).
     */
    fun isUnstableRelease(
        tagName: String?,
        releaseName: String?,
        assetName: String?,
        prerelease: Boolean = false,
        draft: Boolean = false,
        allowGithubDebugAsset: Boolean = false
    ): Boolean {
        if (draft || prerelease) return true
        val cleanedAsset = if (allowGithubDebugAsset && assetName != null) {
            assetName.replace(githubDebugAssetSuffixRegex, "")
        } else {
            assetName
        }
        return isUnstableText(tagName) ||
            isUnstableText(releaseName) ||
            isUnstableText(cleanedAsset)
    }

    /**
     * Returns true when a version string carries a pre-release / dev / nightly / beta qualifier.
     */
    fun isUnstableVersionString(version: String?): Boolean {
        if (version.isNullOrBlank()) return false
        return isUnstableText(version)
    }

    /**
     * Strict validation specifically for real stable Brave (`com.brave.browser`).
     * Only accepts genuine `1.x.x` stable Android release branches and stable APK assets
     * (`Bravearm64Universal.apk`, `BraveMonoarm64.apk`, etc.), never Nightly/Beta/Chromium v160.x.
     */
    fun isValidBraveStableRelease(
        tagName: String?,
        releaseName: String?,
        assetName: String?,
        extractedVersion: String?
    ): Boolean {
        if (isUnstableRelease(tagName, releaseName, assetName, prerelease = false, draft = false)) {
            return false
        }
        val cleanAsset = assetName?.trim().orEmpty()
        if (cleanAsset.isBlank() || braveUnstableAssetRegex.containsMatchIn(cleanAsset)) {
            return false
        }
        if (!braveStableAssetRegex.containsMatchIn(cleanAsset)) {
            return false
        }
        val normalizedVer = VersionComparator.normalize(extractedVersion)
        val normalizedTag = VersionComparator.normalize(tagName)
        val candidateVer = normalizedVer.ifBlank { normalizedTag }
        if (candidateVer.isBlank()) return false

        // Reject Chromium nightly tags like 160.0.819 or anything outside Brave's 1.x.x Android branch
        val major = candidateVer.substringBefore('.').toLongOrNull() ?: return false
        if (major != 1L) return false
        return braveStableVersionRegex.matches(candidateVer)
    }

    /**
     * Checks whether a GitHub release is strictly compatible with [packageName] on the
     * requested channel ([allowBetaDev] = false means strictly stable only).
     */
    fun isReleaseAllowedForPackage(
        packageName: String,
        tagName: String?,
        releaseName: String?,
        assetName: String?,
        extractedVersion: String?,
        prerelease: Boolean,
        draft: Boolean,
        allowBetaDev: Boolean
    ): Boolean {
        if (draft) return false
        if (allowBetaDev) {
            if (packageName == BRAVE_PACKAGE) {
                // Even when opted in, never match desktop/Chromium-only tags without a Brave Android APK
                val cleanAsset = assetName?.trim().orEmpty()
                return cleanAsset.contains("brave", ignoreCase = true) && cleanAsset.endsWith(".apk", ignoreCase = true)
            }
            return true
        }
        val allowGithubDebug = isTermuxFamilyPackage(packageName)
        if (isUnstableRelease(
                tagName = tagName,
                releaseName = releaseName,
                assetName = assetName,
                prerelease = prerelease,
                draft = false,
                allowGithubDebugAsset = allowGithubDebug
            )
        ) {
            return false
        }
        if (isUnstableVersionString(extractedVersion)) {
            return false
        }
        if (packageName == BRAVE_PACKAGE) {
            return isValidBraveStableRelease(tagName, releaseName, assetName, extractedVersion)
        }
        return true
    }

    /**
     * Rejects wildly mismatched major branch jumps (e.g., `v1.101.67` -> `v160.0.819`
     * from Chromium/nightly tags or unrelated assets).
     */
    fun isAbnormalMajorJump(
        installedRaw: String?,
        remoteRaw: String?,
        packageName: String,
        assetName: String? = null
    ): Boolean {
        if (installedRaw.isNullOrBlank() || remoteRaw.isNullOrBlank()) return false
        val instParsed = VersionComparator.parseVersion(installedRaw) ?: return false
        val remParsed = VersionComparator.parseVersion(remoteRaw) ?: return false
        if (instParsed.isDateScheme || remParsed.isDateScheme) return false

        val instMatch = standardSemVerPrefixRegex.find(VersionComparator.normalize(installedRaw)) ?: return false
        val remMatch = standardSemVerPrefixRegex.find(VersionComparator.normalize(remoteRaw)) ?: return false
        val instMajor = instMatch.groupValues[1].toLongOrNull() ?: return false
        val remMajor = remMatch.groupValues[1].toLongOrNull() ?: return false

        if (remMajor <= instMajor) return false

        // Brave Android stable stays on 1.x.x (never Chromium 130+/160+)
        if (packageName == BRAVE_PACKAGE && instMajor <= 2L && remMajor >= 10L) {
            return true
        }

        // General safety guard: reject sudden 50x+ or +20 major jump when asset doesn't explicitly carry the version
        val jump = remMajor - instMajor
        if (jump >= 20L && instMajor <= 10L) {
            val assetHasRemote = !assetName.isNullOrBlank() &&
                assetName.contains("$remMajor.", ignoreCase = true)
            if (!assetHasRemote || remMajor >= 100L) {
                return true
            }
        }
        return false
    }

    /**
     * Ensures that a version string is strictly eligible for a stable-only update check.
     */
    fun isSafeUpdateCandidate(
        packageName: String,
        installedVersion: String?,
        remoteVersion: String?,
        remoteBuildTag: String?,
        assetName: String?,
        isPrerelease: Boolean,
        allowBetaDev: Boolean
    ): Boolean {
        if (allowBetaDev) return true
        if (isPrerelease) return false
        val cleanedAsset = if (isTermuxFamilyPackage(packageName) && assetName != null) {
            assetName.replace(githubDebugAssetSuffixRegex, "")
        } else {
            assetName
        }
        if (isUnstableVersionString(remoteVersion) || isUnstableText(remoteBuildTag) || isUnstableText(cleanedAsset)) {
            return false
        }
        if (packageName == BRAVE_PACKAGE) {
            if (!isValidBraveStableRelease(remoteBuildTag, remoteVersion, assetName, remoteVersion)) {
                return false
            }
        }
        if (isAbnormalMajorJump(installedVersion, remoteVersion, packageName, assetName)) {
            return false
        }
        return true
    }

    /**
     * Extracts clean screenshot image URLs from a GitHub repository README.md.
     * Skips badges, SVGs, workflow icons, and donation banners.
     */
    fun extractReadmeScreenshots(
        markdown: String,
        owner: String,
        repo: String,
        defaultBranch: String = "HEAD",
        maxCount: Int = 6
    ): List<String> {
        if (markdown.isBlank()) return emptyList()
        val rawUrls = LinkedHashSet<String>()

        markdownImageRegex.findAll(markdown).forEach { match ->
            match.groupValues.getOrNull(1)?.trim()?.let { rawUrls += it }
        }
        htmlImageRegex.findAll(markdown).forEach { match ->
            match.groupValues.getOrNull(1)?.trim()?.let { rawUrls += it }
        }

        val results = mutableListOf<String>()
        for (raw in rawUrls) {
            val resolved = resolveGitHubAssetUrl(raw, owner, repo, defaultBranch) ?: continue
            val lower = resolved.lowercase()
            if (!lower.startsWith("https://") && !lower.startsWith("http://")) continue
            if (lower.endsWith(".svg") || lower.contains(".svg?")) continue
            if (lower.endsWith(".gif") && (lower.contains("badge") || lower.contains("star"))) continue
            if (badgeHostOrPathHints.any { lower.contains(it) }) continue
            if (lower.contains("logo") || lower.contains("icon") || lower.contains("avatar") || lower.contains("banner")) continue
            val looksLikeImage = lower.contains(".png") ||
                lower.contains(".jpg") ||
                lower.contains(".jpeg") ||
                lower.contains(".webp") ||
                lower.contains("user-images.githubusercontent.com") ||
                lower.contains("github.com/user-attachments/assets/")
            if (!looksLikeImage) continue
            if (resolved !in results) {
                results += resolved
                if (results.size >= maxCount) break
            }
        }
        return results
    }

    private fun resolveGitHubAssetUrl(
        raw: String,
        owner: String,
        repo: String,
        branch: String
    ): String? {
        val cleaned = raw.trim().removePrefix("<").removeSuffix(">")
        if (cleaned.isBlank() || cleaned.startsWith("data:", ignoreCase = true)) return null
        return when {
            cleaned.startsWith("https://", ignoreCase = true) -> {
                // Convert github.com/.../blob/... to raw.githubusercontent.com so Coil loads the image bytes
                val blobMatch = Regex(
                    """^https?://github\.com/([^/]+)/([^/]+)/blob/(.+)$""",
                    RegexOption.IGNORE_CASE
                ).matchEntire(cleaned)
                if (blobMatch != null) {
                    "https://raw.githubusercontent.com/${blobMatch.groupValues[1]}/${blobMatch.groupValues[2]}/${blobMatch.groupValues[3]}"
                } else {
                    cleaned
                }
            }
            cleaned.startsWith("http://", ignoreCase = true) -> cleaned.replaceFirst("http://", "https://")
            cleaned.startsWith("//") -> "https:$cleaned"
            else -> {
                val rel = cleaned.removePrefix("./").removePrefix("/")
                if (rel.isBlank() || rel.contains("..")) null
                else "https://raw.githubusercontent.com/$owner/$repo/$branch/$rel"
            }
        }
    }

    /**
     * Strips raw URLs, markdown image tags, HTML tags, and noisy SHA-256 lines from release notes
     * so "What's new" looks crisp and readable like Google Play Store.
     */
    fun cleanChangelogText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val lines = raw
            .replace(markdownImageRegex, "")
            .replace(Regex("<[^>]+>"), " ")
            .replace(markdownLinkRegex, "$1")
            .lines()
            .map { line ->
                line.replace(rawUrlRegex, "")
                    .replace(Regex("^#+\\s*"), "")
                    .replace("**", "")
                    .replace("__", "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { line ->
                line.isNotBlank() &&
                    !shaLineRegex.matches(line) &&
                    line != "-" &&
                    line != "*" &&
                    !line.equals("sha256", ignoreCase = true) &&
                    !line.equals("checksums", ignoreCase = true) &&
                    !line.equals("full changelog:", ignoreCase = true) &&
                    !line.equals("full changelog", ignoreCase = true)
            }
        return lines.joinToString("\n").trim()
    }
}
