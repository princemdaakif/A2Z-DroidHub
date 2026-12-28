package com.example.feature.tools.multiboot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticGood
import com.example.ui.theme.SemanticGoodDark
import kotlin.math.roundToInt

@Composable
fun MultibootSetupContent(
    state: MultibootUiState,
    primaryBg: Color,
    primaryFg: Color,
    onSetupClick: () -> Unit,
    onAllowPermission: () -> Unit,
    onRefreshDrive: () -> Unit,
    onAdvancedClick: () -> Unit,
    onManageExistingClick: () -> Unit,
    onCreditClick: () -> Unit,
    onCancelOperation: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val drive = state.drive
    val errorTint = if (palette.isDark) Color(0xFFF87171) else Color(0xFFDC2626)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hero Drive Card matching multiboot_pro_setup_*.png
        DriveHeroCard(
            title = when {
                state.isDetecting -> "Checking USB drive…"
                drive != null && drive.totalBytes > 0L -> "${drive.displayName} • ${formatStorageSize(drive.totalBytes)}"
                drive != null -> drive.displayName
                else -> "No USB drive found"
            },
            subtitle = when {
                state.isDetecting -> "Reading drive info over OTG"
                drive == null -> "Connect a flash drive with an OTG adapter"
                !drive.hasPermission -> "Tap below to allow USB access"
                drive.isVentoyInstalled -> "Ventoy ready • Connected by OTG"
                else -> "Connected by OTG"
            },
            showProgress = false,
            progressFraction = 0f,
            footerText = null
        )

        Spacer(Modifier.height(24.dp))

        if (state.activeOperation != null) {
            ActiveOperationCard(
                operation = state.activeOperation,
                onCancel = onCancelOperation
            )
            Spacer(Modifier.height(16.dp))
        }

        Text(
            text = "Three easy steps",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
        )

        SetupStepCard(number = "1", title = "Set up once", subtitle = "Prepare the drive for booting")
        Spacer(Modifier.height(12.dp))
        SetupStepCard(number = "2", title = "Add your ISOs", subtitle = "Copy files anytime")
        Spacer(Modifier.height(12.dp))
        SetupStepCard(number = "3", title = "Start your PC", subtitle = "Choose an ISO from the menu")

        Spacer(Modifier.height(20.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = errorTint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Setup erases all data on this drive",
                style = MaterialTheme.typography.bodyMedium,
                color = errorTint
            )
        }

        Spacer(Modifier.height(16.dp))

        val ctaLabel = when {
            state.isDetecting -> "Checking…"
            drive == null -> "Check for USB drive"
            !drive.hasPermission -> "Allow USB access"
            else -> "Set up USB"
        }
        Button(
            onClick = {
                when {
                    drive == null -> onRefreshDrive()
                    !drive.hasPermission -> onAllowPermission()
                    else -> onSetupClick()
                }
            },
            enabled = !state.isDetecting && state.activeOperation == null,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = primaryBg, contentColor = primaryFg),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("multiboot_setup_button")
        ) {
            if (state.isDetecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = primaryFg
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = ctaLabel,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        if (drive?.isVentoyInstalled == true) {
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = onManageExistingClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("multiboot_open_existing_isos")
            ) {
                Text(
                    text = "Open my ISOs",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.navSelected
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onAdvancedClick,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("multiboot_advanced_button")
        ) {
            Text(
                text = "Advanced options",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = palette.navSelected
            )
        }

        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onCreditClick,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("multiboot_ventoy_credit_button")
        ) {
            Text(
                text = "Uses official Ventoy • GNU GPL v3.0",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted
            )
        }
    }
}

@Composable
fun DriveHeroCard(
    title: String,
    subtitle: String,
    showProgress: Boolean,
    progressFraction: Float,
    footerText: String?
) {
    val palette = LocalDroidHubColors.current
    val gradientColors = if (palette.isDark) {
        listOf(Color(0xFF2B48C4), Color(0xFF4F56D9))
    } else {
        listOf(Color(0xFF2447D5), Color(0xFF535AE2))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(gradientColors))
            .padding(horizontal = 22.dp, vertical = 22.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Usb,
                    contentDescription = stringResource(R.string.cd_multiboot_usb_drive),
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }
            }
            if (showProgress) {
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                    )
                }
                if (!footerText.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = footerText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.90f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStepCard(number: String, title: String, subtitle: String) {
    val palette = LocalDroidHubColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.navSelected.copy(alpha = if (palette.isDark) 0.16f else 0.11f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.navSelected
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
fun MultibootSplitContent(
    state: MultibootUiState,
    primaryBg: Color,
    primaryFg: Color,
    onModeSelected: (StorageLayoutMode) -> Unit,
    onSplitGbChanged: (Int) -> Unit,
    onContinueClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val totalGb = (state.drive?.totalGbRounded ?: 32).coerceAtLeast(2)
    val minIsoGb = if (totalGb >= 8) 4 else 1
    val maxIsoGb = (totalGb - 1).coerceAtLeast(minIsoGb)
    val isoGb = clampIsoSplitGb(state.options.isoPartitionGb, totalGb)
    val myFilesGb = (totalGb - isoGb).coerceAtLeast(1)
    val isoFraction = (isoGb.toFloat() / totalGb.toFloat()).coerceIn(0.18f, 0.85f)
    val greenAccent = if (palette.isDark) SemanticGoodDark else SemanticGood
    val errorTint = if (palette.isDark) Color(0xFFF87171) else Color(0xFFDC2626)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "How to use your $totalGb GB?",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Pick one. We do the rest.",
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textSecondary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))

        SplitChoiceCard(
            title = "Only for ISO files",
            subtitle = "All space for booting. Best for most people.",
            selected = state.options.layoutMode == StorageLayoutMode.ISO_ONLY,
            testTag = "multiboot_mode_iso_only",
            onClick = { onModeSelected(StorageLayoutMode.ISO_ONLY) }
        )
        Spacer(Modifier.height(14.dp))
        SplitChoiceCard(
            title = "Split: ISOs and my files",
            subtitle = "Keep photos and documents in a separate space.",
            selected = state.options.layoutMode == StorageLayoutMode.SPLIT,
            testTag = "multiboot_mode_split",
            onClick = { onModeSelected(StorageLayoutMode.SPLIT) }
        )

        AnimatedVisibility(
            visible = state.options.layoutMode == StorageLayoutMode.SPLIT,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column {
                Spacer(Modifier.height(18.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Choose the split",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(isoFraction)
                                    .fillMaxHeight()
                                    .background(primaryBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$isoGb GB",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = primaryFg
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight((1f - isoFraction).coerceAtLeast(0.15f))
                                    .fillMaxHeight()
                                    .background(greenAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$myFilesGb GB",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (palette.isDark) palette.background else Color.White
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Slider(
                            value = isoGb.toFloat(),
                            onValueChange = { onSplitGbChanged(it.roundToInt()) },
                            valueRange = minIsoGb.toFloat()..maxIsoGb.toFloat(),
                            steps = (maxIsoGb - minIsoGb - 1).coerceAtLeast(0),
                            colors = SliderDefaults.colors(
                                thumbColor = primaryBg,
                                activeTrackColor = palette.progressTrack,
                                inactiveTrackColor = palette.progressTrack
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("multiboot_split_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(primaryBg)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "ISO files",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.navSelected
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(greenAccent)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "My files",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = greenAccent
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "▲ Setup erases the drive. Changing the split later erases it again.",
            style = MaterialTheme.typography.bodyMedium,
            color = errorTint,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(Modifier.height(18.dp))

        Button(
            onClick = onContinueClick,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = primaryBg, contentColor = primaryFg),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("multiboot_split_continue_button")
        ) {
            Text(
                text = "Continue",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun SplitChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val strokeColor = if (selected) palette.navSelected else palette.border
    val strokeWidth = if (selected) 2.dp else 1.dp

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(strokeWidth, strokeColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .border(2.dp, palette.navSelected, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(palette.navSelected)
                        )
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
fun ActiveOperationCard(
    operation: ActiveOperation,
    onCancel: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.navSelected.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = operation.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = operation.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                if (operation.canCancel) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("multiboot_cancel_op_button")
                    ) {
                        Text("Cancel", color = palette.navSelected)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (operation.isIndeterminate) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = palette.navSelected,
                    trackColor = palette.progressTrack
                )
            } else {
                LinearProgressIndicator(
                    progress = { operation.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = palette.navSelected,
                    trackColor = palette.progressTrack
                )
            }
        }
    }
}
