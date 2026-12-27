package com.example

import com.example.feature.tools.ottmovies.OttMediaType
import com.example.feature.tools.ottmovies.OttParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OttMoviesTest {

    @Test
    fun parseCinemetaCatalog_parsesMoviesProperly() {
        val json = """
            {
              "metas": [
                {
                  "id": "tt0133093",
                  "name": "The Matrix",
                  "type": "movie",
                  "poster": "https://images.example.com/matrix.jpg",
                  "releaseInfo": "1999",
                  "imdbRating": "8.7",
                  "genres": ["Action", "Sci-Fi"],
                  "description": "A hacker learns the truth."
                }
              ]
            }
        """.trimIndent()
        val items = OttParsers.parseCinemetaCatalogJson(json, OttMediaType.MOVIE)
        assertEquals(1, items.size)
        assertEquals("tt0133093", items[0].id)
        assertEquals("The Matrix", items[0].title)
        assertEquals("8.7", items[0].rating)
        assertEquals(listOf("Action", "Sci-Fi"), items[0].genres)
    }

    @Test
    fun parseCinemetaMeta_parsesSeasonsAndEpisodesSorted() {
        val json = """
            {
              "meta": {
                "id": "tt0944947",
                "type": "series",
                "name": "Sample Show",
                "releaseInfo": "2011-2019",
                "cast": ["Actor One", "Actor Two"],
                "videos": [
                  { "id": "tt0944947:1:2", "season": 1, "episode": 2, "title": "Second" },
                  { "id": "tt0944947:1:1", "season": 1, "episode": 1, "title": "First" },
                  { "id": "tt0944947:2:1", "season": 2, "episode": 1, "title": "S2 Open" }
                ]
              }
            }
        """.trimIndent()
        val detail = OttParsers.parseCinemetaMetaJson(json, "tt0944947", OttMediaType.SERIES)
        assertNotNull(detail)
        assertEquals(listOf(1, 2), detail!!.totalSeasons)
        assertEquals(3, detail.episodes.size)
        assertEquals("First", detail.episodes[0].title)
        assertEquals("S2 Open", detail.episodes[2].title)
    }

    @Test
    fun parseJikanAnimeList_parsesScoreAndPoster() {
        val json = """
            {
              "data": [
                {
                  "mal_id": 5114,
                  "title": "Hagane no Renkinjutsushi",
                  "title_english": "Fullmetal Alchemist: Brotherhood",
                  "score": 9.09,
                  "episodes": 64,
                  "year": 2009,
                  "images": { "jpg": { "large_image_url": "https://cdn.example.com/fma.jpg" } },
                  "genres": [{ "name": "Action" }, { "name": "Adventure" }]
                }
              ]
            }
        """.trimIndent()
        val items = OttParsers.parseJikanAnimeListJson(json)
        assertEquals(1, items.size)
        assertEquals("mal:5114", items[0].id)
        assertEquals("Fullmetal Alchemist: Brotherhood", items[0].title)
        assertEquals("9.1", items[0].rating)
        assertEquals("64 eps", items[0].runtime)
    }

    @Test
    fun parseArchiveMetadataStreams_prioritizesMp4() {
        val json = """
            {
              "server": "ia800100.us.archive.org",
              "dir": "/1/items/demo_film",
              "files": [
                { "name": "demo.webm", "size": "90000000" },
                { "name": "demo 720p.mp4", "size": "50000000" },
                { "name": "cover.jpg", "size": "12000" }
              ]
            }
        """.trimIndent()
        val streams = OttParsers.parseArchiveMetadataStreams(json, "demo_film")
        assertEquals(2, streams.size)
        assertTrue(streams[0].url.endsWith("demo%20720p.mp4"))
        assertEquals("720p", streams[0].qualityLabel)
    }

    @Test
    fun parseStremioManifestAndStreams_normalizesStremioScheme() {
        assertEquals(
            "https://addon.example.com/manifest.json",
            OttParsers.normalizeManifestUrl("stremio://addon.example.com")
        )
        val manifestJson = """
            {
              "id": "org.test.addon",
              "name": "Test Addon",
              "version": "1.2.0",
              "description": "Demo stream addon",
              "resources": ["stream", { "name": "subtitles" }],
              "types": ["movie", "series"]
            }
        """.trimIndent()
        val manifest = OttParsers.parseStremioManifestJson(manifestJson, "https://addon.example.com")
        assertNotNull(manifest)
        assertEquals(listOf("stream", "subtitles"), manifest!!.resources)

        val streamJson = """
            {
              "streams": [
                {
                  "name": "Addon 1080p",
                  "title": "Demo.Movie.1080p.mp4",
                  "url": "https://cdn.example.com/video.mp4",
                  "behaviorHints": {
                    "proxyHeaders": {
                      "request": { "Referer": "https://cdn.example.com/" }
                    }
                  },
                  "subtitles": [
                    { "id": "en", "lang": "eng", "label": "English", "url": "https://cdn.example.com/en.vtt" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val streams = OttParsers.parseStremioStreamsJson(streamJson, "Test Addon")
        assertEquals(1, streams.size)
        assertEquals("1080p", streams[0].qualityLabel)
        assertEquals("https://cdn.example.com/", streams[0].headers["Referer"])
        assertEquals(1, streams[0].subtitles.size)
    }

    @Test
    fun parseM3uPlaylist_extractsGroupLogoAndVlcHeaders() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="ch1" tvg-logo="https://img.example.com/news.png" group-title="News",World News HD
            #EXTVLCOPT:http-user-agent=CustomUA/1.0
            #EXTVLCOPT:http-referrer=https://news.example.com/
            https://stream.example.com/news/index.m3u8
        """.trimIndent()
        val channels = OttParsers.parseM3uPlaylist(m3u, "Public List")
        assertEquals(1, channels.size)
        assertEquals("World News HD", channels[0].name)
        assertEquals("News", channels[0].group)
        assertEquals("https://img.example.com/news.png", channels[0].logoUrl)
        assertEquals("CustomUA/1.0", channels[0].headers["User-Agent"])
        assertEquals("https://news.example.com/", channels[0].headers["Referer"])
    }

    @Test
    fun formatDuration_formatsMinutesAndHours() {
        assertEquals("0:00", OttParsers.formatDurationMs(0L))
        assertEquals("1:05", OttParsers.formatDurationMs(65_000L))
        assertEquals("1:02:03", OttParsers.formatDurationMs(3_723_000L))
    }

    @Test
    fun hostConfigParser_updatesHostsAndIgnoresInsecureUrls() {
        val json = """
            {
              "version": 3,
              "label": "Custom Mirrors",
              "hosts": {
                "cinemeta": "https://mirror.cinemeta.example.com/",
                "jikan": "http://insecure.example.com",
                "archive": "https://archive-mirror.example.com"
              },
              "addons": ["stremio://addon.example.com"],
              "playlists": [
                { "name": "Free TV", "url": "https://tv.example.com/list.m3u8" },
                { "name": "Bad", "url": "http://bad.example.com/list.m3u8" }
              ]
            }
        """.trimIndent()
        val parsed = com.example.feature.tools.ottmovies.OttHostConfigParser.parse(
            json = json,
            sourceUrl = "https://raw.githubusercontent.com/user/repo/main/ott-config.json"
        ).getOrThrow()
        assertEquals(3, parsed.version)
        assertEquals("Custom Mirrors", parsed.label)
        assertEquals("https://mirror.cinemeta.example.com", parsed.cinemetaBaseUrl)
        // Non-HTTPS host override falls back safely to default
        assertEquals("https://api.jikan.moe/v4", parsed.jikanBaseUrl)
        assertEquals("https://archive-mirror.example.com", parsed.archiveBaseUrl)
        assertEquals(listOf("https://addon.example.com/manifest.json"), parsed.addonManifestUrls)
        assertEquals(1, parsed.playlistUrls.size)
        assertEquals("Free TV", parsed.playlistUrls[0].name)
    }
}
