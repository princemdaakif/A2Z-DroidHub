package com.example.feature.downloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import com.example.feature.transfer.PendingQuickShareHolder
import java.io.File

internal object DlProPalette {
    val Bg = Color(0xFF0D0E11)
    val BgAlt = Color(0xFF13141B)
    val Card = Color(0xFF171923)
    val CardElevated = Color(0xFF1E2130)
    val PillTrack = Color(0xFF131520)
    val Border = Color.White.copy(alpha = 0.08f)
    val BorderIndigo = Color(0xFF6366F1).copy(alpha = 0.38f)
    val Indigo = Color(0xFF6366F1)
    val Violet = Color(0xFF8B5CF6)
    val Cyan = Color(0xFF22D3EE)
    val Emerald = Color(0xFF34D399)
    val Rose = Color(0xFFF87171)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
}

internal enum class QuickFormatPreset(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color
) {
    BEST_VIDEO("best", "Best Video", Icons.Rounded.HighQuality, DlProPalette.Indigo),
    FULL_HD("1080p", "1080p", Icons.Rounded.Movie, DlProPalette.Cyan),
    AUDIO_MP3("mp3", "Audio MP3", Icons.Rounded.MusicNote, DlProPalette.Violet),
    NO_WATERMARK("no_watermark", "No Watermark", Icons.Rounded.AutoAwesome, DlProPalette.Emerald)
}

@Immutable
internal data class ProPlatformChipData(
    val name: String,
    val badge: String,
    val domain: String,
    val accent: Color,
    val isMore: Boolean = false
)

internal val PRO_PLATFORM_CHIPS = listOf(
    ProPlatformChipData("YouTube", "YT", "youtube.com", Color(0xFFFF4B4B)),
    ProPlatformChipData("Instagram", "IG", "instagram.com", Color(0xFFE1306C)),
    ProPlatformChipData("Facebook", "FB", "facebook.com", Color(0xFF3B82F6)),
    ProPlatformChipData("TikTok", "TT", "tiktok.com", Color(0xFF22D3EE)),
    ProPlatformChipData("X", "X", "x.com", Color(0xFFE5E7EB)),
    ProPlatformChipData("More 1000+", "+", "", DlProPalette.Violet, isMore = true)
)

@Composable
internal fun ProSegmentedSwitcher(
    selectedTab: Int,
    activeCount: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("downloader_segmented_switcher"),
        shape = RoundedCornerShape(16.dp),
        color = DlProPalette.PillTrack,
        border = BorderStroke(1.dp, DlProPalette.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SegmentedTabPill(
                label = "Downloader",
                badgeCount = 0,
                selected = selectedTab == 0,
                onClick = { onSelect(0) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("downloader_tab_main")
            )
            SegmentedTabPill(
                label = "Queue & History",
                badgeCount = activeCount,
                selected = selectedTab == 1,
                onClick = { onSelect(1) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("downloader_tab_queue")
            )
        }
    }
}

@Composable
private fun SegmentedTabPill(
    label: String,
    badgeCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgBrush = if (selected) {
        Brush.horizontalGradient(
            listOf(DlProPalette.Indigo.copy(alpha = 0.9f), DlProPalette.Violet.copy(alpha = 0.85f))
        )
    } else {
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgBrush)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Color.White else DlProPalette.TextSecondary
            )
            if (badgeCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) Color.White.copy(alpha = 0.22f) else DlProPalette.Cyan.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.White else DlProPalette.Cyan,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SmartClipboardBanner(
    clipboardUrl: String,
    onPasteAndFetch: () -> Unit,
    onDismiss: () -> Unit
) {
    val detected = remember(clipboardUrl) { MediaPlatformDetector.detectLinkType(clipboardUrl) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DlProPalette.Indigo.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, DlProPalette.Cyan.copy(alpha = 0.34f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("downloader_clipboard_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DlProPalette.Cyan.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = "Clipboard link detected",
                    tint = DlProPalette.Cyan,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Smart Clipboard • ${detected.badgeText}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DlProPalette.Cyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = clipboardUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = DlProPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DlProPalette.Indigo,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onPasteAndFetch)
                    .testTag("downloader_paste_and_fetch_btn")
            ) {
                Text(
                    text = "Paste & Fetch",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
internal fun ProPlatformChipsRow(
    onSelectDomain: (String) -> Unit,
    onShowAllPlatforms: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Supported Platforms",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = DlProPalette.TextSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PRO_PLATFORM_CHIPS.forEach { chip ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = DlProPalette.Card,
                    border = BorderStroke(1.dp, chip.accent.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (chip.isMore) onShowAllPlatforms()
                            else onSelectDomain("https://${chip.domain}")
                        }
                        .testTag("platform_chip_${chip.name.lowercase().replace(" ", "_")}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(chip.accent.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (chip.isMore) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = chip.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                Text(
                                    text = chip.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = chip.accent
                                )
                            }
                        }
                        Text(
                            text = chip.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = DlProPalette.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuickStatsAndRecentStrip(
    items: List<DownloadItemEntity>,
    onOpenItem: (DownloadItemEntity) -> Unit,
    onShareItem: (DownloadItemEntity) -> Unit,
    onOpenQueueTab: () -> Unit
) {
    val completed = remember(items) { items.filter { it.status == "COMPLETED" } }
    val active = remember(items) { items.count { it.status == "DOWNLOADING" || it.status == "QUEUED" } }
    val totalSavedBytes = remember(completed) { completed.sumOf { it.totalBytes.coerceAtLeast(it.downloadedBytes) } }
    val recentThree = remember(completed) { completed.sortedByDescending { it.updatedAtMs }.take(3) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Quick Stats Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatMiniPill("Saved", "${completed.size} files", DlProPalette.Emerald, Modifier.weight(1f))
            StatMiniPill("Active", "$active queued", DlProPalette.Cyan, Modifier.weight(1f))
            StatMiniPill("Library", formatBytes(totalSavedBytes), DlProPalette.Violet, Modifier.weight(1f))
        }

        // Recent Downloads Strip (last 3 items)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent Downloads",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DlProPalette.TextPrimary
            )
            TextButton(onClick = onOpenQueueTab) {
                Text("View all", color = DlProPalette.Cyan)
            }
        }

        if (recentThree.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, DlProPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DlProPalette.Indigo.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = DlProPalette.Indigo)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Your recent media appears here",
                            style = MaterialTheme.typography.titleSmall,
                            color = DlProPalette.TextPrimary
                        )
                        Text(
                            "Paste any video, reel, or audio link above for instant 1-tap open & share.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DlProPalette.TextSecondary
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recentThree.forEach { item ->
                    RecentDownloadCompactCard(
                        item = item,
                        onOpen = { onOpenItem(item) },
                        onShare = { onShareItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StatMiniPill(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.Border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = DlProPalette.TextSecondary)
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentDownloadCompactCard(
    item: DownloadItemEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MediaThumbnailBox(
                thumbnailUrl = item.thumbnailUrl,
                mediaType = item.mediaType,
                sizeDp = 52
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DlProPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = DlProPalette.Indigo.copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = item.qualityLabel.ifBlank { item.mediaType },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DlProPalette.Cyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (item.totalBytes > 0L) {
                        Text(
                            text = formatBytes(item.totalBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = DlProPalette.TextSecondary
                        )
                    }
                }
            }
            IconButton(onClick = onOpen) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open media", tint = DlProPalette.Cyan, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share media", tint = DlProPalette.TextSecondary, modifier = Modifier.size(19.dp))
            }
        }
    }
}

internal enum class QueueFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed"),
    AUDIO("Audio")
}

@Composable
internal fun ProQueueAndHistoryTab(
    items: List<DownloadItemEntity>,
    viewModel: DownloaderViewModel,
    onSendToTransfer: () -> Unit,
    onOpenItem: (DownloadItemEntity) -> Unit,
    onShareItem: (DownloadItemEntity) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(QueueFilter.ALL) }

    val filteredItems = remember(items, selectedFilter) {
        when (selectedFilter) {
            QueueFilter.ALL -> items
            QueueFilter.ACTIVE -> items.filter {
                it.status == "DOWNLOADING" || it.status == "QUEUED" || it.status == "PAUSED"
            }
            QueueFilter.COMPLETED -> items.filter { it.status == "COMPLETED" }
            QueueFilter.AUDIO -> items.filter {
                it.mediaType.equals("AUDIO", ignoreCase = true) ||
                    it.qualityLabel.contains("mp3", ignoreCase = true) ||
                    it.qualityLabel.contains("audio", ignoreCase = true)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("downloader_manager_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "queue_filter_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QueueFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    Surface(
                        shape = CircleShape,
                        color = if (selected) DlProPalette.Indigo.copy(alpha = 0.26f) else DlProPalette.Card,
                        border = BorderStroke(
                            1.dp,
                            if (selected) DlProPalette.Cyan.copy(alpha = 0.6f) else DlProPalette.Border
                        ),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { selectedFilter = filter }
                            .testTag("queue_filter_${filter.name.lowercase()}")
                    ) {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) DlProPalette.Cyan else DlProPalette.TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        if (filteredItems.isEmpty()) {
            item(key = "queue_empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = DlProPalette.Card,
                    border = BorderStroke(1.dp, DlProPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = DlProPalette.Indigo,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "No ${selectedFilter.label.lowercase()} downloads yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = DlProPalette.TextPrimary
                        )
                        Text(
                            text = "Active transfers and completed media appear here with speed, ETA, and 1-tap actions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DlProPalette.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                when (item.status) {
                    "DOWNLOADING", "QUEUED", "PAUSED" -> {
                        ProActiveDownloadCard(item = item, viewModel = viewModel)
                    }
                    "COMPLETED" -> {
                        ProCompletedDownloadCard(
                            item = item,
                            onOpen = { onOpenItem(item) },
                            onShare = { onShareItem(item) },
                            onSendTransfer = {
                                val file = item.savedPath?.let(::File)
                                if (file != null && file.exists()) {
                                    val uri = item.savedUri?.let(Uri::parse) ?: Uri.fromFile(file)
                                    PendingQuickShareHolder.offer(listOf(uri))
                                    onSendToTransfer()
                                }
                            },
                            onDelete = { viewModel.deleteItem(item) }
                        )
                    }
                    else -> {
                        ProFailedDownloadCard(item = item, viewModel = viewModel)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProActiveDownloadCard(
    item: DownloadItemEntity,
    viewModel: DownloaderViewModel
) {
    val speed = viewModel.getSpeed(item.id)
    val eta = viewModel.getEta(item.id)
    val rawFrac = if (item.totalBytes > 0L) {
        (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawFrac,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "dl_pro_progress_60fps"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaThumbnailBox(item.thumbnailUrl, item.mediaType, sizeDp = 56)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.qualityLabel} • ${formatBytes(item.downloadedBytes)} / ${if (item.totalBytes > 0L) formatBytes(item.totalBytes) else "Calculating…"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DlProPalette.TextSecondary
                    )
                    val telemetry = listOfNotNull(
                        speed.takeIf { it.isNotBlank() },
                        eta.takeIf { it.isNotBlank() }?.let { "ETA $it" },
                        if (item.status == "PAUSED") "Paused" else null
                    ).joinToString(" • ")
                    if (telemetry.isNotBlank()) {
                        Text(
                            text = telemetry,
                            style = MaterialTheme.typography.labelSmall,
                            color = DlProPalette.Cyan,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Row {
                    if (item.status == "DOWNLOADING") {
                        IconButton(onClick = { viewModel.pauseDownload(item.id) }) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause download", tint = DlProPalette.TextPrimary)
                        }
                    } else if (item.status == "PAUSED") {
                        IconButton(onClick = { viewModel.retryOrResume(item) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download", tint = DlProPalette.Cyan)
                        }
                    }
                    IconButton(onClick = { viewModel.cancelDownload(item.id) }) {
                        Icon(Icons.Rounded.Cancel, contentDescription = "Cancel download", tint = DlProPalette.Rose)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .weight(1f)
                        .height(7.dp)
                        .clip(CircleShape),
                    color = DlProPalette.Cyan,
                    trackColor = Color.White.copy(alpha = 0.08f),
                    strokeCap = StrokeCap.Round
                )
                Text(
                    text = "${(animatedProgress * 100f).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = DlProPalette.Cyan
                )
            }
        }
    }
}

@Composable
private fun ProCompletedDownloadCard(
    item: DownloadItemEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSendTransfer: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaThumbnailBox(item.thumbnailUrl, item.mediaType, sizeDp = 56)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = DlProPalette.Emerald.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DlProPalette.Emerald, modifier = Modifier.size(12.dp))
                                Text(item.qualityLabel.ifBlank { item.mediaType }, style = MaterialTheme.typography.labelSmall, color = DlProPalette.Emerald)
                            }
                        }
                        Text(
                            text = formatBytes(item.totalBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = DlProPalette.TextSecondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpen) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.Cyan)
                    Spacer(Modifier.width(4.dp))
                    Text("Open", color = DlProPalette.Cyan)
                }
                TextButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.TextPrimary)
                    Spacer(Modifier.width(4.dp))
                    Text("Share", color = DlProPalette.TextPrimary)
                }
                TextButton(onClick = onSendTransfer) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.Violet)
                    Spacer(Modifier.width(4.dp))
                    Text("Transfer", color = DlProPalette.Violet)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = DlProPalette.Rose)
                }
            }
        }
    }
}

@Composable
private fun ProFailedDownloadCard(
    item: DownloadItemEntity,
    viewModel: DownloaderViewModel
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.Rose.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MediaThumbnailBox(item.thumbnailUrl, item.mediaType, sizeDp = 48)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, color = DlProPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.errorMessage ?: item.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = DlProPalette.Rose,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { viewModel.retryOrResume(item) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Retry", tint = DlProPalette.Cyan)
            }
            IconButton(onClick = { viewModel.deleteItem(item) }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = DlProPalette.Rose)
            }
        }
    }
}

@Composable
private fun MediaThumbnailBox(
    thumbnailUrl: String?,
    mediaType: String,
    sizeDp: Int
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    listOf(DlProPalette.Indigo.copy(alpha = 0.25f), DlProPalette.Violet.copy(alpha = 0.2f))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (mediaType.equals("AUDIO", ignoreCase = true)) Icons.Rounded.GraphicEq else Icons.Rounded.Movie,
                contentDescription = null,
                tint = DlProPalette.Cyan,
                modifier = Modifier.size((sizeDp / 2).dp)
            )
        }
    }
}

internal fun openDownloadedMedia(context: Context, item: DownloadItemEntity) {
    item.savedUri?.let { uriStr ->
        runCatching {
            val uri = Uri.parse(uriStr)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
    }
}

internal fun shareDownloadedMedia(context: Context, item: DownloadItemEntity) {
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
}
