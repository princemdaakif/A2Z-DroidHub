package com.example.feature.tvremote

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.feature.tvremote.companion.ForgetTvConfirmDialog
import com.example.feature.tvremote.companion.RenameTvDialog
import com.example.feature.tvremote.companion.ResetTvConfirmDialog
import com.example.feature.tvremote.companion.TvAdbShellDialog
import com.example.feature.tvremote.companion.TvAdvancedMonitorTab
import com.example.feature.tvremote.companion.TvAppShortcutsDialog
import com.example.feature.tvremote.companion.TvDeviceInfoDialog
import com.example.feature.tvremote.companion.TvFilesBrowserTab
import com.example.feature.tvremote.companion.TvHistoryDialog
import com.example.feature.tvremote.companion.TvOverviewHubTab
import com.example.feature.tvremote.companion.TvRestartConfirmDialog
import com.example.feature.tvremote.companion.TvScreenMirrorDialog
import com.example.feature.tvremote.companion.TvToolsCompanionTab
import com.example.feature.tvremote.companion.TvToolsSubTab
import com.example.feature.tvremote.companion.TvTweaksTab
import com.example.feature.tvremote.companion.TvWelcomeOnboardingScreen
import com.example.feature.tvremote.companion.WhoHasAccessDialog
import com.example.ui.theme.PoppinsFontFamily
import kotlinx.coroutines.delay

@Composable
fun UniversalTvRemoteScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TvRemoteViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeviceInfoDialog by remember { mutableStateOf(false) }
    var showRestartConfirmDialog by remember { mutableStateOf(false) }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.onVoiceTextRecognized(spoken)
            }
        }
    }

    val launchVoice: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak text or search query for your TV")
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    // Auto-fade transient success feedback so it doesn't push down the remote layout
    LaunchedEffect(state.lastCommandFeedback, state.lastCommandOk) {
        if (state.lastCommandFeedback != null && state.lastCommandOk) {
            delay(2600L)
            viewModel.dismissFeedback()
        }
    }

    val handleTopOrSystemBack: () -> Unit = {
        if (state.showWelcomeOnboarding) {
            if (state.hasCompletedOnboarding) {
                viewModel.completeWelcomeOnboarding()
            } else {
                onBack()
            }
        } else if (state.activeTab != TvRemoteTab.REMOTE && state.savedProfiles.isNotEmpty() && state.activeProfile != null) {
            viewModel.selectTab(TvRemoteTab.REMOTE)
        } else {
            onBack()
        }
    }

    BackHandler(onBack = handleTopOrSystemBack)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(TvPalette.BackgroundGlow, TvPalette.Background, TvPalette.Background)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (state.showWelcomeOnboarding) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .align(Alignment.TopCenter)
            ) {
                TvWelcomeOnboardingScreen(
                    onContinue = viewModel::completeWelcomeOnboarding,
                    onSkip = viewModel::completeWelcomeOnboarding
                )
            }
            return@Box
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
        ) {
            // Sleek Pro Top Bar with Connected TV Name + 3-Dot Overflow Menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = handleTopOrSystemBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("tv_remote_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TvPalette.TextPrimary)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (state.activeTab) {
                            TvRemoteTab.SCAN -> "Add your TV"
                            TvRemoteTab.HUB -> state.activeProfile?.name ?: "TV Overview"
                            TvRemoteTab.MONITOR -> "Advanced Monitor"
                            TvRemoteTab.FILES -> "TV File Manager"
                            TvRemoteTab.TWEAKS -> "TV Tweaks"
                            TvRemoteTab.TOOLS -> when (state.activeToolsSubTab) {
                                TvToolsSubTab.CLEAN -> "Debloat & Clean TV"
                                TvToolsSubTab.SIDELOAD -> "Sideload APK to TV"
                                TvToolsSubTab.CAST -> "Cast & Mirror"
                            }
                            TvRemoteTab.SAVED -> "Saved TVs"
                            else -> state.activeProfile?.name ?: "Wi-Fi TV Remote"
                        },
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.activeTab != TvRemoteTab.SCAN) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusDot(state.connectionState)
                            Text(
                                text = state.connectionState.label,
                                color = TvPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.sp
                            )
                            state.lastLatencyMs?.let { ms ->
                                Text(
                                    text = "• ${ms}ms",
                                    color = TvPalette.ElectricBlue,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (state.isAdbConnected) {
                                Text(
                                    text = "• ADB Ready",
                                    color = TvPalette.Connected,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (state.isScreenMirrorActive) {
                                Text(
                                    text = "• Mirroring",
                                    color = TvPalette.ElectricBlue,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (state.isCertVerified && !state.certFingerprintShort.isNullOrBlank()) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = "TLS certificate verified",
                                    tint = TvPalette.Connected,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }

                // When scanning before any TV is connected, offer quick switch if saved TVs exist
                if (state.activeTab == TvRemoteTab.SCAN && state.savedProfiles.isNotEmpty() && !state.isConnectedUi) {
                    IconButton(
                        onClick = { viewModel.selectTab(TvRemoteTab.SAVED) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("tv_switch_button")
                    ) {
                        Icon(Icons.Rounded.Bookmarks, contentDescription = "Saved TVs", tint = TvPalette.ElectricBlue)
                    }
                }

                // Top 3-Dot Overflow Menu (Hub, Monitor, Debloat, Files, Tweaks, Add TV, Management)
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("tv_more_menu_button")
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More TV options", tint = TvPalette.TextPrimary)
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        modifier = Modifier
                            .background(TvPalette.SurfaceElevated)
                            .widthIn(min = 248.dp)
                            .testTag("tv_more_dropdown")
                    ) {
                        if (state.activeProfile != null) {
                            if (state.activeTab != TvRemoteTab.REMOTE) {
                                OverflowMenuItem(
                                    label = "Pro Remote",
                                    icon = Icons.Rounded.SettingsRemote,
                                    iconTint = TvPalette.ElectricBlue,
                                    testTag = "tv_menu_remote",
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.selectTab(TvRemoteTab.REMOTE)
                                    }
                                )
                            }
                            OverflowMenuItem(
                                label = "TV Overview Hub",
                                icon = Icons.Rounded.Dashboard,
                                iconTint = TvPalette.ElectricBlue,
                                testTag = "tv_menu_hub",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectTab(TvRemoteTab.HUB)
                                }
                            )
                            OverflowMenuItem(
                                label = "Advanced Monitor & Shell",
                                icon = Icons.Rounded.QueryStats,
                                iconTint = TvPalette.Connected,
                                testTag = "tv_menu_monitor",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectTab(TvRemoteTab.MONITOR)
                                }
                            )
                            OverflowMenuItem(
                                label = if (state.isScreenMirrorActive) "Screen Mirroring (Live)" else "Mobile Screen Mirroring",
                                icon = Icons.Rounded.ScreenShare,
                                iconTint = if (state.isScreenMirrorActive) TvPalette.Connected else TvPalette.ElectricBlue,
                                testTag = "tv_menu_screen_mirror",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.openScreenMirrorSheet(true)
                                }
                            )
                            OverflowMenuItem(
                                label = "TV App Shortcuts",
                                icon = Icons.Rounded.Apps,
                                iconTint = TvPalette.VioletSoft,
                                testTag = "tv_menu_shortcuts",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.openAddShortcutSheet(true)
                                }
                            )
                            OverflowMenuItem(
                                label = "Debloat & Clean Ads",
                                icon = Icons.Rounded.CleaningServices,
                                iconTint = TvPalette.Warning,
                                testTag = "tv_menu_debloat",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectToolsSubTab(TvToolsSubTab.CLEAN)
                                    viewModel.selectTab(TvRemoteTab.TOOLS)
                                }
                            )
                            OverflowMenuItem(
                                label = "TV File Manager",
                                icon = Icons.Rounded.Folder,
                                iconTint = TvPalette.ElectricBlue,
                                testTag = "tv_menu_files",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectTab(TvRemoteTab.FILES)
                                }
                            )
                            OverflowMenuItem(
                                label = "Sideload APK to TV",
                                icon = Icons.Rounded.InstallMobile,
                                iconTint = TvPalette.ElectricBlue,
                                testTag = "tv_menu_sideload",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectToolsSubTab(TvToolsSubTab.SIDELOAD)
                                    viewModel.selectTab(TvRemoteTab.TOOLS)
                                }
                            )
                            OverflowMenuItem(
                                label = "Cast Media / Stream URL",
                                icon = Icons.Rounded.Cast,
                                iconTint = TvPalette.ElectricBlue,
                                testTag = "tv_menu_cast",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectToolsSubTab(TvToolsSubTab.CAST)
                                    viewModel.selectTab(TvRemoteTab.TOOLS)
                                }
                            )
                            OverflowMenuItem(
                                label = "TV Performance Tweaks",
                                icon = Icons.Rounded.Tune,
                                iconTint = TvPalette.VioletSoft,
                                testTag = "tv_menu_tweaks",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectTab(TvRemoteTab.TWEAKS)
                                }
                            )

                            HorizontalDivider(color = TvPalette.Border, modifier = Modifier.padding(vertical = 4.dp))

                            OverflowMenuItem(
                                label = "Rename this TV",
                                icon = Icons.Rounded.Edit,
                                iconTint = TvPalette.TextPrimary,
                                testTag = "tv_menu_rename",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.setShowRenameTvDialog(true)
                                }
                            )
                            OverflowMenuItem(
                                label = "Connection History",
                                icon = Icons.Rounded.History,
                                iconTint = TvPalette.TextPrimary,
                                testTag = "tv_menu_history",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.setShowHistoryDialog(true)
                                }
                            )
                            OverflowMenuItem(
                                label = "Who Has Access",
                                icon = Icons.Rounded.Shield,
                                iconTint = TvPalette.Connected,
                                testTag = "tv_menu_access",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.setShowAccessDialog(true)
                                }
                            )

                            if (state.isAdbConnected) {
                                OverflowMenuItem(
                                    label = "Open TV Settings",
                                    icon = Icons.Rounded.Settings,
                                    iconTint = TvPalette.TextPrimary,
                                    testTag = "tv_menu_tv_settings",
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.openTvSettings()
                                    }
                                )
                                OverflowMenuItem(
                                    label = "TV Device Info",
                                    icon = Icons.Rounded.Info,
                                    iconTint = TvPalette.TextPrimary,
                                    testTag = "tv_menu_device_info",
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeviceInfoDialog = true
                                    }
                                )
                                OverflowMenuItem(
                                    label = "Restart TV",
                                    icon = Icons.Rounded.RestartAlt,
                                    iconTint = TvPalette.Warning,
                                    testTag = "tv_menu_restart_tv",
                                    onClick = {
                                        showOverflowMenu = false
                                        showRestartConfirmDialog = true
                                    }
                                )
                                OverflowMenuItem(
                                    label = "Reset TV to Shipped Apps",
                                    icon = Icons.Rounded.Refresh,
                                    iconTint = TvPalette.Warning,
                                    testTag = "tv_menu_reset_debloat",
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.setShowResetTvDialog(true)
                                    }
                                )
                            }

                            HorizontalDivider(color = TvPalette.Border, modifier = Modifier.padding(vertical = 4.dp))

                            OverflowMenuItem(
                                label = "Reconnect TV",
                                icon = Icons.Rounded.Refresh,
                                iconTint = TvPalette.ElectricBlue,
                                testTag = "tv_menu_reconnect",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.reconnectActive()
                                }
                            )
                        }

                        if (state.savedProfiles.isNotEmpty()) {
                            OverflowMenuItem(
                                label = "Switch Saved TVs",
                                icon = Icons.Rounded.SwapHoriz,
                                iconTint = TvPalette.TextPrimary,
                                testTag = "tv_menu_saved_tvs",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectTab(TvRemoteTab.SAVED)
                                }
                            )
                        }
                        OverflowMenuItem(
                            label = "Add TV",
                            icon = Icons.Rounded.AddToQueue,
                            iconTint = TvPalette.Connected,
                            testTag = "tv_menu_add_tv",
                            onClick = {
                                showOverflowMenu = false
                                viewModel.selectTab(TvRemoteTab.SCAN)
                            }
                        )
                        OverflowMenuItem(
                            label = "Setup Guide",
                            icon = Icons.Rounded.AutoAwesome,
                            iconTint = TvPalette.ElectricBlue,
                            testTag = "tv_menu_setup_guide",
                            onClick = {
                                showOverflowMenu = false
                                viewModel.reopenWelcomeOnboarding()
                            }
                        )
                        if (state.activeProfile != null) {
                            OverflowMenuItem(
                                label = "Forget this TV",
                                icon = Icons.Rounded.DeleteForever,
                                iconTint = TvPalette.PowerRed,
                                testTag = "tv_menu_forget_tv",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.setShowForgetTvDialog(true)
                                }
                            )
                        }
                        if (state.isConnectedUi) {
                            OverflowMenuItem(
                                label = "Disconnect TV",
                                icon = Icons.Rounded.LinkOff,
                                iconTint = TvPalette.PowerRed,
                                testTag = "tv_menu_disconnect",
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.disconnectActiveTv()
                                }
                            )
                        }
                    }
                }
            }

            // Persistent Wi-Fi Keep-Alive / Auto-Reconnect Status Pill (non-disruptive)
            AnimatedVisibility(
                visible = !state.autoReconnectStatus.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                state.autoReconnectStatus?.let { reconnectMsg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = TvPalette.Warning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, TvPalette.Warning.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .testTag("tv_auto_reconnect_banner")
                            .clickable { viewModel.reconnectActive() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = TvPalette.Warning, modifier = Modifier.size(16.dp))
                            Text(
                                text = reconnectMsg,
                                color = TvPalette.TextPrimary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Compact Auto-Fading Feedback Toast Pill
            AnimatedVisibility(
                visible = state.lastCommandFeedback != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                state.lastCommandFeedback?.let { feedback ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (state.lastCommandOk) TvPalette.Connected.copy(alpha = 0.14f) else TvPalette.PowerRed.copy(alpha = 0.15f),
                        border = BorderStroke(
                            1.dp,
                            if (state.lastCommandOk) TvPalette.Connected.copy(alpha = 0.4f) else TvPalette.PowerRed.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .testTag("tv_feedback_banner")
                            .clickable { viewModel.dismissFeedback() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (state.lastCommandOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (state.lastCommandOk) TvPalette.Connected else TvPalette.PowerRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = feedback,
                                color = TvPalette.TextPrimary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = TvPalette.TextMuted,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }
            }

            // Inline Android TV v2 pairing PIN entry
            if (state.needsPairingPin) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TvPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("tv_inline_pin_bar")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = state.pairingPinInput,
                            onValueChange = viewModel::updatePairingPin,
                            placeholder = { Text("6-char TV code", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TvPalette.TextPrimary,
                                unfocusedTextColor = TvPalette.TextPrimary,
                                focusedBorderColor = TvPalette.ElectricBlue,
                                unfocusedBorderColor = TvPalette.Border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tv_pairing_pin_input")
                        )
                        Button(
                            onClick = viewModel::submitPairingPin,
                            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tv_pairing_pin_submit")
                        ) {
                            Text("Pair", color = Color.White, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Scrollable Content Area (no bottom Add TV / tab bar clutter once connected!)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 4.dp, bottom = 14.dp)
            ) {
                AnimatedContent(
                    targetState = state.activeTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tv_tab_transition"
                ) { tab ->
                    when (tab) {
                        TvRemoteTab.REMOTE -> RemoteMainTab(
                            state = state,
                            onCommand = viewModel::sendCommand,
                            onOpenKeypad = viewModel::toggleKeypad,
                            onOpenTouchpad = viewModel::toggleTouchpad,
                            onOpenKeyboard = viewModel::toggleKeyboard,
                            onTextChanged = viewModel::updateTextInput,
                            onSendText = viewModel::sendTextBuffer,
                            onVoiceClick = launchVoice,
                            onPointerDelta = viewModel::sendPointerDelta,
                            onPointerClick = viewModel::sendPointerClick,
                            onLaunchApp = viewModel::launchQuickApp,
                            onLaunchInstalledApp = viewModel::launchInstalledTvApp,
                            onRemovePinnedShortcut = viewModel::togglePinTvShortcut,
                            onOpenAddShortcut = { viewModel.openAddShortcutSheet(true) },
                            onOpenScreenMirror = { viewModel.openScreenMirrorSheet(true) },
                            onToggleDeepLink = viewModel::toggleDeepLinkPanel,
                            onSelectDeepLinkApp = viewModel::selectDeepLinkApp,
                            onDeepLinkInputChange = viewModel::updateDeepLinkInput,
                            onLaunchDeepLink = viewModel::launchDeepLink,
                            onGoScan = { viewModel.selectTab(TvRemoteTab.SCAN) }
                        )

                        TvRemoteTab.TOOLS -> TvToolsCompanionTab(
                            state = state,
                            onSelectSubTab = viewModel::selectToolsSubTab,
                            onConnectAdb = viewModel::connectAdbForActiveTv,
                            onOpenPairDialog = { viewModel.openAdbPairDialog() },
                            onGoAddTv = { viewModel.selectTab(TvRemoteTab.SCAN) },
                            onRefreshPackages = viewModel::refreshTvPackages,
                            onPackageSearchChange = viewModel::updateTvPackageSearch,
                            onSelectPackageFilter = viewModel::selectTvPackageFilter,
                            onCleanAllJunk = viewModel::cleanAllJunkAndAds,
                            onTogglePackageDisabled = viewModel::togglePackageDisabled,
                            onForceStopPackage = viewModel::forceStopPackage,
                            onUninstallPackage = viewModel::uninstallUserPackage,
                            onPickApkUri = viewModel::sideloadApkFromUri,
                            onInstallLocalApk = viewModel::sideloadLocalFileApk,
                            onPickLocalMediaUri = viewModel::castLocalMediaUri,
                            onCastUrlChange = viewModel::updateCastUrlInput,
                            onCastUrlSubmit = viewModel::castWebOrStreamUrl,
                            onStopCast = viewModel::stopCasting,
                            onOpenScreenMirror = { viewModel.openScreenMirrorSheet(true) }
                        )

                        TvRemoteTab.SCAN -> ScanAndAddTab(
                            state = state,
                            onScan = viewModel::scanAll,
                            onSelectPlatform = viewModel::selectPlatformType,
                            onToggleStep1 = viewModel::toggleStep1DevUnlocked,
                            onToggleStep2 = viewModel::toggleStep2DebuggingOn,
                            onToggleStepExpand = viewModel::toggleGuideStepExpand,
                            onConnectCandidate = viewModel::connectCandidateDirectly,
                            onManualIpChange = viewModel::updateManualIp,
                            onSonyPskChange = viewModel::updateSonyPsk,
                            onProbeManualIp = viewModel::probeManualIp,
                            onShowAddByIp = viewModel::setShowAddByIpDialog,
                            onShowCantFindHelp = viewModel::setShowCantFindHelpDialog,
                            onOpenAdbPair = viewModel::openAdbPairDialog,
                            onDismissAdbPair = viewModel::dismissAdbPairDialog,
                            onAdbPairHostChange = viewModel::updateAdbPairHost,
                            onAdbPairPortChange = viewModel::updateAdbPairPort,
                            onAdbPairCodeChange = viewModel::updateAdbPairCode,
                            onSubmitAdbPair = viewModel::submitAdbPairingCode,
                            onSelectIrBrand = viewModel::selectIrBrand,
                            onTestIrBrand = viewModel::prepareIrBrandForTest,
                            onIrCycleBrandFilterChange = viewModel::setIrCycleBrandFilter,
                            onIrCycleCommandChange = viewModel::setIrCycleCommand,
                            onIrCyclePaceChange = viewModel::setIrCyclePace,
                            onStartIrAutoCycle = { viewModel.startIrAutoCycle() },
                            onToggleIrPause = viewModel::toggleIrCyclePause,
                            onStepIrPrev = { viewModel.stepIrAutoCycle(-1) },
                            onStepIrNext = { viewModel.stepIrAutoCycle(1) },
                            onResendIr = viewModel::resendCurrentIrCode,
                            onStopIrAutoCycle = viewModel::stopIrAutoCycle,
                            onConfirmIrMatch = viewModel::confirmIrAutoCycleMatch,
                            onVerifyIrCommand = viewModel::verifyIrWizardCommand,
                            onIrCustomNameChange = viewModel::updateIrWizardCustomName,
                            onSaveIrMatch = viewModel::saveIrWizardMatch,
                            onResumeIrNext = viewModel::resumeIrWizardFromNext
                        )

                        TvRemoteTab.TEST -> TestProfileTab(
                            state = state,
                            onRunTest = viewModel::runTestCommand,
                            onSaveAndStart = viewModel::markTestPassedAndSave,
                            onBackToScan = { viewModel.selectTab(TvRemoteTab.SCAN) }
                        )

                        TvRemoteTab.SAVED -> SavedTvsTab(
                            state = state,
                            onSelectProfile = viewModel::switchToProfile,
                            onReconnect = viewModel::reconnectActive,
                            onDeleteProfile = viewModel::deleteProfile,
                            onAddNew = { viewModel.selectTab(TvRemoteTab.SCAN) }
                        )

                        TvRemoteTab.HUB -> TvOverviewHubTab(
                            state = state,
                            onOpenRemote = { viewModel.selectTab(TvRemoteTab.REMOTE) },
                            onOpenMonitor = { viewModel.selectTab(TvRemoteTab.MONITOR) },
                            onOpenDebloat = {
                                viewModel.selectToolsSubTab(TvToolsSubTab.CLEAN)
                                viewModel.selectTab(TvRemoteTab.TOOLS)
                            },
                            onOpenSideload = {
                                viewModel.selectToolsSubTab(TvToolsSubTab.SIDELOAD)
                                viewModel.selectTab(TvRemoteTab.TOOLS)
                            },
                            onOpenCast = {
                                viewModel.selectToolsSubTab(TvToolsSubTab.CAST)
                                viewModel.selectTab(TvRemoteTab.TOOLS)
                            },
                            onOpenMirror = { viewModel.openScreenMirrorSheet(true) },
                            onOpenFiles = { viewModel.selectTab(TvRemoteTab.FILES) },
                            onOpenTweaks = { viewModel.selectTab(TvRemoteTab.TWEAKS) },
                            onOpenShell = { viewModel.openAdbShellDialog(true) },
                            onRefreshSnapshot = viewModel::refreshTelemetryNow
                        )

                        TvRemoteTab.MONITOR -> TvAdvancedMonitorTab(
                            state = state,
                            onSelectSubTab = viewModel::selectMonitorSubTab,
                            onRefreshTelemetry = viewModel::refreshTelemetryNow,
                            onOpenShell = { viewModel.openAdbShellDialog(true) }
                        )

                        TvRemoteTab.FILES -> TvFilesBrowserTab(
                            state = state,
                            onNavigateDir = viewModel::loadTvDirectory,
                            onNavigateUp = viewModel::navigateUpTvDirectory,
                            onRefreshDir = { viewModel.loadTvDirectory(state.currentTvDir) },
                            onDeleteFile = viewModel::deleteTvFile
                        )

                        TvRemoteTab.TWEAKS -> TvTweaksTab(
                            state = state,
                            onSetAnimationScale = viewModel::setTvAnimationScale,
                            onToggleStayAwake = viewModel::toggleTvStayAwake,
                            onSetScreenTimeout = viewModel::setTvScreenTimeout,
                            onRefreshTweaks = viewModel::refreshTvTweaks,
                            onOpenResetDebloat = { viewModel.setShowResetTvDialog(true) }
                        )
                    }
                }
            }
        }
    }

    if (state.showScreenMirrorSheet) {
        TvScreenMirrorDialog(
            state = state,
            onProjectionConsentResult = viewModel::onScreenMirrorConsentResult,
            onPushMirrorToTv = viewModel::pushMirrorUrlToTvAgain,
            onStopMirror = viewModel::stopPhoneScreenMirror,
            onDismiss = { viewModel.openScreenMirrorSheet(false) }
        )
    }

    if (state.showAddShortcutSheet) {
        TvAppShortcutsDialog(
            state = state,
            onSearchChange = viewModel::updateShortcutSearch,
            onRefreshApps = viewModel::refreshTvPackages,
            onConnectAdb = viewModel::connectAdbForActiveTv,
            onTogglePin = viewModel::togglePinTvShortcut,
            onLaunchApp = viewModel::launchInstalledTvApp,
            onDismiss = { viewModel.openAddShortcutSheet(false) }
        )
    }

    if (showDeviceInfoDialog) {
        TvDeviceInfoDialog(
            state = state,
            onDismiss = { showDeviceInfoDialog = false }
        )
    }

    if (showRestartConfirmDialog) {
        TvRestartConfirmDialog(
            tvName = state.activeProfile?.name ?: "TV",
            onConfirm = {
                showRestartConfirmDialog = false
                viewModel.restartTv()
            },
            onDismiss = { showRestartConfirmDialog = false }
        )
    }

    if (state.showAdbShellDialog) {
        TvAdbShellDialog(
            state = state,
            onCommandChange = viewModel::updateShellCommandInput,
            onRunCommand = viewModel::runAdbShellCommand,
            onClearOutput = viewModel::clearShellOutput,
            onDismiss = { viewModel.openAdbShellDialog(false) }
        )
    }

    if (state.showRenameTvDialog) {
        RenameTvDialog(
            currentInput = state.renameTvInput,
            onInputChange = viewModel::updateRenameTvInput,
            onConfirm = viewModel::confirmRenameTv,
            onDismiss = { viewModel.setShowRenameTvDialog(false) }
        )
    }

    if (state.showHistoryDialog) {
        TvHistoryDialog(
            events = state.tvHistoryEvents,
            onDismiss = { viewModel.setShowHistoryDialog(false) }
        )
    }

    if (state.showAccessDialog) {
        WhoHasAccessDialog(
            tvName = state.activeProfile?.name ?: "this TV",
            localRsaFingerprint = state.localAdbFingerprint,
            tlsCertFingerprint = state.certFingerprintShort,
            onDismiss = { viewModel.setShowAccessDialog(false) }
        )
    }

    if (state.showResetTvDialog) {
        ResetTvConfirmDialog(
            tvName = state.activeProfile?.name ?: "this TV",
            onConfirm = viewModel::confirmResetTvToShipped,
            onDismiss = { viewModel.setShowResetTvDialog(false) }
        )
    }

    if (state.showForgetTvDialog) {
        ForgetTvConfirmDialog(
            tvName = state.activeProfile?.name ?: "this TV",
            onConfirm = viewModel::confirmForgetActiveTv,
            onDismiss = { viewModel.setShowForgetTvDialog(false) }
        )
    }
}

@Composable
private fun OverflowMenuItem(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    )
}
