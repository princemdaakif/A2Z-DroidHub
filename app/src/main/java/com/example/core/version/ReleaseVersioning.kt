package com.example.core.version

data class ParsedReleaseVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val buildNumber: Int,
    val versionName: String,
    val versionCode: Int
) : Comparable<ParsedReleaseVersion> {
    override fun compareTo(other: ParsedReleaseVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return buildNumber.compareTo(other.buildNumber)
    }
}

/**
 * Shared semantic versioning logic used by Gradle (`buildSrc`), the in-app self-updater, and tests.
 *
 * Accepted tags (optional leading 'v'/'V' and optional '-full'/'-lite' suffix):
 * - MAJOR.MINOR (e.g. v1.0 -> 1.0.0)
 * - MAJOR.MINOR.PATCH (e.g. v1.0.42, v1.0.185, v2.1.0)
 * - Optional '-build.N' suffix (e.g. v1.0.42-build.3)
 */
object ReleaseVersioning {

    const val DEFAULT_VERSION_NAME = "1.0.0"
    const val DEFAULT_VERSION_CODE = 1

    private val TAG_REGEX = Regex(
        """^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-build\.(\d+))?$"""
    )

    private val FLAVOR_SUFFIX_REGEX = Regex("""-(lite|full)$""", RegexOption.IGNORE_CASE)

    fun parseTagOrNull(rawTag: String?): ParsedReleaseVersion? {
        val trimmed = rawTag?.trim()?.replace(FLAVOR_SUFFIX_REGEX, "").orEmpty()
        if (trimmed.isEmpty()) return null
        val match = TAG_REGEX.matchEntire(trimmed) ?: return null

        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val buildNum = match.groupValues[4].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0

        if (major < 0 || minor < 0 || patch < 0 || buildNum < 0) {
            return null
        }

        val cleanedTag = trimmed.removePrefix("v").removePrefix("V")
        val code = computeVersionCode(major, minor, patch, buildNum)
        return ParsedReleaseVersion(
            major = major,
            minor = minor,
            patch = patch,
            buildNumber = buildNum,
            versionName = cleanedTag,
            versionCode = code
        )
    }

    fun computeVersionCode(major: Int, minor: Int, patch: Int, buildNumber: Int = 0): Int {
        // Safe monotonic encoding supporting CI patch numbers > 99 (e.g., v1.0.250).
        val boundedMinor = minor.coerceIn(0, 99)
        val boundedPatch = patch.coerceIn(0, 9999)
        val boundedBuild = buildNumber.coerceIn(0, 99)
        return (major * 100_000_000L + boundedMinor * 1_000_000L + boundedPatch * 100L + boundedBuild)
            .coerceIn(1L, Int.MAX_VALUE.toLong())
            .toInt()
    }

    fun parseTag(rawTag: String?): ParsedReleaseVersion {
        return parseTagOrNull(rawTag) ?: ParsedReleaseVersion(
            major = 1,
            minor = 0,
            patch = 0,
            buildNumber = 0,
            versionName = DEFAULT_VERSION_NAME,
            versionCode = DEFAULT_VERSION_CODE
        )
    }

    fun parseInstalledVersionName(versionName: String?): ParsedReleaseVersion {
        val stripped = versionName?.trim().orEmpty().replace(FLAVOR_SUFFIX_REGEX, "")
        return parseTag(stripped)
    }

    fun isRemoteNewer(remoteTag: String?, installedVersionName: String?): Boolean {
        val remote = parseTagOrNull(remoteTag) ?: return false
        val installed = parseInstalledVersionName(installedVersionName)
        return remote > installed
    }

    fun fromEnv(envTag: String? = System.getenv("RELEASE_TAG")): ParsedReleaseVersion =
        parseTag(envTag)
}
