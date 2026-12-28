package com.example.feature.tools.drivechecker

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
fun FakeDriveCheckerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DriveCheckerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) viewModel.onDrivePicked(uri)
    }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val showingResult = state.phase == CheckPhase.DONE && state.report != null

    BackHandler(enabled = showingResult || state.isRunning) {
        if (showingResult) {
            viewModel.resetToStart()
        } else {
            viewModel.cancelCheck()
        }
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)

    val topTitle = when {
        showingResult -> stringResource(R.string.title_drive_check_result)
        else -> stringResource(R.string.title_fake_drive_checker)
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        when {
                            showingResult -> viewModel.resetToStart()
                            state.isRunning -> viewModel.cancelCheck()
                            else -> onBack()
                        }
                    },
                    modifier = Modifier.testTag("drive_checker_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = palette.textPrimary
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = topTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    ),
                    color = palette.textPrimary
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
            AnimatedContent(
                targetState = when {
                    showingResult -> DriveCheckerViewMode.RESULT
                    state.isRunning -> DriveCheckerViewMode.RUNNING
                    else -> DriveCheckerViewMode.START
                },
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "drive_checker_mode",
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) { viewMode ->
                when (viewMode) {
                    DriveCheckerViewMode.START -> StartDriveCheckContent(
                        state = state,
                        accentColor = accentColor,
                        primaryBtnText = primaryBtnText,
                        badgeBg = badgeBg,
                        onPickDrive = { folderPicker.launch(null) },
                        onSelectMode = viewModel::selectMode,
                        onStartCheck = viewModel::startCheck
                    )
                    DriveCheckerViewMode.RUNNING -> RunningDriveCheckContent(
                        state = state,
                        accentColor = accentColor,
                        badgeBg = badgeBg,
                        onCancel = viewModel::cancelCheck
                    )
                    DriveCheckerViewMode.RESULT -> ResultDriveCheckContent(
                        report = requireNotNull(state.report),
                        accentColor = accentColor,
                        primaryBtnText = primaryBtnText,
                        badgeBg = badgeBg,
                        onShare = {
                            val report = state.report ?: return@ResultDriveCheckContent
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Drive Check Result — ${report.driveName}")
                                putExtra(Intent.EXTRA_TEXT, report.toShareText())
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share report"))
                            }
                        },
                        onCheckAgain = viewModel::resetToStart
                    )
                }
            }
        }
    }
}

private enum class DriveCheckerViewMode {
    START, RUNNING, RESULT
}

@Composable
private fun StartDriveCheckContent(
    state: DriveCheckUiState,
    accentColor: Color,
    primaryBtnText: Color,
    badgeBg: Color,
    onPickDrive: () -> Unit,
    onSelectMode: (CheckMode) -> Unit,
    onStartCheck: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val target = state.target

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Drive status / picker card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onPickDrive)
                .testTag("drive_picker_card")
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
                        imageVector = if (target != null) Icons.Rounded.Check else Icons.Rounded.SdStorage,
                        contentDescription = stringResource(R.string.cd_drive_status),
                        tint = accentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target?.let {
                            if (it.isRemovableHint) "Drive connected" else it.displayName
                        } ?: "Choose SD card or USB drive",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = target?.claimedLabel ?: "Tap to select with Android storage picker",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }
        }

        // Mode cards (Quick / Full)
        CheckMode.entries.forEach { mode ->
            val selected = state.selectedMode == mode
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = palette.surface,
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) accentColor else palette.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onSelectMode(mode) }
                    .testTag("drive_mode_${mode.name.lowercase()}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = mode.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = mode.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }
        }

        // Safety info card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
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
                        text = "i",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = accentColor
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Your files stay",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Only free space is tested",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }
        }

        if (state.hasPendingCleanup) {
            val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = warnColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = warnColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Leftover test files from an earlier run are waiting to be removed. Reconnect that drive to clean them automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Button(
            onClick = if (target != null) onStartCheck else onPickDrive,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = primaryBtnText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("drive_start_check_btn")
        ) {
            Text(
                text = if (target != null) "Start check" else "Choose drive",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Large drives are tested in 128 MB files so FAT32's 4 GB limit is never hit. Quick checks cannot prove a drive is definitely genuine.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun RunningDriveCheckContent(
    state: DriveCheckUiState,
    accentColor: Color,
    badgeBg: Color,
    onCancel: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160),
        label = "drive_check_progress"
    )
    val percent = (animatedProgress * 100f).toInt().coerceIn(0, 100)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = palette.surface,
            border = BorderStroke(1.5.dp, accentColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when (state.phase) {
                        CheckPhase.CLEANING_PREVIOUS -> "Preparing drive"
                        CheckPhase.WRITING -> "Writing test files"
                        CheckPhase.VERIFYING -> "Verifying from drive"
                        CheckPhase.CLEANING -> "Removing test files"
                        else -> "Working"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.statusText.ifBlank { DriveFormatters.formatEta(state.etaMillis) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = accentColor,
                    trackColor = palette.progressTrack,
                    strokeCap = StrokeCap.Round
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = DriveFormatters.formatEta(state.etaMillis),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textSecondary
                )
            }
        }

        StatBadgeCard(
            badgeText = "W",
            title = "Write speed",
            subtitle = DriveFormatters.formatSpeed(state.writeSpeedMBps),
            badgeBg = badgeBg,
            accentColor = accentColor
        )
        StatBadgeCard(
            badgeText = "R",
            title = "Read speed",
            subtitle = DriveFormatters.formatSpeed(state.readSpeedMBps),
            badgeBg = badgeBg,
            accentColor = accentColor
        )
        StatBadgeCard(
            badgeText = "i",
            title = "Verified so far",
            subtitle = "${DriveFormatters.formatStorageSize(state.verifiedBytes)} of ${DriveFormatters.formatStorageSize(state.plannedTotalBytes)}",
            badgeBg = badgeBg,
            accentColor = accentColor
        )

        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = onCancel,
            enabled = state.phase != CheckPhase.CLEANING,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.5.dp, palette.borderStrong),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("drive_cancel_btn")
        ) {
            Text(
                text = if (state.phase == CheckPhase.CLEANING) "Cleaning up..." else "Cancel check",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
        }
    }
}

@Composable
private fun ResultDriveCheckContent(
    report: DriveCheckReport,
    accentColor: Color,
    primaryBtnText: Color,
    badgeBg: Color,
    onShare: () -> Unit,
    onCheckAgain: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val goodColor = if (palette.isDark) SemanticGoodDark else SemanticGood
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
    val badColor = if (palette.isDark) Color(0xFFEF5350) else Color(0xFFE53935)

    val (outcomeColor, outcomeIcon) = when (report.outcome) {
        DriveCheckOutcome.FAKE_OR_FAULTY -> badColor to Icons.Rounded.Close
        DriveCheckOutcome.PASSED -> (if (report.isCacheUncertain) warnColor else goodColor) to
            (if (report.isCacheUncertain) Icons.Rounded.WarningAmber else Icons.Rounded.Check)
        DriveCheckOutcome.QUICK_NO_ISSUE -> warnColor to Icons.Rounded.Info
        DriveCheckOutcome.INCOMPLETE -> warnColor to Icons.Rounded.WarningAmber
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Large bordered outcome card matching card_result_light/dark
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = palette.surface,
            border = BorderStroke(2.dp, outcomeColor),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drive_result_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = outcomeIcon,
                    contentDescription = report.headline,
                    tint = outcomeColor,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = report.headline,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp
                    ),
                    color = outcomeColor,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = report.summaryLine,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }

        StatBadgeCard(
            badgeText = "W",
            title = "Write speed",
            subtitle = DriveFormatters.formatSpeed(report.writeSpeedMBps),
            badgeBg = badgeBg,
            accentColor = accentColor
        )
        StatBadgeCard(
            badgeText = "R",
            title = "Read speed",
            subtitle = DriveFormatters.formatSpeed(report.readSpeedMBps),
            badgeBg = badgeBg,
            accentColor = accentColor
        )
        StatBadgeCard(
            badgeText = "!",
            title = "Advice",
            subtitle = report.adviceLine,
            badgeBg = badgeBg,
            accentColor = accentColor
        )

        if (report.isCacheUncertain && !report.cacheNote.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = warnColor.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = report.cacheNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        if (!report.cleanupComplete) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = badColor.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, badColor.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Some temporary test files could not be removed yet. Reconnect the drive and reopen this tool to clean them up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = onShare,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = primaryBtnText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("drive_share_report_btn")
        ) {
            Text(
                text = "Share report",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        TextButton(
            onClick = onCheckAgain,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(48.dp)
                .testTag("drive_check_again_btn")
        ) {
            Text(
                text = "Check another drive",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StatBadgeCard(
    badgeText: String,
    title: String,
    subtitle: String,
    badgeBg: Color,
    accentColor: Color
) {
    val palette = LocalDroidHubColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = "$title: $subtitle" }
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
                    text = badgeText,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
            }
            Spacer(Modifier.width(16.dp))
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
