package com.example.feature.downloader

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.example.core.ui.DsColors
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.data.local.DownloadItemDao
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import com.example.feature.transfer.PendingQuickShareHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.Locale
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
    val showSiteChangedPrompt: Boolean = false,
    val showFirstRunNotice: Boolean = false,
    val signedInDomain: String = "",
    // Settings inside tool
    val defaultQuality: String = "best",
    val audioFormat: String = "mp3",
    val saveFolder: String = "Download/DroidHub",
    val parallelDownloads: Int = 2,
    // Playlist range state
    val playlistRangeStart: Int = 1,
    val playlistRangeEnd: Int = 1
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
    private val speedMap = ConcurrentHashMap<String, String>()
    private val etaMap = ConcurrentHashMap<String, String>()

    private val _uiState = MutableStateFlow(
        DownloaderUiState(
            showFirstRunNotice = !prefs.getBoolean("accepted_notice", false),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            signedInDomain = if (cookieStore.hasSavedCookies()) cookieStore.savedDomain() else "",
            defaultQuality = prefs.getString("default_quality", "best") ?: "best",
            audioFormat = prefs.getString("audio_format", "mp3") ?: "mp3",
            saveFolder = prefs.getString("save_folder", "Download/DroidHub") ?: "Download/DroidHub",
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
        initializeEngineInBackground()
        viewModelScope.launch {
            PendingDownloadUrlHolder.pendingUrl.collect { pending ->
                if (!pending.isNullOrBlank()) {
                    val url = PendingDownloadUrlHolder.consume() ?: return@collect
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
                engineError = false
            )
        }
    }

    fun clearUrl() {
        _uiState.update { it.copy(urlInput = "", detectedLinkType = null, preview = null, engineStatus = "", engineError = false) }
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

    fun updateEngineNow() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    isUpdatingEngine = true,
                    engineError = false,
                    engineStatus = "Updating yt-dlp engine to latest stable version...",
                    showSiteChangedPrompt = false
                )
            }
            try {
                val res = engine.updateEngine()
                res.onSuccess { msg ->
                    _uiState.update { it.copy(isUpdatingEngine = false, engineError = false, engineStatus = msg) }
                }.onFailure { err ->
                    val realErr = buildRealErrorText(err)
                    _uiState.update { it.copy(isUpdatingEngine = false, engineError = true, engineStatus = "Update failed: $realErr") }
                }
            } catch (t: Throwable) {
                val realErr = buildRealErrorText(t)
                _uiState.update { it.copy(isUpdatingEngine = false, engineError = true, engineStatus = "Update failed: $realErr") }
            }
        }
    }

    fun fetchPreview(overrideUrl: String? = null) {
        val raw = (overrideUrl ?: _uiState.value.urlInput).trim()
        val url = MediaPlatformDetector.extractFirstUrl(raw) ?: raw
        if (!MediaPlatformDetector.isValidHttpUrl(url)) {
            _uiState.update {
                it.copy(
                    engineError = true,
                    engineStatus = "Please enter a valid http:// or https:// media link."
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
                    analysisStep = 1, // Step 1: Reading link
                    engineError = false,
                    engineStatus = "Reading link...",
                    showSiteChangedPrompt = false,
                    preview = null
                )
            }

            delay(350)
            _uiState.update { it.copy(analysisStep = 2, engineStatus = "Finding formats...") }

            val res = engine.fetchPreview(url)
            res.onSuccess { preview ->
                _uiState.update {
                    it.copy(
                        isFetchingPreview = false,
                        analysisStep = 3, // Step 3: Ready
                        preview = preview,
                        engineError = false,
                        engineStatus = "",
                        selectedQualityId = it.defaultQuality,
                        playlistRangeStart = 1,
                        playlistRangeEnd = preview.playlistItems.size
                    )
                }
            }.onFailure { err ->
                val realErr = buildRealErrorText(err)
                val friendly = MediaPlatformDetector.toFriendlyErrorMessage(realErr)
                val siteChanged = MediaPlatformDetector.looksLikeSiteChangedError(realErr)
                _uiState.update {
                    it.copy(
                        isFetchingPreview = false,
                        analysisStep = 0,
                        engineError = true,
                        showSiteChangedPrompt = siteChanged,
                        engineStatus = friendly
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
                preview.audioOptions.firstOrNull { it.id == state.audioFormat }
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
                startDownloadWorker(entity, option.extension, includeSubs)
            }
        }
    }

    private fun startDownloadWorker(item: DownloadItemEntity, ext: String, includeSubs: Boolean) {
        if (_uiState.value.wifiOnly && !engine.isOnWifi()) {
            viewModelScope.launch {
                downloadDao.updateStatus(item.id, "WAITING_WIFI", "Waiting for Wi-Fi connection")
            }
            return
        }
        activeJobs[item.id]?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO) {
            parallelLimiter.withPermit {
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
                    onProgress = { pct, line ->
                        val estTotal = item.totalBytes.coerceAtLeast(100L)
                        val downloaded = (estTotal * (pct / 100f)).toLong()
                        // Parse speed & ETA if line has them
                        parseDownloadTelemetry(item.id, line)
                        val now = System.currentTimeMillis()
                        if (now - lastProgressTime > 600 || pct >= 100f) {
                            lastProgressTime = now
                            viewModelScope.launch {
                                downloadDao.updateProgress(item.id, downloaded, estTotal, 0L, "DOWNLOADING")
                            }
                            val spd = speedMap[item.id] ?: ""
                            val eta = etaMap[item.id] ?: ""
                            val detail = listOfNotNull(spd.takeIf { it.isNotBlank() }, eta.takeIf { it.isNotBlank() }).joinToString(" · ")
                            DownloadForegroundService.update(context, item.title, "${pct.toInt()}% · $detail", pct.toInt())
                        }
                    }
                )
                res.onSuccess { (file, uriStr) ->
                    speedMap.remove(item.id)
                    etaMap.remove(item.id)
                    downloadDao.markCompleted(item.id, file.absolutePath, uriStr, file.length())
                    DownloadForegroundService.update(context, item.title, "Download completed (${formatBytes(file.length())})", 100)
                }.onFailure { err ->
                    speedMap.remove(item.id)
                    etaMap.remove(item.id)
                    val realErr = buildRealErrorText(err)
                    val friendly = MediaPlatformDetector.toFriendlyErrorMessage(realErr)
                    val isNetwork = realErr.contains("Unable to resolve", true) || realErr.contains("timed out", true) || realErr.contains("network", true)
                    val siteChanged = MediaPlatformDetector.looksLikeSiteChangedError(realErr)
                    if (siteChanged) _uiState.update { it.copy(showSiteChangedPrompt = true) }
                    downloadDao.updateStatus(
                        item.id,
                        if (isNetwork) "WAITING_NETWORK" else "FAILED",
                        if (siteChanged) "Site changed — tap Update Engine and retry. Detail: $realErr" else friendly
                    )
                }
                activeJobs.remove(item.id)
                if (activeJobs.isEmpty()) DownloadForegroundService.stop(context)
            }
        }
        activeJobs[item.id] = job
    }

    private fun parseDownloadTelemetry(id: String, line: String) {
        if (line.isBlank()) return
        // e.g. [download]  45.0% of ~50.00MiB at  3.50MiB/s ETA 00:08
        if (line.contains(" at ") && line.contains("/s")) {
            val speedPart = line.substringAfter(" at ").substringBefore(" ETA").trim()
            if (speedPart.isNotBlank()) speedMap[id] = speedPart
        }
        if (line.contains("ETA ")) {
            val etaPart = line.substringAfter("ETA ").trim().take(8)
            if (etaPart.isNotBlank()) etaMap[id] = "$etaPart left"
        }
    }

    fun getSpeed(id: String): String = speedMap[id] ?: ""
    fun getEta(id: String): String = etaMap[id] ?: ""

    fun pauseDownload(id: String) {
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        speedMap.remove(id)
        etaMap.remove(id)
        engine.cancelProcess(id)
        viewModelScope.launch { downloadDao.updateStatus(id, "PAUSED", "Paused by user") }
    }

    fun cancelDownload(id: String) {
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        speedMap.remove(id)
        etaMap.remove(id)
        engine.cancelProcess(id)
        viewModelScope.launch { downloadDao.updateStatus(id, "CANCELLED", "Cancelled") }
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
        _uiState.update { it.copy(signedInDomain = domain, engineStatus = "Encrypted sign-in cookies saved locally for $domain.") }
    }

    fun signOutCookies() {
        cookieStore.clear()
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        _uiState.update { it.copy(signedInDomain = "", engineStatus = "Signed out and wiped local cookies.") }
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

    var selectedMainTab by remember { mutableIntStateOf(0) } // 0 = Downloader, 1 = Queue & History
    var selectedPreset by remember { mutableStateOf(QuickFormatPreset.BEST_VIDEO) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardUrl by remember { mutableStateOf<String?>(null) }
    var showSignInWebView by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAllPlatformsDialog by remember { mutableStateOf(false) }

    val activeCount = items.count { it.status == "DOWNLOADING" || it.status == "QUEUED" }

    // Silent clipboard auto-detect (inline Smart Clipboard Banner, zero bottom toasts)
    LaunchedEffect(Unit) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val extracted = MediaPlatformDetector.extractFirstUrl(clipText)
        if (!extracted.isNullOrBlank() && MediaPlatformDetector.isValidHttpUrl(extracted)) {
            clipboardUrl = extracted
        }
    }

    // Apply selected quick preset automatically once preview arrives
    LaunchedEffect(state.preview, selectedPreset) {
        val preview = state.preview ?: return@LaunchedEffect
        when (selectedPreset) {
            QuickFormatPreset.AUDIO_MP3 -> {
                viewModel.setTab(DownloaderMediaTab.AUDIO)
                preview.audioOptions.firstOrNull()?.let { viewModel.setSelectedQualityId(it.id) }
            }
            QuickFormatPreset.FULL_HD -> {
                viewModel.setTab(DownloaderMediaTab.VIDEO)
                val opt = preview.videoOptions.firstOrNull { it.label.contains("1080", ignoreCase = true) }
                    ?: preview.videoOptions.firstOrNull()
                opt?.let { viewModel.setSelectedQualityId(it.id) }
            }
            QuickFormatPreset.BEST_VIDEO, QuickFormatPreset.NO_WATERMARK -> {
                viewModel.setTab(DownloaderMediaTab.VIDEO)
                preview.videoOptions.firstOrNull()?.let { viewModel.setSelectedQualityId(it.id) }
            }
        }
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
            initialUrl = state.urlInput.ifBlank { "https://m.youtube.com" },
            onSaveCookies = { domain, cookie ->
                viewModel.saveWebViewCookies(domain, cookie)
                showSignInWebView = false
                scope.launch { snackbarHostState.showSnackbar("Sign-in cookies saved securely for $domain") }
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
            onOpenSignIn = {
                showSettingsDialog = false
                showSignInWebView = true
            },
            onSignOut = { viewModel.signOutCookies() },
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
                    items(MediaPlatformDetector.popularPlatforms) { p ->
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

    val engineReady = diag.ytdlReady && !state.engineError
    val engineBadgeText = when {
        state.isUpdatingEngine || diag.isUpdating -> "yt-dlp • Updating"
        diag.isInitializing -> "yt-dlp • Starting"
        state.engineError -> "yt-dlp • Attention"
        engineReady -> "yt-dlp • Ready"
        else -> "yt-dlp • Standby"
    }
    val engineBadgeColor = when {
        state.isUpdatingEngine || diag.isUpdating || diag.isInitializing -> DlProPalette.Cyan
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Video Downloader",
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
                                color = engineBadgeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, engineBadgeColor.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(engineBadgeColor)
                                    )
                                    Text(
                                        text = engineBadgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = engineBadgeColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = DlProPalette.Card,
                                border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(enabled = !state.isUpdatingEngine) { viewModel.updateEngineNow() }
                                    .testTag("downloader_update_engine_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    if (state.isUpdatingEngine) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(10.dp),
                                            strokeWidth = 1.5.dp,
                                            color = DlProPalette.Cyan
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.SystemUpdateAlt,
                                            contentDescription = null,
                                            tint = DlProPalette.Indigo,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    Text(
                                        text = "Update Engine",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DlProPalette.TextPrimary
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
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.testTag("downloader_diag_icon")
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = "Engine Diagnostics", tint = DlProPalette.TextPrimary)
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = DlProPalette.Bg
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(DlProPalette.Bg, DlProPalette.BgAlt))
                )
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Segmented Pill Switcher: Downloader | Queue & History
            ProSegmentedSwitcher(
                selectedTab = selectedMainTab,
                activeCount = activeCount,
                onSelect = { selectedMainTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            when (selectedMainTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // 1. Pro Glassmorphic Hero Input Card
                        item(key = "hero_input_card") {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = DlProPalette.Card,
                                border = BorderStroke(1.2.dp, DlProPalette.BorderIndigo),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    DlProPalette.Indigo.copy(alpha = 0.10f),
                                                    Color.Transparent
                                                )
                                            )
                                        )
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Smart Clipboard Banner (automatic link preview + 1-tap Paste & Fetch)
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
                                                "Paste video, reel, or audio link…",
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
                                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = DlProPalette.PillTrack,
                                            unfocusedContainerColor = DlProPalette.PillTrack,
                                            focusedTextColor = DlProPalette.TextPrimary,
                                            unfocusedTextColor = DlProPalette.TextPrimary,
                                            focusedBorderColor = DlProPalette.Cyan.copy(alpha = 0.65f),
                                            unfocusedBorderColor = DlProPalette.Border
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("downloader_url_input")
                                    )

                                    // Detected Link Badge
                                    state.detectedLinkType?.let { info ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = DlProPalette.Indigo.copy(alpha = 0.22f)
                                            ) {
                                                Text(
                                                    text = "${info.iconLetter}  ${info.badgeText}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = DlProPalette.Cyan,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                            if (info.requiresAuth && state.signedInDomain.isBlank()) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = DlProPalette.Rose.copy(alpha = 0.2f),
                                                    modifier = Modifier.clickable { showSignInWebView = true }
                                                ) {
                                                    Text(
                                                        text = "Sign-in needed",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = DlProPalette.Rose,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Quick Format Presets: Best Video, 1080p, Audio MP3, No Watermark
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        QuickFormatPreset.entries.forEach { preset ->
                                            val isSelected = selectedPreset == preset
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isSelected) preset.accent.copy(alpha = 0.22f) else DlProPalette.PillTrack,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSelected) preset.accent.copy(alpha = 0.7f) else DlProPalette.Border
                                                ),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { selectedPreset = preset }
                                                    .testTag("downloader_preset_${preset.id}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = preset.icon,
                                                        contentDescription = null,
                                                        tint = if (isSelected) preset.accent else DlProPalette.TextSecondary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Text(
                                                        text = preset.label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (isSelected) Color.White else DlProPalette.TextSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Full-Width Gradient Analyze & Download CTA
                                    val canAnalyze = !state.isFetchingPreview && state.urlInput.isNotBlank()
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                if (canAnalyze) {
                                                    Brush.horizontalGradient(
                                                        listOf(DlProPalette.Indigo, DlProPalette.Violet, DlProPalette.Cyan)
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
                                                    text = "Analyzing Media…",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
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

                        // 2. Styled Platform Icon Chips
                        item(key = "platform_chips_row") {
                            ProPlatformChipsRow(
                                onSelectDomain = { domainUrl -> viewModel.onUrlChange(domainUrl) },
                                onShowAllPlatforms = { showAllPlatformsDialog = true }
                            )
                        }

                        // 3. Loading animation
                        if (state.isFetchingPreview) {
                            item(key = "loading_step_card") {
                                DownloaderLoadingStepCard(step = state.analysisStep, statusText = state.engineStatus)
                            }
                        }

                        // 4. Error notice card
                        if (state.engineError && !state.isFetchingPreview) {
                            item(key = "error_notice_card") {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = DlProPalette.Rose.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, DlProPalette.Rose.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = DlProPalette.Rose)
                                            Text("Download Notice", style = DsType.titleSmall, color = DlProPalette.TextPrimary)
                                        }
                                        Text(
                                            text = state.engineStatus.ifBlank { "Could not analyze this link. Check the URL or retry." },
                                            style = DsType.bodySmall,
                                            color = DlProPalette.TextSecondary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = { viewModel.fetchPreview() }) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Retry")
                                            }
                                            if (state.showSiteChangedPrompt) {
                                                OutlinedButton(onClick = { viewModel.updateEngineNow() }) {
                                                    Text("Update Engine")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 5. Analyzed Media Result Card
                        state.preview?.let { preview ->
                            item(key = "preview_result_card") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = DlProPalette.Card,
                                    border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (preview.thumbnailUrl.isNotBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(180.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(DlProPalette.CardElevated)
                                            ) {
                                                AsyncImage(
                                                    model = preview.thumbnailUrl,
                                                    contentDescription = preview.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                if (preview.durationSec > 0L) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = Color.Black.copy(alpha = 0.78f),
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(8.dp)
                                                    ) {
                                                        Text(
                                                            text = formatDuration(preview.durationSec),
                                                            style = DsType.labelSmall,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Text(
                                            text = preview.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DlProPalette.TextPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (preview.uploader.isNotBlank()) {
                                            Text(
                                                text = "By ${preview.uploader}",
                                                style = DsType.labelSmall,
                                                color = DlProPalette.TextSecondary
                                            )
                                        }

                                        HorizontalDivider(color = DlProPalette.Border)

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            DownloaderMediaTab.entries.forEach { tab ->
                                                FilterChip(
                                                    selected = state.activeTab == tab,
                                                    onClick = { viewModel.setTab(tab) },
                                                    label = { Text(tab.label) }
                                                )
                                            }
                                        }

                                        if (state.activeTab == DownloaderMediaTab.VIDEO) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Include subtitles (English / auto)", style = DsType.bodySmall, color = DlProPalette.TextSecondary)
                                                Switch(
                                                    checked = state.includeSubtitles,
                                                    onCheckedChange = viewModel::setIncludeSubtitles
                                                )
                                            }
                                        }

                                        val currentOptions = when (state.activeTab) {
                                            DownloaderMediaTab.VIDEO -> preview.videoOptions
                                            DownloaderMediaTab.AUDIO -> preview.audioOptions
                                            DownloaderMediaTab.PHOTOS -> preview.photoUrls.mapIndexed { idx, url ->
                                                MediaFormatOption("photo_$idx", "Photo #${idx + 1}", url, "jpg", 0L)
                                            }
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            currentOptions.forEach { opt ->
                                                val isSelected = state.selectedQualityId == opt.id
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = { viewModel.setSelectedQualityId(opt.id) },
                                                    label = {
                                                        Column {
                                                            Text(opt.label, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                                            if (opt.estimatedBytes > 0L) {
                                                                Text(
                                                                    "~${formatBytes(opt.estimatedBytes)}",
                                                                    style = DsType.labelSmall,
                                                                    color = if (isSelected) DlProPalette.Cyan else DlProPalette.TextSecondary
                                                                )
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        }

                                        if (preview.playlistItems.size > 1) {
                                            HorizontalDivider(color = DlProPalette.Border)
                                            PlaylistManagerCard(
                                                items = preview.playlistItems,
                                                rangeStart = state.playlistRangeStart,
                                                rangeEnd = state.playlistRangeEnd,
                                                onToggleItem = viewModel::togglePlaylistItem,
                                                onSelectAll = viewModel::selectAllPlaylist,
                                                onApplyRange = viewModel::applyPlaylistRange
                                            )
                                        }

                                        val selectedCount = preview.playlistItems.count { it.selected }
                                        val downloadBtnLabel = if (preview.playlistItems.size > 1) {
                                            "Download $selectedCount Selected"
                                        } else {
                                            "Download Now"
                                        }

                                        Button(
                                            onClick = {
                                                viewModel.enqueueDownloadCurrentSelection()
                                                selectedMainTab = 1
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .testTag("downloader_big_download_btn"),
                                            shape = RoundedCornerShape(14.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(downloadBtnLabel, style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        // 6. Quick Stats & Recent Downloads Strip (rich visual fill)
                        item(key = "quick_stats_recent_strip") {
                            QuickStatsAndRecentStrip(
                                items = items,
                                onOpenItem = { item -> openDownloadedMedia(context, item) },
                                onShareItem = { item -> shareDownloadedMedia(context, item) },
                                onOpenQueueTab = { selectedMainTab = 1 }
                            )
                        }
                    }
                }

                1 -> {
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
    }
}

/**
 * Step animation with animated progress ring and 3 updating labels plus shimmer placeholders.
 */
@Composable
private fun DownloaderLoadingStepCard(step: Int, statusText: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val alphaAnim by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                Column {
                    Text(
                        text = when (step) {
                            1 -> "Step 1 of 3: Reading link..."
                            2 -> "Step 2 of 3: Finding formats..."
                            3 -> "Step 3 of 3: Ready!"
                            else -> "Analyzing media..."
                        },
                        style = DsType.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = statusText.ifBlank { "Resolving video metadata and available qualities..." },
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Step Indicator Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepPill(label = "1. Reading link", active = step >= 1)
                StepPill(label = "2. Finding formats", active = step >= 2)
                StepPill(label = "3. Ready", active = step >= 3)
            }

            // Shimmer placeholders for the preview card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .clip(DsRadius.shapeLg)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alphaAnim))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(18.dp)
                    .clip(DsRadius.shapeSm)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alphaAnim))
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(28.dp)
                            .clip(DsRadius.shapeSm)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alphaAnim))
                    )
                }
            }
        }
    }
}

@Composable
private fun StepPill(label: String, active: Boolean) {
    Surface(
        shape = DsRadius.shapeSm,
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = DsType.labelSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun PlaylistManagerCard(
    items: List<PlaylistEntryItem>,
    rangeStart: Int,
    rangeEnd: Int,
    onToggleItem: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onApplyRange: (Int, Int) -> Unit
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
                "Playlist & Channel (${items.count { it.selected }}/${items.size} selected)",
                style = DsType.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row {
                TextButton(onClick = { onSelectAll(true) }) { Text("Select All") }
                TextButton(onClick = { onSelectAll(false) }) { Text("Deselect") }
            }
        }

        // Range Picker Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Range: From", style = DsType.bodySmall)
            OutlinedTextField(
                value = rangeFromText,
                onValueChange = { rangeFromText = it.filter { ch -> ch.isDigit() } },
                singleLine = true,
                modifier = Modifier.width(60.dp).height(50.dp)
            )
            Text("to", style = DsType.bodySmall)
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

        // Items list with checkboxes
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(DsRadius.shapeSm)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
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
private fun DownloadManagerTabContent(
    items: List<DownloadItemEntity>,
    viewModel: DownloaderViewModel,
    onSendToTransfer: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val context = LocalContext.current
    val activeList = remember(items) { items.filter { it.status == "DOWNLOADING" || it.status == "QUEUED" || it.status == "PAUSED" } }
    val completedList = remember(items) { items.filter { it.status == "COMPLETED" } }
    val failedList = remember(items) { items.filter { it.status == "FAILED" || it.status == "WAITING_NETWORK" || it.status == "WAITING_WIFI" || it.status == "CANCELLED" } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("downloader_manager_tab"),
        contentPadding = PaddingValues(DsSpace.md),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        // Active Queue
        item {
            DsSectionHeader("Active Downloads (${activeList.size})")
        }

        if (activeList.isEmpty()) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No downloads running right now.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(activeList, key = { it.id }) { item ->
                ActiveDownloadItemCard(item = item, viewModel = viewModel)
            }
        }

        // Completed Downloads
        item {
            DsSectionHeader("Completed (${completedList.size})")
        }

        if (completedList.isEmpty()) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Completed media will appear here with Open, Share, and Send with Transfer options.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(completedList, key = { it.id }) { item ->
                CompletedDownloadItemCard(
                    item = item,
                    onOpen = {
                        item.savedUri?.let { uriStr ->
                            runCatching {
                                val uri = Uri.parse(uriStr)
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, "*/*")
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                )
                            }
                        }
                    },
                    onShare = {
                        item.savedUri?.let { uriStr ->
                            runCatching {
                                val uri = Uri.parse(uriStr)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "*/*"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Media"))
                            }
                        }
                    },
                    onSendTransfer = {
                        val file = item.savedPath?.let { File(it) }
                        if (file != null && file.exists()) {
                            val uri = item.savedUri?.let { Uri.parse(it) } ?: Uri.fromFile(file)
                            PendingQuickShareHolder.offer(listOf(uri))
                            onSendToTransfer()
                        }
                    },
                    onDelete = { viewModel.deleteItem(item) }
                )
            }
        }

        // Failed / Cancelled
        if (failedList.isNotEmpty()) {
            item {
                DsSectionHeader("Failed or Paused (${failedList.size})")
            }
            items(failedList, key = { it.id }) { item ->
                FailedDownloadItemCard(item = item, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ActiveDownloadItemCard(
    item: DownloadItemEntity,
    viewModel: DownloaderViewModel
) {
    val speed = viewModel.getSpeed(item.id)
    val eta = viewModel.getEta(item.id)
    val frac = if (item.totalBytes > 0L) (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val pct = (frac * 100).toInt()

    DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Animated progress ring with percentage inside
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
                CircularProgressIndicator(
                    progress = { frac },
                    modifier = Modifier.fillMaxSize(),
                    strokeWidth = 4.dp
                )
                Text(
                    text = "$pct%",
                    style = DsType.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            // Info & Telemetry
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${item.qualityLabel} · ${formatBytes(item.downloadedBytes)} / ${if (item.totalBytes > 0L) formatBytes(item.totalBytes) else "..."}",
                    style = DsType.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val telemetry = listOfNotNull(
                    speed.takeIf { it.isNotBlank() },
                    eta.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (telemetry.isNotBlank()) {
                    Text(
                        text = telemetry,
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Controls
            Row {
                if (item.status == "DOWNLOADING") {
                    IconButton(onClick = { viewModel.pauseDownload(item.id) }) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                    }
                } else if (item.status == "PAUSED") {
                    IconButton(onClick = { viewModel.retryOrResume(item) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
                    }
                }
                IconButton(onClick = { viewModel.cancelDownload(item.id) }) {
                    Icon(Icons.Rounded.Cancel, contentDescription = "Cancel")
                }
            }
        }
    }
}

@Composable
private fun CompletedDownloadItemCard(
    item: DownloadItemEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSendTransfer: () -> Unit,
    onDelete: () -> Unit
) {
    DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${item.mediaType} · ${item.qualityLabel} · ${formatBytes(item.totalBytes)}",
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = DsRadius.shapeSm,
                    color = DsColors.Success.copy(alpha = 0.15f)
                ) {
                    Text(
                        "Completed",
                        style = DsType.labelSmall,
                        color = DsColors.Success,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            HorizontalDivider()

            // 4 Required Buttons: Open, Share, Send with Transfer, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpen) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Open")
                }
                TextButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share")
                }
                TextButton(onClick = onSendTransfer) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Transfer")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun FailedDownloadItemCard(
    item: DownloadItemEntity,
    viewModel: DownloaderViewModel
) {
    DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        item.errorMessage ?: item.status,
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    IconButton(onClick = { viewModel.retryOrResume(item) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Retry")
                    }
                    IconButton(onClick = { viewModel.deleteItem(item) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove")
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
        title = { Text("Downloader Settings", style = DsType.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Default quality
                Text("Default Video Quality:", style = DsType.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("best" to "Best", "1080p" to "1080p", "720p" to "720p", "480p" to "480p").forEach { (id, label) ->
                        FilterChip(
                            selected = quality == id,
                            onClick = { quality = id },
                            label = { Text(label) }
                        )
                    }
                }

                // Audio format
                Text("Default Audio Format:", style = DsType.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("mp3", "m4a", "opus").forEach { fmt ->
                        FilterChip(
                            selected = audioFmt == fmt,
                            onClick = { audioFmt = fmt },
                            label = { Text(fmt.uppercase()) }
                        )
                    }
                }

                // Parallel downloads
                Text("Parallel Downloads ($parallel simultaneously):", style = DsType.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..4).forEach { num ->
                        FilterChip(
                            selected = parallel == num,
                            onClick = { parallel = num },
                            label = { Text("$num") }
                        )
                    }
                }

                // Wi-Fi only switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Wi-Fi only downloads", style = DsType.bodySmall)
                    Switch(checked = wifiOnlyState, onCheckedChange = { wifiOnlyState = it })
                }

                HorizontalDivider()

                // Sign-in option
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Web Sign-In", style = DsType.titleSmall)
                        Text(
                            if (signedInDomain.isNotBlank()) "Active for $signedInDomain" else "Optional for stories & private posts",
                            style = DsType.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (signedInDomain.isBlank()) {
                        OutlinedButton(onClick = onOpenSignIn) {
                            Text("Sign In")
                        }
                    } else {
                        OutlinedButton(onClick = onSignOut) {
                            Text("Sign Out")
                        }
                    }
                }

                // Diagnostics & notice shortcuts
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.weight(1f)) {
                        Text("Diagnostics")
                    }
                    OutlinedButton(onClick = onShowTerms, modifier = Modifier.weight(1f)) {
                        Text("Content Notice")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(quality, audioFmt, folder, parallel, wifiOnlyState) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Secure Web Sign-In", style = DsType.titleMedium) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                Text(
                    "Sign in to access your saved posts or stories. Cookies are encrypted locally with Android Keystore.",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    url?.let { currentUrl = it }
                                }
                            }
                            loadUrl(initialUrl)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val uri = runCatching { Uri.parse(currentUrl) }.getOrNull()
                    val host = uri?.host ?: "unknown"
                    val cookieStr = CookieManager.getInstance().getCookie(currentUrl).orEmpty()
                    onSaveCookies(host, cookieStr)
                }
            ) {
                Text("Save Sign-In")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatDuration(sec: Long): String {
    val mins = sec / 60
    val s = sec % 60
    return if (mins >= 60) {
        val h = mins / 60
        val m = mins % 60
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%d:%02d", mins, s)
    }
}
