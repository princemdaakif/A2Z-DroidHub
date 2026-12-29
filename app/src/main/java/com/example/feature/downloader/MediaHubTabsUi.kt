package com.example.feature.downloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubListRow
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubSwitchRow
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import com.example.feature.media.BackgroundRemoverScreen
import com.example.feature.media.DocumentScannerScreen
import com.example.feature.media.GifAndVideoTrimmerScreen
import kotlinx.coroutines.delay

internal enum class MediaHubTab(val label: String, val testTag: String) {
    DOWNLOAD("Download", "media_tab_download"),
    MY_FILES("My files", "media_tab_my_files")
}

internal enum class StudioSubTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    private val accentLight: Color,
    private val accentDark: Color
) {
    TRIM_GIF(
        "Video Trimmer & GIF",
        "Cut clips cleanly and export looping GIFs on-device",
        Icons.Rounded.ContentCut,
        Color(0xFF0284C7),
        Color(0xFF38BDF8)
    ),
    BG_REMOVER(
        "Background Remover",
        "Isolate subjects from photos with quick cutout presets",
        Icons.Rounded.LayersClear,
        Color(0xFF6D28D9),
        Color(0xFFB093FF)
    ),
    DOC_SCANNER(
        "Document Scanner",
        "Capture crisp pages and save clean PDFs",
        Icons.Rounded.DocumentScanner,
        Color(0xFF15803D),
        Color(0xFF34D399)
    );

    val accent: Color @Composable get() = if (droidHubTokens().isDark) accentDark else accentLight
}

@Composable
internal fun MediaHubTabBar(
    selectedTab: MediaHubTab,
    onSelect: (MediaHubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val onAccentText = if (t.isDark) Color(0xFF0E1220) else Color.White

    Surface(
        shape = DroidHubShapes.Pill,
        color = t.card,
        modifier = modifier
            .fillMaxWidth()
            .testTag("media_hub_tab_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MediaHubTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(DroidHubShapes.Pill)
                        .background(if (selected) t.accent else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .testTag(tab.testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        style = DroidHubType.button.copy(
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) onAccentText else t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun MediaHubDownloadTab(
    state: DownloaderUiState,
    activeItems: List<DownloadItemEntity>,
    progressPcts: Map<String, Float>,
    speedLabels: Map<String, String>,
    clipboardUrl: String?,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onSelectMediaTab: (DownloaderMediaTab) -> Unit,
    onSubmitDownload: (singleVideoOverride: Boolean) -> Unit,
    onWaitItem: (String) -> Unit,
    onStartItem: (DownloadItemEntity) -> Unit,
    onRetryItem: (DownloadItemEntity) -> Unit,
    onDeleteItem: (DownloadItemEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onUpdateEngineRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val context = LocalContext.current
    val onAccentText = if (t.isDark) Color(0xFF0E1220) else Color.White

    val batchUrls = remember(state.urlInput) { DownloaderRetryPolicy.extractBatchUrls(state.urlInput) }
    val trimmedUrl = remember(state.urlInput) {
        MediaPlatformDetector.extractFirstUrl(state.urlInput) ?: state.urlInput.trim()
    }
    val hasWatchWithPlaylist = remember(trimmedUrl, batchUrls.size) {
        batchUrls.size <= 1 && PlaylistUrlNormalizer.hasSingleVideoAndPlaylist(trimmedUrl)
    }
    var singleVideoOnly by remember(trimmedUrl) { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "download_compose_card") {
            Surface(
                shape = DroidHubShapes.Hero,
                color = t.card,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Rounded paste input box matching reference screenshot
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = t.cardSub,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 13.dp)
                            ) {
                                if (state.urlInput.isEmpty()) {
                                    Text(
                                        text = "Paste your link here",
                                        style = DroidHubType.body.copy(fontSize = 14.sp),
                                        color = t.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = state.urlInput,
                                    onValueChange = onUrlChange,
                                    maxLines = 4,
                                    textStyle = DroidHubType.body.copy(
                                        fontSize = 14.sp,
                                        color = t.textPrimary
                                    ),
                                    cursorBrush = SolidColor(t.accent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("downloader_url_input")
                                )
                            }
                            if (state.urlInput.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearUrl,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("downloader_clear_url_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear link",
                                        tint = t.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else if (!clipboardUrl.isNullOrBlank()) {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                        val text = clip.ifBlank { clipboardUrl }
                                        if (text.isNotBlank()) onUrlChange(text)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("downloader_paste_url_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = "Paste link",
                                        tint = t.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Compact auto-detection hints (only shown when multi-links or playlist detected)
                    if (batchUrls.size > 1) {
                        Text(
                            text = "${batchUrls.size} links detected — ready for batch download",
                            style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                            color = t.accent,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    } else if (PlaylistUrlNormalizer.isPlaylistOrChannelUrl(trimmedUrl) && batchUrls.size <= 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (singleVideoOnly) "Single video selected" else "Playlist detected",
                                style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                                color = t.accent
                            )
                            if (hasWatchWithPlaylist) {
                                Text(
                                    text = if (singleVideoOnly) "Switch to playlist" else "Only this video",
                                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.textSecondary,
                                    modifier = Modifier
                                        .clip(DroidHubShapes.Pill)
                                        .clickable { singleVideoOnly = !singleVideoOnly }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // 3 Format pills: Video / Audio / Image
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DownloaderMediaTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(DroidHubShapes.Pill)
                                    .background(if (selected) t.accent else Color.Transparent)
                                    .clickable(role = Role.Tab) { onSelectMediaTab(tab) }
                                    .padding(horizontal = 18.dp, vertical = 9.dp)
                                    .testTag("downloader_media_tab_${tab.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    style = DroidHubType.caption.copy(
                                        fontSize = 13.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) onAccentText else t.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Error notice if link check failed (DRM, unsupported, no internet, out of space)
                    val classified = state.classifiedError
                    if (state.engineError && classified != null && !state.isFetchingPreview) {
                        Surface(
                            shape = DroidHubShapes.InnerCard,
                            color = t.error.copy(alpha = if (t.isDark) 0.14f else 0.09f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("downloader_error_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = t.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = classified.headline,
                                            style = DroidHubType.itemTitle,
                                            color = t.textPrimary
                                        )
                                        Text(
                                            text = classified.explanation,
                                            style = DroidHubType.caption,
                                            color = t.textSecondary
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (classified.kind == DownloaderErrorKind.ENGINE_UPDATE_NEEDED) {
                                        DroidHubSecondaryButton(
                                            label = "Update engine",
                                            onClick = onUpdateEngineRetry,
                                            contentColor = t.accent
                                        )
                                    } else if (classified.kind == DownloaderErrorKind.SIGN_IN_REQUIRED) {
                                        DroidHubSecondaryButton(
                                            label = "Site cookies",
                                            onClick = onOpenSettings,
                                            contentColor = t.accent
                                        )
                                    }
                                    if (classified.kind != DownloaderErrorKind.DRM_PROTECTED &&
                                        classified.kind != DownloaderErrorKind.UNSUPPORTED_LINK
                                    ) {
                                        DroidHubSecondaryButton(
                                            label = "Try again",
                                            onClick = { onSubmitDownload(singleVideoOnly) },
                                            contentColor = t.accent
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Primary full-width pill CTA
                    val canSubmit = !state.isFetchingPreview && state.urlInput.isNotBlank()
                    Button(
                        onClick = { onSubmitDownload(singleVideoOnly) },
                        enabled = canSubmit,
                        shape = DroidHubShapes.Pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = t.accent,
                            contentColor = onAccentText,
                            disabledContainerColor = t.accent.copy(alpha = if (t.isDark) 0.35f else 0.45f),
                            disabledContentColor = onAccentText.copy(alpha = 0.78f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("downloader_analyze_btn")
                    ) {
                        if (state.isFetchingPreview) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = onAccentText
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = state.engineStatus.ifBlank { "Preparing..." },
                                style = DroidHubType.button.copy(fontSize = 15.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "Download",
                                style = DroidHubType.button.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }

        if (activeItems.isNotEmpty()) {
            item(key = "downloading_now_header") {
                Text(
                    text = "Downloading now",
                    style = DroidHubType.cardTitle.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold),
                    color = t.accent,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(items = activeItems, key = { it.id }) { item ->
                DownloadingNowCard(
                    item = item,
                    livePct = progressPcts[item.id],
                    liveSpeed = speedLabels[item.id].orEmpty(),
                    onWait = { onWaitItem(item.id) },
                    onStart = { onStartItem(item) },
                    onRetry = { onRetryItem(item) },
                    onDelete = { onDeleteItem(item) }
                )
            }
        }
    }
}

@Composable
private fun DownloadingNowCard(
    item: DownloadItemEntity,
    livePct: Float?,
    liveSpeed: String,
    onWait: () -> Unit,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val t = droidHubTokens()
    val savedFraction = remember(item.downloadedBytes, item.totalBytes) {
        if (item.totalBytes > 0L && item.downloadedBytes > 0L) {
            (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 0.995f)
        } else 0f
    }
    val rawFraction = when (item.status) {
        "DOWNLOADING" -> ((livePct ?: (savedFraction * 100f)) / 100f).coerceIn(0.02f, 0.995f)
        "PAUSED", "WAITING_WIFI", "WAITING_NETWORK" -> maxOf((livePct ?: 0f) / 100f, savedFraction).coerceIn(0f, 0.995f)
        "FAILED" -> maxOf((livePct ?: 0f) / 100f, savedFraction).coerceIn(0.04f, 0.995f)
        else -> savedFraction
    }
    val animatedProgress by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "dl_card_progress"
    )
    val pctInt = (rawFraction * 100f).toInt().coerceIn(0, 99)

    val subtitle = when (item.status) {
        "DOWNLOADING" -> {
            val base = if (pctInt > 0) "$pctInt%" else "Starting..."
            if (liveSpeed.isNotBlank() && pctInt > 0) "$base · $liveSpeed" else base
        }
        "QUEUED" -> "Waiting..."
        "PAUSED" -> if (pctInt > 0) "On hold at $pctInt%" else "On hold"
        "WAITING_WIFI" -> if (pctInt > 0) "Waiting for Wi-Fi · $pctInt%" else "Waiting for Wi-Fi"
        "WAITING_NETWORK" -> if (pctInt > 0) "Waiting for network · $pctInt%" else "Waiting for network"
        "FAILED" -> MediaPlatformDetector.toShortCardStatus(item.errorMessage)
        else -> item.status
    }
    val subtitleColor = if (item.status == "FAILED") t.error else t.textSecondary

    val actionLabel: String
    val actionClick: () -> Unit
    when (item.status) {
        "DOWNLOADING", "QUEUED" -> {
            actionLabel = "Wait"
            actionClick = onWait
        }
        "FAILED" -> {
            actionLabel = "Retry"
            actionClick = onRetry
        }
        else -> {
            actionLabel = "Start"
            actionClick = onStart
        }
    }

    val mediaIcon = when {
        item.mediaType.equals("AUDIO", ignoreCase = true) -> Icons.Rounded.MusicNote
        item.mediaType.equals("PHOTOS", ignoreCase = true) -> Icons.Rounded.Image
        else -> Icons.Rounded.Movie
    }

    Surface(
        shape = DroidHubShapes.Card,
        color = t.card,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_item_card_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(DroidHubShapes.IconBox)
                        .background(t.cardSub),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = mediaIcon,
                        contentDescription = null,
                        tint = t.accent,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = DroidHubType.caption,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = actionClick,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("download_action_${item.id}")
                    ) {
                        Text(
                            text = actionLabel,
                            style = DroidHubType.button.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            color = t.accent
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("download_delete_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Delete download",
                            tint = t.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(DroidHubShapes.Pill),
                color = if (item.status == "FAILED") t.error else t.accent,
                trackColor = t.progressTrack,
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun MediaMyFilesTab(
    completedItems: List<DownloadItemEntity>,
    onOpenItem: (DownloadItemEntity) -> Unit,
    onShareItem: (DownloadItemEntity) -> Unit,
    onEditItem: (DownloadItemEntity) -> Unit,
    onDeleteItem: (DownloadItemEntity) -> Unit,
    onOpenDownloadTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var visibleLimit by rememberSaveable(debouncedQuery) { mutableIntStateOf(40) }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedQuery = ""
        } else {
            delay(400L)
            debouncedQuery = searchQuery.trim()
        }
    }

    val filtered = remember(completedItems, debouncedQuery) {
        if (debouncedQuery.isBlank()) {
            completedItems
        } else {
            val q = debouncedQuery.lowercase()
            completedItems.filter { item ->
                item.title.lowercase().contains(q) ||
                    item.platform.lowercase().contains(q) ||
                    item.mediaType.lowercase().contains(q)
            }
        }
    }
    val paged = remember(filtered, visibleLimit) { filtered.take(visibleLimit) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        item(key = "my_files_search_bar") {
            DroidHubSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search my files",
                testTag = "my_files_search_input"
            )
            Spacer(Modifier.height(14.dp))
        }

        if (filtered.isEmpty()) {
            item(key = "my_files_empty") {
                DroidHubEmptyState(
                    icon = Icons.Rounded.VideoLibrary,
                    title = if (debouncedQuery.isNotBlank()) "No files found" else "No files yet",
                    description = if (debouncedQuery.isNotBlank()) {
                        "Try a different name or clear the search box."
                    } else {
                        "Finished videos, audio, and images will appear here."
                    },
                    actionLabel = if (debouncedQuery.isNotBlank()) "Clear search" else "Download a file",
                    onAction = {
                        if (debouncedQuery.isNotBlank()) searchQuery = "" else onOpenDownloadTab()
                    }
                )
            }
        } else {
            itemsIndexed(items = paged, key = { _, item -> "file_${item.id}" }) { index, item ->
                val isFirst = index == 0
                val isLast = index == paged.lastIndex && filtered.size <= paged.size
                val rowShape = RoundedCornerShape(
                    topStart = if (isFirst) 18.dp else 0.dp,
                    topEnd = if (isFirst) 18.dp else 0.dp,
                    bottomStart = if (isLast) 18.dp else 0.dp,
                    bottomEnd = if (isLast) 18.dp else 0.dp
                )
                MyFileRowCard(
                    item = item,
                    shape = rowShape,
                    showDivider = !isLast,
                    onClick = { onOpenItem(item) },
                    onShare = { onShareItem(item) },
                    onEdit = { onEditItem(item) },
                    onDelete = { onDeleteItem(item) }
                )
            }

            if (filtered.size > paged.size) {
                item(key = "my_files_show_more") {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                        color = t.card,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = { visibleLimit += 40 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("my_files_show_more_btn")
                        ) {
                            Text(
                                text = "Show more (${filtered.size - paged.size} left)",
                                style = DroidHubType.button.copy(fontSize = 13.5.sp),
                                color = t.accent
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MyFileRowCard(
    item: DownloadItemEntity,
    shape: RoundedCornerShape,
    showDivider: Boolean,
    onClick: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val t = droidHubTokens()
    var menuExpanded by remember { mutableStateOf(false) }

    val rowIcon = when {
        item.mediaType.equals("AUDIO", ignoreCase = true) -> Icons.Rounded.MusicNote
        item.mediaType.equals("PHOTOS", ignoreCase = true) -> Icons.Rounded.Image
        else -> Icons.Rounded.PlayArrow
    }
    val typeLabel = when {
        item.mediaType.equals("AUDIO", ignoreCase = true) -> "Audio"
        item.mediaType.equals("PHOTOS", ignoreCase = true) -> "Image"
        else -> "Video"
    }
    val sizeText = if (item.totalBytes > 0L) formatBytes(item.totalBytes) else "Saved"

    Surface(
        shape = shape,
        color = t.card,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("my_file_row_${item.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 74.dp)
                    .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(DroidHubShapes.IconBox)
                        .background(t.cardSub),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = rowIcon,
                        contentDescription = null,
                        tint = t.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$typeLabel, $sizeText",
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("my_file_menu_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "File options",
                            tint = t.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = t.card
                    ) {
                        DropdownMenuItem(
                            text = { Text("Share", style = DroidHubType.body, color = t.textPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = t.accent) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit", style = DroidHubType.body, color = t.textPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = t.accent) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", style = DroidHubType.body, color = t.error) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = t.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
            if (showDivider) {
                HorizontalDivider(
                    color = t.divider,
                    modifier = Modifier.padding(start = 74.dp, end = 16.dp)
                )
            }
        }
    }
}

@Composable
internal fun EditMediaFileDialog(
    item: DownloadItemEntity,
    onRename: (String) -> Unit,
    onOpenStudioTool: (StudioSubTool) -> Unit,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()
    var titleText by remember(item.id) { mutableStateOf(item.title) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DroidHubShapes.Hero,
        containerColor = t.card,
        title = {
            Text("Edit file", style = DroidHubType.cardTitle, color = t.textPrimary)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text("File title") },
                    singleLine = true,
                    shape = DroidHubShapes.InnerCard,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = t.cardSub,
                        unfocusedContainerColor = t.cardSub,
                        focusedTextColor = t.textPrimary,
                        unfocusedTextColor = t.textPrimary,
                        focusedBorderColor = t.accent,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Open in Media Studio",
                    style = DroidHubType.sectionLabel,
                    color = t.textSecondary
                )
                val recommendedTools = remember(item.mediaType) {
                    when {
                        item.mediaType.equals("PHOTOS", ignoreCase = true) ->
                            listOf(StudioSubTool.BG_REMOVER, StudioSubTool.DOC_SCANNER)
                        else ->
                            listOf(StudioSubTool.TRIM_GIF, StudioSubTool.BG_REMOVER)
                    }
                }
                recommendedTools.forEach { tool ->
                    DroidHubListRow(
                        title = tool.title,
                        subtitle = tool.subtitle,
                        icon = tool.icon,
                        iconTint = tool.accent,
                        onClick = { onOpenStudioTool(tool) }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = titleText.trim()
                    if (clean.isNotEmpty()) onRename(clean) else onDismiss()
                },
                shape = DroidHubShapes.Pill,
                colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save")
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

@Composable
internal fun MediaStudioToolScreen(
    tool: StudioSubTool,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(t.background)
    ) {
        Surface(color = t.background, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("studio_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = t.textPrimary
                    )
                }
                Text(
                    text = tool.title,
                    style = DroidHubType.pageTitle,
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            when (tool) {
                StudioSubTool.TRIM_GIF -> GifAndVideoTrimmerScreen()
                StudioSubTool.BG_REMOVER -> BackgroundRemoverScreen()
                StudioSubTool.DOC_SCANNER -> DocumentScannerScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaHubSettingsSheet(
    state: DownloaderUiState,
    diag: DownloaderDiagnosticsSnapshot,
    hasNotificationPermission: Boolean,
    activeCount: Int,
    waitingOrPausedCount: Int,
    onUpdateSettings: (quality: String, audioFmt: String, folder: String, parallel: Int, wifiOnly: Boolean, includeSubs: Boolean, ultraSpeed: Boolean) -> Unit,
    onToggleAskQuality: (Boolean) -> Unit = {},
    onShowQuickDownloadGuide: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    onOpenStudioTool: (StudioSubTool) -> Unit,
    onUpdateEngine: () -> Unit,
    onRepairEngine: () -> Unit,
    onCleanCache: () -> Unit,
    onStopWorker: () -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onClearCompleted: () -> Unit,
    onOpenDownloadsFolder: () -> Unit,
    onSendToTransfer: () -> Unit,
    onImportCookies: () -> Unit,
    onWebSignIn: () -> Unit,
    onClearCookies: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onOpenFullDiagnostics: () -> Unit,
    onShowAllPlatforms: () -> Unit,
    onShowNotice: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var quality by remember(state.defaultQuality) { mutableStateOf(state.defaultQuality) }
    var audioFmt by remember(state.audioFormat) { mutableStateOf(state.audioFormat) }
    var parallel by remember(state.parallelDownloads) { mutableIntStateOf(state.parallelDownloads) }
    var wifiOnly by remember(state.wifiOnly) { mutableStateOf(state.wifiOnly) }
    var includeSubs by remember(state.includeSubtitles) { mutableStateOf(state.includeSubtitles) }
    var ultraSpeed by remember(state.ultraSpeedMode) { mutableStateOf(state.ultraSpeedMode) }
    var showLogs by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        shape = DroidHubShapes.Sheet,
        containerColor = t.background,
        contentColor = t.textPrimary
    ) {
        com.example.ui.theme.SyncModalSystemBars(isDark = t.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Media Hub Settings", style = DroidHubType.pageTitle, color = t.textPrimary)

            // 1. Quality & Format
            DroidHubCard {
                Text("Quality & Format", style = DroidHubType.cardTitle, color = t.textPrimary)
                Spacer(Modifier.height(10.dp))
                Text("Video quality", style = DroidHubType.caption, color = t.textSecondary)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("best" to "Best", "1080p" to "1080p", "720p" to "720p", "480p" to "480p").forEach { (id, label) ->
                        DroidHubChip(
                            label = label,
                            selected = quality == id,
                            onClick = {
                                quality = id
                                onUpdateSettings(id, audioFmt, state.saveFolder, parallel, wifiOnly, includeSubs, ultraSpeed)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Audio format", style = DroidHubType.caption, color = t.textSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("mp3", "m4a", "opus").forEach { fmt ->
                        DroidHubChip(
                            label = fmt.uppercase(),
                            selected = audioFmt == fmt,
                            onClick = {
                                audioFmt = fmt
                                onUpdateSettings(quality, fmt, state.saveFolder, parallel, wifiOnly, includeSubs, ultraSpeed)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                var askQuality by remember(state.askQualityBeforeDownload) {
                    mutableStateOf(state.askQualityBeforeDownload)
                }
                DroidHubSwitchRow(
                    title = "Ask quality before download",
                    subtitle = "Choose resolution, audio format & size for every link",
                    checked = askQuality,
                    onCheckedChange = {
                        askQuality = it
                        onToggleAskQuality(it)
                    },
                    icon = Icons.Rounded.HighQuality,
                    iconTint = Color(0xFF10B981)
                )
                DroidHubListRow(
                    title = "Floating Quick Download",
                    subtitle = "Share from any app → Quick Download (Floating) without exiting",
                    icon = Icons.Rounded.PictureInPictureAlt,
                    iconTint = Color(0xFF10B981),
                    onClick = onShowQuickDownloadGuide
                )
                DroidHubSwitchRow(
                    title = "Include subtitles",
                    subtitle = "Save English or auto subtitles when available",
                    checked = includeSubs,
                    onCheckedChange = {
                        includeSubs = it
                        onUpdateSettings(quality, audioFmt, state.saveFolder, parallel, wifiOnly, it, ultraSpeed)
                    },
                    icon = Icons.Rounded.Subtitles,
                    iconTint = t.accent
                )
            }

            // 2. Queue & Speed
            DroidHubCard {
                Text("Downloads & Storage", style = DroidHubType.cardTitle, color = t.textPrimary)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Concurrent downloads ($parallel at once)",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(1, 2, 3, 4, 5, 6).forEach { count ->
                        DroidHubChip(
                            label = "$count",
                            selected = parallel == count,
                            onClick = {
                                parallel = count
                                onUpdateSettings(quality, audioFmt, state.saveFolder, count, wifiOnly, includeSubs, ultraSpeed)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                DroidHubSwitchRow(
                    title = "Wi-Fi only",
                    subtitle = "Wait for Wi-Fi before downloading",
                    checked = wifiOnly,
                    onCheckedChange = {
                        wifiOnly = it
                        onUpdateSettings(quality, audioFmt, state.saveFolder, parallel, it, includeSubs, ultraSpeed)
                    },
                    icon = Icons.Rounded.Wifi,
                    iconTint = t.accent
                )
                DroidHubSwitchRow(
                    title = "Multi-stream acceleration",
                    subtitle = "Use parallel segments for faster large downloads",
                    checked = ultraSpeed,
                    onCheckedChange = {
                        ultraSpeed = it
                        onUpdateSettings(quality, audioFmt, state.saveFolder, parallel, wifiOnly, includeSubs, it)
                    },
                    icon = Icons.Rounded.Speed,
                    iconTint = t.accent
                )
                if (!hasNotificationPermission) {
                    DroidHubListRow(
                        title = "Allow progress notifications",
                        subtitle = "Required on Android 13–15 for live background status",
                        icon = Icons.Rounded.NotificationsActive,
                        iconTint = t.warning,
                        onClick = onRequestNotificationPermission
                    )
                }
                DroidHubListRow(
                    title = "Open Downloads folder",
                    subtitle = state.saveFolder,
                    icon = Icons.Rounded.FolderOpen,
                    iconTint = t.accent,
                    onClick = onOpenDownloadsFolder
                )
                DroidHubListRow(
                    title = "Send via Transfer",
                    subtitle = "Share saved files over local Wi-Fi",
                    icon = Icons.Rounded.Send,
                    iconTint = t.accent,
                    onClick = {
                        onDismiss()
                        onSendToTransfer()
                    }
                )
                if (activeCount > 0 || waitingOrPausedCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeCount > 0) {
                            DroidHubSecondaryButton(
                                label = "Wait all",
                                icon = Icons.Rounded.Pause,
                                onClick = onPauseAll,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (waitingOrPausedCount > 0) {
                            DroidHubSecondaryButton(
                                label = "Start all",
                                icon = Icons.Rounded.Refresh,
                                onClick = onResumeAll,
                                contentColor = t.accent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                DroidHubSecondaryButton(
                    label = "Clear finished list entries",
                    onClick = onClearCompleted,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Media Studio
            DroidHubCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = t.accent, modifier = Modifier.size(20.dp))
                    Text("Media Studio", style = DroidHubType.cardTitle, color = t.textPrimary)
                }
                Spacer(Modifier.height(8.dp))
                StudioSubTool.entries.forEach { tool ->
                    DroidHubListRow(
                        title = tool.title,
                        subtitle = tool.subtitle,
                        icon = tool.icon,
                        iconTint = tool.accent,
                        onClick = { onOpenStudioTool(tool) },
                        modifier = Modifier.testTag("settings_studio_${tool.name.lowercase()}")
                    )
                }
            }

            // 4. Media Doctor
            val isBusyUpdating = state.isUpdatingEngine || diag.isUpdating
            DroidHubCard {
                Text("Media Doctor", style = DroidHubType.cardTitle, color = t.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "yt-dlp: ${diag.ytdlVersionName.ifBlank { diag.ytdlVersion.ifBlank { "Standby" } }} · " +
                        "FFmpeg: ${if (diag.ffmpegReady) "Ready" else "Standby"} · " +
                        "aria2c: ${if (diag.aria2cReady) "Ready" else "Standby"}",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DroidHubPrimaryButton(
                        label = "Update Engine",
                        icon = Icons.Rounded.SystemUpdateAlt,
                        loading = isBusyUpdating,
                        onClick = onUpdateEngine,
                        modifier = Modifier.weight(1f)
                    )
                    DroidHubSecondaryButton(
                        label = "Repair",
                        enabled = !isBusyUpdating,
                        onClick = onRepairEngine,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Temp cache: ${formatBytes(state.tempCacheBytes)}" +
                        (state.lastCacheCleanedLabel?.let { " · $it" } ?: ""),
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DroidHubSecondaryButton(
                        label = "Clean Cache",
                        icon = Icons.Rounded.CleaningServices,
                        onClick = onCleanCache,
                        modifier = Modifier.weight(1f)
                    )
                    DroidHubSecondaryButton(
                        label = "Stop Worker",
                        icon = Icons.Rounded.StopCircle,
                        contentColor = t.error,
                        onClick = onStopWorker,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DroidHubSecondaryButton(
                        label = "Copy Report",
                        icon = Icons.Rounded.ContentCopy,
                        onClick = onCopyDiagnostics,
                        modifier = Modifier.weight(1f)
                    )
                    DroidHubSecondaryButton(
                        label = "Full Log",
                        onClick = {
                            onDismiss()
                            onOpenFullDiagnostics()
                        },
                        contentColor = t.accent,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (diag.logs.isNotEmpty()) {
                    TextButton(onClick = { showLogs = !showLogs }) {
                        Text(if (showLogs) "Hide recent logs" else "View recent logs", color = t.accent)
                    }
                    if (showLogs) {
                        Surface(
                            shape = DroidHubShapes.InnerCard,
                            color = t.cardSub,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = diag.logs.takeLast(8).joinToString("\n"),
                                style = DroidHubType.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                color = t.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            // 5. Site Cookies & Supported Sites
            DroidHubCard {
                Text("Site Cookies & Info", style = DroidHubType.cardTitle, color = t.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (state.signedInDomain.isNotBlank()) {
                        "Encrypted cookies active for ${state.signedInDomain}"
                    } else {
                        "Optional encrypted local cookies for private links or site checks."
                    },
                    style = DroidHubType.caption,
                    color = if (state.signedInDomain.isNotBlank()) t.success else t.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DroidHubSecondaryButton(
                        label = "cookies.txt",
                        icon = Icons.Rounded.FileUpload,
                        onClick = onImportCookies,
                        modifier = Modifier.weight(1f).testTag("downloader_import_cookies_btn")
                    )
                    DroidHubSecondaryButton(
                        label = "Web Sign-In",
                        icon = Icons.Rounded.Login,
                        onClick = onWebSignIn,
                        contentColor = t.accent,
                        modifier = Modifier.weight(1f).testTag("downloader_webview_signin_btn")
                    )
                }
                if (state.signedInDomain.isNotBlank()) {
                    TextButton(onClick = onClearCookies) {
                        Text("Clear saved cookies", color = t.error)
                    }
                }
                Spacer(Modifier.height(8.dp))
                DroidHubListRow(
                    title = "Supported platforms (1000+)",
                    subtitle = "YouTube, Instagram, TikTok, direct video, audio & images",
                    icon = Icons.Rounded.Public,
                    iconTint = t.accent,
                    onClick = onShowAllPlatforms
                )
                DroidHubListRow(
                    title = "Content ownership notice",
                    subtitle = "Personal & permitted offline media usage policy",
                    icon = Icons.Rounded.Info,
                    iconTint = t.textSecondary,
                    onClick = onShowNotice
                )
            }
        }
    }
}
