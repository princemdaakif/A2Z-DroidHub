package com.example.feature.store

import android.os.Build
import com.example.data.remote.GitHubAssetDto
import com.example.data.remote.GitHubReleaseDto

enum class VersionDecision {
    UPDATE_AVAILABLE,
    UP_TO_DATE,
    UNKNOWN
}

data class VersionEvaluation(
    val decision: VersionDecision,
    val installedNormalized: String,
    val remoteNormalized: String,
    val parsedInstalled: String,
    val parsedRemote: String,
    val sourceUsed: String,
    val reason: String
)

data class ExtractedRemoteVersion(
    val version: String?,
    val buildTag: String,
    val sourceUsed: String,
    val versionCode: Long? = null
)

object VersionComparator {
    private val sha256Regex = Regex("\\b([a-fA-F0-9]{64})\\b")
    private val installableExtensions = listOf(".apk", ".apks", ".xapk", ".apkm")
    private val defaultVersionRegex = Regex("v?(\\d+(?:\\.\\d+)+(?:-[A-Za-z0-9.]+)?)")
    private val versionCodeRegex = Regex("(?:vc|version[_-]?code|code)[=:\\s_-]*(\\d{4,})", RegexOption.IGNORE_CASE)
    private val pureDate8Regex = Regex("^(20\\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])$")

    sealed class VersionToken : Comparable<VersionToken> {
        data class Num(val value: Long) : VersionToken() {
            override fun compareTo(other: VersionToken): Int = when (other) {
                is Num -> value.compareTo(other.value)
                is PreRelease -> 1 // Numeric component beats pre-release qualifier
                is PostRelease -> -1
                is Word -> 1
            }
        }

        data class PreRelease(val rank: Int, val raw: String) : VersionToken() {
            override fun compareTo(other: VersionToken): Int = when (other) {
                is PreRelease -> {
                    val r = rank.compareTo(other.rank)
                    if (r != 0) r else raw.compareTo(other.raw, ignoreCase = true)
                }
                is Num -> -1
                is PostRelease -> -1
                is Word -> -1
            }
        }

        data class PostRelease(val rank: Int, val raw: String) : VersionToken() {
            override fun compareTo(other: VersionToken): Int = when (other) {
                is PostRelease -> {
                    val r = rank.compareTo(other.rank)
                    if (r != 0) r else raw.compareTo(other.raw, ignoreCase = true)
                }
                else -> 1
            }
        }

        data class Word(val raw: String) : VersionToken() {
            override fun compareTo(other: VersionToken): Int = when (other) {
                is Word -> raw.compareTo(other.raw, ignoreCase = true)
                is PreRelease -> 1
                is PostRelease -> -1
                is Num -> -1
            }
        }
    }

    data class ParsedVersion(
        val raw: String,
        val normalized: String,
        val tokens: List<VersionToken>,
        val isDateScheme: Boolean
    ) {
        val isValid: Boolean
            get() = tokens.any { it is VersionToken.Num }

        fun summary(): String {
            if (!isValid) return "unparseable"
            return tokens.joinToString(".") { token ->
                when (token) {
                    is VersionToken.Num -> token.value.toString()
                    is VersionToken.PreRelease -> token.raw
                    is VersionToken.PostRelease -> token.raw
                    is VersionToken.Word -> token.raw
                }
            }
        }
    }

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .removeSuffix(".apk")
            .removeSuffix(".apks")
            .removeSuffix(".xapk")
            .removeSuffix(".apkm")
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("+")
            .trim()
    }

    fun parseVersion(raw: String?): ParsedVersion? {
        val norm = normalize(raw)
        if (norm.isBlank()) return null

        // Split on separators (., -, _, /, whitespace) and letter<->digit boundaries
        val rawParts = norm
            .replace(Regex("([a-zA-Z])([0-9])"), "$1.$2")
            .replace(Regex("([0-9])([a-zA-Z])"), "$1.$2")
            .split(Regex("[._\\-/\\s]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (rawParts.isEmpty()) return null

        val expanded = mutableListOf<VersionToken>()
        var isDate = false
        for (part in rawParts) {
            val dateMatch = pureDate8Regex.matchEntire(part)
            if (dateMatch != null) {
                isDate = true
                expanded += VersionToken.Num(dateMatch.groupValues[1].toLong())
                expanded += VersionToken.Num(dateMatch.groupValues[2].toLong())
                expanded += VersionToken.Num(dateMatch.groupValues[3].toLong())
                continue
            }
            val num = part.toLongOrNull()
            if (num != null) {
                expanded += VersionToken.Num(num)
            } else {
                val lower = part.lowercase()
                val preRank = qualifierPreRank(lower)
                val postRank = qualifierPostRank(lower)
                when {
                    preRank != null -> expanded += VersionToken.PreRelease(preRank, lower)
                    postRank != null -> expanded += VersionToken.PostRelease(postRank, lower)
                    else -> expanded += VersionToken.Word(lower)
                }
            }
        }

        // Detect YYYY.MM.DD date-style scheme
        if (!isDate && expanded.size >= 3) {
            val n0 = (expanded[0] as? VersionToken.Num)?.value
            val n1 = (expanded[1] as? VersionToken.Num)?.value
            val n2 = (expanded[2] as? VersionToken.Num)?.value
            if (n0 != null && n1 != null && n2 != null &&
                n0 in 2015L..2100L && n1 in 1L..12L && n2 in 1L..31L
            ) {
                isDate = true
            }
        }

        val parsed = ParsedVersion(
            raw = raw.orEmpty(),
            normalized = norm,
            tokens = expanded,
            isDateScheme = isDate
        )
        return if (parsed.isValid) parsed else null
    }

    private fun qualifierPreRank(token: String): Int? = when {
        token in setOf("dev", "devel", "nightly", "snapshot", "canary", "ci") -> -4
        token in setOf("a", "alpha", "prealpha") -> -3
        token in setOf("b", "beta") -> -2
        token in setOf("rc", "pre", "prerelease", "preview") -> -1
        else -> null
    }

    private fun qualifierPostRank(token: String): Int? = when {
        token in setOf("p", "patch", "fix", "hotfix", "rev") -> 1
        else -> null
    }

    /**
     * Standard comparison between version [leftRaw] and [rightRaw].
     * Returns negative if left < right, positive if left > right, 0 if equal, null if unparseable/incompatible.
     */
    fun compareVersions(leftRaw: String?, rightRaw: String?): Int? {
        val left = parseVersion(leftRaw) ?: return null
        val right = parseVersion(rightRaw) ?: return null
        if (left.isDateScheme != right.isDateScheme) return null

        val maxLen = maxOf(left.tokens.size, right.tokens.size)
        for (i in 0 until maxLen) {
            val a = left.tokens.getOrNull(i)
            val b = right.tokens.getOrNull(i)
            if (a == null && b == null) return 0
            if (a == null) {
                // left ended, right continues:
                // 7.4.1 vs 7.4.1-dev.7 -> left (stable) > right (dev), return +1
                // 7.4.1 vs 7.4.1-hotfix.1 -> left < right, return -1
                // 7.4.1 vs 7.4.1.0 -> equal if remaining are zeros
                // 7.4.1 vs 7.4.1.2 -> left < right, return -1
                return when (b) {
                    is VersionToken.PreRelease -> 1
                    is VersionToken.PostRelease -> -1
                    is VersionToken.Num -> {
                        val rightTailHasNonZero = (i until right.tokens.size).any { idx ->
                            val tk = right.tokens[idx]
                            tk is VersionToken.Num && tk.value > 0L
                        }
                        val rightTailPre = right.tokens[i] is VersionToken.PreRelease
                        when {
                            rightTailPre -> 1
                            rightTailHasNonZero -> -1
                            else -> 0
                        }
                    }
                    is VersionToken.Word -> {
                        // Neutral tag suffix like "-foss" vs no suffix: compare as older or equal?
                        // If only trailing word differs with no number, treat word suffix as minor/non-numeric
                        -1
                    }
                    null -> 0
                }
            }
            if (b == null) {
                return when (a) {
                    is VersionToken.PreRelease -> -1
                    is VersionToken.PostRelease -> 1
                    is VersionToken.Num -> {
                        val leftTailHasNonZero = (i until left.tokens.size).any { idx ->
                            val tk = left.tokens[idx]
                            tk is VersionToken.Num && tk.value > 0L
                        }
                        if (leftTailHasNonZero) 1 else 0
                    }
                    is VersionToken.Word -> 1
                }
            }
            val cmp = a.compareTo(b)
            if (cmp != 0) return cmp
        }
        return 0
    }

    fun evaluate(
        installedRaw: String?,
        remoteRaw: String?,
        installedVersionCode: Long = 0L,
        remoteVersionCode: Long? = null,
        versionSourceUsed: String = "asset_name",
        installedBuildTag: String? = null,
        remoteBuildTag: String? = null,
        packageName: String = "",
        assetName: String? = null,
        allowBetaDev: Boolean = false
    ): VersionEvaluation {
        val instNorm = normalize(installedRaw)
        val remoteNorm = normalize(remoteRaw)
        val parsedInst = parseVersion(installedRaw)
        val parsedRemote = parseVersion(remoteRaw)

        if (installedRaw.isNullOrBlank()) {
            return VersionEvaluation(
                decision = VersionDecision.UP_TO_DATE,
                installedNormalized = "",
                remoteNormalized = remoteNorm,
                parsedInstalled = "none",
                parsedRemote = parsedRemote?.summary() ?: remoteNorm.ifBlank { "none" },
                sourceUsed = versionSourceUsed,
                reason = "App is not installed"
            )
        }

        if (remoteRaw.isNullOrBlank() && (remoteVersionCode == null || remoteVersionCode <= 0L)) {
            return VersionEvaluation(
                decision = VersionDecision.UNKNOWN,
                installedNormalized = instNorm,
                remoteNormalized = "",
                parsedInstalled = parsedInst?.summary() ?: "unparseable",
                parsedRemote = "none",
                sourceUsed = versionSourceUsed,
                reason = "Remote version could not be read"
            )
        }

        if (parsedInst == null || parsedRemote == null) {
            if (installedVersionCode > 0L && remoteVersionCode != null && remoteVersionCode > 0L) {
                val vcNewer = remoteVersionCode > installedVersionCode
                return VersionEvaluation(
                    decision = if (vcNewer) VersionDecision.UPDATE_AVAILABLE else VersionDecision.UP_TO_DATE,
                    installedNormalized = instNorm,
                    remoteNormalized = remoteNorm,
                    parsedInstalled = "vc:$installedVersionCode",
                    parsedRemote = "vc:$remoteVersionCode",
                    sourceUsed = "version_code",
                    reason = if (vcNewer) {
                        "Version code $remoteVersionCode > $installedVersionCode"
                    } else {
                        "Version code $remoteVersionCode <= $installedVersionCode"
                    }
                )
            }
            return VersionEvaluation(
                decision = VersionDecision.UNKNOWN,
                installedNormalized = instNorm,
                remoteNormalized = remoteNorm,
                parsedInstalled = parsedInst?.summary() ?: "unparseable ($instNorm)",
                parsedRemote = parsedRemote?.summary() ?: "unparseable ($remoteNorm)",
                sourceUsed = versionSourceUsed,
                reason = "Version could not be parsed (${installedRaw} vs ${remoteRaw ?: "null"})"
            )
        }

        // Check scheme mismatch (e.g. date scheme vs semver, or huge major version divergence when versionCode exists)
        val schemeDiffers = parsedInst.isDateScheme != parsedRemote.isDateScheme
        if (schemeDiffers) {
            if (installedVersionCode > 0L && remoteVersionCode != null && remoteVersionCode > 0L) {
                val vcNewer = remoteVersionCode > installedVersionCode
                return VersionEvaluation(
                    decision = if (vcNewer) VersionDecision.UPDATE_AVAILABLE else VersionDecision.UP_TO_DATE,
                    installedNormalized = instNorm,
                    remoteNormalized = remoteNorm,
                    parsedInstalled = "${parsedInst.summary()} (vc:$installedVersionCode)",
                    parsedRemote = "${parsedRemote.summary()} (vc:$remoteVersionCode)",
                    sourceUsed = "version_code",
                    reason = if (vcNewer) {
                        "Version scheme differs; versionCode $remoteVersionCode > $installedVersionCode"
                    } else {
                        "Version scheme differs; versionCode $remoteVersionCode <= $installedVersionCode"
                    }
                )
            }
            return VersionEvaluation(
                decision = VersionDecision.UNKNOWN,
                installedNormalized = instNorm,
                remoteNormalized = remoteNorm,
                parsedInstalled = parsedInst.summary(),
                parsedRemote = parsedRemote.summary(),
                sourceUsed = versionSourceUsed,
                reason = "Version scheme differs (${parsedInst.summary()} vs ${parsedRemote.summary()})"
            )
        }

        if (packageName.isNotBlank() &&
            !allowBetaDev &&
            ReleaseChannelFilter.isAbnormalMajorJump(installedRaw, remoteRaw, packageName, assetName)
        ) {
            return VersionEvaluation(
                decision = VersionDecision.UNKNOWN,
                installedNormalized = instNorm,
                remoteNormalized = remoteNorm,
                parsedInstalled = parsedInst.summary(),
                parsedRemote = parsedRemote.summary(),
                sourceUsed = versionSourceUsed,
                reason = "Rejected abnormal major version jump (${parsedInst.summary()} vs ${parsedRemote.summary()})"
            )
        }

        val cmp = compareVersions(installedRaw, remoteRaw)
        if (cmp == null) {
            return VersionEvaluation(
                decision = VersionDecision.UNKNOWN,
                installedNormalized = instNorm,
                remoteNormalized = remoteNorm,
                parsedInstalled = parsedInst.summary(),
                parsedRemote = parsedRemote.summary(),
                sourceUsed = versionSourceUsed,
                reason = "Unable to compare parsed tokens"
            )
        }

        if (cmp < 0) {
            if (!allowBetaDev && ReleaseChannelFilter.isUnstableVersionString(remoteRaw)) {
                return VersionEvaluation(
                    decision = VersionDecision.UP_TO_DATE,
                    installedNormalized = instNorm,
                    remoteNormalized = remoteNorm,
                    parsedInstalled = parsedInst.summary(),
                    parsedRemote = parsedRemote.summary(),
                    sourceUsed = versionSourceUsed,
                    reason = "Ignored unstable pre-release ${parsedRemote.summary()} on stable channel"
                )
            }
            return VersionEvaluation(
                decision = VersionDecision.UPDATE_AVAILABLE,
                installedNormalized = instNorm,
                remoteNormalized = remoteNorm,
                parsedInstalled = parsedInst.summary(),
                parsedRemote = parsedRemote.summary(),
                sourceUsed = versionSourceUsed,
                reason = "Remote ${parsedRemote.summary()} > installed ${parsedInst.summary()}"
            )
        }

        if (cmp == 0 && !installedBuildTag.isNullOrBlank() && !remoteBuildTag.isNullOrBlank()) {
            val buildCmp = compareVersions(installedBuildTag, remoteBuildTag)
            if (buildCmp != null && buildCmp < 0) {
                return VersionEvaluation(
                    decision = VersionDecision.UPDATE_AVAILABLE,
                    installedNormalized = instNorm,
                    remoteNormalized = remoteNorm,
                    parsedInstalled = "${parsedInst.summary()} [build ${normalize(installedBuildTag)}]",
                    parsedRemote = "${parsedRemote.summary()} [build ${normalize(remoteBuildTag)}]",
                    sourceUsed = versionSourceUsed,
                    reason = "Same app version ${parsedInst.summary()}, newer build tag ${normalize(remoteBuildTag)} > ${normalize(installedBuildTag)}"
                )
            }
        }

        val reason = when {
            cmp == 0 && !installedBuildTag.isNullOrBlank() && !remoteBuildTag.isNullOrBlank() ->
                "Matches app ${parsedInst.summary()} and build ${normalize(remoteBuildTag)}"
            cmp == 0 -> "Same version (${parsedInst.summary()})"
            else -> "Installed ${parsedInst.summary()} >= remote ${parsedRemote.summary()}"
        }

        return VersionEvaluation(
            decision = VersionDecision.UP_TO_DATE,
            installedNormalized = instNorm,
            remoteNormalized = remoteNorm,
            parsedInstalled = parsedInst.summary(),
            parsedRemote = parsedRemote.summary(),
            sourceUsed = versionSourceUsed,
            reason = reason
        )
    }

    fun isNewer(installedRaw: String?, latestRaw: String?): Boolean {
        val cmp = compareVersions(installedRaw, latestRaw) ?: return false
        return cmp < 0
    }

    /**
     * Extracts the real app version using [versionRegexPattern] (appVersionRegex).
     * Never uses release.tagName as an app version; instead searches in priority order
     * across matched asset name, release title, release notes, and fallback asset filenames.
     * The raw release tag is preserved separately in [ExtractedRemoteVersion.buildTag].
     */
    fun extractVersionFromSource(
        release: GitHubReleaseDto,
        bestAsset: GitHubAssetDto?,
        versionSource: String,
        versionRegexPattern: String,
        allAssets: List<GitHubAssetDto> = release.assets,
        assetNameRegexPattern: String = ""
    ): ExtractedRemoteVersion {
        val compiledRegex = versionRegexPattern.takeIf { it.isNotBlank() }?.let {
            runCatching { Regex(it) }.getOrNull()
        } ?: defaultVersionRegex

        val buildTag = release.tagName.ifBlank { release.name.orEmpty() }.trim()
        val parsedVc = findVersionCode(bestAsset?.name, release.name, release.body)

        fun stripExtension(name: String): String =
            name.replace(Regex("\\.(?:apk|apks|xapk|apkm)$", RegexOption.IGNORE_CASE), "")

        fun applyRegex(candidate: String?, isFilename: Boolean = false): String? {
            if (candidate.isNullOrBlank()) return null
            val cleaned = if (isFilename) stripExtension(candidate) else candidate
            val matches = compiledRegex.findAll(cleaned).mapNotNull { m ->
                (m.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: m.value).trim()
            }.toList()
            if (matches.isEmpty()) return null
            if (matches.size == 1) return normalize(matches.first())
            // If title/notes/filename contains both a small patch tag (e.g. 2.4.0) and app version (e.g. 21.35.448), pick largest major
            return normalize(
                matches.maxByOrNull { m ->
                    val major = m.removePrefix("v").removePrefix("V").substringBefore(".").toLongOrNull() ?: 0L
                    major
                } ?: matches.last()
            )
        }

        val fallbackFileCandidates = allAssets
            .filter { isInstallableAssetName(it.name) && it.name != bestAsset?.name }
            .let { extras ->
                val assetRegex = assetNameRegexPattern.takeIf { it.isNotBlank() }?.let {
                    runCatching { Regex(it) }.getOrNull()
                }
                if (assetRegex != null) {
                    val matched = extras.filter { assetRegex.containsMatchIn(it.name) }
                    matched.ifEmpty { extras }
                } else {
                    extras
                }
            }

        val sourceOrder: List<Pair<String, String?>> = when (versionSource.lowercase()) {
            "release_name" -> listOf(
                "release_name" to release.name,
                "release_notes" to release.body,
                "asset_name" to bestAsset?.name
            )
            "version_code" -> listOf(
                "version_code" to (parsedVc?.toString()),
                "asset_name" to bestAsset?.name,
                "release_name" to release.name,
                "release_notes" to release.body
            )
            else -> listOf(
                "asset_name" to bestAsset?.name,
                "release_name" to release.name,
                "release_notes" to release.body
            )
        }

        for ((sourceLabel, text) in sourceOrder) {
            if (sourceLabel == "version_code" && parsedVc != null) {
                return ExtractedRemoteVersion(
                    version = parsedVc.toString(),
                    buildTag = buildTag,
                    sourceUsed = "version_code",
                    versionCode = parsedVc
                )
            }
            val extracted = applyRegex(text, isFilename = sourceLabel == "asset_name")
            if (!extracted.isNullOrBlank()) {
                return ExtractedRemoteVersion(
                    version = extracted,
                    buildTag = buildTag,
                    sourceUsed = sourceLabel,
                    versionCode = parsedVc
                )
            }
        }

        // Filename fallback across remaining installable assets (never release.tagName)
        for (extraAsset in fallbackFileCandidates) {
            val extracted = applyRegex(extraAsset.name, isFilename = true)
            if (!extracted.isNullOrBlank()) {
                return ExtractedRemoteVersion(
                    version = extracted,
                    buildTag = buildTag,
                    sourceUsed = "filename_fallback",
                    versionCode = parsedVc
                )
            }
        }

        return ExtractedRemoteVersion(
            version = null,
            buildTag = buildTag,
            sourceUsed = "none",
            versionCode = parsedVc
        )
    }

    private fun findVersionCode(vararg inputs: String?): Long? {
        for (input in inputs) {
            if (input.isNullOrBlank()) continue
            val m = versionCodeRegex.find(input)
            val vc = m?.groupValues?.getOrNull(1)?.toLongOrNull()
            if (vc != null && vc > 0L) return vc
        }
        return null
    }

    fun isInstallableAssetName(name: String): Boolean {
        val lower = name.lowercase()
        return installableExtensions.any { lower.endsWith(it) }
    }

    private val assetAppVersionRegex = Regex("""_v(\d+\.\d+(?:\.\d+)*(?:-(?:dev|devel|alpha|beta|rc|pre)[A-Za-z0-9.]*)?)""", RegexOption.IGNORE_CASE)
    private val assetCliVersionRegex = Regex("""_cli(\d+(?:\.\d+)+)""", RegexOption.IGNORE_CASE)
    private val assetPatchVersionRegex = Regex("""_p(\d+(?:\.\d+)+)""", RegexOption.IGNORE_CASE)

    /**
     * Ranks all installable APK / split bundle assets from best device ABI match to fallback builds.
     * Prefers matching [assetNameRegex] first when provided.
     * When [preferStable] is true and multiple assets match in the same release (e.g. vanced.to
     * bundling `v8.0.0.apk` alongside `v8.0.0-dev.2.apk`), unstable dev/beta/alpha assets are
     * deprioritized behind stable builds and ties are broken by newest app, cli, and patch version.
     */
    fun rankApkAssets(
        assets: List<GitHubAssetDto>,
        keyword: String? = null,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
        assetNameRegex: String = "",
        preferStable: Boolean = false
    ): List<GitHubAssetDto> {
        var candidates = assets.filter {
            isInstallableAssetName(it.name) && !it.name.contains("debug", ignoreCase = true)
        }
        if (candidates.isEmpty()) {
            candidates = assets.filter { isInstallableAssetName(it.name) }
        }
        if (candidates.isEmpty()) return emptyList()

        if (assetNameRegex.isNotBlank()) {
            val compiled = runCatching { Regex(assetNameRegex) }.getOrNull()
            if (compiled != null) {
                val regexMatches = candidates.filter { compiled.containsMatchIn(it.name) }
                if (regexMatches.isNotEmpty()) {
                    candidates = regexMatches
                } else {
                    return emptyList()
                }
            }
        } else if (!keyword.isNullOrBlank()) {
            val matchingKeyword = candidates.filter { it.name.contains(keyword, ignoreCase = true) }
            if (matchingKeyword.isNotEmpty()) {
                candidates = matchingKeyword
            } else {
                val kwLower = keyword.lowercase()
                if (kwLower == "youtube") {
                    val nonMusic = candidates.filterNot { it.name.contains("music", ignoreCase = true) }
                    if (nonMusic.isNotEmpty()) candidates = nonMusic
                } else if (kwLower == "music") {
                    return emptyList()
                }
            }
        }

        if (preferStable) {
            val stableOnly = candidates.filterNot { ReleaseChannelFilter.isUnstableText(it.name) }
            if (stableOnly.isNotEmpty()) {
                candidates = stableOnly
            }
        }

        val normalizedAbis = supportedAbis.map { it.lowercase() }

        fun abiPriorityScore(asset: GitHubAssetDto): Int {
            val n = asset.name.lowercase()
            val plainApkBonus = if (n.endsWith(".apk")) 20 else 0

            normalizedAbis.forEachIndexed { idx, abi ->
                val matchesAbi = when (abi) {
                    "arm64-v8a" -> n.contains("arm64") || n.contains("aarch64") || n.contains("v8a")
                    "armeabi-v7a" -> n.contains("armeabi") || n.contains("armv7") || n.contains("v7a")
                    "x86_64" -> n.contains("x86_64") || n.contains("x64")
                    "x86" -> n.contains("x86") && !n.contains("x86_64")
                    else -> n.contains(abi)
                }
                if (matchesAbi) {
                    return 1000 - (idx * 100) + plainApkBonus
                }
            }

            val isUniversal = n.contains("universal") ||
                (!n.contains("arm") && !n.contains("aarch64") && !n.contains("x86") && !n.contains("x64") && !n.contains("v7a") && !n.contains("v8a"))
            if (isUniversal) {
                return 500 + plainApkBonus
            }

            return 100 + plainApkBonus
        }

        return candidates.sortedWith { a, b ->
            val abiCmp = abiPriorityScore(b).compareTo(abiPriorityScore(a))
            if (abiCmp != 0) return@sortedWith abiCmp

            if (preferStable) {
                val aUnstable = ReleaseChannelFilter.isUnstableText(a.name)
                val bUnstable = ReleaseChannelFilter.isUnstableText(b.name)
                if (aUnstable != bUnstable) return@sortedWith if (aUnstable) 1 else -1
            }

            val aVer = assetAppVersionRegex.find(a.name)?.groupValues?.getOrNull(1)
            val bVer = assetAppVersionRegex.find(b.name)?.groupValues?.getOrNull(1)
            if (aVer != null && bVer != null && aVer != bVer) {
                val vCmp = compareVersions(bVer, aVer)
                if (vCmp != null && vCmp != 0) return@sortedWith vCmp
            }

            val aCli = assetCliVersionRegex.find(a.name)?.groupValues?.getOrNull(1)
            val bCli = assetCliVersionRegex.find(b.name)?.groupValues?.getOrNull(1)
            if (aCli != null && bCli != null && aCli != bCli) {
                val cliCmp = compareVersions(bCli, aCli)
                if (cliCmp != null && cliCmp != 0) return@sortedWith cliCmp
            }

            val aPatch = assetPatchVersionRegex.find(a.name)?.groupValues?.getOrNull(1)
            val bPatch = assetPatchVersionRegex.find(b.name)?.groupValues?.getOrNull(1)
            if (aPatch != null && bPatch != null && aPatch != bPatch) {
                val pCmp = compareVersions(bPatch, aPatch)
                if (pCmp != null && pCmp != 0) return@sortedWith pCmp
            }

            b.name.compareTo(a.name, ignoreCase = true)
        }
    }

    fun selectBestApkAsset(
        assets: List<GitHubAssetDto>,
        keyword: String? = null,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
        assetNameRegex: String = "",
        preferStable: Boolean = false
    ): GitHubAssetDto? = rankApkAssets(assets, keyword, supportedAbis, assetNameRegex, preferStable).firstOrNull()

    fun extractSha256(releaseNotes: String?, apkName: String?): String? {
        if (releaseNotes.isNullOrBlank()) return null
        if (!apkName.isNullOrBlank()) {
            val matchingLine = releaseNotes.lines().firstOrNull { it.contains(apkName, ignoreCase = true) }
            if (matchingLine != null) {
                sha256Regex.find(matchingLine)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
            }
        }
        return sha256Regex.find(releaseNotes)?.groupValues?.getOrNull(1)?.lowercase()
    }

    fun formatBuildDate(isoDate: String?): String? {
        if (isoDate.isNullOrBlank()) return null
        return isoDate.substringBefore("T").takeIf { it.length >= 10 }
    }
}
