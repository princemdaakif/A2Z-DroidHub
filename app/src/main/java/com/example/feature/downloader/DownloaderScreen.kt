package com.example.feature.downloader

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.network.ActionIdempotencyGuard
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.DownloadItemDao
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class DownloaderMediaTab(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio"),
    PHOTOS("Image")
}

data class DownloaderUiState(
    val urlInput: String = "",
    val detectedLinkType: LinkTypeInfo? = null,
    val isFetchingPreview: Boolean = false,
    val analysisStep: Int = 0,
    val preview: MediaPreviewResult? = null,
    val selectedQualityId: String = "best",
    val activeTab: DownloaderMediaTab = DownloaderMediaTab.VIDEO,
    val includeSubtitles: Boolean = false,
    val wifiOnly: Boolean = false,
    val isUpdatingEngine: Boolean = false,
    val engineStatus: String = "",
    val engineError: Boolean = false,
    val classifiedError: ClassifiedDownloadError? = null,
    val showSiteChangedPrompt: Boolean = false,
    val showFirstRunNotice: Boolean = false,
    val signedInDomain: String = "",
    val sharedArrivalSeq: Int = 0,
    val defaultQuality: String = "best",
    val audioFormat: String = "mp3",
    val saveFolder: String = "Downloads/A2Z-DroidHub",
    val parallelDownloads: Int = DownloaderRetryPolicy.DEFAULT_CONCURRENT_DOWNLOADS,
    val ultraSpeedMode: Boolean = true,
    val playlistRangeStart: Int = 1,
    val playlistRangeEnd: Int = 1,
    val selectedQuickPreset: DownloadPresetSpec = DownloadPresetSpec.VIDEO_1080P,
    val retryMessages: Map<String, String> = emptyMap(),
    val tempCacheBytes: Long = 0L,
    val lastCacheCleanedLabel: String? = null,
    val askQualityBeforeDownload: Boolean = true,
    val pendingQualityPreview: MediaPreviewResult? = null,
    val pendingQualitySingleOnly: Boolean = false
)

@HiltViewModel
class DownloaderViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: DownloaderEngine,
    private val downloadDao: DownloadItemDao,
    private val cookieStore: EncryptedCookieStore,
    private val quickDownloadRunner: QuickDownloadRunner
) : ViewModel() {

    private val prefs = context.getSharedPreferences("a2z_downloader_prefs", Context.MODE_PRIVATE)
    private val initialUltraSpeed = prefs.getBoolean("ultra_speed_mode", true)
    private val initialParallel: Int = run {
        val migrated = prefs.getBoolean("mediahub_v4_parallel_3", false)
        if (!migrated) {
            prefs.edit()
                .putBoolean("mediahub_v4_parallel_3", true)
                .putInt("parallel_downloads", DownloaderRetryPolicy.DEFAULT_CONCURRENT_DOWNLOADS)
                .apply()
            DownloaderRetryPolicy.DEFAULT_CONCURRENT_DOWNLOADS
        } else {
            prefs.getInt("parallel_downloads", DownloaderRetryPolicy.DEFAULT_CONCURRENT_DOWNLOADS)
                .coerceIn(1, 6)
        }
    }

    @Volatile
    private var parallelLimiter = Semaphore(initialParallel)
    private val deletedIds = ConcurrentHashMap.newKeySet<String>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pendingWorkerIds = ConcurrentHashMap.newKeySet<String>()
    private val retryJobs = ConcurrentHashMap<String, Job>()
    private val retryAttemptMap = ConcurrentHashMap<String, Int>()
    private val speedMap = ConcurrentHashMap<String, String>()
    private val speedBytesMap = ConcurrentHashMap<String, Long>()
    private val liveDownloadedBytesMap = ConcurrentHashMap<String, Long>()
    private val liveTotalBytesMap = ConcurrentHashMap<String, Long>()
    private val etaMap = ConcurrentHashMap<String, String>()
    private val maxPctMap = ConcurrentHashMap<String, Float>()

    @Volatile
    private var lastBatchNotifMs = 0L

    private val _progressPcts = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progressPcts: StateFlow<Map<String, Float>> = _progressPcts.asStateFlow()

    private val _speedLabels = MutableStateFlow<Map<String, String>>(emptyMap())
    val speedLabels: StateFlow<Map<String, String>> = _speedLabels.asStateFlow()

    private val _totalSpeedLabel = MutableStateFlow("")
    val totalSpeedLabel: StateFlow<String> = _totalSpeedLabel.asStateFlow()

    private val _uiState = MutableStateFlow(
        DownloaderUiState(
            showFirstRunNotice = !prefs.getBoolean("accepted_notice", false),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            includeSubtitles = prefs.getBoolean("include_subtitles", false),
            signedInDomain = if (cookieStore.hasSavedCookies()) cookieStore.savedDomain() else "",
            defaultQuality = prefs.getString("default_quality", "best") ?: "best",
            audioFormat = prefs.getString("audio_format", "mp3") ?: "mp3",
            saveFolder = prefs.getString("save_folder", "Downloads/A2Z-DroidHub") ?: "Downloads/A2Z-DroidHub",
            parallelDownloads = initialParallel,
            ultraSpeedMode = initialUltraSpeed,
            askQualityBeforeDownload = prefs.getBoolean("ask_quality_before_download", true)
        )
    )
    val uiState: StateFlow<DownloaderUiState> = _uiState.asStateFlow()

    val items: StateFlow<List<DownloadItemEntity>> = downloadDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val diagnostics: StateFlow<DownloaderDiagnosticsSnapshot> = engine.diagnostics

    fun getProgressPct(id: String): Float? = _progressPcts.value[id]
    fun getSpeed(id: String): String = speedMap[id] ?: ""
    fun getEta(id: String): String = etaMap[id] ?: ""

    private fun updateItemProgressPct(id: String, pct: Float?) {
        _progressPcts.update { current ->
            val next = current.toMutableMap()
            if (pct == null) next.remove(id) else next[id] = pct
            next
        }
    }

    private fun updateItemSpeedLabel(id: String, speed: String?) {
        _speedLabels.update { current ->
            val next = current.toMutableMap()
            if (speed.isNullOrBlank()) next.remove(id) else next[id] = speed
            next
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            autoRetryWaitingItems()
        }
    }

    init {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(networkCallback)
        }
        viewModelScope.launch(Dispatchers.IO) {
            DownloaderRetryPolicy.cleanupStaleDownloadCache(context.cacheDir)
            recoverInterruptedDownloads()
            refreshTempCacheBytes()
        }
        initializeEngineInBackground()
        viewModelScope.launch {
            DownloadServiceSignal.stopAllSeq.drop(1).collect {
                stopAllActiveDownloads()
            }
        }
        viewModelScope.launch {
            DownloadServiceSignal.pauseAllSeq.drop(1).collect {
                pauseAllActiveDownloads()
            }
        }
        viewModelScope.launch {
            SharedLinkBus.events.collect { event ->
                if (event != null) {
                    val url = SharedLinkBus.consume(event.id) ?: return@collect
                    _uiState.update { it.copy(sharedArrivalSeq = it.sharedArrivalSeq + 1) }
                    onUrlChange(url)
                }
            }
        }
    }

    private suspend fun recoverInterruptedDownloads() = withContext(Dispatchers.IO) {
        val interrupted = runCatching { downloadDao.getInterruptedDownloads() }.getOrDefault(emptyList())
        for (row in interrupted) {
            if (deletedIds.contains(row.id) || quickDownloadRunner.isActive(row.id)) continue
            val diskBytes = engine.getSavedPartialBytes(row.id)
            val bestSaved = maxOf(row.downloadedBytes, diskBytes)
            if (bestSaved > row.downloadedBytes) {
                downloadDao.updateProgress(row.id, bestSaved, row.totalBytes, 0L, "PAUSED")
            }
            downloadDao.updateStatus(row.id, "PAUSED", "On hold")
        }
    }

    fun initializeEngineInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val res = engine.ensureInitialized()
                res.onFailure { err ->
                    val realErr = buildRealErrorText(err)
                    _uiState.update {
                        it.copy(
                            engineError = true,
                            engineStatus = "Engine init failed: $realErr"
                        )
                    }
                }
            } catch (t: Throwable) {
                val realErr = buildRealErrorText(t)
                _uiState.update {
                    it.copy(
                        engineError = true,
                        engineStatus = "Engine init failed: $realErr"
                    )
                }
            }
        }
    }

    fun reinstallEngineNow() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    isUpdatingEngine = true,
                    engineError = false,
                    classifiedError = null,
                    engineStatus = "Reinstalling yt-dlp, FFmpeg & aria2c binaries...",
                    showSiteChangedPrompt = false
                )
            }
            try {
                val res = engine.reinstallEngine()
                res.onSuccess { msg ->
                    _uiState.update { it.copy(isUpdatingEngine = false, engineError = false, engineStatus = msg) }
                }.onFailure { err ->
                    val realErr = buildRealErrorText(err)
                    _uiState.update { it.copy(isUpdatingEngine = false, engineError = true, engineStatus = "Reinstall failed: $realErr") }
                }
            } catch (t: Throwable) {
                val realErr = buildRealErrorText(t)
                _uiState.update { it.copy(isUpdatingEngine = false, engineError = true, engineStatus = "Reinstall failed: $realErr") }
            }
        }
    }

    fun buildDiagnosticsReport(): String = engine.buildDiagnosticsReport()

    private fun buildRealErrorText(err: Throwable): String = buildString {
        append(err.javaClass.simpleName)
        val msg = err.message?.trim()
        if (!msg.isNullOrBlank()) append(": ").append(msg)
        val cause = err.cause
        val causeMsg = cause?.message?.trim()
        if (cause != null && !causeMsg.isNullOrBlank() && causeMsg != msg) {
            append(" (").append(cause.javaClass.simpleName).append(": ").append(causeMsg).append(")")
        }
    }

    fun acceptFirstRunNotice() {
        prefs.edit().putBoolean("accepted_notice", true).apply()
        _uiState.update { it.copy(showFirstRunNotice = false) }
    }

    fun reopenNoticeDialog() {
        _uiState.update { it.copy(showFirstRunNotice = true) }
    }

    fun onUrlChange(value: String) {
        val detected = if (value.isNotBlank()) MediaPlatformDetector.detectLinkType(value) else null
        _uiState.update {
            it.copy(
                urlInput = value,
                detectedLinkType = detected,
                showSiteChangedPrompt = false,
                engineError = false,
                classifiedError = null
            )
        }
    }

    fun clearUrl() {
        _uiState.update {
            it.copy(
                urlInput = "",
                detectedLinkType = null,
                preview = null,
                engineStatus = "",
                engineError = false,
                classifiedError = null
            )
        }
    }

    fun setTab(tab: DownloaderMediaTab) {
        _uiState.update { it.copy(activeTab = tab, engineError = false, classifiedError = null) }
    }

    fun updateSettings(
        defaultQual: String,
        audioFmt: String,
        folder: String,
        parallel: Int,
        wifiOnly: Boolean,
        includeSubs: Boolean,
        ultraSpeed: Boolean
    ) {
        val clamped = parallel.coerceIn(1, 6)
        prefs.edit()
            .putString("default_quality", defaultQual)
            .putString("audio_format", audioFmt)
            .putString("save_folder", folder)
            .putInt("parallel_downloads", clamped)
            .putBoolean("wifi_only", wifiOnly)
            .putBoolean("include_subtitles", includeSubs)
            .putBoolean("ultra_speed_mode", ultraSpeed)
            .putBoolean("mediahub_v4_parallel_3", true)
            .apply()
        parallelLimiter = Semaphore(clamped)
        _uiState.update {
            it.copy(
                defaultQuality = defaultQual,
                audioFormat = audioFmt,
                saveFolder = folder,
                parallelDownloads = clamped,
                selectedQualityId = defaultQual,
                wifiOnly = wifiOnly,
                includeSubtitles = includeSubs,
                ultraSpeedMode = ultraSpeed
            )
        }
    }

    fun setAskQualityBeforeDownload(enabled: Boolean) {
        prefs.edit().putBoolean("ask_quality_before_download", enabled).apply()
        _uiState.update { it.copy(askQualityBeforeDownload = enabled) }
    }

    fun dismissQualityPicker() {
        _uiState.update {
            it.copy(
                pendingQualityPreview = null,
                pendingQualitySingleOnly = false,
                engineStatus = ""
            )
        }
    }

    fun confirmQualityDownload(
        preview: MediaPreviewResult,
        tab: DownloaderMediaTab,
        option: MediaFormatOption,
        singleVideoOnly: Boolean,
        onQueuedMessage: (String) -> Unit = {}
    ) {
        val includeSubs = _uiState.value.includeSubtitles
        val baseFolder = _uiState.value.saveFolder
        viewModelScope.launch {
            val hasSpace = withContext(Dispatchers.IO) {
                engine.hasEnoughFreeSpace(option.estimatedBytes)
            }
            if (!hasSpace) {
                _uiState.update {
                    it.copy(
                        pendingQualityPreview = null,
                        engineError = true,
                        classifiedError = ClassifiedDownloadError(
                            kind = DownloaderErrorKind.NO_STORAGE,
                            headline = "Not enough space",
                            explanation = "Free up device storage and try again.",
                            rawLog = "Insufficient free space for ${option.estimatedBytes} bytes"
                        ),
                        engineStatus = "Not enough space"
                    )
                }
                return@launch
            }

            val entities = buildDownloadEntities(
                preview = preview,
                tab = tab,
                option = option,
                baseFolder = baseFolder,
                singleVideoOnly = singleVideoOnly
            )
            val safeExt = if (tab == DownloaderMediaTab.PHOTOS) "jpg" else option.extension

            _uiState.update {
                it.copy(
                    isFetchingPreview = false,
                    pendingQualityPreview = null,
                    pendingQualitySingleOnly = false,
                    urlInput = "",
                    detectedLinkType = null,
                    preview = null,
                    engineError = false,
                    classifiedError = null,
                    engineStatus = ""
                )
            }

            withContext(Dispatchers.IO) {
                val chunks = entities.chunked(25)
                for ((cIdx, chunk) in chunks.withIndex()) {
                    val activeChunk = chunk.filterNot { deletedIds.contains(it.id) }
                    if (activeChunk.isNotEmpty()) {
                        downloadDao.upsertAll(activeChunk)
                        activeChunk.forEach { entity ->
                            if (!deletedIds.contains(entity.id)) {
                                startDownloadWorker(
                                    item = entity,
                                    ext = safeExt,
                                    includeSubs = includeSubs,
                                    useAlternateClient = preview.usedAlternateClient
                                )
                            }
                        }
                    }
                    if (cIdx < chunks.lastIndex) delay(15L)
                }
            }

            onQueuedMessage(
                if (entities.size > 1) "Added ${entities.size} items (${option.label}) to queue"
                else "Downloading ${option.label}"
            )
        }
    }

    /**
     * One-tap smart Download handler:
     * - Automatically detects multiple pasted URLs -> batch queues into Room (3 downloads at once).
     * - Automatically detects playlists -> loads entries off main thread, inserts in batches of 25 into Room, picks best quality.
     * - Single URL -> analyzes media off main thread, checks DRM / unsupported / free space, picks best quality for Video/Audio/Image, queues & starts.
     */
    fun submitDownloadInput(
        rawOverride: String? = null,
        singleVideoOnly: Boolean = false,
        onQueuedMessage: (String) -> Unit = {}
    ) {
        val raw = (rawOverride ?: _uiState.value.urlInput).trim()
        if (raw.isBlank()) return

        val batchUrls = DownloaderRetryPolicy.extractBatchUrls(raw)
        if (batchUrls.size > 1) {
            enqueueBatchFromUrls(batchUrls, onQueuedMessage)
            return
        }

        val url = batchUrls.firstOrNull() ?: MediaPlatformDetector.extractFirstUrl(raw) ?: raw
        if (!MediaPlatformDetector.isValidHttpUrl(url)) {
            val classified = ClassifiedDownloadError(
                kind = DownloaderErrorKind.PRIVATE_OR_INVALID,
                headline = "Invalid link",
                explanation = "Paste a full http:// or https:// video, audio, or image link.",
                rawLog = "Invalid URL: '$raw'"
            )
            _uiState.update {
                it.copy(engineError = true, classifiedError = classified, engineStatus = classified.headline)
            }
            return
        }

        if (MediaPlatformDetector.isDrmUrl(url)) {
            val classified = ClassifiedDownloadError(
                kind = DownloaderErrorKind.DRM_PROTECTED,
                headline = "DRM protected",
                explanation = "This link uses copyright protection (DRM) and cannot be downloaded.",
                rawLog = "DRM link blocked: $url"
            )
            _uiState.update {
                it.copy(engineError = true, classifiedError = classified, engineStatus = classified.headline)
            }
            return
        }

        if (!isOnline()) {
            val classified = ClassifiedDownloadError(
                kind = DownloaderErrorKind.NETWORK,
                headline = "No internet",
                explanation = "Connect to Wi-Fi or mobile data and try again.",
                rawLog = "Offline during link analysis"
            )
            _uiState.update {
                it.copy(engineError = true, classifiedError = classified, engineStatus = classified.headline)
            }
            return
        }

        val guardKey = "dl_submit:${url.hashCode()}:${_uiState.value.activeTab.name}:$singleVideoOnly"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_400L)) return

        val currentTab = _uiState.value.activeTab
        val defaultQual = _uiState.value.defaultQuality
        val audioFmt = _uiState.value.audioFormat
        val includeSubs = _uiState.value.includeSubtitles
        val baseFolder = _uiState.value.saveFolder

        viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        isFetchingPreview = true,
                        engineError = false,
                        classifiedError = null,
                        engineStatus = if (!singleVideoOnly && PlaylistUrlNormalizer.isPlaylistOrChannelUrl(url)) {
                            "Reading playlist..."
                        } else {
                            "Checking link..."
                        }
                    )
                }

                val res = withContext(Dispatchers.IO) {
                    try {
                        withTimeout(35_000L) {
                            engine.fetchPreview(
                                url = url,
                                forceAlternateClient = false,
                                singleVideoOnly = singleVideoOnly,
                                onStatusUpdate = { msg ->
                                    _uiState.update { it.copy(engineStatus = msg) }
                                }
                            )
                        }
                    } catch (_: TimeoutCancellationException) {
                        Result.failure(java.net.SocketTimeoutException("Request timed out"))
                    }
                }

                res.onSuccess { preview ->
                    if (_uiState.value.askQualityBeforeDownload) {
                        _uiState.update {
                            it.copy(
                                isFetchingPreview = false,
                                pendingQualityPreview = preview,
                                pendingQualitySingleOnly = singleVideoOnly,
                                engineError = false,
                                classifiedError = null,
                                engineStatus = ""
                            )
                        }
                        return@onSuccess
                    }

                    val option = pickBestFormatOption(
                        preview = preview,
                        tab = currentTab,
                        defaultQuality = defaultQual,
                        audioFormat = audioFmt
                    )
                    if (option == null) {
                        val noFormatMsg = when (currentTab) {
                            DownloaderMediaTab.VIDEO -> "No downloadable video stream found for this link. Try Audio or Image."
                            DownloaderMediaTab.AUDIO -> "No audio stream found for this link."
                            DownloaderMediaTab.PHOTOS -> "No image found on this link."
                        }
                        _uiState.update {
                            it.copy(
                                isFetchingPreview = false,
                                engineError = true,
                                classifiedError = ClassifiedDownloadError(
                                    kind = DownloaderErrorKind.UNSUPPORTED_LINK,
                                    headline = "Format unavailable",
                                    explanation = noFormatMsg,
                                    rawLog = "Empty options for ${currentTab.name} on $url"
                                ),
                                engineStatus = noFormatMsg
                            )
                        }
                        return@onSuccess
                    }

                    val hasSpace = withContext(Dispatchers.IO) {
                        engine.hasEnoughFreeSpace(option.estimatedBytes)
                    }
                    if (!hasSpace) {
                        _uiState.update {
                            it.copy(
                                isFetchingPreview = false,
                                engineError = true,
                                classifiedError = ClassifiedDownloadError(
                                    kind = DownloaderErrorKind.NO_STORAGE,
                                    headline = "Not enough space",
                                    explanation = "Free up device storage and try again.",
                                    rawLog = "Insufficient free space for ${option.estimatedBytes} bytes"
                                ),
                                engineStatus = "Not enough space"
                            )
                        }
                        return@onSuccess
                    }

                    val selectedItems = preview.playlistItems.ifEmpty {
                        listOf(
                            PlaylistEntryItem(
                                id = UUID.randomUUID().toString(),
                                title = preview.title,
                                url = preview.sourceUrl,
                                selected = true,
                                index = 1,
                                durationSec = preview.durationSec,
                                thumbnailUrl = preview.thumbnailUrl,
                                uploader = preview.uploader
                            )
                        )
                    }

                    val mediaType = currentTab.name
                    val folder = when (mediaType) {
                        "AUDIO" -> "$baseFolder/Audio"
                        "PHOTOS" -> "$baseFolder/Photos"
                        else -> "$baseFolder/Video"
                    }
                    val safeExt = if (mediaType == "PHOTOS") "jpg" else option.extension
                    val baseTime = System.currentTimeMillis()
                    val entities = selectedItems.mapIndexed { idx, entry ->
                        val id = UUID.randomUUID().toString()
                        val entryThumb = entry.thumbnailUrl.ifBlank { preview.thumbnailUrl }
                        val resolvedSelector = if (mediaType == "PHOTOS") {
                            if (option.id == "photo_each" || preview.isPlaylist) {
                                entryThumb.ifBlank { option.formatSelector }
                            } else {
                                option.formatSelector.ifBlank { entryThumb }
                            }
                        } else {
                            option.formatSelector
                        }
                        val titleWithIndex = if (selectedItems.size > 1 && entry.index > 0) {
                            "${entry.index}. ${entry.title}"
                        } else {
                            entry.title
                        }
                        DownloadItemEntity(
                            id = id,
                            sourceUrl = entry.url,
                            resolvedMediaUrl = resolvedSelector,
                            platform = MediaPlatformDetector.detectPlatform(entry.url),
                            title = titleWithIndex,
                            thumbnailUrl = entryThumb,
                            mediaType = mediaType,
                            qualityLabel = option.label,
                            fileName = "${entry.title.take(40).replace(Regex("[^a-zA-Z0-9._ -]"), "_")}.$safeExt",
                            relativeFolder = folder,
                            savedPath = null,
                            savedUri = null,
                            totalBytes = option.estimatedBytes,
                            status = "QUEUED",
                            createdAtMs = baseTime + idx,
                            updatedAtMs = baseTime + idx
                        )
                    }

                    _uiState.update {
                        it.copy(
                            isFetchingPreview = false,
                            urlInput = "",
                            detectedLinkType = null,
                            preview = null,
                            engineError = false,
                            classifiedError = null,
                            engineStatus = ""
                        )
                    }

                    // Batch upsert into Room in chunks of 25 off the main thread
                    viewModelScope.launch(Dispatchers.IO) {
                        val chunks = entities.chunked(25)
                        for ((cIdx, chunk) in chunks.withIndex()) {
                            val activeChunk = chunk.filterNot { deletedIds.contains(it.id) }
                            if (activeChunk.isNotEmpty()) {
                                downloadDao.upsertAll(activeChunk)
                                activeChunk.forEach { entity ->
                                    if (!deletedIds.contains(entity.id)) {
                                        startDownloadWorker(
                                            item = entity,
                                            ext = safeExt,
                                            includeSubs = includeSubs,
                                            useAlternateClient = preview.usedAlternateClient
                                        )
                                    }
                                }
                            }
                            if (cIdx < chunks.lastIndex) delay(15L)
                        }
                    }

                    onQueuedMessage(
                        if (entities.size > 1) "Added ${entities.size} playlist items to queue"
                        else "Download started"
                    )
                }.onFailure { err ->
                    val realErr = buildRealErrorText(err)
                    val classified = MediaPlatformDetector.classifyError(realErr, url)
                    _uiState.update {
                        it.copy(
                            isFetchingPreview = false,
                            engineError = true,
                            classifiedError = classified,
                            engineStatus = classified.headline
                        )
                    }
                }
            } finally {
                ActionIdempotencyGuard.release(guardKey)
            }
        }
    }

    private fun pickBestFormatOption(
        preview: MediaPreviewResult,
        tab: DownloaderMediaTab,
        defaultQuality: String,
        audioFormat: String
    ): MediaFormatOption? = when (tab) {
        DownloaderMediaTab.VIDEO -> {
            if (defaultQuality == "best") {
                preview.videoOptions.firstOrNull()
            } else {
                preview.videoOptions.firstOrNull {
                    it.id.equals(defaultQuality, true) || it.label.contains(defaultQuality, ignoreCase = true)
                } ?: preview.videoOptions.firstOrNull()
            }
        }
        DownloaderMediaTab.AUDIO -> {
            preview.audioOptions.firstOrNull {
                it.id.equals(audioFormat, true) || it.extension.equals(audioFormat, true)
            } ?: preview.audioOptions.firstOrNull()
                ?: if (preview.videoOptions.isNotEmpty()) {
                    MediaFormatOption(
                        id = audioFormat,
                        label = "${audioFormat.uppercase()} Audio",
                        formatSelector = "bestaudio/best",
                        extension = audioFormat,
                        estimatedBytes = 0L
                    )
                } else null
        }
        DownloaderMediaTab.PHOTOS -> {
            if (preview.isPlaylist && preview.playlistItems.size > 1) {
                val thumb = preview.thumbnailUrl.ifBlank { preview.photoUrls.firstOrNull().orEmpty() }
                if (thumb.isNotBlank()) MediaFormatOption("photo_each", "Cover Photo", thumb, "jpg", 180_000L) else null
            } else {
                val imgUrl = preview.photoUrls.firstOrNull() ?: preview.thumbnailUrl.takeIf { it.isNotBlank() }
                imgUrl?.let { MediaFormatOption("photo_0", "Best Image", "direct_http:$it", "jpg", 180_000L) }
            }
        }
    }

    private fun enqueueBatchFromUrls(
        urls: List<String>,
        onQueuedMessage: (String) -> Unit
    ) {
        val state = _uiState.value
        val activeTab = state.activeTab
        val guardKey = "dl_batch:${urls.hashCode()}:${activeTab.name}"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_500L)) return

        val mediaType = activeTab.name
        val ext = when (activeTab) {
            DownloaderMediaTab.AUDIO -> state.audioFormat
            DownloaderMediaTab.PHOTOS -> "jpg"
            DownloaderMediaTab.VIDEO -> "mp4"
        }
        val selector = when (activeTab) {
            DownloaderMediaTab.AUDIO -> "bestaudio/best"
            DownloaderMediaTab.PHOTOS -> ""
            DownloaderMediaTab.VIDEO -> when (state.defaultQuality) {
                "1080p" -> DownloadPresetSpec.VIDEO_1080P.formatSelector
                "720p" -> DownloadPresetSpec.VIDEO_720P.formatSelector
                "480p" -> DownloadPresetSpec.VIDEO_480P.formatSelector
                else -> "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best[ext=mp4]/best"
            }
        }
        val qualityLabel = when (activeTab) {
            DownloaderMediaTab.AUDIO -> state.audioFormat.uppercase()
            DownloaderMediaTab.PHOTOS -> "Best Image"
            DownloaderMediaTab.VIDEO -> if (state.defaultQuality == "best") "Best" else state.defaultQuality
        }
        val folder = when (mediaType) {
            "AUDIO" -> "${state.saveFolder}/Audio"
            "PHOTOS" -> "${state.saveFolder}/Photos"
            else -> "${state.saveFolder}/Video"
        }
        val includeSubs = state.includeSubtitles
        val baseTime = System.currentTimeMillis()

        val entities = urls.mapIndexedNotNull { idx, rawUrl ->
            if (MediaPlatformDetector.isDrmUrl(rawUrl)) return@mapIndexedNotNull null
            val id = UUID.randomUUID().toString()
            val platform = MediaPlatformDetector.detectPlatform(rawUrl)
            val resolvedSelector = if (mediaType == "PHOTOS") "direct_http:$rawUrl" else selector
            DownloadItemEntity(
                id = id,
                sourceUrl = rawUrl,
                resolvedMediaUrl = resolvedSelector,
                platform = platform,
                title = "$platform link #${idx + 1}",
                thumbnailUrl = if (mediaType == "PHOTOS") rawUrl else null,
                mediaType = mediaType,
                qualityLabel = qualityLabel,
                fileName = "${platform.lowercase()}_${id.take(6)}.$ext",
                relativeFolder = folder,
                savedPath = null,
                savedUri = null,
                totalBytes = 0L,
                status = "QUEUED",
                createdAtMs = baseTime + idx,
                updatedAtMs = baseTime + idx
            )
        }

        if (entities.isEmpty()) {
            _uiState.update {
                it.copy(
                    engineError = true,
                    classifiedError = ClassifiedDownloadError(
                        kind = DownloaderErrorKind.DRM_PROTECTED,
                        headline = "DRM protected",
                        explanation = "These links use DRM copyright protection and cannot be downloaded.",
                        rawLog = "All batch URLs filtered as DRM"
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(urlInput = "", detectedLinkType = null, preview = null, engineError = false, classifiedError = null)
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (!engine.hasEnoughFreeSpace(0L)) {
                _uiState.update {
                    it.copy(
                        engineError = true,
                        classifiedError = ClassifiedDownloadError(
                            kind = DownloaderErrorKind.NO_STORAGE,
                            headline = "Not enough space",
                            explanation = "Free up device storage and try again.",
                            rawLog = "Insufficient free space for batch queue"
                        )
                    )
                }
                return@launch
            }
            val chunks = entities.chunked(25)
            for ((cIdx, chunk) in chunks.withIndex()) {
                val activeChunk = chunk.filterNot { deletedIds.contains(it.id) }
                if (activeChunk.isNotEmpty()) {
                    downloadDao.upsertAll(activeChunk)
                    activeChunk.forEach { entity ->
                        if (!deletedIds.contains(entity.id)) {
                            startDownloadWorker(entity, ext, includeSubs, useAlternateClient = false)
                        }
                    }
                }
                if (cIdx < chunks.lastIndex) delay(15L)
            }
        }
        onQueuedMessage("Added ${entities.size} links to queue")
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun setRetryMessage(id: String, message: String?) {
        _uiState.update { current ->
            val next = current.retryMessages.toMutableMap()
            if (message.isNullOrBlank()) next.remove(id) else next[id] = message
            current.copy(retryMessages = next)
        }
    }

    fun refreshTempCacheBytes() {
        val bytes = DownloaderRetryPolicy.computeTempCacheBytes(context.cacheDir)
        _uiState.update { it.copy(tempCacheBytes = bytes) }
    }

    fun cleanupDownloadCacheNow(maxAgeMs: Long = 0L): Long {
        val freed = DownloaderRetryPolicy.cleanupStaleDownloadCache(context.cacheDir, maxAgeMs = maxAgeMs)
        val remaining = DownloaderRetryPolicy.computeTempCacheBytes(context.cacheDir)
        _uiState.update {
            it.copy(
                tempCacheBytes = remaining,
                lastCacheCleanedLabel = if (freed > 0L) "Freed ${formatBytes(freed)}" else "Already clean"
            )
        }
        return freed
    }

    fun updateEngineNow(retryAfterUpdate: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    isUpdatingEngine = true,
                    engineError = false,
                    engineStatus = "Updating yt-dlp engine...",
                    showSiteChangedPrompt = false
                )
            }
            try {
                val res = engine.updateEngine()
                res.onSuccess { msg ->
                    _uiState.update {
                        it.copy(
                            isUpdatingEngine = false,
                            engineError = false,
                            classifiedError = null,
                            engineStatus = msg
                        )
                    }
                    if (retryAfterUpdate && _uiState.value.urlInput.isNotBlank()) {
                        submitDownloadInput()
                    }
                }.onFailure { err ->
                    val realErr = buildRealErrorText(err)
                    _uiState.update {
                        it.copy(
                            isUpdatingEngine = false,
                            engineError = true,
                            classifiedError = MediaPlatformDetector.classifyError(realErr, it.urlInput),
                            engineStatus = "Update failed: $realErr"
                        )
                    }
                }
            } catch (t: Throwable) {
                val realErr = buildRealErrorText(t)
                _uiState.update {
                    it.copy(
                        isUpdatingEngine = false,
                        engineError = true,
                        classifiedError = MediaPlatformDetector.classifyError(realErr, it.urlInput),
                        engineStatus = "Update failed: $realErr"
                    )
                }
            }
        }
    }

    private fun startDownloadWorker(
        item: DownloadItemEntity,
        ext: String,
        includeSubs: Boolean,
        useAlternateClient: Boolean = false
    ) {
        if (deletedIds.contains(item.id)) return

        val route = DownloaderRetryPolicy.resolveRetryRoute(
            wifiOnly = _uiState.value.wifiOnly,
            isOnWifi = engine.isOnWifi(),
            isOnline = isOnline()
        )
        if (route == RetryRoute.WAIT_WIFI) {
            setRetryMessage(item.id, "Waiting for Wi-Fi")
            viewModelScope.launch(Dispatchers.IO) {
                if (!deletedIds.contains(item.id)) {
                    downloadDao.updateStatus(item.id, "WAITING_WIFI", "Waiting for Wi-Fi")
                }
            }
            return
        }
        if (route == RetryRoute.WAIT_NETWORK) {
            setRetryMessage(item.id, "No internet")
            viewModelScope.launch(Dispatchers.IO) {
                if (!deletedIds.contains(item.id)) {
                    downloadDao.updateStatus(item.id, "WAITING_NETWORK", "No internet")
                }
            }
            return
        }

        retryJobs.remove(item.id)?.cancel()
        setRetryMessage(item.id, null)
        activeJobs[item.id]?.cancel()
        pendingWorkerIds.add(item.id)

        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                if (deletedIds.contains(item.id)) return@launch

                if (!engine.hasEnoughFreeSpace(item.totalBytes)) {
                    if (!deletedIds.contains(item.id)) {
                        downloadDao.updateStatus(item.id, "FAILED", "Not enough space")
                    }
                    return@launch
                }

                val savedDiskBytes = engine.getSavedPartialBytes(item.id)
                val initialSavedBytes = maxOf(item.downloadedBytes, savedDiskBytes)
                if (initialSavedBytes > 0L) {
                    liveDownloadedBytesMap[item.id] = initialSavedBytes
                }
                if (item.totalBytes > 0L) {
                    liveTotalBytesMap[item.id] = item.totalBytes
                }
                val initialPct = if (item.totalBytes > 0L && initialSavedBytes > 0L) {
                    ((initialSavedBytes.toFloat() / item.totalBytes.toFloat()) * 100f).coerceIn(0f, 99f)
                } else {
                    maxPctMap[item.id] ?: 0f
                }
                maxPctMap[item.id] = initialPct
                updateItemProgressPct(item.id, initialPct)

                if (pendingWorkerIds.size <= 1) {
                    DownloadForegroundService.update(
                        context,
                        "Downloading",
                        item.title,
                        initialPct.toInt()
                    )
                }

                parallelLimiter.withPermit {
                    if (deletedIds.contains(item.id)) return@withPermit
                    com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(true)
                    downloadDao.updateStatus(item.id, "DOWNLOADING", null)
                    var lastProgressTime = 0L
                    var lastUiPctTime = 0L

                    val res = engine.downloadToMediaStore(
                        processId = item.id,
                        url = item.sourceUrl,
                        mediaType = item.mediaType,
                        formatSelector = item.resolvedMediaUrl.ifBlank { "best" },
                        extension = ext,
                        includeSubtitles = includeSubs,
                        useAlternateClient = useAlternateClient,
                        preferredTitle = item.title,
                        ultraSpeed = _uiState.value.ultraSpeedMode,
                        expectedTotalBytes = item.totalBytes,
                        onBytesProgress = { dlBytes, totalBytes, spdBps ->
                            if (deletedIds.contains(item.id)) return@downloadToMediaStore
                            if (dlBytes > 0L) liveDownloadedBytesMap[item.id] = dlBytes
                            if (totalBytes > 0L) liveTotalBytesMap[item.id] = totalBytes
                            if (spdBps > 0L) {
                                speedBytesMap[item.id] = spdBps
                                val formatted = DownloaderSpeedParser.formatCompactSpeed(spdBps)
                                if (formatted.isNotBlank()) {
                                    speedMap[item.id] = formatted
                                    updateItemSpeedLabel(item.id, formatted)
                                }
                                recomputeTotalSpeedLabel()
                            }
                        },
                        onProgress = { pct, line ->
                            if (deletedIds.contains(item.id)) return@downloadToMediaStore
                            val prevMax = maxPctMap[item.id] ?: 0f
                            val smoothPct = pct.coerceAtLeast(prevMax).coerceIn(0f, 99.5f)
                            maxPctMap[item.id] = smoothPct
                            parseDownloadTelemetry(item.id, line, smoothPct)
                            val now = System.currentTimeMillis()
                            if (now - lastUiPctTime > 120 || pct >= 99f) {
                                lastUiPctTime = now
                                updateItemProgressPct(item.id, smoothPct)
                            }
                            if (now - lastProgressTime > 450 || pct >= 100f) {
                                lastProgressTime = now
                                val knownTotal = liveTotalBytesMap[item.id]?.takeIf { it > 0L }
                                    ?: item.totalBytes.coerceAtLeast(0L)
                                val downloaded = liveDownloadedBytesMap[item.id]?.takeIf { it > 0L }
                                    ?: if (knownTotal > 0L) (knownTotal * (smoothPct / 100f)).toLong() else 0L
                                val spdBytes = speedBytesMap[item.id] ?: 0L
                                if (!deletedIds.contains(item.id)) {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        if (!deletedIds.contains(item.id)) {
                                            downloadDao.updateProgress(item.id, downloaded, knownTotal, spdBytes, "DOWNLOADING")
                                        }
                                    }
                                    refreshBatchNotification(currentTitle = item.title, currentPct = smoothPct.toInt())
                                }
                            }
                        }
                    )

                    if (deletedIds.contains(item.id)) {
                        res.onSuccess { (file, uriStr) ->
                            runCatching { file.delete() }
                            if (uriStr.startsWith("content://")) {
                                runCatching { context.contentResolver.delete(Uri.parse(uriStr), null, null) }
                            }
                        }
                        engine.cancelAndDeleteWorkFiles(item.id)
                        return@withPermit
                    }

                    res.onSuccess { (file, uriStr) ->
                        speedMap.remove(item.id)
                        speedBytesMap.remove(item.id)
                        liveDownloadedBytesMap.remove(item.id)
                        liveTotalBytesMap.remove(item.id)
                        etaMap.remove(item.id)
                        maxPctMap.remove(item.id)
                        updateItemProgressPct(item.id, null)
                        updateItemSpeedLabel(item.id, null)
                        retryAttemptMap.remove(item.id)
                        setRetryMessage(item.id, null)
                        recomputeTotalSpeedLabel()
                        if (!deletedIds.contains(item.id)) {
                            // If this item came from a multi-link batch placeholder title, apply real filename title
                            if (item.title.contains(" link #")) {
                                val realTitle = file.nameWithoutExtension
                                    .replace('_', ' ')
                                    .trim()
                                if (realTitle.length > 2) {
                                    downloadDao.updateTitle(item.id, realTitle)
                                }
                            }
                            downloadDao.markCompleted(item.id, file.absolutePath, uriStr, file.length())
                            refreshBatchNotification(currentTitle = item.title, currentPct = 100)
                        }
                        refreshTempCacheBytes()
                    }.onFailure { err ->
                        speedMap.remove(item.id)
                        speedBytesMap.remove(item.id)
                        etaMap.remove(item.id)
                        updateItemSpeedLabel(item.id, null)
                        recomputeTotalSpeedLabel()

                        if (deletedIds.contains(item.id)) {
                            engine.cancelAndDeleteWorkFiles(item.id)
                            return@onFailure
                        }

                        // Persist exact byte offset achieved before failure so Retry resumes seamlessly
                        val savedOffset = maxOf(
                            liveDownloadedBytesMap[item.id] ?: 0L,
                            engine.getSavedPartialBytes(item.id)
                        )
                        val knownTotal = liveTotalBytesMap[item.id]?.takeIf { it > 0L } ?: item.totalBytes
                        if (savedOffset > 0L) {
                            downloadDao.updateProgress(item.id, savedOffset, knownTotal, 0L, item.status)
                        }

                        val realErr = buildRealErrorText(err)
                        val classified = MediaPlatformDetector.classifyError(realErr, item.sourceUrl)
                        if (classified.kind == DownloaderErrorKind.ENGINE_UPDATE_NEEDED) {
                            _uiState.update { it.copy(showSiteChangedPrompt = true) }
                        }
                        val attemptsDone = retryAttemptMap[item.id] ?: 0
                        if (DownloaderRetryPolicy.shouldAutoRetry(classified.kind, attemptsDone)) {
                            val nextAttempt = attemptsDone + 1
                            retryAttemptMap[item.id] = nextAttempt
                            val routeNow = DownloaderRetryPolicy.resolveRetryRoute(
                                wifiOnly = _uiState.value.wifiOnly,
                                isOnWifi = engine.isOnWifi(),
                                isOnline = isOnline()
                            )
                            if (routeNow == RetryRoute.WAIT_WIFI) {
                                setRetryMessage(item.id, "Waiting for Wi-Fi")
                                downloadDao.updateStatus(item.id, "WAITING_WIFI", "Waiting for Wi-Fi")
                            } else if (routeNow == RetryRoute.WAIT_NETWORK) {
                                setRetryMessage(item.id, "No internet")
                                downloadDao.updateStatus(item.id, "WAITING_NETWORK", "No internet")
                            } else {
                                val delayMs = DownloaderRetryPolicy.computeExponentialBackoffMs(nextAttempt)
                                val sec = (delayMs / 1000L).coerceAtLeast(1L)
                                val msg = "Retrying in ${sec}s ($nextAttempt/${DownloaderRetryPolicy.DEFAULT_MAX_RETRY_ATTEMPTS})"
                                setRetryMessage(item.id, msg)
                                downloadDao.updateStatus(item.id, "WAITING_NETWORK", msg)
                                retryJobs[item.id] = viewModelScope.launch(Dispatchers.IO) {
                                    delay(delayMs)
                                    retryJobs.remove(item.id)
                                    if (!deletedIds.contains(item.id)) {
                                        startDownloadWorker(item, ext, includeSubs, useAlternateClient)
                                    }
                                }
                            }
                        } else if (DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(classified.kind, attemptsDone)) {
                            retryAttemptMap[item.id] = attemptsDone + 1
                            val healMsg = "Retrying alternate stream..."
                            setRetryMessage(item.id, healMsg)
                            downloadDao.updateStatus(item.id, "WAITING_NETWORK", healMsg)
                            retryJobs[item.id] = viewModelScope.launch(Dispatchers.IO) {
                                delay(1_500L)
                                retryJobs.remove(item.id)
                                if (!deletedIds.contains(item.id)) {
                                    startDownloadWorker(item, ext, includeSubs, useAlternateClient = true)
                                }
                            }
                        } else {
                            retryAttemptMap.remove(item.id)
                            setRetryMessage(item.id, null)
                            downloadDao.updateStatus(
                                item.id,
                                "FAILED",
                                classified.headline
                            )
                        }
                        refreshTempCacheBytes()
                    }
                }
            } finally {
                pendingWorkerIds.remove(item.id)
                activeJobs.remove(item.id)
                speedBytesMap.remove(item.id)
                recomputeTotalSpeedLabel()
                if (pendingWorkerIds.isEmpty() && activeJobs.isEmpty() && retryJobs.isEmpty()) {
                    com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
                    DownloadForegroundService.stop(context)
                    val allItems = items.value
                    val activeLeft = allItems.any { it.status == "DOWNLOADING" || it.status == "QUEUED" }
                    val doneCount = allItems.count { it.status == "COMPLETED" }
                    if (!activeLeft && doneCount > 0 && !deletedIds.contains(item.id)) {
                        DownloadForegroundService.showCompletedSummary(
                            context,
                            "Media Hub Downloads Complete",
                            "$doneCount file${if (doneCount == 1) "" else "s"} saved to Downloads/A2Z-DroidHub"
                        )
                    }
                }
            }
        }
        activeJobs[item.id] = job
    }

    private fun refreshBatchNotification(currentTitle: String, currentPct: Int) {
        val now = System.currentTimeMillis()
        if (now - lastBatchNotifMs < 450L && currentPct < 100) return
        lastBatchNotifMs = now

        val summary = LargePlaylistBatchPlanner.computeBatchSummary(items.value, _progressPcts.value)
        val totalSpd = _totalSpeedLabel.value
        if (summary.totalCount > 1) {
            val doneOrActive = (summary.completedCount + 1).coerceAtMost(summary.totalCount)
            val overallPct = (summary.overallProgress * 100f).toInt().coerceIn(0, 100)
            val title = "Downloading $doneOrActive/${summary.totalCount} ($overallPct%)"
            val detail = listOfNotNull(
                currentTitle.takeIf { it.isNotBlank() },
                totalSpd.takeIf { it.isNotBlank() } ?: speedMap.values.firstOrNull()
            ).joinToString(" · ").ifBlank { "$overallPct% complete" }
            DownloadForegroundService.update(context, title, detail, overallPct)
        } else {
            val detail = listOfNotNull(
                if (currentPct in 0..100) "$currentPct%" else null,
                totalSpd.takeIf { it.isNotBlank() } ?: speedMap.values.firstOrNull(),
                etaMap.values.firstOrNull()
            ).joinToString(" · ").ifBlank { "Downloading..." }
            DownloadForegroundService.update(context, currentTitle, detail, currentPct.coerceIn(0, 100))
        }
    }

    private fun recomputeTotalSpeedLabel() {
        val totalBps = speedBytesMap.values.sum()
        _totalSpeedLabel.value = DownloaderSpeedParser.formatCompactSpeed(totalBps)
    }

    private fun parseDownloadTelemetry(id: String, line: String, fallbackPercent: Float) {
        if (line.isBlank() || deletedIds.contains(id)) return
        if (line.startsWith("[auto-fix]", ignoreCase = true)) {
            val lbl = line.removePrefix("[auto-fix]").trim().ifBlank { "Retrying..." }
            speedMap[id] = lbl
            updateItemSpeedLabel(id, lbl)
            return
        }
        val sample = DownloaderSpeedParser.parseProgressLine(line, fallbackPercent)
        if (sample.speedLabel.isNotBlank()) {
            speedMap[id] = sample.speedLabel
            updateItemSpeedLabel(id, sample.speedLabel)
        }
        if (sample.speedBytesPerSec > 0L) {
            speedBytesMap[id] = sample.speedBytesPerSec
            recomputeTotalSpeedLabel()
        }
        if (sample.etaLabel.isNotBlank()) {
            etaMap[id] = sample.etaLabel
        }
        if (sample.downloadedBytes > 0L) {
            liveDownloadedBytesMap[id] = sample.downloadedBytes
        }
        if (sample.totalBytes > 0L) {
            liveTotalBytesMap[id] = sample.totalBytes
        }
    }

    fun pauseDownload(id: String) {
        if (deletedIds.contains(id)) return
        retryJobs.remove(id)?.cancel()
        setRetryMessage(id, null)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        pendingWorkerIds.remove(id)
        speedMap.remove(id)
        speedBytesMap.remove(id)
        etaMap.remove(id)
        updateItemSpeedLabel(id, null)
        recomputeTotalSpeedLabel()
        // Cancel process/HTTP without deleting dl_partial files so Start resumes from saved byte offset
        if (quickDownloadRunner.isActive(id)) {
            quickDownloadRunner.pauseItem(id)
        }
        engine.cancelProcess(id)
        viewModelScope.launch(Dispatchers.IO) {
            if (deletedIds.contains(id)) return@launch
            val liveDl = liveDownloadedBytesMap[id] ?: 0L
            val diskDl = engine.getSavedPartialBytes(id)
            val bestSaved = maxOf(liveDl, diskDl)
            val knownTotal = liveTotalBytesMap[id] ?: 0L
            if (bestSaved > 0L) {
                downloadDao.updateProgress(id, bestSaved, knownTotal, 0L, "PAUSED")
            }
            downloadDao.updateStatus(id, "PAUSED", "On hold")
            if (pendingWorkerIds.isEmpty() && activeJobs.isEmpty() && retryJobs.isEmpty() && quickDownloadRunner.activeCount() == 0) {
                DownloadForegroundService.stop(context)
                com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
            }
        }
    }

    fun pauseAllActiveDownloads() {
        quickDownloadRunner.pauseAll()
        val ids = (activeJobs.keys + retryJobs.keys + pendingWorkerIds).toSet()
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        pendingWorkerIds.clear()
        speedMap.clear()
        speedBytesMap.clear()
        etaMap.clear()
        _speedLabels.value = emptyMap()
        _totalSpeedLabel.value = ""
        ids.forEach { id ->
            engine.cancelProcess(id)
            viewModelScope.launch(Dispatchers.IO) {
                if (!deletedIds.contains(id)) {
                    val saved = maxOf(liveDownloadedBytesMap[id] ?: 0L, engine.getSavedPartialBytes(id))
                    val total = liveTotalBytesMap[id] ?: 0L
                    if (saved > 0L) downloadDao.updateProgress(id, saved, total, 0L, "PAUSED")
                    downloadDao.updateStatus(id, "PAUSED", "On hold")
                }
            }
        }
        val queuedOnly = items.value.filter { it.status == "QUEUED" && it.id !in ids }
        viewModelScope.launch(Dispatchers.IO) {
            queuedOnly.forEach { item ->
                if (!deletedIds.contains(item.id)) {
                    downloadDao.updateStatus(item.id, "PAUSED", "On hold")
                }
            }
        }
        _uiState.update { it.copy(retryMessages = emptyMap()) }
        DownloadForegroundService.stop(context)
        com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
    }

    fun cancelDownload(id: String) {
        retryJobs.remove(id)?.cancel()
        retryAttemptMap.remove(id)
        setRetryMessage(id, null)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        pendingWorkerIds.remove(id)
        speedMap.remove(id)
        speedBytesMap.remove(id)
        liveDownloadedBytesMap.remove(id)
        liveTotalBytesMap.remove(id)
        etaMap.remove(id)
        maxPctMap.remove(id)
        updateItemProgressPct(id, null)
        updateItemSpeedLabel(id, null)
        recomputeTotalSpeedLabel()
        viewModelScope.launch(Dispatchers.IO) {
            if (quickDownloadRunner.isActive(id)) {
                quickDownloadRunner.cancelItem(id)
            }
            engine.cancelAndDeleteWorkFiles(id)
            if (!deletedIds.contains(id)) {
                downloadDao.updateStatus(id, "CANCELLED", "Cancelled")
            }
        }
    }

    fun stopAllActiveDownloads() {
        quickDownloadRunner.stopAll()
        val ids = (activeJobs.keys + retryJobs.keys + pendingWorkerIds).toSet()
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        pendingWorkerIds.clear()
        speedMap.clear()
        speedBytesMap.clear()
        etaMap.clear()
        _speedLabels.value = emptyMap()
        _totalSpeedLabel.value = ""
        ids.forEach { id ->
            engine.cancelProcess(id)
            viewModelScope.launch(Dispatchers.IO) {
                if (!deletedIds.contains(id)) {
                    val saved = maxOf(liveDownloadedBytesMap[id] ?: 0L, engine.getSavedPartialBytes(id))
                    val total = liveTotalBytesMap[id] ?: 0L
                    if (saved > 0L) downloadDao.updateProgress(id, saved, total, 0L, "PAUSED")
                    downloadDao.updateStatus(id, "PAUSED", "On hold")
                }
            }
        }
        val queuedOnly = items.value.filter { it.status == "QUEUED" && it.id !in ids }
        viewModelScope.launch(Dispatchers.IO) {
            queuedOnly.forEach { item ->
                if (!deletedIds.contains(item.id)) {
                    downloadDao.updateStatus(item.id, "PAUSED", "On hold")
                }
            }
        }
        _uiState.update { it.copy(retryMessages = emptyMap()) }
        DownloadForegroundService.stop(context)
        com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
    }

    fun retryAllWaitingOrFailed() {
        viewModelScope.launch(Dispatchers.IO) {
            val targets = items.value.filter {
                !deletedIds.contains(it.id) && (
                    it.status == "WAITING_WIFI" ||
                        it.status == "WAITING_NETWORK" ||
                        it.status == "FAILED" ||
                        it.status == "PAUSED"
                    )
            }
            targets.forEach { item ->
                retryAttemptMap.remove(item.id)
                val ext = item.fileName.substringAfterLast('.', if (item.mediaType == "PHOTOS") "jpg" else "mp4")
                startDownloadWorker(
                    item = item,
                    ext = ext,
                    includeSubs = _uiState.value.includeSubtitles,
                    useAlternateClient = false
                )
            }
        }
    }

    fun retryOrResume(item: DownloadItemEntity) {
        if (deletedIds.contains(item.id)) return
        retryAttemptMap.remove(item.id)
        val ext = item.fileName.substringAfterLast('.', if (item.mediaType == "PHOTOS") "jpg" else "mp4")
        startDownloadWorker(item, ext, _uiState.value.includeSubtitles, useAlternateClient = false)
    }

    fun retryWithAlternateClient(item: DownloadItemEntity) {
        if (deletedIds.contains(item.id)) return
        retryAttemptMap.remove(item.id)
        val ext = item.fileName.substringAfterLast('.', if (item.mediaType == "PHOTOS") "jpg" else "mp4")
        startDownloadWorker(item, ext, _uiState.value.includeSubtitles, useAlternateClient = true)
    }

    fun clearOldQueueItems() {
        viewModelScope.launch(Dispatchers.IO) {
            downloadDao.clearStoppedAndDone()
        }
    }

    fun renameCompletedItem(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty() || deletedIds.contains(id)) return
        viewModelScope.launch(Dispatchers.IO) {
            if (!deletedIds.contains(id)) {
                downloadDao.updateTitle(id, clean)
            }
        }
    }

    fun deleteItem(item: DownloadItemEntity) {
        deletedIds.add(item.id)
        retryJobs.remove(item.id)?.cancel()
        retryAttemptMap.remove(item.id)
        setRetryMessage(item.id, null)
        activeJobs.remove(item.id)?.cancel()
        pendingWorkerIds.remove(item.id)
        speedMap.remove(item.id)
        speedBytesMap.remove(item.id)
        liveDownloadedBytesMap.remove(item.id)
        liveTotalBytesMap.remove(item.id)
        etaMap.remove(item.id)
        maxPctMap.remove(item.id)
        updateItemProgressPct(item.id, null)
        updateItemSpeedLabel(item.id, null)
        recomputeTotalSpeedLabel()

        viewModelScope.launch(Dispatchers.IO) {
            if (quickDownloadRunner.isActive(item.id)) {
                quickDownloadRunner.cancelItem(item.id)
            }
            engine.cancelAndDeleteWorkFiles(item.id)
            item.savedPath?.let { path ->
                runCatching { File(path).delete() }
            }
            item.savedUri?.let { uriStr ->
                if (uriStr.startsWith("content://")) {
                    runCatching { context.contentResolver.delete(Uri.parse(uriStr), null, null) }
                }
            }
            downloadDao.deleteById(item.id)
            refreshTempCacheBytes()
            if (pendingWorkerIds.isEmpty() && activeJobs.isEmpty() && retryJobs.isEmpty() && quickDownloadRunner.activeCount() == 0) {
                DownloadForegroundService.stop(context)
                com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
            }
        }
    }

    fun saveWebViewCookies(domain: String, rawCookie: String) {
        cookieStore.saveCookiesNetscape(domain, rawCookie)
        _uiState.update {
            it.copy(
                signedInDomain = cookieStore.savedDomain(),
                engineStatus = "Encrypted sign-in cookies saved locally for $domain."
            )
        }
    }

    suspend fun importCookiesFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(uri) ?: "cookies.txt"
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unable to read selected file.")
            val savedCount = cookieStore.saveRawNetscapeFile(displayName, text).getOrThrow()
            _uiState.update {
                it.copy(
                    signedInDomain = cookieStore.savedDomain(),
                    engineStatus = "Imported $savedCount local cookies from $displayName."
                )
            }
            "Imported $savedCount cookies securely (encrypted locally)"
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun signOutCookies() {
        cookieStore.clear()
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        _uiState.update { it.copy(signedInDomain = "", engineStatus = "Cleared local encrypted cookies.") }
    }

    private fun autoRetryWaitingItems() {
        viewModelScope.launch(Dispatchers.IO) {
            val waiting = downloadDao.getRetryableItems()
            for (item in waiting) {
                if (deletedIds.contains(item.id)) continue
                if (item.status == "WAITING_WIFI" && !engine.isOnWifi()) continue
                if (item.status == "WAITING_NETWORK" || item.status == "WAITING_WIFI") {
                    retryOrResume(item)
                }
            }
        }
    }

    override fun onCleared() {
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(networkCallback)
        }
        super.onCleared()
    }
}

@Composable
fun DownloaderScreen(
    onBack: (() -> Unit)? = null,
    onSendToTransfer: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DownloaderViewModel = hiltViewModel()
) {
    val t = droidHubTokens()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val progressPcts by viewModel.progressPcts.collectAsStateWithLifecycle()
    val speedLabels by viewModel.speedLabels.collectAsStateWithLifecycle()

    var selectedHubTab by rememberSaveable { mutableStateOf(MediaHubTab.DOWNLOAD) }
    var activeStudioTool by remember { mutableStateOf<StudioSubTool?>(null) }
    var editingFileItem by remember { mutableStateOf<DownloadItemEntity?>(null) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showSignInWebView by remember { mutableStateOf(false) }
    var showAllPlatformsDialog by remember { mutableStateOf(false) }
    var showQuickDownloadGuide by remember { mutableStateOf(false) }
    var hasNotifPermission by remember {
        mutableStateOf(DownloadForegroundService.hasNotificationPermission(context))
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        hasNotifPermission = DownloadForegroundService.hasNotificationPermission(context)
    }

    val ensureNotifPermissionPrompt: () -> Unit = {
        val runtimeOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!runtimeOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        } else if (!DownloadForegroundService.hasNotificationPermission(context)) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        } else {
            hasNotifPermission = true
        }
    }

    val cookieFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = viewModel.importCookiesFromUri(uri)
                val msg = res.fold(
                    onSuccess = { it },
                    onFailure = { it.message ?: "Could not import cookies.txt" }
                )
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    // Active / queued / paused / failed items shown under "Downloading now"
    val activeQueueItems = remember(items) {
        LargePlaylistBatchPlanner.sortQueueItemsForDisplay(
            items.filter { it.status != "COMPLETED" && it.status != "CANCELLED" }
        )
    }
    val completedFiles = remember(items) {
        items.filter { it.status == "COMPLETED" }.sortedByDescending { it.updatedAtMs }
    }
    val activeCount = remember(activeQueueItems) {
        activeQueueItems.count { it.status == "DOWNLOADING" || it.status == "QUEUED" }
    }
    val waitingOrPausedCount = remember(activeQueueItems) {
        activeQueueItems.count {
            it.status == "PAUSED" || it.status == "WAITING_WIFI" || it.status == "WAITING_NETWORK" || it.status == "FAILED"
        }
    }

    LaunchedEffect(state.sharedArrivalSeq) {
        if (state.sharedArrivalSeq > 0) {
            selectedHubTab = MediaHubTab.DOWNLOAD
        }
    }

    LaunchedEffect(Unit) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val extracted = MediaPlatformDetector.extractFirstUrl(clipText)
        if (!extracted.isNullOrBlank() && MediaPlatformDetector.isValidHttpUrl(extracted)) {
            clipboardUrl = extracted
        }
    }

    // If user launched one of the Studio tools from Settings or Edit dialog
    activeStudioTool?.let { studioTool ->
        MediaStudioToolScreen(
            tool = studioTool,
            onBack = { activeStudioTool = null },
            modifier = modifier
        )
        return
    }

    if (state.showFirstRunNotice) {
        AlertDialog(
            onDismissRequest = { viewModel.acceptFirstRunNotice() },
            shape = DroidHubShapes.Hero,
            containerColor = t.card,
            title = { Text("Content Ownership Notice", style = DroidHubType.cardTitle, color = t.textPrimary) },
            text = {
                Text(
                    "Download only content you own, created, or have explicit permission to save for personal offline viewing.\n\nA2Z DroidHub complies with platform terms and copyright laws.",
                    style = DroidHubType.body,
                    color = t.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.acceptFirstRunNotice() },
                    shape = DroidHubShapes.Pill,
                    colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("I Understand")
                }
            }
        )
    }

    editingFileItem?.let { itemToEdit ->
        EditMediaFileDialog(
            item = itemToEdit,
            onRename = { newTitle ->
                viewModel.renameCompletedItem(itemToEdit.id, newTitle)
                editingFileItem = null
                scope.launch { snackbarHostState.showSnackbar("Title updated") }
            },
            onOpenStudioTool = { tool ->
                editingFileItem = null
                activeStudioTool = tool
            },
            onDismiss = { editingFileItem = null }
        )
    }

    if (showSignInWebView) {
        WebViewSignInDialog(
            initialUrl = state.urlInput.takeIf { it.startsWith("http") } ?: "https://m.youtube.com",
            onSaveCookies = { domain, cookie ->
                viewModel.saveWebViewCookies(domain, cookie)
                showSignInWebView = false
                scope.launch { snackbarHostState.showSnackbar("Cookies saved locally for $domain") }
            },
            onDismiss = { showSignInWebView = false }
        )
    }

    if (showAllPlatformsDialog) {
        AlertDialog(
            onDismissRequest = { showAllPlatformsDialog = false },
            shape = DroidHubShapes.Hero,
            containerColor = t.card,
            title = { Text("1000+ Supported Platforms", style = DroidHubType.cardTitle, color = t.textPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Powered by yt-dlp, FFmpeg & aria2c for video, audio, and image links:",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                    MediaPlatformDetector.popularPlatforms.forEach { p ->
                        Surface(
                            shape = DroidHubShapes.InnerCard,
                            color = t.cardSub,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(p.name, style = DroidHubType.itemTitle, color = t.textPrimary)
                                    Text(p.domain, style = DroidHubType.caption, color = t.textSecondary)
                                }
                                Text(p.tag, style = DroidHubType.caption, color = t.accent)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showAllPlatformsDialog = false },
                    shape = DroidHubShapes.Pill,
                    colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    if (showSettingsSheet) {
        MediaHubSettingsSheet(
            state = state,
            diag = diag,
            hasNotificationPermission = hasNotifPermission,
            activeCount = activeCount,
            waitingOrPausedCount = waitingOrPausedCount,
            onUpdateSettings = { q, a, f, p, w, subs, ultra ->
                viewModel.updateSettings(q, a, f, p, w, subs, ultra)
            },
            onToggleAskQuality = { enabled ->
                viewModel.setAskQualityBeforeDownload(enabled)
            },
            onShowQuickDownloadGuide = {
                showSettingsSheet = false
                showQuickDownloadGuide = true
            },
            onRequestNotificationPermission = ensureNotifPermissionPrompt,
            onOpenStudioTool = { tool ->
                showSettingsSheet = false
                activeStudioTool = tool
            },
            onUpdateEngine = { viewModel.updateEngineNow() },
            onRepairEngine = { viewModel.reinstallEngineNow() },
            onCleanCache = {
                val freed = viewModel.cleanupDownloadCacheNow(maxAgeMs = 0L)
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (freed > 0L) "Cleaned ${formatBytes(freed)} of temp cache" else "Temp cache is clean"
                    )
                }
            },
            onStopWorker = {
                viewModel.stopAllActiveDownloads()
                scope.launch { snackbarHostState.showSnackbar("Stopped active download worker") }
            },
            onPauseAll = {
                viewModel.pauseAllActiveDownloads()
                scope.launch { snackbarHostState.showSnackbar("Downloads placed on hold") }
            },
            onResumeAll = {
                ensureNotifPermissionPrompt()
                viewModel.retryAllWaitingOrFailed()
                scope.launch { snackbarHostState.showSnackbar("Resuming downloads") }
            },
            onClearCompleted = {
                viewModel.clearOldQueueItems()
                scope.launch { snackbarHostState.showSnackbar("Cleared finished entries") }
            },
            onOpenDownloadsFolder = { openDownloadsFolder(context) },
            onSendToTransfer = onSendToTransfer,
            onImportCookies = {
                showSettingsSheet = false
                cookieFilePicker.launch(arrayOf("text/plain", "*/*"))
            },
            onWebSignIn = {
                showSettingsSheet = false
                showSignInWebView = true
            },
            onClearCookies = {
                viewModel.signOutCookies()
                scope.launch { snackbarHostState.showSnackbar("Cleared saved cookies") }
            },
            onCopyDiagnostics = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("A2Z Diagnostics", viewModel.buildDiagnosticsReport()))
                scope.launch { snackbarHostState.showSnackbar("Diagnostics copied") }
            },
            onOpenFullDiagnostics = onOpenDiagnostics,
            onShowAllPlatforms = {
                showSettingsSheet = false
                showAllPlatformsDialog = true
            },
            onShowNotice = {
                showSettingsSheet = false
                viewModel.reopenNoticeDialog()
            },
            onDismiss = { showSettingsSheet = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("downloader_screen"),
        containerColor = t.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .imePadding()
            )
        },
        topBar = {
            Surface(color = t.background, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("downloader_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = t.textPrimary
                            )
                        }
                    } else {
                        Spacer(Modifier.padding(start = 12.dp))
                    }
                    Text(
                        text = "Media Hub",
                        style = DroidHubType.pageTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = { showSettingsSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("downloader_settings_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Media Hub Settings",
                            tint = t.textPrimary
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(t.background)
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            MediaHubTabBar(
                selectedTab = selectedHubTab,
                onSelect = { selectedHubTab = it },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )

            when (selectedHubTab) {
                MediaHubTab.DOWNLOAD -> {
                    MediaHubDownloadTab(
                        state = state,
                        activeItems = activeQueueItems,
                        progressPcts = progressPcts,
                        speedLabels = speedLabels,
                        clipboardUrl = clipboardUrl,
                        onUrlChange = viewModel::onUrlChange,
                        onClearUrl = viewModel::clearUrl,
                        onSelectMediaTab = viewModel::setTab,
                        onSubmitDownload = { singleOnly ->
                            ensureNotifPermissionPrompt()
                            viewModel.submitDownloadInput(
                                rawOverride = null,
                                singleVideoOnly = singleOnly,
                                onQueuedMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        },
                        onWaitItem = viewModel::pauseDownload,
                        onStartItem = { item ->
                            ensureNotifPermissionPrompt()
                            viewModel.retryOrResume(item)
                        },
                        onRetryItem = { item ->
                            ensureNotifPermissionPrompt()
                            viewModel.retryOrResume(item)
                        },
                        onDeleteItem = viewModel::deleteItem,
                        onOpenSettings = { showSettingsSheet = true },
                        onUpdateEngineRetry = {
                            ensureNotifPermissionPrompt()
                            viewModel.updateEngineNow(retryAfterUpdate = true)
                        }
                    )
                }

                MediaHubTab.MY_FILES -> {
                    MediaMyFilesTab(
                        completedItems = completedFiles,
                        onOpenItem = { item -> openDownloadedMedia(context, item) },
                        onShareItem = { item -> shareDownloadedMedia(context, item) },
                        onEditItem = { item -> editingFileItem = item },
                        onDeleteItem = viewModel::deleteItem,
                        onOpenDownloadTab = { selectedHubTab = MediaHubTab.DOWNLOAD }
                    )
                }
            }
        }
    }

    state.pendingQualityPreview?.let { pendingPreview ->
        QuickDownloadFloatingBackdrop(
            onDismiss = viewModel::dismissQualityPicker
        ) {
            QuickDownloadSheetContent(
                title = "Choose Quality",
                url = pendingPreview.sourceUrl,
                isLoading = false,
                loadingMessage = "",
                preview = pendingPreview,
                error = null,
                initialTab = state.activeTab,
                defaultQuality = state.defaultQuality,
                audioFormat = state.audioFormat,
                showOpenAppAction = false,
                onDismiss = viewModel::dismissQualityPicker,
                onDownload = { preview, tab, option, singleOnly ->
                    ensureNotifPermissionPrompt()
                    viewModel.confirmQualityDownload(
                        preview = preview,
                        tab = tab,
                        option = option,
                        singleVideoOnly = singleOnly,
                        onQueuedMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            )
        }
    }

    if (showQuickDownloadGuide) {
        AlertDialog(
            onDismissRequest = { showQuickDownloadGuide = false },
            shape = DroidHubShapes.Hero,
            containerColor = t.card,
            title = {
                Text(
                    "Floating Quick Download",
                    style = DroidHubType.cardTitle,
                    color = t.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Download videos, audio, or images directly over YouTube, Instagram, Chrome, X, or TikTok without leaving the app.",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                    Text("1. Tap Share in any app while watching or browsing.", style = DroidHubType.itemTitle, color = t.textPrimary)
                    Text("2. Pick \"Quick Download (Floating)\".", style = DroidHubType.itemTitle, color = t.textPrimary)
                    Text("3. Choose Video / Audio / Image quality and tap Download.", style = DroidHubType.itemTitle, color = t.textPrimary)
                    Text(
                        "The popup closes immediately and your file downloads in the background inside your shared queue and My Files.",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showQuickDownloadGuide = false },
                    shape = DroidHubShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF10B981),
                        contentColor = Color(0xFF042F2E)
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Got it")
                }
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewSignInDialog(
    initialUrl: String,
    onSaveCookies: (domain: String, cookie: String) -> Unit,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()
    var currentUrl by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DroidHubShapes.Hero,
        containerColor = t.card,
        title = {
            Text(
                "Isolated Web Sign-In",
                style = DroidHubType.cardTitle,
                color = t.textPrimary
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                Text(
                    "Sign in to save local Netscape cookies in Android Keystore (never uploaded). A secondary account is recommended.",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(8.dp))
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    url?.let { currentUrl = it }
                                }
                            }
                            loadUrl(initialUrl)
                        }
                    },
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val uri = runCatching { Uri.parse(currentUrl) }.getOrNull()
                    val host = uri?.host ?: "youtube.com"
                    val cookieStr = CookieManager.getInstance().getCookie(currentUrl).orEmpty()
                    onSaveCookies(host, cookieStr)
                },
                shape = DroidHubShapes.Pill,
                colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save Cookies")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", color = t.textSecondary)
            }
        }
    )
}
