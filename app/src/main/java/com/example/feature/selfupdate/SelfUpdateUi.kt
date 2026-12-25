package com.example.feature.selfupdate

import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val GlassBg = Color(0xFF14161D)
private val GlassCard = Color(0xFF1A1D26)
private val GlassBorder = Color(0xFF222634)
private val IndigoAccent = Color(0xFF818CF8)
private val VioletAccent = Color(0xFFA78BFA)
private val CyanAccent = Color(0xFF38BDF8)
private val EmeraldAccent = Color(0xFF34D399)
private val AmberAccent = Color(0xFFFBBF24)

@Composable
private fun rememberEffectiveReduceAnimations(appReduceAnimations: Boolean): Boolean {
    val context = LocalContext.current
    val systemAnimatorDisabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    return appReduceAnimations || systemAnimatorDisabled
}

@Composable
fun DashboardUpdateBanner(
    candidate: SelfUpdateCandidate,
    stage: SelfUpdateStage,
    isSnoozed: Boolean = false,
    reduceAnimations: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveReduced = rememberEffectiveReduceAnimations(reduceAnimations)
    val badgeScale = remember { Animatable(if (effectiveReduced) 1f else 0.9f) }
    LaunchedEffect(candidate.versionCode, effectiveReduced) {
        if (effectiveReduced) {
            badgeScale.snapTo(1f)
        } else {
            badgeScale.animateTo(1f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("dashboard_update_banner"),
        shape = RoundedCornerShape(18.dp),
        color = GlassBg,
        border = BorderStroke(1.dp, IndigoAccent.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            IndigoAccent.copy(alpha = 0.16f),
                            VioletAccent.copy(alpha = 0.10f),
                            CyanAccent.copy(alpha = 0.08f)
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .scale(badgeScale.value)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(IndigoAccent, VioletAccent))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdateAlt,
                    contentDescription = "App update available",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (stage == SelfUpdateStage.READY_TO_INSTALL) {
                        "Update v${candidate.versionName} ready to install"
                    } else {
                        "A2Z DroidHub v${candidate.versionName} available"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF3F4F6),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        stage == SelfUpdateStage.DOWNLOADING -> "Downloading update package..."
                        stage == SelfUpdateStage.VERIFYING -> "Verifying APK signature & integrity..."
                        stage == SelfUpdateStage.READY_TO_INSTALL -> "Verified · Tap to install in 1 tap"
                        isSnoozed -> "Snoozed for today · Tap to review & update"
                        else -> "Tap to view changelog & update seamlessly"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9CA3AF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = IndigoAccent.copy(alpha = 0.24f),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f))
            ) {
                Text(
                    text = if (stage == SelfUpdateStage.READY_TO_INSTALL) "Install" else "Update",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = CyanAccent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun SelfUpdateDialogHost(
    selfUpdateManager: SelfUpdateManager,
    migrationBackupManager: MigrationBackupManager,
    reduceAnimations: Boolean = false,
    onFeedbackMessage: (String) -> Unit = {}
) {
    val state by selfUpdateManager.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var showLogDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.manualFeedbackMessage) {
        val msg = state.manualFeedbackMessage ?: return@LaunchedEffect
        onFeedbackMessage(msg)
        selfUpdateManager.consumeManualFeedbackMessage()
    }

    LaunchedEffect(state.stage) {
        if (state.stage == SelfUpdateStage.READY_TO_INSTALL || state.stage == SelfUpdateStage.SUCCEEDED) {
            runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = migrationBackupManager.exportToUri(uri)
                onFeedbackMessage(res.getOrElse { it.message ?: "Backup export failed." })
            }
        }
    }

    if (state.showUpdateDialog && state.candidate != null) {
        AnimatedUpdateBottomSheet(
            state = state,
            selfUpdateManager = selfUpdateManager,
            reduceAnimations = reduceAnimations,
            onViewLog = { showLogDialog = true },
            onExportBackupClick = {
                exportLauncher.launch(selfUpdateManager.suggestedMigrationFileName())
            }
        )
    } else if (state.showWhatsNewSheet) {
        WhatsNewPostUpdateModalSheet(
            state = state,
            reduceAnimations = reduceAnimations,
            onOpenGitHub = { selfUpdateManager.openReleaseOnGitHub() },
            onDismiss = { selfUpdateManager.dismissWhatsNewSheet() }
        )
    }

    if (state.showUnknownSourcesDialog) {
        AlertDialog(
            onDismissRequest = { selfUpdateManager.dismissUnknownSourcesDialog() },
            containerColor = GlassBg,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.InstallMobile,
                    contentDescription = null,
                    tint = CyanAccent
                )
            },
            title = {
                Text(
                    text = "Allow App Installs",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Android requires enabling \"Allow from this source\" for A2Z DroidHub before installing verified GitHub updates directly in place.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = { selfUpdateManager.openUnknownSourcesSettings() },
                    modifier = Modifier.testTag("self_update_open_unknown_sources_btn")
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { selfUpdateManager.dismissUnknownSourcesDialog() }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (state.hasPendingUserAction) {
        AlertDialog(
            onDismissRequest = { selfUpdateManager.dismissPendingUserAction() },
            containerColor = GlassBg,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, tint = IndigoAccent)
                    Text("Confirm In-Place Update", style = MaterialTheme.typography.titleLarge)
                }
            },
            text = {
                Text(
                    text = "Tap Continue to confirm updating A2Z DroidHub via Android Package Installer. All your data and settings remain intact.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = { selfUpdateManager.proceedWithPendingUserAction() },
                    modifier = Modifier.testTag("self_update_confirm_system_prompt_btn")
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { selfUpdateManager.dismissPendingUserAction() }) {
                    Text("Not now")
                }
            }
        )
    }

    if (state.showMigrationAssistant) {
        MigrationAssistantDialog(
            verification = state.verification,
            onExportJson = {
                exportLauncher.launch(selfUpdateManager.suggestedMigrationFileName())
            },
            onOpenUninstall = { selfUpdateManager.openSystemUninstall() },
            onDismiss = { selfUpdateManager.dismissMigrationAssistant() }
        )
    }

    if (showLogDialog) {
        SelfUpdateInstallLogDialog(
            entries = state.installLog,
            releaseHistory = state.releaseHistory,
            onClear = { selfUpdateManager.clearInstallLog() },
            onDismiss = { showLogDialog = false }
        )
    }
}

private data class NoteSectionSpec(
    val title: String,
    val accent: Color,
    val icon: ImageVector,
    val items: List<String>
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AnimatedUpdateBottomSheet(
    state: SelfUpdateUiState,
    selfUpdateManager: SelfUpdateManager,
    reduceAnimations: Boolean,
    onViewLog: () -> Unit,
    onExportBackupClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val effectiveReduced = rememberEffectiveReduceAnimations(reduceAnimations)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val candidate = state.candidate
    val (installedName, _) = remember { selfUpdateManager.getInstalledVersionInfo() }
    val shizukuReady = remember(state.showUpdateDialog) { selfUpdateManager.isShizukuReady() }

    val animatedProgress by animateFloatAsState(
        targetValue = state.downloadProgress.coerceIn(0f, 1f),
        animationSpec = if (effectiveReduced) tween(0) else tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "self_update_progress"
    )

    val badgeScale = remember { Animatable(if (effectiveReduced) 1f else 0.78f) }
    LaunchedEffect(candidate?.versionCode, effectiveReduced) {
        if (effectiveReduced) {
            badgeScale.snapTo(1f)
        } else {
            badgeScale.animateTo(1f, animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
        }
    }

    val isDownloading = state.stage == SelfUpdateStage.DOWNLOADING
    val isBusy = isDownloading ||
        state.stage == SelfUpdateStage.VERIFYING ||
        state.stage == SelfUpdateStage.INSTALLING ||
        state.stage == SelfUpdateStage.CHECKING

    ModalBottomSheet(
        onDismissRequest = { if (!isDownloading) selfUpdateManager.dismissDialog() },
        sheetState = sheetState,
        containerColor = GlassBg,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("glassmorphic_update_dialog")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
                .animateContentSize(
                    animationSpec = if (effectiveReduced) tween(0) else tween(220, easing = FastOutSlowInEasing)
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: animated badge, title, close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .scale(badgeScale.value)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(IndigoAccent, VioletAccent, CyanAccent))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "A2Z DroidHub update",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "A2Z DroidHub Update",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF9FAFB),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (candidate?.isPreview == true) {
                            Surface(
                                shape = CircleShape,
                                color = AmberAccent.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, AmberAccent.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "Preview",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AmberAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (candidate != null) {
                        val releaseDateLabel = remember(candidate.publishedAt) {
                            candidate.publishedAt.take(10)
                                .takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) || it.isNotBlank() }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VersionPill(
                                fromVersion = "v${installedName.removePrefix("v")}",
                                toVersion = "v${candidate.versionName.removePrefix("v")}"
                            )
                            if (candidate.assetSizeBytes > 0L) {
                                MetadataBadge(Formatter.formatShortFileSize(context, candidate.assetSizeBytes))
                            }
                            if (!releaseDateLabel.isNullOrBlank()) {
                                MetadataBadge(releaseDateLabel)
                            }
                            MetadataBadge(
                                text = "Signed APK",
                                icon = Icons.Rounded.VerifiedUser,
                                tint = EmeraldAccent
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { selfUpdateManager.dismissDialog() },
                    enabled = !isDownloading,
                    modifier = Modifier.testTag("self_update_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close update sheet",
                        tint = Color(0xFF9CA3AF)
                    )
                }
            }

            // Scrollable body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 3-step install pipeline when downloading / verifying / ready / installing / succeeded
                if (isBusy || state.stage == SelfUpdateStage.READY_TO_INSTALL || state.stage == SelfUpdateStage.SUCCEEDED) {
                    ThreeStepProgressIndicator(
                        stage = state.stage,
                        reduceAnimations = effectiveReduced
                    )
                }

                // Live Download Progress Card with %, MB / MB, MB/s, and ETA
                AnimatedVisibility(
                    visible = isDownloading,
                    enter = if (effectiveReduced) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(),
                    exit = if (effectiveReduced) fadeOut(tween(0)) else fadeOut(tween(150)) + shrinkVertically()
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = GlassCard,
                        border = BorderStroke(1.dp, IndigoAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.statusMessage.ifBlank { "Downloading update..." },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFF3F4F6),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${(animatedProgress * 100f).toInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CyanAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = CyanAccent,
                                trackColor = Color.White.copy(alpha = 0.1f),
                                strokeCap = StrokeCap.Round
                            )
                            val dlMb = formatMegabytes(state.downloadedBytes)
                            val totalMb = if (state.totalBytes > 0L) formatMegabytes(state.totalBytes) else "—"
                            val speedMb = formatSpeedMegabytes(state.downloadSpeedBytesPerSec)
                            val etaLabel = formatEta(state.etaSeconds)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$dlMb / $totalMb · $speedMb · $etaLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF9CA3AF),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TextButton(
                                    onClick = { selfUpdateManager.cancelDownload() },
                                    modifier = Modifier.testTag("self_update_cancel_download_btn")
                                ) {
                                    Text("Cancel", color = Color(0xFFF87171))
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.stage == SelfUpdateStage.CHECKING ||
                        state.stage == SelfUpdateStage.VERIFYING ||
                        state.stage == SelfUpdateStage.INSTALLING,
                    enter = if (effectiveReduced) fadeIn(tween(0)) else fadeIn(tween(150)),
                    exit = if (effectiveReduced) fadeOut(tween(0)) else fadeOut(tween(150))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = IndigoAccent,
                            trackColor = Color.White.copy(alpha = 0.1f),
                            strokeCap = StrokeCap.Round
                        )
                        Text(
                            text = state.statusMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanAccent
                        )
                    }
                }

                if (candidate != null) {
                    val grouped = remember(
                        candidate.releaseNotes,
                        candidate.whatsNew,
                        candidate.whatsImproved,
                        candidate.whatsFixed,
                        candidate.otherChanges
                    ) {
                        SelfUpdateVerifier.parseGroupedReleaseNotes(
                            rawNotes = candidate.releaseNotes,
                            explicitNew = candidate.whatsNew,
                            explicitImproved = candidate.whatsImproved,
                            explicitFixed = candidate.whatsFixed,
                            explicitOther = candidate.otherChanges
                        )
                    }
                    GroupedChangelogCards(
                        grouped = grouped,
                        reduceAnimations = effectiveReduced,
                        animationKey = candidate.versionCode,
                        onOpenFullNotesOnGitHub = { selfUpdateManager.openReleaseOnGitHub() }
                    )
                }

                state.verification?.let { report ->
                    VerificationTicksCard(report = report)
                }

                if (shizukuReady && candidate != null && state.stage != SelfUpdateStage.SUCCEEDED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = GlassCard,
                        border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = VioletAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-install via Shizuku",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFF3F4F6)
                                )
                                Text(
                                    text = "Shizuku active · Install silently without prompts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9CA3AF)
                                )
                            }
                            Switch(
                                checked = state.autoInstallViaShizuku,
                                onCheckedChange = { selfUpdateManager.setAutoInstallViaShizuku(it) },
                                modifier = Modifier.testTag("self_update_shizuku_toggle")
                            )
                        }
                    }
                }

                if (state.stage == SelfUpdateStage.FAILED || state.failureType != SelfUpdateFailureType.NONE) {
                    FailureGuidanceCard(
                        failureType = state.failureType,
                        detail = state.statusMessage,
                        verification = state.verification,
                        onRetry = { selfUpdateManager.retryInstall() },
                        onOpenGitHub = { selfUpdateManager.openReleaseOnGitHub() },
                        onOpenMigrationAssistant = { selfUpdateManager.openMigrationAssistant() }
                    )
                }

                if (state.stage == SelfUpdateStage.SUCCEEDED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF065F46).copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldAccent)
                            Text(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFECFDF5),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else if (!isDownloading) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = GlassCard,
                        border = BorderStroke(1.dp, AmberAccent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("self_update_backup_reminder_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = "Backup reminder",
                                tint = AmberAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Back up before updating",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF3F4F6)
                                )
                                Text(
                                    text = "Export settings, rules, favorites & history as JSON.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9CA3AF)
                                )
                            }
                            TextButton(
                                onClick = onExportBackupClick,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("self_update_export_backup_btn")
                            ) {
                                Text("Backup", color = AmberAccent)
                            }
                        }
                    }
                }
            }

            // Secondary metadata row: Skip version + Update Log
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (candidate != null && !isBusy && state.stage != SelfUpdateStage.SUCCEEDED) {
                    TextButton(
                        onClick = { selfUpdateManager.skipCurrentVersion() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("self_update_skip_version_btn")
                    ) {
                        Text(
                            text = "Skip v${candidate.versionName.removePrefix("v")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF9CA3AF)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                TextButton(
                    onClick = onViewLog,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("self_update_view_log_btn")
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Update Log", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                }
            }

            // Primary / Secondary Action Row (morphing Update Now CTA + Later)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        if (isDownloading) selfUpdateManager.cancelDownload()
                        else if (state.stage == SelfUpdateStage.SUCCEEDED) selfUpdateManager.dismissDialog()
                        else selfUpdateManager.remindLater()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("self_update_later_btn"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Text(
                        text = when {
                            isDownloading -> "Cancel"
                            state.stage == SelfUpdateStage.SUCCEEDED -> "Done"
                            else -> "Later"
                        },
                        color = Color(0xFFE5E7EB)
                    )
                }

                if (candidate != null && state.stage != SelfUpdateStage.SUCCEEDED) {
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                            if (state.stage == SelfUpdateStage.FAILED) {
                                selfUpdateManager.retryInstall()
                            } else {
                                selfUpdateManager.downloadAndVerifySelected()
                            }
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .animateContentSize(
                                animationSpec = if (effectiveReduced) tween(0) else tween(200)
                            )
                            .testTag("self_update_now_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IndigoAccent,
                            contentColor = Color.White,
                            disabledContainerColor = IndigoAccent.copy(alpha = 0.42f),
                            disabledContentColor = Color.White.copy(alpha = 0.85f)
                        )
                    ) {
                        Text(
                            text = when {
                                state.stage == SelfUpdateStage.FAILED -> "Retry"
                                state.stage == SelfUpdateStage.READY_TO_INSTALL -> "Install Now"
                                isDownloading -> "Downloading ${(animatedProgress * 100f).toInt()}%"
                                state.stage == SelfUpdateStage.VERIFYING -> "Verifying..."
                                state.stage == SelfUpdateStage.INSTALLING -> "Installing..."
                                else -> "Update Now"
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreeStepProgressIndicator(
    stage: SelfUpdateStage,
    reduceAnimations: Boolean
) {
    val activeStep = when (stage) {
        SelfUpdateStage.DOWNLOADING -> 1
        SelfUpdateStage.VERIFYING -> 2
        SelfUpdateStage.READY_TO_INSTALL, SelfUpdateStage.INSTALLING -> 3
        SelfUpdateStage.SUCCEEDED -> 4
        else -> 0
    }
    if (activeStep == 0) return

    val steps = listOf(
        1 to "Download",
        2 to "Verify",
        3 to "Install"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = GlassCard,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("self_update_three_step_pipeline")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            steps.forEachIndexed { idx, (stepNum, label) ->
                val done = activeStep > stepNum
                val current = activeStep == stepNum
                val color by animateColorAsState(
                    targetValue = when {
                        done -> EmeraldAccent
                        current -> CyanAccent
                        else -> Color(0xFF6B7280)
                    },
                    animationSpec = if (reduceAnimations) tween(0) else tween(220),
                    label = "step_color_$stepNum"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (done) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "$label complete",
                            tint = color,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (current) CyanAccent.copy(alpha = 0.22f)
                                    else Color.White.copy(alpha = 0.08f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stepNum.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = color
                            )
                        }
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (current || done) FontWeight.SemiBold else FontWeight.Normal,
                        color = color
                    )
                }
                if (idx < steps.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        color = if (done) EmeraldAccent.copy(alpha = 0.55f) else GlassBorder
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupedChangelogCards(
    grouped: GroupedReleaseNotes,
    reduceAnimations: Boolean,
    animationKey: Int,
    onOpenFullNotesOnGitHub: () -> Unit
) {
    val allSections = remember(grouped) {
        buildList {
            if (grouped.whatsNew.isNotEmpty()) {
                add(NoteSectionSpec("New", EmeraldAccent, Icons.Rounded.AutoAwesome, grouped.whatsNew))
            }
            if (grouped.whatsImproved.isNotEmpty()) {
                add(NoteSectionSpec("Improved", CyanAccent, Icons.Rounded.Bolt, grouped.whatsImproved))
            }
            if (grouped.whatsFixed.isNotEmpty()) {
                add(NoteSectionSpec("Fixed", IndigoAccent, Icons.Rounded.Build, grouped.whatsFixed))
            }
            if (grouped.otherChanges.isNotEmpty()) {
                add(NoteSectionSpec("Other changes", Color(0xFF9CA3AF), Icons.Rounded.History, grouped.otherChanges))
            }
        }
    }

    val totalItems = grouped.totalLines
    var expanded by remember(animationKey) { mutableStateOf(false) }
    val maxVisible = if (expanded) totalItems else 10

    // Calculate visible slices across sections capped at 10 total when collapsed
    val visibleSections = remember(allSections, maxVisible) {
        var remaining = maxVisible
        allSections.mapNotNull { sec ->
            if (remaining <= 0) null
            else {
                val slice = sec.items.take(remaining)
                remaining -= slice.size
                if (slice.isEmpty()) null else sec.copy(items = slice)
            }
        }
    }

    val visibleLineCount = remember(visibleSections) { visibleSections.sumOf { it.items.size } }
    var revealIndex by remember(animationKey, expanded) {
        mutableIntStateOf(if (reduceAnimations) Int.MAX_VALUE else 0)
    }
    LaunchedEffect(animationKey, expanded, visibleLineCount, reduceAnimations) {
        if (reduceAnimations) {
            revealIndex = Int.MAX_VALUE
        } else {
            for (i in 1..visibleLineCount) {
                delay(60L)
                revealIndex = i
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        var globalIdx = 0
        visibleSections.forEach { section ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = GlassCard,
                border = BorderStroke(1.dp, section.accent.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = section.icon,
                            contentDescription = null,
                            tint = section.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = section.accent
                        )
                    }
                    section.items.forEach { line ->
                        val itemIndex = globalIdx++
                        val shown = reduceAnimations || itemIndex < revealIndex
                        val alpha by animateFloatAsState(
                            targetValue = if (shown) 1f else 0f,
                            animationSpec = if (reduceAnimations) tween(0) else tween(200),
                            label = "note_alpha_$itemIndex"
                        )
                        Row(
                            modifier = Modifier.alpha(alpha),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(section.accent)
                            )
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE5E7EB),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (totalItems > 10) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("self_update_show_more_btn")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (expanded) "Show less" else "Show more (${totalItems - 10} more)",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanAccent
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = onOpenFullNotesOnGitHub,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("self_update_github_notes_btn")
            ) {
                Text(
                    text = "View full notes on GitHub",
                    style = MaterialTheme.typography.labelMedium,
                    color = IndigoAccent
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = IndigoAccent,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewPostUpdateModalSheet(
    state: SelfUpdateUiState,
    reduceAnimations: Boolean = false,
    onOpenGitHub: () -> Unit,
    onDismiss: () -> Unit
) {
    val effectiveReduced = rememberEffectiveReduceAnimations(reduceAnimations)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val versionLabel = state.postUpdateVersionName.ifBlank { state.installedVersionName }.removePrefix("v")
    val grouped = remember(
        state.postUpdateReleaseNotes,
        state.postUpdateWhatsNew,
        state.postUpdateWhatsImproved,
        state.postUpdateWhatsFixed,
        state.postUpdateOtherChanges
    ) {
        SelfUpdateVerifier.parseGroupedReleaseNotes(
            rawNotes = state.postUpdateReleaseNotes,
            explicitNew = state.postUpdateWhatsNew,
            explicitImproved = state.postUpdateWhatsImproved,
            explicitFixed = state.postUpdateWhatsFixed,
            explicitOther = state.postUpdateOtherChanges
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GlassBg,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("whats_new_post_update_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(EmeraldAccent, CyanAccent))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "What's new in v$versionLabel",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "What's new in v$versionLabel",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF9FAFB)
                    )
                    Text(
                        text = "Updated cleanly · Everything ready to use",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldAccent
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                GroupedChangelogCards(
                    grouped = grouped,
                    reduceAnimations = effectiveReduced,
                    animationKey = state.installedVersionCode,
                    onOpenFullNotesOnGitHub = onOpenGitHub
                )
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("whats_new_got_it_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = IndigoAccent,
                    contentColor = Color.White
                )
            ) {
                Text("Got it", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun VersionPill(fromVersion: String, toVersion: String) {
    Surface(
        shape = CircleShape,
        color = IndigoAccent.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, IndigoAccent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = fromVersion,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFD1D5DB)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = CyanAccent,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = toVersion,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = CyanAccent
            )
        }
    }
}

@Composable
private fun MetadataBadge(
    text: String,
    icon: ImageVector? = null,
    tint: Color = Color(0xFFD1D5DB)
) {
    Surface(
        shape = CircleShape,
        color = GlassCard,
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

private fun formatSpeedMegabytes(bytesPerSec: Long): String {
    val mbps = bytesPerSec.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB/s", mbps)
}

private fun formatEta(seconds: Long): String {
    return when {
        seconds < 0L -> "ETA --"
        seconds == 0L -> "Finishing"
        seconds < 60L -> "~${seconds}s left"
        else -> {
            val mins = seconds / 60L
            val rem = seconds % 60L
            "~${mins}m ${rem}s left"
        }
    }
}

@Composable
private fun VerificationTicksCard(report: SelfUpdateVerificationReport) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = GlassCard,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                Text(
                    text = "Pre-Install Verification",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF3F4F6)
                )
            }
            VerificationRow(
                ok = report.sizeMatches,
                label = if (report.sizeMatches) "Asset size matches release" else "File size mismatch"
            )
            VerificationRow(
                ok = report.sha256Status == Sha256CheckStatus.VERIFIED,
                warnOnly = report.sha256Status == Sha256CheckStatus.MISSING_CHECKSUMS,
                label = when (report.sha256Status) {
                    Sha256CheckStatus.VERIFIED -> "SHA-256 checksum verified"
                    Sha256CheckStatus.MISSING_CHECKSUMS -> "SHA256SUMS.txt optional (archive verified)"
                    Sha256CheckStatus.MISMATCH -> "SHA-256 checksum mismatch"
                }
            )
            VerificationRow(
                ok = report.packageNameMatches,
                label = if (report.packageNameMatches) "Package ID verified (${report.parsedPackageName})" else "Package ID mismatch"
            )
            VerificationRow(
                ok = report.sameSigningKey,
                label = if (report.sameSigningKey) {
                    "Release signature matches (${report.installedKeyShort})"
                } else {
                    "Different key: installed ${report.installedKeyShort} vs APK ${report.apkKeyShort}"
                }
            )
        }
    }
}

@Composable
private fun VerificationRow(
    ok: Boolean,
    warnOnly: Boolean = false,
    label: String
) {
    val icon = when {
        ok -> Icons.Rounded.CheckCircle
        warnOnly -> Icons.Rounded.Info
        else -> Icons.Rounded.ErrorOutline
    }
    val tint = when {
        ok -> EmeraldAccent
        warnOnly -> CyanAccent
        else -> Color(0xFFF87171)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (ok || warnOnly) Color(0xFFE5E7EB) else Color(0xFFFCA5A5)
        )
    }
}

@Composable
private fun FailureGuidanceCard(
    failureType: SelfUpdateFailureType,
    detail: String,
    verification: SelfUpdateVerificationReport?,
    onRetry: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenMigrationAssistant: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF7F1D1D).copy(alpha = 0.32f),
        border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = Color(0xFFFCA5A5),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = failureType.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFFEE2E2)
                )
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFECACA)
                )
            }
            if (failureType == SelfUpdateFailureType.DIFFERENT_SIGNING_KEY && verification != null) {
                Text(
                    text = "Installed: ${verification.installedKeyShort} | Update: ${verification.apkKeyShort}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFFECACA)
                )
            }
            if (failureType.plainFix.isNotBlank()) {
                Text(
                    text = failureType.plainFix,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFECACA)
                )
            }
            when (failureType) {
                SelfUpdateFailureType.DIFFERENT_SIGNING_KEY -> {
                    Button(
                        onClick = onOpenMigrationAssistant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("self_update_migration_btn")
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Migration Assistant")
                    }
                }
                else -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Try again")
                        }
                        TextButton(
                            onClick = onOpenGitHub,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Open release")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MigrationAssistantDialog(
    verification: SelfUpdateVerificationReport?,
    onExportJson: () -> Unit,
    onOpenUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GlassBg,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = IndigoAccent)
                Text("Signing-Key Migration Assistant", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (verification != null && !verification.sameSigningKey) {
                    Text(
                        text = "Signing key changed — uninstall current version once, then install the new APK from Downloads. (Installed ${verification.installedKeyShort} vs APK ${verification.apkKeyShort}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        text = "Move your settings, notes, clipboard, DNS rules, saved apps, and Edge Panel layout to a build signed with another key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = GlassCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Step 1 · Export complete JSON backup", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        Button(
                            onClick = onExportJson,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("migration_export_json_btn")
                        ) {
                            Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export migration backup (.json)")
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = GlassCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Step 2 · Uninstall this build & install new APK", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        FilledTonalButton(
                            onClick = onOpenUninstall,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("migration_uninstall_btn")
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Uninstall Screen")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun SelfUpdateInstallLogDialog(
    entries: List<SelfUpdateInstallLogEntry>,
    releaseHistory: List<ReleaseChangelogEntry> = emptyList(),
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val displayReleases = remember(releaseHistory) {
        if (releaseHistory.isNotEmpty()) {
            releaseHistory
        } else {
            val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(null)
            listOf(
                ReleaseChangelogEntry(
                    versionName = com.example.BuildConfig.VERSION_NAME.removePrefix("v"),
                    versionCode = com.example.BuildConfig.VERSION_CODE,
                    publishedAt = "Current release",
                    whatsNew = grouped.whatsNew,
                    whatsImproved = grouped.whatsImproved,
                    whatsFixed = grouped.whatsFixed,
                    otherChanges = grouped.otherChanges
                )
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GlassBg,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = CyanAccent)
                Text("Update Log & Release Notes", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                displayReleases.forEach { rel ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = GlassCard,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "v${rel.versionName.removePrefix("v")}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF9FAFB)
                                )
                                if (rel.publishedAt.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = IndigoAccent.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = rel.publishedAt,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = IndigoAccent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            ReleaseGroupBullets("New", EmeraldAccent, rel.whatsNew)
                            ReleaseGroupBullets("Improved", CyanAccent, rel.whatsImproved)
                            ReleaseGroupBullets("Fixed", IndigoAccent, rel.whatsFixed)
                            ReleaseGroupBullets("Other changes", Color(0xFF9CA3AF), rel.otherChanges)
                        }
                    }
                }

                if (entries.isNotEmpty()) {
                    HorizontalDivider(color = GlassBorder)
                    Text(
                        text = "Install Activity (${entries.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = AmberAccent
                    )
                    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                    entries.forEachIndexed { idx, entry ->
                        if (idx > 0) HorizontalDivider(color = GlassBorder.copy(alpha = 0.6f))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "v${entry.versionName.removePrefix("v")} (${entry.versionCode}) · ${entry.status}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF3F4F6)
                                )
                                Text(
                                    text = fmt.format(Date(entry.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (entry.failureType != SelfUpdateFailureType.NONE) {
                                Text(
                                    text = "Type: ${entry.failureType.title}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            val cleanDetail = SelfUpdateVerifier.sanitizeChangelogLine(entry.detail).ifBlank { entry.detail }
                            Text(
                                text = cleanDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("Clear history") }
            }
        }
    )
}

@Composable
private fun ReleaseGroupBullets(
    title: String,
    accent: Color,
    lines: List<String>
) {
    if (lines.isEmpty()) return
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = accent
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { line ->
            val clean = SelfUpdateVerifier.sanitizeChangelogLine(line).ifBlank { line }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = clean,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFE5E7EB),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun FirstRunRestoreCard(
    onRestoreClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    CleanCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Restore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Migrating from an older build?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Restore your settings, notes, clipboard, DNS rules, saved apps & Edge Panel layout.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismissClick,
                    modifier = Modifier.testTag("first_run_restore_dismiss_btn")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss restore prompt")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRestoreClick,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("first_run_restore_backup_btn")
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore backup")
                }
                TextButton(
                    onClick = onDismissClick,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Not now")
                }
            }
        }
    }
}
