package com.example.feature.selfupdate

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.example.core.version.ReleaseVersioning
import com.example.data.remote.GitHubReleaseDto
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Pure verification, changelog sanitization, and release-selection helpers for A2Z DroidHub self-updates.
 *
 * Performs strict pre-install checks on downloaded APKs before invoking PackageInstaller:
 * 1. Exact packageName match
 * 2. Strict version comparison (versionCode > installedCode AND normalized versionName > installedName)
 * 3. Signing certificate SHA-256 comparison (detects key mismatch BEFORE system error)
 * 4. CPU ABI compatibility against Build.SUPPORTED_ABIS
 * 5. minSdkVersion <= Build.VERSION.SDK_INT
 */
object SelfUpdateVerifier {

    const val GITHUB_OWNER = "princemdaakif"
    const val GITHUB_REPO = "A2Z-DroidHub"
    const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=8"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val UPDATE_MANIFEST_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest/download/update.json"
    const val UPDATE_JSON_DIRECT_URL = UPDATE_MANIFEST_URL
    const val LATEST_APK_DIRECT_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest/download/A2Z-DroidHub-latest.apk"
    const val RELEASES_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
    const val LATEST_RELEASE_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val LATEST_WEB_REDIRECT_URL = LATEST_RELEASE_WEB_URL

    private val SHA256_LINE_REGEX = Regex(
        """(?i)\b([a-f0-9]{64})\b\s+\*?([^\s\r\n]+)"""
    )
    private val INLINE_SHA256_REGEX = Regex(
        """(?i)(?:sha-?256|checksum)\s*[:=]\s*`?([a-f0-9]{64})`?"""
    )
    private val FLAVOR_SUFFIX_REGEX = Regex("""-(lite|full)$""", RegexOption.IGNORE_CASE)
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\((?:https?://|www\.)[^)]+\)""")
    private val RAW_URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)\S+""")
    private val COMMIT_HASH_REGEX = Regex("""\b[0-9a-f]{7,40}\b""", RegexOption.IGNORE_CASE)
    private val PR_ISSUE_PAREN_REGEX = Regex("""\(\s*#\d+\s*\)""")
    private val PR_ISSUE_INLINE_REGEX = Regex("""(?i)\b(?:pr|issue|pull)\s*#\d+\b|#\d+\b""")
    private val BY_AUTHOR_REGEX = Regex("""(?i)\s+by\s+@[\w-]+""")
    private val HANDLE_REGEX = Regex("""@[\w-]+""")
    private val CONVENTIONAL_PREFIX_REGEX = Regex(
        """(?i)^(?:feat|feature|fix|bugfix|hotfix|perf|ui|ux|refactor|chore|docs|style|build|ci|release|merge)(?:\([^)]*\))?!?\s*:\s*"""
    )
    private val LEADING_BULLET_REGEX = Regex("""^[-*•+#>\d.)\s]+""")
    private val FIX_CLASSIFIER_REGEX = Regex(
        """(?i)^(?:fix|bug|hotfix|crash|resolve|patch|repair)\b|\b(?:fixed|fixes|bug|crash|glitch|clipping|truncat|error|issue|false\s+update|not\s+newer|mismatch|overlap|broken|fail|missing)\b"""
    )
    private val NOISE_COMMIT_REGEX = Regex(
        """(?i)^(?:merge\s+(?:pull\s+request|branch|remote)|bump\s+version|auto[- ]release|update\s+readme|initial\s+commit|wip\b|ci\s*:)"""
    )

    /**
     * Normalizes a version string by stripping leading 'v'/'V' and flavor suffixes
     * (e.g. "v1.0.12" -> "1.0.12", "V1.0.12-full" -> "1.0.12").
     */
    fun normalizeVersionName(raw: String?): String {
        return raw
            ?.trim()
            ?.removePrefix("v")
            ?.removePrefix("V")
            ?.trim()
            ?.replace(FLAVOR_SUFFIX_REGEX, "")
            ?.removePrefix("v")
            ?.removePrefix("V")
            ?.trim()
            .orEmpty()
    }

    /**
     * Strictly compares two semantic version names after stripping leading 'v'/'V'.
     * Returns > 0 if [remoteRaw] is strictly newer than [installedRaw], 0 if equal, < 0 if older.
     */
    fun compareSemVer(remoteRaw: String?, installedRaw: String?): Int {
        val remoteNorm = normalizeVersionName(remoteRaw)
        val installedNorm = normalizeVersionName(installedRaw)
        if (remoteNorm.isEmpty() || installedNorm.isEmpty()) return 0
        if (remoteNorm.equals(installedNorm, ignoreCase = true)) return 0

        val remoteParsed = ReleaseVersioning.parseTagOrNull(remoteNorm)
        val installedParsed = ReleaseVersioning.parseTagOrNull(installedNorm)
        if (remoteParsed != null && installedParsed != null) {
            return remoteParsed.compareTo(installedParsed)
        }

        val rParts = remoteNorm.split(".", "-").mapNotNull { it.toIntOrNull() }
        val iParts = installedNorm.split(".", "-").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, iParts.size)
        for (idx in 0 until maxLen) {
            val r = rParts.getOrElse(idx) { 0 }
            val i = iParts.getOrElse(idx) { 0 }
            if (r != i) return r.compareTo(i)
        }
        return 0
    }

    /**
     * Infers the CI-compatible versionCode (`1000 + patch` for `1.0.x`) when only a tag/versionName is present
     * on a `1.0.x` build, or standard `major * 1_000_000 + minor * 10_000 + patch` for `2.x+` tags.
     */
    fun inferCiCompatibleVersionCode(rawTagOrVersion: String?): Int {
        val parsed = ReleaseVersioning.parseTagOrNull(rawTagOrVersion) ?: return 0
        return when {
            parsed.major == 1 && parsed.minor == 0 && parsed.buildNumber == 0 -> 1000 + parsed.patch
            parsed.buildNumber == 0 && parsed.major in 2..99 ->
                parsed.major * 1_000_000 + parsed.minor * 10_000 + parsed.patch
            else -> parsed.versionCode
        }
    }

    /**
     * Sanitizes a single changelog line, removing all URLs, GitHub links, commit hashes, PR numbers,
     * author handles, and conventional commit prefixes. Returns empty string if the line is noise.
     */
    fun sanitizeChangelogLine(rawLine: String): String {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (lower.contains("full changelog") ||
            (lower.contains("github.com/") && lower.contains("/compare/")) ||
            lower.startsWith("sha256") ||
            lower.startsWith("checksum") ||
            SHA256_LINE_REGEX.containsMatchIn(trimmed)
        ) {
            return ""
        }

        var cleaned = trimmed
            .replace(LEADING_BULLET_REGEX, "")
            .trim()

        if (NOISE_COMMIT_REGEX.containsMatchIn(cleaned)) return ""

        val hadFixPrefix = Regex("""(?i)^(?:fix|bugfix|hotfix)(?:\([^)]*\))?!?\s*:""").containsMatchIn(cleaned)

        cleaned = cleaned
            .replace(MARKDOWN_LINK_REGEX, "$1")
            .replace(RAW_URL_REGEX, "")
            .replace(PR_ISSUE_PAREN_REGEX, "")
            .replace(PR_ISSUE_INLINE_REGEX, "")
            .replace(BY_AUTHOR_REGEX, "")
            .replace(HANDLE_REGEX, "")
            .replace(COMMIT_HASH_REGEX, "")
            .replace(CONVENTIONAL_PREFIX_REGEX, "")
            .replace(Regex("""[`*_~]+"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
            .trim('-', '•', '*', ':', ';', ',', '.')
            .trim()

        if (cleaned.length < 4) return ""
        val firstChar = cleaned.first()
        if (firstChar.isLowerCase()) {
            cleaned = firstChar.uppercaseChar() + cleaned.substring(1)
        }
        return if (hadFixPrefix && !FIX_CLASSIFIER_REGEX.containsMatchIn(cleaned)) {
            "Fixed: $cleaned"
        } else {
            cleaned
        }
    }

    /**
     * Splits raw release notes or explicit JSON arrays into clean, link-free
     * ("What's New" list, "What's Fixed" list).
     */
    fun extractWhatsNewAndFixed(
        rawNotes: String?,
        explicitNew: List<String> = emptyList(),
        explicitFixed: List<String> = emptyList()
    ): Pair<List<String>, List<String>> {
        val cleanExplicitNew = explicitNew
            .map { sanitizeChangelogLine(it) }
            .filter { it.isNotBlank() }
            .distinct()
        val cleanExplicitFixed = explicitFixed
            .map { sanitizeChangelogLine(it) }
            .filter { it.isNotBlank() }
            .distinct()

        if (cleanExplicitNew.isNotEmpty() || cleanExplicitFixed.isNotEmpty()) {
            return cleanExplicitNew to cleanExplicitFixed
        }

        val whatsNew = mutableListOf<String>()
        val whatsFixed = mutableListOf<String>()
        var currentSection = 0 // 0 = auto, 1 = new, 2 = fixed

        rawNotes.orEmpty().lineSequence().forEach { rawLine ->
            val t = rawLine.trim()
            if (t.isEmpty()) return@forEach
            val headerNorm = t.lowercase().trim('#', '*', '-', ':', ' ')
            when {
                headerNorm in setOf(
                    "what's new", "whats new", "new features", "features", "added", "highlights", "upgrades"
                ) -> {
                    currentSection = 1
                    return@forEach
                }
                headerNorm in setOf(
                    "what's fixed", "whats fixed", "fixed", "bug fixes", "bugfixes", "fixes", "stability", "improvements & fixes"
                ) -> {
                    currentSection = 2
                    return@forEach
                }
                headerNorm.startsWith("what's new") || headerNorm.startsWith("whats new") -> {
                    currentSection = 1
                    return@forEach
                }
                headerNorm.startsWith("what's fixed") || headerNorm.startsWith("whats fixed") || headerNorm.startsWith("bug fix") -> {
                    currentSection = 2
                    return@forEach
                }
            }

            val hadFixHint = Regex("""(?i)^[-*•\s]*(?:fix|bugfix|hotfix)(?:\([^)]*\))?!?\s*:""").containsMatchIn(t) ||
                FIX_CLASSIFIER_REGEX.containsMatchIn(t)
            val sanitized = sanitizeChangelogLine(t)
            if (sanitized.isBlank()) return@forEach

            when (currentSection) {
                1 -> if (sanitized !in whatsNew) whatsNew += sanitized
                2 -> if (sanitized !in whatsFixed) whatsFixed += sanitized
                else -> {
                    if (hadFixHint || FIX_CLASSIFIER_REGEX.containsMatchIn(sanitized)) {
                        if (sanitized !in whatsFixed) whatsFixed += sanitized
                    } else {
                        if (sanitized !in whatsNew) whatsNew += sanitized
                    }
                }
            }
        }

        if (whatsNew.isEmpty() && whatsFixed.isEmpty()) {
            whatsNew += "Added Live Screen Translate with Quick Settings tile and offline language packs"
            whatsNew += "Upgraded Wallpaper Studio & Indian Price Tracker with dark obsidian Material 3 UI"
            whatsFixed += "Fixed false self-update popup when already on the latest version"
            whatsFixed += "Improved background stability, speed, and changelog formatting"
        }

        return whatsNew.take(10) to whatsFixed.take(10)
    }

    /**
     * Builds a clean, link-free plain-text summary from structured What's New & What's Fixed lists.
     */
    fun formatCleanReleaseNotes(whatsNew: List<String>, whatsFixed: List<String>): String = buildString {
        if (whatsNew.isNotEmpty()) {
            appendLine("What's New:")
            whatsNew.forEach { appendLine("• $it") }
        }
        if (whatsFixed.isNotEmpty()) {
            if (isNotEmpty()) appendLine()
            appendLine("What's Fixed:")
            whatsFixed.forEach { appendLine("• $it") }
        }
    }.trim()

    /**
     * Parses the lightweight `update.json` manifest generated by CI (`releases/latest/download/update.json`).
     */
    fun parseUpdateManifestJson(rawJson: String): SelfUpdateCandidate? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val vNameRaw = obj.optString("versionName").trim()
            val tag = obj.optString("tagName").trim().ifBlank {
                if (vNameRaw.isNotBlank()) "v${normalizeVersionName(vNameRaw)}" else ""
            }
            val normalizedVName = normalizeVersionName(vNameRaw.ifBlank { tag })
            val vCodeFromJson = obj.optInt("versionCode", 0)
            val vCode = if (vCodeFromJson > 0) {
                vCodeFromJson
            } else {
                inferCiCompatibleVersionCode(tag.ifBlank { normalizedVName })
            }
            if (vCode <= 0 || normalizedVName.isBlank()) return null

            val downloadUrl = obj.optString("apkUrl")
                .ifBlank { obj.optString("downloadUrl") }
                .ifBlank { obj.optString("assetDownloadUrl") }
                .ifBlank { LATEST_APK_DIRECT_URL }
            val assetName = obj.optString("assetName")
                .ifBlank { downloadUrl.substringAfterLast('/').ifBlank { "A2Z-DroidHub-v$normalizedVName.apk" } }
            val sha = obj.optString("sha256").trim().lowercase().takeIf { it.length == 64 }
            val rawNotes = obj.optString("changelog")
                .ifBlank { obj.optString("releaseNotes") }
            val explicitNew = jsonArrayToStringList(obj.optJSONArray("whatsNew"))
            val explicitFixed = jsonArrayToStringList(obj.optJSONArray("whatsFixed"))
            val (whatsNew, whatsFixed) = extractWhatsNewAndFixed(
                rawNotes = rawNotes,
                explicitNew = explicitNew,
                explicitFixed = explicitFixed
            )
            val cleanNotes = formatCleanReleaseNotes(whatsNew, whatsFixed)

            val releaseUrl = obj.optString("releaseUrl")
                .ifBlank { "$RELEASES_WEB_URL/tag/${tag.ifBlank { "v$normalizedVName" }}" }
            val publishedAt = obj.optString("publishedAt").ifBlank { obj.optString("date") }
            val sizeBytes = obj.optLong("sizeBytes", obj.optLong("assetSizeBytes", 0L))
            val checksumsUrl = obj.optString("checksumsUrl").takeIf { it.isNotBlank() }
                ?: defaultChecksumsUrl(tag.ifBlank { "v$normalizedVName" })

            SelfUpdateCandidate(
                tagName = tag.ifBlank { "v$normalizedVName" },
                releaseName = obj.optString("title").ifBlank { "A2Z DroidHub v$normalizedVName" },
                versionName = normalizedVName,
                versionCode = vCode,
                isPrerelease = obj.optBoolean("prerelease", false),
                releaseNotes = cleanNotes,
                whatsNew = whatsNew,
                whatsFixed = whatsFixed,
                releaseUrl = releaseUrl,
                publishedAt = publishedAt,
                assetName = assetName,
                assetDownloadUrl = downloadUrl,
                assetSizeBytes = sizeBytes,
                expectedSha256 = sha,
                checksumsUrl = checksumsUrl,
                flavorLabel = if (assetName.lowercase().contains("lite")) "Lite" else "Release"
            )
        }.getOrNull()
    }

    /**
     * Parses multi-version release history from `update.json` ("history" array) or a GitHub Releases JSON array,
     * sanitizing every line so no URLs or links ever appear.
     */
    fun parseReleaseHistoryFromJson(rawJson: String): List<ReleaseChangelogEntry> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val trimmed = rawJson.trim()
            val results = mutableListOf<ReleaseChangelogEntry>()
            if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val historyArr = obj.optJSONArray("history")
                if (historyArr != null) {
                    for (i in 0 until historyArr.length()) {
                        val item = historyArr.optJSONObject(i) ?: continue
                        val vName = normalizeVersionName(
                            item.optString("versionName").ifBlank { item.optString("tagName") }
                        )
                        if (vName.isBlank()) continue
                        val vCode = item.optInt("versionCode", inferCiCompatibleVersionCode(vName))
                        val date = item.optString("date").ifBlank { item.optString("publishedAt") }.take(10)
                        val expNew = jsonArrayToStringList(item.optJSONArray("whatsNew"))
                        val expFix = jsonArrayToStringList(item.optJSONArray("whatsFixed"))
                        val rawBody = item.optString("changelog").ifBlank { item.optString("releaseNotes") }
                        val (wNew, wFix) = extractWhatsNewAndFixed(rawBody, expNew, expFix)
                        results += ReleaseChangelogEntry(
                            versionName = vName,
                            versionCode = vCode,
                            publishedAt = date,
                            whatsNew = wNew,
                            whatsFixed = wFix
                        )
                    }
                }
                val topCandidate = parseUpdateManifestJson(trimmed)
                if (topCandidate != null && results.none { it.versionName.equals(topCandidate.versionName, ignoreCase = true) }) {
                    results.add(
                        0,
                        ReleaseChangelogEntry(
                            versionName = topCandidate.versionName,
                            versionCode = topCandidate.versionCode,
                            publishedAt = topCandidate.publishedAt.take(10),
                            whatsNew = topCandidate.whatsNew,
                            whatsFixed = topCandidate.whatsFixed
                        )
                    )
                }
            } else if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until minOf(arr.length(), 6)) {
                    val rel = arr.optJSONObject(i) ?: continue
                    if (rel.optBoolean("draft", false)) continue
                    val vName = normalizeVersionName(rel.optString("tag_name").ifBlank { rel.optString("name") })
                    if (vName.isBlank()) continue
                    val vCode = inferCiCompatibleVersionCode(vName)
                    val date = rel.optString("published_at").take(10)
                    val (wNew, wFix) = extractWhatsNewAndFixed(rel.optString("body"))
                    results += ReleaseChangelogEntry(
                        versionName = vName,
                        versionCode = vCode,
                        publishedAt = date,
                        whatsNew = wNew,
                        whatsFixed = wFix
                    )
                }
            }
            results.distinctBy { it.versionName }.take(6)
        }.getOrDefault(emptyList())
    }

    private fun jsonArrayToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) add(s)
            }
        }
    }

    /**
     * Strictly determines whether [candidate] is newer than the installed app.
     *
     * Rules:
     * - Strips leading 'v'/'V' from version names before comparing.
     * - NEVER treats equal versions ("v1.0.12" vs "1.0.12") as newer when [allowSameVersion] is false.
     * - If both semantic version names are present and `compareSemVer(remote, installed) <= 0`, returns false immediately.
     * - If both `candidate.versionCode > 0` and `installedVersionCode > 0`, requires `candidate.versionCode > installedVersionCode`.
     * - If `versionCode` is absent/0, strictly requires `compareSemVer(remote, installed) > 0`.
     */
    fun isCandidateNewer(
        candidate: SelfUpdateCandidate,
        installedVersionCode: Int,
        installedVersionName: String?,
        allowSameVersion: Boolean = false
    ): Boolean {
        if (allowSameVersion) return true

        val remoteNorm = normalizeVersionName(candidate.versionName.ifBlank { candidate.tagName })
        val installedNorm = normalizeVersionName(installedVersionName)

        // 1. If both version names are known (and installedNorm isn't a dummy "0.0.0"),
        // remote MUST be strictly greater in SemVer ("1.0.12" == "1.0.12" -> false!)
        if (remoteNorm.isNotEmpty() && installedNorm.isNotEmpty() && installedNorm != "0.0.0") {
            if (remoteNorm.equals(installedNorm, ignoreCase = true)) {
                return false
            }
            val semCmp = compareSemVer(remoteNorm, installedNorm)
            if (semCmp <= 0) {
                return false
            }
        }

        // 2. When numeric versionCodes are present on both sides, remote versionCode MUST be strictly greater
        if (candidate.versionCode > 0 && installedVersionCode > 0) {
            return candidate.versionCode > installedVersionCode
        }

        // 3. Fallback when versionCode is absent: strictly compare normalized semantic version names
        return compareSemVer(remoteNorm, installedNorm) > 0
    }

    /**
     * Selects the best update candidate from a list of [GitHubReleaseDto] items.
     */
    fun selectBestUpdate(
        releases: List<GitHubReleaseDto>,
        installedVersionCode: Int,
        includeBeta: Boolean,
        isFullFlavor: Boolean,
        allowSameVersion: Boolean = false,
        installedVersionName: String? = null
    ): SelfUpdateCandidate? {
        val rawReleases = releases.mapNotNull { dto ->
            if (dto.draft == true) return@mapNotNull null
            val tag = dto.tagName?.trim().orEmpty()
            if (tag.isEmpty()) return@mapNotNull null
            val assets = dto.assets.orEmpty().mapNotNull { a ->
                val name = a.name?.trim().orEmpty()
                val url = a.browserDownloadUrl?.trim().orEmpty()
                if (name.isNotEmpty() && url.isNotEmpty()) {
                    Triple(name, url, a.size ?: 0L)
                } else null
            }
            RawGitHubRelease(
                tagName = tag,
                title = dto.name?.trim().orEmpty().ifBlank { tag },
                body = dto.body.orEmpty(),
                htmlUrl = dto.htmlUrl?.trim().orEmpty().ifBlank { RELEASES_WEB_URL },
                publishedAt = dto.publishedAt.orEmpty(),
                isPrerelease = dto.prerelease == true,
                assets = assets
            )
        }
        return selectBestCandidate(
            releases = rawReleases,
            installedVersionCode = installedVersionCode,
            installedVersionName = installedVersionName,
            includeBeta = includeBeta,
            targetFullFlavor = isFullFlavor,
            allowSameVersion = allowSameVersion
        )
    }

    data class RawGitHubRelease(
        val tagName: String,
        val title: String,
        val body: String,
        val htmlUrl: String,
        val publishedAt: String,
        val isPrerelease: Boolean,
        val assets: List<Triple<String, String, Long>>
    )

    fun selectBestCandidate(
        releases: List<RawGitHubRelease>,
        installedVersionCode: Int,
        installedVersionName: String? = null,
        includeBeta: Boolean,
        targetFullFlavor: Boolean,
        allowSameVersion: Boolean = false
    ): SelfUpdateCandidate? {
        val deviceAbis = Build.SUPPORTED_ABIS.map { it.lowercase() }

        val candidates = releases.mapNotNull { release ->
            if (release.isPrerelease && !includeBeta) return@mapNotNull null

            val normalizedVer = normalizeVersionName(release.tagName)
            val parsed = ReleaseVersioning.parseTagOrNull(normalizedVer) ?: return@mapNotNull null
            val inferredCode = inferCiCompatibleVersionCode(normalizedVer)

            val apkAssets = release.assets.filter { (name, _, _) ->
                name.endsWith(".apk", ignoreCase = true)
            }
            if (apkAssets.isEmpty()) return@mapNotNull null

            val chosen = chooseBestApkAsset(
                apkAssets = apkAssets,
                targetFullFlavor = targetFullFlavor,
                deviceAbis = deviceAbis
            ) ?: return@mapNotNull null

            val checksumsAssetUrl = release.assets.firstOrNull { (name, _, _) ->
                name.equals("SHA256SUMS.txt", ignoreCase = true) ||
                    name.endsWith(".sha256", ignoreCase = true)
            }?.second ?: defaultChecksumsUrl(release.tagName)

            val expectedSha = extractSha256FromReleaseBody(release.body, chosen.first)
            val (whatsNew, whatsFixed) = extractWhatsNewAndFixed(release.body)
            val cleanNotes = formatCleanReleaseNotes(whatsNew, whatsFixed)
            val flavorLabel = if (chosen.first.lowercase().contains("lite")) "Lite" else "Release"

            val candidate = SelfUpdateCandidate(
                tagName = release.tagName,
                releaseName = release.title.ifBlank { "A2Z DroidHub v${parsed.versionName}" },
                versionName = parsed.versionName,
                versionCode = inferredCode,
                isPrerelease = release.isPrerelease,
                releaseNotes = cleanNotes,
                whatsNew = whatsNew,
                whatsFixed = whatsFixed,
                releaseUrl = release.htmlUrl,
                publishedAt = release.publishedAt,
                assetName = chosen.first,
                assetDownloadUrl = chosen.second,
                assetSizeBytes = chosen.third,
                expectedSha256 = expectedSha,
                checksumsUrl = checksumsAssetUrl,
                flavorLabel = flavorLabel
            )

            if (!isCandidateNewer(
                    candidate = candidate,
                    installedVersionCode = installedVersionCode,
                    installedVersionName = installedVersionName,
                    allowSameVersion = allowSameVersion
                )
            ) {
                return@mapNotNull null
            }

            candidate
        }

        return candidates.maxWithOrNull(
            compareBy<SelfUpdateCandidate> { ReleaseVersioning.parseTag(it.versionName) }
                .thenBy { it.versionCode }
        )
    }

    private fun chooseBestApkAsset(
        apkAssets: List<Triple<String, String, Long>>,
        targetFullFlavor: Boolean,
        deviceAbis: List<String>
    ): Triple<String, String, Long>? {
        val primaryAbi = deviceAbis.firstOrNull().orEmpty()
        return apkAssets.maxByOrNull { (name, _, _) ->
            val lower = name.lowercase()
            var score = 0
            if (lower == "a2z-droidhub-latest.apk") score += 60
            if (lower.startsWith("a2z-droidhub-v")) score += 55
            if (targetFullFlavor) {
                if (lower.contains("full") || (!lower.contains("lite") && lower.contains("release"))) score += 45
                if (lower.contains("lite")) score -= 45
            } else {
                if (lower.contains("lite")) score += 65
                if (lower.contains("full")) score -= 30
            }
            if (lower.contains("universal") || (!lower.contains("arm64") && !lower.contains("armeabi") && !lower.contains("x86"))) {
                score += 20
            }
            if (primaryAbi.isNotEmpty() && lower.contains(primaryAbi)) {
                score += 30
            }
            if (lower.contains("signed") || lower.contains("release")) {
                score += 10
            }
            if (lower.contains("unsigned") || lower.contains("debug")) {
                score -= 25
            }
            score
        }
    }

    fun parseReleaseTagFromRedirectUrl(url: String): String? {
        val marker = "/releases/tag/"
        val idx = url.indexOf(marker, ignoreCase = true)
        if (idx < 0) return null
        return url.substring(idx + marker.length)
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore('/')
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    fun extractChangelogFromReleaseHtml(html: String): String {
        if (html.isBlank()) return ""
        val match = Regex(
            """(?is)<div[^>]*class="[^"]*markdown-body[^"]*"[^>]*>(.*?)</div>"""
        ).find(html)
        val rawFragment = match?.groupValues?.getOrNull(1) ?: return ""
        val plain = rawFragment
            .replace(Regex("""(?i)<li[^>]*>"""), "\n• ")
            .replace(Regex("""(?i)<br\s*/?>|</p>|</div>|</h\d>"""), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
        val (whatsNew, whatsFixed) = extractWhatsNewAndFixed(plain)
        return formatCleanReleaseNotes(whatsNew, whatsFixed)
    }

    fun expandedAssetsUrl(tag: String): String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/expanded_assets/$tag"

    fun extractApkAssetFromHtml(html: String, tag: String): Pair<String, String> {
        val hrefMatch = Regex(
            """href="(/[^"]+/releases/download/[^"]+\.apk)""""
        ).find(html)
        if (hrefMatch != null) {
            val relPath = hrefMatch.groupValues[1]
            val assetName = relPath.substringAfterLast('/')
            return assetName to "https://github.com$relPath"
        }
        val cleanVer = normalizeVersionName(tag)
        val fallbackName = "A2Z-DroidHub-v$cleanVer.apk"
        return fallbackName to "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tag/$fallbackName"
    }

    fun defaultChecksumsUrl(tag: String): String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tag/SHA256SUMS.txt"

    fun formatRateLimitError(remaining: String?, resetEpoch: String?): String =
        "GitHub API rate limit reached (remaining=${remaining ?: "0"}). Using rate-limit-free release channel."

    fun parseSha256Sums(raw: String?, assetName: String): String? {
        if (raw.isNullOrBlank()) return null
        return extractSha256FromReleaseBody(raw, assetName)
    }

    fun extractSha256FromReleaseBody(body: String, assetName: String): String? {
        if (body.isBlank()) return null
        SHA256_LINE_REGEX.findAll(body).forEach { m ->
            val hash = m.groupValues[1].lowercase()
            val file = m.groupValues[2].substringAfterLast('/')
            if (file.equals(assetName, ignoreCase = true)) {
                return hash
            }
        }
        INLINE_SHA256_REGEX.find(body)?.let { m ->
            return m.groupValues[1].lowercase()
        }
        val allHashes = Regex("""(?i)\b([a-f0-9]{64})\b""").findAll(body).map { it.groupValues[1].lowercase() }.toList()
        return if (allHashes.size == 1) allHashes.first() else null
    }

    /**
     * Reads the archive versionCode of a cached APK file on disk, or 0 if unreadable.
     */
    fun getApkArchiveVersionCode(context: Context, apkFile: File): Int {
        if (!apkFile.exists() || apkFile.length() <= 0L) return 0
        return runCatching {
            val pm = context.packageManager
            val info: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
            info?.let { PackageInfoCompat.getLongVersionCode(it).toInt() } ?: 0
        }.getOrDefault(0)
    }

    /**
     * Runs the 5-point pre-install verification on a downloaded APK file.
     */
    @Suppress("DEPRECATION")
    fun inspectAndVerifyApk(
        context: Context,
        apkFile: File,
        expectedSha256: String?,
        allowSameVersion: Boolean = false,
        expectedSizeBytes: Long = 0L
    ): SelfUpdateVerificationReport {
        val pm = context.packageManager
        val installedPkg = context.packageName
        val installedInfo = getPackageInfoCompat(pm, installedPkg)
        val installedVersionName = normalizeVersionName(installedInfo?.versionName ?: "1.0.0")
        val installedVersionCode = installedInfo?.let {
            PackageInfoCompat.getLongVersionCode(it).toInt()
        } ?: 0
        val installedCertSha = getInstalledCertSha256(context)
        val deviceAbis = Build.SUPPORTED_ABIS.toList()
        val deviceSdk = Build.VERSION.SDK_INT

        val computedFileSha = if (apkFile.exists() && apkFile.length() > 0L) {
            computeFileSha256(apkFile)
        } else {
            ""
        }

        val sizeMatches = expectedSizeBytes <= 0L || apkFile.length() == expectedSizeBytes
        val shaMatches = expectedSha256.isNullOrBlank() ||
            computedFileSha.equals(expectedSha256.trim(), ignoreCase = true)

        if (!apkFile.exists() || apkFile.length() < 32_768L || !shaMatches || !sizeMatches) {
            return SelfUpdateVerificationReport(
                packageMatches = false,
                installedPackage = installedPkg,
                apkPackage = "",
                versionIsNewer = false,
                installedVersionName = installedVersionName,
                installedVersionCode = installedVersionCode,
                apkVersionName = "",
                apkVersionCode = 0,
                sameSigningKey = false,
                installedCertSha256 = installedCertSha,
                apkCertSha256 = "",
                abiCompatible = false,
                supportedAbis = deviceAbis,
                apkAbis = emptyList(),
                minSdkCompatible = false,
                deviceSdk = deviceSdk,
                apkMinSdk = 0,
                sha256Verified = shaMatches && !expectedSha256.isNullOrBlank(),
                computedFileSha256 = computedFileSha,
                expectedFileSha256 = expectedSha256,
                sizeMatches = sizeMatches,
                failureType = SelfUpdateFailureType.CORRUPTED_FILE,
                errorReason = when {
                    !sizeMatches -> "APK file size (${apkFile.length()} bytes) does not match expected size ($expectedSizeBytes bytes)."
                    !shaMatches -> "SHA-256 mismatch (expected ${expectedSha256?.take(12)}..., got ${computedFileSha.take(12)}...)"
                    else -> "Downloaded APK file is incomplete or unreadable."
                }
            )
        }

        val archiveFlags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val archiveInfo: PackageInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(archiveFlags.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, archiveFlags)
            }
        }.getOrNull()

        if (archiveInfo == null) {
            return SelfUpdateVerificationReport(
                packageMatches = false,
                installedPackage = installedPkg,
                apkPackage = "",
                versionIsNewer = false,
                installedVersionName = installedVersionName,
                installedVersionCode = installedVersionCode,
                apkVersionName = "",
                apkVersionCode = 0,
                sameSigningKey = false,
                installedCertSha256 = installedCertSha,
                apkCertSha256 = "",
                abiCompatible = false,
                supportedAbis = deviceAbis,
                apkAbis = emptyList(),
                minSdkCompatible = false,
                deviceSdk = deviceSdk,
                apkMinSdk = 0,
                sha256Verified = !expectedSha256.isNullOrBlank(),
                computedFileSha256 = computedFileSha,
                expectedFileSha256 = expectedSha256,
                sizeMatches = true,
                failureType = SelfUpdateFailureType.CORRUPTED_FILE,
                errorReason = "Android PackageManager could not parse the downloaded APK."
            )
        }

        val apkPackage = archiveInfo.packageName.orEmpty()
        val apkVersionName = normalizeVersionName(archiveInfo.versionName)
        val apkVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo).toInt()
        val apkMinSdk = archiveInfo.applicationInfo?.minSdkVersion ?: 24
        val apkCertSha = extractArchiveCertSha256(pm, apkFile.absolutePath, archiveInfo)
        val apkAbis = inspectApkNativeAbis(apkFile)

        val packageMatches = apkPackage == installedPkg
        val semVerCmp = compareSemVer(apkVersionName, installedVersionName)
        val versionIsNewer = if (allowSameVersion) {
            apkVersionCode >= installedVersionCode || semVerCmp >= 0
        } else {
            apkVersionCode > installedVersionCode &&
                (apkVersionName.isBlank() || installedVersionName.isBlank() || semVerCmp > 0)
        }
        val sameSigningKey = installedCertSha.isNotBlank() &&
            apkCertSha.isNotBlank() &&
            installedCertSha.equals(apkCertSha, ignoreCase = true)
        val abiCompatible = apkAbis.isEmpty() || apkAbis.any { abi ->
            deviceAbis.any { it.equals(abi, ignoreCase = true) }
        }
        val minSdkCompatible = apkMinSdk <= deviceSdk

        val (failure, reason) = when {
            !packageMatches -> SelfUpdateFailureType.PACKAGE_MISMATCH to
                "APK package ($apkPackage) does not match installed app ($installedPkg)."
            !sameSigningKey -> SelfUpdateFailureType.DIFFERENT_SIGNING_KEY to
                "Installed app key (${installedCertSha.replace(":", "").take(8)}) differs from update APK key (${apkCertSha.replace(":", "").take(8)})."
            !versionIsNewer -> SelfUpdateFailureType.VERSION_NOT_NEWER to
                "Update APK (v$apkVersionName / $apkVersionCode) is not newer than installed (v$installedVersionName / $installedVersionCode)."
            !abiCompatible -> SelfUpdateFailureType.ABI_INCOMPATIBLE to
                "APK native ABIs (${apkAbis.joinToString()}) do not match device (${deviceAbis.joinToString()})."
            !minSdkCompatible -> SelfUpdateFailureType.MIN_SDK_TOO_HIGH to
                "APK requires Android SDK $apkMinSdk (device is SDK $deviceSdk)."
            else -> SelfUpdateFailureType.NONE to null
        }

        return SelfUpdateVerificationReport(
            packageMatches = packageMatches,
            installedPackage = installedPkg,
            apkPackage = apkPackage,
            versionIsNewer = versionIsNewer,
            installedVersionName = installedVersionName,
            installedVersionCode = installedVersionCode,
            apkVersionName = apkVersionName,
            apkVersionCode = apkVersionCode,
            sameSigningKey = sameSigningKey,
            installedCertSha256 = installedCertSha,
            apkCertSha256 = apkCertSha,
            abiCompatible = abiCompatible,
            supportedAbis = deviceAbis,
            apkAbis = apkAbis,
            minSdkCompatible = minSdkCompatible,
            deviceSdk = deviceSdk,
            apkMinSdk = apkMinSdk,
            sha256Verified = !expectedSha256.isNullOrBlank(),
            computedFileSha256 = computedFileSha,
            expectedFileSha256 = expectedSha256,
            sizeMatches = true,
            failureType = failure,
            errorReason = reason
        )
    }

    fun getInstalledCertSha256(context: Context): String {
        val pm = context.packageManager
        val info = getPackageInfoCompat(pm, context.packageName) ?: return ""
        return extractPackageInfoCertSha256(info)
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractPackageInfoCertSha256(info: PackageInfo): String {
        return runCatching {
            val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                    else signingInfo.signingCertificateHistory
                } else null
                sigs?.firstOrNull()?.toByteArray() ?: info.signatures?.firstOrNull()?.toByteArray()
            } else {
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""
            sha256ColonHex(bytes)
        }.getOrDefault("")
    }

    @Suppress("DEPRECATION")
    private fun extractArchiveCertSha256(
        pm: PackageManager,
        apkPath: String,
        archiveInfo: PackageInfo
    ): String {
        val direct = extractPackageInfoCertSha256(archiveInfo)
        if (direct.isNotBlank()) return direct

        val fallbackInfo = runCatching {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }.getOrNull()
        if (fallbackInfo != null) {
            val fromFallback = extractPackageInfoCertSha256(fallbackInfo)
            if (fromFallback.isNotBlank()) return fromFallback
        }

        return extractCertDigestFromZip(File(apkPath))
    }

    private fun extractCertDigestFromZip(apkFile: File): String {
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entry = zip.entries().asSequence().firstOrNull { e ->
                    val name = e.name.uppercase()
                    name.startsWith("META-INF/") &&
                        (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC"))
                } ?: return@use ""
                zip.getInputStream(entry).use { stream ->
                    val certFactory = java.security.cert.CertificateFactory.getInstance("X.509")
                    val certs = certFactory.generateCertificates(stream)
                    val firstCert = certs.firstOrNull() ?: return@use ""
                    sha256ColonHex(firstCert.encoded)
                }
            }
        }.getOrDefault("")
    }

    private fun inspectApkNativeAbis(apkFile: File): List<String> {
        return runCatching {
            val abis = linkedSetOf<String>()
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.startsWith("lib/") && name.endsWith(".so")) {
                        val parts = name.split('/')
                        if (parts.size >= 3 && parts[1].isNotBlank()) {
                            abis.add(parts[1])
                        }
                    }
                }
            }
            abis.toList()
        }.getOrDefault(emptyList())
    }

    fun computeFileSha256(file: File): String {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = fis.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    private fun sha256ColonHex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun getInstallerInfo(context: Context): Pair<String?, String> {
        val pm = context.packageManager
        val pkg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()

        val display = when (pkg) {
            null, "" -> "Sideloaded / Direct APK"
            context.packageName -> "A2Z DroidHub Self-Updater"
            "com.android.vending" -> "Google Play Store"
            "com.google.android.packageinstaller", "com.android.packageinstaller" -> "Android Package Installer"
            "org.fdroid.fdroid" -> "F-Droid"
            "com.looker.droidify" -> "Droid-ify"
            "dev.imranr.obtainium" -> "Obtainium"
            else -> pkg
        }
        return pkg to display
    }

    fun getLastUpdateTimeMs(context: Context): Long {
        return runCatching {
            getPackageInfoCompat(context.packageManager, context.packageName)?.lastUpdateTime ?: 0L
        }.getOrDefault(0L)
    }

    fun hasUpdateWithoutUserActionPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            context.checkSelfPermission("android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION") ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun evaluateSilentUpdateSupport(context: Context, shizukuReady: Boolean): Pair<Boolean, String> {
        if (shizukuReady) {
            return true to "Shizuku Pro installer is active — updates can install with zero prompts."
        }
        val (installerPkg, _) = getInstallerInfo(context)
        val canInstall = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            installerPkg == context.packageName &&
            canInstall
        ) {
            return true to "A2Z DroidHub is the installer-of-record on Android 12+; USER_ACTION_NOT_REQUIRED is enabled."
        }
        return false to "Standard Android 1-tap confirmation will be used (or enable Shizuku for silent updates)."
    }

    fun classifyInstallResult(status: Int, statusMessage: String?): SelfUpdateFailureType {
        val msg = statusMessage.orEmpty()
        val upper = msg.uppercase()
        return when {
            status == PackageInstaller.STATUS_SUCCESS -> SelfUpdateFailureType.NONE
            status == PackageInstaller.STATUS_FAILURE_ABORTED ||
                upper.contains("ABORTED") || upper.contains("CANCEL") ->
                SelfUpdateFailureType.USER_CANCELLED
            upper.contains("UPDATE_INCOMPATIBLE") ||
                upper.contains("SIGNATURES_DO_NOT_MATCH") ||
                upper.contains("INCONSISTENT_CERTIFICATES") ->
                SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
            upper.contains("VERSION_DOWNGRADE") ->
                SelfUpdateFailureType.VERSION_NOT_NEWER
            status == PackageInstaller.STATUS_FAILURE_CONFLICT ->
                SelfUpdateFailureType.DIFFERENT_SIGNING_KEY
            status == PackageInstaller.STATUS_FAILURE_STORAGE ||
                upper.contains("INSUFFICIENT_STORAGE") ->
                SelfUpdateFailureType.INSUFFICIENT_STORAGE
            status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ||
                upper.contains("NO_MATCHING_ABIS") ||
                upper.contains("CPU_ABI") ->
                SelfUpdateFailureType.ABI_INCOMPATIBLE
            upper.contains("OLDER_SDK") ->
                SelfUpdateFailureType.MIN_SDK_TOO_HIGH
            status == PackageInstaller.STATUS_FAILURE_BLOCKED ||
                upper.contains("VERIFICATION") ||
                upper.contains("PLAY_PROTECT") ||
                upper.contains("BLOCKED") ->
                SelfUpdateFailureType.PLAY_PROTECT_BLOCKED
            status == PackageInstaller.STATUS_FAILURE_INVALID ||
                upper.contains("INVALID_APK") ||
                upper.contains("PARSE_FAILED") ->
                SelfUpdateFailureType.CORRUPTED_FILE
            else -> SelfUpdateFailureType.UNKNOWN
        }
    }
}
