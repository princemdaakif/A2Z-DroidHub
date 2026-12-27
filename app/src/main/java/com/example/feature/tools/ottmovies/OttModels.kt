package com.example.feature.tools.ottmovies

import androidx.compose.runtime.Immutable

enum class OttTab(val label: String) {
    DISCOVER("Discover"),
    SEARCH("Search"),
    LIVE_TV("Live TV"),
    LIBRARY("Library")
}

enum class OttMediaType(val wire: String, val label: String) {
    MOVIE("movie", "Movie"),
    SERIES("series", "Series"),
    ANIME("anime", "Anime"),
    OPEN("open", "Open Film"),
    CHANNEL("channel", "Live TV");

    companion object {
        fun fromWire(value: String): OttMediaType =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: MOVIE
    }
}

enum class OttQualityPreference(val label: String) {
    AUTO("Auto (Best)"),
    UHD_4K("4K"),
    FHD_1080("1080p"),
    HD_720("720p"),
    SD_480("480p")
}

enum class OttPlayerPreference(val label: String) {
    BUILT_IN("Built-in player"),
    ASK("Ask each time"),
    EXTERNAL("External player (VLC / mpv)")
}

@Immutable
data class OttMediaItem(
    val id: String,
    val title: String,
    val type: OttMediaType,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val year: String = "",
    val rating: String = "",
    val runtime: String = "",
    val description: String = "",
    val genres: List<String> = emptyList(),
    val provider: String = "cinemeta",
    val directStreamUrl: String = "",
    val isPlayableDirect: Boolean = false
)

@Immutable
data class OttEpisode(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val overview: String = "",
    val thumbnailUrl: String = "",
    val released: String = ""
)

@Immutable
data class OttSubtitleOption(
    val id: String,
    val url: String,
    val language: String,
    val label: String
)

@Immutable
data class OttStreamOption(
    val id: String,
    val title: String,
    val sourceName: String,
    val url: String,
    val qualityLabel: String = "",
    val sizeLabel: String = "",
    val isLive: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<OttSubtitleOption> = emptyList(),
    val isExternalOnly: Boolean = false,
    val externalUrl: String = ""
)

@Immutable
data class OttMediaDetail(
    val item: OttMediaItem,
    val cast: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val country: String = "",
    val status: String = "",
    val episodes: List<OttEpisode> = emptyList(),
    val totalSeasons: List<Int> = emptyList(),
    val trailerUrl: String = ""
)

@Immutable
data class OttLiveChannel(
    val id: String,
    val name: String,
    val group: String,
    val logoUrl: String = "",
    val streamUrl: String,
    val playlistName: String = "",
    val headers: Map<String, String> = emptyMap()
)

@Immutable
data class OttAddonManifest(
    val id: String,
    val manifestUrl: String,
    val name: String,
    val version: String,
    val description: String,
    val resources: List<String>,
    val types: List<String>
)

@Immutable
data class OttPlaybackRequest(
    val mediaId: String,
    val mediaType: OttMediaType,
    val title: String,
    val subtitleText: String = "",
    val episodeTitle: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val provider: String = "open",
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<OttSubtitleOption> = emptyList(),
    val isLive: Boolean = false,
    val startPositionMs: Long = 0L,
    val availableStreams: List<OttStreamOption> = emptyList()
)

@Immutable
data class OttDiscoverBundle(
    val heroItems: List<OttMediaItem> = emptyList(),
    val trendingMovies: List<OttMediaItem> = emptyList(),
    val popularSeries: List<OttMediaItem> = emptyList(),
    val topAnime: List<OttMediaItem> = emptyList(),
    val openClassics: List<OttMediaItem> = emptyList(),
    val archiveMovies: List<OttMediaItem> = emptyList(),
    val fetchedAtMs: Long = 0L,
    val warningMessage: String? = null
)

object OttGenres {
    val movieGenres = listOf(
        "Action", "Adventure", "Animation", "Comedy", "Crime",
        "Documentary", "Drama", "Family", "Fantasy", "Horror",
        "Mystery", "Romance", "Sci-Fi", "Thriller"
    )
    const val IPTV_ORG_PUBLIC_M3U = "https://iptv-org.github.io/iptv/index.m3u"
    const val CINEMETA_BASE = "https://v3-cinemeta.strem.io"
    const val JIKAN_BASE = "https://api.jikan.moe/v4"
    const val ARCHIVE_BASE = "https://archive.org"
}

/**
 * Curated Creative Commons / Open-Source showcase films that play immediately
 * in the built-in Media3 ExoPlayer with zero API keys or third-party scrapers.
 */
object OpenClassicsCatalog {
    val films: List<OttMediaItem> = listOf(
        OttMediaItem(
            id = "open:big_buck_bunny",
            title = "Big Buck Bunny",
            type = OttMediaType.OPEN,
            posterUrl = "https://peach.blender.org/wp-content/uploads/title_anouncement.jpg?x11217",
            backdropUrl = "https://peach.blender.org/wp-content/uploads/bbb-splash.png",
            year = "2008",
            rating = "6.5",
            runtime = "10 min",
            description = "A giant rabbit with a heart bigger than himself takes a comedic stand against three mischievous forest rodents. Open movie by Blender Foundation (CC BY 3.0).",
            genres = listOf("Animation", "Comedy", "Short"),
            provider = "open",
            directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            isPlayableDirect = true
        ),
        OttMediaItem(
            id = "open:sintel",
            title = "Sintel",
            type = OttMediaType.OPEN,
            posterUrl = "https://durian.blender.org/wp-content/uploads/2010/06/sintel_poster.jpg",
            backdropUrl = "https://durian.blender.org/wp-content/uploads/2010/05/sintel_trailer_1080.jpg",
            year = "2010",
            rating = "7.5",
            runtime = "15 min",
            description = "A young warrior journeys across treacherous lands searching for her missing baby dragon companion. Open movie by Blender Foundation (CC BY 3.0).",
            genres = listOf("Animation", "Fantasy", "Adventure"),
            provider = "open",
            directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            isPlayableDirect = true
        ),
        OttMediaItem(
            id = "open:tears_of_steel",
            title = "Tears of Steel",
            type = OttMediaType.OPEN,
            posterUrl = "https://mango.blender.org/wp-content/uploads/2012/09/01_thom_celia_bridge.jpg",
            backdropUrl = "https://mango.blender.org/wp-content/uploads/2012/09/01_thom_celia_bridge.jpg",
            year = "2012",
            rating = "6.0",
            runtime = "12 min",
            description = "In a futuristic Amsterdam, a group of warriors and scientists attempt to change the past to save the world from robots. Open sci-fi film by Blender Foundation (CC BY 3.0).",
            genres = listOf("Sci-Fi", "Action", "Short"),
            provider = "open",
            directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
            isPlayableDirect = true
        ),
        OttMediaItem(
            id = "open:elephants_dream",
            title = "Elephants Dream",
            type = OttMediaType.OPEN,
            posterUrl = "https://orange.blender.org/wp-content/themes/orange/images/media/gallery/s1_proog.jpg",
            backdropUrl = "https://orange.blender.org/wp-content/themes/orange/images/media/gallery/s1_proog.jpg",
            year = "2006",
            rating = "5.8",
            runtime = "11 min",
            description = "The world's first open movie follows Proog and Emo as they explore a vast, surreal, shifting mechanical world. By Blender Foundation (CC BY 2.5).",
            genres = listOf("Animation", "Sci-Fi", "Mystery"),
            provider = "open",
            directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
            isPlayableDirect = true
        ),
        OttMediaItem(
            id = "open:night_of_the_living_dead",
            title = "Night of the Living Dead",
            type = OttMediaType.OPEN,
            posterUrl = "https://archive.org/services/img/night_of_the_living_dead",
            backdropUrl = "https://archive.org/services/img/night_of_the_living_dead",
            year = "1968",
            rating = "7.8",
            runtime = "96 min",
            description = "George A. Romero's landmark horror classic in the public domain, streamed directly from Internet Archive.",
            genres = listOf("Horror", "Thriller", "Classic"),
            provider = "archive",
            directStreamUrl = "https://archive.org/details/night_of_the_living_dead",
            isPlayableDirect = false
        ),
        OttMediaItem(
            id = "open:his_girl_friday",
            title = "His Girl Friday",
            type = OttMediaType.OPEN,
            posterUrl = "https://archive.org/services/img/his_girl_friday",
            backdropUrl = "https://archive.org/services/img/his_girl_friday",
            year = "1940",
            rating = "7.8",
            runtime = "92 min",
            description = "A rapid-fire screwball comedy starring Cary Grant and Rosalind Russell. Public domain classic hosted on Internet Archive.",
            genres = listOf("Comedy", "Drama", "Romance"),
            provider = "archive",
            directStreamUrl = "https://archive.org/details/his_girl_friday",
            isPlayableDirect = false
        )
    )

    fun archiveIdFor(item: OttMediaItem): String? = when {
        item.id.startsWith("archive:") -> item.id.removePrefix("archive:")
        item.provider == "archive" && item.directStreamUrl.contains("/details/") ->
            item.directStreamUrl.substringAfter("/details/").substringBefore("/").substringBefore("?")
        else -> null
    }
}
