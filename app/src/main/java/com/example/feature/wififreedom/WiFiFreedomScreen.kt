package com.example.feature.wififreedom

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.PoppinsFontFamily

/**
 * Universal WiFi Freedom — cleanly structured around the 6 core screens + in-app router WebView,
 * matching A2Z DroidHub light & dark themes with Poppins typography and 120Hz transitions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WiFiFreedomScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WiFiFreedomViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = rememberWiFiFreedomTokens()

    val context = androidx.compose.ui.platform.LocalContext.current
    val webController = remember(context) {
        RouterWebSessionController(
            context = context,
            isCertificateApproved = viewModel::isCertificateApproved,
            onApproveCertificate = viewModel::approveCertificate,
            onPageLoggedIn = viewModel::onWebPortalLoggedIn,
            onLoginErrorDetected = viewModel::onWebLoginError,
            onPageInspected = viewModel::onWebPageInspected
        )
    }

    val shareRouterMap: () -> Unit = {
        val json = viewModel.buildRouterMapExportJson()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "A2Z DroidHub Sanitized Router Map")
            putExtra(Intent.EXTRA_TEXT, json)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Export router map"))
        }
    }

    val shareDiagnosticsBackup: () -> Unit = {
        val text = viewModel.buildDiagnosticsBackupExport()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "A2Z DroidHub Router Diagnostics & Map")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share router diagnostics"))
        }
    }

    androidx.compose.runtime.DisposableEffect(webController) {
        viewModel.attachWebController(webController)
        onDispose {
            viewModel.detachWebController(webController)
            webController.destroy()
        }
    }

    BackHandler(enabled = state.navStack.size > 1) {
        viewModel.navigateBack()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.scanRouter()
    }

    val requestWifiPermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    state.selectedDevice?.let { device ->
        DeviceDetailDialog(
            device = device,
            tokens = tokens,
            onDismiss = { viewModel.selectDevice(null) }
        )
    }

    state.authSession.pendingCertApproval?.let { pendingCert ->
        CertificateTrustPromptDialog(
            cert = pendingCert,
            tokens = tokens,
            onTrust = viewModel::approvePendingCertificateAndLogin,
            onReject = viewModel::rejectPendingCertificate
        )
    }

    when (state.nativeControlSheet) {
        RouterSettingType.STATUS -> NativeRouterStatusDialog(
            state = state,
            tokens = tokens,
            onRefresh = viewModel::refreshRouterStatus,
            onDismiss = viewModel::dismissNativeControlSheet
        )
        RouterSettingType.DNS -> {
            val mappedDns = state.dnsForm
            if (mappedDns != null && state.authSession.protocolUsed == "WebView Portal") {
                NativeMappedFormDialog(
                    title = "Router DNS",
                    subtitle = "Update DNS fields mapped from your router page.",
                    form = mappedDns,
                    tokens = tokens,
                    onRequestSubmit = { vals ->
                        viewModel.requestMappedFormSubmit(RouterSettingType.DNS, "DNS", mappedDns, vals)
                    },
                    onOpenWebPage = {
                        viewModel.dismissNativeControlSheet()
                        viewModel.openRouterWebPage(RouterSettingType.DNS)
                    },
                    onDismiss = viewModel::dismissNativeControlSheet
                )
            } else {
                NativeDnsControlDialog(
                    state = state,
                    tokens = tokens,
                    onPrimaryChange = viewModel::updatePrimaryDns,
                    onSecondaryChange = viewModel::updateSecondaryDns,
                    onApplyPreset = viewModel::applyDnsPreset,
                    onApply = viewModel::requestDnsConfirmation,
                    onDismiss = viewModel::dismissNativeControlSheet
                )
            }
        }
        RouterSettingType.WIFI_NAME_PASSWORD -> NativeWifiControlDialog(
            state = state,
            tokens = tokens,
            onSsidChange = viewModel::updateWifiSsid,
            onPasswordChange = viewModel::updateWifiPassword,
            onGuestEnabledChange = viewModel::updateGuestWifiEnabled,
            onGuestSsidChange = viewModel::updateGuestWifiSsid,
            onGuestPasswordChange = viewModel::updateGuestWifiPassword,
            onApplyMain = viewModel::requestWifiConfirmation,
            onApplyGuest = viewModel::requestGuestWifiUpdate,
            onOpenWebPage = {
                viewModel.dismissNativeControlSheet()
                viewModel.openRouterWebPage(RouterSettingType.WIFI_NAME_PASSWORD)
            },
            onDismiss = viewModel::dismissNativeControlSheet
        )
        RouterSettingType.BLOCKED_DEVICES -> NativeMacFilterDialog(
            state = state,
            tokens = tokens,
            onRequestBlockMac = { mac, label -> viewModel.requestBlockMac(mac, label) },
            onRequestUnblockEntry = viewModel::requestUnblockMac,
            onOpenWebPage = {
                viewModel.dismissNativeControlSheet()
                viewModel.openRouterWebPage(RouterSettingType.BLOCKED_DEVICES)
            },
            onDismiss = viewModel::dismissNativeControlSheet
        )
        RouterSettingType.URL_FILTER -> NativeUrlFilterDialog(
            state = state,
            tokens = tokens,
            onRequestAddUrl = viewModel::requestAddUrlBlock,
            onRequestRemoveUrl = viewModel::requestRemoveUrlBlock,
            onOpenWebPage = {
                viewModel.dismissNativeControlSheet()
                viewModel.openRouterWebPage(RouterSettingType.URL_FILTER)
            },
            onDismiss = viewModel::dismissNativeControlSheet
        )
        RouterSettingType.ADMIN_PASSWORD -> NativeAdminPasswordDialog(
            tokens = tokens,
            hasCurrentPasswordField = state.adminPasswordForm?.currentPasswordField?.isNotBlank() == true,
            onRequestChange = viewModel::requestAdminPasswordChange,
            onDismiss = viewModel::dismissNativeControlSheet
        )
        RouterSettingType.PARENTAL_CONTROL -> state.parentalControlForm?.let { form ->
            NativePresetMappedFormDialog(
                title = "Parental control",
                subtitle = "Set internet timers or update fields mapped from your router.",
                presetsLabel = "Quick timer presets",
                presets = WiFiFreedomPresets.parentalTimerPresets,
                form = form,
                tokens = tokens,
                presetMapper = WiFiFreedomPresets::applyParentalPresetToForm,
                onRequestSubmit = { vals ->
                    viewModel.requestMappedFormSubmit(RouterSettingType.PARENTAL_CONTROL, "Parental control", form, vals)
                },
                onOpenWebPage = {
                    viewModel.dismissNativeControlSheet()
                    viewModel.openRouterWebPage(RouterSettingType.PARENTAL_CONTROL)
                },
                onDismiss = viewModel::dismissNativeControlSheet
            )
        }
        RouterSettingType.SPEED_LIMITS -> state.qosForm?.let { form ->
            NativePresetMappedFormDialog(
                title = "Speed limits (QoS)",
                subtitle = "Pick a speed limit preset or edit mapped QoS fields.",
                presetsLabel = "Quick speed presets",
                presets = WiFiFreedomPresets.qosSpeedPresets,
                form = form,
                tokens = tokens,
                presetMapper = WiFiFreedomPresets::applySpeedPresetToForm,
                onRequestSubmit = { vals ->
                    viewModel.requestMappedFormSubmit(RouterSettingType.SPEED_LIMITS, "Speed limits", form, vals)
                },
                onOpenWebPage = {
                    viewModel.dismissNativeControlSheet()
                    viewModel.openRouterWebPage(RouterSettingType.SPEED_LIMITS)
                },
                onDismiss = viewModel::dismissNativeControlSheet
            )
        }
        RouterSettingType.PORT_FORWARDING -> state.portForwardingForm?.let { form ->
            NativeMappedFormDialog(
                title = "Port forwarding",
                subtitle = "Update port forwarding fields mapped from your router page.",
                form = form,
                tokens = tokens,
                onRequestSubmit = { vals ->
                    viewModel.requestMappedFormSubmit(RouterSettingType.PORT_FORWARDING, "Port forwarding", form, vals)
                },
                onOpenWebPage = {
                    viewModel.dismissNativeControlSheet()
                    viewModel.openRouterWebPage(RouterSettingType.PORT_FORWARDING)
                },
                onDismiss = viewModel::dismissNativeControlSheet
            )
        }
        RouterSettingType.BACKUP_RESTORE -> NativeBackupDiagnosticsDialog(
            state = state,
            tokens = tokens,
            onRunDiagnostics = viewModel::runSafetyChecks,
            onShareExport = shareDiagnosticsBackup,
            onOpenWebBackup = {
                viewModel.dismissNativeControlSheet()
                viewModel.openRouterWebPage(RouterSettingType.BACKUP_RESTORE)
            },
            onDismiss = viewModel::dismissNativeControlSheet
        )
        else -> Unit
    }

    state.pendingConfirmation?.let { pending ->
        RouterActionConfirmDialog(
            pending = pending,
            tokens = tokens,
            onConfirm = viewModel::executeConfirmedAction,
            onDismiss = viewModel::dismissConfirmation
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = tokens.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = tokens.bg,
                    titleContentColor = tokens.textPrimary,
                    navigationIconContentColor = tokens.textPrimary
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (!viewModel.navigateBack()) {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("wifi_freedom_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = state.activeSection.title,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = tokens.textPrimary
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.bg)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                state.actionBanner?.let { banner ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = tokens.card,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("wifi_inline_status_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = banner,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.5.sp,
                                color = tokens.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            state.lastUndoAction?.let { undo ->
                                TextButton(
                                    onClick = viewModel::undoLastAction,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("wifi_banner_undo_btn")
                                ) {
                                    Text(
                                        text = undo.label,
                                        fontFamily = PoppinsFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.warn
                                    )
                                }
                            }
                            TextButton(
                                onClick = viewModel::clearBanner,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "OK",
                                    fontFamily = PoppinsFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.accent
                                )
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = state.activeSection,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                    label = "wifi_freedom_section_transition",
                    modifier = Modifier.fillMaxSize()
                ) { section ->
                    when (section) {
                        WiFiFreedomSection.HOME -> WiFiFreedomHomeContent(
                            state = state,
                            tokens = tokens,
                            onRequestSsidPermission = requestWifiPermissions,
                            onRetryScan = { viewModel.scanRouter() },
                            onOpenDevices = { viewModel.openSection(WiFiFreedomSection.DEVICES) },
                            onOpenSpeedTest = { viewModel.openSection(WiFiFreedomSection.SPEED_TEST) },
                            onOpenFixInternet = { viewModel.openSection(WiFiFreedomSection.FIX_SAFETY) },
                            onOpenSafetyCheck = {
                                viewModel.runSafetyChecks()
                                viewModel.openSection(WiFiFreedomSection.FIX_SAFETY)
                            },
                            onOpenWifiSettings = { viewModel.openSection(WiFiFreedomSection.ROUTER_SETTINGS) },
                            onOpenBlockDevice = {
                                if (state.authSession.isAuthenticated) {
                                    viewModel.openSection(WiFiFreedomSection.ROUTER_SETTINGS)
                                } else {
                                    viewModel.openSection(WiFiFreedomSection.LOGIN)
                                }
                            },
                            onOpenLogin = { viewModel.openSection(WiFiFreedomSection.LOGIN) }
                        )
                        WiFiFreedomSection.LOGIN -> RouterLoginScreenContent(
                            state = state,
                            tokens = tokens,
                            onGatewayChange = viewModel::updateManualGateway,
                            onUserChange = viewModel::updateUsername,
                            onPassChange = viewModel::updatePassword,
                            onRememberChange = viewModel::updateRememberOnPhone,
                            onLogin = viewModel::loginToRouter,
                            onLogout = viewModel::logoutAndWipe,
                            onOpenWebPage = viewModel::openRouterWebPage,
                            onRetryScan = { viewModel.scanRouter() }
                        )
                        WiFiFreedomSection.DEVICES -> DevicesScreenContent(
                            state = state,
                            tokens = tokens,
                            isDeviceBlocked = viewModel::isDeviceBlocked,
                            onScanAgain = viewModel::scanDevices,
                            onDeviceClick = viewModel::selectDevice,
                            onQuickToggleBlock = viewModel::quickToggleBlockDevice
                        )
                        WiFiFreedomSection.SPEED_TEST -> SpeedTestScreenContent(
                            state = state,
                            tokens = tokens,
                            onRunTest = viewModel::runSpeedTest,
                            onStopTest = viewModel::stopSpeedTest
                        )
                        WiFiFreedomSection.FIX_SAFETY -> FixAndSafetyScreenContent(
                            state = state,
                            tokens = tokens,
                            onCheckAgain = viewModel::runSafetyChecks,
                            onFixClick = viewModel::triggerCheckFix
                        )
                        WiFiFreedomSection.ROUTER_SETTINGS -> RouterSettingsScreenContent(
                            state = state,
                            tokens = tokens,
                            isNativeAvailable = viewModel::isNativeSettingAvailable,
                            onSettingClick = viewModel::onRouterSettingClicked,
                            onExportRouterMap = shareRouterMap,
                            onClearRouterMap = viewModel::clearRouterMap
                        )
                        WiFiFreedomSection.WEB_PORTAL -> RouterWebViewContent(
                            controller = webController,
                            fallbackUrl = state.webViewUrl,
                            savedUsername = state.usernameInput,
                            savedPassword = state.passwordInput,
                            mappedPageCount = state.mappedPages.size,
                            mappedControlsCount = state.mappedControlsCount,
                            autoMapEnabled = state.autoMapEnabled,
                            tokens = tokens,
                            isCertificateApproved = viewModel::isCertificateApproved,
                            onToggleAutoMap = viewModel::toggleAutoMap,
                            onCapturePage = viewModel::captureCurrentPageForMap,
                            onExportMap = shareRouterMap
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WiFiFreedomHomeContent(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onRequestSsidPermission: () -> Unit,
    onRetryScan: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSpeedTest: () -> Unit,
    onOpenFixInternet: () -> Unit,
    onOpenSafetyCheck: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBlockDevice: () -> Unit,
    onOpenLogin: () -> Unit
) {
    val probe = state.probe

    val heroTitle = when {
        state.isScanningRouter -> "Checking Wi-Fi..."
        !probe.wifiConnected -> "Wi-Fi not connected"
        !probe.ssid.isNullOrBlank() -> "${probe.ssid} connected"
        else -> "Wi-Fi connected"
    }
    val heroSubtitle = when {
        !probe.gatewayIp.isNullOrBlank() -> "Router ${probe.gatewayIp}"
        else -> "No router detected"
    }
    val internetValue = when {
        probe.isCaptivePortal -> "Sign in"
        probe.hasValidatedInternet -> "Online"
        probe.wifiConnected -> "No net"
        else -> "Offline"
    }
    val securityValue = probe.shortSecurityLabel.ifBlank { "--" }
    val pingValue = state.quickPingMs?.let { "$it ms" } ?: "-- ms"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroGradientCard(
            title = heroTitle,
            subtitle = heroSubtitle,
            metrics = listOf(
                internetValue to "Internet",
                securityValue to "Security",
                pingValue to "Ping"
            )
        )

        if (probe.ssidPermissionMissing) {
            Surface(
                onClick = onRequestSsidPermission,
                shape = RoundedCornerShape(14.dp),
                color = tokens.card,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Allow location to show Wi-Fi name",
                        fontFamily = PoppinsFontFamily,
                        fontSize = 13.sp,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = "Allow",
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = tokens.accent
                    )
                }
            }
        }

        if (state.scanError != null && !probe.wifiConnected) {
            StateNoticeCard(
                title = "Not connected to Wi-Fi",
                message = "Connect your phone to Wi-Fi to view router tools.",
                tokens = tokens,
                actionLabel = "Try again",
                onAction = onRetryScan
            )
        }

        Text(
            text = "No login needed",
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = tokens.textPrimary
        )

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeGridTileCard(
                    title = "Devices",
                    subtitle = "Who is connected",
                    icon = Icons.Rounded.Search,
                    tokens = tokens,
                    onClick = onOpenDevices,
                    modifier = Modifier.weight(1f)
                )
                HomeGridTileCard(
                    title = "Speed test",
                    subtitle = "Download, upload",
                    icon = Icons.Rounded.Bolt,
                    tokens = tokens,
                    onClick = onOpenSpeedTest,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeGridTileCard(
                    title = "Fix internet",
                    subtitle = "Find problems",
                    icon = Icons.Rounded.Add,
                    tokens = tokens,
                    onClick = onOpenFixInternet,
                    modifier = Modifier.weight(1f)
                )
                HomeGridTileCard(
                    title = "Safety check",
                    subtitle = "Weak settings",
                    icon = Icons.Rounded.Shield,
                    tokens = tokens,
                    onClick = onOpenSafetyCheck,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text(
            text = "Router login needed",
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = tokens.textPrimary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeGridTileCard(
                title = "Wi-Fi settings",
                subtitle = "Name, password",
                icon = Icons.Rounded.Settings,
                tokens = tokens,
                onClick = onOpenWifiSettings,
                modifier = Modifier.weight(1f)
            )
            HomeGridTileCard(
                title = "Block device",
                subtitle = "Pause access",
                icon = Icons.Rounded.Block,
                tokens = tokens,
                onClick = onOpenBlockDevice,
                modifier = Modifier.weight(1f)
            )
        }

        PillPrimaryButton(
            text = if (state.authSession.isAuthenticated) "Router logged in" else "Log in to router",
            tokens = tokens,
            onClick = onOpenLogin,
            modifier = Modifier.testTag("wifi_home_login_btn")
        )
        Spacer(Modifier.height(12.dp))
    }
}
