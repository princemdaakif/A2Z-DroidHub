package com.example.feature.downloader

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import java.io.File

internal object DlProPalette {
    val Bg = Color(0xFF0B0C10)
    val BgAlt = Color(0xFF0E1016)
    val Card = Color(0xFF14161D)
    val CardElevated = Color(0xFF1B1E28)
    val PillTrack = Color(0xFF101218)
    val Border = Color(0xFF222634)
    val BorderIndigo = Color(0xFF818CF8).copy(alpha = 0.36f)
    val Indigo = Color(0xFF818CF8)
    val IndigoSolid = Color(0xFF6366F1)
    val Violet = Color(0xFFA78BFA)
    val Cyan = Color(0xFF38BDF8)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Rose = Color(0xFFFB7185)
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
    HD_720("720p", "720p", Icons.Rounded.Hd, DlProPalette.Violet),
    AUDIO_MP3("mp3", "Audio MP3", Icons.Rounded.MusicNote, DlProPalette.Amber),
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
internal fun ProFormatPresetsLazyRow(
    selectedPreset: QuickFormatPreset,
    onSelect: (QuickFormatPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(QuickFormatPreset.entries, key = { it.id }) { preset ->
            val isSelected = selectedPreset == preset
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) preset.accent.copy(alpha = 0.20f) else DlProPalette.PillTrack,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) preset.accent.copy(alpha = 0.72f) else DlProPalette.Border
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(preset) }
                    .testTag("downloader_preset_${preset.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = preset.icon,
                        contentDescription = null,
                        tint = if (isSelected) preset.accent else DlProPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) DlProPalette.TextPrimary else DlProPalette.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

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
            listOf(DlProPalette.IndigoSolid, DlProPalette.Cyan.copy(alpha = 0.88f))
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
                    color = if (selected) Color.White.copy(alpha = 0.24f) else DlProPalette.Cyan.copy(alpha = 0.20f)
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
internal fun ProErrorCard(
    error: ClassifiedDownloadError,
    isUpdatingEngine: Boolean,
    onUpdateAndRetry: () -> Unit,
    onTryAlternateMode: () -> Unit,
    onOpenCookies: () -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    var showDetails by remember(error.rawLog) { mutableStateOf(false) }

    val accentColor = when (error.kind) {
        DownloaderErrorKind.ENGINE_UPDATE_NEEDED -> DlProPalette.Amber
        DownloaderErrorKind.SIGN_IN_REQUIRED -> DlProPalette.Indigo
        else -> DlProPalette.Rose
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("downloader_error_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(accentColor.copy(alpha = 0.07f))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = error.headline,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.TextPrimary
                    )
                    Text(
                        text = error.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = DlProPalette.TextSecondary
                    )
                }
            }

            // Contextual action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (error.kind) {
                    DownloaderErrorKind.ENGINE_UPDATE_NEEDED -> {
                        Button(
                            onClick = onUpdateAndRetry,
                            enabled = !isUpdatingEngine,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DlProPalette.IndigoSolid,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_error_update_retry_btn")
                        ) {
                            if (isUpdatingEngine) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Update & Retry", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onTryAlternateMode,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("downloader_error_alt_btn")
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Alt Mode", color = DlProPalette.Cyan)
                        }
                    }

                    DownloaderErrorKind.SIGN_IN_REQUIRED -> {
                        Button(
                            onClick = onTryAlternateMode,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DlProPalette.IndigoSolid,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_error_alt_btn")
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Try Alternate Mode", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenCookies,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("downloader_error_cookies_btn")
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Cookies", color = DlProPalette.Cyan)
                        }
                    }

                    DownloaderErrorKind.PRIVATE_OR_INVALID -> {
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DlProPalette.IndigoSolid,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_error_retry_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                        OutlinedButton(
                            onClick = onOpenCookies,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Cookies", color = DlProPalette.Cyan)
                        }
                    }

                    else -> {
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DlProPalette.IndigoSolid,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_error_retry_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                        OutlinedButton(
                            onClick = onUpdateAndRetry,
                            enabled = !isUpdatingEngine,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Update Engine", color = DlProPalette.Cyan)
                        }
                    }
                }
            }

            // Collapsible technical details toggle
            HorizontalDivider(color = DlProPalette.Border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showDetails = !showDetails }
                    .padding(vertical = 2.dp)
                    .testTag("downloader_error_details_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Technical details",
                    style = MaterialTheme.typography.labelMedium,
                    color = DlProPalette.TextSecondary
                )
                Icon(
                    imageVector = if (showDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle technical details",
                    tint = DlProPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DlProPalette.Bg,
                        border = BorderStroke(1.dp, DlProPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = error.rawLog,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = DlProPalette.TextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Video Downloader Log", error.rawLog))
                                Toast.makeText(context, "Technical log copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("downloader_error_copy_log_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy Log", color = DlProPalette.Cyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProMediaPreviewCard(
    preview: MediaPreviewResult,
    activeTab: DownloaderMediaTab,
    selectedQualityId: String,
    includeSubtitles: Boolean,
    saveFolderLabel: String,
    onSelectTab: (DownloaderMediaTab) -> Unit,
    onSelectQuality: (String) -> Unit,
    onToggleSubtitles: (Boolean) -> Unit,
    onDownloadNow: () -> Unit,
    onSwitchPlaylistMode: ((singleVideoOnly: Boolean) -> Unit)? = null,
    playlistSlot: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("downloader_preview_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // 16:9 High-Res Thumbnail Header with duration & platform pills
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(DlProPalette.CardElevated)
            ) {
                if (preview.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = preview.thumbnailUrl,
                        contentDescription = preview.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = DlProPalette.Indigo.copy(alpha = 0.6f),
                        modifier = Modifier
                            .size(52.dp)
                            .align(Alignment.Center)
                    )
                }

                // Bottom gradient scrim for readability
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )

                // Top-left platform pill (+ Alternate Mode / Playlist pill)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (preview.platformBadge.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.76f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = preview.platformBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DlProPalette.Cyan,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (preview.usedAlternateClient) {
                        Surface(
                            shape = CircleShape,
                            color = DlProPalette.IndigoSolid.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "Alt Mode",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Bottom-right duration pill
                if (preview.durationSec > 0L) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.82f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = if (preview.isPlaylist) "Total ${formatPreviewDuration(preview.durationSec)}" else formatPreviewDuration(preview.durationSec),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Title + channel + views/date metadata + optional Playlist/Single Video switch
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = preview.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = listOfNotNull(
                        preview.uploader.takeIf { it.isNotBlank() },
                        preview.viewCountText.takeIf { it.isNotBlank() },
                        preview.uploadDateText.takeIf { it.isNotBlank() }
                    )
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = DlProPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (preview.singleVideoFallbackUrl.isNotBlank() && onSwitchPlaylistMode != null) {
                        Surface(
                            shape = CircleShape,
                            color = DlProPalette.PillTrack,
                            border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { onSwitchPlaylistMode(preview.isPlaylist) }
                                .testTag("downloader_playlist_mode_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (preview.isPlaylist) Icons.Rounded.Movie else Icons.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    tint = DlProPalette.Cyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (preview.isPlaylist) "Switch to this single video only" else "Load full YouTube playlist instead",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DlProPalette.Cyan
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = DlProPalette.Border)

                // Unified Media Type Switcher (Video / Audio / Photos) — identical UX for single videos & playlists
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DownloaderMediaTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        val tabIcon = when (tab) {
                            DownloaderMediaTab.VIDEO -> Icons.Rounded.Movie
                            DownloaderMediaTab.AUDIO -> Icons.Rounded.MusicNote
                            DownloaderMediaTab.PHOTOS -> Icons.Rounded.Image
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) DlProPalette.Indigo.copy(alpha = 0.22f) else DlProPalette.PillTrack,
                            border = BorderStroke(
                                1.dp,
                                if (selected) DlProPalette.Cyan.copy(alpha = 0.72f) else DlProPalette.Border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectTab(tab) }
                                .testTag("downloader_media_tab_${tab.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = tabIcon,
                                    contentDescription = null,
                                    tint = if (selected) DlProPalette.Cyan else DlProPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) DlProPalette.TextPrimary else DlProPalette.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Interactive Quality & Format Selector Chips with smooth AnimatedContent
                val currentOptions = remember(preview, activeTab) {
                    when (activeTab) {
                        DownloaderMediaTab.VIDEO -> preview.videoOptions
                        DownloaderMediaTab.AUDIO -> preview.audioOptions
                        DownloaderMediaTab.PHOTOS -> {
                            if (preview.isPlaylist && preview.playlistItems.size > 1) {
                                buildList {
                                    add(
                                        MediaFormatOption(
                                            id = "photo_each",
                                            label = "Each Video Cover",
                                            formatSelector = preview.thumbnailUrl.ifBlank { preview.photoUrls.firstOrNull().orEmpty() },
                                            extension = "jpg",
                                            estimatedBytes = 180_000L
                                        )
                                    )
                                    preview.photoUrls.take(5).forEachIndexed { idx, url ->
                                        add(
                                            MediaFormatOption(
                                                id = "photo_$idx",
                                                label = if (idx == 0) "Playlist Cover" else "Cover #${idx + 1}",
                                                formatSelector = url,
                                                extension = "jpg",
                                                estimatedBytes = 180_000L
                                            )
                                        )
                                    }
                                }
                            } else {
                                preview.photoUrls.mapIndexed { idx, url ->
                                    val label = when {
                                        url.contains("maxresdefault") -> "Max HD Cover"
                                        url.contains("sddefault") -> "SD Cover"
                                        url.contains("hqdefault") -> "HQ Cover"
                                        else -> "Photo #${idx + 1}"
                                    }
                                    MediaFormatOption("photo_$idx", label, url, "jpg", 180_000L)
                                }
                            }
                        }
                    }
                }

                val selectedOption = remember(currentOptions, selectedQualityId) {
                    currentOptions.firstOrNull { it.id == selectedQualityId } ?: currentOptions.firstOrNull()
                }

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "media_tab_options_anim"
                ) { tab ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = when (tab) {
                                DownloaderMediaTab.VIDEO -> if (preview.isPlaylist) "Video Quality (applies to selected videos)" else "Select Video Quality"
                                DownloaderMediaTab.AUDIO -> if (preview.isPlaylist) "Audio Format (extracts audio for each video)" else "Select Audio Format"
                                DownloaderMediaTab.PHOTOS -> if (preview.isPlaylist) "Photo / Thumbnail Format (JPG)" else "Select Cover Photo"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DlProPalette.TextSecondary
                        )
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(currentOptions, key = { "${tab.name}_${it.id}" }) { opt ->
                                val isSelected = selectedOption?.id == opt.id
                                val sizeLabel = if (opt.estimatedBytes > 0L) formatBytes(opt.estimatedBytes) else ""
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) DlProPalette.Cyan.copy(alpha = 0.16f) else DlProPalette.PillTrack,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) DlProPalette.Cyan.copy(alpha = 0.78f) else DlProPalette.Border
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectQuality(opt.id) }
                                        .testTag("downloader_quality_${opt.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = opt.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) DlProPalette.TextPrimary else DlProPalette.TextSecondary
                                        )
                                        Text(
                                            text = if (sizeLabel.isNotBlank()) {
                                                "${opt.extension.uppercase()} · ~$sizeLabel"
                                            } else {
                                                opt.extension.uppercase()
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) DlProPalette.Cyan else DlProPalette.TextSecondary.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }

                        if (tab == DownloaderMediaTab.VIDEO) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Subtitles,
                                        contentDescription = null,
                                        tint = DlProPalette.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Include English / auto subtitles",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DlProPalette.TextSecondary
                                    )
                                }
                                Switch(
                                    checked = includeSubtitles,
                                    onCheckedChange = onToggleSubtitles,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = DlProPalette.IndigoSolid
                                    )
                                )
                            }
                        }
                    }
                }

                if (playlistSlot != null) {
                    HorizontalDivider(color = DlProPalette.Border)
                    playlistSlot()
                }

                val selectedCount = preview.playlistItems.count { it.selected }
                val totalEstBytes = (selectedOption?.estimatedBytes ?: 0L) * selectedCount.coerceAtLeast(1)

                // Save Destination + Batch Estimate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = DlProPalette.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Saves to $saveFolderLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = DlProPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selectedCount > 1 && totalEstBytes > 0L) {
                        Text(
                            text = "Est. ~${formatBytes(totalEstBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DlProPalette.Cyan
                        )
                    }
                }

                // Prominent 1-Tap Download Now CTA
                val noun = when (activeTab) {
                    DownloaderMediaTab.VIDEO -> if (selectedCount == 1) "Video" else "Videos"
                    DownloaderMediaTab.AUDIO -> if (selectedCount == 1) "Audio" else "Audios"
                    DownloaderMediaTab.PHOTOS -> if (selectedCount == 1) "Photo" else "Photos"
                }
                val qualShort = selectedOption?.label?.substringBefore(" (")?.take(12).orEmpty()
                val downloadLabel = when {
                    preview.playlistItems.size > 1 && selectedCount == 0 -> "Select Playlist Items First"
                    preview.playlistItems.size > 1 -> "Download $selectedCount $noun ($qualShort)"
                    qualShort.isNotBlank() -> "Download $noun ($qualShort)"
                    else -> "Download Now"
                }
                val canStartDownload = preview.playlistItems.size <= 1 || selectedCount > 0

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (canStartDownload) {
                                Brush.horizontalGradient(listOf(DlProPalette.IndigoSolid, DlProPalette.Cyan))
                            } else {
                                Brush.horizontalGradient(listOf(DlProPalette.CardElevated, DlProPalette.CardElevated))
                            }
                        )
                        .clickable(enabled = canStartDownload, onClick = onDownloadNow)
                        .testTag("downloader_big_download_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = if (canStartDownload) Color.White else DlProPalette.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = downloadLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (canStartDownload) Color.White else DlProPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun StickyLiveQueueBanner(
    summary: PlaylistBatchSummary,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = summary.hasActiveWork,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        val animatedPct by animateFloatAsState(
            targetValue = summary.overallProgress,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "sticky_live_queue_pct"
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DlProPalette.Card,
            border = BorderStroke(1.dp, DlProPalette.Cyan.copy(alpha = 0.52f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenQueue)
                .testTag("downloader_sticky_live_queue_banner")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(DlProPalette.Indigo.copy(alpha = 0.14f), DlProPalette.Cyan.copy(alpha = 0.08f))
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Downloading,
                        contentDescription = null,
                        tint = DlProPalette.Cyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Queue: ${summary.completedCount}/${summary.totalCount} done • ${(animatedPct * 100f).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = DlProPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (summary.activeTitle.isNotBlank()) {
                            Text(
                                text = summary.activeTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = DlProPalette.Cyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = "View Queue",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = DlProPalette.Cyan
                    )
                }
                LinearProgressIndicator(
                    progress = { animatedPct },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = DlProPalette.Cyan,
                    trackColor = DlProPalette.Border,
                    strokeCap = StrokeCap.Round
                )
            }
        }
    }
}

private fun formatPreviewDuration(sec: Long): String {
    val mins = sec / 60
    val s = sec % 60
    return if (mins >= 60) {
        val h = mins / 60
        val m = mins % 60
        String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", mins, s)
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
        color = DlProPalette.Indigo.copy(alpha = 0.12f),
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
                    .background(DlProPalette.Cyan.copy(alpha = 0.16f)),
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
                color = DlProPalette.IndigoSolid,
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
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(PRO_PLATFORM_CHIPS, key = { it.name }) { chip ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = DlProPalette.Card,
                    border = BorderStroke(1.dp, DlProPalette.Border),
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
                                .background(chip.accent.copy(alpha = 0.16f)),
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatMiniPill("Saved", "${completed.size} files", DlProPalette.Emerald, Modifier.weight(1f))
            StatMiniPill("Active", "$active queued", DlProPalette.Cyan, Modifier.weight(1f))
            StatMiniPill("Library", formatBytes(totalSavedBytes), DlProPalette.Indigo, Modifier.weight(1f))
        }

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
                            "Share directly from YouTube, Instagram, or TikTok to auto-fill and analyze instantly.",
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
                        color = DlProPalette.Indigo.copy(alpha = 0.20f)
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
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play media", tint = DlProPalette.Cyan, modifier = Modifier.size(20.dp))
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
    AUDIO("Audio"),
    PHOTOS("Photos")
}

@Composable
internal fun ProQueueAndHistoryTab(
    items: List<DownloadItemEntity>,
    viewModel: DownloaderViewModel,
    onSendToTransfer: () -> Unit,
    onOpenItem: (DownloadItemEntity) -> Unit,
    onShareItem: (DownloadItemEntity) -> Unit
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf(QueueFilter.ALL) }

    val filteredItems = remember(items, selectedFilter) {
        when (selectedFilter) {
            QueueFilter.ALL -> items
            QueueFilter.ACTIVE -> items.filter {
                it.status == "DOWNLOADING" || it.status == "QUEUED" || it.status == "PAUSED" ||
                    it.status == "WAITING_WIFI" || it.status == "WAITING_NETWORK"
            }
            QueueFilter.COMPLETED -> items.filter { it.status == "COMPLETED" }
            QueueFilter.AUDIO -> items.filter {
                it.mediaType.equals("AUDIO", ignoreCase = true) ||
                    it.qualityLabel.contains("mp3", ignoreCase = true) ||
                    it.qualityLabel.contains("audio", ignoreCase = true)
            }
            QueueFilter.PHOTOS -> items.filter {
                it.mediaType.equals("PHOTOS", ignoreCase = true) ||
                    it.mediaType.equals("PHOTO", ignoreCase = true)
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
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(QueueFilter.entries, key = { it.name }) { filter ->
                    val selected = selectedFilter == filter
                    Surface(
                        shape = CircleShape,
                        color = if (selected) DlProPalette.Indigo.copy(alpha = 0.24f) else DlProPalette.Card,
                        border = BorderStroke(
                            1.dp,
                            if (selected) DlProPalette.Cyan.copy(alpha = 0.65f) else DlProPalette.Border
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable { selectedFilter = filter }
                            .testTag("queue_filter_${filter.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) DlProPalette.Cyan else DlProPalette.TextSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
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
                            text = "Active downloads show live MB/s, ETA, and progress; finished files have 1-tap Play, Share & Open Folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DlProPalette.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                when (item.status) {
                    "DOWNLOADING", "QUEUED", "PAUSED", "WAITING_WIFI", "WAITING_NETWORK" -> {
                        ProActiveDownloadCard(item = item, viewModel = viewModel)
                    }
                    "COMPLETED" -> {
                        ProCompletedDownloadCard(
                            item = item,
                            onPlay = { onOpenItem(item) },
                            onShare = { onShareItem(item) },
                            onOpenFolder = { openDownloadsFolder(context) },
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
    val pctOverride = viewModel.getProgressPct(item.id)
    val rawFrac = when {
        pctOverride != null && pctOverride > 0f -> (pctOverride / 100f).coerceIn(0f, 1f)
        item.totalBytes > 0L -> (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = rawFrac,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "dl_pro_progress_60fps"
    )

    val statusColor = when (item.status) {
        "DOWNLOADING" -> DlProPalette.Cyan
        "QUEUED" -> DlProPalette.Indigo
        "WAITING_WIFI", "WAITING_NETWORK" -> DlProPalette.Amber
        else -> DlProPalette.TextSecondary
    }
    val statusBadge = when (item.status) {
        "DOWNLOADING" -> "Downloading"
        "QUEUED" -> "Queued"
        "WAITING_WIFI" -> "Waiting Wi-Fi"
        "WAITING_NETWORK" -> "Retrying"
        "PAUSED" -> "Paused"
        else -> item.status
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.42f)),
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = statusColor.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "$statusBadge · ${item.qualityLabel.ifBlank { item.mediaType }}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = if (item.totalBytes > 0L) {
                                "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}"
                            } else {
                                "Preparing…"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = DlProPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val telemetry = listOfNotNull(
                        speed.takeIf { it.isNotBlank() },
                        eta.takeIf { it.isNotBlank() }?.let { "ETA $it" },
                        item.errorMessage?.takeIf { item.status == "WAITING_WIFI" || item.status == "WAITING_NETWORK" }
                    ).joinToString(" • ")
                    if (telemetry.isNotBlank()) {
                        Text(
                            text = telemetry,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row {
                    if (item.status == "DOWNLOADING") {
                        IconButton(onClick = { viewModel.pauseDownload(item.id) }) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause download", tint = DlProPalette.TextPrimary)
                        }
                    } else {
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
                    color = statusColor,
                    trackColor = DlProPalette.Border,
                    strokeCap = StrokeCap.Round
                )
                Text(
                    text = "${(animatedProgress * 100f).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
        }
    }
}

@Composable
private fun ProCompletedDownloadCard(
    item: DownloadItemEntity,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onOpenFolder: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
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

            HorizontalDivider(color = DlProPalette.Border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onPlay) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.Cyan)
                    Spacer(Modifier.width(4.dp))
                    Text("Play", color = DlProPalette.Cyan)
                }
                TextButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.TextPrimary)
                    Spacer(Modifier.width(4.dp))
                    Text("Share", color = DlProPalette.TextPrimary)
                }
                TextButton(onClick = onOpenFolder) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.Indigo)
                    Spacer(Modifier.width(4.dp))
                    Text("Folder", color = DlProPalette.Indigo)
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
            IconButton(onClick = { viewModel.retryWithAlternateClient(item) }) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = "Retry in Alternate Mode", tint = DlProPalette.Indigo)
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
                    listOf(DlProPalette.Indigo.copy(alpha = 0.22f), DlProPalette.Cyan.copy(alpha = 0.16f))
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
    val mime = when {
        item.mediaType.equals("AUDIO", ignoreCase = true) -> "audio/*"
        item.mediaType.equals("PHOTOS", ignoreCase = true) -> "image/*"
        else -> "video/*"
    }
    item.savedUri?.let { uriStr ->
        runCatching {
            val uri = Uri.parse(uriStr)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(Uri.parse(uriStr), "*/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            }
        }
    }
}

internal fun openDownloadsFolder(context: Context) {
    runCatching {
        context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
    }.onFailure {
        Toast.makeText(context, "Saved in Downloads/A2Z-DroidHub", Toast.LENGTH_SHORT).show()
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
