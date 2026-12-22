package com.example.feature.downloader

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.ui.DsRadius
import com.example.core.ui.DsType
import com.example.data.local.DownloadItemDao
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class DownloaderMediaTab(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio"),
    PHOTOS("Photos")
}

data class DownloaderUiState(
    val urlInput: String = "",
    val detectedLinkType: LinkTypeInfo? = null,
    val isFetchingPreview: Boolean = false,
    val analysisStep: Int = 0, // 0 = Idle, 1 = Reading link, 2 = Finding formats, 3 = Ready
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
    // Settings inside tool
    val defaultQuality: String = "best",
    val audioFormat: String = "mp3",
    val saveFolder: String = "Downloads/A2Z-DroidHub",
    val parallelDownloads: Int = 2,
    // Playlist range state
    val playlistRangeStart: Int = 1,
    val playlistRangeEnd: Int = 1,
    // Upgraded Media Hub state
    val selectedQuickPreset: DownloadPresetSpec = DownloadPresetSpec.VIDEO_1080P,
    val retryMessages: Map<String, String> = emptyMap(),
    val tempCacheBytes: Long = 0L,
    val lastCacheCleanedLabel: String? = null
)

@HiltViewModel
class DownloaderViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: DownloaderEngine,
    private val downloadDao: DownloadItemDao,
    private val cookieStore: EncryptedCookieStore
) : ViewModel() {

    private val prefs = context.getSharedPreferences("a2z_downloader_prefs", Context.MODE_PRIVATE)
    private var parallelLimiter = Semaphore(prefs.getInt("parallel_downloads", 2).coerceIn(1, 4))
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val retryJobs = ConcurrentHashMap<String, Job>()
    private val retryAttemptMap = ConcurrentHashMap<String, Int>()
    private val speedMap = ConcurrentHashMap<String, String>()
    private val etaMap = ConcurrentHashMap<String, String>()
    private val maxPctMap = ConcurrentHashMap<String, Float>()

    private val _uiState = MutableStateFlow(
        DownloaderUiState(
            showFirstRunNotice = !prefs.getBoolean("accepted_notice", false),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            signedInDomain = if (cookieStore.hasSavedCookies()) cookieStore.savedDomain() else "",
            defaultQuality = prefs.getString("default_quality", "best") ?: "best",
            audioFormat = prefs.getString("audio_format", "mp3") ?: "mp3",
            saveFolder = prefs.getString("save_folder", "Downloads/A2Z-DroidHub") ?: "Downloads/A2Z-DroidHub",
            parallelDownloads = prefs.getInt("parallel_downloads", 2).coerceIn(1, 4)
        )
    )
    val uiState: StateFlow<DownloaderUiState> = _uiState.asStateFlow()

    val items: StateFlow<List<DownloadItemEntity>> = downloadDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val diagnostics: StateFlow<DownloaderDiagnosticsSnapshot> = engine.diagnostics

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
            refreshTempCacheBytes()
        }
        initializeEngineInBackground()
        viewModelScope.launch {
            DownloadServiceSignal.stopAllSeq.drop(1).collect {
                stopAllActiveDownloads()
            }
        }
        viewModelScope.launch {
            SharedLinkBus.events.collect { event ->
                if (event != null) {
                    val url = SharedLinkBus.consume(event.id) ?: return@collect
                    _uiState.update { it.copy(sharedArrivalSeq = it.sharedArrivalSeq + 1) }
                    onUrlChange(url)
                    fetchPreview(url)
                }
            }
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
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setSelectedQualityId(id: String) {
        _uiState.update { it.copy(selectedQualityId = id) }
    }

    fun setIncludeSubtitles(enabled: Boolean) {
        _uiState.update { it.copy(includeSubtitles = enabled) }
    }

    fun setWifiOnly(enabled: Boolean) {
        prefs.edit().putBoolean("wifi_only", enabled).apply()
        _uiState.update { it.copy(wifiOnly = enabled) }
    }

    fun updateSettings(defaultQual: String, audioFmt: String, folder: String, parallel: Int) {
        prefs.edit()
            .putString("default_quality", defaultQual)
            .putString("audio_format", audioFmt)
            .putString("save_folder", folder)
            .putInt("parallel_downloads", parallel)
            .apply()
        parallelLimiter = Semaphore(parallel)
        _uiState.update {
            it.copy(
                defaultQuality = defaultQual,
                audioFormat = audioFmt,
                saveFolder = folder,
                parallelDownloads = parallel,
                selectedQualityId = defaultQual
            )
        }
    }

    fun togglePlaylistItem(itemId: String) {
        val current = _uiState.value.preview ?: return
        val updated = current.playlistItems.map { if (it.id == itemId) it.copy(selected = !it.selected) else it }
        _uiState.update { it.copy(preview = current.copy(playlistItems = updated)) }
    }

    fun selectAllPlaylist(selectAll: Boolean) {
        val current = _uiState.value.preview ?: return
        val updated = current.playlistItems.map { it.copy(selected = selectAll) }
        _uiState.update { it.copy(preview = current.copy(playlistItems = updated)) }
    }

    fun setQuickPreset(preset: DownloadPresetSpec) {
        val tab = if (preset.mediaType == "AUDIO") DownloaderMediaTab.AUDIO else DownloaderMediaTab.VIDEO
        val preview = _uiState.value.preview
        val matchedId = when (preset) {
            DownloadPresetSpec.VIDEO_1080P -> preview?.videoOptions?.firstOrNull { it.id.contains("1080") || it.label.contains("1080") }?.id ?: "1080p"
            DownloadPresetSpec.VIDEO_720P -> preview?.videoOptions?.firstOrNull { it.id.contains("720") || it.label.contains("720") }?.id ?: "720p"
            DownloadPresetSpec.VIDEO_480P -> preview?.videoOptions?.firstOrNull { it.id.contains("480") || it.label.contains("480") }?.id ?: "480p"
            DownloadPresetSpec.AUDIO_MP3_320 -> preview?.audioOptions?.firstOrNull { it.id.contains("mp3", true) }?.id ?: "mp3"
            DownloadPresetSpec.AUDIO_M4A -> preview?.audioOptions?.firstOrNull { it.id.contains("m4a", true) }?.id ?: "m4a"
        }
        _uiState.update {
            it.copy(
                selectedQuickPreset = preset,
                activeTab = tab,
                selectedQualityId = matchedId,
                defaultQuality = if (preset.mediaType == "VIDEO") matchedId else it.defaultQuality,
                audioFormat = if (preset.mediaType == "AUDIO") preset.extension else it.audioFormat
            )
        }
    }

    fun applyPlaylistRange(startIdx: Int, endIdx: Int) {
        val current = _uiState.value.preview ?: return
        val s = startIdx.coerceIn(1, current.playlistItems.size)
        val e = endIdx.coerceIn(s, current.playlistItems.size)
        val updated = current.playlistItems.mapIndexed { idx, item ->
            val num = idx + 1
            item.copy(selected = num in s..e)
        }
        _uiState.update {
            it.copy(
                preview = current.copy(playlistItems = updated),
                playlistRangeStart = s,
                playlistRangeEnd = e
            )
        }
    }

    fun applyPlaylistRangeExpression(rawRange: String): Int {
        val current = _uiState.value.preview ?: return 0
        val picked = DownloaderRetryPolicy.parsePlaylistRange(rawRange, current.playlistItems.size).toSet()
        if (picked.isEmpty()) return 0
        val updated = current.playlistItems.mapIndexed { idx, item ->
            item.copy(selected = idx in picked)
        }
        _uiState.update {
            it.copy(
                preview = current.copy(playlistItems = updated),
                playlistRangeStart = picked.min() + 1,
                playlistRangeEnd = picked.max() + 1
            )
        }
        return picked.size
    }

    fun enqueueBatchUrls(rawText: String, preset: DownloadPresetSpec): Int {
        val urls = DownloaderRetryPolicy.extractBatchUrls(rawText)
        if (urls.isEmpty()) return 0
        val baseFolder = _uiState.value.saveFolder
        val folder = if (preset.mediaType == "AUDIO") "$baseFolder/Audio" else "$baseFolder/Video"
        val includeSubs = _uiState.value.includeSubtitles
        urls.forEachIndexed { idx, url ->
            val id = UUID.randomUUID().toString()
            val platform = MediaPlatformDetector.detectPlatform(url)
            val entity = DownloadItemEntity(
                id = id,
                sourceUrl = url,
                resolvedMediaUrl = preset.formatSelector,
                platform = platform,
                title = "$platform batch #${idx + 1}",
                thumbnailUrl = null,
                mediaType = preset.mediaType,
                qualityLabel = preset.label,
                fileName = "${platform.lowercase()}_${id.take(6)}.${preset.extension}",
                relativeFolder = folder,
                savedPath = null,
                savedUri = null,
                totalBytes = 0L,
                status = "QUEUED"
            )
            viewModelScope.launch {
                downloadDao.upsert(entity)
                startDownloadWorker(entity, preset.extension, includeSubs, useAlternateClient = false)
            }
        }
        return urls.size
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
                    engineStatus = "Updating yt-dlp engine to latest nightly build...",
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
                        fetchPreview(_uiState.value.urlInput, forceAlternateClient = false)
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

    fun fetchPreview(overrideUrl: String? = null, forceAlternateClient: Boolean = false) {
        val raw = (overrideUrl ?: _uiState.value.urlInput).trim()
        val url = MediaPlatformDetector.extractFirstUrl(raw) ?: raw
        if (!MediaPlatformDetector.isValidHttpUrl(url)) {
            val classified = ClassifiedDownloadError(
                kind = DownloaderErrorKind.PRIVATE_OR_INVALID,
                headline = "Invalid media link",
                explanation = "Paste a full http:// or https:// link from YouTube, Instagram, TikTok, or any supported site.",
                rawLog = "Invalid URL: '$raw'"
            )
            _uiState.update {
                it.copy(
                    engineError = true,
                    classifiedError = classified,
                    engineStatus = classified.headline
                )
            }
            return
        }

        val detected = MediaPlatformDetector.detectLinkType(url)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    urlInput = url,
                    detectedLinkType = detected,
                    isFetchingPreview = true,
                    analysisStep = 1,
                    engineError = false,
                    classifiedError = null,
                    engineStatus = if (forceAlternateClient) "Connecting via Alternate Mode..." else "Reading link...",
                    showSiteChangedPrompt = false,
                    preview = null
                )
            }

            delay(220)
            _uiState.update {
                it.copy(
                    analysisStep = 2,
                    engineStatus = if (forceAlternateClient) "Extracting streams via Alternate Mode..." else "Finding qualities & formats..."
                )
            }

            val res = engine.fetchPreview(
                url = url,
                forceAlternateClient = forceAlternateClient,
                onStatusUpdate = { statusMsg ->
                    _uiState.update { it.copy(engineStatus = statusMsg) }
                }
            )
            res.onSuccess { preview ->
                _uiState.update {
                    it.copy(
                        isFetchingPreview = false,
                        analysisStep = 3,
                        preview = preview,
                        engineError = false,
                        classifiedError = null,
                        engineStatus = "",
                        selectedQualityId = preview.videoOptions.firstOrNull { opt -> opt.id == it.defaultQuality }?.id
                            ?: preview.videoOptions.firstOrNull()?.id
                            ?: "best",
                        playlistRangeStart = 1,
                        playlistRangeEnd = preview.playlistItems.size
                    )
                }
            }.onFailure { err ->
                val realErr = buildRealErrorText(err)
                val classified = MediaPlatformDetector.classifyError(realErr, url)
                val siteChanged = MediaPlatformDetector.looksLikeSiteChangedError(realErr)
                _uiState.update {
                    it.copy(
                        isFetchingPreview = false,
                        analysisStep = 0,
                        engineError = true,
                        classifiedError = classified,
                        showSiteChangedPrompt = siteChanged,
                        engineStatus = classified.headline
                    )
                }
            }
        }
    }

    fun enqueueDownloadCurrentSelection() {
        val state = _uiState.value
        val preview = state.preview ?: return
        val currentTab = state.activeTab
        val option = when (currentTab) {
            DownloaderMediaTab.VIDEO -> {
                preview.videoOptions.firstOrNull { it.id == state.selectedQualityId }
                    ?: preview.videoOptions.firstOrNull()
            }
            DownloaderMediaTab.AUDIO -> {
                preview.audioOptions.firstOrNull { it.id == state.selectedQualityId }
                    ?: preview.audioOptions.firstOrNull { it.id == state.audioFormat }
                    ?: preview.audioOptions.firstOrNull()
            }
            DownloaderMediaTab.PHOTOS -> {
                preview.photoUrls.firstOrNull()?.let {
                    MediaFormatOption("photo_1", "Original Photo", it, "jpg", 0L)
                }
            }
        } ?: return
        enqueueDownload(option)
    }

    fun enqueueDownload(option: MediaFormatOption) {
        val preview = _uiState.value.preview ?: return
        val selectedItems = preview.playlistItems.filter { it.selected }.ifEmpty {
            listOf(PlaylistEntryItem(UUID.randomUUID().toString(), preview.title, preview.sourceUrl, true))
        }
        val mediaType = _uiState.value.activeTab.name
        val includeSubs = _uiState.value.includeSubtitles
        val baseFolder = _uiState.value.saveFolder
        val useAlt = preview.usedAlternateClient

        selectedItems.forEach { entry ->
            val id = UUID.randomUUID().toString()
            val folder = when (mediaType) {
                "AUDIO" -> "$baseFolder/Audio"
                "PHOTOS" -> "$baseFolder/Photos"
                else -> "$baseFolder/Video"
            }
            val entity = DownloadItemEntity(
                id = id,
                sourceUrl = entry.url,
                resolvedMediaUrl = option.formatSelector,
                platform = MediaPlatformDetector.detectPlatform(entry.url),
                title = entry.title,
                thumbnailUrl = preview.thumbnailUrl,
                mediaType = mediaType,
                qualityLabel = option.label,
                fileName = "${entry.title.take(40).replace(Regex("[^a-zA-Z0-9._ -]"), "_")}.${option.extension}",
                relativeFolder = folder,
                savedPath = null,
                savedUri = null,
                totalBytes = option.estimatedBytes,
                status = "QUEUED"
            )
            viewModelScope.launch {
                downloadDao.upsert(entity)
                startDownloadWorker(entity, option.extension, includeSubs, useAlt)
            }
        }
    }

    private fun startDownloadWorker(
        item: DownloadItemEntity,
        ext: String,
        includeSubs: Boolean,
        useAlternateClient: Boolean = false
    ) {
        val route = DownloaderRetryPolicy.resolveRetryRoute(
            wifiOnly = _uiState.value.wifiOnly,
            isOnWifi = engine.isOnWifi(),
            isOnline = isOnline()
        )
        if (route == RetryRoute.WAIT_WIFI) {
            setRetryMessage(item.id, "Waiting for Wi-Fi to resume")
            viewModelScope.launch {
                downloadDao.updateStatus(item.id, "WAITING_WIFI", "Waiting for Wi-Fi connection")
            }
            return
        }
        if (route == RetryRoute.WAIT_NETWORK) {
            setRetryMessage(item.id, "Offline — will auto-resume when back online")
            viewModelScope.launch {
                downloadDao.updateStatus(item.id, "WAITING_NETWORK", "Waiting for network")
            }
            return
        }
        retryJobs.remove(item.id)?.cancel()
        setRetryMessage(item.id, null)
        activeJobs[item.id]?.cancel()
        maxPctMap[item.id] = 0f
        val job = viewModelScope.launch(Dispatchers.IO) {
            parallelLimiter.withPermit {
                com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(true)
                try {
                    downloadDao.updateStatus(item.id, "DOWNLOADING", null)
                    DownloadForegroundService.update(context, item.title, "Starting download...", 0)
                    var lastProgressTime = System.currentTimeMillis()

                    val res = engine.downloadToMediaStore(
                        processId = item.id,
                        url = item.sourceUrl,
                        mediaType = item.mediaType,
                        formatSelector = item.resolvedMediaUrl.ifBlank { "best" },
                        extension = ext,
                        includeSubtitles = includeSubs,
                        useAlternateClient = useAlternateClient,
                        onProgress = { pct, line ->
                            val prevMax = maxPctMap[item.id] ?: 0f
                            val smoothPct = pct.coerceAtLeast(prevMax).coerceIn(0f, 99.5f)
                            maxPctMap[item.id] = smoothPct
                            val estTotal = item.totalBytes.coerceAtLeast(100L)
                            val downloaded = (estTotal * (smoothPct / 100f)).toLong()
                            parseDownloadTelemetry(item.id, line)
                            val now = System.currentTimeMillis()
                            if (now - lastProgressTime > 450 || pct >= 100f) {
                                lastProgressTime = now
                                viewModelScope.launch {
                                    downloadDao.updateProgress(item.id, downloaded, estTotal, 0L, "DOWNLOADING")
                                }
                                val spd = speedMap[item.id] ?: ""
                                val eta = etaMap[item.id] ?: ""
                                val detail = listOfNotNull(spd.takeIf { it.isNotBlank() }, eta.takeIf { it.isNotBlank() }).joinToString(" · ")
                                DownloadForegroundService.update(
                                    context,
                                    item.title,
                                    if (detail.isNotBlank()) "${smoothPct.toInt()}% · $detail" else "${smoothPct.toInt()}% downloading",
                                    smoothPct.toInt()
                                )
                            }
                        }
                    )
                    res.onSuccess { (file, uriStr) ->
                        speedMap.remove(item.id)
                        etaMap.remove(item.id)
                        maxPctMap.remove(item.id)
                        retryAttemptMap.remove(item.id)
                        setRetryMessage(item.id, null)
                        downloadDao.markCompleted(item.id, file.absolutePath, uriStr, file.length())
                        DownloadForegroundService.update(context, item.title, "Saved (${formatBytes(file.length())})", 100)
                        refreshTempCacheBytes()
                    }.onFailure { err ->
                        speedMap.remove(item.id)
                        etaMap.remove(item.id)
                        maxPctMap.remove(item.id)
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
                                setRetryMessage(item.id, "Waiting for Wi-Fi (attempt $nextAttempt/${DownloaderRetryPolicy.DEFAULT_MAX_RETRY_ATTEMPTS})")
                                downloadDao.updateStatus(item.id, "WAITING_WIFI", "Paused — waiting for Wi-Fi")
                            } else if (routeNow == RetryRoute.WAIT_NETWORK) {
                                setRetryMessage(item.id, "Offline — queued for auto-resume")
                                downloadDao.updateStatus(item.id, "WAITING_NETWORK", "Waiting for network")
                            } else {
                                val delayMs = DownloaderRetryPolicy.computeExponentialBackoffMs(nextAttempt)
                                val sec = (delayMs / 1000L).coerceAtLeast(1L)
                                val msg = "Retrying in ${sec}s ($nextAttempt/${DownloaderRetryPolicy.DEFAULT_MAX_RETRY_ATTEMPTS})"
                                setRetryMessage(item.id, msg)
                                downloadDao.updateStatus(item.id, "WAITING_NETWORK", msg)
                                retryJobs[item.id] = viewModelScope.launch(Dispatchers.IO) {
                                    delay(delayMs)
                                    retryJobs.remove(item.id)
                                    startDownloadWorker(item, ext, includeSubs, useAlternateClient)
                                }
                            }
                        } else {
                            retryAttemptMap.remove(item.id)
                            setRetryMessage(item.id, null)
                            downloadDao.updateStatus(
                                item.id,
                                if (classified.kind == DownloaderErrorKind.NETWORK) "WAITING_NETWORK" else "FAILED",
                                classified.headline
                            )
                        }
                        refreshTempCacheBytes()
                    }
                    activeJobs.remove(item.id)
                    if (activeJobs.isEmpty()) DownloadForegroundService.stop(context)
                } finally {
                    com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
                }
            }
        }
        activeJobs[item.id] = job
    }

    private fun parseDownloadTelemetry(id: String, line: String) {
        if (line.isBlank()) return
        if (line.contains(" at ") && line.contains("/s")) {
            val speedPart = line.substringAfter(" at ").substringBefore(" ETA").trim()
            if (speedPart.isNotBlank()) speedMap[id] = speedPart
        }
        if (line.contains("ETA ")) {
            val etaPart = line.substringAfter("ETA ").trim().take(8)
            if (etaPart.isNotBlank() && etaPart != "Unknown") etaMap[id] = "$etaPart left"
        }
    }

    fun getSpeed(id: String): String = speedMap[id] ?: ""
    fun getEta(id: String): String = etaMap[id] ?: ""

    fun pauseDownload(id: String) {
        retryJobs.remove(id)?.cancel()
        setRetryMessage(id, null)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        speedMap.remove(id)
        etaMap.remove(id)
        engine.cancelProcess(id)
        viewModelScope.launch { downloadDao.updateStatus(id, "PAUSED", "Paused by user") }
    }

    fun cancelDownload(id: String) {
        retryJobs.remove(id)?.cancel()
        retryAttemptMap.remove(id)
        setRetryMessage(id, null)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        speedMap.remove(id)
        etaMap.remove(id)
        maxPctMap.remove(id)
        engine.cancelProcess(id)
        viewModelScope.launch { downloadDao.updateStatus(id, "CANCELLED", "Cancelled") }
    }

    fun stopAllActiveDownloads() {
        val ids = (activeJobs.keys + retryJobs.keys).toSet()
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        speedMap.clear()
        etaMap.clear()
        maxPctMap.clear()
        ids.forEach { id ->
            engine.cancelProcess(id)
            viewModelScope.launch { downloadDao.updateStatus(id, "PAUSED", "Stopped") }
        }
        _uiState.update { it.copy(retryMessages = emptyMap()) }
        DownloadForegroundService.stop(context)
        com.example.feature.selfupdate.ActiveOperationGuard.setDownloadActive(false)
    }

    fun retryAllWaitingOrFailed() {
        viewModelScope.launch(Dispatchers.IO) {
            val targets = items.value.filter {
                it.status == "WAITING_WIFI" || it.status == "WAITING_NETWORK" || it.status == "FAILED" || it.status == "PAUSED"
            }
            targets.forEach { item ->
                retryAttemptMap.remove(item.id)
                retryOrResume(item)
            }
        }
    }

    fun retryOrResume(item: DownloadItemEntity) {
        val ext = item.fileName.substringAfterLast('.', "mp4")
        startDownloadWorker(item, ext, _uiState.value.includeSubtitles)
    }

    fun deleteItem(item: DownloadItemEntity) {
        cancelDownload(item.id)
        viewModelScope.launch(Dispatchers.IO) {
            item.savedPath?.let { runCatching { File(it).delete() } }
            downloadDao.deleteById(item.id)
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
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(networkCallback)
        }
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloaderScreen(
    onBack: (() -> Unit)? = null,
    onSendToTransfer: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DownloaderViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()

    var selectedHubTab by remember { mutableStateOf(MediaHubTab.DOWNLOAD) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardUrl by remember { mutableStateOf<String?>(null) }
    var showSignInWebView by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAllPlatformsDialog by remember { mutableStateOf(false) }
    var showBatchPasteDialog by remember { mutableStateOf(false) }

    val activeCount = items.count { it.status == "DOWNLOADING" || it.status == "QUEUED" || it.status == "WAITING_WIFI" || it.status == "WAITING_NETWORK" }
    val libraryCount = items.count { it.status == "COMPLETED" }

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

    // Automatically jump to Download tab whenever a shared link arrives via Share sheet
    LaunchedEffect(state.sharedArrivalSeq) {
        if (state.sharedArrivalSeq > 0) {
            selectedHubTab = MediaHubTab.DOWNLOAD
        }
    }

    // Silent clipboard auto-detect (inline Smart Clipboard Banner)
    LaunchedEffect(Unit) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val extracted = MediaPlatformDetector.extractFirstUrl(clipText)
        if (!extracted.isNullOrBlank() && MediaPlatformDetector.isValidHttpUrl(extracted)) {
            clipboardUrl = extracted
        }
    }

    // Apply selected DownloadPresetSpec automatically once preview arrives
    LaunchedEffect(state.preview, state.selectedQuickPreset) {
        val preview = state.preview ?: return@LaunchedEffect
        viewModel.setQuickPreset(state.selectedQuickPreset)
        if (state.selectedQuickPreset.mediaType == "AUDIO") {
            preview.audioOptions.firstOrNull {
                it.id.contains(state.selectedQuickPreset.extension, ignoreCase = true)
            }?.let { viewModel.setSelectedQualityId(it.id) }
                ?: preview.audioOptions.firstOrNull()?.let { viewModel.setSelectedQualityId(it.id) }
        }
    }

    if (showBatchPasteDialog) {
        BatchPasteLinksDialog(
            initialPreset = state.selectedQuickPreset,
            onEnqueueBatch = { raw, preset ->
                val count = viewModel.enqueueBatchUrls(raw, preset)
                showBatchPasteDialog = false
                if (count > 0) {
                    selectedHubTab = MediaHubTab.QUEUE
                    scope.launch { snackbarHostState.showSnackbar("Queued $count link${if (count == 1) "" else "s"} (${preset.shortLabel})") }
                }
                count
            },
            onDismiss = { showBatchPasteDialog = false }
        )
    }

    if (state.showFirstRunNotice) {
        AlertDialog(
            onDismissRequest = { viewModel.acceptFirstRunNotice() },
            containerColor = DlProPalette.Card,
            title = { Text("Content Ownership Notice", style = DsType.titleMedium, color = DlProPalette.TextPrimary) },
            text = {
                Text(
                    "Download only content you own, created, or have explicit permission to save for personal offline viewing.\n\nA2Z DroidHub complies with platform terms and copyright laws.",
                    style = DsType.bodyMedium,
                    color = DlProPalette.TextSecondary
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.acceptFirstRunNotice() }) { Text("I Understand") }
            }
        )
    }

    if (showSignInWebView) {
        WebViewSignInDialog(
            initialUrl = state.urlInput.takeIf { it.startsWith("http") } ?: "https://m.youtube.com",
            onSaveCookies = { domain, cookie ->
                viewModel.saveWebViewCookies(domain, cookie)
                showSignInWebView = false
                scope.launch { snackbarHostState.showSnackbar("Cookies saved securely on-device for $domain") }
            },
            onDismiss = { showSignInWebView = false }
        )
    }

    if (showSettingsDialog) {
        DownloaderSettingsDialog(
            currentQuality = state.defaultQuality,
            currentAudioFmt = state.audioFormat,
            currentFolder = state.saveFolder,
            currentParallel = state.parallelDownloads,
            wifiOnly = state.wifiOnly,
            signedInDomain = state.signedInDomain,
            onSave = { q, a, f, p, w ->
                viewModel.updateSettings(q, a, f, p)
                viewModel.setWifiOnly(w)
                showSettingsDialog = false
                scope.launch { snackbarHostState.showSnackbar("Downloader settings updated.") }
            },
            onImportCookiesFile = {
                showSettingsDialog = false
                cookieFilePicker.launch(arrayOf("text/plain", "*/*"))
            },
            onOpenSignIn = {
                showSettingsDialog = false
                showSignInWebView = true
            },
            onSignOut = {
                viewModel.signOutCookies()
                scope.launch { snackbarHostState.showSnackbar("Local cookies cleared.") }
            },
            onOpenDiagnostics = {
                showSettingsDialog = false
                onOpenDiagnostics()
            },
            onShowTerms = { viewModel.acceptFirstRunNotice() },
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showAllPlatformsDialog) {
        AlertDialog(
            onDismissRequest = { showAllPlatformsDialog = false },
            containerColor = DlProPalette.Card,
            title = { Text("1000+ Supported Platforms", style = DsType.titleMedium, color = DlProPalette.TextPrimary) },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(
                            "Powered by yt-dlp, FFmpeg & aria2c for fast video, reel, audio, and direct stream downloads:",
                            style = DsType.bodySmall,
                            color = DlProPalette.TextSecondary
                        )
                    }
                    items(
                        items = MediaPlatformDetector.popularPlatforms,
                        key = { "platform_${it.name}" }
                    ) { p ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DlProPalette.CardElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(p.name, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold, color = DlProPalette.TextPrimary)
                                    Text(p.domain, style = DsType.labelSmall, color = DlProPalette.TextSecondary)
                                }
                                Text(p.tag, style = DsType.labelSmall, color = DlProPalette.Cyan)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showAllPlatformsDialog = false }) { Text("Close") }
            }
        )
    }

    // Format actual yt-dlp version date (e.g. "2026.12") for top status chip
    val rawVer = diag.ytdlVersionName.ifBlank { diag.ytdlVersion }
    val shortVer = remember(rawVer) {
        Regex("""(20\d{2}\.\d{2})""").find(rawVer)?.groupValues?.getOrNull(1)
            ?: rawVer.take(10)
    }
    val isBusyUpdating = state.isUpdatingEngine || diag.isUpdating
    val engineBadgeText = when {
        isBusyUpdating -> "yt-dlp • Updating…"
        diag.isInitializing -> "yt-dlp • Starting…"
        state.engineError && state.classifiedError?.kind == DownloaderErrorKind.ENGINE_UPDATE_NEEDED -> "yt-dlp • Update needed"
        diag.ytdlReady && diag.needsEngineUpdate -> if (shortVer.isNotBlank()) "yt-dlp $shortVer • Update" else "yt-dlp • Update needed"
        diag.ytdlReady -> if (shortVer.isNotBlank()) "yt-dlp $shortVer • Ready" else "yt-dlp • Ready"
        else -> "yt-dlp • Standby"
    }
    val engineBadgeColor = when {
        isBusyUpdating || diag.isInitializing -> DlProPalette.Cyan
        state.classifiedError?.kind == DownloaderErrorKind.ENGINE_UPDATE_NEEDED || (diag.ytdlReady && diag.needsEngineUpdate) -> DlProPalette.Amber
        state.engineError -> DlProPalette.Rose
        else -> DlProPalette.Emerald
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("downloader_screen"),
        containerColor = DlProPalette.Bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("downloader_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = DlProPalette.TextPrimary
                            )
                        }
                    }
                },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Media Hub",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = DlProPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = engineBadgeColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, engineBadgeColor.copy(alpha = 0.36f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isBusyUpdating || diag.isInitializing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(9.dp),
                                            strokeWidth = 1.5.dp,
                                            color = engineBadgeColor
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(engineBadgeColor)
                                        )
                                    }
                                    Text(
                                        text = engineBadgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = engineBadgeColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = DlProPalette.Card,
                                border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(enabled = !isBusyUpdating) { viewModel.updateEngineNow() }
                                    .testTag("downloader_update_engine_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdateAlt,
                                        contentDescription = null,
                                        tint = DlProPalette.Indigo,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "Update",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DlProPalette.TextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier.testTag("downloader_settings_icon")
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Downloader Settings", tint = DlProPalette.TextPrimary)
                    }
                    IconButton(
                        onClick = { selectedHubTab = MediaHubTab.DOCTOR },
                        modifier = Modifier.testTag("downloader_diag_icon")
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = "Media Doctor & Diagnostics", tint = DlProPalette.TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DlProPalette.Bg
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(DlProPalette.Bg, DlProPalette.BgAlt)))
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            MediaHubTabBar(
                selectedTab = selectedHubTab,
                queueBadgeCount = activeCount,
                libraryCount = libraryCount,
                onSelect = { selectedHubTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            when (selectedHubTab) {
                MediaHubTab.DOWNLOAD -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // 1. Hero Link Input Card
                        item(key = "hero_input_card") {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = DlProPalette.Card,
                                border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(DlProPalette.Indigo.copy(alpha = 0.09f), Color.Transparent)
                                            )
                                        )
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Smart Clipboard Banner
                                    val activeClip = clipboardUrl?.takeIf {
                                        it != state.urlInput && it != dismissedClipboardUrl
                                    }
                                    AnimatedVisibility(
                                        visible = activeClip != null,
                                        enter = fadeIn(),
                                        exit = fadeOut()
                                    ) {
                                        if (activeClip != null) {
                                            SmartClipboardBanner(
                                                clipboardUrl = activeClip,
                                                onPasteAndFetch = {
                                                    viewModel.onUrlChange(activeClip)
                                                    viewModel.fetchPreview(activeClip)
                                                },
                                                onDismiss = { dismissedClipboardUrl = activeClip }
                                            )
                                        }
                                    }

                                    // URL Input Field
                                    OutlinedTextField(
                                        value = state.urlInput,
                                        onValueChange = viewModel::onUrlChange,
                                        placeholder = {
                                            Text(
                                                "Paste or share a video, reel, or audio link…",
                                                color = DlProPalette.TextSecondary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Link, contentDescription = null, tint = DlProPalette.Cyan)
                                        },
                                        trailingIcon = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (state.urlInput.isNotBlank()) {
                                                    IconButton(onClick = viewModel::clearUrl) {
                                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear URL", tint = DlProPalette.TextSecondary)
                                                    }
                                                }
                                                IconButton(onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                                    val ext = MediaPlatformDetector.extractFirstUrl(clip) ?: clip
                                                    if (ext.isNotBlank()) {
                                                        viewModel.onUrlChange(ext)
                                                        viewModel.fetchPreview(ext)
                                                    }
                                                }) {
                                                    Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste URL", tint = DlProPalette.Indigo)
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = DlProPalette.PillTrack,
                                            unfocusedContainerColor = DlProPalette.PillTrack,
                                            focusedTextColor = DlProPalette.TextPrimary,
                                            unfocusedTextColor = DlProPalette.TextPrimary,
                                            focusedBorderColor = DlProPalette.Cyan.copy(alpha = 0.7f),
                                            unfocusedBorderColor = DlProPalette.Border
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("downloader_url_input")
                                    )

                                    // Detected Link Badge + Cookies active pill
                                    if (state.detectedLinkType != null || state.signedInDomain.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            state.detectedLinkType?.let { info ->
                                                Surface(
                                                    shape = CircleShape,
                                                    color = DlProPalette.Indigo.copy(alpha = 0.18f)
                                                ) {
                                                    Text(
                                                        text = "${info.iconLetter}  ${info.badgeText}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = DlProPalette.Cyan,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                            if (state.signedInDomain.isNotBlank()) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = DlProPalette.Emerald.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = "Cookies active",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Medium,
                                                        color = DlProPalette.Emerald,
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                    )
                                                }
                                            } else if (state.detectedLinkType?.requiresAuth == true) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = DlProPalette.Amber.copy(alpha = 0.16f),
                                                    modifier = Modifier.clickable { showSettingsDialog = true }
                                                ) {
                                                    Text(
                                                        text = "Sign-in recommended",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = DlProPalette.Amber,
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // One-tap preset strip + Batch Paste trigger
                                    MediaPresetStrip(
                                        selectedPreset = state.selectedQuickPreset,
                                        onSelectPreset = viewModel::setQuickPreset,
                                        onOpenBatchPaste = { showBatchPasteDialog = true }
                                    )

                                    // Full-Width Analyze & Download CTA
                                    val canAnalyze = !state.isFetchingPreview && state.urlInput.isNotBlank()
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                if (canAnalyze) {
                                                    Brush.horizontalGradient(
                                                        listOf(DlProPalette.IndigoSolid, DlProPalette.Cyan)
                                                    )
                                                } else {
                                                    Brush.horizontalGradient(
                                                        listOf(DlProPalette.CardElevated, DlProPalette.CardElevated)
                                                    )
                                                }
                                            )
                                            .clickable(enabled = canAnalyze) { viewModel.fetchPreview() }
                                            .testTag("downloader_analyze_btn"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (state.isFetchingPreview) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Text(
                                                    text = state.engineStatus.ifBlank { "Analyzing Media…" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Download,
                                                    contentDescription = null,
                                                    tint = if (canAnalyze) Color.White else DlProPalette.TextSecondary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = "Analyze & Download",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (canAnalyze) Color.White else DlProPalette.TextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Supported Platforms Row
                        item(key = "platform_chips_row") {
                            ProPlatformChipsRow(
                                onSelectDomain = { domainUrl -> viewModel.onUrlChange(domainUrl) },
                                onShowAllPlatforms = { showAllPlatformsDialog = true }
                            )
                        }

                        // 3. Loading Skeleton Card
                        if (state.isFetchingPreview) {
                            item(key = "loading_step_card") {
                                DownloaderLoadingStepCard(step = state.analysisStep, statusText = state.engineStatus)
                            }
                        }

                        // 4. Smart Human-Readable Error Card
                        val classifiedError = state.classifiedError
                        if (state.engineError && classifiedError != null && !state.isFetchingPreview) {
                            item(key = "error_notice_card") {
                                ProErrorCard(
                                    error = classifiedError,
                                    isUpdatingEngine = state.isUpdatingEngine || diag.isUpdating,
                                    onUpdateAndRetry = { viewModel.updateEngineNow(retryAfterUpdate = true) },
                                    onTryAlternateMode = { viewModel.fetchPreview(forceAlternateClient = true) },
                                    onOpenCookies = { showSettingsDialog = true },
                                    onRetry = { viewModel.fetchPreview() }
                                )
                            }
                        }

                        // 5. Rich Media Details Preview Card
                        state.preview?.let { preview ->
                            item(key = "preview_result_card") {
                                val folderSub = when (state.activeTab) {
                                    DownloaderMediaTab.AUDIO -> "${state.saveFolder}/Audio"
                                    DownloaderMediaTab.PHOTOS -> "${state.saveFolder}/Photos"
                                    DownloaderMediaTab.VIDEO -> "${state.saveFolder}/Video"
                                }
                                ProMediaPreviewCard(
                                    preview = preview,
                                    activeTab = state.activeTab,
                                    selectedQualityId = state.selectedQualityId,
                                    includeSubtitles = state.includeSubtitles,
                                    saveFolderLabel = folderSub,
                                    onSelectTab = viewModel::setTab,
                                    onSelectQuality = viewModel::setSelectedQualityId,
                                    onToggleSubtitles = viewModel::setIncludeSubtitles,
                                    onDownloadNow = {
                                        viewModel.enqueueDownloadCurrentSelection()
                                        selectedHubTab = MediaHubTab.QUEUE
                                    },
                                    playlistSlot = if (preview.playlistItems.size > 1) {
                                        {
                                            PlaylistManagerCard(
                                                items = preview.playlistItems,
                                                rangeStart = state.playlistRangeStart,
                                                rangeEnd = state.playlistRangeEnd,
                                                onToggleItem = viewModel::togglePlaylistItem,
                                                onSelectAll = viewModel::selectAllPlaylist,
                                                onApplyRange = viewModel::applyPlaylistRange,
                                                onApplyExpression = { expr ->
                                                    val picked = viewModel.applyPlaylistRangeExpression(expr)
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(
                                                            if (picked > 0) "Selected $picked playlist item${if (picked == 1) "" else "s"}"
                                                            else "No matching items for '$expr'"
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    } else null
                                )
                            }
                        }

                        // 6. Quick Stats & Recent Downloads Strip
                        item(key = "quick_stats_recent_strip") {
                            QuickStatsAndRecentStrip(
                                items = items,
                                onOpenItem = { item -> openDownloadedMedia(context, item) },
                                onShareItem = { item -> shareDownloadedMedia(context, item) },
                                onOpenQueueTab = { selectedHubTab = MediaHubTab.QUEUE }
                            )
                        }
                    }
                }

                MediaHubTab.QUEUE -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        QueueControlBannerCard(
                            items = items,
                            retryMessages = state.retryMessages,
                            onRetryAll = {
                                viewModel.retryAllWaitingOrFailed()
                                scope.launch { snackbarHostState.showSnackbar("Retrying waiting and paused downloads") }
                            },
                            onStopAll = {
                                viewModel.stopAllActiveDownloads()
                                scope.launch { snackbarHostState.showSnackbar("Stopped active downloads") }
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            ProQueueAndHistoryTab(
                                items = items,
                                viewModel = viewModel,
                                onSendToTransfer = onSendToTransfer,
                                onOpenItem = { item -> openDownloadedMedia(context, item) },
                                onShareItem = { item -> shareDownloadedMedia(context, item) }
                            )
                        }
                    }
                }

                MediaHubTab.LIBRARY -> {
                    MediaLibraryTab(
                        items = items,
                        onOpenItem = { item -> openDownloadedMedia(context, item) },
                        onShareItem = { item -> shareDownloadedMedia(context, item) },
                        onSendToTransfer = onSendToTransfer,
                        onDeleteItem = viewModel::deleteItem,
                        onOpenDownloadTab = { selectedHubTab = MediaHubTab.DOWNLOAD },
                        onOpenStudioTab = { selectedHubTab = MediaHubTab.STUDIO }
                    )
                }

                MediaHubTab.STUDIO -> {
                    MediaStudioTab()
                }

                MediaHubTab.DOCTOR -> {
                    MediaDoctorTab(
                        diag = diag,
                        tempCacheBytes = state.tempCacheBytes,
                        lastCacheCleanedLabel = state.lastCacheCleanedLabel,
                        isBusyUpdating = isBusyUpdating,
                        activeCount = activeCount,
                        onUpdateEngine = { viewModel.updateEngineNow() },
                        onReinstallEngine = { viewModel.reinstallEngineNow() },
                        onCleanCache = {
                            val freed = viewModel.cleanupDownloadCacheNow(maxAgeMs = 0L)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (freed > 0L) "Cleaned ${formatBytes(freed)} of temp cache" else "Temp cache is already clean"
                                )
                            }
                        },
                        onStopBackgroundWorker = {
                            viewModel.stopAllActiveDownloads()
                            scope.launch { snackbarHostState.showSnackbar("Stopped background download worker") }
                        },
                        onBuildReport = viewModel::buildDiagnosticsReport,
                        onOpenFullDiagnostics = onOpenDiagnostics,
                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloaderLoadingStepCard(step: Int, statusText: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val alphaAnim by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 3.dp,
                    color = DlProPalette.Cyan
                )
                Column {
                    Text(
                        text = when (step) {
                            1 -> "Step 1 of 3 • Reading link"
                            2 -> "Step 2 of 3 • Extracting formats"
                            3 -> "Step 3 of 3 • Ready"
                            else -> "Analyzing media…"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.TextPrimary
                    )
                    Text(
                        text = statusText.ifBlank { "Resolving video metadata and available qualities…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = DlProPalette.TextSecondary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DlProPalette.CardElevated.copy(alpha = alphaAnim))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DlProPalette.CardElevated.copy(alpha = alphaAnim))
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(DlProPalette.CardElevated.copy(alpha = alphaAnim))
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistManagerCard(
    items: List<PlaylistEntryItem>,
    rangeStart: Int,
    rangeEnd: Int,
    onToggleItem: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onApplyRange: (Int, Int) -> Unit,
    onApplyExpression: (String) -> Unit = {}
) {
    var rangeFromText by remember(rangeStart) { mutableStateOf(rangeStart.toString()) }
    var rangeToText by remember(rangeEnd) { mutableStateOf(rangeEnd.toString()) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Playlist (${items.count { it.selected }}/${items.size} selected)",
                style = DsType.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DlProPalette.TextPrimary
            )
            Row {
                TextButton(onClick = { onSelectAll(true) }) { Text("All", color = DlProPalette.Cyan) }
                TextButton(onClick = { onSelectAll(false) }) { Text("None", color = DlProPalette.TextSecondary) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Range", style = DsType.bodySmall, color = DlProPalette.TextSecondary)
            OutlinedTextField(
                value = rangeFromText,
                onValueChange = { rangeFromText = it.filter { ch -> ch.isDigit() } },
                singleLine = true,
                modifier = Modifier.width(60.dp).height(50.dp)
            )
            Text("to", style = DsType.bodySmall, color = DlProPalette.TextSecondary)
            OutlinedTextField(
                value = rangeToText,
                onValueChange = { rangeToText = it.filter { ch -> ch.isDigit() } },
                singleLine = true,
                modifier = Modifier.width(60.dp).height(50.dp)
            )
            FilledTonalButton(
                onClick = {
                    val s = rangeFromText.toIntOrNull() ?: 1
                    val e = rangeToText.toIntOrNull() ?: items.size
                    onApplyRange(s, e)
                }
            ) {
                Text("Apply")
            }
        }

        PlaylistRangeExpressionBar(
            totalItems = items.size,
            onApplyExpression = onApplyExpression
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(DsRadius.shapeSm)
                .background(DlProPalette.PillTrack)
                .padding(8.dp)
        ) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(items, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleItem(entry.id) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = entry.selected,
                            onCheckedChange = { onToggleItem(entry.id) }
                        )
                        Text(
                            text = entry.title,
                            style = DsType.bodySmall,
                            color = DlProPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloaderSettingsDialog(
    currentQuality: String,
    currentAudioFmt: String,
    currentFolder: String,
    currentParallel: Int,
    wifiOnly: Boolean,
    signedInDomain: String,
    onSave: (quality: String, audioFmt: String, folder: String, parallel: Int, wifiOnly: Boolean) -> Unit,
    onImportCookiesFile: () -> Unit,
    onOpenSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onShowTerms: () -> Unit,
    onDismiss: () -> Unit
) {
    var quality by remember { mutableStateOf(currentQuality) }
    var audioFmt by remember { mutableStateOf(currentAudioFmt) }
    var folder by remember { mutableStateOf(currentFolder) }
    var parallel by remember { mutableIntStateOf(currentParallel) }
    var wifiOnlyState by remember { mutableStateOf(wifiOnly) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DlProPalette.Card,
        title = {
            Text(
                "Downloader Settings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = DlProPalette.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Default Video Quality", style = MaterialTheme.typography.labelMedium, color = DlProPalette.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("best" to "Best", "1080p" to "1080p", "720p" to "720p", "480p" to "480p").forEach { (id, label) ->
                        FilterChip(
                            selected = quality == id,
                            onClick = { quality = id },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Default Audio Format", style = MaterialTheme.typography.labelMedium, color = DlProPalette.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("mp3", "m4a", "opus").forEach { fmt ->
                        FilterChip(
                            selected = audioFmt == fmt,
                            onClick = { audioFmt = fmt },
                            label = { Text(fmt.uppercase()) }
                        )
                    }
                }

                Text("Parallel Downloads ($parallel simultaneously)", style = MaterialTheme.typography.labelMedium, color = DlProPalette.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..4).forEach { num ->
                        FilterChip(
                            selected = parallel == num,
                            onClick = { parallel = num },
                            label = { Text("$num") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Wi-Fi only downloads", style = MaterialTheme.typography.bodySmall, color = DlProPalette.TextPrimary)
                    Switch(checked = wifiOnlyState, onCheckedChange = { wifiOnlyState = it })
                }

                HorizontalDivider(color = DlProPalette.Border)

                // Optional Cookies Section (Import cookies.txt OR Isolated WebView Sign-In)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "YouTube / Site Cookies (Optional)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.TextPrimary
                    )
                    Text(
                        text = if (signedInDomain.isNotBlank()) {
                            "Active local cookies: $signedInDomain"
                        } else {
                            "Helps with YouTube verification prompts or private stories. Cookies stay encrypted on-device (never uploaded). Using a secondary account is recommended."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (signedInDomain.isNotBlank()) DlProPalette.Emerald else DlProPalette.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onImportCookiesFile,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_import_cookies_btn")
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("cookies.txt", color = DlProPalette.Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenSignIn,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_webview_signin_btn")
                        ) {
                            Icon(Icons.Rounded.Login, contentDescription = null, tint = DlProPalette.Indigo, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Web Sign-In", color = DlProPalette.Indigo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (signedInDomain.isNotBlank()) {
                        TextButton(
                            onClick = onSignOut,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Clear Saved Cookies", color = DlProPalette.Rose)
                        }
                    }
                }

                HorizontalDivider(color = DlProPalette.Border)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        border = BorderStroke(1.dp, DlProPalette.Border),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Diagnostics", color = DlProPalette.TextPrimary)
                    }
                    OutlinedButton(
                        onClick = onShowTerms,
                        border = BorderStroke(1.dp, DlProPalette.Border),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Notice", color = DlProPalette.TextPrimary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(quality, audioFmt, folder, parallel, wifiOnlyState) },
                colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = DlProPalette.TextSecondary) }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewSignInDialog(
    initialUrl: String,
    onSaveCookies: (domain: String, cookie: String) -> Unit,
    onDismiss: () -> Unit
) {
    var currentUrl by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DlProPalette.Card,
        title = {
            Text(
                "Isolated Web Sign-In",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = DlProPalette.TextPrimary
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                Text(
                    "Sign in to save local Netscape cookies in Android Keystore (never uploaded). A secondary account is recommended.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DlProPalette.TextSecondary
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
                colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White)
            ) {
                Text("Save Cookies")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = DlProPalette.TextSecondary) }
        }
    )
}
