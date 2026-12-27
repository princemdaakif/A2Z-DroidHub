package com.example.feature.tools.ottmovies

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Pure, unit-testable JSON and M3U parsers for Cinemeta, Jikan (MyAnimeList),
 * Internet Archive, Stremio Addon manifests/streams/subtitles, and IPTV M3U playlists.
 */
object OttParsers {

    fun parseCinemetaCatalogJson(json: String, mediaType: OttMediaType): List<OttMediaItem> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val metas = root.optJSONArray("metas") ?: return emptyList()
        val out = ArrayList<OttMediaItem>(metas.length())
        for (i in 0 until metas.length()) {
            val obj = metas.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) continue
            val genres = optStringList(obj.optJSONArray("genres"))
                .ifEmpty { optStringList(obj.optJSONArray("genre")) }
            val release = obj.optString("releaseInfo").ifBlank { obj.optString("year") }.trim()
            val rating = obj.optString("imdbRating").trim()
            out.add(
                OttMediaItem(
                    id = id,
                    title = name,
                    type = mediaType,
                    posterUrl = obj.optString("poster").trim(),
                    backdropUrl = obj.optString("background").trim(),
                    year = release.take(9),
                    rating = rating.takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
                    runtime = obj.optString("runtime").trim(),
                    description = obj.optString("description").trim(),
                    genres = genres,
                    provider = "cinemeta"
                )
            )
        }
        return out
    }

    fun parseCinemetaMetaJson(
        json: String,
        fallbackId: String,
        fallbackType: OttMediaType
    ): OttMediaDetail? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val meta = root.optJSONObject("meta") ?: return null
        val id = meta.optString("id").ifBlank { fallbackId }
        val title = meta.optString("name").trim()
        if (title.isEmpty()) return null
        val genres = optStringList(meta.optJSONArray("genres"))
            .ifEmpty { optStringList(meta.optJSONArray("genre")) }
        val cast = optStringList(meta.optJSONArray("cast"))
        val directors = optStringList(meta.optJSONArray("director"))
        val videos = meta.optJSONArray("videos")
        val episodes = ArrayList<OttEpisode>()
        if (videos != null) {
            for (i in 0 until videos.length()) {
                val v = videos.optJSONObject(i) ?: continue
                val season = v.optInt("season", 0)
                val episode = v.optInt("episode", v.optInt("number", 0))
                if (episode <= 0 && season <= 0) continue
                val epId = v.optString("id").ifBlank { "$id:$season:$episode" }
                val epTitle = v.optString("title")
                    .ifBlank { v.optString("name") }
                    .ifBlank { "Episode $episode" }
                    .trim()
                val overview = v.optString("overview")
                    .ifBlank { v.optString("description") }
                    .trim()
                episodes.add(
                    OttEpisode(
                        id = epId,
                        title = epTitle,
                        season = season.coerceAtLeast(1),
                        episode = episode.coerceAtLeast(1),
                        overview = overview,
                        thumbnailUrl = v.optString("thumbnail").trim(),
                        released = v.optString("released").take(10).trim()
                    )
                )
            }
        }
        val sortedEpisodes = episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val seasons = sortedEpisodes.map { it.season }.distinct().sorted()
        val trailerYtId = meta.optJSONArray("trailers")?.optJSONObject(0)?.optString("source").orEmpty()
        val trailerUrl = if (trailerYtId.isNotBlank()) "https://www.youtube.com/watch?v=$trailerYtId" else ""

        return OttMediaDetail(
            item = OttMediaItem(
                id = id,
                title = title,
                type = if (meta.optString("type").equals("series", true)) OttMediaType.SERIES else fallbackType,
                posterUrl = meta.optString("poster").trim(),
                backdropUrl = meta.optString("background").trim(),
                year = meta.optString("releaseInfo").ifBlank { meta.optString("year") }.trim().take(9),
                rating = meta.optString("imdbRating").trim().takeIf { it != "null" }.orEmpty(),
                runtime = meta.optString("runtime").trim(),
                description = meta.optString("description").trim(),
                genres = genres,
                provider = "cinemeta"
            ),
            cast = cast.take(12),
            directors = directors.take(4),
            country = meta.optString("country").trim(),
            status = meta.optString("status").trim(),
            episodes = sortedEpisodes,
            totalSeasons = seasons,
            trailerUrl = trailerUrl
        )
    }

    fun parseJikanAnimeListJson(json: String): List<OttMediaItem> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<OttMediaItem>(data.length())
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val malId = obj.optInt("mal_id", 0)
            if (malId <= 0) continue
            val title = obj.optString("title_english")
                .takeIf { it.isNotBlank() && it != "null" }
                ?: obj.optString("title").trim()
            if (title.isEmpty()) continue
            val images = obj.optJSONObject("images")?.optJSONObject("jpg")
            val poster = images?.optString("large_image_url").orEmpty()
                .ifBlank { images?.optString("image_url").orEmpty() }
            val score = obj.optDouble("score", Double.NaN)
            val yearInt = obj.optInt("year", 0)
            val episodesCount = obj.optInt("episodes", 0)
            val genresArr = obj.optJSONArray("genres")
            val genres = mutableListOf<String>()
            if (genresArr != null) {
                for (g in 0 until genresArr.length()) {
                    val gName = genresArr.optJSONObject(g)?.optString("name").orEmpty().trim()
                    if (gName.isNotEmpty()) genres.add(gName)
                }
            }
            val trailerUrl = obj.optJSONObject("trailer")?.optString("url").orEmpty()
                .takeIf { it != "null" }.orEmpty()
            out.add(
                OttMediaItem(
                    id = "mal:$malId",
                    title = title,
                    type = OttMediaType.ANIME,
                    posterUrl = poster,
                    backdropUrl = obj.optJSONObject("trailer")?.optJSONObject("images")
                        ?.optString("large_image_url").orEmpty()
                        .takeIf { it.isNotBlank() && it != "null" } ?: poster,
                    year = if (yearInt > 0) yearInt.toString() else obj.optString("aired").take(4),
                    rating = if (!score.isNaN() && score > 0) String.format(Locale.US, "%.1f", score) else "",
                    runtime = if (episodesCount > 0) "$episodesCount eps" else obj.optString("duration").trim(),
                    description = obj.optString("synopsis").trim().takeIf { it != "null" }.orEmpty(),
                    genres = genres,
                    provider = "jikan",
                    directStreamUrl = trailerUrl
                )
            )
        }
        return out
    }

    fun parseArchiveSearchJson(json: String): List<OttMediaItem> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        val out = ArrayList<OttMediaItem>(docs.length())
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val identifier = doc.optString("identifier").trim()
            val title = doc.optString("title").trim()
            if (identifier.isEmpty() || title.isEmpty()) continue
            val desc = when (val raw = doc.opt("description")) {
                is JSONArray -> raw.optString(0)
                is String -> raw
                else -> ""
            }.replace(Regex("<[^>]*>"), "").trim()
            val year = doc.optString("year").trim()
            val thumb = "https://archive.org/services/img/$identifier"
            out.add(
                OttMediaItem(
                    id = "archive:$identifier",
                    title = title,
                    type = OttMediaType.OPEN,
                    posterUrl = thumb,
                    backdropUrl = thumb,
                    year = year.take(4),
                    runtime = "Public domain",
                    description = desc.take(500),
                    genres = listOf("Classic", "Public Domain"),
                    provider = "archive",
                    directStreamUrl = "https://archive.org/details/$identifier"
                )
            )
        }
        return out
    }

    fun parseArchiveMetadataStreams(json: String, identifier: String): List<OttStreamOption> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val files = root.optJSONArray("files") ?: return emptyList()
        val server = root.optString("server").trim()
        val dir = root.optString("dir").trim()
        val baseUrl = if (server.isNotBlank() && dir.isNotBlank()) {
            "https://$server$dir/"
        } else {
            "https://archive.org/download/$identifier/"
        }
        val candidates = ArrayList<Pair<Long, OttStreamOption>>()
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name").trim()
            if (name.isEmpty()) continue
            val lower = name.lowercase(Locale.ROOT)
            val isMp4 = lower.endsWith(".mp4")
            val isWebm = lower.endsWith(".webm")
            if (!isMp4 && !isWebm) continue
            if (lower.contains(".ia.") && files.length() > 1) {
                // Keep .ia.mp4 as valid streaming copy, just slightly lower priority check
            }
            val sizeBytes = f.optString("size").toLongOrNull() ?: f.optLong("size", 0L)
            val sizeLabel = if (sizeBytes > 0L) formatFileSize(sizeBytes) else ""
            val encodedName = name.split("/").joinToString("/") {
                java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
            }
            val url = "$baseUrl$encodedName"
            val qTag = inferQualityTag(name).ifBlank { if (isMp4) "MP4" else "WEBM" }
            val option = OttStreamOption(
                id = "archive_${identifier}_$i",
                title = name.substringAfterLast('/'),
                sourceName = "Internet Archive",
                url = url,
                qualityLabel = qTag,
                sizeLabel = sizeLabel
            )
            // Prefer MP4 and moderate/high quality files
            val score = (if (isMp4) 1_000_000_000_000L else 0L) + sizeBytes.coerceAtMost(5_000_000_000L)
            candidates.add(score to option)
        }
        return candidates
            .sortedByDescending { it.first }
            .map { it.second }
            .take(6)
    }

    fun parseStremioManifestJson(json: String, manifestUrl: String): OttAddonManifest? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val id = obj.optString("id").trim()
        val name = obj.optString("name").trim()
        if (id.isEmpty() || name.isEmpty()) return null
        val resourcesArr = obj.optJSONArray("resources")
        val resources = mutableListOf<String>()
        if (resourcesArr != null) {
            for (i in 0 until resourcesArr.length()) {
                val entry = resourcesArr.opt(i)
                when (entry) {
                    is String -> resources.add(entry)
                    is JSONObject -> entry.optString("name").takeIf { it.isNotBlank() }?.let { resources.add(it) }
                }
            }
        }
        val types = optStringList(obj.optJSONArray("types"))
        return OttAddonManifest(
            id = id,
            manifestUrl = normalizeManifestUrl(manifestUrl),
            name = name,
            version = obj.optString("version").trim(),
            description = obj.optString("description").trim(),
            resources = resources,
            types = types
        )
    }

    fun parseStremioStreamsJson(json: String, addonName: String): List<OttStreamOption> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("streams") ?: return emptyList()
        val out = ArrayList<OttStreamOption>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val directUrl = s.optString("url").trim().takeIf { it.startsWith("http") }.orEmpty()
            val externalUrl = s.optString("externalUrl").trim().takeIf { it.startsWith("http") }.orEmpty()
            if (directUrl.isEmpty() && externalUrl.isEmpty()) continue
            val name = s.optString("name").replace('\n', ' ').trim()
            val title = s.optString("title").ifBlank { s.optString("description") }.trim()
            val behavior = s.optJSONObject("behaviorHints")
            val headersObj = behavior?.optJSONObject("proxyHeaders")?.optJSONObject("request")
            val headers = mutableMapOf<String, String>()
            if (headersObj != null) {
                val keys = headersObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = headersObj.optString(k).trim()
                    if (v.isNotEmpty()) headers[k] = v
                }
            }
            val subs = parseEmbeddedSubtitles(s.optJSONArray("subtitles"))
            val combinedLabel = "$name $title"
            out.add(
                OttStreamOption(
                    id = "${addonName}_$i",
                    title = title.ifBlank { name.ifBlank { "Stream ${i + 1}" } },
                    sourceName = addonName.ifBlank { name.ifBlank { "Addon" } },
                    url = directUrl.ifBlank { externalUrl },
                    qualityLabel = inferQualityTag(combinedLabel),
                    isLive = false,
                    headers = headers,
                    subtitles = subs,
                    isExternalOnly = directUrl.isEmpty() && externalUrl.isNotEmpty(),
                    externalUrl = externalUrl
                )
            )
        }
        return out
    }

    fun parseStremioSubtitlesJson(json: String): List<OttSubtitleOption> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        return parseEmbeddedSubtitles(root.optJSONArray("subtitles"))
    }

    private fun parseEmbeddedSubtitles(arr: JSONArray?): List<OttSubtitleOption> {
        if (arr == null) return emptyList()
        val out = ArrayList<OttSubtitleOption>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url").trim()
            if (!url.startsWith("http")) continue
            val lang = o.optString("lang").ifBlank { "und" }.trim()
            val label = o.optString("label").ifBlank { lang.uppercase(Locale.US) }.trim()
            out.add(
                OttSubtitleOption(
                    id = o.optString("id").ifBlank { "sub_$i" },
                    url = url,
                    language = lang,
                    label = label
                )
            )
        }
        return out
    }

    /**
     * Parses standard M3U / M3U8 Live TV playlists including `#EXTINF`,
     * `tvg-logo`, `group-title`, `#EXTGRP:`, and `#EXTVLCOPT:` headers.
     */
    fun parseM3uPlaylist(
        content: String,
        playlistName: String,
        maxChannels: Int = 1500
    ): List<OttLiveChannel> {
        if (content.isBlank()) return emptyList()
        val lines = content.lineSequence()
        val channels = ArrayList<OttLiveChannel>()
        var currentName = ""
        var currentGroup = "General"
        var currentLogo = ""
        var currentId = ""
        var currentHeaders = mutableMapOf<String, String>()
        var hasExtInf = false

        for (rawLine in lines) {
            if (channels.size >= maxChannels) break
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    hasExtInf = true
                    currentHeaders = mutableMapOf()
                    currentLogo = extractAttr(line, "tvg-logo")
                    currentGroup = extractAttr(line, "group-title").ifBlank { "General" }
                    currentId = extractAttr(line, "tvg-id")
                    val tvgName = extractAttr(line, "tvg-name")
                    val commaIdx = line.lastIndexOf(',')
                    val trailingName = if (commaIdx >= 0 && commaIdx < line.length - 1) {
                        line.substring(commaIdx + 1).trim()
                    } else ""
                    currentName = trailingName.ifBlank { tvgName }.ifBlank { "Channel ${channels.size + 1}" }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(':').trim()
                    if (grp.isNotEmpty()) currentGroup = grp
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':').trim()
                    val eqIdx = opt.indexOf('=')
                    if (eqIdx > 0) {
                        val key = opt.substring(0, eqIdx).trim().lowercase(Locale.ROOT)
                        val value = opt.substring(eqIdx + 1).trim()
                        if (value.isNotEmpty()) {
                            when (key) {
                                "http-user-agent" -> currentHeaders["User-Agent"] = value
                                "http-referrer", "http-referer" -> currentHeaders["Referer"] = value
                                "http-origin" -> currentHeaders["Origin"] = value
                            }
                        }
                    }
                }
                line.startsWith("#") -> continue
                line.startsWith("http://", ignoreCase = true) ||
                    line.startsWith("https://", ignoreCase = true) -> {
                    if (hasExtInf || channels.isEmpty() || line.contains(".m3u8", true)) {
                        val cleanName = currentName.ifBlank { "Stream ${channels.size + 1}" }
                        channels.add(
                            OttLiveChannel(
                                id = currentId.ifBlank { "${playlistName}_${channels.size}_${line.hashCode()}" },
                                name = cleanName,
                                group = currentGroup.ifBlank { "General" },
                                logoUrl = currentLogo,
                                streamUrl = line,
                                playlistName = playlistName,
                                headers = currentHeaders.toMap()
                            )
                        )
                    }
                    hasExtInf = false
                    currentName = ""
                    currentGroup = "General"
                    currentLogo = ""
                    currentId = ""
                    currentHeaders = mutableMapOf()
                }
            }
        }
        return channels
    }

    private fun extractAttr(line: String, attr: String): String {
        val pattern = Regex("""$attr\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        return pattern.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    fun normalizeManifestUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = when {
            trimmed.startsWith("stremio://", ignoreCase = true) -> "https://" + trimmed.substring(10)
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
        return if (withScheme.endsWith("/manifest.json", ignoreCase = true)) {
            withScheme
        } else {
            withScheme.trimEnd('/') + "/manifest.json"
        }
    }

    fun inferQualityTag(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            "2160p" in lower || "4k" in lower || "uhd" in lower -> "4K"
            "1080p" in lower || "fhd" in lower -> "1080p"
            "720p" in lower -> "720p"
            "480p" in lower || "sd" in lower -> "480p"
            "360p" in lower -> "360p"
            ".m3u8" in lower || "hls" in lower -> "HLS"
            ".mpd" in lower || "dash" in lower -> "DASH"
            ".mp4" in lower -> "MP4"
            ".webm" in lower -> "WEBM"
            else -> ""
        }
    }

    fun formatDurationMs(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.1f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    fun headersToJson(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        return JSONObject().apply {
            headers.forEach { (k, v) -> put(k, v) }
        }.toString()
    }

    fun jsonToHeaders(json: String): Map<String, String> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (v.isNotBlank()) map[k] = v
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun optStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val s = array.optString(i).trim()
            if (s.isNotEmpty() && s != "null") out.add(s)
        }
        return out
    }
}
