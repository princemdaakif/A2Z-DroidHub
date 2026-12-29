package com.example.feature.tvremote

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.feature.tvremote.companion.TvToolsCompanionTab
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun UniversalTvRemoteScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TvRemoteViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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

    BackHandler {
        if (state.activeTab != TvRemoteTab.REMOTE && state.savedProfiles.isNotEmpty()) {
            viewModel.selectTab(TvRemoteTab.REMOTE)
        } else {
            onBack()
        }
    }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
        ) {
            // Compact Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onBack,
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
                            TvRemoteTab.TOOLS -> "TV Cleaner, Sideload & Cast"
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

                if (state.activeProfile != null) {
                    IconButton(
                        onClick = { viewModel.reconnectActive() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("tv_reconnect_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reconnect TV", tint = TvPalette.ElectricBlue)
                    }
                }

                IconButton(
                    onClick = { viewModel.selectTab(TvRemoteTab.SAVED) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("tv_switch_button")
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Switch saved TV", tint = TvPalette.TextPrimary)
                }
            }

            // Inline Command Feedback Banner
            state.lastCommandFeedback?.let { feedback ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (state.lastCommandOk) TvPalette.Connected.copy(alpha = 0.14f) else TvPalette.PowerRed.copy(alpha = 0.15f),
                    border = BorderStroke(
                        1.dp,
                        if (state.lastCommandOk) TvPalette.Connected.copy(alpha = 0.4f) else TvPalette.PowerRed.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("tv_feedback_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            // Inline Android TV v2 pairing PIN entry
            if (state.needsPairingPin) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TvPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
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
                Spacer(Modifier.height(6.dp))
            }

            // Scrollable Tab Content
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 6.dp, bottom = 12.dp)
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
                            onStopCast = viewModel::stopCasting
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
                    }
                }
            }

            // Bottom Floating Tab Bar: Remote | Tools (Clean/Sideload/Cast) | Add TV | TVs
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = TvPalette.Surface,
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    BottomTabItem(
                        label = "Remote",
                        icon = Icons.Rounded.SettingsRemote,
                        selected = state.activeTab == TvRemoteTab.REMOTE,
                        testTag = "tv_tab_remote",
                        onClick = { viewModel.selectTab(TvRemoteTab.REMOTE) },
                        modifier = Modifier.weight(1f)
                    )
                    BottomTabItem(
                        label = "Tools",
                        icon = Icons.Rounded.Build,
                        selected = state.activeTab == TvRemoteTab.TOOLS,
                        testTag = "tv_tab_tools",
                        onClick = { viewModel.selectTab(TvRemoteTab.TOOLS) },
                        modifier = Modifier.weight(1f)
                    )
                    BottomTabItem(
                        label = "Add TV",
                        icon = Icons.Rounded.Radar,
                        selected = state.activeTab == TvRemoteTab.SCAN,
                        testTag = "tv_tab_scan",
                        onClick = { viewModel.selectTab(TvRemoteTab.SCAN) },
                        modifier = Modifier.weight(1f)
                    )
                    BottomTabItem(
                        label = "TVs",
                        icon = Icons.Rounded.Bookmarks,
                        selected = state.activeTab == TvRemoteTab.SAVED,
                        testTag = "tv_tab_saved",
                        onClick = { viewModel.selectTab(TvRemoteTab.SAVED) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.22f) else Color.Transparent
    val fg = if (selected) TvPalette.ElectricBlue else TvPalette.TextSecondary
    Column(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .testTag(testTag)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = fg,
            fontFamily = PoppinsFontFamily,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
