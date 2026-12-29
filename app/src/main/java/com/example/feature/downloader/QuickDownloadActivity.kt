package com.example.feature.downloader

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.MainActivity
import com.example.ui.theme.DroidHubTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/**
 * Translucent floating Quick Download window triggered directly from Android's Share sheet
 * ("Quick Download (Floating)"). Lets the user pick Video / Audio / Image quality and tap
 * Download WITHOUT leaving YouTube, Instagram, Chrome, X, TikTok, etc.
 *
 * The actual download runs in the application-scoped [QuickDownloadRunner] singleton so
 * calling [finish] immediately hands control back to the source app while progress stays
 * live in the notification shade and A2Z DroidHub's shared Room queue.
 */
@AndroidEntryPoint
class QuickDownloadActivity : ComponentActivity() {

    @Inject lateinit var engine: DownloaderEngine
    @Inject lateinit var quickDownloadRunner: QuickDownloadRunner

    private var activeUrlState = mutableStateOf("")
    private var reloadSeqState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialUrl = extractUrlFromIntent(intent)
        if (initialUrl.isNullOrBlank()) {
            Toast.makeText(this, "No valid link found to download", Toast.LENGTH_SHORT).show()
            finishQuietly()
            return
        }
        activeUrlState.value = initialUrl

        val prefs = getSharedPreferences("a2z_downloader_prefs", Context.MODE_PRIVATE)
        val defaultQuality = prefs.getString("default_quality", "best") ?: "best"
        val audioFormat = prefs.getString("audio_format", "mp3") ?: "mp3"
        val includeSubs = prefs.getBoolean("include_subtitles", false)
        val saveFolder = prefs.getString("save_folder", "Downloads/A2Z-DroidHub") ?: "Downloads/A2Z-DroidHub"

        setContent {
            DroidHubTheme {
                val targetUrl by activeUrlState
                val reloadSeq by reloadSeqState

                var isLoading by remember { mutableStateOf(true) }
                var loadingMessage by remember { mutableStateOf("Analyzing link & qualities...") }
                var preview by remember { mutableStateOf<MediaPreviewResult?>(null) }
                var classifiedError by remember { mutableStateOf<ClassifiedDownloadError?>(null) }

                LaunchedEffect(targetUrl, reloadSeq) {
                    if (targetUrl.isBlank()) return@LaunchedEffect
                    isLoading = true
                    preview = null
                    classifiedError = null
                    loadingMessage = if (PlaylistUrlNormalizer.isPlaylistOrChannelUrl(targetUrl)) {
                        "Reading playlist items..."
                    } else {
                        "Analyzing link & qualities..."
                    }

                    if (!MediaPlatformDetector.isValidHttpUrl(targetUrl)) {
                        isLoading = false
                        classifiedError = ClassifiedDownloadError(
                            kind = DownloaderErrorKind.PRIVATE_OR_INVALID,
                            headline = "Invalid link",
                            explanation = "Share a valid http:// or https:// video, audio, or image link.",
                            rawLog = "Invalid URL: $targetUrl"
                        )
                        return@LaunchedEffect
                    }

                    if (MediaPlatformDetector.isDrmUrl(targetUrl)) {
                        isLoading = false
                        classifiedError = ClassifiedDownloadError(
                            kind = DownloaderErrorKind.DRM_PROTECTED,
                            headline = "DRM protected",
                            explanation = "This link uses copyright protection and cannot be downloaded.",
                            rawLog = "DRM link: $targetUrl"
                        )
                        return@LaunchedEffect
                    }

                    if (!isNetworkOnline()) {
                        isLoading = false
                        classifiedError = ClassifiedDownloadError(
                            kind = DownloaderErrorKind.NETWORK,
                            headline = "No internet",
                            explanation = "Connect to Wi-Fi or mobile data and tap Retry.",
                            rawLog = "Offline"
                        )
                        return@LaunchedEffect
                    }

                    val result = withContext(Dispatchers.IO) {
                        try {
                            withTimeout(35_000L) {
                                engine.fetchPreview(
                                    url = targetUrl,
                                    forceAlternateClient = false,
                                    singleVideoOnly = false,
                                    onStatusUpdate = { msg ->
                                        loadingMessage = msg
                                    }
                                )
                            }
                        } catch (_: TimeoutCancellationException) {
                            Result.failure(java.net.SocketTimeoutException("Timed out analyzing link"))
                        }
                    }

                    isLoading = false
                    result.onSuccess { fetched ->
                        preview = fetched
                    }.onFailure { err ->
                        val raw = listOfNotNull(err.message, err.cause?.message)
                            .joinToString(" ")
                            .ifBlank { err.javaClass.simpleName }
                        classifiedError = MediaPlatformDetector.classifyError(raw, targetUrl)
                    }
                }

                QuickDownloadFloatingBackdrop(
                    onDismiss = { finishQuietly() }
                ) {
                    QuickDownloadSheetContent(
                        title = "Quick Download",
                        url = targetUrl,
                        isLoading = isLoading,
                        loadingMessage = loadingMessage,
                        preview = preview,
                        error = classifiedError,
                        defaultQuality = defaultQuality,
                        audioFormat = audioFormat,
                        showOpenAppAction = true,
                        onRetry = { reloadSeqState.intValue += 1 },
                        onOpenInFullApp = {
                            SharedLinkBus.emit(targetUrl)
                            val launch = Intent(this@QuickDownloadActivity, MainActivity::class.java).apply {
                                putExtra(MainActivity.EXTRA_START_ROUTE, "downloader")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                            runCatching { startActivity(launch) }
                            finishQuietly()
                        },
                        onDismiss = { finishQuietly() },
                        onDownload = { chosenPreview, tab, option, singleVideoOnly ->
                            lifecycleScope.launch {
                                val hasSpace = withContext(Dispatchers.IO) {
                                    engine.hasEnoughFreeSpace(option.estimatedBytes)
                                }
                                if (!hasSpace) {
                                    classifiedError = ClassifiedDownloadError(
                                        kind = DownloaderErrorKind.NO_STORAGE,
                                        headline = "Not enough space",
                                        explanation = "Free up device storage and try again.",
                                        rawLog = "ENOSPC for ${option.estimatedBytes}"
                                    )
                                    return@launch
                                }

                                val entities = buildDownloadEntities(
                                    preview = chosenPreview,
                                    tab = tab,
                                    option = option,
                                    baseFolder = saveFolder,
                                    singleVideoOnly = singleVideoOnly
                                )
                                val safeExt = if (tab == DownloaderMediaTab.PHOTOS) "jpg" else option.extension
                                quickDownloadRunner.enqueueAndStart(
                                    items = entities,
                                    extension = safeExt,
                                    includeSubtitles = includeSubs,
                                    useAlternateClient = chosenPreview.usedAlternateClient
                                )

                                val label = if (entities.size > 1) {
                                    "Queued ${entities.size} items (${option.label}) in background"
                                } else {
                                    "Downloading ${option.label} in background"
                                }
                                Toast.makeText(this@QuickDownloadActivity, label, Toast.LENGTH_SHORT).show()
                                finishQuietly()
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newUrl = extractUrlFromIntent(intent)
        if (!newUrl.isNullOrBlank()) {
            activeUrlState.value = newUrl
            reloadSeqState.intValue += 1
        }
    }

    private fun extractUrlFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        val explicit = intent.getStringExtra(EXTRA_URL)
        if (!explicit.isNullOrBlank()) {
            return SharedLinkBus.extractUrl(explicit) ?: explicit.takeIf { MediaPlatformDetector.isValidHttpUrl(it) }
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        return SharedLinkBus.extractUrl(text)
            ?: SharedLinkBus.extractUrl(subject)
            ?: intent.dataString?.let { SharedLinkBus.extractUrl(it) }
    }

    private fun isNetworkOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnectedOrConnecting == true
        }
    }

    private fun finishQuietly() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, android.R.anim.fade_out)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, android.R.anim.fade_out)
        }
    }

    companion object {
        const val EXTRA_URL = "extra_quick_download_url"
    }
}
