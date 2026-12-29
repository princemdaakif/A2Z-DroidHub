package com.example.feature.downloader

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class SharedLinkEvent(
    val id: Long,
    val url: String
)

/**
 * Singleton event bus bridging Android ACTION_SEND intents (both cold-start onCreate
 * and warm onNewIntent) directly to the Compose root and DownloaderViewModel.
 */
object SharedLinkBus {
    private val seq = AtomicLong(1L)
    private val _events = MutableStateFlow<SharedLinkEvent?>(null)
    val events: StateFlow<SharedLinkEvent?> = _events.asStateFlow()

    fun extractUrl(rawText: String?): String? =
        MediaPlatformDetector.extractFirstUrl(rawText.orEmpty())

    fun emit(rawText: String?): Boolean {
        val url = extractUrl(rawText) ?: return false
        _events.value = SharedLinkEvent(id = seq.incrementAndGet(), url = url)
        return true
    }

    fun consume(eventId: Long): String? {
        val current = _events.value
        if (current != null && current.id == eventId) {
            _events.value = null
            return current.url
        }
        return null
    }

    fun consumeLatest(): String? {
        val current = _events.value ?: return null
        _events.value = null
        return current.url
    }
}

/**
 * Backwards-compatible wrapper forwarding to SharedLinkBus.
 */
object PendingDownloadUrlHolder {
    fun offer(raw: String?) {
        SharedLinkBus.emit(raw)
    }

    fun consume(): String? = SharedLinkBus.consumeLatest()
}

enum class DownloaderErrorKind {
    ENGINE_UPDATE_NEEDED,
    SIGN_IN_REQUIRED,
    PRIVATE_OR_INVALID,
    DRM_PROTECTED,
    UNSUPPORTED_LINK,
    REGION_BLOCKED,
    NO_STORAGE,
    NETWORK,
    UNKNOWN
}

data class ClassifiedDownloadError(
    val kind: DownloaderErrorKind,
    val headline: String,
    val explanation: String,
    val rawLog: String
)

data class LinkTypeInfo(
    val badgeText: String,
    val platformKey: String,
    val requiresAuth: Boolean = false,
    val iconLetter: String = "▶"
)

data class SupportedPlatformItem(
    val name: String,
    val domain: String,
    val tag: String
)

object MediaPlatformDetector {
    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    val popularPlatforms = listOf(
        SupportedPlatformItem("YouTube", "youtube.com", "Video / Shorts / Playlists"),
        SupportedPlatformItem("YouTube Music", "music.youtube.com", "HQ Audio / Albums"),
        SupportedPlatformItem("Instagram", "instagram.com", "Reels / Posts / Stories"),
        SupportedPlatformItem("Facebook", "facebook.com", "Videos / Reels / Watch"),
        SupportedPlatformItem("TikTok", "tiktok.com", "Shorts / Audio / No Watermark"),
        SupportedPlatformItem("X (Twitter)", "x.com", "Videos / GIFs / Spaces"),
        SupportedPlatformItem("Reddit", "reddit.com", "Videos / Media / GIFs"),
        SupportedPlatformItem("Vimeo", "vimeo.com", "HD / 4K Streams"),
        SupportedPlatformItem("Dailymotion", "dailymotion.com", "Video / Playlists"),
        SupportedPlatformItem("Twitch", "twitch.tv", "VODs / Clips"),
        SupportedPlatformItem("Kick", "kick.com", "VODs / Clips"),
        SupportedPlatformItem("Rumble", "rumble.com", "Video / Streams"),
        SupportedPlatformItem("Bilibili", "bilibili.com", "Anime / HD Video"),
        SupportedPlatformItem("VK Video", "vk.com", "Video / Clips"),
        SupportedPlatformItem("OK.ru", "ok.ru", "Movies / Clips"),
        SupportedPlatformItem("Streamable", "streamable.com", "Direct Clips"),
        SupportedPlatformItem("Threads", "threads.net", "Videos / Posts"),
        SupportedPlatformItem("Snapchat", "snapchat.com", "Spotlights / Stories"),
        SupportedPlatformItem("Pinterest", "pinterest.com", "Video Pins / Images"),
        SupportedPlatformItem("LinkedIn", "linkedin.com", "Video Posts"),
        SupportedPlatformItem("SoundCloud", "soundcloud.com", "Tracks / Playlists / HQ Audio"),
        SupportedPlatformItem("Bandcamp", "bandcamp.com", "Albums / Lossless Audio"),
        SupportedPlatformItem("Mixcloud", "mixcloud.com", "DJ Sets / Podcasts"),
        SupportedPlatformItem("TED", "ted.com", "Talks / Subtitles"),
        SupportedPlatformItem("Bluesky", "bsky.app", "Videos / GIFs"),
        SupportedPlatformItem("Tumblr", "tumblr.com", "Videos / GIFs / Photos"),
        SupportedPlatformItem("Imgur", "imgur.com", "MP4 / GIFV / Albums"),
        SupportedPlatformItem("Giphy", "giphy.com", "MP4 / GIF Loops"),
        SupportedPlatformItem("Loom", "loom.com", "Screen Recordings")
    )

    fun extractFirstUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', ']', ';', '>', '"', '\'')

    fun isValidHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("youtube.com") || lower.contains("youtu.be") || lower.contains("music.youtube.com")
    }

    /**
     * Resolves short links (youtu.be, fb.watch, t.co, vm.tiktok.com, pin.it, etc.)
     * to their canonical URL using HTTP redirect inspection.
     */
    suspend fun resolveShortLink(rawUrl: String): String = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase(Locale.US)

        // Fast path for youtu.be/<id>
        if (lower.contains("youtu.be/")) {
            val videoId = trimmed.substringAfter("youtu.be/").substringBefore('?').substringBefore('/')
            if (videoId.isNotBlank()) {
                val query = if (trimmed.contains('?')) "?" + trimmed.substringAfter('?') else ""
                return@withContext "https://www.youtube.com/watch?v=$videoId$query"
            }
        }

        val needsRedirect = lower.contains("fb.watch/") ||
            lower.contains("t.co/") ||
            lower.contains("vm.tiktok.com/") ||
            lower.contains("vt.tiktok.com/") ||
            lower.contains("pin.it/") ||
            lower.contains("instagr.am/") ||
            lower.contains("bit.ly/") ||
            lower.contains("tinyurl.com/") ||
            lower.contains("b23.tv/") ||
            lower.contains("dai.ly/")

        if (!needsRedirect) return@withContext trimmed

        runCatching {
            var currentUrl = trimmed
            for (redirectCount in 0 until 5) {
                val conn = (java.net.URL(currentUrl).openConnection() as java.net.HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "HEAD"
                    connectTimeout = 3500
                    readTimeout = 3500
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; Mobile)")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (!location.isNullOrBlank()) {
                        currentUrl = if (location.startsWith("http")) location else java.net.URL(java.net.URL(currentUrl), location).toString()
                    } else break
                } else {
                    conn.disconnect()
                    break
                }
            }
            currentUrl
        }.getOrDefault(trimmed)
    }

    fun detectLinkType(url: String): LinkTypeInfo {
        val lower = url.lowercase(Locale.US)
        extractDirectVideoExtension(url)?.let { ext ->
            return LinkTypeInfo("Direct Video (${ext.uppercase(Locale.US)})", "DIRECT_VIDEO", iconLetter = "🎞")
        }
        extractDirectAudioExtension(url)?.let { ext ->
            return LinkTypeInfo("Direct Audio (${ext.uppercase(Locale.US)})", "DIRECT_AUDIO", iconLetter = "🎧")
        }
        extractDirectPhotoExtension(url)?.let { ext ->
            return LinkTypeInfo("Direct Image (${ext.uppercase(Locale.US)})", "DIRECT_IMAGE", iconLetter = "🖼")
        }
        extractDirectFileExtension(url)?.let { ext ->
            return LinkTypeInfo("Direct File (${ext.uppercase(Locale.US)})", "DIRECT_FILE", iconLetter = "📦")
        }
        return when {
            lower.contains("music.youtube.com") -> {
                if (lower.contains("list=")) LinkTypeInfo("YouTube Music Playlist", "YOUTUBE_MUSIC", iconLetter = "♫")
                else LinkTypeInfo("YouTube Music", "YOUTUBE_MUSIC", iconLetter = "♫")
            }
            lower.contains("youtube.com") || lower.contains("youtu.be") -> {
                when {
                    lower.contains("/shorts/") -> LinkTypeInfo("YouTube Short", "YOUTUBE", iconLetter = "⚡")
                    lower.contains("list=") || lower.contains("/playlist") -> LinkTypeInfo("YouTube Playlist", "YOUTUBE", iconLetter = "☰")
                    lower.contains("/@") || lower.contains("/channel/") || lower.contains("/c/") || lower.contains("/user/") ->
                        LinkTypeInfo("YouTube Channel", "YOUTUBE", iconLetter = "👤")
                    lower.contains("/live/") -> LinkTypeInfo("YouTube Live", "YOUTUBE", iconLetter = "🔴")
                    else -> LinkTypeInfo("YouTube Video", "YOUTUBE", iconLetter = "▶")
                }
            }
            lower.contains("instagram.com") || lower.contains("instagr.am") -> {
                when {
                    lower.contains("/reel/") || lower.contains("/reels/") -> LinkTypeInfo("Instagram Reel", "INSTAGRAM", iconLetter = "📷")
                    lower.contains("/stories/") -> LinkTypeInfo("Instagram Story (sign-in)", "INSTAGRAM", requiresAuth = true, iconLetter = "🔒")
                    lower.contains("/p/") -> LinkTypeInfo("Instagram Post", "INSTAGRAM", iconLetter = "🖼")
                    else -> LinkTypeInfo("Instagram Post", "INSTAGRAM", iconLetter = "📷")
                }
            }
            lower.contains("facebook.com") || lower.contains("fb.watch") || lower.contains("fb.com") -> {
                when {
                    lower.contains("/reel/") || lower.contains("/reels/") -> LinkTypeInfo("Facebook Reel", "FACEBOOK", iconLetter = "📘")
                    lower.contains("/watch") || lower.contains("/videos/") || lower.contains("fb.watch") -> LinkTypeInfo("Facebook Video", "FACEBOOK", iconLetter = "📘")
                    else -> LinkTypeInfo("Facebook Post", "FACEBOOK", iconLetter = "📘")
                }
            }
            lower.contains("twitter.com") || lower.contains("x.com") || lower.contains("t.co") ->
                LinkTypeInfo("X (Twitter) Video", "X_TWITTER", iconLetter = "𝕏")
            lower.contains("tiktok.com") -> LinkTypeInfo("TikTok", "TIKTOK", iconLetter = "🎵")
            lower.contains("reddit.com") || lower.contains("redd.it") -> LinkTypeInfo("Reddit", "REDDIT", iconLetter = "👽")
            lower.contains("vimeo.com") -> LinkTypeInfo("Vimeo", "VIMEO", iconLetter = "🎬")
            lower.contains("dailymotion.com") || lower.contains("dai.ly") -> LinkTypeInfo("Dailymotion", "DAILYMOTION", iconLetter = "📺")
            lower.contains("twitch.tv") -> LinkTypeInfo("Twitch VOD / Clip", "TWITCH", iconLetter = "🎮")
            lower.contains("kick.com") -> LinkTypeInfo("Kick Clip / VOD", "KICK", iconLetter = "⚡")
            lower.contains("rumble.com") -> LinkTypeInfo("Rumble Video", "RUMBLE", iconLetter = "▶")
            lower.contains("bilibili.com") || lower.contains("b23.tv") -> LinkTypeInfo("Bilibili", "BILIBILI", iconLetter = "📺")
            lower.contains("vk.com") || lower.contains("vkvideo.ru") -> LinkTypeInfo("VK Video", "VK", iconLetter = "🎞")
            lower.contains("ok.ru") -> LinkTypeInfo("OK.ru Video", "OKRU", iconLetter = "🎞")
            lower.contains("streamable.com") -> LinkTypeInfo("Streamable", "STREAMABLE", iconLetter = "▶")
            lower.contains("pinterest.") || lower.contains("pin.it") -> LinkTypeInfo("Pinterest", "PINTEREST", iconLetter = "📌")
            lower.contains("threads.net") || lower.contains("threads.com") -> LinkTypeInfo("Threads", "THREADS", iconLetter = "🧵")
            lower.contains("snapchat.com") -> LinkTypeInfo("Snapchat", "SNAPCHAT", iconLetter = "👻")
            lower.contains("linkedin.com") -> LinkTypeInfo("LinkedIn", "LINKEDIN", iconLetter = "💼")
            lower.contains("soundcloud.com") -> LinkTypeInfo("SoundCloud", "SOUNDCLOUD", iconLetter = "🎧")
            lower.contains("bandcamp.com") -> LinkTypeInfo("Bandcamp", "BANDCAMP", iconLetter = "💿")
            lower.contains("mixcloud.com") -> LinkTypeInfo("Mixcloud", "MIXCLOUD", iconLetter = "🎧")
            lower.contains("ted.com") -> LinkTypeInfo("TED Talk", "TED", iconLetter = "🎤")
            lower.contains("bsky.app") -> LinkTypeInfo("Bluesky", "BLUESKY", iconLetter = "🦋")
            lower.contains("tumblr.com") -> LinkTypeInfo("Tumblr", "TUMBLR", iconLetter = "📱")
            lower.contains("imgur.com") -> LinkTypeInfo("Imgur Media", "IMGUR", iconLetter = "🖼")
            lower.contains("giphy.com") -> LinkTypeInfo("Giphy GIF/MP4", "GIPHY", iconLetter = "✨")
            lower.contains("loom.com") -> LinkTypeInfo("Loom Video", "LOOM", iconLetter = "🎥")
            else -> LinkTypeInfo("Supported Website", "WEBSITE", iconLetter = "🌐")
        }
    }

    private val DIRECT_VIDEO_EXTENSIONS = setOf(
        "mp4", "m4v", "mkv", "webm", "mov", "avi", "flv", "ts", "m3u8", "mpd"
    )
    private val DIRECT_AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "opus", "ogg", "flac", "wav"
    )
    private val DIRECT_PHOTO_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif"
    )
    private val DIRECT_FILE_EXTENSIONS = setOf(
        "apk", "apks", "xapk", "zip", "7z", "rar", "tar", "gz", "bz2", "xz",
        "pdf", "iso", "img", "bin", "dmg", "exe", "deb", "rpm", "doc", "docx"
    )

    private fun extractExtension(url: String): String {
        val cleanPath = url.substringBefore('#').substringBefore('?')
        return cleanPath.substringAfterLast('.', "").lowercase(Locale.US)
    }

    fun extractDirectVideoExtension(url: String): String? =
        extractExtension(url).takeIf { it in DIRECT_VIDEO_EXTENSIONS }

    fun extractDirectAudioExtension(url: String): String? =
        extractExtension(url).takeIf { it in DIRECT_AUDIO_EXTENSIONS }

    fun extractDirectPhotoExtension(url: String): String? =
        extractExtension(url).takeIf { it in DIRECT_PHOTO_EXTENSIONS }

    fun extractDirectFileExtension(url: String): String? =
        extractExtension(url).takeIf { it in DIRECT_FILE_EXTENSIONS }

    fun isDirectDownloadFileUrl(url: String): Boolean = extractDirectFileExtension(url) != null

    fun isDirectMediaStreamUrl(url: String): Boolean =
        extractDirectVideoExtension(url) != null ||
            extractDirectAudioExtension(url) != null ||
            extractDirectPhotoExtension(url) != null

    fun detectPlatform(url: String): String = when {
        isDirectDownloadFileUrl(url) -> "DIRECT_FILE"
        else -> detectLinkType(url).platformKey
    }

    private val knownDrmHosts = listOf(
        "open.spotify.com", "spotify.com", "music.apple.com", "tv.apple.com",
        "netflix.com", "primevideo.com", "disneyplus.com", "hotstar.com",
        "hbomax.com", "max.com", "hulu.com", "peacocktv.com",
        "paramountplus.com", "jiocinema.com", "sonyliv.com", "zee5.com"
    )

    fun isDrmUrl(url: String): Boolean {
        val host = runCatching { java.net.URI(url.trim()).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        if (host.isBlank()) return false
        return knownDrmHosts.any { host == it || host.endsWith(".$it") }
    }

    fun isDrmError(rawError: String): Boolean {
        val lower = rawError.lowercase(Locale.US)
        return lower.contains("drm") ||
            lower.contains("widevine") ||
            lower.contains("fairplay") ||
            lower.contains("playready") ||
            lower.contains("encrypted stream") ||
            lower.contains("copyright protection") ||
            lower.contains("known to use drm")
    }

    fun isUnsupportedError(rawError: String): Boolean {
        val lower = rawError.lowercase(Locale.US)
        return lower.contains("unsupported url") ||
            lower.contains("no video formats found") ||
            lower.contains("no media found") ||
            lower.contains("unable to find video") ||
            lower.contains("link is not supported") ||
            lower.contains("not a valid url")
    }

    fun isPreconditionOrApiError(rawError: String): Boolean {
        val lower = rawError.lowercase(Locale.US)
        return lower.contains("precondition check failed") ||
            lower.contains("http error 400") ||
            lower.contains("http error 403") ||
            lower.contains("unable to extract") ||
            lower.contains("nsig") ||
            lower.contains("signature extraction") ||
            lower.contains("requested format is not available") ||
            lower.contains("failed to extract any player response")
    }

    fun isSignInOrBotError(rawError: String): Boolean {
        val lower = rawError.lowercase(Locale.US)
        return lower.contains("sign in to confirm") ||
            lower.contains("please sign in") ||
            lower.contains("not a bot") ||
            lower.contains("login required") ||
            lower.contains("use --cookies") ||
            lower.contains("age-restricted") ||
            lower.contains("members-only")
    }

    fun classifyError(rawError: String, url: String = ""): ClassifiedDownloadError {
        val lower = rawError.lowercase(Locale.US)
        val isYt = isYouTubeUrl(url) || lower.contains("youtube")
        return when {
            isDrmUrl(url) || isDrmError(rawError) -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.DRM_PROTECTED,
                headline = "DRM protected link",
                explanation = "This link uses copyright protection (DRM), so it cannot be downloaded.",
                rawLog = rawError
            )
            isUnsupportedError(rawError) -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.UNSUPPORTED_LINK,
                headline = "Unsupported link",
                explanation = "No downloadable video, audio, or image was found on this page.",
                rawLog = rawError
            )
            lower.contains("enospc") || lower.contains("no space") || lower.contains("not enough free storage") ||
                lower.contains("not enough storage") || (lower.contains("storage") && lower.contains("full")) -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.NO_STORAGE,
                headline = "Not enough storage",
                explanation = "Free up space on your phone and tap Retry.",
                rawLog = rawError
            )
            lower.contains("unable to resolve") || lower.contains("timed out") || lower.contains("connection reset") ||
                lower.contains("network is unreachable") || lower.contains("failed to connect") ||
                lower.contains("no internet") || lower.contains("unknownhost") || lower.contains("connectexception") -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.NETWORK,
                headline = "No internet",
                explanation = "Check your Wi-Fi or mobile data connection and tap Retry.",
                rawLog = rawError
            )
            isPreconditionOrApiError(rawError) -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.ENGINE_UPDATE_NEEDED,
                headline = if (isYt) {
                    "YouTube changed its format — engine update needed"
                } else {
                    "Site format changed — engine update needed"
                },
                explanation = "Open Settings → Media Doctor and tap Update engine, then Retry.",
                rawLog = rawError
            )
            isSignInOrBotError(rawError) -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.SIGN_IN_REQUIRED,
                headline = "Sign-in required",
                explanation = "Add optional local cookies in Settings if this media requires an account.",
                rawLog = rawError
            )
            lower.contains("private") || lower.contains("unavailable") || lower.contains("video has been removed") -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.PRIVATE_OR_INVALID,
                headline = "Private or unavailable link",
                explanation = "Make sure the link is public and still exists.",
                rawLog = rawError
            )
            lower.contains("restricted in your region") || lower.contains("not available in your country") || lower.contains("geo_restricted") -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.REGION_BLOCKED,
                headline = "Blocked in your region",
                explanation = "The uploader restricted playback of this link in your region.",
                rawLog = rawError
            )
            else -> ClassifiedDownloadError(
                kind = DownloaderErrorKind.UNKNOWN,
                headline = "Download failed",
                explanation = "Tap Retry or check Media Doctor in Settings for details.",
                rawLog = rawError.ifBlank { "Unknown extraction error" }
            )
        }
    }

    fun toShortCardStatus(rawOrHeadline: String?): String {
        val text = rawOrHeadline.orEmpty().trim()
        if (text.isBlank()) return "Failed"
        val lower = text.lowercase(Locale.US)
        return when {
            lower.contains("drm") -> "DRM protected"
            lower.contains("unsupported") || lower.contains("not supported") -> "Unsupported link"
            lower.contains("storage") || lower.contains("space") -> "Not enough space"
            lower.contains("internet") || lower.contains("network") || lower.contains("offline") ||
                lower.contains("timed out") || lower.contains("timeout") ||
                lower.contains("failed to connect") || lower.contains("resolve") -> "No internet"
            lower.contains("wi-fi") || lower.contains("wifi") -> "Waiting for Wi-Fi"
            lower.contains("sign-in") || lower.contains("login") -> "Sign-in needed"
            lower.contains("region") -> "Region blocked"
            lower.contains("engine") -> "Update engine"
            else -> text.take(36)
        }
    }

    fun toFriendlyErrorMessage(rawError: String): String {
        val c = classifyError(rawError)
        return "${c.headline}. ${c.explanation}"
    }

    fun looksLikeSiteChangedError(errorText: String): Boolean =
        isPreconditionOrApiError(errorText) || isSignInOrBotError(errorText)
}

/**
 * Encrypts optional WebView sign-in cookies or imported Netscape cookies.txt locally
 * using Android Keystore AES-256-GCM. Never transmitted off-device.
 */
@Singleton
class EncryptedCookieStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("a2z_dl_secure_cookies", Context.MODE_PRIVATE)
    private val keyAlias = "a2z_droidhub_dl_cookies_aes256"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encryptAndStore(label: String, netscapeContent: String): Result<Unit> = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val enc = cipher.doFinal(netscapeContent.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(enc, Base64.NO_WRAP))
            .putString("domain", label)
            .apply()
    }

    fun saveCookiesNetscape(domain: String, rawCookies: String) {
        if (rawCookies.isBlank()) return
        val cleanDomain = domain.removePrefix("www.").removePrefix("m.").ifBlank { "youtube.com" }
        val netscape = buildString {
            appendLine("# Netscape HTTP Cookie File")
            rawCookies.split(";").map { it.trim() }.filter { it.contains("=") }.forEach { pair ->
                val name = pair.substringBefore("=").trim()
                val value = pair.substringAfter("=").trim()
                if (name.isNotBlank()) {
                    appendLine(".$cleanDomain\tTRUE\t/\tTRUE\t0\t$name\t$value")
                }
            }
        }
        encryptAndStore(cleanDomain, netscape)
    }

    fun saveRawNetscapeFile(sourceLabel: String, netscapeText: String): Result<Int> {
        val lines = netscapeText.lineSequence()
            .map { it.trimEnd('\r') }
            .toList()
        val cookieRows = lines.filter { line ->
            val trimmed = line.trim()
            trimmed.isNotBlank() && !trimmed.startsWith("#") && trimmed.split('\t').size >= 7
        }
        if (cookieRows.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid Netscape cookies found in file. Export cookies in Netscape cookies.txt format."))
        }
        val normalized = buildString {
            appendLine("# Netscape HTTP Cookie File")
            cookieRows.forEach { appendLine(it) }
        }
        val label = "${sourceLabel.ifBlank { "cookies.txt" }} (${cookieRows.size} entries)"
        return encryptAndStore(label, normalized).map { cookieRows.size }
    }

    fun hasSavedCookies(): Boolean = !prefs.getString("data", null).isNullOrBlank()

    fun savedDomain(): String = prefs.getString("domain", "").orEmpty()

    fun writeDecryptedTempCookieFile(): File? = runCatching {
        val ivB64 = prefs.getString("iv", null) ?: return null
        val dataB64 = prefs.getString("data", null) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
        val plain = cipher.doFinal(Base64.decode(dataB64, Base64.NO_WRAP))
        File(context.cacheDir, "dl_cookies_tmp.txt").apply { writeBytes(plain) }
    }.getOrNull()

    fun clear() {
        prefs.edit().clear().apply()
        runCatching { File(context.cacheDir, "dl_cookies_tmp.txt").delete() }
    }
}

object DownloadServiceSignal {
    private val _stopAllSeq = MutableStateFlow(0L)
    val stopAllSeq: StateFlow<Long> = _stopAllSeq.asStateFlow()

    private val _pauseAllSeq = MutableStateFlow(0L)
    val pauseAllSeq: StateFlow<Long> = _pauseAllSeq.asStateFlow()

    fun emitStopAll() {
        _stopAllSeq.value = _stopAllSeq.value + 1L
    }

    fun emitPauseAll() {
        _pauseAllSeq.value = _pauseAllSeq.value + 1L
    }
}

class DownloadForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isRunning.set(false)
                startRequested.set(false)
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_ALL -> {
                DownloadServiceSignal.emitPauseAll()
                isRunning.set(false)
                startRequested.set(false)
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_ALL -> {
                DownloadServiceSignal.emitStopAll()
                runCatching {
                    DownloaderRetryPolicy.cleanupStaleDownloadCache(applicationContext.cacheDir)
                }
                isRunning.set(false)
                startRequested.set(false)
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "A2Z DroidHub Downloader" }
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty().ifBlank { "Downloading media..." }
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1

        ensureChannel(this)
        val notif = buildProgressNotification(this, title, text, progress)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            isRunning.set(true)
            startRequested.set(false)
        }.onFailure {
            isRunning.set(false)
            startRequested.set(false)
            if (hasNotificationPermission(this)) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, notif)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning.set(false)
        startRequested.set(false)
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 dataSync quota limit reached — pause cleanly so partial bytes are preserved for resume.
        DownloadServiceSignal.emitPauseAll()
        isRunning.set(false)
        startRequested.set(false)
        AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
        stopSelf()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_downloader_live_v3"
        private const val COMPLETE_CHANNEL_ID = "a2z_downloader_done_v1"
        private const val NOTIF_ID = 7120
        private const val COMPLETE_NOTIF_ID = 7121
        private const val ACTION_STOP = "com.example.downloader.STOP"
        private const val ACTION_PAUSE_ALL = "com.example.downloader.PAUSE_ALL"
        private const val ACTION_STOP_ALL = "com.example.downloader.STOP_ALL"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PROGRESS = "progress"

        private val isRunning = java.util.concurrent.atomic.AtomicBoolean(false)
        private val startRequested = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile
        private var lastNotifyMs = 0L

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val live = NotificationChannel(
                CHANNEL_ID,
                "Active Media Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Live progress and speed for video, audio, and playlist downloads"
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(live)

            val done = NotificationChannel(
                COMPLETE_CHANNEL_ID,
                "Completed Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when downloads or playlists finish"
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(done)
        }

        private fun buildProgressNotification(
            context: Context,
            title: String,
            text: String,
            progress: Int
        ): Notification {
            val openPi = PendingIntent.getActivity(
                context,
                320,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "downloader"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val pausePi = PendingIntent.getService(
                context,
                322,
                Intent(context, DownloadForegroundService::class.java).setAction(ACTION_PAUSE_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val stopPi = PendingIntent.getService(
                context,
                321,
                Intent(context, DownloadForegroundService::class.java).setAction(ACTION_STOP_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText("Media Hub")
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_pause, "Pause", pausePi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)

            if (progress in 0..100) {
                builder.setProgress(100, progress, false)
            } else {
                builder.setProgress(100, 0, true)
            }
            return builder.build()
        }

        fun hasNotificationPermission(context: Context): Boolean {
            val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            if (!runtimeGranted) return false
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            return nm?.areNotificationsEnabled() ?: true
        }

        fun update(context: Context, title: String, text: String, progress: Int = -1) {
            runCatching {
                ensureChannel(context)
                val notif = buildProgressNotification(context, title, text, progress)
                if (hasNotificationPermission(context)) {
                    val now = System.currentTimeMillis()
                    if (!isRunning.get() || now - lastNotifyMs >= 300L || progress >= 100) {
                        lastNotifyMs = now
                        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NOTIF_ID, notif)
                    }
                }
                if (!isRunning.get() && startRequested.compareAndSet(false, true)) {
                    val i = Intent(context, DownloadForegroundService::class.java)
                        .putExtra(EXTRA_TITLE, title)
                        .putExtra(EXTRA_TEXT, text)
                        .putExtra(EXTRA_PROGRESS, progress)
                    runCatching {
                        ContextCompat.startForegroundService(context, i)
                    }.onFailure {
                        startRequested.set(false)
                    }
                }
            }
        }

        fun showCompletedSummary(context: Context, title: String, text: String) {
            runCatching {
                if (!hasNotificationPermission(context)) return
                ensureChannel(context)
                val openPi = PendingIntent.getActivity(
                    context,
                    323,
                    Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "downloader"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val notif = NotificationCompat.Builder(context, COMPLETE_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setSilent(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setContentIntent(openPi)
                    .build()
                nm.notify(COMPLETE_NOTIF_ID, notif)
            }
        }

        fun stop(context: Context) {
            val wasActive = isRunning.getAndSet(false) or startRequested.getAndSet(false)
            if (wasActive) {
                runCatching {
                    context.startService(Intent(context, DownloadForegroundService::class.java).setAction(ACTION_STOP))
                }
            }
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID)
            }
        }
    }
}

class EngineUpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return Result.success()
        }
        return runCatching {
            YoutubeDL.getInstance().init(applicationContext)
            val updated = runCatching {
                YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.NIGHTLY)
            }.getOrElse {
                YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.STABLE)
            }
            if (updated != null) {
                applicationContext.getSharedPreferences("a2z_downloader_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putLong("last_ytdlp_updated_ms", System.currentTimeMillis())
                    .apply()
            }
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val WORK_NAME = "a2z_ytdlp_weekly_update"
        fun scheduleWeekly(context: Context) {
            val req = PeriodicWorkRequestBuilder<EngineUpdateCheckWorker>(3, TimeUnit.DAYS)
                .setInitialDelay(3, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }
}

data class MediaFormatOption(
    val id: String,
    val label: String,
    val formatSelector: String,
    val extension: String,
    val estimatedBytes: Long = 0L,
    val height: Int = 0
)

data class MediaPreviewResult(
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnailUrl: String,
    val videoOptions: List<MediaFormatOption>,
    val audioOptions: List<MediaFormatOption>,
    val photoUrls: List<String>,
    val playlistItems: List<PlaylistEntryItem> = emptyList(),
    val viewCountText: String = "",
    val uploadDateText: String = "",
    val platformBadge: String = "",
    val usedAlternateClient: Boolean = false,
    val isPlaylist: Boolean = false,
    val skippedUnavailableCount: Int = 0,
    val singleVideoFallbackUrl: String = ""
)

data class PlaylistEntryItem(
    val id: String,
    val title: String,
    val url: String,
    val selected: Boolean = true,
    val index: Int = 1,
    val durationSec: Long = 0L,
    val thumbnailUrl: String = "",
    val uploader: String = ""
)

data class DownloaderDiagnosticsSnapshot(
    val initialized: Boolean = false,
    val isInitializing: Boolean = false,
    val isReinstalling: Boolean = false,
    val isUpdating: Boolean = false,
    val ytdlReady: Boolean = false,
    val ffmpegReady: Boolean = false,
    val aria2cReady: Boolean = false,
    val ytdlVersion: String = "",
    val ytdlVersionName: String = "",
    val needsEngineUpdate: Boolean = false,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null,
    val ffmpegError: String? = null,
    val aria2cError: String? = null,
    val nativeLibDir: String = "",
    val hasLibPython: Boolean = false,
    val hasLibFfmpeg: Boolean = false,
    val hasLibAria2c: Boolean = false,
    val logs: List<String> = emptyList()
)

object DirectHtmlMediaExtractor {
    private val ogVideoRegex = Regex("""<meta[^>]+(?:property|name)=["'](?:og:video(?::secure_url|:url)?|twitter:player:stream)["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ogAudioRegex = Regex("""<meta[^>]+(?:property|name)=["']og:audio(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ogImageRegex = Regex("""<meta[^>]+(?:property|name)=["']og:image(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ogTitleRegex = Regex("""<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val titleTagRegex = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val videoSrcRegex = Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val audioSrcRegex = Regex("""<audio[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val contentUrlRegex = Regex(""""contentUrl"\s*:\s*"(https?://[^"]+)"""", RegexOption.IGNORE_CASE)

    private val imgSrcRegex = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    fun parseFromHtml(pageUrl: String, html: String): MediaPreviewResult? {
        val baseUrl = runCatching { java.net.URL(pageUrl) }.getOrNull()
        fun resolve(raw: String?): String? {
            val trimmed = raw?.trim()?.replace("&amp;", "&").orEmpty()
            if (trimmed.isBlank() || trimmed.startsWith("data:", true)) return null
            return runCatching {
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
                else if (baseUrl != null) java.net.URL(baseUrl, trimmed).toString()
                else null
            }.getOrNull()
        }

        val videoCandidates = buildList {
            ogVideoRegex.findAll(html).forEach { resolve(it.groupValues[1])?.let(::add) }
            contentUrlRegex.findAll(html).forEach { resolve(it.groupValues[1])?.let(::add) }
            videoSrcRegex.findAll(html).forEach { resolve(it.groupValues[1])?.let(::add) }
        }.distinct().filter {
            !it.endsWith(".jpg", true) && !it.endsWith(".png", true) && !it.endsWith(".webp", true)
        }

        val audioCandidates = buildList {
            ogAudioRegex.findAll(html).forEach { resolve(it.groupValues[1])?.let(::add) }
            audioSrcRegex.findAll(html).forEach { resolve(it.groupValues[1])?.let(::add) }
        }.distinct()

        val photoCandidates = buildList {
            ogImageRegex.findAll(html).forEach { resolve(it.groupValues[1])?.let(::add) }
            imgSrcRegex.findAll(html)
                .mapNotNull { resolve(it.groupValues[1]) }
                .filter { url ->
                    val l = url.lowercase(Locale.US)
                    !l.contains("favicon") && !l.contains("sprite") && !l.endsWith(".svg")
                }
                .take(12)
                .forEach(::add)
        }.distinct()

        if (videoCandidates.isEmpty() && audioCandidates.isEmpty() && photoCandidates.isEmpty()) return null

        val title = ogTitleRegex.find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: titleTagRegex.find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: pageUrl.substringAfter("://").substringBefore('/')

        val videoOptions = videoCandidates.mapIndexed { idx, streamUrl ->
            val ext = MediaPlatformDetector.extractDirectVideoExtension(streamUrl) ?: "mp4"
            MediaFormatOption(
                id = "html_v_$idx",
                label = if (idx == 0) "Extracted Stream (${ext.uppercase(Locale.US)})" else "Stream #${idx + 1} (${ext.uppercase(Locale.US)})",
                formatSelector = "direct_http:$streamUrl",
                extension = ext
            )
        }
        val audioOptions = audioCandidates.mapIndexed { idx, streamUrl ->
            val ext = MediaPlatformDetector.extractDirectAudioExtension(streamUrl) ?: "mp3"
            MediaFormatOption(
                id = "html_a_$idx",
                label = "Extracted Audio (${ext.uppercase(Locale.US)})",
                formatSelector = "direct_http:$streamUrl",
                extension = ext
            )
        }
        val primaryTarget = videoCandidates.firstOrNull()
            ?: audioCandidates.firstOrNull()
            ?: photoCandidates.firstOrNull()
            ?: pageUrl
        return MediaPreviewResult(
            sourceUrl = primaryTarget,
            title = title.take(120),
            uploader = baseUrl?.host.orEmpty(),
            durationSec = 0L,
            thumbnailUrl = photoCandidates.firstOrNull().orEmpty(),
            videoOptions = videoOptions,
            audioOptions = audioOptions,
            photoUrls = photoCandidates,
            playlistItems = listOf(
                PlaylistEntryItem(
                    id = "html_1",
                    title = title.take(120),
                    url = primaryTarget,
                    selected = true,
                    thumbnailUrl = photoCandidates.firstOrNull().orEmpty()
                )
            ),
            platformBadge = if (videoOptions.isEmpty() && audioOptions.isEmpty()) "Web Images" else "Direct Webpage Stream"
        )
    }

    fun extract(pageUrl: String, client: okhttp3.OkHttpClient): MediaPreviewResult? = runCatching {
        val req = okhttp3.Request.Builder()
            .url(pageUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
            if (contentType.startsWith("video/") || contentType.startsWith("audio/")) {
                val isAudio = contentType.startsWith("audio/")
                val ext = contentType.substringAfter('/').substringBefore(';').ifBlank { if (isAudio) "mp3" else "mp4" }
                val len = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                val fileName = pageUrl.substringBefore('?').substringAfterLast('/').ifBlank { "media.$ext" }
                return@use MediaPreviewResult(
                    sourceUrl = pageUrl,
                    title = fileName,
                    uploader = "Direct Media Stream",
                    durationSec = 0L,
                    thumbnailUrl = "",
                    videoOptions = if (!isAudio) listOf(MediaFormatOption("direct_stream", "Direct ${ext.uppercase(Locale.US)}", "direct_http:$pageUrl", ext, len)) else emptyList(),
                    audioOptions = if (isAudio) listOf(MediaFormatOption("direct_audio", "Direct ${ext.uppercase(Locale.US)}", "direct_http:$pageUrl", ext, len)) else emptyList(),
                    photoUrls = emptyList(),
                    playlistItems = listOf(PlaylistEntryItem("direct_1", fileName, pageUrl, true)),
                    platformBadge = "Direct Stream"
                )
            }
            if (!contentType.contains("html") && contentType.isNotBlank()) return@use null
            val html = resp.body?.string()?.take(512_000).orEmpty()
            if (html.isBlank()) null else parseFromHtml(pageUrl, html)
        }
    }.getOrNull()
}

@Singleton
class DownloaderEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cookieStore: EncryptedCookieStore,
    private val okHttpClient: okhttp3.OkHttpClient
) {
    private val prefs = context.getSharedPreferences("a2z_downloader_prefs", Context.MODE_PRIVATE)
    private val metadataHttpClient: okhttp3.OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val mediaStreamHttpClient: okhttp3.OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val previewCache = com.example.core.network.InMemoryLruCache<String, MediaPreviewResult>(maxEntries = 48)
    private val domainBreaker = com.example.core.network.SourceCircuitBreaker(failureThreshold = 4, openCooldownMs = 30_000L)
    private val activeHttpCalls = java.util.concurrent.ConcurrentHashMap<String, okhttp3.Call>()
    private val partialRootDir: File by lazy { File(context.filesDir, "dl_partial").apply { mkdirs() } }

    fun workDirFor(processId: String): File = File(partialRootDir, processId).apply { mkdirs() }

    fun getAvailableStorageBytes(): Long = runCatching {
        val target = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            ?.takeIf { it.exists() || it.mkdirs() }
            ?: context.filesDir
        val stat = android.os.StatFs(target.absolutePath)
        stat.availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    fun hasEnoughFreeSpace(expectedBytes: Long, safetyMarginBytes: Long = 32L * 1024L * 1024L): Boolean {
        val required = expectedBytes.coerceAtLeast(0L) + safetyMarginBytes
        return getAvailableStorageBytes() >= required
    }

    fun getSavedPartialBytes(processId: String): Long {
        val dir = File(partialRootDir, processId)
        val cacheWork = File(context.cacheDir, "dl_work_$processId")
        val cacheDirect = File(context.cacheDir, "dl_direct_$processId")
        return listOf(dir, cacheWork, cacheDirect)
            .filter { it.exists() && it.isDirectory }
            .sumOf { folder ->
                folder.listFiles().orEmpty().filter { it.isFile }.sumOf { it.length() }
            }
    }

    @Volatile
    private var initialized = false
    @Volatile
    private var weeklyUpdateScheduled = false
    @Volatile
    private var autoUpdatedThisSession = false
    private val logBuffer = ArrayDeque<String>(180)

    private val _diagnostics = MutableStateFlow(buildInitialSnapshot())
    val diagnostics: StateFlow<DownloaderDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private fun buildInitialSnapshot(): DownloaderDiagnosticsSnapshot {
        val libDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        val dirFile = if (libDir.isNotBlank()) File(libDir) else null
        val lastUpdated = prefs.getLong(KEY_LAST_UPDATED_MS, 0L)
        return DownloaderDiagnosticsSnapshot(
            nativeLibDir = libDir,
            hasLibPython = dirFile?.let { File(it, "libpython.so").exists() } ?: false,
            hasLibFfmpeg = dirFile?.let { File(it, "libffmpeg.so").exists() } ?: false,
            hasLibAria2c = dirFile?.let { File(it, "libaria2c.so").exists() } ?: false,
            lastUpdatedMs = lastUpdated,
            needsEngineUpdate = isUpdateStale(lastUpdated, "")
        )
    }

    private fun isUpdateStale(lastUpdatedMs: Long, versionText: String): Boolean {
        if (lastUpdatedMs == 0L) return true
        val ageDays = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - lastUpdatedMs)
        if (ageDays >= 14L) return true
        val yearMatch = Regex("""(20\d{2})\.(\d{2})""").find(versionText)
        if (yearMatch != null) {
            val y = yearMatch.groupValues[1].toIntOrNull() ?: 2025
            if (y < 2025) return true
        }
        return false
    }

    private fun appendLog(line: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date())
        synchronized(logBuffer) {
            if (logBuffer.size >= 180) logBuffer.removeFirst()
            logBuffer.addLast("[$stamp] $line")
            _diagnostics.value = _diagnostics.value.copy(logs = logBuffer.toList())
        }
    }

    private fun formatError(t: Throwable): String = buildString {
        append(t.javaClass.simpleName)
        val msg = t.message?.trim()
        if (!msg.isNullOrBlank()) append(": ").append(msg)
        val causeMsg = t.cause?.message?.trim()
        if (!causeMsg.isNullOrBlank() && causeMsg != msg) {
            append(" | cause: ").append(t.cause?.javaClass?.simpleName).append(": ").append(causeMsg)
        }
    }

    suspend fun ensureInitialized(forceReinstall: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            val msg = "Video downloader engine requires Android 7.0 (API 24) or newer."
            _diagnostics.value = _diagnostics.value.copy(
                initialized = false,
                isInitializing = false,
                isReinstalling = false,
                ytdlReady = false,
                ffmpegReady = false,
                aria2cReady = false,
                lastError = msg
            )
            appendLog(msg)
            return@withContext Result.failure(UnsupportedOperationException(msg))
        }
        if (initialized && !forceReinstall) return@withContext Result.success(Unit)
        val libDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        val dirFile = if (libDir.isNotBlank()) File(libDir) else null
        val hasPy = dirFile?.let { File(it, "libpython.so").exists() } ?: false
        val hasFf = dirFile?.let { File(it, "libffmpeg.so").exists() } ?: false
        val hasAria = dirFile?.let { File(it, "libaria2c.so").exists() } ?: false

        _diagnostics.value = _diagnostics.value.copy(
            isInitializing = true,
            isReinstalling = forceReinstall,
            nativeLibDir = libDir,
            hasLibPython = hasPy,
            hasLibFfmpeg = hasFf,
            hasLibAria2c = hasAria
        )

        var ytdlOk = false
        var ffmpegOk = false
        var ariaOk = false
        var ytdlErrText: String? = null
        var ffmpegErrText: String? = null
        var ariaErrText: String? = null

        try {
            appendLog(if (forceReinstall) "Reinstalling yt-dlp/Python/FFmpeg/Aria2c binaries..." else "Initializing YoutubeDL engine...")
            if (forceReinstall) {
                val baseDir = File(context.noBackupFilesDir, YoutubeDL.baseName)
                val packagesDir = File(baseDir, "packages").apply { mkdirs() }
                runCatching { File(packagesDir, "yt-dlp").deleteRecursively() }
                runCatching { File(packagesDir, "python").deleteRecursively() }
                runCatching { File(packagesDir, "ffmpeg").deleteRecursively() }
                runCatching { File(packagesDir, "aria2c").deleteRecursively() }
                YoutubeDL.getInstance().init(context)
                YoutubeDL.getInstance().initPython(context, packagesDir)
                YoutubeDL.getInstance().init_ytdlp(context, packagesDir)
            } else {
                YoutubeDL.getInstance().init(context)
            }
            ytdlOk = true
            appendLog("YoutubeDL initialized OK.")
        } catch (t: Throwable) {
            ytdlErrText = formatError(t)
            appendLog("YoutubeDL init FAILED: $ytdlErrText")
        }

        if (ytdlOk) {
            try {
                FFmpeg.getInstance().init(context)
                ffmpegOk = true
                appendLog("FFmpeg initialized OK.")
            } catch (t: Throwable) {
                ffmpegErrText = formatError(t)
                appendLog("FFmpeg init error: $ffmpegErrText")
            }

            try {
                Aria2c.getInstance().init(context)
                ariaOk = true
                appendLog("Aria2c initialized OK.")
            } catch (t: Throwable) {
                ariaErrText = formatError(t)
                appendLog("Aria2c init error: $ariaErrText")
            }
        }

        val ver = runCatching { YoutubeDL.getInstance().version(context).orEmpty() }.getOrDefault("")
        val verName = runCatching { YoutubeDL.getInstance().versionName(context).orEmpty() }.getOrDefault("")
        val lastUpdated = prefs.getLong(KEY_LAST_UPDATED_MS, 0L)

        initialized = ytdlOk
        _diagnostics.value = _diagnostics.value.copy(
            initialized = ytdlOk,
            isInitializing = false,
            isReinstalling = false,
            ytdlReady = ytdlOk,
            ffmpegReady = ffmpegOk,
            aria2cReady = ariaOk,
            ytdlVersion = ver,
            ytdlVersionName = verName,
            lastUpdatedMs = lastUpdated,
            needsEngineUpdate = isUpdateStale(lastUpdated, verName.ifBlank { ver }),
            lastError = ytdlErrText,
            ffmpegError = ffmpegErrText,
            aria2cError = ariaErrText
        )

        if (ytdlOk) {
            if (!weeklyUpdateScheduled) {
                weeklyUpdateScheduled = true
                runCatching { EngineUpdateCheckWorker.scheduleWeekly(context) }
            }
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(ytdlErrText ?: "YoutubeDL initialization failed"))
        }
    }

    suspend fun reinstallEngine(): Result<String> = withContext(Dispatchers.IO) {
        val res = ensureInitialized(forceReinstall = true)
        res.map {
            val ver = _diagnostics.value.ytdlVersionName.ifBlank { _diagnostics.value.ytdlVersion }.ifBlank { "ready" }
            "Engine reinstalled ($ver)"
        }
    }

    /**
     * Updates yt-dlp binary using the NIGHTLY channel first (fastest YouTube extractor fixes),
     * falling back automatically to STABLE if nightly cannot be reached.
     */
    suspend fun updateEngine(): Result<String> = withContext(Dispatchers.IO) {
        ensureInitialized().getOrElse { return@withContext Result.failure(it) }
        _diagnostics.value = _diagnostics.value.copy(isUpdating = true)
        appendLog("Checking for yt-dlp update (NIGHTLY channel)...")
        try {
            var usedChannel = "NIGHTLY"
            val status = try {
                YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.NIGHTLY)
            } catch (nightlyErr: Throwable) {
                appendLog("NIGHTLY update unavailable (${nightlyErr.message}); falling back to STABLE...")
                usedChannel = "STABLE"
                YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            }
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_UPDATED_MS, now).apply()
            autoUpdatedThisSession = true
            val ver = runCatching { YoutubeDL.getInstance().version(context).orEmpty() }.getOrDefault("")
            val verName = runCatching { YoutubeDL.getInstance().versionName(context).orEmpty() }.getOrDefault("")
            val label = verName.ifBlank { ver }.ifBlank { "latest" }
            val msg = "yt-dlp updated via $usedChannel (${status?.name ?: "UP_TO_DATE"} • $label)"
            appendLog(msg)
            _diagnostics.value = _diagnostics.value.copy(
                isUpdating = false,
                ytdlVersion = ver,
                ytdlVersionName = verName,
                lastUpdatedMs = now,
                needsEngineUpdate = false,
                lastError = null
            )
            Result.success(msg)
        } catch (t: Throwable) {
            val errText = formatError(t)
            appendLog("Update failed: $errText")
            _diagnostics.value = _diagnostics.value.copy(isUpdating = false, lastError = errText)
            Result.failure(t)
        }
    }

    fun buildDiagnosticsReport(): String {
        val d = _diagnostics.value
        return buildString {
            appendLine("=== A2Z DroidHub Video Downloader Diagnostics ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT}, Android ${Build.VERSION.RELEASE})")
            appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("Native lib dir: ${d.nativeLibDir}")
            appendLine("Native .so present: python=${d.hasLibPython}, ffmpeg=${d.hasLibFfmpeg}, aria2c=${d.hasLibAria2c}")
            appendLine("YoutubeDL ready=${d.ytdlReady}, version=${d.ytdlVersion}, versionName=${d.ytdlVersionName}, needsUpdate=${d.needsEngineUpdate}")
            appendLine("FFmpeg ready=${d.ffmpegReady}${d.ffmpegError?.let { " (error: $it)" } ?: ""}")
            appendLine("Aria2c ready=${d.aria2cReady}${d.aria2cError?.let { " (error: $it)" } ?: ""}")
            appendLine("Last error: ${d.lastError ?: "None"}")
            appendLine("--- Engine Logs (${d.logs.size}) ---")
            d.logs.forEach { appendLine(it) }
        }
    }

    fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net: Network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    suspend fun fetchPreview(
        url: String,
        forceAlternateClient: Boolean = false,
        singleVideoOnly: Boolean = false,
        onStatusUpdate: (String) -> Unit = {}
    ): Result<MediaPreviewResult> = withContext(Dispatchers.IO) {
        if (MediaPlatformDetector.isDrmUrl(url)) {
            return@withContext Result.failure(
                IllegalStateException("This link uses copyright protection (DRM) and cannot be downloaded.")
            )
        }
        val resolvedUrl = MediaPlatformDetector.resolveShortLink(url)
        if (MediaPlatformDetector.isDrmUrl(resolvedUrl)) {
            return@withContext Result.failure(
                IllegalStateException("This link uses copyright protection (DRM) and cannot be downloaded.")
            )
        }
        val hostKey = runCatching { java.net.URL(resolvedUrl).host.lowercase(Locale.US) }.getOrDefault("unknown")
        val cacheKey = "$resolvedUrl|$forceAlternateClient|$singleVideoOnly"
        if (!forceAlternateClient) {
            previewCache.get(cacheKey)?.let { cached ->
                com.example.core.logging.LocalStructuredLogger.d("Downloader", "Preview LRU cache hit for $hostKey")
                return@withContext Result.success(cached)
            }
        }
        if (!domainBreaker.allowRequest(hostKey)) {
            val msg = domainBreaker.formatUnavailableMessage(hostKey, hostKey)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val directVideoExt = MediaPlatformDetector.extractDirectVideoExtension(resolvedUrl)
        val directAudioExt = MediaPlatformDetector.extractDirectAudioExtension(resolvedUrl)
        val directPhotoExt = MediaPlatformDetector.extractDirectPhotoExtension(resolvedUrl)
        val directExt = MediaPlatformDetector.extractDirectFileExtension(resolvedUrl)

        fun probeContentLength(target: String): Long = runCatching {
            val req = okhttp3.Request.Builder().url(target).head().build()
            metadataHttpClient.newCall(req).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)

        if (directVideoExt != null || directAudioExt != null || directPhotoExt != null || directExt != null) {
            return@withContext runCatching {
                val extLabel = (directVideoExt ?: directAudioExt ?: directPhotoExt ?: directExt!!).uppercase(Locale.US)
                val extLower = directVideoExt ?: directAudioExt ?: directPhotoExt ?: directExt!!
                val sizeBytes = probeContentLength(resolvedUrl)
                val rawName = resolvedUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
                    .ifBlank { "media.$extLower" }
                val isHlsOrDash = extLower == "m3u8" || extLower == "mpd"
                val selectorPrefix = if (isHlsOrDash) "bestvideo+bestaudio/best" else "direct_http:$resolvedUrl"
                val built = when {
                    directVideoExt != null -> MediaPreviewResult(
                        sourceUrl = resolvedUrl,
                        title = rawName,
                        uploader = "Direct Video ($extLabel)",
                        durationSec = 0L,
                        thumbnailUrl = "",
                        videoOptions = listOf(
                            MediaFormatOption("direct_video", "Direct $extLabel Video", selectorPrefix, if (isHlsOrDash) "mp4" else extLower, sizeBytes)
                        ),
                        audioOptions = listOf(
                            MediaFormatOption("mp3", "Extract MP3 Audio", "bestaudio/best", "mp3", sizeBytes / 4)
                        ),
                        photoUrls = emptyList(),
                        playlistItems = listOf(PlaylistEntryItem("direct_1", rawName, resolvedUrl, true)),
                        platformBadge = "Direct Video ($extLabel)"
                    )
                    directAudioExt != null -> MediaPreviewResult(
                        sourceUrl = resolvedUrl,
                        title = rawName,
                        uploader = "Direct Audio ($extLabel)",
                        durationSec = 0L,
                        thumbnailUrl = "",
                        videoOptions = emptyList(),
                        audioOptions = listOf(
                            MediaFormatOption("direct_audio", "Direct $extLabel Audio", selectorPrefix, extLower, sizeBytes)
                        ),
                        photoUrls = emptyList(),
                        playlistItems = listOf(PlaylistEntryItem("direct_1", rawName, resolvedUrl, true)),
                        platformBadge = "Direct Audio ($extLabel)"
                    )
                    directPhotoExt != null -> MediaPreviewResult(
                        sourceUrl = resolvedUrl,
                        title = rawName,
                        uploader = "Direct Image ($extLabel)",
                        durationSec = 0L,
                        thumbnailUrl = resolvedUrl,
                        videoOptions = emptyList(),
                        audioOptions = emptyList(),
                        photoUrls = listOf(resolvedUrl),
                        playlistItems = listOf(PlaylistEntryItem("direct_1", rawName, resolvedUrl, true, thumbnailUrl = resolvedUrl)),
                        platformBadge = "Direct Image ($extLabel)"
                    )
                    else -> MediaPreviewResult(
                        sourceUrl = resolvedUrl,
                        title = rawName,
                        uploader = "Direct HTTP File ($extLabel)",
                        durationSec = 0L,
                        thumbnailUrl = "",
                        videoOptions = listOf(
                            MediaFormatOption("direct_file", "Direct File ($extLabel)", "direct_file", extLower, sizeBytes)
                        ),
                        audioOptions = emptyList(),
                        photoUrls = emptyList(),
                        playlistItems = listOf(PlaylistEntryItem("direct_1", rawName, resolvedUrl, true)),
                        platformBadge = "Direct File"
                    )
                }
                previewCache.put(cacheKey, built)
                domainBreaker.recordSuccess(hostKey)
                built
            }
        }

        val initRes = ensureInitialized()
        if (initRes.isFailure) {
            val htmlFallback = DirectHtmlMediaExtractor.extract(resolvedUrl, metadataHttpClient)
            if (htmlFallback != null) {
                previewCache.put(cacheKey, htmlFallback)
                return@withContext Result.success(htmlFallback)
            }
            return@withContext Result.failure(initRes.exceptionOrNull()!!)
        }

        // Auto-update once on first run if engine has never been updated yet
        val neverUpdated = prefs.getLong(KEY_LAST_UPDATED_MS, 0L) == 0L
        if (neverUpdated && !autoUpdatedThisSession) {
            onStatusUpdate("Updating yt-dlp engine to latest nightly...")
            appendLog("First-use auto-update of yt-dlp engine triggered...")
            runCatching { updateEngine() }
            autoUpdatedThisSession = true
        }

        val cookieFile = cookieStore.writeDecryptedTempCookieFile()
        val isPlaylistUrl = !singleVideoOnly && PlaylistUrlNormalizer.isPlaylistOrChannelUrl(resolvedUrl)
        val singleFallback = if (PlaylistUrlNormalizer.hasSingleVideoAndPlaylist(resolvedUrl)) {
            PlaylistUrlNormalizer.extractSingleVideoUrl(resolvedUrl).orEmpty()
        } else {
            ""
        }
        val isYt = MediaPlatformDetector.isYouTubeUrl(resolvedUrl)

        fun buildRequest(targetUrl: String = resolvedUrl, extractorArgs: String? = null): YoutubeDLRequest =
            YoutubeDLRequest(targetUrl).apply {
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("--retries", "3")
                addOption("--fragment-retries", "3")
                if (cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }
                if (!extractorArgs.isNullOrBlank()) {
                    addOption("--extractor-args", extractorArgs)
                }
            }

        try {
            appendLog("Analyzing URL: $resolvedUrl (playlist=$isPlaylistUrl, singleOnly=$singleVideoOnly, alt=$forceAlternateClient)")

            if (isPlaylistUrl) {
                onStatusUpdate("Scanning playlist entries & metadata...")
                val playlistRes = fetchPlaylistPreview(
                    resolvedUrl = resolvedUrl,
                    singleVideoFallbackUrl = singleFallback,
                    cookieFile = cookieFile,
                    forceAlternateClient = forceAlternateClient,
                    onStatusUpdate = onStatusUpdate
                )
                if (playlistRes != null && playlistRes.playlistItems.isNotEmpty()) {
                    appendLog("Playlist Preview OK: ${playlistRes.title} (${playlistRes.playlistItems.size} items, skipped=${playlistRes.skippedUnavailableCount})")
                    return@withContext Result.success(playlistRes)
                }
                appendLog("Playlist returned 0 entries; falling back to single-item analysis.")
            }

            val singleTargetUrl = if (singleVideoOnly && singleFallback.isNotBlank()) singleFallback else resolvedUrl
            onStatusUpdate("Reading media metadata & formats...")

            var usedAlternate = forceAlternateClient
            var info: VideoInfo? = null
            var lastThrowable: Throwable? = null

            val firstArgs = if (forceAlternateClient && isYt) ALT_YT_EXTRACTOR_ARGS else null
            try {
                info = YoutubeDL.getInstance().getInfo(buildRequest(singleTargetUrl, firstArgs))
            } catch (t1: Throwable) {
                lastThrowable = t1
                val err1 = formatError(t1)
                appendLog("Primary extraction failed: $err1")

                if (!autoUpdatedThisSession && MediaPlatformDetector.isPreconditionOrApiError(err1)) {
                    onStatusUpdate("Updating yt-dlp engine...")
                    appendLog("Precondition/400 error detected; auto-updating yt-dlp nightly & retrying...")
                    val updRes = runCatching { updateEngine() }.getOrNull()
                    autoUpdatedThisSession = true
                    if (updRes?.isSuccess == true) {
                        onStatusUpdate("Retrying analysis with updated yt-dlp...")
                        try {
                            info = YoutubeDL.getInstance().getInfo(buildRequest(singleTargetUrl, null))
                            usedAlternate = false
                        } catch (t2: Throwable) {
                            lastThrowable = t2
                            appendLog("Retry after update failed: ${formatError(t2)}")
                        }
                    }
                }

                if (info == null && isYt) {
                    val lastErrStr = lastThrowable?.let(::formatError).orEmpty()
                    val shouldTryAlt = forceAlternateClient ||
                        MediaPlatformDetector.isPreconditionOrApiError(lastErrStr) ||
                        MediaPlatformDetector.isSignInOrBotError(lastErrStr)
                    if (shouldTryAlt) {
                        val fallbackClients = listOf(ALT_YT_EXTRACTOR_ARGS, ALT_YT_EXTRACTOR_ARGS_SECONDARY)
                            .filter { it != firstArgs }
                        for (args in fallbackClients) {
                            onStatusUpdate("Trying alternate extraction client...")
                            appendLog("Retrying with --extractor-args \"$args\"")
                            try {
                                info = YoutubeDL.getInstance().getInfo(buildRequest(singleTargetUrl, args))
                                usedAlternate = true
                                break
                            } catch (tAlt: Throwable) {
                                lastThrowable = tAlt
                                appendLog("Alternate client failed: ${formatError(tAlt)}")
                            }
                        }
                    }
                }
            }

            val resolvedInfo = info ?: throw (lastThrowable ?: IllegalStateException("Extraction failed"))
            val built = buildPreviewFromVideoInfo(
                resolvedUrl = singleTargetUrl,
                originalUrl = resolvedUrl,
                info = resolvedInfo,
                usedAlternate = usedAlternate
            )
            previewCache.put(cacheKey, built)
            domainBreaker.recordSuccess(hostKey)
            com.example.core.logging.LocalStructuredLogger.i("Downloader", "Preview extracted: ${built.title}")
            appendLog("Preview OK: ${built.title} (${built.videoOptions.size} qualities)")
            Result.success(built)
        } catch (t: Throwable) {
            val htmlFallback = DirectHtmlMediaExtractor.extract(resolvedUrl, metadataHttpClient)
            if (htmlFallback != null) {
                previewCache.put(cacheKey, htmlFallback)
                domainBreaker.recordSuccess(hostKey)
                appendLog("Direct HTML media extraction succeeded for $hostKey")
                return@withContext Result.success(htmlFallback)
            }
            domainBreaker.recordFailure(hostKey, t.message)
            val errText = formatError(t)
            com.example.core.logging.LocalStructuredLogger.w("Downloader", "Preview failed on $hostKey: $errText")
            appendLog("Preview FAILED: $errText")
            _diagnostics.value = _diagnostics.value.copy(lastError = errText)
            Result.failure(t)
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    private fun fetchPlaylistPreview(
        resolvedUrl: String,
        singleVideoFallbackUrl: String,
        cookieFile: File?,
        forceAlternateClient: Boolean,
        onStatusUpdate: (String) -> Unit
    ): MediaPreviewResult? {
        val canonicalPlaylistUrl = PlaylistUrlNormalizer.toCanonicalPlaylistUrl(resolvedUrl)
        val isYt = MediaPlatformDetector.isYouTubeUrl(resolvedUrl)

        fun buildPlaylistRequest(extractorArgs: String? = null): YoutubeDLRequest =
            YoutubeDLRequest(canonicalPlaylistUrl).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--ignore-errors")
                addOption("--no-warnings")
                addOption("--yes-playlist")
                addOption("--playlist-end", "500")
                addOption("--retries", "3")
                if (cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }
                if (!extractorArgs.isNullOrBlank()) {
                    addOption("--extractor-args", extractorArgs)
                }
            }

        var usedAlternate = forceAlternateClient
        var parsed: ParsedPlaylistResult? = null
        val firstArgs = if (forceAlternateClient && isYt) ALT_YT_EXTRACTOR_ARGS else null

        val attempts = buildList {
            add(firstArgs to false)
            if (isYt) {
                if (firstArgs != ALT_YT_EXTRACTOR_ARGS) add(ALT_YT_EXTRACTOR_ARGS to true)
                if (firstArgs != ALT_YT_EXTRACTOR_ARGS_SECONDARY) add(ALT_YT_EXTRACTOR_ARGS_SECONDARY to true)
            }
        }

        for ((idx, pair) in attempts.withIndex()) {
            val (args, isAlt) = pair
            if (idx > 0) {
                onStatusUpdate("Trying alternate playlist loader...")
            }
            val execId = "pl_preview_${System.currentTimeMillis()}_$idx"
            val result = runCatching {
                YoutubeDL.getInstance().execute(buildPlaylistRequest(args), execId)
            }
            val stdout = result.getOrNull()?.out.orEmpty()
            if (stdout.isNotBlank()) {
                val candidate = YoutubePlaylistParser.parseFlatPlaylistJson(stdout, resolvedUrl)
                if (candidate != null && candidate.entries.isNotEmpty()) {
                    parsed = candidate
                    usedAlternate = isAlt
                    break
                }
            }
            result.exceptionOrNull()?.let { err ->
                val msg = formatError(err)
                appendLog("Playlist attempt #${idx + 1} error: $msg")
                if (!autoUpdatedThisSession && MediaPlatformDetector.isPreconditionOrApiError(msg)) {
                    onStatusUpdate("Updating yt-dlp for playlist support...")
                    runCatching {
                        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.NIGHTLY)
                    }
                    autoUpdatedThisSession = true
                }
            }
        }

        val playlist = parsed ?: return null
        val entryCount = playlist.entries.size.coerceAtLeast(1)
        val avgDurationSec = if (playlist.totalDurationSec > 0L) {
            (playlist.totalDurationSec / entryCount).coerceIn(45L, 7200L)
        } else {
            210L
        }
        val basePerItemTotal = avgDurationSec * 1_400_000L / 8L

        val videoOptions = listOf(
            MediaFormatOption(
                id = "best",
                label = "Best Video",
                formatSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best[ext=mp4]/best",
                extension = "mp4",
                estimatedBytes = basePerItemTotal,
                height = 1080
            ),
            MediaFormatOption(
                id = "2160p",
                label = "4K UHD",
                formatSelector = "bestvideo[height<=2160][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=2160]+bestaudio/best[height<=2160]/best",
                extension = "mp4",
                estimatedBytes = (basePerItemTotal * 2.2).toLong(),
                height = 2160
            ),
            MediaFormatOption(
                id = "1080p",
                label = "1080p HD",
                formatSelector = "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080]/best",
                extension = "mp4",
                estimatedBytes = (basePerItemTotal * 0.85).toLong().coerceAtLeast(512_000L),
                height = 1080
            ),
            MediaFormatOption(
                id = "720p",
                label = "720p HD",
                formatSelector = "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=720]+bestaudio/best[height<=720]/best",
                extension = "mp4",
                estimatedBytes = (basePerItemTotal * 0.50).toLong().coerceAtLeast(384_000L),
                height = 720
            ),
            MediaFormatOption(
                id = "480p",
                label = "480p",
                formatSelector = "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=480]+bestaudio/best[height<=480]/best",
                extension = "mp4",
                estimatedBytes = (basePerItemTotal * 0.28).toLong().coerceAtLeast(256_000L),
                height = 480
            ),
            MediaFormatOption(
                id = "360p",
                label = "360p",
                formatSelector = "bestvideo[height<=360][ext=mp4]+bestaudio[ext=m4a]/best[height<=360]/best",
                extension = "mp4",
                estimatedBytes = (basePerItemTotal * 0.18).toLong().coerceAtLeast(180_000L),
                height = 360
            )
        )

        val mp3Est = (avgDurationSec * 320_000L / 8L).coerceAtLeast(128_000L)
        val audioOptions = listOf(
            MediaFormatOption("mp3", "MP3 320k", "bestaudio/best", "mp3", mp3Est),
            MediaFormatOption("m4a", "M4A AAC", "bestaudio[ext=m4a]/bestaudio/best", "m4a", (mp3Est * 0.82).toLong().coerceAtLeast(96_000L)),
            MediaFormatOption("opus", "Opus HQ", "bestaudio/best", "opus", (mp3Est * 0.65).toLong().coerceAtLeast(64_000L))
        )

        val distinctPhotos = buildList {
            if (playlist.thumbnailUrl.isNotBlank()) add(playlist.thumbnailUrl)
            playlist.entries.forEach { entry ->
                if (entry.thumbnailUrl.isNotBlank()) add(entry.thumbnailUrl)
            }
        }.distinct().take(12)

        return MediaPreviewResult(
            sourceUrl = resolvedUrl,
            title = playlist.title,
            uploader = playlist.uploader,
            durationSec = playlist.totalDurationSec,
            thumbnailUrl = playlist.thumbnailUrl,
            videoOptions = videoOptions,
            audioOptions = audioOptions,
            photoUrls = distinctPhotos,
            playlistItems = playlist.entries,
            viewCountText = "${playlist.entries.size} videos",
            uploadDateText = if (playlist.skippedUnavailableCount > 0) "${playlist.skippedUnavailableCount} unavailable skipped" else "",
            platformBadge = if (playlist.isPlaylist) "YouTube Playlist • ${playlist.entries.size}" else MediaPlatformDetector.detectLinkType(resolvedUrl).badgeText,
            usedAlternateClient = usedAlternate,
            isPlaylist = true,
            skippedUnavailableCount = playlist.skippedUnavailableCount,
            singleVideoFallbackUrl = singleVideoFallbackUrl
        )
    }

    private fun buildPreviewFromVideoInfo(
        resolvedUrl: String,
        originalUrl: String,
        info: VideoInfo,
        usedAlternate: Boolean
    ): MediaPreviewResult {
        val formats = info.formats.orEmpty()
        val durationSec = info.duration.toLong().coerceAtLeast(0L)
        val audioBytes = estimateBestAudioBytes(formats, durationSec)

        // Discover real video heights from extracted formats
        val heightBuckets = linkedMapOf<Int, Long>()
        for (fmt in formats) {
            val h = fmt.height
            if (h >= 144) {
                val est = estimateFormatBytes(fmt, durationSec)
                val existing = heightBuckets[h] ?: 0L
                if (est > existing) heightBuckets[h] = est
            }
        }

        val fallbackTotal = formats.maxOfOrNull { estimateFormatBytes(it, durationSec) }?.takeIf { it > 0L }
            ?: ((durationSec.coerceAtLeast(60L)) * 1_400_000L / 8L)

        val videoOptions = mutableListOf<MediaFormatOption>()
        val maxHeight = heightBuckets.keys.maxOrNull() ?: 0
        val bestLabel = when {
            maxHeight >= 2160 -> "Best (4K)"
            maxHeight >= 1440 -> "Best (2K)"
            maxHeight >= 1080 -> "Best (1080p)"
            maxHeight >= 720 -> "Best (720p)"
            else -> "Best Video"
        }
        val bestEst = (heightBuckets[maxHeight] ?: fallbackTotal) + audioBytes
        videoOptions += MediaFormatOption(
            id = "best",
            label = bestLabel,
            formatSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best[ext=mp4]/best",
            extension = "mp4",
            estimatedBytes = bestEst,
            height = maxHeight
        )

        val standardTiers = listOf(
            2160 to "4K",
            1440 to "2K",
            1080 to "1080p",
            720 to "720p",
            480 to "480p",
            360 to "360p"
        )
        val availableTiers = if (heightBuckets.isNotEmpty()) {
            standardTiers.filter { (tierH, _) ->
                heightBuckets.keys.any { h -> h in (tierH - 120)..(tierH + 120) }
            }.ifEmpty {
                listOf(1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p")
            }
        } else {
            listOf(1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p")
        }

        for ((tierH, tierLabel) in availableTiers) {
            val matchedSize = heightBuckets.entries
                .filter { it.key in (tierH - 120)..(tierH + 120) }
                .maxOfOrNull { it.value }
            val estSize = if (matchedSize != null && matchedSize > 0L) {
                matchedSize + audioBytes
            } else {
                val ratio = when (tierH) {
                    2160 -> 1.85
                    1440 -> 1.25
                    1080 -> 0.78
                    720 -> 0.48
                    480 -> 0.28
                    else -> 0.18
                }
                (fallbackTotal * ratio).toLong().coerceAtLeast(256_000L)
            }
            videoOptions += MediaFormatOption(
                id = "${tierH}p",
                label = tierLabel,
                formatSelector = "bestvideo[height<=$tierH][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$tierH]+bestaudio/best[height<=$tierH][ext=mp4]/best[height<=$tierH]/best",
                extension = "mp4",
                estimatedBytes = estSize,
                height = tierH
            )
        }

        val mp3Est = audioBytes.takeIf { it > 0L } ?: (durationSec.coerceAtLeast(30L) * 320_000L / 8L)
        val audioOptions = listOf(
            MediaFormatOption("mp3", "MP3 320k", "bestaudio/best", "mp3", mp3Est),
            MediaFormatOption("m4a", "M4A AAC", "bestaudio[ext=m4a]/bestaudio/best", "m4a", (mp3Est * 0.85).toLong().coerceAtLeast(128_000L)),
            MediaFormatOption("opus", "Opus HQ", "bestaudio/best", "opus", (mp3Est * 0.65).toLong().coerceAtLeast(96_000L))
        )

        val ytId = info.id?.takeIf { it.isNotBlank() } ?: PlaylistUrlNormalizer.extractYouTubeVideoId(resolvedUrl).orEmpty()
        val photos = buildList {
            info.thumbnail?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (MediaPlatformDetector.isYouTubeUrl(resolvedUrl) && ytId.isNotBlank()) {
                addAll(PlaylistUrlNormalizer.youtubeThumbnailCandidates(ytId))
            }
        }.distinct()

        val thumb = info.thumbnail.orEmpty().ifBlank { photos.firstOrNull().orEmpty() }
        val entryTitle = info.title?.takeIf { it.isNotBlank() } ?: "Media Download"
        val playlistItems = listOf(
            PlaylistEntryItem(
                id = ytId.ifBlank { resolvedUrl.hashCode().toString() },
                title = entryTitle,
                url = resolvedUrl,
                selected = true,
                index = 1,
                durationSec = durationSec,
                thumbnailUrl = thumb,
                uploader = info.uploader.orEmpty()
            )
        )

        val detected = MediaPlatformDetector.detectLinkType(resolvedUrl)
        val viewCountText = formatViewCount(info.viewCount)
        val uploadDateText = formatUploadDate(info.uploadDate)

        return MediaPreviewResult(
            sourceUrl = resolvedUrl,
            title = entryTitle,
            uploader = info.uploader.orEmpty(),
            durationSec = durationSec,
            thumbnailUrl = thumb,
            videoOptions = videoOptions,
            audioOptions = audioOptions,
            photoUrls = photos,
            playlistItems = playlistItems,
            viewCountText = viewCountText,
            uploadDateText = uploadDateText,
            platformBadge = detected.badgeText,
            usedAlternateClient = usedAlternate,
            isPlaylist = false,
            singleVideoFallbackUrl = if (PlaylistUrlNormalizer.isPlaylistOrChannelUrl(originalUrl)) originalUrl else ""
        )
    }

    private fun estimateFormatBytes(fmt: VideoFormat, durationSec: Long): Long {
        if (fmt.fileSize > 0L) return fmt.fileSize
        if (fmt.fileSizeApproximate > 0L) return fmt.fileSizeApproximate
        if (fmt.tbr > 0 && durationSec > 0L) {
            return (fmt.tbr.toLong() * 1000L / 8L) * durationSec
        }
        return 0L
    }

    private fun estimateBestAudioBytes(formats: List<VideoFormat>, durationSec: Long): Long {
        val audioOnly = formats.filter { it.height <= 0 && !it.acodec.isNullOrBlank() && it.acodec != "none" }
        val maxAudio = audioOnly.maxOfOrNull { estimateFormatBytes(it, durationSec) } ?: 0L
        if (maxAudio > 0L) return maxAudio
        return if (durationSec > 0L) (durationSec * 160_000L / 8L) else 0L
    }

    private fun formatViewCount(raw: String?): String {
        val count = raw?.trim()?.toLongOrNull() ?: return ""
        if (count <= 0L) return ""
        return when {
            count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", count / 1_000_000_000.0)
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM views", count / 1_000_000.0)
            count >= 1_000L -> String.format(Locale.US, "%.1fK views", count / 1_000.0)
            else -> "$count views"
        }
    }

    private fun formatUploadDate(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.length != 8 || !clean.all { it.isDigit() }) return ""
        val year = clean.substring(0, 4)
        val monthIdx = clean.substring(4, 6).toIntOrNull()?.minus(1) ?: return ""
        val day = clean.substring(6, 8).toIntOrNull() ?: return ""
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val month = months.getOrNull(monthIdx) ?: return ""
        return "$month $day, $year"
    }

    suspend fun downloadToMediaStore(
        processId: String,
        url: String,
        mediaType: String, // VIDEO, AUDIO, PHOTOS
        formatSelector: String,
        extension: String,
        includeSubtitles: Boolean,
        useAlternateClient: Boolean = false,
        preferredTitle: String = "",
        ultraSpeed: Boolean = true,
        expectedTotalBytes: Long = 0L,
        onBytesProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit = { _, _, _ -> },
        onProgress: (Float, String) -> Unit
    ): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        if (MediaPlatformDetector.isDrmUrl(url)) {
            return@withContext Result.failure(IllegalStateException("DRM protected link cannot be downloaded."))
        }
        if (!hasEnoughFreeSpace(expectedTotalBytes)) {
            return@withContext Result.failure(IllegalStateException("Not enough free storage space (ENOSPC)."))
        }
        if (formatSelector.startsWith("direct_http:")) {
            val directTarget = formatSelector.removePrefix("direct_http:").ifBlank { url }
            val folder = when (mediaType) {
                "AUDIO" -> "Download/A2Z-DroidHub/Audio"
                "PHOTOS" -> "Download/A2Z-DroidHub/Photos"
                else -> "Download/A2Z-DroidHub/Video"
            }
            return@withContext downloadDirectHttpToMediaStore(
                processId = processId,
                url = directTarget,
                extension = extension,
                relativeFolder = folder,
                mediaType = mediaType,
                preferredTitle = preferredTitle,
                onBytesProgress = onBytesProgress,
                onProgress = onProgress
            )
        }
        if (formatSelector == "direct_file" || MediaPlatformDetector.isDirectDownloadFileUrl(url)) {
            return@withContext downloadDirectHttpToMediaStore(
                processId = processId,
                url = url,
                extension = extension,
                relativeFolder = "Download/A2Z-DroidHub/Files",
                mediaType = "FILE",
                preferredTitle = preferredTitle,
                onBytesProgress = onBytesProgress,
                onProgress = onProgress
            )
        }
        val cookieFile = cookieStore.writeDecryptedTempCookieFile()
        if (mediaType.equals("PHOTOS", ignoreCase = true)) {
            return@withContext try {
                downloadPhotoToMediaStore(
                    processId = processId,
                    sourceUrl = url,
                    imageUrl = formatSelector,
                    preferredTitle = preferredTitle,
                    cookieFile = cookieFile,
                    onBytesProgress = onBytesProgress,
                    onProgress = onProgress
                )
            } finally {
                runCatching { cookieFile?.delete() }
            }
        }

        ensureInitialized().getOrElse {
            runCatching { cookieFile?.delete() }
            return@withContext Result.failure(it)
        }
        val tmpDir = workDirFor(processId)
        val isYt = MediaPlatformDetector.isYouTubeUrl(url)

        fun buildDownloadRequest(
            useAria2c: Boolean,
            extractorArgs: String?,
            embedThumbInAudio: Boolean = true,
            selectorOverride: String? = null
        ): YoutubeDLRequest =
            YoutubeDLRequest(url).apply {
                addOption("-o", "${tmpDir.absolutePath}/%(title).80B.%(ext)s")
                addOption("--continue")
                addOption("--no-mtime")
                addOption("--no-playlist")
                addOption("--no-check-formats")
                addOption("--no-write-comments")
                addOption("--no-write-info-json")
                addOption("--no-write-description")
                addOption("--retries", "2")
                addOption("--fragment-retries", "2")
                addOption("--extractor-retries", "2")
                addOption("--socket-timeout", "10")
                addOption("--geo-bypass")
                addOption("--concurrent-fragments", if (ultraSpeed) "8" else "4")
                addOption("--buffer-size", "64K")
                if (!useAria2c) {
                    addOption("--http-chunk-size", "10M")
                }
                if (cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }
                if (!extractorArgs.isNullOrBlank()) {
                    addOption("--extractor-args", extractorArgs)
                }
                if (useAria2c && _diagnostics.value.aria2cReady) {
                    val conns = if (ultraSpeed) "16" else "8"
                    addOption("--downloader", "libaria2c.so")
                    addOption(
                        "--external-downloader-args",
                        "aria2c:-c -x $conns -s $conns -k 1M --min-split-size=512K --file-allocation=none --max-tries=2 --retry-wait=1"
                    )
                }
                val effSelector = selectorOverride?.takeIf { it.isNotBlank() } ?: formatSelector
                when (mediaType) {
                    "AUDIO" -> {
                        val fmt = extension.ifBlank { "mp3" }
                        addOption("-x")
                        addOption("--audio-format", fmt)
                        if (fmt.equals("mp3", ignoreCase = true) && ultraSpeed) {
                            addOption("--audio-quality", "320K")
                        } else {
                            addOption("--audio-quality", "0")
                        }
                        addOption("--postprocessor-args", "ffmpeg:-threads 4")
                        if (embedThumbInAudio) addOption("--embed-thumbnail")
                        addOption("-f", effSelector.ifBlank { "bestaudio/best" })
                    }
                    else -> {
                        addOption(
                            "-f",
                            effSelector.ifBlank {
                                "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best[ext=mp4]/best"
                            }
                        )
                        if (extension.equals("mp4", ignoreCase = true)) {
                            addOption("--merge-output-format", "mp4")
                        }
                        if (includeSubtitles) {
                            addOption("--write-subs")
                            addOption("--write-auto-subs")
                            addOption("--sub-langs", "en.*")
                        }
                    }
                }
            }

        data class DownloadStage(
            val label: String,
            val useAria2c: Boolean,
            val extractorArgs: String?,
            val embedThumb: Boolean,
            val selectorOverride: String? = null
        )

        fun isValidDownloadedOutput(): File? =
            tmpDir.listFiles()
                ?.filter {
                    it.isFile &&
                        !it.name.endsWith(".part") &&
                        !it.name.endsWith(".aria2") &&
                        !it.name.endsWith(".ytdl") &&
                        !it.name.endsWith(".vtt") &&
                        !it.name.endsWith(".srt") &&
                        it.length() > 0L
                }
                ?.maxByOrNull { it.length() }

        try {
            appendLog("Starting download [$mediaType, ultra=$ultraSpeed]: $url (alt=$useAlternateClient)")
            val ariaReady = _diagnostics.value.aria2cReady
            val useAriaPrimary = ariaReady && mediaType != "AUDIO"
            val embedAudioThumbPrimary = mediaType == "AUDIO" && !ultraSpeed
            val primaryArgs = when {
                useAlternateClient && isYt -> ALT_YT_EXTRACTOR_ARGS
                isYt -> FAST_YT_EXTRACTOR_ARGS
                else -> null
            }

            val stages = buildList {
                add(
                    DownloadStage(
                        label = "primary",
                        useAria2c = useAriaPrimary,
                        extractorArgs = primaryArgs,
                        embedThumb = embedAudioThumbPrimary
                    )
                )
                if (useAriaPrimary) {
                    add(
                        DownloadStage(
                            label = "native-chunked",
                            useAria2c = false,
                            extractorArgs = primaryArgs,
                            embedThumb = embedAudioThumbPrimary
                        )
                    )
                }
                if (isYt) {
                    add(
                        DownloadStage(
                            label = "alt-client-1",
                            useAria2c = useAriaPrimary,
                            extractorArgs = ALT_YT_EXTRACTOR_ARGS,
                            embedThumb = false
                        )
                    )
                    add(
                        DownloadStage(
                            label = "alt-client-2-relaxed",
                            useAria2c = false,
                            extractorArgs = ALT_YT_EXTRACTOR_ARGS_SECONDARY,
                            embedThumb = false,
                            selectorOverride = if (mediaType == "AUDIO") "bestaudio/best" else "best[ext=mp4]/best"
                        )
                    )
                } else if (mediaType == "AUDIO" && embedAudioThumbPrimary) {
                    add(
                        DownloadStage(
                            label = "audio-no-thumb",
                            useAria2c = false,
                            extractorArgs = primaryArgs,
                            embedThumb = false,
                            selectorOverride = "bestaudio/best"
                        )
                    )
                }
            }

            var lastErr: Throwable? = null
            var succeeded = false

            for ((idx, stage) in stages.withIndex()) {
                if (idx > 0) {
                    onProgress(0f, "[auto-fix] Retrying (${stage.label})...")
                    appendLog("Auto-fix stage #${idx + 1} (${stage.label}) for $url")
                }
                val attemptRes = runCatching {
                    YoutubeDL.getInstance().execute(
                        buildDownloadRequest(
                            useAria2c = stage.useAria2c,
                            extractorArgs = stage.extractorArgs,
                            embedThumbInAudio = stage.embedThumb,
                            selectorOverride = stage.selectorOverride
                        ),
                        processId
                    ) { pct, _, line ->
                        onProgress(pct.coerceIn(0f, 100f), line.orEmpty())
                    }
                }
                if (attemptRes.isSuccess && isValidDownloadedOutput() != null) {
                    succeeded = true
                    break
                }
                val err = attemptRes.exceptionOrNull()
                    ?: IllegalStateException("Download finished with no output file")
                if (err is kotlinx.coroutines.CancellationException) throw err
                lastErr = err
                val errText = formatError(err)
                appendLog("Stage '${stage.label}' failed: $errText")

                val kind = MediaPlatformDetector.classifyError(errText, url).kind
                if (kind == DownloaderErrorKind.NO_STORAGE ||
                    kind == DownloaderErrorKind.DRM_PROTECTED ||
                    kind == DownloaderErrorKind.UNSUPPORTED_LINK ||
                    errText.contains("InterruptedException", true) ||
                    errText.contains("destroyed", true)
                ) {
                    // Keep partial files so pause/retry resumes cleanly!
                    break
                }
            }

            if (!succeeded && lastErr != null && !autoUpdatedThisSession) {
                val errText = formatError(lastErr)
                if (MediaPlatformDetector.isPreconditionOrApiError(errText)) {
                    appendLog("Auto-updating yt-dlp nightly to heal API error...")
                    onProgress(0f, "[auto-fix] Updating yt-dlp engine...")
                    val upd = runCatching { updateEngine() }.getOrNull()
                    autoUpdatedThisSession = true
                    if (upd?.isSuccess == true) {
                        val healRes = runCatching {
                            YoutubeDL.getInstance().execute(
                                buildDownloadRequest(
                                    useAria2c = false,
                                    extractorArgs = if (isYt) ALT_YT_EXTRACTOR_ARGS else null,
                                    embedThumbInAudio = false,
                                    selectorOverride = if (mediaType == "AUDIO") "bestaudio/best" else "best[ext=mp4]/best"
                                ),
                                processId
                            ) { pct, _, line ->
                                onProgress(pct.coerceIn(0f, 100f), line.orEmpty())
                            }
                        }
                        if (healRes.isSuccess && isValidDownloadedOutput() != null) {
                            succeeded = true
                        } else if (healRes.exceptionOrNull() != null) {
                            lastErr = healRes.exceptionOrNull()
                        }
                    }
                }
            }

            if (!succeeded) {
                throw (lastErr ?: IllegalStateException("Download failed after auto-fix attempts."))
            }

            val outputFile = isValidDownloadedOutput()
                ?: error("Download completed but output file was not found.")
            if (!hasEnoughFreeSpace(outputFile.length(), safetyMarginBytes = 8L * 1024L * 1024L)) {
                error("Not enough free storage space (ENOSPC).")
            }

            val subFolder = when (mediaType) {
                "AUDIO" -> "Download/A2Z-DroidHub/Audio"
                "PHOTOS" -> "Download/A2Z-DroidHub/Photos"
                else -> "Download/A2Z-DroidHub/Video"
            }
            val finalPair = persistToDownloadsMediaStore(outputFile, subFolder, mediaType)
            runCatching { tmpDir.deleteRecursively() }
            appendLog("Download saved: ${finalPair.first.name}")
            Result.success(finalPair)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val errText = formatError(t)
            appendLog("Download FAILED: $errText")
            _diagnostics.value = _diagnostics.value.copy(lastError = errText)
            // Keep partial files in tmpDir so Start / Retry resumes from the saved point!
            Result.failure(t)
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    private suspend fun downloadPhotoToMediaStore(
        processId: String,
        sourceUrl: String,
        imageUrl: String,
        preferredTitle: String,
        cookieFile: File?,
        onBytesProgress: (Long, Long, Long) -> Unit,
        onProgress: (Float, String) -> Unit
    ): Result<Pair<File, String>> {
        val tmpDir = workDirFor(processId)
        return try {
            val safeTitle = preferredTitle.ifBlank { "photo_${processId.take(6)}" }
                .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                .trim('_')
                .take(56)
                .ifBlank { "photo_${processId.take(6)}" }

            val ytVid = PlaylistUrlNormalizer.extractYouTubeVideoId(sourceUrl)
            val candidates = buildList {
                if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) add(imageUrl)
                if (!ytVid.isNullOrBlank()) addAll(PlaylistUrlNormalizer.youtubeThumbnailCandidates(ytVid))
            }.distinct()

            var downloadedFile: File? = null
            for (candidateUrl in candidates) {
                val res = streamUrlWithResume(
                    processId = processId,
                    url = candidateUrl,
                    targetDir = tmpDir,
                    baseFileName = safeTitle,
                    fallbackExt = "jpg",
                    onBytesProgress = onBytesProgress,
                    onProgress = { pct, line -> onProgress(pct, "[photo] $line") }
                )
                if (res.isSuccess) {
                    downloadedFile = res.getOrNull()
                    break
                }
            }

            if (downloadedFile == null) {
                ensureInitialized().getOrElse { return Result.failure(it) }
                onProgress(15f, "[photo] Fetching cover art...")
                val req = YoutubeDLRequest(sourceUrl).apply {
                    addOption("-o", "${tmpDir.absolutePath}/%(title).60B.%(ext)s")
                    addOption("--continue")
                    addOption("--skip-download")
                    addOption("--write-thumbnail")
                    addOption("--convert-thumbnails", "jpg")
                    addOption("--no-playlist")
                    if (cookieFile != null && cookieFile.exists()) {
                        addOption("--cookies", cookieFile.absolutePath)
                    }
                }
                YoutubeDL.getInstance().execute(req, processId) { pct, _, line ->
                    onProgress(pct.coerceIn(0f, 100f), line.orEmpty())
                }
                downloadedFile = tmpDir.listFiles()
                    ?.filter { it.isFile && (it.extension.equals("jpg", true) || it.extension.equals("jpeg", true) || it.extension.equals("png", true) || it.extension.equals("webp", true)) }
                    ?.maxByOrNull { it.length() }
            }

            val finalImage = downloadedFile ?: error("Could not download photo or thumbnail for this item.")
            onProgress(100f, "[photo] Saving...")
            val saved = persistToDownloadsMediaStore(finalImage, "Download/A2Z-DroidHub/Photos", "PHOTOS")
            runCatching { tmpDir.deleteRecursively() }
            appendLog("Photo saved: ${saved.first.name}")
            Result.success(saved)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val errText = formatError(t)
            appendLog("Photo download FAILED: $errText")
            _diagnostics.value = _diagnostics.value.copy(lastError = errText)
            Result.failure(t)
        }
    }

    private fun downloadDirectHttpToMediaStore(
        processId: String,
        url: String,
        extension: String,
        relativeFolder: String = "Download/A2Z-DroidHub/Files",
        mediaType: String = "FILE",
        preferredTitle: String = "",
        onBytesProgress: (Long, Long, Long) -> Unit = { _, _, _ -> },
        onProgress: (Float, String) -> Unit
    ): Result<Pair<File, String>> {
        val tmpDir = workDirFor(processId)
        return try {
            val baseName = preferredTitle
                .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                .trim('_')
                .take(56)
            val urlName = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
            val safeExt = extension.ifBlank { "bin" }
            val rawName = when {
                baseName.isNotBlank() && baseName.endsWith(".$safeExt", ignoreCase = true) -> baseName.removeSuffix(".$safeExt")
                baseName.isNotBlank() -> baseName
                urlName.contains('.') -> urlName.substringBeforeLast('.')
                urlName.isNotBlank() -> urlName
                else -> "file"
            }
            val downloaded = streamUrlWithResume(
                processId = processId,
                url = url,
                targetDir = tmpDir,
                baseFileName = rawName,
                fallbackExt = safeExt,
                onBytesProgress = onBytesProgress,
                onProgress = onProgress
            ).getOrThrow()

            val saved = persistToDownloadsMediaStore(downloaded, relativeFolder, mediaType)
            runCatching { tmpDir.deleteRecursively() }
            Result.success(saved)
        } catch (t: Throwable) {
            // Preserve partial file for HTTP Range resume
            Result.failure(t)
        }
    }

    private fun streamUrlWithResume(
        processId: String,
        url: String,
        targetDir: File,
        baseFileName: String,
        fallbackExt: String,
        onBytesProgress: (Long, Long, Long) -> Unit,
        onProgress: (Float, String) -> Unit
    ): Result<File> = runCatching {
        val existingPart = targetDir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".part") && it.length() > 0L }
        val existingBytes = existingPart?.length() ?: 0L

        val reqBuilder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .get()
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }
        val call = mediaStreamHttpClient.newCall(reqBuilder.build())
        activeHttpCalls[processId] = call
        try {
            call.execute().use { resp ->
                if (resp.code == 416 && existingPart != null && existingPart.length() > 0L) {
                    val ready = File(targetDir, existingPart.name.removeSuffix(".part"))
                    if (existingPart.renameTo(ready)) return@use ready
                    return@use existingPart
                }
                if (!resp.isSuccessful && resp.code != 206) {
                    error("HTTP ${resp.code}: ${resp.message}")
                }
                val body = resp.body ?: error("Empty response body")
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                val resolvedExt = when {
                    fallbackExt.isNotBlank() && fallbackExt != "bin" -> fallbackExt
                    contentType.contains("png") -> "png"
                    contentType.contains("webp") -> "webp"
                    contentType.contains("jpeg") || contentType.contains("jpg") -> "jpg"
                    contentType.contains("mp3") || contentType.contains("mpeg") -> "mp3"
                    contentType.contains("mp4") -> "mp4"
                    else -> "bin"
                }

                val isAppend = (resp.code == 206 && existingPart != null && existingBytes > 0L)
                val partFile = if (isAppend) existingPart!! else File(targetDir, "${baseFileName}.$resolvedExt.part")
                val finalFile = File(targetDir, "${baseFileName}.$resolvedExt")

                val contentLen = body.contentLength().coerceAtLeast(0L)
                val contentRangeTotal = resp.header("Content-Range")
                    ?.substringAfter('/', "")
                    ?.trim()
                    ?.toLongOrNull()
                val totalBytes = when {
                    contentRangeTotal != null && contentRangeTotal > 0L -> contentRangeTotal
                    isAppend && contentLen > 0L -> existingBytes + contentLen
                    contentLen > 0L -> contentLen
                    else -> 0L
                }
                val remainingNeeded = if (totalBytes > 0L) (totalBytes - if (isAppend) existingBytes else 0L).coerceAtLeast(0L) else 0L
                if (!hasEnoughFreeSpace(remainingNeeded)) {
                    error("Not enough free storage space (ENOSPC).")
                }

                var copiedTotal = if (isAppend) existingBytes else 0L
                var windowBytes = 0L
                var windowStartMs = System.currentTimeMillis()
                var lastSpeedBps = 0L
                val buf = ByteArray(32 * 1024)

                body.byteStream().use { ins ->
                    java.io.FileOutputStream(partFile, isAppend).use { out ->
                        while (true) {
                            if (Thread.currentThread().isInterrupted || call.isCanceled()) {
                                error("Paused by user")
                            }
                            val n = ins.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            copiedTotal += n
                            windowBytes += n

                            val now = System.currentTimeMillis()
                            val elapsed = (now - windowStartMs).coerceAtLeast(1L)
                            if (elapsed >= 400L) {
                                lastSpeedBps = (windowBytes * 1000L) / elapsed
                                windowBytes = 0L
                                windowStartMs = now
                            }
                            val pct = if (totalBytes > 0L) {
                                ((copiedTotal.toFloat() / totalBytes.toFloat()) * 100f).coerceIn(0f, 100f)
                            } else 0f
                            onBytesProgress(copiedTotal, totalBytes, lastSpeedBps)
                            onProgress(pct, "${pct.toInt()}%")
                        }
                        out.flush()
                    }
                }
                if (partFile.length() <= 0L) error("Zero-byte download")
                if (finalFile.exists()) finalFile.delete()
                if (partFile.renameTo(finalFile)) finalFile else partFile
            }
        } finally {
            activeHttpCalls.remove(processId, call)
        }
    }

    fun cancelProcess(processId: String) {
        activeHttpCalls.remove(processId)?.let { runCatching { it.cancel() } }
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    fun cancelAndDeleteWorkFiles(processId: String) {
        cancelProcess(processId)
        val targets = listOf(
            File(partialRootDir, processId),
            File(context.cacheDir, "dl_work_$processId"),
            File(context.cacheDir, "dl_direct_$processId")
        )
        targets.forEach { dir ->
            runCatching {
                if (dir.exists()) dir.deleteRecursively()
            }
        }
    }

    private fun persistToDownloadsMediaStore(src: File, relativeFolder: String, mediaType: String): Pair<File, String> {
        val mime = when (mediaType) {
            "AUDIO" -> "audio/*"
            "PHOTOS" -> "image/*"
            "FILE" -> "application/octet-stream"
            else -> "video/mp4"
        }
        val publicDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            relativeFolder.removePrefix("Download/")
        ).apply { mkdirs() }
        val fallbackFile = com.example.feature.transfer.TransferNetworkUtils.makeUniqueFile(publicDir, src.name)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fallbackFile.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, relativeFolder)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri: Uri? = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { input -> input.copyTo(out, 65536) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                return fallbackFile to uri.toString()
            }
        }
        src.copyTo(fallbackFile, overwrite = true)
        return fallbackFile to Uri.fromFile(fallbackFile).toString()
    }

    companion object {
        private const val KEY_LAST_UPDATED_MS = "last_ytdlp_updated_ms"
        private const val FAST_YT_EXTRACTOR_ARGS = "youtube:player_client=android_vr"
        private const val ALT_YT_EXTRACTOR_ARGS = "youtube:player_client=tv_simply,web_safari"
        private const val ALT_YT_EXTRACTOR_ARGS_SECONDARY = "youtube:player_client=ios,mweb,default"
    }
}
