package com.example.feature.downloader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens

/**
 * Shared floating quality-picker card used by both:
 * 1. [QuickDownloadActivity] (floating Share overlay without leaving the source app)
 * 2. [DownloaderScreen] (in-app "Ask quality before download" prompt)
 */
@Composable
fun QuickDownloadFloatingBackdrop(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // Swallow clicks inside the floating card
                )
        ) {
            content()
        }
    }
}

@Composable
fun QuickDownloadSheetContent(
    title: String,
    url: String,
    isLoading: Boolean,
    loadingMessage: String,
    preview: MediaPreviewResult?,
    error: ClassifiedDownloadError?,
    initialTab: DownloaderMediaTab = DownloaderMediaTab.VIDEO,
    defaultQuality: String = "best",
    audioFormat: String = "mp3",
    showOpenAppAction: Boolean = false,
    onRetry: () -> Unit = {},
    onOpenInFullApp: () -> Unit = {},
    onDismiss: () -> Unit,
    onDownload: (
        preview: MediaPreviewResult,
        tab: DownloaderMediaTab,
        option: MediaFormatOption,
        singleVideoOnly: Boolean
    ) -> Unit
) {
    val t = droidHubTokens()
    val emerald = Color(0xFF10B981)
    val cobaltBorder = t.divider
    val cardBg = t.card
    val elevatedBg = t.cardSub

    var selectedTab by remember(preview?.sourceUrl, initialTab) {
        val smartTab = if (preview != null) {
            when {
                initialTab == DownloaderMediaTab.AUDIO -> DownloaderMediaTab.AUDIO
                initialTab == DownloaderMediaTab.PHOTOS && buildQualityPickerOptions(preview, DownloaderMediaTab.PHOTOS).isNotEmpty() -> DownloaderMediaTab.PHOTOS
                preview.videoOptions.isNotEmpty() -> DownloaderMediaTab.VIDEO
                preview.audioOptions.isNotEmpty() -> DownloaderMediaTab.AUDIO
                preview.photoUrls.isNotEmpty() -> DownloaderMediaTab.PHOTOS
                else -> initialTab
            }
        } else {
            initialTab
        }
        mutableStateOf(smartTab)
    }

    var singleVideoOnly by remember(preview?.sourceUrl) {
        mutableStateOf(preview?.isPlaylist == true && preview.singleVideoFallbackUrl.isNotBlank())
    }

    val options = remember(preview, selectedTab) {
        if (preview == null) emptyList() else buildQualityPickerOptions(preview, selectedTab)
    }

    var selectedOptionId by remember(preview?.sourceUrl, selectedTab) {
        mutableStateOf(
            buildDefaultSelectedOptionId(
                options = options,
                tab = selectedTab,
                defaultQuality = defaultQuality,
                audioFormat = audioFormat
            )
        )
    }

    LaunchedEffect(options, selectedTab) {
        if (options.isNotEmpty() && options.none { it.id == selectedOptionId }) {
            selectedOptionId = buildDefaultSelectedOptionId(
                options = options,
                tab = selectedTab,
                defaultQuality = defaultQuality,
                audioFormat = audioFormat
            )
        }
    }

    val selectedOption = options.firstOrNull { it.id == selectedOptionId } ?: options.firstOrNull()
    val platformBadge = preview?.platformBadge?.ifBlank { null }
        ?: MediaPlatformDetector.detectPlatform(url).takeIf { it.isNotBlank() && it != "Web" }
        ?: "Link"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qd_sheet_card"),
        shape = RoundedCornerShape(24.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cobaltBorder),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Grabber handle
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(t.textSecondary.copy(alpha = 0.35f))
            )

            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = emerald.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HighQuality,
                                contentDescription = null,
                                tint = emerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = platformBadge,
                                color = emerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = DroidHubType.cardTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("qd_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close quick download",
                        tint = t.textSecondary
                    )
                }
            }

            when {
                isLoading -> {
                    Surface(
                        shape = DroidHubShapes.InnerCard,
                        color = elevatedBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qd_loading_state")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                color = emerald,
                                trackColor = emerald.copy(alpha = 0.18f),
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = loadingMessage.ifBlank { "Analyzing link & available qualities..." },
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = url,
                                    style = DroidHubType.caption,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                error != null -> {
                    Surface(
                        shape = DroidHubShapes.InnerCard,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qd_error_state")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = error.headline,
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary
                                )
                            }
                            Text(
                                text = error.explanation,
                                style = DroidHubType.caption,
                                color = t.textSecondary
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showOpenAppAction) {
                            OutlinedButton(
                                onClick = onOpenInFullApp,
                                shape = DroidHubShapes.Pill,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("qd_open_app_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Open Hub", maxLines = 1)
                            }
                        }
                        Button(
                            onClick = onRetry,
                            shape = DroidHubShapes.Pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = emerald,
                                contentColor = Color(0xFF042F2E)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("qd_retry_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Retry", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                preview != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Media preview summary card
                        Surface(
                        shape = DroidHubShapes.InnerCard,
                        color = elevatedBg,
                        border = BorderStroke(1.dp, cobaltBorder.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 88.dp, height = 56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(t.heroCard.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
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
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = emerald,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                val durText = formatDurationShort(preview.durationSec)
                                if (durText.isNotBlank()) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = durText,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = preview.title.ifBlank { "Ready to download" },
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val metaLine = buildList {
                                    if (preview.uploader.isNotBlank()) add(preview.uploader)
                                    if (preview.isPlaylist && preview.playlistItems.size > 1) {
                                        add("${preview.playlistItems.size} items")
                                    } else if (preview.viewCountText.isNotBlank()) {
                                        add(preview.viewCountText)
                                    }
                                }.joinToString(" • ")
                                if (metaLine.isNotBlank()) {
                                    Text(
                                        text = metaLine,
                                        style = DroidHubType.caption,
                                        color = t.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Playlist single-vs-all toggle when applicable
                    AnimatedVisibility(
                        visible = preview.isPlaylist && preview.playlistItems.size > 1,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                contentDescription = null,
                                tint = t.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            QuickScopeChip(
                                label = "This item only",
                                selected = singleVideoOnly,
                                onClick = { singleVideoOnly = true },
                                emerald = emerald,
                                modifier = Modifier.testTag("qd_scope_single")
                            )
                            QuickScopeChip(
                                label = "All (${preview.playlistItems.size})",
                                selected = !singleVideoOnly,
                                onClick = { singleVideoOnly = false },
                                emerald = emerald,
                                modifier = Modifier.testTag("qd_scope_playlist")
                            )
                        }
                    }

                    // Media type tabs (Video / Audio / Image)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(elevatedBg)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        QuickTypeTab(
                            label = "Video",
                            icon = Icons.Rounded.Videocam,
                            selected = selectedTab == DownloaderMediaTab.VIDEO,
                            enabled = preview.videoOptions.isNotEmpty(),
                            emerald = emerald,
                            onClick = { selectedTab = DownloaderMediaTab.VIDEO },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qd_tab_video")
                        )
                        QuickTypeTab(
                            label = "Audio",
                            icon = Icons.Rounded.Audiotrack,
                            selected = selectedTab == DownloaderMediaTab.AUDIO,
                            enabled = preview.audioOptions.isNotEmpty() || preview.videoOptions.isNotEmpty(),
                            emerald = emerald,
                            onClick = { selectedTab = DownloaderMediaTab.AUDIO },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qd_tab_audio")
                        )
                        QuickTypeTab(
                            label = "Image",
                            icon = Icons.Rounded.Image,
                            selected = selectedTab == DownloaderMediaTab.PHOTOS,
                            enabled = preview.photoUrls.isNotEmpty() || preview.thumbnailUrl.isNotBlank(),
                            emerald = emerald,
                            onClick = { selectedTab = DownloaderMediaTab.PHOTOS },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qd_tab_photos")
                        )
                    }

                    // Quality option rows (scrollable so small screens / large fonts stay crisp)
                    if (options.isEmpty()) {
                        Surface(
                            shape = DroidHubShapes.InnerCard,
                            color = elevatedBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No ${selectedTab.label.lowercase()} options available for this link.",
                                style = DroidHubType.caption,
                                color = t.textSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            options.forEach { option ->
                                val isSelected = option.id == selectedOption?.id
                                QuickQualityOptionRow(
                                    option = option,
                                    selected = isSelected,
                                    emerald = emerald,
                                    onClick = { selectedOptionId = option.id },
                                    modifier = Modifier.testTag("qd_option_${option.id}")
                                )
                            }
                        }
                    }
                    }

                    // Footer actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showOpenAppAction) {
                            TextButton(
                                onClick = onOpenInFullApp,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("qd_open_app_btn")
                            ) {
                                Text("Open Hub", color = t.textSecondary, maxLines = 1)
                            }
                        } else {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Cancel", color = t.textSecondary, maxLines = 1)
                            }
                        }

                        Button(
                            onClick = {
                                if (selectedOption != null) {
                                    onDownload(preview, selectedTab, selectedOption, singleVideoOnly)
                                }
                            },
                            enabled = selectedOption != null,
                            shape = DroidHubShapes.Pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = emerald,
                                contentColor = Color(0xFF042F2E),
                                disabledContainerColor = emerald.copy(alpha = 0.25f),
                                disabledContentColor = Color.White.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("qd_start_download_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            val sizeSuffix = selectedOption?.let { opt ->
                                val sizeLabel = formatFileSizeEstimate(opt.estimatedBytes)
                                if (sizeLabel != "Auto size") " • $sizeLabel" else ""
                            }.orEmpty()
                            Text(
                                text = "Download$sizeSuffix",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (showOpenAppAction) {
                        Text(
                            text = "Downloads run in the background — you'll stay right in this app.",
                            style = DroidHubType.caption,
                            color = t.textSecondary,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTypeTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    emerald: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val bg = if (selected) emerald.copy(alpha = 0.18f) else Color.Transparent
    val fg = when {
        selected -> emerald
        enabled -> t.textSecondary
        else -> t.textSecondary.copy(alpha = 0.35f)
    }
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = if (selected) BorderStroke(1.dp, emerald.copy(alpha = 0.45f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = fg,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickScopeChip(
    label: String,
    selected: Boolean,
    emerald: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) emerald.copy(alpha = 0.18f) else t.cardSub,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) emerald else t.divider
        )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) emerald else t.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickQualityOptionRow(
    option: MediaFormatOption,
    selected: Boolean,
    emerald: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val sizeText = formatFileSizeEstimate(option.estimatedBytes)
    val subtitleHint = when {
        option.height >= 2160 -> "Ultra HD"
        option.height >= 1440 -> "Quad HD"
        option.height >= 1080 -> "Full HD"
        option.height >= 720 -> "HD"
        option.height >= 480 -> "SD"
        option.height > 0 -> "Data saver"
        option.extension.equals("mp3", ignoreCase = true) -> "Universal audio"
        option.extension.equals("m4a", ignoreCase = true) -> "Compact AAC audio"
        option.extension.equals("opus", ignoreCase = true) -> "High-efficiency audio"
        option.extension.equals("jpg", ignoreCase = true) -> "High-res image"
        else -> "Best available"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) emerald.copy(alpha = 0.12f) else t.cardSub,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) emerald else t.divider.copy(alpha = 0.65f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (selected) "Selected" else "Not selected",
                tint = if (selected) emerald else t.textSecondary.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.label,
                    style = DroidHubType.itemTitle,
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleHint,
                    style = DroidHubType.caption,
                    color = t.textSecondary,
                    maxLines = 1
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selected) emerald.copy(alpha = 0.22f) else t.background
            ) {
                Text(
                    text = option.extension.uppercase(),
                    color = if (selected) emerald else t.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Text(
                text = sizeText,
                style = DroidHubType.caption,
                color = if (selected) emerald else t.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
