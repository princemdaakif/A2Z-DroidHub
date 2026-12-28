package com.example.feature.wififreedom

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Universal WiFi Freedom — self-contained dashboard & router compatibility toolkit.
 * Matches A2Z DroidHub obsidian dark theme (#0B0C10 / #14161D / #222634).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WiFiFreedomScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WiFiFreedomViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(enabled = state.activeSection != WiFiFreedomSection.OVERVIEW) {
        viewModel.selectSection(WiFiFreedomSection.OVERVIEW)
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

    state.authSession.pendingCertApproval?.let { pendingCert ->
        CertificateTrustDialog(
            cert = pendingCert,
            onTrust = { viewModel.approvePendingCertificateAndConnect() },
            onReject = { viewModel.rejectPendingCertificate() }
        )
    }

    state.pendingConfirmation?.let { pending ->
        RouterActionConfirmDialog(
            pending = pending,
            onConfirm = { viewModel.executeConfirmedAction() },
            onDismiss = { viewModel.dismissConfirmation() }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = WiFiObsidian.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = WiFiObsidian.Bg,
                    titleContentColor = WiFiObsidian.TextPrimary,
                    navigationIconContentColor = WiFiObsidian.TextPrimary,
                    actionIconContentColor = WiFiObsidian.Accent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.activeSection == WiFiFreedomSection.OVERVIEW) {
                                onBack()
                            } else {
                                viewModel.selectSection(WiFiFreedomSection.OVERVIEW)
                            }
                        },
                        modifier = Modifier.testTag("wifi_freedom_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Universal WiFi Freedom", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Universal Router Control & Network Diagnostics",
                            color = WiFiObsidian.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.scanRouter() },
                        modifier = Modifier.testTag("wifi_freedom_refresh_icon")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh router scan", modifier = Modifier.size(22.dp))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(WiFiObsidian.Bg)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                SectionTabBar(
                    selected = state.activeSection,
                    onSelect = { viewModel.selectSection(it) }
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    state.actionBanner?.let { banner ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WiFiObsidian.CardElevated,
                            border = BorderStroke(1.dp, WiFiObsidian.Accent.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = banner,
                                    color = WiFiObsidian.TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { viewModel.clearBanner() },
                                    border = BorderStroke(1.dp, WiFiObsidian.Border),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Dismiss", color = WiFiObsidian.TextSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    when (state.activeSection) {
                        WiFiFreedomSection.OVERVIEW -> {
                            RouterStatusCard(
                                state = state,
                                onRequestSsidPermission = requestWifiPermissions,
                                onOpenAdminPage = { viewModel.openRouterAdminPage() }
                            )
                            Spacer(Modifier.height(16.dp))
                            OverviewModulesGrid(
                                onOpenSection = { viewModel.selectSection(it) },
                                confirmedCapabilities = state.authSession.confirmedCapabilities,
                                isAuthenticated = state.authSession.isAuthenticated
                            )
                        }
                        WiFiFreedomSection.SCAN_ROUTER -> ScanRouterSection(
                            state = state,
                            onGatewayChange = viewModel::updateManualGateway,
                            onScan = { viewModel.scanRouter() },
                            onOpenAdminPage = viewModel::openRouterAdminPage
                        )
                        WiFiFreedomSection.CONNECT_ROUTER -> ConnectRouterSection(
                            state = state,
                            onGatewayChange = viewModel::updateManualGateway,
                            onUserChange = viewModel::updateUsername,
                            onPassChange = viewModel::updatePassword,
                            onModeChange = viewModel::updateSaveMode,
                            onLoadSaved = viewModel::loadSavedCredentialsForCurrentGateway,
                            onConnect = viewModel::connectRouter,
                            onLogoutWipe = viewModel::logoutAndWipe,
                            onOpenAdminPage = viewModel::openRouterAdminPage
                        )
                        WiFiFreedomSection.ROUTER_SETTINGS -> RouterSettingsSection(
                            state = state,
                            onPrimaryDnsChange = viewModel::updatePrimaryDns,
                            onSecondaryDnsChange = viewModel::updateSecondaryDns,
                            onApplyDns = viewModel::requestDnsUpdateConfirmation,
                            onOpenAdminPage = viewModel::openRouterAdminPage,
                            onGoToConnect = { viewModel.selectSection(WiFiFreedomSection.CONNECT_ROUTER) }
                        )
                        WiFiFreedomSection.CONNECTED_DEVICES -> ConnectedDevicesSection(
                            state = state,
                            onRefreshClients = viewModel::refreshConnectedDevices,
                            onGoToConnect = { viewModel.selectSection(WiFiFreedomSection.CONNECT_ROUTER) },
                            onOpenAdminPage = viewModel::openRouterAdminPage
                        )
                        WiFiFreedomSection.NETWORK_DIAGNOSTICS -> NetworkDiagnosticsSection(
                            state = state,
                            onRunDiagnostics = viewModel::runDiagnostics,
                            onCancelDiagnostics = viewModel::cancelDiagnostics
                        )
                        WiFiFreedomSection.AUTOMATIC_FIX -> AutomaticFixSection(
                            state = state,
                            onExecuteFix = viewModel::executeFixSuggestion
                        )
                        WiFiFreedomSection.SECURITY_AUDIT -> SecurityAuditSection(
                            state = state,
                            onRunAudit = viewModel::runSecurityAudit
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionTabBar(
    selected: WiFiFreedomSection,
    onSelect: (WiFiFreedomSection) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WiFiFreedomSection.entries.forEach { section ->
            val isSelected = selected == section
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(section) },
                label = { Text(section.label, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = WiFiObsidian.Accent.copy(alpha = 0.2f),
                    selectedLabelColor = WiFiObsidian.Accent,
                    containerColor = WiFiObsidian.Card,
                    labelColor = WiFiObsidian.TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = WiFiObsidian.Border,
                    selectedBorderColor = WiFiObsidian.Accent
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RouterStatusCard(
    state: WiFiFreedomUiState,
    onRequestSsidPermission: () -> Unit,
    onOpenAdminPage: () -> Unit
) {
    val probe = state.probe
    val session = state.authSession

    val ssidText = when {
        !probe.wifiConnected -> "Not connected to Wi-Fi"
        !probe.ssid.isNullOrBlank() -> probe.ssid
        probe.ssidPermissionMissing -> "Hidden (Location permission needed)"
        else -> "Wi-Fi Connected (SSID Hidden)"
    }
    val internetLabel = when {
        probe.isCaptivePortal -> "Captive Portal Sign-In Required"
        probe.hasValidatedInternet -> "Internet Online"
        probe.wifiConnected -> "Connected (Internet Unverified)"
        else -> "Offline"
    }
    val internetColor = when {
        probe.isCaptivePortal -> WiFiObsidian.Warn
        probe.hasValidatedInternet -> WiFiObsidian.Good
        else -> WiFiObsidian.Risk
    }

    val confirmedList = session.confirmedCapabilities.confirmedFeatures()
    val deviceCountText = when {
        session.isAuthenticated && session.confirmedCapabilities.connectedDevices ->
            "${session.connectedClients.size} device(s) verified"
        else -> "Requires open router API / Web Admin"
    }

    ObsidianCard(borderColor = WiFiObsidian.Border) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Wifi, contentDescription = "Wi-Fi status", tint = WiFiObsidian.Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(ssidText, color = WiFiObsidian.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        probe.detectedModel.takeIf { it.isNotBlank() && it != "Unknown" } ?: probe.detectedVendor.displayName,
                        color = WiFiObsidian.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = internetColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = internetLabel,
                    color = internetColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (probe.ssidPermissionMissing) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onRequestSsidPermission,
                border = BorderStroke(1.dp, WiFiObsidian.AccentBlue),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Grant Location Permission to Display SSID", color = WiFiObsidian.AccentBlue, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))
        KeyValueLine("Gateway / Router IP", probe.gatewayIp ?: "Not detected")
        KeyValueLine("Manufacturer / Profile", probe.detectedVendor.displayName)
        KeyValueLine("Active DNS", probe.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "None reported")
        KeyValueLine("Wi-Fi Security", probe.securityLabel)
        KeyValueLine("Connected Devices", deviceCountText)

        Spacer(Modifier.height(10.dp))
        Text("Confirmed Supported Features", color = WiFiObsidian.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        if (confirmedList.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = WiFiObsidian.CardElevated,
                border = BorderStroke(1.dp, WiFiObsidian.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Router, contentDescription = "Compatibility info", tint = WiFiObsidian.Warn, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (probe.detectedVendor.isOpenProtocolCapable) {
                            "Connect via router login to verify live control capabilities."
                        } else {
                            "Read-only detection + Diagnostics + Web Admin portal active."
                        },
                        color = WiFiObsidian.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                confirmedList.forEach { feat ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = WiFiObsidian.Good.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WiFiObsidian.Good)
                    ) {
                        Text(
                            text = feat,
                            color = WiFiObsidian.Good,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (!probe.preferredAdminUrl.isNullOrBlank() || !probe.gatewayIp.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenAdminPage,
                border = BorderStroke(1.dp, WiFiObsidian.Accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("wifi_freedom_overview_admin_btn")
            ) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open router admin page", tint = WiFiObsidian.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Router Admin Page (${probe.preferredAdminUrl ?: "http://${probe.gatewayIp}"})", color = WiFiObsidian.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
