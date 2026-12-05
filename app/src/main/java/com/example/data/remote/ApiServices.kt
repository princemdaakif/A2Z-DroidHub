package com.example.data.remote

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface GitHubApiService {
    @Headers(
        "Accept: application/vnd.github+json",
        "User-Agent: A2Z-DroidHub-Android"
    )
    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun getLatestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): GitHubReleaseDto

    @Headers(
        "Accept: application/vnd.github+json",
        "User-Agent: A2Z-DroidHub-Android"
    )
    @GET("repos/{owner}/{repo}/releases")
    suspend fun getRecentReleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 12
    ): List<GitHubReleaseDto>

    @Headers(
        "Accept: application/vnd.github+json",
        "User-Agent: A2Z-DroidHub-Android"
    )
    @GET("search/repositories")
    suspend fun searchRepositories(
        @Query("q") query: String,
        @Query("sort") sort: String = "stars",
        @Query("order") order: String = "desc",
        @Query("per_page") perPage: Int = 10
    ): GitHubSearchResponseDto

    @Headers("User-Agent: A2Z-DroidHub-Android")
    @GET
    suspend fun getRawText(@Url url: String): ResponseBody

    @GET
    suspend fun getRemoteCatalog(@Url url: String): List<CatalogEntryDto>
}

interface NetworkInfoApiService {
    @GET("https://ipwho.is/")
    suspend fun getPublicIpInfo(): IpWhoIsDto
}
