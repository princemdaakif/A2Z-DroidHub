package com.example.feature.wififreedom

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object WiFiObsidian {
    val Bg = Color(0xFF0B0C10)
    val Card = Color(0xFF14161D)
    val CardElevated = Color(0xFF1A1D27)
    val Border = Color(0xFF222634)
    val Accent = Color(0xFF5CE1E6)
    val AccentBlue = Color(0xFF6BA6FF)
    val Good = Color(0xFF4ADE80)
    val Warn = Color(0xFFFBBF24)
    val Risk = Color(0xFFF87171)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
}

@Composable
internal fun ObsidianCard(
    modifier: Modifier = Modifier,
    borderColor: Color = WiFiObsidian.Border,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WiFiObsidian.Card),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
internal fun SectionHeader(title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = WiFiObsidian.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = WiFiObsidian.TextSecondary, fontSize = 13.sp)
    }
}

@Composable
internal fun KeyValueLine(label: String, value: String, valueColor: Color = WiFiObsidian.TextPrimary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = WiFiObsidian.TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverviewModulesGrid(
    onOpenSection: (WiFiFreedomSection) -> Unit,
    confirmedCapabilities: RouterCapabilities,
    isAuthenticated: Boolean
) {
    val modules = listOf(
        Triple(WiFiFreedomSection.SCAN_ROUTER, Icons.Rounded.Radar, "Gateway IP, HTTP/HTTPS & model"),
        Triple(WiFiFreedomSection.CONNECT_ROUTER, Icons.Rounded.Key, if (isAuthenticated) "Authenticated session" else "Encrypted Keystore vault"),
        Triple(WiFiFreedomSection.ROUTER_SETTINGS, Icons.Rounded.Settings, if (confirmedCapabilities.hasAnyControl()) "Verified controls unlocked" else "Capability report & web admin"),
        Triple(WiFiFreedomSection.CONNECTED_DEVICES, Icons.Rounded.Devices, if (confirmedCapabilities.connectedDevices) "Live LAN client list" else "Requires open router API"),
        Triple(WiFiFreedomSection.NETWORK_DIAGNOSTICS, Icons.Rounded.NetworkCheck, "Latency, DNS, speed, VPN & portal"),
        Triple(WiFiFreedomSection.AUTOMATIC_FIX, Icons.Rounded.Build, "Android fixes & safe reboot"),
        Triple(WiFiFreedomSection.SECURITY_AUDIT, Icons.Rounded.Security, "Encryption, HTTPS, ports & DNS")
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Control & Diagnostic Modules", color = WiFiObsidian.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        modules.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { (section, icon, hint) ->
                    ModuleActionTile(
                        title = section.label,
                        hint = hint,
                        icon = icon,
                        onClick = { onOpenSection(section) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ModuleActionTile(
    title: String,
    hint: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 96.dp)
            .testTag("wifi_freedom_module_${title.lowercase().replace(' ', '_')}"),
        shape = RoundedCornerShape(14.dp),
        color = WiFiObsidian.CardElevated,
        border = BorderStroke(1.dp, WiFiObsidian.Border)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, contentDescription = title, tint = WiFiObsidian.Accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, color = WiFiObsidian.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(hint, color = WiFiObsidian.TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
        }
    }
}

@Composable
internal fun ScanRouterSection(
    state: WiFiFreedomUiState,
    onGatewayChange: (String) -> Unit,
    onScan: () -> Unit,
    onOpenAdminPage: () -> Unit
) {
    val probe = state.probe
    SectionHeader(
        title = "Scan Router",
        subtitle = "Discovers local gateway, HTTP/HTTPS admin portals, UPnP identity, and compatibility"
    )
    Spacer(Modifier.height(12.dp))
    ObsidianCard {
        OutlinedTextField(
            value = state.manualGatewayInput,
            onValueChange = onGatewayChange,
            label = { Text("Gateway IP or .local host") },
            placeholder = { Text("e.g. 192.168.1.1") },
            singleLine = true,
            colors = obsidianFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wifi_freedom_gateway_input")
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onScan,
                enabled = !state.isScanning,
                colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("wifi_freedom_scan_btn")
            ) {
                if (state.isScanning) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
                    Spacer(Modifier.width(8.dp))
                } else {
                    Icon(Icons.Rounded.Radar, contentDescription = "Scan router", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (state.isScanning) "Scanning..." else "Scan Gateway", fontWeight = FontWeight.SemiBold)
            }
            if (!probe.preferredAdminUrl.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onOpenAdminPage,
                    border = BorderStroke(1.dp, WiFiObsidian.Border),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("wifi_freedom_admin_btn")
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open admin page", tint = WiFiObsidian.AccentBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Web Admin", color = WiFiObsidian.TextPrimary)
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    ObsidianCard {
        Text("Probe Findings", color = WiFiObsidian.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        KeyValueLine("Detected Vendor", probe.detectedVendor.displayName)
        KeyValueLine("Detected Model", probe.detectedModel)
        KeyValueLine("Protocol", probe.protocolLabel)
        KeyValueLine("HTTP Endpoint", probe.reachableHttpUrl ?: "Not reachable")
        KeyValueLine("HTTPS Endpoint", probe.reachableHttpsUrl ?: "Not reachable")
        KeyValueLine("HTTP Server Header", probe.serverHeader.ifBlank { "None reported" })
        KeyValueLine("Page Title", probe.pageTitle.ifBlank { "None" })
        probe.upnpManufacturer?.let { KeyValueLine("UPnP Manufacturer", it) }
        probe.upnpModelName?.let { KeyValueLine("UPnP Model", it) }
        Spacer(Modifier.height(8.dp))
        Text(probe.compatibilitySummary, color = WiFiObsidian.Accent, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
internal fun ConnectRouterSection(
    state: WiFiFreedomUiState,
    onGatewayChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onPassChange: (String) -> Unit,
    onModeChange: (CredentialSaveMode) -> Unit,
    onLoadSaved: () -> Unit,
    onConnect: () -> Unit,
    onLogoutWipe: () -> Unit,
    onOpenAdminPage: () -> Unit
) {
    val session = state.authSession
    SectionHeader(
        title = "Connect Router",
        subtitle = "OpenWrt uBUS & MikroTik REST support headless control; locked portals use Web Admin"
    )
    Spacer(Modifier.height(12.dp))
    ObsidianCard {
        OutlinedTextField(
            value = state.manualGatewayInput,
            onValueChange = onGatewayChange,
            label = { Text("Router Gateway IP") },
            singleLine = true,
            colors = obsidianFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = state.usernameInput,
            onValueChange = onUserChange,
            label = { Text("Admin Username") },
            placeholder = { Text("e.g. root or admin") },
            singleLine = true,
            colors = obsidianFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wifi_freedom_username_input")
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = state.passwordInput,
            onValueChange = onPassChange,
            label = { Text("Admin Password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            colors = obsidianFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wifi_freedom_password_input")
        )
        Spacer(Modifier.height(12.dp))
        Text("Credential Storage Mode", color = WiFiObsidian.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.saveMode == CredentialSaveMode.SESSION_ONLY,
                onClick = { onModeChange(CredentialSaveMode.SESSION_ONLY) },
                label = { Text("Session-Only") },
                colors = obsidianChipColors(),
                modifier = Modifier.heightIn(min = 48.dp)
            )
            FilterChip(
                selected = state.saveMode == CredentialSaveMode.SAVE_SECURELY,
                onClick = { onModeChange(CredentialSaveMode.SAVE_SECURELY) },
                label = { Text("Save Securely (Keystore)") },
                colors = obsidianChipColors(),
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onConnect,
                enabled = !state.isAuthenticating,
                colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("wifi_freedom_login_btn")
            ) {
                if (state.isAuthenticating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
                    Spacer(Modifier.width(8.dp))
                } else {
                    Icon(Icons.Rounded.Lock, contentDescription = "Authenticate", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (state.isAuthenticating) "Connecting..." else "Connect & Verify", fontWeight = FontWeight.SemiBold)
            }
            if (state.vaultMeta.hasSavedCredentials) {
                OutlinedButton(
                    onClick = onLoadSaved,
                    border = BorderStroke(1.dp, WiFiObsidian.Border),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Use Saved", color = WiFiObsidian.AccentBlue)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onLogoutWipe,
                border = BorderStroke(1.dp, WiFiObsidian.Risk.copy(alpha = 0.6f)),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("wifi_freedom_logout_btn")
            ) {
                Text("Logout & Wipe Vault", color = WiFiObsidian.Risk)
            }
            if (!state.probe.preferredAdminUrl.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onOpenAdminPage,
                    border = BorderStroke(1.dp, WiFiObsidian.Border),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Open Router Admin Page", color = WiFiObsidian.TextPrimary, fontSize = 12.sp)
                }
            }
        }
    }

    if (session.statusMessage.isNotBlank() || session.readOnlyReason != null) {
        Spacer(Modifier.height(12.dp))
        ObsidianCard(
            borderColor = if (session.isAuthenticated) WiFiObsidian.Good else WiFiObsidian.Warn
        ) {
            Text(
                text = if (session.isAuthenticated) "Router Session Active" else "Connection Status",
                color = if (session.isAuthenticated) WiFiObsidian.Good else WiFiObsidian.Warn,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(session.statusMessage, color = WiFiObsidian.TextPrimary, fontSize = 13.sp)
            session.modelOrFirmware?.let {
                Spacer(Modifier.height(4.dp))
                Text("Firmware: $it", color = WiFiObsidian.TextSecondary, fontSize = 12.sp)
            }
            session.readOnlyReason?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = WiFiObsidian.TextSecondary, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RouterSettingsSection(
    state: WiFiFreedomUiState,
    onPrimaryDnsChange: (String) -> Unit,
    onSecondaryDnsChange: (String) -> Unit,
    onApplyDns: () -> Unit,
    onOpenAdminPage: () -> Unit,
    onGoToConnect: () -> Unit
) {
    val session = state.authSession
    val caps = session.confirmedCapabilities

    SectionHeader(
        title = "Router Settings",
        subtitle = "Only verified capabilities on the connected router can be modified"
    )
    Spacer(Modifier.height(12.dp))

    ObsidianCard {
        Text("Verified Capability Matrix", color = WiFiObsidian.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            caps.capabilityEntries().forEach { (label, supported) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (supported) WiFiObsidian.Good.copy(alpha = 0.14f) else WiFiObsidian.CardElevated,
                    border = BorderStroke(1.dp, if (supported) WiFiObsidian.Good else WiFiObsidian.Border)
                ) {
                    Text(
                        text = if (supported) "$label • Confirmed" else "$label • Read-Only",
                        color = if (supported) WiFiObsidian.Good else WiFiObsidian.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    if (session.isAuthenticated && caps.dnsSettings) {
        ObsidianCard(borderColor = WiFiObsidian.Accent) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Dns, contentDescription = "Router DNS", tint = WiFiObsidian.Accent)
                Spacer(Modifier.width(8.dp))
                Text("Router Upstream DNS", color = WiFiObsidian.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = session.dnsConfig?.sourceNote?.ifBlank { "Configured DNS" } ?: "DNS verified",
                color = WiFiObsidian.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = state.primaryDnsInput,
                onValueChange = onPrimaryDnsChange,
                label = { Text("Primary DNS") },
                placeholder = { Text("e.g. 1.1.1.1") },
                singleLine = true,
                colors = obsidianFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.secondaryDnsInput,
                onValueChange = onSecondaryDnsChange,
                label = { Text("Secondary DNS") },
                placeholder = { Text("e.g. 9.9.9.9") },
                singleLine = true,
                colors = obsidianFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onApplyDns,
                enabled = !state.isBusyAction,
                colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text("Apply Router DNS (Confirmation Required)", fontWeight = FontWeight.SemiBold)
            }
        }
    } else {
        ObsidianCard {
            Text("Read-Only Compatibility Notice", color = WiFiObsidian.Warn, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.probe.compatibilitySummary,
                color = WiFiObsidian.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenAdminPage,
                    colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.AccentBlue, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open router web admin", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Router Admin Page", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onGoToConnect,
                    border = BorderStroke(1.dp, WiFiObsidian.Border),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Connect API", color = WiFiObsidian.TextPrimary)
                }
            }
        }
    }

    session.wifiSummary?.let { wifi ->
        Spacer(Modifier.height(12.dp))
        ObsidianCard {
            Text("Router Wireless Summary", color = WiFiObsidian.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            KeyValueLine("SSID", wifi.ssid)
            if (wifi.band.isNotBlank()) KeyValueLine("Band", wifi.band)
            if (wifi.channel.isNotBlank()) KeyValueLine("Channel / Freq", wifi.channel)
            if (wifi.encryption.isNotBlank()) KeyValueLine("Encryption", wifi.encryption)
            wifi.enabled?.let { KeyValueLine("Radio Enabled", if (it) "Yes" else "Disabled") }
        }
    }
}

@Composable
internal fun ConnectedDevicesSection(
    state: WiFiFreedomUiState,
    onRefreshClients: () -> Unit,
    onGoToConnect: () -> Unit,
    onOpenAdminPage: () -> Unit
) {
    val session = state.authSession
    SectionHeader(
        title = "Connected Devices",
        subtitle = "Displays real LAN/DHCP clients when confirmed by an open router protocol"
    )
    Spacer(Modifier.height(12.dp))

    if (!session.isAuthenticated || !session.confirmedCapabilities.connectedDevices) {
        ObsidianCard {
            Text("Router Client List Not Available Headlessly", color = WiFiObsidian.Warn, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Without root or an authenticated OpenWrt uBUS / MikroTik REST API session, Android does not allow enumerating other LAN devices accurately. Open your router admin page or connect via an open protocol.",
                color = WiFiObsidian.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onGoToConnect,
                    colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Connect Router", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onOpenAdminPage,
                    border = BorderStroke(1.dp, WiFiObsidian.Border),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Web Admin", color = WiFiObsidian.TextPrimary)
                }
            }
        }
        return
    }

    Button(
        onClick = onRefreshClients,
        enabled = !state.isBusyAction,
        colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh clients", modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Refresh Connected Devices (${session.connectedClients.size})", fontWeight = FontWeight.SemiBold)
    }

    Spacer(Modifier.height(12.dp))
    if (session.connectedClients.isEmpty()) {
        ObsidianCard {
            Text("No DHCP/LAN clients reported by router.", color = WiFiObsidian.TextSecondary, fontSize = 13.sp)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            session.connectedClients.forEach { client ->
                ObsidianCard {
                    Text(client.name, color = WiFiObsidian.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    KeyValueLine("IP Address", client.ipAddress)
                    KeyValueLine("MAC Address", client.macAddress)
                    if (client.interfaceHint.isNotBlank()) KeyValueLine("Source", client.interfaceHint)
                }
            }
        }
    }
}

@Composable
internal fun NetworkDiagnosticsSection(
    state: WiFiFreedomUiState,
    onRunDiagnostics: () -> Unit,
    onCancelDiagnostics: () -> Unit
) {
    val report = state.diagnosticsReport
    SectionHeader(
        title = "Network Diagnostics",
        subtitle = "Runs live gateway, DNS, HTTPS, captive portal, RTT/loss, speed, and VPN/proxy checks"
    )
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = if (state.isRunningDiagnostics) onCancelDiagnostics else onRunDiagnostics,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.isRunningDiagnostics) WiFiObsidian.Risk else WiFiObsidian.Accent,
                contentColor = Color.Black
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("wifi_freedom_diag_btn")
        ) {
            if (state.isRunningDiagnostics) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
                Spacer(Modifier.width(8.dp))
                Text("Running Diagnostics... (Tap to Cancel)", fontWeight = FontWeight.SemiBold)
            } else {
                Icon(Icons.Rounded.NetworkCheck, contentDescription = "Run diagnostics", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Run Full Diagnostics", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    ObsidianCard {
        Text(report.summaryLine, color = WiFiObsidian.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }

    if (report.checks.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            report.checks.forEach { item ->
                val color = when (item.status) {
                    DiagStatus.PASS -> WiFiObsidian.Good
                    DiagStatus.WARN -> WiFiObsidian.Warn
                    DiagStatus.FAIL -> WiFiObsidian.Risk
                    DiagStatus.INFO -> WiFiObsidian.AccentBlue
                }
                ObsidianCard(borderColor = color.copy(alpha = 0.55f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.title, color = WiFiObsidian.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(item.status.name, color = color, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(item.summary, color = WiFiObsidian.TextSecondary, fontSize = 13.sp)
                    if (item.detail.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(item.detail, color = WiFiObsidian.TextSecondary.copy(alpha = 0.8f), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AutomaticFixSection(
    state: WiFiFreedomUiState,
    onExecuteFix: (FixSuggestion) -> Unit
) {
    SectionHeader(
        title = "Automatic Fix Assistant",
        subtitle = "Actionable phone-side Android network fixes plus confirmed router actions"
    )
    Spacer(Modifier.height(12.dp))

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.fixSuggestions.forEach { fix ->
            ObsidianCard {
                Text(fix.title, color = WiFiObsidian.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(fix.reason, color = WiFiObsidian.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onExecuteFix(fix) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (fix.requiresConfirmation) WiFiObsidian.Warn else WiFiObsidian.AccentBlue,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(fix.actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun SecurityAuditSection(
    state: WiFiFreedomUiState,
    onRunAudit: () -> Unit
) {
    val audit = state.auditReport
    SectionHeader(
        title = "Security Audit",
        subtitle = "Audits Wi-Fi encryption, gateway HTTPS trust, open LAN ports, and DNS privacy"
    )
    Spacer(Modifier.height(12.dp))
    Button(
        onClick = onRunAudit,
        enabled = !state.isRunningAudit,
        colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("wifi_freedom_audit_btn")
    ) {
        if (state.isRunningAudit) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
            Spacer(Modifier.width(8.dp))
        } else {
            Icon(Icons.Rounded.Shield, contentDescription = "Run security audit", modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(if (state.isRunningAudit) "Auditing Gateway..." else "Run Security Audit", fontWeight = FontWeight.SemiBold)
    }

    if (audit.findings.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        ObsidianCard {
            KeyValueLine("Wi-Fi Encryption", audit.wifiEncryptionStatus)
            KeyValueLine("HTTPS Admin", if (audit.httpsSupported) "Available" else "Not Detected")
            KeyValueLine("Open LAN Ports", if (audit.openAdminPorts.isEmpty()) "None Detected" else audit.openAdminPorts.joinToString(", "))
            KeyValueLine("DNS Privacy", audit.dnsPrivacyStatus)
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            audit.findings.forEach { finding ->
                val color = when (finding.severity) {
                    AuditSeverity.GOOD -> WiFiObsidian.Good
                    AuditSeverity.ADVISORY -> WiFiObsidian.Warn
                    AuditSeverity.RISK -> WiFiObsidian.Risk
                }
                ObsidianCard(borderColor = color.copy(alpha = 0.6f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(finding.title, color = WiFiObsidian.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(finding.severity.name, color = color, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(finding.description, color = WiFiObsidian.TextSecondary, fontSize = 13.sp)
                    if (finding.recommendation.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(finding.recommendation, color = WiFiObsidian.Accent, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CertificateTrustDialog(
    cert: CertificateTrustInfo,
    onTrust: () -> Unit,
    onReject: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onReject,
        containerColor = WiFiObsidian.Card,
        titleContentColor = WiFiObsidian.TextPrimary,
        textContentColor = WiFiObsidian.TextSecondary,
        icon = { Icon(Icons.Rounded.Warning, contentDescription = "Certificate prompt", tint = WiFiObsidian.Warn) },
        title = { Text("Verify Router HTTPS Certificate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Your router (${cert.host}:${cert.port}) presented a self-signed certificate. Confirm this SHA-256 fingerprint belongs to your local router before sending credentials:",
                    fontSize = 13.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WiFiObsidian.CardElevated,
                    border = BorderStroke(1.dp, WiFiObsidian.Border)
                ) {
                    Text(
                        text = cert.sha256Fingerprint,
                        color = WiFiObsidian.Accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Text("Subject: ${cert.subject}", fontSize = 11.sp)
                Text("Valid Until: ${cert.validUntil}", fontSize = 11.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = onTrust,
                colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Accent, contentColor = Color.Black),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Trust Fingerprint & Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onReject, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Reject", color = WiFiObsidian.Risk)
            }
        }
    )
}

@Composable
internal fun RouterActionConfirmDialog(
    pending: PendingRouterConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val title = when (pending) {
        is PendingRouterConfirmation.UpdateDns -> "Confirm Router DNS Change"
        PendingRouterConfirmation.RebootRouter -> "Confirm Router Reboot"
    }
    val body = when (pending) {
        is PendingRouterConfirmation.UpdateDns ->
            "Apply upstream DNS servers (${listOf(pending.primary, pending.secondary).filter { it.isNotBlank() }.joinToString(", ")}) to your router and reload dnsmasq?"
        PendingRouterConfirmation.RebootRouter ->
            "This will reboot your connected router. Active Wi-Fi and internet sessions will drop for 1-3 minutes."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WiFiObsidian.Card,
        titleContentColor = WiFiObsidian.TextPrimary,
        textContentColor = WiFiObsidian.TextSecondary,
        icon = { Icon(Icons.Rounded.Router, contentDescription = "Confirm action", tint = WiFiObsidian.Warn) },
        title = { Text(title) },
        text = { Text(body, fontSize = 13.sp) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = WiFiObsidian.Warn, contentColor = Color.Black),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Confirm", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", color = WiFiObsidian.TextSecondary)
            }
        }
    )
}

@Composable
private fun obsidianFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = WiFiObsidian.TextPrimary,
    unfocusedTextColor = WiFiObsidian.TextPrimary,
    focusedBorderColor = WiFiObsidian.Accent,
    unfocusedBorderColor = WiFiObsidian.Border,
    focusedLabelColor = WiFiObsidian.Accent,
    unfocusedLabelColor = WiFiObsidian.TextSecondary
)

@Composable
private fun obsidianChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = WiFiObsidian.Accent.copy(alpha = 0.2f),
    selectedLabelColor = WiFiObsidian.Accent,
    containerColor = WiFiObsidian.CardElevated,
    labelColor = WiFiObsidian.TextSecondary
)
