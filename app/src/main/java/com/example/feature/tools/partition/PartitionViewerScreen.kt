package com.example.feature.tools.partition

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.feature.tools.multiboot.formatBinarySize
import com.example.ui.theme.LocalDroidHubColors

@Composable
fun PartitionViewerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PartitionViewerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var expandedPartitionIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    BackHandler(enabled = state.isScanning) {
        viewModel.cancelScan()
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)

    val segmentPalette = remember(accentColor) {
        listOf(
            accentColor,
            Color(0xFF159A62),
            Color(0xFFD9820B),
            Color(0xFF7E57C2),
            Color(0xFF0097A7),
            Color(0xFFE53935)
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background),
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp, bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (state.isScanning) {
                                viewModel.cancelScan()
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("partition_viewer_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.title_partition_viewer),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        ),
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = viewModel::refreshUsbDevices,
                        enabled = !state.isScanning,
                        modifier = Modifier.testTag("partition_viewer_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Rescan USB drive",
                            tint = palette.textSecondary
                        )
                    }
                }
                Text(
                    text = "Read-only",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val inspection = state.inspection
                val drive = state.detectedDrive

                // Card 1: Drive summary (matching pc_tool_partition_light.png)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("partition_viewer_drive_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (inspection != null) Icons.Rounded.Check else Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val titleText = when {
                                inspection != null -> "${inspection.driveName} ${inspection.totalSizeText}"
                                drive != null -> drive.displayName
                                else -> "No USB drive connected"
                            }
                            val subText = when {
                                state.isScanning -> "Reading partition table…"
                                inspection != null -> inspection.scheme.label
                                drive != null && !drive.hasPermission -> "Permission needed for read-only scan"
                                else -> "Plug in a USB drive or card reader over OTG (phone internal partitions are blocked by Android)"
                            }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary
                            )
                            Text(
                                text = subText,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                        if (drive != null && !drive.hasPermission && !state.isScanning) {
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = viewModel::requestUsbPermission,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("partition_viewer_allow_btn")
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                }

                if (state.isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (inspection != null) {
                    // Card 2: Stacked proportional partition bar matching pc_tool_partition_light.png
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("partition_viewer_bar_card")
                    ) {
                        Box(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.progressTrack)
                            ) {
                                val total = inspection.totalBytes.coerceAtLeast(1L).toDouble()
                                if (inspection.partitions.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(palette.progressTrack)
                                    )
                                } else {
                                    inspection.partitions.forEachIndexed { i, part ->
                                        val weight = (part.sizeBytes / total).toFloat().coerceAtLeast(0.03f)
                                        Box(
                                            modifier = Modifier
                                                .weight(weight)
                                                .fillMaxHeight()
                                                .background(segmentPalette[i % segmentPalette.size])
                                        )
                                    }
                                    if (inspection.unallocatedBytes > 1_048_576L) {
                                        val freeW = (inspection.unallocatedBytes / total).toFloat().coerceAtLeast(0.02f)
                                        Box(
                                            modifier = Modifier
                                                .weight(freeW)
                                                .fillMaxHeight()
                                                .background(palette.progressTrack)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Cards 3+: Partitions list
                    if (inspection.partitions.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No MBR or GPT partitions were found on this drive.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        inspection.partitions.forEachIndexed { idx, part ->
                            val isExpanded = expandedPartitionIndex == part.index
                            val rowColor = segmentPalette[idx % segmentPalette.size]
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        expandedPartitionIndex = if (isExpanded) null else part.index
                                    }
                                    .testTag("partition_item_${part.index}")
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(rowColor.copy(alpha = if (palette.isDark) 0.22f else 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = part.index.toString(),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = rowColor
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${part.label}, ${part.fileSystem}",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = part.sizeText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }
                                    AnimatedVisibility(visible = isExpanded) {
                                        Text(
                                            text = "Start LBA ${part.startLba} • ${part.sectorCount} sectors • ${part.typeSummary}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textMuted,
                                            modifier = Modifier.padding(top = 8.dp, start = 54.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (inspection.unallocatedBytes > 1_048_576L) {
                            Text(
                                text = "Unallocated space: ${formatBinarySize(inspection.unallocatedBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    // Share details primary pill button (matching pc_tool_partition_light.png)
                    Button(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "${inspection.driveName} partitions")
                                putExtra(Intent.EXTRA_TEXT, inspection.toShareReport())
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "Share partition details"))
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = primaryBtnText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("partition_viewer_share_btn")
                    ) {
                        Text(
                            text = "Share details",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                } else if (drive != null && !drive.hasPermission) {
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = viewModel::requestUsbPermission,
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = primaryBtnText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("partition_viewer_primary_allow_btn")
                    ) {
                        Text(
                            text = "Allow USB access (read-only)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}
