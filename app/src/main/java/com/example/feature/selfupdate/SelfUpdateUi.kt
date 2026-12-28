package com.example.feature.selfupdate

import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdateAlt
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
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.version.ReleaseVersioning
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SyncModalSystemBars
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private tailrec fun android.content.Context.findSelfUpdateHostActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findSelfUpdateHostActivity()
    else -> null
}

@Immutable
private data class UpdateSheetPalette(
    val isDark: Boolean,
    val sheet: Color,
    val card: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val primaryButtonBg: Color,
    val primaryButtonText: Color,
    val iconTileBg: Color,
    val newIcon: Color,
    val improvedIcon: Color,
    val fixedIcon: Color,
    val otherIcon: Color,
    val progressTrack: Color,
    val divider: Color,
    val errorBg: Color,
    val errorText: Color,
    val errorAccent: Color,
    val successBg: Color,
    val successText: Color,
    val successAccent: Color
)

@Composable
private fun rememberUpdateSheetPalette(): UpdateSheetPalette {
    val isDark = LocalDroidHubColors.current.isDark
    return remember(isDark) {
        if (isDark) {
            UpdateSheetPalette(
                isDark = true,
                sheet = Color(0xFF1A2035),
                card = Color(0xFF242B45),
                text = Color(0xFFEEF1FB),
                secondary = Color(0xFFA3ACCB),
                accent = Color(0xFF7C9BFF),
                primaryButtonBg = Color(0xFF2B48C4),
                primaryButtonText = Color(0xFFFFFFFF),
                iconTileBg = Color(0xFF2B48C4),
                newIcon = Color(0xFF34D399),
                improvedIcon = Color(0xFF7C9BFF),
                fixedIcon = Color(0xFFFBBF24),
                otherIcon = Color(0xFFA3ACCB),
                progressTrack = Color(0xFF323B5C),
                divider = Color(0xFFEEF1FB).copy(alpha = 0.08f),
                errorBg = Color(0xFF3B1D27),
                errorText = Color(0xFFFEE2E2),
                errorAccent = Color(0xFFF87171),
                successBg = Color(0xFF12372F),
                successText = Color(0xFFECFDF5),
                successAccent = Color(0xFF34D399)
            )
        } else {
            UpdateSheetPalette(
                isDark = false,
                sheet = Color(0xFFFFFFFF),
                card = Color(0xFFEEF1F8),
                text = Color(0xFF141B34),
                secondary = Color(0xFF5B6482),
                accent = Color(0xFF2447D5),
                primaryButtonBg = Color(0xFF2447D5),
                primaryButtonText = Color(0xFFFFFFFF),
                iconTileBg = Color(0xFF2447D5),
                newIcon = Color(0xFF0D9488),
                improvedIcon = Color(0xFF2447D5),
                fixedIcon = Color(0xFFD97706),
                otherIcon = Color(0xFF5B6482),
                progressTrack = Color(0xFFDCE2F0),
                divider = Color(0xFF141B34).copy(alpha = 0.08f),
                errorBg = Color(0xFFFEF2F2),
                errorText = Color(0xFF7F1D1D),
                errorAccent = Color(0xFFDC2626),
                successBg = Color(0xFFECFDF5),
                successText = Color(0xFF065F46),
                successAccent = Color(0xFF059669)
            )
        }
    }
}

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
    val p = rememberUpdateSheetPalette()
    val effectiveReduced = rememberEffectiveReduceAnimations(reduceAnimations)
    val badgeScale = remember { Animatable(if (effectiveReduced) 1f else 0.9f) }
    LaunchedEffect(candidate.versionCode, effectiveReduced) {
        if (effectiveReduced) {
            badgeScale.snapTo(1f)
        } else {
            badgeScale.animateTo(1f, animationSpec = tween(180, easing = FastOutSlowInEasing))
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("dashboard_update_banner"),
        shape = RoundedCornerShape(18.dp),
        color = p.sheet,
        border = BorderStroke(1.dp, p.accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .scale(badgeScale.value)
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.iconTileBg),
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
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        stage == SelfUpdateStage.DOWNLOADING -> "Downloading update..."
                        stage == SelfUpdateStage.VERIFYING -> "Checking update..."
                        stage == SelfUpdateStage.READY_TO_INSTALL -> "Ready to install"
                        isSnoozed -> "Snoozed for today · Tap to review & update"
                        else -> "Tap to see what's new and update"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = p.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = p.accent.copy(alpha = 0.14f)
            ) {
                Text(
                    text = if (stage == SelfUpdateStage.READY_TO_INSTALL) "Install" else "Update",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accent,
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
    val p = rememberUpdateSheetPalette()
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
            containerColor = p.sheet,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.InstallMobile,
                    contentDescription = null,
                    tint = p.accent
                )
            },
            title = {
                Text(
                    text = "Allow app installs",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = p.text
                )
            },
            text = {
                Text(
                    text = "Turn on \"Allow from this source\" for A2Z DroidHub so the update can install cleanly over your current app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = p.secondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { selfUpdateManager.openUnknownSourcesSettings() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.primaryButtonBg,
                        contentColor = p.primaryButtonText
                    ),
                    modifier = Modifier.testTag("self_update_open_unknown_sources_btn")
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { selfUpdateManager.dismissUnknownSourcesDialog() }) {
                    Text("Cancel", color = p.secondary)
                }
            }
        )
    }

    if (state.hasPendingUserAction) {
        AlertDialog(
            onDismissRequest = { selfUpdateManager.dismissPendingUserAction() },
            containerColor = p.sheet,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, tint = p.accent)
                    Text("Confirm update", style = MaterialTheme.typography.titleLarge, color = p.text)
                }
            },
            text = {
                Text(
                    text = "Tap Continue to install this update over A2Z DroidHub. Your settings and saved data stay safe.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = p.secondary
                )
            },
            confirmButton = {
                val hostActivity = LocalContext.current.findSelfUpdateHostActivity()
                Button(
                    onClick = { selfUpdateManager.proceedWithPendingUserAction(activity = hostActivity) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.primaryButtonBg,
                        contentColor = p.primaryButtonText
                    ),
                    modifier = Modifier.testTag("self_update_confirm_system_prompt_btn")
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { selfUpdateManager.dismissPendingUserAction() }) {
                    Text("Not now", color = p.secondary)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnimatedUpdateBottomSheet(
    state: SelfUpdateUiState,
    selfUpdateManager: SelfUpdateManager,
    reduceAnimations: Boolean,
    onExportBackupClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val p = rememberUpdateSheetPalette()
    val effectiveReduced = rememberEffectiveReduceAnimations(reduceAnimations)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val candidate = state.candidate ?: return
    val (installedName, _) = remember { selfUpdateManager.getInstalledVersionInfo() }
    val shizukuReady = remember(state.showUpdateDialog) { selfUpdateManager.isShizukuReady() }

    val animatedProgress by animateFloatAsState(
        targetValue = state.downloadProgress.coerceIn(0f, 1f),
        animationSpec = if (effectiveReduced) tween(0) else tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "self_update_progress"
    )

    val badgeScale = remember { Animatable(if (effectiveReduced) 1f else 0.86f) }
    LaunchedEffect(candidate.versionCode, effectiveReduced) {
        if (effectiveReduced) {
            badgeScale.snapTo(1f)
        } else {
            badgeScale.animateTo(1f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
        }
    }

    val isDownloading = state.stage == SelfUpdateStage.DOWNLOADING
    val isVerifying = state.stage == SelfUpdateStage.VERIFYING
    val isInstalling = state.stage == SelfUpdateStage.INSTALLING
    val isBusy = isDownloading || isVerifying || isInstalling || state.stage == SelfUpdateStage.CHECKING
    val isFailed = state.stage == SelfUpdateStage.FAILED || state.failureType != SelfUpdateFailureType.NONE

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

    val highlightPoints = remember(grouped) {
        SelfUpdateVerifier.extractUpdateHighlightPoints(grouped, maxPoints = 3)
    }

    val sizeLabel = remember(candidate.assetSizeBytes, context) {
        if (candidate.assetSizeBytes > 0L) {
            Formatter.formatShortFileSize(context, candidate.assetSizeBytes)
        } else {
            "Ready"
        }
    }

    val releaseDateLabel = remember(candidate.publishedAt) {
        formatReleaseDateShort(candidate.publishedAt)
    }

    val (versionTopLine, versionBottomLine) = remember(candidate.versionName) {
        splitVersionDisplay(candidate.versionName)
    }

    val currentVerClean = remember(installedName) {
        SelfUpdateVerifier.normalizeVersionName(installedName)
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isDownloading) selfUpdateManager.dismissDialog() },
        sheetState = sheetState,
        containerColor = p.sheet,
        scrimColor = Color.Black.copy(alpha = if (p.isDark) 0.62f else 0.45f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(p.secondary.copy(alpha = 0.25f))
            )
        },
        modifier = Modifier
            .statusBarsPadding()
            .testTag("glassmorphic_update_dialog")
    ) {
        SyncModalSystemBars(isDark = p.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 14.dp)
                .animateContentSize(
                    animationSpec = if (effectiveReduced) tween(0) else tween(200, easing = FastOutSlowInEasing)
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Centered Download Icon, Title & Subtitle
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .scale(badgeScale.value)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.iconTileBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Update available",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(Modifier.height(2.dp))

                Text(
                    text = "A new version is ready",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        lineHeight = 30.sp
                    ),
                    color = p.text,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "An update makes your app better and fixes known problems.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    ),
                    color = p.secondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            // 2. "Why should I update?" card (real GitHub release notes, up to 3 points, zero invented notes)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = p.card,
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("self_update_notes_card")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Why should I update?",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        ),
                        color = p.text
                    )

                    if (highlightPoints.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(22.dp)
                            )
                            Text(
                                text = SelfUpdateVerifier.EMPTY_NOTES_FALLBACK,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
                                ),
                                color = p.secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        highlightPoints.forEachIndexed { idx, point ->
                            val icon = when (point.kind) {
                                SelfUpdateVerifier.UpdateHighlightKind.NEW -> Icons.Rounded.AutoAwesome
                                SelfUpdateVerifier.UpdateHighlightKind.IMPROVED -> Icons.Rounded.Edit
                                SelfUpdateVerifier.UpdateHighlightKind.FIXED -> Icons.Rounded.Build
                                SelfUpdateVerifier.UpdateHighlightKind.OTHER -> Icons.Rounded.Bolt
                            }
                            val tint = when (point.kind) {
                                SelfUpdateVerifier.UpdateHighlightKind.NEW -> p.newIcon
                                SelfUpdateVerifier.UpdateHighlightKind.IMPROVED -> p.improvedIcon
                                SelfUpdateVerifier.UpdateHighlightKind.FIXED -> p.fixedIcon
                                SelfUpdateVerifier.UpdateHighlightKind.OTHER -> p.otherIcon
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("self_update_highlight_$idx"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = point.label,
                                    tint = tint,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = point.label,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        ),
                                        color = p.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = point.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp
                                        ),
                                        color = p.secondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Download size, "Wi-Fi is recommended", real current version, date, and new version
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = p.card,
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("self_update_size_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Download size: $sizeLabel",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            ),
                            color = p.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Wi-Fi is recommended",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = p.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaLine = buildString {
                            if (currentVerClean.isNotBlank()) append("Current v$currentVerClean")
                            if (releaseDateLabel.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(releaseDateLabel)
                            }
                        }
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                color = p.secondary.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = versionTopLine,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = p.accent,
                            maxLines = 1
                        )
                        if (versionBottomLine.isNotBlank()) {
                            Text(
                                text = versionBottomLine,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                                color = p.accent,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Live Download Progress Card (shows progress bar with %)
            AnimatedVisibility(
                visible = isDownloading,
                enter = if (effectiveReduced) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(),
                exit = if (effectiveReduced) fadeOut(tween(0)) else fadeOut(tween(150)) + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.card,
                    border = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("self_update_download_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.statusMessage.ifBlank { "Downloading update..." },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = p.text,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${(animatedProgress * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = p.accent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            color = p.accent,
                            trackColor = p.progressTrack,
                            strokeCap = StrokeCap.Round
                        )
                        val dlMb = formatMegabytes(state.downloadedBytes)
                        val totalMb = if (state.totalBytes > 0L) formatMegabytes(state.totalBytes) else "—"
                        val speedMb = formatSpeedMegabytes(state.downloadSpeedBytesPerSec)
                        val etaLabel = formatEta(state.etaSeconds)
                        Text(
                            text = "$dlMb / $totalMb · $speedMb · $etaLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = p.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Indeterminate verifying / installing state
            AnimatedVisibility(
                visible = state.stage == SelfUpdateStage.CHECKING || isVerifying || isInstalling,
                enter = if (effectiveReduced) fadeIn(tween(0)) else fadeIn(tween(150)),
                exit = if (effectiveReduced) fadeOut(tween(0)) else fadeOut(tween(150))
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.card,
                    border = null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = p.accent,
                            trackColor = p.progressTrack,
                            strokeCap = StrokeCap.Round
                        )
                        Text(
                            text = state.statusMessage.ifBlank {
                                if (isVerifying) "Checking update..." else "Opening installer..."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = p.accent
                        )
                    }
                }
            }

            // Failure card with clear reason & Try again
            if (isFailed) {
                FailureGuidanceCard(
                    palette = p,
                    failureType = state.failureType,
                    detail = state.statusMessage,
                    verification = state.verification,
                    onRetry = { selfUpdateManager.retryInstall() },
                    onOpenGitHub = { selfUpdateManager.openReleaseOnGitHub() },
                    onOpenMigrationAssistant = { selfUpdateManager.openMigrationAssistant() }
                )
            }

            // Success card
            if (state.stage == SelfUpdateStage.SUCCEEDED) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.successBg,
                    border = null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Update complete",
                            tint = p.successAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = state.statusMessage.ifBlank { "Update complete." },
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = p.successText
                        )
                    }
                }
            }

            // Optional Shizuku auto-install toggle (only when Shizuku is ready)
            if (shizukuReady && state.stage != SelfUpdateStage.SUCCEEDED && !isDownloading) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.card,
                    border = null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Install via Shizuku",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = p.text
                            )
                            Text(
                                text = "No extra prompt when possible",
                                style = MaterialTheme.typography.labelSmall,
                                color = p.secondary
                            )
                        }
                        Switch(
                            checked = state.autoInstallViaShizuku,
                            onCheckedChange = { selfUpdateManager.setAutoInstallViaShizuku(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White),
                            modifier = Modifier.testTag("self_update_shizuku_toggle")
                        )
                    }
                }
            }

            // 4. "Keep a backup" card with working "Back up" button
            if (!isDownloading && state.stage != SelfUpdateStage.SUCCEEDED) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.card,
                    border = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("self_update_backup_reminder_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Keep a backup",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                ),
                                color = p.text
                            )
                            Text(
                                text = "Saves your settings and favorites",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = p.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = onExportBackupClick,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("self_update_export_backup_btn")
                        ) {
                            Text(
                                text = "Back up",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                ),
                                color = p.accent
                            )
                        }
                    }
                }
            }

            // 5. Large stacked pill buttons: "Update now" then "Remind me later"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.stage != SelfUpdateStage.SUCCEEDED) {
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                            if (isFailed) {
                                selfUpdateManager.retryInstall()
                            } else {
                                selfUpdateManager.downloadAndVerifySelected()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .animateContentSize(
                                animationSpec = if (effectiveReduced) tween(0) else tween(200)
                            )
                            .testTag("self_update_now_btn"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.primaryButtonBg,
                            contentColor = p.primaryButtonText,
                            disabledContainerColor = p.primaryButtonBg.copy(alpha = 0.55f),
                            disabledContentColor = p.primaryButtonText.copy(alpha = 0.9f)
                        )
                    ) {
                        Text(
                            text = when {
                                isFailed -> "Try again"
                                state.stage == SelfUpdateStage.READY_TO_INSTALL -> "Install now"
                                isDownloading -> "Downloading ${(animatedProgress * 100f).toInt()}%"
                                isVerifying -> "Checking update..."
                                isInstalling -> "Opening installer..."
                                else -> "Update now"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            maxLines = 1
                        )
                    }
                }

                Button(
                    onClick = {
                        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        when {
                            isDownloading -> selfUpdateManager.cancelDownload()
                            isInstalling -> selfUpdateManager.cancelOngoingInstall()
                            state.stage == SelfUpdateStage.SUCCEEDED -> selfUpdateManager.dismissDialog()
                            else -> selfUpdateManager.remindLater()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("self_update_later_btn"),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.card,
                        contentColor = p.text
                    ),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp)
                ) {
                    Text(
                        text = when {
                            isDownloading -> "Cancel"
                            isInstalling -> "Cancel install"
                            state.stage == SelfUpdateStage.SUCCEEDED -> "Done"
                            else -> "Remind me later"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        ),
                        maxLines = 1
                    )
                }
            }

            // 6. Bottom links: "Skip this version" and "See all changes"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isBusy && state.stage != SelfUpdateStage.SUCCEEDED) {
                    TextButton(
                        onClick = { selfUpdateManager.skipCurrentVersion() },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("self_update_skip_version_btn")
                    ) {
                        Text(
                            text = "Skip this version",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp
                            ),
                            color = p.accent
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                TextButton(
                    onClick = { selfUpdateManager.openReleaseOnGitHub() },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("self_update_github_notes_btn")
                ) {
                    Text(
                        text = "See all changes",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp
                        ),
                        color = p.accent
                    )
                }
            }
        }
    }
}

private fun splitVersionDisplay(rawVersion: String): Pair<String, String> {
    val clean = SelfUpdateVerifier.normalizeVersionName(rawVersion)
    val buildRegex = Regex("""^(.*?)[-+]?build\.?(\d+)$""", RegexOption.IGNORE_CASE)
    val match = buildRegex.find(clean)
    return if (match != null) {
        val base = match.groupValues[1].ifBlank { clean }
        val build = match.groupValues[2]
        "Version $base" to "build $build"
    } else {
        "Version $clean" to ""
    }
}

private fun formatReleaseDateShort(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    // Already human-formatted (e.g., preview "Dec 26, 2026")
    if (!trimmed.contains("-") && !trimmed.contains("T")) return trimmed
    return runCatching {
        val iso = trimmed.take(10)
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(iso) ?: return@runCatching iso
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(date)
    }.getOrDefault(trimmed.take(10))
}

@Composable
private fun FailureGuidanceCard(
    palette: UpdateSheetPalette,
    failureType: SelfUpdateFailureType,
    detail: String,
    verification: SelfUpdateVerificationReport?,
    onRetry: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenMigrationAssistant: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.errorBg,
        border = null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("self_update_failure_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = "Update error",
                    tint = palette.errorAccent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = failureType.title.ifBlank { "Update failed" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = palette.errorText
                )
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.errorText.copy(alpha = 0.92f)
                )
            }
            if (failureType == SelfUpdateFailureType.DIFFERENT_SIGNING_KEY && verification != null) {
                Text(
                    text = "Installed: ${verification.installedKeyShort} | Update: ${verification.apkKeyShort}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = palette.errorText.copy(alpha = 0.9f)
                )
            }
            if (failureType.plainFix.isNotBlank() && failureType.plainFix != detail) {
                Text(
                    text = failureType.plainFix,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.errorText.copy(alpha = 0.85f)
                )
            }
            if (failureType == SelfUpdateFailureType.DIFFERENT_SIGNING_KEY) {
                Button(
                    onClick = onOpenMigrationAssistant,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryButtonBg,
                        contentColor = palette.primaryButtonText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("self_update_migration_btn")
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Back up & switch")
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onRetry,
                        border = BorderStroke(1.dp, palette.errorAccent.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("self_update_retry_inline_btn")
                    ) {
                        Text("Try again", color = palette.errorText, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = onOpenGitHub,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Open release", color = palette.errorAccent)
                    }
                }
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
    val p = rememberUpdateSheetPalette()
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
    val highlights = remember(grouped) {
        SelfUpdateVerifier.extractUpdateHighlightPoints(grouped, maxPoints = 6)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = p.sheet,
        scrimColor = Color.Black.copy(alpha = if (p.isDark) 0.62f else 0.45f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(p.secondary.copy(alpha = 0.25f))
            )
        },
        modifier = Modifier
            .statusBarsPadding()
            .testTag("whats_new_post_update_sheet")
    ) {
        SyncModalSystemBars(isDark = p.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.successAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Updated to v$versionLabel",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = "What's new in v$versionLabel",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                ),
                color = p.text,
                textAlign = TextAlign.Center
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = p.card,
                border = null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (highlights.isEmpty()) {
                        Text(
                            text = SelfUpdateVerifier.EMPTY_NOTES_FALLBACK,
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.secondary
                        )
                    } else {
                        highlights.forEach { point ->
                            val icon = when (point.kind) {
                                SelfUpdateVerifier.UpdateHighlightKind.NEW -> Icons.Rounded.AutoAwesome
                                SelfUpdateVerifier.UpdateHighlightKind.IMPROVED -> Icons.Rounded.Edit
                                SelfUpdateVerifier.UpdateHighlightKind.FIXED -> Icons.Rounded.Build
                                SelfUpdateVerifier.UpdateHighlightKind.OTHER -> Icons.Rounded.Bolt
                            }
                            val tint = when (point.kind) {
                                SelfUpdateVerifier.UpdateHighlightKind.NEW -> p.newIcon
                                SelfUpdateVerifier.UpdateHighlightKind.IMPROVED -> p.improvedIcon
                                SelfUpdateVerifier.UpdateHighlightKind.FIXED -> p.fixedIcon
                                SelfUpdateVerifier.UpdateHighlightKind.OTHER -> p.otherIcon
                            }
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(icon, contentDescription = point.label, tint = tint, modifier = Modifier.size(20.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(point.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = p.text)
                                    Text(point.detail, style = MaterialTheme.typography.bodySmall, color = p.secondary)
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("whats_new_got_it_btn"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = p.primaryButtonBg,
                    contentColor = p.primaryButtonText
                )
            ) {
                Text("Got it", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            TextButton(
                onClick = onOpenGitHub,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("See all changes", color = p.accent, fontWeight = FontWeight.Medium)
            }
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
fun MigrationAssistantDialog(
    verification: SelfUpdateVerificationReport?,
    onExportJson: () -> Unit,
    onOpenUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = rememberUpdateSheetPalette()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.sheet,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = p.accent)
                Text("Signing-Key Migration", style = MaterialTheme.typography.titleLarge, color = p.text)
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
                        color = p.errorAccent
                    )
                } else {
                    Text(
                        text = "Move your settings, notes, clipboard, DNS rules, saved apps, and Edge Panel layout to a build signed with another key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.secondary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = p.card,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Step 1 · Export JSON backup", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, color = p.text)
                        Button(
                            onClick = onExportJson,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.primaryButtonBg,
                                contentColor = p.primaryButtonText
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("migration_export_json_btn")
                        ) {
                            Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back up settings (.json)")
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = p.card,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Step 2 · Uninstall & install new APK", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, color = p.text)
                        FilledTonalButton(
                            onClick = onOpenUninstall,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = p.errorBg,
                                contentColor = p.errorText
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
            TextButton(onClick = onDismiss) { Text("Close", color = p.accent) }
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
    val p = rememberUpdateSheetPalette()
    val displayReleases = remember(releaseHistory) {
        if (releaseHistory.isNotEmpty()) {
            releaseHistory
        } else {
            listOf(
                ReleaseChangelogEntry(
                    versionName = com.example.BuildConfig.VERSION_NAME.removePrefix("v"),
                    versionCode = com.example.BuildConfig.VERSION_CODE,
                    publishedAt = "Current release"
                )
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.sheet,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = p.accent)
                Text("Update log", style = MaterialTheme.typography.titleLarge, color = p.text)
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
                        color = p.card,
                        border = null,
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
                                    text = "v${rel.versionName.removePrefix("v")}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text
                                )
                                if (rel.publishedAt.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = p.accent.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = rel.publishedAt,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = p.accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            val hasAny = rel.whatsNew.isNotEmpty() || rel.whatsImproved.isNotEmpty() ||
                                rel.whatsFixed.isNotEmpty() || rel.otherChanges.isNotEmpty()
                            if (!hasAny) {
                                Text(
                                    text = SelfUpdateVerifier.EMPTY_NOTES_FALLBACK,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = p.secondary
                                )
                            } else {
                                ReleaseGroupBullets("New", p.newIcon, p.text, rel.whatsNew)
                                ReleaseGroupBullets("Improved", p.improvedIcon, p.text, rel.whatsImproved)
                                ReleaseGroupBullets("Fixed", p.fixedIcon, p.text, rel.whatsFixed)
                                ReleaseGroupBullets("Other changes", p.otherIcon, p.text, rel.otherChanges)
                            }
                        }
                    }
                }

                if (entries.isNotEmpty()) {
                    HorizontalDivider(color = p.divider)
                    Text(
                        text = "Install activity (${entries.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent
                    )
                    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                    entries.forEachIndexed { idx, entry ->
                        if (idx > 0) HorizontalDivider(color = p.divider)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "v${entry.versionName.removePrefix("v")} · ${entry.status}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.text
                                )
                                Text(
                                    text = fmt.format(Date(entry.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.secondary
                                )
                            }
                            if (entry.failureType != SelfUpdateFailureType.NONE) {
                                Text(
                                    text = entry.failureType.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.errorAccent
                                )
                            }
                            val cleanDetail = SelfUpdateVerifier.sanitizeChangelogLine(entry.detail).ifBlank { entry.detail }
                            Text(
                                text = cleanDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = p.secondary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = p.accent) } },
        dismissButton = {
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("Clear history", color = p.secondary) }
            }
        }
    )
}

@Composable
private fun ReleaseGroupBullets(
    title: String,
    accent: Color,
    textColor: Color,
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
                    color = textColor,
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
