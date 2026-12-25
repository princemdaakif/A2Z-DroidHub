package com.example.feature.downloader

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.network.ActionIdempotencyGuard
import com.example.core.ui.DsRadius
import com.example.core.ui.DsType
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
import kotlinx.coroutines.withTimeout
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
    val parallelDownloads: Int = 4,
    val ultraSpeedMode: Boolean = true,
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
    private val initialUltraSpeed = prefs.getBoolean("ultra_speed_mode", true)
    private val initialParallel: Int = run {
        val migrated = prefs.getBoolean("speed_upgraded_v3", false)
        val saved = prefs.getInt("parallel_downloads", if (initialUltraSpeed) 6 else 2)
        if (!migrated && initialUltraSpeed && saved < 6) {
            prefs.edit().putBoolean("speed_upgraded_v3", true).putInt("parallel_downloads", 6).apply()
            6
        } else {
            if (!migrated) prefs.edit().putBoolean("speed_upgraded_v3", true).apply()
            saved.coerceIn(1, 8)
        }
    }

    @Volatile
    private var parallelLimiter = Semaphore(initialParallel)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pendingWorkerIds = ConcurrentHashMap.newKeySet<String>()
    private val retryJobs = ConcurrentHashMap<String, Job>()
    private val retryAttemptMap = ConcurrentHashMap<String, Int>()
    private val speedMap = ConcurrentHashMap<String, String>()
    private val speedBytesMap = ConcurrentHashMap<String, Long>()
    private val liveTotalBytesMap = ConcurrentHashMap<String, Long>()
    private val etaMap = ConcurrentHashMap<String, String>()
    private val maxPctMap = ConcurrentHashMap<String, Float>()
    @Volatile
    private var lastBatchNotifMs = 0L

    private val _progressPcts = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progressPcts: StateFlow<Map<String, Float>> = _progressPcts.asStateFlow()

    private val _totalSpeedLabel = MutableStateFlow("")
    val totalSpeedLabel: StateFlow<String> = _totalSpeedLabel.asStateFlow()

    private val _uiState = MutableStateFlow(
        DownloaderUiState(
            showFirstRunNotice = !prefs.getBoolean("accepted_notice", false),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            signedInDomain = if (cookieStore.hasSavedCookies()) cookieStore.savedDomain() else "",
            defaultQuality = prefs.getString("default_quality", "best") ?: "best",
            audioFormat = prefs.getString("audio_format", "mp3") ?: "mp3",
            saveFolder = prefs.getString("save_folder", "Downloads/A2Z-DroidHub") ?: "Downloads/A2Z-DroidHub",
            parallelDownloads = initialParallel,
            ultraSpeedMode = initialUltraSpeed
        )
    )
    val uiState: StateFlow<DownloaderUiState> = _uiState.asStateFlow()

    val items: StateFlow<List<DownloadItemEntity>> = downloadDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val diagnostics: StateFlow<DownloaderDiagnosticsSnapshot> = engine.diagnostics

    fun getProgressPct(id: String): Float? = _progressPcts.value[id]

    private fun updateItemProgressPct(id: String, pct: Float?) {
        _progressPcts.update { current ->
            val next = current.toMutableMap()
            if (pct == null) next.remove(id) else next[id] = pct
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
        val state = _uiState.value
        val preview = state.preview
        val autoQuality = when (tab) {
            DownloaderMediaTab.VIDEO -> preview?.videoOptions?.firstOrNull { it.id == state.selectedQualityId }?.id
                ?: preview?.videoOptions?.firstOrNull { it.id == state.defaultQuality }?.id
                ?: preview?.videoOptions?.firstOrNull()?.id
                ?: "best"
            DownloaderMediaTab.AUDIO -> preview?.audioOptions?.firstOrNull { it.id == state.selectedQualityId }?.id
                ?: preview?.audioOptions?.firstOrNull { it.id == state.audioFormat }?.id
                ?: preview?.audioOptions?.firstOrNull()?.id
                ?: "mp3"
            DownloaderMediaTab.PHOTOS -> if (preview?.isPlaylist == true && preview.playlistItems.size > 1) {
                "photo_each"
            } else {
                "photo_0"
            }
        }
        _uiState.update { it.copy(activeTab = tab, selectedQualityId = autoQuality) }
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
        val clamped = parallel.coerceIn(1, 8)
        prefs.edit()
            .putString("default_quality", defaultQual)
            .putString("audio_format", audioFmt)
            .putString("save_folder", folder)
            .putInt("parallel_downloads", clamped)
            .putBoolean("speed_upgraded_v3", true)
            .apply()
        parallelLimiter = Semaphore(clamped)
        _uiState.update {
            it.copy(
                defaultQuality = defaultQual,
                audioFormat = audioFmt,
                saveFolder = folder,
                parallelDownloads = clamped,
                selectedQualityId = defaultQual
            )
        }
    }

    fun toggleUltraSpeedMode(enabled: Boolean) {
        val nextParallel = if (enabled) {
            maxOf(_uiState.value.parallelDownloads, 6).coerceIn(1, 8)
        } else {
            2
        }
        prefs.edit()
            .putBoolean("ultra_speed_mode", enabled)
            .putInt("parallel_downloads", nextParallel)
            .putBoolean("speed_upgraded_v3", true)
            .apply()
        parallelLimiter = Semaphore(nextParallel)
        _uiState.update {
            it.copy(
                ultraSpeedMode = enabled,
                parallelDownloads = nextParallel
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

    fun applyPlaylistQuickPreset(firstN: Int?) {
        val current = _uiState.value.preview ?: return
        val updated = LargePlaylistBatchPlanner.applyQuickSelection(current.playlistItems, firstN)
        val selectedIndices = updated.mapIndexedNotNull { i, item -> if (item.selected) i + 1 else null }
        _uiState.update {
            it.copy(
                preview = current.copy(playlistItems = updated),
                playlistRangeStart = selectedIndices.firstOrNull() ?: 1,
                playlistRangeEnd = selectedIndices.lastOrNull() ?: 1
            )
        }
    }

    fun switchPlaylistMode(singleVideoOnly: Boolean) {
        val state = _uiState.value
        val preview = state.preview
        val targetUrl = if (singleVideoOnly) {
            preview?.singleVideoFallbackUrl?.takeIf { it.isNotBlank() } ?: state.urlInput
        } else {
            preview?.singleVideoFallbackUrl?.takeIf { PlaylistUrlNormalizer.isPlaylistOrChannelUrl(it) }
                ?: state.urlInput
        }
        if (targetUrl.isNotBlank()) {
            fetchPreview(overrideUrl = targetUrl, forceAlternateClient = false, singleVideoOnly = singleVideoOnly)
        }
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
        if (!ActionIdempotencyGuard.tryAcquire("dl_batch:${rawText.trim().hashCode()}:${preset.id}", cooldownMs = 2_000L)) {
            return 0
        }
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

    fun fetchPreview(
        overrideUrl: String? = null,
        forceAlternateClient: Boolean = false,
        singleVideoOnly: Boolean = false
    ) {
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

        val guardKey = "dl_preview:$url:$forceAlternateClient:$singleVideoOnly"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_500L)) return

        val detected = MediaPlatformDetector.detectLinkType(url)
        val isPl = !singleVideoOnly && PlaylistUrlNormalizer.isPlaylistOrChannelUrl(url)
        viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        urlInput = url,
                        detectedLinkType = detected,
                        isFetchingPreview = true,
                        analysisStep = 1,
                        engineError = false,
                        classifiedError = null,
                        engineStatus = when {
                            forceAlternateClient -> "Connecting via Alternate Mode..."
                            isPl -> "Reading playlist link..."
                            else -> "Reading link..."
                        },
                        showSiteChangedPrompt = false,
                        preview = null
                    )
                }

                delay(180)
                _uiState.update {
                    it.copy(
                        analysisStep = 2,
                        engineStatus = when {
                            forceAlternateClient -> "Extracting streams via Alternate Mode..."
                            isPl -> "Loading playlist videos, audio & cover art..."
                            else -> "Finding qualities & formats..."
                        }
                    )
                }

                val res = try {
                    withTimeout(30_000L) {
                        engine.fetchPreview(
                            url = url,
                            forceAlternateClient = forceAlternateClient,
                            singleVideoOnly = singleVideoOnly,
                            onStatusUpdate = { statusMsg ->
                                _uiState.update { it.copy(engineStatus = statusMsg) }
                            }
                        )
                    }
                } catch (_: TimeoutCancellationException) {
                    Result.failure(java.net.SocketTimeoutException("Request timed out after 30 seconds"))
                }
                res.onSuccess { preview ->
                    _uiState.update { cur ->
                        val resolvedQualityId = when (cur.activeTab) {
                            DownloaderMediaTab.AUDIO -> preview.audioOptions.firstOrNull { it.id == cur.audioFormat }?.id
                                ?: preview.audioOptions.firstOrNull()?.id ?: "mp3"
                            DownloaderMediaTab.PHOTOS -> if (preview.isPlaylist && preview.playlistItems.size > 1) "photo_each" else "photo_0"
                            DownloaderMediaTab.VIDEO -> preview.videoOptions.firstOrNull { opt -> opt.id == cur.defaultQuality }?.id
                                ?: preview.videoOptions.firstOrNull()?.id ?: "best"
                        }
                        cur.copy(
                            isFetchingPreview = false,
                            analysisStep = 3,
                            preview = preview,
                            engineError = false,
                            classifiedError = null,
                            engineStatus = "",
                            selectedQualityId = resolvedQualityId,
                            playlistRangeStart = 1,
                            playlistRangeEnd = preview.playlistItems.size
                        )
                    }
                }.onFailure { err ->
                    val realErr = buildRealErrorText(err)
                    val isTimeout = err is java.net.SocketTimeoutException || realErr.contains("timed out", ignoreCase = true)
                    val classified = if (isTimeout) {
                        ClassifiedDownloadError(
                            kind = DownloaderErrorKind.NETWORK,
                            headline = "Request timed out",
                            explanation = "Analyzing this link took longer than 30 seconds. Check your connection and tap Retry.",
                            rawLog = realErr
                        )
                    } else {
                        MediaPlatformDetector.classifyError(realErr, url)
                    }
                    val siteChanged = !isTimeout && MediaPlatformDetector.looksLikeSiteChangedError(realErr)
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
            } finally {
                ActionIdempotencyGuard.release(guardKey)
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
                val photoOptions = buildList {
                    if (preview.isPlaylist && preview.playlistItems.size > 1) {
                        add(MediaFormatOption("photo_each", "Each Video Cover", preview.thumbnailUrl, "jpg", 180_000L))
                    }
                    preview.photoUrls.forEachIndexed { idx, photoUrl ->
                        add(MediaFormatOption("photo_$idx", "Cover Photo", photoUrl, "jpg", 180_000L))
                    }
                }
                photoOptions.firstOrNull { it.id == state.selectedQualityId }
                    ?: photoOptions.firstOrNull()
                    ?: MediaFormatOption("photo_each", "Cover Photo", preview.thumbnailUrl, "jpg", 180_000L)
            }
        } ?: return
        enqueueDownload(option)
    }

    fun enqueueDownload(option: MediaFormatOption) {
        val preview = _uiState.value.preview ?: return
        val guardKey = "dl_enqueue:${preview.sourceUrl}:${option.id}:${_uiState.value.activeTab.name}"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_800L)) return
        val selectedItems = preview.playlistItems.filter { it.selected }.ifEmpty {
            listOf(PlaylistEntryItem(UUID.randomUUID().toString(), preview.title, preview.sourceUrl, true, 1, preview.durationSec, preview.thumbnailUrl, preview.uploader))
        }
        val mediaType = _uiState.value.activeTab.name
        val includeSubs = _uiState.value.includeSubtitles
        val baseFolder = _uiState.value.saveFolder
        val useAlt = preview.usedAlternateClient
        val folder = when (mediaType) {
            "AUDIO" -> "$baseFolder/Audio"
            "PHOTOS" -> "$baseFolder/Photos"
            else -> "$baseFolder/Video"
        }
        val baseTime = System.currentTimeMillis()
        val entities = selectedItems.mapIndexed { idx, entry ->
            val id = UUID.randomUUID().toString()
            val entryThumb = entry.thumbnailUrl.ifBlank { preview.thumbnailUrl }
            val resolvedMediaSelector = if (mediaType == "PHOTOS") {
                if (option.id == "photo_each" || preview.isPlaylist) {
                    entryThumb.ifBlank { option.formatSelector }
                } else {
                    option.formatSelector.ifBlank { entryThumb }
                }
            } else {
                option.formatSelector
            }
            val safeExt = if (mediaType == "PHOTOS") "jpg" else option.extension
            val titleWithIndex = if (selectedItems.size > 1 && entry.index > 0) {
                "${entry.index}. ${entry.title}"
            } else {
                entry.title
            }
            DownloadItemEntity(
                id = id,
                sourceUrl = entry.url,
                resolvedMediaUrl = resolvedMediaSelector,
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

        viewModelScope.launch(Dispatchers.IO) {
            downloadDao.upsertAll(entities)
            entities.firstOrNull()?.let { first ->
                DownloadForegroundService.update(
                    context,
                    if (entities.size > 1) "Starting ${entities.size} Downloads" else "Starting Download",
                    first.title,
                    0
                )
            }
            entities.forEach { entity ->
                val ext = if (mediaType == "PHOTOS") "jpg" else option.extension
                startDownloadWorker(entity, ext, includeSubs, useAlt)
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
        pendingWorkerIds.add(item.id)
        maxPctMap[item.id] = 0f
        updateItemProgressPct(item.id, 0f)
        if (pendingWorkerIds.size <= 1) {
            DownloadForegroundService.update(
                context,
                "Starting Download",
                item.title,
                0
            )
        }
        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                parallelLimiter.withPermit {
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
                        onProgress = { pct, line ->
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
                                val downloaded = if (knownTotal > 0L) (knownTotal * (smoothPct / 100f)).toLong() else 0L
                                val spdBytes = speedBytesMap[item.id] ?: 0L
                                viewModelScope.launch {
                                    downloadDao.updateProgress(item.id, downloaded, knownTotal, spdBytes, "DOWNLOADING")
                                }
                                refreshBatchNotification(currentTitle = item.title, currentPct = smoothPct.toInt())
                            }
                        }
                    )
                    res.onSuccess { (file, uriStr) ->
                        speedMap.remove(item.id)
                        speedBytesMap.remove(item.id)
                        liveTotalBytesMap.remove(item.id)
                        etaMap.remove(item.id)
                        maxPctMap.remove(item.id)
                        updateItemProgressPct(item.id, null)
                        retryAttemptMap.remove(item.id)
                        setRetryMessage(item.id, null)
                        recomputeTotalSpeedLabel()
                        downloadDao.markCompleted(item.id, file.absolutePath, uriStr, file.length())
                        refreshBatchNotification(currentTitle = item.title, currentPct = 100)
                        refreshTempCacheBytes()
                    }.onFailure { err ->
                        speedMap.remove(item.id)
                        speedBytesMap.remove(item.id)
                        liveTotalBytesMap.remove(item.id)
                        etaMap.remove(item.id)
                        maxPctMap.remove(item.id)
                        updateItemProgressPct(item.id, null)
                        recomputeTotalSpeedLabel()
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
                        } else if (DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(classified.kind, attemptsDone)) {
                            retryAttemptMap[item.id] = attemptsDone + 1
                            val healMsg = "Auto-fixing stream via alternate client..."
                            setRetryMessage(item.id, healMsg)
                            downloadDao.updateStatus(item.id, "WAITING_NETWORK", healMsg)
                            retryJobs[item.id] = viewModelScope.launch(Dispatchers.IO) {
                                delay(1_500L)
                                retryJobs.remove(item.id)
                                startDownloadWorker(item, ext, includeSubs, useAlternateClient = true)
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
                    val doneCount = allItems.count { it.status == "COMPLETED" }
                    if (doneCount > 0) {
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
        if (line.isBlank()) return
        if (line.startsWith("[auto-fix]", ignoreCase = true)) {
            speedMap[id] = line.removePrefix("[auto-fix]").trim().ifBlank { "Auto-fixing..." }
            return
        }
        val sample = DownloaderSpeedParser.parseProgressLine(line, fallbackPercent)
        if (sample.speedLabel.isNotBlank()) {
            speedMap[id] = sample.speedLabel
        }
        if (sample.speedBytesPerSec > 0L) {
            speedBytesMap[id] = sample.speedBytesPerSec
            recomputeTotalSpeedLabel()
        }
        if (sample.etaLabel.isNotBlank()) {
            etaMap[id] = sample.etaLabel
        }
        if (sample.totalBytes > 0L) {
            liveTotalBytesMap[id] = sample.totalBytes
        }
    }

    fun getSpeed(id: String): String = speedMap[id] ?: ""
    fun getEta(id: String): String = etaMap[id] ?: ""

    fun pauseDownload(id: String) {
        retryJobs.remove(id)?.cancel()
        setRetryMessage(id, null)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        pendingWorkerIds.remove(id)
        speedMap.remove(id)
        speedBytesMap.remove(id)
        etaMap.remove(id)
        recomputeTotalSpeedLabel()
        engine.cancelProcess(id)
        viewModelScope.launch { downloadDao.updateStatus(id, "PAUSED", "Paused by user") }
    }

    fun pauseAllActiveDownloads() {
        val ids = (activeJobs.keys + retryJobs.keys + pendingWorkerIds).toSet()
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        pendingWorkerIds.clear()
        speedMap.clear()
        speedBytesMap.clear()
        liveTotalBytesMap.clear()
        etaMap.clear()
        _totalSpeedLabel.value = ""
        ids.forEach { id ->
            engine.cancelProcess(id)
            viewModelScope.launch { downloadDao.updateStatus(id, "PAUSED", "Paused by user") }
        }
        val queuedOnly = items.value.filter { it.status == "QUEUED" && it.id !in ids }
        viewModelScope.launch(Dispatchers.IO) {
            queuedOnly.forEach { downloadDao.updateStatus(it.id, "PAUSED", "Paused by user") }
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
        liveTotalBytesMap.remove(id)
        etaMap.remove(id)
        maxPctMap.remove(id)
        updateItemProgressPct(id, null)
        recomputeTotalSpeedLabel()
        engine.cancelProcess(id)
        viewModelScope.launch { downloadDao.updateStatus(id, "CANCELLED", "Cancelled") }
    }

    fun stopAllActiveDownloads() {
        val ids = (activeJobs.keys + retryJobs.keys + pendingWorkerIds).toSet()
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        pendingWorkerIds.clear()
        speedMap.clear()
        speedBytesMap.clear()
        liveTotalBytesMap.clear()
        etaMap.clear()
        maxPctMap.clear()
        _totalSpeedLabel.value = ""
        _progressPcts.value = emptyMap()
        ids.forEach { id ->
            engine.cancelProcess(id)
            viewModelScope.launch { downloadDao.updateStatus(id, "PAUSED", "Stopped") }
        }
        val queuedOnly = items.value.filter { it.status == "QUEUED" && it.id !in ids }
        viewModelScope.launch(Dispatchers.IO) {
            queuedOnly.forEach { downloadDao.updateStatus(it.id, "PAUSED", "Stopped") }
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
                val ext = item.fileName.substringAfterLast('.', if (item.mediaType == "PHOTOS") "jpg" else "mp4")
                startDownloadWorker(
                    item = item,
                    ext = ext,
                    includeSubs = _uiState.value.includeSubtitles,
                    useAlternateClient = (item.status == "FAILED")
                )
            }
        }
    }

    fun retryOrResume(item: DownloadItemEntity) {
        val ext = item.fileName.substringAfterLast('.', if (item.mediaType == "PHOTOS") "jpg" else "mp4")
        startDownloadWorker(item, ext, _uiState.value.includeSubtitles, useAlternateClient = (item.status == "FAILED"))
    }

    fun retryWithAlternateClient(item: DownloadItemEntity) {
        val ext = item.fileName.substringAfterLast('.', if (item.mediaType == "PHOTOS") "jpg" else "mp4")
        startDownloadWorker(item, ext, _uiState.value.includeSubtitles, useAlternateClient = true)
    }

    fun clearOldQueueItems() {
        viewModelScope.launch(Dispatchers.IO) {
            downloadDao.clearStoppedAndDone()
        }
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
    val progressPcts by viewModel.progressPcts.collectAsStateWithLifecycle()
    val totalSpeedLabel by viewModel.totalSpeedLabel.collectAsStateWithLifecycle()

    var selectedHubTab by remember { mutableStateOf(MediaHubTab.DOWNLOAD) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardUrl by remember { mutableStateOf<String?>(null) }
    var showSignInWebView by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAllPlatformsDialog by remember { mutableStateOf(false) }
    var showBatchPasteDialog by remember { mutableStateOf(false) }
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
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!runtimeOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        } else if (!DownloadForegroundService.hasNotificationPermission(context)) {
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        } else {
            hasNotifPermission = true
        }
    }

    val batchSummary = remember(items, progressPcts) {
        LargePlaylistBatchPlanner.computeBatchSummary(items, progressPcts)
    }
    val activeCount = batchSummary.downloadingCount + batchSummary.queuedCount + batchSummary.waitingCount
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

    // Only apply quick preset automatically when a brand-new URL preview loads (not when toggling playlist items or tabs)
    var lastAppliedPreviewKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.preview?.sourceUrl, state.preview?.isPlaylist) {
        val preview = state.preview ?: return@LaunchedEffect
        val previewKey = "${preview.sourceUrl}|${preview.isPlaylist}"
        if (lastAppliedPreviewKey != previewKey) {
            lastAppliedPreviewKey = previewKey
            viewModel.setQuickPreset(state.selectedQuickPreset)
        }
    }

    if (showBatchPasteDialog) {
        BatchPasteLinksDialog(
            initialPreset = state.selectedQuickPreset,
            onEnqueueBatch = { raw, preset ->
                ensureNotifPermissionPrompt()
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
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Powered by yt-dlp, FFmpeg & aria2c for fast video, reel, audio, and direct stream downloads:",
                        style = DsType.bodySmall,
                        color = DlProPalette.TextSecondary
                    )
                    MediaPlatformDetector.popularPlatforms.forEach { p ->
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

                        // Sticky live animated queue bar when playlist/batch downloads are running
                        if (batchSummary.hasActiveWork) {
                            item(key = "sticky_live_queue_banner") {
                                StickyLiveQueueBanner(
                                    summary = batchSummary,
                                    onOpenQueue = { selectedHubTab = MediaHubTab.QUEUE }
                                )
                            }
                        }

                        // 2. Supported Platforms Row (collapsed once a link preview or fetch is active for a cleaner view)
                        if (state.preview == null && !state.isFetchingPreview) {
                            item(key = "platform_chips_row") {
                                ProPlatformChipsRow(
                                    onSelectDomain = { domainUrl -> viewModel.onUrlChange(domainUrl) },
                                    onShowAllPlatforms = { showAllPlatformsDialog = true }
                                )
                            }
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

                        // 5. Rich Media Details Preview Card (Single Video OR Full YouTube Playlist)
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
                                        ensureNotifPermissionPrompt()
                                        viewModel.enqueueDownloadCurrentSelection()
                                        selectedHubTab = MediaHubTab.QUEUE
                                    },
                                    onSwitchPlaylistMode = { singleOnly ->
                                        viewModel.switchPlaylistMode(singleOnly)
                                    },
                                    playlistSlot = if (preview.playlistItems.size > 1) {
                                        {
                                            PlaylistManagerCard(
                                                items = preview.playlistItems,
                                                skippedUnavailableCount = preview.skippedUnavailableCount,
                                                rangeStart = state.playlistRangeStart,
                                                rangeEnd = state.playlistRangeEnd,
                                                onToggleItem = viewModel::togglePlaylistItem,
                                                onSelectAll = viewModel::selectAllPlaylist,
                                                onQuickPreset = viewModel::applyPlaylistQuickPreset,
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
                            progressPctOverrides = progressPcts,
                            totalSpeedLabel = totalSpeedLabel,
                            ultraSpeedEnabled = state.ultraSpeedMode,
                            hasNotificationPermission = hasNotifPermission,
                            onToggleUltraSpeed = { enabled ->
                                viewModel.toggleUltraSpeedMode(enabled)
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (enabled) "Fast mode enabled (6 parallel streams)"
                                        else "Switched to Standard download speed"
                                    )
                                }
                            },
                            onRequestNotificationPermission = ensureNotifPermissionPrompt,
                            onPauseAll = {
                                viewModel.pauseAllActiveDownloads()
                                scope.launch { snackbarHostState.showSnackbar("Paused active downloads") }
                            },
                            onRetryAll = {
                                ensureNotifPermissionPrompt()
                                viewModel.retryAllWaitingOrFailed()
                                scope.launch { snackbarHostState.showSnackbar("Resuming downloads") }
                            },
                            onStopAll = {
                                viewModel.stopAllActiveDownloads()
                                scope.launch { snackbarHostState.showSnackbar("Stopped active downloads") }
                            },
                            onClearOld = {
                                viewModel.clearOldQueueItems()
                                scope.launch { snackbarHostState.showSnackbar("Cleared finished & stopped items") }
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
    skippedUnavailableCount: Int = 0,
    rangeStart: Int,
    rangeEnd: Int,
    onToggleItem: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onQuickPreset: (Int?) -> Unit = {},
    onApplyRange: (Int, Int) -> Unit,
    onApplyExpression: (String) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedQuery = ""
        } else {
            delay(400L)
            debouncedQuery = searchQuery
        }
    }
    var showAdvancedRange by remember { mutableStateOf(false) }
    var rangeFromText by remember(rangeStart) { mutableStateOf(rangeStart.toString()) }
    var rangeToText by remember(rangeEnd) { mutableStateOf(rangeEnd.toString()) }

    val selectedCount = remember(items) { items.count { it.selected } }
    val filteredItems = remember(items, debouncedQuery) {
        LargePlaylistBatchPlanner.filterEntries(items, debouncedQuery)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist_manager_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Playlist ($selectedCount / ${items.size} selected)",
                    style = DsType.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = DlProPalette.TextPrimary
                )
                if (skippedUnavailableCount > 0) {
                    Text(
                        "$skippedUnavailableCount private or deleted entries filtered cleanly",
                        style = MaterialTheme.typography.labelSmall,
                        color = DlProPalette.Amber
                    )
                }
            }
            TextButton(
                onClick = { showAdvancedRange = !showAdvancedRange },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = "Toggle custom range", tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (showAdvancedRange) "Hide Range" else "Custom", color = DlProPalette.Cyan)
            }
        }

        // One-tap batch quick presets for large playlists
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val quickPills = buildList {
                add("All (${items.size})" to { onQuickPreset(null) })
                if (items.size > 10) add("First 10" to { onQuickPreset(10) })
                if (items.size > 25) add("First 25" to { onQuickPreset(25) })
                if (items.size > 50) add("First 50" to { onQuickPreset(50) })
                add("None" to { onSelectAll(false) })
            }
            quickPills.forEach { (label, action) ->
                Surface(
                    shape = CircleShape,
                    color = DlProPalette.PillTrack,
                    border = BorderStroke(1.dp, DlProPalette.Border),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable { action() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = DlProPalette.Cyan,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        // Live search inside playlist (essential for 50–500 item playlists)
        if (items.size > 8) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        "Search ${items.size} items by title or #...",
                        color = DlProPalette.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = DlProPalette.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DlProPalette.PillTrack,
                    unfocusedContainerColor = DlProPalette.PillTrack,
                    focusedTextColor = DlProPalette.TextPrimary,
                    unfocusedTextColor = DlProPalette.TextPrimary,
                    focusedBorderColor = DlProPalette.Cyan,
                    unfocusedBorderColor = DlProPalette.Border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist_search_input")
            )
        }

        if (showAdvancedRange) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        modifier = Modifier.width(64.dp).heightIn(min = 48.dp)
                    )
                    Text("to", style = DsType.bodySmall, color = DlProPalette.TextSecondary)
                    OutlinedTextField(
                        value = rangeToText,
                        onValueChange = { rangeToText = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        modifier = Modifier.width(64.dp).heightIn(min = 48.dp)
                    )
                    FilledTonalButton(
                        onClick = {
                            val s = rangeFromText.toIntOrNull() ?: 1
                            val e = rangeToText.toIntOrNull() ?: items.size
                            onApplyRange(s, e)
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Apply")
                    }
                }
                PlaylistRangeExpressionBar(
                    totalItems = items.size,
                    onApplyExpression = onApplyExpression
                )
            }
        }

        var visibleLimit by remember(debouncedQuery, items.size) { mutableIntStateOf(40) }
        val displayedItems = remember(filteredItems, visibleLimit) {
            filteredItems.take(visibleLimit)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 290.dp)
                .clip(DsRadius.shapeSm)
                .background(DlProPalette.PillTrack)
                .padding(8.dp)
        ) {
            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No playlist items match \"$debouncedQuery\"", style = DsType.bodySmall, color = DlProPalette.TextSecondary)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    displayedItems.forEach { entry ->
                        val durLabel = LargePlaylistBatchPlanner.formatDurationCompact(entry.durationSec)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (entry.selected) DlProPalette.Indigo.copy(alpha = 0.09f) else Color.Transparent)
                                .clickable { onToggleItem(entry.id) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = entry.selected,
                                onCheckedChange = { onToggleItem(entry.id) }
                            )
                            Box(
                                modifier = Modifier
                                    .width(46.dp)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(DlProPalette.CardElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                if (entry.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.thumbnailUrl,
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "#${entry.index}  ${entry.title}",
                                    style = DsType.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = DlProPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = listOfNotNull(
                                    durLabel.takeIf { it.isNotBlank() },
                                    entry.uploader.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DlProPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (filteredItems.size > visibleLimit) {
                        val remaining = filteredItems.size - visibleLimit
                        OutlinedButton(
                            onClick = { visibleLimit += 40 },
                            border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .heightIn(min = 48.dp)
                                .testTag("playlist_show_more_btn")
                        ) {
                            Text(
                                text = "Show next ${remaining.coerceAtMost(40)} ($remaining more)",
                                color = DlProPalette.Cyan
                            )
                        }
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
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1, 2, 3, 4, 6, 8).forEach { num ->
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
