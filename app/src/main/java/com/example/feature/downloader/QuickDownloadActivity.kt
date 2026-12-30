package com.example.feature.downloader

import android.app.Activity
import android.content.ClipboardManager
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
    private var awaitClipboardOnFocus = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val autoPaste = intent.getBooleanExtra(EXTRA_AUTO_PASTE_CLIPBOARD, false)
        val explicitUrl = intent.getStringExtra(EXTRA_URL)
        val initialUrl = if (!explicitUrl.isNullOrBlank()) {
            SharedLinkBus.extractUrl(explicitUrl) ?: explicitUrl.takeIf { MediaPlatformDetector.isValidHttpUrl(it) }
        } else {
            val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            val classified = com.example.core.share.ShareContentRouter.classifyUris(
                mimeType = intent.type,
                extraText = intent.getStringExtra(Intent.EXTRA_TEXT),
                extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                dataUri = intent.data,
                streamUris = listOfNotNull(streamUri),
                strictVideoOnly = true
            )
            when (classified.target) {
                com.example.core.share.ShareRouteTarget.PRICE_TRACKER -> {
                    val shopUrl = classified.extractedUrl
                    if (!shopUrl.isNullOrBlank()) {
                        SharedLinkBus.consumeLatest()
                        val rawCombined = listOfNotNull(
                            intent.getStringExtra(Intent.EXTRA_SUBJECT),
                            intent.getStringExtra(Intent.EXTRA_TEXT)
                        ).map { it.trim() }.filter { it.isNotBlank() }.joinToString(" ").ifBlank { shopUrl }
                        com.example.feature.tools.pricetracker.SharedPriceLinkBus.emit(shopUrl, rawText = rawCombined)
                        runCatching {
                            startActivity(
                                Intent(this, MainActivity::class.java).apply {
                                    putExtra(MainActivity.EXTRA_START_ROUTE, "tool/price_tracker?url=${android.net.Uri.encode(shopUrl)}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            )
                        }
                        Toast.makeText(this, "Opened in Price Tracker", Toast.LENGTH_SHORT).show()
                        finishQuietly()
                        return
                    }
                    null
                }
                com.example.core.share.ShareRouteTarget.PDF_TOOLKIT -> {
                    val docUris = listOfNotNull(streamUri)
                    com.example.feature.tools.scanner.PendingPdfToolkitHolder.offer(
                        uris = docUris,
                        mimeType = intent.type,
                        suggestedToolId = classified.suggestedPdfToolId,
                        rawText = classified.rawText?.takeIf { docUris.isEmpty() }
                    )
                    val route = classified.suggestedPdfToolId?.let { "tool/document_scanner?pdfTool=$it" } ?: "tool/document_scanner"
                    runCatching {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                putExtra(MainActivity.EXTRA_START_ROUTE, route)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                        )
                    }
                    Toast.makeText(this, "Document opened in PDF Toolkit", Toast.LENGTH_SHORT).show()
                    finishQuietly()
                    return
                }
                com.example.core.share.ShareRouteTarget.VIDEO_DOWNLOADER -> classified.extractedUrl
                com.example.core.share.ShareRouteTarget.TRANSFER,
                com.example.core.share.ShareRouteTarget.IGNORE_NON_MEDIA -> {
                    if (!autoPaste) {
                        Toast.makeText(this, "Share a video link for Quick Download", Toast.LENGTH_SHORT).show()
                        finishQuietly()
                        return
                    }
                    null
                }
            }
        }
        if (initialUrl.isNullOrBlank() && !autoPaste) {
            Toast.makeText(this, "No valid video link found to download", Toast.LENGTH_SHORT).show()
            finishQuietly()
            return
        }
        if (!initialUrl.isNullOrBlank()) {
            activeUrlState.value = initialUrl
        } else {
            awaitClipboardOnFocus = true
        }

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
                                        runOnUiThread { loadingMessage = msg }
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
        val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val classified = com.example.core.share.ShareContentRouter.classifyUris(
            mimeType = intent.type,
            extraText = intent.getStringExtra(Intent.EXTRA_TEXT),
            extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            dataUri = intent.data,
            streamUris = listOfNotNull(streamUri),
            strictVideoOnly = true
        )
        return when (classified.target) {
            com.example.core.share.ShareRouteTarget.VIDEO_DOWNLOADER -> classified.extractedUrl
            else -> null
        }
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && awaitClipboardOnFocus) {
            awaitClipboardOnFocus = false
            val clipText = runCatching {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
            }.getOrNull()
            val url = SharedLinkBus.extractUrl(clipText)
            if (!url.isNullOrBlank()) {
                activeUrlState.value = url
                reloadSeqState.intValue += 1
            } else {
                Toast.makeText(this, "Copy a video link first — opening Downloader", Toast.LENGTH_SHORT).show()
                runCatching {
                    startActivity(
                        Intent(this, MainActivity::class.java).apply {
                            putExtra(MainActivity.EXTRA_START_ROUTE, "downloader")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                    )
                }
                finishQuietly()
            }
        }
    }

    companion object {
        const val EXTRA_URL = "extra_quick_download_url"
        const val EXTRA_AUTO_PASTE_CLIPBOARD = "extra_auto_paste_clipboard"
    }
}
