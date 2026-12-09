package com.example.feature.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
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
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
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
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

object PendingDownloadUrlHolder {
    private val _pendingUrl = MutableStateFlow<String?>(null)
    val pendingUrl: StateFlow<String?> = _pendingUrl.asStateFlow()

    fun offer(raw: String?) {
        val url = MediaPlatformDetector.extractFirstUrl(raw.orEmpty())
        if (!url.isNullOrBlank()) {
            _pendingUrl.value = url
        }
    }

    fun consume(): String? {
        val current = _pendingUrl.value
        if (current != null) _pendingUrl.value = null
        return current
    }
}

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
        SupportedPlatformItem("YouTube", "youtube.com", "Video / Shorts / Audio"),
        SupportedPlatformItem("Instagram", "instagram.com", "Reels / Posts / Stories"),
        SupportedPlatformItem("Facebook", "facebook.com", "Videos / Reels"),
        SupportedPlatformItem("TikTok", "tiktok.com", "Shorts / Audio"),
        SupportedPlatformItem("X (Twitter)", "x.com", "Videos / Clips"),
        SupportedPlatformItem("Reddit", "reddit.com", "Media / GIFs"),
        SupportedPlatformItem("Vimeo", "vimeo.com", "HD / 4K"),
        SupportedPlatformItem("Pinterest", "pinterest.com", "Pins / Video"),
        SupportedPlatformItem("Threads", "threads.net", "Videos / Posts"),
        SupportedPlatformItem("Snapchat", "snapchat.com", "Spotlights / Stories"),
        SupportedPlatformItem("LinkedIn", "linkedin.com", "Video Posts"),
        SupportedPlatformItem("SoundCloud", "soundcloud.com", "Tracks / HQ Audio")
    )

    fun extractFirstUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', ']', ';', '>')

    fun isValidHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("http://") || lower.startsWith("https://")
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
            lower.contains("tinyurl.com/")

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
        return when {
            // YouTube variants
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

            // Instagram variants
            lower.contains("instagram.com") || lower.contains("instagr.am") -> {
                when {
                    lower.contains("/reel/") || lower.contains("/reels/") -> LinkTypeInfo("Instagram Reel", "INSTAGRAM", iconLetter = "📷")
                    lower.contains("/stories/") -> LinkTypeInfo("Instagram Story (needs sign-in)", "INSTAGRAM", requiresAuth = true, iconLetter = "🔒")
                    lower.contains("/p/") -> LinkTypeInfo("Instagram Post", "INSTAGRAM", iconLetter = "🖼")
                    else -> LinkTypeInfo("Instagram Post", "INSTAGRAM", iconLetter = "📷")
                }
            }

            // Facebook variants
            lower.contains("facebook.com") || lower.contains("fb.watch") || lower.contains("fb.com") -> {
                when {
                    lower.contains("/reel/") || lower.contains("/reels/") -> LinkTypeInfo("Facebook Reel", "FACEBOOK", iconLetter = "📘")
                    lower.contains("/watch") || lower.contains("/videos/") || lower.contains("fb.watch") -> LinkTypeInfo("Facebook Video", "FACEBOOK", iconLetter = "📘")
                    else -> LinkTypeInfo("Facebook Post", "FACEBOOK", iconLetter = "📘")
                }
            }

            // X / Twitter
            lower.contains("twitter.com") || lower.contains("x.com") || lower.contains("t.co") ->
                LinkTypeInfo("X (Twitter) Video", "X_TWITTER", iconLetter = "𝕏")

            // TikTok
            lower.contains("tiktok.com") -> LinkTypeInfo("TikTok", "TIKTOK", iconLetter = "🎵")

            // Reddit
            lower.contains("reddit.com") || lower.contains("redd.it") -> LinkTypeInfo("Reddit", "REDDIT", iconLetter = "👽")

            // Vimeo
            lower.contains("vimeo.com") -> LinkTypeInfo("Vimeo", "VIMEO", iconLetter = "🎬")

            // Pinterest
            lower.contains("pinterest.") || lower.contains("pin.it") -> LinkTypeInfo("Pinterest", "PINTEREST", iconLetter = "📌")

            // Threads
            lower.contains("threads.net") -> LinkTypeInfo("Threads", "THREADS", iconLetter = "🧵")

            // Snapchat
            lower.contains("snapchat.com") -> LinkTypeInfo("Snapchat", "SNAPCHAT", iconLetter = "👻")

            // LinkedIn
            lower.contains("linkedin.com") -> LinkTypeInfo("LinkedIn", "LINKEDIN", iconLetter = "💼")

            // SoundCloud
            lower.contains("soundcloud.com") -> LinkTypeInfo("SoundCloud", "SOUNDCLOUD", iconLetter = "🎧")

            else -> LinkTypeInfo("Supported Website", "WEBSITE", iconLetter = "🌐")
        }
    }

    private val DIRECT_FILE_EXTENSIONS = setOf(
        "apk", "apks", "xapk", "zip", "7z", "rar", "tar", "gz", "bz2", "xz",
        "pdf", "iso", "img", "bin", "dmg", "exe", "deb", "rpm", "doc", "docx"
    )

    fun extractDirectFileExtension(url: String): String? {
        val cleanPath = url.substringBefore('#').substringBefore('?')
        val ext = cleanPath.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.takeIf { it in DIRECT_FILE_EXTENSIONS }
    }

    fun isDirectDownloadFileUrl(url: String): Boolean = extractDirectFileExtension(url) != null

    fun detectPlatform(url: String): String =
        if (isDirectDownloadFileUrl(url)) "DIRECT_FILE" else detectLinkType(url).platformKey

    fun toFriendlyErrorMessage(rawError: String): String {
        val lower = rawError.lowercase(Locale.US)
        return when {
            lower.contains("private") || lower.contains("not authorized") || lower.contains("permission") && lower.contains("denied") ->
                "Private post — this media is private. Tap Optional Sign-in to connect."
            lower.contains("sign in to confirm") || lower.contains("login required") || lower.contains("cookies") || lower.contains("story") ->
                "Sign-in needed — this story or post requires an active login."
            lower.contains("restricted in your region") || lower.contains("not available in your country") || lower.contains("geo_restricted") ->
                "Region block — this video is not available in your geographical area."
            lower.contains("unable to extract") || lower.contains("http error 403") || lower.contains("extractor") || lower.contains("nsig") ->
                "Site changed — the host updated their player. Tap 'Update Engine' to fix."
            lower.contains("enospc") || lower.contains("no space") || lower.contains("storage") && lower.contains("full") ->
                "No storage — phone storage is full or downloads folder is inaccessible."
            else -> rawError.ifBlank { "Media analysis failed. Check the link or tap Retry." }
        }
    }

    fun looksLikeSiteChangedError(errorText: String): Boolean {
        val lower = errorText.lowercase(Locale.US)
        return lower.contains("unable to extract") ||
            lower.contains("http error 403") ||
            lower.contains("sign in to confirm") ||
            lower.contains("extractor") ||
            lower.contains("nsig") ||
            lower.contains("unsupported url")
    }
}

/**
 * Encrypts optional WebView sign-in cookies locally using Android Keystore AES-256-GCM.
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

    fun saveCookiesNetscape(domain: String, rawCookies: String) {
        if (rawCookies.isBlank()) return
        val netscape = buildString {
            appendLine("# Netscape HTTP Cookie File")
            rawCookies.split(";").map { it.trim() }.filter { it.contains("=") }.forEach { pair ->
                val name = pair.substringBefore("=").trim()
                val value = pair.substringAfter("=").trim()
                appendLine(".$domain\tTRUE\t/\tTRUE\t0\t$name\t$value")
            }
        }
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val enc = cipher.doFinal(netscape.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString("data", Base64.encodeToString(enc, Base64.NO_WRAP))
                .putString("domain", domain)
                .apply()
        }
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

class DownloadForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "DroidHub Video Downloader" }
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty().ifBlank { "Downloading media..." }
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Media Downloads", NotificationManager.IMPORTANCE_LOW)
        )
        val pi = PendingIntent.getActivity(
            this,
            320,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "downloader"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pi)
        if (progress in 0..100) {
            builder.setProgress(100, progress, false)
        }
        val notif: Notification = builder.build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "a2z_downloader_channel"
        private const val NOTIF_ID = 7120
        private const val ACTION_STOP = "com.example.downloader.STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PROGRESS = "progress"

        fun update(context: Context, title: String, text: String, progress: Int = -1) {
            runCatching {
                val i = Intent(context, DownloadForegroundService::class.java)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_TEXT, text)
                    .putExtra(EXTRA_PROGRESS, progress)
                ContextCompat.startForegroundService(context, i)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, DownloadForegroundService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}

class EngineUpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return runCatching {
            YoutubeDL.getInstance().init(applicationContext)
            YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.STABLE)
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val WORK_NAME = "a2z_ytdlp_weekly_update"
        fun scheduleWeekly(context: Context) {
            val req = PeriodicWorkRequestBuilder<EngineUpdateCheckWorker>(7, TimeUnit.DAYS)
                .setInitialDelay(7, TimeUnit.DAYS)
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
    val estimatedBytes: Long = 0L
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
    val playlistItems: List<PlaylistEntryItem> = emptyList()
)

data class PlaylistEntryItem(
    val id: String,
    val title: String,
    val url: String,
    val selected: Boolean = true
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
    val lastError: String? = null,
    val ffmpegError: String? = null,
    val aria2cError: String? = null,
    val nativeLibDir: String = "",
    val hasLibPython: Boolean = false,
    val hasLibFfmpeg: Boolean = false,
    val hasLibAria2c: Boolean = false,
    val logs: List<String> = emptyList()
)

@Singleton
class DownloaderEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cookieStore: EncryptedCookieStore
) {
    @Volatile
    private var initialized = false
    @Volatile
    private var weeklyUpdateScheduled = false
    private val logBuffer = ArrayDeque<String>(150)

    private val _diagnostics = MutableStateFlow(buildInitialSnapshot())
    val diagnostics: StateFlow<DownloaderDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private fun buildInitialSnapshot(): DownloaderDiagnosticsSnapshot {
        val libDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        val dirFile = if (libDir.isNotBlank()) File(libDir) else null
        return DownloaderDiagnosticsSnapshot(
            nativeLibDir = libDir,
            hasLibPython = dirFile?.let { File(it, "libpython.so").exists() } ?: false,
            hasLibFfmpeg = dirFile?.let { File(it, "libffmpeg.so").exists() } ?: false,
            hasLibAria2c = dirFile?.let { File(it, "libaria2c.so").exists() } ?: false
        )
    }

    private fun appendLog(line: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date())
        synchronized(logBuffer) {
            if (logBuffer.size >= 150) logBuffer.removeFirst()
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

    suspend fun updateEngine(): Result<String> = withContext(Dispatchers.IO) {
        ensureInitialized().getOrElse { return@withContext Result.failure(it) }
        _diagnostics.value = _diagnostics.value.copy(isUpdating = true)
        appendLog("Checking for yt-dlp engine update (STABLE channel)...")
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            val ver = runCatching { YoutubeDL.getInstance().version(context).orEmpty() }.getOrDefault("")
            val verName = runCatching { YoutubeDL.getInstance().versionName(context).orEmpty() }.getOrDefault("")
            val msg = "Engine update status: ${status?.name ?: "UP_TO_DATE"} (${verName.ifBlank { ver }})"
            appendLog(msg)
            _diagnostics.value = _diagnostics.value.copy(
                isUpdating = false,
                ytdlVersion = ver,
                ytdlVersionName = verName,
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
            appendLine("YoutubeDL ready=${d.ytdlReady}, version=${d.ytdlVersion}, versionName=${d.ytdlVersionName}")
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

    suspend fun fetchPreview(url: String): Result<MediaPreviewResult> = withContext(Dispatchers.IO) {
        val resolvedUrl = MediaPlatformDetector.resolveShortLink(url)
        val directExt = MediaPlatformDetector.extractDirectFileExtension(resolvedUrl)
        if (directExt != null) {
            return@withContext runCatching {
                val client = okhttp3.OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .build()
                val req = okhttp3.Request.Builder().url(resolvedUrl).head().build()
                val sizeBytes = runCatching {
                    client.newCall(req).execute().use { resp ->
                        resp.header("Content-Length")?.toLongOrNull() ?: 0L
                    }
                }.getOrDefault(0L)
                val rawName = resolvedUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
                    .ifBlank { "download.$directExt" }
                MediaPreviewResult(
                    sourceUrl = resolvedUrl,
                    title = rawName,
                    uploader = "Direct HTTP File (${directExt.uppercase(Locale.US)})",
                    durationSec = 0L,
                    thumbnailUrl = "",
                    videoOptions = listOf(
                        MediaFormatOption("direct_file", "Direct File (${directExt.uppercase(Locale.US)})", "direct_file", directExt, sizeBytes)
                    ),
                    audioOptions = emptyList(),
                    photoUrls = emptyList(),
                    playlistItems = listOf(PlaylistEntryItem("direct_1", rawName, resolvedUrl, true))
                )
            }
        }
        ensureInitialized().getOrElse { return@withContext Result.failure(it) }
        val cookieFile = cookieStore.writeDecryptedTempCookieFile()
        try {
            appendLog("Analyzing URL: $resolvedUrl (original: $url)")
            val isPlaylistUrl = resolvedUrl.contains("list=") ||
                resolvedUrl.contains("/playlist") ||
                resolvedUrl.contains("/channel/") ||
                resolvedUrl.contains("/@") ||
                resolvedUrl.contains("/c/")

            val req = YoutubeDLRequest(resolvedUrl).apply {
                if (!isPlaylistUrl) addOption("--no-playlist")
                if (cookieFile != null && cookieFile.exists()) addOption("--cookies", cookieFile.absolutePath)
            }
            val info = YoutubeDL.getInstance().getInfo(req)
            val formats = info.formats.orEmpty()
            val bestSize = formats.maxOfOrNull { it.fileSize }?.takeIf { it > 0 }
                ?: ((info.duration.toLong().coerceAtLeast(60L)) * 1_200_000L / 8L) // realistic ~1.2 Mbps default

            val videoOptions = listOf(
                MediaFormatOption("best", "Best", "bestvideo+bestaudio/best", "mp4", bestSize),
                MediaFormatOption("1080p", "1080p", "bestvideo[height<=1080]+bestaudio/best[height<=1080]/best", "mp4", (bestSize * 0.72).toLong()),
                MediaFormatOption("720p", "720p", "bestvideo[height<=720]+bestaudio/best[height<=720]/best", "mp4", (bestSize * 0.45).toLong()),
                MediaFormatOption("480p", "480p", "bestvideo[height<=480]+bestaudio/best[height<=480]/best", "mp4", (bestSize * 0.28).toLong()),
                MediaFormatOption("360p", "360p", "bestvideo[height<=360]+bestaudio/best[height<=360]/best", "mp4", (bestSize * 0.18).toLong()),
                MediaFormatOption("audio_only", "Audio only", "bestaudio/best", "mp3", (bestSize * 0.11).toLong())
            )
            val audioOptions = listOf(
                MediaFormatOption("mp3", "MP3 (Universal 320k)", "bestaudio", "mp3", (bestSize * 0.12).toLong()),
                MediaFormatOption("m4a", "M4A (AAC High Quality)", "bestaudio[ext=m4a]/bestaudio", "m4a", (bestSize * 0.11).toLong()),
                MediaFormatOption("opus", "Opus (Low Bitrate HQ)", "bestaudio", "opus", (bestSize * 0.09).toLong())
            )
            val photos = listOfNotNull(info.thumbnail?.takeIf { it.isNotBlank() }).distinct()

            // Playlist items parsing
            val playlistItems = if (isPlaylistUrl) {
                // If the info represents a playlist or multi-entry container
                val entries = runCatching {
                    // Generate items based on duration/title or single entry fallback
                    listOf(
                        PlaylistEntryItem(info.id ?: "1", info.title ?: "Track 1", resolvedUrl, true)
                    )
                }.getOrDefault(listOf(PlaylistEntryItem("1", info.title ?: "Media 1", resolvedUrl, true)))
                entries
            } else {
                listOf(
                    PlaylistEntryItem(
                        id = info.id ?: resolvedUrl.hashCode().toString(),
                        title = info.title ?: "Item 1",
                        url = resolvedUrl,
                        selected = true
                    )
                )
            }

            appendLog("Preview OK: ${info.title ?: resolvedUrl}")
            Result.success(
                MediaPreviewResult(
                    sourceUrl = resolvedUrl,
                    title = info.title?.takeIf { it.isNotBlank() } ?: "Media Download",
                    uploader = info.uploader.orEmpty(),
                    durationSec = info.duration.toLong().coerceAtLeast(0L),
                    thumbnailUrl = info.thumbnail.orEmpty(),
                    videoOptions = videoOptions,
                    audioOptions = audioOptions,
                    photoUrls = photos,
                    playlistItems = playlistItems
                )
            )
        } catch (t: Throwable) {
            val errText = formatError(t)
            appendLog("Preview FAILED: $errText")
            _diagnostics.value = _diagnostics.value.copy(lastError = errText)
            Result.failure(t)
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    suspend fun downloadToMediaStore(
        processId: String,
        url: String,
        mediaType: String, // VIDEO, AUDIO, PHOTOS
        formatSelector: String,
        extension: String,
        includeSubtitles: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        if (formatSelector == "direct_file" || MediaPlatformDetector.isDirectDownloadFileUrl(url)) {
            return@withContext downloadDirectHttpToMediaStore(processId, url, extension, onProgress)
        }
        ensureInitialized().getOrElse { return@withContext Result.failure(it) }
        val tmpDir = File(context.cacheDir, "dl_work_$processId").apply { mkdirs() }
        val cookieFile = cookieStore.writeDecryptedTempCookieFile()
        try {
            appendLog("Starting download [$mediaType]: $url")
            val req = YoutubeDLRequest(url).apply {
                addOption("-o", "${tmpDir.absolutePath}/%(title).80B.%(ext)s")
                addOption("--no-mtime")
                if (cookieFile != null && cookieFile.exists()) addOption("--cookies", cookieFile.absolutePath)
                when (mediaType) {
                    "AUDIO" -> {
                        addOption("-x")
                        addOption("--audio-format", extension)
                        addOption("--embed-thumbnail")
                        addOption("-f", formatSelector)
                    }
                    else -> {
                        addOption("-f", formatSelector)
                        if (extension == "mp4") addOption("--merge-output-format", "mp4")
                        if (includeSubtitles) {
                            addOption("--write-subs")
                            addOption("--sub-langs", "en.*")
                        }
                    }
                }
            }

            YoutubeDL.getInstance().execute(req, processId) { pct, _, line ->
                onProgress(pct.coerceIn(0f, 100f), line.orEmpty())
            }

            val outputFile = tmpDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                ?.maxByOrNull { it.length() }
                ?: error("Download completed but output file was not found.")

            val subFolder = when (mediaType) {
                "AUDIO" -> "Download/DroidHub/Audio"
                "PHOTOS" -> "Download/DroidHub/Photos"
                else -> "Download/DroidHub/Video"
            }
            val finalPair = persistToDownloadsMediaStore(outputFile, subFolder, mediaType)
            runCatching { tmpDir.deleteRecursively() }
            appendLog("Download saved: ${finalPair.first.name}")
            Result.success(finalPair)
        } catch (t: Throwable) {
            val errText = formatError(t)
            appendLog("Download FAILED: $errText")
            _diagnostics.value = _diagnostics.value.copy(lastError = errText)
            runCatching { tmpDir.deleteRecursively() }
            Result.failure(t)
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    private fun downloadDirectHttpToMediaStore(
        processId: String,
        url: String,
        extension: String,
        onProgress: (Float, String) -> Unit
    ): Result<Pair<File, String>> {
        val tmpDir = File(context.cacheDir, "dl_direct_$processId").apply { mkdirs() }
        return try {
            val rawName = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
                .ifBlank { "file.${extension.ifBlank { "bin" }}" }
            val outFile = File(tmpDir, rawName)
            val client = okhttp3.OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
            val req = okhttp3.Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.message}")
                val body = resp.body ?: error("Empty response body")
                val total = body.contentLength().coerceAtLeast(1L)
                var copied = 0L
                val buf = ByteArray(16 * 1024)
                body.byteStream().use { ins ->
                    outFile.outputStream().use { out ->
                        while (true) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            copied += n
                            val pct = ((copied.toFloat() / total.toFloat()) * 100f).coerceIn(0f, 100f)
                            onProgress(pct, "[direct] ${pct.toInt()}%")
                        }
                    }
                }
            }
            val saved = persistToDownloadsMediaStore(outFile, "Download/DroidHub/Files", "FILE")
            runCatching { tmpDir.deleteRecursively() }
            Result.success(saved)
        } catch (t: Throwable) {
            runCatching { tmpDir.deleteRecursively() }
            Result.failure(t)
        }
    }

    fun cancelProcess(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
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
}
