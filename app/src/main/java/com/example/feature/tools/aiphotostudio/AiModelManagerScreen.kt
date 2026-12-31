package com.example.feature.tools.aiphotostudio

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

private enum class ModelFilterChip(val label: String) {
    ALL("All"),
    LITE("<100 MB Lite"),
    INSTALLED("Installed"),
    ONNX("ONNX"),
    TFLITE("TFLite")
}

@Composable
fun AiModelManagerScreen(
    modelsState: Map<AiModelId, AiModelState>,
    capabilities: HardwareCapabilities,
    accelerationMode: AccelerationMode,
    hasActivePhoto: Boolean,
    onBack: () -> Unit,
    onOpenHub: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onSetAccelerationMode: (AccelerationMode) -> Unit,
    onDownloadOrUpdate: (AiModelId) -> Unit,
    onDownloadLitePack: () -> Unit,
    onCancelDownload: (AiModelId) -> Unit,
    onDeleteModel: (AiModelId) -> Unit,
    onImportLocalModel: (AiModelId) -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiStudioColors.current
    var activeFilter by remember { mutableStateOf(ModelFilterChip.ALL) }

    val totalInstalledBytes = remember(modelsState) {
        modelsState.values.sumOf { it.actualSizeBytes }
    }
    val installedCount = remember(modelsState) {
        modelsState.values.count {
            it.status == ModelInstallStatus.INSTALLED || it.status == ModelInstallStatus.UPDATE_AVAILABLE
        }
    }

    val filteredModels = remember(activeFilter, modelsState) {
        when (activeFilter) {
            ModelFilterChip.ALL -> AiModelId.entries
            ModelFilterChip.LITE -> AiModelId.entries.filter { it.isUnder100Mb }
            ModelFilterChip.INSTALLED -> AiModelId.entries.filter { spec ->
                val st = modelsState[spec]?.status
                st == ModelInstallStatus.INSTALLED || st == ModelInstallStatus.UPDATE_AVAILABLE
            }
            ModelFilterChip.ONNX -> AiModelId.entries.filter { it.runtime == AiModelRuntime.ONNX }
            ModelFilterChip.TFLITE -> AiModelId.entries.filter { it.runtime == AiModelRuntime.TFLITE }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        bottomBar = {
            StudioBottomNavBar(
                currentDestination = StudioDestination.MODEL_MANAGER,
                hasActivePhoto = hasActivePhoto,
                onSelectHub = onOpenHub,
                onSelectWorkspace = onOpenWorkspace,
                onSelectModels = {}
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .testTag("ai_model_manager_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "mm_header") {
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
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_mm_back_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = colors.textPrimary
                                )
                            }
                            Column {
                                Text(
                                    text = "AI Model Manager",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "100% Offline • $installedCount/${AiModelId.entries.size} installed • Disk used: ${formatMb(totalInstalledBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onCheckUpdates,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.accentCyan),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ai_mm_check_updates_btn")
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = colors.accentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Updates", color = colors.accentCyan)
                        }
                    }
                }

                // Hardware, Storage & RAM Diagnostics + CPU/GPU selector
                item(key = "mm_hardware_card") {
                    val totalStorage = capabilities.totalStorageMb.coerceAtLeast(1L)
                    val usedStorage = (totalStorage - capabilities.availStorageMb).coerceAtLeast(0L)
                    val storageUsedFrac = if (capabilities.totalStorageMb > 0L) {
                        (usedStorage.toFloat() / totalStorage.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val storageLow = capabilities.availStorageMb in 1L..299L

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier.testTag("ai_mm_hardware_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StudioGradientIconBadge(
                                    icon = Icons.Rounded.Memory,
                                    startColor = colors.accentCyan,
                                    endColor = colors.accentPurple,
                                    size = 40.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "On-Device Runtime & Memory Guard",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "RAM: ${capabilities.availRamMb} MB free / ${capabilities.totalRamMb} MB • Tile ${capabilities.recommendedTileSize}px • ${capabilities.supportedAbis.firstOrNull() ?: "arm64"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            // Device Storage Meter
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (storageLow) colors.accentWarning.copy(alpha = 0.6f) else colors.border
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Storage,
                                                contentDescription = "Device Storage",
                                                tint = if (storageLow) colors.accentWarning else colors.accentCyan,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (capabilities.totalStorageMb > 0L) {
                                                    "Storage: ${formatStorageMb(capabilities.availStorageMb)} free of ${formatStorageMb(capabilities.totalStorageMb)}"
                                                } else {
                                                    "Models folder: ${formatMb(totalInstalledBytes)}"
                                                },
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.textPrimary
                                            )
                                        }
                                        Text(
                                            text = "AI Packs: ${formatMb(totalInstalledBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accentCyan
                                        )
                                    }
                                    if (capabilities.totalStorageMb > 0L) {
                                        LinearProgressIndicator(
                                            progress = { storageUsedFrac },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(CircleShape),
                                            color = if (storageLow) colors.accentWarning else colors.accentCyan,
                                            trackColor = colors.surface
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CapabilityTag(
                                    label = if (capabilities.onnxAvailable) "ONNX Mobile OK" else "ONNX Unsupported",
                                    ok = capabilities.onnxAvailable
                                )
                                CapabilityTag(
                                    label = if (capabilities.tfliteGpuAvailable) "TFLite GPU OK" else "TFLite CPU/XNNPACK",
                                    ok = true
                                )
                                CapabilityTag(
                                    label = if (capabilities.nnapiAvailable) "NNAPI OK" else "No NNAPI",
                                    ok = capabilities.nnapiAvailable
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AccelerationMode.entries.forEach { mode ->
                                    val sel = mode == accelerationMode
                                    Surface(
                                        onClick = { onSetAccelerationMode(mode) },
                                        shape = CircleShape,
                                        color = if (sel) colors.accentPurple.copy(alpha = 0.22f) else colors.surfaceElevated,
                                        border = BorderStroke(1.dp, if (sel) colors.accentPurple else colors.border),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Text(
                                            text = when (mode) {
                                                AccelerationMode.AUTO -> "Auto"
                                                AccelerationMode.CPU_ONLY -> "CPU Safe"
                                                AccelerationMode.GPU_PREFERRED -> "GPU/NNAPI"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (sel) colors.textPrimary else colors.textSecondary,
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 1-Tap Essential Lite Pack (~51 MB: U2-Net + Real-ESRGAN + MI-GAN)
                item(key = "mm_lite_pack_card") {
                    val liteSpecs = remember { listOf(AiModelId.U2NET, AiModelId.REAL_ESRGAN, AiModelId.MI_GAN) }
                    val liteInstalled = liteSpecs.count { modelsState[it]?.status == ModelInstallStatus.INSTALLED }
                    val liteDownloading = liteSpecs.any { modelsState[it]?.status == ModelInstallStatus.DOWNLOADING }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(
                            1.dp,
                            if (liteInstalled == liteSpecs.size) colors.accentSuccess.copy(alpha = 0.45f)
                            else colors.accentPink.copy(alpha = 0.40f)
                        ),
                        modifier = Modifier.testTag("ai_mm_lite_pack_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Essential Lite Pack (3 Models • ~51 MB)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "U²-Net Cutout + Real-ESRGAN Upscaler + MI-GAN Eraser ($liteInstalled/3 ready)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                            if (liteInstalled < liteSpecs.size) {
                                Button(
                                    onClick = onDownloadLitePack,
                                    enabled = !liteDownloading,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentPink),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_mm_download_lite_pack_btn")
                                ) {
                                    Text(if (liteDownloading) "Installing…" else "Install All 3")
                                }
                            } else {
                                ModelIndicatorPill(
                                    text = "3/3 Ready",
                                    bg = colors.accentSuccess.copy(alpha = 0.16f),
                                    fg = colors.accentSuccess
                                )
                            }
                        }
                    }
                }

                // Filter Chips Row
                item(key = "mm_filter_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("ai_mm_filter_row")
                    ) {
                        items(ModelFilterChip.entries, key = { it.name }) { chip ->
                            val selected = chip == activeFilter
                            val label = if (chip == ModelFilterChip.ALL) {
                                "All (${AiModelId.entries.size})"
                            } else if (chip == ModelFilterChip.INSTALLED) {
                                "Installed ($installedCount)"
                            } else {
                                chip.label
                            }
                            Surface(
                                onClick = { activeFilter = chip },
                                shape = CircleShape,
                                color = if (selected) colors.accentPink.copy(alpha = 0.2f) else colors.surface,
                                border = BorderStroke(1.dp, if (selected) colors.accentPink else colors.border),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_mm_filter_${chip.name.lowercase()}")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) colors.textPrimary else colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }

                if (filteredModels.isEmpty()) {
                    item(key = "mm_empty_filter") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No models match the \"${activeFilter.label}\" filter yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(20.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Filtered Offline Models
                items(filteredModels, key = { it.name }) { spec ->
                    val st = modelsState[spec] ?: AiModelState(spec)
                    val ramWarning = capabilities.availRamMb < (spec.minFreeRamMb / 2)
                    val neededStorageMb = (spec.estimatedSizeMb * 1.15f).toLong().coerceAtLeast(5L) + 25L
                    val lowStorage = capabilities.availStorageMb > 0L && capabilities.availStorageMb < neededStorageMb
                    val runtimeUnsupported = spec.runtime == AiModelRuntime.ONNX && !capabilities.onnxAvailable

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(
                            1.dp,
                            when (st.status) {
                                ModelInstallStatus.INSTALLED -> colors.accentSuccess.copy(alpha = 0.45f)
                                ModelInstallStatus.UPDATE_AVAILABLE -> colors.accentWarning.copy(alpha = 0.5f)
                                ModelInstallStatus.ERROR -> colors.accentError.copy(alpha = 0.5f)
                                else -> colors.border
                            }
                        ),
                        modifier = Modifier.testTag("ai_mm_card_${spec.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = spec.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "${spec.runtime.label} • ${spec.familyLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accentCyan
                                    )
                                }

                                if (st.status == ModelInstallStatus.INSTALLED) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Installed",
                                        tint = colors.accentSuccess,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            // Size & RAM indicator pills
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ModelIndicatorPill(
                                    text = if (spec.isUnder100Mb) {
                                        "~${formatSizeFloat(spec.estimatedSizeMb)} • <100 MB"
                                    } else {
                                        "Large • ~${formatSizeFloat(spec.estimatedSizeMb)}"
                                    },
                                    bg = if (spec.isUnder100Mb) {
                                        colors.accentSuccess.copy(alpha = 0.16f)
                                    } else {
                                        colors.accentWarning.copy(alpha = 0.16f)
                                    },
                                    fg = if (spec.isUnder100Mb) colors.accentSuccess else colors.accentWarning
                                )
                                ModelIndicatorPill(
                                    text = "Min ${spec.minFreeRamMb} MB RAM",
                                    bg = colors.surfaceElevated,
                                    fg = colors.textSecondary
                                )
                                if (st.actualSizeBytes > 0L) {
                                    ModelIndicatorPill(
                                        text = "Disk: ${formatMb(st.actualSizeBytes)}",
                                        bg = colors.accentCyan.copy(alpha = 0.14f),
                                        fg = colors.accentCyan
                                    )
                                }
                            }

                            Text(
                                text = spec.primaryTask,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            if (lowStorage) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = colors.accentError,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Low storage: needs ~$neededStorageMb MB free (${capabilities.availStorageMb} MB available)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accentError
                                    )
                                }
                            } else if (ramWarning || runtimeUnsupported) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = colors.accentWarning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (runtimeUnsupported) {
                                            "Requires Android 7.0+ (fallback offline filters remain active)"
                                        } else {
                                            "Needs ~${spec.minFreeRamMb} MB free RAM; may fall back to tiled CPU mode"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accentWarning
                                    )
                                }
                            }

                            if (!st.lastError.isNullOrBlank()) {
                                Text(
                                    text = st.lastError,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accentError,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (st.status == ModelInstallStatus.DOWNLOADING) {
                                val pct = (st.progress * 100).roundToInt()
                                val expectedTotalBytes = if (st.totalBytes > 0L) {
                                    st.totalBytes
                                } else {
                                    (spec.estimatedSizeMb * 1024f * 1024f).toLong()
                                }
                                LinearProgressIndicator(
                                    progress = { st.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = colors.accentPink
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${formatMb(st.downloadedBytes)} / ${formatMb(expectedTotalBytes)} • $pct%",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = colors.textSecondary
                                    )
                                    TextButton(
                                        onClick = { onCancelDownload(spec) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = null,
                                            tint = colors.accentError,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Cancel", color = colors.accentError)
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when (st.status) {
                                        ModelInstallStatus.NOT_INSTALLED,
                                        ModelInstallStatus.ERROR -> {
                                            Button(
                                                onClick = { onDownloadOrUpdate(spec) },
                                                enabled = !runtimeUnsupported && !lowStorage,
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = colors.accentPink),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ai_mm_download_${spec.name.lowercase()}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Download,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    if (lowStorage) "Low Storage" else "Download (${formatSizeFloat(spec.estimatedSizeMb)})",
                                                    maxLines = 1
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { onImportLocalModel(spec) },
                                                enabled = !lowStorage,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ai_mm_import_${spec.name.lowercase()}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.FolderOpen,
                                                    contentDescription = "Import local file",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Import")
                                            }
                                        }

                                        ModelInstallStatus.UPDATE_AVAILABLE -> {
                                            Button(
                                                onClick = { onDownloadOrUpdate(spec) },
                                                enabled = !lowStorage,
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = colors.accentWarning,
                                                    contentColor = Color.Black
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Rounded.SystemUpdateAlt,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Update Model")
                                            }
                                            OutlinedButton(
                                                onClick = { onDeleteModel(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, colors.accentError),
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Delete model",
                                                    tint = colors.accentError,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        ModelInstallStatus.INSTALLED -> {
                                            OutlinedButton(
                                                onClick = { onImportLocalModel(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Rounded.FolderOpen,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Replace File")
                                            }
                                            OutlinedButton(
                                                onClick = { onDeleteModel(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, colors.accentError),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ai_mm_delete_${spec.name.lowercase()}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Delete model",
                                                    tint = colors.accentError,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Delete", color = colors.accentError)
                                            }
                                        }

                                        ModelInstallStatus.DOWNLOADING -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelIndicatorPill(
    text: String,
    bg: Color,
    fg: Color
) {
    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CapabilityTag(label: String, ok: Boolean) {
    val colors = LocalAiStudioColors.current
    Surface(
        shape = CircleShape,
        color = if (ok) colors.accentSuccess.copy(alpha = 0.14f) else colors.accentWarning.copy(alpha = 0.16f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = if (ok) colors.accentSuccess else colors.accentWarning,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

private fun formatMb(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

private fun formatSizeFloat(mb: Float): String =
    if (mb >= 100f) "${mb.roundToInt()} MB" else String.format(Locale.US, "%.1f MB", mb)

private fun formatStorageMb(mb: Long): String =
    if (mb >= 1024L) String.format(Locale.US, "%.1f GB", mb / 1024.0) else "$mb MB"
