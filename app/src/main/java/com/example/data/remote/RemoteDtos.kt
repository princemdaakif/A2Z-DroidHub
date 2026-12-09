package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CatalogEntryDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "packageName") val packageName: String,
    @Json(name = "githubRepo") val githubRepo: String = "",
    @Json(name = "repo") val repo: String = "",
    @Json(name = "channel") val channel: String = "stable", // stable, prerelease, both
    @Json(name = "versionSource") val versionSource: String = "asset_name", // asset_name, release_name, version_code
    @Json(name = "assetNameRegex") val assetNameRegex: String = "",
    @Json(name = "appVersionRegex") val appVersionRegex: String = "",
    @Json(name = "versionRegex") val versionRegex: String = "",
    @Json(name = "category") val category: String,
    @Json(name = "group") val group: String = "ESSENTIALS",
    @Json(name = "description") val description: String,
    @Json(name = "iconCode") val iconCode: String = "AP",
    @Json(name = "requiresMicroG") val requiresMicroG: Boolean = false,
    @Json(name = "isMicroG") val isMicroG: Boolean = false,
    @Json(name = "microGId") val microGId: String? = null,
    @Json(name = "apkFilterKeyword") val apkFilterKeyword: String? = null,
    @Json(name = "hiddenFromMainList") val hiddenFromMainList: Boolean = false,
    @Json(name = "featured") val featured: Boolean = false
) {
    val resolvedRepo: String
        get() = repo.ifBlank { githubRepo }

    val resolvedAppVersionRegex: String
        get() = appVersionRegex.ifBlank { versionRegex }
}

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null,
    @Json(name = "prerelease") val prerelease: Boolean = false,
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "assets") val assets: List<GitHubAssetDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubAssetDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "size") val size: Long = 0L,
    @Json(name = "browser_download_url") val browserDownloadUrl: String = "",
    @Json(name = "content_type") val contentType: String? = null
)

@JsonClass(generateAdapter = true)
data class IpWhoIsDto(
    @Json(name = "ip") val ip: String? = null,
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "country") val country: String? = null,
    @Json(name = "region") val region: String? = null,
    @Json(name = "city") val city: String? = null,
    @Json(name = "connection") val connection: IpConnectionDto? = null
)

@JsonClass(generateAdapter = true)
data class IpConnectionDto(
    @Json(name = "isp") val isp: String? = null,
    @Json(name = "org") val org: String? = null,
    @Json(name = "asn") val asn: Long? = null
)

@JsonClass(generateAdapter = true)
data class GitHubSearchResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "items") val items: List<GitHubRepoDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "name") val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "stargazers_count") val stars: Int = 0,
    @Json(name = "owner") val owner: GitHubOwnerDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubOwnerDto(
    @Json(name = "login") val login: String = "",
    @Json(name = "avatar_url") val avatarUrl: String? = null
)
