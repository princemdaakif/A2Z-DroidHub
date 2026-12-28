package com.example.feature.tools.espflash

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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticGood
import com.example.ui.theme.SemanticGoodDark
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark

@Composable
fun Esp32FlasherScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EspFlasherViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingReplaceIdx by remember { mutableStateOf<Int?>(null) }
    var editingImage by remember { mutableStateOf<FirmwareImageEntry?>(null) }
    var addressInput by remember { mutableStateOf("") }
    var addressError by remember { mutableStateOf<String?>(null) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    val binPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.addOrReplacePrimaryBin(uri, pendingReplaceIdx)
        }
        pendingReplaceIdx = null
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

    // Hex address editor dialog
    editingImage?.let { img ->
        AlertDialog(
            onDismissRequest = { editingImage = null },
            title = { Text("Flash address for ${img.fileName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a hex address (for example 0x1000, 0x8000, or 0x10000).",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = {
                            addressInput = it
                            addressError = null
                        },
                        singleLine = true,
                        label = { Text("Hex address") },
                        isError = addressError != null,
                        supportingText = addressError?.let { err -> { Text(err) } }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (viewModel.updateImageAddress(img.id, addressInput)) {
                        editingImage = null
                    } else {
                        addressError = "Invalid hex address (0x0 – 0x4000000)"
                    }
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingImage = null }) {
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
                    .padding(top = 6.dp, bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (state.isBusy) viewModel.cancelOperation() else onBack()
                        },
                        modifier = Modifier.testTag("esp_flash_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.title_esp32_flasher),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        ),
                        color = palette.textPrimary
                    )
                }
                Text(
                    text = "Put firmware on your board",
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Card 1: Detected chip & flash size (tappable to detect / grant permission)
                val board = state.detectedBoard
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !state.isBusy) { viewModel.detectBoard() }
                        .testTag("esp_detect_board_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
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
                                imageVector = if (board != null) Icons.Rounded.Check else Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    board != null -> board.headline
                                    state.selectedDevice != null -> "Tap to detect ${state.selectedDevice?.productTitle}"
                                    else -> "Connect ESP32 by OTG"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    board != null -> board.flashLabel
                                    !state.usbHostSupported -> "USB Host (OTG) is not supported on this phone"
                                    state.selectedDevice != null -> "${state.selectedDevice?.detectedChip?.label} • Tap to read chip & flash"
                                    else -> "Plug in USB cable and tap to detect"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                // Card 2+: Selected .bin firmware files & hex addresses
                if (state.images.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(enabled = !state.isBusy) {
                                pendingReplaceIdx = null
                                binPicker.launch(arrayOf("*/*"))
                            }
                            .testTag("esp_pick_bin_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "1",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accentColor
                                )
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Choose .bin file",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = palette.textPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Default address 0x10000",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    state.images.forEachIndexed { idx, img ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(enabled = !state.isBusy) {
                                    pendingReplaceIdx = idx
                                    binPicker.launch(arrayOf("*/*"))
                                }
                                .testTag("esp_bin_card_$idx")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(badgeBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = accentColor
                                    )
                                }
                                Spacer(Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = img.fileName,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = palette.textPrimary
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Address ${img.addressHex} • ${img.sizeLabel}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textSecondary
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        editingImage = img
                                        addressInput = img.addressHex
                                        addressError = null
                                    },
                                    enabled = !state.isBusy
                                ) {
                                    Text("Addr", color = accentColor, fontWeight = FontWeight.SemiBold)
                                }
                                if (state.images.size > 1) {
                                    IconButton(
                                        onClick = { viewModel.removeImage(img.id) },
                                        enabled = !state.isBusy
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove ${img.fileName}",
                                            tint = palette.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            pendingReplaceIdx = null
                            binPicker.launch(arrayOf("*/*"))
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .align(Alignment.End)
                            .height(48.dp)
                            .testTag("esp_add_bin_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add another .bin")
                    }
                }

                // Speed card (step number shifts cleanly after added .bin items)
                val speedNumber = (state.images.size.coerceAtLeast(1) + 1).toString()
                Box {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(enabled = !state.isBusy) { showSpeedMenu = true }
                            .testTag("esp_speed_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = speedNumber,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accentColor
                                )
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Speed",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = palette.textPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${state.baudRate}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = showSpeedMenu,
                        onDismissRequest = { showSpeedMenu = false }
                    ) {
                        EspFlasherUiState.FLASH_SPEEDS.forEach { spd ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "$spd baud",
                                        fontWeight = if (spd == state.baudRate) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showSpeedMenu = false
                                    viewModel.setBaudRate(spd)
                                }
                            )
                        }
                    }
                }

                // Validation error / fit check card
                if (state.validationError != null || state.validationWarning != null) {
                    val isErr = state.validationError != null
                    val tint = if (isErr) badColor else warnColor
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = tint.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = state.validationError ?: state.validationWarning.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textPrimary
                            )
                        }
                    }
                }

                // Progress card matching pc_tool_flash_light/dark
                val animatedProgress by animateFloatAsState(
                    targetValue = state.progress.coerceIn(0f, 1f),
                    animationSpec = tween(160),
                    label = "esp_flash_progress"
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(
                        1.dp,
                        when (state.phase) {
                            FlashPhase.DONE -> goodColor.copy(alpha = 0.65f)
                            FlashPhase.ERROR -> badColor.copy(alpha = 0.65f)
                            else -> palette.border
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("esp_progress_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = state.statusHeading,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp)),
                            color = when (state.phase) {
                                FlashPhase.DONE -> goodColor
                                FlashPhase.ERROR -> badColor
                                else -> accentColor
                            },
                            trackColor = palette.progressTrack,
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = state.statusDetail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                if (state.isBusy) {
                    OutlinedButton(
                        onClick = viewModel::cancelOperation,
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(1.5.dp, palette.borderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("esp_cancel_btn")
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                    }
                } else {
                    val primaryText = when {
                        board == null -> "Detect board"
                        else -> "Flash firmware"
                    }
                    Button(
                        onClick = {
                            if (board == null) {
                                viewModel.detectBoard()
                            } else {
                                viewModel.startFlashing()
                            }
                        },
                        enabled = state.usbHostSupported &&
                            (board == null || (state.images.isNotEmpty() && state.validationError == null)),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = primaryBtnText,
                            disabledContainerColor = palette.borderStrong,
                            disabledContentColor = palette.textMuted
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("esp_flash_btn")
                    ) {
                        Text(
                            text = primaryText,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
