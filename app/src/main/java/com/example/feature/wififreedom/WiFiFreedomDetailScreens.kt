package com.example.feature.wififreedom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PoppinsFontFamily
import kotlin.math.roundToInt

@Composable
internal fun RouterLoginScreenContent(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onGatewayChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onPassChange: (String) -> Unit,
    onRememberChange: (Boolean) -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onOpenWebPage: () -> Unit,
    onRetryScan: () -> Unit
) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var editingIp by rememberSaveable { mutableStateOf(false) }

    val gatewayIp = state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
    val loginTypeLabel = when {
        state.probe.detectedVendor.isOpenProtocolCapable -> state.probe.protocolLabel
        else -> "Web page"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroGradientCard(
            title = when {
                gatewayIp.isNotBlank() -> "Router found"
                state.isScanningRouter -> "Finding router..."
                else -> "No router found"
            },
            subtitle = gatewayIp.ifBlank { "Connect to Wi-Fi or tap Change IP" },
            metrics = listOf(loginTypeLabel to "Login type"),
            centeredMetrics = true
        )

        if (gatewayIp.isBlank() && !state.isScanningRouter) {
            StateNoticeCard(
                title = "No router address yet",
                message = "Turn on Wi-Fi or enter your router IP below.",
                tokens = tokens,
                actionLabel = "Try again",
                onAction = onRetryScan
            )
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = tokens.card,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Admin login",
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = "Usually printed under the router",
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.5.sp,
                            color = tokens.textSecondary
                        )
                    }
                    TextButton(
                        onClick = { editingIp = !editingIp },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (editingIp) "Done" else "Change IP",
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = tokens.accent
                        )
                    }
                }

                if (editingIp) {
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = state.manualGatewayInput,
                        onValueChange = onGatewayChange,
                        placeholder = { Text("192.168.1.1", fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = filledFieldColors(tokens),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(14.dp))
                TextField(
                    value = state.usernameInput,
                    onValueChange = onUserChange,
                    placeholder = { Text("Username", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = filledFieldColors(tokens),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wifi_login_username")
                )

                Spacer(Modifier.height(12.dp))
                TextField(
                    value = state.passwordInput,
                    onValueChange = onPassChange,
                    placeholder = { Text("Password", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                tint = tokens.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = filledFieldColors(tokens),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wifi_login_password")
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = state.rememberOnPhone,
                        onCheckedChange = onRememberChange,
                        colors = CheckboxDefaults.colors(
                            checkedColor = tokens.accent,
                            checkmarkColor = tokens.onAccent,
                            uncheckedColor = tokens.textSecondary
                        )
                    )
                    Text(
                        text = "Remember on this phone",
                        fontFamily = PoppinsFontFamily,
                        fontSize = 14.sp,
                        color = tokens.textPrimary
                    )
                }

                Spacer(Modifier.height(12.dp))
                if (state.authSession.isAuthenticated) {
                    PillPrimaryButton(
                        text = "Log out",
                        tokens = tokens,
                        onClick = onLogout,
                        modifier = Modifier.testTag("wifi_logout_btn")
                    )
                } else {
                    PillPrimaryButton(
                        text = "Log in",
                        tokens = tokens,
                        loading = state.isAuthenticating,
                        onClick = onLogin,
                        modifier = Modifier.testTag("wifi_login_submit_btn")
                    )
                }
            }
        }

        PillSecondaryButton(
            text = "Open router web page",
            tokens = tokens,
            onClick = onOpenWebPage,
            modifier = Modifier.testTag("wifi_open_web_btn")
        )

        Text(
            text = "Works with any router that has a web page",
            fontFamily = PoppinsFontFamily,
            fontSize = 13.sp,
            color = tokens.textSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun DevicesScreenContent(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    isDeviceBlocked: (LocalSubnetDevice) -> Boolean,
    onScanAgain: () -> Unit,
    onDeviceClick: (LocalSubnetDevice) -> Unit,
    onQuickToggleBlock: (LocalSubnetDevice) -> Unit
) {
    val count = state.devices.size
    val newCount = state.devices.count { it.isNew }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroGradientCard(
            title = when {
                state.isScanningDevices -> "Scanning devices..."
                count == 1 -> "1 device found"
                else -> "$count devices found"
            },
            subtitle = "Scanned your network. Some devices may not appear.",
            metrics = listOf(
                count.toString() to "Online",
                newCount.toString() to "New"
            ),
            centeredMetrics = true
        )

        when {
            state.isScanningDevices && state.devices.isEmpty() -> {
                StateNoticeCard(
                    title = "Scanning local Wi-Fi",
                    message = "Checking active devices on your router network...",
                    tokens = tokens,
                    actionLabel = null,
                    isLoading = true
                )
            }
            state.devicesError != null && state.devices.isEmpty() -> {
                StateNoticeCard(
                    title = "Could not scan devices",
                    message = state.devicesError,
                    tokens = tokens,
                    actionLabel = "Try again",
                    onAction = onScanAgain
                )
            }
            state.devices.isEmpty() -> {
                StateNoticeCard(
                    title = "No devices found",
                    message = "Some sleeping or private devices may stay hidden.",
                    tokens = tokens,
                    actionLabel = "Try again",
                    onAction = onScanAgain
                )
            }
            else -> {
                state.devices.forEach { dev ->
                    val blocked = isDeviceBlocked(dev)
                    val canQuickToggle = !dev.isThisPhone && !dev.isRouter && dev.macAddress.isNotBlank()
                    if (canQuickToggle) {
                        Surface(
                            onClick = { onDeviceClick(dev) },
                            shape = RoundedCornerShape(18.dp),
                            color = tokens.card,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (blocked) tokens.danger.copy(alpha = 0.16f) else tokens.fieldBg,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = dev.badgeChar,
                                            fontFamily = PoppinsFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = if (blocked) tokens.danger else tokens.accent
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dev.displayName,
                                        fontFamily = PoppinsFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = tokens.textPrimary
                                    )
                                    Text(
                                        text = if (blocked) "${dev.ipAddress} · Blocked" else dev.ipAddress,
                                        fontFamily = PoppinsFontFamily,
                                        fontSize = 12.sp,
                                        color = if (blocked) tokens.danger else tokens.textSecondary
                                    )
                                }
                                TextButton(
                                    onClick = { onQuickToggleBlock(dev) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("wifi_device_toggle_block_${dev.macAddress.replace(":", "")}")
                                ) {
                                    Text(
                                        text = if (blocked) "Unblock" else "Block",
                                        fontFamily = PoppinsFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (blocked) tokens.accent else tokens.danger
                                    )
                                }
                            }
                        }
                    } else {
                        RoundedRowCard(
                            title = dev.displayName,
                            subtitle = dev.ipAddress,
                            tokens = tokens,
                            leadingBadgeText = dev.badgeChar,
                            trailingText = when {
                                dev.isThisPhone -> "You"
                                dev.isNew -> "New"
                                else -> null
                            },
                            trailingAccent = dev.isThisPhone || dev.isNew,
                            showChevron = !dev.isThisPhone && !dev.isNew,
                            onClick = { onDeviceClick(dev) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        PillPrimaryButton(
            text = if (state.isScanningDevices) "Scanning..." else "Scan again",
            tokens = tokens,
            loading = state.isScanningDevices,
            onClick = onScanAgain,
            modifier = Modifier.testTag("wifi_devices_scan_btn")
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun SpeedTestScreenContent(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onRunTest: () -> Unit,
    onStopTest: () -> Unit
) {
    val report = state.speedTestReport
    val displayDownload = if (state.isRunningSpeedTest) state.liveDownloadMbps else report.downloadMbps
    val uploadText = report.uploadMbps?.let { "${it.roundToInt()} Mbps" } ?: if (state.isRunningSpeedTest) "Testing..." else "-- Mbps"
    val pingText = report.pingMs?.let { "$it ms" } ?: "-- ms"
    val lossText = report.packetLossPct?.let { "$it%" } ?: "--%"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularSpeedGauge(
            mbps = displayDownload,
            isRunning = state.isRunningSpeedTest,
            tokens = tokens
        )

        if (!report.errorMessage.isNullOrBlank() && !state.isRunningSpeedTest) {
            StateNoticeCard(
                title = "Speed test issue",
                message = report.errorMessage,
                tokens = tokens,
                actionLabel = "Try again",
                onAction = onRunTest
            )
        }

        RoundedRowCard(
            title = "Upload",
            subtitle = uploadText,
            tokens = tokens,
            leadingIcon = Icons.Rounded.ArrowUpward
        )
        RoundedRowCard(
            title = "Ping",
            subtitle = pingText,
            tokens = tokens,
            leadingIcon = Icons.Rounded.SwapHoriz
        )
        RoundedRowCard(
            title = "Packet loss",
            subtitle = lossText,
            tokens = tokens,
            leadingIcon = Icons.Rounded.Waves
        )

        Spacer(Modifier.height(4.dp))
        PillPrimaryButton(
            text = if (state.isRunningSpeedTest) "Stop test" else "Test again",
            tokens = tokens,
            onClick = if (state.isRunningSpeedTest) onStopTest else onRunTest,
            modifier = Modifier.testTag("wifi_speed_test_btn")
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun FixAndSafetyScreenContent(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onCheckAgain: () -> Unit,
    onFixClick: (FixActionType?) -> Unit
) {
    val checks = state.diagnosticsReport.checks
    val passedCount = checks.count { it.status == DiagStatus.PASS || it.status == DiagStatus.INFO }
    val warningCount = checks.count { it.status == DiagStatus.WARN || it.status == DiagStatus.FAIL }

    val heroTitle = when {
        state.isRunningSafetyCheck -> "Checking network..."
        checks.isEmpty() -> "Ready to check"
        warningCount == 0 -> "All checks passed"
        warningCount == 1 -> "1 thing to check"
        else -> "$warningCount things to check"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroGradientCard(
            title = heroTitle,
            subtitle = if (state.isRunningSafetyCheck) "Testing Wi-Fi, DNS, and router safety..." else "Last checked just now",
            metrics = listOf(
                passedCount.toString() to "Passed",
                warningCount.toString() to "Warning"
            ),
            centeredMetrics = true
        )

        when {
            state.isRunningSafetyCheck && checks.isEmpty() -> {
                StateNoticeCard(
                    title = "Checking network & safety",
                    message = "Testing internet, DNS, VPN, encryption, and router web page...",
                    tokens = tokens,
                    actionLabel = null,
                    isLoading = true
                )
            }
            state.safetyError != null && checks.isEmpty() -> {
                StateNoticeCard(
                    title = "Check could not finish",
                    message = state.safetyError,
                    tokens = tokens,
                    actionLabel = "Try again",
                    onAction = onCheckAgain
                )
            }
            else -> {
                checks.forEach { check ->
                    val isWarning = check.status == DiagStatus.WARN || check.status == DiagStatus.FAIL
                    RoundedRowCard(
                        title = check.title,
                        subtitle = check.summary,
                        tokens = tokens,
                        leadingIcon = if (isWarning) Icons.Rounded.PriorityHigh else Icons.Rounded.Check,
                        leadingIconTint = if (isWarning) tokens.warn else tokens.accent,
                        trailingText = if (isWarning && check.fixActionType != null) "Fix" else null,
                        trailingAccent = true,
                        onClick = if (isWarning && check.fixActionType != null) {
                            { onFixClick(check.fixActionType) }
                        } else {
                            null
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        PillPrimaryButton(
            text = if (state.isRunningSafetyCheck) "Checking..." else "Check again",
            tokens = tokens,
            loading = state.isRunningSafetyCheck,
            onClick = onCheckAgain,
            modifier = Modifier.testTag("wifi_fix_safety_btn")
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun RouterSettingsScreenContent(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    isNativeAvailable: (RouterSettingType) -> Boolean,
    onSettingClick: (RouterSettingType) -> Unit,
    onExportRouterMap: () -> Unit,
    onClearRouterMap: () -> Unit
) {
    val rows: List<Pair<RouterSettingType, ImageVector>> = listOf(
        RouterSettingType.STATUS to Icons.Rounded.Dns,
        RouterSettingType.WIFI_NAME_PASSWORD to Icons.Rounded.WifiTethering,
        RouterSettingType.BLOCKED_DEVICES to Icons.Rounded.Block,
        RouterSettingType.URL_FILTER to Icons.Rounded.PublicOff,
        RouterSettingType.PARENTAL_CONTROL to Icons.Rounded.Timer,
        RouterSettingType.SPEED_LIMITS to Icons.Rounded.Speed,
        RouterSettingType.DNS to Icons.Rounded.Dns,
        RouterSettingType.PORT_FORWARDING to Icons.Rounded.SwapHoriz,
        RouterSettingType.FIREWALL to Icons.Rounded.Security,
        RouterSettingType.ADMIN_PASSWORD to Icons.Rounded.VpnKey,
        RouterSettingType.RESTART_ROUTER to Icons.Rounded.Refresh,
        RouterSettingType.BACKUP_RESTORE to Icons.AutoMirrored.Rounded.MenuBook
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (state.isReadingWebRouter) {
                "Reading router menu and forms..."
            } else {
                "Mapped pages open natively; others open the router web page"
            },
            fontFamily = PoppinsFontFamily,
            fontSize = 13.sp,
            color = tokens.textSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        RoundedRowCard(
            title = "Export router map",
            subtitle = if (state.mappedPages.isEmpty()) {
                "Log in and open menu pages to capture fields"
            } else {
                "${state.mappedPages.size} sanitized page(s) ready — secrets removed"
            },
            tokens = tokens,
            leadingIcon = Icons.Rounded.Share,
            trailingText = if (state.mappedPages.isNotEmpty()) "Share" else null,
            trailingAccent = state.mappedPages.isNotEmpty(),
            onClick = { if (state.mappedPages.isNotEmpty()) onExportRouterMap() }
        )

        if (state.mappedPages.isNotEmpty()) {
            TextButton(
                onClick = onClearRouterMap,
                modifier = Modifier
                    .align(Alignment.End)
                    .heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Clear map",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.5.sp,
                    color = tokens.textSecondary
                )
            }
        }

        rows.forEach { (setting, icon) ->
            val nativeSupported = isNativeAvailable(setting)
            RoundedRowCard(
                title = setting.title,
                subtitle = setting.subtitle,
                tokens = tokens,
                leadingIcon = icon,
                trailingText = if (nativeSupported) "Direct" else null,
                trailingAccent = nativeSupported,
                showChevron = !nativeSupported,
                onClick = { onSettingClick(setting) }
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun NativeRouterStatusDialog(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Router status", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val entries = state.authSession.statusEntries
                if (entries.isEmpty()) {
                    Text(
                        text = if (state.isReadingWebRouter) "Reading status from router..." else "No status table found on current page.",
                        fontFamily = PoppinsFontFamily,
                        fontSize = 13.sp
                    )
                } else {
                    entries.forEach { entry ->
                        Column {
                            Text(
                                text = entry.label,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.5.sp,
                                color = tokens.textSecondary
                            )
                            Text(
                                text = entry.value,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = tokens.textPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Refresh", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
internal fun NativeDnsControlDialog(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onPrimaryChange: (String) -> Unit,
    onSecondaryChange: (String) -> Unit,
    onApplyPreset: (DnsPreset) -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Router DNS", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("One-tap DNS presets (with Undo):", fontFamily = PoppinsFontFamily, fontSize = 12.5.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WiFiFreedomPresets.dnsPresets.forEach { preset ->
                        val selected = state.primaryDnsInput.trim() == preset.primary
                        FilterChip(
                            selected = selected,
                            onClick = { onApplyPreset(preset) },
                            label = {
                                Text(
                                    text = preset.label,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = tokens.fieldBg,
                                selectedContainerColor = tokens.accent.copy(alpha = 0.2f),
                                labelColor = tokens.textPrimary,
                                selectedLabelColor = tokens.accent
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("wifi_dns_preset_${preset.id}")
                        )
                    }
                }
                OutlinedTextField(
                    value = state.primaryDnsInput,
                    onValueChange = onPrimaryChange,
                    label = { Text("Primary DNS", fontFamily = PoppinsFontFamily) },
                    placeholder = { Text("1.1.1.1", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    colors = outlinedDialogColors(tokens),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.secondaryDnsInput,
                    onValueChange = onSecondaryChange,
                    label = { Text("Secondary DNS", fontFamily = PoppinsFontFamily) },
                    placeholder = { Text("9.9.9.9", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    colors = outlinedDialogColors(tokens),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onApply, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Save", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
internal fun NativeWifiControlDialog(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onSsidChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onGuestEnabledChange: (Boolean) -> Unit,
    onGuestSsidChange: (String) -> Unit,
    onGuestPasswordChange: (String) -> Unit,
    onApplyMain: () -> Unit,
    onApplyGuest: () -> Unit,
    onOpenWebPage: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasGuestSupport = state.authSession.wifiSummary?.guestSectionKey?.isNotBlank() == true
    val hasMappedGuestForm = state.guestWifiForm != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Wi-Fi & Guest Wi-Fi", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Warning: Changing Wi-Fi name or password will disconnect this phone until you reconnect.",
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = tokens.warn
                )
                Text(
                    "Main Wi-Fi (${state.authSession.vendorId.displayName})",
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = tokens.textPrimary
                )
                OutlinedTextField(
                    value = state.wifiSsidInput,
                    onValueChange = onSsidChange,
                    label = { Text("Wi-Fi name (SSID)", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    colors = outlinedDialogColors(tokens),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.wifiPasswordInput,
                    onValueChange = onPasswordChange,
                    label = { Text("New password (optional)", fontFamily = PoppinsFontFamily) },
                    placeholder = { Text("Leave blank to keep current", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = outlinedDialogColors(tokens),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.fieldBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Guest Wi-Fi",
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = tokens.textPrimary
                            )
                            if (hasGuestSupport) {
                                Switch(
                                    checked = state.guestWifiEnabledInput,
                                    onCheckedChange = onGuestEnabledChange,
                                    colors = SwitchDefaults.colors(checkedTrackColor = tokens.accent)
                                )
                            }
                        }
                        if (hasGuestSupport) {
                            OutlinedTextField(
                                value = state.guestWifiSsidInput,
                                onValueChange = onGuestSsidChange,
                                label = { Text("Guest network name", fontFamily = PoppinsFontFamily) },
                                singleLine = true,
                                colors = outlinedDialogColors(tokens),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = state.guestWifiPasswordInput,
                                onValueChange = onGuestPasswordChange,
                                label = { Text("Guest password (optional)", fontFamily = PoppinsFontFamily) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                colors = outlinedDialogColors(tokens),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(
                                onClick = onApplyGuest,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Save guest Wi-Fi", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
                            }
                        } else if (hasMappedGuestForm) {
                            Text(
                                "Guest Wi-Fi page detected on your router. Open the web page to edit fields safely.",
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.sp,
                                color = tokens.textSecondary
                            )
                            TextButton(
                                onClick = onOpenWebPage,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Open Guest Wi-Fi page", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, color = tokens.accent)
                            }
                        } else {
                            Text(
                                "No Guest Wi-Fi interface mapped yet. Open your router web page once so auto-map can detect it.",
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.sp,
                                color = tokens.textSecondary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onApplyMain, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Save main", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
internal fun DeviceDetailDialog(
    device: LocalSubnetDevice,
    tokens: WiFiFreedomVisualTokens,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text(device.displayName, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IP: ${device.ipAddress}", fontFamily = PoppinsFontFamily, fontSize = 13.sp, color = tokens.textPrimary)
                if (device.macAddress.isNotBlank()) {
                    Text("MAC: ${device.macAddress}", fontFamily = PoppinsFontFamily, fontSize = 13.sp)
                }
                if (device.detailNote.isNotBlank()) {
                    Text(device.detailNote, fontFamily = PoppinsFontFamily, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", fontFamily = PoppinsFontFamily, color = tokens.accent)
            }
        }
    )
}

@Composable
internal fun CertificateTrustPromptDialog(
    cert: CertificateTrustInfo,
    tokens: WiFiFreedomVisualTokens,
    onTrust: () -> Unit,
    onReject: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onReject,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Trust router certificate?", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Your router (${cert.host}) uses a self-signed HTTPS certificate. Trust it only on your own network.",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 13.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tokens.fieldBg
                ) {
                    Text(
                        text = cert.sha256Fingerprint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = tokens.textPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onTrust, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Trust", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onReject, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", fontFamily = PoppinsFontFamily, color = tokens.danger)
            }
        }
    )
}

@Composable
internal fun RouterActionConfirmDialog(
    pending: PendingRouterConfirmation,
    tokens: WiFiFreedomVisualTokens,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val title = when (pending) {
        is PendingRouterConfirmation.UpdateDns -> "Change router DNS?"
        is PendingRouterConfirmation.UpdateWifi -> "Change Wi-Fi settings?"
        is PendingRouterConfirmation.UpdateGuestWifi -> "Update Guest Wi-Fi?"
        is PendingRouterConfirmation.BlockMac -> "Block device?"
        is PendingRouterConfirmation.UnblockMac -> "Unblock device?"
        is PendingRouterConfirmation.AddUrlBlock -> "Block website?"
        is PendingRouterConfirmation.RemoveUrlBlock -> "Remove website block?"
        is PendingRouterConfirmation.UpdateAdminPassword -> "Change admin password?"
        is PendingRouterConfirmation.SubmitMappedForm -> "Apply ${pending.title}?"
        PendingRouterConfirmation.RebootRouter -> "Restart router?"
    }
    val body = when (pending) {
        is PendingRouterConfirmation.UpdateDns -> {
            val next = listOf(pending.primary, pending.secondary).filter { it.isNotBlank() }.joinToString(", ")
            RouterMapExporter.formatConfirmationChangeRow("DNS", pending.oldSummary, next) +
                "\n\nApply and re-read from router?"
        }
        is PendingRouterConfirmation.UpdateWifi -> {
            buildString {
                append(RouterMapExporter.formatConfirmationChangeRow("Wi-Fi name", pending.oldSsid, pending.ssid))
                append('\n')
                append(RouterMapExporter.formatConfirmationChangeRow("Password", "", pending.key, isSecret = true))
                append("\n\nWarning: This phone will disconnect from Wi-Fi and you will need to reconnect.")
            }
        }
        is PendingRouterConfirmation.UpdateGuestWifi -> {
            buildString {
                append(
                    RouterMapExporter.formatConfirmationChangeRow(
                        "Guest Wi-Fi",
                        if (pending.oldEnabled) "ON" else "OFF",
                        if (pending.enabled) "ON" else "OFF"
                    )
                )
                append('\n')
                append(RouterMapExporter.formatConfirmationChangeRow("Guest SSID", pending.oldSsid, pending.guestSsid))
                append('\n')
                append(RouterMapExporter.formatConfirmationChangeRow("Guest password", "", pending.guestKey, isSecret = true))
            }
        }
        is PendingRouterConfirmation.BlockMac ->
            "MAC: ${pending.macAddress} (${pending.deviceLabel})\nStatus: Allowed -> Blocked\n\nRe-read router filter list after saving."
        is PendingRouterConfirmation.UnblockMac ->
            "MAC: ${pending.entry.value}\nStatus: Blocked -> Allowed"
        is PendingRouterConfirmation.AddUrlBlock ->
            "Website: (not listed) -> ${pending.urlOrHost}\n\nRe-read router filter list after saving."
        is PendingRouterConfirmation.RemoveUrlBlock ->
            "Website: ${pending.entry.value} -> Removed"
        is PendingRouterConfirmation.UpdateAdminPassword ->
            RouterMapExporter.formatConfirmationChangeRow("Admin password", "", pending.newPassword, isSecret = true) +
                "\n\nAfter the router confirms, your saved login on this phone will be updated."
        is PendingRouterConfirmation.SubmitMappedForm ->
            pending.values.entries.joinToString("\n") { (k, v) ->
                RouterMapExporter.formatConfirmationChangeRow(
                    label = k,
                    oldValue = "(current)",
                    newValue = v,
                    isSecret = RouterMapSanitizer.isSensitiveName(k)
                )
            } + "\n\nApply and re-read page to verify?"
        PendingRouterConfirmation.RebootRouter ->
            "Restarting your router drops Wi-Fi for about a minute."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text(title, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = { Text(body, fontFamily = PoppinsFontFamily, fontSize = 13.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Confirm", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
private fun filledFieldColors(tokens: WiFiFreedomVisualTokens) = TextFieldDefaults.colors(
    focusedContainerColor = tokens.fieldBg,
    unfocusedContainerColor = tokens.fieldBg,
    focusedTextColor = tokens.textPrimary,
    unfocusedTextColor = tokens.textPrimary,
    focusedPlaceholderColor = tokens.textSecondary,
    unfocusedPlaceholderColor = tokens.textSecondary,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent
)

@Composable
private fun outlinedDialogColors(tokens: WiFiFreedomVisualTokens) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = tokens.textPrimary,
    unfocusedTextColor = tokens.textPrimary,
    focusedBorderColor = tokens.accent,
    unfocusedBorderColor = tokens.divider,
    focusedLabelColor = tokens.accent,
    unfocusedLabelColor = tokens.textSecondary
)
