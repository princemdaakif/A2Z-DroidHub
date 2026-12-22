package com.example.feature.pclink

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.network.ConnectionDoctorReport
import com.example.core.network.LanPermissionBanner
import com.example.core.network.LanRequestLogEntry
import com.example.core.network.LanServerControlCard
import com.example.core.network.LanServerRegistry
import com.example.core.network.NetworkAddressResolver
import com.example.core.network.SubnetCheckStatus
import com.example.core.ui.DsSpace
import com.example.core.ui.DsType
import com.example.feature.transfer.TransferCrypto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.pcLinkOverviewItems(
    context: Context,
    state: PcLinkState,
    activeIp: String,
    wifiSsid: String,
    hasStorageAccess: Boolean,
    missingLanPerms: List<String>,
    onRequestLanPerms: () -> Unit,
    onRequestStoragePerm: () -> Unit,
    onCopy: (String, String) -> Unit,
    onNotify: (String) -> Unit
) {
    if (missingLanPerms.isNotEmpty()) {
        item(key = "lan_perm_banner") {
            LanPermissionBanner(
                missingPermissions = missingLanPerms,
                onRequestPermissions = onRequestLanPerms
            )
        }
    }

    if (!hasStorageAccess) {
        item(key = "storage_perm_banner") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Amber.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = PcLinkColors.Amber)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files Access recommended"
                            else "Storage permission required",
                            style = DsType.titleSmall,
                            color = PcLinkColors.TextPrimary
                        )
                        Text(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                                "Grant access so PC Link can share Downloads, DCIM, or full storage."
                            else "Allow Read & Write storage permission for Android 9–10.",
                            style = DsType.bodySmall,
                            color = PcLinkColors.TextSecondary
                        )
                    }
                    FilledTonalButton(
                        onClick = onRequestStoragePerm,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("pclink_grant_all_files")
                    ) { Text("Grant") }
                }
            }
        }
    }

    if (state.isRunning) {
        item(key = "pclink_qr_card") {
            LanServerControlCard(
                serviceId = LanServerRegistry.SERVICE_PC_LINK,
                serviceLabel = "PC Link HTTP",
                activePort = state.httpPort,
                qrGenerator = { url -> TransferCrypto.generateQrBitmap(url, 480) },
                extraUrlSuffix = if (state.pinLockEnabled) "/?pin=${state.pin4}" else "",
                onNotify = onNotify
            )
        }

        item(key = "pclink_ethernet_usb_helper") {
            val effectiveIp = activeIp.ifBlank { state.hostIp }
            val adbCmd = PcLinkLogic.buildUsbReverseCommand(state.httpPort)
            val usbLocalUrl = PcLinkLogic.buildUsbLocalhostUrl(state.httpPort, state.pin4, state.pinLockEnabled)
            var pcIpDraft by remember { mutableStateOf("") }
            val subnetCheck = remember(effectiveIp, pcIpDraft) {
                NetworkAddressResolver.analyzeSubnetCompatibility(effectiveIp, pcIpDraft)
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pclink_troubleshoot_card"),
                shape = RoundedCornerShape(18.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Usb, contentDescription = null, tint = PcLinkColors.Emerald, modifier = Modifier.size(20.dp))
                            Text(
                                "Timed Out? Ethernet & USB Fix",
                                style = DsType.titleSmall,
                                color = PcLinkColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (state.selfCheckOk != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = (if (state.selfCheckOk) PcLinkColors.Emerald else PcLinkColors.Amber).copy(alpha = 0.14f),
                                border = BorderStroke(
                                    1.dp,
                                    (if (state.selfCheckOk) PcLinkColors.Emerald else PcLinkColors.Amber).copy(alpha = 0.4f)
                                )
                            ) {
                                Text(
                                    text = if (state.selfCheckOk) "HTTP Ready" else "Check Port",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.selfCheckOk) PcLinkColors.Emerald else PcLinkColors.Amber,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = if (state.isUsbOnlyMode) {
                            "Phone is in USB Cable mode (127.0.0.1). Run the ADB command below on your PC or turn on Wi-Fi / Hotspot."
                        } else {
                            val ssidLabel = wifiSsid.takeIf { it.isNotBlank() }?.let { "Wi-Fi $it" } ?: "same Wi-Fi"
                            "If your desktop PC uses Ethernet cable (often 172.x or 10.x) while your phone is on $ssidLabel ($effectiveIp), routers block the connection. Use Wi-Fi on PC or USB Cable Mode below."
                        },
                        style = DsType.bodySmall,
                        color = PcLinkColors.TextSecondary
                    )

                    if (!state.isUsbOnlyMode && effectiveIp.isNotBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = pcIpDraft,
                                onValueChange = { pcIpDraft = it },
                                singleLine = true,
                                label = { Text("Check PC IP (e.g. 172.21.12.65)") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pclink_pc_ip_check_input")
                            )
                            OutlinedButton(
                                onClick = { pcIpDraft = "172.21.12.10" },
                                border = BorderStroke(1.dp, PcLinkColors.Border),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("172.x?", color = PcLinkColors.Amber, fontSize = 12.sp)
                            }
                        }

                        if (subnetCheck.status != SubnetCheckStatus.EMPTY) {
                            val diagTint = when (subnetCheck.status) {
                                SubnetCheckStatus.SAME_SUBNET -> PcLinkColors.Emerald
                                SubnetCheckStatus.SUBNET_MISMATCH, SubnetCheckStatus.INVALID -> PcLinkColors.Rose
                                else -> PcLinkColors.Amber
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = diagTint.copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, diagTint.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pclink_subnet_diagnosis")
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(subnetCheck.headline, style = DsType.titleSmall, color = diagTint, fontWeight = FontWeight.Bold)
                                    Text(subnetCheck.advice, style = DsType.bodySmall, color = PcLinkColors.TextPrimary)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = PcLinkColors.Border)

                    Text(
                        "USB Cable Mode (Works Without Same Wi-Fi)",
                        style = DsType.labelMedium,
                        color = PcLinkColors.Emerald,
                        fontWeight = FontWeight.Bold
                    )

                    CredentialRow(
                        label = "Step 1 · Run on PC terminal (ADB)",
                        value = adbCmd,
                        copyTag = "pclink_copy_adb_cmd_btn",
                        onCopy = onCopy
                    )
                    CredentialRow(
                        label = "Step 2 · Open on PC Chrome / Edge",
                        value = usbLocalUrl,
                        copyTag = "pclink_copy_localhost_url_btn",
                        onCopy = onCopy
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(LanServerRegistry.buildTetheringSettingsIntent(context)) }
                            },
                            border = BorderStroke(1.dp, PcLinkColors.Border),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pclink_usb_tether_btn")
                        ) {
                            Text("USB Tethering", color = PcLinkColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                PcLinkController.refreshInterfaces(context)
                                onNotify("Network interfaces refreshed")
                            },
                            border = BorderStroke(1.dp, PcLinkColors.Border),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pclink_refresh_ip_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = PcLinkColors.Blue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Refresh IP", color = PcLinkColors.Blue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item(key = "pclink_pin_status") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (state.pinLockEnabled) "Browser PIN" else "Open LAN Access",
                            style = DsType.labelMedium,
                            color = PcLinkColors.TextSecondary
                        )
                        Text(
                            if (state.pinLockEnabled) state.pin4 else "PIN Disabled",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.pinLockEnabled) PcLinkColors.Blue else PcLinkColors.Amber,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.readOnlyEnabled) PcLinkColors.Amber.copy(alpha = 0.14f) else PcLinkColors.Emerald.copy(alpha = 0.14f),
                        border = BorderStroke(
                            1.dp,
                            if (state.readOnlyEnabled) PcLinkColors.Amber.copy(alpha = 0.4f) else PcLinkColors.Emerald.copy(alpha = 0.4f)
                        )
                    ) {
                        Text(
                            if (state.readOnlyEnabled) "Read-Only" else "Read & Write",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.readOnlyEnabled) PcLinkColors.Amber else PcLinkColors.Emerald,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    item(key = "pclink_folder_picker") {
        var showCustomDialog by remember { mutableStateOf(false) }
        var customPathDraft by remember(state.customRootPath) { mutableStateOf(state.customRootPath) }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = PcLinkColors.Card,
            border = BorderStroke(1.dp, PcLinkColors.Border)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = PcLinkColors.Blue, modifier = Modifier.size(18.dp))
                    Text("Shared Folder", style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
                }
                Text(
                    if (state.isRunning) "Stop server to switch the shared root folder."
                    else "Choose what your PC browser and FTP client can see.",
                    style = DsType.bodySmall,
                    color = PcLinkColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PcLinkRootPreset.entries.forEach { preset ->
                        val selected = state.rootPreset == preset
                        FilterChip(
                            selected = selected,
                            enabled = !state.isRunning,
                            onClick = {
                                if (preset == PcLinkRootPreset.CUSTOM) {
                                    showCustomDialog = true
                                } else {
                                    PcLinkController.setRootPreset(context, preset)
                                    onNotify("Shared folder set to ${preset.label}")
                                }
                            },
                            label = { Text(preset.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PcLinkColors.Blue.copy(alpha = 0.2f),
                                selectedLabelColor = PcLinkColors.Blue
                            ),
                            modifier = Modifier.testTag("pclink_root_${preset.id}")
                        )
                    }
                }
            }
        }

        if (showCustomDialog) {
            AlertDialog(
                onDismissRequest = { showCustomDialog = false },
                containerColor = PcLinkColors.Card,
                title = { Text("Custom Shared Folder", color = PcLinkColors.TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Enter an existing directory path on your device (e.g. /storage/emulated/0/Music).",
                            style = DsType.bodySmall,
                            color = PcLinkColors.TextSecondary
                        )
                        OutlinedTextField(
                            value = customPathDraft,
                            onValueChange = { customPathDraft = it },
                            singleLine = true,
                            label = { Text("Folder path") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        PcLinkController.setCustomRootPath(context, customPathDraft)
                        showCustomDialog = false
                        onNotify("Custom folder saved")
                    }) { Text("Save", color = PcLinkColors.Blue) }
                },
                dismissButton = {
                    TextButton(onClick = { showCustomDialog = false }) { Text("Cancel") }
                }
            )
        }
    }

    item(key = "pclink_controls") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = PcLinkColors.Card,
            border = BorderStroke(1.dp, PcLinkColors.Border)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Security & Battery Controls", style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)

                SettingToggleRow(
                    title = "4-Digit PIN Protection",
                    subtitle = "Require PIN before browsing, streaming, or syncing clipboard",
                    checked = state.pinLockEnabled,
                    enabled = !state.isRunning,
                    tag = "pclink_pin_toggle",
                    onToggle = { PcLinkController.setPinLockPreference(context, it) }
                )

                SettingToggleRow(
                    title = "Read-Only Guest Mode",
                    subtitle = "Allow downloads & previews while blocking uploads, renames, and deletes",
                    checked = state.readOnlyEnabled,
                    enabled = true,
                    tag = "pclink_readonly_toggle",
                    onToggle = { PcLinkController.toggleReadOnly(context, it) }
                )

                SettingToggleRow(
                    title = "Companion FTP Server",
                    subtitle = "Enable port 2121 for Windows Explorer, FileZilla, or Solid Explorer",
                    checked = state.ftpEnabled,
                    enabled = true,
                    tag = "pclink_ftp_toggle",
                    onToggle = { PcLinkController.toggleFtp(context, it) }
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Idle Auto-Stop Timer", style = DsType.titleSmall, color = PcLinkColors.TextPrimary)
                    Text(
                        "Automatically stop server to save battery when no browser or FTP activity occurs.",
                        style = DsType.bodySmall,
                        color = PcLinkColors.TextSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PcLinkIdleTimeout.entries.forEach { opt ->
                            val selected = state.idleTimeoutMinutes == opt.minutes
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    PcLinkController.setIdleTimeoutMinutes(context, opt.minutes)
                                    onNotify("Auto-stop set to ${opt.label}")
                                },
                                label = { Text(opt.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PcLinkColors.Emerald.copy(alpha = 0.2f),
                                    selectedLabelColor = PcLinkColors.Emerald
                                ),
                                modifier = Modifier.testTag("pclink_idle_${opt.minutes}")
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.activityLog.isNotEmpty()) {
        item(key = "pclink_activity_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Activity", style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
                TextButton(onClick = { PcLinkController.clearActivityLog() }) {
                    Text("Clear", color = PcLinkColors.Blue)
                }
            }
        }
        items(state.activityLog.take(8), key = { "act_${it.id}" }) { entry ->
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(timeStr, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = PcLinkColors.TextSecondary)
                    Text(entry.message, style = DsType.bodySmall, color = PcLinkColors.TextPrimary, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

internal fun LazyListScope.ftpHubItems(
    context: Context,
    state: PcLinkState,
    activeIp: String,
    effectiveFtpUrl: String,
    onCopy: (String, String) -> Unit
) {
    item(key = "ftp_status_card") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = PcLinkColors.Card,
            border = BorderStroke(1.dp, if (state.isRunning && state.ftpEnabled) PcLinkColors.Emerald.copy(alpha = 0.45f) else PcLinkColors.Border)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.FolderShared,
                        contentDescription = null,
                        tint = if (state.ftpEnabled) PcLinkColors.Emerald else PcLinkColors.TextSecondary
                    )
                    Column(Modifier.weight(1f)) {
                        Text("FTP Companion Server", style = DsType.titleMedium, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                state.isRunning && state.ftpEnabled -> "${state.ftpActiveClients} client(s) connected · Port ${state.ftpPort}"
                                state.ftpEnabled -> "Enabled · Starts with PC Link"
                                else -> "Disabled · Turn on for FileZilla or Explorer"
                            },
                            style = DsType.bodySmall,
                            color = PcLinkColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.ftpEnabled,
                        onCheckedChange = { PcLinkController.toggleFtp(context, it) },
                        modifier = Modifier.testTag("ftp_tab_toggle")
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PcLinkColors.Amber.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, PcLinkColors.Amber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Chrome, Edge, and Safari no longer open ftp:// links. Use the PC Link HTTP tab for browsers, or connect with an FTP app below.",
                        style = DsType.bodySmall,
                        color = PcLinkColors.TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }

    if (state.isRunning && state.ftpEnabled && effectiveFtpUrl.isNotBlank()) {
        item(key = "ftp_credentials_card") {
            var guideTab by remember { mutableIntStateOf(0) }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CredentialRow("FTP URL", effectiveFtpUrl, "pclink_copy_ftp_url_btn", onCopy)
                    CredentialRow("Host", activeIp, "ftp_copy_host_btn", onCopy)
                    CredentialRow("Port", state.ftpPort.toString(), "ftp_copy_port_btn", onCopy)
                    CredentialRow("Username", "droidhub", "ftp_copy_user_btn", onCopy)
                    CredentialRow("Password", state.pin4, "ftp_copy_pass_btn", onCopy)

                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Explorer", "FileZilla", "Android").forEachIndexed { idx, label ->
                            FilterChip(
                                selected = guideTab == idx,
                                onClick = { guideTab = idx },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    val steps = when (guideTab) {
                        0 -> listOf(
                            "1. Open Windows File Explorer (Win + E).",
                            "2. Paste $effectiveFtpUrl in the address bar and press Enter.",
                            "3. Sign in with Username droidhub and Password ${state.pin4}."
                        )
                        1 -> listOf(
                            "1. Open FileZilla Client on Windows, macOS, or Linux.",
                            "2. Enter Host $activeIp, Port ${state.ftpPort}, User droidhub, Pass ${state.pin4}.",
                            "3. Click Quickconnect (Passive mode enabled)."
                        )
                        else -> listOf(
                            "1. Open Solid Explorer, Material Files, or Cx File Explorer.",
                            "2. Add → Network Storage → FTP.",
                            "3. Enter Host $activeIp, Port ${state.ftpPort}, User droidhub, Pass ${state.pin4}."
                        )
                    }
                    steps.forEach { Text(it, style = DsType.bodySmall, color = PcLinkColors.TextSecondary) }
                }
            }
        }
    }
}

internal fun LazyListScope.clipboardHubItems(
    context: Context,
    state: PcLinkState,
    onCopy: (String, String) -> Unit,
    onNotify: (String) -> Unit
) {
    item(key = "clipboard_sync_composer") {
        var draftText by remember { mutableStateOf("") }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = PcLinkColors.Card,
            border = BorderStroke(1.dp, PcLinkColors.Border)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Live Phone ↔ PC Clipboard", style = DsType.titleMedium, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    if (state.isRunning) "Anything pushed here syncs immediately with the open PC Link browser page."
                    else "Start PC Link to sync clipboard live with your computer browser.",
                    style = DsType.bodySmall,
                    color = PcLinkColors.TextSecondary
                )
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("Paste a link, code snippet, or note to share with PC…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pclink_clipboard_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (draftText.isNotBlank()) {
                                PcLinkController.pushPhoneClipboardToPc(context, draftText)
                                draftText = ""
                                onNotify("Pushed to synced clipboard")
                            } else {
                                val ok = PcLinkController.pushPhoneClipboardToPc(context)
                                onNotify(if (ok) "Shared phone clipboard" else "Phone clipboard is empty")
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PcLinkColors.Blue,
                            contentColor = PcLinkColors.Bg
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pclink_clipboard_push_btn")
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (draftText.isNotBlank()) "Push Note" else "Send Phone Clip", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            val clip = PcLinkController.refreshPhoneClipboard(context)
                            if (clip.isNotBlank()) draftText = clip
                            onNotify(if (clip.isNotBlank()) "Loaded current clipboard" else "Clipboard is empty")
                        },
                        border = BorderStroke(1.dp, PcLinkColors.Border),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Load", color = PcLinkColors.TextPrimary)
                    }
                }
            }
        }
    }

    if (state.clipboardHistory.isNotEmpty()) {
        item(key = "clipboard_history_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Synced History", style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
                TextButton(onClick = { PcLinkController.clearClipboardHistory() }) {
                    Text("Clear All", color = PcLinkColors.Rose)
                }
            }
        }
        items(state.clipboardHistory, key = { "clip_${it.id}" }) { item ->
            val ts = SimpleDateFormat("HH:mm", Locale.US).format(Date(item.timestampMs))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${item.source} · $ts",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (item.source == "PC") PcLinkColors.Emerald else PcLinkColors.Blue
                        )
                        Text(
                            item.text,
                            style = DsType.bodySmall,
                            color = PcLinkColors.TextPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onCopy("Clipboard item", item.text) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy text", tint = PcLinkColors.Blue)
                    }
                    IconButton(onClick = { PcLinkController.removeClipboardItem(item.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete item", tint = PcLinkColors.TextSecondary)
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.doctorHubItems(
    context: Context,
    report: ConnectionDoctorReport?,
    isRunning: Boolean,
    batteryExempt: Boolean,
    logs: List<LanRequestLogEntry>,
    onRunDoctor: () -> Unit,
    onCopyLogs: () -> Unit,
    onClearLogs: () -> Unit
) {
    item(key = "doctor_actions") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = PcLinkColors.Card,
            border = BorderStroke(1.dp, PcLinkColors.Border)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, tint = PcLinkColors.Blue)
                        Text("Wireless Connection Doctor", style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
                    }
                    if (report != null && report.selfTestLatencyMs > 0L) {
                        Text("${report.selfTestLatencyMs} ms", fontSize = 11.sp, color = PcLinkColors.Emerald, fontFamily = FontFamily.Monospace)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isRunning,
                        onClick = onRunDoctor,
                        colors = ButtonDefaults.buttonColors(containerColor = PcLinkColors.Blue, contentColor = PcLinkColors.Bg),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("doctor_run_btn")
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PcLinkColors.Bg)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRunning) "Checking…" else "Run Checks", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { runCatching { context.startActivity(LanServerRegistry.buildWifiSettingsIntent()) } },
                        border = BorderStroke(1.dp, PcLinkColors.Border),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Wifi, contentDescription = "Wi-Fi Settings", tint = PcLinkColors.TextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Wi-Fi", color = PcLinkColors.TextPrimary)
                    }
                }
                if (!batteryExempt) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PcLinkColors.Amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, PcLinkColors.Amber.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = PcLinkColors.Amber)
                            Text(
                                "Battery optimization can pause transfers when screen locks.",
                                style = DsType.bodySmall,
                                color = PcLinkColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                runCatching { context.startActivity(LanServerRegistry.buildBatteryOptimizationIntent(context)) }
                            }) { Text("Fix", color = PcLinkColors.Amber, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }

    if (report != null) {
        items(report.checks, key = { "chk_${it.id}" }) { check ->
            val icon = when {
                check.passed -> Icons.Rounded.CheckCircle
                check.isWarningOnly -> Icons.Rounded.WarningAmber
                else -> Icons.Rounded.ErrorOutline
            }
            val tint = when {
                check.passed -> PcLinkColors.Emerald
                check.isWarningOnly -> PcLinkColors.Amber
                else -> PcLinkColors.Rose
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, contentDescription = check.title, tint = tint, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(check.title, style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(check.summary, style = DsType.bodySmall, color = PcLinkColors.TextSecondary)
                        if (!check.passed && check.fixHint.isNotBlank()) {
                            Text(check.fixHint, style = DsType.bodySmall, color = tint)
                        }
                    }
                }
            }
        }
    }

    item(key = "doctor_logs_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("LAN Request Log (${logs.size})", style = DsType.titleSmall, color = PcLinkColors.TextPrimary, fontWeight = FontWeight.Bold)
            Row {
                TextButton(onClick = onCopyLogs) { Text("Copy", color = PcLinkColors.Blue) }
                TextButton(onClick = onClearLogs) { Text("Clear", color = PcLinkColors.TextSecondary) }
            }
        }
    }
    if (logs.isEmpty()) {
        item(key = "doctor_logs_empty") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Text(
                    "No HTTP requests logged yet. Start PC Link and open the link on your PC.",
                    style = DsType.bodySmall,
                    color = PcLinkColors.TextSecondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    } else {
        items(logs.take(15), key = { "log_${it.id}" }) { entry ->
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(ts, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = PcLinkColors.TextSecondary)
                    Text(
                        "${entry.method} ${entry.path}",
                        style = DsType.bodySmall,
                        color = PcLinkColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        entry.statusCode.toString(),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (entry.statusCode < 400) PcLinkColors.Emerald else PcLinkColors.Rose
                    )
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DsType.titleSmall, color = PcLinkColors.TextPrimary)
            Text(subtitle, style = DsType.bodySmall, color = PcLinkColors.TextSecondary)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(tag)
        )
    }
}

@androidx.compose.runtime.Composable
private fun CredentialRow(
    label: String,
    value: String,
    copyTag: String,
    onCopy: (String, String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PcLinkColors.Raised,
        border = BorderStroke(1.dp, PcLinkColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 11.sp, color = PcLinkColors.TextSecondary)
                Text(
                    value,
                    style = DsType.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = PcLinkColors.Blue,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { onCopy(label, value) },
                modifier = Modifier.testTag(copyTag)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", tint = PcLinkColors.Emerald)
            }
        }
    }
}
