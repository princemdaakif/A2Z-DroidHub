package com.example.feature.tools.usbcloner

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import com.example.ui.theme.SemanticGood
import com.example.ui.theme.SemanticGoodDark
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark
import java.util.Locale

@Composable
fun UsbClonerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: UsbClonerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.startBackupToUri(uri)
        }
    }

    val pickRestoreImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onRestoreImagePicked(uri)
        }
    }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    BackHandler(enabled = state.isBusy) {
        viewModel.cancelOperation()
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)
    val goodColor = if (palette.isDark) SemanticGoodDark else SemanticGood
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
    val badColor = if (palette.isDark) Color(0xFFEF5350) else Color(0xFFE53935)

    // Mandatory restore confirmation dialog showing target USB name & exact size
    if (state.pendingRestoreConfirmation && state.drive != null && state.selectedRestoreImage != null) {
        val target = state.drive!!
        val img = state.selectedRestoreImage!!
        AlertDialog(
            onDismissRequest = viewModel::dismissRestoreConfirmation,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = badColor
                )
            },
            title = { Text("Erase & restore USB drive?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Every file and partition on the target USB drive will be overwritten.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Target USB: ${target.displayName}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Target size: ${target.sizeText} (${target.sectorSize} B sectors)",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            Text(
                                text = "Image file: ${img.fileName} (${img.sizeText})",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                    Text(
                        text = "Phone internal storage is never touched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmAndStartRestore,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = badColor,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("usb_cloner_confirm_restore_btn")
                ) {
                    Text("Erase & Restore")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissRestoreConfirmation,
                    modifier = Modifier.testTag("usb_cloner_cancel_restore_dialog_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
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
                            if (state.isBusy) {
                                viewModel.cancelOperation()
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("usb_cloner_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.title_usb_cloner),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        ),
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = viewModel::refreshUsbDevices,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("usb_cloner_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Scan USB drives",
                            tint = palette.textSecondary
                        )
                    }
                }
                Text(
                    text = "Back up or restore whole USB drives over OTG",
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
                // Connected USB Drive card
                val drive = state.drive
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usb_cloner_drive_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = drive?.displayName ?: "No USB drive connected",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary
                            )
                            val sub = when {
                                drive == null -> "Plug in a USB pendrive or card reader over OTG"
                                !drive.hasPermission -> "Tap Allow to inspect size and access sectors"
                                else -> "${drive.sizeText} • ${drive.sectorSize} B sectors"
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                        if (drive != null && !drive.hasPermission) {
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = viewModel::requestUsbPermission,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("usb_cloner_permission_btn")
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                }

                // Mode Switcher (Backup vs Restore)
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp)
                    ) {
                        val modes = listOf(
                            UsbClonerMode.BACKUP to "Back up to .img",
                            UsbClonerMode.RESTORE to "Restore .img"
                        )
                        modes.forEach { (m, label) ->
                            val selected = state.mode == m
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (selected) accentColor else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable(enabled = !state.isBusy) { viewModel.selectMode(m) }
                                    .testTag("usb_cloner_tab_${m.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) primaryBtnText else palette.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Verify switch card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Verify with SHA-256",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Read back and verify every byte after copying",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                        Switch(
                            checked = state.verifyAfterTransfer,
                            onCheckedChange = viewModel::setVerifyAfterTransfer,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("usb_cloner_verify_switch")
                        )
                    }
                }

                // Mode-specific card
                if (state.mode == UsbClonerMode.RESTORE) {
                    val img = state.selectedRestoreImage
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = img?.fileName ?: "No .img file selected",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = img?.sizeText ?: "Choose a raw disk backup (.img)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { pickRestoreImageLauncher.launch(arrayOf("*/*")) },
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("usb_cloner_pick_img_btn")
                            ) {
                                Text(if (img == null) "Pick .img" else "Change")
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = warnColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, warnColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Note: A full raw backup equals the entire drive size (${drive?.sizeText ?: "e.g. 32 GB"}). " +
                                "FAT32 destinations cannot hold single files over 4 GB — save to phone storage or an exFAT drive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Live progress card
                if (state.isBusy) {
                    val animProgress by animateFloatAsState(
                        targetValue = state.progressFraction,
                        animationSpec = tween(220),
                        label = "cloner_progress"
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("usb_cloner_progress_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.phase.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "${(animProgress * 100f).toInt()}%",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = accentColor
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animProgress },
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                            )
                            val speedStr = String.format(Locale.US, "%.1f MB/s", state.speedMBps)
                            val etaStr = if (state.etaSeconds > 0L) " • ~${state.etaSeconds}s left" else ""
                            Text(
                                text = "${formatBinarySize(state.bytesDone)} / ${formatBinarySize(state.totalBytes)} • $speedStr$etaStr",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                // Completed result summary
                val res = state.lastResult
                if (res != null && !state.isBusy) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = goodColor.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, goodColor.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("usb_cloner_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = goodColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (res.mode == UsbClonerMode.BACKUP) {
                                        "Backup completed"
                                    } else {
                                        "Restore completed"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.textPrimary
                                )
                            }
                            val avgStr = String.format(Locale.US, "%.1f MB/s", res.averageSpeedMBps)
                            Text(
                                text = "${res.driveName} • ${formatBinarySize(res.bytesProcessed)} • $avgStr",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            Text(
                                text = "SHA-256: ${res.sha256Hex.take(24)}… " +
                                    if (res.verified) "(Verified)" else "(Not verified)",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (res.verified) goodColor else palette.textSecondary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Primary Action Button
                val canAct = drive != null && drive.hasPermission && drive.totalBytes > 0L
                Button(
                    onClick = {
                        when {
                            state.isBusy -> viewModel.cancelOperation()
                            !canAct -> viewModel.requestUsbPermission()
                            state.mode == UsbClonerMode.BACKUP -> {
                                val safeName = drive.displayName
                                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    .ifEmpty { "usb_drive" }
                                createBackupLauncher.launch("${safeName}_backup.img")
                            }
                            else -> viewModel.requestRestoreConfirmation()
                        }
                    },
                    enabled = if (state.isBusy) true else (drive != null),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isBusy) badColor else accentColor,
                        contentColor = if (state.isBusy) Color.White else primaryBtnText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("usb_cloner_action_btn")
                ) {
                    Icon(
                        imageVector = when {
                            state.mode == UsbClonerMode.BACKUP -> Icons.Rounded.SaveAlt
                            else -> Icons.Rounded.Restore
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            state.isBusy -> "Cancel"
                            drive == null -> "Connect USB drive"
                            !drive.hasPermission -> "Allow USB access"
                            state.mode == UsbClonerMode.BACKUP -> "Choose file & Back up"
                            else -> "Restore to USB"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}
