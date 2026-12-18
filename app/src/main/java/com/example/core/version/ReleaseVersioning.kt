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
 * Shared semantic versioning logic used by Gradle (`buildSrc`), GitHub CI, the in-app self-updater, and unit tests.
 *
 * Monotonic versionCode formula:
 * `versionCode = MAJOR * 10_000_000 + MINOR * 100_000 + PATCH * 10_000 + N`
 *
 * Examples:
 * - `v2.0.0` -> `20000000`
 * - `v2.1.0-build.12` -> `20100012`
 * - `v2.1.0-build.52` -> `20100052`
 * - `v2.2.0` -> `20200000`
 * - `v2.2.1-build.3` -> `20210003`
 */
object ReleaseVersioning {

    const val DEFAULT_VERSION_NAME = "2.1.0"
    const val DEFAULT_VERSION_CODE = 20_100_000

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
        val boundedMinor = minor.coerceIn(0, 99).toLong()
        val boundedPatch = patch.coerceIn(0, 9).toLong()
        val boundedBuild = buildNumber.coerceIn(0, 9_999).toLong()
        return (major.toLong() * 10_000_000L + boundedMinor * 100_000L + boundedPatch * 10_000L + boundedBuild)
            .coerceIn(1L, Int.MAX_VALUE.toLong())
            .toInt()
    }

    fun parseTag(rawTag: String?): ParsedReleaseVersion {
        return parseTagOrNull(rawTag) ?: ParsedReleaseVersion(
            major = 2,
            minor = 1,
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

    fun fromVersionText(rawText: String?): ParsedReleaseVersion =
        parseTag(rawText?.lineSequence()?.firstOrNull()?.trim())

    fun fromEnv(envTag: String? = System.getenv("RELEASE_TAG")): ParsedReleaseVersion =
        parseTag(envTag)
}
