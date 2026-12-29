package com.example.feature.tvremote.ir

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.tvremote.IrCyclePace
import com.example.feature.tvremote.IrWizardStep
import com.example.feature.tvremote.TvBrand
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvPalette
import com.example.feature.tvremote.TvRemoteUiState
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun IrCodeFinderWizardCard(
    state: TvRemoteUiState,
    onBrandFilterChange: (TvBrand?) -> Unit,
    onCommandChange: (TvCommand) -> Unit,
    onPaceChange: (IrCyclePace) -> Unit,
    onStart: () -> Unit,
    onTogglePause: () -> Unit,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onResend: () -> Unit,
    onStop: () -> Unit,
    onConfirmMatch: () -> Unit,
    onVerifyCommand: (TvCommand) -> Unit,
    onCustomNameChange: (String) -> Unit,
    onSaveMatch: () -> Unit,
    onKeepSearching: () -> Unit
) {
    val activeBorder = when (state.irWizardStep) {
        IrWizardStep.CONFIGURE -> TvPalette.Border
        IrWizardStep.CYCLING -> TvPalette.Warning.copy(alpha = 0.7f)
        IrWizardStep.VERIFY -> TvPalette.Connected.copy(alpha = 0.7f)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, activeBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_ir_wizard_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Step Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = TvPalette.Warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "IR Code Finder Wizard",
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
                Text(
                    text = when (state.irWizardStep) {
                        IrWizardStep.CONFIGURE -> "Step 1 / 3"
                        IrWizardStep.CYCLING -> "Step 2 / 3"
                        IrWizardStep.VERIFY -> "Step 3 / 3"
                    },
                    color = TvPalette.TextMuted,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Compact 3-Step Visual Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StepBadge("1. Setup", state.irWizardStep == IrWizardStep.CONFIGURE, state.irWizardStep.ordinal > 0, Modifier.weight(1f))
                StepBadge("2. Cycle", state.irWizardStep == IrWizardStep.CYCLING, state.irWizardStep.ordinal > 1, Modifier.weight(1f))
                StepBadge("3. Verify", state.irWizardStep == IrWizardStep.VERIFY, false, Modifier.weight(1f))
            }

            AnimatedContent(
                targetState = state.irWizardStep,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "ir_wizard_step_anim"
            ) { step ->
                when (step) {
                    IrWizardStep.CONFIGURE -> ConfigureStep(
                        state = state,
                        onBrandFilterChange = onBrandFilterChange,
                        onCommandChange = onCommandChange,
                        onPaceChange = onPaceChange,
                        onStart = onStart
                    )

                    IrWizardStep.CYCLING -> CyclingStep(
                        state = state,
                        onTogglePause = onTogglePause,
                        onStepPrev = onStepPrev,
                        onStepNext = onStepNext,
                        onResend = onResend,
                        onStop = onStop,
                        onConfirmMatch = onConfirmMatch
                    )

                    IrWizardStep.VERIFY -> VerifyStep(
                        state = state,
                        onVerifyCommand = onVerifyCommand,
                        onCustomNameChange = onCustomNameChange,
                        onSaveMatch = onSaveMatch,
                        onKeepSearching = onKeepSearching
                    )
                }
            }
        }
    }
}

@Composable
private fun StepBadge(
    label: String,
    active: Boolean,
    done: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = when {
        active -> TvPalette.RoyalBlue.copy(alpha = 0.28f)
        done -> TvPalette.Connected.copy(alpha = 0.16f)
        else -> TvPalette.SurfaceElevated
    }
    val fg = when {
        active -> TvPalette.ElectricBlue
        done -> TvPalette.Connected
        else -> TvPalette.TextMuted
    }
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontFamily = PoppinsFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ConfigureStep(
    state: TvRemoteUiState,
    onBrandFilterChange: (TvBrand?) -> Unit,
    onCommandChange: (TvCommand) -> Unit,
    onPaceChange: (IrCyclePace) -> Unit,
    onStart: () -> Unit
) {
    val candidateCount = IrCodeLibrary.profilesForBrand(state.irCycleBrandFilter).size
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (state.irHardware.hasBuiltInIr) {
                "Point the top of your phone at your TV. The wizard blasts $candidateCount verified IR code set(s) so you can catch the working one."
            } else {
                "No built-in IR blaster detected on this phone. Connect a compatible phone with an IR emitter to auto-cycle non-smart TV codes."
            },
            color = TvPalette.TextSecondary,
            fontFamily = PoppinsFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )

        Text(
            text = "Target Brand",
            color = TvPalette.TextMuted,
            fontFamily = PoppinsFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WizardChip(
                label = "All Brands (${IrCodeLibrary.allCodeProfiles().size})",
                selected = state.irCycleBrandFilter == null,
                onClick = { onBrandFilterChange(null) },
                testTag = "tv_ir_filter_all"
            )
            listOf(
                TvBrand.SAMSUNG,
                TvBrand.LG,
                TvBrand.SONY,
                TvBrand.HISENSE,
                TvBrand.TCL,
                TvBrand.XIAOMI,
                TvBrand.PANASONIC,
                TvBrand.SHARP,
                TvBrand.TOSHIBA,
                TvBrand.VIZIO,
                TvBrand.PHILIPS
            ).forEach { brand ->
                WizardChip(
                    label = brand.displayName,
                    selected = state.irCycleBrandFilter == brand,
                    onClick = { onBrandFilterChange(brand) },
                    testTag = "tv_ir_filter_${brand.name.lowercase()}"
                )
            }
        }

        Text(
            text = "Probe Command",
            color = TvPalette.TextMuted,
            fontFamily = PoppinsFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                TvCommand.VOLUME_UP to "Vol +",
                TvCommand.MUTE to "Mute",
                TvCommand.POWER to "Power"
            ).forEach { (cmd, lbl) ->
                WizardChip(
                    label = lbl,
                    selected = state.irCycleCommand == cmd,
                    onClick = { onCommandChange(cmd) },
                    testTag = "tv_ir_cmd_${cmd.name.lowercase()}",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text(
            text = "Cycle Speed",
            color = TvPalette.TextMuted,
            fontFamily = PoppinsFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            IrCyclePace.entries.forEach { pace ->
                WizardChip(
                    label = "${pace.label} (${pace.intervalMs / 1000.0}s)",
                    selected = state.irCyclePace == pace,
                    onClick = { onPaceChange(pace) },
                    testTag = "tv_ir_pace_${pace.name.lowercase()}",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Button(
            onClick = onStart,
            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.Warning),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("tv_ir_start_cycle_button")
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Start Auto-Cycle Finder",
                color = Color.Black,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun CyclingStep(
    state: TvRemoteUiState,
    onTogglePause: () -> Unit,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onResend: () -> Unit,
    onStop: () -> Unit,
    onConfirmMatch: () -> Unit
) {
    val profiles = IrCodeLibrary.profilesForBrand(state.irCycleBrandFilter)
    val active = profiles.getOrNull((state.irCycleIndex - 1).coerceAtLeast(0))
    val targetProgress = if (state.irCycleTotal > 0) {
        (state.irCycleIndex.toFloat() / state.irCycleTotal.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val animProgress by animateFloatAsState(targetValue = targetProgress, label = "ir_progress")

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearProgressIndicator(
            progress = { animProgress },
            color = if (state.irCyclePaused) TvPalette.ElectricBlue else TvPalette.Warning,
            trackColor = TvPalette.SurfaceElevated,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp))
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = TvPalette.SurfaceElevated,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.irCyclePaused) "Paused" else "Sending ${state.irCycleCommand.label}",
                        color = if (state.irCyclePaused) TvPalette.ElectricBlue else TvPalette.Warning,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${state.irCycleIndex} / ${state.irCycleTotal}",
                        color = TvPalette.TextMuted,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = state.irCycleLabel.ifBlank { active?.label.orEmpty() },
                    color = TvPalette.TextPrimary,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (!active?.protocolSummary.isNullOrBlank()) {
                    Text(
                        text = active?.protocolSummary.orEmpty(),
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Manual Step & Playback Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onStepPrev,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(TvPalette.SurfaceElevated)
                    .testTag("tv_ir_prev_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous IR code", tint = TvPalette.TextPrimary)
            }
            IconButton(
                onClick = onTogglePause,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(TvPalette.RoyalBlue.copy(alpha = 0.28f))
                    .testTag("tv_ir_pause_button")
            ) {
                Icon(
                    imageVector = if (state.irCyclePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (state.irCyclePaused) "Resume cycling" else "Pause cycling",
                    tint = TvPalette.ElectricBlue
                )
            }
            IconButton(
                onClick = onResend,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(TvPalette.SurfaceElevated)
                    .testTag("tv_ir_resend_button")
            ) {
                Icon(Icons.Rounded.Replay, contentDescription = "Resend current IR code", tint = TvPalette.Warning)
            }
            IconButton(
                onClick = onStepNext,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(TvPalette.SurfaceElevated)
                    .testTag("tv_ir_next_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next IR code", tint = TvPalette.TextPrimary)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onConfirmMatch,
                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.Connected),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1.35f)
                    .height(50.dp)
                    .testTag("tv_ir_match_button")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("My TV Responded!", color = Color.Black, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onStop,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier
                    .weight(0.65f)
                    .height(50.dp)
                    .testTag("tv_ir_stop_button")
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, tint = TvPalette.TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stop", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun VerifyStep(
    state: TvRemoteUiState,
    onVerifyCommand: (TvCommand) -> Unit,
    onCustomNameChange: (String) -> Unit,
    onSaveMatch: () -> Unit,
    onKeepSearching: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Verify ${state.irCycleLabel.ifBlank { state.selectedIrBrand.displayName }} with a quick key check before saving:",
            color = TvPalette.TextSecondary,
            fontFamily = PoppinsFontFamily,
            fontSize = 12.sp
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VerifyKeyButton(
                label = "Vol +",
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                passed = state.irWizardVerifyResults[TvCommand.VOLUME_UP],
                onClick = { onVerifyCommand(TvCommand.VOLUME_UP) },
                testTag = "tv_ir_verify_vol_up",
                modifier = Modifier.weight(1f)
            )
            VerifyKeyButton(
                label = "Vol −",
                icon = Icons.AutoMirrored.Rounded.VolumeDown,
                passed = state.irWizardVerifyResults[TvCommand.VOLUME_DOWN],
                onClick = { onVerifyCommand(TvCommand.VOLUME_DOWN) },
                testTag = "tv_ir_verify_vol_down",
                modifier = Modifier.weight(1f)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VerifyKeyButton(
                label = "Mute",
                icon = Icons.AutoMirrored.Rounded.VolumeMute,
                passed = state.irWizardVerifyResults[TvCommand.MUTE],
                onClick = { onVerifyCommand(TvCommand.MUTE) },
                testTag = "tv_ir_verify_mute",
                modifier = Modifier.weight(1f)
            )
            VerifyKeyButton(
                label = "Power",
                icon = Icons.Rounded.PowerSettingsNew,
                passed = state.irWizardVerifyResults[TvCommand.POWER],
                onClick = { onVerifyCommand(TvCommand.POWER) },
                testTag = "tv_ir_verify_power",
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = state.irWizardCustomName,
            onValueChange = onCustomNameChange,
            label = { Text("Remote name", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp) },
            placeholder = { Text("e.g. Living Room TV", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TvPalette.TextPrimary,
                unfocusedTextColor = TvPalette.TextPrimary,
                focusedBorderColor = TvPalette.Connected,
                unfocusedBorderColor = TvPalette.Border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tv_ir_wizard_name_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onSaveMatch,
                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.Connected),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1.25f)
                    .height(50.dp)
                    .testTag("tv_ir_wizard_save_button")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Remote", color = Color.Black, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onKeepSearching,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier
                    .weight(0.75f)
                    .height(50.dp)
                    .testTag("tv_ir_wizard_resume_button")
            ) {
                Text("Next Code", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun VerifyKeyButton(
    label: String,
    icon: ImageVector,
    passed: Boolean?,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val borderColor = when (passed) {
        true -> TvPalette.Connected.copy(alpha = 0.65f)
        false -> TvPalette.PowerRed.copy(alpha = 0.55f)
        null -> TvPalette.Border
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = TvPalette.SurfaceElevated,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .height(52.dp)
            .testTag(testTag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (passed == true) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (passed == true) TvPalette.Connected else TvPalette.ElectricBlue,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun WizardChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.3f) else TvPalette.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) TvPalette.ElectricBlue else TvPalette.Border),
        modifier = modifier
            .height(48.dp)
            .testTag(testTag)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) TvPalette.ElectricBlue else TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
