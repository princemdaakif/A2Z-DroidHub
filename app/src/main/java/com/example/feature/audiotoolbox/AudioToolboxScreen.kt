package com.example.feature.audiotoolbox

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@Composable
fun AudioToolboxScreen(
    initialTab: Int = -1,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AudioToolboxViewModel = hiltViewModel()
) {
    val startDestination = remember(initialTab) {
        if (initialTab == 2) AudioToolboxDestination.EQUALIZER else AudioToolboxDestination.HOME
    }
    var destination by rememberSaveable(initialTab) { mutableStateOf(startDestination) }
    var manualWidgetSteps by remember { mutableStateOf<String?>(null) }

    val deviceInfo by viewModel.deviceInfo.collectAsStateWithLifecycle()
    val eqState by viewModel.equalizerState.collectAsStateWithLifecycle()
    val isPreviewPlaying by viewModel.previewAudioPlaying.collectAsStateWithLifecycle()

    val isPlayingTone by viewModel.isPlayingTone.collectAsStateWithLifecycle()
    val activeChannelLabel by viewModel.activeChannelLabel.collectAsStateWithLifecycle()
    val toneVolume by viewModel.toneVolume.collectAsStateWithLifecycle()
    val sweepFrequencyHz by viewModel.sweepFrequencyHz.collectAsStateWithLifecycle()
    val sweepProgress by viewModel.sweepProgress.collectAsStateWithLifecycle()
    val dustProgress by viewModel.dustProgress.collectAsStateWithLifecycle()

    val isRecordingMic by viewModel.isRecordingMic.collectAsStateWithLifecycle()
    val micLevel by viewModel.micLevel.collectAsStateWithLifecycle()
    val micRecordDurationMs by viewModel.micRecordDurationMs.collectAsStateWithLifecycle()
    val activeMicSourceLabel by viewModel.activeMicSourceLabel.collectAsStateWithLifecycle()
    val isUsingBluetoothMic by viewModel.isUsingBluetoothMic.collectAsStateWithLifecycle()
    val preferBluetoothMic by viewModel.preferBluetoothMic.collectAsStateWithLifecycle()
    val playingRecordingId by viewModel.playingRecordingId.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()

    val delayFlashPulse by viewModel.delayFlashPulse.collectAsStateWithLifecycle()
    val delayBeepTimestampNs by viewModel.delayBeepTimestampNs.collectAsStateWithLifecycle()
    val hardwareLatencyEstimateMs by viewModel.hardwareLatencyEstimateMs.collectAsStateWithLifecycle()

    val isBleScanning by viewModel.isBleScanning.collectAsStateWithLifecycle()
    val bleStatusMessage by viewModel.bleStatusMessage.collectAsStateWithLifecycle()
    val bleDevices by viewModel.bleDevices.collectAsStateWithLifecycle()

    val automationConfig by viewModel.automationConfig.collectAsStateWithLifecycle()
    val sleepRemainingMs by viewModel.sleepTimerRemainingMs.collectAsStateWithLifecycle()
    val listeningSessionSeconds by viewModel.listeningSessionSeconds.collectAsStateWithLifecycle()
    val monitorServiceRunning by viewModel.monitorServiceRunning.collectAsStateWithLifecycle()
    val launchableApps by viewModel.launchableApps.collectAsStateWithLifecycle()

    val testResults by viewModel.testResults.collectAsStateWithLifecycle()
    val shopName by viewModel.shopName.collectAsStateWithLifecycle()
    val technicianName by viewModel.technicianName.collectAsStateWithLifecycle()
    val savedReports by viewModel.savedReports.collectAsStateWithLifecycle()
    val buttonEvents by viewModel.buttonEvents.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val sanitizedExportText by viewModel.sanitizedExportText.collectAsStateWithLifecycle()
    val connectPopupDevice by viewModel.connectPopupDevice.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    fun navigateTo(target: AudioToolboxDestination) {
        if (target != destination) {
            viewModel.stopAllActiveAudioAndScans()
            destination = target
        }
    }

    fun handleBackAction() {
        viewModel.stopAllActiveAudioAndScans()
        if (destination != AudioToolboxDestination.HOME) {
            destination = AudioToolboxDestination.HOME
        } else {
            onBack()
        }
    }

    BackHandler(enabled = destination != AudioToolboxDestination.HOME) {
        handleBackAction()
    }

    // Stop any running tones, mic recording, or BLE scan when paused or leaving the toolbox
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDeviceInfo()
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.stopAllActiveAudioAndScans()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopAllActiveAudioAndScans()
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissBanner()
    }

    manualWidgetSteps?.let { steps ->
        AlertDialog(
            onDismissRequest = { manualWidgetSteps = null },
            title = { Text("Add Audio Toolbox Widget") },
            text = { Text(steps) },
            confirmButton = {
                TextButton(onClick = { manualWidgetSteps = null }) { Text("Got it") }
            }
        )
    }

    connectPopupDevice?.let { popupDev ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissConnectPopup() },
            title = { Text(popupDev.deviceName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = popupDev.deviceKind.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AudioToolboxColors.TextSecondary
                    )
                    val battText = when {
                        popupDev.brandTelemetry?.battery?.hasSplitValues == true -> {
                            val b = popupDev.brandTelemetry.battery
                            "Left ${b.leftPercent?.let { "$it%" } ?: "--"} · Case ${b.casePercent?.let { "$it%" } ?: "--"} · Right ${b.rightPercent?.let { "$it%" } ?: "--"}"
                        }
                        popupDev.batteryIsReported && popupDev.batteryPercent != null ->
                            "Battery: ${popupDev.batteryPercent}%"
                        else ->
                            "Battery: Not supported on this device"
                    }
                    Text(
                        text = battText,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (popupDev.batteryIsReported) AudioToolboxColors.Accent else AudioToolboxColors.TextSecondary
                    )
                    val codecText = if (popupDev.codec.isReported) {
                        "Codec: ${popupDev.codec.summaryLabel}"
                    } else {
                        "Codec: Not supported on this device"
                    }
                    Text(
                        text = codecText,
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary
                    )
                    popupDev.brandTelemetry?.let { tel ->
                        Text(
                            text = "Adapter: ${tel.brandDisplayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissConnectPopup()
                    navigateTo(AudioToolboxDestination.DEVICE_INFO)
                }) {
                    Text("Open My Earbuds")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissConnectPopup() }) {
                    Text("Dismiss")
                }
            }
        )
    }

    sanitizedExportText?.let { exportReport ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissSanitizedBluetoothExport() },
            title = { Text("Export Bluetooth Info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Bluetooth MAC addresses have been removed from this summary.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary
                    )
                    Text(
                        text = exportReport,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.copySanitizedBluetoothExport() }) {
                        Text("Copy")
                    }
                    TextButton(onClick = {
                        viewModel.shareSanitizedBluetoothExport()
                        viewModel.dismissSanitizedBluetoothExport()
                    }) {
                        Text("Share")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissSanitizedBluetoothExport() }) {
                    Text("Close")
                }
            }
        )
    }

    fun triggerPinWidget() {
        val outcome = viewModel.requestPinHomeWidget()
        if (outcome.pinnedRequestSent) {
            scope.launch { snackbarHostState.showSnackbar(outcome.message) }
        } else {
            manualWidgetSteps = outcome.manualSteps ?: outcome.message
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(AudioToolboxColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        containerColor = AudioToolboxColors.Background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.imePadding()
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            val headerTitle = if (
                destination == AudioToolboxDestination.DEVICE_INFO &&
                deviceInfo.isBluetoothConnected
            ) {
                deviceInfo.deviceName
            } else {
                destination.title
            }
            AudioToolboxHeader(
                title = headerTitle,
                onBack = { handleBackAction() }
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "audio_toolbox_destination"
                ) { screen ->
                    when (screen) {
                        AudioToolboxDestination.HOME -> AudioToolboxHomeScreen(
                            deviceInfo = deviceInfo,
                            sleepRemainingMs = sleepRemainingMs,
                            onRefresh = viewModel::refreshDeviceInfo,
                            onNavigate = { navigateTo(it) },
                            onOpenBrandApp = viewModel::openBrandApp,
                            onExportBluetoothInfo = viewModel::openSanitizedBluetoothExport,
                            onPinWidget = { triggerPinWidget() }
                        )

                        AudioToolboxDestination.DEVICE_INFO -> AudioDeviceInfoScreen(
                            deviceInfo = deviceInfo,
                            registeredAdapters = viewModel.registeredAdapters,
                            onRefresh = viewModel::refreshDeviceInfo,
                            onOpenBrandApp = viewModel::openBrandApp,
                            onSetAncMode = viewModel::setNativeAncMode,
                            onSelectNativeEqPreset = viewModel::selectNativeBrandEqPreset,
                            onTriggerFindBuds = viewModel::triggerNativeFindBuds,
                            onUpdateTouchControl = viewModel::updateNativeTouchControl,
                            onExportBluetoothInfo = viewModel::openSanitizedBluetoothExport,
                            onNavigate = { navigateTo(it) }
                        )

                        AudioToolboxDestination.EQUALIZER -> AudioToolboxEqualizerScreen(
                            eqState = eqState,
                            isPreviewPlaying = isPreviewPlaying,
                            onEnsureGlobal = viewModel::ensureEqualizerAttachedGlobal,
                            onTogglePreviewAudio = viewModel::toggleInAppEqPreview,
                            onSelectPreset = viewModel::selectPreset,
                            onBandChange = viewModel::updateBandLevel,
                            onBassChange = viewModel::updateBassStrength,
                            onSurroundChange = viewModel::updateSurroundStrength,
                            onVolumeBoostChange = viewModel::updateVolumeBoostDb,
                            onToggleEnabled = viewModel::setEqEnabled,
                            onSavePreset = viewModel::saveEqPreset,
                            onReset = viewModel::resetEq
                        )

                        AudioToolboxDestination.SOUND_TEST -> AudioSoundAndSweepScreen(
                            isPlaying = isPlayingTone,
                            activeLabel = activeChannelLabel,
                            toneVolume = toneVolume,
                            sweepFreqHz = sweepFrequencyHz,
                            sweepProgress = sweepProgress,
                            testResults = testResults,
                            onVolumeChange = viewModel::setToneVolume,
                            onPlayLeft = viewModel::playLeftTest,
                            onPlayRight = viewModel::playRightTest,
                            onPlayAlternating = viewModel::playAlternatingTest,
                            onPlayBoth = viewModel::playBothTest,
                            onStartSweep = viewModel::startFrequencySweep,
                            onPlaySingleHz = viewModel::playSingleFrequency,
                            onStopTone = viewModel::stopTonePlayback,
                            onMarkLeft = viewModel::markLeftStatus,
                            onMarkRight = viewModel::markRightStatus,
                            onMarkSweep = viewModel::markSweepStatus
                        )

                        AudioToolboxDestination.MIC_TEST -> {
                            val predictedMic = remember(deviceInfo.lastRefreshedAtMs, preferBluetoothMic) {
                                viewModel.getPredictedMicLabel()
                            }
                            AudioMicTestScreen(
                                isRecording = isRecordingMic,
                                micLevel = micLevel,
                                recordDurationMs = micRecordDurationMs,
                                activeMicSourceLabel = activeMicSourceLabel,
                                isUsingBluetoothMic = isUsingBluetoothMic,
                                predictedMic = predictedMic,
                                preferBluetoothMic = preferBluetoothMic,
                                playingRecordingId = playingRecordingId,
                                recordings = recordings,
                                onTogglePreferBluetoothMic = viewModel::setPreferBluetoothMic,
                                onToggleRecord = viewModel::toggleMicRecording,
                                onPlayRecording = viewModel::playRecording,
                                onDeleteRecording = viewModel::deleteRecording,
                                onDeleteAllRecordings = viewModel::deleteAllRecordings,
                                onMarkMicStatus = viewModel::markMicStatus
                            )
                        }

                        AudioToolboxDestination.DELAY_TEST -> AudioDelayTestScreen(
                            flashPulse = delayFlashPulse,
                            beepTimestampNs = delayBeepTimestampNs,
                            hardwareLatencyMs = hardwareLatencyEstimateMs,
                            lastApproxDelayMs = testResults.delayApproxMs,
                            onStartLoop = viewModel::startDelaySyncLoop,
                            onStopLoop = viewModel::stopDelaySyncLoop,
                            onSaveApproxDelay = viewModel::recordApproxDelay
                        )

                        AudioToolboxDestination.FIND_DEVICE -> AudioFindDeviceScreen(
                            deviceInfo = deviceInfo,
                            isScanning = isBleScanning,
                            statusMessage = bleStatusMessage,
                            bleDevices = bleDevices,
                            onStartScan = viewModel::startBleSignalScan,
                            onStopScan = viewModel::stopBleSignalScan
                        )

                        AudioToolboxDestination.CLEAN_SPEAKER -> AudioCleanSpeakerScreen(
                            deviceInfo = deviceInfo,
                            isPlaying = isPlayingTone,
                            dustProgress = dustProgress,
                            toneVolume = toneVolume,
                            onVolumeChange = viewModel::setToneVolume,
                            onStartDustTone = { viewModel.startDustTone() },
                            onStopTone = viewModel::stopTonePlayback
                        )

                        AudioToolboxDestination.BUTTON_TEST -> AudioMediaButtonTestScreen(
                            events = buttonEvents,
                            status = testResults.mediaButtonStatus,
                            onMediaKeyEvent = viewModel::recordMediaKeyEvent,
                            onMarkStatus = viewModel::markMediaButtonStatus
                        )

                        AudioToolboxDestination.AUTO_ACTIONS -> AudioAutomationScreen(
                            config = automationConfig,
                            sleepRemainingMs = sleepRemainingMs,
                            listeningSessionSeconds = listeningSessionSeconds,
                            monitorRunning = monitorServiceRunning,
                            launchableApps = launchableApps,
                            onLoadApps = viewModel::loadMusicAppsIfNeeded,
                            onUpdateConfig = viewModel::updateAutomationConfig,
                            onStartSleepTimer = viewModel::startSleepTimer,
                            onCancelSleepTimer = viewModel::cancelSleepTimer
                        )

                        AudioToolboxDestination.TEST_REPORT -> AudioTestReportScreen(
                            deviceInfo = deviceInfo,
                            results = testResults,
                            shopName = shopName,
                            technicianName = technicianName,
                            savedReports = savedReports,
                            onUpdateShopInfo = viewModel::updateShopInfo,
                            onMarkLeft = viewModel::markLeftStatus,
                            onMarkRight = viewModel::markRightStatus,
                            onMarkMic = viewModel::markMicStatus,
                            onMarkButton = viewModel::markMediaButtonStatus,
                            onGenerateAndSharePdf = viewModel::generateShopReportPdf,
                            onOpenReport = viewModel::openReport,
                            onShareReport = viewModel::shareReport,
                            onDeleteReport = viewModel::deleteReport,
                            onPinWidget = { triggerPinWidget() }
                        )
                    }
                }
            }
        }
    }
}
