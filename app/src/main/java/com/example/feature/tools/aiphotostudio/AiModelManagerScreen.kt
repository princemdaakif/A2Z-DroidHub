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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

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
    onCancelDownload: (AiModelId) -> Unit,
    onDeleteModel: (AiModelId) -> Unit,
    onImportLocalModel: (AiModelId) -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiStudioColors.current
    val totalInstalledBytes = remember(modelsState) {
        modelsState.values.sumOf { it.actualSizeBytes }
    }
    val orderedModels = remember { AiModelId.entries }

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
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_mm_back_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                            }
                            Column {
                                Text(
                                    text = "AI Model Manager",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "100% Offline • Disk used: ${formatMb(totalInstalledBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onCheckUpdates,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.accentCyan),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_mm_check_updates_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.accentCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Updates", color = colors.accentCyan)
                        }
                    }
                }

                // Hardware & RAM Diagnostics + CPU/GPU selector
                item(key = "mm_hardware_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border)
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
                                        text = "RAM: ${capabilities.availRamMb} MB free / ${capabilities.totalRamMb} MB total • Tile ${capabilities.recommendedTileSize}px • ABI: ${capabilities.supportedAbis.firstOrNull() ?: "arm64"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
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
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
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
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // All 10 Offline Models
                items(orderedModels, key = { it.name }) { spec ->
                    val st = modelsState[spec] ?: AiModelState(spec)
                    val ramWarning = capabilities.availRamMb < (spec.minFreeRamMb / 2)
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = spec.displayName,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colors.textPrimary
                                        )
                                        if (spec.isUnder100Mb) {
                                            Surface(
                                                shape = CircleShape,
                                                color = colors.accentSuccess.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = "<100 MB",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                    color = colors.accentSuccess,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${spec.runtime.label} • ${spec.familyLabel} • ~${spec.estimatedSizeMb} MB" +
                                            if (st.actualSizeBytes > 0L) " (Disk: ${formatMb(st.actualSizeBytes)})" else "",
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

                            Text(
                                text = spec.primaryTask,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            if (ramWarning || runtimeUnsupported) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = colors.accentWarning, modifier = Modifier.size(16.dp))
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
                                LinearProgressIndicator(
                                    progress = { st.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                    color = colors.accentPink
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Downloading ${(st.progress * 100).roundToInt()}%...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                    TextButton(
                                        onClick = { onCancelDownload(spec) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, tint = colors.accentError, modifier = Modifier.size(16.dp))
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
                                                enabled = !runtimeUnsupported,
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = colors.accentPink),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ai_mm_download_${spec.name.lowercase()}")
                                            ) {
                                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Download (${spec.estimatedSizeMb} MB)", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = { onImportLocalModel(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_mm_import_${spec.name.lowercase()}")
                                            ) {
                                                Icon(Icons.Rounded.FolderOpen, contentDescription = "Import local file", modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Import")
                                            }
                                        }

                                        ModelInstallStatus.UPDATE_AVAILABLE -> {
                                            Button(
                                                onClick = { onDownloadOrUpdate(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = colors.accentWarning, contentColor = Color.Black),
                                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Update Model")
                                            }
                                            OutlinedButton(
                                                onClick = { onDeleteModel(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, colors.accentError),
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete model", tint = colors.accentError, modifier = Modifier.size(16.dp))
                                            }
                                        }

                                        ModelInstallStatus.INSTALLED -> {
                                            OutlinedButton(
                                                onClick = { onImportLocalModel(spec) },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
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
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete model", tint = colors.accentError, modifier = Modifier.size(16.dp))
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
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}
