package com.example.feature.downloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DownloadItemEntity
import com.example.feature.home.formatBytes
import com.example.feature.media.BackgroundRemoverScreen
import com.example.feature.media.DocumentScannerScreen
import com.example.feature.media.GifAndVideoTrimmerScreen

internal enum class MediaHubTab(val label: String, val icon: ImageVector, val testTag: String) {
    DOWNLOAD("Download", Icons.Rounded.Download, "media_tab_download"),
    QUEUE("Queue", Icons.Rounded.Downloading, "media_tab_queue"),
    LIBRARY("Library", Icons.Rounded.VideoLibrary, "media_tab_library"),
    STUDIO("Studio", Icons.Rounded.AutoFixHigh, "media_tab_studio"),
    DOCTOR("Doctor", Icons.Rounded.HealthAndSafety, "media_tab_doctor")
}

internal enum class StudioSubTool(val title: String, val subtitle: String, val badge: String, val icon: ImageVector, val accent: Color) {
    TRIM_GIF("Video Trimmer & GIF", "Cut clips cleanly and export looping GIFs on-device.", "FFmpeg / Media", Icons.Rounded.ContentCut, DlProPalette.Cyan),
    BG_REMOVER("Background Remover", "Isolate subjects from photos with quick cutout presets.", "On-Device", Icons.Rounded.LayersClear, DlProPalette.Violet),
    DOC_SCANNER("Document Scanner", "Capture crisp pages, enhance contrast, and save PDFs.", "Camera / PDF", Icons.Rounded.DocumentScanner, DlProPalette.Emerald)
}

@Composable
internal fun MediaHubTabBar(
    selectedTab: MediaHubTab,
    queueBadgeCount: Int,
    libraryCount: Int,
    onSelect: (MediaHubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(16.dp))
            .background(DlProPalette.PillTrack)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        MediaHubTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val badge = when (tab) {
                MediaHubTab.QUEUE -> queueBadgeCount
                MediaHubTab.LIBRARY -> libraryCount
                else -> 0
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) DlProPalette.CardElevated else Color.Transparent,
                border = if (selected) BorderStroke(1.dp, DlProPalette.BorderIndigo) else null,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(tab) }
                    .testTag(tab.testTag)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) DlProPalette.Cyan else DlProPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) DlProPalette.TextPrimary else DlProPalette.TextSecondary,
                        maxLines = 1
                    )
                    if (badge > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (tab == MediaHubTab.QUEUE) DlProPalette.IndigoSolid else DlProPalette.Card)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = if (badge > 99) "99+" else badge.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MediaPresetStrip(
    selectedPreset: DownloadPresetSpec,
    onSelectPreset: (DownloadPresetSpec) -> Unit,
    onOpenBatchPaste: () -> Unit,
    modifier: Modifier = Modifier
) {
    val quickPresets = remember {
        listOf(
            DownloadPresetSpec.VIDEO_1080P,
            DownloadPresetSpec.VIDEO_720P,
            DownloadPresetSpec.AUDIO_MP3_320
        )
    }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(items = quickPresets, key = { it.id }) { preset ->
            val selected = preset == selectedPreset
            val accent = if (preset.mediaType == "AUDIO") DlProPalette.Amber else DlProPalette.Cyan
            Surface(
                shape = CircleShape,
                color = if (selected) accent.copy(alpha = 0.18f) else DlProPalette.PillTrack,
                border = BorderStroke(1.dp, if (selected) accent.copy(alpha = 0.7f) else DlProPalette.Border),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable { onSelectPreset(preset) }
                    .testTag("preset_${preset.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (preset.mediaType == "AUDIO") Icons.Rounded.LibraryMusic else Icons.Rounded.Download,
                        contentDescription = null,
                        tint = if (selected) accent else DlProPalette.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = preset.shortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) DlProPalette.TextPrimary else DlProPalette.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
        item(key = "batch_paste_btn") {
            Surface(
                shape = CircleShape,
                color = DlProPalette.Indigo.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onOpenBatchPaste)
                    .testTag("downloader_batch_paste_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlaylistAdd,
                        contentDescription = "Batch Links",
                        tint = DlProPalette.Indigo,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Batch",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DlProPalette.Indigo,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun BatchPasteLinksDialog(
    initialPreset: DownloadPresetSpec,
    onEnqueueBatch: (rawText: String, preset: DownloadPresetSpec) -> Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var rawText by remember { mutableStateOf("") }
    var preset by remember { mutableStateOf(initialPreset) }
    val detected = remember(rawText) { DownloaderRetryPolicy.extractBatchUrls(rawText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DlProPalette.Card,
        title = {
            Text(
                "Batch Paste Links",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = DlProPalette.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Paste multiple links separated by new lines, spaces, or commas. Duplicates are skipped automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DlProPalette.TextSecondary
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = { Text("https://...\nhttps://...", color = DlProPalette.TextSecondary) },
                    minLines = 4,
                    maxLines = 7,
                    shape = RoundedCornerShape(14.dp),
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
                        .testTag("batch_paste_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (detected.isEmpty()) "No valid links detected" else "${detected.size} link${if (detected.size == 1) "" else "s"} ready",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (detected.isEmpty()) DlProPalette.TextSecondary else DlProPalette.Emerald,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (clip.isNotBlank()) {
                                rawText = if (rawText.isBlank()) clip else "$rawText\n$clip"
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp), tint = DlProPalette.Cyan)
                        Spacer(Modifier.width(4.dp))
                        Text("Paste", color = DlProPalette.Cyan)
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DownloadPresetSpec.entries.forEach { spec ->
                        FilterChip(
                            selected = preset == spec,
                            onClick = { preset = spec },
                            label = { Text(spec.shortLabel, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DlProPalette.Indigo.copy(alpha = 0.22f),
                                selectedLabelColor = DlProPalette.TextPrimary
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = detected.isNotEmpty(),
                onClick = { onEnqueueBatch(rawText, preset) },
                colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White),
                modifier = Modifier.testTag("batch_queue_confirm_btn")
            ) {
                Text("Queue ${detected.size}")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = DlProPalette.TextSecondary) }
        }
    )
}

@Composable
internal fun PlaylistRangeExpressionBar(
    totalItems: Int,
    onApplyExpression: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expr by remember { mutableStateOf("") }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = expr,
            onValueChange = { expr = it },
            placeholder = { Text("Pick e.g. 1-5, 8 (of $totalItems)", color = DlProPalette.TextSecondary, style = MaterialTheme.typography.bodySmall) },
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
                .weight(1f)
                .testTag("playlist_expr_input")
        )
        Button(
            onClick = { onApplyExpression(expr) },
            enabled = expr.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("playlist_expr_apply_btn")
        ) {
            Text("Pick")
        }
    }
}

@Composable
internal fun QueueControlBannerCard(
    items: List<DownloadItemEntity>,
    retryMessages: Map<String, String>,
    progressPctOverrides: Map<String, Float> = emptyMap(),
    totalSpeedLabel: String = "",
    ultraSpeedEnabled: Boolean = true,
    hasNotificationPermission: Boolean = true,
    onToggleUltraSpeed: (Boolean) -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    onPauseAll: () -> Unit = {},
    onRetryAll: () -> Unit,
    onStopAll: () -> Unit,
    onClearOld: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val summary = remember(items, progressPctOverrides) {
        LargePlaylistBatchPlanner.computeBatchSummary(items, progressPctOverrides)
    }
    val active = summary.downloadingCount + summary.queuedCount
    val waiting = summary.waitingCount
    val failedOrPaused = summary.failedCount + summary.pausedCount
    val activeRetryNote = retryMessages.values.firstOrNull()

    val animatedOverall by animateFloatAsState(
        targetValue = summary.overallProgress,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "queue_overall_progress"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DlProPalette.Card,
        border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
        modifier = modifier
            .fillMaxWidth()
            .testTag("queue_control_banner_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!hasNotificationPermission) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DlProPalette.Amber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, DlProPalette.Amber.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onRequestNotificationPermission)
                        .testTag("queue_enable_notif_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Notifications blocked — tap to show progress bar",
                            style = MaterialTheme.typography.labelMedium,
                            color = DlProPalette.Amber,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Allow",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (summary.totalCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (summary.isAllDone) Icons.Rounded.CheckCircle else Icons.Rounded.Downloading,
                            contentDescription = null,
                            tint = if (summary.isAllDone) DlProPalette.Emerald else DlProPalette.Cyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = when {
                                    summary.hasActiveWork -> "Downloading ${summary.completedCount}/${summary.totalCount}"
                                    summary.isAllDone -> "All ${summary.completedCount} Completed"
                                    else -> "Queue (${summary.totalCount})"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = DlProPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subLine = listOfNotNull(
                                summary.activeTitle.takeIf { it.isNotBlank() },
                                totalSpeedLabel.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (subLine.isNotBlank()) {
                                Text(
                                    text = subLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DlProPalette.Cyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (ultraSpeedEnabled) DlProPalette.Emerald.copy(alpha = 0.16f) else DlProPalette.PillTrack,
                            border = BorderStroke(
                                1.dp,
                                if (ultraSpeedEnabled) DlProPalette.Emerald.copy(alpha = 0.55f) else DlProPalette.Border
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { onToggleUltraSpeed(!ultraSpeedEnabled) }
                                .testTag("queue_ultra_speed_toggle")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (ultraSpeedEnabled) "⚡ Fast" else "Standard",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ultraSpeedEnabled) DlProPalette.Emerald else DlProPalette.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = (if (summary.isAllDone) DlProPalette.Emerald else DlProPalette.Cyan).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "${(animatedOverall * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (summary.isAllDone) DlProPalette.Emerald else DlProPalette.Cyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { animatedOverall },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = if (summary.isAllDone) DlProPalette.Emerald else DlProPalette.Cyan,
                    trackColor = DlProPalette.Border,
                    strokeCap = StrokeCap.Round
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusParts = buildList {
                        if (active > 0) add("$active active")
                        if (summary.completedCount > 0) add("${summary.completedCount} done")
                        if (waiting > 0) add("$waiting waiting")
                        if (failedOrPaused > 0) add("$failedOrPaused stopped")
                    }
                    Text(
                        text = statusParts.joinToString(" · ").ifBlank { "Ready" },
                        style = MaterialTheme.typography.labelSmall,
                        color = DlProPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (summary.completedCount + failedOrPaused > 0) {
                        Surface(
                            shape = CircleShape,
                            color = DlProPalette.PillTrack,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onClearOld)
                                .testTag("queue_clear_old_btn")
                        ) {
                            Text(
                                text = "Clear Done",
                                style = MaterialTheme.typography.labelSmall,
                                color = DlProPalette.TextSecondary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (!activeRetryNote.isNullOrBlank()) {
                Text(
                    text = activeRetryNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = DlProPalette.Amber,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPauseAll,
                    enabled = active > 0,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, DlProPalette.Border),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("queue_pause_all_btn")
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = null, tint = DlProPalette.TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pause", color = DlProPalette.TextPrimary, maxLines = 1)
                }
                Button(
                    onClick = onRetryAll,
                    enabled = waiting + failedOrPaused > 0,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("queue_retry_all_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (summary.failedCount > 0) "Retry" else "Resume",
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onStopAll,
                    enabled = active > 0 || retryMessages.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, DlProPalette.Rose.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("queue_stop_all_btn")
                ) {
                    Icon(Icons.Rounded.StopCircle, contentDescription = null, tint = DlProPalette.Rose, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop", color = DlProPalette.Rose, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun MediaLibraryTab(
    items: List<DownloadItemEntity>,
    onOpenItem: (DownloadItemEntity) -> Unit,
    onShareItem: (DownloadItemEntity) -> Unit,
    onSendToTransfer: () -> Unit,
    onDeleteItem: (DownloadItemEntity) -> Unit,
    onOpenDownloadTab: () -> Unit,
    onOpenStudioTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf("ALL") }
    val completed = remember(items, filter) {
        items.filter { it.status == "COMPLETED" }.filter {
            filter == "ALL" || it.mediaType.equals(filter, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "library_filter_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL" to "All", "VIDEO" to "Video", "AUDIO" to "Audio", "PHOTOS" to "Photos").forEach { (id, label) ->
                    FilterChip(
                        selected = filter == id,
                        onClick = { filter = id },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DlProPalette.Cyan.copy(alpha = 0.2f),
                            selectedLabelColor = DlProPalette.TextPrimary
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        item(key = "library_studio_cta") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenStudioTab)
                    .testTag("library_open_studio_card")
            ) {
                Row(
                    modifier = Modifier
                        .background(Brush.horizontalGradient(listOf(DlProPalette.Indigo.copy(alpha = 0.14f), Color.Transparent)))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = DlProPalette.Violet, modifier = Modifier.size(22.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Edit in Media Studio", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DlProPalette.TextPrimary)
                        Text("Trim clips, make GIFs, remove backgrounds, or scan docs.", style = MaterialTheme.typography.bodySmall, color = DlProPalette.TextSecondary)
                    }
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open Media Studio", tint = DlProPalette.Cyan, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (completed.isEmpty()) {
            item(key = "library_empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = DlProPalette.Card,
                    border = BorderStroke(1.dp, DlProPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = DlProPalette.TextSecondary, modifier = Modifier.size(36.dp))
                        Text("No saved media yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DlProPalette.TextPrimary)
                        Text("Finished downloads will appear here for one-tap playback, sharing, and transfer.", style = MaterialTheme.typography.bodySmall, color = DlProPalette.TextSecondary)
                        Button(
                            onClick = onOpenDownloadTab,
                            colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Go to Download")
                        }
                    }
                }
            }
        } else {
            items(items = completed, key = { "lib_${it.id}" }) { item ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = DlProPalette.Card,
                    border = BorderStroke(1.dp, DlProPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DlProPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${item.mediaType} · ${item.qualityLabel} · ${formatBytes(item.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DlProPalette.TextSecondary,
                                    maxLines = 1
                                )
                            }
                            Text(item.platform, style = MaterialTheme.typography.labelSmall, color = DlProPalette.Cyan)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onOpenItem(item) },
                                border = BorderStroke(1.dp, DlProPalette.Border),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Open", color = DlProPalette.TextPrimary, maxLines = 1)
                            }
                            IconButton(onClick = { onShareItem(item) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share media", tint = DlProPalette.Cyan)
                            }
                            IconButton(onClick = onSendToTransfer) {
                                Icon(Icons.Rounded.Send, contentDescription = "Send to Transfer", tint = DlProPalette.Indigo)
                            }
                            IconButton(onClick = { onDeleteItem(item) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete media", tint = DlProPalette.Rose)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MediaStudioTab(
    modifier: Modifier = Modifier
) {
    var activeTool by remember { mutableStateOf<StudioSubTool?>(null) }

    if (activeTool != null) {
        BackHandler { activeTool = null }
        Column(modifier = modifier.fillMaxSize()) {
            Surface(
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, DlProPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { activeTool = null }, modifier = Modifier.testTag("studio_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Studio", tint = DlProPalette.TextPrimary)
                    }
                    Text(
                        text = activeTool?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = DlProPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTool) {
                    StudioSubTool.TRIM_GIF -> GifAndVideoTrimmerScreen()
                    StudioSubTool.BG_REMOVER -> BackgroundRemoverScreen()
                    StudioSubTool.DOC_SCANNER -> DocumentScannerScreen()
                    null -> Unit
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "studio_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Media Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = DlProPalette.TextPrimary)
                Text("On-device creative utilities unified inside one hub.", style = MaterialTheme.typography.bodySmall, color = DlProPalette.TextSecondary)
            }
        }
        items(items = StudioSubTool.entries, key = { it.name }) { tool ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, tool.accent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { activeTool = tool }
                    .testTag("studio_tool_${tool.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier
                        .background(Brush.horizontalGradient(listOf(tool.accent.copy(alpha = 0.12f), Color.Transparent)))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tool.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(tool.icon, contentDescription = tool.title, tint = tool.accent, modifier = Modifier.size(24.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DlProPalette.TextPrimary)
                            Surface(shape = CircleShape, color = tool.accent.copy(alpha = 0.15f)) {
                                Text(tool.badge, style = MaterialTheme.typography.labelSmall, color = tool.accent, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                            }
                        }
                        Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = DlProPalette.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MediaDoctorTab(
    diag: DownloaderDiagnosticsSnapshot,
    tempCacheBytes: Long,
    lastCacheCleanedLabel: String?,
    isBusyUpdating: Boolean,
    activeCount: Int,
    onUpdateEngine: () -> Unit,
    onReinstallEngine: () -> Unit,
    onCleanCache: () -> Unit,
    onStopBackgroundWorker: () -> Unit,
    onBuildReport: () -> String,
    onOpenFullDiagnostics: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "doctor_engine_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, DlProPalette.BorderIndigo),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Engine Health", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DlProPalette.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        StatusChip("yt-dlp", diag.ytdlReady, Modifier.weight(1f))
                        StatusChip("FFmpeg", diag.ffmpegReady, Modifier.weight(1f))
                        StatusChip("aria2c", diag.aria2cReady, Modifier.weight(1f))
                    }
                    Text(
                        text = "Version: ${diag.ytdlVersionName.ifBlank { diag.ytdlVersion.ifBlank { "Standby" } }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = DlProPalette.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onUpdateEngine,
                            enabled = !isBusyUpdating,
                            colors = ButtonDefaults.buttonColors(containerColor = DlProPalette.IndigoSolid, contentColor = Color.White),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("doctor_update_engine_btn")
                        ) {
                            Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Update", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onReinstallEngine,
                            enabled = !isBusyUpdating,
                            border = BorderStroke(1.dp, DlProPalette.Border),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("doctor_reinstall_engine_btn")
                        ) {
                            Text("Repair", color = DlProPalette.TextPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }

        item(key = "doctor_battery_cache_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, DlProPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Battery & Temp Cache", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DlProPalette.TextPrimary)
                    Text(
                        text = "Temporary download cache: ${formatBytes(tempCacheBytes)}" +
                            if (!lastCacheCleanedLabel.isNullOrBlank()) " · $lastCacheCleanedLabel" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = DlProPalette.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onCleanCache,
                            border = BorderStroke(1.dp, DlProPalette.Cyan.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("doctor_clean_cache_btn")
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = DlProPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clean Cache", color = DlProPalette.Cyan, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onStopBackgroundWorker,
                            border = BorderStroke(1.dp, DlProPalette.Rose.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("doctor_stop_worker_btn")
                        ) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null, tint = DlProPalette.Rose, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (activeCount > 0) "Stop ($activeCount)" else "Stop Worker", color = DlProPalette.Rose, maxLines = 1)
                        }
                    }
                }
            }
        }

        item(key = "doctor_logs_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DlProPalette.Card,
                border = BorderStroke(1.dp, DlProPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent Diagnostics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DlProPalette.TextPrimary)
                        Row {
                            TextButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("A2Z Diagnostics", onBuildReport()))
                                onShowMessage("Diagnostics report copied")
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy diagnostics", tint = DlProPalette.Cyan, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", color = DlProPalette.Cyan)
                            }
                            TextButton(onClick = onOpenFullDiagnostics) {
                                Text("Full Log", color = DlProPalette.Indigo)
                            }
                        }
                    }
                    val tailLogs = remember(diag.logs) { diag.logs.takeLast(10) }
                    if (tailLogs.isEmpty()) {
                        Text("No diagnostic warnings logged yet.", style = MaterialTheme.typography.bodySmall, color = DlProPalette.TextSecondary)
                    } else {
                        Surface(shape = RoundedCornerShape(12.dp), color = DlProPalette.PillTrack, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = tailLogs.joinToString("\n"),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = DlProPalette.TextSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, ready: Boolean, modifier: Modifier = Modifier) {
    val color = if (ready) DlProPalette.Emerald else DlProPalette.Amber
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = if (ready) "$label ✓" else "$label …",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}
